package fr.meteomeru.app

import fr.meteomeru.app.ui.util.LiquidGlassDragMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidGlassSelectorUnitTest {

    @Test
    fun pointerXToFraction_mapsEdgesCenterAndClampsOutOfBounds() {
        // 3 slots, width 300px, no padding/gap -> slotW=100, centers at 50, 150, 250
        assertEquals(0f, LiquidGlassDragMath.pointerXToFraction(-40f, 300f, 3, 0f, 0f), 0.001f)
        assertEquals(0f, LiquidGlassDragMath.pointerXToFraction(50f, 300f, 3, 0f, 0f), 0.001f)
        assertEquals(1f, LiquidGlassDragMath.pointerXToFraction(150f, 300f, 3, 0f, 0f), 0.001f)
        assertEquals(2f, LiquidGlassDragMath.pointerXToFraction(250f, 300f, 3, 0f, 0f), 0.001f)
        assertEquals(2f, LiquidGlassDragMath.pointerXToFraction(400f, 300f, 3, 0f, 0f), 0.001f)
        assertEquals(0.5f, LiquidGlassDragMath.pointerXToFraction(100f, 300f, 3, 0f, 0f), 0.001f)
    }

    @Test
    fun pointerXToFraction_handlesInvalidInputsSafely() {
        assertEquals(0f, LiquidGlassDragMath.pointerXToFraction(Float.NaN, 300f, 3), 0.001f)
        assertEquals(0f, LiquidGlassDragMath.pointerXToFraction(100f, Float.POSITIVE_INFINITY, 3), 0.001f)
        assertEquals(0f, LiquidGlassDragMath.pointerXToFraction(100f, 300f, 1), 0.001f)
        assertEquals(0f, LiquidGlassDragMath.pointerXToFraction(100f, 300f, 0), 0.001f)
    }

    @Test
    fun fractionToSlotIndex_roundsAndClamps() {
        assertEquals(0, LiquidGlassDragMath.fractionToSlotIndex(-0.4f, 4))
        assertEquals(0, LiquidGlassDragMath.fractionToSlotIndex(0.49f, 4))
        assertEquals(1, LiquidGlassDragMath.fractionToSlotIndex(0.51f, 4))
        assertEquals(3, LiquidGlassDragMath.fractionToSlotIndex(9.0f, 4))
        assertEquals(0, LiquidGlassDragMath.fractionToSlotIndex(Float.NaN, 4))
    }

    @Test
    fun computeInteractiveLensGeometry_bloomsWhenHeldAndStretchesWithVelocity() {
        val rest = LiquidGlassDragMath.computeInteractiveLensGeometry(
            currentPos = 1f,
            targetPos = 1f,
            velocitySlotsPerSec = 0f,
            lift = 0f,
            slotWidth = 100f,
            gap = 6f,
            pad = 4f,
            totalWidth = 320f,
            slotHeight = 40f
        )
        val held = LiquidGlassDragMath.computeInteractiveLensGeometry(
            currentPos = 1f,
            targetPos = 1f,
            velocitySlotsPerSec = 0f,
            lift = 1f,
            slotWidth = 100f,
            gap = 6f,
            pad = 4f,
            totalWidth = 320f,
            slotHeight = 40f
        )
        val fastDrag = LiquidGlassDragMath.computeInteractiveLensGeometry(
            currentPos = 1f,
            targetPos = 1f,
            velocitySlotsPerSec = 4f,
            lift = 1f,
            slotWidth = 100f,
            gap = 6f,
            pad = 4f,
            totalWidth = 320f,
            slotHeight = 40f
        )

        assertTrue("Held lens should expand height", held.height > rest.height)
        assertTrue("Held lens should expand width", held.width > rest.width)
        assertTrue("Fast drag should stretch width more than still hold", fastDrag.width > held.width)
        assertTrue("Lens must remain within bounds", fastDrag.left >= 0f)
        assertTrue("Lens must not overflow totalWidth", fastDrag.left + fastDrag.width <= 320f)
    }
}
