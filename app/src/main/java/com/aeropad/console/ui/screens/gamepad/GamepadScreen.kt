package com.aeropad.console.ui.screens.gamepad

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import com.aeropad.console.ui.studio.StudioTopAppBar as TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.aeropad.console.di.studioViewModel
import com.aeropad.console.model.DpadDirection
import com.aeropad.console.model.GamepadButton
import com.aeropad.console.model.GamepadMappingMode
import com.aeropad.console.model.HidDescriptorMode
import com.aeropad.console.model.gamepad.FacePalette
import com.aeropad.console.ui.components.toComposeColor
import com.aeropad.console.ui.components.KeyCard
import com.aeropad.console.ui.components.NotConnectedBanner
import com.aeropad.console.ui.components.rememberHaptic
import com.aeropad.console.viewmodel.RemoteControlViewModel
import com.aeropad.console.viewmodel.SettingsViewModel
import kotlin.math.roundToInt

/**
 * Gamepad: virtual left stick (drag), D-pad, ABXY, shoulder + menu buttons.
 * Behavior depends on the mapping mode in Settings (HID / keyboard / hybrid).
 * Gamepad state resets to neutral when leaving the screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GamepadScreen(
    onBack: () -> Unit,
    onOpenBuilder: (() -> Unit)? = null,
    viewModel: RemoteControlViewModel = studioViewModel()
) {
    val isConnected by viewModel.isConnected.collectAsStateWithLifecycle()
    val gamepadSettings by viewModel.gamepadSettings.collectAsStateWithLifecycle()
    val vibration by viewModel.vibrationsEnabled.collectAsStateWithLifecycle()
    val haptic = rememberHaptic(vibration)
    val scope = rememberCoroutineScope()
    // Round 7 — Pro gamepad.
    val settingsVm: SettingsViewModel = studioViewModel()
    val appSettings by settingsVm.app.collectAsStateWithLifecycle()
    val profiles by viewModel.gamepadProfiles.profiles.collectAsStateWithLifecycle()
    var showPro by remember { mutableStateOf(false) }

    // Round 20 — one selection path for both orientations, so the mode tabs
    // behave identically in portrait and landscape.
    val modeTabs = listOf("HID gamepad", "Keyboard", "Hybrid")
    val modeSelected = when (gamepadSettings.mappingMode) {
        GamepadMappingMode.HID_GAMEPAD -> "HID gamepad"
        GamepadMappingMode.KEYBOARD_FALLBACK -> "Keyboard"
        GamepadMappingMode.MOUSE_KEYBOARD -> "Hybrid"
    }
    val onSelectMode: (String) -> Unit = { mode ->
        viewModel.resetGamepad()
        settingsVm.setGamepadMode(
            when (mode) {
                "Keyboard" -> GamepadMappingMode.KEYBOARD_FALLBACK
                "Hybrid" -> GamepadMappingMode.MOUSE_KEYBOARD
                else -> GamepadMappingMode.HID_GAMEPAD
            }
        )
    }

    // Gyro aim / tilt steering: sensors live only while enabled.
    val motionOn = gamepadSettings.gyroAim || gamepadSettings.tiltSteer
    val owner=androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(owner,motionOn) {
        if(motionOn)owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            viewModel.motionSource.start()
            try { viewModel.motionSource.motion.collect { m -> viewModel.onMotion(m.steer,m.aimX,m.aimY) } }
            finally { viewModel.motionSource.stop();viewModel.resetGamepad() }
        }
    }
    DisposableEffect(owner,viewModel) {
        val observer=androidx.lifecycle.LifecycleEventObserver { _,event-> if(event==androidx.lifecycle.Lifecycle.Event.ON_PAUSE)viewModel.resetGamepad() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer);viewModel.resetGamepad();viewModel.motionSource.stop() }
    }

    // Round 14 — landscape a 64 dp app bar + a 50 dp banner left the pad ~156 dp
    // of usable height, which clipped the A button and both triggers. Chrome
    // goes before the controller: landscape drops the app bar entirely and
    // floats a small back chip in its place.
    val fullBleedPad = com.aeropad.console.ui.components.isLandscape()
    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            if (!fullBleedPad) TopAppBar(
                title = { Text("Gamepad") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (onOpenBuilder != null) {
                        AssistChip(
                            onClick = onOpenBuilder,
                            label = { Text("Gamepad Builder") },
                            modifier = Modifier.padding(end = 8.dp)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(if (fullBleedPad) 8.dp else 16.dp)
                // Round 14 - must NOT scroll here. A vertically scrollable
                // Column is measured with unbounded height, so the pad's
                // weight(1f) had nothing to resolve against and every cluster
                // inside was clipped into slivers (A became a green sliver, the
                // d-pad lost three arrows) regardless of scale factor. The
                // block is scaled to fit the window instead.
        ) {
            if (fullBleedPad) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    Text(
                        "Gamepad",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    // Round 20 — feature parity: the mapping-mode tabs were
                    // portrait-only, so rotating dropped mode selection.
                    // FilterTabs scrolls internally, so narrow widths clip
                    // nothing. Same label as portrait ("Gamepad Builder").
                    com.aeropad.console.ui.studio.FilterTabs(
                        modeTabs,
                        modeSelected,
                        onSelectMode,
                        modifier = Modifier.weight(1f)
                    )
                    if (onOpenBuilder != null) {
                        AssistChip(
                            onClick = onOpenBuilder,
                            label = { Text("Gamepad Builder") },
                            modifier = Modifier.padding(end = 4.dp)
                        )
                    }
                }
            }

            NotConnectedBanner(!isConnected)
            if (isConnected &&
                !fullBleedPad &&
                appSettings.effectiveDescriptorMode() == HidDescriptorMode.DESKTOP &&
                gamepadSettings.mappingMode == GamepadMappingMode.HID_GAMEPAD
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Desktop / Mac HID mode is active.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { settingsVm.setHidDescriptorMode(HidDescriptorMode.GAMEPAD) }
                    ) {
                        Text("Enable Gamepad HID")
                    }
                }
            }
            // Round 14 — in landscape this line competed with the pad for a
            // ~270 dp tall window; the mode is also shown in Settings, so it is
            // portrait-only now.
            val landscapePad = com.aeropad.console.ui.components.isLandscape()
            // Round 12 — on a real phone in landscape this weighted row was
            // squeezed to ~40 dp: the sticks, d-pad and ABXY collapsed into
            // slivers that looked like broken sliders. Landscape therefore gets
            // a fixed, thumb-sized control deck inside a scrolling column;
            // portrait keeps sharing the leftover height as before.
            // Round 14 — this pad is ~380 dp of content in a ~270 dp landscape
            // window, so the bottom of the ABXY cluster, both analog triggers
            // and Select/Home/Start sat below the screen edge and could not be
            // reached (the Column does not scroll). The rows are now one block
            // that is scaled uniformly to the height that actually exists, so
            // nothing is ever clipped and the controller keeps its proportions.
            // Sizes are derived from the height that actually exists rather
            // than shrinking a fixed block: a transformed block is still
            // laid out at its natural size and gets clipped by whatever
            // contains it, which is what produced a green sliver for A and a
            // d-pad missing its bottom arrow.
            if (landscapePad) {
                // Round 20 — parity with the portrait deck. The right stick
                // was missing while the panel claimed DUAL ANALOG; L1/R1 sat
                // on top of Y instead of at the shoulders; the bottom row
                // clipped 46 dp KeyCards into a 36 dp slot; and the lone
                // "Pro" chip disagreed with portrait's "Pro tuning". Shoulders
                // now run across the top corners like a real controller, both
                // sticks sit between the clusters, and every size derives from
                // the height that actually exists.
                androidx.compose.foundation.layout.BoxWithConstraints(
                    modifier = Modifier.fillMaxWidth().weight(1f)
                ) {
                    val shoulderRow = 30.dp
                    val bottomRow = 46.dp
                    val pad = (maxHeight - shoulderRow - bottomRow - 20.dp).coerceIn(80.dp, 210.dp)
                    val face = ((pad - 16.dp) / 3).coerceIn(22.dp, 52.dp)
                    val trigger = (pad * 0.34f).coerceIn(30.dp, 84.dp)
                    val dpad = ((pad - trigger - 26.dp) / 3).coerceIn(18.dp, 42.dp)
                    val stick = (pad - 16.dp).coerceIn(56.dp, 104.dp)

                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().height(shoulderRow),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Shoulder("L1") { p -> viewModel.onGamepadButton(GamepadButton.L1, p); if (p) haptic() }
                            Spacer(Modifier.weight(1f))
                            Shoulder("R1") { p -> viewModel.onGamepadButton(GamepadButton.R1, p); if (p) haptic() }
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().height(pad),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                TriggerPad("L2", height = trigger) { v -> viewModel.onTrigger(right = false, v) }
                                Spacer(Modifier.height(6.dp))
                                DpadCluster(
                                    onPress = { dir -> haptic(); viewModel.onDpad(dir) },
                                    onRelease = { viewModel.onDpad(DpadDirection.NONE) },
                                    keySize = dpad
                                )
                            }
                            Spacer(Modifier.weight(0.5f))
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                VirtualStick(
                                    onMove = { x, y -> viewModel.onStick(left = true, rawX = x, rawY = y) },
                                    onRelease = { viewModel.onStick(left = true, rawX = 0f, rawY = 0f) },
                                    baseSize = stick
                                )
                                Spacer(Modifier.height(2.dp))
                                Text("LS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.weight(0.5f))
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                VirtualStick(
                                    onMove = { x, y -> viewModel.onStick(left = false, rawX = x, rawY = y) },
                                    onRelease = { viewModel.onStick(left = false, rawX = 0f, rawY = 0f) },
                                    baseSize = stick
                                )
                                Spacer(Modifier.height(2.dp))
                                Text("RS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.weight(0.5f))
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                FaceButton("Y", tint = FacePalette.Y.toComposeColor(), size = face) { pressed -> viewModel.onGamepadButton(GamepadButton.Y, pressed); if (pressed) haptic() }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FaceButton("X", tint = FacePalette.X.toComposeColor(), size = face) { pressed -> viewModel.onGamepadButton(GamepadButton.X, pressed); if (pressed) haptic() }
                                    FaceButton("B", tint = FacePalette.B.toComposeColor(), size = face) { pressed -> viewModel.onGamepadButton(GamepadButton.B, pressed); if (pressed) haptic() }
                                }
                                FaceButton("A", tint = FacePalette.A.toComposeColor(), size = face) { pressed -> viewModel.onGamepadButton(GamepadButton.A, pressed); if (pressed) haptic() }
                            }
                            Spacer(Modifier.weight(0.5f))
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                TriggerPad("R2", height = trigger) { v -> viewModel.onTrigger(right = true, v) }
                                Spacer(Modifier.height(6.dp))
                                AssistChip(onClick = { showPro = true }, label = { Text("Pro tuning") })
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().height(bottomRow),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            KeyCard("Select", Modifier.weight(1f), 46.dp) { haptic(); scope.launch { pressAndRelease(viewModel, GamepadButton.SELECT) } }
                            KeyCard("Home", Modifier.weight(1f), 46.dp) { haptic(); scope.launch { pressAndRelease(viewModel, GamepadButton.HOME) } }
                            KeyCard("Start", Modifier.weight(1f), 46.dp) { haptic(); scope.launch { pressAndRelease(viewModel, GamepadButton.START) } }
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Spacer(Modifier.height(5.dp))
                    com.aeropad.console.ui.studio.FilterTabs(modeTabs, modeSelected, onSelectMode)
                    // Round 20 — say what the selected mode actually does, so
                    // tapping a tab gives immediate visible feedback (the deck
                    // itself is mode-agnostic and used to look identical across
                    // Keyboard and Hybrid).
                    Spacer(Modifier.height(6.dp))
                    Text(
                        when (gamepadSettings.mappingMode) {
                            GamepadMappingMode.HID_GAMEPAD -> "Standard gamepad reports — the host sees a controller."
                            GamepadMappingMode.KEYBOARD_FALLBACK -> "Buttons send keyboard keys — for hosts without gamepad support."
                            GamepadMappingMode.MOUSE_KEYBOARD -> "Left stick moves the mouse; buttons send keyboard keys."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(13.dp))
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(com.aeropad.console.ui.theme.Graphite).padding(15.dp)) {
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                            // Round 20 — "/ 03" was an unexplained decorative
                            // number; show the active mapping mode instead so
                            // the header doubles as a state indicator.
                            com.aeropad.console.ui.studio.CodeLabel(
                                "GAME INPUT  /  " + when (gamepadSettings.mappingMode) {
                                    GamepadMappingMode.HID_GAMEPAD -> "HID"
                                    GamepadMappingMode.KEYBOARD_FALLBACK -> "KEYBOARD"
                                    GamepadMappingMode.MOUSE_KEYBOARD -> "HYBRID"
                                },
                                color = com.aeropad.console.ui.theme.Lilac
                            )
                            Spacer(Modifier.weight(1f));com.aeropad.console.ui.studio.CodeLabel("DUAL ANALOG",color=Color(0xFFBCB5C7),size=androidx.compose.ui.unit.TextUnit(8f,androidx.compose.ui.unit.TextUnitType.Sp))
                        }
                        Spacer(Modifier.height(16.dp))
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                            Shoulder("L1"){p->viewModel.onGamepadButton(GamepadButton.L1,p);if(p)haptic()}
                            Shoulder("R1"){p->viewModel.onGamepadButton(GamepadButton.R1,p);if(p)haptic()}
                        }
                        Spacer(Modifier.height(17.dp))
                        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val unit=(maxWidth*.135f).coerceIn(31.dp,49.dp)
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceAround) {
                                Column(horizontalAlignment=Alignment.CenterHorizontally){
                                VirtualStick(onMove={x,y->viewModel.onStick(true,x,y)},onRelease={viewModel.onStick(true,0f,0f)},baseSize=unit*2.8f)
                                Spacer(Modifier.height(3.dp))
                                com.aeropad.console.ui.studio.CodeLabel("LS  ·  LEFT STICK",color=Color(0xFFBCB5C7),size=androidx.compose.ui.unit.TextUnit(8f,androidx.compose.ui.unit.TextUnitType.Sp))
                                }
                                Column(horizontalAlignment=Alignment.CenterHorizontally) {
                                    FaceButton("Y",FacePalette.Y.toComposeColor(),unit){p->viewModel.onGamepadButton(GamepadButton.Y,p);if(p)haptic()}
                                    Row(horizontalArrangement=Arrangement.spacedBy(unit*.65f)){FaceButton("X",FacePalette.X.toComposeColor(),unit){p->viewModel.onGamepadButton(GamepadButton.X,p);if(p)haptic()};FaceButton("B",FacePalette.B.toComposeColor(),unit){p->viewModel.onGamepadButton(GamepadButton.B,p);if(p)haptic()}}
                                    FaceButton("A",FacePalette.A.toComposeColor(),unit){p->viewModel.onGamepadButton(GamepadButton.A,p);if(p)haptic()}
                                }
                            }
                        }
                        Spacer(Modifier.height(13.dp))
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceAround,verticalAlignment=Alignment.CenterVertically) {
                            Column(horizontalAlignment=Alignment.CenterHorizontally){
                                DpadCluster(onPress={d->haptic();viewModel.onDpad(d)},onRelease={viewModel.onDpad(DpadDirection.NONE)},keySize=31.dp)
                                Spacer(Modifier.height(3.dp))
                                com.aeropad.console.ui.studio.CodeLabel("D-PAD",color=Color(0xFFBCB5C7),size=androidx.compose.ui.unit.TextUnit(8f,androidx.compose.ui.unit.TextUnitType.Sp))
                            }
                            Column(horizontalAlignment=Alignment.CenterHorizontally){
                                VirtualStick(onMove={x,y->viewModel.onStick(false,x,y)},onRelease={viewModel.onStick(false,0f,0f)},baseSize=91.dp)
                                Spacer(Modifier.height(3.dp))
                                com.aeropad.console.ui.studio.CodeLabel("RS  ·  RIGHT STICK",color=Color(0xFFBCB5C7),size=androidx.compose.ui.unit.TextUnit(8f,androidx.compose.ui.unit.TextUnitType.Sp))
                            }
                        }
                        Spacer(Modifier.height(16.dp));Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                            TriggerPad("L2",48.dp){viewModel.onTrigger(false,it)};com.aeropad.console.ui.studio.CodeLabel("ANALOG TRIGGERS",color=Color(0xFFC6BED3),size=androidx.compose.ui.unit.TextUnit(8f,androidx.compose.ui.unit.TextUnitType.Sp));TriggerPad("R2",48.dp){viewModel.onTrigger(true,it)}
                        }
                    }
                    Spacer(Modifier.height(10.dp));Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {listOf("Select" to GamepadButton.SELECT,"Home" to GamepadButton.HOME,"Start" to GamepadButton.START).forEach{(name,button)->KeyCard(name,Modifier.weight(1f),46.dp){haptic();scope.launch{pressAndRelease(viewModel,button)}}}}
                    Spacer(Modifier.height(14.dp));com.aeropad.console.ui.studio.StudioRow("Pro tuning","Motion, dead zones and game profiles",com.aeropad.console.ui.studio.studioControls[2].icon,com.aeropad.console.ui.theme.PeachTile,{showPro=true});Spacer(Modifier.height(14.dp))
                }
            }
        }
    }

    if (showPro) {
        ProDialog(
            settings = gamepadSettings,
            profiles = profiles,
            onDismiss = { showPro = false },
            settingsVm = settingsVm,
            onSaveProfile = { name -> viewModel.gamepadProfiles.save(name, gamepadSettings) },
            onApplyProfile = { p -> settingsVm.applyGamepad(p.toSettings()) },
            onRemoveProfile = { p -> viewModel.gamepadProfiles.remove(p.id) },
            onExportAllJson = { viewModel.gamepadProfiles.exportAllJson() },
            onImportJson = { raw -> viewModel.gamepadProfiles.importJson(raw) }
        )
    }
}

private suspend fun pressAndRelease(viewModel: RemoteControlViewModel, button: GamepadButton) {
    viewModel.onGamepadButton(button, pressed = true)
    delay(40)
    viewModel.onGamepadButton(button, pressed = false)
}

/**
 * Draggable virtual joystick. Knob follows the finger inside the base circle;
 * releasing snaps back to center and emits (0,0).
 */
