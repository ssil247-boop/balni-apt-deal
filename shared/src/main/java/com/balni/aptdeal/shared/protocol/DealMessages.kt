package com.balni.aptdeal.shared.protocol

import com.balni.aptdeal.shared.calc.DealCandidate
import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.calc.WonFormat
import com.balni.aptdeal.shared.model.AreaCalc
import com.balni.aptdeal.shared.parse.MiniJson
import com.balni.aptdeal.shared.parse.asList
import com.balni.aptdeal.shared.parse.asMap
import com.balni.aptdeal.shared.parse.str
import com.balni.aptdeal.shared.parse.num
import java.time.format.DateTimeFormatter

/**
 * 폰 ↔ 안경 블루투스 SPP(JSON 한 줄) 프로토콜.
 *
 * 폰 → 안경: `deal`(급매 1건), `status`(스캔 상태), `clear`
 * 안경 → 폰: `hello`(연결 알림), `ack`(알림 확인), `next`(다음 알림 요청)
 */
object Protocol {
    const val TYPE = "t"
    const val ID = "id"
    const val APT = "apt"
    const val AREA = "m2"
    const val PYEONG = "py"
    const val TYPE_LABEL = "type"
    const val PRICE = "price"
    const val BASE_PRICE = "base"
    const val BASE_DATE = "baseDate"
    const val DIFF = "diff"
    const val PCT = "pct"
    const val REVIEW = "review"
    const val REVIEW_DETAIL = "reviewDetail"
    const val BLOG_LINK = "blog"
    const val IMAGE_LINK = "img"
    const val SAMPLE_COUNT = "samples"
    const val THRESHOLD = "thr"
    const val TIME = "ts"
    const val TRADES = "trades"
    const val TRADE_DATE = "d"
    const val TRADE_PRICE = "p"
    const val SCAN_LABEL = "scan"
    const val COUNT = "n"
    const val MESSAGE = "msg"

    object MessageType {
        const val DEAL = "deal"
        const val STATUS = "status"
        const val CLEAR = "clear"
        const val HELLO = "hello"
        const val ACK = "ack"
        const val NEXT = "next"
    }
}

/** 급매 알림 1건 — 안경 HUD 에 그대로 그려지는 값들 */
data class DealAlert(
    val id: String,
    val aptName: String,
    val excluUseAr: Double,
    val pyeong: Int,
    val typeLabel: String,
    val askingWon: Long,
    val baseWon: Long,
    val baseDate: String,
    val diffWon: Long,
    val diffPct: Double,
    val review: String = "",
    val reviewDetail: String = "",
    val blogLink: String = "",
    val imageLink: String = "",
    val sampleCount: Int = 0,
    val thresholdPct: Double = 5.0,
    val timeMs: Long = System.currentTimeMillis(),
    /** 최근 실거래 [{d:"2026.11.20", p:1230000000}] */
    val recentTrades: List<Pair<String, Long>> = emptyList()
) {
    val isLower: Boolean get() = diffWon > 0L

    /** 안경 HUD 2번째 줄 — "24평형 · 59.92㎡" */
    fun areaLine(): String = if (excluUseAr > 0) "${pyeong}평형 · ${AreaCalc.formatM2(excluUseAr)}㎡" else typeLabel

    /** "8억 5,000만원" */
    fun priceText(): String = WonFormat.format(askingWon)

    /** "2026.11.20 실거래 9억 대비 5,000만원(5.6%) 낮음" */
    fun comparisonLine(): String {
        if (baseWon <= 0L) return "기준 실거래가 없음"
        val word = if (isLower) "낮음" else if (diffWon == 0L) "같음" else "높음"
        val amount = WonFormat.format(if (diffWon >= 0) diffWon else -diffWon)
        val pct = if (diffWon == 0L) "" else "(${pctText()}%) "
        return "$baseDate 실거래 ${WonFormat.format(baseWon)} 대비 $amount$pct$word"
    }

    fun pctText(): String {
        val r = Math.round(Math.abs(diffPct) * 10) / 10.0
        return if (r == r.toLong().toDouble()) r.toLong().toString() else r.toString()
    }

    /** 테스트용 가상 알림 */
    companion object {
        fun fromCandidate(c: DealCandidate, nowMs: Long = System.currentTimeMillis()): DealAlert {
            val b = c.bargain
            return DealAlert(
                id = c.id,
                aptName = c.aptName,
                excluUseAr = c.excluUseAr,
                pyeong = Math.round(c.areaInfo.pyeong).toInt(),
                typeLabel = c.areaInfo.typeLabel,
                askingWon = c.askingWon,
                baseWon = b.benchmark.priceWon,
                baseDate = b.benchmark.date.format(DateTimeFormatter.ofPattern("yyyy.MM.dd")),
                diffWon = b.diffWon,
                diffPct = b.diffPct,
                review = c.review,
                reviewDetail = c.reviewDetail,
                blogLink = c.blogLink,
                imageLink = c.imageLink,
                sampleCount = b.benchmark.sampleCount,
                thresholdPct = b.thresholdPct,
                timeMs = nowMs,
                recentTrades = c.recentTrades.map {
                    it.dealDate.format(DateTimeFormatter.ofPattern("yyyy.MM.dd")) to it.dealAmountWon
                }
            )
        }

        fun sample(): DealAlert {
            val now = System.currentTimeMillis()
            return DealAlert(
                id = "sample-1",
                aptName = "테스트아파트",
                excluUseAr = 84.97,
                pyeong = 35,
                typeLabel = "35평형(30평대)",
                askingWon = 795_000_000,
                baseWon = 850_000_000,
                baseDate = "2026.11.18",
                diffWon = 55_000_000,
                diffPct = 6.47,
                review = "역 5분·주차 넉넉, 관리 상태 좋다는 실거주 후기가 많습니다",
                reviewDetail = "지하철역까지 도보 5분, 단지 안이 조용하고 주차 공간이 넉넉합니다. 학군도 무난하다는 글이 많습니다.",
                sampleCount = 7,
                thresholdPct = 5.0,
                timeMs = now,
                recentTrades = listOf(
                    "2026.11.18" to 850_000_000,
                    "2026.10.02" to 842_000_000,
                    "2026.08.21" to 838_000_000
                )
            )
        }
    }
}

