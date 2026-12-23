package com.aeropad.console.ui.gamepad

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aeropad.console.domain.A11y
import com.aeropad.console.domain.TiltMath
import com.aeropad.console.domain.TouchSlop
import com.aeropad.console.model.gamepad.ButtonMode
import com.aeropad.console.model.gamepad.ControlShape
import com.aeropad.console.model.gamepad.GamepadControlSpec
import com.aeropad.console.model.gamepad.GamepadControlType
import com.aeropad.console.model.gamepad.GamepadLayoutSpec
import com.aeropad.console.model.gamepad.StickGate
import com.aeropad.console.model.gamepad.StickSide
import com.aeropad.console.ui.components.LocalDeviceTilt
import com.aeropad.console.ui.components.LocalReduceMotion
import com.aeropad.console.ui.components.fittedAspect
import com.aeropad.console.ui.components.toComposeColor
import com.aeropad.console.ui.studio.Blueprint
import com.aeropad.console.ui.studio.CodeLabel
import com.aeropad.console.ui.theme.Graphite
import com.aeropad.console.ui.theme.Ink
import com.aeropad.console.ui.theme.Lilac
import com.aeropad.console.ui.theme.Signal
import com.aeropad.console.ui.theme.StudioSans
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Runtime & preview renderer for custom AeroPad Console gamepads.
 *
 * Matches the tactile Console hardware surface of [GamepadScreen]:
 *  - Machined [Graphite] controller deck shell with [Blueprint] registration marks
 *  - 3D gel-dome face buttons with specular top rims & luminance-aware labels
 *  - Tactile hardware shoulder/trigger caps lighting up [Signal] on press
 *  - Recessed concave analog stick wells with 3D thumbstick caps
 *  - Physical 4-key tactile cross D-pad cluster with 8-way diagonal response
 *
 * Multi-touch: every control owns an independent [pointerInput] scope so sticks,
 * triggers, D-pad, and action buttons track simultaneous thumbs without conflict.
 */
@Stable
interface GamepadEvents {
    fun onButton(control: GamepadControlSpec, pressed: Boolean)
    fun onStick(control: GamepadControlSpec, x: Float, y: Float)
    /** dx/dy relative to pad center, -1..1; NaN never sent. */
    fun onDpadTouch(control: GamepadControlSpec, dx: Float, dy: Float)
    fun onDpadRelease(control: GamepadControlSpec)

    /** Toggle-mode button tapped (latch flips in the VM). */
    fun onToggle(control: GamepadControlSpec) {}
    /** Multi-tap button tapped (VM resolves single vs double). */
    fun onMultiTap(control: GamepadControlSpec) {}
    /** Radial wheel option picked. */
    fun onRadialPick(control: GamepadControlSpec, index: Int) {}
    /** Independent arrow pressed/released. */
    fun onArrow(control: GamepadControlSpec, pressed: Boolean) {}
    /** Combo double-zone: zone 0 = top(bumper), 1 = bottom(trigger). */
    fun onComboZone(control: GamepadControlSpec, zone: Int, pressed: Boolean) {}
    /** Stick click (L3/R3) via long-press on the knob. */
    fun onStickClick(control: GamepadControlSpec, pressed: Boolean) {}

    /** Observable toggle-latch map owned by the ViewModel. */
    fun latches(): State<Map<String, Boolean>> = mutableStateOf(emptyMap())
}

// ---- Hardware finish helpers (shared across gamepad controls) ----

internal val LegacyDarkColors = setOf(0xFF1A2238L, 0xFF24304DL, 0xFF1E293DL)
internal val HardwareCapColor = Color(0xFF4C4659)
internal val HardwareWellTop = Color(0xFF353140)
internal val HardwareWellBottom = Color(0xFF4B4657)
internal val HardwareBezelBorder = Color(0xFF433D52)

