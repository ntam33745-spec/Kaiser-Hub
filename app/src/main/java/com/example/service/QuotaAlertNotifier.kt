package com.example.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

/**
 * Posts local notifications when the currently active Gemini project nears its limit (>=80%)
 * or is exhausted (100% / HTTP 429) so the operator can manually switch projects in Quota Dashboard.
 * Never switches or rotates keys automatically.
 */
object QuotaAlertNotifier {
    private const val CHANNEL_ID = "amen_quota_alerts"
    private const val NOTIFICATION_ID_WARNING = 8101
    private const val NOTIFICATION_ID_EXHAUSTED = 8102

    fun notifyNearLimit(context: Context, projectLabel: String, detail: String) {
        post(
            context = context,
            id = NOTIFICATION_ID_WARNING,
            title = "Project sắp hết hạn mức: $projectLabel",
            body = "$detail • Mở Quota Dashboard để đổi project thủ công.",
        )
    }

    fun notifyExhausted(context: Context, projectLabel: String, detail: String) {
        post(
            context = context,
            id = NOTIFICATION_ID_EXHAUSTED,
            title = "Project đã hết quota/lỗi giới hạn: $projectLabel",
            body = "$detail • Bấm để mở app và chuyển sang API key khác thủ công.",
        )
    }

    private fun post(context: Context, id: Int, title: String, body: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureChannel(context)
        val openIntent = PendingIntent.getActivity(
            context,
            id,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_amen)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(id, notification)
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Cảnh báo hạn mức API",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = "Thông báo khi API key Gemini đang dùng sắp hết hoặc đã hết quota để đổi thủ công."
                }
                nm.createNotificationChannel(channel)
            }
        }
    }
}