@Composable
private fun VirtualStick(
    onMove: (Float, Float) -> Unit,
    onRelease: () -> Unit,
    baseSize: androidx.compose.ui.unit.Dp = 140.dp
) {
    val knobSize = baseSize * 0.52f
    val density = LocalDensity.current
    val radiusPx = with(density) { (baseSize - knobSize).toPx() / 2f }.coerceAtLeast(1f)
    var knob by remember { mutableStateOf(Offset.Zero) }
    val latestOnMove = androidx.compose.runtime.rememberUpdatedState(onMove)
    val latestOnRelease = androidx.compose.runtime.rememberUpdatedState(onRelease)

    val well = Color(0xFF484451)
    Box(
        modifier = Modifier
            .size(baseSize)
            // Recessed "well" look: dark rim at top (inner shadow illusion).
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.Black.copy(alpha = 0.18f).compositeOver(well),
                        well,
                        Color.White.copy(alpha = 0.08f).compositeOver(well)
                    )
                ),
                CircleShape
            )
            .border(1.dp, Color.Black.copy(alpha = 0.12f), CircleShape)
            .pointerInput(radiusPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val center = Offset(size.width / 2f, size.height / 2f)
                    fun updateAt(pos: Offset) {
                        val delta = pos - center
                        val dist = delta.getDistance()
                        val clamped = if (dist > radiusPx) delta * (radiusPx / dist) else delta
                        knob = clamped
                        latestOnMove.value(
                            (clamped.x / radiusPx).coerceIn(-1f, 1f),
                            (clamped.y / radiusPx).coerceIn(-1f, 1f)
                        )
                    }
                    // Respond immediately on touch-down (zero drag touch-slop delay).
                    updateAt(down.position)
                    try {
                        do {
                            val event = awaitPointerEvent()
                            val active = event.changes.firstOrNull { it.id == down.id }
                            if (active != null && active.pressed) {
                                active.consume()
                                updateAt(active.position)
                            }
                        } while (event.changes.any { it.id == down.id && it.pressed })
                    } finally {
                        knob = Offset.Zero
                        latestOnRelease.value()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val knobColor = com.aeropad.console.ui.theme.Lilac
        Box(
            modifier = Modifier
                .offset { IntOffset(knob.x.roundToInt(), knob.y.roundToInt()) }
                .size(knobSize)
                .graphicsLayer {
                    shadowElevation = 6.dp.toPx()
                    shape = CircleShape
                    clip = false
                }
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.30f).compositeOver(knobColor),
                            knobColor,
                            Color.Black.copy(alpha = 0.22f).compositeOver(knobColor)
                        )
                    ),
                    CircleShape
                )
                .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
        )
    }
}