internal fun isNeutralHardwareTint(raw: Long): Boolean =
    (raw and 0x00FFFFFFL) in setOf(0x1A2238L, 0x24304DL, 0x1E293DL, 0x4C4659L, 0x464054L)

internal fun lightenCap(c: Color, f: Float): Color = Color(
    red = (c.red + (1f - c.red) * f).coerceIn(0f, 1f),
    green = (c.green + (1f - c.green) * f).coerceIn(0f, 1f),
    blue = (c.blue + (1f - c.blue) * f).coerceIn(0f, 1f),
    alpha = c.alpha
)

internal fun darkenCap(c: Color, f: Float): Color = Color(
    red = (c.red * (1f - f)).coerceIn(0f, 1f),
    green = (c.green * (1f - f)).coerceIn(0f, 1f),
    blue = (c.blue * (1f - f)).coerceIn(0f, 1f),
    alpha = c.alpha
)

internal fun onCapContentColor(bg: Color): Color {
    val lum = 0.299f * bg.red + 0.587f * bg.green + 0.114f * bg.blue
    return if (lum > 0.56f) Ink else Color.White
}

internal fun domeVerticalBrush(base: Color, pressed: Boolean, tiltY: Float = 0f): Brush {
    val shift = (tiltY * 0.08f).coerceIn(-0.08f, 0.08f)
    val topBoost = (if (pressed) 0.12f else 0.30f) - shift
    val botShade = (if (pressed) 0.30f else 0.24f) + shift
    return Brush.verticalGradient(
        listOf(
            lightenCap(base, topBoost.coerceIn(0.05f, 0.42f)),
            base,
            darkenCap(base, botShade.coerceIn(0.10f, 0.40f))
        )
    )
}

internal fun controlShape(shape: ControlShape): Shape = when (shape) {
    ControlShape.CIRCLE -> CircleShape
    ControlShape.ROUNDED -> RoundedCornerShape(14.dp)
    ControlShape.SQUARE -> RoundedCornerShape(6.dp)
}

internal fun controlShapeFor(control: GamepadControlSpec): Shape =
    if (control.cornerRadii.size == 4 && control.shape != ControlShape.CIRCLE)
        RoundedCornerShape(
            topStart = control.cornerRadii[0].dp,
            topEnd = control.cornerRadii[1].dp,
            bottomEnd = control.cornerRadii[2].dp,
            bottomStart = control.cornerRadii[3].dp
        )
    else controlShape(control.shape)

internal fun controlColor(control: GamepadControlSpec): Color {
    val alpha = control.opacity.coerceIn(0.15f, 1f)
    return if (isNeutralHardwareTint(control.color)) {
        HardwareCapColor.copy(alpha = alpha)
    } else {
        control.color.toComposeColor().copy(alpha = alpha)
    }
}

/**
 * Renders a full custom gamepad layout inside a tactile [Graphite] Console deck.
 */
@Composable
fun GamepadCanvas(
    layout: GamepadLayoutSpec,
    events: GamepadEvents,
    modifier: Modifier = Modifier,
    activeLayer: Int = 0,
    showDeckSurface: Boolean = true
) {
    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val windowAspect = maxWidth.value / maxHeight.value.coerceAtLeast(1f)
        val targetAspect = if (windowAspect > 1.25f && layout.designAspect >= 1.25f) {
            windowAspect.coerceAtMost(layout.designAspect * 1.42f)
        } else {
            fittedAspect(layout.designAspect, windowAspect)
        }
        val w = if (windowAspect > targetAspect) (maxHeight * targetAspect) else maxWidth
        val h = if (windowAspect > targetAspect) maxHeight else (maxWidth / targetAspect)
        val deckShape = RoundedCornerShape(20.dp)

        Box(
            modifier = Modifier
                .size(w, h)
                .then(
                    if (showDeckSurface) {
                        Modifier
                            .clip(deckShape)
                            .background(Graphite)
                            .border(1.dp, HardwareBezelBorder, deckShape)
                    } else {
                        Modifier
                    }
                )
        ) {
            if (showDeckSurface) {
                Blueprint(Modifier.fillMaxSize(), Color.White.copy(alpha = 0.45f))
            }
            layout.controls.forEach { control ->
                val isShiftKey = control.id == layout.shiftControlId
                val visible = control.layer == 0 || control.layer == activeLayer || isShiftKey
                if (!visible) return@forEach
                val dimmed = activeLayer == 1 && control.layer == 0 && !isShiftKey
                val frame = control.frame.sanitized()
                val a11yLabel = A11y.describe(control, layout.naming)
                key(control.id) {
                    RenderGamepadControl(
                        control = control,
                        events = events,
                        modifier = Modifier
                            .offset(x = w * frame.x, y = h * frame.y)
                            .size(width = w * frame.w, height = h * frame.h)
                            .graphicsLayer { if (dimmed) alpha = 0.35f }
                            .semantics { contentDescription = a11yLabel }
                    )
                }
            }
        }
    }
}

