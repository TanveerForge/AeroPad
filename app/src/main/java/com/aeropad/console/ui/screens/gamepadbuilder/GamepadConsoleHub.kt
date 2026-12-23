package com.aeropad.console.ui.screens.gamepadbuilder

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aeropad.console.data.gamepad.GamepadProfile
import com.aeropad.console.domain.CsvListCodec
import com.aeropad.console.model.gamepad.GamepadControlType
import com.aeropad.console.model.gamepad.GamepadLayoutSpec
import com.aeropad.console.ui.components.NotConnectedBanner
import com.aeropad.console.ui.components.isLandscape
import com.aeropad.console.ui.components.toComposeColor
import com.aeropad.console.ui.gamepad.HardwareBezelBorder
import com.aeropad.console.ui.gamepad.HardwareCapColor
import com.aeropad.console.ui.gamepad.isNeutralHardwareTint
import com.aeropad.console.ui.studio.Blueprint
import com.aeropad.console.ui.studio.CodeLabel
import com.aeropad.console.ui.studio.Edge
import com.aeropad.console.ui.studio.FilterTabs
import com.aeropad.console.ui.studio.HubShape
import com.aeropad.console.ui.studio.SectionTitle
import com.aeropad.console.ui.studio.StudioSearch
import com.aeropad.console.ui.studio.StudioTopAppBar
import com.aeropad.console.ui.theme.ConsoleOrange
import com.aeropad.console.ui.theme.Graphite
import com.aeropad.console.ui.theme.Ink
import com.aeropad.console.ui.theme.Lilac
import com.aeropad.console.ui.theme.Signal
import com.aeropad.console.ui.theme.StudioSans
import com.aeropad.console.viewmodel.GamepadBuilderViewModel

private data class StarterPreset(
    val key: String,
    val title: String,
    val subtitle: String,
    val badge: String
)

private val starterPresets = listOf(
    StarterPreset("gta", "GTA Dual-Analog", "Dual sticks, L1/L2/R1/R2, D-pad, Horn/Look & action diamond", "ACTION"),
    StarterPreset("tekken", "Tekken 8-Way Fighter", "8-way D-pad + 4-limb buttons (1 LP, 2 RP, 3 LK, 4 RK) + Heat/Rage", "FIGHTING"),
    StarterPreset("racing_analog", "Racing (Analog Stick)", "Smooth analog stick steering + Gas, Brake, Reverse, Handbrake & Nitro", "RACING"),
    StarterPreset("racing_buttons", "Racing (L/R Buttons)", "Tactile ◀ / ▶ steering buttons + Gas, Brake, Reverse & Handbrake", "RACING"),
    StarterPreset("fps", "FPS Shooter", "Left movement stick, ABXY diamond, L1/R1 & D-pad", "FPS"),
    StarterPreset("fighting", "Arcade 6-Button", "8-way D-pad + 6-button arcade punch/kick grid", "ARCADE"),
    StarterPreset("casual", "Casual Platformer", "4-way D-pad + oversized Jump & Fire domes", "CASUAL"),
    StarterPreset("blank_landscape", "Blank Landscape Deck", "Empty 16:9 Graphite controller deck", "BLANK"),
    StarterPreset("blank_portrait", "Blank Portrait Deck", "Empty vertical one-hand controller deck", "PORTRAIT")
)

private val hubCategories = listOf("All", "My pads", "Action & FPS", "Fighting", "Racing")

private fun matchesHubCategory(profile: GamepadProfile, tab: String): Boolean = when (tab) {
    "All" -> true
    "My pads" -> !profile.isBuiltIn
    "Action & FPS" -> profile.spec.tags.any { it.equals("GTA", true) || it.equals("Action", true) || it.equals("FPS", true) || it.equals("Casual", true) }
    "Fighting" -> profile.spec.tags.any { it.equals("Fighting", true) }
    "Racing" -> profile.spec.tags.any { it.equals("Racing", true) }
    else -> true
}

