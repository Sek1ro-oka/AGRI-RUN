package org.localroute.app.ui;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDate;

public class TimetableGridViewDescriptionTest {

    @Test
    public void todayIsDescribedEvenWithoutSemesterStart() {
        String text = TimetableGridView.buildContentDescription(3, null, 3);
        assertTrue(text.contains("今天周三"));
        assertFalse(text.contains(" 起"));
    }

    @Test
    public void todayIsOmittedWhenBrowsingAnotherWeek() {
        String text = TimetableGridView.buildContentDescription(
                3, LocalDate.of(2026, 11, 30), 0);
        assertFalse(text.contains("今天"));
        assertTrue(text.contains("11.30 起"));
    }

    @Test
    public void dateAndTodayAppearForCurrentWeek() {
        String text = TimetableGridView.buildContentDescription(
                3, LocalDate.of(2026, 11, 30), 3);
        assertTrue(text.contains("11.30 起"));
        assertTrue(text.contains("今天周三"));
        assertTrue(text.contains("共 3 门课"));
    }
}
