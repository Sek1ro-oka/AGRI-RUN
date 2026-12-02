package org.localroute.app.widget;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.work.WorkManager;

import org.localroute.app.study.StudyTimetableStore;

import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * 小组件刷新调度：WorkManager 15 分钟兜底 + 今天下一节课开始/结束或零点闹钟。
 *
 * <p>闹钟只在下一个节点保留一条；有精确闹钟权限时用精确调度，否则退回
 * {@code setAndAllowWhileIdle}，不要求用户关闭电池优化，也不启动常驻服务。
 */
public final class TimetableWidgetRefreshScheduler {

    public static final String WORK_NAME = "timetable-widget-refresh";
    private static final int ALARM_REQUEST_CODE = 0x5747;

    private TimetableWidgetRefreshScheduler() {
    }

    public static void update(@NonNull Context context) {
        Context app = context.getApplicationContext();
        if (!TimetableWidgets.hasInstances(app)) {
            cancel(app);
            return;
        }
        TimetableWidgets.schedulePeriodicFallback(app);
        scheduleAlarm(app);
    }

    public static void cancel(@NonNull Context context) {
        Context app = context.getApplicationContext();
        WorkManager.getInstance(app).cancelUniqueWork(WORK_NAME);
        AlarmManager manager = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
        if (manager != null) {
            manager.cancel(alarmIntent(app));
        }
    }

    private static void scheduleAlarm(@NonNull Context context) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager == null) {
            return;
        }
        LocalDateTime next = TimetableWidgetRefreshPlan.nextTrigger(
                StudyTimetableStore.loadCourses(context),
                StudyTimetableStore.loadSchedule(context),
                StudyTimetableStore.loadSemesterStart(context),
                StudyTimetableStore.loadTotalWeeks(context),
                LocalDateTime.now(),
                StudyTimetableStore.loadAdjustments(context));
        long triggerMillis = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        PendingIntent pendingIntent = alarmIntent(context);
        try {
            if (canScheduleExact(manager)) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis,
                        pendingIntent);
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis,
                        pendingIntent);
            }
        } catch (SecurityException denied) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent);
        }
    }

    @NonNull
    private static PendingIntent alarmIntent(@NonNull Context context) {
        Intent intent = new Intent(context, TimetableWidgetRefreshReceiver.class)
                .setAction(TimetableWidgetRefreshReceiver.ACTION_REFRESH);
        return PendingIntent.getBroadcast(context, ALARM_REQUEST_CODE, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static boolean canScheduleExact(@NonNull AlarmManager manager) {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms();
    }
}
