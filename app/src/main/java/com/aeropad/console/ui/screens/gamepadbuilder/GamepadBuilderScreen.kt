package com.aeropad.console.ui.screens.gamepadbuilder

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aeropad.console.data.layout.StudioDocuments
import com.aeropad.console.di.studioViewModel
import com.aeropad.console.domain.FlickDetector
import com.aeropad.console.domain.FlickMapping
import com.aeropad.console.model.GamepadMappingMode
import com.aeropad.console.model.HidDescriptorMode
import com.aeropad.console.model.gamepad.GamepadControlSpec
import com.aeropad.console.ui.components.NotConnectedBanner
import com.aeropad.console.ui.components.isLandscape
import com.aeropad.console.ui.gamepad.GamepadCanvas
import com.aeropad.console.ui.gamepad.GamepadEvents
import com.aeropad.console.ui.studio.Blueprint
import com.aeropad.console.ui.studio.CodeLabel
import com.aeropad.console.ui.studio.Edge
import com.aeropad.console.ui.studio.FilterTabs
import com.aeropad.console.ui.studio.StudioRow
import com.aeropad.console.ui.studio.StudioTopAppBar
import com.aeropad.console.ui.theme.Graphite
import com.aeropad.console.ui.theme.Ink
import com.aeropad.console.ui.theme.Lilac
import com.aeropad.console.ui.theme.PeachTile
import com.aeropad.console.ui.theme.Signal
import com.aeropad.console.ui.theme.StudioSans
import com.aeropad.console.viewmodel.GamepadBuilderViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * AeroPad Console — Gamepad Builder & Custom Controller Player.
 *
 * Three cohesive Console surfaces modeled on [GamepadScreen] & [LayoutStudio]:
 *  1. [GamepadConsoleHub]    — Graphite hero, StudioSearch, FilterTabs & rich deck previews
 *  2. [GamepadConsoleEditor] — Hardware Graphite deck canvas + clean Console workbench
 *  3. [GamepadConsolePlayer] — Full-bleed responsive controller player + Pro tuning sheet
 */
