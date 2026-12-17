package com.balni.aptdeal.shared.hud

import com.balni.aptdeal.shared.calc.WonFormat
import com.balni.aptdeal.shared.protocol.DealAlert
import com.balni.aptdeal.shared.protocol.ScanStatus

/**
 * 안경 HUD 레이아웃 엔진 — **좌표 계산을 안드로이드 밖(shared)에 두어**
 *  · 안경 기기의 HudView 가 그대로 그리는 값과
 *  · 미리보기 이미지(렌더러)가 쓰는 값
 * 이 같아지게 한다. 단위 테스트로 480x480 ~ 640x640 화면에서 모든 글자가 화면 안에
 * 들어오는지, 안경 OS 상단 바(y<60)와 겹치지 않는지 검사한다.
 *
 * 색: 로키드 도파관은 녹색 단색만 표시하므로 밝기 3단계만 쓴다.
 */
enum class HudShade(val argb: Int) {
    BRIGHT(0xFF00FF66.toInt()),   // 강조 #00FF66
    NORMAL(0xFF00CC52.toInt()),
    DIM(0xFF007A33.toInt());
}

enum class HudAlign { LEFT, CENTER, RIGHT }

/** HUD 글자 한 줄 — baseline(글자 아래 기준선) 좌표를 그대로 쓴다. */
data class HudText(
    val text: String,
    val x: Float,
    val baseline: Float,
    val sizePx: Float,
    val align: HudAlign = HudAlign.LEFT,
    val bold: Boolean = false,
    val shade: HudShade = HudShade.NORMAL,
    /** 글자가 넘지 않아야 하는 폭(px) — 정렬 계산에도 쓴다. */
    val maxWidth: Float = 0f
) {
    val estimatedWidth: Float get() = HudLayoutEngine.estimateWidth(text, sizePx)
    /** 글자 위쪽 y */
    val top: Float get() = baseline - sizePx * 0.82f
    val bottom: Float get() = baseline + sizePx * 0.24f
}

data class HudRule(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val shade: HudShade = HudShade.DIM, val strokeWidth: Float = 1f)

data class HudBox(val x: Float, val y: Float, val w: Float, val h: Float, val shade: HudShade = HudShade.NORMAL, val strokeWidth: Float = 1.5f)

data class HudFrame(
    val width: Int,
    val height: Int,
    val topMargin: Float,
    val texts: List<HudText>,
    val rules: List<HudRule> = emptyList(),
    val boxes: List<HudBox> = emptyList(),
    val detailMode: Boolean = false,
    /** 테두리 대신 쓰는 전체 바탕(검정/투명) — 안경은 항상 검정 */
    val background: Int = 0xFF000000.toInt()
) {
    /** 디버그·미리보기용 텍스트 줄 목록 */
    fun lines(): List<String> = texts.map { it.text }
}

object HudLayoutEngine {

    /** 안경 OS 상단 상태 바와 겹치지 않게 내린 상태줄 기준선 */
    const val STATUS_BASELINE = 60f

    /** 상태줄과 내용 사이 여백 */
    const val CONTENT_TOP = 70f

    const val BASE_SIZE = 480f

    /** 글자 폭 근사 — monospace(한글 1em, 숫자/영문 0.58em, 공백 0.33em) */
    fun estimateWidth(text: String, sizePx: Float): Float {
        var w = 0f
        for (c in text) {
            w += when {
                c == ' ' -> 0.33f
                c.code in 0x2E80..0xD7AF -> 1.0f           // 한글·한자·전각
                c in '0'..'9' -> 0.6f
                c.isUpperCase() -> 0.66f
                c in "ilj|!'.,:;·()[]" -> 0.36f
                else -> 0.56f
            }
        }
        return w * sizePx
    }

