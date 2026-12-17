package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.update.ReleaseInfo
import com.balni.aptdeal.shared.update.ReleaseManifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.2 — GitHub Release `apk-latest` 응답·`sha256.txt` 파싱 검사.
 * 앱은 이 값으로 「최신 버전 사용 중 / 새 버전 있음」을 판단하고, 내려받은 APK 의 해시를 대조한다.
 */
class ReleaseManifestTest {

    private val releaseJson = """
        {
          "tag_name": "apk-latest",
          "name": "Balni 부동산 급매 v1.2 (테스트 빌드)",
          "published_at": "2026-12-17T05:00:00Z",
          "body": "> [!WARNING]\n> 개인 개발·테스트용\n\n# Balni 부동산 급매 v1.2\n\nVERSION_CODE=3\nVERSION_NAME=1.2\n\n## 내려받기\n",
          "assets": [
            {
              "name": "balni-apt-deal-phone-debug.apk",
              "size": 7484780,
              "updated_at": "2026-12-17T05:01:00Z",
              "browser_download_url": "https://github.com/ssil247-boop/balni-apt-deal/releases/download/apk-latest/balni-apt-deal-phone-debug.apk"
            },
            {
              "name": "balni-apt-deal-glasses-debug.apk",
              "size": 7380814,
              "updated_at": "2026-12-17T05:01:00Z",
              "browser_download_url": "https://github.com/ssil247-boop/balni-apt-deal/releases/download/apk-latest/balni-apt-deal-glasses-debug.apk"
            },
            {
              "name": "sha256.txt",
              "size": 196,
              "updated_at": "2026-12-17T05:01:00Z",
              "browser_download_url": "https://github.com/ssil247-boop/balni-apt-deal/releases/download/apk-latest/sha256.txt"
            }
          ]
        }
    """.trimIndent()

    @Test
    fun `릴리스 JSON 에서 버전과 자산을 읽는다`() {
        val info = ReleaseManifest.parseReleaseJson(releaseJson)
        assertNotNull(info)
        info!!
        assertEquals("apk-latest", info.tagName)
        assertEquals(3, info.versionCode)
        assertEquals("1.2", info.versionName)
        assertEquals("v1.2", info.displayVersion())
        assertEquals(3, info.assets.size)
        assertEquals(7_484_780L, info.phoneApk?.size)
        assertEquals(7_380_814L, info.glassesApk?.size)
        assertEquals("2026-12-17T05:01:00Z", info.glassesApk?.updatedAt)
        assertNotNull(info.sha256Asset)
        assertTrue(info.phoneApk!!.downloadUrl.endsWith("balni-apt-deal-phone-debug.apk"))
    }

    @Test
    fun `자산 이름이 없으면 null 이다`() {
        val info = ReleaseManifest.parseReleaseJson(releaseJson)!!
        assertNull(info.asset("없는파일.apk"))
        assertNull(ReleaseInfo(versionName = "1.2").sha256Asset)
    }

    @Test
    fun `릴리스 노트의 VERSION_CODE 와 VERSION_NAME 을 읽는다`() {
        val notes = "# v1.2\n\nVERSION_CODE = 3\nVERSION_NAME=1.2\n기타 설명"
        assertEquals(3, ReleaseManifest.versionCodeOf(notes))
        assertEquals("1.2", ReleaseManifest.versionNameOf(notes))
    }

    @Test
    fun `VERSION_CODE 가 없으면 0 이고 비교할 수 없다`() {
        assertEquals(0, ReleaseManifest.versionCodeOf("그냥 설명만 있는 릴리스"))
        assertEquals("", ReleaseManifest.versionNameOf("VERSION_NAME 없음"))
    }

    @Test
    fun `GitHub 오류 응답은 릴리스로 보지 않는다`() {
        assertNull(ReleaseManifest.parseReleaseJson("{\"message\":\"Not Found\"}"))
        assertNull(ReleaseManifest.parseReleaseJson("not json"))
    }

    @Test
    fun `sha256 txt 를 파일 이름별로 읽는다`() {
        val text = """
            # Balni 부동산 급매 APK SHA-256
            4A91E7E54D387BF83C44B58B724F88FB31815432D5088A0FEF6A4FC2CF69FFEE  balni-apt-deal-phone-debug.apk
            2a44983b9aff628ede916a27610bb88a24da566aa1f35c8fb3bf2ffceb2775ec *balni-apt-deal-glasses-debug.apk

            깨진줄
            zzzz  balni-apt-deal-glasses-debug.apk
        """.trimIndent()
        val map = ReleaseManifest.parseSha256(text)
        assertEquals(2, map.size)
        assertEquals(
            "4a91e7e54d387bf83c44b58b724f88fb31815432d5088a0fef6a4fc2cf69ffee",
            map["balni-apt-deal-phone-debug.apk"]
        )
        assertEquals(
            "2a44983b9aff628ede916a27610bb88a24da566aa1f35c8fb3bf2ffceb2775ec",
            map["balni-apt-deal-glasses-debug.apk"]
        )
        assertEquals(
            "2a44983b9aff628ede916a27610bb88a24da566aa1f35c8fb3bf2ffceb2775ec",
            ReleaseManifest.sha256For(text, "balni-apt-deal-glasses-debug.apk")
        )
    }

    @Test
    fun `sha256 비교는 대소문자와 공백을 무시하고 빈 값은 통과시키지 않는다`() {
        val hash = "4a91e7e54d387bf83c44b58b724f88fb31815432d5088a0fef6a4fc2cf69ffee"
        assertTrue(ReleaseManifest.sha256Matches(hash, "  " + hash.uppercase() + " "))
        assertFalse(ReleaseManifest.sha256Matches(hash, hash.dropLast(1) + "0"))
        assertFalse(ReleaseManifest.sha256Matches(null, hash))
        assertFalse(ReleaseManifest.sha256Matches("", ""))
    }
}
