package com.aeropad.console.hid

import com.aeropad.console.model.HidDescriptorMode

/**
 * HID Report Descriptors for AeroPad Remote.
 *
 * Three descriptor profiles are provided so every host OS gets a clean,
 * compatible HID layout:
 *
 *  - [DESKTOP] (default): Keyboard (ID 1) + Mouse (ID 2) + Consumer (ID 3) +
 *    System (ID 4). Excludes Gamepad (`0x01/0x05`) and Touch Digitizer
 *    (`0x0D/0x04`) collections so macOS (`AppleUserHIDEventDriver`) classifies
 *    and dispatches relative pointer/trackpad movement natively alongside
 *    Windows, Linux, iPadOS, and Smart TVs.
 *  - [LEGACY]: Adds the classic 16-button, 4-axis HID Gamepad (ID 5).
 *  - [COMBINED]: Adds horizontal AC Pan wheel on Mouse (ID 2, 5 bytes),
 *    6-axis Gamepad with analog triggers (ID 5, 9 bytes), and 2-contact
 *    Touch Digitizer (ID 6).
 *
 * Every report layout has a matching builder in [HidReportBuilder] —
 * if you change a descriptor you MUST update the builder and its unit test.
 */
object HidDescriptors {

    const val REPORT_ID_KEYBOARD: Int = 1
    const val REPORT_ID_MOUSE: Int = 2
    const val REPORT_ID_CONSUMER: Int = 3
    const val REPORT_ID_SYSTEM: Int = 4
    const val REPORT_ID_GAMEPAD: Int = 5
    const val REPORT_ID_TOUCH: Int = 6

    /** Payload sizes in bytes (excluding the report ID, which Android passes separately). */
    const val SIZE_KEYBOARD: Int = 8        // [modifiers][reserved][key1..key6]
    const val SIZE_BOOT_MOUSE: Int = 3      // [buttons][dx][dy] (Bluetooth HID Boot Protocol)
    const val SIZE_MOUSE: Int = 4           // [buttons][dx][dy][wheel]
    const val SIZE_PAN_MOUSE: Int = SIZE_MOUSE + 1 // [buttons][dx][dy][wheel][pan]
    const val SIZE_CONSUMER: Int = 2        // [usage LSB][usage MSB]
    const val SIZE_SYSTEM: Int = 1          // [bit0=power bit1=sleep bit2=wake]
    const val SIZE_GAMEPAD: Int = 9         // [btnLo][btnHi][hat][lx][ly][rx][ry][lt][rt]
    const val SIZE_GAMEPAD_LEGACY: Int = 7  // [btnLo][btnHi][hat][lx][ly][rx][ry]
    const val SIZE_TOUCH: Int = 5           // Per-contact flags + 15-bit X/Y
    const val MAX_CONTACTS: Int = 2
    const val SIZE_TOUCH_FRAME: Int = 1 + MAX_CONTACTS * (SIZE_TOUCH + 1)

    private fun bytes(vararg values: Int): ByteArray =
        ByteArray(values.size) { values[it].toByte() }

    /**
     * Keyboard, Report ID 1.
     * Input : 1 byte modifiers (bitmap), 1 byte reserved, 6 bytes keycodes.
     * Output: 5 LED bits + 3 padding (host → device, e.g. CapsLock LED).
     */
    private val KEYBOARD = byteArrayOf(
        0x05, 0x01,                                  // Usage Page (Generic Desktop)
        0x09, 0x06,                                  // Usage (Keyboard)
        0xA1.toByte(), 0x01,                         // Collection (Application)
        0x85.toByte(), REPORT_ID_KEYBOARD.toByte(),  //   Report ID 1
        0x05, 0x07,                                  //   Usage Page (Key Codes)
        0x19, 0xE0.toByte(),                         //   Usage Min (LeftControl 0xE0)
        0x29, 0xE7.toByte(),                         //   Usage Max (Right GUI 0xE7)
        0x15, 0x00,                                  //   Logical Min 0
        0x25, 0x01,                                  //   Logical Max 1
        0x75, 0x01,                                  //   Report Size 1
        0x95.toByte(), 0x08,                         //   Report Count 8  -> modifier bitmap
        0x81.toByte(), 0x02,                         //   Input (Data, Var, Abs)
        0x95.toByte(), 0x01,                         //   Report Count 1
        0x75, 0x08,                                  //   Report Size 8   -> reserved byte
        0x81.toByte(), 0x01,                         //   Input (Const)
        0x95.toByte(), 0x05,                         //   Report Count 5  -> LED output
        0x75, 0x01,                                  //   Report Size 1
        0x05, 0x08,                                  //   Usage Page (LEDs)
        0x19, 0x01,                                  //   Usage Min (Num Lock)
        0x29, 0x05,                                  //   Usage Max (Kana)
        0x91.toByte(), 0x02,                         //   Output (Data, Var, Abs)
        0x95.toByte(), 0x01,                         //   Report Count 1
        0x75, 0x03,                                  //   Report Size 3   -> LED padding
        0x91.toByte(), 0x03,                         //   Output (Const)
        0x95.toByte(), 0x06,                         //   Report Count 6  -> 6-key rollover
        0x75, 0x08,                                  //   Report Size 8
        0x15, 0x00,                                  //   Logical Min 0
        0x25, 0x65,                                  //   Logical Max 101
        0x05, 0x07,                                  //   Usage Page (Key Codes)
        0x19, 0x00,                                  //   Usage Min 0
        0x29, 0x65,                                  //   Usage Max 101
        0x81.toByte(), 0x00,                         //   Input (Data, Array)
        0xC0.toByte()                                // End Collection
    )

