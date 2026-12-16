package fr.pastille.contacts;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

/** Dessine la photo ronde et sa pastille. */
final class Avatar {
    private static final int SIZE = 288;
    private static final int PHOTO = 256;
    private static final int[] COLORS = {0xFF3B2F7F, 0xFF0F6B6B, 0xFF9A3D5C, 0xFF2F5FA8, 0xFF7A4B1E, 0xFF3E6B2F};

    private Avatar() {
    }

    /** Une image carrée, recadrée au centre. */
    static Bitmap square(Drawable drawable) {
        int width = Math.max(1, drawable.getIntrinsicWidth());
        int height = Math.max(1, drawable.getIntrinsicHeight());
        float scale = (float) PHOTO / Math.min(width, height);
        int w = Math.round(width * scale);
        int h = Math.round(height * scale);
        Bitmap bitmap = Bitmap.createBitmap(PHOTO, PHOTO, Bitmap.Config.ARGB_8888);
        int left = (PHOTO - w) / 2;
        int top = (PHOTO - h) / 2;
        drawable.setBounds(left, top, left + w, top + h);
        drawable.draw(new Canvas(bitmap));
        return bitmap;
    }

    /** badge : le texte de la pastille, ou null pour aucune. */
    static Bitmap draw(Bitmap photo, String name, String badge, boolean warning) {
        Bitmap bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        float center = SIZE / 2f;
        float radius = SIZE / 2f - 20;

        if (photo != null) {
            Path circle = new Path();
            circle.addCircle(center, center, radius, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(circle);
            canvas.drawColor(Color.LTGRAY);
            canvas.drawBitmap(photo, null, new RectF(center - radius, center - radius, center + radius, center + radius), paint);
            canvas.restore();
        } else {
            paint.setColor(COLORS[Math.floorMod(name.hashCode(), COLORS.length)]);
            canvas.drawCircle(center, center, radius, paint);
            String initial = name.isEmpty() ? "?" : name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase();
            text(canvas, paint, initial, center, center, 120);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(6);
        paint.setColor(Color.WHITE);
        canvas.drawCircle(center, center, radius, paint);
        paint.setStyle(Paint.Style.FILL);

        if (badge != null) {
            float half = 46;
            float wide = Math.max(half, 22 + 17f * badge.length());
            float x = SIZE - wide - 6;
            float y = half + 6;
            paint.setColor(Color.WHITE);
            canvas.drawRoundRect(x - wide - 6, y - half - 6, x + wide + 6, y + half + 6, half + 6, half + 6, paint);
            paint.setColor(warning ? 0xFF6B6B6B : 0xFFD13438);
            canvas.drawRoundRect(x - wide, y - half, x + wide, y + half, half, half, paint);
            text(canvas, paint, badge, x, y, 58);
        }
        return bitmap;
    }

    private static void text(Canvas canvas, Paint paint, String text, float x, float y, float size) {
        paint.setColor(Color.WHITE);
        paint.setTextSize(size);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextAlign(Paint.Align.CENTER);
        Rect bounds = new Rect();
        paint.getTextBounds(text, 0, text.length(), bounds);
        canvas.drawText(text, x, y - bounds.exactCenterY(), paint);
    }
}
