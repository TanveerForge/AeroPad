package com.aeropad.console.ui.screens.gamepadbuilder

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Games
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.SmartButton
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aeropad.console.domain.LayoutIntelligence
import com.aeropad.console.model.gamepad.ArrowDirection
import com.aeropad.console.model.gamepad.ArrowStyle
import com.aeropad.console.model.gamepad.ButtonMode
import com.aeropad.console.model.gamepad.ButtonNaming
import com.aeropad.console.model.gamepad.ControlShape
import com.aeropad.console.model.gamepad.DpadStyle
import com.aeropad.console.model.gamepad.FacePalette
import com.aeropad.console.model.gamepad.GamepadButtonNames
import com.aeropad.console.model.gamepad.GamepadControlSpec
import com.aeropad.console.model.gamepad.GamepadControlType
import com.aeropad.console.model.gamepad.GamepadLayoutSpec
import com.aeropad.console.model.gamepad.HapticPattern
import com.aeropad.console.model.gamepad.ResponseCurve
import com.aeropad.console.model.gamepad.StickGate
import com.aeropad.console.model.gamepad.StickSide
import com.aeropad.console.model.widgets.WidgetFrame
import com.aeropad.console.ui.components.fittedAspect
import com.aeropad.console.ui.components.isLandscape
import com.aeropad.console.ui.components.toComposeColor
import com.aeropad.console.ui.gamepad.GamepadCanvas
import com.aeropad.console.ui.gamepad.GamepadEvents
import com.aeropad.console.ui.gamepad.HardwareBezelBorder
import com.aeropad.console.ui.gamepad.HardwareCapColor
import com.aeropad.console.ui.gamepad.RenderGamepadControl
import com.aeropad.console.ui.gamepad.domeVerticalBrush
import com.aeropad.console.ui.studio.Blueprint
import com.aeropad.console.ui.studio.CodeLabel
import com.aeropad.console.ui.studio.Edge
import com.aeropad.console.ui.studio.FilterTabs
import com.aeropad.console.ui.theme.ConsoleOrange
import com.aeropad.console.ui.theme.Graphite
import com.aeropad.console.ui.theme.Ink
import com.aeropad.console.ui.theme.Lilac
import com.aeropad.console.ui.theme.Signal
import com.aeropad.console.ui.theme.StudioSans
import com.aeropad.console.viewmodel.GamepadBuilderViewModel
import kotlin.math.abs

private val consoleDomePalette: List<Pair<String, Long>> = listOf(
    "A Green" to FacePalette.A,
    "B Coral" to FacePalette.B,
    "X Sky" to FacePalette.X,
    "Y Gold" to FacePalette.Y,
    "Lilac" to 0xFFD9B8FFL,
    "Orange" to 0xFFF2672EL,
    "Cobalt" to 0xFF2F6BFFL,
    "Slate" to 0xFF4C4659L
)

private val genreTagOptions = listOf("GTA", "Action", "Fighting", "Racing", "Analog", "Buttons", "FPS", "Casual")

private fun controlBindingLabel(c: GamepadControlSpec, naming: ButtonNaming): String = when (c.type) {
    GamepadControlType.BUTTON, GamepadControlType.TRIGGER -> GamepadButtonNames.label(c.buttonIndex, naming)
    GamepadControlType.STICK -> if (c.stickSide == StickSide.LEFT) "Left Stick" else "Right Stick"
    GamepadControlType.DPAD -> if (c.eightWay) "8-Way D-Pad" else "4-Way D-Pad"
    GamepadControlType.ARROW -> "D-Pad ${c.arrowDirection.name.replace('_', ' ')}"
    GamepadControlType.COMBO -> "${GamepadButtonNames.label(c.buttonIndex, naming)} + ${GamepadButtonNames.label(c.comboSecondIndex, naming)}"
}

