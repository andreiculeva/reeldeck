package io.github.andreiculeva.reeldeck;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;

/**
 * Every screen of the app. A second, impatient tap that arrives while the next screen is already on its way
 * is ignored, so nothing opens twice.
 */
public abstract class Screen extends Activity {
    private boolean here, swallow;
    /** When this screen last opened another one. The phone takes a moment before it says that this one is covered. */
    private long left;

    @Override
    protected void onResume() {
        super.onResume();
        here = true;
        left = 0;
    }

    @Override
    protected void onPause() {
        here = false;
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        Sheet.gone(this);
        super.onDestroy();
    }

    private boolean leaving() {
        return left > 0 && SystemClock.uptimeMillis() - left < 1000;
    }

    @Override
    public void startActivityForResult(Intent i, int code, Bundle options) {
        if (leaving()) return;
        super.startActivityForResult(i, code, options);
        left = SystemClock.uptimeMillis();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        // A panel is open on top of this screen: whatever still arrives here was meant for what is no longer there
        boolean late = leaving() || Sheet.over(this);
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) swallow = !here || late;
        else if (e.getActionMasked() == MotionEvent.ACTION_UP && late) e.setAction(MotionEvent.ACTION_CANCEL);
        return swallow || super.dispatchTouchEvent(e);
    }
}
