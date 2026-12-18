package com.balni.aptdeal.phone

import android.content.Context
import android.util.Log
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * v1.15 — 주기 스캔 예약을 WorkManager 에 맡긴다.
 *
 * 예전에는 `DealMonitorService` 가 START_STICKY + 15초 티커로 항상 살아 있으며
 * `dataSync` 포그라운드를 계속 붙잡고 있었다. Android 15+ 의 dataSync 6시간 한도를
 * 다 쓰면 시스템이 서비스를 강제 종료(크래시)시켰다 — 「시간 경과 후 꺼짐」.
 *
 * 이제 「매물 찾기」는 **다음 스캔 시각에 한 번 도는 OneTimeWorkRequest** 로 예약하고,
 * 그 작업([DealScanWorker])이 끝나면 다음 작업을 다시 예약한다 (체인).
 * 대기 중에는 서비스도 포그라운드도 잡지 않는다.
 */
object ScanScheduler {

    private const val TAG = "ScanScheduler"

    /** 예약·취소를 한 묶음으로 다루는 태그 */
    const val TAG_SCAN = "balni_apt_deal_scan"

    /** 「매물 찾기 시작」 — 예약을 비우고 첫 스캔(3초 뒤)을 넣는다 */
    fun start(context: Context, prefs: Prefs) {
        cancel(context)
        if (!prefs.scanActive) return
        enqueue(context, ScanSchedule.firstScanDelayMs())
    }

    /**
     * 스캔 작업이 끝난 뒤 — 다음 간격 뒤의 스캔을 예약 (자동 스캔이 꺼져 있으면 예약하지 않음).
     *
     * v1.15 — 결과(성공·실패·설정 미비)와 무관하게 **항상 간격만큼 뒤**에 다시 잡는다.
     * 마지막 스캔 시각으로 계산하면 실패가 이어질 때 10초 재시도 루프가 되므로 쓰지 않는다.
     */
    fun scheduleNext(context: Context, prefs: Prefs) {
        if (!prefs.scanActive) return
        val delay = ScanSchedule.delayAfterRun(prefs.intervalDays)
        if (delay < 0L) return
        enqueue(context, delay)
    }

    /** 스캔 간격을 바꿨을 때 — 예약을 비우고 새 간격으로 다시 잡는다 */
    fun reschedule(context: Context, prefs: Prefs) {
        cancel(context)
        scheduleNext(context, prefs)
    }

    /** v1.15 — 포그라운드 타임아웃으로 서비스를 내릴 때: 주기 스캔 예약은 끊기지 않게 다시 잡는다 */
    fun rescheduleAfterTimeout(context: Context, prefs: Prefs, nowMs: Long = System.currentTimeMillis()) {
        cancel(context)
        if (!prefs.scanActive) return
        val delay = ScanSchedule.nextScanDelayMs(nowMs, prefs.lastScanAt, prefs.intervalDays)
        if (delay < 0L) return
        enqueue(context, delay)
    }

    /** 「매물 찾기 종료」 — 예약된 스캔 작업을 모두 취소한다 */
    fun stop(context: Context) {
        cancel(context)
    }

    private fun enqueue(context: Context, delayMs: Long) {
        try {
            val request = OneTimeWorkRequestBuilder<DealScanWorker>()
                .setInitialDelay(delayMs.coerceAtLeast(0L), TimeUnit.MILLISECONDS)
                .addTag(TAG_SCAN)
                .build()
            WorkManager.getInstance(context).enqueue(request)
            Log.i(TAG, "스캔 작업 예약 — ${delayMs / 1000}초 뒤")
        } catch (e: Exception) {
            Log.w(TAG, "스캔 작업 예약 실패: ${e.message}")
        }
    }

    private fun cancel(context: Context) {
        try {
            WorkManager.getInstance(context).cancelAllWorkByTag(TAG_SCAN)
        } catch (e: Exception) {
            Log.w(TAG, "스캔 작업 취소 실패: ${e.message}")
        }
    }
}
