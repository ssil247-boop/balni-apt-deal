package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.hud.HudLayoutEngine
import com.balni.aptdeal.shared.hud.HudShade
import com.balni.aptdeal.shared.protocol.DealAlert
import com.balni.aptdeal.shared.protocol.ScanStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 안경 HUD 레이아웃 좌표 검사 — 480x480(로키드 기본)부터 640x640(최대)까지
 * 모든 글자·박스가 화면 안에 있고, 상단 상태 바(y<60)를 침범하지 않는지 확인한다.
 */
class HudLayoutTest {

    private val sizes = listOf(480 to 480, 512 to 512, 540 to 540, 600 to 600, 640 to 640, 480 to 640, 640 to 480)

    private val longNameAlert = DealAlert.sample().copy(
        aptName = "인천 연수구 송도동 더샵센트럴파크2단지아파트",
        review = "역 5분·주차 넉넉, 관리 상태 좋고 단지가 조용하다는 실거주 후기가 많습니다. 학군도 무난합니다.",
        reviewDetail = "실거주 후기: 지하철역까지 도보 5분, 단지 안이 조용하고 주차 공간이 넉넉합니다. 학군도 무난하다는 글이 많고, 관리사무소 응대가 좋다는 후기도 있습니다. 단점으로는 주말 주차 경쟁이 있다는 글이 일부 있습니다.",
        sampleCount = 12,
        recentTrades = listOf(
            "2026.11.18" to 850_000_000L,
            "2026.10.02" to 842_000_000L,
            "2026.08.21" to 838_000_000L,
            "2026.07.09" to 829_000_000L,
            "2026.07.01" to 845_000_000L
        )
    )

    private fun assertFrameInBounds(width: Int, height: Int, detail: Boolean, alert: DealAlert?) {
        val frame = HudLayoutEngine.build(
            alert = alert,
            status = ScanStatus(scanLabel = "1일", count = 3),
            index = 1,
            total = 3,
            btConnected = true,
            detail = detail,
            width = width,
            height = height
        )
        val label = "${width}x$height detail=$detail"
        assertTrue("$label 글자가 있어야 한다", frame.texts.isNotEmpty())
        for (t in frame.texts) {
            assertTrue("$label 상단 침범: '${t.text}' baseline=${t.baseline}", t.top >= HudLayoutEngine.STATUS_BASELINE - 1f || t.baseline <= HudLayoutEngine.STATUS_BASELINE + 1f)
            assertTrue("$label 화면 위로 벗어남: '${t.text}'", t.top >= 0f)
            assertTrue("$label 화면 아래로 벗어남: '${t.text}' bottom=${t.bottom} h=$height", t.bottom <= height)
            assertTrue("$label 왼쪽 벗어남: '${t.text}'", t.x >= 0f)
            if (t.align == com.balni.aptdeal.shared.hud.HudAlign.RIGHT) {
                assertTrue("$label 오른쪽 벗어남: '${t.text}'", t.x <= width)
                assertTrue("$label 폭 초과: '${t.text}'", t.x - t.estimatedWidth >= -1f)
            } else {
                assertTrue("$label 폭 초과: '${t.text}' x=${t.x} w=${t.estimatedWidth}", t.x + t.estimatedWidth <= width + 1f)
                if (t.maxWidth > 0f) {
                    assertTrue("$label maxWidth 초과: '${t.text}' ${t.estimatedWidth} > ${t.maxWidth}", t.estimatedWidth <= t.maxWidth + 2f)
                }
            }
            assertTrue("$label 글자 크기 이상", t.sizePx > 8f && t.sizePx < 60f)
        }
        for (b in frame.boxes) {
            assertTrue("$label 박스 위로: $b", b.y >= HudLayoutEngine.CONTENT_TOP)
            assertTrue("$label 박스 아래로: $b (h=$height)", b.y + b.h <= height)
            assertTrue("$label 박스 폭: $b", b.x + b.w <= width)
        }
        for (r in frame.rules) {
            assertTrue("$label 선 위로: $r", r.y1 >= HudLayoutEngine.STATUS_BASELINE)
            assertTrue("$label 선 아래로: $r", r.y1 <= height)
        }
        // 상단 상태줄은 반드시 y=60
        assertTrue("$label 상태줄 위치", frame.texts.any { it.baseline == HudLayoutEngine.STATUS_BASELINE })
    }

    // ── v1.3: 실거래 급락 모드 · 겹침 없음 ──────────────────────

