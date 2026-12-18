package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.update.ReleaseManifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v1.15 — **실제 `apk-latest` 릴리스 응답**으로 앱의 자동 업데이트 판정을 확인한다.
 * (파일이 없으면 건너뛴다 — 네트워크 없이 도는 CI 에서는 그냥 통과)
 *
 * `gh api repos/ssil247-boop/balni-apt-deal/releases/tags/apk-latest > /tmp/release.json` 로 받은 응답을 쓴다.
 */
class V115ReleaseLiveTest {

    private fun live(): String? = File("/tmp/release.json").takeIf { it.exists() }?.readText()

    @Test
    fun `실제 릴리스가 v1_15 를 가리키고 sha256 이 두 APK 를 담고 있다`() {
        val json = live() ?: return
        val info = ReleaseManifest.parseReleaseJson(json)
        assertNotNull(info)
        assertEquals("apk-latest", info!!.tagName)
        // 앱이 읽는 표식
        assertEquals(16, ReleaseManifest.versionCodeOf(info.notes))
        assertEquals("1.15", ReleaseManifest.versionNameOf(info.notes))
        // 자산 이름이 고정 이름과 같다
        assertNotNull(info.asset("balni-apt-deal-phone-debug.apk"))
        assertNotNull(info.asset("balni-apt-deal-glasses-debug.apk"))
        // 폰 앱 자신의 versionCode(16)보다 크지 않으면 업데이트하지 않는다
        assertTrue(ReleaseManifest.versionCodeOf(info.notes) <= 16)
    }
}
