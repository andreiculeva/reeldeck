package io.github.andreiculeva.reeldeck;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import io.github.andreiculeva.reeldeck.visual.media.Exports;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Home: paste a link, choose what you want, watch it arrive. */
public final class MainActivity extends OptionsHost implements DownloadManager.Listener {
    private static final int REQ_TREE = 11, REQ_LOGIN = 12;
    private static final String P = "io.github.andreiculeva.reeldeck.";
    /** Open a section, make videos smaller, or make a music video. Used inside the app and by its notifications. */
    static final String ACTION_OPEN = P + "OPEN", ACTION_COMPRESS = P + "COMPRESS", ACTION_VISUALS = P + "VISUALS";
    static final String EXTRA_TAB = "tab", EXTRA_URIS = "uris", EXTRA_URI = "uri";
    private static final String[] KEYS = {"download", "edit", "visuals", "stickers", "library"};

    private DownloadManager mgr;
    private EditText urlBox;
    private ImageView urlEnd, runAll, engineIcon;
    private TextView queueTitle, queueInfo, engineText;
    private View headLine, engineRow, engineSpin, queueHead, emptyView;
    private Segmented modes;
    private ValueRow quality, dest;
    private Btn go, parallel;
    private boolean resumed;
    private int accentShown;
    private Sheet problemDlg;
    private String inspectAfterLogin;
    /** Taken off the list, but only really removed once the Undo message has gone. */
    private final Set<String> hidden = new HashSet<>();
    private final JobAdapter adapter = new JobAdapter();

