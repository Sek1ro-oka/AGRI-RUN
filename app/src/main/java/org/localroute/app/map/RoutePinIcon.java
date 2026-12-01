package org.localroute.app.map;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import androidx.annotation.NonNull;

/**
 * 路线航点图钉：28×40dp，钉尖朝下、锚点在底部。
 *
 * <p>MapLibre 与高德两个地图后端共用同一枚位图与尺寸，屏幕命中检测也按这套
 * 尺寸计算；改尺寸时两处会一起变化，避免「看得到钉头、点不中」。
 */
public final class RoutePinIcon {

    public static final float WIDTH_DP = 28f;
    public static final float HEIGHT_DP = 40f;
    /** 普通航点与起点的橙色。 */
    public static final int COLOR_VERTEX = 0xFFE65100;
    /** 被选中航点的蓝色。 */
    public static final int COLOR_SELECTED = 0xFF1565C0;

    private RoutePinIcon() {
    }

    /** 画一枚地图探针（填色可指定）：圆头、白色描边、白色圆孔，钉尖朝下。 */
    @NonNull
    public static Bitmap create(@NonNull Context context, int fillColor) {
        float density = context.getResources().getDisplayMetrics().density;
        int width = Math.round(WIDTH_DP * density);
        int height = Math.round(HEIGHT_DP * density);
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        float stroke = 2f * density;
        float centerX = width / 2f;
        float radius = width * 0.36f;
        float centerY = radius + stroke;
        float tipY = height - stroke;

        Path pin = new Path();
        pin.moveTo(centerX, tipY);
        pin.cubicTo(centerX - radius * 0.55f, centerY + radius * 0.85f,
                centerX - radius, centerY + radius * 0.15f,
                centerX - radius, centerY);
        pin.arcTo(new RectF(centerX - radius, centerY - radius,
                centerX + radius, centerY + radius), 180f, 180f, false);
        pin.cubicTo(centerX + radius, centerY + radius * 0.15f,
                centerX + radius * 0.55f, centerY + radius * 0.85f,
                centerX, tipY);
        pin.close();

        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(fillColor);
        canvas.drawPath(pin, fill);

        Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeJoin(Paint.Join.ROUND);
        border.setStrokeWidth(stroke);
        border.setColor(Color.WHITE);
        canvas.drawPath(pin, border);

        Paint hole = new Paint(Paint.ANTI_ALIAS_FLAG);
        hole.setColor(Color.WHITE);
        canvas.drawCircle(centerX, centerY, radius * 0.32f, hole);
        return bitmap;
    }
}
