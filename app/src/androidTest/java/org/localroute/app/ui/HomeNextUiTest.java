package org.localroute.app.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.os.ParcelFileDescriptor;
import android.view.ViewGroup;
import android.widget.ScrollView;

import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.localroute.app.R;
import org.localroute.app.home.HomeNext;
import org.localroute.app.settings.OnboardingState;
import org.localroute.app.study.CustomHomework;
import org.localroute.app.study.CustomHomeworkStore;
import org.localroute.app.study.SemesterCalendar;
import org.localroute.app.study.StudyTimetableStore;
import org.localroute.app.study.TimetableCourse;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.assertion.ViewAssertions.doesNotExist;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 首页「下一节课」大卡 + 今明「之后」清单的真实布局。
 *
 * <p>种子数据按设备日期生成：今天四节、明天三节（含晚课）、更远的课若干。
 * 断言分两层：大卡与「之后」必须如实呈现 {@link HomeNext} 在同一时刻算出的结论；
 * 屏幕不够高时自适应从尾部收行，但整页不许被裁出首屏。
 */
@RunWith(AndroidJUnit4.class)
public class HomeNextUiTest {

    private static final String[] PREFS = {
            StudyTimetableStore.PREFS, "custom_homework", OnboardingState.PREFS
    };

    private Context context;
    private final Map<String, Map<String, ?>> saved = new LinkedHashMap<>();

