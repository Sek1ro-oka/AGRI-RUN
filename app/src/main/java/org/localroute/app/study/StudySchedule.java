package org.localroute.app.study;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.Locale;

/**
 * 一套作息时间：上午、下午、晚课三个上课起点、每段节数，加上每节课时长与课间休息。
 *
 * <p>节次按上午、下午、晚课顺序连续编号：上午从第 1 节开始，下午接在上午之后，
 * 晚课再接在下午之后。每段可单独设置 1-6 节，合计不超过 15 节。课间有两种：
 * 普通课间用于所有相邻节次；大课间用于上午、下午第 2 节之后（晚课不适用）。
 * 午休与晚餐是相邻两段之间的空档，由下午/晚课起点自然决定，不单独存储。
 *
 * <p>冬令时与夏令时各存一套，用户可在设置页切换；两套独立生效，互不覆盖。
 */
public final class StudySchedule {

    public static final int SEASON_WINTER = 0;
    public static final int SEASON_SUMMER = 1;

    public static final int SEGMENT_MORNING = 0;
    public static final int SEGMENT_AFTERNOON = 1;
    public static final int SEGMENT_EVENING = 2;

    /** 每段至少 1 节、至多 6 节；三段合计最多 15 节，与课表网格上限一致。 */
    public static final int MIN_PERIODS_PER_SEGMENT = 1;
    public static final int MAX_PERIODS_PER_SEGMENT = 6;
    public static final int MAX_TOTAL_PERIODS = 15;

    public static final int MIN_PERIOD_MINUTES = 30;
    public static final int MAX_PERIOD_MINUTES = 120;
    public static final int MIN_BREAK_MINUTES = 0;
    public static final int MAX_BREAK_MINUTES = 30;

    public static final int DEFAULT_PERIOD_MINUTES = 45;
    public static final int DEFAULT_BREAK_MINUTES = 5;
    /** 上午、下午第 2 节后的大课间；晚课始终用普通课间。 */
    public static final int DEFAULT_LONG_BREAK_MINUTES = 15;
    /** 默认上午 5 节、下午 4 节、晚课 3 节，共 12 节：第 5 节在午休前。 */
    public static final int DEFAULT_MORNING_PERIODS = 5;
    public static final int DEFAULT_AFTERNOON_PERIODS = 4;
    public static final int DEFAULT_EVENING_PERIODS = 3;
    /** 旧版内置作息各段 4 节；只用于识别「从未改过」的存量配置，以及兜底旧布局。 */
    static final int OLD_DEFAULT_PERIODS_PER_SEGMENT = 4;
    /**
     * 作息 JSON 的布局版本：2 = 上午 5 / 下午 4 / 晚课 3。
     * 旧版本不写这个字段；新版一律写 2，避免用户主动改回 4/4/4 后被再次迁移。
     */
    private static final String KEY_LAYOUT = "layout";
    private static final int LAYOUT_FIVE_FOUR_THREE = 2;

    private static final int MORNING_START = 8 * 60;
    private static final int DAY_MINUTES = 24 * 60;

    private final int morningStart;
    private final int afternoonStart;
    private final int eveningStart;
    private final int periodMinutes;
    private final int breakMinutes;
    private final int longBreakMinutes;
    private final int morningPeriods;
    private final int afternoonPeriods;
    private final int eveningPeriods;

    public StudySchedule(int morningStart, int afternoonStart, int eveningStart,
                         int periodMinutes, int breakMinutes, int longBreakMinutes,
                         int morningPeriods, int afternoonPeriods, int eveningPeriods) {
        this.morningStart = morningStart;
        this.afternoonStart = afternoonStart;
        this.eveningStart = eveningStart;
        this.periodMinutes = periodMinutes;
        this.breakMinutes = breakMinutes;
        this.longBreakMinutes = longBreakMinutes;
        this.morningPeriods = morningPeriods;
        this.afternoonPeriods = afternoonPeriods;
        this.eveningPeriods = eveningPeriods;
    }