    /**
     * Mouse, Report ID 2.
     * Input: 3 button bits + 5 padding, X rel (-127..127), Y rel (-127..127),
     * vertical wheel (-127..127).
     */
    private val MOUSE = byteArrayOf(
        0x05, 0x01,                                  // Usage Page (Generic Desktop)
        0x09, 0x02,                                  // Usage (Mouse)
        0xA1.toByte(), 0x01,                         // Collection (Application)
        0x85.toByte(), REPORT_ID_MOUSE.toByte(),     //   Report ID 2
        0x09, 0x01,                                  //   Usage (Pointer)
        0xA1.toByte(), 0x00,                         //   Collection (Physical)
        0x05, 0x09,                                  //     Usage Page (Buttons)
        0x19, 0x01,                                  //     Usage Min (Button 1)
        0x29, 0x03,                                  //     Usage Max (Button 3)
        0x15, 0x00,                                  //     Logical Min 0
        0x25, 0x01,                                  //     Logical Max 1
        0x95.toByte(), 0x03,                         //     Report Count 3
        0x75, 0x01,                                  //     Report Size 1  -> L/R/M buttons
        0x81.toByte(), 0x02,                         //     Input (Data, Var, Abs)
        0x95.toByte(), 0x01,                         //     Report Count 1
        0x75, 0x05,                                  //     Report Size 5  -> padding
        0x81.toByte(), 0x03,                         //     Input (Const)
        0x05, 0x01,                                  //     Usage Page (Generic Desktop)
        0x09, 0x30,                                  //     Usage (X)
        0x09, 0x31,                                  //     Usage (Y)
        0x15, 0x81.toByte(),                         //     Logical Min -127
        0x25, 0x7F,                                  //     Logical Max 127
        0x75, 0x08,                                  //     Report Size 8
        0x95.toByte(), 0x02,                         //     Report Count 2 -> dX, dY
        0x81.toByte(), 0x06,                         //     Input (Data, Var, Rel)
        0x09, 0x38,                                  //     Usage (Wheel)
        0x15, 0x81.toByte(),                         //     Logical Min -127
        0x25, 0x7F,                                  //     Logical Max 127
        0x75, 0x08,                                  //     Report Size 8
        0x95.toByte(), 0x01,                         //     Report Count 1 -> wheel
        0x81.toByte(), 0x06,                         //     Input (Data, Var, Rel)
        0xC0.toByte(),                               //   End Collection (Physical)
        0xC0.toByte()                                // End Collection (Application)
    )

    /**
     * Consumer control, Report ID 3.
     * Input: one 16-bit usage value (0x0000..0x03FF), e.g. Play/Pause 0x00CD.
     */
    private val CONSUMER = byteArrayOf(
        0x05, 0x0C,                                  // Usage Page (Consumer)
        0x09, 0x01,                                  // Usage (Consumer Control)
        0xA1.toByte(), 0x01,                         // Collection (Application)
        0x85.toByte(), REPORT_ID_CONSUMER.toByte(),  //   Report ID 3
        0x15, 0x00,                                  //   Logical Min 0
        0x26, 0xFF.toByte(), 0x03,                   //   Logical Max 0x03FF
        0x19, 0x00,                                  //   Usage Min 0
        0x2A, 0xFF.toByte(), 0x03,                   //   Usage Max 0x03FF
        0x75, 0x10,                                  //   Report Size 16
        0x95.toByte(), 0x01,                         //   Report Count 1
        0x81.toByte(), 0x00,                         //   Input (Data, Array)
        0xC0.toByte()                                // End Collection
    )

