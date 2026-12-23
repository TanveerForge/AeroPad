package com.aeropad.console.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aeropad.console.data.gamepad.GamepadProfile
import com.aeropad.console.data.gamepad.GamepadProfileRepository
import com.aeropad.console.domain.AirMouseCore
import com.aeropad.console.domain.GamepadKeyboardBridge
import com.aeropad.console.sensors.MotionSensorSource
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import com.aeropad.console.domain.GamepadRuntimeCore
import com.aeropad.console.domain.usecase.ObserveConnectionUseCase
import com.aeropad.console.domain.usecase.SendHidActionUseCase
import com.aeropad.console.model.GamepadMappingMode
import com.aeropad.console.model.GamepadSettings
import com.aeropad.console.model.GamepadSnapshot
import com.aeropad.console.model.HidAction
import com.aeropad.console.model.HidDescriptorMode
import com.aeropad.console.model.MouseButton
import com.aeropad.console.model.gamepad.GamepadControlSpec
import com.aeropad.console.model.gamepad.GamepadControlType
import com.aeropad.console.model.gamepad.GamepadLayoutSpec
import com.aeropad.console.model.gamepad.ResponseCurves
import com.aeropad.console.model.gamepad.StickSide
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import com.aeropad.console.model.widgets.WidgetFrame
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.aeropad.console.diagnostics.Timber
import java.util.UUID

/**
 * SECTION 2 — Gamepad builder + player state.
 *
 * Modes: profile list → PLAY (live HID) or EDIT (canvas editor with
 * drag/resize/style/binding + preview toggle + undo).
 */