/** 폰의 스캔 상태 — 안경 상단줄에 표시 */
data class ScanStatus(
    val scanLabel: String = "수동",
    val count: Int = 0,
    val message: String = ""
)

object DealCodec {

    fun encodeDeal(alert: DealAlert): String {
        val sb = StringBuilder(512)
        sb.append('{')
        sb.append(q(Protocol.TYPE)).append(':').append(q(Protocol.MessageType.DEAL)).append(',')
        sb.append(q(Protocol.ID)).append(':').append(q(alert.id)).append(',')
        sb.append(q(Protocol.APT)).append(':').append(q(alert.aptName)).append(',')
        sb.append(q(Protocol.AREA)).append(':').append(num(alert.excluUseAr)).append(',')
        sb.append(q(Protocol.PYEONG)).append(':').append(alert.pyeong).append(',')
        sb.append(q(Protocol.TYPE_LABEL)).append(':').append(q(alert.typeLabel)).append(',')
        sb.append(q(Protocol.PRICE)).append(':').append(alert.askingWon).append(',')
        sb.append(q(Protocol.BASE_PRICE)).append(':').append(alert.baseWon).append(',')
        sb.append(q(Protocol.BASE_DATE)).append(':').append(q(alert.baseDate)).append(',')
        sb.append(q(Protocol.DIFF)).append(':').append(alert.diffWon).append(',')
        sb.append(q(Protocol.PCT)).append(':').append(num(alert.diffPct)).append(',')
        sb.append(q(Protocol.REVIEW)).append(':').append(q(alert.review)).append(',')
        sb.append(q(Protocol.REVIEW_DETAIL)).append(':').append(q(alert.reviewDetail)).append(',')
        sb.append(q(Protocol.BLOG_LINK)).append(':').append(q(alert.blogLink)).append(',')
        sb.append(q(Protocol.IMAGE_LINK)).append(':').append(q(alert.imageLink)).append(',')
        sb.append(q(Protocol.SAMPLE_COUNT)).append(':').append(alert.sampleCount).append(',')
        sb.append(q(Protocol.THRESHOLD)).append(':').append(num(alert.thresholdPct)).append(',')
        sb.append(q(Protocol.TIME)).append(':').append(alert.timeMs).append(',')
        sb.append(q(Protocol.TRADES)).append(":[")
        alert.recentTrades.forEachIndexed { index, (date, price) ->
            if (index > 0) sb.append(',')
            sb.append('{').append(q(Protocol.TRADE_DATE)).append(':').append(q(date))
                .append(',').append(q(Protocol.TRADE_PRICE)).append(':').append(price).append('}')
        }
        sb.append(']')
        sb.append('}')
        return sb.toString()
    }

