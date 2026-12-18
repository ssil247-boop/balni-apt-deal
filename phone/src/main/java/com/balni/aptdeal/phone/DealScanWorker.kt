package com.balni.aptdeal.phone

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.balni.aptdeal.shared.model.RegionCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * v1.15 — 예약된 매물 스캔을 실행하는 WorkManager 작업.
 *
 *  · 「매물 찾기」가 켜져 있을 때만 돈다 (`Prefs.scanActive`).
 *  · 스캔하는 동안에만 잠깐 dataSync 포그라운드로 승격해(알림 4102) 중간에 끊기지 않게 한다.
 *    끝나면 WorkManager 가 알림을 내리고, 다음 스캔을 다시 예약한다.
 *  · 안경 연결 서비스가 살아 있고 안경이 붙어 있으면 새 급매를 그 서비스의 SPP 로 보낸다.
 */
class DealScanWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val prefs = Prefs(context)
        // 그사이 「매물 찾기 종료」를 눌렀으면 예약도 정리하고 끝낸다
        if (!prefs.scanActive) {
            ScanScheduler.stop(context)
            return Result.success()
        }
        val problem = ScanRunner.validate(prefs)
        if (problem != null) {
            prefs.lastStatus = problem
            DealMonitorService.publishFromWorker(context, problem)
            ScanScheduler.scheduleNext(context, prefs)
            return Result.success()
        }
        val regionsCount = RegionCatalog.resolve(prefs.regionCodes).size
        val progress = ScanRunner.progressMessage(regionsCount, oneShot = false)
        prefs.lastStatus = progress
        DealMonitorService.publishFromWorker(context, progress)
        promoteToForeground(progress)

        val outcome = withContext(Dispatchers.IO) { ScanRunner.run(prefs) }
        DealMonitorService.publishFromWorker(context, outcome.message)
        DealMonitorService.deliverAlertsFromWorker(context, outcome.fresh)
        // 결과와 무관하게 다음 간격의 스캔을 예약한다 (자동 스캔이 꺼져 있으면 예약하지 않음)
        ScanScheduler.scheduleNext(context, prefs)
        Log.i(
            TAG,
            "예약 스캔 완료: ${outcome.message} (새 알림 ${outcome.fresh.size}, 후보 ${outcome.alerts.size}, 호출 ${outcome.apiCalls})"
        )
        return Result.success()
    }

    /** 스캔 중에만 잠깐 포그라운드(dataSync)로 올린다 — 실패해도 작업은 계속 */
    private suspend fun promoteToForeground(text: String) {
        try {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else 0
            ScanNotifications.ensureChannel(applicationContext)
            setForeground(
                ForegroundInfo(
                    ScanNotifications.WORKER_NOTIFICATION_ID,
                    ScanNotifications.buildWorkerNotification(applicationContext, text),
                    type
                )
            )
        } catch (e: Exception) {
            Log.w(TAG, "스캔 작업 포그라운드 승격 실패: ${e.message}")
        }
    }

    companion object {
        private const val TAG = "DealScanWorker"
    }
}
