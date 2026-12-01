package org.localroute.app.study;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.UUID;

public class TimetableColorsTest {

    private static TimetableCourse course(String id, String name, String teacher) {
        return new TimetableCourse(id, name, teacher, "教1-101", 2, 3, 5, "1-16");
    }

    @Test
    public void sameCourseKeepsColorAcrossReimports() {
        TimetableCourse first = course(UUID.randomUUID().toString(), "计算机网络", "张老师");
        TimetableCourse reimported = course(UUID.randomUUID().toString(), "计算机网络", "张老师");
        assertEquals(TimetableColors.indexFor(first, 5),
                TimetableColors.indexFor(reimported, 5));
    }

    @Test
    public void nameAndTeacherDetermineColor() {
        assertEquals(TimetableColors.indexFor(course("a", "操作系统", "李老师"), 5),
                TimetableColors.indexFor(course("b", " 操作系统 ", "李老师"), 5));
        assertEquals(TimetableColors.indexFor(course("a", "操作系统", ""), 5),
                TimetableColors.indexFor(course("b", "操作系统", " "), 5));
    }

    @Test
    public void ignoresCaseAndOuterUnicodeWhitespace() {
        assertEquals(TimetableColors.indexFor(course("a", "Operating Systems", "Li"), 5),
                TimetableColors.indexFor(course("b", " operating systems　", "  Li "), 5));
    }

    @Test
    public void ignoresNonBreakingSpaceAtOuterEdges() {
        assertEquals(TimetableColors.indexFor(course("a", "Operating Systems", "Li"), 5),
                TimetableColors.indexFor(course("b",
                        "\u00A0operating systems\u00A0", "\u00A0Li\u00A0"), 5));
    }

    @Test
    public void indexStaysInsidePalette() {
        for (int i = 0; i < 200; i++) {
            int index = TimetableColors.indexFor(course("id-" + i, "课程" + i, "教师" + i), 5);
            assertTrue(index >= 0 && index < 5);
        }
        assertEquals(0, TimetableColors.indexFor(course("a", "课程", "教师"), 0));
        assertEquals(0, TimetableColors.indexFor(course("a", "课程", "教师"), -3));
    }
}
