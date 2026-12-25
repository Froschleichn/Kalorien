package de.froschleichn.nebel;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.text.format.DateFormat;
import android.view.View;

import java.util.Calendar;
import java.util.Locale;

/** Grosse, schmale Uhr ohne Doppelpunkt. */
final class ClockView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect digits = new Rect();
    private String hours = "";
    private String minutes = "";

    ClockView(Context c, float capHeightPx) {
        super(c);
        paint.setTypeface(c.getResources().getFont(R.font.clock));
        paint.setLetterSpacing(-.015f);
        paint.setTextSize(100);
        paint.getTextBounds("0", 0, 1, digits);
        paint.setTextSize(100 * capHeightPx / digits.height());
        paint.getTextBounds("0", 0, 1, digits);
        refresh();
    }

    void setColor(int color) {
        paint.setColor(color);
        invalidate();
    }

    void refresh() {
        Calendar now = Calendar.getInstance();
        boolean h24 = DateFormat.is24HourFormat(getContext());
        int h = now.get(h24 ? Calendar.HOUR_OF_DAY : Calendar.HOUR);
        if (!h24 && h == 0) h = 12;
        hours = String.format(Locale.ROOT, h24 ? "%02d" : "%d", h);
        minutes = String.format(Locale.ROOT, "%02d", now.get(Calendar.MINUTE));
        setContentDescription(DateFormat.getTimeFormat(getContext()).format(now.getTime()));
        requestLayout();
        invalidate();
    }

    private float gap() {
        return digits.height() * .11f;
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(
                (int) Math.ceil(paint.measureText(hours) + gap() + paint.measureText(minutes)),
                digits.height() + 2);
    }

    @Override
    protected void onDraw(Canvas c) {
        float y = 1 - digits.top;
        c.drawText(hours, 0, y, paint);
        c.drawText(minutes, paint.measureText(hours) + gap(), y, paint);
    }
}