@Composable
fun GamepadBuilderScreen(
    onBack: () -> Unit,
    viewModel: GamepadBuilderViewModel = studioViewModel()
) {
    val playing by viewModel.playing.collectAsStateWithLifecycle()
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val exportPayload by viewModel.exportPayload.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pendingExportJson by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val json = pendingExportJson
        pendingExportJson = null
        if (uri != null && json != null) {
            val resolver = context.contentResolver
            scope.launch {
                runCatching {
                    StudioDocuments.write(resolver, uri, json)
                }.onSuccess {
                    Toast.makeText(context, "Gamepad exported", Toast.LENGTH_SHORT).show()
                }.onFailure {
                    Toast.makeText(context, "Export failed", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val resolver = context.contentResolver
            scope.launch {
                val raw = runCatching { StudioDocuments.read(resolver, uri) }.getOrNull()
                viewModel.importFromJson(raw)
            }
        }
    }

    LaunchedEffect(exportPayload) {
        val payload = exportPayload ?: return@LaunchedEffect
        val (fileName, json) = payload
        pendingExportJson = json
        viewModel.consumeExport()
        exportLauncher.launch(fileName)
    }

    LaunchedEffect(message) {
        val m = message ?: return@LaunchedEffect
        Toast.makeText(context, m, Toast.LENGTH_SHORT).show()
        viewModel.consumeMessage()
    }

    when {
        playing != null -> GamepadConsolePlayer(viewModel = viewModel)
        draft != null -> GamepadConsoleEditor(viewModel = viewModel)
        else -> GamepadConsoleHub(
            viewModel = viewModel,
            onBack = onBack,
            onImportRequest = {
                importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            }
        )
    }
}

/**
 * Live Custom Controller Player — modeled directly on [GamepadScreen]:
 *  - Landscape: single 36dp Console strip + 100% full-bleed [Graphite] controller deck
 *  - Portrait: [StudioTopAppBar] + [NotConnectedBanner] + [Graphite] controller deck + `Pro tuning` row
 *  - Pro Tuning sheet: Gyro Aim, Gravity Tilt Steering Wheel, Flick Actions, Wave, Strafe & Input History
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GamepadConsolePlayer(viewModel: GamepadBuilderViewModel) {
    val playing by viewModel.playing.collectAsStateWithLifecycle()
    val isConnected by viewModel.isConnected.collectAsStateWithLifecycle()
    val lastPressed by viewModel.lastPressed.collectAsStateWithLifecycle()
    val activeLayer by viewModel.activeLayer.collectAsStateWithLifecycle()
    val motionEnabled by viewModel.motionEnabled.collectAsStateWithLifecycle()
    val steerEnabled by viewModel.steerEnabled.collectAsStateWithLifecycle()
    val flickEnabled by viewModel.flickEnabled.collectAsStateWithLifecycle()
    val strafeEnabled by viewModel.strafeEnabled.collectAsStateWithLifecycle()
    val showHistory by viewModel.showInputHistory.collectAsStateWithLifecycle()
    val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()
    val gamepadSettings by viewModel.gamepadSettings.collectAsStateWithLifecycle()
    val mappingMode = gamepadSettings.mappingMode
    val modeShortLabel = when (mappingMode) {
        GamepadMappingMode.HID_GAMEPAD -> "HID"
        GamepadMappingMode.KEYBOARD_FALLBACK -> "KEYS"
        GamepadMappingMode.MOUSE_KEYBOARD -> "HYBRID"
    }

    val profile = playing ?: return
    var showProSheet by rememberSaveable { mutableStateOf(false) }

    BackHandler { viewModel.stopPlaying() }

    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) viewModel.pauseLiveInput()
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            viewModel.pauseLiveInput()
        }
    }

    val shiftId = profile.spec.shiftControlId
    val events = remember(viewModel, shiftId) {
        object : GamepadEvents {
            override fun onButton(control: GamepadControlSpec, pressed: Boolean) {
                if (shiftId.isNotBlank() && control.id == shiftId) viewModel.onShift(pressed)
                viewModel.onButton(control, pressed)
            }
            override fun onStick(control: GamepadControlSpec, x: Float, y: Float) =
                viewModel.onStick(control, x, y)
            override fun onDpadTouch(control: GamepadControlSpec, dx: Float, dy: Float) =
                viewModel.onDpadTouch(control, dx, dy)
            override fun onDpadRelease(control: GamepadControlSpec) =
                viewModel.onDpadRelease(control)
            override fun onToggle(control: GamepadControlSpec) =
                viewModel.onToggleButton(control)
            override fun onMultiTap(control: GamepadControlSpec) =
                viewModel.onMultiTap(control)
            override fun onRadialPick(control: GamepadControlSpec, index: Int) =
                viewModel.onRadialPick(control, index)
            override fun onArrow(control: GamepadControlSpec, pressed: Boolean) =
                viewModel.onArrow(control, pressed)
            override fun onComboZone(control: GamepadControlSpec, zone: Int, pressed: Boolean) =
                viewModel.onComboZone(control, zone, pressed)
            override fun onStickClick(control: GamepadControlSpec, pressed: Boolean) =
                viewModel.onStickClick(control, pressed)
            override fun latches() = viewModel.latches
        }
    }

    val activeProBadges = remember(motionEnabled, steerEnabled, flickEnabled, strafeEnabled) {
        buildList {
            if (motionEnabled) add("GYRO")
            if (steerEnabled) add("WHEEL")
            if (flickEnabled) add("FLICK")
            if (strafeEnabled) add("STRAFE")
        }
    }

    var historyTick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(showHistory) {
        if (showHistory) while (true) { delay(500); historyTick++ }
    }

    val landscape = isLandscape()

    if (landscape) {
        // Full-bleed Landscape Console Player (matches GamepadScreen landscape)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val backShape = RoundedCornerShape(10.dp)
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(backShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .border(0.8.dp, MaterialTheme.colorScheme.outline, backShape)
                        .clickable(role = Role.Button) { viewModel.stopPlaying() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", modifier = Modifier.size(17.dp))
                }

                // Compact profile switcher pill
                val switchShape = RoundedCornerShape(10.dp)
                Row(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(switchShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .border(0.8.dp, MaterialTheme.colorScheme.outline, switchShape)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { viewModel.playNext(-1) }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Previous profile", modifier = Modifier.size(16.dp))
                    }
                    Text(
                        text = profile.spec.name,
                        fontFamily = StudioSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    IconButton(onClick = { viewModel.playNext(1) }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Next profile", modifier = Modifier.size(16.dp))
                    }
                }

                // Live input & connection indicator
                CodeLabel(
                    text = buildString {
                        append(if (isConnected) "$modeShortLabel LIVE" else "PREVIEW")
                        if (lastPressed.isNotBlank()) append("  ·  $lastPressed")
                        if (activeProBadges.isNotEmpty()) append("  ·  ${activeProBadges.joinToString("+")}")
                    },
                    color = if (isConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    size = 8.5.sp,
                    modifier = Modifier.weight(1f)
                )

                if (appSettings.effectiveDescriptorMode() == HidDescriptorMode.DESKTOP &&
                    mappingMode == GamepadMappingMode.HID_GAMEPAD
                ) {
                    val hidEnableShape = RoundedCornerShape(10.dp)
                    Box(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(hidEnableShape)
                            .background(Signal)
                            .clickable(role = Role.Button) {
                                viewModel.setHidDescriptorMode(HidDescriptorMode.GAMEPAD)
                            }
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Enable HID",
                            fontFamily = StudioSans,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = Ink
                        )
                    }
                }

                // 1-tap mode cycler (HID -> KEYS -> HYBRID) for PC / Steam / DirectInput games
                val modeShape = RoundedCornerShape(10.dp)
                Box(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(modeShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .border(0.8.dp, MaterialTheme.colorScheme.outline, modeShape)
                        .clickable(role = Role.Button) {
                            val next = when (mappingMode) {
                                GamepadMappingMode.HID_GAMEPAD -> GamepadMappingMode.KEYBOARD_FALLBACK
                                GamepadMappingMode.KEYBOARD_FALLBACK -> GamepadMappingMode.MOUSE_KEYBOARD
                                GamepadMappingMode.MOUSE_KEYBOARD -> GamepadMappingMode.HID_GAMEPAD
                            }
                            viewModel.setMappingMode(next)
                        }
                        .padding(horizontal = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = modeShortLabel,
                        fontFamily = StudioSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                // Quick Edit button
                val editShape = RoundedCornerShape(10.dp)
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(editShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .border(0.8.dp, MaterialTheme.colorScheme.outline, editShape)
                        .clickable(role = Role.Button) {
                            val target = profile
                            viewModel.stopPlaying()
                            viewModel.edit(target)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Edit, contentDescription = "Edit controller", modifier = Modifier.size(16.dp))
                }

                // Pro tuning pill (matches GamepadScreen)
                val proShape = RoundedCornerShape(10.dp)
                Row(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(proShape)
                        .background(if (activeProBadges.isNotEmpty()) Graphite else MaterialTheme.colorScheme.surface)
                        .border(
                            0.8.dp,
                            if (activeProBadges.isNotEmpty()) Signal else MaterialTheme.colorScheme.outline,
                            proShape
                        )
                        .clickable(role = Role.Button) { showProSheet = true }
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Outlined.Tune,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = if (activeProBadges.isNotEmpty()) Signal else MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "Pro tuning",
                        fontFamily = StudioSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        color = if (activeProBadges.isNotEmpty()) Color.White else MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            if (showHistory) {
                InputHistoryTicker(viewModel = viewModel, tick = historyTick)
            }

            GamepadCanvas(
                layout = profile.spec,
                events = events,
                modifier = Modifier.fillMaxSize(),
                activeLayer = activeLayer,
                showDeckSurface = true
            )
        }
    } else {
        // Clean Portrait Console Player (matches GamepadScreen portrait)
        Column(Modifier.fillMaxSize()) {
            StudioTopAppBar(
                title = {
                    Text(
                        text = profile.spec.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { viewModel.stopPlaying() }) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.playNext(-1) }) {
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Previous profile")
                    }
                    IconButton(onClick = { viewModel.playNext(1) }) {
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Next profile")
                    }
                    IconButton(
                        onClick = {
                            val target = profile
                            viewModel.stopPlaying()
                            viewModel.edit(target)
                        }
                    ) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Edit controller")
                    }
                }
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = Edge, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NotConnectedBanner(!isConnected)

                if (appSettings.effectiveDescriptorMode() == HidDescriptorMode.DESKTOP &&
                    mappingMode == GamepadMappingMode.HID_GAMEPAD
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Mac / Desktop HID active — enable Gamepad HID or use Keyboard/Hybrid.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        androidx.compose.material3.TextButton(
                            onClick = { viewModel.setHidDescriptorMode(HidDescriptorMode.GAMEPAD) }
                        ) {
                            Text("Enable Gamepad HID")
                        }
                    }
                }

                FilterTabs(
                    labels = listOf("HID gamepad", "Keyboard", "Hybrid"),
                    selected = when (mappingMode) {
                        GamepadMappingMode.HID_GAMEPAD -> "HID gamepad"
                        GamepadMappingMode.KEYBOARD_FALLBACK -> "Keyboard"
                        GamepadMappingMode.MOUSE_KEYBOARD -> "Hybrid"
                    },
                    onSelect = { tab ->
                        viewModel.setMappingMode(
                            when (tab) {
                                "Keyboard" -> GamepadMappingMode.KEYBOARD_FALLBACK
                                "Hybrid" -> GamepadMappingMode.MOUSE_KEYBOARD
                                else -> GamepadMappingMode.HID_GAMEPAD
                            }
                        )
                    }
                )

                // Full-height Graphite Hardware Console Card (matches GamepadScreen portrait)
                val consoleCardShape = RoundedCornerShape(22.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(consoleCardShape)
                        .background(Graphite)
                        .border(1.2.dp, com.aeropad.console.ui.gamepad.HardwareBezelBorder, consoleCardShape)
                ) {
                    Blueprint(
                        Modifier.fillMaxSize(),
                        Color.White.copy(alpha = 0.45f)
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CodeLabel(
                                text = "GAME INPUT  /  HID",
                                color = Lilac,
                                size = 8.5.sp
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .background(if (isConnected) Signal else Lilac, CircleShape)
                                )
                                Spacer(Modifier.width(5.dp))
                                CodeLabel(
                                    text = lastPressed.ifBlank {
                                        if (activeProBadges.isNotEmpty()) activeProBadges.joinToString(" · ")
                                        else if (isConnected) "LIVE" else "READY"
                                    },
                                    color = Color.White,
                                    size = 8.5.sp
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            GamepadCanvas(
                                layout = profile.spec,
                                events = events,
                                modifier = Modifier.fillMaxSize(),
                                activeLayer = activeLayer,
                                showDeckSurface = false
                            )
                        }

                        if (showHistory) {
                            InputHistoryTicker(viewModel = viewModel, tick = historyTick)
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CodeLabel(
                                    text = "${profile.spec.controls.size} CONTROLS",
                                    color = Lilac.copy(alpha = 0.8f),
                                    size = 8.sp
                                )
                                CodeLabel(
                                    text = if (profile.isBuiltIn) "BUILT-IN TEMPLATE" else "CUSTOM DECK",
                                    color = Lilac.copy(alpha = 0.8f),
                                    size = 8.sp
                                )
                            }
                        }
                    }
                }

                StudioRow(
                    title = "Pro tuning",
                    detail = if (activeProBadges.isNotEmpty())
                        "Active: ${activeProBadges.joinToString(" · ")}"
                    else
                        "Gyro aim, tilt steering wheel, flick actions & input history",
                    icon = Icons.Outlined.Tune,
                    tint = PeachTile,
                    onClick = { showProSheet = true }
                )
            }
        }
    }

    if (showProSheet) {
        PlayerProTuningSheet(
            viewModel = viewModel,
            onDismiss = { showProSheet = false }
        )
    }
}

@Composable
private fun InputHistoryTicker(
    viewModel: GamepadBuilderViewModel,
    tick: Long
) {
    val historyEvents by viewModel.inputHistory.collectAsStateWithLifecycle()
    @Suppress("UNUSED_EXPRESSION")
    tick
    val now = System.currentTimeMillis()
    val tickerShape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(tickerShape)
            .background(Graphite)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CodeLabel("FRAME LOG", color = Signal, size = 7.5.sp)
        Spacer(Modifier.width(8.dp))
        Text(
            text = historyEvents.joinToString("  ") { e ->
                "[${e.label} +${(now - e.atMs).coerceAtMost(9999)}ms]"
            }.ifBlank { "Waiting for input…" },
            fontFamily = FontFamily.Monospace,
            fontSize = 10.5.sp,
            color = Color.White.copy(alpha = 0.85f),
            maxLines = 1,
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState())
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerProTuningSheet(
    viewModel: GamepadBuilderViewModel,
    onDismiss: () -> Unit
) {
    val motionEnabled by viewModel.motionEnabled.collectAsStateWithLifecycle()
    val motionSensitivity by viewModel.motionSensitivity.collectAsStateWithLifecycle()
    val motionDeadZone by viewModel.motionDeadZone.collectAsStateWithLifecycle()
    val steerEnabled by viewModel.steerEnabled.collectAsStateWithLifecycle()
    val steerMaxAngle by viewModel.steerMaxAngle.collectAsStateWithLifecycle()
    val flickEnabled by viewModel.flickEnabled.collectAsStateWithLifecycle()
    val flickMap by viewModel.flickMap.collectAsStateWithLifecycle()
    val proximityEnabled by viewModel.proximityEnabled.collectAsStateWithLifecycle()
    val strafeEnabled by viewModel.strafeEnabled.collectAsStateWithLifecycle()
    val strafePeriodMs by viewModel.strafePeriodMs.collectAsStateWithLifecycle()
    val showHistory by viewModel.showInputHistory.collectAsStateWithLifecycle()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Edge),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CodeLabel("PRO GAMEPAD CONSOLE", color = MaterialTheme.colorScheme.primary)
            Text("Pro gamepad tuning", style = MaterialTheme.typography.headlineMedium)

            val gamepadSettings by viewModel.gamepadSettings.collectAsStateWithLifecycle()
            Text("PC & console output mode", style = MaterialTheme.typography.titleSmall)
            FilterTabs(
                labels = listOf("HID gamepad", "Keyboard", "Hybrid"),
                selected = when (gamepadSettings.mappingMode) {
                    GamepadMappingMode.HID_GAMEPAD -> "HID gamepad"
                    GamepadMappingMode.KEYBOARD_FALLBACK -> "Keyboard"
                    GamepadMappingMode.MOUSE_KEYBOARD -> "Hybrid"
                },
                onSelect = { tab ->
                    viewModel.setMappingMode(
                        when (tab) {
                            "Keyboard" -> GamepadMappingMode.KEYBOARD_FALLBACK
                            "Hybrid" -> GamepadMappingMode.MOUSE_KEYBOARD
                            else -> GamepadMappingMode.HID_GAMEPAD
                        }
                    )
                }
            )
            Text(
                text = "HID gamepad works with Steam Input, DirectInput & Android. Use Keyboard (WASD + Space/E/R) or Hybrid (WASD + 60 Hz Mouse Look + L2/R2 Aim/Fire) for PC games without controller mapping.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (viewModel.hasGyro) {
                ConsoleToggleRow(
                    title = "Gyro camera / aim",
                    detail = "Tilt phone to steer right-stick camera aim",
                    checked = motionEnabled,
                    onCheckedChange = viewModel::setMotionEnabled
                )
                if (motionEnabled) {
                    SliderWithCaption(
                        label = "Gyro sensitivity",
                        valueText = "$motionSensitivity%",
                        value = motionSensitivity.toFloat(),
                        range = 0f..100f,
                        onChange = { viewModel.setMotionSensitivity(it.toInt()) }
                    )
                    SliderWithCaption(
                        label = "Gyro dead-zone",
                        valueText = "$motionDeadZone%",
                        value = motionDeadZone.toFloat(),
                        range = 0f..50f,
                        onChange = { viewModel.setMotionDeadZone(it.toInt()) }
                    )
                    OutlinedButton(
                        onClick = viewModel::recenterMotion,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Recenter gyro aim") }
                }

                ConsoleToggleRow(
                    title = "Accelerometer flick actions",
                    detail = "Quick wrist flick triggers mapped face buttons",
                    checked = flickEnabled,
                    onCheckedChange = viewModel::setFlickEnabled
                )
                if (flickEnabled) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "↑" to FlickDetector.FlickDirection.UP,
                            "↓" to FlickDetector.FlickDirection.DOWN,
                            "←" to FlickDetector.FlickDirection.LEFT,
                            "→" to FlickDetector.FlickDirection.RIGHT
                        ).forEach { (arrow, dir) ->
                            val mapped = flickMap[dir] ?: -1
                            val shape = RoundedCornerShape(9.dp)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(shape)
                                    .background(if (mapped >= 0) Graphite else MaterialTheme.colorScheme.surface)
                                    .border(0.8.dp, if (mapped >= 0) Signal else MaterialTheme.colorScheme.outline, shape)
                                    .clickable(role = Role.Button) { viewModel.cycleFlickMapping(dir) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "$arrow ${FlickMapping.label(mapped)}",
                                    fontFamily = StudioSans,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (mapped >= 0) Signal else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            if (viewModel.hasGravity) {
                ConsoleToggleRow(
                    title = "Tilt steering wheel",
                    detail = "Steer left stick X-axis like a racing wheel",
                    checked = steerEnabled,
                    onCheckedChange = viewModel::setSteerEnabled
                )
                if (steerEnabled) {
                    SliderWithCaption(
                        label = "Full-lock wheel angle",
                        valueText = "${steerMaxAngle}°",
                        value = steerMaxAngle.toFloat(),
                        range = 15f..75f,
                        onChange = { viewModel.setSteerMaxAngle(it.toInt()) }
                    )
                }
            }

            if (viewModel.hasProximity) {
                ConsoleToggleRow(
                    title = "Proximity wave trigger",
                    detail = "Wave above sensor to tap secondary action",
                    checked = proximityEnabled,
                    onCheckedChange = viewModel::setProximityEnabled
                )
            }

            ConsoleToggleRow(
                title = "Auto-strafe (dodge assist)",
                detail = "Alternate left/right strafe at a fixed cadence",
                checked = strafeEnabled,
                onCheckedChange = viewModel::setStrafeEnabled
            )
            if (strafeEnabled) {
                SliderWithCaption(
                    label = "Strafe period",
                    valueText = "${strafePeriodMs} ms",
                    value = strafePeriodMs.toFloat(),
                    range = 80f..2000f,
                    onChange = { viewModel.setStrafePeriodMs(it.toInt()) }
                )
            }

            ConsoleToggleRow(
                title = "Frame-data input history",
                detail = "Show live timestamped button log above controller deck",
                checked = showHistory,
                onCheckedChange = viewModel::setShowInputHistory
            )

            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(12.dp)
            ) { Text("Done") }
            Spacer(Modifier.height(20.dp))
        }
    }
}

internal val noOpGamepadEvents = object : GamepadEvents {
    override fun onButton(control: GamepadControlSpec, pressed: Boolean) {}
    override fun onStick(control: GamepadControlSpec, x: Float, y: Float) {}
    override fun onDpadTouch(control: GamepadControlSpec, dx: Float, dy: Float) {}
    override fun onDpadRelease(control: GamepadControlSpec) {}
}
