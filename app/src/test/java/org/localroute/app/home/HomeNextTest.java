package org.localroute.app.home;

import org.junit.Test;
import org.localroute.app.study.DayAdjustment;
import org.localroute.app.study.StudySchedule;
import org.localroute.app.study.TimetableCourse;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * 首页「下一节课」大卡与「之后」今明清单：正在上课/等下一节/今天上完/周末/放假/未导入，
 * 以及大卡那节不在「之后」里重复出现。
 */
public class HomeNextTest {

    /** 2026-09-07 是星期一，第 1 周。 */
    private static final LocalDate MONDAY = LocalDate.of(2026, 9, 7);
    private static final LocalDate WEDNESDAY = LocalDate.of(2026, 9, 9);
    private static final LocalDate THURSDAY = LocalDate.of(2026, 9, 10);
    private static final LocalDate FRIDAY = LocalDate.of(2026, 9, 11);
    private static final int TOTAL_WEEKS = 20;
    private static final StudySchedule WINTER = StudySchedule.winterDefault();

    private static TimetableCourse course(String id, int weekday, int start, int end) {
        return course(id, weekday, start, end, "1-20");
    }

    private static TimetableCourse weekCourse(String id, int weekday, int start, int end) {
        return course(id, weekday, start, end, "1");
    }

    private static TimetableCourse course(String id, int weekday, int start, int end,
                                          String weeks) {
        return new TimetableCourse(id, "课程" + id, "杨慧", "教一北205", weekday, start, end,
                weeks);
    }

    /** 今天 a/b/c/d，明天 e/f/g，周五 h/i。 */
    private static List<TimetableCourse> weekdays() {
        return new ArrayList<>(Arrays.asList(
                course("a", 3, 1, 2), course("b", 3, 3, 4),
                course("c", 3, 6, 7), course("d", 3, 8, 9),
                course("e", 4, 1, 2), course("f", 4, 3, 4), course("g", 4, 10, 11),
                course("h", 5, 3, 4), course("i", 5, 6, 7)));
    }

    private static HomeNext.Plan plan(List<TimetableCourse> courses, LocalDate today, int now) {
        return HomeNext.of(courses, WINTER, MONDAY, TOTAL_WEEKS,
                Collections.emptyList(), today, now);
    }

    private static List<String> titles(List<HomeAgenda.Item> items) {
        List<String> titles = new ArrayList<>();
        for (HomeAgenda.Item item : items) {
            titles.add(item.title());
        }
        return titles;
    }

    @Test
    public void notImportedHasNeitherHeroNorAfter() {
        HomeNext.Plan plan = plan(Collections.emptyList(), WEDNESDAY, 10 * 60 + 30);

        assertTrue(plan.notImported());
        assertNull(plan.hero());
        assertTrue(plan.after().isEmpty());
        assertEquals(0, plan.todayTotal());
    }

    @Test
    public void liveClassIsHeroAndAfterKeepsTodayAndTomorrowOnly() {
        // 10:30：a（1-2 节）已结束，b（3-4 节 9:50-11:25）正在上。
        HomeNext.Plan plan = plan(weekdays(), WEDNESDAY, 10 * 60 + 30);

        assertFalse(plan.notImported());
        assertTrue(plan.heroLive());
        assertEquals("课程b", plan.hero().course().name());
        assertEquals(WEDNESDAY, plan.hero().day());
        assertEquals(55, plan.heroMinutes());
        assertEquals(4, plan.todayTotal());
        // 之后 = 今天 c/d + 明天 e/f/g；周五的课不进首页，正在上的 b 不重复。
        assertEquals(Arrays.asList("课程c", "课程d", "课程e", "课程f", "课程g"),
                titles(plan.after()));
        assertEquals(WEDNESDAY, plan.after().get(0).day());
        assertEquals(THURSDAY, plan.after().get(2).day());
        assertEquals("15:05", plan.after().get(0).endLabel());
    }

    @Test
    public void upcomingTodayCountsDownAndSkipsHero() {
        // 9:40：a 已结束，b 9:50 上课，倒计时 10 分钟。
        HomeNext.Plan plan = plan(weekdays(), WEDNESDAY, 9 * 60 + 40);

        assertFalse(plan.heroLive());
        assertEquals("课程b", plan.hero().course().name());
        assertEquals(WEDNESDAY, plan.hero().day());
        assertEquals(10, plan.heroMinutes());
        assertEquals(Arrays.asList("课程c", "课程d", "课程e", "课程f", "课程g"),
                titles(plan.after()));
        assertFalse(plan.todayDone());
    }

