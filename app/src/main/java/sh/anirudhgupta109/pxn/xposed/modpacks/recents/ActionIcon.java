package sh.anirudhgupta109.pxn.xposed.modpacks.recents;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

final class ActionIcon extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    ActionIcon(boolean restart, int color) {
        paint.setColor(color);
        paint.setStrokeWidth(2);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStyle(Paint.Style.STROKE);
        if (restart) {
            path.addArc(4, 4, 20, 20, 0, 315);
            path.moveTo(17.66f, 1.8f);
            path.lineTo(17.66f, 6.34f);
            path.lineTo(13.1f, 6.34f);
        } else {
            path.moveTo(8, 2.5f);
            path.lineTo(16, 2.5f);
            path.lineTo(21.5f, 8);
            path.lineTo(21.5f, 16);
            path.lineTo(16, 21.5f);
            path.lineTo(8, 21.5f);
            path.lineTo(2.5f, 16);
            path.lineTo(2.5f, 8);
            path.close();
            path.moveTo(12, 7.5f);
            path.lineTo(12, 12.5f);
            path.moveTo(12, 16.5f);
            path.lineTo(12, 16.55f);
        }
    }

    @Override public void draw(Canvas canvas) {
        Rect b = getBounds();
        int save = canvas.save();
        canvas.translate(b.left, b.top);
        canvas.scale(b.width() / 24f, b.height() / 24f);
        canvas.drawPath(path, paint);
        canvas.restoreToCount(save);
    }

    @Override public void setAlpha(int value) { paint.setAlpha(value); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
