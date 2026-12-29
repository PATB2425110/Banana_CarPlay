package com.dbtool.carplay.app

import org.junit.Assert.assertEquals
import org.junit.Test

class UsbPermissionDialogPolicyTest {

    @Test fun c341NullAppleCarplayDialogAlwaysConfirms() {
        val action = UsbPermissionDialogPolicy.decide(
            packageName = "com.android.systemui",
            texts = listOf("连接null后一律打开AppleCarplay", "取消", "确定"),
            isWiredMode = false,
        )
        assertEquals(UsbPermissionDialogPolicy.Action.CLICK_POSITIVE, action)
    }

    @Test fun usbDialogCancelsInWirelessModeAndConfirmsInWiredMode() {
        assertEquals(
            UsbPermissionDialogPolicy.Action.CLICK_NEGATIVE,
            UsbPermissionDialogPolicy.decide(
                packageName = "com.android.systemui",
                texts = listOf("是否允许访问 USB 设备 iPhone？", "取消", "确定"),
                isWiredMode = false,
                hasUnauthorizedApple = true,
            ),
        )
        assertEquals(
            UsbPermissionDialogPolicy.Action.CLICK_POSITIVE,
            UsbPermissionDialogPolicy.decide(
                packageName = "com.android.systemui",
                texts = listOf("是否允许访问 USB 设备 iPhone？", "取消", "确定"),
                isWiredMode = true,
                hasUnauthorizedApple = true,
            ),
        )
    }

    @Test fun ch341OnlyUnauthorizedDeviceConfirmsEvenOnGenericPrompt() {
        assertEquals(
            UsbPermissionDialogPolicy.Action.CLICK_POSITIVE,
            UsbPermissionDialogPolicy.decide(
                packageName = "com.android.systemui",
                texts = listOf("允许应用访问 USB 设备？", "取消", "确定"),
                isWiredMode = false,
                hasUnauthorizedCh341 = true,
                hasUnauthorizedApple = false,
            ),
        )
    }

    @Test fun ignoresNonSystemAndNonUsbDialogs() {
        assertEquals(
            UsbPermissionDialogPolicy.Action.IGNORE,
            UsbPermissionDialogPolicy.decide(
                packageName = "com.example.other",
                texts = listOf("连接null后一律打开AppleCarplay", "确定"),
                isWiredMode = true,
            ),
        )
        assertEquals(
            UsbPermissionDialogPolicy.Action.IGNORE,
            UsbPermissionDialogPolicy.decide(
                packageName = "com.android.systemui",
                texts = listOf("发现系统更新，是否立即安装？", "取消", "确定"),
                isWiredMode = true,
            ),
        )
    }
}
