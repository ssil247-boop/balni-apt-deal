package com.balni.aptdeal.shared.calc

/** 금액(원) → 한국어 표기. 예) 1,230,000,000 → "12억 3,000만원" */
object WonFormat {

    private const val EOK = 100_000_000L
    private const val MAN = 10_000L

    fun format(won: Long): String {
        if (won == 0L) return "0원"
        val sign = if (won < 0) "-" else ""
        val v = if (won < 0) -won else won
        val eok = v / EOK
        val man = (v % EOK) / MAN
        val rest = v % MAN
        val sb = StringBuilder(sign)
        when {
            eok > 0 -> {
                sb.append("${eok}억")
                if (man > 0) sb.append(" ${thousands(man)}만원")
                else sb.append("원")
            }
            man > 0 -> {
                sb.append("${thousands(man)}만원")
                if (rest > 0) sb.append(" ${thousands(rest)}원")
            }
            else -> sb.append("${thousands(rest)}원")
        }
        return sb.toString()
    }

    /** 짧은 표기 — 예) 1,230,000,000 → "12.3억" / 85,000,000 → "8,500만" */
    fun short(won: Long): String {
        if (won == 0L) return "0원"
        val v = if (won < 0) -won else won
        val sign = if (won < 0) "-" else ""
        return when {
            v >= EOK -> {
                val eok = Math.round(v.toDouble() / EOK * 10) / 10.0
                if (eok == eok.toLong().toDouble()) "$sign${eok.toLong()}억"
                else "$sign${eok}억"
            }
            v >= MAN -> "$sign${thousands(v / MAN)}만"
            else -> "$sign${thousands(v)}원"
        }
    }

    /** 12,300 처럼 천 단위 쉼표. 실거래가 XML 의 `12,300`(만원) 도 이 형태다. */
    fun thousands(value: Long): String {
        val s = value.toString()
        val sb = StringBuilder()
        for ((i, c) in s.withIndex()) {
            if (i > 0 && (s.length - i) % 3 == 0) sb.append(',')
            sb.append(c)
        }
        return sb.toString()
    }

    /**
     * 실거래가 XML·블로그 글에서 나오는 금액 문자열을 원 단위로 바꾼다.
     * "12,300" + unit=만원 → 123,000,000 / "8억 5,000" → 850,000,000 / "8.5억" → 850,000,000
     */
    fun parseKoreanAmount(raw: String): Long? {
        val text = raw.trim().replace(" ", "")
        if (text.isEmpty()) return null
        Regex("^(\\d+(?:\\.\\d+)?)억(?:원)?$").find(text)?.let { m ->
            val eok = m.groupValues[1].toDouble()
            return (eok * EOK).toLong()
        }
        Regex("^(\\d+(?:\\.\\d+)?)억(\\d[\\d,]*)만?(?:원)?$").find(text)?.let { m ->
            val eok = (m.groupValues[1].toDouble() * EOK).toLong()
            val man = m.groupValues[2].replace(",", "").toLongOrNull() ?: 0L
            return eok + man * MAN
        }
        Regex("^(\\d+(?:\\.\\d+)?)억(\\d[\\d,]*)$").find(text)?.let { m ->
            val eok = (m.groupValues[1].toDouble() * EOK).toLong()
            val tail = m.groupValues[2].replace(",", "").toLongOrNull() ?: 0L
            return eok + tail
        }
        Regex("^(\\d[\\d,]*)만(?:원)?$").find(text)?.let { m ->
            return m.groupValues[1].replace(",", "").toLongOrNull()?.times(MAN)
        }
        Regex("^(\\d[\\d,]*)원$").find(text)?.let { m ->
            return m.groupValues[1].replace(",", "").toLongOrNull()
        }
        Regex("^(\\d+(?:\\.\\d+)?)$").find(text)?.let { m ->
            return m.groupValues[1].toDouble().toLong()
        }
        return null
    }

    /** 실거래가 XML 의 `dealAmount`(만원 단위 문자열, 예 "12,300") → 원 */
    fun parseManWon(raw: String?): Long? {
        val cleaned = raw.orEmpty().trim().replace(",", "").replace(" ", "")
        val n = cleaned.toLongOrNull() ?: return null
        if (n <= 0L) return null
        return n * MAN
    }

    /** "123,000,000" 같은 순수 숫자도 받아들인다. */
    fun parseWonInput(raw: String): Long? {
        val cleaned = raw.trim().replace(",", "").replace("원", "").replace(" ", "")
        if (cleaned.isEmpty()) return null
        return parseKoreanAmount(cleaned) ?: cleaned.toLongOrNull()
    }
}
