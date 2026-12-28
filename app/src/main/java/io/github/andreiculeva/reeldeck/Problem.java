package io.github.andreiculeva.reeldeck;

import java.util.Locale;
import java.util.regex.Pattern;

/** Turns a raw yt-dlp error into something a person can act on. */
final class Problem {
    enum Kind {
        LOGIN, PASSWORD, BLOCKED, RATE_LIMIT, GEO, DRM, UPCOMING, GONE, NO_MEDIA, UNSUPPORTED, FORMAT,
        NETWORK, STORAGE, CONVERT, OUTDATED, UNKNOWN
    }

    final Kind kind;
    final String title, body;
    /** Signing in might help even though it isn't clearly the cause. */
    final boolean loginMayHelp;

    private Problem(Kind kind, String title, String body, boolean loginMayHelp) {
        this.kind = kind;
        this.title = title;
        this.body = body;
        this.loginMayHelp = loginMayHelp;
    }

    private static Pattern re(String s) {
        return Pattern.compile(s, Pattern.CASE_INSENSITIVE);
    }

    private static final Pattern
            STORAGE = re("no space left|enospc|^saving failed|^salvataggio non riuscito|(could not create|impossibile creare) .* (in the chosen folder|nella cartella scelta)"),
            PASSWORD = re("--video-password|protected by a password|password[- ]protected|(wrong|incorrect|invalid) (video )?password"),
            DRM = re("\\bdrm\\b"),
            BOT = re("not a bot"),
            GEO = re("geo.?restrict|geo.?block|from your location|(available|accessible|blocked) in your (country|region|location)|in your country"),
            IP = re("your ip( address)? is (blocked|unable)|cloudflare|captcha"),
            LOGIN = re("--cookies|--username|cookies-from-browser|log.?in (is )?(required|needed)|login required|requires? (a )?log.?in|"
                    + "requires? authentication|authentication (is )?required|need to (be )?log|must (be )?log|"
                    + "logged.?in|log in (for|to)|sign in (to|if)|registered users|private (video|account|playlist|post)|"
                    + "protected tweet|members.only|available (only )?(for|to) (members|subscribers|premium)|subscribers? only|requires a subscription|"
                    + "age.?(restricted|verif)|confirm your age|http error 401|locked behind the login"),
            RATE = re("http error 429|too many requests|rate.?limit"),
            UPCOMING = re("premieres in|will begin in|event will begin|has not started|not yet (started|aired)|is upcoming"),
            UNSUPPORTED = re("unsupported url|is not a valid url|no suitable extractor"),
            NO_MEDIA = re("no video (could be )?found|no video formats found|there is no video|no media found|does not (contain|have) (a |any )?video|is not a video"),
            FORMAT = re("requested format is not available"),
            GONE = re("video unavailable|no longer available|has been (removed|deleted|terminated)|was (removed|deleted)|does ?n.t exist|does not exist|"
                    + "http error 4(04|10)|not found|is unavailable|content isn.t available"),
            NETWORK = re("timed? ?out|failed to resolve|name resolution|getaddrinfo|no address associated|network is unreachable|connection (refused|reset|aborted|error)|"
                    + "unable to connect|remote end closed|ssl:|certificate verify|incompleteread|proxy"),
            FORBIDDEN = re("http error 403|forbidden"),
            CONVERT = re("postprocessing|ffmpeg|ffprobe|conversion failed|audio codec"),
            OUTDATED = re("unable to extract|latest version|report this issue|cannot parse|unexpected response|keyerror|typeerror|attributeerror|"
                    + "js challenge|failed to parse json|nsig|signature extraction");

