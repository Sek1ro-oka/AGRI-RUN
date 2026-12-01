package org.localroute.app.widget;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

/** WorkManager 的 15 分钟兜底，与闹钟共用同一套本地数据和刷新入口。 */
public final class TimetableWidgetRefreshWorker extends Worker {

    public TimetableWidgetRefreshWorker(@NonNull Context context,
                                        @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context context = getApplicationContext();
        if (!TimetableWidgets.hasInstances(context)) {
            TimetableWidgetRefreshScheduler.cancel(context);
            return Result.success();
        }
        TimetableWidgets.refreshAll(context);
        return Result.success();
    }
}
