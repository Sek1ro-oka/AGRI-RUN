package org.localroute.app.map;

import android.os.Bundle;

import androidx.annotation.Nullable;

import org.localroute.core.GeoPoint;

import java.util.List;

/**
 * 地图宿主抽象：把「画路线、画当前位置、取景、手势、生命周期」这五件事与具体地图引擎分开。
 *
 * <p>目前有两个实现：{@link RouteMapController} 用 MapLibre + 栅格瓦片（默认兜底，任何设备都能跑），
 * {@code AmapRouteMapView} 用高德官方 3D SDK（只有带 key 且架构匹配时才启用）。
 * 界面层只依赖本接口，所以换引擎不需要改 {@code MainActivity} 的业务逻辑。
 */
public interface RouteMapHost {

    /** 地图状态文案（加载中/失败原因），null 表示恢复正常。 */
    interface StatusListener {
        void onStatusChanged(@Nullable String message);
    }

    /** 底图图层：标准路网或卫星影像。默认卫星，与产品选择一致。 */
    enum BaseLayer {
        STANDARD,
        SATELLITE
    }

    /** 当前底图图层；实现方未接入时按默认卫星处理。 */
    default BaseLayer baseLayer() {
        return BaseLayer.SATELLITE;
    }

    /** 切换底图图层并持久化；同一图层重复设置应当是无害的。 */
    default void setBaseLayer(BaseLayer layer) {
    }

    void registerGestureListener();

    void setStatusListener(@Nullable StatusListener listener);

    void renderRoute(List<GeoPoint> points, boolean closed);

    /**
     * 绘制路线，可选择是否显示每个采样节点。
     *
     * <p>校园跑圈用的是上百个平滑采样点，全部画成节点会连成一串“珠子”盖住线；
     * 绘制自定义路线时才有必要显示用户逐个点下的航点。默认忽略该参数，兼容旧实现。
     */
    default void renderRoute(List<GeoPoint> points, boolean closed, boolean showVertices) {
        renderRoute(points, closed);
    }

    /**
     * 画绘制中的草稿：跑线用平滑后的预览，节点用用户真正点下的航点。
     *
     * <p>{@link #renderRoute} 的节点取自线本身，而草稿需要「线是平滑跑线、点是手点航点」
     * 两种粒度并存，所以单独开一个入口。默认退化成只画线，未接入的实现不会因此少东西。
     */
    default void renderDraft(List<GeoPoint> loopPoints, @Nullable List<GeoPoint> vertices) {
        renderRoute(loopPoints, true, false);
    }

    void fitRoute(List<GeoPoint> points);

    /** 把镜头移到某个点并放大（定位到当前位置、外部跳转都用它）。 */
    void focusOn(GeoPoint point);

    void renderRunner(@Nullable GeoPoint position);

    void followRunner(@Nullable GeoPoint position);

    /**
     * 开关镜头跟随：运行中每次模拟位置更新都让镜头追上跑者。
     *
     * <p>用户手动拖动地图会在地图实现里自动关闭；点「定位当前位置」或重新传送时由界面再次打开。
     */
    default void setFollowRunner(boolean follow) {
    }

    @Nullable
    GeoPoint cameraCenter();

    boolean isVisible(GeoPoint point);

    void onStart();

    void onResume();

    void onPause();

    void onStop();

    void onDestroy();

    void onLowMemory();

    void onSaveInstanceState(Bundle outState);

    /** 供界面显示：当前引擎名称，例如「高德官方 SDK」或「MapLibre + 高德瓦片」。 */
    String engineLabel();
}
