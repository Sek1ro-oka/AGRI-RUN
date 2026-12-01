package org.localroute.app.campus;

import androidx.annotation.Nullable;

/**
 * 选中节点被顶部工具条或地图底边遮住时，计算需要把地图内容平移多少屏幕像素。
 *
 * <p>图钉锚点在底部：钉尖是节点坐标，钉身向上延伸 {@code pinHeight}；工具条是半透明
 * 覆盖层，`project()` 给出的坐标与工具条的 View 坐标同属地图容器，直接比较即可。
 * 纯几何，不依赖 Android，可在 JVM 测试里逐条断言。
 */
public final class PinRevealPlan {

    private PinRevealPlan() {
    }

    /**
     * @param tipX/tipY   图钉钉尖的屏幕坐标
     * @param pinWidth    图钉宽度（dp 换算后的像素）
     * @param pinHeight   图钉钉尖到钉顶的高度
     * @param barLeft/barTop/barRight/barBottom 工具条矩形；不可见时宽高传 0
     * @param mapHeight   地图可视区域高度
     * @param margin      与工具条、屏幕边缘的安全间距
     * @return `{dx, dy}`；不需要平移时返回 {@code null}
     */
    @Nullable
    public static float[] panToReveal(float tipX, float tipY, float pinWidth, float pinHeight,
                                      float barLeft, float barTop, float barRight,
                                      float barBottom, float mapHeight, float margin) {
        float halfWidth = pinWidth / 2f;
        float pinTop = tipY - pinHeight;
        float pinBottom = tipY + margin;
        boolean overlapsBar = barBottom > barTop
                && tipX + halfWidth > barLeft && tipX - halfWidth < barRight
                && pinBottom > barTop && pinTop < barBottom;
        float dy;
        if (overlapsBar) {
            // 钉尖移到工具条下方，并保证整枚图钉（含钉身）都露出来；地图不够高时尽量贴底。
            float desiredTip = Math.min(barBottom + margin + pinHeight, mapHeight - margin);
            dy = desiredTip - tipY;
        } else if (pinBottom > mapHeight - margin) {
            dy = mapHeight - margin - tipY;
        } else {
            return null;
        }
        return dy == 0f ? null : new float[]{0f, dy};
    }
}
