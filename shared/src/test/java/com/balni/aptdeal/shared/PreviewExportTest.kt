package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.hud.HudLayoutEngine
import com.balni.aptdeal.shared.protocol.DealAlert
import com.balni.aptdeal.shared.protocol.ScanStatus
import org.junit.Test
import java.io.File

/**
 * 미리보기용 HUD 프레임 내보내기.
 * 실제 [HudLayoutEngine] 이 계산한 좌표를 JSON 으로 떨어뜨려, 안경 화면 미리보기 이미지가
 * 기기에서 그려질 배치와 **똑같이** 나오게 한다. (테스트라기보다 빌드 후 검증 도구)
 */
class PreviewExportTest {

    private val outDir = File("/workspace/downloads/balni-apt-deal")

    private val alert = DealAlert.sample().copy(
        aptName = "인천 연수구 송도더샵센트럴파크",
        excluUseAr = 84.97,
        pyeong = 35,
        typeLabel = "35평형(30평대)",
        askingWon = 795_000_000L,
        baseWon = 850_000_000L,
        baseDate = "2026.11.18",
        diffWon = 55_000_000L,
        diffPct = 6.47,
        review = "역 5분·주차 넉넉, 관리 상태 좋다는 실거주 후기가 많습니다",
        reviewDetail = "지하철역까지 도보 5분, 단지 안이 조용하고 주차 공간이 넉넉합니다. 학군도 무난하다는 글이 많습니다.",
        sampleCount = 7,
        recentTrades = listOf(
            "2026.11.18" to 850_000_000L,
            "2026.10.02" to 842_000_000L,
            "2026.08.21" to 838_000_000L,
            "2026.07.09" to 829_000_000L
        )
    )

    @Test
    fun `HUD 프레임을 미리보기용 JSON 으로 내보낸다`() {
        outDir.mkdirs()
        write("hud_480_summary.json", HudLayoutManagerJson.build(alert, detail = false, width = 480, height = 480))
        write("hud_480_detail.json", HudLayoutManagerJson.build(alert, detail = true, width = 480, height = 480))
        write("hud_640_summary.json", HudLayoutManagerJson.build(alert, detail = false, width = 640, height = 640))
        // v1.3 — 호가·검색 키 없이 실거래만으로 찾은 '급락' 화면 (480x640)
        write("hud_480_drop.json", HudLayoutManagerJson.build(dropAlert, detail = false, width = 480, height = 640))
    }

    private val dropAlert = DealAlert.sampleDrop().copy(
        aptName = "청라자이",
        recentTrades = listOf(
            "2026.12.02" to 600_000_000L,
            "2026.11.11" to 615_000_000L,
            "2026.09.28" to 632_000_000L,
            "2026.08.14" to 640_000_000L
        )
    )

    private fun write(name: String, json: String) {
        File(outDir, name).writeText(json, Charsets.UTF_8)
    }
}

/** HudFrame → 미리보기 렌더러가 읽는 JSON */
object HudLayoutManagerJson {

    fun build(alert: DealAlert, detail: Boolean, width: Int, height: Int): String {
        val frame = HudLayoutEngine.build(
            alert = alert,
            status = ScanStatus(scanLabel = "15분", count = 1, message = "급매 후보 1건"),
            index = 0,
            total = 1,
            btConnected = true,
            detail = detail,
            width = width,
            height = height
        )
        val sb = StringBuilder()
        sb.append("{")
        sb.append("\"width\":").append(width).append(",")
        sb.append("\"height\":").append(height).append(",")
        sb.append("\"texts\":[")
        frame.texts.forEachIndexed { i, t ->
            if (i > 0) sb.append(",")
            sb.append("{")
            sb.append("\"text\":\"").append(esc(t.text)).append("\",")
            sb.append("\"x\":").append(t.x).append(",")
            sb.append("\"baseline\":").append(t.baseline).append(",")
            sb.append("\"size\":").append(t.sizePx).append(",")
            sb.append("\"align\":\"").append(t.align.name).append("\",")
            sb.append("\"bold\":").append(t.bold).append(",")
            sb.append("\"shade\":\"").append(t.shade.name).append("\"")
            sb.append("}")
        }
        sb.append("],\"rules\":[")
        frame.rules.forEachIndexed { i, r ->
            if (i > 0) sb.append(",")
            sb.append("{\"x1\":").append(r.x1).append(",\"y1\":").append(r.y1)
                .append(",\"x2\":").append(r.x2).append(",\"y2\":").append(r.y2)
                .append(",\"shade\":\"").append(r.shade.name).append("\"}")
        }
        sb.append("],\"boxes\":[")
        frame.boxes.forEachIndexed { i, b ->
            if (i > 0) sb.append(",")
            sb.append("{\"x\":").append(b.x).append(",\"y\":").append(b.y)
                .append(",\"w\":").append(b.w).append(",\"h\":").append(b.h)
                .append(",\"shade\":\"").append(b.shade.name).append("\"}")
        }
        sb.append("]}")
        return sb.toString()
    }

    private fun esc(s: String): String = s
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
}
