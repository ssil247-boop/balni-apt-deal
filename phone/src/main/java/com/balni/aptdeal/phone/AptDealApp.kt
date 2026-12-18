package com.balni.aptdeal.phone

import android.app.Application
import android.util.Log

/**
 * v1.15 — 예상치 못한 크래시를 다음 실행에서 확인할 수 있게 마지막 예외를 Prefs 에 남긴다.
 *
 *  · 기본 예외 처리기를 가로채 요약을 `Prefs.recordCrash` 로 **commit** 한 뒤
 *    원래 처리기로 다시 넘긴다 (크래시 동작 자체는 그대로 둔다).
 *  · 다음에 `MainActivity` 가 열리면 이 기록을 한 번 보여 준다.
 */
class AptDealApp : Application() {

    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val summary = CrashRecorder.summarize(thread?.name, error, System.currentTimeMillis())
                Prefs(this).recordCrash(summary, System.currentTimeMillis())
                Log.e(TAG, "치명 오류 기록됨: $summary")
            } catch (_: Exception) {
                // 기록 실패가 원래 크래시를 막지 않게 한다
            }
            previous?.uncaughtException(thread, error)
        }
    }

    companion object {
        private const val TAG = "AptDealApp"
    }
}
