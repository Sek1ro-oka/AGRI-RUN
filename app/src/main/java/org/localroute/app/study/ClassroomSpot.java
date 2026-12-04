package org.localroute.app.study;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.localroute.core.GeoPoint;

/**
 * 一节课的教室位置与「现在该不该去」的判定。
 *
 * <p>教室名只解析到楼栋（见 {@link ClassroomDirectory}），坐标误差允许到同一栋楼共用一点。
 * 选哪节课由界面层决定——首页大卡用它显示的那一节（{@code plan.hero()}）调用 {@link #of}，
 * 保证「卡上说的课」与「按钮去的教室」永远同源。
 *
 * <p>纯 Java，措辞无关：只交课程与坐标，中文提示由界面层拼，可在 JVM 用例里逐条断言。
 */
public final class ClassroomSpot {

    /** 课前多少分钟内给出「定位到教室」入口；与课前提醒默认提前量一致，但两者各存各的。 */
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

        /** true 表示这节课已经在上了，false 表示还没开始或已经结束。 */
        public boolean inProgress() {
            return inProgress;
        }

        /** 距离上课还有几分钟；已经在上课时为 0。 */
        public int minutesUntilStart(int nowMinutes) {
            return inProgress ? 0 : Math.max(0, startMinutes - nowMinutes);
        }

        /**
         * 是否已到「该去教室」的时候：正在上课，或距开始不超过 {@link #WINDOW_MINUTES} 分钟。
         *
         * <p>已经下课的课不算：此时「去教室」没有意义，不能靠 {@link #minutesUntilStart}
         * 在课后返回 0 而误判成「还有 0 分钟」。
         */
        public boolean withinLeadWindow(int nowMinutes) {
            if (inProgress) {
                return true;
            }
            int lead = startMinutes - nowMinutes;
            return lead > 0 && lead <= WINDOW_MINUTES;
        }

        /** 能不能一键定位：教室认得出且坐标已收录。 */
        public boolean hasPoint() {
            return point != null;
        }
    }

    private ClassroomSpot() {
    }

    /** 单独给一节课算位置与时间状态；首页大卡传它正在显示的那节课。 */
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