/**
 * Round press-and-release button reporting both press states.
 * 3D gel look: colored radial gradient dome + top highlight + press-sink.
 */
@Composable
private fun FaceButton(
    label: String,
    tint: Color? = null,
    size: androidx.compose.ui.unit.Dp = 56.dp,
    onPress: (Boolean) -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    val sink by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 900f),
        label = "faceBtnSink"
    )
    val base = tint ?: MaterialTheme.colorScheme.surfaceVariant
    // UI fix — the A/B/X/Y buttons are tinted with a FIXED brand colour, so the
    // label must be chosen from that colour's luminance rather than assuming a
    // dark theme. Hard-coding Color.White made the labels unreadable whenever
    // the tint was light in Light mode.
    val labelColor = if (tint != null) {
        if (tint.luminance() > 0.5f) Color.Black else Color.White
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    // Dome shading: light hits top-left.
    fun lighten(c: Color, f: Float) = Color(
        (c.red + (1 - c.red) * f), (c.green + (1 - c.green) * f), (c.blue + (1 - c.blue) * f), c.alpha
    )
    fun darken(c: Color, f: Float) = Color(c.red * (1 - f), c.green * (1 - f), c.blue * (1 - f), c.alpha)

    Box(
        modifier = Modifier
            .size(size)
            .semantics(mergeDescendants = true) {
                contentDescription = "$label button"
                role = Role.Button
                onClick(label = "Press $label") {
                    onPress(true)
                    onPress(false)
                    true
                }
            }
            .graphicsLayer {
                val s = 1f - 0.06f * sink
                scaleX = s; scaleY = s
                translationY = 2.dp.toPx() * sink
                shadowElevation = (6.dp.toPx()) * (1f - sink)
                shape = CircleShape
                clip = false
                if (tint != null) { spotShadowColor = tint; ambientShadowColor = tint }
            }
            .background(
                Brush.verticalGradient(
                    colors = listOf(lighten(base, 0.30f), base, darken(base, 0.25f))
                ),
                CircleShape
            )
            .border(1.dp, Color.White.copy(alpha = 0.30f), CircleShape)
            .pointerInput(label) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed = true
                    onPress(true)
                    try {
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { if (it.id == down.id && it.pressed) it.consume() }
                        } while (event.changes.any { it.id == down.id && it.pressed })
                    } finally {
                        pressed = false
                        onPress(false)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = labelColor
        )
    }
}

