package org.localroute.app.campus;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** 绘制过程中的状态判定：节点数优先于长度，边界值按「够用」处理。 */
public class RouteDraftStatusTest {

    private static final int MIN_NODES = 3;
    private static final double MIN_METERS = 120d;
    private static final double MAX_METERS = 800d;

    private static RouteDraftStatus of(int nodes, double meters) {
        return RouteDraftStatus.evaluate(nodes, meters, MIN_NODES, MIN_METERS, MAX_METERS);
    }

    @Test
    public void noNodesIsNotShort() {
        assertEquals(RouteDraftStatus.EMPTY, of(0, 0d));
    }

    @Test
    public void nodeCountCheckedBeforeLength() {
        // 两个点无论相距多远都成不了环，先提示补节点而不是长度。
        assertEquals(RouteDraftStatus.NEED_MORE_NODES, of(2, 5000d));
        assertEquals(RouteDraftStatus.NEED_MORE_NODES, of(1, 0d));
    }

    @Test
    public void lengthBoundsInclusive() {
        assertEquals(RouteDraftStatus.TOO_SHORT, of(6, MIN_METERS - 0.01d));
        assertEquals(RouteDraftStatus.READY, of(6, MIN_METERS));
        assertEquals(RouteDraftStatus.READY, of(6, MAX_METERS));
        assertEquals(RouteDraftStatus.TOO_LONG, of(6, MAX_METERS + 0.01d));
    }

    @Test
    public void unusableLengthCountsAsTooShort() {
        assertEquals(RouteDraftStatus.TOO_SHORT, of(6, Double.NaN));
        assertEquals(RouteDraftStatus.TOO_SHORT, of(6, Double.POSITIVE_INFINITY));
        assertEquals(RouteDraftStatus.TOO_SHORT, of(6, -5d));
    }

    @Test
    public void onlyReadyIsSavable() {
        assertTrue(of(6, 400d).isSavable());
        for (RouteDraftStatus status : RouteDraftStatus.values()) {
            assertEquals(RouteDraftStatus.READY == status, status.isSavable());
        }
    }

    @Test
    public void missingAndExcessMeters() {
        assertEquals(30d, RouteDraftStatus.metersShortOf(90d, MIN_METERS), 1e-9d);
        assertEquals(0d, RouteDraftStatus.metersShortOf(120d, MIN_METERS), 1e-9d);
        assertEquals(0d, RouteDraftStatus.metersShortOf(Double.NaN, MIN_METERS), 1e-9d);
        assertEquals(100d, RouteDraftStatus.metersOverOf(900d, MAX_METERS), 1e-9d);
        assertEquals(0d, RouteDraftStatus.metersOverOf(800d, MAX_METERS), 1e-9d);
        assertEquals(0d, RouteDraftStatus.metersOverOf(Double.NaN, MAX_METERS), 1e-9d);
    }

    @Test
    public void shortOfAndOverOfNeverBothPositive() {
        List<Double> samples = Arrays.asList(0d, 5d, 119.9d, 120d, 400d, 800d, 1200d);
        for (double meters : samples) {
            assertFalse("同一个长度不该既提示太短又提示太长：" + meters,
                    RouteDraftStatus.metersShortOf(meters, MIN_METERS) > 0d
                            && RouteDraftStatus.metersOverOf(meters, MAX_METERS) > 0d);
        }
    }
}
