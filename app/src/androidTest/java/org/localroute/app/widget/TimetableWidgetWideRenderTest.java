package org.localroute.app.widget;

import android.content.Context;
import android.content.SharedPreferences;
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
import org.localroute.app.study.SemesterCalendar;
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
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** 4×2 组件：自适应双栏、完整今日课程、空态/学期结束与浅深色。 */
@RunWith(AndroidJUnit4.class)
public class TimetableWidgetWideRenderTest {

    private static final String PREFS = StudyTimetableStore.PREFS;
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 18);
    private Context context;
    private Map<String, ?> saved;

    @Before
    public void prepare() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        saved = new HashMap<>(context.getSharedPreferences(PREFS, 0).getAll());
        context.getSharedPreferences(PREFS, 0).edit().clear().commit();
    }

    @After
    public void restore() {
        SharedPreferences.Editor editor = context.getSharedPreferences(PREFS, 0).edit();
        editor.clear();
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
            } else if (value instanceof Set) {
                throw new AssertionError("unexpected pref type: " + entry.getKey());
            }
        }
        editor.commit();
    }

    @Test
    public void rendersTodayWithNextDayAtBothSizes() throws Exception {
        seedTodayAndNext();
        View wide = renderAndCapture("widget-wide-4x3-light", false,
                TimetableWidgetWidePlan.maxRows(190), 330, 190, 14 * 60);
        assertStatus(wide, context.getString(R.string.widget_timetable_in_class));
        assertRowNames(R.id.widgetWideLeftRows, wide, "数据结构", "体育");
        assertRowNames(R.id.widgetWideRightRows, wide, "操作系统A", "移动互联网应用开发技术");
        assertHighlighted(R.id.widgetWideLeftRows, wide, 0);
        assertHighlighted(R.id.widgetWideRightRows, wide, 0);

        renderAndCapture("widget-wide-4x3-dark", true,
                TimetableWidgetWidePlan.maxRows(190), 330, 190, 14 * 60);
        renderAndCapture("widget-wide-4x2-light", false,
                TimetableWidgetWidePlan.maxRows(150), 330, 150, 14 * 60);
        renderAndCapture("widget-wide-4x2-dark", true,
                TimetableWidgetWidePlan.maxRows(150), 330, 150, 14 * 60);
        renderAndCapture("widget-wide-one-row-light", false,
                TimetableWidgetWidePlan.maxRows(110), 330, 110, 14 * 60);
    }

    @Test
    public void rendersFinishedTodayShowsNextDayFullWidth() throws Exception {
        seedTodayAndNext();
        View view = renderRightOnlyAndCapture("widget-wide-today-finished-light", false,
                TimetableWidgetWidePlan.maxRows(150), 330, 150, TODAY, 20 * 60,
                R.string.widget_timetable_today_done);
        assertRowNames(R.id.widgetWideRightRows, view,
                "操作系统A", "移动互联网应用开发技术");
        assertHighlighted(R.id.widgetWideRightRows, view, 0);
    }

    @Test
    public void rendersLeftColumnFullWidthWhenNextEmpty() throws Exception {
        seedTodayOnly();
        View view = renderLeftOnlyAndCapture("widget-wide-today-only-light", false,
                TimetableWidgetWidePlan.maxRows(150), 330, 150, 10 * 60,
                R.string.widget_timetable_in_class);
        assertRowNames(R.id.widgetWideLeftRows, view, "大学英语");
        assertHighlighted(R.id.widgetWideLeftRows, view, 0);
    }

    @Test
    public void rendersOverflowAfterOnly() throws Exception {
        seedManyToday();
        View view = renderLeftOnlyAndCapture("widget-wide-overflow-light", false,
                TimetableWidgetWidePlan.maxRows(150), 330, 150, 7 * 60,
                R.string.widget_timetable_next_at, "08:00");
        assertRowNames(R.id.widgetWideLeftRows, view, "高等数学", "大学英语");
        TextView note = view.findViewById(R.id.widgetWideLeftNote);
        assertNotNull(note);
        assertEquals(context.getString(R.string.widget_timetable_more_after, 2),
                note.getText().toString());
    }

    @Test
    public void rendersRightColumnFullWidthWhenTodayEmpty() throws Exception {
        seedTomorrowOnly(TODAY);
        View view = renderRightOnlyAndCapture("widget-wide-no-today-light", false,
                TimetableWidgetWidePlan.maxRows(150), 330, 150, TODAY, 12 * 60,
                R.string.widget_timetable_today_none);
        assertRowNames(R.id.widgetWideRightRows, view, "计算机组成原理C");
        assertHighlighted(R.id.widgetWideRightRows, view, 0);
    }

    @Test
    public void rendersHolidayStatusWhenTodayClosed() throws Exception {
        // 节假日存储会丢掉过去的日期，这里用真实今天，避免固定日期被过滤。
        LocalDate today = LocalDate.now();
        seedTomorrowOnly(today);
        StudyTimetableStore.saveAdjustments(context,
                Collections.singletonList(DayAdjustment.holiday(today)));
        View view = renderRightOnlyAndCapture("widget-wide-holiday-light", false,
                TimetableWidgetWidePlan.maxRows(150), 330, 150, today, 12 * 60,
                R.string.widget_timetable_holiday);
        assertRowNames(R.id.widgetWideRightRows, view, "计算机组成原理C");
        assertHighlighted(R.id.widgetWideRightRows, view, 0);
    }

    @Test
    public void rendersTodayDoneWithoutNextState() throws Exception {
        seedTodayOnly();
        Context renderContext = lightContext(context);
        View view = inflate(context, renderContext, TimetableWidgetWidePlan.maxRows(150),
                330, 150, TODAY, 20 * 60);
        View columns = view.findViewById(R.id.widgetWideColumns);
        View empty = view.findViewById(R.id.widgetWideEmpty);
        TextView status = view.findViewById(R.id.widgetWideStatus);
        assertNotNull(columns);
        assertNotNull(empty);
        assertNotNull(status);
        assertEquals(View.GONE, columns.getVisibility());
        assertEquals(View.VISIBLE, empty.getVisibility());
        assertEquals(renderContext.getString(R.string.widget_timetable_today_done),
                status.getText().toString());
        assertEquals(renderContext.getString(R.string.widget_timetable_next_none,
                TimetableWidgetWidePlan.HORIZON_DAYS), ((TextView) empty).getText().toString());
        capture(view, "widget-wide-today-done-no-next-light", false, 330, 150);
    }

    @Test
    public void rendersEmptyState() throws Exception {
        renderStateAndCapture("widget-wide-empty-light", false,
                R.string.widget_timetable_not_imported, false);
    }

    @Test
    public void rendersSemesterDoneState() throws Exception {
        seedSemesterDone();
        renderStateAndCapture("widget-wide-semester-done-light", false,
                R.string.widget_timetable_semester_done, true);
        renderStateAndCapture("widget-wide-semester-done-dark", true,
                R.string.widget_timetable_semester_done, true);
    }

    private View renderAndCapture(String name, boolean dark, int maxRows,
                                  int widthDp, int heightDp, int nowMinutes) throws Exception {
        Context renderContext = dark ? darkContext(context) : lightContext(context);
        View view = inflate(context, renderContext, maxRows, widthDp, heightDp, nowMinutes);
        View columns = view.findViewById(R.id.widgetWideColumns);
        View leftColumn = view.findViewById(R.id.widgetWideLeftColumn);
        View rightColumn = view.findViewById(R.id.widgetWideRightColumn);
        View empty = view.findViewById(R.id.widgetWideEmpty);
        ViewGroup left = view.findViewById(R.id.widgetWideLeftRows);
        ViewGroup right = view.findViewById(R.id.widgetWideRightRows);
        assertNotNull(columns);
        assertNotNull(leftColumn);
        assertNotNull(rightColumn);
        assertNotNull(empty);
        assertNotNull(left);
        assertNotNull(right);
        assertEquals(View.VISIBLE, columns.getVisibility());
        assertEquals(View.VISIBLE, leftColumn.getVisibility());
        assertEquals(View.VISIBLE, rightColumn.getVisibility());
        assertEquals(View.GONE, empty.getVisibility());
        assertTrue("左栏行数超过尺寸上限", left.getChildCount() <= maxRows);
        assertTrue("右栏行数超过尺寸上限", right.getChildCount() <= maxRows);
        capture(view, name, dark, widthDp, heightDp);
        return view;
    }

    private View renderLeftOnlyAndCapture(String name, boolean dark, int maxRows,
                                          int widthDp, int heightDp, int nowMinutes,
                                          int statusRes, Object... statusArgs)
            throws Exception {
        Context renderContext = dark ? darkContext(context) : lightContext(context);
        View view = inflate(context, renderContext, maxRows, widthDp, heightDp, nowMinutes);
        View columns = view.findViewById(R.id.widgetWideColumns);
        View leftColumn = view.findViewById(R.id.widgetWideLeftColumn);
        View rightColumn = view.findViewById(R.id.widgetWideRightColumn);
        View empty = view.findViewById(R.id.widgetWideEmpty);
        View status = view.findViewById(R.id.widgetWideStatus);
        ViewGroup left = view.findViewById(R.id.widgetWideLeftRows);
        assertNotNull(columns);
        assertNotNull(leftColumn);
        assertNotNull(rightColumn);
        assertNotNull(empty);
        assertNotNull(status);
        assertNotNull(left);
        assertEquals(View.VISIBLE, columns.getVisibility());
        assertEquals(View.VISIBLE, leftColumn.getVisibility());
        assertEquals(View.GONE, rightColumn.getVisibility());
        assertEquals(View.GONE, empty.getVisibility());
        assertEquals(View.VISIBLE, status.getVisibility());
        assertEquals(renderContext.getString(statusRes, statusArgs),
                ((TextView) status).getText().toString());
        assertTrue(left.getChildCount() <= maxRows);
        capture(view, name, dark, widthDp, heightDp);
        return view;
    }

    private View renderRightOnlyAndCapture(String name, boolean dark, int maxRows,
                                           int widthDp, int heightDp, LocalDate today,
                                           int nowMinutes, int expectedStatusRes)
            throws Exception {
        Context renderContext = dark ? darkContext(context) : lightContext(context);
        View view = inflate(context, renderContext, maxRows, widthDp, heightDp, today,
                nowMinutes);
        View columns = view.findViewById(R.id.widgetWideColumns);
        View leftColumn = view.findViewById(R.id.widgetWideLeftColumn);
        View rightColumn = view.findViewById(R.id.widgetWideRightColumn);
        View empty = view.findViewById(R.id.widgetWideEmpty);
        View status = view.findViewById(R.id.widgetWideStatus);
        ViewGroup right = view.findViewById(R.id.widgetWideRightRows);
        assertNotNull(columns);
        assertNotNull(leftColumn);
        assertNotNull(rightColumn);
        assertNotNull(empty);
        assertNotNull(status);
        assertNotNull(right);
        assertEquals(View.VISIBLE, columns.getVisibility());
        assertEquals(View.GONE, leftColumn.getVisibility());
        assertEquals(View.VISIBLE, rightColumn.getVisibility());
        assertEquals(View.GONE, empty.getVisibility());
        assertEquals(View.VISIBLE, status.getVisibility());
        assertEquals(renderContext.getString(expectedStatusRes),
                ((TextView) status).getText().toString());
        assertTrue(right.getChildCount() <= maxRows);
        capture(view, name, dark, widthDp, heightDp);
        return view;
    }

    private void renderStateAndCapture(String name, boolean dark, int expectedTextRes,
                                       boolean headerVisible) throws Exception {
        Context renderContext = dark ? darkContext(context) : lightContext(context);
        View view = inflate(context, renderContext, 2, 330, 150, 12 * 60);
        View header = view.findViewById(R.id.widgetWideHeader);
        View columns = view.findViewById(R.id.widgetWideColumns);
        View empty = view.findViewById(R.id.widgetWideEmpty);
        assertNotNull(header);
        assertNotNull(columns);
        assertNotNull(empty);
        assertEquals(headerVisible ? View.VISIBLE : View.GONE, header.getVisibility());
        assertEquals(View.GONE, columns.getVisibility());
        assertEquals(View.VISIBLE, empty.getVisibility());
        assertEquals(renderContext.getString(expectedTextRes),
                ((TextView) empty).getText().toString());
        capture(view, name, dark, 330, 150);
    }

    private static void assertStatus(View view, String expected) {
        TextView status = view.findViewById(R.id.widgetWideStatus);
        assertNotNull(status);
        assertEquals(View.VISIBLE, status.getVisibility());
        assertEquals(expected, status.getText().toString());
    }

    private static void assertRowNames(int rowsId, View view, String... expected) {
        ViewGroup rows = view.findViewById(rowsId);
        assertNotNull(rows);
        assertEquals(expected.length, rows.getChildCount());
        for (int i = 0; i < expected.length; i++) {
            TextView name = rows.getChildAt(i).findViewById(R.id.widgetWideRowName);
            assertNotNull(name);
            assertEquals(expected[i], name.getText().toString());
        }
    }

    private static void assertHighlighted(int rowsId, View view, int index) {
        TextView name = rowName(rowsId, view, index);
        assertEquals(ContextCompat.getColor(view.getContext(), R.color.campus_mint_dark),
                name.getCurrentTextColor());
    }

    private static TextView rowName(int rowsId, View view, int index) {
        ViewGroup rows = view.findViewById(rowsId);
        assertNotNull(rows);
        TextView name = rows.getChildAt(index).findViewById(R.id.widgetWideRowName);
        assertNotNull(name);
        return name;
    }

    private View inflate(Context base, Context renderContext, int maxRows, int widthDp,
                         int heightDp, int nowMinutes) {
        return inflate(base, renderContext, maxRows, widthDp, heightDp, TODAY, nowMinutes);
    }

    private View inflate(Context base, Context renderContext, int maxRows, int widthDp,
                         int heightDp, LocalDate today, int nowMinutes) {
        RemoteViews views = TimetableWidgetWideProvider.buildViews(
                renderContext, maxRows, 1, today, nowMinutes);
        assertNotNull(views);
        FrameLayout parent = new FrameLayout(renderContext);
        View view = views.apply(renderContext, parent);
        assertNotNull(view);
        int width = Math.round(widthDp * renderContext.getResources().getDisplayMetrics().density);
        int height = Math.round(heightDp * renderContext.getResources().getDisplayMetrics().density);
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, width, height);
        return view;
    }

    private void capture(View view, String name, boolean dark, int widthDp, int heightDp)
            throws Exception {
        Context captureContext = view.getContext();
        int width = Math.round(widthDp * captureContext.getResources().getDisplayMetrics().density);
        int height = Math.round(heightDp * captureContext.getResources().getDisplayMetrics().density);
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
    }

    private void seedTodayAndNext() {
        StudyTimetableStore.saveSemesterStart(context, monday(TODAY));
        StudyTimetableStore.saveTotalWeeks(context, 20);
        int todayWeekday = TODAY.getDayOfWeek().getValue();
        int nextWeekday = TODAY.plusDays(2).getDayOfWeek().getValue();
        List<TimetableCourse> courses = new ArrayList<>();
        add(courses, "高等数学", "A101", todayWeekday, 1, 2);
        add(courses, "大学英语", "B202", todayWeekday, 3, 4);
        add(courses, "数据结构", "C303", todayWeekday, 5, 6);
        add(courses, "体育", "操场", todayWeekday, 7, 8);
        add(courses, "操作系统A", "教3楼302", nextWeekday, 3, 4);
        add(courses, "移动互联网应用开发技术", "学10楼309", nextWeekday, 5, 6);
        StudyTimetableStore.saveCourses(context, courses);
        StudyTimetableStore.saveAdjustments(context, Collections.emptyList());
    }

    private void seedTodayOnly() {
        StudyTimetableStore.saveSemesterStart(context, monday(TODAY));
        StudyTimetableStore.saveTotalWeeks(context, 20);
        int todayWeekday = TODAY.getDayOfWeek().getValue();
        List<TimetableCourse> courses = new ArrayList<>();
        // 只排第 1 周，确保未来 7 天没有同星期几的课，右栏应隐藏。
        courses.add(TimetableCourse.create("高等数学", "", "A101", todayWeekday, 1, 2, "1"));
        courses.add(TimetableCourse.create("大学英语", "", "B202", todayWeekday, 3, 4, "1"));
        StudyTimetableStore.saveCourses(context, courses);
        StudyTimetableStore.saveAdjustments(context, Collections.emptyList());
    }

    private void seedManyToday() {
        StudyTimetableStore.saveSemesterStart(context, monday(TODAY));
        StudyTimetableStore.saveTotalWeeks(context, 20);
        int todayWeekday = TODAY.getDayOfWeek().getValue();
        List<TimetableCourse> courses = new ArrayList<>();
        courses.add(TimetableCourse.create("高等数学", "", "A101", todayWeekday, 1, 2, "1"));
        courses.add(TimetableCourse.create("大学英语", "", "B202", todayWeekday, 3, 4, "1"));
        courses.add(TimetableCourse.create("数据结构", "", "C303", todayWeekday, 5, 6, "1"));
        courses.add(TimetableCourse.create("体育", "", "操场", todayWeekday, 7, 8, "1"));
        StudyTimetableStore.saveCourses(context, courses);
        StudyTimetableStore.saveAdjustments(context, Collections.emptyList());
    }

    private void seedTomorrowOnly(LocalDate today) {
        StudyTimetableStore.saveSemesterStart(context, monday(today));
        StudyTimetableStore.saveTotalWeeks(context, 20);
        int tomorrowWeekday = today.plusDays(1).getDayOfWeek().getValue();
        List<TimetableCourse> courses = new ArrayList<>();
        add(courses, "计算机组成原理C", "学10楼211", tomorrowWeekday, 3, 4);
        StudyTimetableStore.saveCourses(context, courses);
        StudyTimetableStore.saveAdjustments(context, Collections.emptyList());
    }

    private void seedSemesterDone() {
        StudyTimetableStore.saveSemesterStart(context,
                SemesterCalendar.mondayOf(TODAY).minusWeeks(21));
        StudyTimetableStore.saveTotalWeeks(context, 20);
        List<TimetableCourse> courses = new ArrayList<>();
        add(courses, "操作系统A", "A101", TODAY.getDayOfWeek().getValue(), 1, 2);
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
