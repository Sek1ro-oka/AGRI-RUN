package org.localroute.app.study;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class StudyTimetableStoreTest {

    @Test
    public void legacyMinutesArePreservedWhenScheduleStaysValid() {
        StudySchedule schedule = StudyTimetableStore.migrateLegacy(
                StudySchedule.SEASON_WINTER, 45);
        assertEquals(45, schedule.periodMinutes());
        assertEquals("08:00", schedule.startLabel(1));
        assertTrue(schedule.isValid());
    }

    @Test
    public void migrationFallsBackWhenLegacyMinutesOverflowSegment() {
        StudySchedule schedule = StudyTimetableStore.migrateLegacy(
                StudySchedule.SEASON_WINTER, 120);
        assertEquals(StudySchedule.winterDefault().periodMinutes(),
                schedule.periodMinutes());
        assertEquals("13:30", schedule.startLabel(6));
        assertTrue(schedule.isValid());
    }

    @Test
    public void outOfRangeLegacyMinutesUseSeasonDefaults() {
        assertEquals(StudySchedule.summerDefault().encode(),
                StudyTimetableStore.migrateLegacy(StudySchedule.SEASON_SUMMER, 0).encode());
        assertEquals(StudySchedule.summerDefault().encode(),
                StudyTimetableStore.migrateLegacy(StudySchedule.SEASON_SUMMER, 999).encode());
    }

    @Test
    public void longLegacyMinutesKeepFourPeriodLayoutWhenFivePeriodsOverflow() {
        StudySchedule schedule = StudyTimetableStore.migrateLegacy(
                StudySchedule.SEASON_WINTER, 65);
        assertEquals(65, schedule.periodMinutes());
        assertEquals(4, schedule.periodCount(StudySchedule.SEGMENT_MORNING));
        assertEquals(4, schedule.periodCount(StudySchedule.SEGMENT_AFTERNOON));
        assertEquals(4, schedule.periodCount(StudySchedule.SEGMENT_EVENING));
        assertTrue(schedule.isValid());
    }

    @Test
    public void legacyMinutesThatOverflowEvenOldLayoutFallBackToDefaults() {
        StudySchedule schedule = StudyTimetableStore.migrateLegacy(
                StudySchedule.SEASON_WINTER, 75);
        assertEquals(StudySchedule.winterDefault().periodMinutes(), schedule.periodMinutes());
        assertTrue(schedule.isValid());
    }
}