@Composable
fun RenderGamepadControl(
    control: GamepadControlSpec,
    events: GamepadEvents,
    modifier: Modifier = Modifier
) {
    when (control.type) {
        GamepadControlType.BUTTON, GamepadControlType.TRIGGER ->
            when (control.buttonMode) {
                ButtonMode.MOMENTARY -> PressableControl(control, events, modifier)
                ButtonMode.TOGGLE -> ToggleControl(control, events, modifier)
                ButtonMode.MULTI_TAP -> MultiTapControl(control, events, modifier)
                ButtonMode.SLIDE -> SlideControl(control, events, modifier)
                ButtonMode.RADIAL -> RadialControl(control, events, modifier)
            }
        GamepadControlType.STICK -> StickControl(control, events, modifier)
        GamepadControlType.DPAD -> DpadControl(control, events, modifier)
        GamepadControlType.ARROW -> ArrowControl(control, events, modifier)
        GamepadControlType.COMBO -> ComboControl(control, events, modifier)
    }
}

/**
 * Tactile 3D gel-dome face button & hardware shoulder/trigger cap.
 * Matches [GamepadScreen]'s `FaceButton` and `Shoulder` hardware feel.
 */
@Composable
private fun PressableControl(
    control: GamepadControlSpec,
    events: GamepadEvents,
    modifier: Modifier
) {
    var pressed by remember { mutableStateOf(false) }
    val isTrigger = control.type == GamepadControlType.TRIGGER
    val neutralCap = isNeutralHardwareTint(control.color)

    val shape = when {
        pressed && control.pressedStyle.cornerRadius != null && control.shape != ControlShape.CIRCLE ->
            RoundedCornerShape(control.pressedStyle.cornerRadius.dp)
        isTrigger && control.shape == ControlShape.ROUNDED ->
            RoundedCornerShape(12.dp)
        else -> controlShapeFor(control)
    }

    val rawBase = when {
        pressed && control.pressedStyle.color != null ->
            control.pressedStyle.color.toComposeColor().copy(alpha = control.opacity.coerceIn(0.15f, 1f))
        pressed && neutralCap ->
            Signal.copy(alpha = control.opacity.coerceIn(0.25f, 1f))
        isTrigger && neutralCap ->
            Color(0xFFF3F4FA).copy(alpha = control.opacity.coerceIn(0.25f, 1f))
        else -> controlColor(control)
    }

    val reduceMotion = LocalReduceMotion.current
    val tokens = remember(control.motionStyle) { MotionTokens.forStyle(control.motionStyle) }
    val pressT by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = if (pressed) tokens.press else tokens.release,
        label = "pressT"
    )
    val pressScale = control.pressedStyle.scale ?: tokens.pressScale
    val (_, tiltY) = LocalDeviceTilt.current
    val latestControl = rememberUpdatedState(control)
    val latestEvents = rememberUpdatedState(events)

    val breatheAlpha = if (control.breathingGlow && !reduceMotion) {
        val breathe = rememberInfiniteTransition(label = "breathe")
        breathe.animateFloat(
            initialValue = 0.12f,
            targetValue = 0.45f,
            animationSpec = infiniteRepeatable(tween(1400), RepeatMode.Reverse),
            label = "breatheA"
        )
    } else null

    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        val cellW = maxWidth
        val cellH = maxHeight
        val isRoundCircle = !isTrigger && control.shape == ControlShape.CIRCLE
        val capW = if (isRoundCircle) minOf(cellW, cellH) else cellW
        val capH = if (isRoundCircle) minOf(cellW, cellH) else cellH

        Box(
            modifier = Modifier
                .size(capW, capH)
                .graphicsLayer {
                    if (reduceMotion) {
                        val s = 1f - (1f - 0.96f) * pressT
                        scaleX = s; scaleY = s
                    } else {
                        cameraDistance = 8f * density
                        rotationX = -4f * pressT
                        val s = 1f - (1f - pressScale) * pressT
                        scaleX = s; scaleY = s
                        translationY = size.height * 0.025f * pressT
                    }
                }
                .shadow(
                    elevation = if (pressed) 1.dp else if (isTrigger) 4.dp else 7.dp,
                    shape = shape,
                    ambientColor = rawBase,
                    spotColor = rawBase
                )
                .clip(shape)
                .background(domeVerticalBrush(rawBase, pressed, tiltY), shape)
                .border(
                    width = if (pressed && (control.pressedStyle.borderWidth ?: 0) > 0)
                        (control.pressedStyle.borderWidth ?: 1).dp else 1.dp,
                    color = when {
                        pressed && control.pressedStyle.borderColor != null ->
                            control.pressedStyle.borderColor.toComposeColor()
                        breatheAlpha != null && !pressed ->
                            Color.White.copy(alpha = breatheAlpha.value)
                        pressed -> Color.White.copy(alpha = 0.55f)
                        else -> Color.White.copy(alpha = 0.28f)
                },
                shape = shape
            )
            .pointerInput(control.id, control.touchSlopDp) {
                val slopPx = if (control.touchSlopDp > 0)
                    control.touchSlopDp.dp.toPx() else Float.MAX_VALUE
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val cur = latestControl.value
                    val evs = latestEvents.value
                    if (cur.maxPointers > 0 && currentEvent.changes.count { it.pressed } > cur.maxPointers) {
                        return@awaitEachGesture
                    }
                    down.consume()
                    pressed = true
                    evs.onButton(cur, true)
                    var slopCancelled = false
                    try {
                        do {
                            val event = awaitPointerEvent()
                            val active = event.changes.firstOrNull { it.id == down.id }
                            if (active != null && active.pressed) {
                                active.consume()
                                if (!slopCancelled && cur.touchSlopDp > 0) {
                                    val p = active.position
                                    if (TouchSlop.isOutside(
                                            p.x, p.y,
                                            size.width.toFloat(), size.height.toFloat(),
                                            slopPx
                                        )
                                    ) {
                                        slopCancelled = true
                                        pressed = false
                                        evs.onButton(cur, false)
                                    }
                                }
                            }
                        } while (event.changes.any { it.id == down.id && it.pressed })
                    } finally {
                        if (!slopCancelled && pressed) {
                            pressed = false
                            evs.onButton(cur, false)
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
        ) {
        val minDim = min(capW.value, capH.value)
        val fgColor = onCapContentColor(rawBase)

        // Trigger accent lip along bottom edge when idle so triggers read as shoulder hardware
        if (isTrigger && minDim >= 18f && !pressed) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
                    .fillMaxWidth(0.45f)
                    .height(2.dp)
                    .background(
                        if (neutralCap) Lilac.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.40f),
                        CircleShape
                    )
            )
        }

        if (control.cooldownMs > 0) {
            var cooldownStart by remember { mutableLongStateOf(0L) }
            LaunchedEffect(pressed) { if (pressed) cooldownStart = System.currentTimeMillis() }
            if (cooldownStart > 0L) {
                val progress by produceState(0f, cooldownStart) {
                    while (true) {
                        val t = (System.currentTimeMillis() - cooldownStart).toFloat() /
                            control.cooldownMs
                        value = t.coerceIn(0f, 1f)
                        if (t >= 1f) break
                        delay(33)
                    }
                }
                if (progress < 1f) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawArc(
                            color = fgColor.copy(alpha = 0.55f),
                            startAngle = -90f,
                            sweepAngle = 360f * (1f - progress),
                            useCenter = false,
                            style = Stroke(width = 3.dp.toPx())
                        )
                    }
                }
            }
        }

        val btnWidth = capW
        val compactPad = if (btnWidth < 44.dp) 1.dp else 3.dp
        val availWidthDp = (btnWidth.value - compactPad.value * 2f).coerceAtLeast(10f)
        val dimBasedSp = when {
            minDim < 22f -> 8f
            minDim < 32f -> 10.5f
            control.label.length >= 5 -> (minDim * 0.25f).coerceIn(9.5f, 13.5f)
            control.label.length >= 3 -> (minDim * 0.29f).coerceIn(10.5f, 15f)
            else -> (minDim * 0.36f).coerceIn(12f, 19f)
        }
        val widthFitSp = availWidthDp / (control.label.length.coerceAtLeast(2) * 0.70f)
        val textSizeSp = min(dimBasedSp, widthFitSp).coerceIn(7f, 19f)

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (control.icon.isNotBlank() && minDim >= 22f) {
                Text(
                    text = control.icon,
                    fontSize = (textSizeSp * 0.95f).sp,
                    color = fgColor,
                    maxLines = 1,
                    overflow = TextOverflow.Clip
                )
            }
            if (control.label.isNotBlank()) {
                Text(
                    text = control.label,
                    fontFamily = StudioSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = textSizeSp.sp,
                    letterSpacing = if (btnWidth >= 48.dp && isTrigger) 0.5.sp else 0.sp,
                    color = fgColor,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = compactPad)
                )
            }
        }
        }
    }
}

