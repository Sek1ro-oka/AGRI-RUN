package org.localroute.app.campus;

import org.junit.Test;
import org.localroute.core.GeoPoint;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * 导入轨迹的建模与存取：轨迹要保持记录原样，既不按手抖标准修点，也不平滑成圆。
 */
public class CampusTrackImportTest {

    private static final double MPU = CampusRoute.CUSTOM_METERS_PER_UNIT;

    /** 沿边加密的矩形（设计单位）：120,400 → 240,400 → 260,500 → 100,500。 */
    private static List<CampusPoint> denseRectangle() {
        List<CampusPoint> points = new ArrayList<>();
        points.add(new CampusPoint(120, 400));
        points.add(new CampusPoint(180, 400));
        points.add(new CampusPoint(240, 400));
        points.add(new CampusPoint(250, 450));
        points.add(new CampusPoint(260, 500));
        points.add(new CampusPoint(180, 500));
        points.add(new CampusPoint(100, 500));
        return points;
    }

    private static List<GeoPoint> toGeo(List<CampusPoint> points) {
        return CampusGeo.toGeoList(points, MPU);
    }

    @Test
    public void simplifyDropsCollinearButKeepsCorners() {
        List<CampusPoint> simplified = CampusGeo.simplify(denseRectangle(), 2d);
        List<CampusPoint> corners = Arrays.asList(
                new CampusPoint(120, 400), new CampusPoint(240, 400),
                new CampusPoint(260, 500), new CampusPoint(100, 500));

        assertEquals(corners.size(), simplified.size());
        for (int i = 0; i < corners.size(); i++) {
            assertEquals(corners.get(i).x, simplified.get(i).x, 1e-9d);
            assertEquals(corners.get(i).y, simplified.get(i).y, 1e-9d);
        }
    }

    @Test
    public void simplifyKeepsEndsAndIgnoresBadTolerance() {
        List<CampusPoint> line = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            line.add(new CampusPoint(i * 5, 0));
        }
        List<CampusPoint> simplified = CampusGeo.simplify(line, 2d);

