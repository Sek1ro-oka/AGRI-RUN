package org.localroute.app.ui;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.app.AppCompatActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.Lifecycle;

import org.localroute.app.BuildConfig;
import org.localroute.app.R;
import org.localroute.app.databinding.ActivityMainBinding;
import org.localroute.app.databinding.ItemHomeAfterRowBinding;
import org.localroute.app.databinding.ItemHomeHomeworkRowBinding;
import org.localroute.app.diagnostics.DiagnosticLog;
import org.localroute.app.entry.HomeTarget;
import org.localroute.app.home.HomeAgenda;
import org.localroute.app.home.HomeGreeting;
import org.localroute.app.home.HomeNext;
import org.localroute.app.home.HomeworkDue;
import org.localroute.app.overlay.OverlayHost;
import org.localroute.app.settings.OnboardingState;
import org.localroute.app.study.ClassReminderScheduler;
import org.localroute.app.study.CustomHomework;
import org.localroute.app.study.CustomHomeworkStore;
import org.localroute.app.study.ClassroomSpot;
import org.localroute.app.study.ClassroomUnlock;
import org.localroute.app.study.DayAdjustment;
import org.localroute.app.study.HomeworkItem;
import org.localroute.app.study.StudyHomeworkCache;
import org.localroute.app.study.StudySchedule;
import org.localroute.app.study.StudySession;
import org.localroute.app.study.StudySessionStore;
import org.localroute.app.study.StudyTimetableStore;
import org.localroute.app.study.TimetableColors;
import org.localroute.app.study.TimetableCourse;
import org.localroute.app.update.UpdateChecker;
import org.localroute.app.update.UpdateManager;
import org.localroute.app.update.UpdatePromptPolicy;
import org.localroute.app.widget.TimetableWidgetPlan;
import org.localroute.app.widget.TimetableWidgets;
import org.localroute.core.GeoPoint;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 首页：纯色问候 + 「下一节课」大卡 + 今明「之后」清单 + 待交作业。
 *
 * <p>它同时是启动页与桌面快捷方式的中转站（清单里只有本页 exported），所以 {@link HomeTarget}
 * 的转发留在这里；运行中与环境引导两张动态卡在「功能」页。
 */
public class MainActivity extends AppCompatActivity {

    private static final int HOME_HOMEWORK_LIMIT = 2;
    /** 「之后」课程的色点与课表页色块共用一套取色，同一门课在哪里都是同一个颜色。 */
    private static final int[] COURSE_DOT_COLORS = {
            R.color.study_block_mint_text, R.color.study_block_blue_text,
            R.color.study_block_orange_text, R.color.study_block_violet_text,
            R.color.study_block_rose_text
    };

