package com.aeropad.console.ui.screens.mouse

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aeropad.console.di.studioViewModel
import com.aeropad.console.model.HidDescriptorMode
import com.aeropad.console.model.MouseButton
import com.aeropad.console.ui.components.KeyCard
import com.aeropad.console.ui.components.NotConnectedBanner
import com.aeropad.console.ui.components.isLandscape
import com.aeropad.console.ui.components.rememberHaptic
import com.aeropad.console.ui.gestures.detectTwoFingerGestures
import com.aeropad.console.ui.navigation.Routes
import com.aeropad.console.ui.studio.CodeLabel
import com.aeropad.console.ui.studio.Edge
import com.aeropad.console.ui.studio.FilterTabs
import com.aeropad.console.ui.studio.LocalStudioNavigate
import com.aeropad.console.ui.studio.StudioTopAppBar
import com.aeropad.console.ui.theme.Graphite
import com.aeropad.console.ui.theme.Lilac
import com.aeropad.console.ui.theme.Signal
import com.aeropad.console.viewmodel.RemoteControlViewModel
import com.aeropad.console.viewmodel.SettingsViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun MouseScreen(
    onBack: () -> Unit,
    onOpenAirMouse: (() -> Unit)? = null,
    viewModel: RemoteControlViewModel = studioViewModel(),
    settingsVm: SettingsViewModel = studioViewModel()
) {
    val connected by viewModel.isConnected.collectAsStateWithLifecycle()
    val vibration by viewModel.vibrationsEnabled.collectAsStateWithLifecycle()
    val haptic = rememberHaptic(vibration)
    val precision by viewModel.precisionMode.collectAsStateWithLifecycle()
    val scrolling by viewModel.scrollMode.collectAsStateWithLifecycle()
    val locked by viewModel.dragLock.collectAsStateWithLifecycle()
    val mouseSettings by settingsVm.mouse.collectAsStateWithLifecycle()
    val appSettings by settingsVm.app.collectAsStateWithLifecycle()

    val navigate = LocalStudioNavigate.current
    val compact = isLandscape()
    val mode = when {
        scrolling -> "Scroll"
        precision -> "Precision"
        else -> "Pointer"
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val releaseActiveGesture = {
            if (viewModel.dragLock.value) {
                viewModel.toggleDragLock()
            }
            viewModel.onTrackpadGestureEnd()
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                releaseActiveGesture()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            releaseActiveGesture()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        StudioTopAppBar(
            title = { Text("Trackpad") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                IconButton(onClick = { navigate(Routes.FULL_KEYBOARD) }) {
                    Icon(Icons.Outlined.Keyboard, contentDescription = "Open full keyboard")
                }
                if (onOpenAirMouse != null) {
                    IconButton(onClick = onOpenAirMouse) {
                        Icon(Icons.Outlined.Vibration, contentDescription = "Open air mouse")
                    }
                }
                IconButton(onClick = { navigate("${Routes.ADVANCED}?section=mouse") }) {
                    Icon(Icons.Outlined.Tune, contentDescription = "Trackpad tuning")
                }
            }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (compact) 12.dp else Edge)
        ) {
            NotConnectedBanner(!connected)

            val descriptorMode = appSettings.effectiveDescriptorMode()
            if (descriptorMode != HidDescriptorMode.DESKTOP) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${descriptorMode.label} HID · using a Mac?",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { settingsVm.setHidDescriptorMode(HidDescriptorMode.DESKTOP) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text(
                            text = "Switch to Mac mode",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = if (compact) 2.dp else 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterTabs(
                    labels = listOf("Pointer", "Precision", "Scroll"),
                    selected = mode,
                    onSelect = { selected ->
                        viewModel.setScrollMode(selected == "Scroll")
                        viewModel.setPrecisionMode(selected == "Precision")
                    },
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(6.dp))
                val lockShape = RoundedCornerShape(9.dp)
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(lockShape)
                        .background(
                            color = if (locked) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            shape = lockShape
                        )
                        .border(
                            width = 0.8.dp,
                            color = MaterialTheme.colorScheme.outline,
                            shape = lockShape
                        )
                        .clickable {
                            haptic()
                            viewModel.toggleDragLock()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (locked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                        contentDescription = if (locked) "Release drag lock" else "Enable drag lock",
                        modifier = Modifier.size(17.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(modifier = Modifier.height(7.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                var activePoint by remember { mutableStateOf<Offset?>(null) }
                var pressPos by remember { mutableStateOf(Offset.Zero) }
                var edgeScroll by remember { mutableStateOf(false) }

                val trail = remember { mutableStateListOf<Offset>() }
                val ripples = remember { mutableStateListOf<Offset>() }
                val fxScope = rememberCoroutineScope()

                fun spawnRipple(pos: Offset?) {
                    pos ?: return
                    ripples.add(pos)
                    fxScope.launch {
                        delay(550L)
                        ripples.remove(pos)
                    }
                }

                fun extendTrail(pos: Offset) {
                    trail.add(pos)
                    if (trail.size > 14) {
                        trail.removeAt(0)
                    }
                }

                val verticalScrollStrip: @Composable () -> Unit = {
                    val railShape = RoundedCornerShape(12.dp)
                    Box(
                        modifier = Modifier
                            .width(if (compact) 35.dp else 40.dp)
                            .fillMaxHeight()
                            .clip(railShape)
                            .background(MaterialTheme.colorScheme.primaryContainer, railShape)
                            .semantics { contentDescription = "Vertical scroll strip" }
                            .pointerInput(viewModel) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    viewModel.onScrollDelta(dragAmount.y)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SwapVert,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                if (mouseSettings.leftHanded) {
                    verticalScrollStrip()
                }

                val padShape = RoundedCornerShape(17.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(padShape)
                        .background(Graphite, padShape)
                        .semantics {
                            contentDescription =
                                "Trackpad: drag to move, tap to click, hold for secondary click"
                        }
                        .pointerInput(viewModel) {
                            detectTwoFingerGestures(
                                onTap = {
                                    haptic()
                                    viewModel.onTrackpadTwoFingerTap()
                                },
                                onPan = viewModel::onPan
                            )
                        }
                        .pointerInput(viewModel) {
                            detectTapGestures(
                                onPress = { pos ->
                                    activePoint = pos
                                    pressPos = pos
                                    try {
                                        tryAwaitRelease()
                                    } finally {
                                        activePoint = null
                                    }
                                },
                                onTap = {
                                    haptic()
                                    spawnRipple(pressPos)
                                    viewModel.onTrackpadTap()
                                },
                                onDoubleTap = {
                                    haptic()
                                    spawnRipple(pressPos)
                                    viewModel.onTrackpadDoubleTap()
                                },
                                onLongPress = {
                                    haptic()
                                    spawnRipple(pressPos)
                                    viewModel.onTrackpadLongPress()
                                }
                            )
                        }
                        .pointerInput(viewModel, mouseSettings.leftHanded) {
                            detectDragGestures(
                                onDragStart = { pos ->
                                    activePoint = pos
                                    trail.clear()
                                    extendTrail(pos)
                                    edgeScroll = if (mouseSettings.leftHanded) {
                                        pos.x < size.width * 0.12f
                                    } else {
                                        pos.x > size.width * 0.88f
                                    }
                                    viewModel.onTrackpadGestureStart()
                                },
                                onDragEnd = {
                                    activePoint = null
                                    trail.clear()
                                    edgeScroll = false
                                    viewModel.onTrackpadGestureEnd()
                                },
                                onDragCancel = {
                                    activePoint = null
                                    trail.clear()
                                    viewModel.onTrackpadGestureEnd()
                                }
                            ) { change, delta ->
                                change.consume()
                                activePoint = change.position
                                extendTrail(change.position)
                                if (edgeScroll) {
                                    viewModel.onScrollDelta(delta.y)
                                } else {
                                    viewModel.onTrackpadDelta(
                                        delta.x,
                                        delta.y,
                                        change.uptimeMillis
                                    )
                                }
                            }
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val step = 17.dp.toPx()
                        val dotRadius = 0.85.dp.toPx()
                        var y = step
                        while (y < size.height) {
                            var x = step
                            while (x < size.width) {
                                drawCircle(Color(0xFF57545F), dotRadius, Offset(x, y))
                                x += step
                            }
                            y += step
                        }
                    }

                    CodeLabel(
                        text = "TOUCH SURFACE  /  01",
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(13.dp),
                        color = Lilac,
                        size = 8.sp,
                        tracking = 0.9.sp
                    )

                    if (activePoint == null) {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.TouchApp,
                                contentDescription = null,
                                modifier = Modifier.size(if (compact) 24.dp else 35.dp),
                                tint = Lilac.copy(alpha = 0.8f)
                            )
                            if (!compact) {
                                Spacer(modifier = Modifier.height(9.dp))
                                Text(
                                    text = if (scrolling) "Pan in any direction" else "Drag to move",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White
                                )
                            }
                        }
                    }

                    CodeLabel(
                        text = if (locked) "DRAG LOCKED" else mode.uppercase(),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(13.dp),
                        color = Color(0xFFB7AFC1),
                        size = 8.sp
                    )

                    Canvas(modifier = Modifier.fillMaxSize()) {
                        if (appSettings.showTouches) {
                            trail.forEachIndexed { index, pointOffset ->
                                val alpha = 0.18f + 0.55f * (index + 1) / trail.size
                                drawCircle(
                                    color = Signal.copy(alpha = alpha),
                                    radius = 7.dp.toPx(),
                                    center = pointOffset
                                )
                            }
                            ripples.forEach { rippleCenter ->
                                drawCircle(
                                    color = Signal.copy(alpha = 0.85f),
                                    radius = 12.dp.toPx(),
                                    center = rippleCenter,
                                    style = Stroke(width = 2.dp.toPx())
                                )
                                drawCircle(
                                    color = Lilac.copy(alpha = 0.5f),
                                    radius = 22.dp.toPx(),
                                    center = rippleCenter,
                                    style = Stroke(width = 1.5.dp.toPx())
                                )
                                drawCircle(
                                    color = Lilac.copy(alpha = 0.25f),
                                    radius = 34.dp.toPx(),
                                    center = rippleCenter,
                                    style = Stroke(width = 1.2.dp.toPx())
                                )
                            }
                        }
                    }
                }

                if (!mouseSettings.leftHanded) {
                    verticalScrollStrip()
                }

                if (compact) {
                    Column(
                        modifier = Modifier
                            .width(100.dp)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        orderedMouseButtons(mouseSettings.leftHanded).forEach { (label, button) ->
                            KeyCard(
                                label = label,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                height = 20.dp,
                                emphasized = button == MouseButton.LEFT
                            ) {
                                haptic()
                                viewModel.clickButton(button)
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            val horizontalStripShape = RoundedCornerShape(10.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (compact) 28.dp else 38.dp)
                    .clip(horizontalStripShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant, horizontalStripShape)
                    .semantics { contentDescription = "Horizontal scroll strip" }
                    .pointerInput(viewModel) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            viewModel.onPan(dragAmount.x, 0f)
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.SwapHoriz,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(7.dp))
                CodeLabel(text = "HORIZONTAL SCROLL", size = 8.sp, tracking = 1.1.sp)
            }

            if (!compact) {
                Spacer(modifier = Modifier.height(9.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    orderedMouseButtons(mouseSettings.leftHanded).forEach { (label, button) ->
                        KeyCard(
                            label = label,
                            modifier = Modifier.weight(
                                if (button == MouseButton.MIDDLE) 0.8f else 1.2f
                            ),
                            height = 52.dp,
                            emphasized = button == MouseButton.LEFT
                        ) {
                            haptic()
                            viewModel.clickButton(button)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Two fingers scroll in any direction. Tap with two fingers for right-click.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(if (compact) 6.dp else 15.dp))
        }
    }
}

private fun orderedMouseButtons(leftHanded: Boolean): List<Pair<String, MouseButton>> {
    val buttons = listOf(
        "Left click" to MouseButton.LEFT,
        "Middle" to MouseButton.MIDDLE,
        "Right click" to MouseButton.RIGHT
    )
    return if (leftHanded) buttons.reversed() else buttons
}
