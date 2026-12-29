package com.dbtool.carplay.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat

/**
 * Quiet background foreground service used on boot to establish CarPlay without bringing
 * MainActivity to the foreground.
 */
class AutoConnectService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var startAttempts = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startAttempts = 0
        tryStartSession()
        return START_STICKY
    }

    private fun tryStartSession() {
        val controller = CarPlayApplication.controllerOrNull()
        if (controller != null) {
            Log.i(TAG, "后台静默建连：调用 startSession()，不拉起前台 Activity")
            runCatching { controller.startSession() }
                .onFailure { Log.w(TAG, "后台 startSession() 失败", it) }
            return
        }
        if (startAttempts++ < MAX_START_ATTEMPTS) {
            handler.postDelayed(::tryStartSession, RETRY_DELAY_MS)
        } else {
            Log.w(TAG, "后台静默建连放弃：CarAppController 超时未就绪")
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "CarPlay 后台连接",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "开机后在后台自动建立 CarPlay 连接，不打扰当前桌面。"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Apple CarPlay")
            .setContentText("正在后台保持连接")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()

    companion object {
        private const val TAG = "carplay-autoconnect"
        private const val CHANNEL_ID = "carplay_background_connect"
        private const val NOTIFICATION_ID = 20261229
        private const val RETRY_DELAY_MS = 500L
        private const val MAX_START_ATTEMPTS = 20

        fun intent(context: Context): Intent =
            Intent(context, AutoConnectService::class.java)
    }
}
