package io.github.andreiculeva.reeldeck;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

import io.github.andreiculeva.reeldeck.visual.media.Past;
import io.github.andreiculeva.reeldeck.visual.media.WorkService;

public final class ReelApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        java.io.File[] left = Projects.root(this).listFiles((d, n) -> n.startsWith("tmp"));        // working copies from a run that was cut short
        if (left != null && left.length > 0) new Thread(() -> {
            for (java.io.File f : left) Storage.deleteTree(f);
        }).start();
        Tr.sync(this);
        Ui.init(this);
        registerActivityLifecycleCallbacks(new Watch());
        Past.INSTANCE.begin(this);   // finds out how the last run ended, and has interrupted videos go on
        DownloadService.channels(this);
        Storage.deleteTree(new java.io.File(getNoBackupFilesDir(), "edit"));   // leftovers from a killed session
        DownloadManager.get(this);   // starts unpacking yt-dlp / Python / FFmpeg in the background
    }

    /** Notices whether any screen of the app is open, and which language it should speak. */
    private static final class Watch implements ActivityLifecycleCallbacks {
        private int open;

        @Override
        public void onActivityPreCreated(Activity a, Bundle b) {
            Tr.sync(a);
        }

        @Override
        public void onActivityCreated(Activity a, Bundle b) {
        }

        @Override
        public void onActivityStarted(Activity a) {
            open++;
            WorkService.Companion.setVisible(true);
            WorkService.Companion.dismiss(a);
        }

        @Override
        public void onActivityResumed(Activity a) {
        }

        @Override
        public void onActivityPaused(Activity a) {
        }

        @Override
        public void onActivityStopped(Activity a) {
            if (--open == 0) WorkService.Companion.setVisible(false);
        }

        @Override
        public void onActivitySaveInstanceState(Activity a, Bundle b) {
        }

        @Override
        public void onActivityDestroyed(Activity a) {
        }
    }
}
