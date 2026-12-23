package com.aeropad.console.domain

import com.aeropad.console.model.GamepadButton
import com.aeropad.console.model.GamepadSnapshot
import com.aeropad.console.model.HidKeys
import com.aeropad.console.model.HidModifiers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GamepadKeyboardBridgeTest {

    @Test
    fun `diagonal stick plus face buttons produce simultaneous 6KRO chord`() {
        val snap = GamepadSnapshot(
            leftX = 0.85f,
            leftY = -0.80f,
            leftTrigger = 0.90f
        ).press(GamepadButton.A).press(GamepadButton.X)

        val frame = GamepadKeyboardBridge.toKeyboardFrame(snap, hybridMouse = false)
        assertEquals(HidModifiers.LEFT_SHIFT, frame.modifiers)
        assertTrue(frame.keys.containsAll(listOf(HidKeys.W, HidKeys.D, HidKeys.SPACE, HidKeys.E)))
    }

    @Test
    fun `hybrid mode maps triggers to mouse buttons and right stick to camera delta`() {
        val snap = GamepadSnapshot(
            leftY = -1f,
            rightX = 0.75f,
            rightY = -0.50f,
            leftTrigger = 0.8f,
            rightTrigger = 0.9f
        )
        val frame = GamepadKeyboardBridge.toKeyboardFrame(snap, hybridMouse = true)
        assertEquals(listOf(HidKeys.W), frame.keys)
        assertTrue(GamepadKeyboardBridge.isHybridRightMouseDown(snap))
        assertTrue(GamepadKeyboardBridge.isHybridLeftMouseDown(snap))

        val (dx, dy) = GamepadKeyboardBridge.cameraDelta(snap.rightX, snap.rightY, sensitivityPercent = 60)
        assertTrue("Right stick X should pan right", dx > 0)
        assertTrue("Right stick Y should pan up", dy < 0)
        assertEquals(0 to 0, GamepadKeyboardBridge.cameraDelta(0.02f, -0.03f, 60))
    }

    @Test
    fun `multi-touch arrow hats combine diagonals and preserve held direction on thumb roll`() {
        // Up (0) + Right (2) -> Up-Right (1)
        assertEquals(1, GamepadRuntimeCore.combineHats(listOf(0, 2)))
        // Left (6) + Right (2) -> SOCD neutral (8), then lifting Left leaves Right (2)!
        assertEquals(8, GamepadRuntimeCore.combineHats(listOf(6, 2)))
        assertEquals(2, GamepadRuntimeCore.combineHats(listOf(2)))
        assertEquals(8, GamepadRuntimeCore.combineHats(emptyList()))
    }

    @Test
    fun `withButton mirrors L2 and R2 onto analog trigger axes`() {
        var s = GamepadRuntimeCore.withButton(GamepadSnapshot(), 6, true)
        assertEquals(1f, s.leftTrigger, 0.001f)
        assertTrue((s.buttons and (1 shl 6)) != 0)
        s = GamepadRuntimeCore.withButton(s, 6, false)
        assertEquals(0f, s.leftTrigger, 0.001f)
        assertFalse((s.buttons and (1 shl 6)) != 0)
    }
}
