package io.github.andreiculeva.reeldeck;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.transition.AutoTransition;
import android.transition.TransitionManager;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Every option, in groups that open in place. Changes apply to downloads added afterwards.
 */
abstract class OptionsHost extends Screen {
    private static final int REQ_TREE = 21, REQ_COOKIES = 22, REQ_LOGIN = 23;
    private static final int URL_TYPE = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI;
    private DownloadManager mgr;
    private Opts o;
    private ValueRow destRow, cookiesRow;
    private LinearLayout page, cluster;
    private LinearLayout[] columns;
    private int clusters;
    private ScrollView scroll;
    private Runnable refreshLogins = () -> {
    };
    private String open = "";
    private Group openGroup;

    private final List<Group> groups = new ArrayList<>();

    String openOptions() {
        return openGroup == null ? "" : openGroup.key;
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    private void say(String s) {
        Snack.show(this, s);
    }

    // ───────────────────────────────────────────── groups that open in place
    private final class Group {
        final String key;
        final LinearLayout box, body;
        final TextView sub;
        final ImageView chev;
        final Supplier<String> summary;
        final Consumer<Form> fill;

        Group(String key, int icon, String title, Supplier<String> summary, Consumer<Form> fill) {
            this.key = key;
            this.summary = summary;
            this.fill = fill;
            box = Ui.column(OptionsHost.this);
            LinearLayout h = Ui.row(OptionsHost.this);
            h.setMinimumHeight(dp(64));
            h.setPadding(dp(16), dp(10), dp(14), dp(10));
            h.setBackground(Ui.ripple(OptionsHost.this, 0, 14));
            h.addView(Ui.icon(OptionsHost.this, icon, Ui.FG, 22), Ui.margins(Ui.lp(dp(22), dp(22)), OptionsHost.this, 0, 0, 16, 0));
            LinearLayout col = Ui.column(OptionsHost.this);
            col.addView(Ui.text(OptionsHost.this, title, 15.5f, Ui.FG, true));
            sub = Ui.text(OptionsHost.this, summary.get(), 13.5f, Ui.MUTED, false);
            Form.ellipsize(sub, 1);
            sub.setPadding(0, dp(3), 0, 0);
            col.addView(sub);
            h.addView(col, Ui.lp(0, Ui.WRAP, 1));
            chev = Ui.icon(OptionsHost.this, R.drawable.ic_chevron_down, Ui.DIM, 20);
            h.addView(chev);
            h.setOnClickListener(v -> toggle());
            box.addView(h);
            body = Ui.column(OptionsHost.this);
            body.setBackgroundColor(0xFF1F2328);
            body.setVisibility(View.GONE);
            box.addView(body);
        }

        void sync() {
            sub.setText(summary.get());
        }

        void refill() {
            body.removeAllViews();
            fill.accept(new Form(OptionsHost.this, body, this::sync));
        }

        int top() {
            return box.getTop() + ((View) box.getParent()).getTop();
        }

        void expand(boolean on) {
            if (on && body.getChildCount() == 0) fill.accept(new Form(OptionsHost.this, body, this::sync));
            body.setVisibility(on ? View.VISIBLE : View.GONE);
            chev.animate().rotation(on ? 180 : 0).setDuration(200).start();
        }

        void toggle() {
            boolean on = body.getVisibility() != View.VISIBLE;
            TransitionManager.beginDelayedTransition(page, new AutoTransition().setOrdering(AutoTransition.ORDERING_TOGETHER).setDuration(200));
            if (openGroup != null && openGroup != this) openGroup.expand(false);
            expand(on);
            openGroup = on ? this : null;
            if (on) page.postDelayed(() -> scroll.smoothScrollTo(0, Math.max(0, top() - dp(8))), 220);
        }
    }

    private void cluster() {
        cluster = Ui.column(this);
        cluster.setBackground(Ui.round(this, Ui.SURFACE, 14));
        cluster.setClipToOutline(true);
        columns[clusters++ % columns.length].addView(cluster, Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), this, 0, 0, 0, 14));
    }

    private void group(String key, int icon, String title, Supplier<String> summary, Consumer<Form> fill) {
        if (cluster.getChildCount() > 0) cluster.addView(Ui.line(this), Ui.margins(Ui.lp(Ui.MATCH, Math.max(1, dp(.75f))), this, 54, 0, 0, 0));
        Group g = new Group(key, icon, title, summary, fill);
        groups.add(g);
        cluster.addView(g.box);
        if (key.equals(open)) {
            g.expand(true);
            openGroup = g;
        }
    }

    private static String name(String[] labels, String[] vals, String v) {
        return Tr.t(labels[Math.max(0, MainActivity.indexOf(vals, v))]);
    }

    private static String list(String none, Object... pairs) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < pairs.length; i += 2) if ((Boolean) pairs[i]) sb.append(sb.length() > 0 ? ", " : "").append(pairs[i + 1]);
        if (sb.length() == 0) return none;
        return Character.toUpperCase(sb.charAt(0)) + sb.substring(1);
    }

    /** The space left and right of the options, in pixels: they stay a readable width in the middle. */
    static int edge(Activity a) {
        int w = a.getResources().getConfiguration().screenWidthDp;
        return Ui.dp(a, Math.max(16, (w - (w >= 900 ? 1120 : 640)) / 2f));
    }

    /** Back button and title used by the plain screens. */
    static LinearLayout topBar(Activity a, String title) {
        LinearLayout bar = Ui.row(a);
        bar.setPadding(edge(a) - Ui.dp(a, 10), Ui.dp(a, 6), Ui.dp(a, 8), Ui.dp(a, 6));
        View back = Ui.iconButton(a, R.drawable.ic_chevron_left, Tr.t("Back"));
        back.setOnClickListener(v -> a.finish());
        bar.addView(back);
        TextView t = Ui.text(a, title, 21, Ui.FG, true);
        bar.addView(t, Ui.margins(Ui.lp(0, Ui.WRAP, 1), a, 4, 0, 0, 0));
        return bar;
    }

    /** Everything, in a view that scrolls by itself. `open` is the group to start with. */
    final ScrollView optionsPage(String open) {
        mgr = DownloadManager.get(this);
        o = mgr.opts;
        this.open = open == null ? "" : open;
        groups.clear();
        openGroup = null;
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        // With enough room there are two columns, so that less has to be scrolled
        boolean two = getResources().getConfiguration().screenWidthDp >= 900;
        int side = edge(this);
        page = Ui.row(this);
        page.setGravity(Gravity.TOP);
        page.setPadding(side, dp(6), side, dp(32));
        columns = new LinearLayout[two ? 2 : 1];
        for (int i = 0; i < columns.length; i++) page.addView(columns[i] = Ui.column(this), Ui.margins(Ui.lp(0, Ui.WRAP, 1), this, i * 14, 0, 0, 0));
        clusters = 0;
        scroll.addView(page);
        String[] modeL = {"Video with sound", "Audio only", "Video without sound", "Custom format"}, modeV = {"video", "audio", "videoonly", "custom"};
        cluster();
        group("video", R.drawable.ic_film, "Video", () -> o.mode.equals("custom") ? Tr.t("Custom format: ") + o.customFormat
                : o.merge.toUpperCase(Locale.ROOT) + ", " + (o.quality.equals("Best") ? Tr.t("best quality") : Tr.t("up to ") + o.quality), f -> {
            f.select(Tr.t("What to download"), modeL, modeV, () -> o.mode, v -> o.mode = v);
            f.select(Tr.t("Highest quality"), MainActivity.QUALITY_LABELS, MainActivity.QUALITY_VALUES, () -> o.quality, v -> o.quality = v);
            f.select(Tr.t("File type"), new String[]{"MP4", "MKV", "WebM", "MOV"}, new String[]{"mp4", "mkv", "webm", "mov"}, () -> o.merge, v -> o.merge = v);
            f.select(Tr.t("Preferred codec"), new String[]{"Best available", "H.264 (plays everywhere)", "H.265 / HEVC", "VP9", "AV1"},
                    new String[]{"Any", "h264", "h265", "vp9", "av01"}, () -> o.vcodec, v -> o.vcodec = v);
            f.select(Tr.t("Highest frame rate"), new String[]{"Any", "60 fps", "50 fps", "30 fps", "25 fps", "24 fps"}, new String[]{"Any", "60", "50", "30", "25", "24"}, () -> o.fps, v -> o.fps = v);
            f.text(Tr.t("Custom format"), Tr.t("A yt-dlp format rule. Used when What to download is set to Custom format."), "bv*[height<=1080]+ba/b", Tr.t("Not set"), Sheet.CODE, () -> o.customFormat, v -> o.customFormat = v);
            f.note(Tr.t("When a site doesn't offer your exact choice, the closest match is used."));
        });
        group("audio", R.drawable.ic_music, "Audio", () -> name(MainActivity.AUDIO_LABELS, MainActivity.AUDIO_VALUES, o.audioFormat) + (o.normalize ? Tr.t(", even loudness") : ""), f -> {
            f.select(Tr.t("Format"), MainActivity.AUDIO_LABELS, MainActivity.AUDIO_VALUES, () -> o.audioFormat, v -> o.audioFormat = v);
            f.select(Tr.t("Quality"), new String[]{"Best", "320 kbps", "256 kbps", "192 kbps", "160 kbps", "128 kbps", "96 kbps", "Smallest file"},
                    new String[]{"0", "320K", "256K", "192K", "160K", "128K", "96K", "7"}, () -> o.audioQuality, v -> o.audioQuality = v);
            f.select(Tr.t("Sample rate"), RATE_L, RATE_V, () -> o.sampleRate, v -> o.sampleRate = v);
            f.select(Tr.t("Channels"), new String[]{"Original", "Stereo", "Mono"}, null, () -> o.channels, v -> o.channels = v);
            f.toggle(Tr.t("Even out loudness"), Tr.t("Every track plays at a similar volume"), () -> o.normalize, v -> o.normalize = v);
        });
        String[] contL = {"Keep as downloaded", "MP4", "MKV", "WebM", "MOV", "AVI", "Animated GIF"}, contV = {"Auto", "mp4", "mkv", "webm", "mov", "avi", "gif"};
        group("convert", R.drawable.ic_refresh_cw, Tr.t("Convert after download"), () -> o.container.equals("Auto") ? Tr.t("Off") : Tr.t("To ") + name(contL, contV, o.container) + (o.recode ? Tr.t(", re-encoded") : ""), f -> {
            f.select(Tr.t("Convert videos to"), contL, contV, () -> o.container, v -> o.container = v);
            f.toggle(Tr.t("Re-encode"), Tr.t("Off: only the file type changes, instantly and without quality loss. On: uses the settings below, which is slow on phones."), () -> o.recode, v -> o.recode = v);
            f.select(Tr.t("Video encoder"), new String[]{"H.264", "H.265", "H.264, hardware", "H.265, hardware", "VP9", "AV1 (libaom)", "AV1 (SVT)", "Keep the original video"},
                    new String[]{"libx264", "libx265", "h264_mediacodec", "hevc_mediacodec", "libvpx-vp9", "libaom-av1", "libsvtav1", "copy"}, () -> o.reVcodec, v -> o.reVcodec = v);
            f.number(Tr.t("Compression"), Tr.t("Lower looks better, higher is smaller"), 0, 63, () -> o.reCrf, v -> o.reCrf = v);
            f.select(Tr.t("Encoding speed"), SPEED_L, SPEED_V, () -> o.rePreset, v -> o.rePreset = v);
            f.select(Tr.t("Audio encoder"), new String[]{"AAC", "Opus", "MP3", "FLAC", "Keep the original audio"}, new String[]{"aac", "libopus", "libmp3lame", "flac", "copy"}, () -> o.reAcodec, v -> o.reAcodec = v);
            f.select(Tr.t("Audio bitrate"), new String[]{"96 kbps", "128 kbps", "160 kbps", "192 kbps", "256 kbps", "320 kbps"}, new String[]{"96k", "128k", "160k", "192k", "256k", "320k"}, () -> o.reAbitrate, v -> o.reAbitrate = v);
            f.text(Tr.t("Extra FFmpeg arguments"), Tr.t("Added to the conversion command."), "-vf scale=-2:720", Tr.t("None"), Sheet.CODE, () -> o.reExtra, v -> o.reExtra = v);
            f.note(Tr.t("Hardware encoders are much faster and use less battery."));
        });

        cluster();
        group("files", R.drawable.ic_folder, Tr.t("Saving files"), () -> Storage.label(mgr.destUri), f -> {
            destRow = new ValueRow(this, 0, Tr.t("Folder"), Storage.label(mgr.destUri), this::folderSheet);
            f.add(destRow);
            String[] tl = Tr.all("Title", "Title and video ID", "Uploader, then title", "Date, then title", "Playlist number, then title");
            String[] tv = {"%(title)s.%(ext)s", "%(title)s [%(id)s].%(ext)s", "%(uploader)s - %(title)s.%(ext)s", "%(upload_date>%Y-%m-%d)s - %(title)s.%(ext)s", "%(playlist_index)03d - %(title)s.%(ext)s"};
            ValueRow[] nr = new ValueRow[1];
            Supplier<String> cur = () -> {
                int i = MainActivity.indexOf(tv, o.template);
                return i < 0 ? o.template : tl[i];
            };
            nr[0] = new ValueRow(this, 0, Tr.t("File names"), cur.get(), () -> {
                Sheet s = new Sheet(this).title(Tr.t("File names"));
                for (int i = 0; i < tl.length; i++) {
                    int n = i;
                    s.item(0, tl[i], null, Ui.FG, tv[i].equals(o.template), () -> {
                        o.template = tv[n];
                        nr[0].set(cur.get());
                    });
                }
                s.item(0, Tr.t("Write your own"), o.template, () -> Sheet.input(this, Tr.t("File name template"), Tr.t("Uses yt-dlp's template fields."), tv[0], o.template, Sheet.CODE, Tr.t("Save"), v -> {
                    o.template = v.isEmpty() ? tv[0] : v;
                    nr[0].set(cur.get());
                }));
                s.show();
            });
            f.add(nr[0]);
            f.toggle(Tr.t("Download whole playlists"), Tr.t("For links that point to one video inside a playlist"), () -> o.playlist, v -> o.playlist = v);
            f.text(Tr.t("Playlist items"), Tr.t("Choose which items to download. Examples: 1-5 for the first five, 1,3,7 for single items, -5: for the last five."), "1-5", Tr.t("All"), Sheet.CODE, () -> o.playlistItems, v -> o.playlistItems = v);
            f.toggle(Tr.t("Keep going when an item fails"), null, () -> o.ignoreErrors, v -> o.ignoreErrors = v);
            f.toggle(Tr.t("Skip what I already downloaded"), Tr.t("Handy for keeping up with a channel or playlist"), () -> o.useArchive, v -> o.useArchive = v);
            f.toggle(Tr.t("Simple file names"), Tr.t("Only plain letters, numbers and dashes"), () -> o.restrict, v -> o.restrict = v);
            f.toggle(Tr.t("Date files by download time"), Tr.t("Off: files carry the date the video was published"), () -> o.noMtime, v -> o.noMtime = v);
            f.action(R.drawable.ic_history, Tr.t("Forget download history"), Tr.t("Lets you download everything again"), () -> {
                File h = mgr.archiveFile();
                say(!h.exists() || h.delete() ? Tr.t("Download history cleared") : Tr.t("Couldn't clear the history"));
            });
            f.note(Tr.t("Only the finished file is kept. Partial and temporary files are deleted for you."));
        });
        group("logins", R.drawable.ic_key_round, Tr.t("Website logins"), () -> {
            List<Site> l = Accounts.list(this);
            if (l.isEmpty()) return Tr.t("None saved");
            StringBuilder sb = new StringBuilder();
            for (Site s : l) sb.append(sb.length() > 0 ? ", " : "").append(s.name);
            return sb.toString();
        }, f -> {
            LinearLayout rows = Ui.column(this);
            f.add(rows);
            refreshLogins = () -> {
                rows.removeAllViews();
                for (Site s : Accounts.list(this)) rows.addView(loginRow(s));
                if (rows.getChildCount() == 0) {
                    TextView t = Ui.text(this, Tr.t("No saved logins"), 15, Ui.MUTED, false);
                    t.setPadding(dp(16), dp(16), dp(16), dp(16));
                    rows.addView(t);
                }
                if (openGroup != null) openGroup.sync();
            };
            refreshLogins.run();
            f.action(R.drawable.ic_plus, Tr.t("Sign in to a website"), null, this::pickSite);
            f.note(Tr.t("For private, age-restricted or members-only content on accounts you own. Logins stay on this phone and are only sent to the website they belong to."));
        });

        cluster();
        group("subs", R.drawable.ic_captions, Tr.t("Subtitles"), () -> o.writeSubs || o.autoSubs ? Tr.t("On, ") + o.subLangs : Tr.t("Off"), f -> {
            f.toggle(Tr.t("Download subtitles"), null, () -> o.writeSubs, v -> o.writeSubs = v);
            f.toggle(Tr.t("Include automatic subtitles"), Tr.t("Machine-made ones, when there is nothing better"), () -> o.autoSubs, v -> o.autoSubs = v);
            f.toggle(Tr.t("Put them inside the video"), Tr.t("Works with MP4, MKV and WebM"), () -> o.embedSubs, v -> o.embedSubs = v);
            f.text(Tr.t("Languages"), Tr.t("Language codes separated by commas, or all."), "en.*,it,es", Tr.t("Any"), Sheet.CODE, () -> o.subLangs, v -> o.subLangs = v);
            f.select(Tr.t("Subtitle format"), new String[]{"SRT", "ASS", "VTT", "LRC", "Original"}, new String[]{"srt", "ass", "vtt", "lrc", "original"}, () -> o.subFormat, v -> o.subFormat = v);
        });
        group("tags", R.drawable.ic_image, Tr.t("Cover art and tags"), () -> list(Tr.t("Off"), o.embedThumb, Tr.t("cover art"), o.embedMeta, Tr.t("title and artist"), o.embedChapters, Tr.t("chapters")), f -> {
            f.toggle(Tr.t("Add cover art"), null, () -> o.embedThumb, v -> o.embedThumb = v);
            f.toggle(Tr.t("Add title, artist and date"), null, () -> o.embedMeta, v -> o.embedMeta = v);
            f.toggle(Tr.t("Add chapters"), null, () -> o.embedChapters, v -> o.embedChapters = v);
            f.toggle(Tr.t("Save the picture as a separate JPG"), null, () -> o.writeThumb, v -> o.writeThumb = v);
            f.toggle(Tr.t("Save the description as a text file"), null, () -> o.writeDesc, v -> o.writeDesc = v);
            f.toggle(Tr.t("Save all details as a JSON file"), null, () -> o.writeInfo, v -> o.writeInfo = v);
        });
        String[] sbL = {"Off", "Mark as chapters", "Cut out"}, sbV = {"Off", "Mark", "Remove"};
        group("sponsor", R.drawable.ic_bookmark, Tr.t("Sponsors and chapters"), () -> list(Tr.t("Off"), !o.sponsor.equals("Off"), Tr.t("sponsors ") + (o.sponsor.equals("Mark") ? Tr.t("marked") : Tr.t("cut out")), o.splitChapters, Tr.t("one file per chapter")), f -> {
            f.select(Tr.t("Sponsored parts on YouTube"), sbL, sbV, () -> o.sponsor, v -> o.sponsor = v);
            f.text(Tr.t("What counts"), Tr.t("SponsorBlock categories separated by commas: sponsor, selfpromo, interaction, intro, outro, preview, music_offtopic, filler."), "sponsor,selfpromo", Tr.t("None"), Sheet.CODE, () -> o.sbCats, v -> o.sbCats = v);
            f.toggle(Tr.t("One file per chapter"), Tr.t("Good for albums and long mixes"), () -> o.splitChapters, v -> o.splitChapters = v);
        });
        group("clip", R.drawable.ic_scissors, Tr.t("Download only a clip"), () -> o.section ? Tr.t("From ") + o.secStart + Tr.t(" to ") + o.secEnd : Tr.t("Off"), f -> {
            f.toggle(Tr.t("Download only a part"), null, () -> o.section, v -> o.section = v);
            f.text(Tr.t("Start"), Tr.t("Hours, minutes and seconds."), "00:01:30", Tr.t("Beginning"), Sheet.CODE, () -> o.secStart, v -> o.secStart = v);
            f.text(Tr.t("End"), Tr.t("Hours, minutes and seconds, or inf for the end of the video."), "00:02:45", Tr.t("End of video"), Sheet.CODE, () -> o.secEnd, v -> o.secEnd = v);
            f.toggle(Tr.t("Cut exactly on time"), Tr.t("Slower, because the video around the cuts is re-encoded"), () -> o.forceKeyframes, v -> o.forceKeyframes = v);
        });

        cluster();
        group("network", R.drawable.ic_gauge, Tr.t("Speed and network"), () -> (mgr.maxParallel == 1 ? Tr.t("One at a time") : mgr.maxParallel + Tr.t(" at once")) + (o.rateLimit.isEmpty() ? "" : Tr.t(", limited to ") + o.rateLimit) + (o.proxy.isEmpty() ? "" : Tr.t(", proxy on")), f -> {
            f.number(Tr.t("Downloads at the same time"), null, 1, 8, () -> mgr.maxParallel, mgr::setMaxParallel);
            f.toggle(Tr.t("Start as soon as I add a link"), null, () -> mgr.autostart, v -> mgr.autostart = v);
            f.number(Tr.t("Connections per download"), Tr.t("More can be faster"), 1, 32, () -> o.fragThreads, v -> o.fragThreads = v);
            f.number(Tr.t("Retries"), null, 0, 100, () -> o.retries, v -> o.retries = v);
            f.text(Tr.t("Speed limit"), Tr.t("For each download. Use K or M, for example 500K or 2M."), "2M", Tr.t("None"), Sheet.CODE, () -> o.rateLimit, v -> o.rateLimit = v);
            f.number(Tr.t("Pause between playlist items"), Tr.t("In seconds"), 0, 600, () -> o.sleep, v -> o.sleep = v);
            f.text("Proxy", Tr.t("Routes downloads through another address, for example to reach videos blocked in your country."), "socks5://host:port", Tr.t("None"), URL_TYPE, () -> o.proxy, v -> o.proxy = v);
            f.text(Tr.t("Browser identity"), Tr.t("The User-Agent sent to websites."), "Mozilla/5.0 …", Tr.t("Default"), Sheet.CODE, () -> o.userAgent, v -> o.userAgent = v);
            cookiesRow = new ValueRow(this, 0, Tr.t("Cookies file"), o.cookiesPath.isEmpty() ? Tr.t("None") : Tr.t("Loaded"), () -> {
                Sheet s = new Sheet(this).title(Tr.t("Cookies file")).message(Tr.t("Used for sites without a saved login."));
                s.item(R.drawable.ic_file_text, Tr.t("Choose a cookies.txt file"), null, () -> pick(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_COOKIES));
                if (!o.cookiesPath.isEmpty()) s.item(R.drawable.ic_trash_2, Tr.t("Stop using it"), null, Ui.RED, false, () -> {
                    o.cookiesPath = "";
                    cookiesRow.set(Tr.t("None"));
                });
                s.show();
            });
            f.add(cookiesRow);
            f.toggle(Tr.t("Ignore certificate errors"), Tr.t("Less secure. Only for sites you trust."), () -> o.noCheckCert, v -> o.noCheckCert = v);
        });
        android.content.SharedPreferences work = getSharedPreferences("work", MODE_PRIVATE);
        group("work", R.drawable.ic_shrink, Tr.t("Compressing and visuals"), () -> work.getBoolean("black", true) ? Tr.t("Black screen after 90 seconds") : Tr.t("The screen stays on"), f -> {
            f.toggle(Tr.t("Black screen during long jobs"), Tr.t("Phones slow down when the screen is off. This keeps it on, but black, 90 seconds after the last touch."), () -> work.getBoolean("black", true), v -> work.edit().putBoolean("black", v).apply());
            f.note(Tr.t("While a video is being made, tap it in the library to pause it, slow it down so the phone stays cool, or stop it and continue later."));
        });
        int[] ai = {getSharedPreferences("look", MODE_PRIVATE).getInt("accent", 0)};
        group("look", R.drawable.ic_palette, Tr.t("Accent color"), () -> Tr.t(Ui.ACCENT_NAMES[ai[0]]), f -> f.add(swatches(ai[0])));
        group("advanced", R.drawable.ic_terminal, Tr.t("Advanced"), () -> o.extraArgs.isEmpty() ? Tr.t("Command line") : o.extraArgs, f -> {
            f.text(Tr.t("Extra yt-dlp arguments"), Tr.t("Added to every download."), "--match-filter \"duration>60\"", Tr.t("None"), Sheet.CODE, () -> o.extraArgs, v -> o.extraArgs = v);
            f.action(R.drawable.ic_terminal, Tr.t("Show the yt-dlp command"), null, () -> Sheet.log(this, Tr.t("Command for these options"), ArgsBuilder.preview(o, new File("/…/work"), "URL")));
            f.action(R.drawable.ic_undo_2, Tr.t("Reset all options"), Tr.t("Logins and downloads are kept"), () -> Sheet.confirm(this, Tr.t("Reset all options?"), Tr.t("Every option goes back to how it was when you installed the app."), Tr.t("Reset"), () -> {
                mgr.opts = new Opts();
                mgr.saveOpts();
                recreate();
            }));
        });
        group("about", R.drawable.ic_info, Tr.t("Updates and about"), () -> mgr.engineReady ? "yt-dlp " + mgr.ytdlpVersion.replace("yt-dlp ", "") : Tr.t("Starting"), f -> {
            TextView[][] t = new TextView[1][];
            boolean[] busy = {false};
            t[0] = f.action(R.drawable.ic_refresh_cw, Tr.t("Update yt-dlp"), Tr.t("Try this first when downloads start failing"), () -> {
                if (busy[0]) return;
                busy[0] = true;
                t[0][1].setText(Tr.t("Updating"));
                mgr.updateYtdlp(msg -> {
                    busy[0] = false;
                    t[0][1].setText(msg);
                    if (openGroup != null) openGroup.sync();
                });
            });
            f.action(R.drawable.ic_file_text, Tr.t("Licenses"), null, this::licences);
            String v = "";
            try {
                v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            } catch (Exception ignored) {
            }
            f.note("Reeldeck " + v + Tr.t(". Everything runs on this phone: downloads with yt-dlp, conversions with FFmpeg, visuals and compression with the phone's own graphics and video chips."));
        });
        if (openGroup != null) scroll.post(() -> scroll.scrollTo(0, Math.max(0, openGroup.top() - dp(8))));
        return scroll;
    }

    static final String[] RATE_L = {"Original", "48 kHz", "44.1 kHz", "32 kHz", "22.05 kHz"}, RATE_V = {"Original", "48000", "44100", "32000", "22050"};
    static final String[] SPEED_L = {"Fastest, larger file", "Superfast", "Very fast", "Faster", "Fast", "Medium", "Slow", "Slower", "Slowest, smaller file"},
            SPEED_V = {"ultrafast", "superfast", "veryfast", "faster", "fast", "medium", "slow", "slower", "veryslow"};

    private View swatches(int sel) {
        LinearLayout r = Ui.row(this);
        r.setPadding(dp(8), dp(12), dp(8), dp(14));
        for (int i = 0; i < Ui.ACCENTS.length; i++) {
            int n = i;
            LinearLayout cell = Ui.column(this);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout dot = new FrameLayout(this);
            dot.setBackground(Ui.round(this, Ui.ACCENTS[i], 22));
            if (i == sel) dot.addView(Ui.icon(this, R.drawable.ic_check, Ui.ON_ACCENT, 22), new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
            cell.addView(dot, Ui.lp(dp(44), dp(44)));
            TextView t = Ui.text(this, Tr.t(Ui.ACCENT_NAMES[i]), 13, i == sel ? Ui.FG : Ui.MUTED, i == sel);
            t.setPadding(0, dp(7), 0, 0);
            cell.addView(t, Ui.lp(Ui.WRAP, Ui.WRAP));
            cell.setSelected(i == sel);
            Ui.press(cell);
            cell.setOnClickListener(v -> {
                if (n == sel) return;
                Ui.tick(v);
                Ui.setAccent(this, n);
                recreate();
            });
            r.addView(cell, Ui.lp(0, Ui.WRAP, 1));
        }
        return r;
    }

    private void licences() {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(getAssets().open("licenses.txt")))) {
            String l;
            while ((l = r.readLine()) != null) sb.append(l).append('\n');
        } catch (IOException e) {
            sb.append(Tr.t("Couldn't open the license file"));
        }
        Sheet s = new Sheet(this).title(Tr.t("Licenses"));
        TextView t = Ui.text(this, sb.toString().trim(), 13, Ui.MUTED, false);
        t.setLineSpacing(0, 1.35f);
        s.add(t).show();
    }

    // ───────────────────────────────────────────── website logins
    private View loginRow(Site s) {
        LinearLayout r = Ui.row(this);
        r.setPadding(dp(16), dp(8), dp(10), dp(8));
        LinearLayout col = Ui.column(this);
        col.addView(Ui.text(this, s.name, 15, Ui.FG, true));
        String when = java.text.DateFormat.getDateInstance().format(new java.util.Date(Accounts.file(this, s).lastModified()));
        TextView t = Ui.text(this, Tr.t("Signed in on ") + when, 13, Ui.MUTED, false);
        t.setPadding(0, dp(3), 0, 0);
        col.addView(t);
        r.addView(col, Ui.lp(0, Ui.WRAP, 1));
        Btn out = new Btn(this, Tr.t("Sign out"), 0, Btn.TONAL).small();
        out.setOnClickListener(v -> {
            Accounts.signOut(this, s);
            refreshLogins.run();
            say(Tr.t("Signed out of ") + s.name);
        });
        r.addView(out);
        return r;
    }

    private void pickSite() {
        Sheet s = new Sheet(this).title(Tr.t("Sign in to"));
        for (Site k : Site.KNOWN) s.item(0, k.name, null, () -> startActivityForResult(LoginActivity.intent(this, k, false), REQ_LOGIN));
        s.divider();
        s.item(R.drawable.ic_globe, Tr.t("Another website"), null, () -> Sheet.input(this, Tr.t("Website address"), null, "example.com", "", URL_TYPE, Tr.t("Open sign-in page"), v -> {
            String u = v.contains("://") ? v : "https://" + v;
            Site w = Site.of(u);
            if (w == null || !w.key.contains(".")) say(Tr.t("That doesn't look like a website address"));
            else startActivityForResult(LoginActivity.intent(this, w, false), REQ_LOGIN);
        }));
        s.show();
    }

    // ───────────────────────────────────────────── folder & files
    private void folderSheet() {
        Sheet s = new Sheet(this).title(Tr.t("Save to")).message(Storage.label(mgr.destUri));
        s.item(R.drawable.ic_folder_open, Tr.t("Choose another folder"), Tr.t("On this phone or an SD card"), () -> pick(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), REQ_TREE));
        if (!mgr.destUri.isEmpty()) s.item(R.drawable.ic_undo_2, Tr.t("Use the default folder"), "Download/" + Storage.DEFAULT_SUBDIR, () -> setDest(""));
        s.show();
    }

    private void setDest(String uri) {
        mgr.setDest(uri);
        if (destRow != null) destRow.set(Storage.label(uri));
        if (openGroup != null) openGroup.sync();
    }

    private void pick(Intent i, int req) {
        try {
            startActivityForResult(i, req);
        } catch (android.content.ActivityNotFoundException e) {
            say(Tr.t("This phone has no file picker"));
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_LOGIN) {
            refreshLogins.run();
            String key = res == RESULT_OK && data != null ? data.getStringExtra(LoginActivity.EXTRA_SITE) : null;
            if (key != null) {
                int n = mgr.retryAfterLogin(Site.byKey(key));
                say(Tr.t("Signed in to ") + Site.byKey(key).name + (n > 0 ? Tr.t(". Retrying ") + n + (n == 1 ? " download." : Tr.t(" downloads.")) : ""));
            }
            return;
        }
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (req == REQ_TREE) {
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (SecurityException ignored) {
            }
            setDest(uri.toString());
        } else if (req == REQ_COOKIES) {
            try {
                File f = Storage.importFile(this, uri, "cookies.txt");
                o.cookiesPath = f.getAbsolutePath();
                if (cookiesRow != null) cookiesRow.set(Tr.t("Loaded"));
                say(Tr.t("Cookies loaded"));
            } catch (Exception e) {
                say(Tr.t("Couldn't read that file: ") + e.getMessage());
            }
        }
    }
}
