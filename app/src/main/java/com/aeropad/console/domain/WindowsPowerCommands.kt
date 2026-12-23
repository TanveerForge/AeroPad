package com.aeropad.console.domain

import com.aeropad.console.model.HidAction
import com.aeropad.console.model.HidKeys
import com.aeropad.console.model.HidModifiers
import com.aeropad.console.model.HidSystem

/**
 * Pure, companion-free Windows 10 / 11 power management command planner over
 * Bluetooth HID.
 *
 * Supports two delivery strategies:
 *  - [WindowsPowerMethod.RUN_DIALOG]: Opens `Win + R`, waits for focus, types
 *    the exact `shutdown.exe` command, and presses `Enter`. Works identically
 *    across all Windows display languages and keyboard layouts (US/ASCII).
 *  - [WindowsPowerMethod.WIN_X_MENU]: Uses the Windows Quick Link menu
 *    (`Win + X` -> `U` -> accelerator key) for English Windows hosts where
 *    the Run dialog is disabled by policy.
 */
enum class WindowsPowerAction(
    val title: String,
    val subtitle: String,
    val destructive: Boolean
) {
    SHUTDOWN("Shut down", "Close apps and power off Windows PC", destructive = true),
    RESTART("Restart", "Close apps and reboot Windows PC", destructive = true),
    HIBERNATE("Hibernate", "Save RAM session to disk and power off (0 W)", destructive = true),
    SLEEP("Sleep", "Suspend PC into low-power standby", destructive = false),
    LOCK("Lock PC", "Return immediately to Windows lock screen", destructive = false),
    SIGN_OUT("Sign out", "Sign out of the active Windows user session", destructive = true),
    ADVANCED_BOOT("BIOS / Recovery", "Restart into UEFI firmware & recovery menu", destructive = true),
    CANCEL_TIMER("Cancel timer", "Abort a scheduled Windows shutdown or restart", destructive = false),
    WAKE("Wake screen", "Send HID Wake + Space to wake display or standby", destructive = false)
}

enum class WindowsPowerMethod(val label: String) {
    RUN_DIALOG("Win + R Command"),
    WIN_X_MENU("Win + X Menu")
}

data class PowerStep(
    val action: HidAction,
    val delayAfterMs: Long = 0L
)

object WindowsPowerCommands {

    private const val RUN_OPEN_DELAY_MS = 380L
    private const val RUN_SUBMIT_DELAY_MS = 120L
    private const val WIN_X_OPEN_DELAY_MS = 340L
    private const val WIN_X_SUBMENU_DELAY_MS = 220L

    /** Preset countdown options in seconds (`0` = immediate). */
    val TIMER_PRESETS_SECONDS: List<Pair<Int, String>> = listOf(
        0 to "Now",
        60 to "1m",
        300 to "5m",
        900 to "15m",
        1800 to "30m",
        3600 to "1h"
    )