    @Test
    public void eveningHeroIsTomorrowFirstClass() {
        // 23:00：今天的课全上完，大卡是明天 8:00 的 e。
        HomeNext.Plan plan = plan(weekdays(), WEDNESDAY, 23 * 60);

        assertFalse(plan.heroLive());
        assertEquals("课程e", plan.hero().course().name());
        assertEquals(THURSDAY, plan.hero().day());
        assertEquals(9 * 60, plan.heroMinutes());
        assertTrue(plan.todayDone());
        assertEquals(Arrays.asList("课程f", "课程g"), titles(plan.after()));
        for (HomeAgenda.Item item : plan.after()) {
            assertEquals(THURSDAY, item.day());
        }
    }

    @Test
    public void weekendHeroBeyondTomorrowLeavesAfterEmpty() {
        // 周五 22:00，只有下周一有课：大卡跨到三天后，今明清单为空。
        HomeNext.Plan plan = plan(new ArrayList<>(Collections.singletonList(
                course("m", 1, 3, 4))), FRIDAY, 22 * 60);

        assertEquals(LocalDate.of(2026, 9, 14), plan.hero().day());
        assertEquals(3590, plan.heroMinutes());
        assertTrue(plan.after().isEmpty());
        assertFalse(plan.todayDone());
    }

    @Test
    public void noClassesWithinHorizonHasNoHero() {
        // 只有第 1 周周三的课；第 3 周看时未来 7 天都没有课。
        HomeNext.Plan plan = plan(new ArrayList<>(Collections.singletonList(
                weekCourse("a", 3, 1, 2))), MONDAY.plusWeeks(2), 10 * 60 + 30);

        assertFalse(plan.notImported());
        assertNull(plan.hero());
        assertTrue(plan.after().isEmpty());
        assertEquals(0, plan.todayTotal());
        assertFalse(plan.todayDone());
    }

    @Test
    public void holidayTodaySkipsToTomorrow() {
        List<TimetableCourse> courses = new ArrayList<>(Arrays.asList(
                weekCourse("a", 3, 1, 2), weekCourse("e", 4, 1, 2), weekCourse("f", 4, 3, 4)));
        HomeNext.Plan plan = HomeNext.of(courses, WINTER, MONDAY, TOTAL_WEEKS,
                Collections.singletonList(DayAdjustment.holiday(WEDNESDAY)), WEDNESDAY,
                10 * 60 + 30);

        assertTrue(plan.todayClosed());
        assertEquals(0, plan.todayTotal());
        assertEquals("课程e", plan.hero().course().name());
        assertEquals(THURSDAY, plan.hero().day());
        assertEquals(Collections.singletonList("课程f"), titles(plan.after()));
    }

    @Test
    public void holidayTomorrowKeepsOnlyTodayRemaining() {
        List<DayAdjustment> holidays = Collections.singletonList(DayAdjustment.holiday(THURSDAY));
        HomeNext.Plan plan = HomeNext.of(weekdays(), WINTER, MONDAY, TOTAL_WEEKS,
                holidays, WEDNESDAY, 10 * 60 + 30);

        assertTrue(plan.heroLive());
        assertEquals(Arrays.asList("课程c", "课程d"), titles(plan.after()));
    }

    @Test
    public void duplicateSlotsOnlyExcludeHeroOnce() {
        // 同一门课同一节次出现两次（教务脏数据）：大卡那节只剔一次，另一节仍留在清单里。
        List<TimetableCourse> courses = new ArrayList<>(Arrays.asList(
                course("a", 3, 1, 2), course("b", 3, 3, 4), course("b2", 3, 3, 4)));
        // b2 与 b 名称不同则不是同一节；这里用完全相同的课名与时间模拟重复行。
        courses.set(2, new TimetableCourse("b2", "课程b", "杨慧", "教一北205", 3, 3, 4, "1-20"));
        HomeNext.Plan plan = plan(courses, WEDNESDAY, 9 * 60 + 40);

        assertEquals("课程b", plan.hero().course().name());
        assertEquals(Collections.singletonList("课程b"), titles(plan.after()));
    }
}