    /**
     * 冬令时默认：上午 08:00、下午 13:30、晚课 18:30，上午 5 节、下午 4 节、晚课 3 节，
     * 45 分钟一节；普通课间 5 分钟，上午/下午第 2 节后大课间 15 分钟。
     */
    @NonNull
    public static StudySchedule winterDefault() {
        return new StudySchedule(MORNING_START, 13 * 60 + 30, 18 * 60 + 30,
                DEFAULT_PERIOD_MINUTES, DEFAULT_BREAK_MINUTES, DEFAULT_LONG_BREAK_MINUTES,
                DEFAULT_MORNING_PERIODS, DEFAULT_AFTERNOON_PERIODS, DEFAULT_EVENING_PERIODS);
    }

    /** 夏令时默认：上午 08:00、下午 14:00、晚课 19:00，其余与冬令时一致。 */
    @NonNull
    public static StudySchedule summerDefault() {
        return new StudySchedule(MORNING_START, 14 * 60, 19 * 60,
                DEFAULT_PERIOD_MINUTES, DEFAULT_BREAK_MINUTES, DEFAULT_LONG_BREAK_MINUTES,
                DEFAULT_MORNING_PERIODS, DEFAULT_AFTERNOON_PERIODS, DEFAULT_EVENING_PERIODS);
    }

    @NonNull
    public static StudySchedule defaultsForSeason(int season) {
        return season == SEASON_SUMMER ? summerDefault() : winterDefault();
    }

    /**
     * 某天用夏令还是冬令：5 月 1 日至 10 月 7 日（含）为夏令，
     * 10 月 7 日 24:00（即 10 月 8 日 00:00）起换冬令。
     */
    public static int seasonForDate(@NonNull LocalDate date) {
        int month = date.getMonthValue();
        int day = date.getDayOfMonth();
        boolean summer = (month >= 5 && month <= 9) || (month == 10 && day <= 7);
        return summer ? SEASON_SUMMER : SEASON_WINTER;
    }

    public static int currentSeason() {
        return seasonForDate(LocalDate.now());
    }

    /**
     * 下一次自动换季的日期：5 月 1 日进夏令时、10 月 8 日（10 月 7 日 24:00）回冬令时。
     *
     * <p>用户没手动锁定作息时，作息在这两天自己变；提醒中心据此提前把「哪天会换季」讲出来，
     * 免得有人按旧钟点去教室。已经手动选过作息则返回 {@code null}——那是用户自己钉死的，
     * 不会自己变，说个日期反而是骗人。
     */
    @Nullable
    public static LocalDate nextSeasonChange(@Nullable LocalDate today, boolean manuallyChosen) {
        if (manuallyChosen || today == null) {
            return null;
        }
        LocalDate summerStart = LocalDate.of(today.getYear(), 5, 1);
        LocalDate winterStart = LocalDate.of(today.getYear(), 10, 8);
        if (today.isBefore(summerStart)) {
            return summerStart;
        }
        if (today.isBefore(winterStart)) {
            return winterStart;
        }
        return LocalDate.of(today.getYear() + 1, 5, 1);
    }

    public int morningStart() {
        return morningStart;
    }

    public int afternoonStart() {
        return afternoonStart;
    }

    public int eveningStart() {
        return eveningStart;
    }

    public int periodMinutes() {
        return periodMinutes;
    }

    public int breakMinutes() {
        return breakMinutes;
    }

    public int longBreakMinutes() {
        return longBreakMinutes;
    }

    /** 某一段的节数：0 上午、1 下午、2 晚课。 */
    public int periodCount(int segment) {
        switch (segment) {
            case SEGMENT_AFTERNOON:
                return afternoonPeriods;
            case SEGMENT_EVENING:
                return eveningPeriods;
            default:
                return morningPeriods;
        }
    }

    public int totalPeriods() {
        return morningPeriods + afternoonPeriods + eveningPeriods;
    }

