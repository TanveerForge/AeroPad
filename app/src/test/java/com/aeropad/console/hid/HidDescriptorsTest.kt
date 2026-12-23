package com.aeropad.console.hid

import com.aeropad.console.model.HidDescriptorMode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Structural sanity checks on the Bluetooth HID report descriptors and builders.
 * Guards desktop/macOS compatibility, gamepad/extended modes, and boot-protocol payloads.
 */
class HidDescriptorsTest {

    private val combined = HidDescriptors.COMBINED

    private fun assertBalancedCollections(descriptor: ByteArray) {
        var open = 0
        var close = 0
        var index = 0
        while (index < descriptor.size) {
            val prefix = descriptor[index].toInt() and 0xFF
            if (prefix == 0xA1) open++
            if (prefix == 0xC0) close++
            val sizeCode = prefix and 3
            index += 1 + if (sizeCode == 3) 4 else sizeCode
        }
        assertEquals("Unbalanced HID collections", open, close)
    }

    private fun declaredReportIds(descriptor: ByteArray): Set<Int> {
        val ids = mutableSetOf<Int>()
        var index = 0
        while (index < descriptor.size) {
            val prefix = descriptor[index].toInt() and 0xFF
            val sizeCode = prefix and 3
            val payloadBytes = if (sizeCode == 3) 4 else sizeCode
            if (prefix == 0x85 && index + 1 < descriptor.size) {
                ids += descriptor[index + 1].toInt() and 0xFF
            }
            index += 1 + payloadBytes
        }
        return ids
    }

    @Test
    fun `descriptor is non-trivial`() {
        assertTrue("Descriptor suspiciously small", combined.size > 100)
    }

    @Test
    fun `collections are balanced across all descriptor profiles`() {
        assertBalancedCollections(HidDescriptors.DESKTOP)
        assertBalancedCollections(HidDescriptors.LEGACY)
        assertBalancedCollections(HidDescriptors.COMBINED)
    }

    @Test
    fun `desktop descriptor exposes only keyboard mouse consumer and system for macOS compatibility`() {
        val desktop = HidDescriptors.DESKTOP
        assertEquals(
            setOf(
                HidDescriptors.REPORT_ID_KEYBOARD,
                HidDescriptors.REPORT_ID_MOUSE,
                HidDescriptors.REPORT_ID_CONSUMER,
                HidDescriptors.REPORT_ID_SYSTEM
            ),
            declaredReportIds(desktop)
        )
        assertFalse(
            "Desktop descriptor must not declare Gamepad report ID",
            declaredReportIds(desktop).contains(HidDescriptors.REPORT_ID_GAMEPAD)
        )
        assertFalse(
            "Desktop descriptor must not declare Touch Digitizer report ID",
            declaredReportIds(desktop).contains(HidDescriptors.REPORT_ID_TOUCH)
        )
        assertEquals(desktop.toList(), HidDescriptors.forMode(HidDescriptorMode.DESKTOP).toList())
    }

    @Test
    fun `all six report ids are declared in combined mode`() {
        assertTrue(
            declaredReportIds(combined).containsAll(
                listOf(
                    HidDescriptors.REPORT_ID_KEYBOARD,
                    HidDescriptors.REPORT_ID_MOUSE,
                    HidDescriptors.REPORT_ID_CONSUMER,
                    HidDescriptors.REPORT_ID_SYSTEM,
                    HidDescriptors.REPORT_ID_GAMEPAD,
                    HidDescriptors.REPORT_ID_TOUCH
                )
            )
        )
        assertEquals(combined.toList(), HidDescriptors.forMode(HidDescriptorMode.EXTENDED).toList())
    }

    @Test
    fun `legacy descriptor declares the five classic report ids`() {
        val legacy = HidDescriptors.LEGACY
        assertEquals(setOf(1, 2, 3, 4, 5), declaredReportIds(legacy))
        assertTrue("legacy must be smaller than extended", legacy.size < combined.size)
        assertEquals(legacy.toList(), HidDescriptors.forMode(HidDescriptorMode.GAMEPAD).toList())
    }

    @Test
    fun `payload size constants match builders including boot mouse`() {
        assertEquals(HidDescriptors.SIZE_KEYBOARD, HidReportBuilder.keyboardRelease().size)
        assertEquals(HidDescriptors.SIZE_BOOT_MOUSE, HidReportBuilder.bootMouse().size)
        assertEquals(HidDescriptors.SIZE_MOUSE, HidReportBuilder.mouse().size)
        assertEquals(HidDescriptors.SIZE_CONSUMER, HidReportBuilder.consumerRelease().size)
        assertEquals(HidDescriptors.SIZE_SYSTEM, HidReportBuilder.systemRelease().size)
        assertEquals(HidDescriptors.SIZE_GAMEPAD, HidReportBuilder.gamepadNeutral().size)
        assertEquals(HidDescriptors.SIZE_TOUCH, HidReportBuilder.touch(false, 0, 0).size)

        val reportMouse = HidReportBuilder.mouse(buttons = 0x02, dx = 18, dy = -24, wheel = 5)
        assertArrayEquals(
            byteArrayOf(0x02, 18, -24),
            ReportPool.bootMouseFrom(reportMouse)
        )
    }

    @Test
    fun `default descriptor profile enables gamepad out of the box`() {
        val defaults = com.aeropad.console.model.AppSettings()
        assertEquals(HidDescriptorMode.GAMEPAD, defaults.effectiveDescriptorMode())
        assertTrue(
            declaredReportIds(HidDescriptors.forMode(defaults.effectiveDescriptorMode()))
                .contains(HidDescriptors.REPORT_ID_GAMEPAD)
        )
    }

    @Test
    fun `gamepad hat switch declares logical max 7 and null state 0x42 in both profiles`() {
        fun assertCompliantHatSwitch(descriptor: ByteArray) {
            var foundHat = false
            var logicalMax = -1
            var sawNullInput = false
            var index = 0
            while (index < descriptor.size) {
                val prefix = descriptor[index].toInt() and 0xFF
                val sizeCode = prefix and 3
                val payloadBytes = if (sizeCode == 3) 4 else sizeCode
                if (prefix == 0x09 && index + 1 < descriptor.size &&
                    (descriptor[index + 1].toInt() and 0xFF) == 0x39
                ) {
                    foundHat = true
                } else if (foundHat && !sawNullInput) {
                    if (prefix == 0x25 && index + 1 < descriptor.size) {
                        logicalMax = descriptor[index + 1].toInt() and 0xFF
                    } else if (prefix == 0x81 && index + 1 < descriptor.size) {
                        val flags = descriptor[index + 1].toInt() and 0xFF
                        assertEquals("Hat switch must set Null State bit (0x40)", 0x42, flags)
                        sawNullInput = true
                    }
                }
                index += 1 + payloadBytes
            }
            assertTrue("Hat switch usage (0x39) missing", foundHat)
            assertTrue("Hat switch Input item missing", sawNullInput)
            assertEquals("Hat switch Logical Maximum must be 7", 7, logicalMax)
        }

        assertCompliantHatSwitch(HidDescriptors.LEGACY)
        assertCompliantHatSwitch(HidDescriptors.COMBINED)
    }
}
