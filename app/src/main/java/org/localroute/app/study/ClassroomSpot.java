package org.localroute.app.study;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.localroute.core.GeoPoint;

import java.time.LocalDate;
import java.util.List;

/**
 * 「现在该去哪个教室」：从今天实际上的课里挑出正在上、或马上要开始的那一节，
 * 并把它的教室名换成楼栋坐标。
 *
 * <p>窗口判定与课前提醒同源：课程的课次与调课走 {@link TimetableDay}，钟点走
 * {@link StudySchedule}，所以提醒说「10 分钟后上课」的那节课，这里也能一键定位到同一个教室。
 *
 * <p>挑选顺序：
 * <ol>
 *   <li>先看「即将开始」——开始时间落在 {@code [现在, 现在 + 窗口]} 的课，取最近的一节；</li>
 *   <li>再没有就看「正在上」——已经开始的课，取开始最晚的那一节（也就是眼下这节）。</li>
 * </ol>
 * 之所以让即将开始的课优先，是因为这时「去教室」还有意义；已经在上的课只是兜底。
 *
 * <p>纯 Java，措辞无关：只交课程与坐标，中文提示由界面层拼，可在 JVM 用例里逐条断言。
 */
public final class ClassroomSpot {

    /** 提前多久开始提示；与课前提醒默认提前量一致，但两者各存各的，改一边不影响另一边。 */
    public static final int WINDOW_MINUTES = 10;

    /** 一节课与它的教室位置。 */
    public static final class Spot {
        private final TimetableCourse course;
        private final String building;
        @Nullable
        private final GeoPoint point;
        private final int startMinutes;
        private final int endMinutes;
        private final boolean inProgress;

        private Spot(TimetableCourse course, @Nullable String building, @Nullable GeoPoint point,
                     int startMinutes, int endMinutes, boolean inProgress) {
            this.course = course;
            this.building = building == null ? "" : building;
            this.point = point;
            this.startMinutes = startMinutes;
            this.endMinutes = endMinutes;
            this.inProgress = inProgress;
        }

        @NonNull public TimetableCourse course() {
            return course;
        }

        /** 归一化后的楼栋键；教室名认不出楼栋时为空串。 */
        @NonNull public String building() {
            return building;
        }

        /** 楼栋坐标（WGS-84）；楼栋认不出或坐标待补时为 {@code null}。 */
        @Nullable public GeoPoint point() {
            return point;
        }

        /** 上课时刻（当天 0 点起的分钟数）。 */
        public int startMinutes() {
            return startMinutes;
        }

        public int endMinutes() {
            return endMinutes;
        }

        /** true 表示这节课已经在上了，false 表示还没开始。 */
        public boolean inProgress() {
            return inProgress;
        }

        /** 距离上课还有几分钟；已经在上课时为 0。 */
        public int minutesUntilStart(int nowMinutes) {
            return inProgress ? 0 : Math.max(0, startMinutes - nowMinutes);
        }

        /** 能不能一键定位：教室认得出且坐标已收录。 */
        public boolean hasPoint() {
            return point != null;
        }
    }

    private ClassroomSpot() {
    }

    /**
     * @param today        哪一天；调课、停课按这一天算
     * @param nowMinutes   当天 0 点起的分钟数
     * @param windowMinutes 提前量；小于 0 时按 0 处理（只看正在上的课）
     */
    @Nullable
    public static Spot current(@NonNull List<TimetableCourse> courses,
                               @NonNull StudySchedule schedule,
                               @Nullable LocalDate semesterStart,
                               int totalWeeks,
                               @NonNull List<DayAdjustment> adjustments,
                               @NonNull LocalDate today,
                               int nowMinutes,
                               int windowMinutes) {
        int window = Math.max(0, windowMinutes);
        Spot upcoming = null;
        int upcomingLead = Integer.MAX_VALUE;
        Spot live = null;
        int liveStart = Integer.MIN_VALUE;
        for (TimetableCourse course : TimetableDay.classesOn(courses, today, semesterStart,
                totalWeeks, adjustments)) {
            if (course.startPeriod() > schedule.totalPeriods()
                    || course.endPeriod() > schedule.totalPeriods()) {
                continue;
            }
            int start = schedule.periodStartMinutes(course.startPeriod());
            int end = schedule.periodEndMinutes(course.endPeriod());
            if (start > nowMinutes) {
                int lead = start - nowMinutes;
                if (lead <= window && lead < upcomingLead) {
                    upcomingLead = lead;
                    upcoming = spot(course, start, end, false);
                }
            } else if (nowMinutes < end && start > liveStart) {
                liveStart = start;
                live = spot(course, start, end, true);
            }
        }
        return upcoming != null ? upcoming : live;
    }

    /** 单独给一节课算位置；界面在已知课程时（如课表点开某节）直接用它。 */
    @NonNull
    public static Spot of(@NonNull TimetableCourse course, @NonNull StudySchedule schedule,
                          int nowMinutes) {
        int start = schedule.periodStartMinutes(course.startPeriod());
        int end = schedule.periodEndMinutes(course.endPeriod());
        return spot(course, start, end, start <= nowMinutes && nowMinutes < end);
    }

    @NonNull
    private static Spot spot(TimetableCourse course, int start, int end, boolean inProgress) {
        String building = ClassroomDirectory.buildingOf(course.location());
        return new Spot(course, building, ClassroomDirectory.pointOf(building),
                start, end, inProgress);
    }
}