        assertEquals(2, simplified.size());
        assertEquals(0d, simplified.get(0).x, 1e-9d);
        assertEquals(95d, simplified.get(1).x, 1e-9d);
        // 容差非法时原样返回，不要把用户数据吃掉。
        assertEquals(line.size(), CampusGeo.simplify(line, 0d).size());
        assertEquals(line.size(), CampusGeo.simplify(line, Double.NaN).size());
        assertTrue(CampusGeo.simplify(null, 2d).isEmpty());
        assertEquals(2, CampusGeo.simplify(Arrays.asList(line.get(0), line.get(1)), 2d).size());
    }

    @Test
    public void decimateBoundsTheCountButKeepsEnds() {
        List<CampusPoint> many = new ArrayList<>();
        for (int i = 0; i < 1000; i++) {
            many.add(new CampusPoint(i, i % 7));
        }
        List<CampusPoint> thinned = CampusGeo.decimate(many, 400);

        assertEquals(400, thinned.size());
        assertEquals(0d, thinned.get(0).x, 1e-9d);
        assertEquals(999d, thinned.get(thinned.size() - 1).x, 1e-9d);
        assertEquals(many.size(), CampusGeo.decimate(many, many.size()).size());
        assertTrue(CampusGeo.decimate(null, 10).isEmpty());
    }

    @Test
    public void trackKeepsGeometryWithoutSmoothing() {
        List<CampusPoint> drawn = denseRectangle();
        CampusRoute track = CampusRoute.fromTrack("track-1", "导入的一圈", toGeo(drawn));

        // 抽稀只去共线的中间点，拐角必须原样在，且不产生平滑采样点。
        assertEquals(4, track.points().size());
        assertEquals(track.points(), track.waypointsForSave());
        assertEquals(CampusGeo.perimeterMeters(Arrays.asList(
                        new CampusPoint(120, 400), new CampusPoint(240, 400),
                        new CampusPoint(260, 500), new CampusPoint(100, 500)), MPU),
                track.lapMeters(), 1e-6d);
        assertTrue(track.isTrack());
        assertFalse(track.isPreset());
    }

    @Test
    public void trackBoundsHugeFiles() {
        List<GeoPoint> huge = new ArrayList<>();
        for (int i = 0; i < 5000; i++) {
            double angle = i * 2d * Math.PI / 5000d;
            huge.add(CampusGeo.toGeo(new CampusPoint(180 + 60 * Math.cos(angle),
                    450 + 60 * Math.sin(angle)), MPU));
        }
        CampusRoute track = CampusRoute.fromTrack("track-big", "密轨迹", huge);

        assertTrue(track.points().size() <= CampusRoute.TRACK_MAX_POINTS);
        assertTrue(track.lapMeters() > 0d);
    }

    @Test
    public void tooFewOrTooStraightTrackIsRejected() {
        assertNull(CampusRoute.fromTrack("two", "两点",
                toGeo(Arrays.asList(new CampusPoint(0, 0), new CampusPoint(100, 0)))));
        assertNull(CampusRoute.fromTrack("straight", "共线",
                toGeo(Arrays.asList(new CampusPoint(0, 0), new CampusPoint(50, 0),
                        new CampusPoint(100, 0)))));
    }

    @Test
    public void closureMetersReportsOpenGap() {
        CampusRoute open = CampusRoute.fromTrack("open", "开放",
                toGeo(Arrays.asList(new CampusPoint(0, 0), new CampusPoint(100, 0),
                        new CampusPoint(0, 50))));
        assertNotNull(open);
        assertEquals(45d, open.closureMeters(), 0.2d);

        List<GeoPoint> closed = toGeo(denseRectangle());
        closed.add(closed.get(0));
        CampusRoute loop = CampusRoute.fromTrack("loop", "闭环", closed);
        assertNotNull(loop);
        assertEquals(0d, loop.closureMeters(), 1e-6d);
    }

    @Test
    public void drawnRouteIsNotATrack() {
        assertFalse(CampusRoute.custom("c", "画的", denseRectangle()).isTrack());
        assertFalse(CampusRoute.preset("p", "预设", denseRectangle()).isTrack());
    }

    @Test
    public void trackSurvivesStorageUntouched() {
        CampusRoute track = CampusRoute.fromTrack("track-2", "操场外圈", toGeo(denseRectangle()));
        List<CampusRoute> decoded = CampusRouteCodec.decode(
                CampusRouteCodec.encode(Arrays.asList(track)));

        assertEquals(1, decoded.size());
        CampusRoute after = decoded.get(0);
        assertTrue("重新读回必须还认得它是轨迹", after.isTrack());
        assertEquals(track.points().size(), after.points().size());
        assertEquals(track.lapMeters(), after.lapMeters(), 1e-9d);
        for (int i = 0; i < track.points().size(); i++) {
            assertEquals(track.points().get(i).x, after.points().get(i).x, 1e-9d);
            assertEquals(track.points().get(i).y, after.points().get(i).y, 1e-9d);
        }
    }

    @Test
    public void renameKeepsTrackKind() {
        CampusRoute track = CampusRoute.fromTrack("track-3", "旧名", toGeo(denseRectangle()));
        CampusRoute renamed = track.renamed("  新名  ");

        assertEquals("新名", renamed.name());
        assertTrue(renamed.isTrack());
        assertEquals(track.lapMeters(), renamed.lapMeters(), 1e-9d);
        assertEquals(track.points().size(), renamed.points().size());
    }

    /** GPX 文本到可跑路线的整条链路：解析 → 建模 → 与地图/引擎之间的坐标仍是 WGS-84。 */
    @Test
    public void gpxTextBecomesARunnableTrack() throws Exception {
        List<GeoPoint> recorded = toGeo(denseRectangle());
        String xml = org.localroute.core.GpxCodec.export(recorded, "操场外圈");

        List<GeoPoint> parsed = org.localroute.core.GpxCodec.parse(xml).points();
        CampusRoute track = CampusRoute.fromTrack("track-gpx", "操场外圈", parsed);

        assertEquals(recorded.size(), parsed.size());
        assertEquals(4, track.points().size());
        // GPX 只写 6 位小数（约 0.1 米），比对要留出这点量化误差。
        double expected = CampusGeo.perimeterMeters(Arrays.asList(
                new CampusPoint(120, 400), new CampusPoint(240, 400),
                new CampusPoint(260, 500), new CampusPoint(100, 500)), MPU);
        assertEquals(expected, track.lapMeters(), 1d);
        // 运行期取的是 WGS-84：导入的坐标不能被坐标偏移或设计单位换算带偏。
        GeoPoint first = track.geoPoints().get(0);
        assertEquals(120d, CampusGeo.toDesign(first, MPU).x, 0.2d);
        assertEquals(400d, CampusGeo.toDesign(first, MPU).y, 0.2d);
    }
}
