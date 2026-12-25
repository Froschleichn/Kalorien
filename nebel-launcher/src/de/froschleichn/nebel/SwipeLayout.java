package de.froschleichn.nebel;

import android.content.Context;
import android.view.MotionEvent;
import android.widget.FrameLayout;

/** Erkennt senkrechtes Wischen, auch wenn der Finger auf einer App-Zeile startet. */
final class SwipeLayout extends FrameLayout {
    interface Listener {
        /** @return true, wenn die Geste verbraucht wurde. */
        boolean onSwipe(boolean up, float startX);
    }

    private final float threshold;
    private final Listener listener;
    private float downX, downY;
    private boolean decided, consumed;

    SwipeLayout(Context c, float thresholdPx, Listener listener) {
        super(c);
        this.threshold = thresholdPx;
        this.listener = listener;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            decided = consumed = false;
        } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
            decided = true;
        } else if (action == MotionEvent.ACTION_MOVE && !decided) {
            float dx = Math.abs(e.getX() - downX), dy = e.getY() - downY;
            if (Math.max(dx, Math.abs(dy)) > threshold) {
                decided = true;
                consumed = Math.abs(dy) > dx && listener.onSwipe(dy < 0, downX);
                if (consumed) {
                    MotionEvent cancel = MotionEvent.obtain(e);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                }
            }
        }
        return consumed || super.dispatchTouchEvent(e);
    }
}
