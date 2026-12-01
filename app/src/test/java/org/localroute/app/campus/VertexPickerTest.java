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

    @Test
    public void nearestPin_hitsPinHeadAboveTip() {
        // 锚点（钉尖）在 (200,600)，钉头中心约在钉尖上方 26–28dp；旧圆形命中（半径 24）会漏掉。
        float[] xs = {200f};
        float[] ys = {600f};
        assertEquals(0, VertexPicker.nearestPin(xs, ys, 200f, 572f, 22f, 48f, 8f));
    }

    @Test
    public void nearestPin_hitsWithinBodyWidth() {
        float[] xs = {200f};
        float[] ys = {600f};
        assertEquals(0, VertexPicker.nearestPin(xs, ys, 221f, 600f, 22f, 48f, 8f));
    }

    @Test
    public void nearestPin_outsideReturnsMinusOne() {
        float[] xs = {200f};
        float[] ys = {600f};
        assertEquals(-1, VertexPicker.nearestPin(xs, ys, 200f, 550f, 22f, 48f, 8f));
        assertEquals(-1, VertexPicker.nearestPin(xs, ys, 240f, 600f, 22f, 48f, 8f));
    }

    @Test
    public void nearestPin_emptyOrNullReturnsMinusOne() {
        assertEquals(-1, VertexPicker.nearestPin(new float[0], new float[0], 0f, 0f, 22f, 48f, 8f));
        assertEquals(-1, VertexPicker.nearestPin(null, null, 0f, 0f, 22f, 48f, 8f));
    }
}