/** D-pad: 4 direction keys in a plus layout. */
@Composable
private fun DpadCluster(
    onPress: (DpadDirection) -> Unit,
    onRelease: () -> Unit,
    keySize: androidx.compose.ui.unit.Dp = 44.dp
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        DpadKey("▲", keySize) { pressed -> if (pressed) onPress(DpadDirection.UP) else onRelease() }
        Row(horizontalArrangement = Arrangement.spacedBy(keySize + 2.dp)) {
            DpadKey("◀", keySize) { pressed -> if (pressed) onPress(DpadDirection.LEFT) else onRelease() }
            DpadKey("▶", keySize) { pressed -> if (pressed) onPress(DpadDirection.RIGHT) else onRelease() }
        }
        DpadKey("▼", keySize) { pressed -> if (pressed) onPress(DpadDirection.DOWN) else onRelease() }
    }
}

@Composable
private fun DpadKey(
    label: String,
    size: androidx.compose.ui.unit.Dp = 44.dp,
    onPressChange: (Boolean) -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    val sink by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 900f),
        label = "dpadSink"
    )
    val base = MaterialTheme.colorScheme.surfaceVariant
    val dirDesc = when (label) {
        "▲" -> "D-pad Up"
        "▼" -> "D-pad Down"
        "◀" -> "D-pad Left"
        "▶" -> "D-pad Right"
        else -> "D-pad $label"
    }
    Box(
        modifier = Modifier
            .size(size)
            .semantics(mergeDescendants = true) {
                contentDescription = dirDesc
                role = Role.Button
                onClick(label = dirDesc) {
                    onPressChange(true)
                    onPressChange(false)
                    true
                }
            }
            .graphicsLayer {
                val s = 1f - 0.07f * sink
                scaleX = s; scaleY = s
                shadowElevation = 4.dp.toPx() * (1f - sink)
                shape = CircleShape
                clip = false
            }
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.16f).compositeOver(base),
                        base,
                        Color.Black.copy(alpha = 0.14f).compositeOver(base)
                    )
                ),
                CircleShape
            )
            .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
            .pointerInput(label) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed = true
                    onPressChange(true)
                    try {
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { if (it.id == down.id && it.pressed) it.consume() }
                        } while (event.changes.any { it.id == down.id && it.pressed })
                    } finally {
                        pressed = false
                        onPressChange(false)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * Round 7 + H3 fix — pressure-style trigger: responds immediately on touch-down
 * (no 8dp drag touch-slop delay!) while tracking vertical position for analog pressure.
 */
@Composable
private fun TriggerPad(
    label: String,
    height: androidx.compose.ui.unit.Dp = 92.dp,
    onValue: (Float) -> Unit
) {
    var value by remember { mutableStateOf(0f) }
    Box(
        modifier = Modifier
            .size(width = 64.dp, height = height)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .semantics(mergeDescendants = true) {
                contentDescription = "$label analog trigger"
                role = Role.Button
                onClick(label = "Press $label") {
                    onValue(1f)
                    onValue(0f)
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    // Immediate press response: touching anywhere engages at least 0.35f pressure
                    // (or proportional to vertical position, with bottom = 1.0f).
                    fun pressureAt(y: Float): Float = (y / h).coerceIn(0.25f, 1f)
                    value = pressureAt(down.position.y)
                    onValue(value)
                    do {
                        val event = awaitPointerEvent()
                        val active = event.changes.firstOrNull { it.id == down.id }
                            ?: event.changes.firstOrNull { it.pressed }
                        if (active != null && active.pressed) {
                            active.consume()
                            value = pressureAt(active.position.y)
                            onValue(value)
                        }
                    } while (event.changes.any { it.pressed })
                    value = 0f
                    onValue(0f)
                }
            }
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(value)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
        )
        Text(
            label,
            modifier = Modifier.align(Alignment.Center),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/** Round 7 + A11 — Pro panel: motion options, stick tuning, per-game profiles + JSON share/import. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProDialog(
    settings: com.aeropad.console.model.GamepadSettings,
    profiles: List<com.aeropad.console.data.gamepad.TuningProfile>,
    settingsVm: SettingsViewModel,
    onDismiss: () -> Unit,
    onSaveProfile: (String) -> Unit,
    onApplyProfile: (com.aeropad.console.data.gamepad.TuningProfile) -> Unit,
    onRemoveProfile: (com.aeropad.console.data.gamepad.TuningProfile) -> Unit,
    onExportAllJson: () -> String = { "[]" },
    onImportJson: (String) -> Int = { 0 }
) {
    var profileName by remember { mutableStateOf("") }
    var importJsonText by remember { mutableStateOf("") }
    var shareStatus by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background
    ) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                com.aeropad.console.ui.studio.CodeLabel("GAMEPAD LAB",color=MaterialTheme.colorScheme.primary)
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Text("Pro gamepad", Modifier.weight(1f), style=MaterialTheme.typography.headlineMedium)
                    TextButton(onClick=onDismiss){Text("Done")}
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Gyro aiming", modifier = Modifier.weight(1f))
                    Switch(settings.gyroAim, { settingsVm.setGyroAim(it) })
                }
                if (settings.gyroAim) {
                    Text("Gyro sensitivity ${settings.gyroSensitivity}")
                    Slider(
                        settings.gyroSensitivity.toFloat(),
                        { settingsVm.setGyroSensitivity(it.toInt()) },
                        valueRange = 0f..100f
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Tilt steering", modifier = Modifier.weight(1f))
                    Switch(settings.tiltSteer, { settingsVm.setTiltSteer(it) })
                }
                if (settings.tiltSteer) {
                    Text("Tilt sensitivity ${settings.tiltSensitivity}")
                    Slider(
                        settings.tiltSensitivity.toFloat(),
                        { settingsVm.setTiltSensitivity(it.toInt()) },
                        valueRange = 0f..100f
                    )
                }
                Text("Stick sensitivity ${settings.joystickSensitivity}")
                Slider(
                    settings.joystickSensitivity.toFloat(),
                    { settingsVm.setJoystickSens(it.toInt()) },
                    valueRange = 0f..100f
                )
                Text("Dead zone ${settings.deadZone}")
                Slider(
                    settings.deadZone.toFloat(),
                    { settingsVm.setDeadZoneValue(it.toInt()) },
                    valueRange = 0f..50f
                )

                Text("Per-game & community profiles", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        profileName, { profileName = it },
                        label = { Text("Profile name") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    TextButton(
                        onClick = {
                            onSaveProfile(profileName); profileName = ""
                        },
                        // Blank names produced a nameless profile row.
                        enabled = profileName.isNotBlank()
                    ) { Text("Save") }
                }
                profiles.forEach { p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { onApplyProfile(p) }, modifier = Modifier.weight(1f)) {
                            Text("• " + p.name)
                        }
                        TextButton(onClick = { onRemoveProfile(p) }) { Text("✕") }
                    }
                }
                // A11 — Gamepad profile JSON import / export (shareable without a server)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(
                        onClick = {
                            val json = onExportAllJson()
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("AeroPad Gamepad Profiles", json))
                            shareStatus = "Copied ${profiles.size} profile(s) as JSON to clipboard ✓"
                        },
                        label = { Text("Copy profiles JSON") }
                    )
                    AssistChip(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                                ?: importJsonText
                            val count = onImportJson(clip)
                            shareStatus = if (count > 0) "Imported $count profile(s) ✓"
                            else "Paste valid profile JSON below or copy it to clipboard first."
                        },
                        label = { Text("Import from clipboard") }
                    )
                }
                OutlinedTextField(
                    value = importJsonText,
                    onValueChange = { importJsonText = it },
                    label = { Text("Or paste profile JSON here") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (importJsonText.isNotBlank()) {
                    TextButton(onClick = {
                        val count = onImportJson(importJsonText)
                        shareStatus = if (count > 0) "Imported $count profile(s) ✓" else "Invalid profile JSON"
                        if (count > 0) importJsonText = ""
                    }) { Text("Import JSON") }
                }
                shareStatus?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                Text(
                    "HID gamepad works natively with Steam Input, DirectInput, and Android games. " +
                        "Switch to Keyboard or Hybrid (WASD + 60 Hz Mouse Look + L2/R2 Aim/Fire) " +
                        "for Windows PC games that expect keyboard & mouse.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(22.dp))
            }
    }
}

/**
 * Control sizes for the gamepad. Portrait uses the designed sizes; landscape
 * derives them from the window so the whole controller always fits.
 */
private data class PadMetrics(
    val deck: androidx.compose.ui.unit.Dp = 380.dp,
    val face: androidx.compose.ui.unit.Dp = 56.dp,
    val stick: androidx.compose.ui.unit.Dp = 140.dp,
    val dpad: androidx.compose.ui.unit.Dp = 44.dp
)

@Composable private fun Shoulder(label:String, onPress:(Boolean)->Unit) {
    var pressed by remember { mutableStateOf(false) }
    val latestOnPress = androidx.compose.runtime.rememberUpdatedState(onPress)
    Box(Modifier.size(85.dp,32.dp).clip(RoundedCornerShape(9.dp)).background(if(pressed) com.aeropad.console.ui.theme.Signal else Color(0xFF4C4659))
        .semantics { contentDescription="$label shoulder button";role=Role.Button;onClick {onPress(true);onPress(false);true} }
        .pointerInput(label){awaitEachGesture {val down=awaitFirstDown(requireUnconsumed=false);down.consume();pressed=true;latestOnPress.value(true);try {do{val e=awaitPointerEvent();e.changes.forEach{if(it.id==down.id&&it.pressed)it.consume()}}while(e.changes.any{it.id==down.id&&it.pressed})}finally{pressed=false;latestOnPress.value(false)} }},contentAlignment=Alignment.Center) {
        com.aeropad.console.ui.studio.CodeLabel(label,color=if(pressed)com.aeropad.console.ui.theme.Ink else Color.White)
    }
}