    /**
     * System control, Report ID 4.
     * Input: 3 bits (power / sleep / wake) + 5 padding.
     */
    private val SYSTEM = byteArrayOf(
        0x05, 0x01,                                  // Usage Page (Generic Desktop)
        0x09, 0x80.toByte(),                         // Usage (System Control)
        0xA1.toByte(), 0x01,                         // Collection (Application)
        0x85.toByte(), REPORT_ID_SYSTEM.toByte(),    //   Report ID 4
        0x19, 0x81.toByte(),                         //   Usage Min (System Power Down)
        0x29, 0x83.toByte(),                         //   Usage Max (System Wake Up)
        0x15, 0x00,                                  //   Logical Min 0
        0x25, 0x01,                                  //   Logical Max 1
        0x75, 0x01,                                  //   Report Size 1
        0x95.toByte(), 0x03,                         //   Report Count 3
        0x81.toByte(), 0x02,                         //   Input (Data, Var, Abs)
        0x95.toByte(), 0x01,                         //   Report Count 1
        0x75, 0x05,                                  //   Report Size 5 -> padding
        0x81.toByte(), 0x03,                         //   Input (Const)
        0xC0.toByte()                                // End Collection
    )

    /**
     * Gamepad, Report ID 5 (extended 6-axis layout with analog triggers).
     * Input: 16 button bits, hat switch (0..7 clockwise, 8 = Null State neutral),
     * 6 axes (X/Y left stick, Z/Rz right stick, Rx/Ry L2/R2 triggers) 0..255.
     */
    private val GAMEPAD = byteArrayOf(
        0x05, 0x01,                                  // Usage Page (Generic Desktop)
        0x09, 0x05,                                  // Usage (Game Pad)
        0xA1.toByte(), 0x01,                         // Collection (Application)
        0x85.toByte(), REPORT_ID_GAMEPAD.toByte(),   //   Report ID 5
        0x05, 0x09,                                  //   Usage Page (Buttons)
        0x19, 0x01,                                  //   Usage Min (Button 1)
        0x29, 0x10,                                  //   Usage Max (Button 16)
        0x15, 0x00,                                  //   Logical Min 0
        0x25, 0x01,                                  //   Logical Max 1
        0x95.toByte(), 0x10,                         //   Report Count 16
        0x75, 0x01,                                  //   Report Size 1
        0x81.toByte(), 0x02,                         //   Input (Data, Var, Abs)
        0x05, 0x01,                                  //   Usage Page (Generic Desktop)
        0x09, 0x39,                                  //   Usage (Hat Switch)
        0x15, 0x00,                                  //   Logical Min 0
        0x25, 0x07,                                  //   Logical Max 7 (8 directions)
        0x35, 0x00,                                  //   Physical Min 0
        0x46, 0x3B, 0x01,                            //   Physical Max 315
        0x65, 0x14,                                  //   Unit (Eng Rot: Angular Pos = deg)
        0x95.toByte(), 0x01,                         //   Report Count 1
        0x75, 0x08,                                  //   Report Size 8
        0x81.toByte(), 0x42,                         //   Input (Data, Var, Abs, Null State)
        0x65, 0x00,                                  //   Unit (None)
        0x46, 0xFF.toByte(), 0x00,                   //   Physical Max 255
        0x05, 0x01,                                  //   Usage Page (Generic Desktop)
        0x09, 0x30,                                  //   Usage (X)  - left stick X
        0x09, 0x31,                                  //   Usage (Y)  - left stick Y
        0x09, 0x32,                                  //   Usage (Z)  - right stick X
        0x09, 0x35,                                  //   Usage (Rz) - right stick Y
        0x09, 0x33,                                  //   Usage (Rx) - left trigger
        0x09, 0x34,                                  //   Usage (Ry) - right trigger
        0x15, 0x00,                                  //   Logical Min 0
        0x26, 0xFF.toByte(), 0x00,                   //   Logical Max 255
        0x75, 0x08,                                  //   Report Size 8
        0x95.toByte(), 0x06,                         //   Report Count 6
        0x81.toByte(), 0x02,                         //   Input (Data, Var, Abs)
        0xC0.toByte()                                // End Collection
    )

