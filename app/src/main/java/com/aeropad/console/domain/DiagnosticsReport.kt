package com.aeropad.console.domain

import android.os.Build
import com.aeropad.console.BuildConfig
import com.aeropad.console.model.HidConnectionState
import com.aeropad.console.model.HidDescriptorMode

/**
 * Human-readable connection diagnostics for the share sheet.
 * Pure and unit-tested: every hardware/OS value is a parameter with a
 * guarded default, so the formatter runs on plain JVM tests too.
 */
object DiagnosticsReport {

    fun build(
        state: HidConnectionState,
        extended: Boolean,
        burst: DiagnosticBurst?,
        device: String = deviceInfo(),
        version: String = BuildConfig.VERSION_NAME,
        versionCode: Int = BuildConfig.VERSION_CODE,
        generatedAt: Long = System.currentTimeMillis(),
        transitions: List<String> = emptyList(),
        descriptorMode: HidDescriptorMode? = null,
        bootProtocol: Boolean = false
    ): String = buildString {
        appendLine("AeroPad Console diagnostics")
        appendLine("Generated: $generatedAt")
        appendLine("App: $version (versionCode $versionCode)")
        appendLine("Device: $device")
        appendLine("Link state: ${stateLabel(state)}")
        appendLine("Extended HID reports: ${if (extended) "on" else "off"}")
        val resolvedMode = descriptorMode
            ?: if (extended) HidDescriptorMode.EXTENDED else HidDescriptorMode.GAMEPAD
        appendLine(
            "HID profile: ${resolvedMode.label} | Protocol: ${if (bootProtocol) "Boot (3B mouse)" else "Report"}"
        )
        if (burst != null) {
            appendLine(
                "HID burst: attempted=${burst.attempted} failed=${burst.failed} " +
                    "mean=${burst.meanUs}us max=${burst.maxUs}us " +
                    "elapsed=${burst.elapsedMs}ms complete=${burst.complete}"
            )
        } else {
            appendLine("HID burst: unavailable (no live measurement)")
        }
        if (transitions.isNotEmpty()) {
            appendLine("Recent state transitions:")
            transitions.takeLast(10).forEach { appendLine("  $it") }
        }
    }

    private fun stateLabel(state: HidConnectionState): String = when (state) {
        is HidConnectionState.Connected -> "Connected to ${state.device.name}"
        is HidConnectionState.Connecting -> "Connecting to ${state.device.name}"
        is HidConnectionState.Error -> "Error: ${state.message}"
        is HidConnectionState.HidUnsupported -> "HID unsupported: ${state.reason}"
        else -> state::class.simpleName ?: "Unknown"
    }

    private fun deviceInfo(): String = runCatching {
        "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.SDK_INT})"
    }.getOrDefault("unknown device")
}