/**
 * Recessed Console analog stick well + 3D dome thumbstick cap.
 * Modeled directly on [GamepadScreen]'s `VirtualStick`.
 */
@Composable
private fun StickControl(
    control: GamepadControlSpec,
    events: GamepadEvents,
    modifier: Modifier
) {
    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        val showCaption = maxWidth >= 68.dp && maxHeight >= 68.dp
        val captionReserve = if (showCaption) 14.dp else 0.dp
        val availH = (maxHeight - captionReserve).coerceAtLeast(16.dp)
        val baseMin = if (maxWidth < availH) maxWidth else availH
        val knobSize = (baseMin * 0.44f).coerceAtLeast(10.dp)
        val density = LocalDensity.current
        val squareGate = control.stickGate == StickGate.SQUARE
        val sideCaption = when (control.stickSide) {
            StickSide.LEFT -> "LS · STICK"
            StickSide.RIGHT -> "RS · STICK"
        }
        val radiusPx = (with(density) { ((baseMin - knobSize) / 2f).toPx() } *
            control.outerRange.coerceIn(0.5f, 1f)).coerceAtLeast(1f)
        var knob by remember { mutableStateOf(Offset.Zero) }

        // Default blue/neutral stick caps adopt AeroPad Console's signature Lilac dome
        val rawTint = control.color and 0x00FFFFFFL
        val knobBase = if (rawTint == 0x2F6BFFL || isNeutralHardwareTint(control.color)) {
            Lilac.copy(alpha = control.opacity.coerceIn(0.25f, 1f))
        } else {
            control.color.toComposeColor().copy(alpha = control.opacity.coerceIn(0.25f, 1f))
        }
        val gateShape = if (squareGate) RoundedCornerShape(16.dp) else CircleShape

        var clickJob by remember { mutableStateOf<Job?>(null) }
        val clickScope = rememberCoroutineScope()
        var clickSent by remember { mutableStateOf(false) }
        val latestControl = rememberUpdatedState(control)
        val latestEvents = rememberUpdatedState(events)

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(baseMin)
                    .clip(gateShape)
                    .background(
                        Brush.verticalGradient(listOf(HardwareWellTop, HardwareWellBottom)),
                        gateShape
                    )
                    .border(1.4.dp, Color(0xFF201C29), gateShape)
                    .drawBehind {
                        val c = Offset(size.width / 2f, size.height / 2f)
                        val r = size.minDimension / 2f
                        // Subtle hardware gimbal ring
                        drawCircle(
                            color = Color.White.copy(alpha = 0.08f),
                            radius = r * 0.72f,
                            center = c,
                            style = Stroke(width = 1.dp.toPx())
                        )
                        if (control.stickGuides) {
                            for (i in 0 until 8) {
                                val a = Math.PI / 4 * i
                                drawLine(
                                    color = Color.White.copy(alpha = if (i % 2 == 0) 0.28f else 0.14f),
                                    start = c,
                                    end = Offset(
                                        c.x + (cos(a) * r).toFloat(),
                                        c.y + (sin(a) * r).toFloat()
                                    ),
                                    strokeWidth = 1.4f
                                )
                            }
                            drawCircle(
                                color = Signal.copy(alpha = 0.35f),
                                radius = radiusPx,
                                center = c,
                                style = Stroke(width = 1.5f)
                            )
                        }
                    }
                    .pointerInput(control.id, squareGate, radiusPx) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            val center = Offset(size.width / 2f, size.height / 2f)
                            fun applyStickAt(pos: Offset) {
                                val cur = latestControl.value
                                val evs = latestEvents.value
                                val rawDelta = pos - center
                                val clamped = if (squareGate) {
                                    Offset(
                                        rawDelta.x.coerceIn(-radiusPx, radiusPx),
                                        rawDelta.y.coerceIn(-radiusPx, radiusPx)
                                    )
                                } else {
                                    val dist = rawDelta.getDistance()
                                    if (dist > radiusPx) rawDelta * (radiusPx / dist) else rawDelta
                                }
                                knob = clamped
                                evs.onStick(
                                    cur,
                                    (clamped.x / radiusPx).coerceIn(-1f, 1f),
                                    (clamped.y / radiusPx).coerceIn(-1f, 1f)
                                )
                            }
                            applyStickAt(down.position)
                            val startControl = latestControl.value
                            if (startControl.stickClickIndex >= 0) {
                                clickSent = false
                                clickJob?.cancel()
                                clickJob = clickScope.launch {
                                    delay(350)
                                    if (knob.getDistance() < radiusPx * 0.18f) {
                                        clickSent = true
                                        latestEvents.value.onStickClick(latestControl.value, true)
                                    }
                                }
                            }
                            try {
                                do {
                                    val event = awaitPointerEvent()
                                    val active = event.changes.firstOrNull { it.id == down.id }
                                    if (active != null && active.pressed) {
                                        active.consume()
                                        applyStickAt(active.position)
                                    }
                                } while (event.changes.any { it.id == down.id && it.pressed })
                            } finally {
                                clickJob?.cancel()
                                val cur = latestControl.value
                                val evs = latestEvents.value
                                if (clickSent) {
                                    evs.onStickClick(cur, false)
                                    clickSent = false
                                }
                                if (!cur.stickSticky) {
                                    knob = Offset.Zero
                                    evs.onStick(cur, 0f, 0f)
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                val activeDeflection = knob.getDistance() > radiusPx * 0.12f
                val (_, tiltY) = LocalDeviceTilt.current
                Box(
                    modifier = Modifier
                        .offset { IntOffset(knob.x.roundToInt(), knob.y.roundToInt()) }
                        .size(knobSize)
                        .graphicsLayer {
                            cameraDistance = 8f * density.density
                            rotationY = (knob.x / radiusPx).coerceIn(-1f, 1f) * 16f
                            rotationX = -(knob.y / radiusPx).coerceIn(-1f, 1f) * 16f
                        }
                        .shadow(6.dp, CircleShape, clip = false)
                        .clip(CircleShape)
                        .background(domeVerticalBrush(knobBase, activeDeflection, tiltY), CircleShape)
                        .border(
                            1.dp,
                            if (clickSent) Signal else Color.White.copy(alpha = 0.30f),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    // Concave thumb-grip ring inside the stick cap
                    if (knobSize >= 20.dp) {
                        Box(
                            modifier = Modifier
                                .size(knobSize * 0.56f)
                                .border(1.dp, Ink.copy(alpha = 0.22f), CircleShape)
                        )
                    }
                }
            }
            if (showCaption) {
                Spacer(Modifier.height(2.dp))
                CodeLabel(
                    text = control.label.ifBlank { sideCaption },
                    color = Color(0xFFC6BED3),
                    size = 7.5.sp
                )
            }
        }
    }
}

