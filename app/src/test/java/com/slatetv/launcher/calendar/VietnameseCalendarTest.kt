package com.slatetv.launcher.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class VietnameseCalendarTest {

    @Test
    fun verifyKnownVietnameseLunarDatesAndUtc7Divergences() {
        // Famous Vietnam (UTC+7) vs China (UTC+8) Tết divergence:
        // Tết Ất Sửu 1985 in Vietnam was 21/01/1985 (1/1/1985 âm lịch)
        val tet1985 = VietnameseCalendar.convertSolar2Lunar(21, 1, 1985)
        assertEquals(LunarDate(1, 1, 1985, false), tet1985)
        assertEquals("Ất Sửu", VietnameseCalendar.getYearCanChi(tet1985.year))

        // Tết Đinh Hợi 2007 in Vietnam was 17/02/2007 (China was 18/02/2007)
        val tet2007 = VietnameseCalendar.convertSolar2Lunar(17, 2, 2007)
        assertEquals(LunarDate(1, 1, 2007, false), tet2007)
        assertEquals("Đinh Hợi", VietnameseCalendar.getYearCanChi(tet2007.year))

        // Tết Ất Tỵ 2025: 29/01/2025
        val tet2025 = VietnameseCalendar.convertSolar2Lunar(29, 1, 2025)
        assertEquals(LunarDate(1, 1, 2025, false), tet2025)
        assertEquals("Ất Tỵ", VietnameseCalendar.getYearCanChi(tet2025.year))

        // Tết Bính Ngọ 2026: 17/02/2026
        val tet2026 = VietnameseCalendar.convertSolar2Lunar(17, 2, 2026)
        assertEquals(LunarDate(1, 1, 2026, false), tet2026)
        assertEquals("Bính Ngọ", VietnameseCalendar.getYearCanChi(tet2026.year))

        // 18/12/2026 = Mùng 10 tháng 11 năm Bính Ngọ
        val dec18 = VietnameseCalendar.convertSolar2Lunar(18, 12, 2026)
        assertEquals(LunarDate(10, 11, 2026, false), dec18)

        // Tết Đinh Mùi 2027: 06/02/2027
        val tet2027 = VietnameseCalendar.convertSolar2Lunar(6, 2, 2027)
        assertEquals(LunarDate(1, 1, 2027, false), tet2027)
        assertEquals("Đinh Mùi", VietnameseCalendar.getYearCanChi(tet2027.year))

        // Tết Canh Tuất 2030 in Vietnam: 02/02/2030 (China: 03/02/2030)
        val tet2030 = VietnameseCalendar.convertSolar2Lunar(2, 2, 2030)
        assertEquals(LunarDate(1, 1, 2030, false), tet2030)
        assertEquals("Canh Tuất", VietnameseCalendar.getYearCanChi(tet2030.year))
    }

    @Test
    fun verifyTwoHundredYearsCalendarInvariants_1900_to_2100() {
        val startJdn = VietnameseCalendar.jdFromDate(1, 1, 1900)
        val endJdn = VietnameseCalendar.jdFromDate(31, 12, 2100)

        var prevLunar: LunarDate? = null
        var currentMonthLength = 0

        for (jdn in startJdn..endJdn) {
            val (dd, mm, yy) = VietnameseCalendar.jdToDate(jdn)
            // Verify JDN round-trip identity on every day
            assertEquals("JDN round-trip failed on $dd/$mm/$yy", jdn, VietnameseCalendar.jdFromDate(dd, mm, yy))

            val cur = VietnameseCalendar.convertSolar2Lunar(dd, mm, yy)
            assertTrue("Invalid lunar day ${cur.day} on $dd/$mm/$yy", cur.day in 1..30)
            assertTrue("Invalid lunar month ${cur.month} on $dd/$mm/$yy", cur.month in 1..12)

            val prev = prevLunar
            if (prev == null) {
                currentMonthLength = cur.day
            } else if (cur.day > 1) {
                assertEquals("Non-consecutive lunar day on $dd/$mm/$yy", prev.day + 1, cur.day)
                assertEquals(prev.month, cur.month)
                assertEquals(prev.year, cur.year)
                assertEquals(prev.isLeapMonth, cur.isLeapMonth)
                currentMonthLength++
            } else {
                // New lunar month started (cur.day == 1)
                if (prev.year > 1900 || prev.month > 1) {
                    assertTrue(
                        "Invalid lunar month length $currentMonthLength ending before $dd/$mm/$yy",
                        currentMonthLength == 29 || currentMonthLength == 30
                    )
                }
                if (cur.isLeapMonth) {
                    // Leap month must repeat the exact preceding regular month
                    assertFalse("Consecutive leap months at $dd/$mm/$yy", prev.isLeapMonth)
                    assertEquals("Leap month mismatch at $dd/$mm/$yy", prev.month, cur.month)
                    assertEquals(prev.year, cur.year)
                } else {
                    val expectedMonth = if (prev.month == 12) 1 else prev.month + 1
                    assertEquals("Unexpected month transition at $dd/$mm/$yy", expectedMonth, cur.month)
                    if (expectedMonth == 1) {
                        assertEquals(prev.year + 1, cur.year)
                    } else {
                        assertEquals(prev.year, cur.year)
                    }
                }
                currentMonthLength = 1
            }
            prevLunar = cur
        }
    }

    @Test
    fun verifyGiaoThuaSolarTermsAndCoincidingHolidays() {
        // 05/02/2027 = Giao Thừa (29 Tết — tháng Chạp 2026 thiếu)
        val giaoThua2027 = VietnameseCalendar.convertSolar2Lunar(5, 2, 2027)
        assertEquals(29, giaoThua2027.day)
        assertEquals(12, giaoThua2027.month)
        assertFalse(giaoThua2027.isLeapMonth)
        val giaoThuaEvents = VietnameseCalendar.getEventsForDate(5, 2, 2027, giaoThua2027)
        assertTrue(giaoThuaEvents.any { it.contains("Giao Thừa") })

        // Winter Solstice 2026 in UTC+7 is 22/12/2026 -> Tiết Đông Chí + QĐND VN
        val dec22 = VietnameseCalendar.convertSolar2Lunar(22, 12, 2026)
        val dec22Events = VietnameseCalendar.getEventsForDate(22, 12, 2026, dec22)
        assertTrue("Expected Tiết Đông Chí in $dec22Events", dec22Events.any { it.contains("Đông Chí") })
        assertTrue("Expected QĐND in $dec22Events", dec22Events.any { it.contains("QĐND") })

        // When Mùng 1 or Rằm coincides with a Gregorian holiday, BOTH must be preserved
        val syntheticRamOnNationalDay = LunarDate(day = 15, month = 6, year = 2026, isLeapMonth = false)
        val combined = VietnameseCalendar.getEventsForDate(2, 9, 2026, syntheticRamOnNationalDay)
        assertTrue(combined.any { it.contains("Ngày Rằm") })
        assertTrue(combined.any { it.contains("Quốc khánh") })
    }

    @Test
    fun verifyAsciiDigitsUnderNonLatinDefaultLocale() {
        val prevLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-SA"))
            val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Ho_Chi_Minh")).apply {
                set(2026, Calendar.DECEMBER, 19, 10, 0, 0)
            }
            val info = VietnameseCalendar.getDisplayInfo(cal, isEnglish = false)
            assertTrue("Expected ASCII digits in ${info.gregorianLine}", info.gregorianLine.contains("19/12/2026"))

            val infoEn = VietnameseCalendar.getDisplayInfo(cal, isEnglish = true)
            assertEquals("Saturday, Dec 19, 2026", infoEn.gregorianLine)
            assertTrue("Expected English lunar line: ${infoEn.lunarLine}", infoEn.lunarLine.startsWith("Lunar: Day 11, Month 11"))
            assertTrue("Expected English upcoming prefix: ${infoEn.eventLine}", infoEn.eventLine.startsWith("Upcoming:"))
        } finally {
            Locale.setDefault(prevLocale)
        }
    }
}
