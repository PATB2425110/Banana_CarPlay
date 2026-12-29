package com.dbtool.carplay.app

/**
 * Pure decision policy for system USB / CH341 permission dialogs handled via AccessibilityService.
 *
 * Rules:
 * 1. Only inspect system dialog packages (`com.android.systemui`, `com.android.packageinstaller`, etc.).
 * 2. Ignore any dialog that does not look like a USB / AppleCarplay authorization prompt.
 * 3. C341/CH341 dialog (including real-car text「连接null后一律打开AppleCarplay」) -> CLICK_POSITIVE (确定).
 * 4. Other USB / iPhone dialogs -> WIRED clicks positive (确定); WIRELESS clicks negative (取消).
 */
internal object UsbPermissionDialogPolicy {
    enum class Action {
        IGNORE,
        CLICK_POSITIVE,
        CLICK_NEGATIVE,
    }

    private val SYSTEM_DIALOG_PACKAGES = setOf(
        "com.android.systemui",
        "android",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.ecarx.systemui",
        "com.ecarx.systemui.plugin",
    )

    private val C341_KEYWORDS = listOf("ch341", "c341", "1a86", "usb2.0-ser")
    private val USB_DIALOG_KEYWORDS = listOf("usb", "applecarplay", "apple carplay", "iphone", "accessory")

    fun decide(
        packageName: String?,
        texts: List<String>,
        isWiredMode: Boolean,
        hasUnauthorizedCh341: Boolean = false,
        hasUnauthorizedApple: Boolean = false,
    ): Action {
        if (packageName.isNullOrBlank() || packageName !in SYSTEM_DIALOG_PACKAGES) {
            return Action.IGNORE
        }
        val combined = texts.joinToString(" ").trim()
        if (combined.isEmpty()) return Action.IGNORE
        val lower = combined.lowercase()

        val isC341NullPrompt = lower.contains("null") &&
            (lower.contains("applecarplay") || lower.contains("apple carplay"))
        val hasC341Keyword = C341_KEYWORDS.any { lower.contains(it) }
        val isUsbDialog = isC341NullPrompt ||
            hasC341Keyword ||
            USB_DIALOG_KEYWORDS.any { lower.contains(it) }
        if (!isUsbDialog) return Action.IGNORE

        // C341 / CH341: always confirm ("确定").
        if (isC341NullPrompt || hasC341Keyword || (hasUnauthorizedCh341 && !hasUnauthorizedApple)) {
            return Action.CLICK_POSITIVE
        }

        // Standard USB / iPhone prompt: confirm in wired mode, cancel in wireless mode.
        return if (isWiredMode) Action.CLICK_POSITIVE else Action.CLICK_NEGATIVE
    }
}
