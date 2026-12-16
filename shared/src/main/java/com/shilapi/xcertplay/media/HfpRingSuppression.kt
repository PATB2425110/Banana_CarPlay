package com.shilapi.xcertplay.media

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.util.Log

/**
 * 防双铃声检测：判断车机原厂蓝牙电话（HFP Client）或系统铃声是否正在响铃/通话。
 *
 * 背景：CX11 / OneOS 车机在原厂蓝牙电话振铃时走车机专有声道，标准 Android
 * `AudioManager.isBluetoothScoOn` / `mode` 可能仍为 `false` / `MODE_NORMAL`，
 * 因此需要综合三路信号：
 * 1. `AudioManager`（SCO / `MODE_IN_CALL` / `MODE_RINGTONE` / `MODE_IN_COMMUNICATION`）；
 * 2. 车机 HFP Client（`BluetoothProfile.HEADSET_CLIENT = 16`）的广播与实时通话/音频状态；
 * 3. 起播前检查 `AudioManager.activePlaybackConfigurations` 是否已有外部铃声/通话流在播。
 */
internal object HfpRingSuppression {
    private const val TAG = "xcertplay-usb"

    /** `android.bluetooth.BluetoothProfile.HEADSET_CLIENT`（Android Automotive / OneOS 车机 HFP 客户端）。 */
    private const val PROFILE_HEADSET_CLIENT = 16
    private const val ACTION_CALL_CHANGED = "android.bluetooth.headsetclient.profile.action.CALL_CHANGED"
    private const val ACTION_AUDIO_STATE_CHANGED = "android.bluetooth.headsetclient.profile.action.AUDIO_STATE_CHANGED"
    private const val EXTRA_CALL = "android.bluetooth.headsetclient.extra.CALL"
    private const val EXTRA_STATE = "android.bluetooth.profile.extra.STATE"

    // BluetoothHeadsetClientCall 状态常量：0=ACTIVE, 2=DIALING, 3=ALERTING, 4=INCOMING, 5=WAITING
    private val ACTIVE_CALL_STATES = setOf(0, 2, 3, 4, 5)
    // BluetoothHeadsetClient 音频状态：1=CONNECTING, 2=CONNECTED
    private val ACTIVE_AUDIO_STATES = setOf(1, 2)

    private val ALERT_AUDIO_TYPES = setOf("alert", "ringtone", "ring")

    @Volatile
    private var initialized = false

    @Volatile
    private var headsetClientProxy: BluetoothProfile? = null

    @Volatile
    private var broadcastCallActive = false

    @Volatile
    private var broadcastAudioActive = false

    fun isAlertOrRingtoneType(audioType: String?): Boolean =
        audioType?.lowercase() in ALERT_AUDIO_TYPES

    /** 纯函数判定（供单测与运行态共用），返回命中原因；未命中返回 null。 */
    internal fun suppressionReason(
        isBluetoothScoOn: Boolean,
        audioMode: Int,
        headsetClientCallActive: Boolean,
        headsetClientAudioActive: Boolean,
        externalRingPlaybackActive: Boolean,
    ): String? = when {
        isBluetoothScoOn -> "hfp_sco"
        audioMode == AudioManager.MODE_RINGTONE -> "mode_ringtone"
        audioMode == AudioManager.MODE_IN_CALL -> "mode_in_call"
        audioMode == AudioManager.MODE_IN_COMMUNICATION -> "mode_in_communication"
        headsetClientCallActive -> "hfp_client_call"
        headsetClientAudioActive -> "hfp_client_audio"
        externalRingPlaybackActive -> "external_ring_playback"
        else -> null
    }

    /**
     * 检查当前是否存在外部原厂蓝牙振铃/通话。
     *
     * @param includeActiveRingPlayback 仅在 CarPlay 自身 `AudioTrack` 尚未 `play()` 前传 `true`，
     * 避免把刚起播的自身铃声轨误判为外部铃声。
     */
    fun detectReason(ctx: Context, includeActiveRingPlayback: Boolean): String? {
        ensureInitialized(ctx)
        val audioManager = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val scoOn = runCatching { audioManager?.isBluetoothScoOn == true }.getOrDefault(false)
        val mode = runCatching { audioManager?.mode ?: AudioManager.MODE_NORMAL }.getOrDefault(AudioManager.MODE_NORMAL)

        val (proxyCallActive, proxyAudioActive) = queryHeadsetClientState()
        val externalRing = if (includeActiveRingPlayback && audioManager != null) {
            hasExternalRingOrCallPlayback(audioManager)
        } else {
            false
        }

        return suppressionReason(
            isBluetoothScoOn = scoOn,
            audioMode = mode,
            headsetClientCallActive = broadcastCallActive || proxyCallActive,
            headsetClientAudioActive = broadcastAudioActive || proxyAudioActive,
            externalRingPlaybackActive = externalRing,
        )
    }

