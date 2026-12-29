package com.shilapi.xcertplay.airplay

import android.util.Log
import com.shilapi.xcertplay.mfi.MfiAuthenticator
import com.shilapi.xcertplay.transport.BlockingDuplexByteStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.math.BigInteger
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.ArrayDeque
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class AirPlayDeviceInfo(
    val name: String,
    val deviceId: String,
    val wifiMac: String,
    val model: String,
)

/** Session lifecycle and command callbacks for the driver/UI layer. */
interface AirPlaySessionListener {
    fun onSessionActive(session: AirPlaySession) {}
    fun onSessionEnded(session: AirPlaySession) {}
    fun onTransportError(message: String) {}
    fun onDeviceInfo(session: AirPlaySession, info: AirPlayDeviceInfo) {}
    fun onHostUiRequested(session: AirPlaySession) {}
    fun onCommand(session: AirPlaySession, type: String, params: Map<String, Any?>) {}
    fun onDebugLog(message: String) {}
}

/** Stream transport seam; media decode/render is supplied by a later layer. */
interface AirPlayMediaHandler {
    fun onScreen(session: AirPlaySession, type: Int, stream: Map<String, Any?>): Int? = null
    fun onAudio(session: AirPlaySession, type: Int, stream: Map<String, Any?>): Map<String, Any?>? = null
    fun onDataStream(session: AirPlaySession, stream: Map<String, Any?>): Map<String, Any?>? = null
    fun onFeedback(session: AirPlaySession): Map<String, Any?>? = null
    fun onTeardown(session: AirPlaySession, type: Int) {}
    fun onSessionClosed(session: AirPlaySession) {}
    fun setIapTunnelHandler(handler: ((BlockingDuplexByteStream) -> Boolean)?) {}
    fun onSetupResponseSent(session: AirPlaySession) {}
}

/**
 * One CarPlay AirPlay control connection.
 *
 * It owns the RTSP framing, pairing/auth/info routing, the encrypted event channel used for HID
 * input, stream SETUP/TEARDOWN routing, the NTP timing exchange, and the keep-alive socket.
 */
