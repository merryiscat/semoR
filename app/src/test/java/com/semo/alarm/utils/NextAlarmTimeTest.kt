package com.semo.alarm.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** 2025-09-10은 수요일이다. */
class NextAlarmTimeTest {

    private val seoul = TimeZone.getTimeZone("Asia/Seoul")
    private val newYork = TimeZone.getTimeZone("America/New_York")

    private fun format(zone: TimeZone) =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).apply { timeZone = zone }

    private fun assertNext(
        expected: String,
        now: String,
        time: String,
        days: String,
        zone: TimeZone = seoul
    ) {
        val (hour, minute) = time.split(":").map { it.toInt() }
        val nowMillis = format(zone).parse(now)!!.time
        val next = nextAlarmTimeMillis(nowMillis, hour, minute, days, zone)
        assertEquals("$expected:00.000", format(zone).format(next))
        assertTrue(next > nowMillis)
    }

    // --- 한 번만 ---

    @Test
    fun once_laterToday() =
        assertNext("2025-09-10 07:00", "2025-09-10 06:59:59.999", "07:00", "once")

    @Test
    fun once_alreadyPassed_isTomorrow() =
        assertNext("2025-09-11 07:00", "2025-09-10 07:00:01.000", "07:00", "once")

    @Test
    fun once_exactlyNow_isTomorrow() =
        assertNext("2025-09-11 07:00", "2025-09-10 07:00:00.000", "07:00", "once")

    @Test
    fun once_passedOnLastDayOfYear_isNewYear() =
        assertNext("2026-01-01 07:00", "2025-12-31 08:00:00.000", "07:00", "once")

    @Test
    fun countRepeat_isScheduledLikeOnce() {
        assertNext("2025-09-10 07:00", "2025-09-10 06:00:00.000", "07:00", "twice")
        assertNext("2025-09-11 07:00", "2025-09-10 08:00:00.000", "07:00", "thrice")
    }

    @Test
    fun emptyDays_isScheduledLikeOnce() =
        assertNext("2025-09-11 07:00", "2025-09-10 08:00:00.000", "07:00", "")

    // --- 요일 반복 ---

    @Test
    fun repeat_todaySelectedAndNotPassed_isToday() =
        assertNext("2025-09-10 07:00", "2025-09-10 06:00:00.000", "07:00", "wed")

    @Test
    fun repeat_otherDay_skipsUnselectedDays() =
        assertNext("2025-09-15 07:00", "2025-09-10 06:00:00.000", "07:00", "mon")

    @Test
    fun repeat_onlyTodaySelectedAndPassed_isNextWeek() =
        assertNext("2025-09-17 07:00", "2025-09-10 07:00:00.000", "07:00", "wed")

    @Test
    fun repeat_picksNearestRegardlessOfListOrder() {
        assertNext("2025-09-12 07:00", "2025-09-10 08:00:00.000", "07:00", "mon,wed,fri")
        assertNext("2025-09-12 07:00", "2025-09-10 08:00:00.000", "07:00", "fri,mon,wed")
    }

    @Test
    fun repeat_weekdays_skipWeekend() =
        assertNext("2025-09-15 07:00", "2025-09-12 07:00:05.000", "07:00", "mon,tue,wed,thu,fri")

    @Test
    fun repeat_everyDayKeyMapsToItsDay() {
        // 2025-09-07(일)부터 한 주
        listOf("sun", "mon", "tue", "wed", "thu", "fri", "sat").forEachIndexed { index, key ->
            assertNext("2025-09-%02d 07:00".format(7 + index), "2025-09-06 08:00:00.000", "07:00", key)
        }
    }

    @Test
    fun repeat_daily_passed_isTomorrow() =
        assertNext("2025-09-11 07:00", "2025-09-10 08:00:00.000", "07:00", "daily")

    // --- 자정 경계 ---

    @Test
    fun midnight_once_justBefore_isNextDate() =
        assertNext("2025-09-11 00:00", "2025-09-10 23:59:59.999", "00:00", "once")

    @Test
    fun midnight_repeat_belongsToTheDayItStarts() {
        assertNext("2025-09-11 00:00", "2025-09-10 23:59:59.999", "00:00", "thu")
        assertNext("2025-09-17 00:00", "2025-09-10 00:00:00.000", "00:00", "wed")
    }

    @Test
    fun lastMinuteOfDay_repeat() {
        assertNext("2025-09-10 23:59", "2025-09-10 23:58:59.999", "23:59", "wed")
        assertNext("2025-09-17 23:59", "2025-09-10 23:59:00.000", "23:59", "wed")
    }

    // --- 시간대 ---

    @Test
    fun dayOfWeekFollowsTheGivenTimeZone() {
        // 같은 순간이 서울은 목요일 06:00, 뉴욕은 수요일 17:00
        val now = format(seoul).parse("2025-09-11 06:00:00.000")!!.time
        assertEquals(
            "2025-09-11 07:00:00.000",
            format(seoul).format(nextAlarmTimeMillis(now, 7, 0, "thu", seoul))
        )
        assertEquals(
            "2025-09-11 07:00:00.000",
            format(newYork).format(nextAlarmTimeMillis(now, 7, 0, "thu", newYork))
        )
    }

    @Test
    fun daylightSavingChange_keepsWallClockTime() {
        // 뉴욕: 2025-03-09 02:00에 시작(23시간), 2025-11-02 02:00에 끝(25시간)
        assertNext("2025-03-09 07:00", "2025-03-08 08:00:00.000", "07:00", "daily", newYork)
        assertNext("2025-11-02 07:00", "2025-11-01 08:00:00.000", "07:00", "daily", newYork)
    }

    // --- days 값 해석 ---

    @Test
    fun repeatDaysOfWeek_parsesSavedFormat() {
        assertEquals(setOf(Calendar.MONDAY, Calendar.SUNDAY), repeatDaysOfWeek("mon,sun"))
        assertEquals(7, repeatDaysOfWeek("daily").size)
        listOf("", "once", "twice", "thrice").forEach {
            assertEquals(emptySet<Int>(), repeatDaysOfWeek(it))
        }
    }
}