    /**
     * Classic 4-axis gamepad collection (7-byte report, Report ID 5).
     */
    private val GAMEPAD_LEGACY = byteArrayOf(
        0x05, 0x01,                                  // Usage Page (Generic Desktop)
        0x09, 0x05,                                  // Usage (Game Pad)
        0xA1.toByte(), 0x01,                         // Collection (Application)
        0x85.toByte(), REPORT_ID_GAMEPAD.toByte(),   //   Report ID 5
        0x05, 0x09,                                  //   Usage Page (Buttons)
        0x19, 0x01,                                  //   Usage Min (Button 1)
        0x29, 0x10,                                  //   Usage Max (Button 16)
        0x15, 0x00,                                  //   Logical Min 0
        0x25, 0x01,                                  //   Logical Max 1
        0x95.toByte(), 0x10,                         //   Report Count 16
        0x75, 0x01,                                  //   Report Size 1
        0x81.toByte(), 0x02,                         //   Input (Data, Var, Abs)
        0x05, 0x01,                                  //   Usage Page (Generic Desktop)
        0x09, 0x39,                                  //   Usage (Hat Switch)
        0x15, 0x00,                                  //   Logical Min 0
        0x25, 0x07,                                  //   Logical Max 7 (8 directions)
        0x35, 0x00,                                  //   Physical Min 0
        0x46, 0x3B, 0x01,                            //   Physical Max 315
        0x65, 0x14,                                  //   Unit (Eng Rot: Angular Pos = deg)
        0x95.toByte(), 0x01,                         //   Report Count 1
        0x75, 0x08,                                  //   Report Size 8
        0x81.toByte(), 0x42,                         //   Input (Data, Var, Abs, Null State)
        0x65, 0x00,                                  //   Unit (None)
        0x46, 0xFF.toByte(), 0x00,                   //   Physical Max 255
        0x05, 0x01,                                  //   Usage Page (Generic Desktop)
        0x09, 0x30,                                  //   Usage (X)  - left stick X
        0x09, 0x31,                                  //   Usage (Y)  - left stick Y
        0x09, 0x32,                                  //   Usage (Z)  - right stick X
        0x09, 0x35,                                  //   Usage (Rz) - right stick Y
        0x15, 0x00,                                  //   Logical Min 0
        0x26, 0xFF.toByte(), 0x00,                   //   Logical Max 255
        0x75, 0x08,                                  //   Report Size 8
        0x95.toByte(), 0x04,                         //   Report Count 4
        0x81.toByte(), 0x02,                         //   Input (Data, Var, Abs)
        0xC0.toByte()                                // End Collection
    )

    // AC Pan is a signed relative axis appended to MOUSE for Extended mode.
    private val panMouse =
        MOUSE.copyOf(MOUSE.size - 2) + bytes(0x05, 0x0C, 0x0A, 0x38, 0x02, 0x81, 0x06, 0xC0, 0xC0)

    // Two parallel logical Finger collections + Contact Count + Contact Count Max feature.
    private val finger = bytes(
        0x05, 0x0D, 0x09, 0x22, 0xA1, 0x02,
        0x09, 0x42, 0x09, 0x32, 0x15, 0, 0x25, 1, 0x75, 1, 0x95, 2, 0x81, 2,
        0x75, 6, 0x95, 1, 0x81, 3,
        0x09, 0x51, 0x25, 127, 0x75, 8, 0x95, 1, 0x81, 2,
        0x05, 1, 0x09, 0x30, 0x09, 0x31, 0x26, 0xFF, 0x7F, 0x75, 16, 0x95, 2, 0x81, 2, 0xC0
    )

    private val dualTouch =
        bytes(0x05, 0x0D, 0x09, 4, 0xA1, 1, 0x85, REPORT_ID_TOUCH) +
            finger +
            finger +
            bytes(
                0x05, 0x0D, 0x09, 0x54, 0x15, 0, 0x25, MAX_CONTACTS, 0x75, 8, 0x95, 1, 0x81, 2,
                0x09, 0x55, 0xB1, 2, 0xC0
            )

    /**
     * Default Desktop / macOS / PC / TV descriptor (Report IDs 1..4 only).
     * Keeping Gamepad and Touch Digitizer out of the default composite service
     * prevents macOS `AppleUserHIDEventDriver` from classifying the device as a
     * Gamepad/Digitizer and dropping trackpad pointer events.
     */
    val DESKTOP: ByteArray = KEYBOARD + MOUSE + CONSUMER + SYSTEM

    /** Classic 5-collection descriptor with 16-button, 4-axis HID Gamepad (IDs 1..5). */
    val LEGACY: ByteArray = KEYBOARD + MOUSE + CONSUMER + SYSTEM + GAMEPAD_LEGACY

    /** Extended 6-collection descriptor with AC Pan, analog triggers, and dual-touch digitizer. */
    val COMBINED: ByteArray = KEYBOARD + panMouse + CONSUMER + SYSTEM + GAMEPAD + dualTouch

    /** Returns the SDP report descriptor bytes for the selected [HidDescriptorMode]. */
    fun forMode(mode: HidDescriptorMode): ByteArray = when (mode) {
        HidDescriptorMode.DESKTOP -> DESKTOP
        HidDescriptorMode.GAMEPAD -> LEGACY
        HidDescriptorMode.EXTENDED -> COMBINED
    }
}
