package com.dbtool.carplay.app

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.hardware.usb.UsbManager
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.dbtool.carplay.api.settings.CarTransportMode
import com.dbtool.carplay.bridge.SharedPreferencesCarSettingsStore

/**
 * Standard user-enabled AccessibilityService that handles head-unit CH341 and USB permission popups:
 * - C341 / 「连接null后一律打开AppleCarplay」 -> auto-click「确定」
 * - USB / iPhone popup -> WIRELESS clicks「取消」, WIRED clicks「确定」
 */
class UsbPermissionAccessibilityService : AccessibilityService() {

    private var lastSignature: String = ""
    private var lastClickAtMs: Long = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return
        val root = rootInActiveWindow ?: return
        try {
            val texts = ArrayList<String>(12)
            collectTexts(root, texts, maxCount = 24)
            if (texts.isEmpty()) return

            val (hasCh341, hasApple) = inspectUnauthorizedUsbDevices()
            val settings = runCatching {
                SharedPreferencesCarSettingsStore(applicationContext).load()
            }.getOrNull()
            val isWired = settings?.transport == CarTransportMode.WIRED

            val action = UsbPermissionDialogPolicy.decide(
                packageName = pkg,
                texts = texts,
                isWiredMode = isWired,
                hasUnauthorizedCh341 = hasCh341,
                hasUnauthorizedApple = hasApple,
            )
            if (action == UsbPermissionDialogPolicy.Action.IGNORE) return

            val signature = "$pkg|$action|${texts.joinToString("|").take(120)}"
            val now = SystemClock.elapsedRealtime()
            if (signature == lastSignature && now - lastClickAtMs < DEBOUNCE_MILLIS) return

            val clicked = clickDialogButton(root, positive = action == UsbPermissionDialogPolicy.Action.CLICK_POSITIVE)
            if (clicked) {
                lastSignature = signature
                lastClickAtMs = now
                Log.i(TAG, "USB 弹窗已自动处理：action=$action wired=$isWired pkg=$pkg")
            }
        } catch (t: Throwable) {
            Log.w(TAG, "处理 USB 弹窗异常", t)
        } finally {
            runCatching { root.recycle() }
        }
    }

    override fun onInterrupt() = Unit

    private fun inspectUnauthorizedUsbDevices(): Pair<Boolean, Boolean> {
        val manager = getSystemService(Context.USB_SERVICE) as? UsbManager ?: return false to false
        var hasCh341 = false
        var hasApple = false
        runCatching {
            for (device in manager.deviceList.values) {
                if (manager.hasPermission(device)) continue
                if (device.vendorId == CH341_VENDOR_ID && device.productId == CH341_PRODUCT_ID) {
                    hasCh341 = true
                } else if (device.vendorId == APPLE_VENDOR_ID) {
                    hasApple = true
                }
            }
        }
        return hasCh341 to hasApple
    }

    private fun collectTexts(node: AccessibilityNodeInfo?, out: MutableList<String>, maxCount: Int) {
        if (node == null || out.size >= maxCount) return
        node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        for (i in 0 until node.childCount) {
            if (out.size >= maxCount) break
            val child = node.getChild(i) ?: continue
            try {
                collectTexts(child, out, maxCount)
            } finally {
                runCatching { child.recycle() }
            }
        }
    }

    private fun clickDialogButton(root: AccessibilityNodeInfo, positive: Boolean): Boolean {
        val targetId = if (positive) "android:id/button1" else "android:id/button2"
        val byId = root.findAccessibilityNodeInfosByViewId(targetId)
        for (node in byId) {
            if (node.isClickable && node.isEnabled && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
        }
        val labels = if (positive) POSITIVE_LABELS else NEGATIVE_LABELS
        for (label in labels) {
            val matches = root.findAccessibilityNodeInfosByText(label)
            for (node in matches) {
                var target: AccessibilityNodeInfo? = node
                while (target != null) {
                    if (target.isClickable && target.isEnabled) {
                        return target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    }
                    target = target.parent
                }
            }
        }
        return false
    }

    private companion object {
        const val TAG = "carplay-usb-a11y"
        const val DEBOUNCE_MILLIS = 1_200L
        const val CH341_VENDOR_ID = 0x1a86
        const val CH341_PRODUCT_ID = 0x5512
        const val APPLE_VENDOR_ID = 0x05ac
        val POSITIVE_LABELS = listOf("确定", "允许", "始终允许", "OK", "Allow")
        val NEGATIVE_LABELS = listOf("取消", "拒绝", "Cancel", "Deny")
    }
}