    @Test
    fun `실거래 급락 모드는 제목과 기준 문구가 다르다`() {
        val quote = HudLayoutEngine.build(DealAlert.sample(), width = 480, height = 480)
        val drop = HudLayoutEngine.build(DealAlert.sampleDrop(), width = 480, height = 480)
        assertTrue(quote.lines().any { it.contains("[급매 알림]") })
        assertTrue(drop.lines().any { it.contains("[실거래 급락]") })
        assertTrue(drop.lines().any { it.contains("최근 3개월 최저 실거래") })
        assertTrue(drop.lines().any { it.contains("직전 평균") })
        // 호가·후기 키가 없으므로 최근 실거래를 대신 보여 준다
        assertTrue(drop.lines().any { it.contains("최근 실거래") })
        assertTrue(drop.lines().any { it.contains("2026.12.02") })
    }

    @Test
    fun `480x640 에서 글자 사각형이 서로 겹치지 않는다`() {
        val alerts = listOf(DealAlert.sample(), DealAlert.sampleDrop(), longNameAlert)
        for (alert in alerts) {
            for (detail in listOf(false, true)) {
                for (voice in listOf(false, true)) {
                    val frame = HudLayoutEngine.build(
                        alert = alert,
                        status = ScanStatus(scanLabel = "1일", count = 3, message = "청라자이 급매 1건"),
                        index = 1,
                        total = 3,
                        detail = detail,
                        voiceEnabled = voice,
                        width = 480,
                        height = 640
                    )
                    assertNoOverlap(frame, "${alert.aptName} detail=$detail voice=$voice")
                }
            }
        }
        // 알림 대기 화면도 겹치지 않는다
        val idle = HudLayoutEngine.build(
            alert = null,
            status = ScanStatus(scanLabel = "수동", count = 0, message = "조건에 맞는 급락 단지가 없습니다"),
            width = 480,
            height = 640
        )
        assertNoOverlap(idle, "대기 화면")
    }

    private fun assertNoOverlap(frame: com.balni.aptdeal.shared.hud.HudFrame, label: String) {
        val texts = frame.texts
        val rects = texts.map {
            listOf(it.x, it.top, it.x + it.estimatedWidth, it.bottom)
        }
        for (i in rects.indices) {
            for (j in i + 1 until rects.size) {
                val a = rects[i]
                val b = rects[j]
                val overlapX = a[0] < b[2] - 0.5f && b[0] < a[2] - 0.5f
                val overlapY = a[1] < b[3] - 0.5f && b[1] < a[3] - 0.5f
                assertFalse(
                    "$label 글자 겹침: '${texts[i].text}' ↔ '${texts[j].text}'",
                    overlapX && overlapY
                )
            }
        }
        // 가격 박스 안의 글자는 박스 안에 있어야 한다
        for (box in frame.boxes) {
            val inside = texts.filter { t ->
                t.x >= box.x - 0.5f && t.top >= box.y - 0.5f &&
                    t.x <= box.x + box.w + 0.5f && t.bottom <= box.y + box.h + 0.5f
            }
            assertTrue("$label 가격 박스에 글자가 있어야 한다", inside.isNotEmpty())
        }
    }

    @Test
    fun `모든 화면 크기에서 요약 HUD 가 화면 안에 들어온다`() {
        for ((w, h) in sizes) {
            assertFrameInBounds(w, h, detail = false, alert = DealAlert.sample())
            assertFrameInBounds(w, h, detail = false, alert = longNameAlert)
        }
    }

    @Test
    fun `모든 화면 크기에서 상세 HUD 가 화면 안에 들어온다`() {
        for ((w, h) in sizes) {
            assertFrameInBounds(w, h, detail = true, alert = DealAlert.sample())
            assertFrameInBounds(w, h, detail = true, alert = longNameAlert)
        }
    }

    @Test
    fun `알림이 없을 때 대기 화면도 화면 안에 들어온다`() {
        for ((w, h) in sizes) {
            assertFrameInBounds(w, h, detail = false, alert = null)
        }
    }