/**
 * Tactile 4-key physical Console cross D-pad cluster.
 * Modeled directly on [GamepadScreen]'s `DpadCluster` while preserving smooth
 * single-thumb slide across cardinals and 8-way diagonals.
 */
@Composable
private fun DpadControl(
    control: GamepadControlSpec,
    events: GamepadEvents,
    modifier: Modifier
) {
    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        val side = if (maxWidth < maxHeight) maxWidth else maxHeight
        val sizePx = with(LocalDensity.current) { side.toPx() }.coerceAtLeast(1f)
        var dxState by remember { mutableFloatStateOf(0f) }
        var dyState by remember { mutableFloatStateOf(0f) }
        var touching by remember { mutableStateOf(false) }
        val latestControl = rememberUpdatedState(control)
        val latestEvents = rememberUpdatedState(events)

        val upLit = touching && dyState < -0.28f
        val downLit = touching && dyState > 0.28f
        val leftLit = touching && dxState < -0.28f
        val rightLit = touching && dxState > 0.28f

        val armThickness = (side * 0.33f).coerceAtLeast(8.dp)
        val keyCorner = (armThickness * 0.34f).coerceIn(4.dp, 12.dp)
        val capBase = if (isNeutralHardwareTint(control.color)) {
            Color(0xFFEBEFF8).copy(alpha = control.opacity.coerceIn(0.25f, 1f))
        } else {
            controlColor(control)
        }
        val glyphSp = (armThickness.value * 0.40f).coerceIn(7f, 15f).sp

        Box(
            modifier = Modifier
                .size(side)
                .graphicsLayer {
                    cameraDistance = 10f * density
                    rotationY = dxState * 8f
                    rotationX = -dyState * 8f
                }
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            HardwareWellTop.copy(alpha = 0.85f),
                            HardwareWellBottom.copy(alpha = 0.85f)
                        )
                    ),
                    CircleShape
                )
                .border(1.dp, Color(0xFF231F2C), CircleShape)
                .pointerInput(control.id, sizePx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        fun updateDpadAt(pos: Offset) {
                            val nx = ((pos.x - size.width / 2f) / (sizePx / 2f)).coerceIn(-1f, 1f)
                            val ny = ((pos.y - size.height / 2f) / (sizePx / 2f)).coerceIn(-1f, 1f)
                            touching = true
                            dxState = nx
                            dyState = ny
                            latestEvents.value.onDpadTouch(latestControl.value, nx, ny)
                        }
                        updateDpadAt(down.position)
                        try {
                            do {
                                val event = awaitPointerEvent()
                                val active = event.changes.firstOrNull { it.id == down.id }
                                if (active != null && active.pressed) {
                                    active.consume()
                                    updateDpadAt(active.position)
                                }
                            } while (event.changes.any { it.id == down.id && it.pressed })
                        } finally {
                            if (touching) {
                                touching = false
                                dxState = 0f
                                dyState = 0f
                                latestEvents.value.onDpadRelease(latestControl.value)
                            }
                        }
                    }
                }
                .padding(side * 0.06f),
            contentAlignment = Alignment.Center
        ) {
            // Optional 8-way diagonal tick marks in the 4 quadrants
            if (control.eightWay && side >= 44.dp) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val r = this.size.minDimension * 0.36f
                    val c = Offset(this.size.width / 2f, this.size.height / 2f)
                    val diagAngles = listOf(
                        -Math.PI * 0.75 to (upLit && leftLit),
                        -Math.PI * 0.25 to (upLit && rightLit),
                        Math.PI * 0.25 to (downLit && rightLit),
                        Math.PI * 0.75 to (downLit && leftLit)
                    )
                    diagAngles.forEach { (ang, lit) ->
                        val p = Offset(
                            c.x + (cos(ang) * r).toFloat(),
                            c.y + (sin(ang) * r).toFloat()
                        )
                        drawCircle(
                            color = if (lit) Signal else Color.White.copy(alpha = 0.18f),
                            radius = if (lit) 3.dp.toPx() else 2.dp.toPx(),
                            center = p
                        )
                    }
                }
            }

            // 3x3 cross of tactile hardware directional keys
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                DpadCapCell(
                    glyph = "▲",
                    lit = upLit,
                    base = capBase,
                    shape = RoundedCornerShape(
                        topStart = keyCorner,
                        topEnd = keyCorner,
                        bottomStart = 3.dp,
                        bottomEnd = 3.dp
                    ),
                    glyphSp = glyphSp,
                    modifier = Modifier
                        .width(armThickness)
                        .weight(1f)
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(armThickness),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DpadCapCell(
                        glyph = "◀",
                        lit = leftLit,
                        base = capBase,
                        shape = RoundedCornerShape(
                            topStart = keyCorner,
                            bottomStart = keyCorner,
                            topEnd = 3.dp,
                            bottomEnd = 3.dp
                        ),
                        glyphSp = glyphSp,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                    Spacer(Modifier.width(2.dp))
                    // Center tactile pivot dish
                    Box(
                        modifier = Modifier
                            .size(armThickness * 0.78f)
                            .clip(CircleShape)
                            .background(darkenCap(capBase, 0.22f), CircleShape)
                            .border(0.8.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                    )
                    Spacer(Modifier.width(2.dp))
                    DpadCapCell(
                        glyph = "▶",
                        lit = rightLit,
                        base = capBase,
                        shape = RoundedCornerShape(
                            topEnd = keyCorner,
                            bottomEnd = keyCorner,
                            topStart = 3.dp,
                            bottomStart = 3.dp
                        ),
                        glyphSp = glyphSp,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
                Spacer(Modifier.height(2.dp))
                DpadCapCell(
                    glyph = "▼",
                    lit = downLit,
                    base = capBase,
                    shape = RoundedCornerShape(
                        bottomStart = keyCorner,
                        bottomEnd = keyCorner,
                        topStart = 3.dp,
                        topEnd = 3.dp
                    ),
                    glyphSp = glyphSp,
                    modifier = Modifier
                        .width(armThickness)
                        .weight(1f)
                )
            }
        }
    }
}

@Composable
private fun DpadCapCell(
    glyph: String,
    lit: Boolean,
    base: Color,
    shape: Shape,
    glyphSp: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier
) {
    val activeFill = if (lit) Signal else base
    val fg = if (lit) Ink else onCapContentColor(base)
    Box(
        modifier = modifier
            .shadow(if (lit) 1.dp else 3.dp, shape)
            .clip(shape)
            .background(domeVerticalBrush(activeFill, lit), shape)
            .border(
                0.9.dp,
                Color.White.copy(alpha = if (lit) 0.50f else 0.22f),
                shape
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = glyph,
            fontSize = glyphSp,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1
        )
    }
}
