package org.localroute.app.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.RemoteViews;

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
 * 课程表 4×2：今天完整课程 + 下一个有课日。
 *
 * <p>区块只按“今天有没有课 / 有没有下一个有课日”显隐；上课、下课只切换高亮，不移除课程。
 * 两个区块都有内容时并排，只剩一边时自动占满整行。
 */
public final class TimetableWidgetWideProvider extends AppWidgetProvider {

    private static final int DEFAULT_ROWS = 2;

    @Override
    public void onReceive(@NonNull Context context, @NonNull Intent intent) {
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
                new ComponentName(context, TimetableWidgetWideProvider.class));
        render(context, manager, ids);
    }

    public static boolean hasInstances(@NonNull Context context) {
        return AppWidgetManager.getInstance(context).getAppWidgetIds(
                new ComponentName(context, TimetableWidgetWideProvider.class)).length > 0;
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
        return heightDp <= 0 ? DEFAULT_ROWS : TimetableWidgetWidePlan.maxRows(heightDp);
    }

    /** 包内可见，供仪器测试直接渲染 RemoteViews。 */
    @NonNull
    static RemoteViews buildViews(@NonNull Context context, int maxRows, int appWidgetId) {
        LocalTime now = LocalTime.now();
        return buildViews(context, maxRows, appWidgetId, LocalDate.now(),
                now.getHour() * 60 + now.getMinute());
    }

    @NonNull
    static RemoteViews buildViews(@NonNull Context context, int maxRows, int appWidgetId,
                                  @NonNull LocalDate today, int nowMinutes) {
        List<TimetableCourse> courses = StudyTimetableStore.loadCourses(context);
        TimetableWidgetWidePlan plan = TimetableWidgetWidePlan.of(courses,
                StudyTimetableStore.loadSchedule(context),
                StudyTimetableStore.loadSemesterStart(context),
                StudyTimetableStore.loadTotalWeeks(context),
                today, nowMinutes, StudyTimetableStore.loadAdjustments(context));

        RemoteViews views = new RemoteViews(context.getPackageName(),
                R.layout.widget_timetable_wide);
        views.setOnClickPendingIntent(R.id.widgetWideRoot, openTimetable(context, appWidgetId));
        views.setViewVisibility(R.id.widgetWideStatus, android.view.View.GONE);
        views.setViewVisibility(R.id.widgetWideEmpty, android.view.View.GONE);
        views.setViewVisibility(R.id.widgetWideColumns, android.view.View.VISIBLE);
        views.setViewVisibility(R.id.widgetWideHeader,
                plan.notImported() ? android.view.View.GONE : android.view.View.VISIBLE);

        if (plan.notImported()) {
            showEmpty(context, views, R.string.widget_timetable_not_imported);
            return views;
        }
        views.setTextViewText(R.id.widgetWideDate, context.getString(
                R.string.widget_timetable_date,
                plan.today().getMonthValue(), plan.today().getDayOfMonth()));
        views.setTextViewText(R.id.widgetWideWeek, context.getString(
                R.string.widget_timetable_meta,
                weekdayLabel(context, plan.today()), weekText(context, plan)));
        if (plan.semesterDone()) {
            showEmpty(context, views, R.string.widget_timetable_semester_done);
            return views;
        }

        boolean hasToday = plan.todayTotal() > 0;
        TimetableWidgetWidePlan.Day next = plan.nextDay();
        boolean hasNext = next != null;
        if (!hasToday) {
            views.setViewVisibility(R.id.widgetWideStatus, android.view.View.VISIBLE);
            views.setTextViewText(R.id.widgetWideStatus, context.getString(
                    plan.todayClosed() ? R.string.widget_timetable_holiday
                            : R.string.widget_timetable_today_none));
        }
        if (!hasToday && !hasNext) {
            showEmpty(context, views, R.string.widget_timetable_next_none,
                    TimetableWidgetWidePlan.HORIZON_DAYS);
            return views;
        }

        views.setViewVisibility(R.id.widgetWideLeftColumn,
                hasToday ? android.view.View.VISIBLE : android.view.View.GONE);
        views.setViewVisibility(R.id.widgetWideRightColumn,
                hasNext ? android.view.View.VISIBLE : android.view.View.GONE);
        views.removeAllViews(R.id.widgetWideLeftRows);
        views.removeAllViews(R.id.widgetWideRightRows);
        views.setViewVisibility(R.id.widgetWideLeftNote, android.view.View.GONE);
        views.setViewVisibility(R.id.widgetWideRightNote, android.view.View.GONE);

        if (hasToday) {
            bindColumn(context, views, R.id.widgetWideLeftRows, R.id.widgetWideLeftNote,
                    plan.todaySlots(), maxRows, plan.highlightedToday());
        }
        if (hasNext) {
            views.setTextViewText(R.id.widgetWideNextTitle, dateTitle(context, next.date()));
            bindColumn(context, views, R.id.widgetWideRightRows, R.id.widgetWideRightNote,
                    next.slots(), maxRows, null);
        }
        return views;
    }

    private static void bindColumn(@NonNull Context context, @NonNull RemoteViews views,
                                   int rowsId, int noteId,
                                   @NonNull List<TimetableWidgetWidePlan.Slot> slots,
                                   int maxRows,
                                   @Nullable TimetableWidgetWidePlan.Slot highlight) {
        int limit = Math.max(1, maxRows);
        int start = windowStart(highlight, slots, limit);
        int end = Math.min(start + limit, slots.size());
        for (int i = start; i < end; i++) {
            TimetableWidgetWidePlan.Slot slot = slots.get(i);
            views.addView(rowsId, rowViews(context, slot, slot == highlight));
        }
        int hidden = slots.size() - (end - start);
        if (hidden > 0) {
            views.setViewVisibility(noteId, android.view.View.VISIBLE);
            views.setTextViewText(noteId,
                    context.getString(R.string.widget_timetable_wide_more, hidden));
        }
    }

    private static int windowStart(@Nullable TimetableWidgetWidePlan.Slot highlight,
                                   @NonNull List<TimetableWidgetWidePlan.Slot> slots, int limit) {
        if (highlight == null || limit <= 0) {
            return 0;
        }
        int index = slots.indexOf(highlight);
        return index < 0 ? 0 : Math.min(index, Math.max(0, slots.size() - limit));
    }

    private static void showEmpty(@NonNull Context context, @NonNull RemoteViews views,
                                  int textRes, Object... args) {
        views.setViewVisibility(R.id.widgetWideColumns, android.view.View.GONE);
        views.setViewVisibility(R.id.widgetWideEmpty, android.view.View.VISIBLE);
        views.setTextViewText(R.id.widgetWideEmpty,
                args.length == 0 ? context.getString(textRes)
                        : context.getString(textRes, args));
    }

    @NonNull
    private static RemoteViews rowViews(@NonNull Context context,
                                        @NonNull TimetableWidgetWidePlan.Slot slot,
                                        boolean highlight) {
        RemoteViews row = new RemoteViews(context.getPackageName(),
                R.layout.widget_timetable_wide_row);
        TimetableCourse course = slot.course();
        String name = course.name().isEmpty()
                ? context.getString(R.string.widget_timetable_unnamed_course) : course.name();
        row.setTextViewText(R.id.widgetWideRowTime,
                slot.startLabel() + " – " + slot.endLabel());
        row.setTextViewText(R.id.widgetWideRowName, name);
        String place = course.location();
        row.setTextViewText(R.id.widgetWideRowPlace, place);
        row.setViewVisibility(R.id.widgetWideRowPlace,
                place.isEmpty() ? android.view.View.GONE : android.view.View.VISIBLE);
        row.setInt(R.id.widgetWideRowCard, "setBackgroundResource",
                highlight ? R.drawable.bg_widget_course_next
                        : R.drawable.bg_widget_course_neutral);
        int strong = ContextCompat.getColor(context,
                highlight ? R.color.campus_mint_dark : R.color.campus_ink);
        int weak = ContextCompat.getColor(context,
                highlight ? R.color.campus_mint_dark : R.color.campus_muted);
        row.setTextColor(R.id.widgetWideRowName, strong);
        row.setTextColor(R.id.widgetWideRowTime, weak);
        row.setTextColor(R.id.widgetWideRowPlace, weak);
        return row;
    }

    @NonNull
    private static String weekText(@NonNull Context context,
                                   @NonNull TimetableWidgetWidePlan plan) {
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
