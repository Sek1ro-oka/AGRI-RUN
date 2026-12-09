package org.localroute.app.study;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 作业截止提醒的计划逻辑：每条“还没交、还没截止”的作业在截止前
 * 6 小时、3 小时、1 小时各提醒一次，三个提醒点各自独立，互不覆盖。
 *
 * <p>已提交（含待批阅）与已完成的作业不再进入计划，所以用户交完作业后
 * 剩下的提醒随下一次重排一起消失，不必逐条关闭。
 *
 * <p>纯 Java，不依赖 Android，可在 JVM 单元测试中直接验证。
 */
public final class HomeworkReminderPlanner {

    /** 每条作业的三个提醒点：截止前 6 小时、3 小时、1 小时各一次。 */
    public static final int[] LEADS_MINUTES = {6 * 60, 3 * 60, 60};

    /** 一次向后安排的日历天数；闹钟触发后由接收器滚动续排。 */
    public static final int DEFAULT_HORIZON_DAYS = 30;

    /**
     * 已提醒记录与当前提醒点的允许偏差：闹钟可能晚几分钟触发，
     * 学习通「剩余 X 小时」折算出的截止时间也可能每次抓取差几分钟，
     * 因此只有实际触发时刻落在提醒点附近才算“这条已经提醒过”。
     */
    public static final long FIRE_TOLERANCE_MILLIS = 20 * 60_000L;

    private HomeworkReminderPlanner() {
    }

    /** 提前量的人话描述，只给时长本身：6 小时 / 30 分钟。 */
    @NonNull
    public static String leadLabel(int minutes) {
        int lead = Math.max(1, minutes);
        if (lead >= 60 && lead % 60 == 0) {
            int hours = lead / 60;
            return hours >= 24 && hours % 24 == 0 ? (hours / 24) + " 天" : hours + " 小时";
        }
        return lead + " 分钟";
    }

    /** 某一截止时刻对应的三个提醒点（毫秒），从早到晚；没有截止时间时返回空数组。 */
    @NonNull
    public static long[] remindEpochs(long deadlineEpochMillis) {
        if (deadlineEpochMillis <= 0) {
            return new long[0];
        }
        long[] epochs = new long[LEADS_MINUTES.length];
        for (int i = 0; i < LEADS_MINUTES.length; i++) {
            epochs[i] = deadlineEpochMillis - LEADS_MINUTES[i] * 60_000L;
        }
        return epochs;
    }

    /** 一条待提醒的作业：自建作业与学习通导出的作业都收敛成这个类型。 */
    public static final class Task {

        private final String key;
        private final String courseName;
        private final String title;
        private final long deadlineEpochMillis;

        public Task(@NonNull String key, @NonNull String courseName, @NonNull String title,
                    long deadlineEpochMillis) {
            this.key = key;
            this.courseName = courseName;
            this.title = title;
            this.deadlineEpochMillis = deadlineEpochMillis;
        }

        @NonNull
        public String key() {
            return key;
        }

        @NonNull
        public String courseName() {
            return courseName;
        }

        @NonNull
        public String title() {
            return title;
        }

        public long deadlineEpochMillis() {
            return deadlineEpochMillis;
        }

        /** 通知与提示里的一句话名字：有课程名时拼成“课程 · 作业”。 */
        @NonNull
        public String label() {
            return courseName.isEmpty() ? title : courseName + " · " + title;
        }

        @NonNull
        public String deadlineLabel() {
            return CustomHomework.formatShortDateTime(deadlineEpochMillis);
        }
    }

    /**
     * 汇总需要提醒的作业：自建作业全部保留（只有用户手动删除才消失），
     * 学习通作业只保留未提交、未完成的；没有截止时间的不提醒。
     */
    @NonNull
    public static List<Task> tasks(@NonNull List<HomeworkItem> imported,
                                   @NonNull List<CustomHomework> custom) {
        List<Task> result = new ArrayList<>();
        for (HomeworkItem item : imported) {
            if (item.status() == HomeworkItem.Status.SUBMITTED
                    || item.status() == HomeworkItem.Status.DONE) {
                continue;
            }
            if (item.deadlineEpochMillis() <= 0 || item.title().isEmpty()) {
                continue;
            }
            result.add(new Task("study:" + item.key(), item.courseName(), item.title(),
                    item.deadlineEpochMillis()));
        }
        for (CustomHomework item : custom) {
            if (item.deadlineEpochMillis() <= 0) {
                continue;
            }
            result.add(new Task("custom:" + item.id(), "", item.title(),
                    item.deadlineEpochMillis()));
        }
        return result;
    }

