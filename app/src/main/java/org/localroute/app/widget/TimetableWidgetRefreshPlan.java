package org.localroute.app.widget;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.localroute.app.study.DayAdjustment;
import org.localroute.app.study.StudySchedule;
import org.localroute.app.study.TimetableCourse;
import org.localroute.app.study.TimetableDay;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 小组件下一次需要重画的时间点：今天的下一节课开始/结束，或下一个零点。
 *
 * <p>纯 Java，供闹钟调度和 JVM 用例共用；不依赖 Android 的时钟，调用方传入 now。
 */
public final class TimetableWidgetRefreshPlan {

    private TimetableWidgetRefreshPlan() {
    }

    /**
     * @return 不早于 now 的下一个刷新点；今天没有更多节点时是明天零点。
     */
    @NonNull
    public static LocalDateTime nextTrigger(@NonNull List<TimetableCourse> courses,
                                            @NonNull StudySchedule schedule,
                                            @Nullable LocalDate semesterStart,
                                            int totalWeeks,
                                            @NonNull LocalDateTime now,
                                            @NonNull List<DayAdjustment> adjustments) {
        LocalDate today = now.toLocalDate();
        LocalDateTime next = today.plusDays(1).atStartOfDay();
        for (TimetableCourse course : TimetableDay.classesOn(courses, today, semesterStart,
                totalWeeks, adjustments)) {
            if (course.startPeriod() > schedule.totalPeriods()) {
                continue;
            }
            int start = schedule.periodStartMinutes(course.startPeriod());
            int end = schedule.periodEndMinutes(
                    Math.min(course.endPeriod(), schedule.totalPeriods()));
            LocalDateTime startAt = today.atStartOfDay().plusMinutes(start);
            LocalDateTime endAt = today.atStartOfDay().plusMinutes(Math.max(start, end));
            if (startAt.isAfter(now) && startAt.isBefore(next)) {
                next = startAt;
            }
            if (endAt.isAfter(now) && endAt.isBefore(next)) {
                next = endAt;
            }
        }
        return next;
    }
}
