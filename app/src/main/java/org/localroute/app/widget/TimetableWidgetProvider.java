package org.localroute.app.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.RemoteViews;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import org.localroute.app.R;
import org.localroute.app.study.StudyTimetableStore;
import org.localroute.app.study.TimetableCourse;
import org.localroute.app.ui.StudyActivity;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * 课程表 2×2：今天的紧凑课程列表，只显示当前/下一节及之后的课。
 *
 * <p>高度不足时只截断后面的课，并用「后面还有 N 节」说明。今天全部结束后切换到
 * 下一个有课日；今天没有课时也展示下一个有课日，并高亮第一节。
 */
public final class TimetableWidgetProvider extends AppWidgetProvider {

    public static final String ACTION_PIN_SUCCESS = "org.localroute.app.widget.PIN_SUCCESS";

    @Override
    public void onReceive(@NonNull Context context, @NonNull Intent intent) {
        if (ACTION_PIN_SUCCESS.equals(intent.getAction())) {
            // 系统只在组件真正落地时发送成功回调；设置页负责前置引导。
            Toast.makeText(context, R.string.widget_pin_success, Toast.LENGTH_SHORT).show();
            return;
        }
        super.onReceive(context, intent);
        String action = intent.getAction();
        if (Intent.ACTION_DATE_CHANGED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                || Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            TimetableWidgets.refreshAll(context);
        }
    }

    @Override
    public void onUpdate(@NonNull Context context, @NonNull AppWidgetManager manager,
                         @NonNull int[] appWidgetIds) {
        render(context, manager, appWidgetIds);
    }

    @Override
    public void onAppWidgetOptionsChanged(@NonNull Context context,
                                          @NonNull AppWidgetManager manager,
                                          int appWidgetId, @Nullable Bundle newOptions) {
        render(context, manager, new int[] {appWidgetId});
    }

    @Override
    public void onEnabled(@NonNull Context context) {
        TimetableWidgetSync.attach(context);
        TimetableWidgetRefreshScheduler.update(context);
    }

    @Override
    public void onDisabled(@NonNull Context context) {
        TimetableWidgetSync.detachIfUnused(context);
        TimetableWidgetRefreshScheduler.update(context);
    }

    public static void updateAll(@NonNull Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(
                new ComponentName(context, TimetableWidgetProvider.class));
        render(context, manager, ids);
    }

    public static boolean hasInstances(@NonNull Context context) {
        return AppWidgetManager.getInstance(context).getAppWidgetIds(
                new ComponentName(context, TimetableWidgetProvider.class)).length > 0;
    }

    private static void render(@NonNull Context context, @NonNull AppWidgetManager manager,
                               @NonNull int[] appWidgetIds) {
        for (int appWidgetId : appWidgetIds) {
            int rows = rowsFor(manager.getAppWidgetOptions(appWidgetId));
            manager.updateAppWidget(appWidgetId, buildViews(context, rows, appWidgetId));
        }
    }