    /** 某一段的第一节编号；节次在上午、下午、晚课之间连续编号。 */
    public int firstPeriod(int segment) {
        switch (segment) {
            case SEGMENT_AFTERNOON:
                return 1 + morningPeriods;
            case SEGMENT_EVENING:
                return 1 + morningPeriods + afternoonPeriods;
            default:
                return 1;
        }
    }

    /** 某一段的最后一节编号。 */
    public int lastPeriod(int segment) {
        return firstPeriod(segment) + periodCount(segment) - 1;
    }

    @NonNull
    public StudySchedule withSegmentStart(int segment, int minutes) {
        switch (segment) {
            case SEGMENT_AFTERNOON:
                return new StudySchedule(morningStart, minutes, eveningStart,
                        periodMinutes, breakMinutes, longBreakMinutes, morningPeriods,
                        afternoonPeriods, eveningPeriods);
            case SEGMENT_EVENING:
                return new StudySchedule(morningStart, afternoonStart, minutes,
                        periodMinutes, breakMinutes, longBreakMinutes, morningPeriods,
                        afternoonPeriods, eveningPeriods);
            default:
                return new StudySchedule(minutes, afternoonStart, eveningStart,
                        periodMinutes, breakMinutes, longBreakMinutes, morningPeriods,
                        afternoonPeriods, eveningPeriods);
        }
    }

    @NonNull
    public StudySchedule withPeriodMinutes(int minutes) {
        return new StudySchedule(morningStart, afternoonStart, eveningStart,
                minutes, breakMinutes, longBreakMinutes, morningPeriods,
                afternoonPeriods, eveningPeriods);
    }

    @NonNull
    public StudySchedule withBreakMinutes(int minutes) {
        return new StudySchedule(morningStart, afternoonStart, eveningStart,
                periodMinutes, minutes, longBreakMinutes, morningPeriods,
                afternoonPeriods, eveningPeriods);
    }

    @NonNull
    public StudySchedule withLongBreakMinutes(int minutes) {
        return new StudySchedule(morningStart, afternoonStart, eveningStart,
                periodMinutes, breakMinutes, minutes, morningPeriods,
                afternoonPeriods, eveningPeriods);
    }

    /** 修改某一段的节数；后续段的节次编号随之顺延。 */
    @NonNull
    public StudySchedule withPeriodCount(int segment, int count) {
        switch (segment) {
            case SEGMENT_AFTERNOON:
                return new StudySchedule(morningStart, afternoonStart, eveningStart,
                        periodMinutes, breakMinutes, longBreakMinutes, morningPeriods,
                        count, eveningPeriods);
            case SEGMENT_EVENING:
                return new StudySchedule(morningStart, afternoonStart, eveningStart,
                        periodMinutes, breakMinutes, longBreakMinutes, morningPeriods,
                        afternoonPeriods, count);
            default:
                return new StudySchedule(morningStart, afternoonStart, eveningStart,
                        periodMinutes, breakMinutes, longBreakMinutes, count,
                        afternoonPeriods, eveningPeriods);
        }
    }

    public int segmentStartMinutes(int segment) {
        switch (segment) {
            case SEGMENT_AFTERNOON:
                return afternoonStart;
            case SEGMENT_EVENING:
                return eveningStart;
            default:
                return morningStart;
        }
    }

    /** 第 period 节属于哪一段：0 上午、1 下午、2 晚课。 */
    public int segmentOfPeriod(int period) {
        if (period <= lastPeriod(SEGMENT_MORNING)) {
            return SEGMENT_MORNING;
        }
        if (period <= lastPeriod(SEGMENT_AFTERNOON)) {
            return SEGMENT_AFTERNOON;
        }
        return SEGMENT_EVENING;
    }

    /**
     * 第 period 节之前的课间分钟数：上午、下午的第 3 节前用大课间，
     * 其余（含晚课全部）用普通课间。
     */
    public int breakBeforePeriod(int period) {
        int segment = segmentOfPeriod(period);
        int index = period - firstPeriod(segment);
        if (index == 2 && segment != SEGMENT_EVENING) {
            return longBreakMinutes;
        }
        return breakMinutes;
    }

