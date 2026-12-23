package com.aeropad.console.hid

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppQosSettings
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Process
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.aeropad.console.data.history.ConnectionHistoryStore
import com.aeropad.console.diagnostics.Timber
import com.aeropad.console.domain.BoardInput
import com.aeropad.console.domain.ConnectionHealthTracker
import com.aeropad.console.domain.DiagnosticBurst
import com.aeropad.console.domain.FlapGuard
import com.aeropad.console.domain.GamepadKeyboardBridge
import com.aeropad.console.domain.HidRuntime
import com.aeropad.console.domain.HostAttempt
import com.aeropad.console.domain.ReconnectDecision
import com.aeropad.console.domain.ReconnectPolicy
import com.aeropad.console.domain.SettingsStore
import com.aeropad.console.model.HidAction
import com.aeropad.console.model.HidConnectionState
import com.aeropad.console.model.HidDescriptorMode
import com.aeropad.console.model.HidModifiers
import com.aeropad.console.model.MouseButton
import com.aeropad.console.model.PowerProfile
import com.aeropad.console.model.RemoteDevice
import com.aeropad.console.model.TouchContact
import com.aeropad.console.permission.PermissionManager
import java.util.concurrent.Executors
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Registers this phone as a Bluetooth HID Device and dispatches input reports
 * to the connected host on a dedicated high-priority single-thread executor.
 *
 * Host-compatibility guarantees:
 *  - Default [HidDescriptorMode.DESKTOP] registers Keyboard + Mouse + Consumer +
 *    System only (no Gamepad or Touch Digitizer collections) so macOS
 *    `AppleUserHIDEventDriver` dispatches relative pointer/trackpad events reliably.
 *  - Honors host `SET_PROTOCOL` requests (`PROTOCOL_BOOT_MODE` vs `PROTOCOL_REPORT_MODE`),
 *    switching Mouse Report ID 2 between 3-byte Boot Mouse (`[buttons, dx, dy]`) and
 *    4/5-byte Report Mouse so macOS boot-protocol sessions move the cursor cleanly.
 *  - Supplies 11.25 ms best-effort outbound QoS settings with automatic null-QoS
 *    fallback for vendor ROM compatibility.
 */
