package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.LocalBotStatus
import com.example.data.remote.TelegramLocalBotEngine

/**
 * Compliant dataSync foreground service keeping the on-device Telegram Long Polling bot alive
 * while the user switches to the Telegram app on the same phone.
 */
class TelegramBotService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                TelegramLocalBotEngine.stop()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START, null -> {
                val initial = buildNotification(TelegramLocalBotEngine.status.value)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        initial,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                    )
                } else {
                    startForeground(NOTIFICATION_ID, initial)
                }
                TelegramLocalBotEngine.start(applicationContext) { updated ->
                    updateNotification(updated)
                    if (!updated.isRunning) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+ dataSync FGS runtime limit handler
        TelegramLocalBotEngine.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        TelegramLocalBotEngine.stop()
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Kaiser-Hub Telegram Bot",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Chạy AI Telegram Bot trực tiếp trên thiết bị."
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun updateNotification(status: LocalBotStatus) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(status))
    }

    private fun buildNotification(status: LocalBotStatus): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, TelegramBotService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = if (status.botUsername.isNotBlank()) {
            "Kaiser-Hub (@${status.botUsername})"
        } else {
            "Kaiser-Hub Telegram Bot"
        }
        val text = "${status.statusText} • ${status.messagesHandled} tin đã xử lý"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_amen)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "Dừng", stopIntent)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "amen_telegram_bot"
        const val NOTIFICATION_ID = 7042
        const val ACTION_START = "com.example.action.START_TG_BOT"
        const val ACTION_STOP = "com.example.action.STOP_TG_BOT"

        fun start(context: Context) {
            val intent = Intent(context, TelegramBotService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, TelegramBotService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
