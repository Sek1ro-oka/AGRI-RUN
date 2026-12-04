package org.localroute.app.study;

import org.junit.Test;
import org.localroute.core.GeoPoint;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * 单节课的教室解析与「现在该不该去教室」的时间窗判定。
 *
 * <p>钟点沿用 {@link StudySchedule#winterDefault()}：上午 08:00 起、45 分钟一节、
 * 普通课间 5 分钟、第 3 节前 15 分钟大课间，所以第 1 节 08:00–08:45、第 2 节 08:50–09:35。
 */
public class ClassroomSpotTest {

    private static final StudySchedule WINTER = StudySchedule.winterDefault();
    private static final GeoPoint TEACH_6 = new GeoPoint(30.26384d, 119.71820d);

    private static TimetableCourse course(String location, int start, int end) {
        return TimetableCourse.create("高等数学", "", location, 1, start, end, "1-16");
    }

    private static ClassroomSpot.Spot spot(String location, int start, int end, int nowMinutes) {
        return ClassroomSpot.of(course(location, start, end), WINTER, nowMinutes);
    }

    @Test
    public void ofResolvesPointForMeasuredBuilding() {
        ClassroomSpot.Spot spot = spot("教6-305", 1, 1, 500);
        assertEquals(ClassroomDirectory.BUILDING_TEACH_6, spot.building());
        assertEquals(TEACH_6, spot.point());
        assertTrue(spot.hasPoint());
        // 第 1 节 08:00–08:45：500 分钟即 08:20，正在上。
        assertTrue(spot.inProgress());
        assertEquals(0, spot.minutesUntilStart(500));
        assertEquals(480, spot.startMinutes());
        assertEquals(525, spot.endMinutes());
    }

    @Test
    public void ofReportsBuildingWithoutPoint() {
        // 学3 楼栋认得出，但坐标还没实测（#153），必须能和「完全认不出」区分开。
        ClassroomSpot.Spot spot = spot("学3-105", 1, 2, 470);
        assertEquals("学3", spot.building());
        assertNull(spot.point());
        assertFalse(spot.hasPoint());
        assertFalse(spot.inProgress());
        assertEquals(10, spot.minutesUntilStart(470));
    }

    @Test
    public void ofHandlesUnrecognisedClassroom() {
        ClassroomSpot.Spot spot = spot("实验楼305", 1, 2, 470);
        assertEquals("", spot.building());
        assertNull(spot.point());
        assertFalse(spot.hasPoint());
    }

    @Test
    public void windowIncludesBoundaryLead() {
        // 第 1 节 08:00 开始，07:50 恰好提前 10 分钟：含等号，可以给入口。
        assertTrue(spot("教6-305", 1, 1, 470).withinLeadWindow(470));
    }

    @Test
    public void windowExcludesJustOutside() {
        // 07:49 还差 11 分钟：不在窗口内。
        assertFalse(spot("教6-305", 1, 1, 469).withinLeadWindow(469));
    }

    @Test
    public void windowIncludesLiveClass() {
        // 08:20 第 1 节正在上：即使距离窗口外，也算「该去教室」。
        assertTrue(spot("教6-305", 1, 1, 500).withinLeadWindow(500));
    }

    @Test
    public void windowExcludesEndedClass() {
        // 08:46 第 1 节刚下课：minutesUntilStart 会返回 0，但不能再提示「去教室」。
        ClassroomSpot.Spot spot = spot("教6-305", 1, 1, 526);
        assertFalse(spot.inProgress());
        assertFalse(spot.withinLeadWindow(526));
    }
}