    private ActivityMainBinding binding;
    private boolean onboardingOpen;
    private final ActivityResultLauncher<Intent> onboardingLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> onboardingOpen = false);
    /** 快捷入口或磁贴送进来的目标页；本页可见之后再跳，那时启动内部页面才不会被系统挡。 */
    private HomeTarget pendingTarget;
    private LocalDate today;
    private String[] weekdayLabels;
    private final List<View> afterRows = new ArrayList<>();
    private final List<View> homeworkRows = new ArrayList<>();
    private int afterTrimmed;
    private int homeworkTrimmed;
    private int homeworkTotal;
    private int fitRetries;
    private final Runnable fitPass = this::fitHome;
    /** 冷启动静默检查只跑一次；旋转重建或从别的页面返回都不重复。 */
    private boolean updateCheckStarted;
    /** 带 saved state 重建（旋转等）时不再触发更新检查。 */
    private boolean restoredFromState;
    /** 跟着进程走：旋转销毁 Activity 时不打断已经点下的下载线路探测。 */
    private static final ExecutorService UPDATE_EXECUTOR =
            Executors.newSingleThreadExecutor(runnable -> {
                Thread thread = new Thread(runnable, "home-update");
                thread.setDaemon(true);
                return thread;
            });
    private final Handler updateHandler = new Handler(Looper.getMainLooper());
    /** 首页停在前台时按分钟重算：倒计时、正在上的课结束后换大卡、过了 0 点换「今天 / 明天」。 */
    @VisibleForTesting
    final Runnable clockTick = new Runnable() {
        @Override public void run() {
            render(true);
            scheduleClockTick();
        }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        onboardingOpen = savedInstanceState != null && savedInstanceState.getBoolean("onboarding_open", false);
        restoredFromState = savedInstanceState != null;
        DiagnosticLog.init(getApplicationContext());
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        weekdayLabels = getResources().getStringArray(R.array.home_weekday_labels);
        binding.buttonHomeCalendar.setOnClickListener(v -> HomeTarget.TIMETABLE.open(this));
        binding.buttonHomeImport.setOnClickListener(v -> openJwImport());
        binding.buttonHomeworkEmpty.setOnClickListener(v -> onHomeworkEmptyAction());
        binding.buttonHomeworkAll.setOnClickListener(v -> HomeTarget.STUDY.open(this));
        FinmoriMotion.press(binding.buttonHomeCalendar);
        FinmoriMotion.press(binding.buttonHomeImport);
        FinmoriMotion.press(binding.buttonHomeworkEmpty);
        FinmoriMotion.press(binding.buttonHomeworkAll);
        FinmoriMotion.press(binding.cardHomeNext);
        FinmoriNav.bind(this, binding.bottomNav, FinmoriNav.Tab.HOME);
        OverlayHost.get(this).restore();
        // 只认冷启动那一次：进程被杀后恢复时不该把用户又甩进别的页面。
        pendingTarget = HomeTarget.from(savedInstanceState == null
                ? getIntent().getStringExtra(HomeTarget.EXTRA_TARGET)
                : savedInstanceState.getString("pending_home_target"));
    }

    @Override protected void onResume() {
        super.onResume();
        // 回到 App 时主动追平桌面小组件；没有组件时这里只做一次空检查。
        TimetableWidgets.refreshAll(this);
        // 撤销「闹钟和提醒」时系统会取消已排的闹钟且不发广播：回首页按当前设置补排一次。
        ClassReminderScheduler.update(this);
        if (OnboardingState.shouldShow(this)) {
            if (!onboardingOpen) {
                onboardingOpen = true;
                onboardingLauncher.launch(new Intent(this, OnboardingActivity.class));
            }
            return;
        }
        // 绑定、导入、抓作业都发生在别的页面，回来必须重读，否则首页还挂着旧数据。
        render();
        if (pendingTarget != null) {
            // 快捷入口直接去目标页，不在跳转途中弹更新；回到首页后的这次 onResume 再静默检查。
            HomeTarget target = pendingTarget;
            pendingTarget = null;
            target.open(this);
            return;
        }
        scheduleClockTick();
        startUpdateCheckIfNeeded();
    }

    @Override protected void onPause() {
        updateHandler.removeCallbacks(clockTick);
        super.onPause();
    }

    /** 对齐到下一分钟再多等 250ms，避开系统分钟边界的抖动。 */
    private void scheduleClockTick() {
        updateHandler.removeCallbacks(clockTick);
        long now = System.currentTimeMillis();
        updateHandler.postDelayed(clockTick, 60_000L - (now % 60_000L) + 250L);
    }

    /** RESUMED 期间应为 true；onPause 之后应立刻为 false（回归用例用）。 */
    @VisibleForTesting
    boolean clockTickScheduled() {
        return updateHandler.hasCallbacks(clockTick);
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        outState.putBoolean("onboarding_open", onboardingOpen);
        if (pendingTarget != null) outState.putString("pending_home_target", pendingTarget.key());
        super.onSaveInstanceState(outState);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        pendingTarget = HomeTarget.from(intent.getStringExtra(HomeTarget.EXTRA_TARGET));
    }

    @Override protected void onDestroy() {
        updateHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    /** 冷启动静默查一次：不转圈、不挡首页，失败只进诊断日志。 */
    private void startUpdateCheckIfNeeded() {
        if (updateCheckStarted || restoredFromState) {
            return;
        }
        updateCheckStarted = true;
        UPDATE_EXECUTOR.execute(() -> {
            // 旧版本装好后会留下几十 MB 的安装包，冷启动时顺手清掉。
            UpdateManager.cleanStaleInstallers(getApplicationContext());
            try {
                UpdateChecker.Release release = UpdateChecker.fetchLatest();
                updateHandler.post(() -> onUpdateChecked(release));
            } catch (IOException | RuntimeException error) {
                DiagnosticLog.warn("启动更新检查失败："
                        + (error.getMessage() == null ? error.getClass().getSimpleName()
                        : error.getMessage()));
            }
        });
    }

    private void onUpdateChecked(@NonNull UpdateChecker.Release release) {
        if (isFinishing() || isDestroyed() || !hasWindowFocus()
                || !getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)
                || onboardingOpen || pendingTarget != null) {
            // 用户已经离开首页（或页面正在交接）：不打扰，下次冷启动重新检查。
            return;
        }
        if (!UpdatePromptPolicy.shouldPrompt(release.versionName(), BuildConfig.VERSION_NAME,
                UpdateManager.promptedVersion(this))) {
            return;
        }
        if (UpdateManager.isDownloadActive(this)) {
            // 正在下载时别叠加第二个任务；这次结果留给下载结束后的下一次冷启动。
            return;
        }
        String pendingVersion = UpdateManager.pendingVersion(this);
        if (!pendingVersion.isEmpty()
                && !UpdateChecker.isNewer(release.versionName(), pendingVersion)) {
            // 同一版本已经在下载/下载过：用户已经做过选择，不再自动提醒。
            UpdateManager.markPrompted(this, release.versionName());
            return;
        }
        DiagnosticLog.info("启动更新检查：发现新版本 " + release.versionName());
        UpdateDialogs.showFound(this, release, true, () -> downloadFromPrompt(release));
    }

    /**
     * 启动弹窗里的「下载并安装」：发起后进入检查更新页——下载进度、暂停/继续、
     * 失败重试与安装权限都在那一页，用户不必再自己去设置里找入口。
     *
     * <p>发起阶段的同步失败（如存储不可用）不是下载器记录的失败，更新页没有对应的
     * 错误态可展示：详情留在 Toast 里，页面回落为可点击「重新检查」的普通卡片，
     * 用户点一下即可重试。真正的下载失败仍由页面已有的失败/重试界面承接。
     */
    private void downloadFromPrompt(@NonNull UpdateChecker.Release release) {
        Toast.makeText(this, R.string.home_update_preparing, Toast.LENGTH_SHORT).show();
        UPDATE_EXECUTOR.execute(() -> {
            try {
                if (!UpdateManager.isDownloadActive(getApplicationContext())) {
                    UpdateManager.startDownload(getApplicationContext(), release);
                }
                updateHandler.post(this::openUpdatesPage);
            } catch (IOException | RuntimeException error) {
                DiagnosticLog.warn("更新下载发起失败：" + (error.getMessage() == null
                        ? error.getClass().getSimpleName() : error.getMessage()));
                updateHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    String detail = error.getMessage();
                    if (detail == null || detail.isEmpty()) {
                        detail = "—";
                    }
                    Toast.makeText(this, getString(R.string.home_update_start_failed, detail),
                            Toast.LENGTH_LONG).show();
                    openUpdatesPage();
                });
            }
        });
    }

    /**
     * 发起完成后回到更新页看进度。线路探测可能要数秒，期间用户可能已经离开首页：
     * 只有首页仍在前台时才跳，否则把进度留给系统通知与下次进入页面时再展示。
     */
    private void openUpdatesPage() {
        if (isFinishing() || isDestroyed()
                || !getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)) {
            return;
        }
        startActivity(new Intent(this, UpdatesActivity.class));
    }

    private void render() {
        render(false);
    }

    /**
     * {@code keepTrim} 用于分钟刷新：先按上一轮收掉的「之后」行数与作业行数同步收一遍，再交给自适应微调。
     * 自适应是一帧收一行，整页重建后要先多出几行再逐帧收回，停着看就是每分钟闪一下。
     */
    private void render(boolean keepTrim) {
        today = LocalDate.now();

        StudySession session = StudySessionStore.load(this);
        List<HomeworkDue.Task> tasks = loadTasks(session);
        List<TimetableCourse> courses = StudyTimetableStore.loadCourses(this);
        StudySchedule schedule = StudyTimetableStore.loadSchedule(this);
        LocalDate semesterStart = StudyTimetableStore.loadSemesterStart(this);
        int totalWeeks = StudyTimetableStore.loadTotalWeeks(this);
        List<DayAdjustment> adjustments = StudyTimetableStore.loadAdjustments(this);
        LocalTime clock = LocalTime.now();
        int nowMinutes = clock.getHour() * 60 + clock.getMinute();

        HomeNext.Plan plan = HomeNext.of(courses, schedule, semesterStart, totalWeeks,
                adjustments, today, nowMinutes);
        List<HomeworkDue.Item> due = HomeworkDue.upcoming(tasks, today, HomeworkDue.HORIZON_DAYS);
        int pendingTotal = HomeworkDue.pendingTotal(tasks, today);

        renderHero(session, plan.todayTotal(), pendingTotal, plan.notImported());
        renderNext(plan, schedule, nowMinutes);
        renderAfter(plan, keepTrim);
        renderHomework(due, session, pendingTotal, keepTrim);
        scheduleHomeFit();
    }

    /**
     * 「定位到教室」：只认大卡里这节课（{@code plan.hero()}），课前 10 分钟内或正在上课时
     * 在倒计时药丸右侧给出入口；未解锁、非当天、教室名为空都不出现；
     * 楼栋坐标待补时只给灰色提示，不做假入口。
     */
    private void renderSpotAction(@NonNull HomeNext.Plan plan, @NonNull StudySchedule schedule,
                                  int nowMinutes) {
        TimetableWidgetPlan.Slot hero = plan.notImported() ? null : plan.hero();
        if (hero == null || !hero.day().equals(today) || !ClassroomUnlock.isUnlocked(this)
                || hero.course().location().isEmpty()) {
            hideSpotAction();
            return;
        }
        ClassroomSpot.Spot spot = ClassroomSpot.of(hero.course(), schedule, nowMinutes);
        if (!spot.withinLeadWindow(nowMinutes)) {
            hideSpotAction();
            return;
        }
        String pageLabel = getString(R.string.study_spot_label,
                spot.building().isEmpty() ? spot.course().location() : spot.building(),
                spot.course().startPeriod(), spot.course().name());
        if (spot.hasPoint()) {
            binding.buttonClassSpot.setText(R.string.home_spot_action);
            binding.buttonClassSpot.setTextColor(ContextCompat.getColor(this, R.color.fm_link));
            binding.buttonClassSpot.setClickable(true);
            binding.buttonClassSpot.setOnClickListener(v -> openClassSpot(spot, pageLabel));
        } else {
            binding.buttonClassSpot.setText(R.string.home_spot_missing_short);
            binding.buttonClassSpot.setTextColor(
                    ContextCompat.getColor(this, R.color.fm_text_secondary));
            binding.buttonClassSpot.setClickable(false);
            binding.buttonClassSpot.setOnClickListener(null);
        }
        binding.buttonClassSpot.setVisibility(View.VISIBLE);
    }

    private void hideSpotAction() {
        binding.buttonClassSpot.setVisibility(View.GONE);
        binding.buttonClassSpot.setOnClickListener(null);
    }

    /** 带着教室坐标打开虚拟定位页，并直接开始单点保持——一次点击就到教室。 */
    private void openClassSpot(@NonNull ClassroomSpot.Spot spot, @NonNull String label) {
        GeoPoint point = spot.point();
        if (point == null) {
            return;
        }
        startActivity(VirtualLocationActivity.intentFor(this, point, label, true));
    }

    /**
     * 学习通缓存与自建作业合成同一份待办，没填截止时间的也收进来：
     * 它们计入首页「N 份作业」，在清单里排最后并标「未标注截止时间」。
     */
    private List<HomeworkDue.Task> loadTasks(StudySession session) {
        List<HomeworkDue.Task> tasks = new ArrayList<>();
        if (session != null) {
            StudyHomeworkCache cache = StudyHomeworkCache.load(this, session.uid());
            if (cache != null) {
                for (HomeworkItem item : cache.items) {
                    tasks.add(new HomeworkDue.Task(item.title(), item.courseName(),
                            item.deadlineEpochMillis(), item.status()));
                }
            }
        }
        for (CustomHomework item : CustomHomeworkStore.load(this)) {
            tasks.add(new HomeworkDue.Task(item.title(), getString(R.string.home_task_custom),
                    item.deadlineEpochMillis(), HomeworkItem.Status.PENDING));
        }
        return tasks;
    }

    private void renderHero(StudySession session, int courseCount, int homeworkCount,
                            boolean notImported) {
        HomeGreeting.Phase phase = HomeGreeting.phaseOf(LocalTime.now().getHour());
        int greetRes;
        switch (phase) {
            case MORNING:
                greetRes = R.string.home_greet_morning;
                break;
            case DAY:
                greetRes = R.string.home_greet_day;
                break;
            default:
                greetRes = R.string.home_greet_night;
                break;
        }
        String name = session != null && !session.name().isEmpty()
                ? session.name() : getString(R.string.home_greet_guest);
        binding.textHomeGreeting.setText(getString(greetRes, name));
        // 课程看教务导入、作业看学习通绑定，两个数据源缺哪个就说哪个。
        int subRes;
        if (notImported && session == null && homeworkCount == 0) {
            subRes = R.string.home_greet_unbound_all;
        } else if (notImported) {
            subRes = R.string.home_greet_no_timetable;
        } else if (session == null && homeworkCount == 0) {
            subRes = R.string.home_greet_unbound;
        } else {
            binding.textHomeGreetingSub.setText(getString(R.string.home_greet_summary,
                    courseCount, homeworkCount));
            return;
        }
        binding.textHomeGreetingSub.setText(subRes);
    }

    /** 下一节课大卡：正在上课时展示当前课与剩余分钟，否则展示下一节与倒计时。 */
    private void renderNext(@NonNull HomeNext.Plan plan, @NonNull StudySchedule schedule,
                            int nowMinutes) {
        TimetableWidgetPlan.Slot hero = plan.notImported() ? null : plan.hero();
        binding.nextContent.setVisibility(hero != null ? View.VISIBLE : View.GONE);
        binding.nextEmpty.setVisibility(hero != null ? View.GONE : View.VISIBLE);
        if (hero == null) {
            hideSpotAction();
            binding.textNextLabel.setText(R.string.home_next_label_next);
            binding.textNextDay.setText("");
            binding.buttonHomeImport.setVisibility(View.GONE);
            if (plan.notImported()) {
                binding.textHomeEmptyTitle.setText(R.string.home_agenda_no_timetable);
                binding.buttonHomeImport.setVisibility(View.VISIBLE);
            } else if (plan.semesterDone()) {
                binding.textHomeEmptyTitle.setText(R.string.home_next_semester_done);
            } else if (plan.todayClosed()) {
                binding.textHomeEmptyTitle.setText(R.string.home_upcoming_today_closed);
            } else if (plan.todayDone()) {
                binding.textHomeEmptyTitle.setText(R.string.home_agenda_all_done);
            } else {
                binding.textHomeEmptyTitle.setText(R.string.home_next_none);
            }
            binding.cardHomeNext.setOnClickListener(null);
            return;
        }
        binding.textNextLabel.setText(plan.heroLive()
                ? R.string.home_next_label_live : R.string.home_next_label_next);
        binding.textNextDay.setText(nextDayLabel(hero.day()));
        binding.textNextTitle.setText(hero.course().name());
        binding.textNextTime.setText(getString(R.string.home_next_time,
                hero.startLabel(), hero.endLabel(), periodLabel(hero.course())));
        String place = placeLine(hero.course());
        binding.textNextPlace.setText(place);
        binding.textNextPlace.setVisibility(place.isEmpty() ? View.GONE : View.VISIBLE);
        binding.textNextPill.setText(plan.heroLive()
                ? getString(R.string.home_next_live_pill, countdownText(plan.heroMinutes()))
                : getString(R.string.home_next_pill, countdownText(plan.heroMinutes())));
        binding.cardHomeNext.setOnClickListener(v -> HomeTarget.TIMETABLE.open(this));
        renderSpotAction(plan, schedule, nowMinutes);
    }

    @NonNull
    private String nextDayLabel(@NonNull LocalDate day) {
        long offset = day.toEpochDay() - today.toEpochDay();
        String weekday = weekdayLabels[day.getDayOfWeek().getValue() - 1];
        if (offset == 0) {
            return getString(R.string.home_next_day_today, weekday);
        }
        if (offset == 1) {
            return getString(R.string.home_next_day_tomorrow, weekday);
        }
        return getString(R.string.home_next_day_other, weekday, day.getMonthValue(),
                day.getDayOfMonth());
    }

    @NonNull
    private String periodLabel(@NonNull TimetableCourse course) {
        return course.startPeriod() == course.endPeriod()
                ? getString(R.string.home_next_period_single, course.startPeriod())
                : getString(R.string.home_next_period_range, course.startPeriod(),
                course.endPeriod());
    }

    @NonNull
    private static String placeLine(@NonNull TimetableCourse course) {
        boolean hasPlace = !course.location().isEmpty();
        boolean hasTeacher = !course.teacher().isEmpty();
        if (hasPlace && hasTeacher) {
            return course.location() + " · " + course.teacher();
        }
        return hasPlace ? course.location() : course.teacher();
    }

    /**
     * 分钟数 → 口语时长：不足 1 小时说分钟，不足 1 天说小时（零头为 0 就不说分），更久说天。
     * 倒计时只精确到分钟，凑不到 1 分钟统一说「不到 1 分钟」，免得出现「还有 0 分钟」。
     */
    @NonNull
    private String countdownText(long minutes) {
        if (minutes <= 0) {
            return getString(R.string.home_duration_soon);
        }
        if (minutes < 60) {
            return getString(R.string.home_duration_minutes, minutes);
        }
        long hours = minutes / 60;
        long rest = minutes % 60;
        if (hours < 24) {
            return rest == 0 ? getString(R.string.home_duration_hours, hours)
                    : getString(R.string.home_duration_hours_minutes, hours, rest);
        }
        long days = hours / 24;
        long leftHours = hours % 24;
        return leftHours == 0 ? getString(R.string.home_duration_days, days)
                : getString(R.string.home_duration_days_hours, days, leftHours);
    }

    /** 「之后」：今明两天一行一课，色点沿用课表页取色；未导入课表时整卡不出现。 */
    private void renderAfter(@NonNull HomeNext.Plan plan, boolean keepTrim) {
        int previousTrim = keepTrim ? afterTrimmed : 0;
        binding.afterList.removeAllViews();
        afterRows.clear();
        afterTrimmed = 0;
        binding.cardHomeAfter.setVisibility(plan.notImported() ? View.GONE : View.VISIBLE);
        if (plan.notImported()) {
            return;
        }
        boolean empty = plan.after().isEmpty();
        binding.afterList.setVisibility(empty ? View.GONE : View.VISIBLE);
        binding.textAfterEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        LayoutInflater inflater = LayoutInflater.from(this);
        for (HomeAgenda.Item item : plan.after()) {
            ItemHomeAfterRowBinding row = ItemHomeAfterRowBinding.inflate(
                    inflater, binding.afterList, false);
            bindAfterRow(row, item);
            binding.afterList.addView(row.getRoot());
            afterRows.add(row.getRoot());
        }
        // 分钟刷新：上一轮收掉几行就先同步收几行，首帧行数与上一分钟持平，剩下的交给自适应。
        for (int i = 0; i < previousTrim && !afterRows.isEmpty(); i++) {
            trimLastAfterRow();
        }
        updateAfterFooter();
    }

    private void bindAfterRow(@NonNull ItemHomeAfterRowBinding row,
                              @NonNull HomeAgenda.Item item) {
        SpannableStringBuilder body = new SpannableStringBuilder(item.title());
        String place = item.course().location();
        if (!place.isEmpty()) {
            int start = body.length();
            body.append("  ").append(place);
            int end = body.length();
            body.setSpan(new ForegroundColorSpan(ContextCompat.getColor(this, R.color.fm_muted)),
                    start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            body.setSpan(new AbsoluteSizeSpan(
                    getResources().getDimensionPixelSize(R.dimen.text_caption)),
                    start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        row.textAfterBody.setText(body);
        String day = getString(item.day().equals(today) ? R.string.home_day_today
                : R.string.home_day_tomorrow);
        row.textAfterTime.setText(day + " " + item.timeLabel());
        int color = ContextCompat.getColor(this, COURSE_DOT_COLORS[
                TimetableColors.indexFor(item.course(), COURSE_DOT_COLORS.length)]);
        row.viewAfterDot.setBackgroundTintList(ColorStateList.valueOf(color));
        row.getRoot().setContentDescription(item.title() + " " + day + " " + item.timeLabel());
        row.getRoot().setOnClickListener(v -> HomeTarget.TIMETABLE.open(this));
        FinmoriMotion.press(row.getRoot());
    }

    private void updateAfterFooter() {
        if (afterTrimmed <= 0) {
            binding.textHomeAgendaCount.setText("");
            binding.textHomeAgendaCount.setVisibility(View.GONE);
            return;
        }
        binding.textHomeAgendaCount.setVisibility(View.VISIBLE);
        binding.textHomeAgendaCount.setText(getString(R.string.home_after_more, afterTrimmed));
    }

    /** 待交作业只占两行；没有内容时保留空态卡，不整块消失。 */
    private void renderHomework(@NonNull List<HomeworkDue.Item> due,
                                @Nullable StudySession session, int pendingTotal, boolean keepTrim) {
        int previousTrim = keepTrim ? homeworkTrimmed : 0;
        binding.homeworkList.removeAllViews();
        homeworkRows.clear();
        homeworkTrimmed = 0;
        homeworkTotal = pendingTotal;
        binding.cardHomework.setVisibility(View.VISIBLE);
        boolean empty = due.isEmpty();
        binding.homeworkList.setVisibility(empty ? View.GONE : View.VISIBLE);
        binding.homeworkEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        binding.buttonHomeworkAll.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (empty) {
            binding.textHomeworkSection.setText(R.string.home_homework_section);
            boolean unbound = session == null;
            binding.buttonHomeworkEmpty.setText(unbound
                    ? R.string.home_bind_action : R.string.home_homework_view_action);
            if (unbound) {
                binding.textHomeworkEmpty.setText(R.string.home_bind_title);
            } else if (pendingTotal > 0) {
                // 窗口外还有作业：说清是 7 天内没有，而不是真的没有。
                binding.textHomeworkEmpty.setText(getString(R.string.home_homework_empty_window,
                        HomeworkDue.HORIZON_DAYS));
            } else {
                binding.textHomeworkEmpty.setText(R.string.home_homework_empty_title);
            }
            // 第二行与顶部计数同源：未绑定但自建作业在窗口外时，顶部已算进「N 份作业」。
            binding.textHomeworkEmptyMore.setVisibility(pendingTotal > 0 ? View.VISIBLE : View.GONE);
            if (pendingTotal > 0) {
                binding.textHomeworkEmptyMore.setText(pendingMoreText(pendingTotal));
            }
            binding.textHomeworkFoot.setText("");
            binding.textHomeworkFoot.setVisibility(View.GONE);
            return;
        }

        binding.textHomeworkSection.setText(getString(R.string.home_homework_header, homeworkTotal));
        LayoutInflater inflater = LayoutInflater.from(this);
        int limit = Math.min(HOME_HOMEWORK_LIMIT, due.size());
        for (int i = 0; i < limit; i++) {
            ItemHomeHomeworkRowBinding row = ItemHomeHomeworkRowBinding.inflate(
                    inflater, binding.homeworkList, false);
            bindHomeworkRow(row, due.get(i));
            binding.homeworkList.addView(row.getRoot());
            homeworkRows.add(row.getRoot());
        }
        // 分钟刷新：作业行同理，先按上一轮收掉的数量同步收一遍，剩下的交给自适应。
        for (int i = 0; i < previousTrim && !homeworkRows.isEmpty(); i++) {
            trimLastHomeworkRow();
        }
        updateHomeworkFooter();
    }

    private void bindHomeworkRow(@NonNull ItemHomeHomeworkRowBinding row,
                                 @NonNull HomeworkDue.Item item) {
        row.textHomeworkTitle.setText(item.title());
        String due = homeworkDueLabel(item);
        row.textHomeworkDue.setText(due);
        row.viewHomeworkDot.setBackgroundTintList(ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.fm_warning)));
        row.getRoot().setContentDescription(item.title() + " " + due);
        row.getRoot().setOnClickListener(v -> HomeTarget.STUDY.open(this));
        FinmoriMotion.press(row.getRoot());
    }

    @NonNull
    private String homeworkDueLabel(@NonNull HomeworkDue.Item item) {
        if (item.undated()) {
            return getString(R.string.home_task_undated);
        }
        return dayLabel(item.dayOffset()) + " " + item.timeLabel();
    }

    /** 「还有 N 份作业待完成」：只给数字上品牌色。 */
    private CharSequence pendingMoreText(int count) {
        String raw = getString(R.string.home_homework_empty_more, count);
        SpannableStringBuilder text = new SpannableStringBuilder(raw);
        String digits = String.valueOf(count);
        int start = raw.indexOf(digits);
        text.setSpan(new ForegroundColorSpan(ContextCompat.getColor(this, R.color.fm_brand)),
                start, start + digits.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    private void updateHomeworkFooter() {
        int hidden = homeworkTotal - homeworkRows.size();
        if (hidden <= 0) {
            binding.textHomeworkFoot.setText("");
            binding.textHomeworkFoot.setVisibility(View.GONE);
            return;
        }
        binding.textHomeworkFoot.setText(getString(R.string.home_homework_more, hidden));
        binding.textHomeworkFoot.setVisibility(View.VISIBLE);
    }

    private void scheduleHomeFit() {
        fitRetries = 0;
        binding.homeScroll.removeCallbacks(fitPass);
        binding.homeScroll.post(fitPass);
    }

    /**
     * 下一节课大卡 + 今明课程 + 两条作业是目标；只在屏幕真的放不下时从尾部收「之后」的课程，
     * 再收作业。被收掉的条数写进底部「还有 N 节/份」，而不是让内容被裁掉或整页被迫滚动。
     */
    private void fitHome() {
        if (binding == null) {
            return;
        }
        int viewport = binding.homeScroll.getHeight();
        int content = binding.homeContent.getHeight();
        if (viewport <= 0 || (content <= 0
                && (!afterRows.isEmpty() || !homeworkRows.isEmpty()))) {
            if (fitRetries < 3) {
                fitRetries++;
                binding.homeScroll.post(fitPass);
            }
            return;
        }
        if (content <= viewport) {
            fitRetries = 0;
            return;
        }
        if (!afterRows.isEmpty()) {
            trimLastAfterRow();
            updateAfterFooter();
            binding.homeScroll.post(fitPass);
            return;
        }
        if (!homeworkRows.isEmpty()) {
            trimLastHomeworkRow();
            updateHomeworkFooter();
            binding.homeScroll.post(fitPass);
            return;
        }
        fitRetries = 0;
    }

    private void trimLastAfterRow() {
        if (afterRows.isEmpty()) {
            return;
        }
        View row = afterRows.remove(afterRows.size() - 1);
        binding.afterList.removeView(row);
        afterTrimmed++;
    }

    private void trimLastHomeworkRow() {
        if (homeworkRows.isEmpty()) {
            return;
        }
        View row = homeworkRows.remove(homeworkRows.size() - 1);
        binding.homeworkList.removeView(row);
        homeworkTrimmed++;
    }

    private String dayLabel(int dayOffset) {
        if (dayOffset == 0) return getString(R.string.home_day_today);
        if (dayOffset == 1) return getString(R.string.home_day_tomorrow);
        LocalDate day = today.plusDays(dayOffset);
        return day.getMonthValue() + "-" + day.getDayOfMonth();
    }

    /** 课表统一走教务导入这条既有链路，不在首页另造一套绑定。 */
    private void openJwImport() {
        startActivity(new Intent(this, JwImportActivity.class));
    }

    private void onHomeworkEmptyAction() {
        if (StudySessionStore.load(this) == null) {
            startActivity(new Intent(this, StudyLoginActivity.class));
        } else {
            HomeTarget.STUDY.open(this);
        }
    }
}
