package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.update.ReleaseInfo
import com.balni.aptdeal.shared.update.UpdatePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.2 — 「업데이트 확인 · 자동 펌업」 판단 규칙 검사.
 * 폰 상태 문구, 새 버전 배너, 안경 자동 펌업(연결 시·버전 비교·중복 방지)을 확인한다.
 */
class UpdatePolicyTest {

    private fun release(code: Int, name: String = "1.2") =
        ReleaseInfo(tagName = "apk-latest", versionCode = code, versionName = name)

    @Test
    fun `최신 버전이면 최신 문구`() {
        assertEquals(
            "최신 버전 사용 중 (v1.2)",
            UpdatePolicy.phoneStatusText(3, "1.2", release(3))
        )
        // 릴리스가 더 낮아도 최신으로 본다
        assertEquals(
            "최신 버전 사용 중 (v1.2)",
            UpdatePolicy.phoneStatusText(3, "1.2", release(2, "1.1"))
        )
    }

    @Test
    fun `새 버전이면 지금 업데이트 문구`() {
        assertEquals(
            "새 버전 있음 (v1.3) → 지금 업데이트",
            UpdatePolicy.phoneStatusText(3, "1.2", release(4, "1.3"))
        )
    }

    @Test
    fun `확인하지 못했으면 그 사실을 알린다`() {
        assertEquals(
            "업데이트 정보를 확인하지 못했습니다",
            UpdatePolicy.phoneStatusText(3, "1.2", null)
        )
        assertEquals(
            "업데이트 정보를 확인하지 못했습니다",
            UpdatePolicy.phoneStatusText(3, "1.2", release(0, ""))
        )
    }

    @Test
    fun `새 버전이 있을 때만 배너가 보인다`() {
        assertEquals("새 버전 v1.3 있음 · 지금 업데이트", UpdatePolicy.bannerText(3, release(4, "1.3")))
        assertEquals("", UpdatePolicy.bannerText(3, release(3)))
        assertEquals("", UpdatePolicy.bannerText(3, null))
    }

    @Test
    fun `새 버전 판단은 versionCode 로만 한다`() {
        assertTrue(UpdatePolicy.isNewer(4, 3))
        assertFalse(UpdatePolicy.isNewer(3, 3))
        assertFalse(UpdatePolicy.isNewer(null, 3))
        assertFalse(UpdatePolicy.isNewer(0, 3))
    }

    @Test
    fun `연결 시 자동 펌업은 안경 버전이 낮을 때만 한다`() {
        assertTrue(
            UpdatePolicy.shouldPushGlasses(
                glassesVersionCode = 2,
                remoteVersionCode = 3,
                autoPushEnabled = true,
                glassesConnected = true,
                alreadyPushedVersionCode = 0
            )
        )
        assertFalse(
            UpdatePolicy.shouldPushGlasses(
                glassesVersionCode = 3,
                remoteVersionCode = 3,
                autoPushEnabled = true,
                glassesConnected = true,
                alreadyPushedVersionCode = 0
            )
        )
        // 안경이 이미 더 새 버전이면 밀지 않는다
        assertFalse(
            UpdatePolicy.shouldPushGlasses(
                glassesVersionCode = 4,
                remoteVersionCode = 3,
                autoPushEnabled = true,
                glassesConnected = true,
                alreadyPushedVersionCode = 0
            )
        )
    }

    @Test
    fun `자동 펌업이 꺼져 있거나 안경이 연결되지 않았거나 원격을 모르면 밀지 않는다`() {
        val base = { auto: Boolean, connected: Boolean, remote: Int? ->
            UpdatePolicy.shouldPushGlasses(2, remote, auto, connected, 0)
        }
        assertFalse(base(false, true, 3))
        assertFalse(base(true, false, 3))
        assertFalse(base(true, true, null))
        assertFalse(base(true, true, 0))
    }

    @Test
    fun `같은 버전을 이미 보냈으면 다시 밀지 않는다`() {
        assertFalse(
            UpdatePolicy.shouldPushGlasses(
                glassesVersionCode = 2,
                remoteVersionCode = 3,
                autoPushEnabled = true,
                glassesConnected = true,
                alreadyPushedVersionCode = 3
            )
        )
        // 다음 릴리스가 나오면 다시 밀 수 있다
        assertTrue(
            UpdatePolicy.shouldPushGlasses(
                glassesVersionCode = 3,
                remoteVersionCode = 4,
                autoPushEnabled = true,
                glassesConnected = true,
                alreadyPushedVersionCode = 3
            )
        )
    }

    @Test
    fun `안경이 버전을 알려 주지 않으면 이전 앱으로 보고 한 번은 밀어 본다`() {
        assertTrue(
            UpdatePolicy.shouldPushGlasses(
                glassesVersionCode = UpdatePolicy.UNKNOWN_VERSION_CODE,
                remoteVersionCode = 3,
                autoPushEnabled = true,
                glassesConnected = true,
                alreadyPushedVersionCode = 0
            )
        )
        // 한 번 보낸 뒤에는 반복하지 않는다
        assertFalse(
            UpdatePolicy.shouldPushGlasses(
                glassesVersionCode = UpdatePolicy.UNKNOWN_VERSION_CODE,
                remoteVersionCode = 3,
                autoPushEnabled = true,
                glassesConnected = true,
                alreadyPushedVersionCode = 3
            )
        )
    }

    @Test
    fun `전송 진행률 문구는 퍼센트로 보여 준다`() {
        assertEquals("안경 전송 중 0%...", UpdatePolicy.transferProgressText(0, 2437))
        assertEquals("안경 전송 중 45%...", UpdatePolicy.transferProgressText(1097, 2437))
        assertEquals("안경 전송 중 100%...", UpdatePolicy.transferProgressText(2437, 2437))
        assertEquals("새 버전 내려받는 중 50%...", UpdatePolicy.downloadProgressText(50, 100))
    }

    @Test
    fun `안경 버전 표기`() {
        assertEquals("안경 v1.2", UpdatePolicy.glassesVersionText(3, "1.2"))
        assertEquals("안경 v3", UpdatePolicy.glassesVersionText(3, ""))
        assertEquals("안경 버전 미확인", UpdatePolicy.glassesVersionText(-1, ""))
        assertEquals("안경 버전 미확인", UpdatePolicy.glassesVersionText(null, ""))
    }
}
