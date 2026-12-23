package com.aeropad.console.ui.screens.connection

import androidx.core.content.edit
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.ArrowOutward
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.LaptopMac
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aeropad.console.di.studioViewModel
import com.aeropad.console.model.HidConnectionState
import com.aeropad.console.model.HidDescriptorMode
import com.aeropad.console.service.HidService
import com.aeropad.console.ui.navigation.Routes
import com.aeropad.console.ui.screens.Panel
import com.aeropad.console.ui.studio.Blueprint
import com.aeropad.console.ui.studio.CodeLabel
import com.aeropad.console.ui.studio.Edge
import com.aeropad.console.ui.studio.FilterTabs
import com.aeropad.console.ui.studio.HubShape
import com.aeropad.console.ui.studio.LocalStudioNavigate
import com.aeropad.console.ui.studio.SectionTitle
import com.aeropad.console.ui.studio.StudioRow
import com.aeropad.console.ui.studio.StudioTopAppBar
import com.aeropad.console.ui.theme.Graphite
import com.aeropad.console.ui.theme.Ink
import com.aeropad.console.ui.theme.LavenderTile
import com.aeropad.console.ui.theme.Lilac
import com.aeropad.console.ui.theme.MintTile
import com.aeropad.console.ui.theme.Signal
import com.aeropad.console.viewmodel.ConnectionViewModel
import com.aeropad.console.viewmodel.SettingsViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ConnectionScreen(
    onBack:()->Unit,
    onOpenDevices:()->Unit,
    viewModel:ConnectionViewModel=studioViewModel(),
    settingsVm:SettingsViewModel=studioViewModel()
) {
    val state by viewModel.connectionState.collectAsStateWithLifecycle();val granted by viewModel.permissionsGranted.collectAsStateWithLifecycle();val bonded by viewModel.bondedDevices.collectAsStateWithLifecycle()
    val appSettings by settingsVm.app.collectAsStateWithLifecycle()
    val ctx=androidx.compose.ui.platform.LocalContext.current;val owner=LocalLifecycleOwner.current;val go=LocalStudioNavigate.current
    var platform by rememberSaveable {mutableStateOf("Windows")};var notice by rememberSaveable {mutableStateOf("")};var denied by rememberSaveable {mutableStateOf(false)}
    var until by rememberSaveable {mutableLongStateOf(0L)};var seconds by remember {mutableIntStateOf(0)}
    val adapter=remember(ctx){runCatching{(ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter}.getOrNull()}
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){ viewModel.onPermissionsResult();denied=!viewModel.permissionsGranted.value;notice=if(denied)"Nearby devices access is needed to pair. You can allow it in Android app settings." else "" }
    val discover=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){result->if(result.resultCode>0){until=SystemClock.elapsedRealtime()+result.resultCode.coerceAtMost(3600)*1000L;notice="Choose your phone in the host's Bluetooth menu."}else notice="Pairing was cancelled. Your phone is not discoverable."}
    val enableBt=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){viewModel.initialize()}
    DisposableEffect(owner){val observer=LifecycleEventObserver { _,event->if(event==Lifecycle.Event.ON_RESUME)viewModel.onPermissionsResult() };owner.lifecycle.addObserver(observer);onDispose{owner.lifecycle.removeObserver(observer)} }
    LaunchedEffect(granted){viewModel.initialize();if(granted&&adapter!=null)HidService.start(ctx)}
    LaunchedEffect(until){do{seconds=((until-SystemClock.elapsedRealtime()).coerceAtLeast(0)+999).div(1000).toInt();if(seconds>0)delay(500)}while(seconds>0)}
    val connected=state as? HidConnectionState.Connected
    val remembered by viewModel.lastPaired.collectAsStateWithLifecycle()
    var clearShortcut by rememberSaveable {mutableStateOf(false)}
    LaunchedEffect(connected?.device?.address){if(granted)viewModel.refreshBondedDevices()}
    if(clearShortcut) androidx.compose.material3.AlertDialog(onDismissRequest={clearShortcut=false},title={Text("Remove reconnect shortcut?")},text={Text("This only clears AeroPad’s recent host. Android keeps the device paired.")},confirmButton={TextButton(onClick={viewModel.forgetRecent();clearShortcut=false}){Text("Remove shortcut")}},dismissButton={TextButton(onClick={clearShortcut=false}){Text("Keep")}})
    // B3 — one-tap diagnostics share (state, burst, recent transitions).
    val diagScope=rememberCoroutineScope()
    fun shareDiagnostics(){diagScope.launch{
        val report=viewModel.collectDiagnostics()
        runCatching{
            val send=Intent(Intent.ACTION_SEND).apply{type="text/plain";putExtra(Intent.EXTRA_TEXT,report)}
            ctx.startActivity(Intent.createChooser(send,"Share diagnostics"))
        }.onFailure{notice="Could not open the share sheet."}
    }}
    // B1 — Android 13+: without POST_NOTIFICATIONS the foreground-service
    // notification is hidden and aggressive OEMs kill the HID service
    // mid-session. Ask once, right after Nearby-devices access is granted.
    // B2 — chained after B1: one-tap "unrestricted battery" so OEM task
    // killers (Xiaomi/Samsung/Huawei) cannot silently stop the service.
    val onbPrefs=remember(ctx){ctx.getSharedPreferences("aeropad_onboarding",Context.MODE_PRIVATE)}
    val notifAsked=remember(ctx){onbPrefs.getBoolean("notif_asked",false)}
    var notifPrompt by rememberSaveable{mutableStateOf(false)}
    var batteryPrompt by rememberSaveable{mutableStateOf(false)}
    fun markAsked(key:String){onbPrefs.edit{putBoolean(key,true)}}
    fun maybeBatteryPrompt(){
        if(onbPrefs.getBoolean("battery_asked",false))return
        val pm=ctx.getSystemService(android.os.PowerManager::class.java)
        if(pm?.isIgnoringBatteryOptimizations(ctx.packageName)==true){markAsked("battery_asked");return}
        batteryPrompt=true
    }
    val notifPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){notifPrompt=false;markAsked("notif_asked");maybeBatteryPrompt()}
    LaunchedEffect(granted){
        if(granted&&!notifAsked&&android.os.Build.VERSION.SDK_INT>=33&&
            ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            notifPrompt=true
        } else if(granted){ maybeBatteryPrompt() }
    }
    if(notifPrompt) androidx.compose.material3.AlertDialog(
        onDismissRequest={notifPrompt=false;markAsked("notif_asked");maybeBatteryPrompt()},
        title={Text("Stay connected")},
        text={Text("AeroPad keeps your controls alive in the background as a foreground service. On Android 13+ that service needs notification permission — without it your phone may kill the connection while you use the computer.")},
        confirmButton={TextButton(onClick={if(android.os.Build.VERSION.SDK_INT>=33)notifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)}){Text("Allow")}},
        dismissButton={TextButton(onClick={notifPrompt=false;markAsked("notif_asked");maybeBatteryPrompt()}){Text("Not now")}}
    )
    if(batteryPrompt&&!notifPrompt) androidx.compose.material3.AlertDialog(
        onDismissRequest={batteryPrompt=false;markAsked("battery_asked")},
        title={Text("Keep the link alive")},
        text={Text("Some phones kill background apps aggressively. Give AeroPad unrestricted battery use so your controls keep working while the screen is off or the app is in the background.")},
        confirmButton={TextButton(onClick={
            batteryPrompt=false;markAsked("battery_asked")
            runCatching{ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,"package:${ctx.packageName}".toUri()))}
        }){Text("Set unrestricted")}},
        dismissButton={TextButton(onClick={batteryPrompt=false;markAsked("battery_asked")}){Text("Not now")}}
    )
    val title=when{connected!=null->connected.device.name;adapter==null->"Bluetooth unavailable";state is HidConnectionState.HidUnsupported->"HID not supported";!granted->"Let's pair up.";state is HidConnectionState.BluetoothDisabled->"Bluetooth is off";state is HidConnectionState.Error->"Connection interrupted";state is HidConnectionState.Connecting->"Connecting…";state is HidConnectionState.Initializing->"Starting Bluetooth…";seconds>0->"Ready to be found";else->"Ready to pair."}
    val detail=when{connected!=null->"Your wireless controls are live.";adapter==null->"This device has no available Bluetooth radio. You can still explore and design controls.";state is HidConnectionState.HidUnsupported->(state as HidConnectionState.HidUnsupported).reason;!granted->"Allow nearby devices access to connect your phone to a computer, tablet or TV.";state is HidConnectionState.Error->(state as HidConnectionState.Error).message;state is HidConnectionState.BluetoothDisabled->"Switch on Bluetooth to start a local connection.";seconds>0->"Your phone is visible for ${seconds}s.";else->"Make this phone discoverable, then select it on your host device."}
    Column(Modifier.fillMaxSize()) {
        StudioTopAppBar(title={Text("Device pairing")},navigationIcon={IconButton(onClick=onBack){Icon(Icons.AutoMirrored.Outlined.ArrowBack,"Back")}})
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=Edge,vertical=16.dp)) {
            Box(Modifier.fillMaxWidth().clip(HubShape).background(Graphite)) {
                Blueprint(Modifier.matchParentSize());Column(Modifier.fillMaxWidth().padding(18.dp)) {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){CodeLabel("CONNECTION HUB",color=Lilac,size=9.sp);Spacer(Modifier.weight(1f));Box(Modifier.size(6.dp).background(if(connected!=null)Signal else Lilac,CircleShape));Spacer(Modifier.width(5.dp));CodeLabel(if(connected!=null)"LIVE" else "STANDBY",color=Color.White,size=8.sp)}
                    Row(Modifier.fillMaxWidth().height(78.dp),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){Icon(Icons.Outlined.Smartphone,null,Modifier.size(34.dp),tint=Lilac);LinkDots();Box(Modifier.size(32.dp).background(Lilac.copy(alpha=.18f),CircleShape),contentAlignment=Alignment.Center){Icon(Icons.Outlined.Bluetooth,null,Modifier.size(20.dp),tint=Signal)};LinkDots();Icon(Icons.Outlined.LaptopMac,null,Modifier.size(43.dp),tint=Lilac)}
                    Text(title,style=MaterialTheme.typography.headlineMedium,color=Color.White);Spacer(Modifier.height(4.dp));Text(detail,style=MaterialTheme.typography.bodyMedium,color=Color(0xFFD0CBD7));Spacer(Modifier.height(15.dp))
                    val button=when{connected!=null->"Disconnect";adapter==null||state is HidConnectionState.HidUnsupported->"View diagnostics";!granted->"Allow Bluetooth";state is HidConnectionState.BluetoothDisabled->"Enable Bluetooth";state is HidConnectionState.Error->"Try again";state is HidConnectionState.Initializing->"Starting Bluetooth…";state is HidConnectionState.Connecting->"Connecting…";seconds>0->"Discoverable · ${seconds}s";else->"Start pairing"}
                    Button(onClick={notice="";when{connected!=null->viewModel.disconnect();adapter==null||state is HidConnectionState.HidUnsupported->go(Routes.CONNECTION_HEALTH);!granted->{val missing=viewModel.permissionsToRequest();if(missing.isNotEmpty())permission.launch(missing.toTypedArray()) else viewModel.onPermissionsResult()};state is HidConnectionState.BluetoothDisabled->runCatching{enableBt.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))}.onFailure{notice="Turn on Bluetooth in Android settings."};state is HidConnectionState.Error->{viewModel.initialize();viewModel.retryNow()};else->runCatching{viewModel.initialize();HidService.start(ctx);discover.launch(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION,120))}.onFailure{notice="Android could not start discoverability. Check your Bluetooth settings."}}},enabled=connected!=null || adapter==null || !granted || state is HidConnectionState.HidUnsupported || state is HidConnectionState.BluetoothDisabled || state is HidConnectionState.Error || (seconds==0 && state !is HidConnectionState.Connecting && state !is HidConnectionState.Initializing),shape=RoundedCornerShape(10.dp),colors=ButtonDefaults.buttonColors(containerColor=Signal,contentColor=Ink,disabledContainerColor=Lilac.copy(alpha=.23f),disabledContentColor=Color.White)) {Text(button);Spacer(Modifier.width(8.dp));Icon(Icons.Outlined.ArrowOutward,null,Modifier.size(15.dp))}
                }
            }
            if(notice.isNotEmpty()&&connected==null){Spacer(Modifier.height(10.dp));Text(notice,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
            if(denied&&!granted)TextButton(onClick={runCatching{ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.fromParts("package",ctx.packageName,null)))}}){Text("Open app settings")}
            if(state is HidConnectionState.Connecting)TextButton(onClick={viewModel.disconnect();notice="Connection attempt cancelled."}){Text("Cancel connection")}
            remembered?.takeIf {granted && adapter!=null && connected==null && (state is HidConnectionState.Idle || state is HidConnectionState.Error)}?.let { host->
                Spacer(Modifier.height(14.dp));Panel {
                    CodeLabel("QUICK RECONNECT",size=9.sp,color=MaterialTheme.colorScheme.primary);Spacer(Modifier.height(4.dp))
                    Text(host.name,style=MaterialTheme.typography.titleMedium,maxLines=2);Text("Last connected · still paired",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement=Arrangement.spacedBy(7.dp)){TextButton(onClick={notice="";viewModel.connect(host.address)}){Text("Reconnect")};TextButton(onClick={clearShortcut=true}){Text("Remove shortcut")}}
                }
            }
            Spacer(Modifier.height(18.dp));StudioRow("Paired devices",if(bonded.isEmpty())"View saved hosts and scan nearby" else "${bonded.size} paired devices",Icons.Outlined.Devices,MintTile,onOpenDevices)
            Spacer(Modifier.height(10.dp))
            StudioRow("Diagnostics","Share connection health, latency and recent link events",Icons.Outlined.Shield,LavenderTile,onClick={shareDiagnostics()})
            Spacer(Modifier.height(23.dp))
            SectionTitle("Pairing guide")
            Spacer(Modifier.height(10.dp))
            FilterTabs(listOf("Windows", "macOS", "Android / TV"), platform, { platform = it })
            Spacer(Modifier.height(12.dp))
            Panel {
                val hostStep = when (platform) {
                    "Windows" -> "Open Settings → Bluetooth & devices → Add device → Bluetooth."
                    "macOS" -> "Open System Settings → Bluetooth, then look under Nearby Devices."
                    else -> "Open Bluetooth or Remotes & accessories, then choose Pair new device."
                }
                val guideSteps = buildList {
                    add("Prepare your phone" to "Allow Bluetooth, tap Start pairing, and accept the visibility prompt.")
                    add("Open the host's settings" to hostStep)
                    add("Confirm the connection" to "Select this phone and confirm the pairing request on both devices.")
                    if (platform == "macOS") {
                        add(
                            "Refresh cached profile if needed" to
                                "macOS caches Bluetooth HID descriptors at pair time. If the trackpad cursor does not move after an update or mode switch, click (i) → Forget This Device on your Mac and pair again."
                        )
                    }
                }
                guideSteps.forEachIndexed { index, (label, body) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                    ) {
                        CodeLabel(
                            text = "0${index + 1}",
                            modifier = Modifier.padding(top = 3.dp),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(label, style = MaterialTheme.typography.titleSmall)
                            Text(
                                body,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                val activeHidMode = appSettings.effectiveDescriptorMode()
                if (platform == "macOS" && activeHidMode != HidDescriptorMode.DESKTOP) {
                    Spacer(Modifier.height(6.dp))
                    androidx.compose.material3.OutlinedButton(
                        onClick = { settingsVm.setHidDescriptorMode(HidDescriptorMode.DESKTOP) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Switch to Mac / Desktop HID before pairing")
                    }
                } else if (platform != "macOS" && activeHidMode == HidDescriptorMode.DESKTOP) {
                    Spacer(Modifier.height(6.dp))
                    androidx.compose.material3.OutlinedButton(
                        onClick = { settingsVm.setHidDescriptorMode(HidDescriptorMode.GAMEPAD) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Enable Standard (PC + Gamepad) HID")
                    }
                }
            };Spacer(Modifier.height(16.dp));Row(verticalAlignment=Alignment.CenterVertically){Icon(Icons.Outlined.Shield,null,Modifier.size(16.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant);Spacer(Modifier.width(7.dp));Text("Local Bluetooth only. No companion app required.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)};Spacer(Modifier.height(8.dp))
        }
    }
}
@Composable private fun LinkDots(){Canvas(Modifier.size(38.dp,10.dp)){repeat(5){drawCircle(Lilac.copy(alpha=.7f),1.dp.toPx(),Offset((it+1)*size.width/6f,size.height/2))}}}