    /**
     * Builds the exact `shutdown.exe` command string for [action], or `null`
     * when the action uses direct HID keys/system usages (`SLEEP`, `LOCK`, `WAKE`).
     *
     * Important Windows `shutdown.exe` rules enforced here:
     *  - `shutdown /h` (Hibernate) MUST NOT pass `/t` — passing `/t` causes
     *    `shutdown.exe` to print help text and exit without hibernating!
     *  - `shutdown /l` (Sign out) and `shutdown /a` (Abort) also take no `/t`.
     *  - `/full` is valid only with `/s` (skips Fast Startup / hybrid boot).
     */
    fun commandFor(
        action: WindowsPowerAction,
        delaySeconds: Int = 0,
        forceCloseApps: Boolean = false,
        skipFastStartup: Boolean = false
    ): String? {
        val clampedDelay = delaySeconds.coerceIn(0, 315_360_000)
        return when (action) {
            WindowsPowerAction.SHUTDOWN -> buildString {
                append("shutdown /s")
                if (skipFastStartup) append(" /full")
                if (forceCloseApps && clampedDelay == 0) append(" /f")
                append(" /t ").append(clampedDelay)
            }
            WindowsPowerAction.RESTART -> buildString {
                append("shutdown /r")
                if (forceCloseApps && clampedDelay == 0) append(" /f")
                append(" /t ").append(clampedDelay)
            }
            WindowsPowerAction.HIBERNATE ->
                if (forceCloseApps) "shutdown /h /f" else "shutdown /h"
            WindowsPowerAction.SIGN_OUT ->
                if (forceCloseApps) "shutdown /l /f" else "shutdown /l"
            WindowsPowerAction.ADVANCED_BOOT -> buildString {
                append("shutdown /r /o")
                if (forceCloseApps) append(" /f")
                append(" /t ").append(clampedDelay)
            }
            WindowsPowerAction.CANCEL_TIMER -> "shutdown /a"
            WindowsPowerAction.SLEEP,
            WindowsPowerAction.LOCK,
            WindowsPowerAction.WAKE -> null
        }
    }

    /** Human-readable preview of what AeroPad will send to the Windows PC. */
    fun describeExecution(
        action: WindowsPowerAction,
        method: WindowsPowerMethod = WindowsPowerMethod.RUN_DIALOG,
        delaySeconds: Int = 0,
        forceCloseApps: Boolean = false,
        skipFastStartup: Boolean = false
    ): String {
        return when (action) {
            WindowsPowerAction.LOCK -> "Win + L"
            WindowsPowerAction.WAKE -> "HID System Wake + Space"
            WindowsPowerAction.SLEEP ->
                if (method == WindowsPowerMethod.WIN_X_MENU) "Win + X -> U -> S"
                else "HID System Sleep (0x82)"
            WindowsPowerAction.SHUTDOWN ->
                if (method == WindowsPowerMethod.WIN_X_MENU && delaySeconds == 0 && !forceCloseApps && !skipFastStartup)
                    "Win + X -> U -> U"
                else commandFor(action, delaySeconds, forceCloseApps, skipFastStartup).orEmpty()
            WindowsPowerAction.RESTART ->
                if (method == WindowsPowerMethod.WIN_X_MENU && delaySeconds == 0 && !forceCloseApps)
                    "Win + X -> U -> R"
                else commandFor(action, delaySeconds, forceCloseApps, skipFastStartup).orEmpty()
            WindowsPowerAction.HIBERNATE ->
                if (method == WindowsPowerMethod.WIN_X_MENU && !forceCloseApps)
                    "Win + X -> U -> H"
                else commandFor(action, delaySeconds, forceCloseApps, skipFastStartup).orEmpty()
            WindowsPowerAction.SIGN_OUT ->
                if (method == WindowsPowerMethod.WIN_X_MENU && !forceCloseApps)
                    "Win + X -> U -> I"
                else commandFor(action, delaySeconds, forceCloseApps, skipFastStartup).orEmpty()
            WindowsPowerAction.ADVANCED_BOOT,
            WindowsPowerAction.CANCEL_TIMER ->
                commandFor(action, delaySeconds, forceCloseApps, skipFastStartup).orEmpty()
        }
    }

