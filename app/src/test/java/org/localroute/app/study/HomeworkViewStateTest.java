package org.localroute.app.study;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** 「只看未完成」折叠规则：谁算做完、折叠后还剩什么、隐藏几条。 */
public class HomeworkViewStateTest {

    private static final long HOUR = 60L * 60L * 1000L;
    private static final long NOW = 1_800_000_000_000L;

    @Test
    public void submittedAndDoneCountAsFinished() {
        assertTrue(HomeworkViewState.isFinished(item(1, HomeworkItem.Status.SUBMITTED, NOW + HOUR)));
        assertTrue(HomeworkViewState.isFinished(item(2, HomeworkItem.Status.DONE, NOW + HOUR)));
    }

    @Test
    public void pendingExpiredAndOtherStayUnfinished() {
        assertFalse(HomeworkViewState.isFinished(item(1, HomeworkItem.Status.PENDING, NOW + HOUR)));
        // 已截止但没交：这件事本身还没做，不能被折叠。
        assertFalse(HomeworkViewState.isFinished(item(2, HomeworkItem.Status.EXPIRED, NOW - HOUR)));
        assertFalse(HomeworkViewState.isFinished(item(3, HomeworkItem.Status.OTHER, NOW + HOUR)));
    }

    @Test
    public void visibleKeepsEverythingWhenFilterIsOff() {
        List<HomeworkItem> items = Arrays.asList(
                item(1, HomeworkItem.Status.PENDING, NOW + HOUR),
                item(2, HomeworkItem.Status.SUBMITTED, NOW + HOUR),
                item(3, HomeworkItem.Status.DONE, NOW - HOUR));

        List<HomeworkItem> visible = HomeworkViewState.visible(items, false);

        assertEquals(3, visible.size());
        assertEquals("作业1", visible.get(0).title());
        assertEquals("作业3", visible.get(2).title());
        assertEquals(0, HomeworkViewState.hiddenCount(items, false));
    }

    @Test
    public void visibleDropsSubmittedAndDoneButKeepsOrder() {
        HomeworkItem pending = item(1, HomeworkItem.Status.PENDING, NOW + HOUR);
        HomeworkItem submitted = item(2, HomeworkItem.Status.SUBMITTED, NOW + HOUR);
        HomeworkItem expired = item(3, HomeworkItem.Status.EXPIRED, NOW - HOUR);
        HomeworkItem done = item(4, HomeworkItem.Status.DONE, NOW - 2 * HOUR);

        List<HomeworkItem> visible = HomeworkViewState.visible(
                Arrays.asList(pending, submitted, expired, done), true);

        assertEquals(2, visible.size());
        assertEquals("作业1", visible.get(0).title());
        assertEquals("作业3", visible.get(1).title());
    }

    @Test
    public void hiddenCountReportsCollapsedItemsOnlyWhenOn() {
        List<HomeworkItem> items = Arrays.asList(
                item(1, HomeworkItem.Status.PENDING, NOW + HOUR),
                item(2, HomeworkItem.Status.SUBMITTED, NOW + HOUR),
                item(3, HomeworkItem.Status.DONE, NOW - HOUR));

        assertEquals(2, HomeworkViewState.hiddenCount(items, true));
        assertEquals(0, HomeworkViewState.hiddenCount(items, false));
    }

    @Test
    public void visibleCopyIsIndependentOfSourceList() {
        List<HomeworkItem> items = Arrays.asList(
                item(1, HomeworkItem.Status.PENDING, NOW + HOUR),
                item(2, HomeworkItem.Status.SUBMITTED, NOW + HOUR));
        List<HomeworkItem> visible = HomeworkViewState.visible(items, false);
        visible.clear();
        assertEquals(2, items.size());
    }

    @Test
    public void emptyListStaysEmpty() {
        List<HomeworkItem> visible = HomeworkViewState.visible(
                java.util.Collections.emptyList(), true);
        assertTrue(visible.isEmpty());
        assertEquals(0, HomeworkViewState.hiddenCount(java.util.Collections.emptyList(), true));
    }

    /** 状态重载与条目重载必须给出同一个答案：提醒排期用的是状态重载。 */
    @Test
    public void statusOverloadMatchesItemOverload() {
        for (HomeworkItem.Status status : HomeworkItem.Status.values()) {
            assertEquals("状态 " + status,
                    HomeworkViewState.isFinished(item(1, status, NOW)),
                    HomeworkViewState.isFinished(status));
        }
    }

    private static HomeworkItem item(int workId, HomeworkItem.Status status, long deadline) {
        return new HomeworkItem("高数", "作业" + workId, "", status, deadline, "",
                "https://x/work/view?workId=" + workId, false);
    }
}
