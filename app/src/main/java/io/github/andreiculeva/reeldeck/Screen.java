package io.github.andreiculeva.reeldeck;

import android.app.Activity;
import android.view.MotionEvent;

/**
 * Every screen of the app. A second, impatient tap that arrives while the next screen is already on its way
 * is ignored, so nothing opens twice.
 */
public abstract class Screen extends Activity {
    private boolean here, swallow;

    @Override
    protected void onResume() {
        super.onResume();
        here = true;
    }

    @Override
    protected void onPause() {
        here = false;
        super.onPause();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) swallow = !here;
        return swallow || super.dispatchTouchEvent(e);
    }
}
