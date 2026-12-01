package org.localroute.app.campus;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class PinRevealPlanTest {

    private static final float PIN_WIDTH = 84f;
    private static final float PIN_HEIGHT = 120f;
    private static final float MAP_HEIGHT = 1080f;
    private static final float MARGIN = 24f;

    @Test
    public void visiblePinNeedsNoPan() {
        assertNull(PinRevealPlan.panToReveal(500f, 900f, PIN_WIDTH, PIN_HEIGHT,
                0f, 0f, 0f, 0f, MAP_HEIGHT, MARGIN));
    }

    @Test
    public void pinUnderToolbarMovesBelowIt() {
        float[] pan = PinRevealPlan.panToReveal(500f, 500f, PIN_WIDTH, PIN_HEIGHT,
                60f, 300f, 1020f, 700f, MAP_HEIGHT, MARGIN);
        assertNotNull(pan);
        // 钉尖移到 barBottom + 余量 + 钉高：700 + 24 + 120 = 844。
        assertArrayEquals(new float[]{0f, 344f}, pan, 0.01f);
    }

    @Test
    public void pinEntirelyAboveToolbarIsVisible() {
        assertNull(PinRevealPlan.panToReveal(500f, 300f, PIN_WIDTH, PIN_HEIGHT,
                60f, 400f, 1020f, 700f, MAP_HEIGHT, MARGIN));
    }

    @Test
    public void pinOutsideToolbarWidthIsNotMoved() {
        assertNull(PinRevealPlan.panToReveal(20f, 500f, PIN_WIDTH, PIN_HEIGHT,
                200f, 300f, 1020f, 700f, MAP_HEIGHT, MARGIN));
    }

    @Test
    public void pinBelowMapEdgeMovesUp() {
        float[] pan = PinRevealPlan.panToReveal(500f, 1080f, PIN_WIDTH, PIN_HEIGHT,
                0f, 0f, 0f, 0f, MAP_HEIGHT, MARGIN);
        assertNotNull(pan);
        assertArrayEquals(new float[]{0f, -24f}, pan, 0.01f);
    }

    @Test
    public void shortMapClampsTipToBottomMargin() {
        float[] pan = PinRevealPlan.panToReveal(500f, 400f, PIN_WIDTH, PIN_HEIGHT,
                60f, 200f, 1020f, 500f, 560f, MARGIN);
        assertNotNull(pan);
        assertArrayEquals(new float[]{0f, 136f}, pan, 0.01f);
    }
}
