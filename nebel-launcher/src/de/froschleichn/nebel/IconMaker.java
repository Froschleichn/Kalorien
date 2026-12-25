package de.froschleichn.nebel;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;

/**
 * Macht aus jedem App-Symbol ein zweifarbiges: helle Form auf dunkler, abgerundeter Platte.
 * Liefert die App ein monochromes Symbol (Android 13+), wird dieses benutzt, sonst wird die
 * Form aus dem bunten Symbol abgeleitet.
 */
final class IconMaker {
    private IconMaker() {}

    static Bitmap make(Drawable icon, int size, int plate, int glyph) {
        Bitmap shape = null;
        if (icon instanceof AdaptiveIconDrawable) {
            AdaptiveIconDrawable adaptive = (AdaptiveIconDrawable) icon;
            Drawable mono = Build.VERSION.SDK_INT >= 33 ? adaptive.getMonochrome() : null;
            if (mono != null) {
                shape = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                drawLayer(new Canvas(shape), mono, size);
            } else {
                Bitmap full = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(full);
                drawLayer(c, adaptive.getBackground(), size);
                drawLayer(c, adaptive.getForeground(), size);
                shape = shapeOf(full);
            }
        } else if (icon != null) {
            Bitmap full = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            int pad = Math.round(size * .14f);
            icon.setBounds(pad, pad, size - pad, size - pad);
            icon.draw(new Canvas(full));
            shape = shapeOf(full);
        }

        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        paint.setColor(plate);
        float r = size * .22f;
        canvas.drawRoundRect(new RectF(0, 0, size, size), r, r, paint);
        if (shape != null) {
            // Nur die Deckkraft der Form zaehlt, die Farbe kommt von uns.
            new Canvas(shape).drawColor(glyph, PorterDuff.Mode.SRC_IN);
            paint.setColor(0xFFFFFFFF);
            paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
            canvas.drawBitmap(shape, 0, 0, paint);
        }
        return out;
    }

    /** Adaptive Ebenen sind 108dp gross, sichtbar sind davon die mittleren 72dp. */
    private static void drawLayer(Canvas c, Drawable layer, int size) {
        if (layer == null) return;
        int extra = Math.round(size * .25f);
        layer.setBounds(-extra, -extra, size + extra, size + extra);
        layer.draw(c);
    }

    /** Deckkraft = Farbabstand zum Rand, bei freigestellten Symbolen Helligkeit im Motiv. */
    private static Bitmap shapeOf(Bitmap src) {
        int n = src.getWidth();
        int[] px = new int[n * n];
        src.getPixels(px, 0, n, 0, 0, n, n);

        long a = 0, r = 0, g = 0, b = 0;
        int count = 0;
        for (int i = 0; i < n; i++) {
            int[] edge = {px[i], px[(n - 1) * n + i], px[i * n], px[i * n + n - 1]};
            for (int p : edge) {
                a += p >>> 24;
                r += p >> 16 & 255;
                g += p >> 8 & 255;
                b += p & 255;
                count++;
            }
        }
        boolean solid = a / count > 128;
        float er = r / (float) count, eg = g / (float) count, eb = b / (float) count;

        float[] v = new float[px.length];
        float max = 0;
        for (int i = 0; i < px.length; i++) {
            float pr = px[i] >> 16 & 255, pg = px[i] >> 8 & 255, pb = px[i] & 255;
            if (solid) {
                v[i] = (float) Math.sqrt((pr - er) * (pr - er) + (pg - eg) * (pg - eg)
                        + (pb - eb) * (pb - eb));
            } else {
                v[i] = .3f * pr + .59f * pg + .11f * pb;
            }
            if ((px[i] >>> 24) > 128) max = Math.max(max, v[i]);
        }
        for (int i = 0; i < px.length; i++) {
            float t = max < 12 ? (solid ? 0 : 1) : Math.min(1, v[i] / max);
            t = solid ? Math.min(1, Math.max(0, (t - .15f) / .6f)) : .35f + .65f * t;
            px[i] = Math.round((px[i] >>> 24) * t) << 24 | 0xFFFFFF;
        }
        Bitmap out = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        out.setPixels(px, 0, n, 0, 0, n, n);
        return out;
    }
}
