package org.localroute.app.widget;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.localroute.app.study.DayAdjustment;
import org.localroute.app.study.SemesterCalendar;
import org.localroute.app.study.StudySchedule;
import org.localroute.app.study.TimetableCourse;
import org.localroute.app.study.TimetableDay;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 课程表 4×2 小组件的纯 Java 数据：今天剩余课程 + 下一个有课日。
 *
 * <p>左栏只保留当前/下一节及之后的课，已结束的课不再显示；右侧仍展示下一个有课日的
 * 完整课程。高度不够时只截断后面的课，并显示「后面还有 N 节」。
 *
 * <p>课程仍由 {@link TimetableDay} 统一裁出，作息与调课复用同一套；纯 Java，可在 JVM 逐条断言。
 */
public final class TimetableWidgetWidePlan {

    /** 右栏向后找下一个有课日的范围。 */
    public static final int HORIZON_DAYS = 7;
    public static final int MIN_ROWS = 1;
    public static final int MAX_ROWS = 3;
    /** 日期头、区块标题与内边距大约占掉的 dp。 */
    private static final int CHROME_DP = 58;
    /** 一张课程卡（时间、课程名、地点三行）约占的 dp。 */
    private static final int ROW_DP = 38;

    /** 一节课。 */
    public static final class Slot {
        private final TimetableCourse course;
        private final LocalDate day;
        private final int startMinutes;
        private final int endMinutes;
        private final boolean live;

        private Slot(TimetableCourse course, LocalDate day, int startMinutes, int endMinutes,
                     boolean live) {
            this.course = course;
            this.day = day;
            this.startMinutes = startMinutes;
            this.endMinutes = endMinutes;
            this.live = live;
        }

        @NonNull public TimetableCourse course() {
            return course;
        }

        @NonNull public LocalDate day() {
            return day;
        }

        public int startMinutes() {
            return startMinutes;
        }

        public int endMinutes() {
            return endMinutes;
        }

        /** 今天正在上的那节；右栏的未来课永远为 false。 */
        public boolean live() {
            return live;
        }

        @NonNull public String startLabel() {
            return StudySchedule.formatMinutes(startMinutes);
        }

        @NonNull public String endLabel() {
            return StudySchedule.formatMinutes(endMinutes);
        }

        @NonNull public String timeLabel() {
            return startLabel() + "-" + endLabel();
        }
    }

    /** 下一个有课日的完整课程列表。 */
    public static final class Day {
        private final LocalDate date;
        private final List<Slot> slots;

        private Day(LocalDate date, List<Slot> slots) {
            this.date = date;
            this.slots = Collections.unmodifiableList(slots);
        }

        @NonNull public LocalDate date() {
            return date;
        }

        @NonNull public List<Slot> slots() {
            return slots;
        }

        public int total() {
            return slots.size();
        }
    }

    private final boolean notImported;
    private final LocalDate today;
    private final int teachingWeek;
    private final boolean weekKnown;
    private final boolean semesterDone;
    private final boolean todayClosed;
    private final int todayTotal;
    private final int todayFinished;
    private final int nowMinutes;
    private final List<Slot> todaySlots;
    private final List<Slot> todayUpcoming;
    private final Day nextDay;

    private TimetableWidgetWidePlan(boolean notImported, LocalDate today, int teachingWeek,
                                    boolean weekKnown, boolean semesterDone, boolean todayClosed,
                                    int todayTotal, int todayFinished, int nowMinutes,
                                    List<Slot> todaySlots, List<Slot> todayUpcoming,
                                    @Nullable Day nextDay) {
        this.notImported = notImported;
        this.today = today;
        this.teachingWeek = teachingWeek;
        this.weekKnown = weekKnown;
        this.semesterDone = semesterDone;
        this.todayClosed = todayClosed;
        this.todayTotal = todayTotal;
        this.todayFinished = todayFinished;
        this.nowMinutes = nowMinutes;
        this.todaySlots = Collections.unmodifiableList(todaySlots);
        this.todayUpcoming = Collections.unmodifiableList(todayUpcoming);
        this.nextDay = nextDay;
    }

    @NonNull
    public static TimetableWidgetWidePlan of(@NonNull List<TimetableCourse> courses,
                                             @NonNull StudySchedule schedule,
                                             @Nullable LocalDate semesterStart,
                                             int totalWeeks,
                                             @NonNull LocalDate today,
                                             int nowMinutes,
                                             @NonNull List<DayAdjustment> adjustments) {
        int week = SemesterCalendar.teachingWeek(semesterStart, today, totalWeeks);
        boolean weekKnown = semesterStart != null;
        boolean closed = TimetableDay.isClosed(today, adjustments);
        if (courses.isEmpty()) {
            return new TimetableWidgetWidePlan(true, today, week, weekKnown, false, closed,
                    0, 0, nowMinutes, Collections.emptyList(), Collections.emptyList(), null);
        }
        boolean semesterDone = semesterStart != null
                && !today.isBefore(SemesterCalendar.mondayOf(semesterStart)
                .plusWeeks(totalWeeks));

        List<Slot> allToday = slotsOn(schedule, courses, semesterStart, totalWeeks, today,
                adjustments, nowMinutes);
        List<Slot> upcoming = new ArrayList<>();
        int finished = 0;
        for (Slot slot : allToday) {
            if (slot.endMinutes() <= nowMinutes) {
                finished++;
            } else {
                upcoming.add(slot);
            }
        }
        Day next = semesterDone ? null
                : nextClassDay(schedule, courses, semesterStart, totalWeeks, today, adjustments);
        return new TimetableWidgetWidePlan(false, today, week, weekKnown, semesterDone, closed,
                allToday.size(), finished, nowMinutes, allToday, upcoming, next);
    }

