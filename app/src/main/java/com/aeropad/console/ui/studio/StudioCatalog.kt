package com.aeropad.console.ui.studio

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Airplay
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DashboardCustomize
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material.icons.outlined.Gamepad
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.LaptopMac
import androidx.compose.material.icons.outlined.Mouse
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.PresentToAll
import androidx.compose.material.icons.outlined.SettingsRemote
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.aeropad.console.R
import com.aeropad.console.ui.navigation.Routes
import com.aeropad.console.ui.theme.LavenderTile
import com.aeropad.console.ui.theme.MintTile
import com.aeropad.console.ui.theme.PeachTile
import com.aeropad.console.ui.theme.SkyTile

data class StudioControl(val route: String, val title: String, val detail: String, val category: String,
    val icon: ImageVector, val tint: Color, val art: Int? = null)

val studioControls = listOf(
    StudioControl(Routes.MOUSE,"Trackpad","Point & two-finger scroll","Desktop",Icons.Outlined.Mouse,LavenderTile,R.drawable.art_mouse),
    StudioControl(Routes.KEYBOARD,"Keyboard","Type & run shortcuts","Desktop",Icons.Outlined.Keyboard,MintTile,R.drawable.art_keys),
    StudioControl(Routes.GAMEPAD,"Gamepad","Sticks, buttons & triggers","Gaming",Icons.Outlined.SportsEsports,PeachTile,R.drawable.art_gamepad),
    StudioControl(Routes.MULTIMEDIA,"Media remote","Playback & volume","Media",Icons.AutoMirrored.Outlined.QueueMusic,SkyTile,R.drawable.art_media),
    StudioControl(Routes.PC_COMBO,"PC control","Trackpad and keys, together","Desktop",Icons.Outlined.LaptopMac,LavenderTile),
    StudioControl(Routes.WINDOWS_POWER,"Windows Power","Shutdown, restart, hibernate & sleep","Desktop",Icons.Outlined.PowerSettingsNew,PeachTile),
    StudioControl(Routes.FULL_KEYBOARD,"Full keyboard","A complete, remappable board","Desktop",Icons.Outlined.Keyboard,MintTile),
    StudioControl(Routes.NUMPAD,"Numpad","Keypad & local calculator","Desktop",Icons.Outlined.Dialpad,MintTile),
    StudioControl(Routes.PRESENTER,"Presenter","Slides and presentation tools","Media",Icons.Outlined.PresentToAll,PeachTile),
    StudioControl(Routes.ANDROID,"TV remote","Bluetooth & infrared TV control","Media",Icons.Outlined.SettingsRemote,SkyTile,R.drawable.studio_remote),
    StudioControl(Routes.AIR_MOUSE,"Air mouse","Point with your phone's motion","Desktop",Icons.Outlined.Vibration,LavenderTile),
    StudioControl(Routes.TOUCH,"Touch surface","Two-finger touch digitizer","Desktop",Icons.Outlined.TouchApp,SkyTile),
    StudioControl(Routes.SHORTCUTS,"Shortcut decks","Ready-made action collections","Tools",Icons.Outlined.Apps,MintTile),
    StudioControl(Routes.TEXT,"Text & clips","Save and send useful snippets","Tools",Icons.Outlined.ContentPaste,SkyTile),
    StudioControl(Routes.MACROS,"Macro builder","Create repeatable action sequences","Tools",Icons.Outlined.Bolt,PeachTile),
    StudioControl(Routes.GAMEPAD_BUILDER,"Gamepad Builder","Design custom GTA, Tekken & racing controllers","Gaming",Icons.Outlined.Gamepad,PeachTile),
    StudioControl(Routes.MY_LAYOUT,"My controller","Launch your personal layout","Tools",Icons.Outlined.DashboardCustomize,LavenderTile)
)

private val searchAliases = mapOf(
    Routes.MOUSE to "mouse touchpad pointer cursor horizontal vertical scrolling",
    Routes.KEYBOARD to "keys typing ctrl copy paste undo function shortcut hotkey",
    Routes.FULL_KEYBOARD to "qwerty board shift symbols live chords remap",
    Routes.ANDROID to "samsung tizen lg webos google android fire television infrared ir channels",
    Routes.PRESENTER to "slides powerpoint keynote slideshow presentation next previous",
    Routes.MULTIMEDIA to "music player pause volume brightness playback sound",
    Routes.GAMEPAD to "joystick play controller gyro abxy triggers",
    Routes.GAMEPAD_BUILDER to "pad builder gamepad builder custom controller gta tekken racing analog buttons layout",
    Routes.NUMPAD to "number keypad numeric digits calculator arithmetic math result tape calculation history",
    Routes.TEXT to "clipboard snippets quick text phrases",
    Routes.MACROS to "sequence record repeat automation",
    Routes.TOUCH to "multitouch finger pinch digitizer absolute",
    Routes.PC_COMBO to "computer keyboard mouse laptop combined",
    Routes.WINDOWS_POWER to "windows power menu shutdown restart reboot hibernate sleep lock sign out turn off pc timer uefi bios"
)

/** All words must match; exact names rank ahead of incidental description matches. */
internal fun findControls(query:String,category:String="All"):List<StudioControl> {
    val terms=query.trim().lowercase(java.util.Locale.ROOT).split(Regex("\\s+")).filter { it.isNotEmpty() }
    val candidates=studioControls.filter { category=="All" || it.category==category }
    if(terms.isEmpty())return candidates
    return candidates.mapNotNull { c->
        val title=c.title.lowercase(java.util.Locale.ROOT)
        val haystack="$title ${c.detail} ${c.category} ${searchAliases[c.route].orEmpty()}".lowercase(java.util.Locale.ROOT)
        if(terms.all { it in haystack }) c to terms.sumOf { term -> if(title==term) 8L else if(title.startsWith(term)) 4L else if(term in title) 2L else 1L } else null
    }.sortedByDescending { it.second }.map { it.first }
}
