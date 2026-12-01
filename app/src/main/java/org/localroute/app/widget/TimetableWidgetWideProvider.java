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
 * 课程表 4×2：左边今天未结束的课程，右边下一个有课日。
 *
 * <p>不使用旧版时间线/圆点，下一节用品牌浅绿卡片突出，其余课程用中性浅底；所有判断仍在
 * {@link TimetableWidgetWidePlan}，这里只负责翻译成 RemoteViews。
 */
public final class TimetableWidgetWideProvider extends AppWidgetProvider {

    /** 宿主没上报高度时按 4×2 的两行展示。 */
    private static final int DEFAULT_ROWS = 2;

    @Override
    public void onReceive(@NonNull Context context, @NonNull Intent intent) {
        super.onReceive(context, intent);
        String action = intent.getAction();
        if (Intent.ACTION_DATE_CHANGED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
            updateAll(context);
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
    }

    @Override
    public void onDisabled(@NonNull Context context) {
        TimetableWidgetSync.detachIfUnused(context);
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
        List<TimetableCourse> courses = StudyTimetableStore.loadCourses(context);
        LocalTime now = LocalTime.now();
        TimetableWidgetWidePlan plan = TimetableWidgetWidePlan.of(courses,
                StudyTimetableStore.loadSchedule(context),
                StudyTimetableStore.loadSemesterStart(context),
                StudyTimetableStore.loadTotalWeeks(context),
                LocalDate.now(), now.getHour() * 60 + now.getMinute(),
                StudyTimetableStore.loadAdjustments(context));

        RemoteViews views = new RemoteViews(context.getPackageName(),
                R.layout.widget_timetable_wide);
        views.setOnClickPendingIntent(R.id.widgetWideRoot, openTimetable(context, appWidgetId));
        boolean empty = plan.notImported();
        boolean semesterDone = plan.semesterDone();
        boolean stateOnly = empty || semesterDone;
        views.setViewVisibility(R.id.widgetWideHeader,
                empty ? android.view.View.GONE : android.view.View.VISIBLE);
        views.setViewVisibility(R.id.widgetWideColumns,
                stateOnly ? android.view.View.GONE : android.view.View.VISIBLE);
        views.setViewVisibility(R.id.widgetWideEmpty,
                stateOnly ? android.view.View.VISIBLE : android.view.View.GONE);
        views.setViewVisibility(R.id.widgetWideFinished,
                stateOnly ? android.view.View.GONE : android.view.View.VISIBLE);
        views.setViewVisibility(R.id.widgetWideOpen,
                stateOnly ? android.view.View.GONE : android.view.View.VISIBLE);
        views.setViewVisibility(R.id.widgetWideRemaining,
                stateOnly ? android.view.View.GONE : android.view.View.VISIBLE);
        if (empty) {
            views.setTextViewText(R.id.widgetWideEmpty,
                    context.getString(R.string.widget_timetable_not_imported));
            return views;
        }

        views.setTextViewText(R.id.widgetWideDate, context.getString(
                R.string.widget_timetable_date,
                plan.today().getMonthValue(), plan.today().getDayOfMonth()));
        views.setTextViewText(R.id.widgetWideWeek, context.getString(
                R.string.widget_timetable_meta,
                weekdayLabel(context, plan.today()), weekText(context, plan)));
        if (semesterDone) {
            views.setTextViewText(R.id.widgetWideEmpty,
                    context.getString(R.string.widget_timetable_semester_done));
            return views;
        }

        bindRemaining(context, views, plan);
        bindToday(context, views, plan, maxRows);
        bindNextDay(context, views, plan, maxRows);
        bindFooter(context, views, plan);
        return views;
    }

    private static void bindRemaining(@NonNull Context context, @NonNull RemoteViews views,
                                      @NonNull TimetableWidgetWidePlan plan) {
        String text;
        boolean active = !plan.todayUpcoming().isEmpty();
        if (active) {
            text = context.getString(R.string.widget_timetable_remaining,
                    plan.todayUpcoming().size());
        } else if (plan.todayTotal() > 0) {
            text = context.getString(R.string.widget_timetable_today_done_short);
        } else if (plan.todayClosed()) {
            text = context.getString(R.string.widget_timetable_holiday);
        } else {
            text = context.getString(R.string.widget_timetable_today_none);
        }
        views.setTextViewText(R.id.widgetWideRemaining, text);
        views.setTextColor(R.id.widgetWideRemaining, ContextCompat.getColor(context,
                active ? R.color.campus_mint_dark : R.color.campus_muted));
    }

    private static void bindToday(@NonNull Context context, @NonNull RemoteViews views,
                                  @NonNull TimetableWidgetWidePlan plan, int maxRows) {
        views.removeAllViews(R.id.widgetWideLeftRows);
        List<TimetableWidgetWidePlan.Slot> rows = plan.todayRows(maxRows);
        for (int i = 0; i < rows.size(); i++) {
            views.addView(R.id.widgetWideLeftRows, rowViews(context, rows.get(i), i == 0));
        }
        boolean empty = rows.isEmpty();
        views.setViewVisibility(R.id.widgetWideLeftEmpty,
                empty ? android.view.View.VISIBLE : android.view.View.GONE);
        if (empty) {
            String text;
            if (plan.todayClosed()) {
                text = context.getString(R.string.widget_timetable_holiday);
            } else if (plan.todayTotal() > 0) {
                text = context.getString(R.string.widget_timetable_today_done_short);
            } else {
                text = context.getString(R.string.widget_timetable_today_none);
            }
            views.setTextViewText(R.id.widgetWideLeftEmpty, text);
        }
    }

    private static void bindNextDay(@NonNull Context context, @NonNull RemoteViews views,
                                    @NonNull TimetableWidgetWidePlan plan, int maxRows) {
        TimetableWidgetWidePlan.Day next = plan.nextDay();
        views.removeAllViews(R.id.widgetWideRightRows);
        views.setViewVisibility(R.id.widgetWideNextNote, android.view.View.GONE);
        if (next == null) {
            views.setTextViewText(R.id.widgetWideNextDate, context.getString(
                    R.string.widget_timetable_next_none, TimetableWidgetWidePlan.HORIZON_DAYS));
            return;
        }
        views.setTextViewText(R.id.widgetWideNextDate, shortDateLabel(context, next.date()));
        List<TimetableWidgetWidePlan.Slot> rows = plan.nextRows(next, maxRows);
        for (TimetableWidgetWidePlan.Slot slot : rows) {
            views.addView(R.id.widgetWideRightRows, rowViews(context, slot, false));
        }
        int hidden = plan.nextHidden(next, maxRows);
        String note = null;
        if (next.total() == 1) {
            note = context.getString(R.string.widget_timetable_wide_single);
        } else if (hidden > 0) {
            note = context.getString(R.string.widget_timetable_wide_more, hidden);
        }
        if (note != null) {
            views.setViewVisibility(R.id.widgetWideNextNote, android.view.View.VISIBLE);
            views.setTextViewText(R.id.widgetWideNextNote, note);
        }
    }

    private static void bindFooter(@NonNull Context context, @NonNull RemoteViews views,
                                   @NonNull TimetableWidgetWidePlan plan) {
        String text;
        if (plan.todayTotal() > 0) {
            text = context.getString(R.string.widget_timetable_wide_finished,
                    plan.todayFinished(), plan.todayTotal());
        } else {
            text = context.getString(plan.todayClosed()
                    ? R.string.widget_timetable_holiday
                    : R.string.widget_timetable_today_none);
        }
        views.setTextViewText(R.id.widgetWideFinished, text);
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
        if (highlight) {
            row.setViewVisibility(R.id.widgetWideRowBadge, android.view.View.VISIBLE);
            row.setTextViewText(R.id.widgetWideRowBadge, context.getString(slot.live()
                    ? R.string.widget_timetable_badge_live
                    : R.string.widget_timetable_badge_next));
        } else {
            row.setViewVisibility(R.id.widgetWideRowBadge, android.view.View.GONE);
        }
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
    private static String shortDateLabel(@NonNull Context context, @NonNull LocalDate date) {
        return context.getString(R.string.widget_timetable_short_date_weekday,
                date.getMonthValue(), date.getDayOfMonth(),
                weekdayLabel(context, date));
    }

    private static PendingIntent openTimetable(@NonNull Context context, int appWidgetId) {
        Intent intent = new Intent(context, StudyActivity.class)
                .putExtra(StudyActivity.EXTRA_TIMETABLE, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(context, appWidgetId, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