class GamepadBuilderViewModel constructor(
    private val repository: GamepadProfileRepository,
    observeConnection: ObserveConnectionUseCase,
    private val sendAction: SendHidActionUseCase,
    private val sensors: MotionSensorSource,
    private val haptics: com.aeropad.console.haptics.Haptics,
    private val versionStore: com.aeropad.console.data.gamepad.GamepadVersionStore,
    private val settingsStore: com.aeropad.console.domain.SettingsStore
) : ViewModel() {

    // ------------------------------------------------------------------
    // SECTION 7 — Motion controls (gyro steering/aim) while playing.
    // Gyro maps onto the RIGHT stick axes (camera/aim convention), so the
    // physical left stick still handles movement simultaneously.
    // ------------------------------------------------------------------
    val hasGyro: Boolean get() = sensors.hasGyroscope

    private val _motionEnabled = MutableStateFlow(false)
    val motionEnabled: StateFlow<Boolean> = _motionEnabled.asStateFlow()

    private val _motionSensitivity = MutableStateFlow(50)
    val motionSensitivity: StateFlow<Int> = _motionSensitivity.asStateFlow()

    private val _motionDeadZone = MutableStateFlow(8)
    val motionDeadZone: StateFlow<Int> = _motionDeadZone.asStateFlow()

    private val motionCore = AirMouseCore(sensitivity = 50, smoothing = 35)
    private var motionJob: kotlinx.coroutines.Job? = null
    private var decayJob: kotlinx.coroutines.Job? = null
    // Current gyro-driven aim (added to hidState right stick as -1..1).
    private var aimX = 0f
    private var aimY = 0f

    fun setMotionEnabled(value: Boolean) {
        if (value == _motionEnabled.value) return
        _motionEnabled.value = value
        if (value) startMotion() else stopMotion()
    }

    fun setMotionSensitivity(value: Int) {
        _motionSensitivity.value = value.coerceIn(0, 100)
        motionCore.sensitivity = _motionSensitivity.value
    }

    fun setMotionDeadZone(value: Int) { _motionDeadZone.value = value.coerceIn(0, 50) }

    /**
     * V2 PART C dedup — one sensor-triggered button tap: press, 40ms hold,
     * release, log. Shared by flick + proximity (byte-identical sequence
     * they previously duplicated). No-op for unmapped (-1) indices.
     */
    private suspend fun tapButton(idx: Int, label: String) {
        if (idx !in 0..15) return
        hidState = GamepadRuntimeCore.withButton(hidState, idx, true)
        emitHidState()
        kotlinx.coroutines.delay(40)
        hidState = GamepadRuntimeCore.withButton(hidState, idx, false)
        emitHidState()
        recordInput(label)
    }

    // ------------------------------------------------------------------
    // V2 MATRIX 3 — flick-to-action (real accelerometer, opt-in)
    // ------------------------------------------------------------------
    private val flickDetector = com.aeropad.console.domain.FlickDetector()
    private var flickJob: Job? = null
    private val _flickEnabled = MutableStateFlow(false)
    val flickEnabled: StateFlow<Boolean> = _flickEnabled.asStateFlow()
    /** V2 M3 finale — per-direction button mapping (-1 = off).
     *  Default keeps the original behavior: UP=jump(0), others off. */
    private val _flickMap = MutableStateFlow(com.aeropad.console.domain.FlickMapping.DEFAULT)
    val flickMap: StateFlow<Map<com.aeropad.console.domain.FlickDetector.FlickDirection, Int>> =
        _flickMap.asStateFlow()

    /** Cycle a direction's mapping: off → A(0) → B(1) → X(2) → Y(3) → off.
     *  V2 M3 — now persisted into the playing profile immediately. */
    fun cycleFlickMapping(direction: com.aeropad.console.domain.FlickDetector.FlickDirection) {
        _flickMap.value = com.aeropad.console.domain.FlickMapping.cycled(_flickMap.value, direction)
        persistFlickMap()
    }

    fun setFlickEnabled(value: Boolean) {
        if (value == _flickEnabled.value) return
        _flickEnabled.value = value
        if (value) {
            flickDetector.reset()
            flickJob = sensors.linearAcceleration()
                .onEach { s ->
                    val ev = flickDetector.onSample(s.x, s.y, System.currentTimeMillis())
                    if (ev != null) {
                        // V2 M3 finale — any mapped direction taps its button.
                        tapButton(
                            _flickMap.value[ev.direction] ?: -1,
                            "FLICK-" + ev.direction.name.first()
                        )
                    }
                }
                .catch { }
                .launchIn(viewModelScope)
        } else {
            flickJob?.cancel(); flickJob = null
        }
    }

    // ------------------------------------------------------------------
    // V2 MATRIX 3 — gravity-vector steering wheel (real gravity sensor)
    // ------------------------------------------------------------------
    private var steerJob: Job? = null
    private val _steerEnabled = MutableStateFlow(false)
    val steerEnabled: StateFlow<Boolean> = _steerEnabled.asStateFlow()
    /** Wheel tilt (degrees) that equals full stick lock. */
    private val _steerMaxAngle = MutableStateFlow(45)
    val steerMaxAngle: StateFlow<Int> = _steerMaxAngle.asStateFlow()
    fun setSteerMaxAngle(deg: Int) { _steerMaxAngle.value = deg.coerceIn(15, 75) }
    val hasGravity: Boolean get() = sensors.hasGravity

    fun setSteerEnabled(value: Boolean) {
        if (value == _steerEnabled.value) return
        _steerEnabled.value = value
        if (value) {
            steerJob = sensors.gravity()
                .onEach { s ->
                    // Landscape steering: gravity along device-x = wheel tilt.
                    val out = com.aeropad.console.domain.GravitySteering.steer(
                        s.x, s.z, _steerMaxAngle.value
                    )
                    if (out != hidState.leftX) {
                        hidState = hidState.copy(leftX = out)
                        emitHidState()
                    }
                }
                .catch { }
                .launchIn(viewModelScope)
        } else {
            steerJob?.cancel(); steerJob = null
            // Neutral wheel on exit — never leave the host stuck turning.
            if (hidState.leftX != 0f) {
                hidState = hidState.copy(leftX = 0f)
                emitHidState()
            }
        }
    }

    // ------------------------------------------------------------------
    // V2 MATRIX 3 — proximity wave = button tap (real proximity sensor)
    // ------------------------------------------------------------------
    private val proximityTrigger = com.aeropad.console.domain.ProximityTrigger()
    private var proximityJob: Job? = null
    private val _proximityEnabled = MutableStateFlow(false)
    val proximityEnabled: StateFlow<Boolean> = _proximityEnabled.asStateFlow()
    /** HID button index fired on a wave over the sensor. */
    private val _proximityButton = MutableStateFlow(1)
    val proximityButton: StateFlow<Int> = _proximityButton.asStateFlow()
    fun setProximityButton(index: Int) { _proximityButton.value = index.coerceIn(0, 15) }
    val hasProximity: Boolean get() = sensors.hasProximity

    fun setProximityEnabled(value: Boolean) {
        if (value == _proximityEnabled.value) return
        _proximityEnabled.value = value
        if (value) {
            proximityTrigger.reset()
            proximityJob = sensors.proximity()
                .onEach { cm ->
                    if (proximityTrigger.onSample(cm, System.currentTimeMillis())) {
                        tapButton(_proximityButton.value, "WAVE")
                    }
                }
                .catch { }
                .launchIn(viewModelScope)
        } else {
            proximityJob?.cancel(); proximityJob = null
        }
    }

    // ------------------------------------------------------------------
    // V2 MATRIX 2 — auto-strafe (deferred from Matrix 6): alternates the
    // left stick X between full left/right at a fixed period. Dodge-spam
    // helper for shooters. Runs only while playing; any manual touch of
    // the left stick keeps working (last-writer-wins per report).
    // ------------------------------------------------------------------
    private var strafeJob: Job? = null
    private val _strafeEnabled = MutableStateFlow(false)
    val strafeEnabled: StateFlow<Boolean> = _strafeEnabled.asStateFlow()
    private val _strafePeriodMs = MutableStateFlow(250)
    val strafePeriodMs: StateFlow<Int> = _strafePeriodMs.asStateFlow()
    fun setStrafePeriodMs(ms: Int) { _strafePeriodMs.value = ms.coerceIn(80, 2000) }

    fun setStrafeEnabled(value: Boolean) {
        if (value == _strafeEnabled.value) return
        _strafeEnabled.value = value
        if (value) {
            strafeJob = viewModelScope.launch {
                var dir = 1f
                while (true) {
                    hidState = hidState.copy(leftX = dir)
                    emitHidState()
                    kotlinx.coroutines.delay(_strafePeriodMs.value.toLong())
                    dir = -dir
                }
            }
        } else {
            strafeJob?.cancel(); strafeJob = null
            // Neutralize — never leave the host strafing.
            if (hidState.leftX != 0f) {
                hidState = hidState.copy(leftX = 0f)
                emitHidState()
            }
        }
    }

    /** Recenter aim (drift correction). */
    fun recenterMotion() {
        motionCore.recenter(); aimX = 0f; aimY = 0f
        pushMotionAim()
    }

    private fun startMotion() {
        motionCore.recenter(); aimX = 0f; aimY = 0f
        motionJob = sensors.gyro()
            .onEach { sample ->
                val (dx, dy) = motionCore.step(gyroYaw = sample.y, gyroPitch = sample.x, timestampNs = sample.timestampNs)
                if (dx == 0 && dy == 0) return@onEach
                // Integrate pixel-ish deltas into a -1..1 aim vector with decay.
                aimX = (aimX + dx / 90f).coerceIn(-1f, 1f)
                aimY = (aimY + dy / 90f).coerceIn(-1f, 1f)
                pushMotionAim()
            }
            .catch { }
            .launchIn(viewModelScope)
        // Aim auto-decays toward center so releasing motion recenters camera.
        decayJob?.cancel()
        decayJob = viewModelScope.launch {
            while (_motionEnabled.value) {
                delay(50)
                if (kotlin.math.abs(aimX) > 0.02f || kotlin.math.abs(aimY) > 0.02f) {
                    aimX *= 0.9f; aimY *= 0.9f
                    pushMotionAim()
                }
            }
        }
    }

    private fun pushMotionAim() {
        val dz = _motionDeadZone.value / 100f
        val ax = if (kotlin.math.abs(aimX) < dz) 0f else aimX
        val ay = if (kotlin.math.abs(aimY) < dz) 0f else aimY
        hidState = hidState.copy(rightX = ax, rightY = ay)
        emitHidState()
    }

    private fun stopMotion() {
        motionJob?.cancel(); motionJob = null
        decayJob?.cancel(); decayJob = null
        aimX = 0f; aimY = 0f
        hidState = hidState.copy(rightX = 0f, rightY = 0f)
        emitHidState()
    }

    companion object {
        private const val UNDO_LIMIT = 20
    }

    val profiles: StateFlow<List<GamepadProfile>> = repository.observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val isConnected: StateFlow<Boolean> = observeConnection()
        .map { it.isConnected }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** Profile being PLAYED (live HID); null = not playing. */
    private val _playing = MutableStateFlow<GamepadProfile?>(null)
    val playing: StateFlow<GamepadProfile?> = _playing.asStateFlow()

    /** Draft being EDITED: (rowId or null, spec); null = not editing. */
    private val _draft = MutableStateFlow<Pair<Long?, GamepadLayoutSpec>?>(null)
    val draft: StateFlow<Pair<Long?, GamepadLayoutSpec>?> = _draft.asStateFlow()

    private val _selectedId = MutableStateFlow<String?>(null)
    val selectedId: StateFlow<String?> = _selectedId.asStateFlow()

    private val _previewMode = MutableStateFlow(false)
    val previewMode: StateFlow<Boolean> = _previewMode.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /** SECTION 10.1 - last pressed control label (debug/testing aid). */
    private val _lastPressed = MutableStateFlow("")
    val lastPressed: StateFlow<String> = _lastPressed.asStateFlow()

    // V2 MATRIX 6 — input history (frame-data style): real timestamps,
    // fed from actual button events during play; toggleable overlay.
    private val _inputHistory = MutableStateFlow<List<com.aeropad.console.domain.EsportsPrecision.InputEvent>>(emptyList())
    val inputHistory: StateFlow<List<com.aeropad.console.domain.EsportsPrecision.InputEvent>> = _inputHistory.asStateFlow()
    private val _showInputHistory = MutableStateFlow(false)
    val showInputHistory: StateFlow<Boolean> = _showInputHistory.asStateFlow()
    fun setShowInputHistory(on: Boolean) {
        _showInputHistory.value = on
        if (!on) _inputHistory.value = emptyList()
    }
    private fun recordInput(label: String) {
        if (!_showInputHistory.value) return
        _inputHistory.value = com.aeropad.console.domain.EsportsPrecision
            .pushHistory(_inputHistory.value, label, System.currentTimeMillis())
    }

    private val _exportPayload = MutableStateFlow<Pair<String, String>?>(null)
    val exportPayload: StateFlow<Pair<String, String>?> = _exportPayload.asStateFlow()

    private val undoStack = ArrayDeque<GamepadLayoutSpec>()
    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private val redoStack = ArrayDeque<GamepadLayoutSpec>()
    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    private var draftIsBuiltIn = false
    private var baseline:GamepadLayoutSpec?=null
    private val _saving = MutableStateFlow(false)
    val saving = _saving.asStateFlow()
    val hasDraftChanges get() = _draft.value?.second?.let {it!=baseline}==true

    // The live HID gamepad state (single source; controls fold into it).
    private var hidState = GamepadSnapshot()
    private var lastBridgedFrame = HidAction.KeyboardFrame()
    private var hybridLeftMouseDown = false
    private var hybridRightMouseDown = false
    private var hybridCameraJob: Job? = null
    private val heldArrows = mutableMapOf<String, Int>()

    val gamepadSettings: StateFlow<GamepadSettings> =
        settingsStore.gamepadSettings.stateIn(viewModelScope, SharingStarted.Eagerly, GamepadSettings())

    fun setMappingMode(mode: GamepadMappingMode) {
        viewModelScope.launch {
            val current = gamepadSettings.value
            if (current.mappingMode != mode) {
                clearBridgedOutputs()
                settingsStore.updateGamepad(current.copy(mappingMode = mode))
            }
        }
    }

    fun setHidDescriptorMode(mode: HidDescriptorMode) {
        viewModelScope.launch {
            settingsStore.mutateApp { cur ->
                cur.copy(
                    hidDescriptorMode = mode,
                    extendedReports = mode == HidDescriptorMode.EXTENDED
                )
            }
        }
    }

    private fun clearBridgedOutputs() {
        hybridCameraJob?.cancel()
        hybridCameraJob = null
        if (hybridLeftMouseDown) {
            hybridLeftMouseDown = false
            sendAction(HidAction.MouseUp(MouseButton.LEFT))
        }
        if (hybridRightMouseDown) {
            hybridRightMouseDown = false
            sendAction(HidAction.MouseUp(MouseButton.RIGHT))
        }
        if (lastBridgedFrame != HidAction.KeyboardFrame()) {
            lastBridgedFrame = HidAction.KeyboardFrame()
            sendAction(lastBridgedFrame)
        }
    }

    private fun syncHybridCameraLoop() {
        val gs = gamepadSettings.value
        if (gs.mappingMode != GamepadMappingMode.MOUSE_KEYBOARD) {
            hybridCameraJob?.cancel()
            hybridCameraJob = null
            return
        }
        val sens = _playing.value?.spec?.stickSensitivity
            ?: _draft.value?.second?.stickSensitivity
            ?: gs.joystickSensitivity
        val (dx, dy) = GamepadKeyboardBridge.cameraDelta(hidState.rightX, hidState.rightY, sens)
        if (dx == 0 && dy == 0) {
            hybridCameraJob?.cancel()
            hybridCameraJob = null
            return
        }
        if (hybridCameraJob?.isActive == true) return
        hybridCameraJob = viewModelScope.launch {
            while (true) {
                if (gamepadSettings.value.mappingMode != GamepadMappingMode.MOUSE_KEYBOARD) break
                val curSens = _playing.value?.spec?.stickSensitivity
                    ?: _draft.value?.second?.stickSensitivity
                    ?: gamepadSettings.value.joystickSensitivity
                val (stepX, stepY) = GamepadKeyboardBridge.cameraDelta(
                    hidState.rightX,
                    hidState.rightY,
                    curSens
                )
                if (stepX == 0 && stepY == 0) break
                sendAction(HidAction.MouseMove(stepX, stepY))
                delay(16L)
            }
            hybridCameraJob = null
        }
    }

    private fun emitHidState() {
        when (gamepadSettings.value.mappingMode) {
            GamepadMappingMode.HID_GAMEPAD -> {
                clearBridgedOutputs()
                sendAction(HidAction.GamepadUpdate(hidState))
            }
            GamepadMappingMode.KEYBOARD_FALLBACK -> {
                hybridCameraJob?.cancel()
                hybridCameraJob = null
                if (hybridLeftMouseDown) {
                    hybridLeftMouseDown = false
                    sendAction(HidAction.MouseUp(MouseButton.LEFT))
                }
                if (hybridRightMouseDown) {
                    hybridRightMouseDown = false
                    sendAction(HidAction.MouseUp(MouseButton.RIGHT))
                }
                val nextFrame = GamepadKeyboardBridge.toKeyboardFrame(hidState, hybridMouse = false)
                if (nextFrame != lastBridgedFrame) {
                    lastBridgedFrame = nextFrame
                    sendAction(nextFrame)
                }
            }
            GamepadMappingMode.MOUSE_KEYBOARD -> {
                val nextFrame = GamepadKeyboardBridge.toKeyboardFrame(hidState, hybridMouse = true)
                if (nextFrame != lastBridgedFrame) {
                    lastBridgedFrame = nextFrame
                    sendAction(nextFrame)
                }
                val wantLeft = GamepadKeyboardBridge.isHybridLeftMouseDown(hidState)
                if (wantLeft != hybridLeftMouseDown) {
                    hybridLeftMouseDown = wantLeft
                    sendAction(
                        if (wantLeft) HidAction.MouseDown(MouseButton.LEFT)
                        else HidAction.MouseUp(MouseButton.LEFT)
                    )
                }
                val wantRight = GamepadKeyboardBridge.isHybridRightMouseDown(hidState)
                if (wantRight != hybridRightMouseDown) {
                    hybridRightMouseDown = wantRight
                    sendAction(
                        if (wantRight) HidAction.MouseDown(MouseButton.RIGHT)
                        else HidAction.MouseUp(MouseButton.RIGHT)
                    )
                }
                syncHybridCameraLoop()
            }
        }
    }

    init {
        viewModelScope.launch { repository.seedBuiltIns() }
    }

    // ------------------------------------------------------------------
    // Profile list actions
    // ------------------------------------------------------------------

    fun play(id: Long) {
        viewModelScope.launch {
            // BUGFIX: cancel any running turbo before switching profiles so a
            // held rapid-fire button can't keep firing into the new profile.
            cancelRuntimeJobs()
            hidState = GamepadSnapshot()
            clearBridgedOutputs()
            sendAction(HidAction.GamepadUpdate(hidState))
            val profile = repository.byId(id)
            _playing.value = profile
            // V2 M3 deferred-item — restore the profile's saved flick map
            // (empty map in the spec = keep the built-in default UP=A).
            profile?.spec?.flickMap?.takeIf { it.isNotEmpty() }?.let { saved ->
                _flickMap.value = com.aeropad.console.domain.FlickMapping.fromSpec(saved)
            } ?: run { _flickMap.value = com.aeropad.console.domain.FlickMapping.DEFAULT }
            recordRecent(id)   // ADV S3 — recents quick-access row
        }
    }

    /**
     * V2 M3 — persist the CURRENT flick map into the playing profile
     * (called from the mapping chips; storing is what makes the mapping
     * per-profile instead of per-session).
     */
    private fun persistFlickMap() {
        val playing = _playing.value ?: return
        val updatedSpec = playing.spec.copy(
            flickMap = com.aeropad.console.domain.FlickMapping.toSpec(_flickMap.value)
        )
        _playing.value = playing.copy(spec = updatedSpec)
        viewModelScope.launch {
            runCatching {
                repository.save(
                    playing.id,
                    updatedSpec,
                    isBuiltIn = playing.isBuiltIn
                )
            }
        }
    }

    /** ADV S1 — cancel turbo/arrow jobs + clear latched toggle states. */
    private fun cancelRuntimeJobs() {
        turboJobs.values.forEach { it.cancel() }
        turboJobs.clear()
        arrowJobs.values.forEach { it.cancel() }
        arrowJobs.clear()
        pullJobs.values.forEach { it.cancel() }   // V2 M6
        pullJobs.clear()
        holdJobs.values.forEach { it.cancel() }   // V2 M1 b3
        holdJobs.clear()
        heldArrows.clear()
        _latches.value = emptyMap()
        lastTapAt.clear()
    }

    /** Quick-switch to next profile while playing (wraps). */
    fun playNext(direction: Int) {
        val list = profiles.value
        if (list.size < 2) return
        val current = _playing.value?.id ?: return
        val idx = list.indexOfFirst { it.id == current }
        if (idx < 0) return
        val next = list[(idx + direction + list.size) % list.size]
        play(next.id)
    }

    fun stopPlaying() { pauseLiveInput(); _playing.value=null }

    fun pauseLiveInput() {
        cancelRuntimeJobs()
        setMotionEnabled(false)
        setFlickEnabled(false)   // V2 M3 — stop accelerometer on exit
        setSteerEnabled(false)   // V2 M3 — stop gravity steering on exit
        setProximityEnabled(false) // V2 M3 — stop proximity on exit
        setStrafeEnabled(false)  // V2 M2 — stop auto-strafe on exit
        // BUG FIX: the shift layer used to survive leaving play, so the next
        // session opened with base controls dimmed/invisible because a
        // released shift key never came back.
        _activeLayer.value = 0
        neutralizeHid()
    }

    /**
     * Neutralize the wire state — no stuck buttons/axes on the host.
     * Idempotent: only sends when something is actually non-neutral, and
     * safe to call even while disconnected (HidEngine drops the report).
     */
    fun setNaming(naming: com.aeropad.console.model.gamepad.ButtonNaming) =
        mutate { it.copy(naming = naming) }

    fun setStickSensitivity(value: Int) =
        mutate(withUndo = false) { it.copy(stickSensitivity = value.coerceIn(0, 100)) }

    fun neutralizeHid() {
        val hadGamepadState = hidState != GamepadSnapshot()
        hidState = GamepadSnapshot()
        heldArrows.clear()
        clearBridgedOutputs()
        if (hadGamepadState) {
            sendAction(HidAction.GamepadUpdate(hidState))
        }
    }

    /**
     * BUG FIX: editor-only overlays are per-draft. Test mode, the reach map,
     * the A/B slot, version history and the shift layer used to leak across
     * profiles — a stale A/B slot swapped a foreign layout into the next
     * profile you opened, and a held shift key left the next session stuck on
     * layer 1. Cleared on every draft entry/exit.
     */
    private fun resetEditorAuxState() {
        _testMode.value = false
        _testEvents.value = emptyList()
        _heatmapGrip.value = null
        _abSlot.value = null
        _hasAbSlot.value = false
        _versions.value = emptyList()
        _activeLayer.value = 0
    }

    fun edit(profile: GamepadProfile) {
        draftIsBuiltIn = profile.isBuiltIn
        undoStack.clear(); _canUndo.value = false
        redoStack.clear(); _canRedo.value = false
        _selectedId.value = null
        _previewMode.value = false
        resetEditorAuxState()
        baseline=profile.spec
        _draft.value = profile.id to profile.spec
    }

    fun newProfile() {
        newFromTemplate("blank_landscape")
    }

    /** Launch a fresh editable draft seeded from a genre/steering template or blank orientation. */
    fun newFromTemplate(templateKey: String) {
        draftIsBuiltIn = false
        undoStack.clear(); _canUndo.value = false
        redoStack.clear(); _canRedo.value = false
        _selectedId.value = null
        _previewMode.value = false
        resetEditorAuxState()
        val seed = when (templateKey) {
            "blank_portrait" -> GamepadLayoutSpec(
                name = "Portrait gamepad",
                designAspect = 0.56f,
                tags = listOf("Custom")
            )
            "gta" -> repository.gtaLayout().copy(name = "My GTA Pad")
            "tekken" -> repository.tekkenLayout().copy(name = "My Tekken Pad")
            "racing_analog" -> repository.racingLayout().copy(name = "My Racing (Analog)")
            "racing_buttons" -> repository.racingButtonsLayout().copy(name = "My Racing (Buttons)")
            "fps" -> repository.fpsLayout().copy(name = "My FPS Pad")
            "fighting" -> repository.fightingLayout().copy(name = "My Arcade Pad")
            "casual" -> repository.casualLayout().copy(name = "My Casual Pad")
            else -> GamepadLayoutSpec(
                name = "My gamepad",
                designAspect = GamepadLayoutSpec.TEMPLATE_DESIGN_ASPECT,
                tags = listOf("Custom")
            )
        }.sanitized()
        baseline = seed
        _draft.value = null to seed
    }

    fun duplicate(id: Long) {
        viewModelScope.launch {
            repository.byId(id)?.let {
                // Clamp BEFORE save: sanitized() would otherwise chop the
                // suffix mid-word ("… (cop") on a 40-char name.
                val base = it.spec.name.removeSuffix(" (copy)")
                repository.save(null, it.spec.copy(
                    name = base.take(GamepadLayoutSpec.NAME_MAX - 7) + " (copy)"
                ))
            }
        }
    }

    fun delete(id: Long) {
        viewModelScope.launch { runCatching { repository.delete(id) } }
    }

    // ------------------------------------------------------------------
    // Live HID handling (play mode + editor preview)
    // ------------------------------------------------------------------

    // Turbo/rapid-fire jobs per control id (cancelled on release).
    private val turboJobs = mutableMapOf<String, Job>()

    // ADV S1 — toggle-button latched states per control id.
    // Round 21 — was a plain HashMap the renderer MIRRORED in its own
    // remember{} state; after cancelRuntimeJobs()/neutralize the two
    // inverted (UI showed ON while the wire was OFF). Latch state now lives
    // here as Compose snapshot state the renderer reads during composition,
    // so writes are snapshot-observable and recompose the control.
    private val _latches =
        androidx.compose.runtime.mutableStateOf<Map<String, Boolean>>(emptyMap())
    val latches: androidx.compose.runtime.State<Map<String, Boolean>> get() = _latches
    // ADV S1 — multi-tap: last tap timestamp per control id.
    private val lastTapAt = mutableMapOf<String, Long>()
    // ADV S1 — arrow hold-to-repeat jobs.
    private val arrowJobs = mutableMapOf<String, Job>()

    /** ADV S1 — toggle button: tap flips latched ON/OFF state. */
    fun onToggleButton(control: GamepadControlSpec) {
        val latched = com.aeropad.console.domain.AdvancedControls
            .toggleAfterTap(_latches.value[control.id] ?: false)
        _latches.value = _latches.value + (control.id to latched)
        hidState = GamepadRuntimeCore.withButton(hidState, control.buttonIndex, latched)
        emitHidState()
        haptics.play(control.haptic)
    }

    /** ADV S1 — multi-tap: single tap = primary, double tap = secondary. */
    fun onMultiTap(control: GamepadControlSpec) {
        val now = System.currentTimeMillis()
        val isDouble = now - (lastTapAt[control.id] ?: 0L) <= control.multiTapWindowMs
        lastTapAt[control.id] = if (isDouble) 0L else now
        val index = if (isDouble) control.secondaryButtonIndex else control.buttonIndex
        viewModelScope.launch {
            hidState = GamepadRuntimeCore.withButton(hidState, index, true)
            emitHidState()
            delay(40)
            hidState = GamepadRuntimeCore.withButton(hidState, index, false)
            emitHidState()
        }
        haptics.play(control.haptic)
    }

    /** ADV S1 — radial wheel option chosen: tap that button index. */
    fun onRadialPick(control: GamepadControlSpec, index: Int) {
        viewModelScope.launch {
            hidState = GamepadRuntimeCore.withButton(hidState, index.coerceIn(0, 15), true)
            emitHidState()
            delay(40)
            hidState = GamepadRuntimeCore.withButton(hidState, index.coerceIn(0, 15), false)
            emitHidState()
        }
        haptics.play(control.haptic)
    }

    /** ADV S1 — independent arrow button: press/release one hat direction (multi-touch aware). */
    fun onArrow(control: GamepadControlSpec, pressed: Boolean) {
        arrowJobs.remove(control.id)?.cancel()
        val hat = if (control.diagonalOnly)
            com.aeropad.console.domain.AdvancedControls.diagonalOnly(control.arrowDirection.hat)
        else control.arrowDirection.hat
        if (pressed) {
            if (control.arrowRepeat) {
                arrowJobs[control.id] = viewModelScope.launch {
                    val period = 1000L / control.arrowRepeatRate.coerceIn(2, 30)
                    while (true) {
                        heldArrows[control.id] = hat
                        hidState = GamepadRuntimeCore.withHat(
                            hidState,
                            GamepadRuntimeCore.combineHats(heldArrows.values)
                        )
                        emitHidState()
                        delay(period / 2)
                        heldArrows.remove(control.id)
                        hidState = GamepadRuntimeCore.withHat(
                            hidState,
                            GamepadRuntimeCore.combineHats(heldArrows.values)
                        )
                        emitHidState()
                        delay(period / 2)
                    }
                }
            } else {
                heldArrows[control.id] = hat
                val nextHat = GamepadRuntimeCore.combineHats(heldArrows.values)
                if (hidState.hat != nextHat) {
                    hidState = GamepadRuntimeCore.withHat(hidState, nextHat)
                    emitHidState()
                }
            }
            haptics.play(control.haptic)
        } else {
            heldArrows.remove(control.id)
            val nextHat = GamepadRuntimeCore.combineHats(heldArrows.values)
            if (hidState.hat != nextHat) {
                hidState = GamepadRuntimeCore.withHat(hidState, nextHat)
                emitHidState()
            }
        }
    }

    // V2 MATRIX 6 — pressure-trigger jobs (press-duration = pull depth).
    private val pullJobs = mutableMapOf<String, Job>()

    // V2 MATRIX 1 b3 — duration-to-activate pending jobs.
    private val holdJobs = mutableMapOf<String, Job>()

    /**
     * V2 MATRIX 6 — trigger travel simulation: while held, pull rises
     * 0→1 over triggerTravelMs; overlap thresholds fire stage-1
     * (buttonIndex) then stage-2 (comboSecondIndex). Release drops both.
     * HONESTY: Android touch pressure is unreliable hardware-wide, so
     * travel-by-duration is the documented, real alternative.
     */
    fun onTriggerPull(control: GamepadControlSpec, pressed: Boolean) {
        pullJobs.remove(control.id)?.cancel()
        if (!pressed) {
            hidState = GamepadRuntimeCore.withButton(hidState, control.buttonIndex, false)
            hidState = GamepadRuntimeCore.withButton(hidState, control.comboSecondIndex, false)
            emitHidState()
            return
        }
        haptics.play(control.haptic)
        pullJobs[control.id] = viewModelScope.launch {
            val travel = control.triggerTravelMs.coerceIn(50, 2000).toLong()
            val start = System.currentTimeMillis()
            var l1Sent = false
            var l2Sent = false
            while (true) {
                val pull = ((System.currentTimeMillis() - start).toFloat() / travel).coerceIn(0f, 1f)
                val (l1, l2) = com.aeropad.console.domain.EsportsPrecision
                    .triggerOverlap(pull, control.overlapL1At, control.overlapL2At)
                if (l1 != l1Sent) {
                    l1Sent = l1
                    hidState = GamepadRuntimeCore.withButton(hidState, control.buttonIndex, l1)
                    emitHidState()
                }
                if (l2 != l2Sent) {
                    l2Sent = l2
                    hidState = GamepadRuntimeCore.withButton(hidState, control.comboSecondIndex, l2)
                    emitHidState()
                }
                if (pull >= 1f) break
                delay(16)
            }
        }
    }

    /** ADV S1 — combo zone: zone 0 = buttonIndex (bumper), 1 = comboSecondIndex (trigger). */
    fun onComboZone(control: GamepadControlSpec, zone: Int, pressed: Boolean) {
        val index = if (zone == 0) control.buttonIndex else control.comboSecondIndex
        hidState = GamepadRuntimeCore.withButton(hidState, index, pressed)
        emitHidState()
        if (pressed) haptics.play(control.haptic)
    }

    /** ADV S1 — stick click (L3/R3): long-press on the stick knob. */
    fun onStickClick(control: GamepadControlSpec, pressed: Boolean) {
        if (control.stickClickIndex < 0) return
        hidState = GamepadRuntimeCore.withButton(hidState, control.stickClickIndex, pressed)
        emitHidState()
        if (pressed) haptics.play(control.haptic)
    }

    fun onButton(control: GamepadControlSpec, pressed: Boolean) {
        // V2 MATRIX 6 — travel-mode triggers route to the pull simulator.
        if (control.type == com.aeropad.console.model.gamepad.GamepadControlType.TRIGGER &&
            control.triggerTravelMs > 0
        ) {
            onTriggerPull(control, pressed)
            return
        }
        // V2 MATRIX 1 b3 — duration-to-activate: fire only after the hold
        // threshold; releasing earlier cancels cleanly (no phantom press).
        if (control.holdToActivateMs > 0) {
            if (pressed) {
                holdJobs.remove(control.id)?.cancel()
                holdJobs[control.id] = viewModelScope.launch {
                    delay(control.holdToActivateMs.toLong())
                    hidState = GamepadRuntimeCore.withButton(hidState, control.buttonIndex, true)
                    emitHidState()
                    haptics.play(control.haptic)
                    recordInput(control.label.ifBlank { "B${control.buttonIndex + 1}" })
                }
            } else {
                // Release: cancel a pending (unfired) hold; always send
                // button-up (harmless if it never went down — idempotent).
                holdJobs.remove(control.id)?.cancel()
                hidState = GamepadRuntimeCore.withButton(hidState, control.buttonIndex, false)
                emitHidState()
            }
            return
        }
        if (control.turbo && pressed) {
            // SECTION 5 — turbo: auto-repeat press/release at turboRate Hz
            // while held. One job per control; releasing cancels it.
            turboJobs[control.id]?.cancel()
            turboJobs[control.id] = viewModelScope.launch {
                val period = (1000L / control.turboRate.coerceIn(2, 20))
                while (true) {
                    hidState = GamepadRuntimeCore.withButton(hidState, control.buttonIndex, true)
                    emitHidState()
                    delay(period / 2)
                    hidState = GamepadRuntimeCore.withButton(hidState, control.buttonIndex, false)
                    emitHidState()
                    delay(period / 2)
                }
            }
            return
        }
        if (control.turbo && !pressed) {
            turboJobs.remove(control.id)?.cancel()
            hidState = GamepadRuntimeCore.withButton(hidState, control.buttonIndex, false)
            emitHidState()
            return
        }
        hidState = GamepadRuntimeCore.withButton(hidState, control.buttonIndex, pressed)
        emitHidState()
        // SECTION 8 — per-control haptic pattern on press.
        if (pressed) {
            haptics.play(control.haptic)
            // V2 MATRIX 6 — frame-data history (only when overlay is on).
            recordInput(control.label.ifBlank { "B${control.buttonIndex + 1}" })
        }
    }

    fun onStick(control: GamepadControlSpec, x: Float, y: Float) {
        // ADV S1 pipeline: outer range → square gate → curve+sens → anti-deadzone → deadzone.
        val adv = com.aeropad.console.domain.AdvancedControls
        var px = adv.outerRange(x, control.outerRange)
        var py = adv.outerRange(y, control.outerRange)
        if (control.stickGate == com.aeropad.console.model.gamepad.StickGate.SQUARE) {
            val (gx, gy) = adv.squareGate(px, py)
            px = gx; py = gy
        }
        // SECTION 5 — response curve + per-profile sensitivity before dead zone.
        val sens = ((_playing.value ?: run { null })?.spec?.stickSensitivity
            ?: draft.value?.second?.stickSensitivity ?: 70) / 100f * 1.4f + 0.3f
        var cx = ResponseCurves.apply(px, control.curve) * sens
        var cy = ResponseCurves.apply(py, control.curve) * sens
        if (control.antiDeadZone > 0) {
            cx = adv.antiDeadZone(cx.coerceIn(-1f, 1f), control.antiDeadZone)
            cy = adv.antiDeadZone(cy.coerceIn(-1f, 1f), control.antiDeadZone)
        }
        // V2 MATRIX 6 - esports pipeline: snap -> aim zone -> dpad-mode.
        val esp = com.aeropad.console.domain.EsportsPrecision
        if (control.snapNotches > 0) {
            val (nx, ny) = esp.snapAngles(cx, cy, control.snapNotches)
            cx = nx; cy = ny
        }
        if (control.aimZoneRadius > 0f) {
            val mag = kotlin.math.sqrt(cx * cx + cy * cy)
            cx = esp.aimZone(cx, mag, control.aimZoneRadius, control.aimZoneInner)
            cy = esp.aimZone(cy, mag, control.aimZoneRadius, control.aimZoneInner)
        }
        if (control.stickAsDpad) {
            val hat = esp.stickToHat(cx, cy)
            if (hat != hidState.hat) {
                hidState = GamepadRuntimeCore.withHat(hidState, hat)
                emitHidState()
            }
            return
        }
        hidState = GamepadRuntimeCore.withStick(
            hidState, control.stickSide,
            cx.coerceIn(-1f, 1f), cy.coerceIn(-1f, 1f), control.deadZone
        )
        emitHidState()
    }

    fun onDpadTouch(control: GamepadControlSpec, dx: Float, dy: Float) {
        // ADV S1 — circular style = continuous 8-way; diagonal-only filter.
        var hat = if (control.dpadStyle == com.aeropad.console.model.gamepad.DpadStyle.CIRCULAR) {
            com.aeropad.console.domain.AdvancedControls.circularHat(dx, dy)
        } else {
            GamepadRuntimeCore.hatFromTouch(dx, dy, control.eightWay)
        }
        if (control.diagonalOnly) {
            hat = com.aeropad.console.domain.AdvancedControls.diagonalOnly(hat)
        }
        if (hat != hidState.hat) {
            hidState = GamepadRuntimeCore.withHat(hidState, hat)
            emitHidState()
        }
    }

    fun onDpadRelease(@Suppress("UNUSED_PARAMETER") control: GamepadControlSpec) {
        val fallbackHat = GamepadRuntimeCore.combineHats(heldArrows.values)
        if (hidState.hat != fallbackHat) {
            hidState = GamepadRuntimeCore.withHat(hidState, fallbackHat)
            emitHidState()
        }
    }

    // ------------------------------------------------------------------
    // Editor mutations
    // ------------------------------------------------------------------

    fun selectedControl(): GamepadControlSpec? =
        _draft.value?.second?.controls?.firstOrNull { it.id == _selectedId.value }

    fun select(id: String?) {
        if (!_previewMode.value) _selectedId.value = id
    }

    fun togglePreview() {
        _previewMode.value = !_previewMode.value
        if (_previewMode.value) {
            _selectedId.value = null
        }
        // BUG FIX: neutralize on BOTH transitions — leaving preview with a
        // button held must not leave it pressed on the host.
        neutralizeHid()
    }

    fun beginGesture() = pushUndo()

    private fun pushUndo() {
        _draft.value?.second?.let {
            undoStack.addLast(it)
            while (undoStack.size > UNDO_LIMIT) undoStack.removeFirst()
            _canUndo.value = true
            redoStack.clear()
            _canRedo.value = false
        }
    }

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        _draft.value?.second?.let { cur ->
            redoStack.addLast(cur)
            while (redoStack.size > UNDO_LIMIT) redoStack.removeFirst()
            _canRedo.value = true
        }
        _draft.value = _draft.value?.first to prev
        _canUndo.value = undoStack.isNotEmpty()
        // BUG FIX: undoing past an "add" (or before a revert) left selectedId
        // pointing at a control that no longer exists — the chips row and the
        // properties sheet then showed an empty selection.
        _selectedId.value = _selectedId.value?.takeIf { id ->
            prev.controls.any { it.id == id }
        }
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        _draft.value?.second?.let { cur ->
            undoStack.addLast(cur)
            while (undoStack.size > UNDO_LIMIT) undoStack.removeFirst()
            _canUndo.value = true
        }
        _draft.value = _draft.value?.first to next
        _canRedo.value = redoStack.isNotEmpty()
        _selectedId.value = _selectedId.value?.takeIf { id ->
            next.controls.any { it.id == id }
        }
    }

    private fun mutate(withUndo: Boolean = true, transform: (GamepadLayoutSpec) -> GamepadLayoutSpec) {
        val (id, spec) = _draft.value ?: return
        if (withUndo) pushUndo()
        _draft.value = id to transform(spec).sanitized()
    }

    fun rename(name: String) = mutate { it.copy(name = name.take(GamepadLayoutSpec.NAME_MAX)) }

    fun addControl(type: GamepadControlType) {
        val spec = _draft.value?.second ?: return
        if (spec.controls.size >= GamepadLayoutSpec.MAX_CONTROLS) {
            // Was a silent no-op — tapping "Button" at the limit did nothing.
            _message.value = "Limit of ${GamepadLayoutSpec.MAX_CONTROLS} controls reached. Delete one first."
            return
        }
        val newId = UUID.randomUUID().toString()
        val defaults = when (type) {
            GamepadControlType.BUTTON -> GamepadControlSpec(
                id = newId, type = type, frame = WidgetFrame(0.44f, 0.40f, 0.12f, 0.20f),
                label = "A", buttonIndex = 0
            )
            GamepadControlType.TRIGGER -> GamepadControlSpec(
                id = newId, type = type, frame = WidgetFrame(0.40f, 0.05f, 0.18f, 0.14f),
                shape = com.aeropad.console.model.gamepad.ControlShape.ROUNDED,
                label = "L1", buttonIndex = 4, color = 0xFF1A2238
            )
            GamepadControlType.STICK -> GamepadControlSpec(
                id = newId, type = type, frame = WidgetFrame(0.10f, 0.35f, 0.22f, 0.40f),
                stickSide = StickSide.LEFT
            )
            GamepadControlType.DPAD -> GamepadControlSpec(
                id = newId, type = type, frame = WidgetFrame(0.30f, 0.50f, 0.18f, 0.34f),
                color = 0xFF1A2238
            )
            // ADV S1 — new control types.
            GamepadControlType.ARROW -> GamepadControlSpec(
                id = newId, type = type, frame = WidgetFrame(0.46f, 0.62f, 0.09f, 0.16f),
                label = "▲", color = 0xFF1A2238,
                arrowDirection = com.aeropad.console.model.gamepad.ArrowDirection.UP
            )
            GamepadControlType.COMBO -> GamepadControlSpec(
                id = newId, type = type, frame = WidgetFrame(0.02f, 0.04f, 0.16f, 0.26f),
                shape = com.aeropad.console.model.gamepad.ControlShape.ROUNDED,
                label = "L", buttonIndex = 4, comboSecondIndex = 6, color = 0xFF1A2238
            )
        }
        mutate { it.copy(controls = it.controls + defaults.sanitized()) }
        _selectedId.value = newId
    }

    fun removeSelected() {
        val id = _selectedId.value ?: return
        mutate { spec -> spec.copy(controls = spec.controls.filterNot { it.id == id }) }
        _selectedId.value = null
    }

    fun updateSelected(withUndo: Boolean = true, transform: (GamepadControlSpec) -> GamepadControlSpec) {
        val id = _selectedId.value ?: return
        mutate(withUndo) { spec ->
            spec.copy(controls = spec.controls.map {
                if (it.id == id) transform(it).sanitized() else it
            })
        }
    }

    /** Continuous drag/resize — undo captured once at gesture start. */
    fun moveSelected(x: Float, y: Float) = updateSelected(withUndo = false) {
        // ADV S2 — magnetic grid snap while dragging.
        val grid = _draft.value?.second?.gridSize ?: 0f
        it.copy(frame = it.frame.copy(
            x = com.aeropad.console.domain.LayoutIntelligence.snap(x, grid),
            y = com.aeropad.console.domain.LayoutIntelligence.snap(y, grid)
        ).sanitized())
    }

    // ------------------------------------------------------------------
    // ADV SECTION 2 — layout intelligence
    // ------------------------------------------------------------------

    fun setGridSize(size: Float) = mutate(withUndo = false) { it.copy(gridSize = size.coerceIn(0f, 0.25f)) }

    /** V2 MATRIX 1 b5 — anchor selected control to a canvas position. */
    fun anchorSelected(anchor: com.aeropad.console.domain.AnchorLayout.Anchor) {
        val id = _selectedId.value ?: return
        mutate { com.aeropad.console.domain.AnchorLayout.anchor(it, id, anchor) }
    }

    /** Symmetry tool: mirrored copy of the selected control on the other side. */
    fun mirrorSelected() {
        val control = selectedControl() ?: return
        val spec = _draft.value?.second ?: return
        if (spec.controls.size >= GamepadLayoutSpec.MAX_CONTROLS) {
            _message.value = "Limit of ${GamepadLayoutSpec.MAX_CONTROLS} controls reached. Delete one first."
            return
        }
        val newId = UUID.randomUUID().toString()
        mutate { it.copy(controls = it.controls +
            com.aeropad.console.domain.LayoutIntelligence.mirrorCopy(control, newId)) }
        _selectedId.value = newId
    }

    /** One-tap handedness flip of the whole layout. */
    fun mirrorWholeLayout() =
        mutate { com.aeropad.console.domain.LayoutIntelligence.mirrorLayout(it) }

    /** Duplicate the selected control with a smart in-bounds offset. */
    fun duplicateSelected() {
        val control = selectedControl() ?: return
        val spec = _draft.value?.second ?: return
        if (spec.controls.size >= GamepadLayoutSpec.MAX_CONTROLS) {
            _message.value = "Limit of ${GamepadLayoutSpec.MAX_CONTROLS} controls reached. Delete one first."
            return
        }
        val newId = UUID.randomUUID().toString()
        val f = control.frame.sanitized()
        val nx = (f.x + 0.04f).coerceIn(0f, (1f - f.w).coerceAtLeast(0f))
        val ny = (f.y + 0.04f).coerceIn(0f, (1f - f.h).coerceAtLeast(0f))
        val copy = control.copy(id = newId, frame = f.copy(x = nx, y = ny)).sanitized()
        mutate { it.copy(controls = it.controls + copy) }
        _selectedId.value = newId
    }

    /** Precision step nudge for fine alignment without finger-drag jitter. */
    fun nudgeSelected(dx: Float, dy: Float) {
        updateSelected(withUndo = true) { c ->
            val f = c.frame.sanitized()
            val nx = (f.x + dx).coerceIn(0f, (1f - f.w).coerceAtLeast(0f))
            val ny = (f.y + dy).coerceIn(0f, (1f - f.h).coerceAtLeast(0f))
            c.copy(frame = f.copy(x = nx, y = ny).sanitized())
        }
    }

    /** Proportional scale around the control's center. */
    fun scaleSelected(factor: Float) {
        updateSelected(withUndo = true) { c ->
            val f = c.frame.sanitized()
            val nw = (f.w * factor).coerceIn(WidgetFrame.MIN_SIZE, 0.65f)
            val nh = (f.h * factor).coerceIn(WidgetFrame.MIN_SIZE, 0.85f)
            val cx = f.x + f.w / 2f
            val cy = f.y + f.h / 2f
            val nx = (cx - nw / 2f).coerceIn(0f, (1f - nw).coerceAtLeast(0f))
            val ny = (cy - nh / 2f).coerceIn(0f, (1f - nh).coerceAtLeast(0f))
            c.copy(frame = f.copy(x = nx, y = ny, w = nw, h = nh).sanitized())
        }
    }

    /** Center selected control on the horizontal and/or vertical deck axis. */
    fun centerSelectedAxis(horizontal: Boolean, vertical: Boolean) {
        updateSelected(withUndo = true) { c ->
            val f = c.frame.sanitized()
            val nx = if (horizontal) ((1f - f.w) / 2f).coerceAtLeast(0f) else f.x
            val ny = if (vertical) ((1f - f.h) / 2f).coerceAtLeast(0f) else f.y
            c.copy(frame = f.copy(x = nx, y = ny).sanitized())
        }
    }

    /** Set authored canvas aspect (e.g. 1.8f landscape, 0.56f portrait, 0f fit window). */
    fun setDesignAspect(aspect: Float) =
        mutate { it.copy(designAspect = aspect.coerceIn(0f, 3f)) }

    /** Clamp and grid-snap every control in the current draft. */
    fun tidyBounds() = mutate { spec ->
        val grid = spec.gridSize
        spec.copy(
            controls = spec.controls.map { c ->
                val f = c.frame.sanitized()
                val sx = com.aeropad.console.domain.LayoutIntelligence.snap(f.x, grid)
                    .coerceIn(0f, (1f - f.w).coerceAtLeast(0f))
                val sy = com.aeropad.console.domain.LayoutIntelligence.snap(f.y, grid)
                    .coerceIn(0f, (1f - f.h).coerceAtLeast(0f))
                c.copy(frame = f.copy(x = sx, y = sy).sanitized())
            }
        )
    }

    /**
     * One-tap steering mode switcher: swaps a Left Analog Stick into paired
     * Left/Right steering buttons (◀ / ▶), or converts Left/Right arrow buttons
     * back into a smooth Left Analog Stick.
     */
    fun swapSteeringMode() {
        val spec = _draft.value?.second ?: return
        val leftStick = spec.controls.firstOrNull {
            it.type == GamepadControlType.STICK && it.stickSide == StickSide.LEFT
        }
        if (leftStick != null) {
            if (spec.controls.size + 1 > GamepadLayoutSpec.MAX_CONTROLS) {
                _message.value = "Need 1 free control slot to split stick into L/R buttons."
                return
            }
            val leftBtn = GamepadControlSpec(
                id = UUID.randomUUID().toString(),
                type = GamepadControlType.ARROW,
                frame = WidgetFrame(0.03f, 0.42f, 0.17f, 0.42f),
                shape = com.aeropad.console.model.gamepad.ControlShape.ROUNDED,
                label = "◀",
                color = 0xFF2F6BFF,
                arrowDirection = com.aeropad.console.model.gamepad.ArrowDirection.LEFT
            ).sanitized()
            val rightBtn = GamepadControlSpec(
                id = UUID.randomUUID().toString(),
                type = GamepadControlType.ARROW,
                frame = WidgetFrame(0.23f, 0.42f, 0.17f, 0.42f),
                shape = com.aeropad.console.model.gamepad.ControlShape.ROUNDED,
                label = "▶",
                color = 0xFF2F6BFF,
                arrowDirection = com.aeropad.console.model.gamepad.ArrowDirection.RIGHT
            ).sanitized()
            val updatedTags = (spec.tags - "Analog" + "Buttons").distinct().take(6)
            mutate { s ->
                s.copy(
                    controls = s.controls.filterNot { it.id == leftStick.id } + listOf(leftBtn, rightBtn),
                    tags = updatedTags
                )
            }
            _selectedId.value = leftBtn.id
            _message.value = "Switched steering to Left / Right buttons (◀ ▶)."
        } else {
            val lrArrows = spec.controls.filter {
                it.type == GamepadControlType.ARROW &&
                    (it.arrowDirection == com.aeropad.console.model.gamepad.ArrowDirection.LEFT ||
                        it.arrowDirection == com.aeropad.console.model.gamepad.ArrowDirection.RIGHT)
            }
            if (lrArrows.isEmpty() && spec.controls.size >= GamepadLayoutSpec.MAX_CONTROLS) {
                _message.value = "Limit of ${GamepadLayoutSpec.MAX_CONTROLS} controls reached."
                return
            }
            val stick = GamepadControlSpec(
                id = UUID.randomUUID().toString(),
                type = GamepadControlType.STICK,
                frame = WidgetFrame(0.04f, 0.28f, 0.25f, 0.48f),
                stickSide = StickSide.LEFT,
                color = 0xFF29C5FF,
                deadZone = 5
            ).sanitized()
            val dropIds = lrArrows.map { it.id }.toSet()
            val updatedTags = (spec.tags - "Buttons" + "Analog").distinct().take(6)
            mutate { s ->
                s.copy(
                    controls = s.controls.filterNot { it.id in dropIds } + stick,
                    tags = updatedTags
                )
            }
            _selectedId.value = stick.id
            _message.value = "Switched steering to Analog Stick."
        }
    }

    /** Add a pre-configured multi-control cluster in one tap. */
    fun addQuickKit(kit: String) {
        val spec = _draft.value?.second ?: return
        val items: List<GamepadControlSpec> = when (kit) {
            "abxy" -> listOf(
                GamepadControlSpec(
                    id = UUID.randomUUID().toString(), type = GamepadControlType.BUTTON,
                    frame = WidgetFrame(0.81f, 0.56f, 0.09f, 0.16f),
                    shape = com.aeropad.console.model.gamepad.ControlShape.CIRCLE,
                    label = "A", buttonIndex = 0, color = com.aeropad.console.model.gamepad.FacePalette.A
                ),
                GamepadControlSpec(
                    id = UUID.randomUUID().toString(), type = GamepadControlType.BUTTON,
                    frame = WidgetFrame(0.90f, 0.39f, 0.09f, 0.16f),
                    shape = com.aeropad.console.model.gamepad.ControlShape.CIRCLE,
                    label = "B", buttonIndex = 1, color = com.aeropad.console.model.gamepad.FacePalette.B
                ),
                GamepadControlSpec(
                    id = UUID.randomUUID().toString(), type = GamepadControlType.BUTTON,
                    frame = WidgetFrame(0.72f, 0.39f, 0.09f, 0.16f),
                    shape = com.aeropad.console.model.gamepad.ControlShape.CIRCLE,
                    label = "X", buttonIndex = 2, color = com.aeropad.console.model.gamepad.FacePalette.X
                ),
                GamepadControlSpec(
                    id = UUID.randomUUID().toString(), type = GamepadControlType.BUTTON,
                    frame = WidgetFrame(0.81f, 0.22f, 0.09f, 0.16f),
                    shape = com.aeropad.console.model.gamepad.ControlShape.CIRCLE,
                    label = "Y", buttonIndex = 3, color = com.aeropad.console.model.gamepad.FacePalette.Y
                )
            )
            "lr_steer" -> listOf(
                GamepadControlSpec(
                    id = UUID.randomUUID().toString(), type = GamepadControlType.ARROW,
                    frame = WidgetFrame(0.03f, 0.44f, 0.16f, 0.38f),
                    shape = com.aeropad.console.model.gamepad.ControlShape.ROUNDED,
                    label = "◀", color = 0xFF2F6BFF,
                    arrowDirection = com.aeropad.console.model.gamepad.ArrowDirection.LEFT
                ),
                GamepadControlSpec(
                    id = UUID.randomUUID().toString(), type = GamepadControlType.ARROW,
                    frame = WidgetFrame(0.22f, 0.44f, 0.16f, 0.38f),
                    shape = com.aeropad.console.model.gamepad.ControlShape.ROUNDED,
                    label = "▶", color = 0xFF2F6BFF,
                    arrowDirection = com.aeropad.console.model.gamepad.ArrowDirection.RIGHT
                )
            )
            "pedals" -> listOf(
                GamepadControlSpec(
                    id = UUID.randomUUID().toString(), type = GamepadControlType.BUTTON,
                    frame = WidgetFrame(0.83f, 0.46f, 0.14f, 0.46f),
                    shape = com.aeropad.console.model.gamepad.ControlShape.ROUNDED,
                    label = "GAS", buttonIndex = 0, color = 0xFF2ECC71
                ),
                GamepadControlSpec(
                    id = UUID.randomUUID().toString(), type = GamepadControlType.BUTTON,
                    frame = WidgetFrame(0.66f, 0.52f, 0.14f, 0.40f),
                    shape = com.aeropad.console.model.gamepad.ControlShape.ROUNDED,
                    label = "BRK", buttonIndex = 1, color = 0xFFE74C3C
                ),
                GamepadControlSpec(
                    id = UUID.randomUUID().toString(), type = GamepadControlType.BUTTON,
                    frame = WidgetFrame(0.49f, 0.62f, 0.14f, 0.30f),
                    shape = com.aeropad.console.model.gamepad.ControlShape.ROUNDED,
                    label = "REV", buttonIndex = 3, color = 0xFFF5A623
                ),
                GamepadControlSpec(
                    id = UUID.randomUUID().toString(), type = GamepadControlType.BUTTON,
                    frame = WidgetFrame(0.66f, 0.24f, 0.14f, 0.22f),
                    shape = com.aeropad.console.model.gamepad.ControlShape.ROUNDED,
                    label = "H-BRK", buttonIndex = 6, color = 0xFFE67E22
                )
            )
            "shoulders" -> listOf(
                GamepadControlSpec(
                    id = UUID.randomUUID().toString(), type = GamepadControlType.TRIGGER,
                    frame = WidgetFrame(0.02f, 0.03f, 0.13f, 0.13f),
                    shape = com.aeropad.console.model.gamepad.ControlShape.ROUNDED,
                    label = "L2", buttonIndex = 6, color = 0xFF1A2238
                ),
                GamepadControlSpec(
                    id = UUID.randomUUID().toString(), type = GamepadControlType.TRIGGER,
                    frame = WidgetFrame(0.17f, 0.03f, 0.13f, 0.13f),
                    shape = com.aeropad.console.model.gamepad.ControlShape.ROUNDED,
                    label = "L1", buttonIndex = 4, color = 0xFF24304D
                ),
                GamepadControlSpec(
                    id = UUID.randomUUID().toString(), type = GamepadControlType.TRIGGER,
                    frame = WidgetFrame(0.70f, 0.03f, 0.13f, 0.13f),
                    shape = com.aeropad.console.model.gamepad.ControlShape.ROUNDED,
                    label = "R1", buttonIndex = 5, color = 0xFF24304D
                ),
                GamepadControlSpec(
                    id = UUID.randomUUID().toString(), type = GamepadControlType.TRIGGER,
                    frame = WidgetFrame(0.85f, 0.03f, 0.13f, 0.13f),
                    shape = com.aeropad.console.model.gamepad.ControlShape.ROUNDED,
                    label = "R2", buttonIndex = 7, color = 0xFF1A2238
                )
            )
            else -> emptyList()
        }.map { it.sanitized() }
        if (items.isEmpty()) return
        if (spec.controls.size + items.size > GamepadLayoutSpec.MAX_CONTROLS) {
            _message.value = "Not enough free slots (${GamepadLayoutSpec.MAX_CONTROLS - spec.controls.size} left)."
            return
        }
        mutate { it.copy(controls = it.controls + items) }
        _selectedId.value = items.last().id
    }

    /** Live spacing warnings (mis-tap risk pairs). */
    fun spacingWarnings(): List<com.aeropad.console.domain.LayoutIntelligence.SpacingWarning> =
        _draft.value?.second?.let {
            com.aeropad.console.domain.LayoutIntelligence.spacingWarnings(it)
        } ?: emptyList()

    /** Alignment guides for the control being dragged. */
    fun alignmentGuides(id: String): com.aeropad.console.domain.LayoutIntelligence.AlignmentGuides? =
        _draft.value?.second?.let {
            com.aeropad.console.domain.LayoutIntelligence.alignmentGuides(it, id)
        }

    // Thumb-reach heatmap overlay state (editor only, not persisted).
    private val _heatmapGrip = MutableStateFlow<com.aeropad.console.domain.LayoutIntelligence.GripStyle?>(null)
    val heatmapGrip: StateFlow<com.aeropad.console.domain.LayoutIntelligence.GripStyle?> = _heatmapGrip.asStateFlow()
    fun setHeatmapGrip(grip: com.aeropad.console.domain.LayoutIntelligence.GripStyle?) { _heatmapGrip.value = grip }

    // ------------------------------------------------------------------
    // ADV S2 — shift layer (Fn-style second layer)
    // ------------------------------------------------------------------

    /** Which layer is live while playing: 0 = base, 1 = shift held. */
    private val _activeLayer = MutableStateFlow(0)
    val activeLayer: StateFlow<Int> = _activeLayer.asStateFlow()

    fun setSelectedLayer(layer: Int) = updateSelected { it.copy(layer = layer.coerceIn(0, 1)) }

    fun setSelectedAsShift() {
        val id = _selectedId.value ?: return
        mutate { it.copy(shiftControlId = if (it.shiftControlId == id) "" else id) }
    }

    /** Called by the renderer when the shift control is pressed/released. */
    fun onShift(pressed: Boolean) { _activeLayer.value = if (pressed) 1 else 0 }

    // ------------------------------------------------------------------
    // ADV S2 — Test Mode: real HID keycode display + measured latency
    // ------------------------------------------------------------------

    data class TestEvent(
        val label: String,
        /** Human-readable wire description, e.g. "button 3 ↓ (bit 2, btnLo=0x04)". */
        val wire: String,
        /** REAL measured enqueue→post-send duration in microseconds. */
        val latencyUs: Long,
        val at: Long = System.currentTimeMillis()
    )

    private val _testMode = MutableStateFlow(false)
    val testMode: StateFlow<Boolean> = _testMode.asStateFlow()
    fun setTestMode(on: Boolean) { _testMode.value = on; if (!on) _testEvents.value = emptyList() }

    private val _testEvents = MutableStateFlow<List<TestEvent>>(emptyList())
    val testEvents: StateFlow<List<TestEvent>> = _testEvents.asStateFlow()

    /**
     * Records a REAL test event: wire bytes come from the actual
     * HidReportBuilder output for the current snapshot; latency is the
     * measured time for the send call to be dispatched (System.nanoTime
     * around the sendAction handoff — real, not simulated).
     */
    private fun recordTestEvent(label: String, describe: String) {
        if (!_testMode.value) return
        val report = com.aeropad.console.hid.HidReportBuilder.gamepad(hidState)
        val hex = report.joinToString(" ") { String.format("%02X", it) }
        val t0 = System.nanoTime()
        emitHidState()
        val dispatchUs = (System.nanoTime() - t0) / 1000
        _testEvents.value = (listOf(
            TestEvent(label, "$describe  [${hex}]", dispatchUs)
        ) + _testEvents.value).take(30)
    }

    fun testPress(control: GamepadControlSpec, pressed: Boolean) {
        hidState = GamepadRuntimeCore.withButton(hidState, control.buttonIndex, pressed)
        recordTestEvent(
            control.label.ifBlank { "B${control.buttonIndex + 1}" },
            "HID btn ${control.buttonIndex + 1} ${if (pressed) "↓" else "↑"}"
        )
    }

    fun resizeSelected(w: Float, h: Float) = updateSelected(withUndo = false) {
        it.copy(frame = it.frame.copy(
            w = w.coerceAtLeast(WidgetFrame.MIN_SIZE),
            h = h.coerceAtLeast(WidgetFrame.MIN_SIZE)
        ).sanitized())
    }

    /** Save current draft (if needed) and jump straight into full-screen Play. */
    fun saveAndPlayDraft() {
        val (rowId, spec) = _draft.value ?: return
        if (_saving.value) return
        // Unchanged built-in template -> launch directly without creating a duplicate copy.
        if (draftIsBuiltIn && spec == baseline && rowId != null) {
            neutralizeHid()
            cancelRuntimeJobs()
            baseline = null
            resetEditorAuxState()
            _draft.value = null
            _selectedId.value = null
            _previewMode.value = false
            play(rowId)
            return
        }
        _saving.value = true
        viewModelScope.launch {
            runCatching {
                if (draftIsBuiltIn) {
                    repository.save(null, spec.copy(name = spec.name.take(GamepadLayoutSpec.NAME_MAX - 9) + " (custom)"))
                } else {
                    if (rowId != null) {
                        repository.byId(rowId)?.let { existing ->
                            if (existing.spec != spec) versionStore.push(rowId, existing.spec)
                        }
                    }
                    repository.save(rowId, spec)
                }
            }.onSuccess { savedId ->
                baseline = null
                draftIsBuiltIn = false
                resetEditorAuxState()
                _draft.value = null
                _selectedId.value = null
                _previewMode.value = false
                neutralizeHid()
                cancelRuntimeJobs()
                play(savedId)
            }.onFailure {
                Timber.e(it, "gamepad saveAndPlay failed")
                _message.value = "Could not save before playing."
            }
            _saving.value = false
        }
    }

    fun closeDraft() {
        if(_saving.value)return
        neutralizeHid();cancelRuntimeJobs();baseline=null
        resetEditorAuxState()
        _draft.value = null
        _selectedId.value = null
        _previewMode.value = false
    }

    fun saveDraft() {
        val (rowId, spec) = _draft.value ?: return
        if(_saving.value)return
        _saving.value=true
        viewModelScope.launch {
            runCatching {
                if (draftIsBuiltIn) {
                    repository.save(null, spec.copy(name = spec.name.take(GamepadLayoutSpec.NAME_MAX-9) + " (custom)"))
                } else {
                    // ADV S3 — versioning: archive the CURRENT stored spec
                    // before overwriting, so users can revert bad edits.
                    if (rowId != null) {
                        repository.byId(rowId)?.let { existing ->
                            if (existing.spec != spec) versionStore.push(rowId, existing.spec)
                        }
                    }
                    repository.save(rowId, spec)
                }
            }.onSuccess {id ->
                val current=_draft.value
                baseline=spec;draftIsBuiltIn=false
                if(current?.second==spec){_draft.value=null;neutralizeHid();cancelRuntimeJobs();_message.value="Gamepad saved."}
                else if(current!=null){_draft.value=id to current.second;_message.value="Earlier edits saved. Save again to keep the latest changes."}
            }.onFailure {
                Timber.e(it,"gamepad save failed");_message.value="Could not save. Your gamepad edits are still here."
            }
            _saving.value=false
        }
    }

    // ------------------------------------------------------------------
    // ADV SECTION 3 — versioning / A-B compare / favorites / tags / search
    // ------------------------------------------------------------------

    /** Version history of the profile being edited (newest first). */
    private val _versions = MutableStateFlow<List<GamepadLayoutSpec>>(emptyList())
    val versions: StateFlow<List<GamepadLayoutSpec>> = _versions.asStateFlow()

    fun loadVersions() {
        val rowId = _draft.value?.first ?: return
        _versions.value = versionStore.versions(rowId)
    }

    /** Revert the draft to a stored version (current draft goes to undo). */
    fun revertTo(version: GamepadLayoutSpec) {
        pushUndo()
        val restored = version.sanitized()
        _draft.value = _draft.value?.first to restored
        // The selected control may not exist in the reverted layout.
        _selectedId.value = _selectedId.value?.takeIf { id ->
            restored.controls.any { it.id == id }
        }
        _message.value = "Reverted — Save to keep this version."
    }

    // A/B comparison: hold slot B; toggle swaps draft <-> B instantly.
    private val _abSlot = MutableStateFlow<GamepadLayoutSpec?>(null)
    val hasAbSlot: StateFlow<Boolean> get() = _hasAbSlot
    private val _hasAbSlot = MutableStateFlow(false)

    fun setAbSlot() {
        _abSlot.value = _draft.value?.second
        _hasAbSlot.value = _abSlot.value != null
        _message.value = "Layout stored as B — edit freely, then toggle A/B."
    }

    fun toggleAb() {
        val b = _abSlot.value ?: return
        val current = _draft.value?.second ?: return
        _abSlot.value = current
        _draft.value = _draft.value?.first to b
    }

    // ----- Favorites / recents (CSV in DataStore, same codec as themes) -----

    val appSettings: StateFlow<com.aeropad.console.model.AppSettings> =
        settingsStore.appSettings.stateIn(viewModelScope, SharingStarted.Eagerly, com.aeropad.console.model.AppSettings())

    fun toggleFavorite(id: Long) {
        viewModelScope.launch {
            // Round 16 — transform the stored value, not a stale flow snapshot.
            settingsStore.mutateApp { cur ->
                cur.copy(
                    favoriteGamepads = com.aeropad.console.domain.CsvListCodec
                        .toggle(cur.favoriteGamepads, id.toString())
                )
            }
        }
    }

    fun isFavorite(id: Long): Boolean =
        com.aeropad.console.domain.CsvListCodec.contains(appSettings.value.favoriteGamepads, id.toString())

    private fun recordRecent(id: Long) {
        viewModelScope.launch {
            settingsStore.mutateApp { cur ->
                cur.copy(
                    recentGamepads = com.aeropad.console.domain.CsvListCodec
                        .push(cur.recentGamepads, id.toString())
                )
            }
        }
    }

    // ----- Tags + search -----

    fun toggleTag(tag: String) = mutate {
        it.copy(tags = if (tag in it.tags) it.tags - tag else it.tags + tag)
    }

    private val _profileQuery = MutableStateFlow("")
    val profileQuery: StateFlow<String> = _profileQuery.asStateFlow()
    fun setProfileQuery(q: String) { _profileQuery.value = q }

    private val _tagFilter = MutableStateFlow<String?>(null)
    val tagFilter: StateFlow<String?> = _tagFilter.asStateFlow()
    fun setTagFilter(tag: String?) { _tagFilter.value = tag }

    /** Profiles filtered by search text + tag, favorites first. */
    val filteredProfiles: StateFlow<List<GamepadProfile>> =
        kotlinx.coroutines.flow.combine(
            profiles, _profileQuery, _tagFilter, appSettings
        ) { list, q, tag, settings ->
            val favs = com.aeropad.console.domain.CsvListCodec.decode(settings.favoriteGamepads)
            list.filter { p ->
                (q.isBlank() || p.spec.name.contains(q, true) ||
                    p.spec.tags.any { it.contains(q, true) }) &&
                    (tag == null || tag in p.spec.tags)
            }.sortedByDescending { it.id.toString() in favs }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Recently played profiles resolved against the live list. */
    val recentProfiles: StateFlow<List<GamepadProfile>> =
        kotlinx.coroutines.flow.combine(profiles, appSettings) { list, settings ->
            com.aeropad.console.domain.CsvListCodec.decode(settings.recentGamepads)
                .mapNotNull { idStr -> list.firstOrNull { it.id.toString() == idStr } }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /**
     * ADV S3 — contextual suggestion from the REAL connected host device:
     * classifies by name captured from the live HID connection state.
     */
    val suggestedTags: StateFlow<List<String>> = observeConnection()
        .map { state ->
            val name = (state as? com.aeropad.console.model.HidConnectionState.Connected)?.device?.name ?: ""
            if (name.isBlank()) emptyList()
            else com.aeropad.console.domain.ProfileSuggester.suggestedTags(
                com.aeropad.console.domain.ProfileSuggester.classify(0, name)
            )
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // ------------------------------------------------------------------
    // Import / export
    // ------------------------------------------------------------------

    fun requestExport(id: Long) {
        viewModelScope.launch {
            val profile = repository.byId(id)
            val json = repository.exportJson(id)
            if (profile != null && json != null) {
                val name = profile.spec.name
                    .replace(Regex("[^A-Za-z0-9 _-]"), "").ifBlank { "gamepad" }
                    .replace(' ', '_') + ".bpgamepad.json"
                _exportPayload.value = name to json
            } else _message.value = "Export failed."
        }
    }

    fun consumeExport() { _exportPayload.value = null }

    fun importFromJson(raw: String?) {
        viewModelScope.launch {
            if (raw.isNullOrBlank()) { _message.value = "Import failed - empty file."; return@launch }
            try {
                val id=repository.importJson(raw)
                _message.value=if(id!=null)"Gamepad imported." else "Not a valid gamepad profile. Choose an exported controller JSON file."
            } catch(e:Exception){if(e is kotlinx.coroutines.CancellationException)throw e;_message.value="Could not save the imported gamepad. Check your storage."}
        }
    }

    fun consumeMessage() { _message.value = null }

    override fun onCleared() {
        // BUGFIX: never leave stuck inputs or sensor jobs running when the VM dies.
        cancelRuntimeJobs()
        motionJob?.cancel()
        decayJob?.cancel()
        flickJob?.cancel()
        steerJob?.cancel()
        proximityJob?.cancel()
        strafeJob?.cancel()
        clearBridgedOutputs()
        if (hidState != GamepadSnapshot()) {
            hidState = GamepadSnapshot()
            sendAction(HidAction.GamepadUpdate(GamepadSnapshot()))
        }
        super.onCleared()
    }
}
