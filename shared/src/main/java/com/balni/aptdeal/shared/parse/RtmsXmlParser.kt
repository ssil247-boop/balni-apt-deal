package com.balni.aptdeal.shared.parse

import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.calc.WonFormat
import java.time.LocalDate
import java.time.YearMonth

/** 국토교통부 API 한 번 호출의 결과 */
data class RtmsPage(
    val resultCode: String,
    val resultMsg: String,
    val totalCount: Int,
    val records: List<TradeRecord>
) {
    val ok: Boolean get() = resultCode == "000" || resultCode == "00"

    /** 사용자에게 보여 줄 오류 문구 (정상이면 null) */
    fun errorMessage(): String? {
        if (ok) return null
        return when {
            resultCode == "30" || resultMsg.contains("SERVICE_KEY_IS_NOT_REGISTERED", true) ->
                "data.go.kr 서비스키가 이 API(아파트 매매 실거래가)에 등록되어 있지 않습니다. 공공데이터포털에서 '국토교통부_아파트 매매 실거래가 자료' 활용신청 후 사용하세요."
            resultMsg.contains("LIMITED_NUMBER_OF_SERVICE_REQUESTS", true) ->
                "일일 호출 한도를 넘었습니다. 잠시 후 다시 시도하세요."
            resultMsg.contains("NO_OPENAPI_SERVICE", true) ->
                "폐기되었거나 존재하지 않는 API 입니다. 활용신청 상태를 확인하세요."
            resultCode == "22" -> "요청 변수 값이 잘못되었습니다(법정동코드·계약월 확인)."
            resultCode == "20" -> "서비스 접근이 거부되었습니다(활용신청 승인 여부 확인)."
            else -> "국토교통부 API 오류 [$resultCode] ${resultMsg.ifBlank { "알 수 없는 오류" }}"
        }
    }
}

/**
 * 국토교통부 「아파트 매매 실거래가 상세 자료」 응답 파서.
 *
 * - `getRTMSDataSvcAptTradeDev` 는 기본이 XML 이고, `resultType=json` 을 주면 JSON 으로도 준다.
 *   그래서 본문이 `{` 로 시작하면 JSON, 아니면 XML 로 읽는다.
 * - XML 은 태그 추출 방식(정규식)으로 읽는다. 필드 이름은 API 문서와 동일하다.
 * - 반드시 `dealAmount`(만원 문자열, 예 "12,300")를 원 단위로 바꿔 [TradeRecord.dealAmountWon] 에 담는다.
 */
object RtmsXmlParser {

    fun parse(body: String, defaultYearMonth: YearMonth? = null): RtmsPage {
        val trimmed = body.trim()
        return if (trimmed.startsWith("{")) parseJson(trimmed, defaultYearMonth) else parseXml(trimmed, defaultYearMonth)
    }

    // ── XML ─────────────────────────────────────────────────────────────

    fun parseXml(xml: String, defaultYearMonth: YearMonth? = null): RtmsPage {
        if (xml.contains("OpenAPI_ServiceResponse", ignoreCase = true)) {
            val code = firstTag(xml, "returnReasonCode")
            val msg = firstTag(xml, "returnAuthMsg").ifBlank { firstTag(xml, "errMsg") }
            return RtmsPage(code, msg, 0, emptyList())
        }
        val code = firstTag(xml, "resultCode")
        val msg = firstTag(xml, "resultMsg")
        val total = firstTag(xml, "totalCount").toIntOrNull() ?: 0
        val records = itemBlocks(xml).mapNotNull { parseItemXml(it, defaultYearMonth) }
        return RtmsPage(code, msg, total, records)
    }

