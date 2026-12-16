// ============================================================================
// 摘录 07 / ThemeRedeemLogic + MainActivity —— UI 层的 VIN 打码与门禁
// ----------------------------------------------------------------------------
// 真源：car/ui/src/main/java/com/dbtool/carplay/ui/screens/ThemeRedeemLogic.kt（纯函数）
//       car/app/src/main/java/com/dbtool/carplay/app/MainActivity.kt（调用点）
// 性质：**节选**（ThemeRedeemLogic 还有扫码状态机等；此处只保留 VIN 相关）
// 依赖：无（全部是纯函数，可原样放进 :car:ui 或 :car:app）
// ============================================================================

// ══════════════════════════════════════════════════════════════════════════
// Part A — 纯函数（ThemeRedeemLogic.kt）
// ══════════════════════════════════════════════════════════════════════════

/**
 * VIN 打码：前 3 + `***` + 后 6（与日志脱敏同一口径）。
 *
 * 例：`L6T7854ZXPZ381425` → `L6T***381425`。
 */
fun maskVinForDisplay(vin: String?): String {
    val text = vin?.trim().orEmpty()
    if (text.isEmpty()) return "未识别"
    if (text.length <= 9) return text.take(3) + "***"
    return text.substring(0, 3) + "***" + text.substring(text.length - 6)
}

/** 标题：`为 VIN L6T***381425 授权主题「鎏金」`。 */
fun redeemSheetTitle(themeName: String, vin: String?): String {
    val name = themeName.ifBlank { "--" }
    return if (vin.isNullOrBlank()) {
        "授权主题「$name」（未识别到 VIN）"
    } else {
        "为 VIN ${maskVinForDisplay(vin)} 授权主题「$name」"
    }
}

/**
 * 是否应自动创建扫码会话。
 *
 * 没有 VIN 时不建会话；已经有二维码、正在加载、已过期或已失败时也不重复建，
 * 后三种由用户点「点此刷新 / 点此重试」显式重来。
 */
fun shouldStartThemeQrScan(vin: String?, scan: ThemeScanViewState): Boolean =
    !vin.isNullOrBlank() &&
        !scan.loading &&
        scan.qrBitmap == null &&
        !scan.expired &&
        !scan.failed

/** 扫码区中央占位文案（尺寸与二维码一致，避免出图时跳动）。 */
fun themeQrPlaceholderText(
    scan: ThemeScanViewState,
    timedOut: Boolean,
    vinMissing: Boolean,
): String = when {
    vinMissing -> "无法获取二维码"
    timedOut || scan.expired -> "二维码已过期"
    scan.failed -> "二维码加载失败"
    scan.loading -> "正在生成二维码"
    else -> "二维码加载中"
}

/** 无 VIN 时用一行错误替代二维码卡，且不再显示「输入授权码」入口。 */
fun themeActivationShowsQrCard(vin: String?): Boolean = !vin.isNullOrBlank()

/** 标题下正文；授权状态未知时优先提示「正在检查授权…」。 */
fun themeActivationBodyText(authorizationChecking: Boolean, vinMissing: Boolean): String = when {
    authorizationChecking -> "正在检查授权…"
    vinMissing -> "未识别到车辆 VIN，无法激活"
    else -> "用手机扫描二维码，按提示完成激活。\n激活后本车可使用全部主题。"
}

/**
 * 输入态主按钮是否可点：码不能为空、必须已拿到 VIN、且不能正在提交。
 *
 * 无 VIN 时服务端必然拒绝（VIN_REQUIRED），所以界面层也直接禁用。
 */
fun isThemeActivationSubmitEnabled(
    code: String,
    vin: String?,
    submitting: Boolean,
): Boolean = code.isNotBlank() && !vin.isNullOrBlank() && !submitting

/**
 * 错误码 → 可行动的中文。
 *
 * 文案与任务书 2.3 一一对应；未知错误码保留原始码，方便用户报障时直接念出来。
 */
fun themeRedeemErrorMessage(code: String?): String = when (code?.trim()?.uppercase()) {
    null, "" -> "授权失败，请稍后重试"
    "VIN_REQUIRED", "VIN_INVALID" -> "未识别到车辆 VIN，无法授权"
    "CODE_VIN_MISMATCH" -> "该授权码不属于当前车辆"
    "CODE_USED" -> "该授权码已被使用"
    "CODE_EXPIRED" -> "授权码已过期"
    "CODE_INVALID" -> "授权码格式不正确，请检查"
    "CODE_REQUIRED" -> "请输入授权码"
    "RATE_LIMITED" -> "操作过于频繁，请稍后再试"
    "NETWORK_UNAVAILABLE" -> "网络不可用，请稍后重试"
    "SESSION_NOT_FOUND", "SESSION_INVALID" -> "二维码已过期，请点击刷新"
    "QR_DOWNLOAD_FAILED", "QR_URL_INVALID" -> "二维码加载失败，请点击刷新"
    "REDEEM_FAILED", "HTTP_ERROR", "SERVER_ERROR", "INTERNAL_ERROR", "FORBIDDEN", "NOT_FOUND" ->
        "授权失败，请稍后重试"
    else -> "授权失败（$code），请稍后重试"
}

