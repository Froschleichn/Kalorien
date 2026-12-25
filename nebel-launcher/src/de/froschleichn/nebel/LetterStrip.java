package de.froschleichn.nebel;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/** Buchstabenleiste am rechten Rand; Wischen springt in der App-Liste. */
final class LetterStrip extends View {
    interface Listener {
        void onLetter(char letter);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Listener listener;
    private final float maxText;
    private String letters = "";
    private int active = -1;

    LetterStrip(Context c, Typeface face, float maxTextPx, Listener listener) {
        super(c);
        this.listener = listener;
        this.maxText = maxTextPx;
        paint.setTypeface(face);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(0xFFD3DDE1);
    }

    void setLetters(String letters) {
        this.letters = letters;
        invalidate();
    }

    private float cell() {
        float room = getHeight() - getPaddingTop() - getPaddingBottom();
        return Math.min(maxText * 1.9f, room / Math.max(1, letters.length()));
    }

    private float top() {
        float room = getHeight() - getPaddingTop() - getPaddingBottom();
        return getPaddingTop() + (room - cell() * letters.length()) / 2;
    }

    @Override
    protected void onDraw(Canvas c) {
        float cell = cell(), top = top();
        for (int i = 0; i < letters.length(); i++) {
            boolean on = i == active;
            paint.setTextSize(Math.min(maxText, cell * .8f) * (on ? 1.5f : 1));
            paint.setAlpha(on ? 255 : 170);
            float mid = top + cell * (i + .5f);
            c.drawText(letters, i, i + 1, getWidth() / 2f,
                    mid - (paint.ascent() + paint.descent()) / 2, paint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            active = -1;
            invalidate();
            return true;
        }
        if (letters.isEmpty()) return false;
        int i = (int) Math.floor((e.getY() - top()) / cell());
        i = Math.max(0, Math.min(letters.length() - 1, i));
        if (i != active) {
            active = i;
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            listener.onLetter(letters.charAt(i));
            invalidate();
        }
        return true;
    }
}
