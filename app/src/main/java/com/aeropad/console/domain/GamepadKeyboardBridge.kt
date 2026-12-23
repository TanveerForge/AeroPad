package com.aeropad.console.domain

import com.aeropad.console.model.GamepadButton
import com.aeropad.console.model.GamepadSnapshot
import com.aeropad.console.model.HidAction
import com.aeropad.console.model.HidKeys
import com.aeropad.console.model.HidModifiers
import kotlin.experimental.or
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * Pure, allocation-light translator from [GamepadSnapshot] to PC Keyboard + Mouse
 * chord state.
 *
 * Why this exists:
 *  1. Many Windows PC games (FPS, open-world, browser/indie titles) expect
 *     `WASD + Mouse Look + Space/Shift/E/R` when no Xbox XInput hardware
 *     driver is present.
 *  2. macOS `Desktop` HID mode intentionally omits the HID Gamepad collection
 *     so `AppleUserHIDEventDriver` keeps trackpad input smooth — routing
 *     [GamepadSnapshot] through 6KRO keyboard chords keeps Gamepad and
 *     Gamepad Builder functional on every host and descriptor mode.
 *  3. Replaces legacy tap-only fallback with true press-and-hold 6-key rollover
 *     chords (e.g. `W + D + Space + Shift` held simultaneously without dropping
 *     keys when another button changes).
 */
object GamepadKeyboardBridge {

    private const val STICK_KEY_THRESHOLD = 0.34f
    private const val TRIGGER_THRESHOLD = 0.22f
    private const val CAMERA_DEADZONE = 0.08f

    /**
     * Builds the 6KRO [HidAction.KeyboardFrame] corresponding to [snapshot].
     *
     * @param hybridMouse When `true` (`MOUSE_KEYBOARD` mode), `L2`/`R2` and the
     *   right stick drive mouse buttons and continuous mouse look instead of
     *   keyboard keys.
     */
    fun toKeyboardFrame(
        snapshot: GamepadSnapshot,
        hybridMouse: Boolean = false
    ): HidAction.KeyboardFrame {
        var modifiers: Byte = HidModifiers.NONE
        val keys = ArrayList<Byte>(6)

        fun addKey(code: Byte) {
            if (code != HidKeys.NONE && !keys.contains(code) && keys.size < 6) {
                keys.add(code)
            }
        }

        val btn = snapshot.buttons
        fun hasButton(b: GamepadButton): Boolean = (btn and (1 shl b.bit)) != 0

        val l2Active = hasButton(GamepadButton.L2) || snapshot.leftTrigger >= TRIGGER_THRESHOLD
        val r2Active = hasButton(GamepadButton.R2) || snapshot.rightTrigger >= TRIGGER_THRESHOLD

        // Left stick -> WASD (supports simultaneous diagonals such as W + D).
        if (snapshot.leftY <= -STICK_KEY_THRESHOLD) addKey(HidKeys.W)
        if (snapshot.leftY >= STICK_KEY_THRESHOLD) addKey(HidKeys.S)
        if (snapshot.leftX <= -STICK_KEY_THRESHOLD) addKey(HidKeys.A)
        if (snapshot.leftX >= STICK_KEY_THRESHOLD) addKey(HidKeys.D)

        // D-pad hat (0 = N, 1 = NE, 2 = E, 3 = SE, 4 = S, 5 = SW, 6 = W, 7 = NW, 8 = Neutral).
        when (snapshot.hat) {
            0 -> addKey(HidKeys.ARROW_UP)
            1 -> {
                addKey(HidKeys.ARROW_UP)
                addKey(HidKeys.ARROW_RIGHT)
            }
            2 -> addKey(HidKeys.ARROW_RIGHT)
            3 -> {
                addKey(HidKeys.ARROW_DOWN)
                addKey(HidKeys.ARROW_RIGHT)
            }
            4 -> addKey(HidKeys.ARROW_DOWN)
            5 -> {
                addKey(HidKeys.ARROW_DOWN)
                addKey(HidKeys.ARROW_LEFT)
            }
            6 -> addKey(HidKeys.ARROW_LEFT)
            7 -> {
                addKey(HidKeys.ARROW_UP)
                addKey(HidKeys.ARROW_LEFT)
            }
        }

        // Right stick -> Arrow keys in pure Keyboard mode (in Hybrid mode it drives Mouse Look).
        if (!hybridMouse) {
            if (snapshot.rightY <= -STICK_KEY_THRESHOLD) addKey(HidKeys.ARROW_UP)
            if (snapshot.rightY >= STICK_KEY_THRESHOLD) addKey(HidKeys.ARROW_DOWN)
            if (snapshot.rightX <= -STICK_KEY_THRESHOLD) addKey(HidKeys.ARROW_LEFT)
            if (snapshot.rightX >= STICK_KEY_THRESHOLD) addKey(HidKeys.ARROW_RIGHT)
        }

        // Triggers in Keyboard mode -> Left Shift (Sprint/Drift) & Enter/Fire;
        // in Hybrid mode L2/R2 map to Right/Left mouse buttons, freeing Shift for L3 sprint.
        if (!hybridMouse) {
            if (l2Active) modifiers = modifiers or HidModifiers.LEFT_SHIFT
            if (r2Active) addKey(HidKeys.ENTER)
            if (hasButton(GamepadButton.LEFT_STICK)) addKey(HidKeys.G)
        } else {
            if (hasButton(GamepadButton.LEFT_STICK)) modifiers = modifiers or HidModifiers.LEFT_SHIFT
        }

        // Face, shoulder, and system buttons.
        if (hasButton(GamepadButton.A)) addKey(HidKeys.SPACE)
        if (hasButton(GamepadButton.B)) addKey(HidKeys.C)
        if (hasButton(GamepadButton.X)) addKey(HidKeys.E)
        if (hasButton(GamepadButton.Y)) addKey(HidKeys.R)
        if (hasButton(GamepadButton.L1)) addKey(HidKeys.Q)
        if (hasButton(GamepadButton.R1)) addKey(HidKeys.F)
        if (hasButton(GamepadButton.RIGHT_STICK)) addKey(HidKeys.V)
        if (hasButton(GamepadButton.SELECT)) addKey(HidKeys.TAB)
        if (hasButton(GamepadButton.START)) addKey(HidKeys.ESCAPE)
        if (hasButton(GamepadButton.HOME)) modifiers = modifiers or HidModifiers.LEFT_GUI

        return HidAction.KeyboardFrame(modifiers = modifiers, keys = keys)
    }

