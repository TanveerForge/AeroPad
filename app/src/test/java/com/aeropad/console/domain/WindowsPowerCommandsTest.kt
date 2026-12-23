package com.aeropad.console.domain

import com.aeropad.console.model.HidAction
import com.aeropad.console.model.HidKeys
import com.aeropad.console.model.HidModifiers
import com.aeropad.console.model.HidSystem
import com.aeropad.console.ui.navigation.Routes
import com.aeropad.console.ui.studio.findControls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowsPowerCommandsTest {

    @Test
    fun `shutdown and restart commands honor delay force and cold shutdown flags`() {
        assertEquals(
            "shutdown /s /t 0",
            WindowsPowerCommands.commandFor(WindowsPowerAction.SHUTDOWN)
        )
        assertEquals(
            "shutdown /s /full /f /t 0",
            WindowsPowerCommands.commandFor(
                WindowsPowerAction.SHUTDOWN,
                delaySeconds = 0,
                forceCloseApps = true,
                skipFastStartup = true
            )
        )
        assertEquals(
            "shutdown /r /t 900",
            WindowsPowerCommands.commandFor(
                WindowsPowerAction.RESTART,
                delaySeconds = 900,
                forceCloseApps = true
            )
        )
    }

    @Test
    fun `hibernate sign out and cancel timer never emit invalid timeout flag`() {
        val hibernate = WindowsPowerCommands.commandFor(
            WindowsPowerAction.HIBERNATE,
            delaySeconds = 600
        )!!
        assertEquals("shutdown /h", hibernate)
        assertTrue(!hibernate.contains("/t"))

        assertEquals(
            "shutdown /h /f",
            WindowsPowerCommands.commandFor(WindowsPowerAction.HIBERNATE, forceCloseApps = true)
        )
        assertEquals("shutdown /l", WindowsPowerCommands.commandFor(WindowsPowerAction.SIGN_OUT))
        assertEquals("shutdown /a", WindowsPowerCommands.commandFor(WindowsPowerAction.CANCEL_TIMER))
        assertNull(WindowsPowerCommands.commandFor(WindowsPowerAction.SLEEP))
        assertNull(WindowsPowerCommands.commandFor(WindowsPowerAction.LOCK))
    }

    @Test
    fun `run dialog sequence opens Win+R types command and hits Enter`() {
        val steps = WindowsPowerCommands.buildSequence(
            action = WindowsPowerAction.RESTART,
            method = WindowsPowerMethod.RUN_DIALOG,
            delaySeconds = 0
        )
        assertEquals(3, steps.size)
        assertEquals(HidAction.KeyTap(HidKeys.R, HidModifiers.LEFT_GUI), steps[0].action)
        assertTrue(steps[0].delayAfterMs >= 250L)
        assertEquals(HidAction.TypeText("shutdown /r /t 0"), steps[1].action)
        assertEquals(HidAction.KeyTap(HidKeys.ENTER), steps[2].action)
    }

    @Test
    fun `win x menu sequence dispatches Win+X then U then accelerator key`() {
        val hibernateSteps = WindowsPowerCommands.buildSequence(
            action = WindowsPowerAction.HIBERNATE,
            method = WindowsPowerMethod.WIN_X_MENU
        )
        assertEquals(
            listOf(
                HidAction.KeyTap(HidKeys.X, HidModifiers.LEFT_GUI),
                HidAction.KeyTap(HidKeys.U),
                HidAction.KeyTap(HidKeys.H)
            ),
            hibernateSteps.map { it.action }
        )

        val sleepDirect = WindowsPowerCommands.buildSequence(
            action = WindowsPowerAction.SLEEP,
            method = WindowsPowerMethod.RUN_DIALOG
        )
        assertEquals(listOf(HidAction.SystemTap(HidSystem.SLEEP)), sleepDirect.map { it.action })
    }

    @Test
    fun `windows power menu is discoverable in control catalog search`() {
        val hibernateMatches = findControls("hibernate windows")
        assertTrue(hibernateMatches.any { it.route == Routes.WINDOWS_POWER })
        val shutdownMatches = findControls("shutdown restart", "Desktop")
        assertEquals(Routes.WINDOWS_POWER, shutdownMatches.first().route)
    }
}
