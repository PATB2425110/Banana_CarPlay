// ============================================================================
// 摘录 06 / LynkDebugTunnel —— 握手帧里的 VIN / app / tok
// ----------------------------------------------------------------------------
// 真源：car/platform-geely/src/main/java/com/dbtool/carplay/geely/lynk/LynkDebugTunnel.kt
// 性质：**节选**（该文件是隧道 BIO 循环；此处只保留握手帧构造与发送）
// 依赖：无（纯字符串拼接）
// ----------------------------------------------------------------------------
// 协议（服务器侧 relay.py 按同一协议解析）：
//   有 VIN + token：DBPLAY-TUNNEL <secret> vin=<VIN> app=<version> tok=<token>\n
//   有 VIN 无 token：DBPLAY-TUNNEL <secret> vin=<VIN> app=<version>\n
//   无 VIN        ：DBPLAY-TUNNEL <secret>\n          ← 必须与旧版逐字节一致
// 字段顺序 vin → app → tok 是约定，乱序会让跳板解析失败。
// ============================================================================

// ── 1) 构造参数（VIN / appVersion / token 三者）────────────────────────────

class LynkDebugTunnel(
    /** 公网服务器地址（斌哥口径：填公网 IP）。 */
    private val serverHost: String,
    /** 服务器上等待反连的端口。 */
    private val serverPort: Int,
    /** 车机本机 adbd 监听端口（默认复用 DBPlay 全局 5556 ADB 通道）。 */
    private val localAdbPort: Int,
    /**
     * 反连口令（2026-10-10，斌哥选"加口令"防 7000 裸奔）。
     * 服务器中继会先等这串口令，对不上直接踢掉 —— 防止被人扫到端口
     * 就白捡一台车机的 ADB。留空 = 不校验（**不推荐**，仅调试用）。
     */
    private val secret: String = "",
    /**
     * 车架号（2026-10-17，车队化）。有值时握手帧追加 `vin=`，
     * 跳板据此把不同车分到不同端口；null / 空串时发旧帧，保持兼容。
     */
    private val vin: String? = null,
    /** App 版本名（握手帧 `app=` 字段，仅在有 VIN 时追加）。 */
    private val appVersion: String = "",
    /**
     * VIN 身份 token（2026-10-17，P1）。非空且 VIN 非空时握手追加 `tok=`。
     * 空串 = 不发送，保持 legacy 通道。
     */
    private val token: String = "",
) {

    companion object {
        private const val TAG = "XCExt.dbplay-tunnel"

        /** 口令握手前缀（服务器侧 relay.py 按同一协议解析）。 */
        private const val HELLO_MAGIC = "DBPLAY-TUNNEL"

        /** 握手帧里的 VIN 字段前缀。 */
        private const val VIN_FIELD = "vin="

        /** 握手帧里的 App 版本字段前缀。 */
        private const val APP_FIELD = "app="

        /** 握手帧里的 VIN 身份 token 字段前缀。 */
        private const val TOKEN_FIELD = "tok="

        /** 口令握手超时。 */
        private const val HELLO_TIMEOUT_MS = 8_000

// ── 2) 帧构造（internal，便于单测逐字节钉住）────────────────────────────────

        /**
         * 构造口令握手帧（2026-10-17）。
         *
         * 三种形态必须严格向后兼容：
         * - 有 VIN + token：`DBPLAY-TUNNEL <secret> vin=<VIN> app=<version> tok=<token>\n`
         * - 有 VIN 无 token：`DBPLAY-TUNNEL <secret> vin=<VIN> app=<version>\n`
         * - 无 VIN：与旧版逐字节一致的 `DBPLAY-TUNNEL <secret>\n`
         *
         * 抽成 internal 函数只为单测钉住字节形态，不改变 runLoop 的发送时机。
         */
        internal fun buildHandshake(
            secret: String,
            vin: String?,
            appVersion: String,
            token: String = "",
        ): String {
            val trimmedVin = vin?.trim().orEmpty()
            val line = StringBuilder()
                .append(HELLO_MAGIC)
                .append(' ')
                .append(secret)
            if (trimmedVin.isNotEmpty()) {
                line.append(' ').append(VIN_FIELD).append(trimmedVin)
                val trimmedVersion = appVersion.trim()
                if (trimmedVersion.isNotEmpty()) {
                    line.append(' ').append(APP_FIELD).append(trimmedVersion)
                }
                val trimmedToken = token.trim()
                if (trimmedToken.isNotEmpty()) {
                    line.append(' ').append(TOKEN_FIELD).append(trimmedToken)
                }
            }
            return line.append('\n').toString()
        }
    }

// ── 3) 发送（runLoop 内，连上之后、转发之前）────────────────────────────────

                    // 口令握手（2026-10-10）：连上先报口令，服务器对不上直接踢。
                    if (secret.isNotEmpty()) {
                        val line = buildHandshake(secret, vin, appVersion, token)
                        downstream.getOutputStream().apply {
                            write(line.toByteArray(Charsets.UTF_8))
                            flush()
                        }
                        // 等服务器 ACK（限时），拿不到就当作失败重连
                        downstream.soTimeout = HELLO_TIMEOUT_MS
                        val ack = readLineSafe(downstream)
                        downstream.soTimeout = 0
                        if (ack == null || !ack.startsWith("DBPLAY-OK")) {
                            Log.w(TAG, "服务器拒绝口令（ack=${ack?.take(32)}），断开重试")
                            throw IOException("tunnel auth rejected")
                        }
                    }

// ── 4) token 的派生规则（服务端下发，车机只持有结果）────────────────────────
//
//   token = hex(HMAC-SHA256(TUNNEL_KEY, "dbplay-tunnel:" + VIN))[:24]
//
//   车机**永不持有 TUNNEL_KEY**。
//   `tok=` 只在「VIN 非空 且 token 非空」时追加；无 VIN 时即使有 token 也不发，
//   否则跳板会把 default 槽的车当成车队车。