    @Test
    fun `v1_4 일 단위 상태줄 - 1일·7일·365일 스캔도 480x640 에서 겹치지 않는다`() {
        val labels = listOf("1일", "7일", "3일", "30일", "365일", "수동")
        for (label in labels) {
            for (detail in listOf(false, true)) {
                val frame = HudLayoutEngine.build(
                    alert = DealAlert.sample(),
                    status = ScanStatus(scanLabel = label, count = 2, message = "스캔 완료 · 급매 후보 1건"),
                    detail = detail,
                    width = 480,
                    height = 640
                )
                assertNoOverlap(frame, "$label 일 간격 detail=$detail")
                // 상태줄 오른쪽 문구가 화면을 넘지 않는다
                val scanText = frame.texts.first { it.baseline == HudLayoutEngine.STATUS_BASELINE && it.align == com.balni.aptdeal.shared.hud.HudAlign.RIGHT }
                assertEquals("${label} 스캔", scanText.text)
                assertTrue("$label 스캔 폭 초과", scanText.x - scanText.estimatedWidth >= -1f)
                assertTrue("$label 스캔 화면 넘음", scanText.x <= 480f)
                for (t in frame.texts) {
                    assertTrue("$label 글자가 위로: '${t.text}'", t.top >= 0f)
                    assertTrue("$label 글자가 아래로: '${t.text}'", t.bottom <= 640f)
                }
            }
        }
    }

    @Test
    fun `v1_5 요약·상세 화면 모두에 시·구·동이 보인다`() {
        val alerts = listOf(
            DealAlert.sample().copy(location = "인천 서해구 청라동"),
            DealAlert.sampleDrop().copy(location = "인천 서해구 청라동"),
            longNameAlert.copy(location = "경기 용인시 수지구 상현동")
        )
        for (alert in alerts) {
            for ((w, h) in sizes) {
                for (detail in listOf(false, true)) {
                    val frame = HudLayoutEngine.build(alert, detail = detail, width = w, height = h)
                    val label = "${alert.aptName} ${w}x$h detail=$detail"
                    val loc = frame.texts.firstOrNull { it.text.startsWith("위치 ") }
                    assertTrue("$label 위치줄이 없다: ${frame.lines()}", loc != null)
                    assertEquals("$label 위치 문구", "위치 ${alert.location}", loc!!.text)
                    // 말줄임으로 자르지 않는다 — 폭 안에 그대로 들어간다
                    assertFalse("$label 위치가 잘렸다", loc.text.contains("…"))
                    assertTrue("$label 위치 폭 초과", loc.x + loc.estimatedWidth <= w + 1f)
                    assertTrue("$label 위치 오른쪽", loc.estimatedWidth <= loc.maxWidth + 1f)
                }
            }
        }
    }

    @Test
    fun `v1_5 480x640 긴 지명에서도 위치줄이 겁치지 않는다`() {
        val longLocation = "경기 용인시 수지구 상현동"
        val alerts = listOf(
            DealAlert.sample().copy(location = longLocation),
            DealAlert.sampleDrop().copy(location = longLocation),
            longNameAlert.copy(location = longLocation)
        )
        for (alert in alerts) {
            for (detail in listOf(false, true)) {
                for (voice in listOf(false, true)) {
                    val frame = HudLayoutEngine.build(
                        alert = alert,
                        status = ScanStatus(scanLabel = "1", count = 2, message = "스캔 완료"),
                        index = 1,
                        total = 2,
                        detail = detail,
                        voiceEnabled = voice,
                        width = 480,
                        height = 640
                    )
                    val label = "${alert.aptName} detail=$detail voice=$voice"
                    assertNoOverlap(frame, label)
                    assertTrue("$label 위치줄", frame.texts.any { it.text == "위치 $longLocation" })
                    for (t in frame.texts) {
                        assertTrue("$label 위로: '${t.text}'", t.top >= 0f)
                        assertTrue("$label 아래로: '${t.text}'", t.bottom <= 640f)
                    }
                }
            }
        }
    }

    @Test
    fun `v1_5 위치를 모르면 위치줄을 비우고 나머지가 올라온다`() {
        val noLocation = DealAlert.sample().copy(location = "")
        val frame = HudLayoutEngine.build(noLocation, width = 480, height = 480)
        assertFalse(frame.texts.any { it.text.startsWith("위치 ") })
        // 단지명·가격은 그대로 보인다
        assertTrue(frame.lines().any { it.contains(noLocation.aptName) })
        assertTrue(frame.lines().any { it.contains("7억 9,500만원") })
        assertTrue(frame.texts.all { it.top >= 0f && it.bottom <= 480f })
    }

