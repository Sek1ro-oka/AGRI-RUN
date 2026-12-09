package org.localroute.app.study;

import android.content.Context;

import androidx.annotation.NonNull;

import java.util.Collections;
import java.util.List;

/**
 * 把存储里的作业汇总成提醒计划用的待提醒清单：
 * 自建作业 {@link CustomHomeworkStore} + 学习通缓存 {@link StudyHomeworkCache} 里
 * 还没提交、还没完成的作业。已提交（含待批阅）的不再进入清单，
 * 所以用户交完作业、应用再刷新一次缓存，剩下的提醒就一起消失了。
 */
public final class HomeworkReminders {

    private HomeworkReminders() {
    }

    @NonNull
    public static List<HomeworkReminderPlanner.Task> pending(Context context) {
        List<HomeworkItem> imported = Collections.emptyList();
        StudySession session = StudySessionStore.load(context);
        if (session != null) {
            StudyHomeworkCache cache = StudyHomeworkCache.load(context, session.uid());
            if (cache != null) {
                imported = cache.items;
            }
        }
        return HomeworkReminderPlanner.tasks(imported, CustomHomeworkStore.load(context));
    }
}
