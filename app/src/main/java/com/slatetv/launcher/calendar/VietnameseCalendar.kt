package com.slatetv.launcher.calendar

import java.util.Calendar
import java.util.Locale
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin

data class LunarDate(
    val day: Int,
    val month: Int,
    val year: Int,
    val isLeapMonth: Boolean
)

data class CalendarDisplayInfo(
    val gregorianLine: String,
    val lunarLine: String,
    val eventLine: String,
    val hasTodayEvent: Boolean
)

/**
 * Exact Vietnamese Lunar Calendar (UTC+7 Hanoi standard, Hồ Ngọc Đức / Meeus astronomical algorithm),
 * 24 Solar Terms (Tiết khí), and curated traditional Vietnamese & major international holidays.
 * Supports both Vietnamese and English display formatting, 100% offline.
 */
object VietnameseCalendar {

    private const val VN_TIMEZONE = 7.0
    private const val UPCOMING_LOOKAHEAD_DAYS = 45

    private val CAN = arrayOf(
        "Giáp", "Ất", "Bính", "Đinh", "Mậu", "Kỷ", "Canh", "Tân", "Nhâm", "Quý"
    )
    private val CHI = arrayOf(
        "Tý", "Sửu", "Dần", "Mão", "Thìn", "Tỵ", "Ngọ", "Mùi", "Thân", "Dậu", "Tuất", "Hợi"
    )
    private val WEEKDAYS_VI = arrayOf(
        "Chủ Nhật", "Thứ Hai", "Thứ Ba", "Thứ Tư", "Thứ Năm", "Thứ Sáu", "Thứ Bảy"
    )
    private val WEEKDAYS_EN = arrayOf(
        "Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"
    )
    private val MONTHS_EN = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    )

    // 24 Solar Terms indexed by floor(sunLongitudeDeg / 15) where 0° = Vernal Equinox
    private val SOLAR_TERMS_VI = arrayOf(
        "Xuân Phân", "Thanh Minh", "Cốc Vũ", "Lập Hạ", "Tiểu Mãn", "Mang Chủng",
        "Hạ Chí", "Tiểu Thử", "Đại Thử", "Lập Thu", "Xử Thử", "Bạch Lộ",
        "Thu Phân", "Hàn Lộ", "Sương Giáng", "Lập Đông", "Tiểu Tuyết", "Đại Tuyết",
        "Đông Chí", "Tiểu Hàn", "Đại Hàn", "Lập Xuân", "Vũ Thủy", "Kinh Trập"
    )
    private val SOLAR_TERMS_EN = arrayOf(
        "Vernal Equinox", "Qingming", "Grain Rain", "Start of Summer", "Grain Buds", "Grain in Ear",
        "Summer Solstice", "Minor Heat", "Major Heat", "Start of Autumn", "End of Heat", "White Dew",
        "Autumnal Equinox", "Cold Dew", "Frost's Descent", "Start of Winter", "Minor Snow", "Major Snow",
        "Winter Solstice", "Minor Cold", "Major Cold", "Start of Spring", "Rain Water", "Awakening of Insects"
    )

    fun getDisplayInfo(
        cal: Calendar = Calendar.getInstance(),
        isEnglish: Boolean = false
    ): CalendarDisplayInfo {
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val month = cal.get(Calendar.MONTH) + 1
        val year = cal.get(Calendar.YEAR)
        val dowIndex = (cal.get(Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)

        val lunar = convertSolar2Lunar(day, month, year, VN_TIMEZONE)
        val gregorianLine = if (isEnglish) {
            String.format(
                Locale.US,
                "%s, %s %d, %04d",
                WEEKDAYS_EN[dowIndex],
                MONTHS_EN[(month - 1).coerceIn(0, 11)],
                day,
                year
            )
        } else {
            String.format(Locale.US, "%s, %02d/%02d/%04d", WEEKDAYS_VI[dowIndex], day, month, year)
        }
        val lunarLine = formatLunarDate(lunar, isEnglish)

        val todayEvents = getEventsForDate(day, month, year, lunar, isEnglish)
        if (todayEvents.isNotEmpty()) {
            val prefix = if (isEnglish) "Today" else "Hôm nay"
            return CalendarDisplayInfo(
                gregorianLine = gregorianLine,
                lunarLine = lunarLine,
                eventLine = "$prefix: ${todayEvents.joinToString(" • ")}",
                hasTodayEvent = true
            )
        }

        // Pure integer JDN lookahead (immune to DST anomalies and avoids Calendar allocations)
        val baseJdn = jdFromDate(day, month, year)
        for (offset in 1..UPCOMING_LOOKAHEAD_DAYS) {
            val (d, m, y) = jdToDate(baseJdn + offset)
            val l = convertSolar2Lunar(d, m, y, VN_TIMEZONE)
            val upcoming = getEventsForDate(d, m, y, l, isEnglish)
            if (upcoming.isNotEmpty()) {
                val whenText = if (isEnglish) {
                    if (offset == 1) "tomorrow" else "in $offset days"
                } else {
                    when (offset) {
                        1 -> "ngày mai"
                        2 -> "ngày kia"
                        else -> "còn $offset ngày"
                    }
                }
                val prefix = if (isEnglish) "Upcoming" else "Sắp tới"
                return CalendarDisplayInfo(
                    gregorianLine = gregorianLine,
                    lunarLine = lunarLine,
                    eventLine = "$prefix: ${upcoming.first()} ($whenText)",
                    hasTodayEvent = false
                )
            }
        }

        val fallbackEvent = if (isEnglish) {
            "Year of ${getYearCanChi(lunar.year)}"
        } else {
            "Năm ${getYearCanChi(lunar.year)}"
        }
        return CalendarDisplayInfo(
            gregorianLine = gregorianLine,
            lunarLine = lunarLine,
            eventLine = fallbackEvent,
            hasTodayEvent = false
        )
    }

    fun formatLunarDate(lunar: LunarDate, isEnglish: Boolean = false): String {
        if (isEnglish) {
            val leapSuffix = if (lunar.isLeapMonth) " (Leap)" else ""
            return "Lunar: Day ${lunar.day}, Month ${lunar.month}$leapSuffix • ${getYearCanChi(lunar.year)}"
        }
        val dayLabel = when {
            lunar.day == 15 -> "Rằm (15)"
            lunar.day in 1..10 -> "Mùng ${lunar.day}"
            else -> "${lunar.day}"
        }
        val monthLabel = when {
            lunar.isLeapMonth -> "tháng ${lunar.month} nhuận"
            lunar.month == 1 -> "tháng Giêng"
            lunar.month == 12 -> "tháng Chạp"
            else -> "tháng ${lunar.month}"
        }
        return "Âm lịch: $dayLabel $monthLabel, năm ${getYearCanChi(lunar.year)}"
    }

    fun getYearCanChi(lunarYear: Int): String {
        val can = CAN[(lunarYear + 6).mod(10)]
        val chi = CHI[(lunarYear + 8).mod(12)]
        return "$can $chi"
    }

    fun getEventsForDate(
        dd: Int,
        mm: Int,
        yy: Int,
        lunar: LunarDate,
        isEnglish: Boolean = false
    ): List<String> {
        val events = mutableListOf<String>()

        // 1. Traditional Vietnamese Lunar holidays (skip leap-month duplicates for fixed festivals)
        var hasNamedLunarFestival = false
        if (!lunar.isLeapMonth) {
            val lunarEvent = if (isEnglish) {
                when (lunar.month to lunar.day) {
                    1 to 1 -> "Lunar New Year (Tết Day 1)"
                    1 to 2 -> "Lunar New Year (Tết Day 2)"
                    1 to 3 -> "Lunar New Year (Tết Day 3)"
                    1 to 15 -> "Lantern Festival (First Full Moon)"
                    3 to 3 -> "Cold Food Festival"
                    3 to 10 -> "Hung Kings' Commemoration Day"
                    4 to 15 -> "Vesak (Buddha's Birthday)"
                    5 to 5 -> "Doan Ngo Festival"
                    7 to 15 -> "Vu Lan Festival"
                    8 to 15 -> "Mid-Autumn Festival"
                    9 to 9 -> "Double Ninth Festival"
                    10 to 10 -> "Double Tenth Festival"
                    12 to 23 -> "Kitchen Gods Day"
                    else -> null
                }
            } else {
                when (lunar.month to lunar.day) {
                    1 to 1 -> "Tết Nguyên Đán (Mùng 1)"
                    1 to 2 -> "Mùng 2 Tết Nguyên Đán"
                    1 to 3 -> "Mùng 3 Tết Nguyên Đán"
                    1 to 15 -> "Tết Nguyên Tiêu (Rằm tháng Giêng)"
                    3 to 3 -> "Tết Hàn Thực"
                    3 to 10 -> "Giỗ Tổ Hùng Vương"
                    4 to 15 -> "Lễ Phật Đản"
                    5 to 5 -> "Tết Đoan Ngọ"
                    7 to 15 -> "Lễ Vu Lan (Rằm tháng Bảy)"
                    8 to 15 -> "Tết Trung Thu"
                    9 to 9 -> "Tết Trùng Cửu"
                    10 to 10 -> "Tết Trùng Thập"
                    12 to 23 -> "Ông Công Ông Táo"
                    else -> null
                }
            }
            if (lunarEvent != null) {
                events.add(lunarEvent)
                hasNamedLunarFestival = true
            }

            // Dynamic Tất Niên / Giao Thừa check (whether month 12 has 29 or 30 days)
            if (lunar.month == 12 && lunar.day >= 29) {
                val tomorrowJdn = jdFromDate(dd, mm, yy) + 1
                val (td, tm, ty) = jdToDate(tomorrowJdn)
                val tomorrowLunar = convertSolar2Lunar(td, tm, ty, VN_TIMEZONE)
                if (tomorrowLunar.month == 1 && tomorrowLunar.day == 1 && !tomorrowLunar.isLeapMonth) {
                    events.add(if (isEnglish) "Lunar New Year's Eve" else "Tất Niên • Đêm Giao Thừa")
                    hasNamedLunarFestival = true
                }
            }
        }

        // 2. Generic Mùng 1 & Rằm (important for Vietnamese elders even if coinciding with solar holidays)
        if (!hasNamedLunarFestival) {
            when (lunar.day) {
                1 -> events.add(if (isEnglish) "New Moon (1st of Lunar Month)" else "Mùng 1 đầu tháng")
                15 -> events.add(if (isEnglish) "Full Moon (15th of Lunar Month)" else "Ngày Rằm")
            }
        }

        // 3. Traditional Vietnamese & major international Gregorian holidays
        val solarEvent = if (isEnglish) {
            when (mm to dd) {
                1 to 1 -> "New Year's Day"
                2 to 3 -> "CPV Founding Day"
                2 to 27 -> "Vietnamese Doctors' Day"
                3 to 8 -> "International Women's Day"
                3 to 26 -> "Youth Union Founding Day"
                4 to 30 -> "Reunification Day"
                5 to 1 -> "International Workers' Day"
                5 to 19 -> "President Ho Chi Minh's Birthday"
                6 to 1 -> "International Children's Day"
                6 to 28 -> "Vietnamese Family Day"
                7 to 27 -> "War Invalids & Martyrs Day"
                8 to 19 -> "August Revolution Day"
                9 to 2 -> "Vietnam National Day"
                10 to 1 -> "International Day of Older Persons"
                10 to 10 -> "Hanoi Liberation Day"
                10 to 13 -> "Vietnamese Entrepreneurs' Day"
                10 to 20 -> "Vietnamese Women's Day"
                11 to 20 -> "Vietnamese Teachers' Day"
                12 to 22 -> "Vietnam People's Army Day"
                12 to 24 -> "Christmas Eve"
                12 to 25 -> "Christmas Day"
                else -> null
            }
        } else {
            when (mm to dd) {
                1 to 1 -> "Tết Dương lịch"
                2 to 3 -> "Ngày thành lập Đảng CSVN"
                2 to 27 -> "Ngày Thầy thuốc Việt Nam"
                3 to 8 -> "Ngày Quốc tế Phụ nữ"
                3 to 26 -> "Ngày thành lập Đoàn TNCS HCM"
                4 to 30 -> "Ngày Giải phóng miền Nam 30/4"
                5 to 1 -> "Ngày Quốc tế Lao động"
                5 to 19 -> "Ngày sinh Chủ tịch Hồ Chí Minh"
                6 to 1 -> "Ngày Quốc tế Thiếu nhi"
                6 to 28 -> "Ngày Gia đình Việt Nam"
                7 to 27 -> "Ngày Thương binh - Liệt sĩ"
                8 to 19 -> "Cách mạng Tháng Tám"
                9 to 2 -> "Ngày Quốc khánh Việt Nam"
                10 to 1 -> "Ngày Quốc tế Người cao tuổi"
                10 to 10 -> "Ngày Giải phóng Thủ đô"
                10 to 13 -> "Ngày Doanh nhân Việt Nam"
                10 to 20 -> "Ngày Phụ nữ Việt Nam"
                11 to 20 -> "Ngày Nhà giáo Việt Nam"
                12 to 22 -> "Ngày thành lập QĐND Việt Nam"
                12 to 24 -> "Đêm Giáng sinh"
                12 to 25 -> "Lễ Giáng sinh"
                else -> null
            }
        }
        if (solarEvent != null) {
            events.add(solarEvent)
        }

        // 4. 24 Traditional Solar Terms (Tiết khí)
        val solarTerm = getSolarTermForDate(dd, mm, yy, isEnglish)
        if (solarTerm != null) {
            events.add(if (isEnglish) solarTerm else "Tiết $solarTerm")
        }

        return events
    }

    fun getSolarTermForDate(
        dd: Int,
        mm: Int,
        yy: Int,
        isEnglish: Boolean = false
    ): String? {
        val jdn = jdFromDate(dd, mm, yy)
        val degStart = sunLongitudeDegrees(jdn.toDouble() - 0.5 - VN_TIMEZONE / 24.0)
        val degEnd = sunLongitudeDegrees((jdn + 1).toDouble() - 0.5 - VN_TIMEZONE / 24.0)
        val sectorStart = floor(degStart / 15.0).toInt().mod(24)
        val sectorEnd = floor(degEnd / 15.0).toInt().mod(24)
        if (sectorStart == sectorEnd) return null
        return if (isEnglish) SOLAR_TERMS_EN[sectorEnd] else SOLAR_TERMS_VI[sectorEnd]
    }

    // --- Hồ Ngọc Đức Astronomical Lunar Calendar Core (UTC+7) ---

    fun jdFromDate(dd: Int, mm: Int, yy: Int): Int {
        val a = (14 - mm) / 12
        val y = yy + 4800 - a
        val m = mm + 12 * a - 3
        var jd = dd + (153 * m + 2) / 5 + 365 * y + y / 4 - y / 100 + y / 400 - 32045
        if (jd < 2299161) {
            jd = dd + (153 * m + 2) / 5 + 365 * y + y / 4 - 32083
        }
        return jd
    }

    internal fun jdToDate(jd: Int): Triple<Int, Int, Int> {
        val a: Int
        val b: Int
        val c: Int
        if (jd > 2299160) {
            a = jd + 32044
            b = (4 * a + 3) / 146097
            c = a - (b * 146097) / 4
        } else {
            b = 0
            c = jd + 32082
        }
        val d = (4 * c + 3) / 1461
        val e = c - (1461 * d) / 4
        val m = (5 * e + 2) / 153
        val day = e - (153 * m + 2) / 5 + 1
        val month = m + 3 - 12 * (m / 10)
        val year = b * 100 + d - 4800 + m / 10
        return Triple(day, month, year)
    }

    private fun newMoon(k: Int): Double {
        val t = k / 1236.85
        val t2 = t * t
        val t3 = t2 * t
        val dr = PI / 180.0
        var jd1 = 2415020.75933 + 29.53058868 * k + 0.0001178 * t2 - 0.000000155 * t3
        jd1 += 0.00033 * sin((166.56 + 132.87 * t - 0.009173 * t2) * dr)
        val m = 359.2242 + 29.10535608 * k - 0.0000333 * t2 - 0.00000347 * t3
        val mpr = 306.0253 + 385.81691806 * k + 0.0107306 * t2 + 0.00001236 * t3
        val f = 21.2964 + 390.67050646 * k - 0.0016528 * t2 - 0.00000239 * t3
        var c1 = (0.1734 - 0.000393 * t) * sin(m * dr) + 0.0021 * sin(2 * dr * m)
        c1 = c1 - 0.4068 * sin(mpr * dr) + 0.0161 * sin(dr * 2 * mpr)
        c1 -= 0.0004 * sin(dr * 3 * mpr)
        c1 = c1 + 0.0104 * sin(dr * 2 * f) - 0.0051 * sin(dr * (m + mpr))
        c1 = c1 - 0.0074 * sin(dr * (m - mpr)) + 0.0004 * sin(dr * (2 * f + m))
        c1 = c1 - 0.0004 * sin(dr * (2 * f - m)) - 0.0006 * sin(dr * (2 * f + mpr))
        c1 = c1 + 0.0010 * sin(dr * (2 * f - mpr)) + 0.0005 * sin(dr * (2 * mpr + m))
        val deltaT = if (t < -11) {
            0.001 + 0.000839 * t + 0.0002261 * t2 - 0.00000845 * t3 - 0.000000081 * t * t3
        } else {
            -0.000278 + 0.000265 * t + 0.000262 * t2
        }
        return jd1 + c1 - deltaT
    }

    private fun sunLongitudeDegrees(jdn: Double): Double {
        val t = (jdn - 2451545.0) / 36525.0
        val t2 = t * t
        val dr = PI / 180.0
        val m = 357.52910 + 35999.05030 * t - 0.0001559 * t2 - 0.00000048 * t * t2
        val l0 = 280.46645 + 36000.76983 * t + 0.0003032 * t2
        var dl = (1.914600 - 0.004817 * t - 0.000014 * t2) * sin(dr * m)
        dl += (0.019993 - 0.000101 * t) * sin(dr * 2 * m) + 0.000290 * sin(dr * 3 * m)
        var l = l0 + dl
        l -= 360.0 * floor(l / 360.0)
        return l
    }

    private fun getSunLongitude(dayNumber: Int, timeZone: Double): Int {
        val deg = sunLongitudeDegrees(dayNumber.toDouble() - 0.5 - timeZone / 24.0)
        return floor(deg / 30.0).toInt()
    }

    private fun getNewMoonDay(k: Int, timeZone: Double): Int {
        return floor(newMoon(k) + 0.5 + timeZone / 24.0).toInt()
    }

    private fun getLunarMonth11(yy: Int, timeZone: Double): Int {
        val dec31 = jdFromDate(31, 12, yy)
        var k = floor((dec31 - 2415021.076998695) / 29.530588853).toInt()
        while (getNewMoonDay(k + 1, timeZone) <= dec31) {
            k++
        }
        var nm = getNewMoonDay(k, timeZone)
        while (nm > dec31 || getSunLongitude(nm, timeZone) >= 9) {
            k--
            nm = getNewMoonDay(k, timeZone)
        }
        return nm
    }

    private fun getLeapMonthOffset(a11: Int, timeZone: Double): Int {
        val k = floor((a11 - 2415021.076998695) / 29.530588853 + 0.5).toInt()
        var last: Int
        var i = 1
        var arc = getSunLongitude(getNewMoonDay(k + i, timeZone), timeZone)
        do {
            last = arc
            i++
            arc = getSunLongitude(getNewMoonDay(k + i, timeZone), timeZone)
        } while (arc != last && i < 14)
        return i - 1
    }

    fun convertSolar2Lunar(dd: Int, mm: Int, yy: Int, timeZone: Double = VN_TIMEZONE): LunarDate {
        val dayNumber = jdFromDate(dd, mm, yy)
        var k = floor((dayNumber - 2415021.076998695) / 29.530588853).toInt() + 1
        while (getNewMoonDay(k + 1, timeZone) <= dayNumber) {
            k++
        }
        var monthStart = getNewMoonDay(k, timeZone)
        while (monthStart > dayNumber) {
            k--
            monthStart = getNewMoonDay(k, timeZone)
        }
        var a11 = getLunarMonth11(yy, timeZone)
        var b11 = a11
        val lunarYear: Int
        if (a11 >= monthStart) {
            lunarYear = yy
            a11 = getLunarMonth11(yy - 1, timeZone)
        } else {
            lunarYear = yy + 1
            b11 = getLunarMonth11(yy + 1, timeZone)
        }
        val lunarDay = dayNumber - monthStart + 1
        val diff = floor((monthStart - a11) / 29.0).toInt()
        var lunarLeap = false
        var lunarMonth = diff + 11
        if (b11 - a11 > 365) {
            val leapMonthDiff = getLeapMonthOffset(a11, timeZone)
            if (diff >= leapMonthDiff) {
                lunarMonth = diff + 10
                if (diff == leapMonthDiff) {
                    lunarLeap = true
                }
            }
        }
        if (lunarMonth > 12) {
            lunarMonth -= 12
        }
        if (lunarMonth >= 11 && diff < 4) {
            return LunarDate(lunarDay, lunarMonth, lunarYear - 1, lunarLeap)
        }
        return LunarDate(lunarDay, lunarMonth, lunarYear, lunarLeap)
    }
}
