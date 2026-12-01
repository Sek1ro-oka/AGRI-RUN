package org.localroute.app.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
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
 * 课程表 2×2：下一节/正在上的课程 + 随后一节；今天课后自动换成下一个有课日。
 *
 * <p>参考卡片式层级，不再画圆点与时间轴。所有状态判断在纯 Java 的
 * {@link TimetableWidgetPlan}，这里只负责把状态翻译成 RemoteViews 与文案。
 */
public final class TimetableWidgetProvider extends AppWidgetProvider {

    public static final String ACTION_PIN_SUCCESS = "org.localroute.app.widget.PIN_SUCCESS";
    /** 系统只在组件真正落地时发送成功回调；设置页据此取消延迟兜底引导。 */
    private static volatile long lastPinSuccessAt;

    public static void resetPinResult() {
        lastPinSuccessAt = 0;
    }

    public static boolean pinSucceededAfter(long startedAt) {
        return lastPinSuccessAt >= startedAt;
    }

    @Override
    public void onReceive(@NonNull Context context, @NonNull Intent intent) {
        if (ACTION_PIN_SUCCESS.equals(intent.getAction())) {
            lastPinSuccessAt = SystemClock.elapsedRealtime();
            Toast.makeText(context, R.string.widget_pin_success, Toast.LENGTH_SHORT).show();
            return;
        }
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
            int cards = cardsFor(manager.getAppWidgetOptions(appWidgetId));
            manager.updateAppWidget(appWidgetId, buildViews(context, cards, appWidgetId));
        }
    }

    private static int cardsFor(@Nullable Bundle options) {
        int heightDp = options == null ? 0
                : options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0);
        return TimetableWidgetPlan.cardsForHeight(heightDp);
    }

    /** 包内可见，供仪器测试直接渲染 RemoteViews。 */
    @NonNull
    static RemoteViews buildViews(@NonNull Context context, int maxCards, int appWidgetId) {
        LocalTime now = LocalTime.now();
        return buildViews(context, maxCards, appWidgetId, LocalDate.now(),
                now.getHour() * 60 + now.getMinute());
    }

    /** 固定日期/分钟的重载只给测试用；正式路径始终取设备时钟。 */
    @NonNull
    static RemoteViews buildViews(@NonNull Context context, int maxCards, int appWidgetId,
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
        bindRemaining(context, views, plan);
        views.removeAllViews(R.id.widgetTimetableCards);
        views.setViewVisibility(R.id.widgetTimetableCards, android.view.View.VISIBLE);
        views.setViewVisibility(R.id.widgetTimetableState, android.view.View.GONE);

        switch (plan.status()) {
            case NOT_IMPORTED:
                showState(context, views, context.getString(R.string.widget_timetable_not_imported));
                return views;
            case SEMESTER_DONE:
                showState(context, views,
                        context.getString(R.string.widget_timetable_semester_done));
                return views;
            case UPCOMING:
                addTodayCards(context, views, plan, plan.next(), maxCards);
                return views;
            case IN_CLASS:
                addTodayCards(context, views, plan, plan.current(), maxCards);
                return views;
            case TODAY_DONE:
            case TODAY_CLEAR:
            default:
                addNextDayCards(context, views, plan, maxCards);
                return views;
        }
    }

    private static void bindRemaining(@NonNull Context context, @NonNull RemoteViews views,
                                      @NonNull TimetableWidgetPlan plan) {
        String text = null;
        boolean strong = false;
        switch (plan.status()) {
            case UPCOMING:
            case IN_CLASS:
                text = context.getString(R.string.widget_timetable_remaining,
                        plan.todayRemaining());
                strong = true;
                break;
            case TODAY_DONE:
            case TODAY_CLEAR:
                if (plan.closedToday()) {
                    text = context.getString(R.string.widget_timetable_holiday);
                } else if (!plan.nextDaySlots().isEmpty()) {
                    text = context.getString(R.string.widget_timetable_next_available);
                }
                break;
            default:
                break;
        }
        if (text == null) {
            views.setViewVisibility(R.id.widgetTimetableRemaining, android.view.View.GONE);
            return;
        }
        views.setViewVisibility(R.id.widgetTimetableRemaining, android.view.View.VISIBLE);
        views.setTextViewText(R.id.widgetTimetableRemaining, text);
        views.setTextColor(R.id.widgetTimetableRemaining, ContextCompat.getColor(context,
                strong ? R.color.campus_mint_dark : R.color.campus_muted));
    }

    private static void addTodayCards(@NonNull Context context, @NonNull RemoteViews views,
                                      @NonNull TimetableWidgetPlan plan,
                                      @Nullable TimetableWidgetPlan.Slot primary, int maxCards) {
        if (primary == null) {
            showState(context, views,
                    context.getString(R.string.widget_timetable_today_none));
            return;
        }
        boolean live = plan.status() == TimetableWidgetPlan.Status.IN_CLASS;
        String label = live
                ? context.getString(R.string.widget_timetable_badge_live)
                : context.getString(R.string.widget_timetable_card_next, primary.startLabel());
        addCard(context, views, primary, true, label);

        if (maxCards <= 1) {
            return;
        }
        TimetableWidgetPlan.Slot later = laterToday(plan, primary);
        if (later != null) {
            addCard(context, views, later, false, "");
        }
    }

    private static void addNextDayCards(@NonNull Context context, @NonNull RemoteViews views,
                                        @NonNull TimetableWidgetPlan plan, int maxCards) {
        List<TimetableWidgetPlan.Slot> slots = plan.nextDaySlots();
        if (slots.isEmpty()) {
            showState(context, views, context.getString(R.string.widget_timetable_next_none,
                    TimetableWidgetPlan.HORIZON_DAYS));
            return;
        }
        TimetableWidgetPlan.Slot primary = slots.get(0);
        String date = plan.nextDayDate() == null ? ""
                : shortDateLabel(context, plan.nextDayDate());
        addCard(context, views, primary, true,
                context.getString(R.string.widget_timetable_card_future, date,
                        primary.startLabel()));
        if (maxCards > 1 && slots.size() > 1) {
            addCard(context, views, slots.get(1), false, "");
        }
    }

    private static void addCard(@NonNull Context context, @NonNull RemoteViews views,
                                @NonNull TimetableWidgetPlan.Slot slot, boolean highlight,
                                @NonNull String label) {
        RemoteViews card = new RemoteViews(context.getPackageName(),
                R.layout.widget_timetable_card);
        TimetableCourse course = slot.course();
        String meta;
        if (highlight) {
            card.setViewVisibility(R.id.widgetTimetableCardLabel, android.view.View.VISIBLE);
            card.setTextViewText(R.id.widgetTimetableCardLabel, label);
            meta = primaryMeta(context, slot);
        } else {
            // 2×2 高度有限：后续课程压成两行（时间+地点并入副标题），避免第二张卡被裁掉。
            card.setViewVisibility(R.id.widgetTimetableCardLabel, android.view.View.GONE);
            String place = course.location();
            meta = place.isEmpty() ? slot.startLabel()
                    : slot.startLabel() + " · " + place;
        }
        card.setTextViewText(R.id.widgetTimetableCardName, course.name().isEmpty()
                ? context.getString(R.string.widget_timetable_unnamed_course) : course.name());
        card.setTextViewText(R.id.widgetTimetableCardMeta, meta);
        card.setViewVisibility(R.id.widgetTimetableCardMeta,
                meta.isEmpty() ? android.view.View.GONE : android.view.View.VISIBLE);
        card.setInt(R.id.widgetTimetableCardRoot, "setBackgroundResource",
                highlight ? R.drawable.bg_widget_course_next
                        : R.drawable.bg_widget_course_neutral);
        card.setTextColor(R.id.widgetTimetableCardLabel, ContextCompat.getColor(context,
                highlight ? R.color.campus_mint_dark : R.color.campus_muted));
        card.setTextColor(R.id.widgetTimetableCardName, ContextCompat.getColor(context,
                highlight ? R.color.campus_mint_dark : R.color.campus_ink));
        card.setTextColor(R.id.widgetTimetableCardMeta,
                ContextCompat.getColor(context, R.color.campus_muted));
        views.addView(R.id.widgetTimetableCards, card);
    }

    /** 主卡副标题：地点 + 下课时间；没有地点时只说下课时间。 */
    @NonNull
    private static String primaryMeta(@NonNull Context context,
                                      @NonNull TimetableWidgetPlan.Slot slot) {
        String place = slot.course().location();
        return place.isEmpty()
                ? context.getString(R.string.widget_timetable_card_meta_end, slot.endLabel())
                : context.getString(R.string.widget_timetable_card_meta_place_end,
                        place, slot.endLabel());
    }

    /** 同一大节之后的下一节；找不到就只显示一张主卡。 */
    @Nullable
    private static TimetableWidgetPlan.Slot laterToday(
            @NonNull TimetableWidgetPlan plan, @NonNull TimetableWidgetPlan.Slot anchor) {
        for (TimetableWidgetPlan.Slot slot : plan.todaySlots()) {
            if (slot != anchor && slot.startMinutes() > anchor.startMinutes()) {
                return slot;
            }
        }
        return null;
    }

    private static void showState(@NonNull Context context, @NonNull RemoteViews views,
                                  @NonNull String text) {
        views.removeAllViews(R.id.widgetTimetableCards);
        views.setViewVisibility(R.id.widgetTimetableCards, android.view.View.GONE);
        views.setViewVisibility(R.id.widgetTimetableState, android.view.View.VISIBLE);
        views.setTextViewText(R.id.widgetTimetableState, text);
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
    private static String shortDateLabel(@NonNull Context context, @NonNull LocalDate date) {
        return context.getString(R.string.widget_timetable_short_date_weekday,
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