    private fun itemBlocks(xml: String): List<String> {
        val out = ArrayList<String>()
        val regex = Regex("<item>(.*?)</item>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        for (m in regex.findAll(xml)) out.add(m.groupValues[1])
        if (out.isEmpty()) {
            // <item /> 자기닫힘 등 빈 응답
            return out
        }
        return out
    }

    private fun parseItemXml(block: String, defaultYearMonth: YearMonth?): TradeRecord? =
        toRecord(
            aptName = firstTag(block, "aptNm"),
            excluUseAr = firstTag(block, "excluUseAr"),
            dealAmount = firstTag(block, "dealAmount"),
            year = firstTag(block, "dealYear"),
            month = firstTag(block, "dealMonth"),
            day = firstTag(block, "dealDay"),
            floor = firstTag(block, "floor"),
            umdNm = firstTag(block, "umdNm"),
            buildYear = firstTag(block, "buildYear"),
            cdealType = firstTag(block, "cdealType"),
            cdealDay = firstTag(block, "cdealDay"),
            dealingGbn = firstTag(block, "dealingGbn"),
            defaultYearMonth = defaultYearMonth
        )

    /** 태그 값 하나 — 없으면 빈 문자열. XML 엔티티와 CDATA 를 푼다. */
    fun firstTag(xml: String, tag: String): String {
        val regex = Regex("<$tag\\b[^>]*>(.*?)</$tag>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val m = regex.find(xml) ?: return ""
        return unescapeXml(m.groupValues[1]).trim()
    }

    fun unescapeXml(text: String): String {
        var s = text
        if (s.startsWith("<![CDATA[") && s.endsWith("]]>")) s = s.substring(9, s.length - 3)
        return s.replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&apos;", "'").replace("&#39;", "'")
            .replace("&amp;", "&")
    }

    // ── JSON ────────────────────────────────────────────────────────────

    private fun parseJson(body: String, defaultYearMonth: YearMonth?): RtmsPage {
        val root = MiniJson.parseObject(body) ?: return RtmsPage("", "JSON 해석 실패", 0, emptyList())
        val response = root["response"].asMap() ?: root
        val header = response["header"].asMap()
        val bodyMap = response["body"].asMap()
        val code = header?.str("resultCode").orEmpty()
        val msg = header?.str("resultMsg").orEmpty()
        val itemsNode = bodyMap?.get("items")
        val itemList: List<Any?> = when (val it = itemsNode) {
            null -> emptyList()
            is List<*> -> it
            is Map<*, *> -> {
                val inner = (it as Map<String, Any?>)["item"]
                when (inner) {
                    is List<*> -> inner
                    is Map<*, *> -> listOf(inner)
                    else -> emptyList()
                }
            }
            else -> emptyList()
        }
        val records = itemList.mapNotNull { node ->
            val m = node.asMap() ?: return@mapNotNull null
            toRecord(
                aptName = m.str("aptNm"),
                excluUseAr = m.str("excluUseAr"),
                dealAmount = m.str("dealAmount"),
                year = m.str("dealYear"),
                month = m.str("dealMonth"),
                day = m.str("dealDay"),
                floor = m.str("floor"),
                umdNm = m.str("umdNm"),
                buildYear = m.str("buildYear"),
                cdealType = m.str("cdealType"),
                cdealDay = m.str("cdealDay"),
                dealingGbn = m.str("dealingGbn"),
                defaultYearMonth = defaultYearMonth
            )
        }
        val total = bodyMap?.str("totalCount")?.toIntOrNull() ?: records.size
        return RtmsPage(code, msg, total, records)
    }

    // ── 공통 ────────────────────────────────────────────────────────────

    private fun toRecord(
        aptName: String,
        excluUseAr: String,
        dealAmount: String,
        year: String,
        month: String,
        day: String,
        floor: String,
        umdNm: String,
        buildYear: String,
        cdealType: String,
        cdealDay: String,
        dealingGbn: String = "",
        defaultYearMonth: YearMonth?
    ): TradeRecord? {
        val name = aptName.trim()
        if (name.isEmpty()) return null
        val amount = WonFormat.parseManWon(dealAmount) ?: return null
        val area = excluUseAr.replace(",", "").trim().toDoubleOrNull() ?: 0.0
        val date = buildDate(year, month, day, defaultYearMonth) ?: return null
        return TradeRecord(
            aptName = name,
            excluUseAr = area,
            dealAmountWon = amount,
            dealDate = date,
            floor = floor.trim().toIntOrNull() ?: 0,
            umdNm = umdNm.trim(),
            buildYear = buildYear.trim().toIntOrNull() ?: 0,
            canceled = cdealType.trim().isNotEmpty() || cdealDay.trim().isNotEmpty(),
            dealingGbn = dealingGbn.trim()
        )
    }

    private fun buildDate(year: String, month: String, day: String, fallback: YearMonth?): LocalDate? {
        val y = year.trim().toIntOrNull() ?: fallback?.year ?: return null
        val m = month.trim().toIntOrNull() ?: fallback?.monthValue ?: return null
        if (m !in 1..12) return null
        val d = day.trim().toIntOrNull() ?: 1
        val safeDay = d.coerceIn(1, java.time.YearMonth.of(y, m).lengthOfMonth())
        return try {
            LocalDate.of(y, m, safeDay)
        } catch (_: Exception) {
            null
        }
    }
}