    /** 第 period 节的开始时间（从 0 点起的分钟数）。 */
    public int periodStartMinutes(int period) {
        int segment = segmentOfPeriod(period);
        int first = firstPeriod(segment);
        int minutes = segmentStartMinutes(segment);
        for (int current = first + 1; current <= period; current++) {
            minutes += periodMinutes + breakBeforePeriod(current);
        }
        return minutes;
    }

    public int periodEndMinutes(int period) {
        return periodStartMinutes(period) + periodMinutes;
    }

    /** 某一段最后一节的结束时间。 */
    public int segmentEndMinutes(int segment) {
        return periodEndMinutes(lastPeriod(segment));
    }

    @NonNull
    public String startLabel(int period) {
        return formatMinutes(periodStartMinutes(period));
    }

    @NonNull
    public String endLabel(int period) {
        return formatMinutes(periodEndMinutes(period));
    }

    /**
     * 节数与时间点是否自洽：每段 1-6 节、合计不超过 15 节；上午/下午各自不能压到
     * 下一段，晚课不能超过当天 24:00。
     */
    public boolean isValid() {
        if (morningPeriods < MIN_PERIODS_PER_SEGMENT
                || morningPeriods > MAX_PERIODS_PER_SEGMENT
                || afternoonPeriods < MIN_PERIODS_PER_SEGMENT
                || afternoonPeriods > MAX_PERIODS_PER_SEGMENT
                || eveningPeriods < MIN_PERIODS_PER_SEGMENT
                || eveningPeriods > MAX_PERIODS_PER_SEGMENT) {
            return false;
        }
        if (totalPeriods() > MAX_TOTAL_PERIODS) {
            return false;
        }
        if (morningStart < 0 || morningStart >= afternoonStart
                || afternoonStart >= eveningStart || eveningStart >= DAY_MINUTES) {
            return false;
        }
        if (periodMinutes < MIN_PERIOD_MINUTES || periodMinutes > MAX_PERIOD_MINUTES
                || breakMinutes < MIN_BREAK_MINUTES || breakMinutes > MAX_BREAK_MINUTES
                || longBreakMinutes < MIN_BREAK_MINUTES
                || longBreakMinutes > MAX_BREAK_MINUTES) {
            return false;
        }
        if (segmentEndMinutes(SEGMENT_MORNING) > afternoonStart) {
            return false;
        }
        if (segmentEndMinutes(SEGMENT_AFTERNOON) > eveningStart) {
            return false;
        }
        return segmentEndMinutes(SEGMENT_EVENING) <= DAY_MINUTES;
    }

    @NonNull
    public String encode() {
        JSONObject json = new JSONObject();
        try {
            json.put("morning", morningStart);
            json.put("afternoon", afternoonStart);
            json.put("evening", eveningStart);
            json.put("period", periodMinutes);
            json.put("break", breakMinutes);
            json.put("breakLong", longBreakMinutes);
            json.put("morningCount", morningPeriods);
            json.put("afternoonCount", afternoonPeriods);
            json.put("eveningCount", eveningPeriods);
            json.put(KEY_LAYOUT, LAYOUT_FIVE_FOUR_THREE);
        } catch (JSONException ignored) {
            // 只有放入非法键名时才会抛出，这里的键名固定合法。
        }
        return json.toString();
    }

    @Nullable
    public static StudySchedule decode(@Nullable String raw) {
        return decode(raw, SEASON_WINTER);
    }