    /** 一个提醒点：哪条作业、提前多久、什么时候响。 */
    public static final class Reminder {

        @NonNull
        public final LocalDateTime remindAt;
        public final long epochMillis;
        @NonNull
        public final Task task;
        public final int leadMinutes;

        Reminder(long epochMillis, @NonNull Task task, int leadMinutes) {
            this.epochMillis = epochMillis;
            this.remindAt = ofEpochMillis(epochMillis);
            this.task = task;
            this.leadMinutes = leadMinutes;
        }

        /** 同一条作业的不同提醒点必须有各自的去重标识。 */
        @NonNull
        public String id() {
            return task.key() + '@' + leadMinutes;
        }

        @NonNull
        public String leadLabel() {
            return HomeworkReminderPlanner.leadLabel(leadMinutes);
        }
    }

    @NonNull
    public static LocalDateTime ofEpochMillis(long epochMillis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis),
                ZoneId.systemDefault());
    }

    /** {@code now} 之后 horizonDays 天内的全部提醒点（每条作业三点），按时间升序。 */
    @NonNull
    public static List<Reminder> upcoming(@NonNull List<Task> tasks,
                                          @NonNull LocalDateTime now,
                                          int horizonDays) {
        List<Reminder> result = new ArrayList<>();
        if (horizonDays < 1) {
            return result;
        }
        LocalDateTime limit = now.plusDays(horizonDays);
        for (Task task : tasks) {
            for (int lead : LEADS_MINUTES) {
                long millis = task.deadlineEpochMillis() - lead * 60_000L;
                if (millis <= 0) {
                    continue;
                }
                LocalDateTime remindAt = ofEpochMillis(millis);
                if (remindAt.isAfter(now) && remindAt.isBefore(limit)) {
                    result.add(new Reminder(millis, task, lead));
                }
            }
        }
        result.sort(Comparator.comparing(reminder -> reminder.remindAt));
        return result;
    }

    /** 下一个提醒点；没有时返回 null。 */
    @Nullable
    public static Reminder next(@NonNull List<Task> tasks,
                                @NonNull LocalDateTime now,
                                int horizonDays) {
        List<Reminder> upcoming = upcoming(tasks, now, horizonDays);
        return upcoming.isEmpty() ? null : upcoming.get(0);
    }

    /** 提醒时刻落在 [from, to) 区间内的提醒点，用于闹钟触发后补发全部到期项。 */
    @NonNull
    public static List<Reminder> dueBetween(@NonNull List<Task> tasks,
                                            @NonNull LocalDateTime from,
                                            @NonNull LocalDateTime to) {
        List<Reminder> due = new ArrayList<>();
        for (Task task : tasks) {
            for (int lead : LEADS_MINUTES) {
                long millis = task.deadlineEpochMillis() - lead * 60_000L;
                if (millis <= 0) {
                    continue;
                }
                LocalDateTime remindAt = ofEpochMillis(millis);
                if (!remindAt.isBefore(from) && remindAt.isBefore(to)) {
                    due.add(new Reminder(millis, task, lead));
                }
            }
        }
        due.sort(Comparator.comparing(reminder -> reminder.remindAt));
        return due;
    }

    /**
     * 去掉已经提醒过的提醒点：{@code firedAtMillis} 是「提醒点 id → 实际触发时刻」。
     *
     * <p>只按 id 去重会让用户改过截止时间后仍旧不提醒，所以还要比较触发时刻
     * 是否落在当前提醒点附近（{@link #FIRE_TOLERANCE_MILLIS}）；截止时间一改，
     * 旧记录自然失效，三个提醒点重新排上。
     */
    @NonNull
    public static List<Reminder> unfired(@NonNull List<Reminder> reminders,
                                         @NonNull Map<String, Long> firedAtMillis) {
        List<Reminder> result = new ArrayList<>();
        for (Reminder reminder : reminders) {
            Long firedAt = firedAtMillis.get(reminder.id());
            if (firedAt != null
                    && Math.abs(firedAt - reminder.epochMillis) <= FIRE_TOLERANCE_MILLIS) {
                continue;
            }
            result.add(reminder);
        }
        return result;
    }
}
