package org.localroute.app.study;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * 作业页的「只看未完成」开关。
 *
 * <p>默认显示全部：已完成与已提交（待批阅）的条目也留在列表里，方便回看。
 * 打开开关后只留下还需要做的条目——已提交与已完成移出视图；已截止但没交的仍然保留，
 * 因为那件事本身还没做。自建作业没有「提交」这个概念，不参与筛选。
 *
 * <p>被折叠的条数由 {@link #hiddenCount} 上报给页面，用于「已隐藏 N 条」的提示，
 * 避免用户以为作业丢了。
 */
public final class HomeworkViewState {

    private static final String PREFS = "custom_homework";
    private static final String KEY_HIDE_FINISHED = "homework_hide_finished";

    private HomeworkViewState() {
    }

    /** 默认 false：先让人看到全部，再自己选择折叠。 */
    public static boolean hideFinished(Context context) {
        return prefs(context).getBoolean(KEY_HIDE_FINISHED, false);
    }

    public static void setHideFinished(Context context, boolean hide) {
        prefs(context).edit().putBoolean(KEY_HIDE_FINISHED, hide).apply();
    }

    /**
     * 已提交（待批阅）与已完成的都算「做完了」；已截止但没交的不算。
     *
     * <p>这是全应用唯一的「做完了」口径：列表筛选与提醒排期都问它，别再各自写一遍
     * {@code status == SUBMITTED || status == DONE}。首页「待交作业」是另一个问题
     * （只数还挂着 PENDING 的），逾期未交在那里也不计入，与这里不冲突。
     */
    public static boolean isFinished(@NonNull HomeworkItem item) {
        return isFinished(item.status());
    }

    /** 同上，按状态判定；提醒排期只拿到状态时用这个重载。 */
    public static boolean isFinished(@NonNull HomeworkItem.Status status) {
        return status == HomeworkItem.Status.SUBMITTED || status == HomeworkItem.Status.DONE;
    }

    /** 按开关过滤，保持原顺序；关闭开关时返回等长的副本，调用方可以随便改。 */
    @NonNull
    public static List<HomeworkItem> visible(@NonNull List<HomeworkItem> items,
                                             boolean hideFinished) {
        if (!hideFinished) {
            return new ArrayList<>(items);
        }
        List<HomeworkItem> kept = new ArrayList<>(items.size());
        for (HomeworkItem item : items) {
            if (!isFinished(item)) {
                kept.add(item);
            }
        }
        return kept;
    }

    /** 被折叠的条数，供「已隐藏 N 条」提示使用。 */
    public static int hiddenCount(@NonNull List<HomeworkItem> items, boolean hideFinished) {
        if (!hideFinished) {
            return 0;
        }
        int hidden = 0;
        for (HomeworkItem item : items) {
            if (isFinished(item)) {
                hidden++;
            }
        }
        return hidden;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