    /**
     * 解析存储的作息；字段缺失按对应季节的默认值补齐，非法值返回 null 由调用方回退。
     *
     * <p>旧数据没有 {@code breakLong}：普通课间与大课间改用当季默认（5/15），
     * 并把仍是旧默认值的下午起点更新为新默认；用户自定义过的起点保留。
     * 晚课起点没有变化，直接沿用。
     */
    @Nullable
    public static StudySchedule decode(@Nullable String raw, int season) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            JSONObject json = new JSONObject(raw);
            StudySchedule defaults = defaultsForSeason(season);
            int layout = json.optInt(KEY_LAYOUT, 1);
            boolean legacy = !json.has("breakLong");
            int afternoon = json.optInt("afternoon", defaults.afternoonStart);
            int evening = json.optInt("evening", defaults.eveningStart);
            if (legacy && afternoon == oldAfternoonStart(season)) {
                afternoon = defaults.afternoonStart;
            }
            int morning = json.optInt("morning", defaults.morningStart);
            int period = json.optInt("period", defaults.periodMinutes);
            int morningCount = json.optInt("morningCount", defaults.morningPeriods);
            int afternoonCount = json.optInt("afternoonCount", defaults.afternoonPeriods);
            int eveningCount = json.optInt("eveningCount", defaults.eveningPeriods);
            StudySchedule schedule = new StudySchedule(
                    morning, afternoon, evening, period,
                    legacy ? defaults.breakMinutes
                            : json.optInt("break", defaults.breakMinutes),
                    legacy ? defaults.longBreakMinutes
                            : json.optInt("breakLong", defaults.longBreakMinutes),
                    morningCount, afternoonCount, eveningCount);
            if (legacy && !schedule.isValid()) {
                // 旧作息课间很短且时段贴得很紧时，新默认课间可能撑出下一段；
                // 这时保留旧课间，避免整份作息被回退成默认值。
                int oldBreak = json.optInt("break", defaults.breakMinutes);
                schedule = new StudySchedule(morning, afternoon, evening, period,
                        oldBreak, oldBreak, morningCount, afternoonCount, eveningCount);
            }
            if (!schedule.isValid()) {
                return null;
            }
            if (layout < LAYOUT_FIVE_FOUR_THREE && isOldDefault(schedule, season)) {
                return defaults;
            }
            return schedule;
        } catch (JSONException error) {
            return null;
        }
    }

    /**
     * 是否仍是旧版内置作息（上午、下午、晚课各 4 节，其余字段与本季默认一致）。
     *
     * <p>只有整份作息原封不动才自动升级；用户改过任何一项（节数、起点、节长、课间）
     * 都保留原样，避免把自定义配置改坏。新版写出的配置带布局标记，不再参与迁移。
     */
    private static boolean isOldDefault(@NonNull StudySchedule schedule, int season) {
        StudySchedule defaults = defaultsForSeason(season);
        return schedule.periodCount(SEGMENT_MORNING) == OLD_DEFAULT_PERIODS_PER_SEGMENT
                && schedule.periodCount(SEGMENT_AFTERNOON) == OLD_DEFAULT_PERIODS_PER_SEGMENT
                && schedule.periodCount(SEGMENT_EVENING) == OLD_DEFAULT_PERIODS_PER_SEGMENT
                && schedule.morningStart() == defaults.morningStart()
                && schedule.afternoonStart() == defaults.afternoonStart()
                && schedule.eveningStart() == defaults.eveningStart()
                && schedule.periodMinutes() == defaults.periodMinutes()
                && schedule.breakMinutes() == defaults.breakMinutes()
                && schedule.longBreakMinutes() == defaults.longBreakMinutes();
    }

    /** 0.6.1 及更早版本的下午起点，用于区分用户自定义值与旧默认值。 */
    private static int oldAfternoonStart(int season) {
        return season == SEASON_SUMMER ? 14 * 60 + 30 : 14 * 60;
    }

    @NonNull
    public static String formatMinutes(int minutes) {
        int normalized = Math.floorMod(minutes, DAY_MINUTES);
        return String.format(Locale.CHINA, "%02d:%02d", normalized / 60, normalized % 60);
    }

    /** 时间选择器只精确到 5 分钟，避免出现 08:03 这类过于琐碎的作息。 */
    public static int snapToFiveMinutes(int minutes) {
        int clamped = Math.max(0, Math.min(DAY_MINUTES - 5, minutes));
        return Math.min(DAY_MINUTES - 5, Math.round(clamped / 5f) * 5);
    }
}