    /** Right-mouse (Aim / ADS) held state in `MOUSE_KEYBOARD` hybrid mode. */
    fun isHybridRightMouseDown(snapshot: GamepadSnapshot): Boolean =
        ((snapshot.buttons and (1 shl GamepadButton.L2.bit)) != 0) ||
            snapshot.leftTrigger >= TRIGGER_THRESHOLD

    /** Left-mouse (Primary Fire / Action) held state in `MOUSE_KEYBOARD` hybrid mode. */
    fun isHybridLeftMouseDown(snapshot: GamepadSnapshot): Boolean =
        ((snapshot.buttons and (1 shl GamepadButton.R2.bit)) != 0) ||
            snapshot.rightTrigger >= TRIGGER_THRESHOLD

    /**
     * Computes per-tick relative mouse delta `(dx, dy)` from the right stick
     * for 60 Hz 3D camera look in `MOUSE_KEYBOARD` hybrid mode.
     * Uses a gentle quadratic response curve so fine aiming stays precise while
     * full stick deflection turns fast.
     */
    fun cameraDelta(
        rightX: Float,
        rightY: Float,
        sensitivityPercent: Int = 60
    ): Pair<Int, Int> {
        val ax = abs(rightX)
        val ay = abs(rightY)
        if (ax < CAMERA_DEADZONE && ay < CAMERA_DEADZONE) return 0 to 0
        val gain = 6f + (sensitivityPercent.coerceIn(1, 100) / 100f) * 22f
        val curvedX = if (ax < CAMERA_DEADZONE) 0f else sign(rightX) * (0.35f * ax + 0.65f * ax * ax)
        val curvedY = if (ay < CAMERA_DEADZONE) 0f else sign(rightY) * (0.35f * ay + 0.65f * ay * ay)
        return (curvedX * gain).roundToInt() to (curvedY * gain).roundToInt()
    }
}