    private fun ensureInitialized(ctx: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            initialized = true
            val app = ctx.applicationContext ?: ctx
            runCatching {
                val filter = IntentFilter().apply {
                    addAction(ACTION_CALL_CHANGED)
                    addAction(ACTION_AUDIO_STATE_CHANGED)
                }
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(context: Context?, intent: Intent?) {
                        when (intent?.action) {
                            ACTION_CALL_CHANGED -> {
                                val call = intent.getParcelableExtra<android.os.Parcelable>(EXTRA_CALL)
                                val state = call?.let { invokeIntMethod(it, "getState") }
                                broadcastCallActive = state != null && state in ACTIVE_CALL_STATES
                                Log.i(TAG, "hfp_client call state=$state active=$broadcastCallActive")
                            }
                            ACTION_AUDIO_STATE_CHANGED -> {
                                val state = intent.getIntExtra(EXTRA_STATE, -1)
                                broadcastAudioActive = state in ACTIVE_AUDIO_STATES
                                Log.i(TAG, "hfp_client audio state=$state active=$broadcastAudioActive")
                            }
                        }
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
                } else {
                    @Suppress("DEPRECATION")
                    app.registerReceiver(receiver, filter)
                }
            }.onFailure { Log.w(TAG, "hfp_client receiver register skipped: ${it.javaClass.simpleName}") }

            runCatching {
                val adapter = BluetoothAdapter.getDefaultAdapter() ?: return@runCatching
                val listener = object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                        if (profile == PROFILE_HEADSET_CLIENT) {
                            headsetClientProxy = proxy
                            Log.i(TAG, "hfp_client profile proxy connected")
                        }
                    }

                    override fun onServiceDisconnected(profile: Int) {
                        if (profile == PROFILE_HEADSET_CLIENT) {
                            headsetClientProxy = null
                            broadcastCallActive = false
                            broadcastAudioActive = false
                        }
                    }
                }
                adapter.getProfileProxy(app, listener, PROFILE_HEADSET_CLIENT)
            }.onFailure { Log.w(TAG, "hfp_client proxy obtain skipped: ${it.javaClass.simpleName}") }
        }
    }

    private fun queryHeadsetClientState(): Pair<Boolean, Boolean> {
        val proxy = headsetClientProxy ?: return false to false
        return runCatching {
            val devices = proxy.connectedDevices.orEmpty()
            if (devices.isEmpty()) return@runCatching false to false
            val getCurrentCalls = proxy.javaClass.methods.firstOrNull {
                it.name == "getCurrentCalls" && it.parameterTypes.contentEquals(arrayOf(BluetoothDevice::class.java))
            }
            val getAudioState = proxy.javaClass.methods.firstOrNull {
                it.name == "getAudioState" && it.parameterTypes.contentEquals(arrayOf(BluetoothDevice::class.java))
            }
            var callActive = false
            var audioActive = false
            for (device in devices) {
                val calls = getCurrentCalls?.invoke(proxy, device) as? List<*>
                if (calls != null && calls.any { call ->
                        val state = call?.let { invokeIntMethod(it, "getState") }
                        state != null && state in ACTIVE_CALL_STATES
                    }
                ) {
                    callActive = true
                }
                val audioState = getAudioState?.invoke(proxy, device) as? Int
                if (audioState != null && audioState in ACTIVE_AUDIO_STATES) {
                    audioActive = true
                }
            }
            callActive to audioActive
        }.getOrDefault(false to false)
    }

    private fun hasExternalRingOrCallPlayback(audioManager: AudioManager): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return runCatching {
            audioManager.activePlaybackConfigurations.any { config ->
                val usage = config.audioAttributes?.usage
                usage == AudioAttributes.USAGE_NOTIFICATION_RINGTONE ||
                    usage == AudioAttributes.USAGE_VOICE_COMMUNICATION ||
                    usage == AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING
            }
        }.getOrDefault(false)
    }

    private fun invokeIntMethod(target: Any, methodName: String): Int? =
        runCatching { target.javaClass.getMethod(methodName).invoke(target) as? Int }.getOrNull()
}
