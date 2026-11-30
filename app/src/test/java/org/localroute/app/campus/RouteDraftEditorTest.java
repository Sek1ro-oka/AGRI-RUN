package org.localroute.app.campus;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class RouteDraftEditorTest {

    private static CampusPoint p(double x, double y) {
        return new CampusPoint(x, y);
    }

    @Test
    public void addPoint_appendsAndClearsSelection() {
        RouteDraftEditor editor = new RouteDraftEditor();
        assertTrue(editor.addPoint(p(1, 1), 3));
        assertTrue(editor.addPoint(p(2, 2), 3));
        assertEquals(2, editor.size());
        assertEquals(1d, editor.points().get(0).x, 0d);
        assertEquals(-1, editor.selectedIndex());
    }

    @Test
    public void addPoint_respectsMax() {
        RouteDraftEditor editor = new RouteDraftEditor();
        assertTrue(editor.addPoint(p(1, 1), 2));
        assertTrue(editor.addPoint(p(2, 2), 2));
        assertFalse(editor.addPoint(p(3, 3), 2));
        assertEquals(2, editor.size());
    }

    @Test
    public void select_validatesIndex() {
        RouteDraftEditor editor = new RouteDraftEditor();
        editor.addPoint(p(1, 1), 3);
        editor.addPoint(p(2, 2), 3);
        assertTrue(editor.select(1));
        assertEquals(1, editor.selectedIndex());
        assertFalse(editor.select(5));
        assertEquals(-1, editor.selectedIndex());
    }

    @Test
    public void moveSelected_replacesPointAndClearsSelection() {
        RouteDraftEditor editor = new RouteDraftEditor();
        editor.addPoint(p(1, 1), 3);
        editor.addPoint(p(2, 2), 3);
        editor.addPoint(p(3, 3), 3);
        editor.select(1);
        assertTrue(editor.moveSelected(p(9, 9)));
        assertEquals(9d, editor.points().get(1).x, 0d);
        assertEquals(-1, editor.selectedIndex());
    }

    @Test
    public void moveSelected_withoutSelectionReturnsFalse() {
        RouteDraftEditor editor = new RouteDraftEditor();
        editor.addPoint(p(1, 1), 3);
        assertFalse(editor.moveSelected(p(9, 9)));
        assertEquals(1d, editor.points().get(0).x, 0d);
    }

    @Test
    public void removeSelected_removesPointAndClearsSelection() {
        RouteDraftEditor editor = new RouteDraftEditor();
        editor.addPoint(p(1, 1), 5);
        editor.addPoint(p(2, 2), 5);
        editor.addPoint(p(3, 3), 5);
        editor.select(1);
        assertTrue(editor.removeSelected());
        assertEquals(2, editor.size());
        assertEquals(3d, editor.points().get(1).x, 0d);
        assertEquals(-1, editor.selectedIndex());
    }

    @Test
    public void removeSelected_withoutSelectionReturnsFalse() {
        RouteDraftEditor editor = new RouteDraftEditor();
        editor.addPoint(p(1, 1), 5);
        assertFalse(editor.removeSelected());
        assertEquals(1, editor.size());
    }

    @Test
    public void insertAfterSelected_insertsAtRightPosition() {
        RouteDraftEditor editor = new RouteDraftEditor();
        editor.addPoint(p(1, 1), 5);
        editor.addPoint(p(3, 3), 5);
        editor.select(0);
        assertTrue(editor.insertAfterSelected(p(2, 2), 5));
        assertEquals(3, editor.size());
        assertEquals(2d, editor.points().get(1).x, 0d);
    }

    @Test
    public void insertAfterSelected_respectsMax() {
        RouteDraftEditor editor = new RouteDraftEditor();
        editor.addPoint(p(1, 1), 2);
        editor.addPoint(p(2, 2), 2);
        editor.select(0);
        assertFalse(editor.insertAfterSelected(p(9, 9), 2));
        assertEquals(2, editor.size());
    }

    @Test
    public void undo_moveRestoresPreviousPoint() {
        RouteDraftEditor editor = new RouteDraftEditor();
        editor.addPoint(p(1, 1), 10);
        editor.addPoint(p(2, 2), 10);
        editor.select(0);
        editor.moveSelected(p(7, 7));
        assertTrue(editor.canUndo());
        assertTrue(editor.undo());
        assertEquals(2, editor.size());
        assertEquals(1d, editor.points().get(0).x, 0d);
        assertEquals(-1, editor.selectedIndex());
    }

    @Test
    public void undo_removeRestoresDeletedPoint() {
        RouteDraftEditor editor = new RouteDraftEditor();
        editor.addPoint(p(1, 1), 10);
        editor.addPoint(p(2, 2), 10);
        editor.addPoint(p(3, 3), 10);
        editor.select(1);
        editor.removeSelected();
        assertEquals(2, editor.size());
        assertTrue(editor.undo());
        assertEquals(3, editor.size());
        assertEquals(2d, editor.points().get(1).x, 0d);
    }

    @Test
    public void undo_insertRestoresPreviousList() {
        RouteDraftEditor editor = new RouteDraftEditor();
        editor.addPoint(p(1, 1), 10);
        editor.addPoint(p(3, 3), 10);
        editor.select(0);
        editor.insertAfterSelected(p(2, 2), 10);
        assertEquals(3, editor.size());
        assertTrue(editor.undo());
        assertEquals(2, editor.size());
        assertEquals(3d, editor.points().get(1).x, 0d);
    }

    @Test
    public void undo_whenEmptyReturnsFalse() {
        RouteDraftEditor editor = new RouteDraftEditor();
        assertFalse(editor.undo());
    }

    @Test
    public void undoStack_isTrimmedToMaxUndo() {
        RouteDraftEditor editor = new RouteDraftEditor();
        for (int i = 0; i < RouteDraftEditor.MAX_UNDO + 5; i++) {
            assertTrue(editor.addPoint(p(i, i), RouteDraftEditor.MAX_UNDO + 10));
        }
        for (int i = 0; i < RouteDraftEditor.MAX_UNDO; i++) {
            assertTrue(editor.undo());
        }
        assertFalse(editor.undo());
        assertEquals(5, editor.size());
    }

    @Test
    public void load_resetsUndoAndSelection() {
        RouteDraftEditor editor = new RouteDraftEditor();
        editor.addPoint(p(1, 1), 10);
        editor.addPoint(p(2, 2), 10);
        editor.select(1);
        List<CampusPoint> seed = Arrays.asList(p(5, 5), p(6, 6));
        editor.load(seed);
        assertEquals(2, editor.size());
        assertEquals(-1, editor.selectedIndex());
        assertFalse(editor.canUndo());
    }

    @Test
    public void clear_emptiesPointsUndoAndSelection() {
        RouteDraftEditor editor = new RouteDraftEditor();
        editor.addPoint(p(1, 1), 10);
        editor.addPoint(p(2, 2), 10);
        editor.select(0);
        editor.clear();
        assertEquals(0, editor.size());
        assertEquals(-1, editor.selectedIndex());
        assertFalse(editor.canUndo());
    }
}