private fun controlKindBadge(c: GamepadControlSpec): String = when (c.type) {
    GamepadControlType.BUTTON -> "BUTTON"
    GamepadControlType.TRIGGER -> "TRIGGER"
    GamepadControlType.STICK -> "STICK"
    GamepadControlType.DPAD -> "D-PAD"
    GamepadControlType.ARROW -> "STEER / ARROW"
    GamepadControlType.COMBO -> "DUAL L1+L2"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GamepadConsoleEditor(viewModel: GamepadBuilderViewModel) {
    val draftPair by viewModel.draft.collectAsStateWithLifecycle()
    val (_, spec) = draftPair ?: return
    val selectedId by viewModel.selectedId.collectAsStateWithLifecycle()
    val previewMode by viewModel.previewMode.collectAsStateWithLifecycle()
    val canUndo by viewModel.canUndo.collectAsStateWithLifecycle()
    val canRedo by viewModel.canRedo.collectAsStateWithLifecycle()
    val saving by viewModel.saving.collectAsStateWithLifecycle()
    val heatmapGrip by viewModel.heatmapGrip.collectAsStateWithLifecycle()
    val hasAbSlot by viewModel.hasAbSlot.collectAsStateWithLifecycle()
    val versions by viewModel.versions.collectAsStateWithLifecycle()
    val activeLayer by viewModel.activeLayer.collectAsStateWithLifecycle()
    val lastPressed by viewModel.lastPressed.collectAsStateWithLifecycle()

    val selectedControl = remember(spec.controls, selectedId) {
        spec.controls.firstOrNull { it.id == selectedId }
    }

    var confirmExit by remember { mutableStateOf(false) }
    var renameOpen by remember { mutableStateOf(false) }
    var labelEditOpen by remember { mutableStateOf(false) }
    var bindingSheetOpen by remember { mutableStateOf(false) }
    var controlTuningOpen by remember { mutableStateOf(false) }
    var deckTuningOpen by remember { mutableStateOf(false) }
    var showWireBadges by rememberSaveable { mutableStateOf(false) }
    var landscapeDeckMaximized by rememberSaveable { mutableStateOf(false) }
    var workbenchTab by rememberSaveable { mutableStateOf("Controls") }

    val tryClose = {
        if (viewModel.hasDraftChanges) confirmExit = true else viewModel.closeDraft()
    }
    BackHandler { tryClose() }

    // Ensure live preview input is always neutralized on pause/exit
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) viewModel.neutralizeHid()
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
            viewModel.neutralizeHid()
        }
    }

    val liveEvents = remember(viewModel, spec.shiftControlId) {
        object : GamepadEvents {
            override fun onButton(control: GamepadControlSpec, pressed: Boolean) {
                if (spec.shiftControlId.isNotBlank() && control.id == spec.shiftControlId) {
                    viewModel.onShift(pressed)
                }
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

    val landscape = isLandscape()

    Column(Modifier.fillMaxSize()) {
        // ---- Hardware Console Top Bar ----
        EditorConsoleTopBar(
            name = spec.name,
            controlCount = spec.controls.size,
            dirty = viewModel.hasDraftChanges,
            canUndo = canUndo && !previewMode,
            canRedo = canRedo && !previewMode,
            previewMode = previewMode,
            saving = saving,
            landscape = landscape,
            deckMaximized = landscapeDeckMaximized,
            lastPressed = lastPressed,
            onBack = tryClose,
            onRename = { renameOpen = true },
            onUndo = viewModel::undo,
            onRedo = viewModel::redo,
            onTogglePreview = viewModel::togglePreview,
            onToggleMaximize = { landscapeDeckMaximized = !landscapeDeckMaximized },
            onPlay = viewModel::saveAndPlayDraft,
            onSave = viewModel::saveDraft
        )

        if (landscape) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    HardwareEditorDeck(
                        spec = spec,
                        selectedId = selectedId,
                        previewMode = previewMode,
                        activeLayer = activeLayer,
                        heatmapGrip = heatmapGrip,
                        showWireBadges = showWireBadges,
                        liveEvents = liveEvents,
                        viewModel = viewModel,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                if (!landscapeDeckMaximized && !previewMode) {
                    ConsoleWorkbenchSurface(
                        spec = spec,
                        selectedControl = selectedControl,
                        workbenchTab = workbenchTab,
                        onSelectTab = { workbenchTab = it },
                        onOpenLabelEdit = { labelEditOpen = true },
                        onOpenBinding = { bindingSheetOpen = true },
                        onOpenControlTuning = { controlTuningOpen = true },
                        onOpenDeckTuning = {
                            viewModel.loadVersions()
                            deckTuningOpen = true
                        },
                        viewModel = viewModel,
                        landscape = true,
                        modifier = Modifier
                            .width(274.dp)
                            .fillMaxHeight()
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(if (previewMode) 1f else 0.52f)
                ) {
                    HardwareEditorDeck(
                        spec = spec,
                        selectedId = selectedId,
                        previewMode = previewMode,
                        activeLayer = activeLayer,
                        heatmapGrip = heatmapGrip,
                        showWireBadges = showWireBadges,
                        liveEvents = liveEvents,
                        viewModel = viewModel,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                if (!previewMode) {
                    ConsoleWorkbenchSurface(
                        spec = spec,
                        selectedControl = selectedControl,
                        workbenchTab = workbenchTab,
                        onSelectTab = { workbenchTab = it },
                        onOpenLabelEdit = { labelEditOpen = true },
                        onOpenBinding = { bindingSheetOpen = true },
                        onOpenControlTuning = { controlTuningOpen = true },
                        onOpenDeckTuning = {
                            viewModel.loadVersions()
                            deckTuningOpen = true
                        },
                        viewModel = viewModel,
                        landscape = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.48f)
                    )
                }
            }
        }
    }

    // ---- Dialogs & Console Bottom Sheets ----

    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { if (!saving) confirmExit = false },
            title = { Text("Save controller changes?") },
            text = { Text("Save your controller edits before leaving, or discard this session.") },
            confirmButton = {
                TextButton(
                    enabled = !saving,
                    onClick = {
                        confirmExit = false
                        viewModel.saveDraft()
                    }
                ) {
                    Text(if (saving) "Saving…" else "Save & exit")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !saving,
                    onClick = {
                        confirmExit = false
                        viewModel.closeDraft()
                    }
                ) {
                    Text("Discard", color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }

    if (renameOpen) {
        var draftName by remember(spec.name) { mutableStateOf(spec.name) }
        AlertDialog(
            onDismissRequest = { renameOpen = false },
            title = { Text("Controller name") },
            text = {
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it.take(GamepadLayoutSpec.NAME_MAX) },
                    label = { Text("Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = draftName.isNotBlank(),
                    onClick = {
                        viewModel.rename(draftName.trim())
                        renameOpen = false
                    }
                ) { Text("Done") }
            },
            dismissButton = {
                TextButton(onClick = { renameOpen = false }) { Text("Cancel") }
            }
        )
    }

    if (labelEditOpen && selectedControl != null) {
        var lbl by remember(selectedControl.id) { mutableStateOf(selectedControl.label) }
        var icn by remember(selectedControl.id) { mutableStateOf(selectedControl.icon) }
        AlertDialog(
            onDismissRequest = { labelEditOpen = false },
            title = { Text("Control label") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = lbl,
                        onValueChange = { lbl = it.take(12) },
                        label = { Text("Cap text (e.g. A, GAS, 1 LP)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = icn,
                        onValueChange = { icn = it.take(4) },
                        label = { Text("Optional glyph / symbol") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.updateSelected { it.copy(label = lbl.trim(), icon = icn.trim()) }
                        labelEditOpen = false
                    }
                ) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { labelEditOpen = false }) { Text("Cancel") }
            }
        )
    }

    if (bindingSheetOpen && selectedControl != null) {
        ControlBindingSheet(
            control = selectedControl,
            naming = spec.naming,
            onDismiss = { bindingSheetOpen = false },
            viewModel = viewModel
        )
    }

    if (controlTuningOpen && selectedControl != null) {
        ControlProTuningSheet(
            control = selectedControl,
            spec = spec,
            onDismiss = { controlTuningOpen = false },
            viewModel = viewModel
        )
    }

    if (deckTuningOpen) {
        DeckProTuningSheet(
            spec = spec,
            heatmapGrip = heatmapGrip,
            showWireBadges = showWireBadges,
            onToggleWireBadges = { showWireBadges = !showWireBadges },
            hasAbSlot = hasAbSlot,
            versions = versions,
            onDismiss = { deckTuningOpen = false },
            viewModel = viewModel
        )
    }
}

@Composable
private fun EditorConsoleTopBar(
    name: String,
    controlCount: Int,
    dirty: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    previewMode: Boolean,
    saving: Boolean,
    landscape: Boolean,
    deckMaximized: Boolean,
    lastPressed: String,
    onBack: () -> Unit,
    onRename: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onTogglePreview: () -> Unit,
    onToggleMaximize: () -> Unit,
    onPlay: () -> Unit,
    onSave: () -> Unit
) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (landscape) 42.dp else 54.dp)
                .padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(38.dp)) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
            }

            val titleShape = RoundedCornerShape(9.dp)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(titleShape)
                    .clickable(role = Role.Button, onClick = onRename)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                if (!landscape) {
                    CodeLabel(
                        text = if (previewMode) "LIVE INPUT TEST  ·  ${lastPressed.ifBlank { "READY" }}"
                        else "GAMEPAD BUILDER  ·  $controlCount CONTROLS",
                        color = MaterialTheme.colorScheme.primary,
                        size = 8.sp
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = name + if (dirty) " •" else "",
                        fontFamily = StudioSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (landscape) 15.sp else 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        Icons.Outlined.Edit,
                        contentDescription = "Rename controller",
                        modifier = Modifier.size(13.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!previewMode) {
                IconButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "Undo", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onRedo, enabled = canRedo, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.AutoMirrored.Outlined.Redo, contentDescription = "Redo", modifier = Modifier.size(18.dp))
                }
            }

            // Segmented Edit <-> Test Play Pill
            val modeShape = RoundedCornerShape(10.dp)
            Row(
                modifier = Modifier
                    .clip(modeShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(0.8.dp, MaterialTheme.colorScheme.outline, modeShape)
                    .padding(2.dp)
                    .selectableGroup(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(false to "Edit", true to "Test").forEach { (isTest, label) ->
                    val active = previewMode == isTest
                    val segShape = RoundedCornerShape(8.dp)
                    Row(
                        modifier = Modifier
                            .clip(segShape)
                            .background(if (active) Graphite else Color.Transparent)
                            .selectable(
                                selected = active,
                                role = Role.Tab,
                                onClick = { if (previewMode != isTest) onTogglePreview() }
                            )
                            .padding(horizontal = 7.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (isTest) Icons.Outlined.PlayArrow else Icons.Outlined.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = if (active) Signal else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(2.dp))
                        Text(
                            text = label,
                            fontFamily = StudioSans,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (landscape && !previewMode) {
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = onToggleMaximize, modifier = Modifier.size(34.dp)) {
                    Icon(
                        if (deckMaximized) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                        contentDescription = if (deckMaximized) "Show workbench" else "Full deck view",
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            Spacer(Modifier.width(5.dp))

            val playShape = RoundedCornerShape(10.dp)
            Row(
                modifier = Modifier
                    .height(32.dp)
                    .clip(playShape)
                    .background(Graphite)
                    .border(0.8.dp, Signal.copy(alpha = 0.65f), playShape)
                    .clickable(enabled = !saving, role = Role.Button, onClick = onPlay)
                    .padding(horizontal = if (landscape) 9.dp else 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Outlined.PlayArrow,
                    contentDescription = "Save and play controller",
                    modifier = Modifier.size(15.dp),
                    tint = Signal
                )
                if (landscape) {
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = "Play",
                        fontFamily = StudioSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = Color.White
                    )
                }
            }

            Spacer(Modifier.width(5.dp))

            val saveShape = RoundedCornerShape(10.dp)
            Row(
                modifier = Modifier
                    .height(32.dp)
                    .clip(saveShape)
                    .background(Signal)
                    .clickable(enabled = !saving, role = Role.Button, onClick = onSave)
                    .padding(horizontal = if (landscape) 10.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (saving) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = Ink)
                } else {
                    Icon(Icons.Outlined.Save, contentDescription = "Save", modifier = Modifier.size(15.dp), tint = Ink)
                    if (landscape) {
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Save",
                            fontFamily = StudioSans,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = Ink
                        )
                    }
                }
            }
        }
        HorizontalDivider(thickness = 0.7.dp, color = MaterialTheme.colorScheme.outline)
    }
}

/**
 * Interactive Graphite Hardware Controller Deck.
 * In Test mode, delegates directly to [GamepadCanvas] for 100% authentic runtime feel.
 * In Edit mode, renders every control with live 1:1 drag, Signal selection ring,
 * corner resize handle, alignment crosshairs, and optional grid/reach overlays.
 */
@Composable
private fun HardwareEditorDeck(
    spec: GamepadLayoutSpec,
    selectedId: String?,
    previewMode: Boolean,
    activeLayer: Int,
    heatmapGrip: LayoutIntelligence.GripStyle?,
    showWireBadges: Boolean,
    liveEvents: GamepadEvents,
    viewModel: GamepadBuilderViewModel,
    modifier: Modifier = Modifier
) {
    if (previewMode) {
        GamepadCanvas(
            layout = spec,
            events = liveEvents,
            modifier = modifier,
            activeLayer = activeLayer,
            showDeckSurface = true
        )
        return
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val windowAspect = maxWidth.value / maxHeight.value.coerceAtLeast(1f)
        val targetAspect = if (windowAspect > 1.25f && spec.designAspect >= 1.25f) {
            windowAspect.coerceAtMost(spec.designAspect * 1.42f)
        } else {
            fittedAspect(spec.designAspect, windowAspect)
        }
        val deckW = if (windowAspect > targetAspect) (maxHeight * targetAspect) else maxWidth
        val deckH = if (windowAspect > targetAspect) maxHeight else (maxWidth / targetAspect)
        val deckShape = RoundedCornerShape(20.dp)
        var deckSizePx by remember { mutableStateOf(IntSize.Zero) }
        var draggingId by remember { mutableStateOf<String?>(null) }

        val guides = remember(spec, draggingId) {
            draggingId?.let { viewModel.alignmentGuides(it) }
        }

        Box(
            modifier = Modifier
                .size(deckW, deckH)
                .clip(deckShape)
                .background(Graphite)
                .border(1.2.dp, HardwareBezelBorder, deckShape)
                .onSizeChanged { deckSizePx = it }
                .pointerInput("deck-deselect") {
                    detectTapGestures { viewModel.select(null) }
                }
        ) {
            Blueprint(Modifier.fillMaxSize(), Color.White.copy(alpha = 0.45f))

            if (spec.controls.isEmpty()) {
                CodeLabel(
                    text = "EMPTY CONSOLE DECK  ·  TAP A CONTROL TO PLACE",
                    color = Lilac.copy(alpha = 0.72f),
                    size = 8.5.sp,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            // Optional Snap Grid, Thumb-Reach Arcs & Live Alignment Guides
            Canvas(Modifier.fillMaxSize()) {
                if (spec.gridSize > 0.005f) {
                    val stepX = size.width * spec.gridSize
                    val stepY = size.height * spec.gridSize
                    var gx = stepX
                    while (gx < size.width) {
                        drawLine(Color.White.copy(alpha = 0.08f), Offset(gx, 0f), Offset(gx, size.height), 1f)
                        gx += stepX
                    }
                    var gy = stepY
                    while (gy < size.height) {
                        drawLine(Color.White.copy(alpha = 0.08f), Offset(0f, gy), Offset(size.width, gy), 1f)
                        gy += stepY
                    }
                }

                if (heatmapGrip != null) {
                    LayoutIntelligence.reachZones(heatmapGrip).forEach { zone ->
                        drawCircle(
                            color = Signal.copy(alpha = 0.14f),
                            radius = size.minDimension * zone.comfortable,
                            center = Offset(size.width * zone.cx, size.height * zone.cy)
                        )
                    }
                }

                val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                if (guides != null) {
                    if (guides.verticalCenter) {
                        val px = size.width * 0.5f
                        drawLine(Signal.copy(alpha = 0.85f), Offset(px, 0f), Offset(px, size.height), 1.6.dp.toPx(), pathEffect = dash)
                    }
                    if (guides.horizontalCenter) {
                        val py = size.height * 0.5f
                        drawLine(Signal.copy(alpha = 0.85f), Offset(0f, py), Offset(size.width, py), 1.6.dp.toPx(), pathEffect = dash)
                    }
                    guides.matchX.forEach { mx ->
                        val px = mx * size.width
                        drawLine(Lilac.copy(alpha = 0.70f), Offset(px, 0f), Offset(px, size.height), 1.2.dp.toPx(), pathEffect = dash)
                    }
                    guides.matchY.forEach { my ->
                        val py = my * size.height
                        drawLine(Lilac.copy(alpha = 0.70f), Offset(0f, py), Offset(size.width, py), 1.2.dp.toPx(), pathEffect = dash)
                    }
                }
            }

            // Render every control with direct touch selection, 1:1 drag, and corner resize
            spec.controls.forEach { control ->
                val f = control.frame.sanitized()
                val isSelected = control.id == selectedId
                val cShape = if (control.shape == ControlShape.CIRCLE &&
                    (control.type == GamepadControlType.BUTTON || control.type == GamepadControlType.STICK || control.type == GamepadControlType.DPAD)
                ) CircleShape else RoundedCornerShape(14.dp)

                key(control.id) {
                    Box(
                        modifier = Modifier
                            .offset(x = deckW * f.x, y = deckH * f.y)
                            .size(width = deckW * f.w, height = deckH * f.h)
                    ) {
                        RenderGamepadControl(
                            control = control,
                            events = noOpGamepadEvents,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Interactive hit surface in Edit mode (captures tap + drag cleanly above runtime pointerInput)
                        val latestFrame = androidx.compose.runtime.rememberUpdatedState(f)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (isSelected) {
                                        Modifier.border(2.dp, Signal, cShape)
                                    } else {
                                        Modifier
                                    }
                                )
                                .pointerInput(control.id, deckSizePx) {
                                    detectTapGestures {
                                        viewModel.select(control.id)
                                    }
                                }
                                .pointerInput(control.id to "drag", deckSizePx) {
                                    var startX = 0f
                                    var startY = 0f
                                    var accX = 0f
                                    var accY = 0f
                                    detectDragGestures(
                                        onDragStart = {
                                            viewModel.select(control.id)
                                            val cur = viewModel.selectedControl()?.frame?.sanitized() ?: latestFrame.value
                                            startX = cur.x
                                            startY = cur.y
                                            accX = 0f
                                            accY = 0f
                                            draggingId = control.id
                                            viewModel.beginGesture()
                                        },
                                        onDragEnd = { draggingId = null },
                                        onDragCancel = { draggingId = null }
                                    ) { change, drag ->
                                        change.consume()
                                        if (deckSizePx.width > 0 && deckSizePx.height > 0) {
                                            accX += drag.x / deckSizePx.width.toFloat()
                                            accY += drag.y / deckSizePx.height.toFloat()
                                            var nx = startX + accX
                                            var ny = startY + accY
                                            val curW = viewModel.selectedControl()?.frame?.w ?: latestFrame.value.w
                                            val curH = viewModel.selectedControl()?.frame?.h ?: latestFrame.value.h
                                            // Soft magnetic snap to deck centerlines
                                            if (abs((nx + curW / 2f) - 0.5f) < 0.014f) nx = 0.5f - curW / 2f
                                            if (abs((ny + curH / 2f) - 0.5f) < 0.014f) ny = 0.5f - curH / 2f
                                            viewModel.moveSelected(
                                                nx.coerceIn(0f, (1f - curW).coerceAtLeast(0f)),
                                                ny.coerceIn(0f, (1f - curH).coerceAtLeast(0f))
                                            )
                                        }
                                    }
                                }
                        )

                        if (showWireBadges) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Ink.copy(alpha = 0.82f))
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            ) {
                                CodeLabel(
                                    text = controlBindingLabel(control, spec.naming),
                                    color = Signal,
                                    size = 6.5.sp
                                )
                            }
                        }

                        // Tactile Signal corner resize handle when selected
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Signal, CircleShape)
                                    .border(1.5.dp, Ink, CircleShape)
                                    .pointerInput(control.id to "resize", deckSizePx) {
                                        var startW = 0f
                                        var startH = 0f
                                        var accW = 0f
                                        var accH = 0f
                                        detectDragGestures(
                                            onDragStart = {
                                                val cur = viewModel.selectedControl()?.frame?.sanitized() ?: latestFrame.value
                                                startW = cur.w
                                                startH = cur.h
                                                accW = 0f
                                                accH = 0f
                                                viewModel.beginGesture()
                                            }
                                        ) { change, drag ->
                                            change.consume()
                                            if (deckSizePx.width > 0 && deckSizePx.height > 0) {
                                                accW += drag.x / deckSizePx.width.toFloat()
                                                accH += drag.y / deckSizePx.height.toFloat()
                                                viewModel.resizeSelected(
                                                    (startW + accW).coerceIn(WidgetFrame.MIN_SIZE, 0.75f),
                                                    (startH + accH).coerceIn(WidgetFrame.MIN_SIZE, 0.85f)
                                                )
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Outlined.OpenInFull,
                                    contentDescription = "Resize control",
                                    modifier = Modifier.size(12.dp),
                                    tint = Ink
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Structured Console Workbench — zero horizontal chip-bars!
 * Shows 3 clean tabs (Controls / Modules / Deck) when nothing is selected,
 * or the Selected Control Console Inspector when a control is selected.
 */
@Composable
private fun ConsoleWorkbenchSurface(
    spec: GamepadLayoutSpec,
    selectedControl: GamepadControlSpec?,
    workbenchTab: String,
    onSelectTab: (String) -> Unit,
    onOpenLabelEdit: () -> Unit,
    onOpenBinding: () -> Unit,
    onOpenControlTuning: () -> Unit,
    onOpenDeckTuning: () -> Unit,
    viewModel: GamepadBuilderViewModel,
    landscape: Boolean,
    modifier: Modifier = Modifier
) {
    val panelShape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .clip(panelShape)
            .background(MaterialTheme.colorScheme.surface)
            .border(0.8.dp, MaterialTheme.colorScheme.outline, panelShape)
            .verticalScroll(rememberScrollState())
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        if (selectedControl != null) {
            SelectedControlInspector(
                control = selectedControl,
                naming = spec.naming,
                onOpenLabelEdit = onOpenLabelEdit,
                onOpenBinding = onOpenBinding,
                onOpenControlTuning = onOpenControlTuning,
                viewModel = viewModel
            )
        } else {
            FilterTabs(
                labels = listOf("Controls", "Modules", "Deck"),
                selected = workbenchTab,
                onSelect = onSelectTab,
                modifier = Modifier.fillMaxWidth()
            )

            when (workbenchTab) {
                "Controls" -> AddControlsGrid(viewModel = viewModel, compact = landscape)
                "Modules" -> QuickModulesGrid(spec = spec, viewModel = viewModel)
                else -> DeckQuickSetup(
                    spec = spec,
                    onOpenDeckTuning = onOpenDeckTuning,
                    viewModel = viewModel
                )
            }
        }
    }
}

@Composable
private fun AddControlsGrid(
    viewModel: GamepadBuilderViewModel,
    compact: Boolean
) {
    val items: List<Triple<String, ImageVector, GamepadControlType>> = listOf(
        Triple("Button", Icons.Outlined.RadioButtonChecked, GamepadControlType.BUTTON),
        Triple("Trigger", Icons.Outlined.SmartButton, GamepadControlType.TRIGGER),
        Triple("Stick", Icons.Outlined.Games, GamepadControlType.STICK),
        Triple("D-Pad", Icons.Outlined.Games, GamepadControlType.DPAD),
        Triple("Steer Key", Icons.AutoMirrored.Outlined.KeyboardArrowRight, GamepadControlType.ARROW),
        Triple("Dual L1/2", Icons.Outlined.ViewAgenda, GamepadControlType.COMBO)
    )

    CodeLabel("TAP TO PLACE ON DECK", size = 8.5.sp, color = MaterialTheme.colorScheme.primary)

    val cols = if (compact) 2 else 3
    items.chunked(cols).forEach { rowItems ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            rowItems.forEach { (label, icon, type) ->
                val tileShape = RoundedCornerShape(12.dp)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(if (compact) 52.dp else 56.dp)
                        .clip(tileShape)
                        .background(MaterialTheme.colorScheme.background)
                        .border(0.8.dp, MaterialTheme.colorScheme.outline, tileShape)
                        .clickable(role = Role.Button) { viewModel.addControl(type) }
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = label,
                        fontFamily = StudioSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            repeat(cols - rowItems.size) {
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun QuickModulesGrid(
    spec: GamepadLayoutSpec,
    viewModel: GamepadBuilderViewModel
) {
    val hasLeftStick = spec.controls.any { it.type == GamepadControlType.STICK && it.stickSide == StickSide.LEFT }
    val kits = listOf(
        Triple("abxy", "ABXY Diamond", "4 color domes"),
        Triple("lr_steer", "◀ ▶ Steer Keys", "Left/Right pair"),
        Triple("pedals", "4-Pedal Box", "Gas · Brk · Rev · HB"),
        Triple("shoulders", "L1/L2 + R1/R2", "Full shoulder bar")
    )

    CodeLabel("DROP-IN HARDWARE MODULES", size = 8.5.sp, color = MaterialTheme.colorScheme.primary)

    kits.chunked(2).forEach { pair ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            pair.forEach { (key, title, sub) ->
                val shape = RoundedCornerShape(12.dp)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(shape)
                        .background(MaterialTheme.colorScheme.background)
                        .border(0.8.dp, MaterialTheme.colorScheme.outline, shape)
                        .clickable(role = Role.Button) { viewModel.addQuickKit(key) }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = title,
                        fontFamily = StudioSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    // 1-tap Racing Steering Mode Switcher
    val swapShape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(swapShape)
            .background(Graphite)
            .clickable(role = Role.Button) { viewModel.swapSteeringMode() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp), tint = Signal)
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            CodeLabel("RACING STEERING SWAP", color = Lilac, size = 7.5.sp)
            Text(
                text = if (hasLeftStick) "Convert Stick → ◀ / ▶ Buttons" else "Convert ◀ / ▶ Buttons → Stick",
                fontFamily = StudioSans,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DeckQuickSetup(
    spec: GamepadLayoutSpec,
    onOpenDeckTuning: () -> Unit,
    viewModel: GamepadBuilderViewModel
) {
    val isPortraitDeck = spec.designAspect in 0.1f..0.95f
    val snapLabel = when {
        spec.gridSize <= 0.005f -> "Free"
        spec.gridSize <= 0.03f -> "Fine"
        else -> "Snap"
    }

    CodeLabel("DECK ORIENTATION", size = 8.5.sp, color = MaterialTheme.colorScheme.primary)
    FilterTabs(
        labels = listOf("Landscape", "Portrait"),
        selected = if (isPortraitDeck) "Portrait" else "Landscape",
        onSelect = { pick ->
            viewModel.setDesignAspect(if (pick == "Portrait") 0.56f else GamepadLayoutSpec.TEMPLATE_DESIGN_ASPECT)
        }
    )

    CodeLabel("GRID ALIGNMENT", size = 8.5.sp, color = MaterialTheme.colorScheme.primary)
    FilterTabs(
        labels = listOf("Free", "Fine", "Snap"),
        selected = snapLabel,
        onSelect = { pick ->
            viewModel.setGridSize(
                when (pick) {
                    "Fine" -> 0.025f
                    "Snap" -> 0.05f
                    else -> 0f
                }
            )
        }
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        val actionShape = RoundedCornerShape(11.dp)
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(actionShape)
                .background(MaterialTheme.colorScheme.background)
                .border(0.8.dp, MaterialTheme.colorScheme.outline, actionShape)
                .clickable(role = Role.Button) { viewModel.mirrorWholeLayout() }
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Outlined.Flip, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(5.dp))
            Text("Flip L⇄R", style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(actionShape)
                .background(MaterialTheme.colorScheme.background)
                .border(0.8.dp, MaterialTheme.colorScheme.outline, actionShape)
                .clickable(role = Role.Button, onClick = onOpenDeckTuning)
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(5.dp))
            Text("Deck tuning", style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

@Composable
private fun SelectedControlInspector(
    control: GamepadControlSpec,
    naming: ButtonNaming,
    onOpenLabelEdit: () -> Unit,
    onOpenBinding: () -> Unit,
    onOpenControlTuning: () -> Unit,
    viewModel: GamepadBuilderViewModel
) {
    // Header: Kind + Quick Duplicate / Mirror / Delete / Done
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            CodeLabel(controlKindBadge(control), color = MaterialTheme.colorScheme.primary, size = 8.sp)
            Text(
                text = control.label.ifBlank { controlBindingLabel(control, naming) },
                fontFamily = StudioSans,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        SmallHardwareIconBtn(Icons.Outlined.ContentCopy, "Duplicate", onClick = viewModel::duplicateSelected)
        Spacer(Modifier.width(4.dp))
        SmallHardwareIconBtn(Icons.Outlined.Flip, "Mirror to opposite side", onClick = viewModel::mirrorSelected)
        Spacer(Modifier.width(4.dp))
        SmallHardwareIconBtn(
            Icons.Outlined.DeleteOutline,
            "Delete control",
            tint = MaterialTheme.colorScheme.error,
            onClick = viewModel::removeSelected
        )
        Spacer(Modifier.width(5.dp))
        val doneShape = RoundedCornerShape(9.dp)
        Box(
            modifier = Modifier
                .height(30.dp)
                .clip(doneShape)
                .background(Graphite)
                .clickable(role = Role.Button) { viewModel.select(null) }
                .padding(horizontal = 9.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.Check, contentDescription = "Done selecting", modifier = Modifier.size(15.dp), tint = Signal)
        }
    }

    // 2-Tile Quick Config Row: Label & Input Binding
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        val fieldShape = RoundedCornerShape(11.dp)
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(fieldShape)
                .background(MaterialTheme.colorScheme.background)
                .border(0.8.dp, MaterialTheme.colorScheme.outline, fieldShape)
                .clickable(role = Role.Button, onClick = onOpenLabelEdit)
                .padding(horizontal = 9.dp, vertical = 7.dp)
        ) {
            CodeLabel("CAP LABEL", size = 7.5.sp)
            Text(
                text = control.label.ifBlank { "Set label…" },
                fontFamily = StudioSans,
                fontWeight = FontWeight.Bold,
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(fieldShape)
                .background(MaterialTheme.colorScheme.background)
                .border(0.8.dp, MaterialTheme.colorScheme.outline, fieldShape)
                .clickable(role = Role.Button, onClick = onOpenBinding)
                .padding(horizontal = 9.dp, vertical = 7.dp)
        ) {
            CodeLabel("HID INPUT", size = 7.5.sp)
            Text(
                text = controlBindingLabel(control, naming),
                fontFamily = StudioSans,
                fontWeight = FontWeight.Bold,
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    // Tactile D-Pad Nudge + Size Stepper Bar
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SmallHardwareIconBtn(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Nudge left") { viewModel.nudgeSelected(-0.015f, 0f) }
        SmallHardwareIconBtn(Icons.Outlined.KeyboardArrowUp, "Nudge up") { viewModel.nudgeSelected(0f, -0.02f) }
        SmallHardwareIconBtn(Icons.Outlined.KeyboardArrowDown, "Nudge down") { viewModel.nudgeSelected(0f, 0.02f) }
        SmallHardwareIconBtn(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Nudge right") { viewModel.nudgeSelected(0.015f, 0f) }
        Spacer(Modifier.weight(1f))
        SmallTextStepBtn("−", "Shrink") { viewModel.scaleSelected(0.90f) }
        CodeLabel("SIZE", size = 8.sp, modifier = Modifier.padding(horizontal = 3.dp))
        SmallTextStepBtn("+", "Enlarge") { viewModel.scaleSelected(1.10f) }
    }

    // 8 Tactile 3D Gel Dome Color Swatches
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        consoleDomePalette.forEach { (colorName, argb) ->
            val selectedColor = (control.color and 0x00FFFFFFL) == (argb and 0x00FFFFFFL)
            val c = argb.toComposeColor()
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(domeVerticalBrush(c, false), CircleShape)
                    .border(
                        width = if (selectedColor) 2.dp else 0.9.dp,
                        color = if (selectedColor) MaterialTheme.colorScheme.onSurface else Color.White.copy(alpha = 0.35f),
                        shape = CircleShape
                    )
                    .clickable(role = Role.RadioButton) {
                        viewModel.updateSelected { it.copy(color = argb) }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (selectedColor) {
                    Box(Modifier.size(6.dp).background(Color.White, CircleShape))
                }
            }
        }
    }

    // Pro Control Tuning Row (matches GamepadScreen's "Pro tuning" sheet trigger)
    val tuneShape = RoundedCornerShape(11.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(tuneShape)
            .background(MaterialTheme.colorScheme.background)
            .border(0.8.dp, MaterialTheme.colorScheme.outline, tuneShape)
            .clickable(role = Role.Button, onClick = onOpenControlTuning)
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text(
            text = "Pro control tuning",
            fontFamily = StudioSans,
            fontWeight = FontWeight.Bold,
            fontSize = 12.5.sp,
            modifier = Modifier.weight(1f)
        )
        CodeLabel("CURVE · TURBO · SHAPE", size = 7.5.sp)
    }
}

@Composable
private fun SmallHardwareIconBtn(
    icon: ImageVector,
    contentDescription: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.background)
            .border(0.8.dp, MaterialTheme.colorScheme.outline, shape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(15.dp), tint = tint)
    }
}

@Composable
private fun SmallTextStepBtn(
    text: String,
    contentDescription: String,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.background)
            .border(0.8.dp, MaterialTheme.colorScheme.outline, shape)
            .clickable(role = Role.Button, onClickLabel = contentDescription, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, fontFamily = StudioSans, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

// ======================================================================
// Visual Controller Input Binding Sheet
// ======================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ControlBindingSheet(
    control: GamepadControlSpec,
    naming: ButtonNaming,
    onDismiss: () -> Unit,
    viewModel: GamepadBuilderViewModel
) {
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CodeLabel("CONTROLLER INPUT MAPPING", color = MaterialTheme.colorScheme.primary)
            Text("Assign HID input", style = MaterialTheme.typography.headlineMedium)

            when (control.type) {
                GamepadControlType.BUTTON, GamepadControlType.TRIGGER -> {
                    CodeLabel("SELECT GAMEPAD BUTTON (1–16)", size = 8.5.sp)
                    (0..15).toList().chunked(4).forEach { rowIndices ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            rowIndices.forEach { idx ->
                                val active = control.buttonIndex == idx
                                val shape = RoundedCornerShape(10.dp)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(42.dp)
                                        .clip(shape)
                                        .background(if (active) Graphite else MaterialTheme.colorScheme.surface)
                                        .border(
                                            if (active) 1.3.dp else 0.8.dp,
                                            if (active) Signal else MaterialTheme.colorScheme.outline,
                                            shape
                                        )
                                        .clickable(role = Role.RadioButton) {
                                            val defaultShort = GamepadButtonNames.label(idx, naming).substringBefore(" (")
                                            viewModel.updateSelected { c ->
                                                c.copy(
                                                    buttonIndex = idx,
                                                    label = if (c.label.length <= 2 || c.label in setOf("LB", "RB", "LT", "RT", "L1", "R1", "L2", "R2", "View", "Menu")) defaultShort else c.label
                                                )
                                            }
                                            onDismiss()
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = GamepadButtonNames.label(idx, naming),
                                        fontFamily = StudioSans,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.5.sp,
                                        color = if (active) Signal else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
                GamepadControlType.STICK -> {
                    CodeLabel("ANALOG STICK AXIS PAIR", size = 8.5.sp)
                    FilterTabs(
                        labels = listOf("Left Stick (LS)", "Right Stick (RS)"),
                        selected = if (control.stickSide == StickSide.LEFT) "Left Stick (LS)" else "Right Stick (RS)",
                        onSelect = { pick ->
                            viewModel.updateSelected {
                                it.copy(stickSide = if (pick.startsWith("Left")) StickSide.LEFT else StickSide.RIGHT)
                            }
                            onDismiss()
                        }
                    )
                }
                GamepadControlType.DPAD -> {
                    CodeLabel("DIRECTIONAL HAT PRECISION", size = 8.5.sp)
                    FilterTabs(
                        labels = listOf("4-Way Cardinal", "8-Way Fighter (Diagonals)"),
                        selected = if (control.eightWay) "8-Way Fighter (Diagonals)" else "4-Way Cardinal",
                        onSelect = { pick ->
                            viewModel.updateSelected { it.copy(eightWay = pick.startsWith("8-Way")) }
                            onDismiss()
                        }
                    )
                }
                GamepadControlType.ARROW -> {
                    CodeLabel("HAT DIRECTION", size = 8.5.sp)
                    val dirs = listOf(
                        ArrowDirection.LEFT to "◀ Left",
                        ArrowDirection.RIGHT to "▶ Right",
                        ArrowDirection.UP to "▲ Up",
                        ArrowDirection.DOWN to "▼ Down",
                        ArrowDirection.UP_LEFT to "◤ Up-Left",
                        ArrowDirection.UP_RIGHT to "◥ Up-Right",
                        ArrowDirection.DOWN_LEFT to "◣ Down-Left",
                        ArrowDirection.DOWN_RIGHT to "◢ Down-Right"
                    )
                    dirs.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { (dir, text) ->
                                val active = control.arrowDirection == dir
                                val shape = RoundedCornerShape(10.dp)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(42.dp)
                                        .clip(shape)
                                        .background(if (active) Graphite else MaterialTheme.colorScheme.surface)
                                        .border(0.8.dp, if (active) Signal else MaterialTheme.colorScheme.outline, shape)
                                        .clickable(role = Role.RadioButton) {
                                            val glyph = text.substringBefore(' ')
                                            viewModel.updateSelected { it.copy(arrowDirection = dir, label = glyph) }
                                            onDismiss()
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = text,
                                        fontFamily = StudioSans,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp,
                                        color = if (active) Signal else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
                GamepadControlType.COMBO -> {
                    CodeLabel("TOP ZONE (BUMPER)", size = 8.5.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(4 to "L1 / LB", 5 to "R1 / RB").forEach { (idx, lbl) ->
                            OutlinedButton(
                                onClick = { viewModel.updateSelected { it.copy(buttonIndex = idx, label = if (idx == 4) "L" else "R") } },
                                modifier = Modifier.weight(1f)
                            ) { Text(lbl) }
                        }
                    }
                    CodeLabel("BOTTOM ZONE (TRIGGER)", size = 8.5.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(6 to "L2 / LT", 7 to "R2 / RT").forEach { (idx, lbl) ->
                            OutlinedButton(
                                onClick = { viewModel.updateSelected { it.copy(comboSecondIndex = idx) } },
                                modifier = Modifier.weight(1f)
                            ) { Text(lbl) }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().height(44.dp),
                shape = RoundedCornerShape(12.dp)
            ) { Text("Done") }
            Spacer(Modifier.height(18.dp))
        }
    }
}

// ======================================================================
// Per-Control Pro Tuning Sheet (modeled on GamepadScreen's ProDialog)
// ======================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ControlProTuningSheet(
    control: GamepadControlSpec,
    spec: GamepadLayoutSpec,
    onDismiss: () -> Unit,
    viewModel: GamepadBuilderViewModel
) {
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
            CodeLabel("PRO CONTROL TUNING", color = MaterialTheme.colorScheme.primary)
            Text(
                text = control.label.ifBlank { controlKindBadge(control) },
                style = MaterialTheme.typography.headlineMedium
            )

            // Cap Shape
            if (control.type == GamepadControlType.BUTTON || control.type == GamepadControlType.TRIGGER) {
                CodeLabel("CAP GEOMETRY", size = 8.5.sp)
                FilterTabs(
                    labels = listOf("Circle", "Rounded", "Square"),
                    selected = when (control.shape) {
                        ControlShape.CIRCLE -> "Circle"
                        ControlShape.ROUNDED -> "Rounded"
                        ControlShape.SQUARE -> "Square"
                    },
                    onSelect = { pick ->
                        val s = when (pick) {
                            "Circle" -> ControlShape.CIRCLE
                            "Square" -> ControlShape.SQUARE
                            else -> ControlShape.ROUNDED
                        }
                        viewModel.updateSelected { it.copy(shape = s) }
                    }
                )

                CodeLabel("PRESS BEHAVIOR", size = 8.5.sp)
                FilterTabs(
                    labels = listOf("Momentary", "Toggle", "Multi-Tap", "Slide", "Radial"),
                    selected = when (control.buttonMode) {
                        ButtonMode.MOMENTARY -> "Momentary"
                        ButtonMode.TOGGLE -> "Toggle"
                        ButtonMode.MULTI_TAP -> "Multi-Tap"
                        ButtonMode.SLIDE -> "Slide"
                        ButtonMode.RADIAL -> "Radial"
                    },
                    onSelect = { pick ->
                        val m = when (pick) {
                            "Toggle" -> ButtonMode.TOGGLE
                            "Multi-Tap" -> ButtonMode.MULTI_TAP
                            "Slide" -> ButtonMode.SLIDE
                            "Radial" -> ButtonMode.RADIAL
                            else -> ButtonMode.MOMENTARY
                        }
                        viewModel.updateSelected { it.copy(buttonMode = m) }
                    }
                )

                ConsoleToggleRow(
                    title = "Turbo rapid-fire",
                    detail = "Auto-repeat presses while held (${control.turboRate} Hz)",
                    checked = control.turbo,
                    onCheckedChange = { on -> viewModel.updateSelected { it.copy(turbo = on) } }
                )
                if (control.turbo) {
                    SliderWithCaption(
                        label = "Turbo rate",
                        valueText = "${control.turboRate} / sec",
                        value = control.turboRate.toFloat(),
                        range = 2f..20f,
                        onChange = { v -> viewModel.updateSelected(withUndo = false) { it.copy(turboRate = v.toInt()) } }
                    )
                }
            }

            if (control.type == GamepadControlType.STICK) {
                CodeLabel("RESPONSE CURVE", size = 8.5.sp)
                FilterTabs(
                    labels = listOf("Linear", "Exponential", "Aggressive"),
                    selected = when (control.curve) {
                        ResponseCurve.LINEAR -> "Linear"
                        ResponseCurve.EXPONENTIAL -> "Exponential"
                        ResponseCurve.AGGRESSIVE -> "Aggressive"
                    },
                    onSelect = { pick ->
                        val c = when (pick) {
                            "Exponential" -> ResponseCurve.EXPONENTIAL
                            "Aggressive" -> ResponseCurve.AGGRESSIVE
                            else -> ResponseCurve.LINEAR
                        }
                        viewModel.updateSelected { it.copy(curve = c) }
                    }
                )
                SliderWithCaption(
                    label = "Stick dead-zone",
                    valueText = "${control.deadZone}%",
                    value = control.deadZone.toFloat(),
                    range = 0f..40f,
                    onChange = { v -> viewModel.updateSelected(withUndo = false) { it.copy(deadZone = v.toInt()) } }
                )
                CodeLabel("GATE SHAPE", size = 8.5.sp)
                FilterTabs(
                    labels = listOf("Circular", "Square"),
                    selected = if (control.stickGate == StickGate.SQUARE) "Square" else "Circular",
                    onSelect = { pick ->
                        viewModel.updateSelected {
                            it.copy(stickGate = if (pick == "Square") StickGate.SQUARE else StickGate.CIRCLE)
                        }
                    }
                )
                ConsoleToggleRow(
                    title = "8-way guide lines",
                    detail = "Show directional notches inside the recessed well",
                    checked = control.stickGuides,
                    onCheckedChange = { on -> viewModel.updateSelected { it.copy(stickGuides = on) } }
                )
                ConsoleToggleRow(
                    title = "Long-press L3 / R3 click",
                    detail = "Hold stick center for 350ms to click L3/R3",
                    checked = control.stickClickIndex >= 0,
                    onCheckedChange = { on ->
                        val clickIdx = if (!on) -1 else if (control.stickSide == StickSide.LEFT) 10 else 11
                        viewModel.updateSelected { it.copy(stickClickIndex = clickIdx) }
                    }
                )
            }

            if (control.type == GamepadControlType.DPAD) {
                ConsoleToggleRow(
                    title = "8-way diagonals",
                    detail = "Enable NE / SE / SW / NW crouch-dash & diagonal inputs",
                    checked = control.eightWay,
                    onCheckedChange = { on -> viewModel.updateSelected { it.copy(eightWay = on) } }
                )
                CodeLabel("TOUCH RESPONSE", size = 8.5.sp)
                FilterTabs(
                    labels = listOf("Classic Cross", "Circular Sweep"),
                    selected = if (control.dpadStyle == DpadStyle.CIRCULAR) "Circular Sweep" else "Classic Cross",
                    onSelect = { pick ->
                        viewModel.updateSelected {
                            it.copy(dpadStyle = if (pick.startsWith("Circular")) DpadStyle.CIRCULAR else DpadStyle.CROSS)
                        }
                    }
                )
            }

            if (control.type == GamepadControlType.ARROW) {
                CodeLabel("STEER KEY SHAPE", size = 8.5.sp)
                FilterTabs(
                    labels = listOf("Rounded", "Pill", "Square"),
                    selected = when (control.arrowStyle) {
                        ArrowStyle.ARROW -> "Pill"
                        ArrowStyle.SQUARE -> "Square"
                        else -> "Rounded"
                    },
                    onSelect = { pick ->
                        val st = when (pick) {
                            "Pill" -> ArrowStyle.ARROW
                            "Square" -> ArrowStyle.SQUARE
                            else -> ArrowStyle.ROUNDED
                        }
                        viewModel.updateSelected { it.copy(arrowStyle = st) }
                    }
                )
                ConsoleToggleRow(
                    title = "Hold-to-repeat",
                    detail = "Repeat directional taps while held",
                    checked = control.arrowRepeat,
                    onCheckedChange = { on -> viewModel.updateSelected { it.copy(arrowRepeat = on) } }
                )
            }

            // Opacity + Haptics + Shift Layer
            SliderWithCaption(
                label = "Cap opacity",
                valueText = "${(control.opacity * 100).toInt()}%",
                value = control.opacity * 100f,
                range = 25f..100f,
                onChange = { v -> viewModel.updateSelected(withUndo = false) { it.copy(opacity = v / 100f) } }
            )

            CodeLabel("HAPTIC FEEDBACK", size = 8.5.sp)
            FilterTabs(
                labels = listOf("Light", "Medium", "Heavy", "Off"),
                selected = when (control.haptic) {
                    HapticPattern.NONE -> "Off"
                    HapticPattern.MEDIUM_CLICK -> "Medium"
                    HapticPattern.HEAVY_THUD -> "Heavy"
                    else -> "Light"
                },
                onSelect = { pick ->
                    val hp = when (pick) {
                        "Off" -> HapticPattern.NONE
                        "Medium" -> HapticPattern.MEDIUM_CLICK
                        "Heavy" -> HapticPattern.HEAVY_THUD
                        else -> HapticPattern.LIGHT_TAP
                    }
                    viewModel.updateSelected { it.copy(haptic = hp) }
                }
            )

            CodeLabel("SHIFT LAYER", size = 8.5.sp)
            FilterTabs(
                labels = listOf("Base Layer", "Shift Layer", "Act as Shift Key"),
                selected = when {
                    spec.shiftControlId == control.id -> "Act as Shift Key"
                    control.layer == 1 -> "Shift Layer"
                    else -> "Base Layer"
                },
                onSelect = { pick ->
                    when (pick) {
                        "Act as Shift Key" -> viewModel.setSelectedAsShift()
                        "Shift Layer" -> viewModel.setSelectedLayer(1)
                        else -> viewModel.setSelectedLayer(0)
                    }
                }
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

// ======================================================================
// Deck-Wide Pro Tuning Sheet (Sensitivity, Naming, Reach Map, A/B, Tags)
// ======================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DeckProTuningSheet(
    spec: GamepadLayoutSpec,
    heatmapGrip: LayoutIntelligence.GripStyle?,
    showWireBadges: Boolean,
    onToggleWireBadges: () -> Unit,
    hasAbSlot: Boolean,
    versions: List<GamepadLayoutSpec>,
    onDismiss: () -> Unit,
    viewModel: GamepadBuilderViewModel
) {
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
            CodeLabel("CONTROLLER CONSOLE", color = MaterialTheme.colorScheme.primary)
            Text("Deck tuning & tools", style = MaterialTheme.typography.headlineMedium)

            SliderWithCaption(
                label = "Global stick sensitivity",
                valueText = "${spec.stickSensitivity}%",
                value = spec.stickSensitivity.toFloat(),
                range = 20f..100f,
                onChange = { viewModel.setStickSensitivity(it.toInt()) }
            )

            CodeLabel("BUTTON NAMING CONVENTION", size = 8.5.sp)
            FilterTabs(
                labels = listOf("Xbox (ABXY)", "PlayStation (✕○□△)"),
                selected = if (spec.naming == ButtonNaming.PLAYSTATION) "PlayStation (✕○□△)" else "Xbox (ABXY)",
                onSelect = { pick ->
                    viewModel.setNaming(if (pick.startsWith("PlayStation")) ButtonNaming.PLAYSTATION else ButtonNaming.XBOX)
                }
            )

            CodeLabel("THUMB-REACH COMFORT OVERLAY", size = 8.5.sp)
            FilterTabs(
                labels = listOf("Off", "Two-Thumb", "Claw", "Palm"),
                selected = when (heatmapGrip) {
                    LayoutIntelligence.GripStyle.TWO_THUMB -> "Two-Thumb"
                    LayoutIntelligence.GripStyle.CLAW -> "Claw"
                    LayoutIntelligence.GripStyle.PALM -> "Palm"
                    null -> "Off"
                },
                onSelect = { pick ->
                    viewModel.setHeatmapGrip(
                        when (pick) {
                            "Two-Thumb" -> LayoutIntelligence.GripStyle.TWO_THUMB
                            "Claw" -> LayoutIntelligence.GripStyle.CLAW
                            "Palm" -> LayoutIntelligence.GripStyle.PALM
                            else -> null
                        }
                    )
                }
            )

            ConsoleToggleRow(
                title = "Show HID binding badges on deck",
                detail = "Display live button/axis assignments on every control",
                checked = showWireBadges,
                onCheckedChange = { onToggleWireBadges() }
            )

            CodeLabel("GENRE TAGS", size = 8.5.sp)
            genreTagOptions.chunked(4).forEach { tagRow ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    tagRow.forEach { tag ->
                        val on = tag in spec.tags
                        val shape = RoundedCornerShape(9.dp)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(shape)
                                .background(if (on) Graphite else MaterialTheme.colorScheme.surface)
                                .border(0.8.dp, if (on) Signal else MaterialTheme.colorScheme.outline, shape)
                                .clickable(role = Role.Checkbox) { viewModel.toggleTag(tag) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tag,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (on) Signal else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            CodeLabel("LAYOUT TOOLS & A/B COMPARE", size = 8.5.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { viewModel.tidyBounds() },
                    modifier = Modifier.weight(1f)
                ) { Text("Tidy bounds") }
                OutlinedButton(
                    onClick = { if (hasAbSlot) viewModel.toggleAb() else viewModel.setAbSlot() },
                    modifier = Modifier.weight(1f)
                ) { Text(if (hasAbSlot) "Swap A ⇄ B" else "Store Slot B") }
            }

            if (versions.isNotEmpty()) {
                CodeLabel("SAVED SNAPSHOTS (${versions.size})", size = 8.5.sp)
                versions.take(3).forEachIndexed { idx, ver ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Snapshot #${idx + 1} · ${ver.controls.size} controls",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { viewModel.revertTo(ver); onDismiss() }) {
                            Text("Restore")
                        }
                    }
                }
            }

            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(12.dp)
            ) { Text("Done") }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
internal fun ConsoleToggleRow(
    title: String,
    detail: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val shape = RoundedCornerShape(11.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(0.8.dp, MaterialTheme.colorScheme.outline, shape)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
internal fun SliderWithCaption(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            CodeLabel(valueText, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}
