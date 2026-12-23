package com.aeropad.console.ui.gamepad

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import com.aeropad.console.model.gamepad.ArrowDirection
import com.aeropad.console.model.gamepad.ArrowStyle
import com.aeropad.console.model.gamepad.GamepadControlSpec
import com.aeropad.console.ui.studio.CodeLabel
import com.aeropad.console.ui.theme.Graphite
import com.aeropad.console.ui.theme.Ink
import com.aeropad.console.ui.theme.Signal
import com.aeropad.console.ui.theme.StudioSans
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Hardware-grade Console renderers for advanced gamepad controls:
 *  - [ToggleControl]: latching hardware key with [Signal] LED indicator
 *  - [MultiTapControl]: 3D dome cap with `×2` multi-tap badge
 *  - [SlideControl]: low-profile piano-slide dome cap
 *  - [RadialControl]: 3D dome cap + [Graphite] radial command wheel
 *  - [ArrowControl]: sculpted 3D directional steering/arrow keycap
 *  - [ComboControl]: dual-zone stacked L1/L2 or R1/R2 shoulder module
 */

@Composable
private fun Modifier.pressTracking(
    key: String,
    onChange: (Boolean) -> Unit
): Modifier {
    val latestOnChange by rememberUpdatedState(onChange)
    return pointerInput(key) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            latestOnChange(true)
            try {
                do {
                    val event = awaitPointerEvent()
                    event.changes.forEach { if (it.id == down.id && it.pressed) it.consume() }
                } while (event.changes.any { it.id == down.id && it.pressed })
            } finally {
                latestOnChange(false)
            }
        }
    }
}

@Composable
internal fun Modifier.pressGlow(control: GamepadControlSpec, active: Boolean): Modifier {
    if (!control.pressGlow) return this
    val alpha by animateFloatAsState(
        targetValue = if (active) 0.9f else 0f,
        animationSpec = tween(if (active) 40 else 220),
        label = "pressGlow"
    )
    if (alpha <= 0.01f) return this
    return this.border(
        1.8.dp,
        Signal.copy(alpha = alpha * 0.85f),
        controlShape(control.shape)
    )
}

// ----------------------------------------------------------------------
// TOGGLE — tap = latch ON (stays lit with Signal LED), tap again = OFF
// ----------------------------------------------------------------------

@Composable
internal fun ToggleControl(
    control: GamepadControlSpec,
    events: GamepadEvents,
    modifier: Modifier
) {
    val latched = events.latches().value[control.id] == true
    val shape = controlShapeFor(control)
    val base = if (latched && isNeutralHardwareTint(control.color)) Signal else controlColor(control)
    val fg = onCapContentColor(base)

    BoxWithConstraints(
        modifier = modifier
            .shadow(if (latched) 2.dp else 5.dp, shape, ambientColor = base, spotColor = base)
            .clip(shape)
            .background(domeVerticalBrush(base, latched), shape)
            .border(
                width = if (latched) 1.5.dp else 1.dp,
                color = if (latched) Signal else Color.White.copy(alpha = 0.25f),
                shape = shape
            )
            .pressTracking(control.id) { pressed ->
                if (pressed) events.onToggle(control)
            },
        contentAlignment = Alignment.Center
    ) {
        val minDim = min(maxWidth.value, maxHeight.value)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = control.label.ifBlank { "LATCH" },
                fontFamily = StudioSans,
                fontWeight = FontWeight.Bold,
                fontSize = (minDim * 0.28f).coerceIn(10f, 15f).sp,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (minDim >= 30f) {
                Spacer(Modifier.height(2.dp))
                Box(
                    modifier = Modifier
                        .size(width = 16.dp, height = 3.dp)
                        .clip(CircleShape)
                        .background(
                            if (latched) (if (fg == Ink) Ink else Signal)
                            else fg.copy(alpha = 0.28f),
                            CircleShape
                        )
                )
            }
        }
    }
}

// ----------------------------------------------------------------------
// MULTI-TAP — single tap = primary, double tap = secondary
// ----------------------------------------------------------------------

@Composable
internal fun MultiTapControl(
    control: GamepadControlSpec,
    events: GamepadEvents,
    modifier: Modifier
) {
    var active by remember { mutableStateOf(false) }
    val shape = controlShapeFor(control)
    val base = controlColor(control)
    val fg = onCapContentColor(base)
    val sink by animateFloatAsState(if (active) 1f else 0f, tween(70), label = "mtSink")

    BoxWithConstraints(
        modifier = modifier
            .graphicsLayer {
                val s = 1f - 0.05f * sink
                scaleX = s; scaleY = s
            }
            .shadow(if (active) 1.dp else 5.dp, shape, ambientColor = base, spotColor = base)
            .clip(shape)
            .background(domeVerticalBrush(base, active), shape)
            .border(1.dp, Color.White.copy(alpha = if (active) 0.55f else 0.28f), shape)
            .pressGlow(control, active)
            .pressTracking(control.id) { pressed ->
                active = pressed
                if (pressed) events.onMultiTap(control)
            },
        contentAlignment = Alignment.Center
    ) {
        val minDim = min(maxWidth.value, maxHeight.value)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = control.label.ifBlank { "1|2" },
                fontFamily = StudioSans,
                fontWeight = FontWeight.Bold,
                fontSize = (minDim * 0.28f).coerceIn(10f, 15f).sp,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (minDim >= 32f) {
                CodeLabel("×2 TAP", color = fg.copy(alpha = 0.72f), size = 7.sp)
            }
        }
    }
}

