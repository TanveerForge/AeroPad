package com.aeropad.console.domain

import com.aeropad.console.model.HidConnectionState
import com.aeropad.console.model.RemoteDevice
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsReportTest {

    @Test
    fun `connected report carries host, burst and extended flag`() {
        val state = HidConnectionState.Connected(
            RemoteDevice(address = "AA:BB:CC:DD:EE:FF", name = "Living-Room-PC", isPaired = true)
        )
        val burst = DiagnosticBurst(attempted = 40, failed = 0, meanUs = 180, maxUs = 640, elapsedMs = 1200, complete = true)
        val text = DiagnosticsReport.build(
            state = state, extended = true, burst = burst,
            device = "TestPhone (Android 35)", version = "1.0.2", versionCode = 3, generatedAt = 1234L,
        )
        assertTrue(text.contains("Connected to Living-Room-PC"))
        assertTrue(text.contains("Extended HID reports: on"))
        assertTrue(text.contains("attempted=40 failed=0"))
        assertTrue(text.contains("mean=180us max=640us"))
        assertTrue(text.contains("complete=true"))
        assertTrue(text.contains("Device: TestPhone (Android 35)"))
        assertTrue(text.contains("App: 1.0.2 (versionCode 3)"))
    }

    @Test
    fun `error state and missing burst stay readable for field reports`() {
        val text = DiagnosticsReport.build(
            state = HidConnectionState.Error("link dropped"),
            extended = false, burst = null,
            device = "d", generatedAt = 1L,
        )
        assertTrue(text.contains("App: 1.0.2 (versionCode 3)"))
        assertTrue(text.contains("Error: link dropped"))
        assertTrue(text.contains("Extended HID reports: off"))
        assertTrue(text.contains("HID burst: unavailable"))
    }
}