    /**
     * Produces the ordered [PowerStep] list to dispatch over Bluetooth HID.
     */
    fun buildSequence(
        action: WindowsPowerAction,
        method: WindowsPowerMethod = WindowsPowerMethod.RUN_DIALOG,
        delaySeconds: Int = 0,
        forceCloseApps: Boolean = false,
        skipFastStartup: Boolean = false
    ): List<PowerStep> {
        return when (action) {
            WindowsPowerAction.LOCK -> listOf(
                PowerStep(HidAction.KeyTap(HidKeys.L, HidModifiers.LEFT_GUI))
            )
            WindowsPowerAction.WAKE -> listOf(
                PowerStep(HidAction.SystemTap(HidSystem.WAKE), delayAfterMs = 80L),
                PowerStep(HidAction.KeyTap(HidKeys.SPACE))
            )
            WindowsPowerAction.SLEEP -> {
                if (method == WindowsPowerMethod.WIN_X_MENU) {
                    winXPowerSequence(HidKeys.S)
                } else {
                    listOf(PowerStep(HidAction.SystemTap(HidSystem.SLEEP)))
                }
            }
            WindowsPowerAction.SHUTDOWN -> {
                if (method == WindowsPowerMethod.WIN_X_MENU && delaySeconds == 0 && !forceCloseApps && !skipFastStartup) {
                    winXPowerSequence(HidKeys.U)
                } else {
                    runDialogSequence(commandFor(action, delaySeconds, forceCloseApps, skipFastStartup)!!)
                }
            }
            WindowsPowerAction.RESTART -> {
                if (method == WindowsPowerMethod.WIN_X_MENU && delaySeconds == 0 && !forceCloseApps) {
                    winXPowerSequence(HidKeys.R)
                } else {
                    runDialogSequence(commandFor(action, delaySeconds, forceCloseApps, skipFastStartup)!!)
                }
            }
            WindowsPowerAction.HIBERNATE -> {
                if (method == WindowsPowerMethod.WIN_X_MENU && !forceCloseApps) {
                    winXPowerSequence(HidKeys.H)
                } else {
                    runDialogSequence(commandFor(action, delaySeconds, forceCloseApps, skipFastStartup)!!)
                }
            }
            WindowsPowerAction.SIGN_OUT -> {
                if (method == WindowsPowerMethod.WIN_X_MENU && !forceCloseApps) {
                    winXPowerSequence(HidKeys.I)
                } else {
                    runDialogSequence(commandFor(action, delaySeconds, forceCloseApps, skipFastStartup)!!)
                }
            }
            WindowsPowerAction.ADVANCED_BOOT,
            WindowsPowerAction.CANCEL_TIMER -> {
                runDialogSequence(commandFor(action, delaySeconds, forceCloseApps, skipFastStartup)!!)
            }
        }
    }

    /** Opens `Win + X` Power User Menu without choosing an option yet. */
    fun openWinXMenuSequence(): List<PowerStep> = listOf(
        PowerStep(HidAction.KeyTap(HidKeys.X, HidModifiers.LEFT_GUI))
    )

    /** Minimizes to Desktop (`Win + D`) and opens classic `Alt + F4` Shut Down Windows dialog. */
    fun openAltF4ShutdownDialogSequence(): List<PowerStep> = listOf(
        PowerStep(HidAction.KeyTap(HidKeys.D, HidModifiers.LEFT_GUI), delayAfterMs = 240L),
        PowerStep(HidAction.KeyTap(HidKeys.F4, HidModifiers.LEFT_ALT))
    )

    private fun runDialogSequence(command: String): List<PowerStep> = listOf(
        PowerStep(
            action = HidAction.KeyTap(HidKeys.R, HidModifiers.LEFT_GUI),
            delayAfterMs = RUN_OPEN_DELAY_MS
        ),
        PowerStep(
            action = HidAction.TypeText(command),
            delayAfterMs = RUN_SUBMIT_DELAY_MS
        ),
        PowerStep(
            action = HidAction.KeyTap(HidKeys.ENTER)
        )
    )

    private fun winXPowerSequence(acceleratorKey: Byte): List<PowerStep> = listOf(
        PowerStep(
            action = HidAction.KeyTap(HidKeys.X, HidModifiers.LEFT_GUI),
            delayAfterMs = WIN_X_OPEN_DELAY_MS
        ),
        PowerStep(
            action = HidAction.KeyTap(HidKeys.U),
            delayAfterMs = WIN_X_SUBMENU_DELAY_MS
        ),
        PowerStep(
            action = HidAction.KeyTap(acceleratorKey)
        )
    )
}