    static final String[] QUALITY_LABELS = {"Best", "2160p (4K)", "1440p", "1080p", "720p", "480p", "360p", "240p", "144p"};
    static final String[] QUALITY_VALUES = {"Best", "2160p", "1440p", "1080p", "720p", "480p", "360p", "240p", "144p"};
    static final String[] AUDIO_LABELS = {"MP3", "M4A (AAC)", "Opus", "FLAC (lossless)", "WAV", "Vorbis (OGG)", "ALAC", "AAC", "Original (no conversion)"};
    static final String[] AUDIO_VALUES = {"mp3", "m4a", "opus", "flac", "wav", "vorbis", "alac", "aac", "best"};
    private static final String[] MODES = {"video", "audio", "videoonly"};

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        mgr = DownloadManager.get(this);
        accentShown = Ui.ACCENT;
        setContentView(shell(buildUi()));
        tab(b == null ? 0 : b.getInt("tab"));
        if (b != null) urlBox.setText(b.getString("url", ""));
        askPermissions();
        if (b == null) handleIntent(getIntent());
    }

    /** Turned, unfolded, or its window made larger: everything is laid out anew, and whoever is using it stays where they were. */
    @Override
    public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        if (!resized(c)) return;
        Shell was = shell;
        String url = urlBox.getText().toString();
        boolean typing = urlBox.hasFocus();
        int at = tab;
        Snack.flush();
        if (resumed) was.pause();
        was.destroy();
        setContentView(shell(buildUi()));
        shell.getLibrary().like(was.getLibrary());
        tab(at);
        urlBox.setText(url);
        urlBox.setSelection(url.length());
        if (typing) urlBox.requestFocus();
        syncControls();
        onChanged();
        if (resumed) shell.resume();
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putInt("tab", tab);
        b.putString("url", urlBox.getText().toString());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent.getAction() != null && !intent.getAction().equals(Intent.ACTION_MAIN)) Sheet.closeAll(this);
        handleIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (accentShown != Ui.ACCENT) {
            recreate();
            return;
        }
        resumed = true;
        mgr.addListener(this);
        syncControls();
        onChanged();
        if (tab == Shell.STICKERS) stickers.refresh();
        if (tab == Shell.EDIT) studio.refresh();
        shell.resume();
    }

    // ───────────────────────────────────────────── the sections
    private View tabs;
    private final View[] pages = new View[5];
    private StickerHome stickers;
    private EditorHome studio;
    private Shell shell;
    private final View[] tabBtn = new View[5];
    private int tab;

    /** Every section, with a bar at the bottom to switch between them. */
    private View shell(View home) {
        android.widget.FrameLayout all = new android.widget.FrameLayout(this);
        stickers = new StickerHome(this);
        studio = new EditorHome(this);
        shell = new Shell(this);
        pages[0] = home;
        pages[Shell.EDIT] = titled(Tr.t("Edit"), studio);
        pages[Shell.VISUALS] = titled(Tr.t("Visuals"), shell.getVisuals());
        pages[Shell.STICKERS] = titled(Tr.t("Stickers"), stickers);
        pages[Shell.LIBRARY] = titled(Tr.t("Library"), shell.getLibrary());
        for (View v : pages) all.addView(v);
        LinearLayout nav = Ui.row(this);
        boolean rail = Ui.rail(this);
        nav.setBackgroundColor(Ui.SURFACE);
        if (rail) nav.setOrientation(LinearLayout.VERTICAL);
        nav.setGravity(rail ? Gravity.CENTER_HORIZONTAL : Gravity.CENTER);
        if (rail) nav.setPadding(0, dp(8), 0, dp(8));
        else nav.setPadding(dp(6), dp(7), dp(6), dp(7));
        String[] names = Tr.all("Download", Tr.t("Edit"), Tr.t("Visuals"), Tr.t("Stickers"), Tr.t("Library"));
        int[] icons = {R.drawable.ic_download, R.drawable.ic_scissors, R.drawable.ic_audio_waveform, R.drawable.ic_sticker, R.drawable.ic_library};
        for (int i = 0; i < 5; i++) {
            int n = i;
            LinearLayout t = Ui.column(this);
            t.setGravity(Gravity.CENTER);
            t.addView(Ui.icon(this, icons[i], Ui.MUTED, 23));
            TextView l = Ui.text(this, names[i], 12, Ui.MUTED, true);
            l.setPadding(0, dp(5), 0, 0);
            l.setSingleLine(true);
            t.addView(l, Ui.lp(Ui.WRAP, Ui.WRAP));
            t.setContentDescription(Tr.f("%s tab", names[i]));
            Ui.press(t);
            t.setOnClickListener(v -> {
                Ui.tick(v);
                tab(n);
            });
            tabBtn[i] = t;
            nav.addView(t, rail ? Ui.margins(Ui.lp(dp(76), dp(58)), this, 0, 0, 0, getResources().getConfiguration().screenHeightDp < 480 ? 2 : 10) : Ui.lp(0, dp(50), 1));
        }
        LinearLayout root = Ui.column(this);
        if (rail) {
            root.setOrientation(LinearLayout.HORIZONTAL);
            root.setBackgroundColor(Ui.BG);
            android.widget.ScrollView side = new android.widget.ScrollView(this);
            side.setBackgroundColor(Ui.SURFACE);
            side.setVerticalScrollBarEnabled(false);
            side.addView(nav);
            root.addView(side, Ui.lp(dp(getResources().getConfiguration().screenWidthDp - Ui.pageWidth(this)), Ui.MATCH));
            LinearLayout page = Ui.column(this);
            page.addView(all, Ui.lp(Ui.MATCH, 0, 1));
            page.addView(shell.strip(), Ui.lp(Ui.MATCH, Ui.WRAP));
            root.addView(page, Ui.lp(0, Ui.MATCH, 1));
            return root;
        }
        root.setBackgroundColor(Ui.SURFACE);
        root.addView(all, Ui.lp(Ui.MATCH, 0, 1));
        LinearLayout foot = Ui.column(this);
        foot.addView(shell.strip(), Ui.lp(Ui.MATCH, Ui.WRAP));
        foot.addView(nav, Ui.lp(Ui.MATCH, Ui.WRAP));
        tabs = foot;
        root.addView(foot, Ui.lp(Ui.MATCH, Ui.WRAP));
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {              // the keyboard needs the room more
            boolean keys = getResources().getDisplayMetrics().heightPixels - (b - t) > dp(180) && urlBox.hasFocus();
            int want = keys ? View.GONE : View.VISIBLE;
            if (tabs.getVisibility() != want) v.post(() -> tabs.setVisibility(want));
        });
        return root;
    }

    /** How wide the content of a section may get. */
    static final int WIDEST = 1240;

    private View titled(String name, View page) {
        LinearLayout e = Ui.column(this);
        e.setBackgroundColor(Ui.BG);
        e.addView(titleBar(name, WIDEST));
        e.addView(page, Ui.lp(Ui.MATCH, 0, 1));
        return e;
    }

    private View titleBar(String name, int widest) {
        int side = Ui.side(this, widest);
        LinearLayout bar = Ui.row(this);
        bar.setPadding(side, dp(6), side - dp(12), dp(6));
        bar.setMinimumHeight(dp(58));
        bar.addView(Ui.text(this, name, 27, Ui.FG, true), Ui.lp(0, Ui.WRAP, 1));
        bar.addView(optionsButton());
        return bar;
    }

    /** The same button in the same place in every section. */
    private View optionsButton() {
        View v = Ui.iconButton(this, R.drawable.ic_sliders_horizontal, Tr.t("Options"));
        v.setOnClickListener(x -> startActivity(new Intent(this, SettingsActivity.class)));
        return v;
    }

    private void tab(int n) {
        boolean slide = tab != n;
        tab = n;
        if (n > 0) hideKeyboard();
        if (slide) Snack.flush();
        if (n == Shell.STICKERS) stickers.refresh();
        if (n == Shell.EDIT) studio.refresh();
        for (int i = 0; i < pages.length; i++) {
            boolean on = i == n;
            pages[i].setVisibility(on ? View.VISIBLE : View.GONE);
            tabBtn[i].setSelected(on);
            tabBtn[i].setBackground(Ui.ripple(this, on ? Ui.RAISED : 0, 14));
            LinearLayout t = (LinearLayout) tabBtn[i];
            ((ImageView) t.getChildAt(0)).setImageTintList(ColorStateList.valueOf(on ? Ui.ACCENT : Ui.MUTED));
            ((TextView) t.getChildAt(1)).setTextColor(on ? Ui.FG : Ui.MUTED);
        }
        shell.tab(n);
        pages[n].animate().cancel();
        pages[n].setAlpha(1);
        if (slide) {
            pages[n].setAlpha(.4f);
            pages[n].animate().alpha(1).setDuration(150).start();
        }
    }

    /** Switches to a section by its number or name. */
    void goTo(int n) {
        if (n != tab) tab(n);
    }

    void goTo(String key) {
        goTo(Math.max(0, indexOf(KEYS, key)));
    }

    @Override
    public void onBackPressed() {
        if (shell.back()) return;
        if (tab > 0) tab(0);
        else if (Exports.INSTANCE.getRunning() != null || mgr.hasWork()) moveTaskToBack(true);        // keeps the place while something is being made
        else super.onBackPressed();
    }

    @Override
    public void onUserInteraction() {
        super.onUserInteraction();
        if (shell != null) shell.stayAwake();
    }

    @Override
    protected void onDestroy() {
        shell.destroy();
        super.onDestroy();
    }

    @Override
    protected void onPause() {
        resumed = false;
        Snack.flush();
        shell.pause();
        mgr.removeListener(this);
        mgr.saveNow();
        super.onPause();
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    /** Files can be moved or deleted outside the app. */
    private boolean there(Job j) {
        List<String[]> outs;
        synchronized (j.outputs) {
            outs = new ArrayList<>(j.outputs);
        }
        for (String[] o : outs) {
            try (android.os.ParcelFileDescriptor fd = getContentResolver().openFileDescriptor(Uri.parse(o[1]), "r")) {
                if (fd != null) return true;
            } catch (Exception ignored) {
                // try the next one
            }
        }
        Sheet s = new Sheet(this).title(Tr.t("This file isn't there any more")).message(Tr.t("It was moved or deleted outside the app."));
        s.button(Tr.t("Download again"), R.drawable.ic_download, Btn.PRIMARY, () -> mgr.retry(j));
        s.button(Tr.t("Remove from the list"), 0, Btn.TONAL, () -> removeWithUndo(Collections.singletonList(j)));
        s.show();
        return false;
    }

    private void say(String s) {
        Snack.show(this, s);
    }

    // ───────────────────────────────────────────── layout
    private View buildUi() {
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.BG);

        boolean beside = Ui.beside(this);
        int widest = beside ? WIDEST : 680, side = Ui.side(this, widest);
        root.addView(titleBar(Tr.t("Download"), widest));
        headLine = Ui.line(this);
        headLine.setAlpha(0);
        root.addView(headLine);

        ListView list = new ListView(this);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setClipToPadding(false);
        list.setPadding(beside ? 0 : side - dp(20), 0, side - dp(20), dp(28));
        list.setVerticalScrollBarEnabled(false);
        View controls = buildControls();
        LinearLayout head = Ui.column(this);
        if (!beside) head.addView(controls);
        head.addView(buildQueueHead());
        list.addHeaderView(head, null, false);
        emptyView = Ui.empty(this, R.drawable.ic_download, Tr.t("Nothing downloaded yet"),
                Tr.t(beside ? "Paste a link on the left, or tap Share in YouTube, Instagram or your browser and pick Reeldeck." : "Paste a link above, or tap Share in YouTube, Instagram or your browser and pick Reeldeck."));
        if (!beside) list.addFooterView(emptyView, null, false);
        list.setAdapter(adapter);
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView v, int s) {
                if (s != SCROLL_STATE_IDLE) hideKeyboard();
            }

            @Override
            public void onScroll(AbsListView v, int first, int n, int total) {
                View c = v.getChildAt(0);
                headLine.setAlpha(first > 0 || (c != null && c.getTop() < 0) ? 1 : 0);
            }
        });
        if (!beside) {
            root.addView(list, Ui.lp(Ui.MATCH, 0, 1));
            return root;
        }
        // On its side: the link on the left, what is being downloaded on the right
        LinearLayout cols = Ui.row(this);
        cols.setGravity(Gravity.FILL_VERTICAL);
        android.widget.ScrollView left = new android.widget.ScrollView(this);
        left.setVerticalScrollBarEnabled(false);
        left.setClipToPadding(false);
        controls.setPadding(side, dp(8), dp(20), dp(20));
        left.addView(controls);
        cols.addView(left, Ui.lp(side + dp(Math.max(300, Math.min(430, Ui.pageWidth(this) * .36f))), Ui.MATCH));
        android.widget.FrameLayout right = new android.widget.FrameLayout(this);
        right.addView(list);
        emptyView.setPadding(dp(48), 0, dp(48), dp(76));
        right.addView(emptyView, new android.widget.FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        cols.addView(right, Ui.lp(0, Ui.MATCH, 1));
        root.addView(cols, Ui.lp(Ui.MATCH, 0, 1));
        return root;
    }

    private View buildControls() {
        LinearLayout top = Ui.column(this);
        top.setPadding(dp(20), dp(8), dp(20), 0);

        // engine status: only there while it has something to say
        LinearLayout er = Ui.row(this);
        ProgressBar sp = new ProgressBar(this);
        sp.setIndeterminateTintList(ColorStateList.valueOf(Ui.ACCENT));
        engineSpin = sp;
        er.addView(sp, Ui.margins(Ui.lp(dp(18), dp(18)), this, 0, 0, 10, 0));
        engineIcon = Ui.icon(this, R.drawable.ic_wifi_off, Ui.ACCENT, 20);
        ((LinearLayout.LayoutParams) engineIcon.getLayoutParams()).setMarginEnd(dp(10));
        er.addView(engineIcon);
        engineText = Ui.text(this, "", 14, Ui.MUTED, false);
        er.addView(engineText, Ui.lp(0, Ui.WRAP, 1));
        engineRow = er;
        top.addView(er, Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), this, 0, 0, 0, 12));

        // link field
        LinearLayout field = Ui.row(this);
        field.setBackground(Ui.round(this, Ui.SURFACE, 14, Ui.LINE));
        field.setPadding(dp(16), 0, dp(4), 0);
        field.addView(Ui.icon(this, R.drawable.ic_link, Ui.MUTED, 20));
        urlBox = Ui.edit(this, Tr.t("Paste a link or search YouTube"), true);
        urlBox.setBackground(null);
        urlBox.setPadding(dp(12), dp(15), dp(4), dp(15));
        urlBox.setOnFocusChangeListener((v, f) -> field.setBackground(Ui.round(this, Ui.SURFACE, 14, f ? Ui.ACCENT : Ui.LINE)));
        field.addView(urlBox, Ui.lp(0, Ui.WRAP, 1));
        urlEnd = Ui.iconButton(this, R.drawable.ic_x, Tr.t("Clear"));
        urlEnd.setOnClickListener(v -> urlBox.setText(""));
        field.addView(urlEnd);
        urlBox.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                syncGo();
            }
        });
        top.addView(field, Ui.lp(Ui.MATCH, Ui.WRAP));

        modes = new Segmented(this, new int[]{R.drawable.ic_film, R.drawable.ic_music, R.drawable.ic_volume_x},
                new String[]{"Video", "Audio", "No sound"}, 0, i -> {
            mgr.opts.mode = MODES[i];
            mgr.saveOpts();
            syncControls();
        });
        top.addView(modes, Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), this, 0, 10, 0, 0));

        quality = new ValueRow(this, 0, Tr.t("Quality"), "", this::pickQuality);
        dest = new ValueRow(this, 0, Tr.t("Save to"), "", this::folderSheet);
        top.addView(ValueRow.group(this, quality, dest), Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), this, 0, 10, 0, 0));

        LinearLayout acts = Ui.row(this);
        go = new Btn(this, Tr.t("Paste link"), R.drawable.ic_clipboard_paste, Btn.PRIMARY);
        go.setOnClickListener(v -> {
            if (urlBox.getText().toString().trim().isEmpty()) paste();
            else addFromBox();
        });
        acts.addView(go, Ui.lp(0, dp(52), 1));
        Btn pick = new Btn(this, Tr.t("Formats"), R.drawable.ic_list_filter, Btn.TONAL);
        Ui.describe(pick, Tr.t("See every format this link offers"));
        pick.setOnClickListener(v -> inspect());
        acts.addView(pick, Ui.margins(Ui.lp(Ui.WRAP, dp(52)), this, 10, 0, 0, 0));
        top.addView(acts, Ui.margins(Ui.lp(Ui.MATCH, Ui.WRAP), this, 0, 12, 0, 0));
        return top;
    }

    private View buildQueueHead() {
        LinearLayout qh = Ui.row(this);
        qh.setPadding(dp(20), dp(Ui.beside(this) ? 4 : 24), dp(20), dp(4));
        LinearLayout qt = Ui.column(this);
        queueTitle = Ui.text(this, Tr.t("Queue"), 18, Ui.FG, true);
        qt.addView(queueTitle);
        queueInfo = Ui.text(this, "", 13.5f, Ui.MUTED, false);
        queueInfo.setPadding(0, dp(3), 0, 0);
        qt.addView(queueInfo);
        qh.addView(qt, Ui.lp(0, Ui.WRAP, 1));
        parallel = new Btn(this, "", R.drawable.ic_layers, Btn.TONAL).small();
        Ui.describe(parallel, Tr.t("How many download at the same time"));
        parallel.setOnClickListener(v -> pickParallel());
        qh.addView(parallel);
        runAll = Ui.iconButton(this, R.drawable.ic_pause, Tr.t("Pause all"));
        qh.addView(runAll);
        View more = Ui.iconButton(this, R.drawable.ic_ellipsis_vertical, Tr.t("Queue actions"));
        more.setOnClickListener(v -> queueSheet());
        LinearLayout.LayoutParams mp = Ui.lp(dp(46), dp(46));
        mp.setMarginEnd(-dp(12));
        qh.addView(more, mp);
        queueHead = qh;
        LinearLayout box = Ui.column(this);
        box.addView(qh);
        return box;
    }

    private void hideKeyboard() {
        InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(urlBox.getWindowToken(), 0);
        urlBox.clearFocus();
    }

    // ───────────────────────────────────────────── controls
    private void syncControls() {
        Opts o = mgr.opts;
        modes.set(indexOf(MODES, o.mode), false);
        boolean audio = o.mode.equals("audio");
        String q = audio ? Tr.t(AUDIO_LABELS[Math.max(0, indexOf(AUDIO_VALUES, o.audioFormat))])
                : o.mode.equals("custom") ? Tr.t("Custom format") : Tr.t(QUALITY_LABELS[Math.max(0, indexOf(QUALITY_VALUES, o.quality))]);
        if (!audio && !o.mode.equals("custom") && o.mode.equals("video"))
            q += ", " + (o.container.equals("Auto") ? o.merge : o.container).toUpperCase(Locale.ROOT);
        quality.set(q);
        dest.set(Storage.label(mgr.destUri));
        parallel.setText(mgr.maxParallel + Tr.t(" at once"));
        syncGo();
    }

    private void syncGo() {
        String s = urlBox.getText().toString().trim();
        int n = Fmt.urls(s).size();
        urlEnd.setVisibility(s.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        go.setText(s.isEmpty() ? Tr.t("Paste link") : n > 1 ? Tr.t("Download ") + n + Tr.t(" links") : Tr.t("Download"));
        go.setIcon(s.isEmpty() ? R.drawable.ic_clipboard_paste : R.drawable.ic_download);
    }

    private void options(String group) {
        startActivity(new Intent(this, SettingsActivity.class).putExtra(SettingsActivity.EXTRA_GROUP, group));
    }

    private void pickQuality() {
        Opts o = mgr.opts;
        if (o.mode.equals("custom")) {
            options("video");
            return;
        }
        boolean audio = o.mode.equals("audio");
        String[] v = audio ? AUDIO_VALUES : QUALITY_VALUES;
        Sheet.choose(this, audio ? Tr.t("Audio format") : Tr.t("Highest quality"), Tr.all(audio ? AUDIO_LABELS : QUALITY_LABELS), null,
                Math.max(0, indexOf(v, audio ? o.audioFormat : o.quality)), i -> {
                    if (audio) o.audioFormat = v[i];
                    else o.quality = v[i];
                    mgr.saveOpts();
                    syncControls();
                });
    }

    private void folderSheet() {
        Sheet s = new Sheet(this).title(Tr.t("Save to")).message(Storage.label(mgr.destUri));
        s.item(R.drawable.ic_folder_open, Tr.t("Choose another folder"), Tr.t("On this phone or an SD card"), this::pickFolder);
        if (!mgr.destUri.isEmpty()) s.item(R.drawable.ic_undo_2, Tr.t("Use the default folder"), "Download/" + Storage.DEFAULT_SUBDIR, () -> {
            mgr.setDest("");
            syncControls();
        });
        s.show();
    }

    private void pickParallel() {
        String[] n = new String[8];
        for (int i = 0; i < 8; i++) n[i] = i == 0 ? Tr.t("One at a time") : (i + 1) + Tr.t(" at once");
        Sheet.choose(this, Tr.t("Downloads at the same time"), n, null, mgr.maxParallel - 1, i -> {
            mgr.setMaxParallel(i + 1);
            syncControls();
        });
    }

    private void queueSheet() {
        List<Job> l = visible();
        int failed = 0, done = 0;
        for (Job j : l) {
            if (j.status == Job.St.ERROR) failed++;
            if (j.isDone() || j.status == Job.St.CANCELLED) done++;
        }
        Sheet s = new Sheet(this).title(Tr.t("Queue"));
        if (failed > 0) s.item(R.drawable.ic_rotate_cw, Tr.t("Retry ") + failed + Tr.t(" failed"), null, () -> {
            for (Job j : mgr.snapshot()) if (j.status == Job.St.ERROR) mgr.retry(j);
        });
        if (done > 0) s.item(R.drawable.ic_list_checks, Tr.t("Clear finished"), Tr.t("Saved files stay on your phone"), () -> {
            List<Job> gone = new ArrayList<>();
            for (Job j : visible()) if (j.isDone() || j.status == Job.St.CANCELLED) gone.add(j);
            removeWithUndo(gone);
        });
        s.item(R.drawable.ic_layers, Tr.t("Downloads at the same time"), mgr.maxParallel == 1 ? Tr.t("One") : mgr.maxParallel + Tr.t(" at once"), this::pickParallel);
        s.show();
    }

    static int indexOf(String[] a, String v) {
        for (int i = 0; i < a.length; i++) if (a[i].equals(v)) return i;
        return -1;
    }

    private List<Job> visible() {
        // running first, then waiting in their order, then everything else with the newest on top
        List<Job> l = new ArrayList<>(), next = new ArrayList<>(), rest = new ArrayList<>();
        for (Job j : mgr.snapshot()) if (!hidden.contains(j.id)) (j.isActive() ? l : j.status == Job.St.QUEUED ? next : rest).add(j);
        Collections.reverse(rest);
        l.addAll(next);
        l.addAll(rest);
        return l;
    }

    private void removeWithUndo(List<Job> gone) {
        if (gone.isEmpty()) return;
        Snack.flush();
        for (Job j : gone) {
            hidden.add(j.id);
            if (j.isActive() || j.status == Job.St.QUEUED) mgr.pause(j);
        }
        onChanged();
        Runnable undo = () -> {
            for (Job j : gone) hidden.remove(j.id);
            onChanged();
        };
        Snack.show(this, gone.size() == 1 ? Tr.t("Removed from the list") : Tr.t("Removed ") + gone.size() + Tr.t(" items"), Tr.t("Undo"), undo, () -> {
            for (Job j : gone) {
                hidden.remove(j.id);
                Thumbs.forget(this, j);
                mgr.remove(j);
            }
        });
    }

    @Override
    public void onChanged() {
        if (resumed) shell.changed();
        List<Job> list = visible();
        adapter.set(list);
        int active = 0, queued = 0, paused = 0, failed = 0;
        double speed = 0;
        for (Job j : list) {
            if (j.isActive()) {
                active++;
                speed += j.speed;
            } else if (j.status == Job.St.QUEUED) queued++;
            else if (j.status == Job.St.PAUSED) paused++;
            else if (j.status == Job.St.ERROR) failed++;
        }
        List<String> parts = new ArrayList<>();
        if (active > 0) parts.add(active + Tr.t(" downloading"));
        if (queued > 0) parts.add(queued + Tr.t(" waiting"));
        if (paused > 0) parts.add(paused + Tr.t(" paused"));
        if (speed > 0) parts.add(Fmt.size(speed).replace(' ', '\u00a0') + "/s");
        else if (failed > 0) parts.add(failed + Tr.t(" failed"));
        queueInfo.setText(parts.isEmpty() ? list.size() + (list.size() == 1 ? Tr.t(" item") : Tr.t(" items")) : TextUtils.join(", ", parts));
        queueHead.setVisibility(list.isEmpty() ? View.GONE : View.VISIBLE);
        emptyView.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
        boolean running = active > 0;
        runAll.setVisibility(running || queued + paused > 0 ? View.VISIBLE : View.GONE);
        Ui.setIcon(runAll, running ? R.drawable.ic_pause : R.drawable.ic_play, Ui.FG);
        Ui.describe(runAll, running ? Tr.t("Pause all") : Tr.t("Start all"));
        runAll.setOnClickListener(v -> {
            Ui.tick(v);
            if (running) mgr.pauseAll();
            else mgr.startAll();
        });

        boolean offline = mgr.engineReady && !mgr.online;
        engineRow.setVisibility(mgr.engineReady && !offline ? View.GONE : View.VISIBLE);
        boolean bad = !mgr.engineError.isEmpty();
        engineSpin.setVisibility(bad || offline ? View.GONE : View.VISIBLE);
        engineIcon.setVisibility(bad || offline ? View.VISIBLE : View.GONE);
        Ui.setIcon(engineIcon, offline ? R.drawable.ic_wifi_off : R.drawable.ic_triangle_alert, offline ? Ui.ACCENT : Ui.RED);
        engineRow.setOnClickListener(bad ? v -> mgr.retryEngine() : null);
        engineRow.setClickable(bad);
        engineText.setText(offline ? Tr.t("You're offline. Downloads continue by themselves when you're back.") : bad ? mgr.engineError : Tr.t("Getting ready. The first start takes a few seconds."));
        engineText.setTextColor(bad ? Ui.RED : Ui.MUTED);
        promptLogin(list);
    }

    // ───────────────────────────────────────────── problems & sign-in
    private Problem problemOf(Job j) {
        return Problem.of(j.error, j.url, Accounts.signedIn(this, j.url));
    }

    /** Pops up once per site as soon as a download fails because it needs a login or password. */
    private void promptLogin(List<Job> list) {
        if (!resumed || isFinishing() || (problemDlg != null && problemDlg.isShowing())) return;
        for (Job j : list) {
            if (j.status != Job.St.ERROR || j.prompted) continue;
            j.prompted = true;
            Problem p = problemOf(j);
            if (p.kind != Problem.Kind.LOGIN && p.kind != Problem.Kind.PASSWORD) continue;
            Site s = Site.of(j.url);
            if (p.kind == Problem.Kind.LOGIN && s != null) for (Job k : list) {
                Site ks = Site.of(k.url);
                if (k.status == Job.St.ERROR && ks != null && ks.key.equals(s.key) && problemOf(k).kind == Problem.Kind.LOGIN) k.prompted = true;
            }
            showProblem(j);
            return;
        }
    }

    private void showProblem(Job j) {
        j.prompted = true;
        String log = j.logText();
        String tail = log.length() > 3000 ? "…" + log.substring(log.length() - 3000) : log;
        problemDlg = ProblemDialog.show(this, problemOf(j), j.url, j.shown(),
                j.error + "\n\n" + tail, new Fixes(j.url) {
                    @Override
                    public void retry() {
                        mgr.retry(j);
                    }

                    @Override
                    public void retryWithPassword(String password) {
                        j.videoPassword = password;
                        mgr.retry(j);
                    }

                    @Override
                    public void bestFormat() {
                        j.opts.formatOverride = "";
                        if (j.opts.mode.equals("custom")) j.opts.mode = "video";
                        mgr.retry(j);
                    }
                });
    }

    private void login(Site s, boolean importFile) {
        startActivityForResult(LoginActivity.intent(this, s, importFile), REQ_LOGIN);
    }

    /** Buttons that work the same for a queued download and for the format picker. */
    private abstract class Fixes implements ProblemDialog.Actions {
        private final String url;

        Fixes(String url) {
            this.url = url;
        }

        @Override
        public void signIn(Site s, boolean importFile) {
            login(s, importFile);
        }

        @Override
        public void updateAndRetry() {
            say(Tr.t("Updating yt-dlp"));
            mgr.updateYtdlp(msg -> {
                say(msg);
                if (!isFinishing()) retry();
            });
        }

        @Override
        public void openLink() {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            } catch (Exception e) {
                say(Tr.t("No browser found"));
            }
        }

        @Override
        public void options(String group) {
            MainActivity.this.options(group);
        }

        @Override
        public void pickFolder() {
            MainActivity.this.pickFolder();
        }
    }

    void inspectFailed(String url, String err) {
        problemDlg = ProblemDialog.show(this, Problem.of(err, url, Accounts.signedIn(this, url)), url, url, err, new Fixes(url) {
            @Override
            public void signIn(Site s, boolean importFile) {
                inspectAfterLogin = url;
                super.signIn(s, importFile);
            }

            @Override
            public void retry() {
                Inspect.show(MainActivity.this, url);
            }

            @Override
            public void retryWithPassword(String password) {
                if (mgr.add(Collections.singletonList(url), mgr.opts, null, password) > 0) say(Tr.t("Added to the queue"));
            }

            @Override
            public void bestFormat() {
                add(Collections.singletonList(url), mgr.opts, null);
            }
        });
    }

    // ───────────────────────────────────────────── adding
    private void paste() {
        ClipboardManager cm = getSystemService(ClipboardManager.class);
        ClipData cd = cm == null ? null : cm.getPrimaryClip();
        CharSequence t = cd == null || cd.getItemCount() == 0 ? null : cd.getItemAt(0).coerceToText(this);
        List<String> urls = Fmt.urls(t == null ? "" : t.toString());
        if (urls.isEmpty()) {
            say(Tr.t("No link copied yet. Copy one, then tap Paste link."));
            return;
        }
        urlBox.setText(TextUtils.join("\n", urls));
        urlBox.setSelection(urlBox.getText().length());
    }

    /** Links in the box, or a YouTube search when it's just words. */
    private List<String> typed() {
        String s = urlBox.getText().toString().trim();
        List<String> urls = Fmt.urls(s);
        if (urls.isEmpty() && !s.isEmpty() && !s.contains("\n")) urls = Collections.singletonList("ytsearch1:" + s);
        return urls;
    }

    private void addFromBox() {
        List<String> urls = typed();
        if (urls.isEmpty()) return;
        hideKeyboard();
        add(urls, mgr.opts, null);
        urlBox.setText("");
    }

    private void add(List<String> urls, Opts o, String title) {
        int n = mgr.add(urls, o, title);
        if (n == 0) say(Tr.t("Already in the queue"));
        else if (!mgr.autostart) Snack.show(this, n == 1 ? Tr.t("Added to the queue") : Tr.t("Added ") + n + Tr.t(" items"), Tr.t("Start"), mgr::startAll, null);
        else if (n > 1) say(Tr.t("Added ") + n + Tr.t(" items"));
        onChanged();
    }

    private void handleIntent(Intent in) {
        String what = in == null ? null : in.getAction();
        if (what == null) return;
        setIntent(new Intent(this, MainActivity.class));
        if (what.equals(ACTION_OPEN)) goTo(in.getStringExtra(EXTRA_TAB));
        else if (what.equals(ACTION_COMPRESS)) {
            ArrayList<String> l = in.getStringArrayListExtra(EXTRA_URIS);
            if (l == null || l.isEmpty()) return;
            List<Uri> uris = new ArrayList<>();
            for (String u : l) uris.add(Uri.parse(u));
            goTo(Shell.LIBRARY);
            getWindow().getDecorView().post(() -> Go.compress(this, uris));
        } else if (what.equals(ACTION_VISUALS) && in.getStringExtra(EXTRA_URI) != null) {
            shell.getVisuals().load(Uri.parse(in.getStringExtra(EXTRA_URI)));
            goTo(Shell.VISUALS);
        }
        if (!what.equals(Intent.ACTION_SEND)) return;
        goTo(0);
        String subject = in.getStringExtra(Intent.EXTRA_SUBJECT);
        List<String> urls = Fmt.urls(in.getStringExtra(Intent.EXTRA_TEXT));
        if (urls.isEmpty()) {
            getWindow().getDecorView().post(() -> say(Tr.t("There was no link in what you shared")));
            return;
        }
        Opts video = mgr.opts.copy();
        if (video.mode.equals("audio") || video.mode.equals("custom")) video.mode = "video";
        Opts audio = mgr.opts.copy();
        audio.mode = "audio";
        String title = urls.size() == 1 ? subject : null;
        Site site = Site.of(urls.get(0));
        Sheet s = new Sheet(this).title(urls.size() > 1 ? Tr.t("Download ") + urls.size() + Tr.t(" links")
                : subject != null && !subject.isEmpty() ? subject : Tr.t("Download from ") + (site == null ? "link" : site.name));
        s.item(R.drawable.ic_film, "Video", video.summary(), () -> add(urls, video, title));
        s.item(R.drawable.ic_music, "Audio", audio.summary(), () -> add(urls, audio, title));
        if (urls.size() == 1) s.item(R.drawable.ic_list_filter, Tr.t("Choose a format"), Tr.t("See every quality this link offers"), () -> Inspect.show(this, urls.get(0)));
        s.item(R.drawable.ic_text_cursor_input, Tr.t("Just put the link in the box"), null, () -> urlBox.setText(TextUtils.join("\n", urls)));
        s.show();
    }

    private void inspect() {
        List<String> urls = typed();
        if (urls.isEmpty()) {
            say(Tr.t("Paste a link first"));
            return;
        }
        hideKeyboard();
        Inspect.show(this, urls.get(0));
    }

    void addFromInspect(List<String> urls, Opts o, String title) {
        add(urls, o, title);
        urlBox.setText("");
    }

    // ───────────────────────────────────────────── folder & permissions
    private void pickFolder() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(i, REQ_TREE);
        } catch (ActivityNotFoundException e) {
            say(Tr.t("This phone has no folder picker"));
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == Go.DELETE) {
            Go.answered();
            return;
        }
        if (req == VisualsHome.PICK) {
            if (res == RESULT_OK && data != null && data.getData() != null) shell.getVisuals().load(data.getData());
            return;
        }
        if (req == EditorHome.REQ_COMPRESS) {
            List<Uri> l = EditorHome.picked(res, data);
            if (!l.isEmpty()) Go.compress(this, l);
            return;
        }
        if (req == REQ_LOGIN) {
            String again = inspectAfterLogin;
            inspectAfterLogin = null;
            String key = res == RESULT_OK && data != null ? data.getStringExtra(LoginActivity.EXTRA_SITE) : null;
            if (key == null) return;
            Site s = Site.byKey(key);
            int n = mgr.retryAfterLogin(s);
            say(Tr.t("Signed in to ") + s.name + (n > 0 ? Tr.t(". Retrying ") + n + (n == 1 ? " download." : Tr.t(" downloads.")) : ""));
            if (again != null) Inspect.show(this, again);
            return;
        }
        if (req == StickerHome.REQ_IMPORT && res == RESULT_OK && data != null && data.getData() != null) {
            PackActivity.importPacks(this, java.util.Collections.singletonList(data.getData()), made -> {
                stickers.refresh();
                startActivity(new Intent(this, PackActivity.class).putExtra(PackActivity.EXTRA_PACK, made.get(0).id));
            });
            return;
        }
        if (req == REQ_TREE && res == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (SecurityException ignored) {
            }
            mgr.setDest(uri.toString());
            syncControls();
            say(Tr.t("Saving to ") + Storage.label(uri.toString()));
        }
    }

    private void askPermissions() {
        List<String> need = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.POST_NOTIFICATIONS);
        if (Build.VERSION.SDK_INT < 29 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), 1);
    }

    // ───────────────────────────────────────────── one item
    private void openOutput(Job j) {
        List<String[]> outs;
        synchronized (j.outputs) {
            outs = new ArrayList<>(j.outputs);
        }
        if (outs.isEmpty()) {
            say(Tr.t("There's no saved file for this item"));
            return;
        }
        if (!there(j)) return;
        if (outs.size() == 1) {
            view(outs.get(0));
            return;
        }
        String[] names = new String[outs.size()];
        for (int i = 0; i < names.length; i++) names[i] = outs.get(i)[0];
        Sheet.choose(this, Tr.t("Open a file"), names, null, -1, i -> view(outs.get(i)));
    }

    private void view(String[] out) {
        Go.open(this, Uri.parse(out[1]), out.length > 2 ? out[2] : "*/*");
    }

    /** The files this item left behind, in the form every other list uses. */
    private List<Media> files(Job j) {
        List<Media> l = new ArrayList<>();
        synchronized (j.outputs) {
            for (String[] o : j.outputs) l.add(new Media(Uri.parse(o[1]), o[0], o.length > 2 ? o[2] : Storage.mime(o[0]), 0, 0, 0, 0, 0));
        }
        return l;
    }

    private void shareOutput(Job j) {
        if (there(j)) Go.share(this, files(j));
    }

    private void more(Job j) {
        Sheet s = new Sheet(this);
        LinearLayout head = Ui.row(this);
        ThumbView tv = new ThumbView(this);
        tv.setArt(Thumbs.get(this, j, () -> {
        }), j.opts.mode.equals("audio") ? R.drawable.ic_music : R.drawable.ic_film);
        head.addView(tv, Ui.margins(Ui.lp(dp(84), dp(48)), this, 0, 0, 14, 0));
        LinearLayout col = Ui.column(this);
        TextView t = Ui.text(this, j.shown(), 16, Ui.FG, true);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(t);
        Site site = Site.of(j.url);
        TextView sub = Ui.text(this, (site == null ? "" : site.name + ", ") + j.opts.summary() + (j.size.isEmpty() ? "" : ", " + j.size), 13.5f, Ui.MUTED, false);
        sub.setPadding(0, dp(4), 0, 0);
        col.addView(sub);
        head.addView(col, Ui.lp(0, Ui.WRAP, 1));
        s.header(head);

        boolean files;
        synchronized (j.outputs) {
            files = !j.outputs.isEmpty();
        }
        if (files) {
            s.item(R.drawable.ic_square_play, Tr.t("Open"), null, () -> openOutput(j));
            s.item(R.drawable.ic_share_2, Tr.t("Share"), null, () -> shareOutput(j));
            s.divider();
            Go.offer(s, this, files(j));
            s.divider();
        }
        if (j.status == Job.St.ERROR || (j.status == Job.St.PARTIAL && !j.error.isEmpty()))
            s.item(R.drawable.ic_triangle_alert, Tr.t("What went wrong"), problemOf(j).title, () -> showProblem(j));
        if (site != null && !j.isActive() && !j.isDone())
            s.item(R.drawable.ic_log_in, Tr.t("Sign in to ") + site.name, Tr.t("For private or members-only content"), () -> login(site, false));
        if (j.isActive()) s.item(R.drawable.ic_pause, Tr.t("Pause"), null, () -> mgr.pause(j));
        if (j.status == Job.St.PAUSED || j.status == Job.St.CANCELLED) s.item(R.drawable.ic_play, Tr.t("Resume"), null, () -> mgr.resume(j));
        if (j.status == Job.St.QUEUED) s.item(R.drawable.ic_arrow_up_to_line, Tr.t("Download this next"), null, () -> mgr.moveToTop(j));
        if (!j.isActive() && j.status != Job.St.QUEUED && j.status != Job.St.PAUSED)
            s.item(R.drawable.ic_rotate_cw, j.isDone() ? Tr.t("Download again") : Tr.t("Try again"), null, () -> mgr.retry(j));
        if (!j.isActive() && !j.isDone()) s.item(R.drawable.ic_sliders_horizontal, Tr.t("Use my current options"), mgr.opts.summary(), () -> {
            j.opts = mgr.opts.copy();
            mgr.save();
            onChanged();
        });
        s.item(R.drawable.ic_copy, Tr.t("Copy link"), null, () -> Sheet.copy(this, j.url));
        s.item(R.drawable.ic_file_text, Tr.t("Show log"), null, () -> Sheet.log(this, Tr.t("Log"), j.logText() + (j.error.isEmpty() ? "" : "\n" + j.error)));
        if (j.isActive() || j.status == Job.St.QUEUED || j.status == Job.St.PAUSED) s.item(R.drawable.ic_circle_x, Tr.t("Cancel download"), null, () -> mgr.cancel(j));
        s.item(R.drawable.ic_trash_2, Tr.t("Remove from the list"), files ? Tr.t("The saved file stays on your phone") : null, Ui.RED, false,
                () -> removeWithUndo(Collections.singletonList(j)));
        s.show();
    }

    // ───────────────────────────────────────────── list
    private final class JobAdapter extends BaseAdapter {
        private List<Job> items = Collections.emptyList();

        void set(List<Job> l) {
            items = l;
            notifyDataSetChanged();
        }

        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public Object getItem(int i) {
            return items.get(i);
        }

        @Override
        public long getItemId(int i) {
            return items.get(i).id.hashCode();
        }

        @Override
        public boolean hasStableIds() {
            return true;
        }

        @Override
        public View getView(int pos, View v, ViewGroup parent) {
            Row h;
            if (v == null) {
                h = new Row();
                v = h.build();
            } else {
                h = (Row) v.getTag();
            }
            h.bind(items.get(pos));
            return v;
        }
    }

    private final class Row {
        ThumbView thumb;
        TextView title, status;
        ImageView mark, act;
        Btn fix;
        Job job;

        View build() {
            LinearLayout r = Ui.row(MainActivity.this);
            r.setPadding(dp(20), dp(9), dp(8), dp(9));
            r.setBackground(Ui.ripple(MainActivity.this, 0, 0));
            thumb = new ThumbView(MainActivity.this);
            LinearLayout.LayoutParams tp = Ui.lp(dp(112), dp(64));
            tp.gravity = Gravity.TOP;
            r.addView(thumb, tp);
            LinearLayout col = Ui.column(MainActivity.this);
            title = Ui.text(MainActivity.this, "", 15, Ui.FG, true);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(title);
            LinearLayout sr = Ui.row(MainActivity.this);
            sr.setPadding(0, dp(5), 0, 0);
            mark = Ui.icon(MainActivity.this, R.drawable.ic_check, Ui.GREEN, 15);
            ((LinearLayout.LayoutParams) mark.getLayoutParams()).setMarginEnd(dp(5));
            sr.addView(mark);
            status = Ui.text(MainActivity.this, "", 13.5f, Ui.MUTED, false);
            status.setMaxLines(2);
            status.setEllipsize(TextUtils.TruncateAt.END);
            sr.addView(status, Ui.lp(0, Ui.WRAP, 1));
            col.addView(sr);
            fix = new Btn(MainActivity.this, "", 0, Btn.TONAL).small();
            col.addView(fix, Ui.margins(Ui.lp(Ui.WRAP, Ui.WRAP), MainActivity.this, 0, 8, 0, 0));
            r.addView(col, Ui.margins(Ui.lp(0, Ui.WRAP, 1), MainActivity.this, 14, 0, 4, 0));
            act = Ui.iconButton(MainActivity.this, R.drawable.ic_pause, "");
            r.addView(act);
            r.setOnClickListener(v -> more(job));
            r.setOnLongClickListener(v -> {
                more(job);
                return true;
            });
            r.setTag(this);
            return r;
        }

        void bind(Job j) {
            boolean same = job == j;
            job = j;
            title.setText(j.shown());
            thumb.setArt(Thumbs.get(MainActivity.this, j, MainActivity.this::onChanged), j.opts.mode.equals("audio") ? R.drawable.ic_music : R.drawable.ic_film);
            boolean busy = j.status == Job.St.STARTING || j.status == Job.St.PROCESSING || j.status == Job.St.SAVING;
            float pct = j.isDone() || j.status == Job.St.PROCESSING || j.status == Job.St.SAVING ? 1 : j.progress / 100f;
            thumb.setState(pct, busy, same);

            Problem pr = j.status == Job.St.ERROR ? problemOf(j) : null;
            int icon = 0, col = Ui.MUTED;
            String st;
            switch (j.status) {
                case STARTING: st = j.stage.isEmpty() ? Tr.t("Starting") : j.stage.replace("…", ""); break;
                case DOWNLOADING: {
                    List<String> d = new ArrayList<>();
                    if (!j.plPos.isEmpty()) d.add(Tr.t("Item ") + j.plPos.replace("/", Tr.t(" of ")));
                    d.add(Math.round(j.progress) + "%");
                    if (!j.speedTxt.isEmpty()) d.add(j.speedTxt);
                    if (!j.eta.isEmpty()) d.add(j.eta + Tr.t(" left"));
                    st = TextUtils.join(", ", d);
                    col = Ui.FG;
                    break;
                }
                case PROCESSING: st = j.stage.isEmpty() ? Tr.t("Finishing") : j.stage; break;
                case SAVING: st = Tr.t("Saving"); break;
                case DONE:
                    icon = R.drawable.ic_check;
                    st = j.size.isEmpty() && !j.stage.isEmpty() ? j.stage : j.opts.summary() + (j.size.isEmpty() ? "" : ", " + j.size);
                    break;
                case PARTIAL: icon = R.drawable.ic_triangle_alert; col = Ui.ACCENT; st = Tr.t("Saved, but some items failed"); break;
                case ERROR: icon = R.drawable.ic_triangle_alert; col = Ui.RED; st = pr.title; break;
                case PAUSED: icon = R.drawable.ic_pause; st = j.progress > 0 ? Tr.t("Paused at ") + Math.round(j.progress) + "%" : Tr.t("Paused"); break;
                case CANCELLED: icon = R.drawable.ic_x; st = Tr.t("Cancelled"); break;
                default: icon = mgr.online ? R.drawable.ic_clock : R.drawable.ic_wifi_off; st = mgr.online ? Tr.t("Waiting") : Tr.t("Waiting for a connection"); break;
            }
            if (j.cancelReason != null && j.isActive()) st = Tr.t("Stopping");
            status.setText(st);
            status.setTextColor(col);
            mark.setVisibility(icon == 0 ? View.GONE : View.VISIBLE);
            if (icon != 0) Ui.setIcon(mark, icon, j.status == Job.St.DONE ? Ui.GREEN : col);

            Site s = Site.of(j.url);
            fix.setVisibility(pr == null ? View.GONE : View.VISIBLE);
            if (pr != null) {
                if (pr.kind == Problem.Kind.LOGIN && s != null) {
                    fix.setText(Tr.t("Sign in")).setIcon(R.drawable.ic_log_in);
                    fix.setOnClickListener(v -> login(s, false));
                } else {
                    fix.setText(pr.kind == Problem.Kind.PASSWORD ? Tr.t("Enter password") : Tr.t("How to fix")).setIcon(0);
                    fix.setOnClickListener(v -> showProblem(j));
                }
            }

            if (j.isActive()) act(R.drawable.ic_pause, Tr.t("Pause"), () -> mgr.pause(j));
            else if (j.isDone()) act(R.drawable.ic_square_play, Tr.t("Open"), () -> openOutput(j));
            else if (j.status == Job.St.PAUSED) act(R.drawable.ic_play, Tr.t("Resume"), () -> mgr.resume(j));
            else if (j.status == Job.St.QUEUED) act(R.drawable.ic_download, Tr.t("Start now"), () -> {
                mgr.moveToTop(j);
                mgr.startAll();
            });
            else act(R.drawable.ic_rotate_cw, Tr.t("Try again"), () -> mgr.retry(j));
        }

        private void act(int icon, String what, Runnable r) {
            Ui.setIcon(act, icon, Ui.FG);
            Ui.describe(act, what);
            act.setOnClickListener(v -> {
                Ui.tick(v);
                r.run();
            });
        }
    }

    // ───────────────────────────────────────────── format & playlist pickers
    static final class Inspect {
        static void show(MainActivity a, String url) {
            DownloadManager mgr = DownloadManager.get(a);
            if (!mgr.engineReady) {
                a.say(Tr.t("Still getting ready. Try again in a moment."));
                return;
            }
            boolean[] gone = {false};
            Sheet wait = new Sheet(a);
            LinearLayout box = Ui.row(a);
            ProgressBar pb = new ProgressBar(a);
            pb.setIndeterminateTintList(ColorStateList.valueOf(Ui.ACCENT));
            box.addView(pb, Ui.margins(Ui.lp(Ui.dp(a, 24), Ui.dp(a, 24)), a, 0, 8, 14, 16));
            Site s = Site.of(url);
            box.addView(Ui.text(a, Tr.t("Reading the link") + (s == null ? "" : Tr.t(" from ") + s.name), 16, Ui.FG, true));
            wait.header(box);
            wait.onCancel(() -> gone[0] = true);
            wait.show();
            mgr.inspect(url, mgr.opts.copy(), json -> {
                if (!gone[0]) wait.close(() -> {
                    if (json.has("entries")) playlist(a, url, json);
                    else formats(a, url, json);
                });
            }, err -> {
                if (!gone[0]) wait.close(() -> a.inspectFailed(url, err));
            });
        }

        /** yt-dlp says "none" when a track is missing and null when it simply doesn't know. */
        private static boolean has(JSONObject f, String k) {
            if (k.equals("vcodec") && "audio only".equals(f.optString("resolution"))) return false;
            return !f.optString(k).equals("none");
        }

        private static String codec(JSONObject f, String k) {
            String v = f.isNull(k) ? "" : f.optString(k).split("\\.")[0].toLowerCase(Locale.ROOT);
            switch (v) {
                case "avc1": case "avc3": case "h264": return "H.264";
                case "hvc1": case "hev1": case "h265": case "hevc": return "H.265";
                case "av01": return "AV1";
                case "vp9": case "vp09": return "VP9";
                case "vp8": case "vp08": return "VP8";
                case "mp4a": return "AAC";
                case "ac-3": return "Dolby Digital";
                case "ec-3": return "Dolby Digital Plus";
                default: return v.isEmpty() || v.equals("none") ? "" : v.length() <= 4 ? v.toUpperCase(Locale.ROOT) : Character.toUpperCase(v.charAt(0)) + v.substring(1);
            }
        }

        private static void formats(MainActivity a, String url, JSONObject info) {
            JSONArray fa = info.optJSONArray("formats");
            List<JSONObject> av = new ArrayList<>(), v = new ArrayList<>(), au = new ArrayList<>();
            if (fa != null) for (int i = fa.length() - 1; i >= 0; i--) {
                JSONObject f = fa.optJSONObject(i);
                if (f == null || "mhtml".equals(f.optString("ext"))) continue;
                boolean hv = has(f, "vcodec"), ha = has(f, "acodec");
                (hv && !ha ? v : !hv && ha ? au : av).add(f);
            }
            String title = info.optString("title", url), page = info.optString("webpage_url", url);
            Opts base = DownloadManager.get(a).opts.copy();
            Sheet s = new Sheet(a).title(title);
            s.item(R.drawable.ic_download, Tr.t("Best match for my options"), base.summary(), Ui.ACCENT, false, () -> a.addFromInspect(Collections.singletonList(page), base, title));
            group(a, s, Tr.t("Video with sound"), av, R.drawable.ic_film, page, title, base);
            group(a, s, Tr.t("Video, best sound added"), v, R.drawable.ic_film, page, title, base);
            group(a, s, Tr.t("Sound only"), au, R.drawable.ic_music, page, title, base);
            s.show();
        }

        private static void group(MainActivity a, Sheet s, String name, List<JSONObject> fs, int icon, String page, String title, Opts base) {
            if (fs.isEmpty()) return;
            s.heading(name);
            for (JSONObject f : fs) {
                boolean hv = has(f, "vcodec"), ha = has(f, "acodec");
                double tbr = f.optDouble("tbr", Double.NaN), size = f.optDouble("filesize", Double.NaN);
                if (Double.isNaN(size)) size = f.optDouble("filesize_approx", Double.NaN);
                int h = f.optInt("height", 0), fps = f.optInt("fps", 0);
                String main = hv || !ha ? (h > 0 ? h + "p" + (fps > 30 ? fps : "") : f.isNull("format_note") ? Tr.t("Original file") : f.optString("format_note")) : (!Double.isNaN(tbr) ? Math.round(tbr) + " kbps" : f.isNull("format_note") ? Tr.t("Sound") : f.optString("format_note"));
                List<String> sub = new ArrayList<>();
                sub.add(f.optString("ext").toUpperCase(Locale.ROOT));
                if (hv && !codec(f, "vcodec").isEmpty()) sub.add(codec(f, "vcodec"));
                if (ha && !codec(f, "acodec").isEmpty()) sub.add(codec(f, "acodec"));
                if (hv && !Double.isNaN(tbr)) sub.add(Math.round(tbr) + " kbps");
                if (!Double.isNaN(size)) sub.add(Fmt.size(size));
                String id = f.optString("format_id");
                s.item(icon, main, TextUtils.join(", ", sub), () -> {
                    Opts o = base.copy();
                    o.playlist = false;
                    if (!hv && ha) {
                        o.mode = "audio";
                        o.formatOverride = id;
                    } else {
                        if (!o.mode.equals("video") && !o.mode.equals("videoonly")) o.mode = "video";
                        o.formatOverride = hv && !ha ? id + "+ba/" + id : id;
                    }
                    a.addFromInspect(Collections.singletonList(page), o, title);
                });
            }
        }

        private static void playlist(MainActivity a, String url, JSONObject info) {
            JSONArray ea = info.optJSONArray("entries");
            List<JSONObject> es = new ArrayList<>();
            if (ea != null) for (int i = 0; i < ea.length(); i++) {
                JSONObject e = ea.optJSONObject(i);
                if (e != null) es.add(e);
            }
            Opts base = DownloadManager.get(a).opts.copy();
            boolean[] on = new boolean[es.size()];
            Sheet s = new Sheet(a).title(info.optString("title", "Playlist"));
            Btn[] addBtn = new Btn[1];
            BaseAdapter ad = new BaseAdapter() {
                @Override
                public int getCount() {
                    return es.size();
                }

                @Override
                public Object getItem(int i) {
                    return es.get(i);
                }

                @Override
                public long getItemId(int i) {
                    return i;
                }

                @Override
                public View getView(int i, View old, ViewGroup p) {
                    LinearLayout r = (LinearLayout) old;
                    if (r == null) {
                        r = Ui.row(a);
                        r.setPadding(Ui.dp(a, 20), Ui.dp(a, 10), Ui.dp(a, 20), Ui.dp(a, 10));
                        r.setMinimumHeight(Ui.dp(a, 56));
                        r.addView(Ui.icon(a, R.drawable.ic_square, Ui.DIM, 22), Ui.margins(Ui.lp(Ui.dp(a, 22), Ui.dp(a, 22)), a, 0, 0, 14, 0));
                        TextView t = Ui.text(a, "", 15, Ui.FG, false);
                        t.setMaxLines(2);
                        t.setEllipsize(TextUtils.TruncateAt.END);
                        r.addView(t, Ui.lp(0, Ui.WRAP, 1));
                        r.addView(Ui.text(a, "", 13.5f, Ui.MUTED, false), Ui.margins(Ui.lp(Ui.WRAP, Ui.WRAP), a, 12, 0, 0, 0));
                    }
                    JSONObject e = es.get(i);
                    Ui.setIcon((ImageView) r.getChildAt(0), on[i] ? R.drawable.ic_square_check : R.drawable.ic_square, on[i] ? Ui.ACCENT : Ui.DIM);
                    ((TextView) r.getChildAt(1)).setText(e.optString("title", e.optString("url")));
                    double dur = e.optDouble("duration", Double.NaN);
                    ((TextView) r.getChildAt(2)).setText(Double.isNaN(dur) ? "" : Fmt.eta(dur));
                    return r;
                }
            };
            ListView lv = new ListView(a);
            lv.setDivider(null);
            lv.setAdapter(ad);
            Runnable sync = () -> {
                int n = 0;
                for (boolean b : on) if (b) n++;
                addBtn[0].setText(n == 0 ? Tr.t("Choose items above") : Tr.t("Download ") + n + (n == 1 ? Tr.t(" item") : Tr.t(" items")));
                addBtn[0].setEnabled(n > 0);
            };
            lv.setOnItemClickListener((p, v, i, id) -> {
                on[i] = !on[i];
                Ui.tick(v);
                ad.notifyDataSetChanged();
                sync.run();
            });
            s.fill(lv);
            addBtn[0] = s.button("", R.drawable.ic_download, Btn.PRIMARY, () -> {
                List<String> urls = new ArrayList<>();
                for (int i = 0; i < es.size(); i++) if (on[i]) urls.add(entryUrl(es.get(i)));
                a.addFromInspect(urls, base, null);
            });
            s.button(Tr.t("Download all ") + es.size(), 0, Btn.TONAL, () -> {
                Opts o = base.copy();
                o.playlist = true;
                a.addFromInspect(Collections.singletonList(url), o, info.optString("title", null));
            });
            sync.run();
            s.show();
        }

        private static String entryUrl(JSONObject e) {
            String u = e.optString("url", "");
            if (u.contains("://")) return u;
            String wu = e.optString("webpage_url", "");
            if (wu.contains("://")) return wu;
            String id = e.optString("id", u);
            if ("Youtube".equals(e.optString("ie_key")) || id.length() == 11) return "https://www.youtube.com/watch?v=" + id;
            return u.isEmpty() ? id : u;
        }
    }
}
