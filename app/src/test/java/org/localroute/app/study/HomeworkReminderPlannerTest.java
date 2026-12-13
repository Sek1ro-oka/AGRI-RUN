package org.localroute.app.study;

import org.junit.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * 作业截止提醒计划：三个固定提醒点（6/3/1 小时）、已提交作业不提醒、
 * 每个提醒点只响一次、窗口补发与改期后重新排期。
 */
public class HomeworkReminderPlannerTest {

    private static long millisOf(int year, int month, int day, int hour, int minute) {
        return LocalDateTime.of(year, month, day, hour, minute)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private static long millisOf(LocalDateTime time) {
        return time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private static HomeworkReminderPlanner.Task task(String title, int year, int month, int day,
                                                     int hour, int minute) {
        return new HomeworkReminderPlanner.Task("custom:" + title, "", title,
                millisOf(year, month, day, hour, minute));
    }

    private static CustomHomework custom(String title, int year, int month, int day,
                                         int hour, int minute) {
        return CustomHomework.create(title, millisOf(year, month, day, hour, minute));
    }

    private static HomeworkItem imported(String course, String title, HomeworkItem.Status status,
                                         String url, int year, int month, int day,
                                         int hour, int minute) {
        return new HomeworkItem(course, title, status.name(), status,
                millisOf(year, month, day, hour, minute), "", url, false);
    }

    @Test
    public void leadLabelsReadLikeHumanTime() {
        assertEquals("6 小时", HomeworkReminderPlanner.leadLabel(360));
        assertEquals("3 小时", HomeworkReminderPlanner.leadLabel(180));
        assertEquals("1 小时", HomeworkReminderPlanner.leadLabel(60));
        assertEquals("1 天", HomeworkReminderPlanner.leadLabel(1440));
        assertEquals("30 分钟", HomeworkReminderPlanner.leadLabel(30));
    }

    @Test
    public void threeRemindPointsPerDeadline() {
        long deadline = millisOf(2026, 12, 1, 21, 0);
        long[] epochs = HomeworkReminderPlanner.remindEpochs(deadline);
        assertEquals(3, epochs.length);
        assertEquals(deadline - 6 * 60 * 60_000L, epochs[0]);
        assertEquals(deadline - 3 * 60 * 60_000L, epochs[1]);
        assertEquals(deadline - 60 * 60_000L, epochs[2]);
        // 没有截止时间就没有提醒点。
        assertEquals(0, HomeworkReminderPlanner.remindEpochs(0L).length);
    }

    @Test
    public void upcomingListsAllThreePointsInOrder() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 1, 0, 0);
        List<HomeworkReminderPlanner.Reminder> reminders = HomeworkReminderPlanner.upcoming(
                Collections.singletonList(task("实验报告", 2026, 12, 1, 21, 0)), now, 30);
        assertEquals(3, reminders.size());
        assertEquals(LocalDateTime.of(2026, 12, 1, 15, 0), reminders.get(0).remindAt);
        assertEquals(LocalDateTime.of(2026, 12, 1, 18, 0), reminders.get(1).remindAt);
        assertEquals(LocalDateTime.of(2026, 12, 1, 20, 0), reminders.get(2).remindAt);
        assertEquals("6 小时", reminders.get(0).leadLabel());
        // 同一条作业的三个提醒点各有独立标识，否则去重会互相吃掉。
        assertFalse(reminders.get(0).id().equals(reminders.get(1).id()));
    }

    @Test
    public void reminderIdsAreStablePerLead() {
        HomeworkReminderPlanner.Reminder reminder = HomeworkReminderPlanner.upcoming(
                Collections.singletonList(task("作业", 2026, 12, 1, 21, 0)),
                LocalDateTime.of(2026, 12, 1, 0, 0), 30).get(0);
        assertEquals("custom:作业@360", reminder.id());
    }

    @Test
    public void pastRemindPointsAreSkipped() {
        // 距截止只有 2 小时：6 小时、3 小时的提醒点都过去了，只剩 1 小时那次。
        LocalDateTime now = LocalDateTime.of(2026, 12, 1, 19, 0);
        List<HomeworkReminderPlanner.Reminder> reminders = HomeworkReminderPlanner.upcoming(
                Collections.singletonList(task("马上截止", 2026, 12, 1, 21, 0)), now, 30);
        assertEquals(1, reminders.size());
        assertEquals(LocalDateTime.of(2026, 12, 1, 20, 0), reminders.get(0).remindAt);
    }