// ══════════════════════════════════════════════════════════════════════════
// Part B — 调用点（MainActivity.kt）
// ══════════════════════════════════════════════════════════════════════════

    /** 打开「获取授权」对话框。VIN 只读本地缓存，不在这里发起新的读取链。 */
    private fun openThemeRedeem(themeId: String) {
        val name = clusterThemeState.value.themes.firstOrNull { it.id == themeId }?.name
            ?: themeId
        themeScanGeneration++
        themeScanSessionId = null
        themeScanThemeId = null
        themeScanInFlight = false
        themeScanPollMachine = null
        themeRedeemState.value = ThemeRedeemSheetState(
            visible = true,
            themeId = themeId,
            themeName = name,
            vin = ThemeAccount.vin(application),      // ← 严格 17 位，null = 未识别
        )
    }

    private fun submitThemeRedeemCode(themeId: String, code: String) {
        val current = themeRedeemState.value
        if (current.themeId != themeId || current.submitting) return
        val vin = current.vin
        if (vin == null) {
            themeRedeemState.value = current.copy(
                codeError = themeRedeemErrorMessage(ThemeErrorCodes.VIN_REQUIRED),
            )
            return                                     // ← 不发请求
        }
        val cleanCode = canonicalRedeemCode(code)
        if (cleanCode.isEmpty()) {
            themeRedeemState.value = current.copy(
                codeError = themeRedeemErrorMessage(ThemeErrorCodes.CODE_REQUIRED),
            )
            return
        }
        themeRedeemState.value = current.copy(submitting = true, codeError = null)
        val client = themeAuthorizationClient
        val generation = themeScanGeneration
        lifecycleScope.launch {
            val outcome = client.redeem(vin, cleanCode)
            if (generation != themeScanGeneration) return@launch
            val latest = themeRedeemState.value
            if (latest.themeId != themeId || !latest.submitting) return@launch
            when (outcome) {
                is ThemeRedeemOutcome.Success -> {
                    // 以服务端返回的 themeId 为准：授权码可能属于另一个主题，
                    // 不能把当前选中的主题误标成已授权。
                    val grantedTheme = outcome.themeId
                    markThemeAuthorized(grantedTheme)
                    refreshThemeEntitlement(grantedTheme)
                    themeScanGeneration++
                    themeScanSessionId = null
                    themeScanInFlight = false
                    themeScanPollMachine = null
                    themeRedeemState.value = ThemeRedeemSheetState()
                }

                is ThemeRedeemOutcome.Failure -> {
                    themeRedeemState.value = latest.copy(
                        submitting = false,
                        codeError = themeRedeemErrorMessage(outcome.code),
                    )
                }
            }
        }
    }

    private fun startThemeQrScan(themeId: String) {
        val current = themeRedeemState.value
        if (current.themeId != themeId) return
        val vin = current.vin
        if (vin == null) {
            themeRedeemState.value = current.copy(
                scanError = themeRedeemErrorMessage(ThemeErrorCodes.VIN_REQUIRED),
            )
            return                                     // ← 不建会话
        }

        val generation = ++themeScanGeneration
        themeScanSessionId = null
        themeScanThemeId = themeId
        themeScanInFlight = false
        // 保证刷新能重置 UI 侧的轮询计时器（同毫秒内刷新也不能沿用旧时刻）。
        val startedAt = maxOf(System.currentTimeMillis(), current.scan.startedAtMillis + 1)
        themeScanPollMachine = ScanPollMachine(startedAt)
        themeRedeemState.value = current.copy(
            submitting = false,
            codeError = null,
            scanError = null,
            // ……
        )
    }

// ── 无 VIN 时的完整 UI 行为（照抄即可还原）──────────────────────────────────
//   1. 不建扫码会话（shouldStartThemeQrScan 返回 false）；
//   2. 二维码卡整块不渲染，换成一行 "未识别到车辆 VIN，无法激活"；
//   3. 「输入授权码」入口也一并隐藏；
//   4. 若用户仍进入输入态，主按钮禁用（isThemeActivationSubmitEnabled 要求 vin 非空）；
//   5. 提交时 vin == null 直接显示 VIN_REQUIRED 文案，不发请求。
