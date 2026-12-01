package org.localroute.app.study;

import androidx.annotation.NonNull;

import java.util.Locale;

/**
 * 课表色块的颜色下标：按课程名 + 教师稳定分配，不随随机 UUID 洗牌。
 *
 * <p>教务重新导入会给每门课生成新的 id，若用 {@code id.hashCode()} 取色，同一门课每次
 * 导入都可能换颜色，还可能恰好落到与今日列高亮相近的薄荷色。这里改用业务上稳定的
 * 键，保证同一门课反复导入、转屏、重建后颜色一致。
 */
public final class TimetableColors {

    private TimetableColors() {
    }

    /** @return {@code [0, paletteSize)}；paletteSize <= 0 时返回 0。 */
    public static int indexFor(@NonNull TimetableCourse course, int paletteSize) {
        if (paletteSize <= 0) {
            return 0;
        }
        String key = trimUnicode(course.name()).toLowerCase(Locale.ROOT);
        String teacher = trimUnicode(course.teacher()).toLowerCase(Locale.ROOT);
        if (!teacher.isEmpty()) {
            key = key + '\u0000' + teacher;
        }
        return Math.floorMod(key.hashCode(), paletteSize);
    }

    /** String.trim() 只管 ASCII 空白；全角空格（U+3000）、NBSP（U+00A0）也都不参与取色键。 */
    private static String trimUnicode(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && isTrimmable(value.charAt(start))) {
            start++;
        }
        while (end > start && isTrimmable(value.charAt(end - 1))) {
            end--;
        }
        return value.substring(start, end);
    }

    private static boolean isTrimmable(char value) {
        return Character.isWhitespace(value) || Character.isSpaceChar(value);
    }
}