    @Before
    public void prepare() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        for (String name : PREFS) {
            saved.put(name, new HashMap<>(context.getSharedPreferences(name, 0).getAll()));
            context.getSharedPreferences(name, 0).edit().clear().commit();
        }
        seed();
    }

    @After
    public void restore() {
        for (String name : PREFS) {
            SharedPreferences.Editor editor = context.getSharedPreferences(name, 0).edit();
            editor.clear();
            Map<String, ?> values = saved.get(name);
            if (values != null) {
                for (Map.Entry<String, ?> entry : values.entrySet()) {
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
                        // 这些偏好里没有集合，占位保证未知类型不被静默写成字符串。
                        throw new AssertionError("unexpected pref type: " + entry.getKey());
                    }
                }
            }
            editor.commit();
        }
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            java.util.Set<android.app.Activity> activities = new java.util.HashSet<>();
            for (androidx.test.runner.lifecycle.Stage stage
                    : androidx.test.runner.lifecycle.Stage.values()) {
                if (stage != androidx.test.runner.lifecycle.Stage.DESTROYED) {
                    activities.addAll(androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
                            .getInstance().getActivitiesInStage(stage));
                }
            }
            for (android.app.Activity activity : activities) activity.finish();
        });
    }

    @Test
    public void nextHeroAndTwoDayAfterFitTheFirstScreen() throws Exception {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            // 与首页同一时刻、同一份存储输入算出的期望：UI 不许和计划层各说各话。
            LocalTime clock = LocalTime.now();
            HomeNext.Plan expected = HomeNext.of(StudyTimetableStore.loadCourses(context),
                    StudyTimetableStore.loadSchedule(context),
                    StudyTimetableStore.loadSemesterStart(context),
                    StudyTimetableStore.loadTotalWeeks(context),
                    StudyTimetableStore.loadAdjustments(context), LocalDate.now(),
                    clock.getHour() * 60 + clock.getMinute());
            assertNotNull("种子里明天一定有课，大卡不该为空", expected.hero());

            onView(withId(R.id.cardHomeNext)).check(matches(isDisplayed()));
            onView(withId(R.id.textNextTitle))
                    .check(matches(withText(expected.hero().course().name())));
            onView(withId(R.id.textNextPill)).check(matches(isDisplayed()));
            onView(withId(R.id.textHomeworkSection))
                    .check(matches(withText(getString(R.string.home_homework_header, 2))));
            // 远期行不再有「未开始」这种零信息标签。
            onView(withText("未开始")).check(doesNotExist());

            onView(withId(R.id.afterList)).check((view, error) -> {
                ViewGroup list = (ViewGroup) view;
                int rows = 0;
                for (int i = 0; i < list.getChildCount(); i++) {
                    if (list.getChildAt(i).getId() == R.id.rowHomeAfter) {
                        rows++;
                    }
                }
                int planned = expected.after().size();
                assertTrue("「之后」行数不能超过今明清单：rows=" + rows + " planned=" + planned,
                        rows <= planned);
                assertTrue("有课却一行都没显示", planned == 0 || rows > 0);
            });
            onView(withId(R.id.homeScroll)).check((view, error) -> {
                ScrollView scroll = (ScrollView) view;
                assertTrue("首页内容超出首屏：content=" + scroll.getChildAt(0).getHeight()
                                + " viewport=" + scroll.getHeight(),
                        scroll.getChildAt(0).getHeight() <= scroll.getHeight());
            });
            capture("home-next");
        }
    }

    @Test
    public void emptyTimetableKeepsImportEntry() throws Exception {
        StudyTimetableStore.saveCourses(context, new ArrayList<>());
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            onView(withId(R.id.textHomeEmptyTitle))
                    .check(matches(withText(R.string.home_agenda_no_timetable)));
            onView(withId(R.id.buttonHomeImport)).check(matches(isDisplayed()));
            onView(withId(R.id.nextContent)).check(matches(org.hamcrest.Matchers.not(isDisplayed())));
            capture("home-next-empty");
        }
    }

    /** 分钟刷新只在 RESUMED 期间排着：跑一次 tick 大卡仍与计划层一致，暂停后不残留。 */
    @Test
    public void minuteTickOnlySchedulesWhileResumed() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            assertTrue("展示期间应排着下一次分钟刷新", tickScheduled(scenario));
            scenario.onActivity(a -> a.clockTick.run());
            LocalTime clock = LocalTime.now();
            HomeNext.Plan expected = HomeNext.of(StudyTimetableStore.loadCourses(context),
                    StudyTimetableStore.loadSchedule(context),
                    StudyTimetableStore.loadSemesterStart(context),
                    StudyTimetableStore.loadTotalWeeks(context),
                    StudyTimetableStore.loadAdjustments(context), LocalDate.now(),
                    clock.getHour() * 60 + clock.getMinute());
            onView(withId(R.id.textNextTitle))
                    .check(matches(withText(expected.hero().course().name())));
            assertTrue("tick 跑完要排下一次", tickScheduled(scenario));
            scenario.moveToState(Lifecycle.State.STARTED);
            assertFalse("暂停后不该残留分钟刷新", tickScheduled(scenario));
            scenario.moveToState(Lifecycle.State.RESUMED);
            assertTrue("回到前台要重新排上", tickScheduled(scenario));
        }
    }

    private static boolean tickScheduled(ActivityScenario<MainActivity> scenario) {
        boolean[] out = new boolean[1];
        scenario.onActivity(a -> out[0] = a.clockTickScheduled());
        return out[0];
    }

    private void seed() {
        LocalDate today = LocalDate.now();
        LocalDate start = SemesterCalendar.mondayOf(today).minusWeeks(10);
        StudyTimetableStore.saveSemesterStart(context, start);
        StudyTimetableStore.saveTotalWeeks(context, 20);

        int todayWeekday = today.getDayOfWeek().getValue();
        int tomorrow = today.plusDays(1).getDayOfWeek().getValue();
        int dayAfter = today.plusDays(2).getDayOfWeek().getValue();
        int dayThree = today.plusDays(3).getDayOfWeek().getValue();
        List<TimetableCourse> courses = new ArrayList<>();
        add(courses, "高等数学", "张老师", "A101", todayWeekday, 1, 2);
        add(courses, "大学英语", "李老师", "B202", todayWeekday, 3, 4);
        add(courses, "数据结构", "王老师", "C303", todayWeekday, 5, 6);
        add(courses, "体育", "赵老师", "操场", todayWeekday, 7, 8);
        add(courses, "线性代数", "刘老师", "A102", tomorrow, 1, 2);
        add(courses, "计算机网络", "陈老师", "C201", tomorrow, 3, 4);
        add(courses, "大学物理", "孙老师", "综合楼201", tomorrow, 9, 10);
        add(courses, "操作系统", "周老师", "A201", dayAfter, 3, 4);
        add(courses, "英语角", "Amy", "图书馆", dayAfter, 5, 6);
        add(courses, "概率论", "吴老师", "B101", dayThree, 1, 2);
        add(courses, "马克思主义", "郑老师", "D202", dayThree, 3, 4);
        StudyTimetableStore.saveCourses(context, courses);

        long firstDeadline = System.currentTimeMillis() + 2L * 60 * 60 * 1000;
        long secondDeadline = System.currentTimeMillis() + 26L * 60 * 60 * 1000;
        CustomHomeworkStore.save(context, java.util.Arrays.asList(
                CustomHomework.create("网络实验报告", firstDeadline),
                CustomHomework.create("高等数学作业", secondDeadline)));

        context.getSharedPreferences(OnboardingState.PREFS, 0).edit()
                .putBoolean("initialized", true)
                .putBoolean("complete", true)
                .commit();
    }

    private static void add(List<TimetableCourse> courses, String name, String teacher,
                            String location, int weekday, int start, int end) {
        courses.add(TimetableCourse.create(name, teacher, location, weekday, start, end, "1-20"));
    }

    private String getString(int res, Object... args) {
        return context.getString(res, args);
    }

    private void capture(String name) throws Exception {
        Bitmap bitmap = InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .takeScreenshot();
        assertNotNull(bitmap);
        boolean dark = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        String file = name + (dark ? "-dark" : "-light");
        File directory = context.getExternalFilesDir("review");
        assertNotNull(directory);
        try (FileOutputStream out = new FileOutputStream(new File(directory, file + ".png"))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        bitmap.recycle();
        shell("mkdir -p /sdcard/Download/agri-run-review");
        shell("cp " + new File(directory, file + ".png").getAbsolutePath()
                + " /sdcard/Download/agri-run-review/" + file + ".png");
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