internal fun summarizeSpecControls(spec: GamepadLayoutSpec): String {
    val sticks = spec.controls.count { it.type == GamepadControlType.STICK }
    val dpads = spec.controls.count { it.type == GamepadControlType.DPAD }
    val arrows = spec.controls.count { it.type == GamepadControlType.ARROW }
    val triggers = spec.controls.count { it.type == GamepadControlType.TRIGGER || it.type == GamepadControlType.COMBO }
    val buttons = spec.controls.count { it.type == GamepadControlType.BUTTON }
    val parts = buildList {
        if (sticks > 0) add(if (sticks == 1) "1 stick" else "$sticks sticks")
        if (arrows > 0) add("$arrows steer keys")
        if (dpads > 0) {
            val eight = spec.controls.any { it.type == GamepadControlType.DPAD && it.eightWay }
            add(if (eight) "8-way D-pad" else "D-pad")
        }
        if (triggers > 0) add("$triggers triggers")
        if (buttons > 0) add("$buttons buttons")
    }
    return if (parts.isEmpty()) "Empty controller deck" else parts.joinToString("  ·  ")
}

/**
 * Miniature Graphite hardware controller deck thumbnail — renders actual stick wells,
 * 4-arm cross D-pads, directional caps, triggers, and colored dome buttons.
 */
