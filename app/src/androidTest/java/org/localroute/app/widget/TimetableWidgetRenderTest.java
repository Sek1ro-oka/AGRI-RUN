package org.localroute.app.widget;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.ParcelFileDescriptor;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.RemoteViews;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.localroute.app.R;
import org.localroute.app.study.DayAdjustment;
import org.localroute.app.study.StudyTimetableStore;
import org.localroute.app.study.TimetableCourse;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** 2×2 课程表组件的真实 RemoteViews 渲染：各动态状态与浅/深色。 */
@RunWith(AndroidJUnit4.class)
public class TimetableWidgetRenderTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 18); // 周三
    private Context context;
    private Map<String, ?> saved;

    @Before
    public void prepare() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        saved = new HashMap<>(context.getSharedPreferences(StudyTimetableStore.PREFS, 0).getAll());
        context.getSharedPreferences(StudyTimetableStore.PREFS, 0).edit().clear().commit();
    }

    @After
    public void restore() {
        android.content.SharedPreferences.Editor editor =
                context.getSharedPreferences(StudyTimetableStore.PREFS, 0).edit().clear();
        for (Map.Entry<String, ?> entry : saved.entrySet()) {
            Object value = entry.getValue();
            if (value instanceof String) {
                editor.putString(entry.getKey(), (String) value);
            } else if (value instanceof Integer) {
                editor.putInt(entry.getKey(), (Integer) value);
            } else if (value instanceof Long) {
                editor.putLong(entry.getKey(), (Long) value);
            } else if (value instanceof Float) {
                editor.putFloat(entry.getKey(), (Float) value);
            } else if (value instanceof Boolean) {
                editor.putBoolean(entry.getKey(), (Boolean) value);
            }
        }
        editor.commit();
    }

    @Test
    public void rendersAllStates() throws Exception {
        seedTodayAndTomorrow();
        View upcoming = renderAndCapture("widget-2x2-upcoming-light", false,
                TimetableWidgetPlan.rowsForHeight(150), 150, 150, 14 * 60);
        assertStatus(upcoming, context.getString(R.string.widget_timetable_next_at, "15:20"));
        assertRowNames(upcoming, "操作系统A", "食品营养学D");
        assertHighlighted(upcoming, 0);

        renderAndCapture("widget-2x2-upcoming-dark", true,
                TimetableWidgetPlan.rowsForHeight(150), 150, 150, 14 * 60);
        View inClass = renderAndCapture("widget-2x2-in-class-light", false,
                TimetableWidgetPlan.rowsForHeight(150), 150, 150, 15 * 60 + 30);
        assertStatus(inClass, context.getString(R.string.widget_timetable_in_class));
        assertRowNames(inClass, "操作系统A", "食品营养学D");
        assertHighlighted(inClass, 0);

        View finished = renderAndCapture("widget-2x2-today-finished-light", false,
                TimetableWidgetPlan.rowsForHeight(150), 150, 150, 20 * 60);
        assertStatus(finished, context.getString(R.string.widget_timetable_today_done));
        assertRowNames(finished, "计算机组成原理C", "概率论");
        assertHighlighted(finished, 0);
        renderAndCapture("widget-2x2-today-finished-dark", true,
                TimetableWidgetPlan.rowsForHeight(150), 150, 150, 20 * 60);
        renderAndCapture("widget-2x2-today-finished-110", false,
                TimetableWidgetPlan.rowsForHeight(110), 150, 110, 20 * 60);
        renderAndCapture("widget-2x2-two-row-140", false,
                TimetableWidgetPlan.rowsForHeight(140), 150, 140, 14 * 60);
        renderAndCapture("widget-2x2-one-row-110", false,
                TimetableWidgetPlan.rowsForHeight(110), 150, 110, 14 * 60);

        seedSemesterDone();
        renderAndCapture("widget-2x2-semester-done-light", false,
                TimetableWidgetPlan.rowsForHeight(150), 150, 150, 12 * 60);
    }

    @Test
    public void rendersEmptyState() throws Exception {
        renderAndCapture("widget-2x2-empty-light", false,
                TimetableWidgetPlan.rowsForHeight(150), 150, 150, 12 * 60);
    }

    @Test
    public void rendersOverflowRows() throws Exception {
        seedManyToday();
        View view = renderAndCapture("widget-2x2-overflow-light", false,
                TimetableWidgetPlan.rowsForHeight(140), 150, 140, 7 * 60);
        assertRowNames(view, "高等数学", "大学英语");
        TextView note = view.findViewById(R.id.widgetTimetableNote);
        assertNotNull(note);
        assertEquals(context.getString(R.string.widget_timetable_more_after, 3),
                note.getText().toString());
    }

    @Test
    public void rendersTodayDoneWithoutNextDay() throws Exception {
        StudyTimetableStore.saveSemesterStart(context, monday(TODAY));
        StudyTimetableStore.saveTotalWeeks(context, 20);
        StudyTimetableStore.saveCourses(context, Collections.singletonList(
                TimetableCourse.create("今日最后一节", "", "A101",
                        TODAY.getDayOfWeek().getValue(), 1, 2, "1")));

        View view = renderAndCapture("widget-2x2-today-done-no-next-light", false,
                TimetableWidgetPlan.rowsForHeight(150), 150, 150, 20 * 60);
        assertStatus(view, context.getString(R.string.widget_timetable_today_done));
        TextView state = view.findViewById(R.id.widgetTimetableState);
        assertNotNull(state);
        assertEquals(View.VISIBLE, state.getVisibility());
        assertEquals(context.getString(R.string.widget_timetable_next_none,
                TimetableWidgetPlan.HORIZON_DAYS), state.getText().toString());
    }

    @Test
    public void rendersTodayClearAndHoliday() throws Exception {
        LocalDate today = LocalDate.now();
        seedTomorrowOnly(today);
        View clear = renderAndCapture("widget-2x2-today-clear-light", false,
                TimetableWidgetPlan.rowsForHeight(150), 150, 150, today, 12 * 60);
        assertStatus(clear, context.getString(R.string.widget_timetable_today_none));
        assertRowNames(clear, "计算机组成原理");
        assertHighlighted(clear, 0);

        StudyTimetableStore.saveAdjustments(context,
                Collections.singletonList(DayAdjustment.holiday(today)));
        View holiday = renderAndCapture("widget-2x2-holiday-light", false,
                TimetableWidgetPlan.rowsForHeight(150), 150, 150, today, 12 * 60);
        assertStatus(holiday, context.getString(R.string.widget_timetable_holiday));
        assertRowNames(holiday, "计算机组成原理");
        assertHighlighted(holiday, 0);
    }

    private void seedManyToday() {
        StudyTimetableStore.saveSemesterStart(context, monday(TODAY));
        StudyTimetableStore.saveTotalWeeks(context, 20);
        int todayWeekday = TODAY.getDayOfWeek().getValue();
        List<TimetableCourse> courses = new ArrayList<>();
        add(courses, "高等数学", "A101", todayWeekday, 1, 2);
        add(courses, "大学英语", "B202", todayWeekday, 3, 4);
        add(courses, "数据结构", "C303", todayWeekday, 5, 6);
        add(courses, "体育", "操场", todayWeekday, 7, 8);
        add(courses, "马克思主义", "D202", todayWeekday, 10, 10);
        StudyTimetableStore.saveCourses(context, courses);
    }

    private void seedTomorrowOnly(LocalDate today) {
        StudyTimetableStore.saveSemesterStart(context, monday(today));
        StudyTimetableStore.saveTotalWeeks(context, 20);
        int tomorrowWeekday = today.plusDays(1).getDayOfWeek().getValue();
        List<TimetableCourse> courses = new ArrayList<>();
        add(courses, "计算机组成原理", "学10楼211", tomorrowWeekday, 1, 2);
        StudyTimetableStore.saveCourses(context, courses);
        StudyTimetableStore.saveAdjustments(context, Collections.emptyList());
    }

    private View renderAndCapture(String name, boolean dark, int maxRows, int widthDp, int heightDp,
                                  int nowMinutes) throws Exception {
        return renderAndCapture(name, dark, maxRows, widthDp, heightDp, TODAY, nowMinutes);
    }

    private View renderAndCapture(String name, boolean dark, int maxRows, int widthDp, int heightDp,
                                  LocalDate today, int nowMinutes) throws Exception {
        Context renderContext = dark ? darkContext(context) : lightContext(context);
        RemoteViews views = TimetableWidgetProvider.buildViews(renderContext, maxRows, 1,
                today, nowMinutes);
        assertNotNull(views);
        FrameLayout parent = new FrameLayout(renderContext);
        View view = views.apply(renderContext, parent);
        assertNotNull(view);
        int width = Math.round(widthDp * renderContext.getResources().getDisplayMetrics().density);
        int height = Math.round(heightDp * renderContext.getResources().getDisplayMetrics().density);
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, width, height);

        ViewGroup rows = view.findViewById(R.id.widgetTimetableRows);
        View state = view.findViewById(R.id.widgetTimetableState);
        assertNotNull(rows);
        assertNotNull(state);
        assertTrue("课程行数超过上限", rows.getChildCount() <= maxRows);
        if (rows.getChildCount() == 0) {
            assertEquals(View.VISIBLE, state.getVisibility());
        } else {
            assertEquals(View.GONE, state.getVisibility());
        }

        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(dark ? Color.rgb(13, 20, 17) : Color.rgb(245, 246, 250));
        view.draw(canvas);
        File directory = context.getExternalFilesDir("review");
        assertNotNull(directory);
        try (FileOutputStream out = new FileOutputStream(new File(directory, name + ".png"))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        bitmap.recycle();
        shell("mkdir -p /sdcard/Download/agri-run-review");
        shell("cp " + new File(directory, name + ".png").getAbsolutePath()
                + " /sdcard/Download/agri-run-review/" + name + ".png");
        return view;
    }

    private static void assertStatus(View view, String expected) {
        TextView status = view.findViewById(R.id.widgetTimetableStatus);
        assertNotNull(status);
        assertEquals(View.VISIBLE, status.getVisibility());
        assertEquals(expected, status.getText().toString());
    }

    private static void assertRowNames(View view, String... expected) {
        ViewGroup rows = view.findViewById(R.id.widgetTimetableRows);
        assertNotNull(rows);
        assertEquals(expected.length, rows.getChildCount());
        for (int i = 0; i < expected.length; i++) {
            TextView name = rows.getChildAt(i).findViewById(R.id.widgetTimetableRowName);
            assertNotNull(name);
            assertEquals(expected[i], name.getText().toString());
        }
    }

    private static void assertHighlighted(View view, int index) {
        ViewGroup rows = view.findViewById(R.id.widgetTimetableRows);
        assertNotNull(rows);
        TextView name = rows.getChildAt(index).findViewById(R.id.widgetTimetableRowName);
        assertNotNull(name);
        assertEquals(ContextCompat.getColor(view.getContext(), R.color.campus_mint_dark),
                name.getCurrentTextColor());
    }

    private void seedTodayAndTomorrow() {
        StudyTimetableStore.saveSemesterStart(context, monday(TODAY));
        StudyTimetableStore.saveTotalWeeks(context, 20);
        int todayWeekday = TODAY.getDayOfWeek().getValue();
        int tomorrowWeekday = TODAY.plusDays(1).getDayOfWeek().getValue();
        List<TimetableCourse> courses = new ArrayList<>();
        add(courses, "操作系统A", "学10楼315", todayWeekday, 8, 9);
        add(courses, "食品营养学D", "教5楼302", todayWeekday, 10, 10);
        add(courses, "计算机组成原理C", "学10楼211", tomorrowWeekday, 1, 2);
        add(courses, "概率论", "教5楼101", tomorrowWeekday, 3, 4);
        StudyTimetableStore.saveCourses(context, courses);
    }

    private void seedSemesterDone() {
        StudyTimetableStore.saveSemesterStart(context, monday(TODAY).minusWeeks(21));
        StudyTimetableStore.saveTotalWeeks(context, 20);
        List<TimetableCourse> courses = new ArrayList<>();
        add(courses, "操作系统A", "学10楼315", TODAY.getDayOfWeek().getValue(), 8, 9);
        StudyTimetableStore.saveCourses(context, courses);
    }

    private static void add(List<TimetableCourse> courses, String name, String place,
                            int weekday, int start, int end) {
        courses.add(TimetableCourse.create(name, "", place, weekday, start, end, "1-20"));
    }

    private static LocalDate monday(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private static Context lightContext(Context base) {
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.uiMode = (config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                | Configuration.UI_MODE_NIGHT_NO;
        return base.createConfigurationContext(config);
    }

    private static Context darkContext(Context base) {
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.uiMode = (config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                | Configuration.UI_MODE_NIGHT_YES;
        return base.createConfigurationContext(config);
    }

    private static void shell(String command) throws Exception {
        try (ParcelFileDescriptor descriptor =
                     InstrumentationRegistry.getInstrumentation().getUiAutomation()
                             .executeShellCommand(command);
             FileInputStream in = new FileInputStream(descriptor.getFileDescriptor())) {
            byte[] buffer = new byte[1024];
            while (in.read(buffer) != -1) {
            }
        }
    }
}