    /**
     * 한 줄에 **자를 필요 없이** 들어가는 글자 크기를 찾는다 (v1.5).
     * 위치(시·구·동)처럼 "빠짐없이 보여야 하는" 짧은 한 줄에 쓴다 — 넘치면 말줄임 대신 글자를 줄인다.
     */
    fun fitSize(text: String, maxWidth: Float, preferred: Float, minimum: Float = 11f): Float {
        if (text.isBlank() || maxWidth <= 0f) return preferred
        var size = preferred
        while (size > minimum && estimateWidth(text, size) > maxWidth) size -= 0.5f
        return size
    }

    /** 폭에 맞춰 줄바꿈(공백 우선, 없으면 글자 단위). */
    fun wrap(text: String, maxWidth: Float, sizePx: Float, maxLines: Int = 2): List<String> {
        if (text.isBlank()) return emptyList()
        val out = ArrayList<String>()
        var rest = text.trim()
        while (rest.isNotEmpty() && out.size < maxLines) {
            if (estimateWidth(rest, sizePx) <= maxWidth) {
                out.add(rest)
                return out
            }
            var cut = rest.length
            while (cut > 1 && estimateWidth(rest.substring(0, cut), sizePx) > maxWidth) cut--
            val slice = rest.substring(0, cut)
            val space = slice.lastIndexOf(' ')
            val take = if (space > cut / 2) space else cut
            var line = rest.substring(0, take).trimEnd()
            val last = out.size == maxLines - 1
            if (last && rest.length > take) {
                // 마지막 줄은 남은 글자를 말줄임으로 붙인다
                var shortened = rest
                while (shortened.isNotEmpty() && estimateWidth("$shortened…", sizePx) > maxWidth) {
                    shortened = shortened.dropLast(1)
                }
                line = "$shortened…"
                out.add(line)
                return out
            }
            out.add(line)
            rest = rest.substring(take).trimStart()
        }
        return out
    }

