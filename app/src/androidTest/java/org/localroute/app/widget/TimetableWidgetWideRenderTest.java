package org.localroute.app.widget;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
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
import java.io.FileOutputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** 使用真正的 RemoteViews 检查课程状态、摘要条、主题与文字边界，并导出预览。 */
@RunWith(AndroidJUnit4.class)
public class TimetableWidgetWideRenderTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);
    private static final String LONG_NAME = "移动互联网应用开发技术与计算机系统综合实践课程设计";
    private static final String LONG_PLACE = "实验教学中心计算机综合实验室学10楼211";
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
        SharedPreferences.Editor editor = context.getSharedPreferences(
                StudyTimetableStore.PREFS, 0).edit().clear();
        for (Map.Entry<String, ?> entry : saved.entrySet()) {
            Object value = entry.getValue();
            if (value instanceof String) editor.putString(entry.getKey(), (String) value);
            else if (value instanceof Integer) editor.putInt(entry.getKey(), (Integer) value);
            else if (value instanceof Long) editor.putLong(entry.getKey(), (Long) value);
            else if (value instanceof Float) editor.putFloat(entry.getKey(), (Float) value);
            else if (value instanceof Boolean) editor.putBoolean(entry.getKey(), (Boolean) value);
            else if (value instanceof Set) throw new AssertionError("unexpected preference type");
        }
        editor.commit();
    }

    @Test
    public void rendersReferenceDesignsAt360Width() throws Exception {
        seedTodayAndTomorrow();
        View today = render("reference-today", false, 360, 174, 9 * 60, 1f);
        assertEquals(2, rows(group(today, 0)).getChildCount());
        float density = today.getResources().getDisplayMetrics().density;
        assertEquals(Math.round(16 * density), today.getPaddingLeft());
        assertEquals(Math.round(56 * density), rows(group(today, 0)).getChildAt(0)
                .findViewById(R.id.widgetWideRowCard).getHeight());
        assertTrue(((TextView) today.findViewById(R.id.widgetWideDate))
                .getTypeface().getWeight() >= 700);
        // 中午：今日还剩 1 节，明日只以摘要条补充，第 1 节不画整行。
        View cross = render("reference-cross", false, 360, 174, 12 * 60, 1f);
        assertEquals(2, groups(cross).getChildCount());
        assertRow(group(cross, 0), 0, "微机系统与接口技术 A", true, "下一节");
        assertText(group(cross, 1), R.id.widgetWideGroupTitle, "明日课程 · 共 2 节");
        assertEquals(View.VISIBLE,
                group(cross, 1).findViewById(R.id.widgetWideGroupHeader).getVisibility());
        assertSlim(group(cross, 1), 0, "操作系统 A", "09:50", "教3楼302");
        assertEquals(1, rows(group(cross, 1)).getChildCount());
        assertNull(rows(group(cross, 1)).getChildAt(0).findViewById(R.id.widgetWideRowCard));
    }

    @Test
    public void todayPreviewUsesHorizontalCardsAtBothSizesAndThemes() throws Exception {
        seedTodayAndTomorrow();
        for (boolean dark : new boolean[] {false, true}) {
            for (int height : new int[] {150, 190}) {
                View view = render("today-" + height, dark, 330, height, 9 * 60, 1f);
                assertText(view, R.id.widgetWideStatus, "剩余 2 节");
                ViewGroup today = group(view, 0);
                assertEquals(View.GONE,
                        today.findViewById(R.id.widgetWideGroupHeader).getVisibility());
                assertEquals(2, rows(today).getChildCount());
                assertRow(today, 0, "计算机组成原理 C", true, "下一节");
                assertRow(today, 1, "微机系统与接口技术 A", false, null);
                assertText(rows(today).getChildAt(0), R.id.widgetWideRowTime, "09:50");
                assertText(rows(today).getChildAt(0), R.id.widgetWideRowEnd, "11:25");
                assertEquals(1, groups(view).getChildCount());
            }
        }
    }

    @Test
    public void nextDayUsesFullRowThenSlimRowsWhenTodayFinished() throws Exception {
        seedTodayAndTomorrow();
        for (boolean dark : new boolean[] {false, true}) {
            for (int[] size : new int[][] {{330, 150}, {360, 174}}) {
                View view = render("finished-" + size[1], dark, size[0], size[1], 20 * 60, 1f);
                assertText(view, R.id.widgetWideStatus, "今日已结束");
                assertEquals(1, groups(view).getChildCount());
                ViewGroup group = group(view, 0);
                assertText(group, R.id.widgetWideGroupTitle, "明日课程");
                assertText(group, R.id.widgetWideGroupDate, "12月11日 · 周五");
                assertEquals(2, rows(group).getChildCount());
                assertRow(group, 0, "操作系统 A", false, null);
                assertNotNull(rows(group).getChildAt(0).findViewById(R.id.widgetWideRowCard));
                assertSlim(group, 1, "移动互联网应用开发技术", "15:20", "学10楼309");
            }
        }
    }

    @Test
    public void todayUnfinishedShowsTomorrowOnlyAsSlimRows() throws Exception {
        seedTodayAndTomorrow();
        // 360×174：今日 1 行 + 明日 1 条摘要（放不下的那节只体现在「共 N 节」里）。
        View normal = render("cross-slim", false, 360, 174, 12 * 60, 1f);
        assertEquals(2, groups(normal).getChildCount());
        assertText(normal, R.id.widgetWideStatus, "剩余 1 节");
        assertRow(group(normal, 0), 0, "微机系统与接口技术 A", true, "下一节");
        assertText(group(normal, 1), R.id.widgetWideGroupTitle, "明日课程 · 共 2 节");
        assertSlim(group(normal, 1), 0, "操作系统 A", "09:50", "教3楼302");
        assertEquals(1, rows(group(normal, 1)).getChildCount());
        assertNull(rows(group(normal, 1)).getChildAt(0).findViewById(R.id.widgetWideRowCard));
        // 360×220：空间够两条摘要条，全部显示、标题不加后缀；今日未结束仍不出现整行。
        View roomy = render("cross-roomy", false, 360, 220, 12 * 60, 1f);
        assertEquals(2, groups(roomy).getChildCount());
        assertText(group(roomy, 1), R.id.widgetWideGroupTitle, "明日课程");
        assertEquals(2, rows(group(roomy, 1)).getChildCount());
        assertSlim(group(roomy, 1), 0, "操作系统 A", "09:50", "教3楼302");
        assertSlim(group(roomy, 1), 1, "移动互联网应用开发技术", "15:20", "学10楼309");
        assertNull(rows(group(roomy, 1)).getChildAt(0).findViewById(R.id.widgetWideRowCard));
        // 极小尺寸：摘要条也放不下 → 明日整组隐藏，只留今日。
        View tight = render("cross-tight", false, 330, 140, 12 * 60, 1f);
        assertEquals(1, groups(tight).getChildCount());
        assertText(tight, R.id.widgetWideStatus, "剩余 1 节");
    }

    @Test
    public void finishedTodayFallsBackToSlimRowsWhenFullRowDoesNotFit() throws Exception {
        seedTodayAndTomorrow();
        // 330×100：整行放不下（19+48>56），但一条摘要条放得下（19+6+26<=56）→ 第 1 节起降级为摘要条。
        View view = render("finished-slim-fallback", false, 330, 100, 20 * 60, 1f);
        assertText(view, R.id.widgetWideStatus, "今日已结束");
        assertEquals(1, groups(view).getChildCount());
        ViewGroup group = group(view, 0);
        assertText(group, R.id.widgetWideGroupTitle, "明日课程 · 共 2 节");
        assertEquals(1, rows(group).getChildCount());
        assertNull(rows(group).getChildAt(0).findViewById(R.id.widgetWideRowCard));
        assertSlim(group, 0, "操作系统 A", "09:50", "教3楼302");
    }

    @Test
    public void ongoingCourseIsHighlightedAndNextTodayIsNeutral() throws Exception {
        seedTodayAndTomorrow();
        for (boolean dark : new boolean[] {false, true}) {
            View view = render("ongoing", dark, 330, 190, 10 * 60, 1f);
            assertText(view, R.id.widgetWideStatus, "剩余 2 节");
            // 正在上的课绿底高亮 + 「正在上课」徽标；下一节回到中性卡片、不带徽标。
            assertRow(group(view, 0), 0, "计算机组成原理 C", true, "正在上课");
            assertRow(group(view, 0), 1, "微机系统与接口技术 A", false, null);
            // 最后一节正在上：同样高亮正在上的那节，明日摘要条不变。
            view = render("last-ongoing", dark, 330, 190, 14 * 60, 1f);
            assertText(view, R.id.widgetWideStatus, "剩余 1 节");
            assertRow(group(view, 0), 0, "微机系统与接口技术 A", true, "正在上课");
            assertText(group(view, 1), R.id.widgetWideGroupTitle, "明日课程 · 共 2 节");
            assertSlim(group(view, 1), 0, "操作系统 A", "09:50", "教3楼302");
            assertNull(rows(group(view, 1)).getChildAt(0).findViewById(R.id.widgetWideRowCard));
        }
    }

    @Test
    public void tomorrowAndLaterCoursesKeepTodayHeaderAndNeutralCards() throws Exception {
        for (int offset : new int[] {1, 4}) {
            seed(Collections.singletonList(course("计算机组成原理 C", "教5楼301",
                    TODAY.plusDays(offset), 3, 4)));
            for (boolean dark : new boolean[] {false, true}) {
                View view = render(offset == 1 ? "tomorrow" : "future-monday",
                        dark, 330, 150, 9 * 60, 1f);
                assertText(view, R.id.widgetWideStatus, "今日无课");
                assertText(group(view, 0), R.id.widgetWideGroupTitle,
                        offset == 1 ? "明日课程" : "周一课程");
                assertText(group(view, 0), R.id.widgetWideGroupDate,
                        offset == 1 ? "12月11日 · 周五" : "12月14日 · 周一");
                assertRow(group(view, 0), 0, "计算机组成原理 C", false, null);
            }
        }
    }

    @Test
    public void overflowShowsTotalBesideGroupTitle() throws Exception {
        List<TimetableCourse> courses = new ArrayList<>();
        courses.add(course("计算机组成原理 C", "教5楼301", TODAY, 3, 4));
        String[] names = {"算法设计", "操作系统 A", "计算机网络", "移动互联网应用开发技术", "大学英语"};
        int[][] spans = {{1, 2}, {3, 4}, {5, 6}, {8, 9}, {10, 11}};
        String[] places = {"教1楼101", "教3楼302", "学10楼311", "学10楼309", "教5楼201"};
        for (int i = 0; i < names.length; i++) {
            courses.add(course(names[i], places[i], TODAY.plusDays(1),
                    spans[i][0], spans[i][1]));
        }
        seed(courses);
        View compact = render("overflow-150", false, 330, 150, 20 * 60, 1f);
        assertText(compact, R.id.widgetWideStatus, "今日已结束");
        assertText(group(compact, 0), R.id.widgetWideGroupTitle, "明日课程 · 共 5 节");
        assertEquals("明日课程，后面还有 3 节",
                group(compact, 0).findViewById(R.id.widgetWideGroupTitle).getContentDescription());
        assertEquals(2, rows(group(compact, 0)).getChildCount());
        assertRow(group(compact, 0), 0, "算法设计", false, null);
        assertSlim(group(compact, 0), 1, "操作系统 A", "09:50", "教3楼302");
        View taller = render("overflow-230", false, 360, 230, 20 * 60, 1f);
        assertText(group(taller, 0), R.id.widgetWideGroupTitle, "明日课程 · 共 5 节");
        assertEquals(4, rows(group(taller, 0)).getChildCount());
        assertSlim(group(taller, 0), 1, "操作系统 A", "09:50", "教3楼302");
        assertSlim(group(taller, 0), 2, "计算机网络", "11:30", "学10楼311");
        assertSlim(group(taller, 0), 3, "移动互联网应用开发技术", "15:20", "学10楼309");
    }

    @Test
    public void noFutureCoursesAndSemesterEndKeepDateAndEmptyTitle() throws Exception {
        List<TimetableCourse> courses = Collections.singletonList(TimetableCourse.create(
                "单周课程", "", "A101", TODAY.getDayOfWeek().getValue(), 1, 2, "14"));
        seed(courses);
        for (boolean dark : new boolean[] {false, true}) {
            View view = render("finished-no-future", dark, 330, 150, 20 * 60, 1f);
            assertText(view, R.id.widgetWideStatus, "今日已结束");
            assertEmpty(view, context.getString(R.string.widget_timetable_next_none, 7));
        }
        seed(Collections.singletonList(TimetableCourse.create(
                "远期课程", "", "A101", TODAY.getDayOfWeek().getValue(), 1, 2, "20")));
        for (boolean dark : new boolean[] {false, true}) {
            View view = render("no-courses", dark, 330, 150, 9 * 60, 1f);
            assertText(view, R.id.widgetWideStatus, "今日无课");
            assertEmpty(view, context.getString(R.string.widget_timetable_next_none, 7));
            render("no-courses-compact", dark, 250, 140, 9 * 60, 1.3f);
        }
        StudyTimetableStore.saveSemesterStart(context,
                SemesterCalendar.mondayOf(TODAY).minusWeeks(21));
        for (boolean dark : new boolean[] {false, true}) {
            View view = render("semester-ended", dark, 330, 150, 9 * 60, 1f);
            assertEmpty(view, context.getString(R.string.widget_timetable_semester_done));
        }
    }

    @Test
    public void notImportedKeepsHeaderAndImportInteraction() throws Exception {
        for (boolean dark : new boolean[] {false, true}) {
            View view = render("not-imported", dark, 330, 150, 9 * 60, 1f);
            assertText(view, R.id.widgetWideStatus, "尚未导入");
            assertEmpty(view, context.getString(R.string.widget_timetable_wide_import_help));
            assertTrue(view.hasOnClickListeners());
            render("not-imported-compact", dark, 250, 140, 9 * 60, 1.3f);
        }
    }

    @Test
    public void longNamesNarrowGridAndLargeFontsStayWithinBounds() throws Exception {
        List<TimetableCourse> courses = new ArrayList<>();
        courses.add(course(LONG_NAME, LONG_PLACE, TODAY, 3, 4));
        courses.add(course("微机系统与接口技术 A", "", TODAY, 6, 7));
        courses.add(course(LONG_NAME, LONG_PLACE, TODAY.plusDays(1), 3, 4));
        seed(courses);
        for (boolean dark : new boolean[] {false, true}) {
            render("long-narrow", dark, 250, 140, 9 * 60, 1f);
            render("long-narrow-large-font", dark, 250, 140, 9 * 60, 1.3f);
            render("long-narrow-tall", dark, 250, 180, 9 * 60, 1.3f);
            render("long-large-font", dark, 330, 150, 9 * 60, 1.3f);
            View view = render("long-roomy", dark, 420, 270, 9 * 60, 1.3f);
            assertEquals(2, groups(view).getChildCount());
            assertText(rows(group(view, 0)).getChildAt(0), R.id.widgetWideRowName, LONG_NAME);
            assertText(rows(group(view, 1)).getChildAt(0), R.id.widgetWideSlimName, LONG_NAME);
        }
    }

    @Test
    public void headerDoesNotMoveAcrossCourseStatesAndOverflowIsCounted() throws Exception {
        seedTodayAndTomorrow();
        View today = render("stable-header-today", false, 330, 150, 9 * 60, 1f);
        View finished = render("stable-header-finished", false, 330, 150, 20 * 60, 1f);
        for (int id : new int[] {R.id.widgetWideHeader, R.id.widgetWideDate,
                R.id.widgetWideWeek, R.id.widgetWideStatus}) {
            assertEquals(bounds(today, today.findViewById(id)),
                    bounds(finished, finished.findViewById(id)));
        }
        List<TimetableCourse> courses = new ArrayList<>();
        for (int period : new int[] {1, 3, 6, 8}) {
            courses.add(course("课程 " + period, "A101", TODAY, period, period + 1));
        }
        seed(courses);
        View view = render("overflow", false, 330, 150, 7 * 60, 1f);
        assertText(view, R.id.widgetWideStatus, "剩余 4 节");
        assertEquals(2, rows(group(view, 0)).getChildCount());
        assertText(group(view, 0), R.id.widgetWideGroupMore, "+2 节");
    }

    private View render(String name, boolean dark, int widthDp, int heightDp,
                        int nowMinutes, float fontScale) throws Exception {
        Configuration config = new Configuration(context.getResources().getConfiguration());
        config.uiMode = (config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                | (dark ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
        config.fontScale = fontScale;
        Context renderContext = context.createConfigurationContext(config);
        RemoteViews remote = TimetableWidgetWideProvider.buildViews(
                renderContext, widthDp, heightDp, 1, TODAY, nowMinutes);
        View view = remote.apply(renderContext, new FrameLayout(renderContext));
        float density = renderContext.getResources().getDisplayMetrics().density;
        int width = Math.round(widthDp * density);
        int height = Math.round(heightDp * density);
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, width, height);
        assertText(view, R.id.widgetWideDate, "12月10日");
        capture(view, name + (dark ? "-dark" : "-light"), dark);
        assertFits(view, view);
        return view;
    }

    private static void assertFits(View root, View view) {
        if (view.getVisibility() != View.VISIBLE) return;
        Rect rect = bounds(root, view);
        assertTrue("view overflows widget: " + view.getId() + " " + rect,
                rect.left >= 0 && rect.top >= 0
                        && rect.right <= root.getWidth() && rect.bottom <= root.getHeight());
        if (view.getId() == R.id.widgetWideRowCard) {
            assertTrue("card consumes bottom inset",
                    rect.bottom <= root.getHeight() - root.getPaddingBottom());
        }
        if (view instanceof TextView) {
            TextView text = (TextView) view;
            if (text.length() > 0) {
                assertNotNull(text.getLayout());
                assertTrue("text clipped vertically: " + text.getText()
                                + " layout=" + text.getLayout().getHeight()
                                + " view=" + text.getHeight(),
                        text.getLayout().getHeight() <= text.getHeight()
                                - text.getPaddingTop() - text.getPaddingBottom());
                if (text.getId() != R.id.widgetWideRowName
                        && text.getId() != R.id.widgetWideRowPlace
                        && text.getId() != R.id.widgetWideSlimName
                        && text.getId() != R.id.widgetWideSlimPlace) {
                    for (int line = 0; line < text.getLineCount(); line++) {
                        assertEquals("text truncated: " + text.getText(), 0,
                                text.getLayout().getEllipsisCount(line));
                        assertTrue("text clipped horizontally: " + text.getText(),
                                text.getLayout().getLineWidth(line)
                                        <= text.getWidth() - text.getPaddingLeft()
                                        - text.getPaddingRight() + 1);
                    }
                }
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) assertFits(root, group.getChildAt(i));
        }
    }

    private static Rect bounds(View root, View child) {
        Rect rect = new Rect(0, 0, child.getWidth(), child.getHeight());
        if (root != child) ((ViewGroup) root).offsetDescendantRectToMyCoords(child, rect);
        return rect;
    }

    private static ViewGroup groups(View view) {
        return view.findViewById(R.id.widgetWideGroups);
    }

    private static ViewGroup group(View view, int index) {
        return (ViewGroup) groups(view).getChildAt(index);
    }

    private static ViewGroup rows(View group) {
        return group.findViewById(R.id.widgetWideGroupRows);
    }

    private static void assertText(View view, int id, String expected) {
        TextView text = view.findViewById(id);
        assertNotNull(text);
        assertEquals(expected, text.getText().toString());
    }

    private static void assertRow(View group, int index, String name,
                                  boolean highlight, String badge) {
        View row = rows(group).getChildAt(index);
        assertText(row, R.id.widgetWideRowName, name);
        TextView title = row.findViewById(R.id.widgetWideRowName);
        assertEquals(ContextCompat.getColor(row.getContext(),
                        highlight ? R.color.widget_wide_on_highlight : R.color.widget_wide_text),
                title.getCurrentTextColor());
        TextView badgeView = row.findViewById(R.id.widgetWideRowBadge);
        assertEquals(badge == null ? View.GONE : View.VISIBLE, badgeView.getVisibility());
        if (badge != null) assertEquals(badge, badgeView.getText().toString());
        Rect titleRect = bounds(row, title);
        Rect timeRect = bounds(row, row.findViewById(R.id.widgetWideRowTime));
        assertTrue(timeRect.right < titleRect.left);
        TextView place = row.findViewById(R.id.widgetWideRowPlace);
        if (badge != null) assertTrue(bounds(row, place).right <= bounds(row, badgeView).left);
    }

    private static void assertSlim(View group, int index, String name, String start, String place) {
        View frame = rows(group).getChildAt(index);
        View inner = frame.findViewById(R.id.widgetWideSlim);
        assertNotNull(inner);
        assertTrue("slim row shorter than 26dp",
                inner.getHeight() >= Math.round(26
                        * inner.getResources().getDisplayMetrics().density));
        assertText(frame, R.id.widgetWideSlimStart, start);
        assertText(frame, R.id.widgetWideSlimName, name);
        assertText(frame, R.id.widgetWideSlimPlace, place);
    }

    private static void assertEmpty(View view, String text) {
        assertEquals(View.GONE, groups(view).getVisibility());
        assertEquals(View.VISIBLE, view.findViewById(R.id.widgetWideEmpty).getVisibility());
        assertText(view, R.id.widgetWideEmptyTitle,
                text.equals(view.getContext().getString(R.string.widget_timetable_wide_import_help))
                        ? "还没有课表" : "暂无课程");
        assertText(view, R.id.widgetWideEmptyText, text);
    }

    private void capture(View view, String name, boolean dark) throws Exception {
        Bitmap bitmap = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(dark ? Color.rgb(13, 20, 17) : Color.rgb(245, 246, 250));
        view.draw(canvas);
        File directory = context.getExternalFilesDir("widget-preview");
        assertNotNull(directory);
        try (FileOutputStream out = new FileOutputStream(new File(directory, name + ".png"))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        bitmap.recycle();
        if ("reference-today-light".equals(name)) {
            Bitmap transparent = Bitmap.createBitmap(view.getWidth(), view.getHeight(),
                    Bitmap.Config.ARGB_8888);
            view.draw(new Canvas(transparent));
            Bitmap picker = Bitmap.createScaledBitmap(transparent, 640, 320, true);
            try (FileOutputStream out = new FileOutputStream(
                    new File(directory, "widget-picker-wide.png"))) {
                picker.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            picker.recycle();
            transparent.recycle();
        }
    }

    private void seedTodayAndTomorrow() {
        List<TimetableCourse> courses = new ArrayList<>();
        courses.add(course("计算机组成原理 C", "教5楼301", TODAY, 3, 4));
        courses.add(course("微机系统与接口技术 A", "学10楼211", TODAY, 6, 7));
        courses.add(course("操作系统 A", "教3楼302", TODAY.plusDays(1), 3, 4));
        courses.add(course("移动互联网应用开发技术", "学10楼309", TODAY.plusDays(1), 8, 9));
        seed(courses);
    }

    private void seed(List<TimetableCourse> courses) {
        StudyTimetableStore.saveSemesterStart(context,
                SemesterCalendar.mondayOf(TODAY).minusWeeks(13));
        StudyTimetableStore.saveTotalWeeks(context, 20);
        StudyTimetableStore.saveCourses(context, courses);
        StudyTimetableStore.saveAdjustments(context, Collections.<DayAdjustment>emptyList());
    }

    private static TimetableCourse course(String name, String place, LocalDate day,
                                          int start, int end) {
        return TimetableCourse.create(name, "", place, day.getDayOfWeek().getValue(),
                start, end, "1-20");
    }
}
