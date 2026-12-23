package com.aeropad.console.ui.screens.power

import android.view.HapticFeedbackConstants
import android.widget.Toast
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aeropad.console.di.studioViewModel
import com.aeropad.console.domain.WindowsPowerAction
import com.aeropad.console.domain.WindowsPowerCommands
import com.aeropad.console.domain.WindowsPowerMethod
import com.aeropad.console.model.HidKeys
import com.aeropad.console.model.HidModifiers
import com.aeropad.console.ui.components.NotConnectedBanner
import com.aeropad.console.ui.screens.Panel
import com.aeropad.console.ui.studio.Blueprint
import com.aeropad.console.ui.studio.CodeLabel
import com.aeropad.console.ui.studio.Edge
import com.aeropad.console.ui.studio.FilterTabs
import com.aeropad.console.ui.studio.HubShape
import com.aeropad.console.ui.studio.SectionTitle
import com.aeropad.console.ui.studio.StudioTopAppBar
import com.aeropad.console.ui.theme.Graphite
import com.aeropad.console.ui.theme.Ink
import com.aeropad.console.ui.theme.Lilac
import com.aeropad.console.ui.theme.Signal
import com.aeropad.console.ui.theme.StudioSans
import com.aeropad.console.viewmodel.RemoteControlViewModel
import kotlin.experimental.or

