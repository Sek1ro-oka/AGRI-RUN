package org.localroute.app.home;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.localroute.app.study.DayAdjustment;
import org.localroute.app.study.StudySchedule;
import org.localroute.app.study.TimetableCourse;
import org.localroute.app.widget.TimetableWidgetPlan;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 首页「下一节课」大卡与「之后」今明清单的数据。
 *
 * <p>大卡直接复用 {@link TimetableWidgetPlan} 的状态机，与桌面小组件保持同一套判断：
 * 正在上课时展示当前课与剩余分钟，否则展示向未来 {@link TimetableWidgetPlan#HORIZON_DAYS}
 * 天找到的第一节课。「之后」只收今天未结束与明天的课，并剔除大卡那节，避免同一节课
 * 在首屏出现两次；更远的课不在首页铺开，由「完整课表」承接。
 *
 * <p>纯 Java，措辞无关：只交课程、日期与分钟数，中文标签由界面层映射，可在 JVM 逐条断言。
 */
public final class HomeNext {

    /** 一次首页课程区的结果。 */
    public static final class Plan {
        private final TimetableWidgetPlan widget;
        private final List<HomeAgenda.Item> after;
        private final LocalDate today;
        private final int nowMinutes;

        private Plan(TimetableWidgetPlan widget, List<HomeAgenda.Item> after,
                     LocalDate today, int nowMinutes) {
            this.widget = widget;
            this.after = Collections.unmodifiableList(after);
            this.today = today;
            this.nowMinutes = nowMinutes;
        }

        /** 大卡要展示的课：正在上的优先，否则是下一节；近期没课或学期结束时为 null。 */
        @Nullable public TimetableWidgetPlan.Slot hero() {
            return widget.current() != null ? widget.current() : widget.next();
        }

        /** 大卡展示的是不是正在上的这节课。 */
        public boolean heroLive() {
            return widget.current() != null;
        }

        /** 距大卡上课的分钟数；正在上课时改为这节课还剩的分钟数；没有大卡时为 -1。 */
        public long heroMinutes() {
            TimetableWidgetPlan.Slot hero = hero();
            if (hero == null) {
                return -1;
            }
            if (heroLive()) {
                return Math.max(0, hero.endMinutes() - nowMinutes);
            }
            long dayDiff = ChronoUnit.DAYS.between(today, hero.day());
            return dayDiff * 24L * 60L + hero.startMinutes() - nowMinutes;
        }

        public boolean notImported() {
            return widget.status() == TimetableWidgetPlan.Status.NOT_IMPORTED;
        }

        public boolean todayClosed() {
            return widget.closedToday();
        }

        /** 是否已经过了本学期总周数。 */
        public boolean semesterDone() {
            return widget.semesterDone();
        }

        /** 今天课程总数，含已结束的课；用于问候语里的「今天 N 节课」。 */
        public int todayTotal() {
            return widget.todaySlots().size();
        }

        /** 今天的课是否已全部结束；没有下一节时用来区分「今天上完」与「近期没课」。 */
        public boolean todayDone() {
            return widget.status() == TimetableWidgetPlan.Status.TODAY_DONE;
        }

        /** 今天未结束 + 明天的课，按时间顺序；已剔除 {@link #hero()} 那节。 */
        @NonNull public List<HomeAgenda.Item> after() {
            return after;
        }
    }

    private HomeNext() {
    }

    @NonNull
    public static Plan of(@NonNull List<TimetableCourse> courses,
                          @NonNull StudySchedule schedule,
                          @Nullable LocalDate semesterStart,
                          int totalWeeks,
                          @NonNull List<DayAdjustment> adjustments,
                          @NonNull LocalDate today,
                          int nowMinutes) {
        TimetableWidgetPlan widget = TimetableWidgetPlan.of(courses, schedule, semesterStart,
                totalWeeks, today, nowMinutes, adjustments);
        if (widget.status() == TimetableWidgetPlan.Status.NOT_IMPORTED) {
            return new Plan(widget, Collections.emptyList(), today, nowMinutes);
        }

        TimetableWidgetPlan.Slot hero = widget.current() != null ? widget.current() : widget.next();
        LocalDate tomorrow = today.plusDays(1);
        List<HomeAgenda.Item> after = new ArrayList<>();
        boolean heroExcluded = collect(after, HomeAgenda.of(courses, schedule, semesterStart,
                totalWeeks, adjustments, today, today, nowMinutes), today, hero, false);
        collect(after, HomeAgenda.of(courses, schedule, semesterStart, totalWeeks, adjustments,
                tomorrow, today, nowMinutes), tomorrow, hero, heroExcluded);
        return new Plan(widget, after, today, nowMinutes);
    }

    /**
     * 把一天的课程收进清单，跳过与大卡相同的那节。
     *
     * @return 这一天是否已经剔除了大卡；同一天出现重复课程时只剔除第一次。
     */
    private static boolean collect(@NonNull List<HomeAgenda.Item> after,
                                   @NonNull HomeAgenda.Day day,
                                   @NonNull LocalDate date,
                                   @Nullable TimetableWidgetPlan.Slot hero,
                                   boolean heroExcluded) {
        for (HomeAgenda.Item item : day.items()) {
            if (!heroExcluded && matches(item, date, hero)) {
                heroExcluded = true;
                continue;
            }
            after.add(item);
        }
        return heroExcluded;
    }

    private static boolean matches(@NonNull HomeAgenda.Item item, @NonNull LocalDate date,
                                   @Nullable TimetableWidgetPlan.Slot hero) {
        return hero != null && hero.day().equals(date) && item.course() == hero.course()
                && item.minutes() == hero.startMinutes();
    }
}