    @Test
    public void upcomingSortedAcrossTasks() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 1, 0, 0);
        List<HomeworkReminderPlanner.Reminder> reminders = HomeworkReminderPlanner.upcoming(
                Arrays.asList(task("后交", 2026, 12, 3, 12, 0),
                        task("先交", 2026, 12, 1, 21, 0)), now, 30);
        assertEquals(6, reminders.size());
        assertEquals("先交", reminders.get(0).task.title());
        assertEquals("先交", reminders.get(1).task.title());
        assertEquals("先交", reminders.get(2).task.title());
        assertEquals("后交", reminders.get(3).task.title());
    }

    @Test
    public void horizonLimitsFarDeadlines() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 1, 0, 0);
        List<HomeworkReminderPlanner.Task> far = Collections.singletonList(
                task("下学期", 2027, 2, 1, 12, 0));
        assertTrue(HomeworkReminderPlanner.upcoming(far, now, 30).isEmpty());
        assertEquals(3, HomeworkReminderPlanner.upcoming(far, now, 120).size());
    }

    @Test
    public void nextReturnsEarliestRemindPoint() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 1, 0, 0);
        HomeworkReminderPlanner.Reminder next = HomeworkReminderPlanner.next(
                Arrays.asList(task("后交", 2026, 12, 3, 12, 0),
                        task("先交", 2026, 12, 1, 21, 0)), now, 30);
        assertEquals("先交", next.task.title());
        assertEquals(LocalDateTime.of(2026, 12, 1, 15, 0), next.remindAt);
    }

    @Test
    public void nextIsNullWhenNothingScheduled() {
        assertNull(HomeworkReminderPlanner.next(Collections.emptyList(),
                LocalDateTime.now(), 30));
    }

    @Test
    public void dueBetweenUsesClosedOpenWindow() {
        LocalDateTime from = LocalDateTime.of(2026, 12, 1, 19, 0);
        LocalDateTime to = from.plusMinutes(10);
        // 截止 20:00 → 1 小时提醒点正好落在 from 上（闭区间）。
        // 截止 20:06 → 1 小时提醒点在 from+6 分钟。
        // 截止 20:15 → 提醒点在窗口右开的边界之外。
        List<HomeworkReminderPlanner.Task> tasks = Arrays.asList(
                task("整点提醒", 2026, 12, 1, 20, 0),
                task("窗口内", 2026, 12, 1, 20, 6),
                task("窗口后", 2026, 12, 1, 20, 15));
        List<HomeworkReminderPlanner.Reminder> due =
                HomeworkReminderPlanner.dueBetween(tasks, from, to);
        assertEquals(2, due.size());
        assertEquals("整点提醒", due.get(0).task.title());
        assertEquals("窗口内", due.get(1).task.title());
    }

    @Test
    public void submittedImportedHomeworkIsNotReminded() {
        List<HomeworkItem> imported = Arrays.asList(
                imported("高数", "第一次作业", HomeworkItem.Status.PENDING,
                        "https://i.chaoxing.com/work?workId=1001", 2026, 12, 1, 21, 0),
                imported("高数", "第二次作业", HomeworkItem.Status.SUBMITTED,
                        "https://i.chaoxing.com/work?workId=1002", 2026, 12, 1, 21, 0),
                imported("高数", "第三次作业", HomeworkItem.Status.DONE,
                        "https://i.chaoxing.com/work?workId=1003", 2026, 12, 1, 21, 0));
        List<HomeworkReminderPlanner.Task> tasks =
                HomeworkReminderPlanner.tasks(imported, Collections.emptyList());
        assertEquals(1, tasks.size());
        assertEquals("第一次作业", tasks.get(0).title());
        assertEquals("study:高数|1001", tasks.get(0).key());
        assertEquals("高数 · 第一次作业", tasks.get(0).label());
    }

    /** 逾期未交（EXPIRED）与未知状态都还挂着「没做完」，提醒照排——口径与列表筛选一致。 */
    @Test
    public void expiredAndUnknownImportedHomeworkStillReminded() {
        List<HomeworkItem> imported = Arrays.asList(
                imported("高数", "逾期作业", HomeworkItem.Status.EXPIRED,
                        "https://i.chaoxing.com/work?workId=2001", 2026, 12, 1, 21, 0),
                imported("高数", "未知状态", HomeworkItem.Status.OTHER,
                        "https://i.chaoxing.com/work?workId=2002", 2026, 12, 1, 21, 0));
        List<HomeworkReminderPlanner.Task> tasks =
                HomeworkReminderPlanner.tasks(imported, Collections.emptyList());
        assertEquals(2, tasks.size());
        assertFalse(HomeworkViewState.isFinished(HomeworkItem.Status.EXPIRED));
        assertFalse(HomeworkViewState.isFinished(HomeworkItem.Status.OTHER));
    }

    /** 交完作业后缓存变成「已提交」，剩下的提醒点立刻作废——这就是「已提交就关闭该提醒」。 */
    @Test
    public void submittedHomeworkDisappearsAfterStatusChange() {
        LocalDateTime deadline = LocalDateTime.of(2026, 12, 1, 21, 0);
        HomeworkItem pending = new HomeworkItem("高数", "实验", "未交",
                HomeworkItem.Status.PENDING, millisOf(deadline), "", "", false);
        HomeworkItem submitted = new HomeworkItem("高数", "实验", "待批阅",
                HomeworkItem.Status.SUBMITTED, millisOf(deadline), "", "", false);
        LocalDateTime now = LocalDateTime.of(2026, 12, 1, 14, 0);
        assertEquals(3, HomeworkReminderPlanner.upcoming(
                HomeworkReminderPlanner.tasks(Collections.singletonList(pending),
                        Collections.emptyList()), now, 30).size());
        assertTrue(HomeworkReminderPlanner.upcoming(
                HomeworkReminderPlanner.tasks(Collections.singletonList(submitted),
                        Collections.emptyList()), now, 30).isEmpty());
    }

    @Test
    public void tasksSkipImportedWithoutDeadlineOrTitle() {
        List<HomeworkItem> imported = Arrays.asList(
                new HomeworkItem("高数", "", "未交", HomeworkItem.Status.PENDING, 0L, "", "", false),
                new HomeworkItem("高数", "无截止", "未交", HomeworkItem.Status.PENDING, 0L, "", "",
                        false));
        assertTrue(HomeworkReminderPlanner.tasks(imported, Collections.emptyList()).isEmpty());
    }

    @Test
    public void customHomeworkWithoutDeadlineIsNotReminded() {
        CustomHomework item = new CustomHomework("id", "无截止时间", 0L);
        assertTrue(HomeworkReminderPlanner.tasks(Collections.emptyList(),
                Collections.singletonList(item)).isEmpty());
    }

    @Test
    public void customHomeworkIsAlwaysPending() {
        List<HomeworkReminderPlanner.Task> tasks = HomeworkReminderPlanner.tasks(
                Collections.emptyList(),
                Collections.singletonList(custom("读书笔记", 2026, 12, 2, 8, 0)));
        assertEquals(1, tasks.size());
        assertEquals("读书笔记", tasks.get(0).label());
        assertTrue(tasks.get(0).key().startsWith("custom:"));
    }

    @Test
    public void unfiredSkipsReminderAlreadyFired() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 1, 0, 0);
        List<HomeworkReminderPlanner.Reminder> reminders = HomeworkReminderPlanner.upcoming(
                Collections.singletonList(task("作业", 2026, 12, 1, 21, 0)), now, 30);
        Map<String, Long> firedAt = new HashMap<>();
        firedAt.put(reminders.get(0).id(), reminders.get(0).epochMillis);
        List<HomeworkReminderPlanner.Reminder> left =
                HomeworkReminderPlanner.unfired(reminders, firedAt);
        assertEquals(2, left.size());
        assertEquals(LocalDateTime.of(2026, 12, 1, 18, 0), left.get(0).remindAt);
    }

    /** 三个提醒点各响一次：响过 6 小时那次，3 小时、1 小时还会照常提醒。 */
    @Test
    public void eachLeadFiresOnceOnItsOwn() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 1, 0, 0);
        List<HomeworkReminderPlanner.Reminder> reminders = HomeworkReminderPlanner.upcoming(
                Collections.singletonList(task("作业", 2026, 12, 1, 21, 0)), now, 30);
        Map<String, Long> firedAt = new HashMap<>();
        firedAt.put(reminders.get(0).id(), reminders.get(0).epochMillis);
        firedAt.put(reminders.get(1).id(), reminders.get(1).epochMillis);
        List<HomeworkReminderPlanner.Reminder> left =
                HomeworkReminderPlanner.unfired(reminders, firedAt);
        assertEquals(1, left.size());
        assertEquals("1 小时", left.get(0).leadLabel());
    }

    /** 改过截止时间后，旧的「已提醒」记录不再匹配新提醒点，三个提醒点重新排上。 */
    @Test
    public void deadlineChangeRearmsReminders() {
        HomeworkReminderPlanner.Reminder old = HomeworkReminderPlanner.upcoming(
                Collections.singletonList(task("作业", 2026, 12, 1, 21, 0)),
                LocalDateTime.of(2026, 12, 1, 0, 0), 30).get(0);
        HomeworkReminderPlanner.Reminder moved = HomeworkReminderPlanner.upcoming(
                Collections.singletonList(task("作业", 2026, 12, 2, 21, 0)),
                LocalDateTime.of(2026, 12, 1, 0, 0), 30).get(0);
        assertEquals(old.id(), moved.id());
        Map<String, Long> firedAt = new HashMap<>();
        firedAt.put(old.id(), old.epochMillis);
        assertTrue(HomeworkReminderPlanner.unfired(Collections.singletonList(moved), firedAt)
                .size() == 1);
    }

    /** 闹钟晚触发几分钟仍算同一提醒点，不该重复弹通知。 */
    @Test
    public void lateFireWithinToleranceStillCountsAsFired() {
        HomeworkReminderPlanner.Reminder reminder = HomeworkReminderPlanner.upcoming(
                Collections.singletonList(task("作业", 2026, 12, 1, 21, 0)),
                LocalDateTime.of(2026, 12, 1, 0, 0), 30).get(0);
        Map<String, Long> firedAt = new HashMap<>();
        firedAt.put(reminder.id(), reminder.epochMillis + 5 * 60_000L);
        assertTrue(HomeworkReminderPlanner.unfired(Collections.singletonList(reminder), firedAt)
                .isEmpty());
        firedAt.put(reminder.id(), reminder.epochMillis
                - HomeworkReminderPlanner.FIRE_TOLERANCE_MILLIS - 1);
        assertEquals(1, HomeworkReminderPlanner.unfired(Collections.singletonList(reminder),
                firedAt).size());
    }

    /** 容差是闭区间、两侧对称：正好 ±20 分钟仍算响过，再多 1 毫秒就重新排上。 */
    @Test
    public void toleranceIsSymmetricAndInclusive() {
        HomeworkReminderPlanner.Reminder reminder = HomeworkReminderPlanner.upcoming(
                Collections.singletonList(task("作业", 2026, 12, 1, 21, 0)),
                LocalDateTime.of(2026, 12, 1, 0, 0), 30).get(0);
        long tolerance = HomeworkReminderPlanner.FIRE_TOLERANCE_MILLIS;
        Map<String, Long> firedAt = new HashMap<>();

        firedAt.put(reminder.id(), reminder.epochMillis + tolerance);
        assertTrue("晚到正好一个容差仍算响过",
                HomeworkReminderPlanner.unfired(Collections.singletonList(reminder), firedAt)
                        .isEmpty());

        firedAt.put(reminder.id(), reminder.epochMillis - tolerance);
        assertTrue("早到正好一个容差也算响过",
                HomeworkReminderPlanner.unfired(Collections.singletonList(reminder), firedAt)
                        .isEmpty());

        firedAt.put(reminder.id(), reminder.epochMillis + tolerance + 1);
        assertEquals("晚到超过容差就重新排上", 1,
                HomeworkReminderPlanner.unfired(Collections.singletonList(reminder), firedAt)
                        .size());

        firedAt.put(reminder.id(), reminder.epochMillis - tolerance - 1);
        assertEquals("早到超过容差也重新排上", 1,
                HomeworkReminderPlanner.unfired(Collections.singletonList(reminder), firedAt)
                        .size());
    }
}
