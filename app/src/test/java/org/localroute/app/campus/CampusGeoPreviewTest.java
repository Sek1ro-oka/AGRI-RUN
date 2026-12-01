package org.localroute.app.campus;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * 绘制期预览几何：必须与「完成后真正保存并运行」的那条线一模一样，
 * 否则用户点「完成」的瞬间跑线会跳形。
 */
public class CampusGeoPreviewTest {

    private static final double MPU = CampusRoute.CUSTOM_METERS_PER_UNIT;

    private static List<CampusPoint> rectangle() {
        return Arrays.asList(
                new CampusPoint(120, 400),
                new CampusPoint(240, 400),
                new CampusPoint(260, 500),
                new CampusPoint(100, 500));
    }

    @Test
    public void previewMatchesSavedRouteGeometry() {
        List<CampusPoint> taps = rectangle();
        CampusRoute saved = CampusRoute.custom("route-preview", "预览对照", new ArrayList<>(taps));
        List<CampusPoint> preview = CampusGeo.previewClosed(taps);

        assertEquals(saved.points().size(), preview.size());
        for (int i = 0; i < preview.size(); i++) {
            assertEquals(saved.points().get(i).x, preview.get(i).x, 1e-9d);
            assertEquals(saved.points().get(i).y, preview.get(i).y, 1e-9d);
        }
        assertEquals(saved.lapMeters(), CampusGeo.previewLapMeters(taps, MPU), 1e-9d);
    }

    @Test
    public void fewerThanThreeTapsStayAsTapped() {
        List<CampusPoint> two = Arrays.asList(new CampusPoint(120, 400), new CampusPoint(240, 400));
        List<CampusPoint> preview = CampusGeo.previewClosed(two);

        // 还没成环时不要把两个点插值成一条曲线，原样显示用户点下的位置。
        assertEquals(2, preview.size());
        assertEquals(120d, preview.get(0).x, 1e-9d);
        assertEquals(240d, preview.get(1).x, 1e-9d);
        assertTrue(CampusGeo.previewClosed(new ArrayList<>()).isEmpty());
    }

    @Test
    public void duplicateTapDoesNotCreateWiggle() {
        List<CampusPoint> clean = rectangle();
        List<CampusPoint> doubled = new ArrayList<>(clean);
        doubled.add(2, doubled.get(1));

        // 手点重了一个点，预览几何应当与没重时完全一致。
        List<CampusPoint> cleanPreview = CampusGeo.previewClosed(clean);
        List<CampusPoint> doubledPreview = CampusGeo.previewClosed(doubled);
        assertEquals(cleanPreview.size(), doubledPreview.size());
        for (int i = 0; i < cleanPreview.size(); i++) {
            assertEquals(cleanPreview.get(i).x, doubledPreview.get(i).x, 1e-9d);
            assertEquals(cleanPreview.get(i).y, doubledPreview.get(i).y, 1e-9d);
        }
        assertEquals(CampusGeo.previewLapMeters(clean, MPU),
                CampusGeo.previewLapMeters(doubled, MPU), 1e-9d);
    }

    @Test
    public void handShakeSpikeIsCorrectedAway() {
        List<CampusPoint> taps = new ArrayList<>(Arrays.asList(
                new CampusPoint(120, 400),
                new CampusPoint(240, 400),
                new CampusPoint(245, 406),
                new CampusPoint(240, 412),
                new CampusPoint(260, 500),
                new CampusPoint(100, 500)));
        List<CampusPoint> preview = CampusGeo.previewClosed(taps);

        // 平滑后采样点很多，只能确认尖刺本身没有被当成一个真节点保留下来。
        for (CampusPoint point : CampusGeo.autoCorrectClosed(taps)) {
            assertTrue("手抖尖刺应当被自动修正去掉：" + point,
                    point.distanceTo(new CampusPoint(245, 406)) > 1e-6d);
        }
        assertTrue(preview.size() > taps.size());
    }

    @Test
    public void duplicateTapCanCollapseBelowMinimumRingNodes() {
        List<CampusPoint> taps = Arrays.asList(
                new CampusPoint(0, 0), new CampusPoint(1, 0), new CampusPoint(100, 100));
        assertEquals(2, CampusGeo.autoCorrectClosed(taps).size());
        assertEquals(2, CampusGeo.previewClosed(taps).size());
        assertEquals(RouteDraftStatus.NEED_MORE_NODES, RouteDraftStatus.evaluate(
                CampusGeo.autoCorrectClosed(taps).size(),
                CampusGeo.previewLapMeters(taps, MPU), 3, 120d, 800d));
    }

    @Test
    public void previewNeverMutatesTheDraft() {
        List<CampusPoint> taps = new ArrayList<>(rectangle());
        CampusGeo.previewClosed(taps);
        CampusGeo.previewLapMeters(taps, MPU);

        // 草稿列表是界面持有的活列表，预览算完必须还是原来那几笔。
        assertEquals(4, taps.size());
        assertEquals(120d, taps.get(0).x, 1e-9d);
    }
}
