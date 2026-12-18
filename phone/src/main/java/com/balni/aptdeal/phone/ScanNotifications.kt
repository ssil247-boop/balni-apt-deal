package com.balni.aptdeal.phone

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat

/**
 * v1.15 — WorkManager 스캔 작업이 「실제 스캔 중」에만 잠깐 띄우는 포그라운드 알림.
 *
 * 서비스 알림([DealMonitorService] 의 4101)과 ID 를 분리해(4102), 작업이 끝나며
 * WM 이 자기 알림을 지워도 「지금 한 번 스캔」 서비스 알림은 남는다.
 */
object ScanNotifications {

    const val CHANNEL_ID = "balni_apt_deal_monitor"
    const val WORKER_NOTIFICATION_ID = 4102

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "부동산 급매 알림",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "실거래가 대비 급매를 찾아 알려 줍니다"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    /** 「매물 찾기」 예약 스캔이 실제로 돌 때만 잠깐 보이는 알림 */
    fun buildWorkerNotification(context: Context, text: String): Notification {
        val pending = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .setContentTitle("Balni 부동산 급매 · 매물 찾는 중")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pending)
            .build()
    }
}
