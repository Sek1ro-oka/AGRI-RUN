package org.localroute.app.widget;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import java.util.concurrent.TimeUnit;

/** 小组件刷新入口：统一更新两个组件，并重排 15 分钟兜底与节点闹钟。 */
public final class TimetableWidgets {

    private TimetableWidgets() {
    }

    public static boolean hasInstances(@NonNull Context context) {
        return TimetableWidgetProvider.hasInstances(context)
                || TimetableWidgetWideProvider.hasInstances(context);
    }

    public static void refreshAll(@NonNull Context context) {
        Context app = context.getApplicationContext();
        if (!hasInstances(app)) {
            return;
        }
        TimetableWidgetProvider.updateAll(app);
        TimetableWidgetWideProvider.updateAll(app);
        TimetableWidgetRefreshScheduler.update(app);
    }

    /** 给 WorkManager 周期任务使用，避免 Worker 再依赖刷新入口造成递归。 */
    static void schedulePeriodicFallback(@NonNull Context context) {
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(
                TimetableWidgetRefreshWorker.class, 15, TimeUnit.MINUTES).build();
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                TimetableWidgetRefreshScheduler.WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP, request);
    }
}
