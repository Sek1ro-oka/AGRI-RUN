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
 * 课程表 4×2：今天剩余课程与下一个有课日，按可用高度纵向排布。
 * 日期与状态始终属于今天；正在上课的课优先高亮，否则高亮今天的下一节；明日/下次有课日第 1 节优先整行卡片，
 * 第 2 节起（或在今日尚未结束/整行放不下时从第 1 节起）用单行摘要条。
 */
public final class TimetableWidgetWideProvider extends AppWidgetProvider {

    private static final int DEFAULT_WIDTH_DP = 360;
    private static final int DEFAULT_HEIGHT_DP = 180;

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
            Bundle options = manager.getAppWidgetOptions(appWidgetId);
            int width = dimension(options, AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,
                    DEFAULT_WIDTH_DP);
            int height = dimension(options, AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,
                    DEFAULT_HEIGHT_DP);
            LocalTime now = LocalTime.now();
            manager.updateAppWidget(appWidgetId, buildViews(context, width, height,
                    appWidgetId, LocalDate.now(), now.getHour() * 60 + now.getMinute()));
        }
    }

    private static int dimension(@Nullable Bundle options, String key, int fallback) {
        int value = options == null ? 0 : options.getInt(key, 0);
        return value > 0 ? value : fallback;
    }

    /** 固定尺寸/时间的入口也供仪器测试直接渲染 RemoteViews。 */
    @NonNull
    static RemoteViews buildViews(@NonNull Context context, int widthDp, int heightDp,
                                  int appWidgetId, @NonNull LocalDate today, int nowMinutes) {
        List<TimetableCourse> courses = StudyTimetableStore.loadCourses(context);
        TimetableWidgetWidePlan plan = TimetableWidgetWidePlan.of(courses,
                StudyTimetableStore.loadSchedule(context),
                StudyTimetableStore.loadSemesterStart(context),
                StudyTimetableStore.loadTotalWeeks(context),
                today, nowMinutes, StudyTimetableStore.loadAdjustments(context));

        String date = context.getString(R.string.widget_timetable_date,
                today.getMonthValue(), today.getDayOfMonth());
        String meta = context.getString(R.string.widget_timetable_meta,
                weekdayLabel(context, today), weekText(context, plan));
        TimetableWidgetWideLayout layout = new TimetableWidgetWideLayout(
                context, plan, widthDp, heightDp, date, meta);
        RemoteViews views = new RemoteViews(context.getPackageName(),
                R.layout.widget_timetable_wide);
        views.setOnClickPendingIntent(R.id.widgetWideRoot, openTimetable(context, appWidgetId));
        views.setViewPadding(R.id.widgetWideRoot, layout.horizontalPadding, layout.verticalPadding,
                layout.horizontalPadding, layout.bottomPadding);
        views.setViewPadding(R.id.widgetWideGroups, 0, layout.headerGap, 0, 0);
        views.setViewPadding(R.id.widgetWideEmpty, 0, layout.headerGap, 0, 0);
        views.removeAllViews(R.id.widgetWideHeader);
        views.addView(R.id.widgetWideHeader, new RemoteViews(context.getPackageName(),
                layout.stackedHeader ? R.layout.widget_timetable_wide_header_compact
                        : R.layout.widget_timetable_wide_header));
        views.setTextViewText(R.id.widgetWideDate, date);
        views.setTextViewTextSize(R.id.widgetWideDate, android.util.TypedValue.COMPLEX_UNIT_PX,
                layout.dateTextSize);
        views.setTextViewText(R.id.widgetWideWeek, meta);
        views.setInt(R.id.widgetWideStatus, "setMinimumWidth", layout.statusWidth);
        views.setTextViewText(R.id.widgetWideStatus, todayStatus(context, plan));
        views.setTextColor(R.id.widgetWideStatus, ContextCompat.getColor(context,
                plan.todayUpcoming().isEmpty() ? R.color.widget_wide_muted
                        : R.color.widget_wide_on_highlight));
        views.removeAllViews(R.id.widgetWideGroups);
        views.setViewVisibility(R.id.widgetWideGroups, android.view.View.VISIBLE);
        views.setViewVisibility(R.id.widgetWideEmpty, android.view.View.GONE);

        if (plan.notImported()) {
            showEmpty(context, views, R.string.widget_timetable_not_imported);
        } else if (plan.semesterDone()) {
            showEmpty(context, views, R.string.widget_timetable_semester_done);
        } else if (layout.todayRows == 0 && !layout.nextFull && layout.nextSlim == 0) {
            showEmpty(context, views, R.string.widget_timetable_next_none,
                    TimetableWidgetWidePlan.HORIZON_DAYS);
        } else {
            if (layout.todayRows > 0) {
                views.addView(R.id.widgetWideGroups, groupViews(context,
                        context.getString(R.string.widget_timetable_today_title), "",
                        plan.todayUpcoming(), layout.todayRows, plan.highlightedToday(), layout));
            }
            if (layout.nextFull || layout.nextSlim > 0) {
                TimetableWidgetWidePlan.Day next = plan.nextDay();
                String baseTitle = next.date().equals(today.plusDays(1))
                        ? context.getString(R.string.widget_timetable_wide_tomorrow)
                        : context.getString(R.string.widget_timetable_wide_weekday_courses,
                                weekdayLabel(context, next.date()));
                int total = next.slots().size();
                int visible = (layout.nextFull ? 1 : 0) + layout.nextSlim;
                int hidden = total - visible;
                String title = hidden > 0
                        ? baseTitle + " · " + context.getString(
                                R.string.widget_timetable_wide_day_total, total)
                        : baseTitle;
                views.addView(R.id.widgetWideGroups, nextGroupViews(context, baseTitle, title,
                        dateTitle(context, next.date()), next.slots(), layout,
                        layout.todayRows > 0));
            }
        }
        return views;
    }

    @NonNull
    private static String todayStatus(Context context, TimetableWidgetWidePlan plan) {
        if (plan.notImported()) {
            return context.getString(R.string.widget_timetable_wide_not_imported);
        }
        if (!plan.todayUpcoming().isEmpty()) {
            return context.getString(R.string.widget_timetable_wide_remaining,
                    plan.todayUpcoming().size());
        }
        return context.getString(plan.todayDone() ? R.string.widget_timetable_today_done
                : R.string.widget_timetable_wide_today_none);
    }

    @NonNull
    private static RemoteViews groupViews(Context context, String title, String date,
                                          List<TimetableWidgetWidePlan.Slot> slots, int count,
                                          @Nullable TimetableWidgetWidePlan.Slot highlight,
                                          TimetableWidgetWideLayout layout) {
        RemoteViews group = new RemoteViews(context.getPackageName(),
                R.layout.widget_timetable_wide_group);
        group.setViewVisibility(R.id.widgetWideGroupHeader,
                date.isEmpty() ? android.view.View.GONE : android.view.View.VISIBLE);
        group.setTextViewText(R.id.widgetWideGroupTitle, title);
        group.setTextViewText(R.id.widgetWideGroupDate, date);
        int hidden = slots.size() - count;
        group.setViewVisibility(R.id.widgetWideGroupMore,
                android.view.View.GONE);
        group.setTextViewText(R.id.widgetWideGroupMore,
                context.getString(R.string.widget_timetable_wide_more, hidden));
        group.setContentDescription(R.id.widgetWideGroupTitle, hidden > 0
                ? title + "，" + context.getString(R.string.widget_timetable_more_after, hidden)
                : title);
        group.setContentDescription(R.id.widgetWideGroup, hidden > 0
                ? title + "，" + context.getString(R.string.widget_timetable_more_after, hidden)
                : title);
        group.removeAllViews(R.id.widgetWideGroupRows);
        for (int i = 0; i < count; i++) {
            TimetableWidgetWidePlan.Slot slot = slots.get(i);
            RemoteViews row = rowViews(context, slot, slot == highlight, layout);
            row.setViewPadding(R.id.widgetWideRowFrame, 0, i > 0 ? layout.rowGap : 0, 0, 0);
            group.addView(R.id.widgetWideGroupRows, row);
        }
        return group;
    }

    /** 下一个有课日：第 1 节整行（放不下/今日未结束时从第 1 节起全是摘要条）。 */
    @NonNull
    private static RemoteViews nextGroupViews(Context context, String baseTitle, String title,
                                              String date, List<TimetableWidgetWidePlan.Slot> slots,
                                              TimetableWidgetWideLayout layout,
                                              boolean afterToday) {
        RemoteViews group = new RemoteViews(context.getPackageName(),
                R.layout.widget_timetable_wide_group);
        group.setViewPadding(R.id.widgetWideGroup, 0, afterToday ? layout.groupGap : 0, 0, 0);
        group.setViewVisibility(R.id.widgetWideGroupHeader, android.view.View.VISIBLE);
        group.setTextViewText(R.id.widgetWideGroupTitle, title);
        group.setTextViewText(R.id.widgetWideGroupDate, date);
        group.setViewVisibility(R.id.widgetWideGroupMore, android.view.View.GONE);
        int visible = (layout.nextFull ? 1 : 0) + layout.nextSlim;
        int hidden = slots.size() - visible;
        String spoken = hidden > 0
                ? baseTitle + "，" + context.getString(R.string.widget_timetable_more_after, hidden)
                : baseTitle;
        group.setContentDescription(R.id.widgetWideGroupTitle, spoken);
        group.setContentDescription(R.id.widgetWideGroup, spoken);
        group.removeAllViews(R.id.widgetWideGroupRows);
        int start = 0;
        if (layout.nextFull) {
            group.addView(R.id.widgetWideGroupRows,
                    rowViews(context, slots.get(0), false, layout));
            start = 1;
        }
        for (int i = 0; i < layout.nextSlim && start + i < slots.size(); i++) {
            group.addView(R.id.widgetWideGroupRows,
                    slimViews(context, slots.get(start + i), layout, i == 0));
        }
        return group;
    }

    /** 摘要条：单行「开始时间 + 课名 + 教室」，颜色走 XML 里的中性色令牌。 */
    @NonNull
    private static RemoteViews slimViews(@NonNull Context context,
                                         @NonNull TimetableWidgetWidePlan.Slot slot,
                                         @NonNull TimetableWidgetWideLayout layout,
                                         boolean first) {
        RemoteViews row = new RemoteViews(context.getPackageName(),
                R.layout.widget_timetable_wide_slim);
        TimetableCourse course = slot.course();
        String name = course.name().isEmpty()
                ? context.getString(R.string.widget_timetable_unnamed_course) : course.name();
        row.setInt(R.id.widgetWideSlim, "setMinimumHeight", layout.slimHeight);
        row.setViewPadding(R.id.widgetWideSlimFrame, 0,
                first ? layout.slimFirstGap : layout.slimGap, 0, 0);
        row.setTextViewText(R.id.widgetWideSlimStart, slot.startLabel());
        row.setTextViewText(R.id.widgetWideSlimName, name);
        row.setTextViewText(R.id.widgetWideSlimPlace, course.location());
        return row;
    }

    private static void showEmpty(Context context, RemoteViews views, int textRes,
                                  Object... args) {
        views.setViewVisibility(R.id.widgetWideGroups, android.view.View.GONE);
        views.setViewVisibility(R.id.widgetWideEmpty, android.view.View.VISIBLE);
        views.setTextViewText(R.id.widgetWideEmptyTitle, context.getString(
                textRes == R.string.widget_timetable_not_imported
                        ? R.string.widget_timetable_wide_import_title
                        : R.string.widget_timetable_wide_no_courses));
        views.setTextViewText(R.id.widgetWideEmptyText,
                textRes == R.string.widget_timetable_not_imported
                        ? context.getString(R.string.widget_timetable_wide_import_help)
                        : args.length == 0 ? context.getString(textRes)
                        : context.getString(textRes, args));
    }

    @NonNull
    private static RemoteViews rowViews(Context context, TimetableWidgetWidePlan.Slot slot,
                                        boolean highlight, TimetableWidgetWideLayout layout) {
        RemoteViews row = new RemoteViews(context.getPackageName(),
                R.layout.widget_timetable_wide_row);
        TimetableCourse course = slot.course();
        String name = course.name().isEmpty()
                ? context.getString(R.string.widget_timetable_unnamed_course) : course.name();
        row.setInt(R.id.widgetWideRowCard, "setMinimumHeight", layout.rowHeight);
        row.setInt(R.id.widgetWideRowTimes, "setMinimumWidth", layout.timeWidth);
        row.setTextViewTextSize(R.id.widgetWideRowTime, android.util.TypedValue.COMPLEX_UNIT_PX,
                layout.timeTextSize);
        row.setInt(R.id.widgetWideRowName, "setMaxLines", layout.nameLines);
        row.setTextViewText(R.id.widgetWideRowTime, slot.startLabel());
        row.setTextViewText(R.id.widgetWideRowEnd, slot.endLabel());
        row.setTextViewText(R.id.widgetWideRowName, name);
        row.setTextViewText(R.id.widgetWideRowPlace, course.location());
        row.setViewVisibility(R.id.widgetWideRowBadge, highlight || slot.live()
                ? android.view.View.VISIBLE : android.view.View.GONE);
        row.setTextViewText(R.id.widgetWideRowBadge, context.getString(slot.live()
                ? R.string.widget_timetable_in_class : R.string.widget_timetable_wide_next_badge));
        row.setInt(R.id.widgetWideRowCard, "setBackgroundResource",
                highlight ? R.drawable.bg_widget_wide_next : R.drawable.bg_widget_wide_course);
        int strong = ContextCompat.getColor(context,
                highlight ? R.color.widget_wide_on_highlight : R.color.widget_wide_text);
        int weak = ContextCompat.getColor(context,
                highlight ? R.color.widget_wide_highlight_secondary : R.color.widget_wide_muted);
        row.setInt(R.id.widgetWideRowDivider, "setBackgroundColor", ContextCompat.getColor(context,
                highlight ? R.color.widget_wide_highlight_divider : R.color.widget_wide_divider));
        row.setTextColor(R.id.widgetWideRowName, strong);
        row.setTextColor(R.id.widgetWideRowTime, strong);
        row.setTextColor(R.id.widgetWideRowEnd, weak);
        row.setTextColor(R.id.widgetWideRowPlace, weak);
        row.setTextColor(R.id.widgetWideRowBadge, highlight ? strong : weak);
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
        return context.getString(R.string.widget_timetable_wide_week, plan.teachingWeek());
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