    public boolean notImported() {
        return notImported;
    }

    @NonNull public LocalDate today() {
        return today;
    }

    public int teachingWeek() {
        return teachingWeek;
    }

    public boolean weekKnown() {
        return weekKnown;
    }

    /** 是否已经过了本学期总周数。 */
    public boolean semesterDone() {
        return semesterDone;
    }

    public boolean todayClosed() {
        return todayClosed;
    }

    /** 今天课程总数，含已结束的；只用来判空和说明。 */
    public int todayTotal() {
        return todayTotal;
    }

    /** 今天已结束的课程数；标题「已上 N 节」用它。 */
    public int todayFinished() {
        return todayFinished;
    }

    /** 今天还没结束的课（含正在上的），按时间顺序。 */
    @NonNull public List<Slot> todayUpcoming() {
        return todayUpcoming;
    }

    /** 今天有课但已经全部结束。 */
    public boolean todayDone() {
        return todayTotal > 0 && todayUpcoming.isEmpty();
    }

    /** 今天的完整课程，包含已经结束的，按时间顺序。 */
    @NonNull public List<Slot> todaySlots() {
        return todaySlots;
    }

    @Nullable public Slot currentToday() {
        for (Slot slot : todaySlots) {
            if (slot.live()) {
                return slot;
            }
        }
        return null;
    }

    @Nullable public Slot nextToday() {
        for (Slot slot : todaySlots) {
            if (slot.startMinutes() > nowMinutes) {
                return slot;
            }
        }
        return null;
    }

    /** 今天要高亮的一节：正在上的优先，否则下一节；全上完时为 null。 */
    @Nullable public Slot highlightedToday() {
        Slot current = currentToday();
        return current != null ? current : nextToday();
    }

    /** 下一个有课日；{@link #HORIZON_DAYS} 天内没有则为 null。 */
    @Nullable public Day nextDay() {
        return nextDay;
    }

    /**
     * 组件高度换算成每栏最多几行。4×2/4×3 约两到三行，110dp 左右退化为一行；上下限收在 1～3。
     */
    public static int maxRows(int heightDp) {
        int rows = (heightDp - CHROME_DP) / ROW_DP;
        return Math.max(MIN_ROWS, Math.min(MAX_ROWS, rows));
    }

    @NonNull
    private static List<Slot> slotsOn(@NonNull StudySchedule schedule,
                                      @NonNull List<TimetableCourse> courses,
                                      @Nullable LocalDate semesterStart, int totalWeeks,
                                      @NonNull LocalDate day,
                                      @NonNull List<DayAdjustment> adjustments,
                                      int nowMinutes) {
        List<Slot> slots = new ArrayList<>();
        for (TimetableCourse course : TimetableDay.classesOn(courses, day, semesterStart,
                totalWeeks, adjustments)) {
            if (course.startPeriod() > schedule.totalPeriods()) {
                continue;
            }
            int start = schedule.periodStartMinutes(course.startPeriod());
            int end = schedule.periodEndMinutes(
                    Math.min(course.endPeriod(), schedule.totalPeriods()));
            end = Math.max(start, end);
            boolean live = nowMinutes >= 0 && start <= nowMinutes && nowMinutes < end;
            slots.add(new Slot(course, day, start, end, live));
        }
        slots.sort(Comparator.comparingInt(Slot::startMinutes)
                .thenComparing(slot -> slot.course().name()));
        return slots;
    }

    @Nullable
    private static Day nextClassDay(@NonNull StudySchedule schedule,
                                    @NonNull List<TimetableCourse> courses,
                                    @Nullable LocalDate semesterStart, int totalWeeks,
                                    @NonNull LocalDate today,
                                    @NonNull List<DayAdjustment> adjustments) {
        for (int offset = 1; offset <= HORIZON_DAYS; offset++) {
            LocalDate day = today.plusDays(offset);
            if (TimetableDay.isClosed(day, adjustments)) {
                continue;
            }
            List<Slot> slots = slotsOn(schedule, courses, semesterStart, totalWeeks, day,
                    adjustments, -1);
            if (!slots.isEmpty()) {
                return new Day(day, slots);
            }
        }
        return null;
    }
}