    fun encodeStatus(status: ScanStatus): String =
        "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.STATUS) + "," +
            q(Protocol.SCAN_LABEL) + ":" + q(status.scanLabel) + "," +
            q(Protocol.COUNT) + ":" + status.count + "," +
            q(Protocol.MESSAGE) + ":" + q(status.message) + "}"

    fun encodeClear(): String = "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.CLEAR) + "}"

    fun encodeHello(): String = "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.HELLO) + "}"

    fun encodeNext(): String = "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.NEXT) + "}"

    fun encodeAck(id: String): String =
        "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.ACK) + "," + q(Protocol.ID) + ":" + q(id) + "}"

    /** 수신 메시지 종류만 빠르게 */
    fun typeOf(line: String): String =
        Regex("\"t\"\\s*:\\s*\"([^\"]+)\"").find(line)?.groupValues?.get(1).orEmpty()

    fun decodeDeal(line: String): DealAlert? {
        val map = MiniJson.parseObject(line) ?: return null
        if (map.str(Protocol.TYPE) != Protocol.MessageType.DEAL) return null
        val trades = map[Protocol.TRADES].asList().mapNotNull { node ->
            val m = node.asMap() ?: return@mapNotNull null
            val d = m.str(Protocol.TRADE_DATE)
            val p = m.num(Protocol.TRADE_PRICE).toLong()
            if (d.isEmpty() || p <= 0L) null else d to p
        }
        return DealAlert(
            id = map.str(Protocol.ID),
            aptName = map.str(Protocol.APT),
            excluUseAr = map.num(Protocol.AREA),
            pyeong = map.num(Protocol.PYEONG).toInt(),
            typeLabel = map.str(Protocol.TYPE_LABEL),
            askingWon = map.num(Protocol.PRICE).toLong(),
            baseWon = map.num(Protocol.BASE_PRICE).toLong(),
            baseDate = map.str(Protocol.BASE_DATE),
            diffWon = map.num(Protocol.DIFF).toLong(),
            diffPct = map.num(Protocol.PCT),
            review = map.str(Protocol.REVIEW),
            reviewDetail = map.str(Protocol.REVIEW_DETAIL),
            blogLink = map.str(Protocol.BLOG_LINK),
            imageLink = map.str(Protocol.IMAGE_LINK),
            sampleCount = map.num(Protocol.SAMPLE_COUNT).toInt(),
            thresholdPct = map.num(Protocol.THRESHOLD),
            timeMs = map.num(Protocol.TIME).toLong(),
            recentTrades = trades
        )
    }

    fun decodeStatus(line: String): ScanStatus? {
        val map = MiniJson.parseObject(line) ?: return null
        if (map.str(Protocol.TYPE) != Protocol.MessageType.STATUS) return null
        return ScanStatus(
            scanLabel = map.str(Protocol.SCAN_LABEL),
            count = map.num(Protocol.COUNT).toInt(),
            message = map.str(Protocol.MESSAGE)
        )
    }

    private fun q(value: String): String = MiniJson.quote(value)

    private fun num(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "0"
        val scaled = Math.round(value * 1000.0) / 1000.0
        return if (scaled == scaled.toLong().toDouble()) scaled.toLong().toString() else scaled.toString()
    }

    /** 안경 HUD 에서 거래 목록 한 줄 */
    fun tradeLine(trade: Pair<String, Long>): String = "${trade.first}  ${WonFormat.format(trade.second)}"

    /** 최근 거래 목록을 텍스트로 */
    fun tradesText(alert: DealAlert): String =
        alert.recentTrades.joinToString("\n") { tradeLine(it) }

    /** 안경 화면에서 쓰는 거래 1건 요약 */
    fun tradeSummary(record: TradeRecord): String =
        "${record.dealDate.format(DateTimeFormatter.ofPattern("yyyy.MM.dd"))} ${WonFormat.format(record.dealAmountWon)}"
}
