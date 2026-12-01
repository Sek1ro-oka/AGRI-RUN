package org.localroute.app.campus;

/**
 * 屏幕像素命中检测：在一组投影到屏幕的顶点里，找与点击点距离最近的顶点下标。
 *
 * <p>纯几何、不依赖 Android，便于单元测试。命中半径（{@code maxPx}）由调用方按
 * 屏幕密度换算（≥ 24dp），随地图缩放自然缩放。
 */
public final class VertexPicker {

    private VertexPicker() {
    }

    /**
     * 返回距离 {@code (tapX, tapY)} 最近、且距离不超过 {@code maxPx} 的顶点下标；
     * 没有命中（列表为空、坐标数组长度不一致、或全部超出半径）时返回 -1。
     */
    public static int nearest(float[] xs, float[] ys, float tapX, float tapY, float maxPx) {
        if (xs == null || ys == null || xs.length == 0 || xs.length != ys.length) {
            return -1;
        }
        int best = -1;
        double bestDist = Double.MAX_VALUE;
        double maxSq = (double) maxPx * maxPx;
        for (int i = 0; i < xs.length; i++) {
            double dx = xs[i] - tapX;
            double dy = ys[i] - tapY;
            double distSq = dx * dx + dy * dy;
            if (distSq <= maxSq && distSq < bestDist) {
                bestDist = distSq;
                best = i;
            }
        }
        return best;
    }

    /**
     * 在图钉矩形内找命中的顶点：图钉锚点为 {@code (xs[i], ys[i])}（钉尖，锚在底部），
     * 钉身宽 {@code halfWidth} 向上延伸 {@code heightAbove}，钉尖下方再留 {@code marginBelow}
     * 余量。屏幕坐标 y 向下，故「钉尖上方」是 {@code ys[i] - heightAbove}。
     * 返回命中矩形里锚点距离最近的顶点下标；没有命中（含空列表、长度不一致）返回 -1。
     */
    public static int nearestPin(float[] xs, float[] ys, float tapX, float tapY,
            float halfWidth, float heightAbove, float marginBelow) {
        if (xs == null || ys == null || xs.length == 0 || xs.length != ys.length) {
            return -1;
        }
        int best = -1;
        double bestDist = Double.MAX_VALUE;
        for (int i = 0; i < xs.length; i++) {
            float anchorX = xs[i];
            float anchorY = ys[i];
            if (tapX < anchorX - halfWidth || tapX > anchorX + halfWidth) {
                continue;
            }
            if (tapY < anchorY - heightAbove || tapY > anchorY + marginBelow) {
                continue;
            }
            double dx = anchorX - tapX;
            double dy = anchorY - tapY;
            double distSq = dx * dx + dy * dy;
            if (distSq < bestDist) {
                bestDist = distSq;
                best = i;
            }
        }
        return best;
    }
}