    private static int rowsFor(@Nullable Bundle options) {
        int heightDp = options == null ? 0
                : options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0);
        return TimetableWidgetPlan.rowsForHeight(heightDp);
    }

    /** 包内可见，供仪器测试直接渲染 RemoteViews。 */
    @NonNull
    static RemoteViews buildViews(@NonNull Context context, int maxRows, int appWidgetId) {
        LocalTime now = LocalTime.now();
        return buildViews(context, maxRows, appWidgetId, LocalDate.now(),
                now.getHour() * 60 + now.getMinute());
    }

    /** 固定日期/分钟的重载只给测试用；正式路径始终取设备时钟。 */
    @NonNull
    static RemoteViews buildViews(@NonNull Context context, int maxRows, int appWidgetId,
                                  @NonNull LocalDate today, int nowMinutes) {
        List<TimetableCourse> courses = StudyTimetableStore.loadCourses(context);
        TimetableWidgetPlan plan = TimetableWidgetPlan.of(courses,
                StudyTimetableStore.loadSchedule(context),
                StudyTimetableStore.loadSemesterStart(context),
                StudyTimetableStore.loadTotalWeeks(context),
                today, nowMinutes, StudyTimetableStore.loadAdjustments(context));

        RemoteViews views = new RemoteViews(context.getPackageName(),
                R.layout.widget_timetable);
        views.setOnClickPendingIntent(R.id.widgetTimetableRoot, openTimetable(context, appWidgetId));
        views.setTextViewText(R.id.widgetTimetableDate, context.getString(
                R.string.widget_timetable_date,
                today.getMonthValue(), today.getDayOfMonth()));
        views.setTextViewText(R.id.widgetTimetableMeta, context.getString(
                R.string.widget_timetable_meta,
                weekdayLabel(context, today), weekText(context, plan)));
        views.setViewVisibility(R.id.widgetTimetableStatus, android.view.View.GONE);
        views.setViewVisibility(R.id.widgetTimetableSectionTitle, android.view.View.GONE);
        views.setViewVisibility(R.id.widgetTimetableNote, android.view.View.GONE);
        views.setViewVisibility(R.id.widgetTimetableState, android.view.View.GONE);
        views.setViewVisibility(R.id.widgetTimetableHeader, android.view.View.VISIBLE);
        views.setViewVisibility(R.id.widgetTimetableRows, android.view.View.VISIBLE);
        views.removeAllViews(R.id.widgetTimetableRows);

        if (plan.status() == TimetableWidgetPlan.Status.NOT_IMPORTED) {
            views.setViewVisibility(R.id.widgetTimetableHeader, android.view.View.GONE);
            showState(context, views, R.string.widget_timetable_not_imported);
            return views;
        }
        if (plan.semesterDone()) {
            showState(context, views, R.string.widget_timetable_semester_done);
            return views;
        }

        boolean hasToday = !plan.todayUpcoming().isEmpty();
        List<TimetableWidgetPlan.Slot> rows;
        TimetableWidgetPlan.Slot hot;
        int limit;
        if (hasToday) {
            rows = plan.todayUpcoming();
            hot = rows.get(0);
            limit = Math.max(1, maxRows);
            views.setViewVisibility(R.id.widgetTimetableStatus, android.view.View.VISIBLE);
            if (plan.current() != null) {
                views.setTextViewText(R.id.widgetTimetableStatus,
                        context.getString(R.string.widget_timetable_in_class));
            } else {
                views.setTextViewText(R.id.widgetTimetableStatus,
                        context.getString(R.string.widget_timetable_next_at, hot.startLabel()));
            }
        } else {
            rows = plan.nextDaySlots();
            if (rows.isEmpty()) {
                views.setViewVisibility(R.id.widgetTimetableStatus, android.view.View.VISIBLE);
                views.setTextViewText(R.id.widgetTimetableStatus, context.getString(
                        plan.status() == TimetableWidgetPlan.Status.TODAY_DONE
                                ? R.string.widget_timetable_today_done
                                : plan.closedToday() ? R.string.widget_timetable_holiday
                                : R.string.widget_timetable_today_none));
                showState(context, views, R.string.widget_timetable_next_none,
                        TimetableWidgetPlan.HORIZON_DAYS);
                return views;
            }
            hot = rows.get(0);
            limit = Math.max(1, maxRows - 1);
            views.setViewVisibility(R.id.widgetTimetableStatus, android.view.View.VISIBLE);
            views.setTextViewText(R.id.widgetTimetableStatus, context.getString(
                    plan.status() == TimetableWidgetPlan.Status.TODAY_DONE
                            ? R.string.widget_timetable_today_done
                            : plan.closedToday() ? R.string.widget_timetable_holiday
                            : R.string.widget_timetable_today_none));
            views.setViewVisibility(R.id.widgetTimetableSectionTitle, android.view.View.VISIBLE);
            views.setTextViewText(R.id.widgetTimetableSectionTitle,
                    dateTitle(context, plan.nextDayDate()));
        }

        int end = Math.min(limit, rows.size());
        for (int i = 0; i < end; i++) {
            TimetableWidgetPlan.Slot slot = rows.get(i);
            views.addView(R.id.widgetTimetableRows,
                    rowViews(context, slot, slot == hot));
        }
        int hidden = rows.size() - end;
        if (hidden > 0) {
            views.setViewVisibility(R.id.widgetTimetableNote, android.view.View.VISIBLE);
            views.setTextViewText(R.id.widgetTimetableNote,
                    context.getString(R.string.widget_timetable_more_after, hidden));
        }
        return views;
    }

    @NonNull
    private static RemoteViews rowViews(@NonNull Context context,
                                        @NonNull TimetableWidgetPlan.Slot slot,
                                        boolean highlight) {
        RemoteViews row = new RemoteViews(context.getPackageName(),
                R.layout.widget_timetable_row);
        TimetableCourse course = slot.course();
        row.setTextViewText(R.id.widgetTimetableRowName, course.name().isEmpty()
                ? context.getString(R.string.widget_timetable_unnamed_course) : course.name());
        String place = course.location();
        String time = slot.startLabel() + " – " + slot.endLabel();
        row.setTextViewText(R.id.widgetTimetableRowMeta,
                place.isEmpty() ? time : time + " · " + place);
        row.setInt(R.id.widgetTimetableRowRoot, "setBackgroundResource",
                highlight ? R.drawable.bg_widget_course_next
                        : R.drawable.bg_widget_course_neutral);
        row.setTextColor(R.id.widgetTimetableRowName, ContextCompat.getColor(context,
                highlight ? R.color.campus_mint_dark : R.color.campus_ink));
        row.setTextColor(R.id.widgetTimetableRowMeta, ContextCompat.getColor(context,
                highlight ? R.color.campus_mint_dark : R.color.campus_muted));
        return row;
    }

    private static void showState(@NonNull Context context, @NonNull RemoteViews views,
                                  int textRes, Object... args) {
        views.setViewVisibility(R.id.widgetTimetableRows, android.view.View.GONE);
        views.setViewVisibility(R.id.widgetTimetableNote, android.view.View.GONE);
        views.setViewVisibility(R.id.widgetTimetableSectionTitle, android.view.View.GONE);
        views.setViewVisibility(R.id.widgetTimetableState, android.view.View.VISIBLE);
        views.setTextViewText(R.id.widgetTimetableState,
                args.length == 0 ? context.getString(textRes)
                        : context.getString(textRes, args));
    }

    @NonNull
    private static String weekText(@NonNull Context context, @NonNull TimetableWidgetPlan plan) {
        if (plan.semesterDone()) {
            return context.getString(R.string.widget_timetable_week_ended);
        }
        if (!plan.weekKnown()) {
            return context.getString(R.string.widget_timetable_week_unknown);
        }
        if (plan.teachingWeek() < 1) {
            return context.getString(R.string.widget_timetable_week_off);
        }
        return context.getString(R.string.widget_timetable_week, plan.teachingWeek());
    }

    @NonNull
    private static String weekdayLabel(@NonNull Context context, @NonNull LocalDate date) {
        String[] labels = context.getResources().getStringArray(R.array.home_weekday_labels);
        return context.getString(R.string.widget_timetable_weekday,
                labels[date.getDayOfWeek().getValue() - 1]);
    }

    @NonNull
    private static String dateTitle(@NonNull Context context, @NonNull LocalDate date) {
        return context.getString(R.string.widget_timetable_month_day_weekday,
                date.getMonthValue(), date.getDayOfMonth(), weekdayLabel(context, date));
    }

    private static PendingIntent openTimetable(@NonNull Context context, int appWidgetId) {
        Intent intent = new Intent(context, StudyActivity.class)
                .putExtra(StudyActivity.EXTRA_TIMETABLE, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(context, appWidgetId, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