@SuppressLint("MissingPermission") // Guarded via PermissionManager before framework calls.
class HidEngine constructor(
    private val context: Context,
    private val permissionManager: PermissionManager,
    private val history: ConnectionHistoryStore,
    private val settingsStore: SettingsStore
) : HidRuntime {

    private companion object {
        const val SDP_NAME = "AeroPad"
        const val SDP_DESCRIPTION_DESKTOP = "Keyboard, mouse and media remote"
        const val SDP_DESCRIPTION_FULL = "Keyboard, mouse, media and gamepad remote"
        const val SDP_PROVIDER = "AeroPad"

        /** HID subclass: 0xC0 = combo keyboard + pointing device. */
        const val SUBCLASS_COMBO: Byte = 0xC0.toByte()

        /** Outbound L2CAP QoS tuned for ~89 Hz (11.25 ms) low-latency HID reports. */
        const val QOS_TOKEN_RATE = 800
        const val QOS_TOKEN_BUCKET_SIZE = 9
        const val QOS_PEAK_BANDWIDTH = 0
        const val QOS_LATENCY_US = 11_250

        const val RECONNECT_MAX_ATTEMPTS = 4
        const val CONNECT_RESULT_WAIT_MS = 3_000L
        const val CONNECT_TIMEOUT_MS = 15_000L
        const val CONNECT_DEBOUNCE_MS = 3_000L
        const val KEEPALIVE_MS = 4_000L
    }

    @Volatile
    private var worker: Thread? = null

    private val hidExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(
            {
                worker = Thread.currentThread()
                runCatching {
                    Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
                }
                runnable.run()
            },
            "AeroPad-HID"
        ).apply {
            priority = Thread.MAX_PRIORITY
        }
    }

    private val hidDispatcher = hidExecutor.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + hidDispatcher)

    private val bluetoothAdapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private var hidDevice: BluetoothHidDevice? = null

    @Volatile
    private var connectedDevice: BluetoothDevice? = null

    @Volatile
    private var inputSession = Any()

    private val keyboardLane = Mutex()
    private val consumerLane = Mutex()
    private val clickLane = Mutex()

    @Volatile
    private var heldBoard = HidAction.KeyboardFrame()
    private var macroBoard = HidAction.KeyboardFrame()

    @Volatile
    private var keyboardLeds: Byte = 0

    @Volatile
    private var protocolMode: Byte = BluetoothHidDevice.PROTOCOL_REPORT_MODE

    @Volatile
    private var protocolDeviceAddress: String? = null

    private val attempt = HostAttempt(SystemClock::elapsedRealtime)
    private val lastLink by lazy {
        context.getSharedPreferences("aeropad_last_link", Context.MODE_PRIVATE)
    }

    private var retryTarget: BluetoothDevice? = null
    private var bootWatchdog: Job? = null
    private var pendingRegistration = false
    private var proxyRound = 0L
    private var registrationRound = 0L
    private var desiredMode: HidDescriptorMode = HidDescriptorMode.GAMEPAD
    private var activeMode: HidDescriptorMode = HidDescriptorMode.GAMEPAD
    private var switchingDescriptor = false
    private var restJob: Job? = null
    private var pendingConnect: BluetoothDevice? = null
    private var appRegistered = false
    private var proxyRequested = false

    @Volatile
    private var userInitiatedDisconnect = false

    private var reconnectAttempts = 0
    private val reconnectPolicy = ReconnectPolicy()
    private val flapGuard = FlapGuard()
    private var reconnectJob: Job? = null
    private var lastHostDevice: BluetoothDevice? = null
    private var stopped = false
    private var btReceiverRegistered = false
    private var connectWatchdog: Job? = null
    private var connectingSinceMs = 0L
    private var connectedAtMs = 0L
    private var keepAlive: Job? = null

    private val mouseButtons = MouseButtonTracker()
    private var keyTapDelayMs: Long = 12L
    private var keepAliveIntervalMs: Long = KEEPALIVE_MS
    private val transitionLog = ArrayDeque<String>()

    private fun onWorker(block: () -> Unit) {
        if (Thread.currentThread() === worker) {
            block()
        } else {
            scope.launch { block() }
        }
    }

    init {
        scope.launch {
            settingsStore.appSettings.collect { settings ->
                val nextMode = settings.effectiveDescriptorMode()
                val changed = nextMode != desiredMode
                desiredMode = nextMode
                keepAliveIntervalMs = when (settings.powerProfile) {
                    PowerProfile.PERFORMANCE -> 3_000L
                    PowerProfile.BALANCED -> 4_000L
                    PowerProfile.BATTERY_SAVER -> 8_000L
                }
                if (changed && appRegistered && !switchingDescriptor) {
                    changeDescriptor()
                }
            }
        }
        scope.launch {
            settingsStore.keyboardSettings.collect { keyboard ->
                keyTapDelayMs = keyboard.sanitized().keyTapDelayMs.toLong()
            }
        }
    }

    private val _state = MutableStateFlow<HidConnectionState>(HidConnectionState.Idle)
    override val state: StateFlow<HidConnectionState> = _state.asStateFlow()

    private fun recordTransition(label: String) {
        synchronized(transitionLog) {
            transitionLog.addLast("${System.currentTimeMillis() % 100000}ms: $label")
            while (transitionLog.size > 20) {
                transitionLog.removeFirst()
            }
        }
    }

    private fun updateState(next: HidConnectionState) {
        if (_state.value != next) {
            val label = when (next) {
                is HidConnectionState.Connected -> "Connected(${next.device.name})"
                is HidConnectionState.Connecting -> "Connecting(${next.device.name})"
                is HidConnectionState.HidUnsupported -> "HidUnsupported(${next.reason})"
                is HidConnectionState.Error -> "Error(${next.message})"
                else -> next::class.simpleName ?: "Unknown"
            }
            recordTransition(label)
        }
        _state.value = next
    }

    override fun recentStateTransitions(): List<String> =
        synchronized(transitionLog) { transitionLog.toList() }

    override fun isExtendedDescriptorActive(): Boolean =
        activeMode == HidDescriptorMode.EXTENDED

    override fun activeDescriptorMode(): HidDescriptorMode = activeMode

    override fun isBootProtocolActive(): Boolean =
        protocolMode == BluetoothHidDevice.PROTOCOL_BOOT_MODE

    override val health = ConnectionHealthTracker()

    private val _reconnectStatus = MutableStateFlow<Pair<Int, Int>?>(null)
    override val reconnectStatus: StateFlow<Pair<Int, Int>?> = _reconnectStatus.asStateFlow()

    private val _reconnectNextAtMs = MutableStateFlow<Long?>(null)
    override val reconnectNextAtMs: StateFlow<Long?> = _reconnectNextAtMs.asStateFlow()

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    override fun start() = onWorker { startEngine() }

    private fun startEngine() {
        stopped = false
        ensureBtStateReceiver()
        when {
            !permissionManager.hasAllBluetoothPermissions() -> {
                updateState(HidConnectionState.PermissionMissing)
                Timber.w("HidEngine.start: missing Bluetooth permissions")
                return
            }
            bluetoothAdapter == null -> {
                updateState(HidConnectionState.HidUnsupported("This device has no Bluetooth adapter."))
                return
            }
            !safeIsEnabled() -> {
                updateState(HidConnectionState.BluetoothDisabled)
                return
            }
        }
        if (hidDevice != null && appRegistered) {
            Timber.d("HidEngine.start: already registered")
            return
        }
        if (proxyRequested || pendingRegistration || switchingDescriptor) {
            return
        }
        if (hidDevice != null) {
            registerApp()
            return
        }
        updateState(HidConnectionState.Initializing)
        proxyRequested = try {
            bluetoothAdapter?.getProfileProxy(
                context,
                serviceListener(++proxyRound),
                BluetoothProfile.HID_DEVICE
            ) == true
        } catch (t: Throwable) {
            Timber.e(t, "getProfileProxy failed")
            false
        }
        if (!proxyRequested) {
            updateState(
                HidConnectionState.HidUnsupported(
                    "Android refused the HID Device profile on this phone."
                )
            )
        } else {
            armBootTimeout()
        }
    }

    private fun armBootTimeout() {
        bootWatchdog?.cancel()
        bootWatchdog = scope.launch {
            delay(12_000L)
            if (stopped || !(proxyRequested || pendingRegistration || switchingDescriptor)) {
                return@launch
            }
            proxyRound++
            registrationRound++
            proxyRequested = false
            pendingRegistration = false
            switchingDescriptor = false
            appRegistered = false
            val oldProxy = hidDevice
            hidDevice = null
            if (oldProxy != null) {
                runCatching { oldProxy.unregisterApp() }
                runCatching {
                    bluetoothAdapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, oldProxy)
                }
            }
            updateState(
                HidConnectionState.Error(
                    "Bluetooth setup timed out. Keep Bluetooth on and tap Try again."
                )
            )
        }
    }

    override fun stop() = onWorker { stopEngine() }

    private fun stopEngine() {
        stopped = true
        bootWatchdog?.cancel()
        restJob?.cancel()
        pendingRegistration = false
        switchingDescriptor = false
        proxyRound++
        registrationRound++
        attempt.clear()
        retryTarget = null
        _reconnectStatus.value = null
        _reconnectNextAtMs.value = null
        if (connectedDevice != null) {
            history.onDisconnected("BLUETOOTH", "session ended")
        }
        userInitiatedDisconnect = true
        reconnectJob?.cancel()
        reconnectJob = null
        connectWatchdog?.cancel()
        keepAlive?.cancel()
        resetProtocolMode()
        resetInputs()
        if (btReceiverRegistered) {
            runCatching { context.unregisterReceiver(btStateReceiver) }
                .onFailure { Timber.w(it, "unregisterReceiver failed") }
            btReceiverRegistered = false
        }
        runCatching {
            hidDevice?.let { hd -> connectedDevice?.let { hd.disconnect(it) } }
        }.onFailure { Timber.w(it, "disconnect during stop failed") }
        runCatching { hidDevice?.unregisterApp() }
            .onFailure { Timber.w(it, "unregisterApp failed") }
        runCatching {
            bluetoothAdapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, hidDevice)
        }.onFailure { Timber.w(it, "closeProfileProxy failed") }
        hidDevice = null
        connectedDevice = null
        pendingConnect = null
        appRegistered = false
        proxyRequested = false
        updateState(HidConnectionState.Idle)
        Timber.i("HidEngine stopped")
    }

    // ------------------------------------------------------------------
    // Connection control
    // ------------------------------------------------------------------

    private fun connect(device: BluetoothDevice) {
        if (connectedDevice == device && state.value.isConnected) {
            return
        }
        if (attempt.target == device.address && state.value is HidConnectionState.Connecting) {
            return
        }
        reconnectJob?.cancel()
        reconnectJob = null
        restJob?.cancel()
        connectWatchdog?.cancel()
        _reconnectStatus.value = null
        _reconnectNextAtMs.value = null
        reconnectAttempts = 0
        flapGuard.forgive()
        userInitiatedDisconnect = false

        val oldTarget = attempt.target
        pendingConnect = null
        attempt.choose(device.address)
        retryTarget = device
        if (oldTarget != null && oldTarget != device.address) {
            runCatching {
                bluetoothAdapter?.getRemoteDevice(oldTarget)?.let { hidDevice?.disconnect(it) }
            }
        }
        val oldConnected = connectedDevice
        if (oldConnected != null && oldConnected != device) {
            pendingConnect = device
            attempt.retire(oldConnected.address)
            resetProtocolMode()
            resetInputs()
            updateState(HidConnectionState.Connecting(device.toRemote()))
            val disconnecting = runCatching {
                hidDevice?.disconnect(oldConnected) == true
            }.getOrDefault(false)
            if (!disconnecting) {
                pendingConnect = null
                attempt.clear()
                updateState(HidConnectionState.Connected(oldConnected.toRemote()))
                return
            }
            connectWatchdog = scope.launch {
                delay(CONNECT_TIMEOUT_MS)
                if (connectedDevice == oldConnected && pendingConnect == device) {
                    pendingConnect = null
                    attempt.clear()
                    updateState(
                        HidConnectionState.Error(
                            "Could not switch hosts. Disconnect the current host, then try again."
                        )
                    )
                }
            }
            return
        }
        autoConnect(device)
    }

    private fun autoConnect(device: BluetoothDevice) {
        userInitiatedDisconnect = false
        val now = System.currentTimeMillis()
        val currentState = _state.value
        if (currentState is HidConnectionState.Connecting &&
            currentState.device.address == device.address &&
            now - connectingSinceMs < CONNECT_DEBOUNCE_MS
        ) {
            Timber.d("connect(%s) debounced", device.address)
            return
        }
        if (connectedDevice == device) {
            attempt.established(device.address)
            retryTarget = null
            updateState(HidConnectionState.Connected(device.toRemote()))
            return
        }
        val hd = hidDevice
        if (hd == null || !appRegistered) {
            Timber.d("connect: engine not ready, queueing %s", device.address)
            pendingConnect = device
            start()
            return
        }
        attempt.choose(device.address)
        connectingSinceMs = now
        updateState(HidConnectionState.Connecting(device.toRemote()))
        val started = runCatching { hd.connect(device) }
            .onFailure { Timber.e(it, "connect() threw") }
            .getOrDefault(false)
        if (!started) {
            attempt.cancel()
            retryTarget = device
            updateState(
                HidConnectionState.Error("Could not start connection to ${device.safeName()}.")
            )
            return
        }
        connectWatchdog?.cancel()
        connectWatchdog = scope.launch {
            delay(CONNECT_TIMEOUT_MS)
            if (connectedDevice == null && _state.value is HidConnectionState.Connecting) {
                Timber.w("Host connection timed out")
                attempt.cancel()
                retryTarget = device
                runCatching { hd.disconnect(device) }
                _reconnectStatus.value = null
                updateState(
                    HidConnectionState.Error(
                        "Connection to ${device.safeName()} timed out. " +
                            "Make sure the host is paired and awake, then try again."
                    )
                )
            }
        }
    }

    override fun connectTo(address: String) = onWorker { connectAddress(address) }

    private fun connectAddress(address: String) {
        val device = runCatching { bluetoothAdapter?.getRemoteDevice(address) }
            .onFailure { Timber.e(it, "getRemoteDevice(%s) failed", address) }
            .getOrNull()
        if (device == null) {
            updateState(HidConnectionState.Error("Device $address not found."))
            return
        }
        connect(device)
    }

    override fun lastPairedAddress(): String? =
        runCatching { lastLink.getString("confirmed_host", null) }.getOrNull()

    override fun forgetReconnectShortcut() = onWorker {
        lastLink.edit { remove("confirmed_host") }
        lastHostDevice = null
        retryTarget = null
    }

    override fun reconnectLast() = onWorker {
        val target = lastPairedAddress()?.let(::bondedDeviceByAddress)
        if (target != null) {
            connect(target)
        } else if (permissionManager.hasAllBluetoothPermissions()) {
            updateState(
                HidConnectionState.Error(
                    "No previous paired host is available. Open Paired devices or start a new pairing."
                )
            )
        }
    }

    override fun disconnect() = onWorker {
        userInitiatedDisconnect = true
        val active = connectedDevice
        val pending = attempt.target?.let {
            runCatching { bluetoothAdapter?.getRemoteDevice(it) }.getOrNull()
        }
        attempt.cancel(active?.address)
        pendingConnect = null
        retryTarget = null
        reconnectJob?.cancel()
        reconnectJob = null
        restJob?.cancel()
        connectWatchdog?.cancel()
        keepAlive?.cancel()
        _reconnectStatus.value = null
        _reconnectNextAtMs.value = null
        resetProtocolMode()
        resetInputs()
        listOfNotNull(active, pending).distinct().forEach { device ->
            runCatching { hidDevice?.disconnect(device) }
        }
        if (active == null) {
            updateState(HidConnectionState.Idle)
        }
    }

    override fun bondedDevices(): List<RemoteDevice> =
        runCatching {
            bluetoothAdapter?.bondedDevices.orEmpty().map { it.toRemote() }
        }.getOrDefault(emptyList())

    fun bondedDeviceByAddress(address: String): BluetoothDevice? =
        runCatching {
            bluetoothAdapter?.bondedDevices.orEmpty().firstOrNull { it.address == address }
        }.getOrNull()

    // ------------------------------------------------------------------
    // Action dispatch
    // ------------------------------------------------------------------

    override fun playbackSession(): Any? =
        inputSession.takeIf {
            !userInitiatedDisconnect && connectedDevice != null && state.value.isConnected
        }

    override fun send(action: HidAction) {
        val session = playbackSession() ?: return
        scope.launch { deliver(action, session, playback = false) }
    }

    override suspend fun playAction(action: HidAction, session: Any): Boolean =
        withContext(hidDispatcher) { deliver(action, session, playback = true) }

    private suspend fun deliver(action: HidAction, session: Any, playback: Boolean): Boolean {
        if (session !== playbackSession()) {
            return false
        }
        val extended = activeMode == HidDescriptorMode.EXTENDED
        val lane = when (action) {
            is HidAction.KeyTap,
            is HidAction.KeyDown,
            HidAction.KeyRelease,
            is HidAction.KeyboardFrame,
            is HidAction.TypeText -> keyboardLane
            is HidAction.GamepadUpdate ->
                if (activeMode == HidDescriptorMode.DESKTOP || isBootProtocolActive()) keyboardLane else null
            is HidAction.MouseScroll -> if (!extended && action.horizontal != 0) keyboardLane else null
            is HidAction.MediaTap -> consumerLane
            is HidAction.MouseClick,
            is HidAction.MouseDoubleClick -> clickLane
            else -> null
        }
        if (lane == null) {
            executeAction(action, session, playback)
        } else {
            lane.withLock {
                if (session === playbackSession()) {
                    executeAction(action, session, playback)
                }
            }
        }
        return session === playbackSession()
    }

    private fun resetProtocolMode() {
        protocolMode = BluetoothHidDevice.PROTOCOL_REPORT_MODE
        protocolDeviceAddress = null
    }

    private fun resetInputs() {
        inputSession = Any()
        heldBoard = HidAction.KeyboardFrame()
        macroBoard = HidAction.KeyboardFrame()
        keyboardLeds = 0
        mouseButtons.clear()
    }

    private fun keyReport(
        extraMods: Byte = 0,
        extraKey: Byte = 0,
        matchPrintedCase: Boolean = false
    ): ByteArray {
        val board = heldBoard
        val combined = if (macroBoard.keys.isEmpty()) board.keys else board.keys + macroBoard.keys
        val keys = (if (extraKey == 0.toByte()) combined else combined + extraKey)
            .distinct()
            .take(6)
        val mask = (board.modifiers.toInt() or macroBoard.modifiers.toInt() or extraMods.toInt()).toByte()
        val compensate = if (extraKey == 0.toByte()) board.matchPrintedCase else matchPrintedCase
        val capsLockOn = (keyboardLeds.toInt() and 2) != 0
        val mods = if (compensate) {
            BoardInput.forHost(keys.lastOrNull() ?: 0, mask, capsLockOn)
        } else {
            mask
        }
        return HidReportBuilder.keyboard(mods, keys)
    }

    private suspend fun executeAction(action: HidAction, session: Any, playback: Boolean) {
        fun sendSessionReport(id: Int, data: ByteArray): Boolean =
            session === inputSession && report(id, data)

        suspend fun pulse(button: MouseButton) {
            if (session !== inputSession) return
            sendSessionReport(
                HidDescriptors.REPORT_ID_MOUSE,
                HidReportBuilder.mouse(mouseButtons.beginTap(button))
            )
            try {
                delay(keyTapDelayMs)
            } finally {
                if (session === inputSession) {
                    sendSessionReport(
                        HidDescriptors.REPORT_ID_MOUSE,
                        HidReportBuilder.mouse(mouseButtons.endTap(button))
                    )
                }
            }
        }

        try {
            when (action) {
                is HidAction.KeyTap -> {
                    sendSessionReport(
                        HidDescriptors.REPORT_ID_KEYBOARD,
                        keyReport(action.modifiers, action.key, action.matchPrintedCase)
                    )
                    try {
                        delay(keyTapDelayMs)
                    } finally {
                        sendSessionReport(HidDescriptors.REPORT_ID_KEYBOARD, keyReport())
                    }
                }

                is HidAction.KeyDown -> {
                    val keys = listOf(action.key).filter { it != 0.toByte() }
                    val frame = HidAction.KeyboardFrame(action.modifiers, keys)
                    if (playback) {
                        macroBoard = frame
                    } else {
                        heldBoard = frame
                    }
                    sendSessionReport(HidDescriptors.REPORT_ID_KEYBOARD, keyReport())
                }

                HidAction.KeyRelease -> {
                    if (playback) {
                        macroBoard = HidAction.KeyboardFrame()
                    } else {
                        heldBoard = HidAction.KeyboardFrame()
                    }
                    sendSessionReport(HidDescriptors.REPORT_ID_KEYBOARD, keyReport())
                }

                is HidAction.KeyboardFrame -> {
                    heldBoard = action.copy(
                        keys = action.keys.filter { it != 0.toByte() }.distinct().take(6)
                    )
                    sendSessionReport(HidDescriptors.REPORT_ID_KEYBOARD, keyReport())
                }

                is HidAction.TypeText -> typeText(action.text, session)

                is HidAction.MouseMove -> {
                    val submitTime = SystemClock.uptimeMillis()
                    var sent = false
                    HidReportBuilder.relativeSteps(action.dx, action.dy) { stepX, stepY ->
                        val ok = sendSessionReport(
                            HidDescriptors.REPORT_ID_MOUSE,
                            ReportPool.mouseInto(mouseButtons.currentByte, stepX, stepY, 0)
                        )
                        if (ok) sent = true
                    }
                    if (sent) {
                        action.touchUptimeMs?.let { touchTime ->
                            health.onTouchSubmitted(touchTime, submitTime)
                        }
                    }
                }

                is HidAction.MouseClick -> pulse(action.button)

                is HidAction.MouseDoubleClick -> {
                    pulse(action.button)
                    delay(30L)
                    pulse(action.button)
                }

                is HidAction.MouseDown -> {
                    sendSessionReport(
                        HidDescriptors.REPORT_ID_MOUSE,
                        HidReportBuilder.mouse(buttons = mouseButtons.onDown(action.button))
                    )
                }

                is HidAction.MouseUp -> {
                    sendSessionReport(
                        HidDescriptors.REPORT_ID_MOUSE,
                        HidReportBuilder.mouse(buttons = mouseButtons.onUp(action.button))
                    )
                }

                is HidAction.MouseScroll -> {
                    if (isBootProtocolActive()) {
                        // Bluetooth HID Boot Mouse protocol is a fixed 3-byte [buttons, dx, dy]
                        // packet with no wheel field; emitting wheel frames would misalign bytes.
                        return
                    }
                    val base = ReportPool.mouseInto(mouseButtons.currentByte, 0, 0, action.amount)
                    if (activeMode == HidDescriptorMode.EXTENDED) {
                        sendSessionReport(
                            HidDescriptors.REPORT_ID_MOUSE,
                            ReportPool.withPan(base, action.horizontal)
                        )
                    } else {
                        if (action.amount != 0) {
                            sendSessionReport(HidDescriptors.REPORT_ID_MOUSE, base)
                        }
                        if (action.horizontal != 0) {
                            sendSessionReport(
                                HidDescriptors.REPORT_ID_KEYBOARD,
                                keyReport(HidModifiers.LEFT_SHIFT)
                            )
                            sendSessionReport(
                                HidDescriptors.REPORT_ID_MOUSE,
                                ReportPool.mouseInto(mouseButtons.currentByte, 0, 0, -action.horizontal)
                            )
                            sendSessionReport(HidDescriptors.REPORT_ID_KEYBOARD, keyReport())
                        }
                    }
                }

                is HidAction.MouseDrag -> {
                    sendSessionReport(
                        HidDescriptors.REPORT_ID_MOUSE,
                        HidReportBuilder.mouse(
                            buttons = mouseButtons.withTransientPress(action.button),
                            dx = action.dx,
                            dy = action.dy
                        )
                    )
                }

                is HidAction.MediaTap -> {
                    if (isBootProtocolActive()) return
                    sendSessionReport(
                        HidDescriptors.REPORT_ID_CONSUMER,
                        HidReportBuilder.consumer(action.usage)
                    )
                    try {
                        delay(keyTapDelayMs)
                    } finally {
                        sendSessionReport(
                            HidDescriptors.REPORT_ID_CONSUMER,
                            HidReportBuilder.consumerRelease()
                        )
                    }
                }

                is HidAction.SystemTap -> {
                    if (isBootProtocolActive()) return
                    sendSessionReport(
                        HidDescriptors.REPORT_ID_SYSTEM,
                        HidReportBuilder.system(action.bits)
                    )
                    try {
                        delay(keyTapDelayMs)
                    } finally {
                        sendSessionReport(
                            HidDescriptors.REPORT_ID_SYSTEM,
                            HidReportBuilder.systemRelease()
                        )
                    }
                }

                is HidAction.GamepadUpdate -> {
                    if (activeMode == HidDescriptorMode.DESKTOP || isBootProtocolActive()) {
                        val bridged = GamepadKeyboardBridge.toKeyboardFrame(action.snapshot)
                        val normalized = bridged.copy(
                            keys = bridged.keys.filter { it != 0.toByte() }.distinct().take(6)
                        )
                        if (heldBoard != normalized) {
                            heldBoard = normalized
                            sendSessionReport(HidDescriptors.REPORT_ID_KEYBOARD, keyReport())
                        }
                        return
                    }
                    sendSessionReport(
                        HidDescriptors.REPORT_ID_GAMEPAD,
                        ReportPool.gamepadInto(
                            action.snapshot,
                            extended = activeMode == HidDescriptorMode.EXTENDED
                        )
                    )
                }

                is HidAction.TouchUpdate -> {
                    if (activeMode != HidDescriptorMode.EXTENDED || isBootProtocolActive()) {
                        return
                    }
                    val frame = HidReportBuilder.touchFrame(
                        listOf(TouchContact(0, action.contact, action.x, action.y))
                    )
                    sendSessionReport(HidDescriptors.REPORT_ID_TOUCH, frame)
                }

                is HidAction.TouchFrame -> {
                    if (activeMode == HidDescriptorMode.EXTENDED && !isBootProtocolActive()) {
                        sendSessionReport(
                            HidDescriptors.REPORT_ID_TOUCH,
                            HidReportBuilder.touchFrame(action.fingers)
                        )
                    }
                }
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Timber.e(t, "executeAction(%s) failed", action::class.simpleName)
        }
    }

    private suspend fun typeText(text: String, session: Any) {
        for (char in text) {
            if (session !== inputSession) return
            val stroke = CharToHidMapper.map(char) ?: continue
            val capsLockOn = (keyboardLeds.toInt() and 2) != 0
            val mods = BoardInput.forHost(stroke.key, stroke.modifiers, capsLockOn)
            report(
                HidDescriptors.REPORT_ID_KEYBOARD,
                HidReportBuilder.keyboard(mods, listOf(stroke.key))
            )
            try {
                delay(keyTapDelayMs)
            } finally {
                if (session === inputSession) {
                    report(HidDescriptors.REPORT_ID_KEYBOARD, keyReport())
                }
            }
            if (session !== inputSession) return
            delay(keyTapDelayMs)
        }
    }

    override suspend fun diagnosticBurst(): DiagnosticBurst? = withContext(hidDispatcher) {
        val host = connectedDevice ?: return@withContext null
        val session = inputSession
        val start = SystemClock.elapsedRealtime()
        var attempted = 0
        var failed = 0
        var sumUs = 0L
        var peakUs = 0L

        for (i in 0 until 25) {
            if (inputSession !== session || connectedDevice != host || hidDevice == null) {
                break
            }
            val startedNs = System.nanoTime()
            val ok = report(
                HidDescriptors.REPORT_ID_MOUSE,
                ReportPool.mouseInto(mouseButtons.currentByte, 0, 0, 0)
            )
            val elapsedUs = (System.nanoTime() - startedNs) / 1_000
            attempted++
            if (!ok) failed++
            sumUs += elapsedUs
            peakUs = maxOf(peakUs, elapsedUs)
            if (i != 24) delay(20L)
        }

        DiagnosticBurst(
            attempted = attempted,
            failed = failed,
            meanUs = if (attempted > 0) sumUs / attempted else 0L,
            maxUs = peakUs,
            elapsedMs = SystemClock.elapsedRealtime() - start,
            complete = attempted == 25
        )
    }

    private fun report(id: Int, data: ByteArray): Boolean {
        val hd = hidDevice
        val dev = connectedDevice
        if (hd == null || dev == null) return false

        if (isBootProtocolActive() &&
            id != HidDescriptors.REPORT_ID_KEYBOARD &&
            id != HidDescriptors.REPORT_ID_MOUSE
        ) {
            return false
        }
        if (id == HidDescriptors.REPORT_ID_GAMEPAD && activeMode == HidDescriptorMode.DESKTOP) {
            return false
        }
        if (id == HidDescriptors.REPORT_ID_TOUCH && activeMode != HidDescriptorMode.EXTENDED) {
            return false
        }

        val payload = when {
            id == HidDescriptors.REPORT_ID_MOUSE && isBootProtocolActive() ->
                ReportPool.bootMouseFrom(data)
            id == HidDescriptors.REPORT_ID_MOUSE &&
                activeMode == HidDescriptorMode.EXTENDED &&
                data.size == HidDescriptors.SIZE_MOUSE ->
                ReportPool.withPan(data)
            else -> data
        }

        val startedNs = System.nanoTime()
        val ok = runCatching { hd.sendReport(dev, id, payload) }
            .onFailure { Timber.w(it, "sendReport(id=%d) failed", id) }
            .getOrDefault(false)
        health.onReport(ok, (System.nanoTime() - startedNs) / 1_000)
        return ok
    }

    // ------------------------------------------------------------------
    // Framework callbacks
    // ------------------------------------------------------------------

    private fun serviceListener(generation: Long): BluetoothProfile.ServiceListener =
        object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) = onWorker {
                if (profile != BluetoothProfile.HID_DEVICE) return@onWorker
                if (stopped || generation != proxyRound || !safeIsEnabled()) {
                    if (proxy !== hidDevice) {
                        runCatching { bluetoothAdapter?.closeProfileProxy(profile, proxy) }
                    }
                    return@onWorker
                }
                Timber.i("HID_DEVICE proxy connected")
                bootWatchdog?.cancel()
                hidDevice = proxy as? BluetoothHidDevice
                proxyRequested = false
                registerApp()
            }

            override fun onServiceDisconnected(profile: Int) = onWorker {
                if (profile != BluetoothProfile.HID_DEVICE || generation != proxyRound || stopped) {
                    return@onWorker
                }
                registrationRound++
                bootWatchdog?.cancel()
                pendingRegistration = false
                switchingDescriptor = false
                connectWatchdog?.cancel()
                keepAlive?.cancel()
                if (connectedDevice != null) {
                    health.markDisconnected()
                    history.onDisconnected("BLUETOOTH", "Bluetooth service unavailable")
                }
                attempt.clear()
                Timber.w("HID_DEVICE proxy disconnected")
                hidDevice = null
                connectedDevice = null
                resetProtocolMode()
                resetInputs()
                appRegistered = false
                proxyRequested = false
                updateState(HidConnectionState.Idle)
                if (!stopped) {
                    scope.launch {
                        delay(1_000L)
                        if (!stopped && hidDevice == null && !proxyRequested) {
                            start()
                        }
                    }
                }
            }
        }

    private val btStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = onWorker {
            if (!stopped) {
                handleRadioEvent(intent)
            }
        }
    }

    private fun handleRadioEvent(intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_SCREEN_ON,
            Intent.ACTION_USER_PRESENT -> {
                if (connectedDevice == null &&
                    !userInitiatedDisconnect &&
                    lastHostDevice != null
                ) {
                    Timber.i("screen woke with no link — retrying immediately")
                    retryNow()
                }
                return
            }
        }
        if (intent?.action != BluetoothAdapter.ACTION_STATE_CHANGED) return
        when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
            BluetoothAdapter.STATE_OFF -> {
                Timber.w("Bluetooth adapter turned off")
                bootWatchdog?.cancel()
                connectWatchdog?.cancel()
                restJob?.cancel()
                keepAlive?.cancel()
                reconnectJob?.cancel()
                reconnectJob = null
                _reconnectStatus.value = null
                _reconnectNextAtMs.value = null
                proxyRound++
                registrationRound++
                pendingRegistration = false
                switchingDescriptor = false
                proxyRequested = false
                if (connectedDevice != null) {
                    health.markDisconnected()
                    history.onDisconnected("BLUETOOTH", "Bluetooth turned off")
                }
                hidDevice?.let { proxy ->
                    runCatching {
                        bluetoothAdapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, proxy)
                    }
                }
                hidDevice = null
                connectedDevice = null
                resetProtocolMode()
                resetInputs()
                attempt.clear()
                appRegistered = false
                updateState(HidConnectionState.BluetoothDisabled)
            }

            BluetoothAdapter.STATE_ON -> {
                Timber.i("Bluetooth adapter turned on — re-initializing HID engine")
                proxyRequested = false
                start()
                if (lastHostDevice != null && !userInitiatedDisconnect) {
                    retryNow()
                }
            }
        }
    }

    private fun ensureBtStateReceiver() {
        if (btReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        btReceiverRegistered = runCatching {
            ContextCompat.registerReceiver(
                context,
                btStateReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
        }.isSuccess
        if (!btReceiverRegistered) {
            Timber.w("could not register BT state receiver")
        }
    }

    private fun changeDescriptor() {
        val hd = hidDevice ?: return
        if (stopped || switchingDescriptor) return
        val unregistered = runCatching { hd.unregisterApp() }.getOrDefault(false)
        if (!unregistered) {
            updateState(
                HidConnectionState.Error(
                    "The host could not change input modes. Disconnect and retry."
                )
            )
            return
        }
        switchingDescriptor = true
        pendingConnect = pendingConnect ?: connectedDevice
        if (connectedDevice != null) {
            history.onDisconnected("BLUETOOTH", "input mode changed")
        }
        connectedDevice = null
        resetProtocolMode()
        resetInputs()
        connectWatchdog?.cancel()
        keepAlive?.cancel()
        updateState(HidConnectionState.Initializing)
        armBootTimeout()
    }

    private fun sameDevice(a: BluetoothDevice?, b: BluetoothDevice?): Boolean =
        a === b || (a != null && b != null && a.address == b.address)

    private fun registerApp() {
        val hd = hidDevice ?: return
        if (stopped || pendingRegistration || switchingDescriptor || appRegistered) return
        val mode = desiredMode
        updateState(HidConnectionState.Initializing)

        val descriptor = HidDescriptors.forMode(mode)
        val description = if (mode == HidDescriptorMode.DESKTOP) {
            SDP_DESCRIPTION_DESKTOP
        } else {
            SDP_DESCRIPTION_FULL
        }
        val sdp = BluetoothHidDeviceAppSdpSettings(
            SDP_NAME,
            description,
            SDP_PROVIDER,
            SUBCLASS_COMBO,
            descriptor
        )
        val outQos = runCatching {
            BluetoothHidDeviceAppQosSettings(
                BluetoothHidDeviceAppQosSettings.SERVICE_BEST_EFFORT,
                QOS_TOKEN_RATE,
                QOS_TOKEN_BUCKET_SIZE,
                QOS_PEAK_BANDWIDTH,
                QOS_LATENCY_US,
                BluetoothHidDeviceAppQosSettings.MAX
            )
        }.getOrNull()

        val callback = hidCallback(++registrationRound, mode)
        val registeredWithQos = outQos != null && runCatching {
            hd.registerApp(sdp, null, outQos, hidExecutor, callback)
        }.onFailure { Timber.w(it, "registerApp with QoS failed; retrying without QoS") }
            .getOrDefault(false)

        val ok = registeredWithQos || runCatching {
            hd.registerApp(sdp, null, null, hidExecutor, callback)
        }.onFailure { Timber.e(it, "registerApp threw") }
            .getOrDefault(false)

        if (ok) {
            pendingRegistration = true
            armBootTimeout()
        } else {
            pendingRegistration = false
            updateState(
                HidConnectionState.HidUnsupported(
                    "Android refused HID registration. This phone or ROM may not support HID Device mode."
                )
            )
        }
    }

    private fun hidCallback(round: Long, mode: HidDescriptorMode) =
        object : BluetoothHidDevice.Callback() {

            override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
                if (stopped || round != registrationRound) return
                val refused = pendingRegistration && !registered
                bootWatchdog?.cancel()
                pendingRegistration = false
                Timber.i("onAppStatusChanged registered=%s mode=%s", registered, mode)
                appRegistered = registered

                if (!registered) {
                    if (connectedDevice != null) {
                        health.markDisconnected()
                        history.onDisconnected("BLUETOOTH", "HID registration lost")
                    }
                    connectedDevice = null
                    resetProtocolMode()
                    resetInputs()
                    keepAlive?.cancel()
                    connectWatchdog?.cancel()
                    if (switchingDescriptor) {
                        switchingDescriptor = false
                        registerApp()
                        return
                    }
                    if (refused) {
                        updateState(
                            HidConnectionState.Error(
                                "Android did not register the input device. Check Bluetooth and try again."
                            )
                        )
                        return
                    }
                    if (_state.value !is HidConnectionState.HidUnsupported) {
                        updateState(HidConnectionState.Idle)
                    }
                    if (!stopped && !userInitiatedDisconnect) {
                        startReconnectLoop(reason = "HID app unregistered")
                    }
                    return
                }

                activeMode = mode
                if (mode != desiredMode) {
                    changeDescriptor()
                    return
                }
                if (connectedDevice == null) {
                    updateState(HidConnectionState.Idle)
                }
                pendingConnect?.let { queued ->
                    pendingConnect = null
                    if (!userInitiatedDisconnect && attempt.accepts(queued.address)) {
                        autoConnect(queued)
                    }
                }
            }

            override fun onConnectionStateChanged(device: BluetoothDevice?, btState: Int) {
                if (stopped || round != registrationRound || switchingDescriptor || device == null) {
                    return
                }
                val address = device.address
                if (btState == BluetoothProfile.STATE_CONNECTING ||
                    btState == BluetoothProfile.STATE_CONNECTED
                ) {
                    if (!attempt.accepts(address) ||
                        (connectedDevice != null && connectedDevice != device)
                    ) {
                        runCatching { hidDevice?.disconnect(device) }
                        return
                    }
                }

                Timber.i("HID host state=%d", btState)
                when (btState) {
                    BluetoothProfile.STATE_CONNECTED -> {
                        if (connectedDevice == device && state.value.isConnected) return
                        attempt.established(address)
                        userInitiatedDisconnect = false
                        retryTarget = null
                        restJob?.cancel()
                        if (device.safeBonded()) {
                            lastLink.edit { putString("confirmed_host", address) }
                        }
                        connectWatchdog?.cancel()
                        if (protocolDeviceAddress != address) {
                            protocolMode = BluetoothHidDevice.PROTOCOL_REPORT_MODE
                            protocolDeviceAddress = address
                        }
                        connectedDevice = device
                        resetInputs()
                        connectedAtMs = System.currentTimeMillis()
                        startKeepAlive(device)
                        lastHostDevice = device
                        reconnectAttempts = 0
                        reconnectJob?.cancel()
                        reconnectJob = null
                        _reconnectStatus.value = null
                        _reconnectNextAtMs.value = null
                        health.markConnected()
                        history.onConnected("BLUETOOTH", device.safeName())
                        updateState(HidConnectionState.Connected(device.toRemote()))
                    }

                    BluetoothProfile.STATE_CONNECTING -> {
                        if (connectedDevice != device) {
                            attempt.choose(address)
                            updateState(HidConnectionState.Connecting(device.toRemote()))
                        }
                    }

                    BluetoothProfile.STATE_DISCONNECTED -> {
                        if (!attempt.appliesToDrop(address, connectedDevice?.address)) return
                        connectWatchdog?.cancel()
                        keepAlive?.cancel()
                        resetProtocolMode()
                        resetInputs()
                        val wasConnected = connectedDevice != null
                        connectedDevice = null
                        updateState(HidConnectionState.Idle)

                        if (wasConnected) {
                            health.markDisconnected()
                            history.onDisconnected(
                                "BLUETOOTH",
                                if (userInitiatedDisconnect) "user disconnect" else "link dropped"
                            )
                        }
                        val selected = pendingConnect
                        if (selected != null && !userInitiatedDisconnect) {
                            pendingConnect = null
                            autoConnect(selected)
                            return
                        }
                        if (!wasConnected && !userInitiatedDisconnect) {
                            retryTarget = device
                            attempt.cancel()
                            updateState(
                                HidConnectionState.Error(
                                    "Could not connect to ${device.safeName()}. Wake the host and retry."
                                )
                            )
                            return
                        }
                        if (wasConnected && !userInitiatedDisconnect) {
                            val heldMs = System.currentTimeMillis() - connectedAtMs
                            val rest = flapGuard.onDrop(heldMs, System.currentTimeMillis())
                            if (rest != null) {
                                Timber.w("link flapping — resting %dms before retrying", rest.restMs)
                                _reconnectStatus.value = null
                                updateState(
                                    HidConnectionState.Error(
                                        "The link keeps dropping right after connecting. " +
                                            "AeroPad will keep retrying every " +
                                            "${rest.restMs / 1000}s — keep the host awake " +
                                            "and nearby. Re-pair if it keeps happening."
                                    )
                                )
                                restJob?.cancel()
                                restJob = scope.launch {
                                    delay(rest.restMs)
                                    if (connectedDevice == null && !userInitiatedDisconnect) {
                                        updateState(HidConnectionState.Idle)
                                        startReconnectLoop(reason = "after flapping rest")
                                    }
                                }
                            } else {
                                startReconnectLoop(reason = "link dropped")
                            }
                        }
                    }
                }
            }

            override fun onGetReport(
                device: BluetoothDevice?,
                type: Byte,
                id: Byte,
                bufferSize: Int
            ) {
                if (stopped ||
                    round != registrationRound ||
                    device == null ||
                    (connectedDevice != null && !sameDevice(connectedDevice, device))
                ) {
                    return
                }
                val hd = hidDevice ?: return
                val extended = activeMode == HidDescriptorMode.EXTENDED
                val hasGamepad = activeMode != HidDescriptorMode.DESKTOP

                runCatching {
                    val payload: ByteArray = when {
                        type == BluetoothHidDevice.REPORT_TYPE_FEATURE &&
                            extended &&
                            id.toInt() == HidDescriptors.REPORT_ID_TOUCH ->
                            byteArrayOf(HidDescriptors.MAX_CONTACTS.toByte())

                        type == BluetoothHidDevice.REPORT_TYPE_OUTPUT &&
                            id.toInt() == HidDescriptors.REPORT_ID_KEYBOARD ->
                            byteArrayOf(keyboardLeds)

                        type != BluetoothHidDevice.REPORT_TYPE_INPUT -> {
                            hd.reportError(device, BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ)
                            return@runCatching
                        }

                        id.toInt() == HidDescriptors.REPORT_ID_KEYBOARD -> keyReport()

                        id.toInt() == HidDescriptors.REPORT_ID_MOUSE -> {
                            if (isBootProtocolActive()) {
                                HidReportBuilder.bootMouse(buttons = mouseButtons.currentByte)
                            } else {
                                val targetSize = if (extended) {
                                    HidDescriptors.SIZE_PAN_MOUSE
                                } else {
                                    HidDescriptors.SIZE_MOUSE
                                }
                                HidReportBuilder.mouse(buttons = mouseButtons.currentByte)
                                    .copyOf(targetSize)
                            }
                        }

                        isBootProtocolActive() -> byteArrayOf()

                        id.toInt() == HidDescriptors.REPORT_ID_CONSUMER ->
                            HidReportBuilder.consumerRelease()

                        id.toInt() == HidDescriptors.REPORT_ID_SYSTEM ->
                            HidReportBuilder.systemRelease()

                        id.toInt() == HidDescriptors.REPORT_ID_GAMEPAD && hasGamepad -> {
                            val targetSize = if (extended) {
                                HidDescriptors.SIZE_GAMEPAD
                            } else {
                                HidDescriptors.SIZE_GAMEPAD_LEGACY
                            }
                            HidReportBuilder.gamepadNeutral().copyOf(targetSize)
                        }

                        id.toInt() == HidDescriptors.REPORT_ID_TOUCH && extended ->
                            HidReportBuilder.touchFrame(emptyList())

                        else -> byteArrayOf()
                    }

                    if (payload.isEmpty()) {
                        hd.reportError(device, BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID)
                    } else {
                        val reply = if (bufferSize in 1 until payload.size) {
                            payload.copyOf(bufferSize)
                        } else {
                            payload
                        }
                        hd.replyReport(device, type, id, reply)
                    }
                }.onFailure { Timber.w(it, "replyReport(id=%s) failed", id) }
            }

            override fun onSetReport(
                device: BluetoothDevice?,
                type: Byte,
                id: Byte,
                data: ByteArray?
            ) {
                if (stopped ||
                    round != registrationRound ||
                    device == null ||
                    (connectedDevice != null && !sameDevice(device, connectedDevice))
                ) {
                    return
                }
                val valid = type == BluetoothHidDevice.REPORT_TYPE_OUTPUT &&
                    id.toInt() == HidDescriptors.REPORT_ID_KEYBOARD &&
                    data?.size == 1
                if (valid) {
                    keyboardLeds = data!![0]
                }
                runCatching {
                    val code = if (valid) {
                        BluetoothHidDevice.ERROR_RSP_SUCCESS
                    } else {
                        BluetoothHidDevice.ERROR_RSP_INVALID_PARAM
                    }
                    hidDevice?.reportError(device, code)
                }
            }

            override fun onInterruptData(
                device: BluetoothDevice?,
                reportId: Byte,
                data: ByteArray?
            ) {
                if (!stopped &&
                    round == registrationRound &&
                    device != null &&
                    reportId.toInt() == HidDescriptors.REPORT_ID_KEYBOARD &&
                    (connectedDevice == null || sameDevice(device, connectedDevice))
                ) {
                    keyboardLeds = data?.firstOrNull() ?: 0
                }
            }

            override fun onSetProtocol(device: BluetoothDevice?, protocol: Byte) {
                if (stopped || round != registrationRound || device == null) return
                if (connectedDevice != null && !sameDevice(device, connectedDevice)) return
                if (protocol != BluetoothHidDevice.PROTOCOL_BOOT_MODE &&
                    protocol != BluetoothHidDevice.PROTOCOL_REPORT_MODE
                ) {
                    Timber.w("Ignoring unknown HID protocol=%d", protocol.toInt())
                    return
                }
                protocolMode = protocol
                protocolDeviceAddress = device.address
                val modeName = if (protocol == BluetoothHidDevice.PROTOCOL_BOOT_MODE) {
                    "BOOT"
                } else {
                    "REPORT"
                }
                recordTransition("Protocol($modeName)")
                Timber.i("onSetProtocol protocol=%s (%d)", modeName, protocol.toInt())
            }

            override fun onVirtualCableUnplug(device: BluetoothDevice?) {
                if (stopped ||
                    round != registrationRound ||
                    device == null ||
                    !sameDevice(device, connectedDevice)
                ) {
                    return
                }
                history.onDisconnected("BLUETOOTH", "host ended session")
                health.markDisconnected()
                attempt.cancel(device.address)
                bootWatchdog?.cancel()
                connectWatchdog?.cancel()
                keepAlive?.cancel()
                restJob?.cancel()
                reconnectJob?.cancel()
                reconnectJob = null
                pendingConnect = null
                retryTarget = null
                _reconnectStatus.value = null
                _reconnectNextAtMs.value = null
                Timber.i("onVirtualCableUnplug")
                userInitiatedDisconnect = true
                connectedDevice = null
                resetProtocolMode()
                resetInputs()
                updateState(HidConnectionState.Idle)
            }
        }

    private fun startKeepAlive(dev: BluetoothDevice) {
        keepAlive?.cancel()
        keepAlive = scope.launch {
            while (true) {
                delay(keepAliveIntervalMs)
                if (connectedDevice == dev) {
                    if (!mouseButtons.hasHeldButtons) {
                        report(
                            HidDescriptors.REPORT_ID_MOUSE,
                            ReportPool.mouseInto(mouseButtons.currentByte, 0, 0, 0)
                        )
                    }
                } else {
                    break
                }
            }
        }
    }

    private fun startReconnectLoop(reason: String, immediate: Boolean = false) {
        if (reconnectJob?.isActive == true) return
        reconnectJob = scope.launch {
            Timber.i("reconnect loop start (%s)", reason)
            var first = true
            while (!stopped && !userInitiatedDisconnect && connectedDevice == null) {
                val decision = ReconnectDecision.decide(
                    adapterOn = safeIsEnabled(),
                    appRegistered = appRegistered,
                    hasRememberedHost = lastHostDevice != null,
                    userInitiatedDisconnect = userInitiatedDisconnect,
                    resting = flapGuard.isResting(System.currentTimeMillis())
                )
                when (decision) {
                    ReconnectDecision.Action.STOP -> break
                    ReconnectDecision.Action.WAIT_FOR_ADAPTER -> {
                        _reconnectStatus.value = null
                        _reconnectNextAtMs.value = null
                        delay(2_000L)
                        continue
                    }
                    ReconnectDecision.Action.RE_REGISTER -> {
                        Timber.i("reconnect: HID app was unregistered — re-registering")
                        reRegisterApp()
                        delay(1_500L)
                        continue
                    }
                    ReconnectDecision.Action.CONNECT -> Unit
                }

                val target = lastHostDevice ?: break
                if (!first || !immediate) {
                    reconnectAttempts++
                    val delayMs = reconnectPolicy.delayFor(
                        attempt = reconnectAttempts,
                        random = Random.nextFloat()
                    )
                    _reconnectStatus.value = reconnectAttempts to RECONNECT_MAX_ATTEMPTS
                    _reconnectNextAtMs.value = System.currentTimeMillis() + delayMs
                    Timber.i("reconnect attempt %d in %dms", reconnectAttempts, delayMs)
                    delay(delayMs)
                    _reconnectNextAtMs.value = null
                }
                first = false

                if (userInitiatedDisconnect || connectedDevice != null) break
                autoConnect(target)
                delay(CONNECT_RESULT_WAIT_MS)
            }
            _reconnectStatus.value = null
            _reconnectNextAtMs.value = null
            reconnectJob = null
            Timber.i("reconnect loop end (connected=%s)", connectedDevice != null)
        }
    }

    private fun reRegisterApp() {
        if (appRegistered) return
        val hd = hidDevice
        if (hd == null) {
            proxyRequested = false
            start()
            return
        }
        if (!pendingRegistration && !switchingDescriptor) {
            registerApp()
        }
    }

    override fun retryNow() = onWorker { retryOnWorker() }

    private fun retryOnWorker() {
        userInitiatedDisconnect = false
        restJob?.cancel()
        if (appRegistered && desiredMode != activeMode) {
            changeDescriptor()
            return
        }
        retryTarget?.let { target ->
            connect(target)
            return
        }
        flapGuard.forgive()
        reconnectAttempts = 0
        reconnectJob?.cancel()
        reconnectJob = null
        _reconnectStatus.value = null
        _reconnectNextAtMs.value = null
        if (lastHostDevice == null) {
            if (!appRegistered) {
                proxyRequested = if (hidDevice != null) proxyRequested else false
                start()
            }
            return
        }
        startReconnectLoop(reason = "user retry", immediate = true)
    }

    private fun safeIsEnabled(): Boolean =
        runCatching { bluetoothAdapter?.isEnabled == true }.getOrDefault(false)

    private fun BluetoothDevice.toRemote(): RemoteDevice =
        RemoteDevice(address = address, name = safeName(), isPaired = safeBonded())

    private fun BluetoothDevice.safeName(): String =
        runCatching { name }.getOrNull() ?: "Unknown device"

    private fun BluetoothDevice.safeBonded(): Boolean =
        runCatching { bondState == BluetoothDevice.BOND_BONDED }.getOrDefault(false)
}