@Composable
fun MiniGamepadDeckPreview(
    spec: GamepadLayoutSpec,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(11.dp)
    Canvas(
        modifier = modifier
            .clip(shape)
            .background(Graphite)
            .border(0.8.dp, HardwareBezelBorder, shape)
            .padding(5.dp)
    ) {
        if (spec.controls.isEmpty()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            drawLine(Lilac.copy(alpha = 0.45f), Offset(cx - 8.dp.toPx(), cy), Offset(cx + 8.dp.toPx(), cy), 1.4.dp.toPx())
            drawLine(Lilac.copy(alpha = 0.45f), Offset(cx, cy - 8.dp.toPx()), Offset(cx, cy + 8.dp.toPx()), 1.4.dp.toPx())
            return@Canvas
        }
        spec.controls.forEach { c ->
            val f = c.frame.sanitized()
            val x = f.x * size.width
            val y = f.y * size.height
            val w = (f.w * size.width).coerceAtLeast(3f)
            val h = (f.h * size.height).coerceAtLeast(3f)
            val center = Offset(x + w / 2f, y + h / 2f)
            val r = (if (w < h) w else h) / 2f
            val tint = if (isNeutralHardwareTint(c.color)) HardwareCapColor else c.color.toComposeColor()

            when (c.type) {
                GamepadControlType.STICK -> {
                    drawCircle(Color(0xFF3A3546), radius = r, center = center)
                    drawCircle(Color.White.copy(alpha = 0.16f), radius = r, center = center, style = Stroke(1f))
                    val capColor = if ((c.color and 0x00FFFFFFL) == 0x2F6BFFL) Lilac else tint
                    drawCircle(capColor, radius = (r * 0.48f).coerceAtLeast(2f), center = center)
                }
                GamepadControlType.DPAD -> {
                    val arm = (r * 0.62f).coerceAtLeast(2f)
                    drawRoundRect(
                        color = Color(0xFF565066),
                        topLeft = Offset(center.x - arm / 2f, center.y - r * 0.9f),
                        size = Size(arm, r * 1.8f),
                        cornerRadius = CornerRadius(2f, 2f)
                    )
                    drawRoundRect(
                        color = Color(0xFF565066),
                        topLeft = Offset(center.x - r * 0.9f, center.y - arm / 2f),
                        size = Size(r * 1.8f, arm),
                        cornerRadius = CornerRadius(2f, 2f)
                    )
                }
                GamepadControlType.TRIGGER, GamepadControlType.COMBO -> {
                    drawRoundRect(
                        color = if (isNeutralHardwareTint(c.color)) Color(0xFF5C556E) else tint,
                        topLeft = Offset(x, y),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                    )
                }
                GamepadControlType.ARROW -> {
                    drawRoundRect(
                        color = tint,
                        topLeft = Offset(x, y),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )
                }
                GamepadControlType.BUTTON -> {
                    if (c.shape == com.aeropad.console.model.gamepad.ControlShape.CIRCLE) {
                        drawCircle(color = tint, radius = r * 0.92f, center = center)
                    } else {
                        drawRoundRect(
                            color = tint,
                            topLeft = Offset(x, y),
                            size = Size(w, h),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GamepadConsoleHub(
    viewModel: GamepadBuilderViewModel,
    onBack: () -> Unit,
    onImportRequest: () -> Unit
) {
    val allProfiles by viewModel.profiles.collectAsStateWithLifecycle()
    val filtered by viewModel.filteredProfiles.collectAsStateWithLifecycle()
    val query by viewModel.profileQuery.collectAsStateWithLifecycle()
    val isConnected by viewModel.isConnected.collectAsStateWithLifecycle()
    val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()
    val favoriteIds = remember(appSettings.favoriteGamepads) {
        CsvListCodec.decode(appSettings.favoriteGamepads).toSet()
    }

    var selectedTab by rememberSaveable { mutableStateOf("All") }
    var showCreateSheet by rememberSaveable { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<GamepadProfile?>(null) }

    val templatePriority = remember {
        mapOf(
            "GTA Layout" to 0,
            "Tekken Fighter" to 1,
            "Racing Layout" to 2,
            "Racing (Buttons)" to 3,
            "FPS Layout" to 4,
            "Fighting Layout" to 5,
            "Casual Layout" to 6
        )
    }

    val shown = remember(filtered, selectedTab, favoriteIds) {
        filtered
            .filter { matchesHubCategory(it, selectedTab) }
            .sortedWith(
                compareByDescending<GamepadProfile> { it.id.toString() in favoriteIds }
                    .thenBy { it.isBuiltIn }
                    .thenBy { if (it.isBuiltIn) (templatePriority[it.spec.name] ?: 99) else 0 }
                    .thenByDescending { it.id }
            )
    }

    val landscape = isLandscape()

    Column(Modifier.fillMaxSize()) {
        StudioTopAppBar(
            title = { Text("Gamepad Builder") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                IconButton(onClick = onImportRequest) {
                    Icon(Icons.Outlined.FileDownload, contentDescription = "Import gamepad JSON")
                }
                IconButton(onClick = { showCreateSheet = true }) {
                    Icon(Icons.Outlined.Add, contentDescription = "New controller")
                }
            }
        )

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val twoColumn = landscape || maxWidth >= 620.dp

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = Edge, end = Edge, bottom = 24.dp)
            ) {
                item {
                    Spacer(Modifier.height(10.dp))
                    NotConnectedBanner(!isConnected)
                    if (appSettings.effectiveDescriptorMode() == com.aeropad.console.model.HidDescriptorMode.DESKTOP) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Mac / Desktop HID active — switch to Standard HID for native controller input.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            androidx.compose.material3.TextButton(
                                onClick = {
                                    viewModel.setHidDescriptorMode(
                                        com.aeropad.console.model.HidDescriptorMode.GAMEPAD
                                    )
                                }
                            ) {
                                Text("Enable Gamepad HID")
                            }
                        }
                    }
                }

                // Graphite Console Hero Card (matches LayoutStudio & GamepadScreen hardware finish)
                item {
                    Spacer(Modifier.height(8.dp))
                    val heroHeight = if (landscape) 84.dp else 112.dp
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(heroHeight)
                            .clip(HubShape)
                            .background(Graphite)
                            .border(1.dp, HardwareBezelBorder, HubShape)
                            .clickable(role = Role.Button) { showCreateSheet = true }
                    ) {
                        Blueprint(Modifier.fillMaxSize(), Lilac)
                        Column(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = 16.dp, end = 66.dp)
                        ) {
                            CodeLabel("CONTROLLER CONSOLE", color = Lilac, size = 9.sp)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Build your gamepad.",
                                style = if (landscape) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Custom Graphite decks for GTA, Tekken & racing.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFD8D1E2),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 15.dp)
                                .size(38.dp)
                                .background(Signal, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = "Create controller", Modifier.size(22.dp), tint = Ink)
                        }
                    }
                }

                // Search + FilterTabs (matches LayoutStudio & GamepadScreen)
                item {
                    Spacer(Modifier.height(14.dp))
                    if (twoColumn) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.weight(0.95f)) {
                                StudioSearch(query, viewModel::setProfileQuery, "Search controllers & genres")
                            }
                            Box(Modifier.weight(1.25f)) {
                                FilterTabs(hubCategories, selectedTab, { selectedTab = it })
                            }
                        }
                    } else {
                        SectionTitle("Controller decks")
                        Spacer(Modifier.height(9.dp))
                        StudioSearch(query, viewModel::setProfileQuery, "Search controllers & genres")
                        Spacer(Modifier.height(10.dp))
                        FilterTabs(hubCategories, selectedTab, { selectedTab = it })
                    }
                    Spacer(Modifier.height(12.dp))
                }

                if (shown.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                Icons.Outlined.SportsEsports,
                                contentDescription = null,
                                modifier = Modifier.size(34.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = if (query.isNotBlank()) "No matching controllers"
                                else if (selectedTab == "My pads") "No custom pads yet"
                                else if (allProfiles.isEmpty()) "Loading controller decks…"
                                else "No controllers in this filter",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (query.isNotBlank()) "Try a different search term."
                                else "Start from GTA, Tekken, Racing or a blank Graphite deck.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(6.dp))
                            TextButton(
                                onClick = {
                                    if (query.isNotBlank()) viewModel.setProfileQuery("")
                                    else showCreateSheet = true
                                }
                            ) {
                                Text(if (query.isNotBlank()) "Clear search" else "New controller")
                            }
                        }
                    }
                } else if (twoColumn) {
                    val pairs = shown.chunked(2)
                    items(pairs, key = { pair -> pair.first().id }) { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            pair.forEach { profile ->
                                ControllerDeckCard(
                                    profile = profile,
                                    isFavorite = profile.id.toString() in favoriteIds,
                                    onPlay = { viewModel.play(profile.id) },
                                    onEdit = { viewModel.edit(profile) },
                                    onDuplicate = { viewModel.duplicate(profile.id) },
                                    onExport = { viewModel.requestExport(profile.id) },
                                    onToggleFavorite = { viewModel.toggleFavorite(profile.id) },
                                    onDelete = if (profile.isBuiltIn) null else ({ deleteTarget = profile }),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                } else {
                    items(shown, key = { it.id }) { profile ->
                        ControllerDeckCard(
                            profile = profile,
                            isFavorite = profile.id.toString() in favoriteIds,
                            onPlay = { viewModel.play(profile.id) },
                            onEdit = { viewModel.edit(profile) },
                            onDuplicate = { viewModel.duplicate(profile.id) },
                            onExport = { viewModel.requestExport(profile.id) },
                            onToggleFavorite = { viewModel.toggleFavorite(profile.id) },
                            onDelete = if (profile.isBuiltIn) null else ({ deleteTarget = profile }),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(9.dp))
                    }
                }
            }
        }
    }

    if (showCreateSheet) {
        var customName by rememberSaveable { mutableStateOf("") }
        var chosenKey by rememberSaveable { mutableStateOf("gta") }
        ModalBottomSheet(
            onDismissRequest = { showCreateSheet = false },
            containerColor = MaterialTheme.colorScheme.background,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Edge)
            ) {
                CodeLabel("CONTROLLER CONSOLE", color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(4.dp))
                Text("New controller", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = customName,
                    onValueChange = { customName = it.take(GamepadLayoutSpec.NAME_MAX) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Controller name (optional)") },
                    placeholder = {
                        val presetTitle = starterPresets.firstOrNull { it.key == chosenKey }?.title ?: "My gamepad"
                        Text("My $presetTitle")
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(Modifier.height(14.dp))
                CodeLabel("STARTING HARDWARE TEMPLATE", size = 9.sp)
                Spacer(Modifier.height(7.dp))
                starterPresets.forEach { preset ->
                    val chosen = preset.key == chosenKey
                    val rowShape = RoundedCornerShape(11.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .background(
                                if (chosen) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surface
                            )
                            .border(
                                width = if (chosen) 1.2.dp else 0.7.dp,
                                color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                shape = rowShape
                            )
                            .clickable(role = Role.RadioButton) { chosenKey = preset.key }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(preset.title, style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.width(7.dp))
                                CodeLabel(preset.badge, color = MaterialTheme.colorScheme.primary, size = 8.sp)
                            }
                            Text(
                                text = preset.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (chosen) {
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                Icons.Outlined.Check,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        val trimmed = customName.trim()
                        showCreateSheet = false
                        viewModel.newFromTemplate(chosenKey)
                        if (trimmed.isNotEmpty()) {
                            viewModel.rename(trimmed)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Open in Gamepad Builder")
                }
                Spacer(Modifier.height(22.dp))
            }
        }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete controller?") },
            text = {
                Text("“${target.spec.name}” will be removed from your collection. This cannot be undone.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.delete(target.id)
                        deleteTarget = null
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Keep")
                }
            }
        )
    }
}

@Composable
private fun ControllerDeckCard(
    profile: GamepadProfile,
    isFavorite: Boolean,
    onPlay: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onExport: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    var menuOpen by remember { mutableStateOf(false) }
    val cardShape = RoundedCornerShape(15.dp)
    val tagBadge = buildString {
        append(if (profile.isBuiltIn) "TEMPLATE" else "CUSTOM PAD")
        if (profile.spec.tags.isNotEmpty()) {
            append("  ·  ")
            append(profile.spec.tags.take(2).joinToString(" · ").uppercase())
        }
    }

    Row(
        modifier = modifier
            .clip(cardShape)
            .background(MaterialTheme.colorScheme.surface)
            .border(0.8.dp, MaterialTheme.colorScheme.outline, cardShape)
            .clickable(role = Role.Button, onClick = onPlay)
            .padding(start = 9.dp, top = 9.dp, bottom = 9.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MiniGamepadDeckPreview(
            spec = profile.spec,
            modifier = Modifier.size(width = 72.dp, height = 46.dp)
        )
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CodeLabel(
                    text = tagBadge,
                    color = if (profile.isBuiltIn) MaterialTheme.colorScheme.primary else ConsoleOrange,
                    size = 7.5.sp,
                    tracking = 0.7.sp,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (isFavorite) {
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        Icons.Outlined.Star,
                        contentDescription = "Favorited",
                        modifier = Modifier.size(12.dp),
                        tint = ConsoleOrange
                    )
                }
            }
            Spacer(Modifier.height(1.dp))
            Text(
                text = profile.spec.name,
                fontFamily = StudioSans,
                fontWeight = FontWeight.Bold,
                fontSize = 14.5.sp,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = summarizeSpecControls(profile.spec),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(5.dp))

        // Tactile Edit action button
        val editShape = RoundedCornerShape(9.dp)
        Box(
            modifier = Modifier
                .size(31.dp)
                .clip(editShape)
                .background(MaterialTheme.colorScheme.background)
                .border(0.8.dp, MaterialTheme.colorScheme.outline, editShape)
                .clickable(role = Role.Button, onClick = onEdit),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Outlined.Edit,
                contentDescription = "Edit ${profile.spec.name}",
                modifier = Modifier.size(15.dp),
                tint = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(Modifier.width(4.dp))

        // Primary Graphite/Signal Play hardware pill
        val playShape = RoundedCornerShape(9.dp)
        Row(
            modifier = Modifier
                .height(31.dp)
                .clip(playShape)
                .background(Graphite)
                .clickable(role = Role.Button, onClick = onPlay)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Outlined.PlayArrow,
                contentDescription = "Play ${profile.spec.name}",
                modifier = Modifier.size(15.dp),
                tint = Signal
            )
            Spacer(Modifier.width(2.dp))
            Text(
                text = "Play",
                fontFamily = StudioSans,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = Color.White
            )
        }

        Box {
            IconButton(
                onClick = { menuOpen = true },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    Icons.Outlined.MoreHoriz,
                    contentDescription = "More options for ${profile.spec.name}",
                    modifier = Modifier.size(18.dp)
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(if (profile.isBuiltIn) "Customize copy" else "Edit controller") },
                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                    onClick = { menuOpen = false; onEdit() }
                )
                DropdownMenuItem(
                    text = { Text(if (isFavorite) "Unpin favorite" else "Pin favorite") },
                    leadingIcon = {
                        Icon(
                            if (isFavorite) Icons.Outlined.Star else Icons.Outlined.StarOutline,
                            contentDescription = null
                        )
                    },
                    onClick = { menuOpen = false; onToggleFavorite() }
                )
                DropdownMenuItem(
                    text = { Text("Duplicate") },
                    leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                    onClick = { menuOpen = false; onDuplicate() }
                )
                DropdownMenuItem(
                    text = { Text("Export JSON") },
                    leadingIcon = { Icon(Icons.Outlined.FileUpload, contentDescription = null) },
                    onClick = { menuOpen = false; onExport() }
                )
                if (onDelete != null) {
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        onClick = { menuOpen = false; onDelete() }
                    )
                }
            }
        }
    }
}
