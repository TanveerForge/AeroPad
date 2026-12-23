package com.aeropad.console.ui.screens.settings

/**
 * In-app release notes.
 *
 * Round 19 — the app had no way to tell anyone what changed between builds;
 * the only trace of a version was a `v3.6.0` chip sitting on the front page,
 * which told the user a number and nothing else. The version now lives in
 * Settings → About, next to this list, so "what did it just update?" has an
 * answer inside the app instead of only in a Git commit.
 *
 * Newest entry first. `CHANGELOG.md` at the repo root mirrors this for people
 * reading the repository, and `store/PLAY_STORE_LISTING.md` carries the
 * Play-Store "What's new" block — keep the three in step when cutting a build.
 */

data class ReleaseNote(
    val version: String,
    /** Short headline the user actually reads. */
    val headline: String,
    val bullets: List<String>
)

val releaseNotes: List<ReleaseNote> = listOf(
    ReleaseNote("1.0.2", "Windows Power Menu & Gamepad overhaul", listOf(
        "Added companion-free Windows Power Menu: Shut down, Restart, Hibernate, Sleep, Lock, Sign out, BIOS/UEFI Advanced Startup, countdown timers, and Cancel Timer over Bluetooth HID.",
        "Restored Standard (PC + Gamepad) HID profile by default so Gamepad and Gamepad Builder enumerate immediately on Windows, Android, Linux, and SteamOS, while keeping 1-tap Mac / Desktop mode.",
        "Fixed USB HID Hat Switch descriptor (Logical Max 7 + Null State 0x42), L2/R2 trigger engagement, zero-slop multi-touch analog sticks, multi-button 6KRO Keyboard/Hybrid PC gaming modes, and Gamepad Builder Play button."
    )),
    ReleaseNote("1.0.1", "macOS trackpad fix & full-screen Numpad", listOf(
        "Default Desktop (Mac / PC) Bluetooth HID profile omits Gamepad and Touch Digitizer collections so macOS Apple Silicon trackpads dispatch pointer input natively.",
        "Added Bluetooth HID Boot Protocol support (3-byte boot mouse reports) and 11.25 ms outbound QoS hints.",
        "Redesigned Numpad into a full-screen 4×5 blind-touch keypad with a 2-row Enter key and top-bar Calculator toggle."
    )),
    ReleaseNote("4.2.2", "More reliable everyday input", listOf(
        "Reconnect to a confirmed paired host, cancel an attempt, or end the Bluetooth session from the notification.",
        "Keyboard edits now have Save and Cancel. Labels, bindings and positions commit together without sending a key to the host.",
        "Numpad now includes an offline decimal calculator with a local results tape, copy, and optional typing on a connected host.",
        "Each workspace remembers its card or list view. Reorder existing pins without unpinning them.",
        "Macro steps wait for typing to complete, release held keys on stop, and never continue on a different connection. Dictation now finishes or cancels cleanly."
    )),
    ReleaseNote("4.2.1", "Faster switching, safer editing", listOf(
        "Find a control from any hub, or switch between controllers without retracing your steps. Search by action and clear recent controls at any time.",
        "Presenter has a local session timer and more room for slide controls in landscape. Macro steps now have their own picker and can move in either direction.",
        "Custom trackpads honor click preferences and two-finger scrolling. Double-tap bindings and hold-to-repeat no longer compete with a second touch layer.",
        "Layout, macro and gamepad editors protect unsaved work. File imports are checked before saving, and failed writes are reported.",
        "Health sampling and motion sensors run only where needed. Bluetooth scanning has a stop button and clearer empty and error states."
    )),
    ReleaseNote("4.2.0", "A workspace for either orientation", listOf("A sage and ink finish, a photographic workspace selector, and a compact control launcher. Existing pinned controls and accent choices are preserved.", "Wide screens put workspaces beside controls and move navigation to the side.", "Drag the horizontal strip to pan with one finger, or use the two-finger gesture. The vertical strip mirrors in left-handed mode.", "More reliable mouse clicks during motion, Caps-aware keyboard input, and safe shortcut navigation.")),
    ReleaseNote("4.1.0", "Desk, living room, and play", listOf("Switch workspaces from Home; each remembers its own pinned controls.", "Scroll horizontally with two fingers, see colored touch contacts, and hold several keyboard keys with Live chords.", "Shift updates the number row and punctuation. Plain symbols no longer type their shifted alternatives.", "Use the new TV dial with a Bluetooth keyboard-compatible host, or use a phone's IR emitter with compatible Samsung and LG TVs.")),
    ReleaseNote("4.0.0", "Introducing AeroPad Console", listOf("A new illustrated control center with customizable quick controls.", "A searchable control library, guided device pairing, and a redesigned layout console.", "New hardware-inspired control surfaces, typography, and light and dark finishes.")),
    ReleaseNote(
        version = "3.6.1",
        headline = "A home screen that looks made, not generated",
        bullets = listOf(
            "One status line instead of two: the connection card and the big Connect button are now a single tap-to-act row.",
            "The version number left the front page — Settings → About has it, with this list next to it.",
            "New hand-drawn icon set. Section colour now means something: blue for controls, green for builders, grey for system.",
            "Quick Tools fits on the screen — no sideways scrolling, no emoji.",
            "Every tile can be scrolled clear of the bottom dock, in portrait and landscape.",
            "Full Board keys have a lit top face and a bottom lip, so they read as physical keys.",
            "\"Not connected\" is a quiet one-line note on control screens, not a red alert before you have done anything wrong.",
            "Full Board: pressing a rounded key no longer flashes a square ripple behind it in light mode."
        )
    ),
    ReleaseNote(
        version = "3.6.0",
        headline = "Crash fix on Mouse and Keyboard",
        bullets = listOf(
            "Fixed the crash when opening Mouse or Keyboard (state reset ran before its own fields existed).",
            "Keyboard IME no longer covers text fields — handled once for every screen.",
            "Settings can be scrolled clear of the dock.",
            "Whole-repo audit fixes: duplicate back-stack entries, landscape overflow, ripple clipping."
        )
    )
)
