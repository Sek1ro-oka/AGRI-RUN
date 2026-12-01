package org.localroute.app.widget;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.localroute.app.study.DayAdjustment;
import org.localroute.app.study.StudySchedule;
import org.localroute.app.study.TimetableCourse;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.Collections;
import java.util.List;

public class TimetableWidgetRefreshPlanTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 18);
    private static final LocalDate SEMESTER_START = TODAY.with(
            TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));

    private static LocalDateTime at(int hour, int minute) {
        return LocalDateTime.of(TODAY, LocalTime.of(hour, minute));
    }

    private static TimetableCourse course(String name, int start, int end) {
        return TimetableCourse.create(name, "", "", TODAY.getDayOfWeek().getValue(),
                start, end, "1-16");
    }

    private static LocalDateTime trigger(List<TimetableCourse> courses, LocalDateTime now,
                                         List<DayAdjustment> adjustments) {
        return TimetableWidgetRefreshPlan.nextTrigger(courses, StudySchedule.winterDefault(),
                SEMESTER_START, 20, now, adjustments);
    }

    @Test
    public void currentClassEndsAtNextTrigger() {
        assertEquals(LocalDateTime.of(TODAY, LocalTime.of(10, 35)),
                trigger(Collections.singletonList(course("当前课", 3, 3)), at(10, 10),
                        Collections.emptyList()));
    }

    @Test
    public void nextClassStartBeatsMidnight() {
        assertEquals(LocalDateTime.of(TODAY, LocalTime.of(13, 30)),
                trigger(Collections.singletonList(course("下午课", 6, 6)), at(12, 0),
                        Collections.emptyList()));
    }

    @Test
    public void afterLastClassFallsBackToMidnight() {
        assertEquals(TODAY.plusDays(1).atStartOfDay(),
                trigger(Collections.singletonList(course("早课", 1, 2)), at(20, 0),
                        Collections.emptyList()));
    }

    @Test
    public void emptyTimetableFallsBackToMidnight() {
        assertEquals(TODAY.plusDays(1).atStartOfDay(),
                trigger(Collections.emptyList(), at(9, 0), Collections.emptyList()));
    }

    @Test
    public void holidayFallsBackToMidnight() {
        assertEquals(TODAY.plusDays(1).atStartOfDay(),
                trigger(Collections.singletonList(course("早课", 1, 2)), at(9, 0),
                        Collections.singletonList(DayAdjustment.holiday(TODAY))));
    }

    @Test
    public void futureClassStillWaitsForMidnightCheckpoint() {
        int tomorrow = TODAY.plusDays(1).getDayOfWeek().getValue();
        TimetableCourse nextDay = TimetableCourse.create("明日课", "", "",
                tomorrow, 1, 2, "1-16");
        assertEquals(TODAY.plusDays(1).atStartOfDay(),
                trigger(Collections.singletonList(nextDay), at(20, 0),
                        Collections.emptyList()));
    }
}