// ----------------------------------------------------------------------
// SLIDE — low-profile piano-slide dome cap
// ----------------------------------------------------------------------

@Composable
internal fun SlideControl(
    control: GamepadControlSpec,
    events: GamepadEvents,
    modifier: Modifier
) {
    var active by remember { mutableStateOf(false) }
    val shape = controlShapeFor(control)
    val base = if (active && isNeutralHardwareTint(control.color)) Signal else controlColor(control)
    val fg = onCapContentColor(base)

    BoxWithConstraints(
        modifier = modifier
            .shadow(if (active) 1.dp else 4.dp, shape, ambientColor = base, spotColor = base)
            .clip(shape)
            .background(domeVerticalBrush(base, active), shape)
            .border(1.dp, Color.White.copy(alpha = if (active) 0.55f else 0.26f), shape)
            .pressGlow(control, active)
            .pressTracking(control.id) { pressed ->
                active = pressed
                events.onButton(control, pressed)
            },
        contentAlignment = Alignment.Center
    ) {
        val minDim = min(maxWidth.value, maxHeight.value)
        Text(
            text = control.label.ifBlank { "SLIDE" },
            fontFamily = StudioSans,
            fontWeight = FontWeight.Bold,
            fontSize = (minDim * 0.28f).coerceIn(10f, 15f).sp,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ----------------------------------------------------------------------
// RADIAL — tap = primary, long-press = Graphite hardware radial wheel
// ----------------------------------------------------------------------

@Composable
internal fun RadialControl(
    control: GamepadControlSpec,
    events: GamepadEvents,
    modifier: Modifier
) {
    var open by remember { mutableStateOf(false) }
    val shape = controlShapeFor(control)
    val base = controlColor(control)
    val fg = onCapContentColor(base)

    BoxWithConstraints(
        modifier = modifier
            .shadow(5.dp, shape, ambientColor = base, spotColor = base)
            .clip(shape)
            .background(domeVerticalBrush(base, open), shape)
            .border(1.dp, Color.White.copy(alpha = 0.28f), shape)
            .pointerInput(control.id) {
                detectTapGestures(
                    onTap = { events.onRadialPick(control, control.buttonIndex) },
                    onLongPress = { open = true }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        val minDim = min(maxWidth.value, maxHeight.value)
        Text(
            text = control.label.ifBlank { "◎" },
            fontFamily = StudioSans,
            fontWeight = FontWeight.Bold,
            fontSize = (minDim * 0.30f).coerceIn(10f, 16f).sp,
            color = fg,
            maxLines = 1
        )
    }

    if (open) {
        Popup(
            alignment = Alignment.Center,
            onDismissRequest = { open = false }
        ) {
            val options = control.radialOptions.ifEmpty { listOf(0, 1, 2, 3) }
            Box(
                modifier = Modifier
                    .size(220.dp)
                    .shadow(12.dp, CircleShape)
                    .clip(CircleShape)
                    .background(Graphite.copy(alpha = 0.96f), CircleShape)
                    .border(1.2.dp, Color(0xFF4C4659), CircleShape)
            ) {
                val radiusPx = with(LocalDensity.current) { 76.dp.toPx() }
                options.forEachIndexed { i, opt ->
                    val angle = 2.0 * Math.PI * i / options.size - Math.PI / 2
                    val ox = (cos(angle) * radiusPx).roundToInt()
                    val oy = (sin(angle) * radiusPx).roundToInt()
                    val optBase = base.copy(alpha = 1f)
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .offset { IntOffset(ox, oy) }
                            .size(50.dp)
                            .shadow(4.dp, CircleShape)
                            .clip(CircleShape)
                            .background(domeVerticalBrush(optBase, false), CircleShape)
                            .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                            .pointerInput(opt) {
                                detectTapGestures {
                                    events.onRadialPick(control, opt)
                                    open = false
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "B${opt + 1}",
                            fontFamily = StudioSans,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = onCapContentColor(optBase)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF3A3546), CircleShape)
                        .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                        .pointerInput("close") {
                            detectTapGestures { open = false }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "✕",
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }
        }
    }
}

// ----------------------------------------------------------------------
// ARROW — sculpted 3D directional steering/arrow keycap
// ----------------------------------------------------------------------

private fun arrowGlyph(direction: ArrowDirection): String = when (direction) {
    ArrowDirection.UP -> "▲"; ArrowDirection.DOWN -> "▼"
    ArrowDirection.LEFT -> "◀"; ArrowDirection.RIGHT -> "▶"
    ArrowDirection.UP_LEFT -> "◤"; ArrowDirection.UP_RIGHT -> "◥"
    ArrowDirection.DOWN_LEFT -> "◣"; ArrowDirection.DOWN_RIGHT -> "◢"
}

@Composable
internal fun ArrowControl(
    control: GamepadControlSpec,
    events: GamepadEvents,
    modifier: Modifier
) {
    var active by remember { mutableStateOf(false) }
    val neutral = isNeutralHardwareTint(control.color)
    val base = when {
        active && neutral -> Signal
        active -> lightenCap(controlColor(control), 0.18f)
        else -> controlColor(control)
    }
    val shape = when (control.arrowStyle) {
        ArrowStyle.SQUARE -> RoundedCornerShape(8.dp)
        ArrowStyle.ROUNDED -> RoundedCornerShape(16.dp)
        ArrowStyle.ARROW -> RoundedCornerShape(50)
        ArrowStyle.DOT -> CircleShape
    }
    val sink by animateFloatAsState(if (active) 1f else 0f, tween(60), label = "arrSink")

    BoxWithConstraints(
        modifier = modifier
            .graphicsLayer {
                val s = 1f - 0.05f * sink
                scaleX = s; scaleY = s
                translationY = size.height * 0.02f * sink
            }
            .shadow(if (active) 1.dp else 6.dp, shape, ambientColor = base, spotColor = base)
            .clip(shape)
            .background(domeVerticalBrush(base, active), shape)
            .border(
                width = if (active) 1.4.dp else 1.dp,
                color = if (active) Signal else Color.White.copy(alpha = 0.28f),
                shape = shape
            )
            .pressGlow(control, active)
            .pressTracking(control.id) { pressed ->
                active = pressed
                events.onArrow(control, pressed)
            },
        contentAlignment = Alignment.Center
    ) {
        val minDim = min(maxWidth.value, maxHeight.value)
        val fg = onCapContentColor(base)
        if (control.arrowStyle == ArrowStyle.DOT) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .background(if (active) Signal else fg.copy(alpha = 0.8f), CircleShape)
            )
        } else {
            Text(
                text = control.label.ifBlank { arrowGlyph(control.arrowDirection) },
                fontFamily = StudioSans,
                fontWeight = FontWeight.Bold,
                fontSize = (minDim * 0.34f).coerceIn(11f, 22f).sp,
                color = fg,
                maxLines = 1
            )
        }
    }
}

// ----------------------------------------------------------------------
// COMBO — bumper+trigger hardware dual-zone module (L1 + L2 / R1 + R2)
// ----------------------------------------------------------------------

@Composable
internal fun ComboControl(
    control: GamepadControlSpec,
    events: GamepadEvents,
    modifier: Modifier
) {
    val neutral = isNeutralHardwareTint(control.color)
    val base = controlColor(control)
    val prefix = control.label.ifBlank { "L" }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        var topActive by remember { mutableStateOf(false) }
        var bottomActive by remember { mutableStateOf(false) }

        val topShape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp, bottomStart = 5.dp, bottomEnd = 5.dp)
        val botShape = RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp, bottomStart = 14.dp, bottomEnd = 14.dp)

        val topFill = if (topActive && neutral) Signal else base
        val botFill = if (bottomActive && neutral) Signal else darkenCap(base, 0.14f)

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .shadow(if (topActive) 1.dp else 4.dp, topShape)
                .clip(topShape)
                .background(domeVerticalBrush(topFill, topActive), topShape)
                .border(1.dp, Color.White.copy(alpha = if (topActive) 0.50f else 0.25f), topShape)
                .pressGlow(control, topActive)
                .pressTracking(control.id + "-top") { pressed ->
                    topActive = pressed
                    events.onComboZone(control, 0, pressed)
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "${prefix}1",
                fontFamily = StudioSans,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                letterSpacing = 0.6.sp,
                color = onCapContentColor(topFill),
                maxLines = 1
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .shadow(if (bottomActive) 1.dp else 4.dp, botShape)
                .clip(botShape)
                .background(domeVerticalBrush(botFill, bottomActive), botShape)
                .border(1.dp, Color.White.copy(alpha = if (bottomActive) 0.50f else 0.22f), botShape)
                .pressGlow(control, bottomActive)
                .pressTracking(control.id + "-bottom") { pressed ->
                    bottomActive = pressed
                    events.onComboZone(control, 1, pressed)
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "${prefix}2",
                fontFamily = StudioSans,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                letterSpacing = 0.6.sp,
                color = onCapContentColor(botFill),
                maxLines = 1
            )
        }
    }
}
