package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.model.Sido
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionCatalogTest {

    @Test
    fun `서울 25개 구 코드가 모두 5자리다`() {
        val seoul = RegionCatalog.of(Sido.SEOUL)
        assertEquals(25, seoul.size)
        assertTrue(seoul.all { it.lawdCd.length == 5 && it.lawdCd.all { c -> c.isDigit() } })
        assertEquals("11110", seoul.first().lawdCd)   // 종로구
        assertEquals("11740", seoul.last().lawdCd)    // 강동구
    }

    @Test
    fun `인천 11개 구군 코드 (2026-07-01 개편 반영)`() {
        val incheon = RegionCatalog.of(Sido.INCHEON)
        assertEquals(11, incheon.size)
        assertEquals("28177", RegionCatalog.find("28177")?.lawdCd)  // 미추홀구
        assertEquals("미추홀구", RegionCatalog.find("28177")?.name)
        assertEquals("28720", RegionCatalog.find("28720")?.lawdCd)  // 옹진군
    }

    @Test
    fun `2026 인천 행정개편 - 폐지 코드는 새 코드로 이어진다`() {
        // 옛 인천 서구(28260) → 서해구(28275) + 검단구(28290)
        assertTrue(RegionCatalog.isLegacy("28260"))
        assertEquals(listOf("28275", "28290"), RegionCatalog.aliasesOf("28260"))
        assertEquals("서해구", RegionCatalog.find("28275")?.name)
        assertEquals("검단구", RegionCatalog.find("28290")?.name)
        // 옛 인천 중구(28110) → 제물포구(28125) + 영종구(28155), 옛 동구(28140) → 제물포구
        assertEquals(listOf("28125", "28155"), RegionCatalog.aliasesOf("28110"))
        assertEquals(listOf("28125"), RegionCatalog.aliasesOf("28140"))
        assertEquals("제물포구", RegionCatalog.find("28125")?.name)

        // 예전에 저장된 선택값(28260)을 그대로 읽어도 새 두 구로 펼쳐진다
        val resolved = RegionCatalog.resolve(listOf("28260"))
        assertEquals(listOf("28275", "28290"), resolved.map { it.lawdCd })
        assertEquals(listOf("서해구", "검단구"), resolved.map { it.name })
        // 중구+동구를 함께 골랐어도 제물포구 중복 없이 정리된다
        assertEquals(listOf("28125", "28155"), RegionCatalog.resolve(listOf("28110", "28140")).map { it.lawdCd })
        assertTrue(RegionCatalog.legacyNotice("28260")!!.contains("서해구"))
    }

    @Test
    fun `경기 주요 시구 코드`() {
        val gyeonggi = RegionCatalog.of(Sido.GYEONGGI)
        assertTrue(gyeonggi.size >= 40)
        assertEquals("수원시 영통구", RegionCatalog.find("41117")?.name)
        assertEquals("성남시 분당구", RegionCatalog.find("41135")?.name)
        assertEquals("용인시 수지구", RegionCatalog.find("41465")?.name)
        assertEquals("부천시", RegionCatalog.find("41190")?.name)
    }

    @Test
    fun `단일 지역 선택`() {
        val picked = RegionCatalog.resolve(listOf("11680"))
        assertEquals(1, picked.size)
        assertEquals("강남구", picked.first().name)
        assertEquals(Sido.SEOUL, picked.first().sido)
        assertEquals("서울 강남구", picked.first().fullName)
    }

    @Test
    fun `여러 지역 중복 선택 - 카탈로그 순서로 정리되고 중복·오류 코드는 버린다`() {
        val picked = RegionCatalog.resolve(listOf("41135", "11680", "11680", "99999", "abc", "28185"))
        assertEquals(listOf("11680", "28185", "41135"), picked.map { it.lawdCd })
        assertEquals(listOf("강남구", "연수구", "성남시 분당구"), picked.map { it.name })
    }

    @Test
    fun `시도 전체 선택은 그 시도의 모든 코드`() {
        assertEquals(25, RegionCatalog.codesOf(Sido.SEOUL).size)
        assertEquals(11, RegionCatalog.codesOf(Sido.INCHEON).size)
        val gyeonggi = RegionCatalog.codesOf(Sido.GYEONGGI)
        assertTrue(gyeonggi.contains("41117"))
        assertTrue(gyeonggi.contains("41830"))
    }

    @Test
    fun `시도 단위 여러 개 선택 - 서울+인천`() {
        val codes = RegionCatalog.codesOf(Sido.SEOUL) + RegionCatalog.codesOf(Sido.INCHEON)
        val picked = RegionCatalog.resolve(codes)
        assertEquals(36, picked.size)
        assertTrue(picked.any { it.name == "강남구" })
        assertTrue(picked.any { it.name == "부평구" })
        assertTrue(picked.any { it.name == "서해구" })
    }

    @Test
    fun `저장 문자열 왕복`() {
        val picked = RegionCatalog.resolve(listOf("11110", "28185", "41111"))
        val joined = RegionCatalog.joinCodes(picked)
        assertEquals("11110,28185,41111", joined)
        assertEquals(picked.map { it.lawdCd }, RegionCatalog.parseCodes(joined))
    }

    @Test
    fun `없는 코드는 null 이고 빈 선택은 빈 목록`() {
        assertNull(RegionCatalog.find("00000"))
        assertTrue(RegionCatalog.resolve(emptyList()).isEmpty())
        assertTrue(RegionCatalog.parseCodes(null).isEmpty())
    }
}
