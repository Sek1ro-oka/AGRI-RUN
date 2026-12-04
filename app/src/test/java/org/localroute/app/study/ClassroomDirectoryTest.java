package org.localroute.app.study;

import org.junit.Test;
import org.localroute.core.GeoPoint;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * 教室名 → 楼栋坐标：楼栋前缀识别、教1–教5 合并、教学主楼优先、全半角与空格容错、
 * 以及「楼栋认得出但坐标待补」这条与「完全认不出」分开的路径。
 */
public class ClassroomDirectoryTest {

    private static final GeoPoint TEACH_1_5 = new GeoPoint(30.26054d, 119.72383d);
    private static final GeoPoint TEACH_6 = new GeoPoint(30.26384d, 119.71820d);
    private static final GeoPoint MAIN = new GeoPoint(30.23908d, 119.72366d);

    @Test
    public void teachOneToFiveShareOnePoint() {
        assertEquals(ClassroomDirectory.BUILDING_TEACH_1_5,
                ClassroomDirectory.buildingOf("教1-201"));
        assertEquals(ClassroomDirectory.BUILDING_TEACH_1_5,
                ClassroomDirectory.buildingOf("教5-101"));
        assertEquals(TEACH_1_5, ClassroomDirectory.locate("教1-201"));
        assertEquals(TEACH_1_5, ClassroomDirectory.locate("教3-305"));
        assertEquals(TEACH_1_5, ClassroomDirectory.locate("教5"));
    }

    @Test
    public void teachSixHasItsOwnPoint() {
        assertEquals(ClassroomDirectory.BUILDING_TEACH_6, ClassroomDirectory.buildingOf("教6-305"));
        assertEquals(TEACH_6, ClassroomDirectory.locate("教6-305"));
        // 教6 不能因为前缀相同被并进教1–教5。
        assertFalse(TEACH_1_5.equals(ClassroomDirectory.locate("教6-305")));
    }

    @Test
    public void mainBuildingWinsOverTeachPrefix() {
        assertEquals(ClassroomDirectory.BUILDING_MAIN, ClassroomDirectory.buildingOf("教学主楼305"));
        assertEquals(MAIN, ClassroomDirectory.locate("教学主楼305"));
        assertEquals(ClassroomDirectory.BUILDING_MAIN, ClassroomDirectory.buildingOf("主楼101"));
        assertEquals(MAIN, ClassroomDirectory.locate("主楼101"));
    }

    @Test
    public void xueTenAndElevenShareMainBuildingPoint() {
        assertEquals("学10", ClassroomDirectory.buildingOf("学10-101"));
        assertEquals("学11", ClassroomDirectory.buildingOf("学11-201"));
        assertEquals(MAIN, ClassroomDirectory.locate("学10-101"));
        assertEquals(MAIN, ClassroomDirectory.locate("学11-201"));
    }

    @Test
    public void unknownCoordinateBuildingIsRecognisedButHasNoPoint() {
        // 学1–学9、学12–学19 的实测数据单独记为 #153，这里必须区分「楼栋认得出」与「完全认不出」。
        assertEquals("学3", ClassroomDirectory.buildingOf("学3-105"));
        assertFalse(ClassroomDirectory.hasPoint("学3"));
        assertNull(ClassroomDirectory.pointOf("学3"));
        assertNull(ClassroomDirectory.locate("学3-105"));

        assertEquals("学19", ClassroomDirectory.buildingOf("学19-201"));
        assertFalse(ClassroomDirectory.hasPoint("学19"));
        assertNull(ClassroomDirectory.locate("学19-201"));
    }

    @Test
    public void unrecognisedNamesReturnNull() {
        assertNull(ClassroomDirectory.buildingOf(null));
        assertNull(ClassroomDirectory.buildingOf(""));
        assertNull(ClassroomDirectory.buildingOf("   "));
        assertNull(ClassroomDirectory.buildingOf("实验楼305"));
        assertNull(ClassroomDirectory.buildingOf("教7-101"));
        assertNull(ClassroomDirectory.buildingOf("教0-101"));
        assertNull(ClassroomDirectory.buildingOf("学20-101"));
        assertNull(ClassroomDirectory.locate("实验楼305"));
        assertFalse(ClassroomDirectory.hasPoint(null));
        assertNull(ClassroomDirectory.pointOf(null));
        assertNull(ClassroomDirectory.locate(null));
    }

    @Test
    public void fullWidthDigitsAndSpacesAreNormalised() {
        // 教务导出的教室名可能带全角数字、全角破折号或多余空格。
        assertEquals(ClassroomDirectory.BUILDING_TEACH_6,
                ClassroomDirectory.buildingOf("教\uFF16\uFF0D305"));
        assertEquals(ClassroomDirectory.BUILDING_TEACH_1_5,
                ClassroomDirectory.buildingOf(" 教 1 - 201 "));
        assertEquals(TEACH_6, ClassroomDirectory.locate("教\uFF16-305"));
        assertEquals(TEACH_1_5, ClassroomDirectory.locate("教1\u2013201"));
    }

    @Test
    public void pointsTableHoldsOnlyMeasuredBuildings() {
        // 只收录已实测的 5 个条目；学院楼补数据时这里会一起变，用例就是那道闸门。
        assertEquals(5, ClassroomDirectory.points().size());
        assertTrue(ClassroomDirectory.points().containsKey(ClassroomDirectory.BUILDING_TEACH_1_5));
        assertTrue(ClassroomDirectory.points().containsKey(ClassroomDirectory.BUILDING_TEACH_6));
        assertTrue(ClassroomDirectory.points().containsKey(ClassroomDirectory.BUILDING_MAIN));
        assertTrue(ClassroomDirectory.points().containsKey("学10"));
        assertTrue(ClassroomDirectory.points().containsKey("学11"));
        assertEquals(Arrays.asList(ClassroomDirectory.BUILDING_TEACH_1_5,
                        ClassroomDirectory.BUILDING_TEACH_6, ClassroomDirectory.BUILDING_MAIN,
                        "学10", "学11"),
                new java.util.ArrayList<>(ClassroomDirectory.points().keySet()));
    }
}