class AirPlaySession(
    private val socket: Socket,
    @Volatile private var config: AirPlayConfig,
    private val identity: AirPlayIdentity,
    private val pairings: PairingStore,
    private val mfi: MfiAuthenticator?,
    private val listener: AirPlaySessionListener,
    private val media: AirPlayMediaHandler,
) : Closeable {
    internal val pairSetup = PairSetup(identity, pairings)
    internal val pairVerify = PairVerify(identity, pairings)
    internal var cipher: ControlCipher? = null
    internal var encBuf = ByteArray(0)
    internal var deviceBtMac = ""
    internal val activeStreams = linkedSetOf<Int>()

    // ===== 仪表副屏投屏（cluster stream 111）=====
    // 移植自上游 DiPlay。语义：clusterStream > 0 表示 iPhone 已为本机建好第二路屏流；
    // 为 0 时一切投屏命令都必须拒绝（否则会发到不存在的屏上）。
    /** iPhone 建了多少次仪表屏流；0 = 当前没有仪表流。 */
    @Volatile var clusterStream = 0
        private set
    private var clusterStreamSetups = 0

    /**
     * 仪表屏当前内容状态。
     *
     * - [requested] 是「想让仪表显示什么」（我们发的）
     * - [displayed] 是「确实已经投上去的」（命令成功才写）
     * - [token]    每次内容变化都换一个，供上层判断「是否是新的一帧」
     *
     * requested 与 displayed 必须分开：命令可能失败/被 iPhone 忽略，
     * 把 requested 当 displayed 会让上层以为投成功了。
     */
    private data class ClusterContent(
        val stream: Int,
        val requested: String?,
        val displayed: String?,
        val shown: Boolean = true,
        val token: Any = Any(),
    )
    private val clusterContentLock = Any()
    private val clusterCommandLock = Any()
    @Volatile private var clusterContent: ClusterContent? = null
    private var requestedClusterUrl = config.cluster?.initialUrl // 由 clusterContentLock 保护

    private val closed = AtomicBoolean(false)
    private val notified = AtomicBoolean(false)
    private var eventServer: ServerSocket? = null
    private var eventSocket: Socket? = null
    private var eventCipher: ControlCipher? = null
    private var eventCseq = 0
    private var pendingNightMode: Boolean? = null
    private val firstTouchSendLogged = AtomicBoolean(false)
    private val touchSendFailureLogged = AtomicBoolean(false)
    private val ntp = NtpClock()
    private var keepAliveSocket: DatagramSocket? = null
    private var keepAliveThread: Thread? = null
    private val eventWriteLock = Any()
    private val eventResponseLock = Any()
    private val pendingEventResponses = ArrayDeque<EventResponseWaiter>()
    private val eventThreads = CopyOnWriteArrayList<Thread>()

    private class EventResponseWaiter {
        private val latch = CountDownLatch(1)
        @Volatile var status: Int = -1
            private set

        fun complete(statusCode: Int) {
            status = statusCode
            latch.countDown()
        }

        fun await(timeoutMillis: Long): Int? {
            if (!latch.await(timeoutMillis, TimeUnit.MILLISECONDS)) return null
            return status
        }
    }

    val host: String = socket.inetAddress?.hostAddress ?: ""
    val localAddress: InetAddress? = socket.localAddress
    internal val isWireless: Boolean = config.wirelessAudio
    private val peerAddress: InetAddress? = socket.inetAddress
    internal val remoteAddress: InetAddress?
        get() = (socket.remoteSocketAddress as? InetSocketAddress)?.address
    val controllerId: String? get() = pairVerify.verifiedControllerId
    val sharedSecret: ByteArray? get() = pairVerify.shared?.copyOf()

    fun syncedNtp(): BigInteger = ntp.syncedNtp()

    internal fun logDebug(message: String) = debugLog(message)

    internal fun logTrace(message: String) = trace(message)

    private val traceTimes = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun start() {
        Thread(::runControl, "airplay-control").apply {
            isDaemon = true
            start()
        }
    }

    fun updateConfig(nextConfig: AirPlayConfig) {
        config = nextConfig
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        safeClose(socket)
        try {
            media.onSessionClosed(this)
        } catch (error: Exception) {
            Log.w(TAG, "airplay media stream teardown failed", error)
        }
        teardown()
        if (notified.compareAndSet(false, true)) listener.onSessionEnded(this)
    }

    fun sendCommand(command: Map<String, Any?>): Boolean = synchronized(eventWriteLock) {
        sendCommandLocked(command)
    }

    private fun sendCommandLocked(
        command: Map<String, Any?>,
        waiter: EventResponseWaiter? = null,
    ): Boolean {
        val socket = eventSocket ?: run {
            waiter?.complete(-1)
            return false
        }
        val cipher = eventCipher ?: run {
            waiter?.complete(-1)
            return false
        }
        eventCseq++
        val body = BplistCodec.encode(command)
        val head = "POST /command RTSP/1.0\r\n" +
            "Content-Type: $PLIST_CONTENT_TYPE\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "CSeq: $eventCseq\r\n\r\n"
        trace("airplay event tx bodyBytes=${body.size}")
        val responseWaiter = waiter ?: EventResponseWaiter()
        synchronized(eventResponseLock) {
            pendingEventResponses.addLast(responseWaiter)
        }
        return try {
            val bytes = cipher.encrypt(head.toByteArray(Charsets.US_ASCII) + body)
            val output = socket.getOutputStream()
            output.write(bytes)
            output.flush()
            true
        } catch (error: Exception) {
            synchronized(eventResponseLock) {
                pendingEventResponses.remove(responseWaiter)
            }
            responseWaiter.complete(-1)
            Log.w(TAG, "airplay event command failed type=${command["type"]}", error)
            close()
            false
        }
    }

    private fun sendCommandAwaitStatus(
        command: Map<String, Any?>,
        timeoutMillis: Long = 1_200L,
    ): Int? {
        val waiter = EventResponseWaiter()
        val sent = synchronized(eventWriteLock) {
            sendCommandLocked(command, waiter)
        }
        if (!sent) return null
        return waiter.await(timeoutMillis)
    }

    private fun failPendingEventResponses() {
        val toComplete = synchronized(eventResponseLock) {
            ArrayList<EventResponseWaiter>(pendingEventResponses.size).also { list ->
                while (pendingEventResponses.isNotEmpty()) {
                    list.add(pendingEventResponses.removeFirst())
                }
            }
        }
        toComplete.forEach { it.complete(-1) }
    }

    fun sendTouch(contacts: List<AirPlayContact>): Boolean {
        val scaled = contacts.map {
            it.copy(x = it.x * config.main.widthPixels, y = it.y * config.main.heightPixels)
        }
        val report = AirPlayHid.touchReport(scaled)
        val sent = sendHidReport(AirPlayHid.TOUCH_HID_UID, report)
        if (sent && firstTouchSendLogged.compareAndSet(false, true)) {
            val first = scaled.firstOrNull()
            Log.i(
                TAG,
                "airplay touch report sent contacts=${scaled.size} first=" +
                    "(${first?.x},${first?.y},down=${first?.down}) report=${report.toHexString()}",
            )
        } else if (!sent && touchSendFailureLogged.compareAndSet(false, true)) {
            Log.w(TAG, "airplay touch dropped: event channel is not ready")
        }
        return sent
    }

    fun sendKnob(state: AirPlayKnobState, momentary: Boolean = true) {
        sendHidReport(AirPlayHid.KNOB_HID_UID, AirPlayHid.knobReport(state))
        if (momentary) sendHidReport(AirPlayHid.KNOB_HID_UID, AirPlayHid.knobReport(AirPlayKnobState()))
    }

    fun sendKnobSelect(down: Boolean) =
        sendHidReport(AirPlayHid.KNOB_HID_UID, AirPlayHid.knobReport(AirPlayKnobState(select = down)))

    fun sendMedia(index: Int) {
        sendHidReport(AirPlayHid.MEDIA_HID_UID, AirPlayHid.mediaReport(index))
        sendHidReport(AirPlayHid.MEDIA_HID_UID, AirPlayHid.mediaReport(0))
    }

    fun sendTelephony(index: Int) {
        sendHidReport(AirPlayHid.TELEPHONY_HID_UID, AirPlayHid.telephonyReport(index))
        sendHidReport(AirPlayHid.TELEPHONY_HID_UID, AirPlayHid.telephonyReport(0))
    }

    fun invokeSiri() {
        sendCommand(linkedMapOf("type" to "requestSiri", "params" to linkedMapOf("siriAction" to 2)))
        sendCommand(linkedMapOf("type" to "requestSiri", "params" to linkedMapOf("siriAction" to 3)))
    }

    fun sendIapMessage(data: ByteArray, timeoutMillis: Long = 0L): Boolean {
        require(timeoutMillis >= 0) { "timeoutMillis must not be negative" }
        val command = linkedMapOf<String, Any?>(
            "type" to "iAPSendMessage",
            "params" to linkedMapOf("data" to data),
        )
        if (timeoutMillis == 0L) return sendCommand(command)

        val deadlineNanos = System.nanoTime() + timeoutMillis * NANOS_PER_MILLISECOND
        while (true) {
            val sent = synchronized(eventWriteLock) {
                if (eventSocket == null || eventCipher == null) {
                    null
                } else {
                    sendCommandLocked(command)
                }
            }
            if (sent != null) return sent
            if (closed.get()) return false

            val remainingNanos = deadlineNanos - System.nanoTime()
            if (remainingNanos <= 0) return false
            val sleepMillis = minOf(
                EVENT_READY_POLL_MILLIS,
                (remainingNanos + NANOS_PER_MILLISECOND - 1) / NANOS_PER_MILLISECOND,
            ).coerceAtLeast(1)
            try {
                Thread.sleep(sleepMillis)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return false
            }
        }
    }

    fun setNightMode(night: Boolean): Boolean = synchronized(eventWriteLock) {
        pendingNightMode = night
        sendPendingNightModeLocked()
    }

    private fun sendPendingNightModeLocked(): Boolean {
        val night = pendingNightMode ?: return true
        val sent = sendCommandLocked(
            linkedMapOf("type" to "setNightMode", "params" to linkedMapOf("nightMode" to night)),
        )
        if (sent) pendingNightMode = null
        return sent
    }

    private fun sendHidReport(uid: Int, report: ByteArray): Boolean =
        sendCommand(
            linkedMapOf(
                "type" to "hidSendReport",
                "uuid" to uid.toString(16),
                "hidReport" to report,
            ),
        )

    private fun runControl() {
        val input = BufferedInputStream(socket.getInputStream())
        val output = BufferedOutputStream(socket.getOutputStream())
        var accumulated = ByteArray(0)
        val buffer = ByteArray(READ_CHUNK_BYTES)
        var closeReason = "session closed"
        try {
            while (!closed.get()) {
                val count = input.read(buffer)
                if (count < 0) {
                    closeReason = "peer EOF"
                    break
                }
                var plaintext = buffer.copyOf(count)
                val activeCipher = cipher
                if (activeCipher != null) {
                    encBuf += plaintext
                    val decrypted = try {
                        activeCipher.decrypt(encBuf)
                    } catch (error: Exception) {
                        closeReason = "control decrypt failed: ${error.message ?: error.javaClass.simpleName}"
                        Log.e(TAG, "airplay $closeReason encrypted=${encBuf.size}", error)
                        break
                    }
                    encBuf = decrypted.rest
                    plaintext = decrypted.data
                }
                accumulated += plaintext
                val parsed = RtspMessage.parseMessages(accumulated)
                accumulated = parsed.rest
                for (request in parsed.messages) {
                    val cseq = request.headers["cseq"] ?: "-"
                    val path = request.path.lowercase()
                    val showInDebugOverlay =
                        !path.endsWith("/feedback") &&
                            !(request.method == "POST" && path.endsWith("/command"))
                    debugLog(
                        "airplay rx ${request.method} ${request.path} cseq=$cseq body=${request.body.size}",
                        showInDebugOverlay,
                    )
                    trace(
                        "airplay control rx headers=${request.headers} bodyBytes=${request.body.size}",
                    )
                    val response = try {
                        handle(request)
                    } catch (error: Exception) {
                        Log.e(
                            TAG,
                            "airplay handler failed ${request.method} ${request.path} cseq=$cseq",
                            error,
                        )
                        RtspMessage.Response(status = 500)
                    }
                    debugLog(
                        "airplay tx status=${response.status ?: 200} cseq=$cseq body=${response.body.size}",
                        showInDebugOverlay,
                    )
                    val wire = RtspMessage.buildResponse(request, response)
                    trace("airplay control tx bytes=${wire.size}")
                    output.write(cipher?.encrypt(wire) ?: wire)
                    if (cipher == null && pairVerify.controlKeys != null) {
                        val keys = pairVerify.controlKeys!!
                        cipher = ControlCipher(keys.readKey, keys.writeKey)
                        debugLog("airplay control encryption enabled")
                    }
                }
                output.flush()
                notifySetupResponseSent()
            }
        } catch (error: Exception) {
            closeReason = "control I/O failed: ${error.message ?: error.javaClass.simpleName}"
            if (!closed.get()) Log.e(TAG, "airplay $closeReason", error)
        } finally {
            debugLog("airplay control closing reason=$closeReason activeStreams=$activeStreams")
            close()
        }
    }

    private fun handle(request: RtspMessage.Request): RtspMessage.Response {
        when (request.method) {
            "SETUP" -> return handleSetup(request)
            "RECORD" -> {
                listener.onSessionActive(this)
                return RtspMessage.Response(status = 200)
            }
            "TEARDOWN" -> return handleTeardown(request)
        }

        val path = request.path.lowercase()
        return when {
            path.endsWith("/pair-setup") -> RtspMessage.Response(
                headers = mapOf("Content-Type" to PAIRING_CONTENT_TYPE),
                body = pairSetup.handle(request.body),
            )
            path.endsWith("/pair-verify") -> RtspMessage.Response(
                headers = mapOf("Content-Type" to PAIRING_CONTENT_TYPE),
                body = pairVerify.handle(request.body),
            )
            path.endsWith("/auth-setup") -> {
                val body = mfi?.let { MfiSapAuthSetup.handle(request.body, it) }
                if (body == null) RtspMessage.Response(status = 400)
                else RtspMessage.Response(headers = mapOf("Content-Type" to OCTET_CONTENT_TYPE), body = body)
            }
            path.endsWith("/info") -> {
                val info = AirPlayInfoPlist.build(config)
                if (request.body.isNotEmpty()) {
                    val requestInfo = try {
                        BplistCodec.decode(request.body).toString()
                    } catch (_: Exception) {
                        "<unparseable ${request.body.size} bytes>"
                    }
                    debugLog("airplay /info request=$requestInfo")
                }
                Log.i(
                    TAG,
                    "airplay /info features=${info["features"]} " +
                        "audioFormats=${(info["audioFormats"] as? List<*>)?.size ?: 0} " +
                        "audioLatencies=${(info["audioLatencies"] as? List<*>)?.size ?: 0}",
                )
                debugLog(
                    "airplay /info audio=${if (config.wirelessAudio) "wireless" else "wired"} " +
                        "microphone=${config.microphone} disableAudioOutput=${config.disableAudioOutput} " +
                        "experimentalBufferedLpcm=${config.experimentalBufferedLpcm}",
                )
                (info["audioFormats"] as? List<*>)?.forEach { value ->
                    val entry = value as? Map<*, *> ?: return@forEach
                    fun hex(key: String): String =
                        (entry[key] as? Number)?.toLong()?.let { "0x${it.toString(16)}" } ?: "absent"
                    debugLog(
                        "airplay /info audioFormat type=${entry["type"]} audioType=${entry["audioType"]} " +
                            "output=${hex("audioOutputFormats")} input=${hex("audioInputFormats")}",
                    )
                }
                debugLog("airplay /info displays=${info["displays"]}")
                RtspMessage.Response(
                    headers = mapOf("Content-Type" to PLIST_CONTENT_TYPE),
                    body = BplistCodec.encode(info),
                )
            }
            request.method == "POST" && path.endsWith("/command") -> handleCommand(request)
            request.method == "POST" && path.endsWith("/feedback") -> {
                val body = media.onFeedback(this)
                if (body == null) {
                    RtspMessage.Response(status = 200)
                } else {
                    RtspMessage.Response(
                        headers = mapOf("Content-Type" to PLIST_CONTENT_TYPE),
                        body = BplistCodec.encode(body),
                    )
                }
            }
            else -> RtspMessage.Response(status = 200)
        }
    }

    private fun notifySetupResponseSent() {
        try {
            media.onSetupResponseSent(this)
        } catch (error: Exception) {
            Log.w(TAG, "airplay SETUP response callback failed", error)
        }
    }

    private fun debugLog(message: String, uiVisible: Boolean = true) {
        Log.i(TAG, message)
        if (!uiVisible) return
        try {
            listener.onDebugLog(message)
        } catch (error: Exception) {
            Log.w(TAG, "debug log callback failed", error)
        }
    }

    private fun trace(message: String) {
        // Keep connection/error lifecycle traces; sample recurring packet diagnostics.
        val key = when {
            message.startsWith("AirPlay iAP tunnel package") -> "iap-package"
            message.startsWith("airplay control rx") -> "control-rx"
            message.startsWith("airplay control tx") -> "control-tx"
            message.startsWith("airplay event rx") -> "event-rx"
            message.startsWith("airplay event tx") -> "event-tx"
            else -> null
        }
        if (key != null) {
            val now = System.nanoTime() / 1_000_000L
            synchronized(traceTimes) {
                val previous = traceTimes[key]
                if (previous != null && now - previous < 1_000L) return
                traceTimes[key] = now
            }
        }
        try {
            listener.onDebugLog("TRACE $message")
        } catch (error: Exception) {
            Log.w(TAG, "trace log callback failed", error)
        }
    }

    private fun handleSetup(request: RtspMessage.Request): RtspMessage.Response {
        val dict = try {
            asMap(BplistCodec.decode(request.body)) ?: return RtspMessage.Response(status = 400)
        } catch (error: Exception) {
            Log.e(TAG, "airplay SETUP plist decode failed body=${request.body.size}", error)
            return RtspMessage.Response(status = 400)
        }
        debugLog("airplay SETUP keys=${dict.keys.sorted()}")
        val streams = dict["streams"] as? List<*>
        if (streams != null) {
            val responseStreams = handleStreams(streams)
            debugLog("airplay SETUP response streams=$responseStreams")
            val body = BplistCodec.encode(linkedMapOf("streams" to responseStreams))
            trace("airplay SETUP response bytes=${body.size}")
            return RtspMessage.Response(headers = mapOf("Content-Type" to PLIST_CONTENT_TYPE), body = body)
        }

        val name = string(dict["name"])
        val deviceId = string(dict["deviceID"])
        val wifiMac = string(dict["macAddress"]).lowercase()
        val model = string(dict["model"])
        if (deviceId.isNotEmpty()) deviceBtMac = deviceId
        if (name.isNotEmpty() || deviceId.isNotEmpty() || wifiMac.isNotEmpty()) {
            listener.onDeviceInfo(this, AirPlayDeviceInfo(name, deviceId, wifiMac, model))
        }

        val peerTimingPort = long(dict["timingPort"])?.toInt() ?: 0
        val response = linkedMapOf<String, Any?>(
            "timingPort" to openTiming(peerTimingPort),
            "eventPort" to openEvent(),
        )
        if (dict["keepAliveLowPower"] == true || dict["keepAliveLowPower"] == 1L) {
            response["keepAlivePort"] = openKeepAlive()
        }
        val features = mutableListOf<String>()
        if (config.hevc) features.add("hevc")
        features.add("iAPChannel")
        features.add("viewAreas")
        if (config.cluster != null) features.add("altScreen")
        response["enabledFeatures"] = features
        return RtspMessage.Response(
            headers = mapOf("Content-Type" to PLIST_CONTENT_TYPE),
            body = BplistCodec.encode(response),
        )
    }

    // ===== 仪表副屏投屏：命令与状态（移植自上游 DiPlay）=====

    /**
     * 让 iPhone 在仪表屏上画 CarPlay 的仪表 UI，或停止绘制。
     *
     * 做法：先 `showUI`（带屏 UUID 与 URL），再 `forceKeyFrame` 逼一帧出来。
     * `stopUI` 则只让手机别再画。**两种情况下屏流本身都保持建立**。
     */
    fun setClusterUiShown(shown: Boolean): Boolean {
        synchronized(clusterCommandLock) {
            if (closed.get() || clusterStream <= 0) return false
            val content = synchronized(clusterContentLock) { clusterContent } ?: return false
            if (!shown) {
                val sent = sendCommand(
                    mapOf(
                        "type" to "stopUI",
                        "params" to mapOf("uuid" to AirPlayInfoPlist.ALT_UUID),
                    ),
                )
                return synchronized(clusterContentLock) {
                    val current = clusterContent ?: return false
                    if (closed.get() || current.stream != content.stream) {
                        // 命令在途时屏可能已经重 SETUP；结果未知，只能把 displayed 清掉。
                        if (sent) clusterContent = current.copy(displayed = null, shown = false, token = Any())
                        return false
                    }
                    if (sent) clusterContent = current.copy(shown = false)
                    sent
                }
            }
            return showClusterUrl(content, content.requested ?: return false)
        }
    }

    /** 当前这路屏上「确实已投」的内容 URL；没有则 null。 */
    fun clusterUrl(): String? = clusterContentRoute()?.second

    /**
     * 一次不可变快照，同时带上内容与代次，供上层做一致性判断而不必加锁。
     */
    internal fun clusterContentRoute(): Triple<Int, String?, Any>? {
        val content = clusterContent ?: return null
        if (closed.get() || content.stream != clusterStream) return null
        return Triple(content.stream, content.displayed, content.token)
    }

    /** 通知 iPhone 切换主屏（110）或副屏（111）的预设 viewArea 索引（已实测 RTSP/1.0 200）。 */
    fun setDisplayViewArea(isAlt: Boolean, viewAreaIndex: Int, requestKeyFrame: Boolean = true): Boolean {
        if (closed.get()) return false
        if (isAlt && clusterStream <= 0) return false
        val uuid = if (isAlt) AirPlayInfoPlist.ALT_UUID else AirPlayInfoPlist.MAIN_UUID
        val display = if (isAlt) config.cluster else config.main
        val count = display?.viewAreas?.size?.coerceAtLeast(1) ?: 1
        val allIndices = (0 until count).toList()
        val payload = linkedMapOf<String, Any?>(
            "type" to "updateViewArea",
            "params" to linkedMapOf(
                "uuid" to uuid,
                "viewAreaIndex" to viewAreaIndex,
                "adjacentViewAreas" to allIndices,
                "animationDurationMillis" to 0,
            ),
        )
        val status = sendCommandAwaitStatus(payload)
        Log.i(TAG, "airplay tx updateViewArea isAlt=$isAlt uuid=$uuid viewAreaIndex=$viewAreaIndex status=$status")
        if (status == 200) {
            if (requestKeyFrame) {
                sendCommand(mapOf("type" to "forceKeyFrame", "params" to mapOf("uuid" to uuid)))
            }
            return true
        }
        return false
    }

    /** 通知 iPhone 显示或隐藏主屏（110）UI，不断开会话。 */
    fun setMainUiShown(shown: Boolean, requestKeyFrame: Boolean = true): Boolean {
        if (closed.get()) return false
        val uuid = AirPlayInfoPlist.MAIN_UUID
        return if (!shown) {
            sendCommand(mapOf("type" to "stopUI", "params" to mapOf("uuid" to uuid)))
        } else {
            val uiSent = sendCommand(mapOf("type" to "showUI", "params" to mapOf("uuid" to uuid)))
            if (uiSent && requestKeyFrame && !closed.get()) {
                sendCommand(mapOf("type" to "forceKeyFrame", "params" to mapOf("uuid" to uuid)))
            }
            uiSent
        }
    }

    /**
     * 切换仪表显示的内容（地图 / 转向卡 / 整仪表），**不需要重连**。
     *
     * @param send false 表示屏当前是隐藏的，只记住选择、等下次 showUI 再发。
     */
    fun setClusterUrl(url: String, send: Boolean): Boolean {
        return synchronized(clusterCommandLock) {
            val content = synchronized(clusterContentLock) {
                val current = clusterContent ?: return false
                if (closed.get() || current.stream != clusterStream || config.cluster == null) return false
                requestedClusterUrl = url
                current.copy(requested = url).also { clusterContent = it }
            }
            if (!send) true else showClusterUrl(content, url)
        }
    }

    /** 供上层在新 iPhone 接入时恢复上次选定的内容（此时屏可能还没 SETUP 完）。 */
    internal fun restoreClusterUrl(url: String, send: Boolean): Boolean = synchronized(clusterCommandLock) {
        val content = synchronized(clusterContentLock) {
            if (closed.get() || config.cluster == null) return false
            requestedClusterUrl = url
            clusterContent?.copy(requested = url)?.also { clusterContent = it }
        }
        if (content == null || !send || (content.shown && content.displayed == url)) true
        else showClusterUrl(content, url)
    }

    /** 真正把 URL 推给 iPhone：showUI + forceKeyFrame。 */
    private fun showClusterUrl(content: ClusterContent, url: String): Boolean {
        if (closed.get() || clusterStream != content.stream) return false
        val uuid = AirPlayInfoPlist.ALT_UUID
        val uiSent = sendCommand(
            mapOf("type" to "showUI", "params" to mapOf("uuid" to uuid, "url" to url)),
        )
        val sent = uiSent && clusterStream == content.stream && !closed.get() &&
            sendCommand(mapOf("type" to "forceKeyFrame", "params" to mapOf("uuid" to uuid)))
        return synchronized(clusterContentLock) {
            val current = clusterContent ?: return false
            if (closed.get() || current.stream != content.stream || clusterStream != content.stream) {
                if (uiSent) clusterContent = current.copy(displayed = null, token = Any())
                return false
            }
            if (uiSent) {
                clusterContent = current.copy(
                    displayed = if (sent) url else null,
                    shown = true,
                    token = Any(),
                )
            }
            sent
        }
    }

    /** 仪表屏流建立时调用：登记代次，内容先用 initialUrl。 */
    private fun beginClusterContent() = synchronized(clusterContentLock) {
        val stream = ++clusterStreamSetups
        val initial = config.cluster?.initialUrl
        clusterContent = ClusterContent(stream, requestedClusterUrl, initial)
        clusterStream = stream
    }

    /** 仪表屏流消失时调用：清空状态，此后投屏命令一律拒绝。 */
    private fun clearClusterContent() = synchronized(clusterContentLock) {
        clusterStream = 0
        clusterContent = null
    }

    /**
     * 重 SETUP 后 iPhone 会回到 initialUrl。等 SETUP 被应答后再把用户选定的内容重新推上去，
     * 且**不谎称它已经投上了**（displayed 只在命令成功后才写）。
     */
    private fun reapplyClusterContent() {
        synchronized(clusterCommandLock) {
            val content = clusterContent ?: return
            val requested = content.requested ?: return
            if (content.shown && requested != content.displayed) showClusterUrl(content, requested)
        }
    }

    /**
     * 缩放仪表地图一步（车机侧缩放控件走的就是这条）。
     *
     * 实测（Apple Maps）：zoomDirection 0 = 放大，1 = 缩小。仅在屏流建立时发送。
     */
    fun changeMapZoomLevel(zoomIn: Boolean): Boolean = clusterStream > 0 && sendCommand(
        linkedMapOf(
            "type" to "changeMapZoomLevel",
            "params" to linkedMapOf(
                "uuid" to AirPlayInfoPlist.ALT_UUID,
                "zoomDirection" to if (zoomIn) ZOOM_DIRECTION_IN else ZOOM_DIRECTION_OUT,
            ),
        ),
    )

    /**
     * 让 iPhone 为**仪表副屏**（流类型 111）重发一个 I 帧。
     *
     * 供车机侧「窗口已建但仍无首帧」时主动催帧用（跨模块调用，故为 public）。
     * 命令必须带 `ALT_UUID` —— 不带 uuid 的 forceKeyFrame 只作用于主屏，
     * 在仪表这条流上会静默无效（1.1.0 现场即为 `sent=false`）。
     * 屏流未建立时直接返回 false，不打扰主屏。
     */
    fun requestClusterKeyFrame(): Boolean =
        clusterStream > 0 && sendCommand(altScreenKeyFrameCommand())

    private fun handleStreams(streams: List<*>): List<Any?> {
        val result = arrayListOf<Any?>()
        for (entry in streams) {
            val stream = asMap(entry) ?: continue
            val type = long(stream["type"])?.toInt() ?: continue
            debugLog("airplay SETUP stream type=$type payload=$stream")
            when (type) {
                STREAM_TYPE_MAIN_SCREEN, STREAM_TYPE_ALT_SCREEN -> {
                    val port = media.onScreen(this, type, stream)
                    debugLog("airplay screen stream type=$type dataPort=${port ?: "rejected"}")
                    if (port != null) {
                        activeStreams.add(type)
                        // 仪表屏流建立：登记投屏代次（上游 DiPlay 的做法）。
                        if (type == STREAM_TYPE_ALT_SCREEN) beginClusterContent()
                        result.add(linkedMapOf("type" to type, "dataPort" to port))
                    }
                }
                STREAM_TYPE_MAIN_AUDIO, STREAM_TYPE_ALT_AUDIO, STREAM_TYPE_MAIN_HIGH_AUDIO -> {
                    val streamResponse = media.onAudio(this, type, stream)
                    debugLog(
                        "airplay audio stream type=$type accepted=${streamResponse != null} " +
                            "dataPort=${streamResponse?.get("dataPort") ?: "none"} " +
                            "controlPort=${streamResponse?.get("controlPort") ?: "none"}",
                    )
                    if (streamResponse != null) {
                        activeStreams.add(type)
                        result.add(streamResponse)
                    }
                }
                STREAM_TYPE_DATA -> {
                    val streamResponse = media.onDataStream(this, stream)
                    debugLog(
                        "airplay data stream type=$type accepted=${streamResponse != null} " +
                            "dataPort=${streamResponse?.get("dataPort") ?: "none"}",
                    )
                    if (streamResponse != null) {
                        activeStreams.add(type)
                        result.add(streamResponse)
                    }
                }
                else -> debugLog("airplay unsupported stream type=$type")
            }
        }
        return result
    }

    private fun handleCommand(request: RtspMessage.Request): RtspMessage.Response {
        val body = try {
            asMap(BplistCodec.decode(request.body)) ?: emptyMap()
        } catch (_: Exception) {
            emptyMap<String, Any?>()
        }
        val type = string(body["type"])
        val params = asMap(body["params"]) ?: emptyMap()
        debugLog("airplay command type=$type keys=${params.keys.sorted()}")
        if (type == "modesChanged") {
            val resources = (params["resources"] as? List<*>)
                ?.mapNotNull(::asMap)
                ?.sortedBy { long(it["resourceID"]) ?: Long.MAX_VALUE }
                ?.joinToString { resource ->
                    "id=${long(resource["resourceID"])} owner=${long(resource["entity"])} " +
                        "permanent=${long(resource["permanentEntity"])}"
                }
            debugLog("airplay modesChanged resources=${resources ?: "missing"}")
        }
        if (type == "requestUI") listener.onHostUiRequested(this)
        listener.onCommand(this, type, params)
        return RtspMessage.Response(status = 200)
    }

    private fun handleTeardown(request: RtspMessage.Request): RtspMessage.Response {
        var decodedBody: Any? = null
        val types = try {
            val decoded = BplistCodec.decode(request.body)
            decodedBody = decoded
            val dict = asMap(decoded)
            (dict?.get("streams") as? List<*>)
                ?.mapNotNull { entry -> long(asMap(entry)?.get("type"))?.toInt() }
                ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        debugLog(
            "airplay TEARDOWN types=$types activeBefore=$activeStreams " +
                "body=${request.body.size} bytes payload=$decodedBody",
        )
        trace("airplay TEARDOWN raw${request.body.size}Hex=${request.body.toHex()}")

        if (types.isEmpty()) {
            activeStreams.toList().forEach { media.onTeardown(this, it) }
            activeStreams.clear()
        } else {
            types.forEach { type -> if (activeStreams.remove(type)) media.onTeardown(this, type) }
        }
        return RtspMessage.Response(status = 200)
    }

    private fun openTiming(peerPort: Int): Int {
        val port = ntp.listen()
        if (peerPort > 0) peerAddress?.let { ntp.start(it, peerPort) }
        return port
    }

    private fun openKeepAlive(): Int {
        val socket = DatagramSocket(null)
        socket.reuseAddress = true
        socket.bind(InetSocketAddress(InetAddress.getByName("::"), 0))
        keepAliveSocket = socket
        keepAliveThread = Thread({ runKeepAlive(socket) }, "airplay-keepalive").apply {
            isDaemon = true
            start()
        }
        return socket.localPort
    }

    private fun runKeepAlive(socket: DatagramSocket) {
        val buffer = ByteArray(512)
        while (!closed.get()) {
            try {
                socket.receive(DatagramPacket(buffer, buffer.size))
            } catch (_: Exception) {
                if (closed.get()) return
            }
        }
    }

    private fun openEvent(): Int {
        val server = ServerSocket(0, 50, InetAddress.getByName("::"))
        eventServer = server
        spawnEvent("airplay-event-accept") { acceptEvent(server) }
        return server.localPort
    }

    private fun teardown() {
        ntp.close()
        safeClose(keepAliveSocket)
        keepAliveSocket = null
        keepAliveThread?.interrupt()
        keepAliveThread = null
        safeClose(eventServer)
        eventServer = null
        safeClose(eventSocket)
        eventSocket = null
        eventCipher = null
        failPendingEventResponses()
        eventThreads.forEach { it.interrupt() }
        eventThreads.clear()
    }

    private fun acceptEvent(server: ServerSocket) {
        try {
            val socket = server.accept()
            socket.setSoLinger(true, 0)
            debugLog("airplay event connection accepted from ${socket.remoteSocketAddress}")
            eventSocket = socket
            val shared = pairVerify.shared
            if (shared == null) {
                Log.e(TAG, "airplay event rejected: pair-verify shared secret unavailable")
                safeClose(socket)
                close()
                return
            }
            val writeKey = AirPlayCrypto.hkdfSha512(
                shared,
                "Events-Salt".asciiBytes(),
                "Events-Write-Encryption-Key".asciiBytes(),
                32,
            )
            val readKey = AirPlayCrypto.hkdfSha512(
                shared,
                "Events-Salt".asciiBytes(),
                "Events-Read-Encryption-Key".asciiBytes(),
                32,
            )
            eventCipher = ControlCipher(readKey, writeKey)
            synchronized(eventWriteLock) {
                sendPendingNightModeLocked()
            }
            runEventRead(socket)
        } catch (error: Exception) {
            if (!closed.get()) {
                Log.e(TAG, "airplay event accept failed", error)
                close()
            }
        }
    }

    private fun runEventRead(socket: Socket) {
        try {
            val input = BufferedInputStream(socket.getInputStream())
            val output = BufferedOutputStream(socket.getOutputStream())
            var encrypted = ByteArray(0)
            var plaintext = ByteArray(0)
            val buffer = ByteArray(READ_CHUNK_BYTES)
            while (!closed.get()) {
                val count = input.read(buffer)
                if (count < 0) break
                val cipher = eventCipher ?: break
                encrypted += buffer.copyOf(count)
                val decrypted = try {
                    cipher.decrypt(encrypted)
                } catch (error: Exception) {
                    Log.e(TAG, "airplay event decrypt failed encrypted=${encrypted.size}", error)
                    break
                }
                encrypted = decrypted.rest
                plaintext += decrypted.data
                val parsed = RtspMessage.parseMessages(plaintext)
                plaintext = parsed.rest
                for (message in parsed.messages) {
                    if (message.method.startsWith("RTSP/") || message.method.startsWith("HTTP/")) {
                        val statusCode = message.path.toIntOrNull() ?: -1
                        val waiter = synchronized(eventResponseLock) {
                            if (pendingEventResponses.isNotEmpty()) pendingEventResponses.removeFirst() else null
                        }
                        waiter?.complete(statusCode)
                        val bodyDesc = if (message.body.isEmpty()) {
                            "empty"
                        } else {
                            runCatching { BplistCodec.decode(message.body).toString() }
                                .getOrElse { String(message.body, Charsets.UTF_8).take(160) }
                        }
                        Log.i(
                            TAG,
                            "airplay event rx response ${message.method} ${message.path} " +
                                "cseq=${message.headers["cseq"] ?: "-"} body=$bodyDesc",
                        )
                        continue
                    }
                    debugLog(
                        "airplay event rx ${message.method} ${message.path} cseq=${message.headers["cseq"] ?: "-"} body=${message.body.size}",
                    )
                    val response = RtspMessage.buildResponse(message, RtspMessage.Response(status = 200))
                    trace(
                        "airplay event rx headers=${message.headers} bodyBytes=${message.body.size}",
                    )
                    trace("airplay event tx bytes=${response.size}")
                    synchronized(eventWriteLock) {
                        output.write(cipher.encrypt(response))
                        output.flush()
                    }
                }
            }
        } catch (error: Exception) {
            if (!closed.get()) Log.e(TAG, "airplay event read failed", error)
        } finally {
            debugLog("airplay event connection closed")
            failPendingEventResponses()
            if (eventSocket === socket) eventSocket = null
            eventCipher = null
            safeClose(socket)
            if (!closed.get()) close()
        }
    }

    private fun spawnEvent(name: String, body: () -> Unit) {
        val thread = Thread(body, name).apply { isDaemon = true }
        eventThreads.add(thread)
        thread.start()
    }

    private companion object {
        const val TAG = "xcertplay-usb"
        const val PLIST_CONTENT_TYPE = "application/x-apple-binary-plist"
        const val PAIRING_CONTENT_TYPE = "application/pairing+tlv8"
        const val OCTET_CONTENT_TYPE = "application/octet-stream"

        const val STREAM_TYPE_MAIN_SCREEN = 110
        const val STREAM_TYPE_ALT_SCREEN = 111

        /**
         * 仪表地图缩放方向。
         *
         * 上游在 Apple Maps 上实测：0 = 放大，1 = 缩小。
         */
        const val ZOOM_DIRECTION_IN = 0
        const val ZOOM_DIRECTION_OUT = 1
        const val STREAM_TYPE_MAIN_AUDIO = 100
        const val STREAM_TYPE_ALT_AUDIO = 101
        const val STREAM_TYPE_MAIN_HIGH_AUDIO = 102
        const val STREAM_TYPE_DATA = 130

        const val READ_CHUNK_BYTES = 16 * 1024
        const val EVENT_READY_POLL_MILLIS = 25L
        const val NANOS_PER_MILLISECOND = 1_000_000L
    }
}

internal fun safeClose(closeable: Closeable?) {
    try {
        closeable?.close()
    } catch (_: Exception) {
        // Best-effort close.
    }
}

private fun ByteArray.toHex(): String = buildString {
    // Diagnostic preview only: never allocate/format an entire protocol payload.
    val digits = "0123456789abcdef"
    for (index in 0 until minOf(size, 64)) {
        val value = this@toHex[index].toInt() and 0xff
        append(digits[value ushr 4])
        append(digits[value and 15])
    }
    if (size > 64) append("...($size bytes)")
}

private fun asMap(value: Any?): Map<String, Any?>? {
    val map = value as? Map<*, *> ?: return null
    val result = LinkedHashMap<String, Any?>(map.size)
    for ((key, entry) in map) result[key.toString()] = entry
    return result
}

private fun string(value: Any?): String = value as? String ?: ""

private fun long(value: Any?): Long? = (value as? Number)?.toLong()
