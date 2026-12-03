package org.localroute.app.study;

import org.junit.Test;
import org.localroute.core.GeoPoint;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * 「现在该去哪个教室」：±10 分钟窗口、正在上的课兜底、教室坐标能查到与否。
 *
 * <p>钟点沿用 {@link StudySchedule#winterDefault()}：上午 08:00 起、45 分钟一节、
 * 普通课间 5 分钟、第 3 节前 15 分钟大课间，所以第 1 节 08:00–08:45、第 2 节 08:50–09:35。
 */
public class ClassroomSpotTest {

    private static final LocalDate WEEK_ONE_MONDAY = LocalDate.of(2026, 9, 7);
    private static final StudySchedule WINTER = StudySchedule.winterDefault();
    private static final List<DayAdjustment> NONE = Collections.emptyList();
    private static final GeoPoint TEACH_6 = new GeoPoint(30.26384d, 119.71820d);

    private static TimetableCourse course(String location, int weekday, int start, int end) {
        return TimetableCourse.create("高等数学", "", location, weekday, start, end, "1-16");
    }

    private static ClassroomSpot.Spot current(List<TimetableCourse> courses, int nowMinutes,
                                              int windowMinutes) {
        return ClassroomSpot.current(courses, WINTER, WEEK_ONE_MONDAY, 16, NONE,
                WEEK_ONE_MONDAY, nowMinutes, windowMinutes);
    }

    @Test
    public void ofResolvesPointForMeasuredBuilding() {
        ClassroomSpot.Spot spot = ClassroomSpot.of(course("教6-305", 1, 1, 1), WINTER, 500);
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
        ClassroomSpot.Spot spot = ClassroomSpot.of(course("学3-105", 1, 1, 2), WINTER, 470);
        assertEquals("学3", spot.building());
        assertNull(spot.point());
        assertFalse(spot.hasPoint());
        assertFalse(spot.inProgress());
        assertEquals(10, spot.minutesUntilStart(470));
    }

    @Test
    public void ofHandlesUnrecognisedClassroom() {
        ClassroomSpot.Spot spot = ClassroomSpot.of(course("实验楼305", 1, 1, 2), WINTER, 470);
        assertEquals("", spot.building());
        assertNull(spot.point());
        assertFalse(spot.hasPoint());
    }

    @Test
    public void currentIsNullOutsideWindow() {
        // 第 1 节 08:00 开始，07:40 还差 20 分钟，10 分钟窗口里什么都没有。
        assertNull(current(Collections.singletonList(course("教6-305", 1, 1, 2)), 460, 10));
    }

    @Test
    public void currentIncludesWindowEdge() {
        ClassroomSpot.Spot spot = current(
                Collections.singletonList(course("教6-305", 1, 1, 2)), 470, 10);
        assertTrue(spot != null);
        assertFalse(spot.inProgress());
        assertEquals(10, spot.minutesUntilStart(470));
        assertEquals(TEACH_6, spot.point());
    }

    @Test
    public void currentFallsBackToLiveClass() {
        // 08:20：第 1 节正在上，第 2 节还有 30 分钟，10 分钟窗口里没有即将开始的课。
        ClassroomSpot.Spot spot = current(
                Collections.singletonList(course("教6-305", 1, 1, 2)), 500, 10);
        assertTrue(spot != null);
        assertTrue(spot.inProgress());
        assertEquals(1, spot.course().startPeriod());
    }

    @Test
    public void currentPrefersNearestUpcomingOverLiveClass() {
        // 把窗口放大到 60 分钟：第 2 节只剩 30 分钟，比「正在上的第 1 节」更该去。
        List<TimetableCourse> courses = java.util.Arrays.asList(
                course("教6-305", 1, 1, 1), course("教1-201", 1, 2, 2));
        ClassroomSpot.Spot spot = current(courses, 500, 60);
        assertTrue(spot != null);
        assertFalse(spot.inProgress());
        assertEquals(2, spot.course().startPeriod());
        assertEquals(ClassroomDirectory.BUILDING_TEACH_1_5, spot.building());
    }

    @Test
    public void currentIgnoresOtherWeekdays() {
        // 周二的课不应该在周一出现；没有课时返回 null 而不是硬凑一节。
        assertNull(current(Collections.singletonList(course("教6-305", 2, 1, 2)), 470, 10));
    }

    @Test
    public void currentSkipsPeriodsBeyondSchedule() {
        // 作息只排到第 12 节时，第 13 节的课没有钟点可算，直接跳过。
        assertNull(current(Collections.singletonList(course("教6-305", 1, 13, 14)), 470, 10));
    }
}