    static Problem of(String error, String url, boolean signedIn) {
        String e = error == null ? "" : error.trim();
        Site s = Site.of(url);
        String site = s == null ? Tr.t("This website") : s.name;

        if (e.startsWith("Instagram: checkpoint"))
            return new Problem(Kind.LOGIN, Tr.t("Instagram wants to check it's you"),
                    Tr.t("Instagram paused this account until you confirm it's yours. Open the sign-in page, finish the check it shows, then try again."), true);
        if (e.startsWith("Instagram: session expired"))
            return new Problem(Kind.LOGIN, Tr.t("Instagram signed you out"),
                    Tr.t("Your saved login no longer works. This happens after a password change, or when Instagram ends the session. Sign in again to continue."), true);
        if (STORAGE.matcher(e).find())
            return new Problem(Kind.STORAGE, Tr.t("Couldn't save the file"),
                    Tr.t("The phone may be full, or the chosen folder can't be written to any more. Free some space or pick another folder, then try again."), false);
        if (PASSWORD.matcher(e).find())
            return new Problem(Kind.PASSWORD, Tr.t("This video has a password"),
                    Tr.t("The uploader locked this video. Enter its password to download it."), false);
        if (DRM.matcher(e).find())
            return new Problem(Kind.DRM, Tr.t("Copy-protected video"),
                    Tr.t("This video is encrypted with DRM, like most paid streaming services. It can't be downloaded, and signing in won't change that."), false);
        if (IP.matcher(e).find())
            return new Problem(Kind.BLOCKED, site + Tr.t(" blocked this connection"),
                    Tr.t("The website is refusing requests from your current network. Switching between Wi-Fi and mobile data often fixes it. Signing in can help too."), true);
        if (GEO.matcher(e).find())
            return new Problem(Kind.GEO, Tr.t("Not available in your country"),
                    Tr.t("The uploader limited this to certain countries. It only works through a connection in one of them."), false);
        if (BOT.matcher(e).find())
            return new Problem(Kind.LOGIN, site + (signedIn ? Tr.t(" still wants proof you're not a bot") : Tr.t(" wants you to sign in")),
                    signedIn ? Tr.t("Your saved login wasn't enough. Sign in again to refresh it, or wait an hour and retry: this check often goes away by itself.")
                            : Tr.t("The website suspects automated traffic from your network. Signing in usually clears this. Waiting a while or switching network can also work."), true);
        if (LOGIN.matcher(e).find()) return login(e, site, signedIn);
        if (RATE.matcher(e).find())
            return new Problem(Kind.RATE_LIMIT, site + Tr.t(" is asking you to slow down"),
                    Tr.t("Too many requests in a short time. Wait a few minutes before trying again. Downloading fewer items at once helps."), true);
        if (UPCOMING.matcher(e).find())
            return new Problem(Kind.UPCOMING, Tr.t("Not started yet"), Tr.t("This is a premiere or live stream that hasn't begun. Try again once it's on."), false);
        if (UNSUPPORTED.matcher(e).find())
            return new Problem(Kind.UNSUPPORTED, Tr.t("This link isn't supported"),
                    Tr.t("Check that the link opens the video itself, not a profile or home page. If it does, updating yt-dlp may add support."), false);
        if (FORMAT.matcher(e).find())
            return new Problem(Kind.FORMAT, Tr.t("That quality isn't available"),
                    Tr.t("This video doesn't come in the format you picked. The app can pick the best one that exists."), false);
        if (NO_MEDIA.matcher(e).find())
            return new Problem(Kind.NO_MEDIA, Tr.t("No video found here"),
                    Tr.t("The post may only have photos or text. Some websites also hide videos from people who aren't signed in."), true);
        if (GONE.matcher(e).find())
            return new Problem(Kind.GONE, Tr.t("This video isn't available"),
                    Tr.t("It may have been deleted, made private, or the link may be incomplete. Open the link in your browser to check."), true);
        if (FORBIDDEN.matcher(e).find())
            return new Problem(Kind.BLOCKED, site + Tr.t(" refused the download"),
                    Tr.t("This is often temporary, or yt-dlp needs an update. If the content needs an account, sign in."), true);
        if (NETWORK.matcher(e).find())
            return new Problem(Kind.NETWORK, Tr.t("Connection problem"),
                    Tr.t("The website couldn't be reached. Check your internet connection (and proxy, if you set one) and try again."), false);
        if (CONVERT.matcher(e).find())
            return new Problem(Kind.CONVERT, Tr.t("Downloaded, but converting failed"),
                    Tr.t("The chosen format doesn't suit this file. Try MKV or MP4 for video, or M4A for audio, in Options."), false);
        if (OUTDATED.matcher(e).find())
            return new Problem(Kind.OUTDATED, Tr.t("yt-dlp probably needs an update"),
                    site + Tr.t(" seems to have changed something. Updating yt-dlp fixes this most of the time."), true);
        return new Problem(Kind.UNKNOWN, Tr.t("The download failed"),
                Tr.t("Updating yt-dlp and trying again fixes most problems. The technical details are below."), true);
    }

    private static Problem login(String e, String site, boolean signedIn) {
        String l = e.toLowerCase(Locale.ROOT);
        boolean paid = l.contains("subscri") || l.contains("premium") || l.contains("members");
        if (signedIn) {
            return new Problem(Kind.LOGIN, Tr.t("Your ") + site + Tr.t(" login didn't work for this"),
                    paid ? Tr.t("The account you signed in with doesn't seem to have access. This needs a subscription or membership.")
                            : Tr.t("The login may have expired, or this account isn't allowed to see it (for example a private profile you don't follow). Sign in again to refresh it."), true);
        }
        String why;
        if (paid) why = Tr.t("This is only for subscribers or members. Sign in with an account that has access.");
        else if (l.contains("age") && (l.contains("restrict") || l.contains("verif") || l.contains("your age")))
            why = Tr.t("This is age-restricted. Sign in with an account that's allowed to see it.");
        else if (l.contains("private") || l.contains("protected") || l.contains("follow"))
            why = Tr.t("This is private. Sign in with an account that can see it.");
        else why = Tr.t("It only shows this to people who are signed in. Sign in once and the app will remember it.");
        return new Problem(Kind.LOGIN, site + Tr.t(" wants you to sign in"), why, true);
    }
}
