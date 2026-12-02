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
 * 课程表 2×2 要展示的今天剩余课程与下一个有课日。
 *
 * <p>今天只列当前/下一节及之后的课，已结束的课不再进入列表；全部结束后切换到下一个
 * 有课日。高度不够时只截断后面的课，并显示「后面还有 N 节」。今天没有课时也展示
 * 下一个有课日。
 *
 * <p>周次过滤依赖开学日期：没设置时不做周次过滤并把 {@link #weekKnown()} 标成 false，
 * 组件据此提示「按全部周次显示」，避免因为缺一个设置项而整块空白。
 */
public final class TimetableWidgetPlan {

    /** 今天上完课后，往后最多找几天，超出就当作「近期没课」。 */
    public static final int HORIZON_DAYS = 7;

    public static final int MIN_ROWS = 1;
    public static final int MAX_ROWS = 4;
    /** 头部与内边距大约占掉的 dp。 */
    private static final int CHROME_DP = 59;
    /** 一行紧凑课程约占的 dp。 */
    private static final int ROW_DP = 30;

    public enum Status {
        /** 一条课程都没有：先去导入或手动添加。 */
        NOT_IMPORTED,
        /** 今天（或本教学周的这一天）没有课。 */
        TODAY_CLEAR,
        /** 正在上课。 */
        IN_CLASS,
        /** 今天后面还有课，正在等下一节。 */
        UPCOMING,
        /** 今天的课已经全部上完。 */
        TODAY_DONE,
        /** 本学期已经结束。 */
        SEMESTER_DONE
    }

    /** 一节课在某天的具体时间段。 */
    public static final class Slot {

        private final TimetableCourse course;
        private final LocalDate day;
        private final int startMinutes;
        private final int endMinutes;

        Slot(TimetableCourse course, LocalDate day, int startMinutes, int endMinutes) {
            this.course = course;
            this.day = day;
            this.startMinutes = startMinutes;
            this.endMinutes = endMinutes;
        }

        @NonNull
        public TimetableCourse course() {
            return course;
        }

        @NonNull
        public LocalDate day() {
            return day;
        }

        public int startMinutes() {
            return startMinutes;
        }

        public int endMinutes() {
            return endMinutes;
        }

        /** 中性时间区间文本，如 {@code 08:00-09:40}；措辞无关，可直接放进 JVM 断言。 */
        @NonNull
        public String timeLabel() {
            return startLabel() + "-" + endLabel();
        }

        @NonNull
        public String startLabel() {
            return StudySchedule.formatMinutes(startMinutes);
        }

        @NonNull
        public String endLabel() {
            return StudySchedule.formatMinutes(endMinutes);
        }
    }

    private final Status status;
    private final int teachingWeek;
    private final boolean weekKnown;
    private final List<Slot> todaySlots;
    private final List<Slot> todayUpcoming;
    private final int currentIndex;
    private final Slot next;
    private final boolean closedToday;
    private final boolean semesterDone;
    @Nullable
    private final LocalDate nextDayDate;
    private final List<Slot> nextDaySlots;

    private TimetableWidgetPlan(Status status, int teachingWeek, boolean weekKnown,
                               List<Slot> todaySlots, List<Slot> todayUpcoming,
                               int currentIndex, Slot next, boolean closedToday,
                               boolean semesterDone, @Nullable LocalDate nextDayDate,
                               List<Slot> nextDaySlots) {
        this.status = status;
        this.teachingWeek = teachingWeek;
        this.weekKnown = weekKnown;
        this.todaySlots = Collections.unmodifiableList(todaySlots);
        this.todayUpcoming = Collections.unmodifiableList(todayUpcoming);
        this.currentIndex = currentIndex;
        this.next = next;
        this.closedToday = closedToday;
        this.semesterDone = semesterDone;
        this.nextDayDate = nextDayDate;
        this.nextDaySlots = Collections.unmodifiableList(nextDaySlots);
    }

    /**
     * 算出组件内容。
     *
     * @param courses       本机课表里的全部课程
     * @param schedule      当前生效的作息（冬令时/夏令时）
     * @param semesterStart 开学第 1 周内的某天；null 表示没设置
     * @param totalWeeks    学期总周数
     * @param today         今天
     * @param nowMinutes    现在从 0 点起的分钟数
     * @param adjustments   调课与节假日：这天的例外清单，与课表页、课前提醒共用同一套算法
     */
    @NonNull
    public static TimetableWidgetPlan of(@NonNull List<TimetableCourse> courses,
                                         @NonNull StudySchedule schedule,
                                         @Nullable LocalDate semesterStart,
                                         int totalWeeks,
                                         @NonNull LocalDate today,
                                         int nowMinutes,
                                         @NonNull List<DayAdjustment> adjustments) {
        if (courses.isEmpty()) {
            return new TimetableWidgetPlan(Status.NOT_IMPORTED, 0, semesterStart != null,
                    new ArrayList<>(), new ArrayList<>(), -1, null, false,
                    false, null, new ArrayList<>());
        }
        int week = SemesterCalendar.teachingWeek(semesterStart, today, totalWeeks);
        boolean closed = TimetableDay.isClosed(today, adjustments);
        boolean semesterDone = semesterStart != null
                && !today.isBefore(SemesterCalendar.mondayOf(semesterStart)
                .plusWeeks(totalWeeks));
        List<Slot> slots = slotsOn(schedule, courses, semesterStart, totalWeeks, today,
                adjustments);
        slots.sort(Comparator.comparingInt((Slot slot) -> slot.startMinutes)
                .thenComparing(slot -> slot.course().name()));
        List<Slot> upcoming = new ArrayList<>();
        for (Slot slot : slots) {
            if (slot.endMinutes() > nowMinutes) {
                upcoming.add(slot);
            }
        }

        LocalDate nextDayDate = null;
        List<Slot> nextDaySlots = new ArrayList<>();
        if (!semesterDone) {
            for (int offset = 1; offset <= HORIZON_DAYS; offset++) {
                LocalDate day = today.plusDays(offset);
                List<Slot> daySlots = slotsOn(schedule, courses, semesterStart, totalWeeks,
                        day, adjustments);
                if (!daySlots.isEmpty()) {
                    daySlots.sort(Comparator.comparingInt((Slot slot) -> slot.startMinutes)
                            .thenComparing(slot -> slot.course().name()));
                    nextDayDate = day;
                    nextDaySlots = daySlots;
                    break;
                }
            }
        }

        if (semesterDone) {
            return new TimetableWidgetPlan(Status.SEMESTER_DONE, week, true, slots, upcoming,
                    -1, null, closed, true, null, nextDaySlots);
        }

        Slot current = null;
        int currentIndex = -1;
        Slot next = null;
        for (int i = 0; i < slots.size(); i++) {
            Slot slot = slots.get(i);
            if (current == null && slot.startMinutes() <= nowMinutes
                    && nowMinutes < slot.endMinutes()) {
                current = slot;
                currentIndex = i;
                continue;
            }
            if (slot.startMinutes() > nowMinutes) {
                next = slot;
                break;
            }
        }
        Slot nextDayFirst = nextDaySlots.isEmpty() ? null : nextDaySlots.get(0);
        if (current == null && next == null) {
            Status status = slots.isEmpty() ? Status.TODAY_CLEAR : Status.TODAY_DONE;
            return new TimetableWidgetPlan(status, week, semesterStart != null, slots, upcoming,
                    -1, nextDayFirst, closed, false, nextDayDate, nextDaySlots);
        }
        if (current != null) {
            Slot nextClass = next != null ? next : nextDayFirst;
            return new TimetableWidgetPlan(Status.IN_CLASS, week, semesterStart != null, slots,
                    upcoming, currentIndex, nextClass, closed, false, nextDayDate, nextDaySlots);
        }
        return new TimetableWidgetPlan(Status.UPCOMING, week, semesterStart != null, slots,
                upcoming, -1, next, closed, false, nextDayDate, nextDaySlots);
    }

    /** 当前这一节占今天列表的下标；不在上课时为 -1。 */
    public int currentIndex() {
        return currentIndex;
    }

    /** 正在上的这节课；不在上课时为 null。 */
    @Nullable
    public Slot current() {
        return currentIndex < 0 ? null : todaySlots.get(currentIndex);
    }

    /** 接下来要上的这节课（可能在明天或更晚）；近期内没课时为 null。 */
    @Nullable
    public Slot next() {
        return next;
    }

    /** 今天之后最近的一节；下一节在明天或更晚时为 null。 */
    @Nullable
    public Slot nextToday() {
        if (next == null || todaySlots.isEmpty()) {
            return null;
        }
        return next.day().equals(todaySlots.get(0).day()) ? next : null;
    }

    /** 今天需要高亮的一节：正在上的优先，否则下一节；全上完时为 null。 */
    @Nullable
    public Slot highlightedToday() {
        Slot current = current();
        return current != null ? current : nextToday();
    }

    @NonNull
    public Status status() {
        return status;
    }

    /** 今天第几教学周；未设置开学日期或不在学期内时为 0。 */
    public int teachingWeek() {
        return teachingWeek;
    }

    /** 能不能确定周次，即用户是否设置过开学日期。 */
    public boolean weekKnown() {
        return weekKnown;
    }

    /** 今天是不是被整日停课（节假日、运动会）：组件据此说「今天放假」而不是「今天没课」。 */
    public boolean closedToday() {
        return closedToday;
    }

    /** 今天还没结束的课程数（含正在上的那节）。 */
    public int todayRemaining() {
        return todayUpcoming.size();
    }

    /** 今天当前/下一节及之后的课程；已结束的课不在列表里。 */
    @NonNull
    public List<Slot> todayUpcoming() {
        return todayUpcoming;
    }

    /** 是否已经过了本学期总周数。 */
    public boolean semesterDone() {
        return semesterDone;
    }

    /** 下一个有课日的日期；近期没有则为 null。 */
    @Nullable
    public LocalDate nextDayDate() {
        return nextDayDate;
    }

    /** 下一个有课日的完整课程列表（已按开始时间排序）。 */
    @NonNull
    public List<Slot> nextDaySlots() {
        return nextDaySlots;
    }

    @NonNull
    public List<Slot> todaySlots() {
        return todaySlots;
    }

    /** 2×2 组件高度换算成紧凑课程行数；0/负数按默认三行。 */
    public static int rowsForHeight(int heightDp) {
        if (heightDp <= 0) {
            return 3;
        }
        int rows = (heightDp - CHROME_DP) / ROW_DP;
        return Math.max(MIN_ROWS, Math.min(MAX_ROWS, rows));
    }

    /**
     * 这天要显示的课程段。
     *
     * <p>「这天到底有什么课」交给 {@link TimetableDay}，与课前提醒、课表页共用同一套调课规则；
     * 节次超出作息的脏数据在这里被自然跳过。
     */
    private static List<Slot> slotsOn(StudySchedule schedule, List<TimetableCourse> courses,
                                      @Nullable LocalDate semesterStart, int totalWeeks,
                                      LocalDate day, List<DayAdjustment> adjustments) {
        List<Slot> slots = new ArrayList<>();
        for (TimetableCourse course : TimetableDay.classesOn(courses, day, semesterStart,
                totalWeeks, adjustments)) {
            if (course.startPeriod() > schedule.totalPeriods()) {
                continue;
            }
            int start = schedule.periodStartMinutes(course.startPeriod());
            int end = schedule.periodEndMinutes(Math.min(course.endPeriod(),
                    schedule.totalPeriods()));
            slots.add(new Slot(course, day, start, Math.max(start, end)));
        }
        return slots;
    }

}
