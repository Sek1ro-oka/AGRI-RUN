package org.localroute.app.campus;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class VertexPickerTest {

    @Test
    public void nearest_withinRadiusReturnsClosestIndex() {
        float[] xs = {10f, 20f, 30f};
        float[] ys = {10f, 20f, 30f};
        assertEquals(1, VertexPicker.nearest(xs, ys, 22f, 19f, 10f));
    }

    @Test
    public void nearest_tooFarReturnsMinusOne() {
        float[] xs = {10f, 20f};
        float[] ys = {10f, 20f};
        assertEquals(-1, VertexPicker.nearest(xs, ys, 100f, 100f, 10f));
    }

    @Test
    public void nearest_emptyReturnsMinusOne() {
        assertEquals(-1, VertexPicker.nearest(new float[0], new float[0], 0f, 0f, 10f));
    }

    @Test
    public void nearest_nullReturnsMinusOne() {
        assertEquals(-1, VertexPicker.nearest(null, null, 0f, 0f, 10f));
    }

    @Test
    public void nearest_mismatchedLengthsReturnMinusOne() {
        assertEquals(-1, VertexPicker.nearest(new float[]{1f}, new float[0], 0f, 0f, 10f));
    }

    @Test
    public void nearest_picksClosestWithinRadius() {
        float[] xs = {0f, 5f, 50f};
        float[] ys = {0f, 5f, 50f};
        assertEquals(1, VertexPicker.nearest(xs, ys, 6f, 6f, 20f));
    }

    @Test
    public void nearest_boundaryIsInclusive() {
        float[] xs = {0f};
        float[] ys = {0f};
        assertEquals(0, VertexPicker.nearest(xs, ys, 10f, 0f, 10f));
    }
}