/**
 * Companion-free Windows 10 / 11 Power Console over Bluetooth HID.
 *
 * Dispatches Shutdown, Hibernate, Restart, Sleep, Lock, Sign Out, UEFI/BIOS
 * Advanced Startup, Timed Shutdowns, and Timer Cancellation using standard
 * Bluetooth HID keyboard/system reports (`Win + R` `shutdown.exe` or `Win + X`
 * Power User menu).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WindowsPowerScreen(
    onBack: () -> Unit,
    viewModel: RemoteControlViewModel = studioViewModel()
) {
    val connected by viewModel.isConnected.collectAsStateWithLifecycle()
    val vibrate by viewModel.vibrationsEnabled.collectAsStateWithLifecycle()
    val uiNotice by viewModel.uiNotice.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current

    LaunchedEffect(uiNotice) {
        val msg = uiNotice ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        viewModel.consumeNotice()
    }

    fun haptic() {
        if (vibrate) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    var methodName by rememberSaveable { mutableStateOf(WindowsPowerMethod.RUN_DIALOG.name) }
    val method = remember(methodName) {
        runCatching { WindowsPowerMethod.valueOf(methodName) }
            .getOrDefault(WindowsPowerMethod.RUN_DIALOG)
    }
    var delaySeconds by rememberSaveable { mutableIntStateOf(0) }
    var confirmGuard by rememberSaveable { mutableStateOf(true) }
    var forceCloseApps by rememberSaveable { mutableStateOf(false) }
    var skipFastStartup by rememberSaveable { mutableStateOf(false) }
    var pendingConfirmAction by remember { mutableStateOf<WindowsPowerAction?>(null) }
    var sending by remember { mutableStateOf(false) }
    var lastSentSummary by rememberSaveable { mutableStateOf("") }
    var timerScheduled by rememberSaveable { mutableStateOf(false) }

    fun executeAction(action: WindowsPowerAction) {
        haptic()
        val summary = WindowsPowerCommands.describeExecution(
            action = action,
            method = method,
            delaySeconds = delaySeconds,
            forceCloseApps = forceCloseApps,
            skipFastStartup = skipFastStartup
        )
        val steps = WindowsPowerCommands.buildSequence(
            action = action,
            method = method,
            delaySeconds = delaySeconds,
            forceCloseApps = forceCloseApps,
            skipFastStartup = skipFastStartup
        )
        sending = true
        viewModel.runPowerSequence(steps) {
            sending = false
            if (connected) {
                lastSentSummary = "${action.title}: $summary"
                if ((action == WindowsPowerAction.SHUTDOWN || action == WindowsPowerAction.RESTART) &&
                    delaySeconds > 0
                ) {
                    timerScheduled = true
                } else if (action == WindowsPowerAction.CANCEL_TIMER) {
                    timerScheduled = false
                }
            }
        }
    }

    fun triggerAction(action: WindowsPowerAction) {
        if (confirmGuard && action.destructive) {
            haptic()
            pendingConfirmAction = action
        } else {
            executeAction(action)
        }
    }

    Scaffold(
        topBar = {
            StudioTopAppBar(
                title = { Text("Windows Power") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Edge, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NotConnectedBanner(!connected)

            // Graphite Hardware Status Console Card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(HubShape)
                    .background(Graphite)
                    .border(1.dp, Color(0xFF4B4557), HubShape)
                    .padding(16.dp)
            ) {
                Blueprint(Modifier.matchParentSize(), Lilac.copy(alpha = 0.45f))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CodeLabel(
                            text = "WINDOWS 10 / 11  ·  POWER CONSOLE",
                            color = Lilac,
                            size = 9.sp
                        )
                        CodeLabel(
                            text = if (delaySeconds == 0) "IMMEDIATE" else "TIMER ${formatTimerLabel(delaySeconds)}",
                            color = if (delaySeconds == 0) Signal else Color(0xFFFFC857),
                            size = 9.sp
                        )
                    }
                    Text(
                        text = "Zero-companion PC power control.",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White
                    )
                    Text(
                        text = if (lastSentSummary.isNotBlank()) {
                            "Last sent -> $lastSentSummary"
                        } else {
                            "Mode: ${method.label} · Keep Windows desktop unlocked when sending Run/Menu commands."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFD8D1E2)
                    )
                    if (timerScheduled) {
                        Spacer(Modifier.height(2.dp))
                        val cancelPillShape = RoundedCornerShape(10.dp)
                        Row(
                            modifier = Modifier
                                .clip(cancelPillShape)
                                .background(Signal)
                                .clickable(enabled = !sending, role = Role.Button) {
                                    executeAction(WindowsPowerAction.CANCEL_TIMER)
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Outlined.Cancel,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = Ink
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Cancel scheduled shutdown (shutdown /a)",
                                fontFamily = StudioSans,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = Ink
                            )
                        }
                    }
                }
            }

            // Primary 2x2 Power Deck: Shut down, Restart, Hibernate, Sleep
            SectionTitle("Power actions")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PowerActionTile(
                    title = "Shut down",
                    subtitle = if (delaySeconds == 0) "Power off PC" else "In ${formatTimerLabel(delaySeconds)}",
                    badge = WindowsPowerCommands.describeExecution(
                        WindowsPowerAction.SHUTDOWN, method, delaySeconds, forceCloseApps, skipFastStartup
                    ),
                    icon = Icons.Outlined.PowerSettingsNew,
                    accent = Color(0xFFFF6B6B),
                    enabled = !sending,
                    modifier = Modifier.weight(1f),
                    onClick = { triggerAction(WindowsPowerAction.SHUTDOWN) }
                )
                PowerActionTile(
                    title = "Restart",
                    subtitle = if (delaySeconds == 0) "Reboot Windows" else "In ${formatTimerLabel(delaySeconds)}",
                    badge = WindowsPowerCommands.describeExecution(
                        WindowsPowerAction.RESTART, method, delaySeconds, forceCloseApps, skipFastStartup
                    ),
                    icon = Icons.Outlined.RestartAlt,
                    accent = Signal,
                    enabled = !sending,
                    modifier = Modifier.weight(1f),
                    onClick = { triggerAction(WindowsPowerAction.RESTART) }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PowerActionTile(
                    title = "Hibernate",
                    subtitle = "Save RAM to disk (0 W)",
                    badge = WindowsPowerCommands.describeExecution(
                        WindowsPowerAction.HIBERNATE, method, delaySeconds, forceCloseApps, skipFastStartup
                    ),
                    icon = Icons.Outlined.Bedtime,
                    accent = Lilac,
                    enabled = !sending,
                    modifier = Modifier.weight(1f),
                    onClick = { triggerAction(WindowsPowerAction.HIBERNATE) }
                )
                PowerActionTile(
                    title = "Sleep",
                    subtitle = "Instant standby",
                    badge = WindowsPowerCommands.describeExecution(
                        WindowsPowerAction.SLEEP, method, delaySeconds, forceCloseApps, skipFastStartup
                    ),
                    icon = Icons.Outlined.NightsStay,
                    accent = Color(0xFF7AD7F0),
                    enabled = !sending,
                    modifier = Modifier.weight(1f),
                    onClick = { triggerAction(WindowsPowerAction.SLEEP) }
                )
            }

            // Countdown Timer Strip (for Shut down / Restart)
            Panel {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Outlined.Timer,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Shutdown / restart timer", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Schedule a delayed Windows shutdown or abort an active timer",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WindowsPowerCommands.TIMER_PRESETS_SECONDS.forEach { (sec, label) ->
                        val active = delaySeconds == sec
                        val chipShape = RoundedCornerShape(10.dp)
                        Box(
                            modifier = Modifier
                                .height(36.dp)
                                .clip(chipShape)
                                .background(
                                    if (active) Graphite else MaterialTheme.colorScheme.surfaceContainerHigh
                                )
                                .border(
                                    0.8.dp,
                                    if (active) Signal else MaterialTheme.colorScheme.outline,
                                    chipShape
                                )
                                .clickable(role = Role.Button) {
                                    haptic()
                                    delaySeconds = sec
                                }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontFamily = StudioSans,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                                color = if (active) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    enabled = !sending,
                    onClick = { executeAction(WindowsPowerAction.CANCEL_TIMER) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Cancel, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Cancel scheduled shutdown (shutdown /a)")
                }
            }

            // Session, Wake & Firmware Row
            SectionTitle("Session & firmware")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickPowerButton(
                    label = "Lock PC",
                    hint = "Win + L",
                    icon = Icons.Outlined.Lock,
                    enabled = !sending,
                    modifier = Modifier.weight(1f),
                    onClick = { triggerAction(WindowsPowerAction.LOCK) }
                )
                QuickPowerButton(
                    label = "Sign out",
                    hint = "shutdown /l",
                    icon = Icons.AutoMirrored.Rounded.Logout,
                    enabled = !sending,
                    modifier = Modifier.weight(1f),
                    onClick = { triggerAction(WindowsPowerAction.SIGN_OUT) }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickPowerButton(
                    label = "BIOS / UEFI",
                    hint = "shutdown /r /o",
                    icon = Icons.Outlined.Build,
                    enabled = !sending,
                    modifier = Modifier.weight(1f),
                    onClick = { triggerAction(WindowsPowerAction.ADVANCED_BOOT) }
                )
                QuickPowerButton(
                    label = "Wake PC",
                    hint = "HID Wake",
                    icon = Icons.Outlined.WbSunny,
                    enabled = !sending,
                    modifier = Modifier.weight(1f),
                    onClick = { triggerAction(WindowsPowerAction.WAKE) }
                )
            }

            // Execution & Safety Settings
            SectionTitle("Delivery & safety")
            Panel {
                Text("HID command delivery", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                FilterTabs(
                    labels = WindowsPowerMethod.entries.map { it.label },
                    selected = method.label,
                    onSelect = { chosen ->
                        WindowsPowerMethod.entries.firstOrNull { it.label == chosen }?.let {
                            methodName = it.name
                        }
                    }
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (method == WindowsPowerMethod.RUN_DIALOG) {
                        "Opens Win + R, types shutdown.exe flags, and presses Enter. Works on all Windows 10/11 languages."
                    } else {
                        "Navigates Win + X -> U -> U/R/H/S/I shortcuts (English Windows Quick Link menu)."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outline)

                PowerToggleRow(
                    title = "Confirm before power off / restart",
                    subtitle = "Prevents accidental taps from closing unsaved work",
                    checked = confirmGuard,
                    onCheckedChange = { confirmGuard = it }
                )
                PowerToggleRow(
                    title = "Force close hung apps (/f)",
                    subtitle = "Closes unresponsive apps without waiting for prompts",
                    checked = forceCloseApps,
                    onCheckedChange = { forceCloseApps = it }
                )
                PowerToggleRow(
                    title = "Full cold shutdown (/full)",
                    subtitle = "Skips Windows Fast Startup so kernel & drivers reload cleanly",
                    checked = skipFastStartup,
                    onCheckedChange = { skipFastStartup = it }
                )

                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outline)

                Text("Windows power menus", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        enabled = !sending,
                        onClick = {
                            haptic()
                            viewModel.runPowerSequence(WindowsPowerCommands.openWinXMenuSequence()) {
                                if (connected) lastSentSummary = "Opened Win + X menu"
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Win + X Menu", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        enabled = !sending,
                        onClick = {
                            haptic()
                            viewModel.runPowerSequence(WindowsPowerCommands.openAltF4ShutdownDialogSequence()) {
                                if (connected) lastSentSummary = "Opened Alt + F4 dialog"
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Alt + F4 Dialog", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    enabled = !sending,
                    onClick = {
                        haptic()
                        viewModel.keyTap(
                            HidKeys.ESCAPE,
                            HidModifiers.LEFT_CTRL or HidModifiers.LEFT_SHIFT
                        )
                        if (connected) lastSentSummary = "Opened Task Manager (Ctrl+Shift+Esc)"
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Open Task Manager (Ctrl + Shift + Esc)")
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Tip: If Hibernate does nothing on your PC, enable it once in Windows Terminal (Admin) with: powercfg /hibernate on",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    val confirmTarget = pendingConfirmAction
    if (confirmTarget != null) {
        val preview = WindowsPowerCommands.describeExecution(
            action = confirmTarget,
            method = method,
            delaySeconds = delaySeconds,
            forceCloseApps = forceCloseApps,
            skipFastStartup = skipFastStartup
        )
        AlertDialog(
            onDismissRequest = { pendingConfirmAction = null },
            title = { Text("${confirmTarget.title} Windows PC?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(confirmTarget.subtitle)
                    Text(
                        text = preview,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            confirmButton = {
                Button(
                    colors = if (confirmTarget == WindowsPowerAction.SHUTDOWN) {
                        ButtonDefaults.buttonColors(containerColor = Color(0xFFD64545), contentColor = Color.White)
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                    onClick = {
                        val chosen = confirmTarget
                        pendingConfirmAction = null
                        executeAction(chosen)
                    }
                ) {
                    Text(confirmTarget.title)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirmAction = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun PowerActionTile(
    title: String,
    subtitle: String,
    badge: String,
    icon: ImageVector,
    accent: Color,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val tileShape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .clip(tileShape)
            .background(Graphite)
            .border(1.dp, accent.copy(alpha = 0.42f), tileShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(21.dp))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                fontFamily = StudioSans,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = Color.White
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFD4CDe0),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = badge,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun QuickPowerButton(
    label: String,
    hint: String,
    icon: ImageVector,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(0.8.dp, MaterialTheme.colorScheme.outline, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(19.dp)
        )
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = hint,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PowerToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun formatTimerLabel(seconds: Int): String = when {
    seconds <= 0 -> "Now"
    seconds < 60 -> "${seconds}s"
    seconds % 3600 == 0 -> "${seconds / 3600}h"
    else -> "${seconds / 60}m"
}
