package com.aeropad.console.domain

import com.aeropad.console.model.HidAction
import com.aeropad.console.model.HidConnectionState
import com.aeropad.console.model.HidDescriptorMode
import com.aeropad.console.model.RemoteDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class DiagnosticBurst(
    val attempted: Int,
    val failed: Int,
    val meanUs: Long,
    val maxUs: Long,
    val elapsedMs: Long,
    val complete: Boolean
)

interface HidRuntime : HidController {
    val health: ConnectionHealthTracker
    val reconnectStatus: StateFlow<Pair<Int, Int>?>
    val reconnectNextAtMs: StateFlow<Long?>

    fun isExtendedDescriptorActive(): Boolean

    fun activeDescriptorMode(): HidDescriptorMode =
        if (isExtendedDescriptorActive()) HidDescriptorMode.EXTENDED else HidDescriptorMode.GAMEPAD

    fun isBootProtocolActive(): Boolean = false

    /** Neutral mouse probes measured individually on the actual HID dispatcher. */
    suspend fun diagnosticBurst(): DiagnosticBurst? = null

    /** Recent state transitions for the diagnostic export (empty when unavailable). */
    fun recentStateTransitions(): List<String> = emptyList()
}

/**
 * Browsing, local previews, and layout authoring remain usable on older Android.
 * No platform HID class is loaded and no connection can be reported as successful.
 */
class UnsupportedAndroidRuntime : HidRuntime {
    private val unsupported = HidConnectionState.HidUnsupported(
        "Wireless input needs Android 10 or later with Bluetooth HID Device support. " +
            "Layout editing and offline previews are available on this phone."
    )
    override val state: StateFlow<HidConnectionState> = MutableStateFlow(unsupported)
    override val health = ConnectionHealthTracker()
    override val reconnectStatus: StateFlow<Pair<Int, Int>?> = MutableStateFlow(null)
    override val reconnectNextAtMs: StateFlow<Long?> = MutableStateFlow(null)

    override fun isExtendedDescriptorActive(): Boolean = false
    override fun bondedDevices(): List<RemoteDevice> = emptyList()
    override fun start() = Unit
    override fun stop() = Unit
    override fun connectTo(address: String) = Unit
    override fun disconnect() = Unit
    override fun send(action: HidAction) = Unit
}