    /**
     * HUD 한 화면 만들기.
     * @param alert 표시할 급매(없으면 "알림 없음" 대기 화면)
     * @param index 현재 알림 순번(0-base), total 대기 중 알림 수
     * @param detail 길게 눌러 상세(거래·후기 자세히) 화면일 때 true
     * @param voiceEnabled 안경 음성 제어가 켜져 있을 때 true — 바닥 안내줄이 `탭: 음성 명령` 으로 바뀜
     */
    fun build(
        alert: DealAlert?,
        status: ScanStatus = ScanStatus(),
        index: Int = 0,
        total: Int = 0,
        btConnected: Boolean = true,
        detail: Boolean = false,
        voiceEnabled: Boolean = false,
        width: Int = 480,
        height: Int = 480
    ): HudFrame {
        val scale = (minOf(width, height) / BASE_SIZE).coerceIn(0.75f, 1.6f)
        val margin = 14f * scale
        val contentW = width - margin * 2f
        val texts = ArrayList<HudText>()
        val rules = ArrayList<HudRule>()
        val boxes = ArrayList<HudBox>()
        val footerSize = 13f * scale
        val footerBaseline = height - 12f * scale
        val bottomLimit = footerBaseline - footerSize * 1.2f

        // ── 상태줄 (y = 60, 안경 OS 상단 바 아래) ──────────────────────
        val linkText = if (btConnected) "안경 연결됨" else "연결 대기"
        texts.add(
            HudText(
                text = linkText,
                x = margin,
                baseline = STATUS_BASELINE,
                sizePx = 15f * scale,
                align = HudAlign.LEFT,
                shade = if (btConnected) HudShade.NORMAL else HudShade.DIM,
                maxWidth = contentW * 0.42f
            )
        )
        val scanText = if (status.scanLabel.isBlank()) "수동" else "${status.scanLabel} 스캔"
        texts.add(
            HudText(
                text = scanText,
                x = width - margin,
                baseline = STATUS_BASELINE,
                sizePx = 15f * scale,
                align = HudAlign.RIGHT,
                shade = HudShade.DIM,
                maxWidth = contentW * 0.42f
            )
        )
        rules.add(HudRule(margin, STATUS_BASELINE + 8f * scale, width - margin, STATUS_BASELINE + 8f * scale, HudShade.DIM))

        var cy = CONTENT_TOP + 6f * scale

        fun put(
            text: String,
            size: Float,
            shade: HudShade = HudShade.NORMAL,
            bold: Boolean = false,
            align: HudAlign = HudAlign.LEFT,
            advance: Float? = null,
            limit: Float = bottomLimit
        ): Boolean {
            if (text.isBlank()) return false
            val baseline = cy + size
            if (baseline > limit) return false
            texts.add(
                HudText(
                    text = text,
                    x = if (align == HudAlign.RIGHT) width - margin else margin,
                    baseline = baseline,
                    sizePx = size,
                    align = align,
                    bold = bold,
                    shade = shade,
                    maxWidth = contentW
                )
            )
            cy += (advance ?: (size * 1.28f))
            return true
        }

        /** 바닥 안내줄 — 내용이 짧아도 항상 화면 맨 아래에 붙인다(구분선 포함). */
        fun putFooter(text: String) {
            rules.add(
                HudRule(
                    margin, footerBaseline - footerSize * 2.1f,
                    width - margin, footerBaseline - footerSize * 2.1f, HudShade.DIM
                )
            )
            texts.add(
                HudText(
                    text = text,
                    x = margin,
                    baseline = footerBaseline,
                    sizePx = footerSize,
                    align = HudAlign.LEFT,
                    shade = HudShade.DIM,
                    maxWidth = contentW
                )
            )
        }

        if (alert == null) {
            put("[급매 알림 대기]", 24f * scale, HudShade.BRIGHT, bold = true)
            cy += 4f * scale
            put("조건에 맞는 급매가 나오면", 19f * scale)
            put("이 화면에 바로 알려 드립니다", 19f * scale)
            cy += 6f * scale
            if (status.message.isNotBlank()) {
                for (line in wrap(status.message, contentW, 16f * scale, 3)) {
                    put(line, 16f * scale, HudShade.DIM)
                }
            }
            cy += 8f * scale
            putFooter(if (voiceEnabled) "탭: 음성 명령   길게: 상세" else "탭: 다음 알림   길게: 상세")
            return HudFrame(width, height, STATUS_BASELINE, texts, rules, boxes, detail, 0)
        }

        // ── 제목 ────────────────────────────────────────────────────
        val counter = if (total > 1) "  ${(index % total) + 1}/$total" else ""
        val title = if (alert.isDrop) "[실거래 급락]" else "[급매 알림]"
        put(title + counter, 22f * scale, HudShade.BRIGHT, bold = true)

        // ── 시·구·동 위치 (v1.5 — 요약·상세 모두) ──────────────────
        val locationText = alert.locationLine()
        if (locationText.isNotBlank()) {
            val line = "위치 $locationText"
            val locSize = fitSize(line, contentW, 17f * scale, 11f * scale)
            put(line, locSize, HudShade.BRIGHT, bold = true, advance = locSize * 1.25f)
        }

        // ── 단지명 (길면 2줄) ────────────────────────────────────────
        for (line in wrap(alert.aptName, contentW, 29f * scale, 2)) {
            put(line, 29f * scale, HudShade.BRIGHT, bold = true, advance = 33f * scale)
        }

        // ── 평수 / 전용면적(타입) ────────────────────────────────────
        put(alert.areaLine(), 19f * scale, HudShade.NORMAL)

        // ── 급락 모드에서는 아래 금액이 무엇인지 먼저 알려 준다 ────────
        if (alert.isDrop) {
            put(alert.priceLabel(), 15f * scale, HudShade.DIM)
        }

        // ── 매물가 (테두리 박스 + 큰 글씨) ───────────────────────────
        val priceSize = 34f * scale
        val priceText = alert.priceText()
        val priceW = (estimateWidth(priceText, priceSize) + 24f * scale).coerceAtMost(contentW)
        val boxTop = cy + 4f * scale
        val boxH = priceSize * 1.55f
        if (boxTop + boxH <= bottomLimit) {
            boxes.add(HudBox(margin, boxTop, priceW, boxH, HudShade.NORMAL, 1.5f * scale))
            texts.add(
                HudText(
                    text = priceText,
                    x = margin + 12f * scale,
                    baseline = boxTop + priceSize * 1.05f,
                    sizePx = priceSize,
                    align = HudAlign.LEFT,
                    bold = true,
                    shade = HudShade.BRIGHT,
                    maxWidth = contentW - 24f * scale
                )
            )
            cy = boxTop + boxH + 10f * scale
        } else {
            put(priceText, priceSize, HudShade.BRIGHT, bold = true)
        }

        // ── 기준 실거래가 대비 (요약·상세 공통) ──────────────────────
        val cmpSize = 17f * scale
        val head = "${alert.baseLabel()} ${WonFormat.format(alert.baseWon)} (${alert.baseDate})"
        val diff = if (alert.diffWon >= 0) {
            "${WonFormat.format(alert.diffWon)} · ${alert.pctText()}% 낮음"
        } else {
            "${WonFormat.format(-alert.diffWon)} · ${alert.pctText()}% 높음"
        }
        for (line in wrap(head, contentW, cmpSize, 1)) put(line, cmpSize, HudShade.NORMAL)
        for (line in wrap(diff, contentW, cmpSize + 3f * scale, 1)) {
            put(line, cmpSize + 3f * scale, HudShade.BRIGHT, bold = true)
        }
        cy += 2f * scale

        if (!detail) {
            rules.add(HudRule(margin, cy, width - margin, cy, HudShade.DIM))
            cy += 6f * scale
            // ── 실거주 후기 한 줄 (급락 모드는 호가 글이 없어 비어 있다) ──
            val reviewSize = 15f * scale
            if (alert.review.isNotBlank() || !alert.isDrop) {
                put("후기", reviewSize, HudShade.DIM, advance = reviewSize * 1.15f)
                val reviewText = alert.review.ifBlank { "실거주 후기 없음" }
                for (line in wrap(reviewText, contentW, reviewSize, 2)) {
                    put(line, reviewSize, HudShade.NORMAL, advance = reviewSize * 1.25f)
                }
            } else {
                // 호가·후기 키가 없으므로 최근 거래 요약을 대신 보여 준다
                val trades = alert.recentTrades.take(2)
                if (trades.isNotEmpty()) {
                    put("최근 실거래", reviewSize, HudShade.DIM, advance = reviewSize * 1.15f)
                    for ((date, price) in trades) {
                        put("$date  ${WonFormat.format(price)}", reviewSize, HudShade.NORMAL, advance = reviewSize * 1.25f)
                    }
                }
            }
            putFooter(if (voiceEnabled) "탭: 음성 명령   길게: 상세   두번: 종료" else "탭: 다음   길게: 상세   두번: 종료")
        } else {
            // ── 상세: 거래 이력 + 후기 전문 ──────────────────────
            if (alert.recentTrades.isNotEmpty()) {
                put("최근 실거래 · ${alert.sampleCount}건", 15f * scale, HudShade.DIM, advance = 19f * scale)
                for ((date, price) in alert.recentTrades.take(4)) {
                    put("$date   ${WonFormat.format(price)}", 16f * scale, HudShade.NORMAL, advance = 19f * scale)
                }
                cy += 2f * scale
            }
            val detailText = alert.reviewDetail.ifBlank { alert.review }
            if (detailText.isNotBlank()) {
                put("실거주 후기", 15f * scale, HudShade.DIM, advance = 19f * scale)
                for (line in wrap(detailText, contentW, 15f * scale, 4)) {
                    put(line, 15f * scale, HudShade.NORMAL, advance = 18f * scale)
                }
            }
            putFooter(if (voiceEnabled) "탭: 음성 명령   길게: 요약   두번: 종료" else "길게: 요약으로   탭: 다음   두번: 종료")
        }

        return HudFrame(width, height, STATUS_BASELINE, texts, rules, boxes, detail, 0)
    }
}