    @Test
    fun `v1_5 위치 글자 크기는 폭에 맞춰 줄어든다`() {
        val narrow = HudLayoutEngine.fitSize("위치 경기 용인시 수지구 상현동", 200f, 20f)
        assertTrue("좁은 폭에서도 글자가 너무 작아지면 안 된다: $narrow", narrow < 20f && narrow >= 11f)
        assertTrue(HudLayoutEngine.estimateWidth("위치 경기 용인시 수지구 상현동", narrow) <= 200f)
        // 넓으면 그대로 둔다
        assertEquals(20f, HudLayoutEngine.fitSize("위치 청라동", 440f, 20f), 0.001f)
    }

    @Test
    fun `상태줄은 안경 상단 바 아래 y60`() {
        val frame = HudLayoutEngine.build(DealAlert.sample(), width = 480, height = 480)
        assertEquals(60f, frame.topMargin, 0.001f)
        assertEquals(2, frame.texts.count { it.baseline == 60f })
        // 내용은 모두 상태줄 아래에서 시작
        val content = frame.texts.filter { it.baseline > 60f }
        assertTrue(content.isNotEmpty())
        assertTrue(content.all { it.top > 60f })
    }

    @Test
    fun `글자 폭 근사와 줄바꿈`() {
        val width = HudLayoutEngine.estimateWidth("급매 8억 5,000만원", 20f)
        assertTrue(width > 100f && width < 320f)
        val lines = HudLayoutEngine.wrap("인천 연수구 송도동 더샵센트럴파크2단지아파트", 300f, 29f, 2)
        assertEquals(2, lines.size)
        assertTrue(lines.all { HudLayoutEngine.estimateWidth(it, 29f) <= 302f })
        assertTrue(lines.last().endsWith("…"))
        val single = HudLayoutEngine.wrap("역삼자이", 300f, 29f, 2)
        assertEquals(listOf("역삼자이"), single)
    }

    @Test
    fun `상세 화면에는 거래 이력과 후기가 들어간다`() {
        val summary = HudLayoutEngine.build(longNameAlert, detail = false, width = 480, height = 480)
        val detail = HudLayoutEngine.build(longNameAlert, detail = true, width = 480, height = 480)
        assertTrue(summary.lines().any { it.contains("후기") })
        assertTrue(detail.lines().any { it.contains("최근 실거래") })
        assertTrue(detail.lines().any { it.contains("2026.11.18") })
        assertTrue(detail.lines().any { it.contains("낮음") })
        // 상세 모드에서도 상태줄은 유지
        assertTrue(detail.texts.any { it.shade == HudShade.DIM && it.baseline == 60f })
    }

    @Test
    fun `요약 화면은 낮음 퍼센트와 금액을 보여 준다`() {
        val frame = HudLayoutEngine.build(DealAlert.sample(), width = 480, height = 480)
        val all = frame.lines().joinToString(" | ")
        assertTrue(all.contains("[급매 알림]"))
        assertTrue(all.contains("테스트아파트"))
        assertTrue(all.contains("35평형 · 84.97㎡"))
        assertTrue(all.contains("7억 9,500만원"))
        assertTrue(all.contains("8억 5,000만원"))
        assertTrue(all.contains("2026.11.18"))
        assertTrue(all.contains("6.5%"))
        assertTrue(all.contains("낮음"))
    }

    @Test
    fun `음성 제어가 켜지면 바닥 안내줄이 음성 명령으로 바뀐다`() {
        val off = HudLayoutEngine.build(DealAlert.sample(), width = 480, height = 480)
        val on = HudLayoutEngine.build(DealAlert.sample(), voiceEnabled = true, width = 480, height = 480)
        assertTrue(off.lines().any { it.contains("탭: 다음") })
        assertTrue(on.lines().any { it.contains("탭: 음성 명령") })
        // 바꿔도 글자가 화면을 넘지 않는다
        for ((w, h) in sizes) {
            for (detail in listOf(false, true)) {
                val frame = HudLayoutEngine.build(
                    longNameAlert,
                    detail = detail,
                    voiceEnabled = true,
                    width = w,
                    height = h
                )
                for (t in frame.texts) {
                    if (t.align == com.balni.aptdeal.shared.hud.HudAlign.RIGHT) {
                        assertTrue("$w x $h 음성 바닥줄 오른쪽 넘음: '${t.text}'", t.x <= w)
                    } else {
                        assertTrue("$w x $h 음성 바닥줄 넘음: '${t.text}'", t.x + t.estimatedWidth <= w + 1f)
                    }
                    assertTrue("$w x $h 음성 바닥줄 아래로: '${t.text}'", t.bottom <= h)
                }
            }
        }
    }
}
