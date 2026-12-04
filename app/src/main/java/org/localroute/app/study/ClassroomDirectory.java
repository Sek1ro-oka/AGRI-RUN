package org.localroute.app.study;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.localroute.core.GeoPoint;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 教室名到楼栋坐标的对照表（WGS-84）。
 *
 * <p>精度只到楼栋，不细分房号：教务导入的教室名虽然带房号（如「教1-201」「学19-201」），
 * 但同栋楼不同房间用同一个坐标即可，误差允许。
 *
 * <p>目前只收录已实测的楼栋：教1–教5 共用一个坐标、教6 一个、教学主楼一个，
 * 学1–学19 里只有学10、学11 有坐标（与教学主楼相同）。其余学院楼尚未实测，
 * {@link #buildingOf(String)} 仍能认出楼栋，{@link #pointOf(String)} 返回 {@code null}，
 * 界面据此提示「该楼坐标待补」而不是静默失败。
 *
 * <p>纯 Java，不依赖 Android；是否对用户开放由调用方按激活状态决定，
 * 坐标表本身不随激活联网上报。
 */
public final class ClassroomDirectory {

    /** 教1–教5 共用同一坐标，楼栋键统一记为这一个。 */
    public static final String BUILDING_TEACH_1_5 = "教1-5";
    public static final String BUILDING_TEACH_6 = "教6";
    public static final String BUILDING_MAIN = "教学主楼";

    public static final int MIN_TEACH_BUILDING = 1;
    public static final int MAX_TEACH_BUILDING = 6;
    public static final int MIN_XUE_BUILDING = 1;
    public static final int MAX_XUE_BUILDING = 19;

    /** 「教学主楼」必须排在「教N」之前判断，否则会被当成教1。 */
    private static final Pattern MAIN = Pattern.compile("^(?:教学)?主楼.*$");
    private static final Pattern TEACH = Pattern.compile("^教(\\d{1,2})(?!\\d).*$");
    private static final Pattern XUE = Pattern.compile("^学(\\d{1,2})(?!\\d).*$");

    private static final Map<String, GeoPoint> POINTS;

    static {
        Map<String, GeoPoint> points = new LinkedHashMap<>();
        // 用户 2026-12-03 在虚拟定位页实测（页底「目标」显示的就是内部 WGS-84 坐标）。
        points.put(BUILDING_TEACH_1_5, new GeoPoint(30.26054d, 119.72383d));
        points.put(BUILDING_TEACH_6, new GeoPoint(30.26384d, 119.71820d));
        points.put(BUILDING_MAIN, new GeoPoint(30.23908d, 119.72366d));
        points.put("学10", new GeoPoint(30.23908d, 119.72366d));
        points.put("学11", new GeoPoint(30.23908d, 119.72366d));
        POINTS = Collections.unmodifiableMap(points);
    }

    private ClassroomDirectory() {
    }

    /** 已收录坐标的楼栋键，按表内顺序；界面与用例都从这里取全集。 */
    @NonNull
    public static Map<String, GeoPoint> points() {
        return POINTS;
    }

    /**
     * 教室名归一化后的楼栋键：{@code 教1-5}、{@code 教6}、{@code 学7}、{@code 教学主楼}。
     *
     * <p>只认开头的楼栋前缀，后面的房号、括号、备注一律忽略；全角数字与破折号、
     * 首尾空白、中间空格都不影响结果。认不出楼栋（空串、「实验楼305」）返回 {@code null}。
     */
    @Nullable
    public static String buildingOf(@Nullable String classroom) {
        String raw = normalize(classroom);
        if (raw.isEmpty()) {
            return null;
        }
        if (MAIN.matcher(raw).matches()) {
            return BUILDING_MAIN;
        }
        Matcher teach = TEACH.matcher(raw);
        if (teach.matches()) {
            int number = parseBounded(teach.group(1), MIN_TEACH_BUILDING, MAX_TEACH_BUILDING);
            if (number < MIN_TEACH_BUILDING) {
                return null;
            }
            return number <= 5 ? BUILDING_TEACH_1_5 : BUILDING_TEACH_6;
        }
        Matcher xue = XUE.matcher(raw);
        if (xue.matches()) {
            int number = parseBounded(xue.group(1), MIN_XUE_BUILDING, MAX_XUE_BUILDING);
            if (number < MIN_XUE_BUILDING) {
                return null;
            }
            return "学" + number;
        }
        return null;
    }

    /** 楼栋是否已有坐标；楼栋认得出但坐标待补时为 false，界面据此区分两种提示。 */
    public static boolean hasPoint(@Nullable String building) {
        return building != null && POINTS.containsKey(building);
    }

    /** 楼栋坐标（WGS-84）；未收录返回 {@code null}。 */
    @Nullable
    public static GeoPoint pointOf(@Nullable String building) {
        return building == null ? null : POINTS.get(building);
    }

    /** 教室名一步到位查坐标：楼栋认不出或坐标待补都返回 {@code null}。 */
    @Nullable
    public static GeoPoint locate(@Nullable String classroom) {
        return pointOf(buildingOf(classroom));
    }

    /**
     * 去空白、全角数字转半角、破折号统一、转小写。
     *
     * <p>逐字符处理而不用正则替换：{@code Matcher.replaceAll(Function)} 是 Java 9 才有的重载，
     * 在低版本 Android 上不存在，这里只依赖字符运算。
     */
    @NonNull
    private static String normalize(@Nullable String classroom) {
        if (classroom == null) {
            return "";
        }
        String trimmed = classroom.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder(trimmed.length());
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (Character.isWhitespace(c) || c == '\u3000' || c == '\u00a0') {
                continue;
            }
            if (c >= '\uFF10' && c <= '\uFF19') {
                builder.append((char) ('0' + (c - '\uFF10')));
            } else if (c == '\u2013' || c == '\u2014' || c == '\uFF0D') {
                builder.append('-');
            } else {
                builder.append(c);
            }
        }
        return builder.toString().toLowerCase(Locale.ROOT);
    }

    /** 解析 1-2 位楼号并收进范围；超范围返回 -1，由调用方当成「认不出」。 */
    private static int parseBounded(@Nullable String digits, int min, int max) {
        if (digits == null || digits.isEmpty()) {
            return -1;
        }
        try {
            int value = Integer.parseInt(digits);
            return value >= min && value <= max ? value : -1;
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }
}
