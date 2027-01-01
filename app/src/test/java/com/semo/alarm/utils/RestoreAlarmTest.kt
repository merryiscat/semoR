package com.semo.alarm.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * 앱을 열 때나 재부팅·시각 변경 뒤 되살리는 예약의 시각. 2025-09-12는 금요일이다.
 * recorded는 걸어 두고 아직 리시버가 받지 않은 예약의 시각이다.
 */
class RestoreAlarmTest {

    private val seoul = TimeZone.getTimeZone("Asia/Seoul")
    private val tokyoPlusOne = TimeZone.getTimeZone("GMT+10:00")

    private fun format(zone: TimeZone) =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).apply { timeZone = zone }

    private fun millis(text: String): Long = format(seoul).parse(text)!!.time

    private fun assertRestored(
        expected: String,
        recorded: String?,
        now: String,
        days: String,
        zone: TimeZone = seoul
    ) {
        val trigger = restoreTriggerMillis(millis(now), recorded?.let { millis(it) }, 7, 0, days, zone)
        assertEquals("$expected:00.000", format(zone).format(trigger))
    }

    // --- 울릴 시각이 됐지만 아직 받지 않은 예약 ---

    @Test
    fun dueButNotReceived_keepsItsTime() {
        for (days in listOf("fri", "daily", "once", "twice")) {
            assertRestored("2025-09-12 07:00", "2025-09-12 07:00:00.000", "2025-09-12 07:00:00.000", days)
            assertRestored("2025-09-12 07:00", "2025-09-12 07:00:00.000", "2025-09-12 07:00:00.001", days)
            assertRestored("2025-09-12 07:00", "2025-09-12 07:00:00.000", "2025-09-12 07:09:59.999", days)
        }
    }

    @Test
    fun dueButNotReceived_keepsItsTimeWhenTimeZoneChanges() {
        val due = millis("2025-09-12 07:00:00.000")
        assertEquals(due, restoreTriggerMillis(due + 1, due, 7, 0, "fri", tokyoPlusOne))
    }

    @Test
    fun longOverdue_picksNextTime() {
        assertRestored("2025-09-19 07:00", "2025-09-12 07:00:00.000", "2025-09-12 07:10:00.000", "fri")
        assertRestored("2025-09-13 07:00", "2025-09-12 07:00:00.000", "2025-09-12 09:00:00.000", "once")
    }

    // --- 이미 울렸거나 기록이 없는 경우 ---

    @Test
    fun alreadyReceived_doesNotRingAgain() {
        // 반복 알람은 리시버가 다음 반복을 걸며 기록을 바꾸고, 반복이 아니면 기록을 지운다
        assertRestored("2025-09-19 07:00", "2025-09-19 07:00:00.000", "2025-09-12 07:00:01.000", "fri")
        assertRestored("2025-09-13 07:00", null, "2025-09-12 07:00:01.000", "once")
    }

    @Test
    fun noRecord_picksNextTime() {
        assertRestored("2025-09-12 07:00", null, "2025-09-12 06:59:59.999", "fri")
        assertRestored("2025-09-19 07:00", null, "2025-09-12 07:00:00.001", "fri")
    }

    // --- 아직 울릴 때가 아닌 예약 ---

    @Test
    fun notDueYet_keepsSameTime() =
        assertRestored("2025-09-12 07:00", "2025-09-12 07:00:00.000", "2025-09-12 06:30:00.000", "fri")

    @Test
    fun notDueYet_followsNewTimeZone() {
        // 서울 06:30은 GMT+10에서 07:30이라 오늘 07:00은 지났다
        assertRestored("2025-09-19 07:00", "2025-09-12 07:00:00.000", "2025-09-12 06:30:00.000", "fri", tokyoPlusOne)
        // 서울 05:30은 GMT+10에서 06:30이라 오늘 07:00이 남았다
        assertRestored("2025-09-12 07:00", "2025-09-12 07:00:00.000", "2025-09-12 05:30:00.000", "fri", tokyoPlusOne)
    }

    @Test
    fun clockMovedBack_picksNearestTimeAgain() =
        assertRestored("2025-09-12 07:00", "2025-09-19 07:00:00.000", "2025-09-12 06:00:00.000", "fri")

    // --- 울린 예약이 기록된 예약인지 ---

    @Test
    fun recordedTriggerFired() {
        val seven = millis("2025-09-12 07:00:00.000")
        assertTrue(isRecordedTriggerFired(seven, firedAtMillis = seven))
        // 발송된 사이에 07:01로 고쳐 저장했거나, 다음 날 것이 걸린 뒤 스누즈가 울렸다
        assertFalse(isRecordedTriggerFired(millis("2025-09-12 07:01:00.000"), firedAtMillis = seven))
        assertFalse(isRecordedTriggerFired(millis("2025-09-13 07:00:00.000"), firedAtMillis = seven + 300_000))
        // 울릴 시각이 실리지 않은 옛 예약
        assertFalse(isRecordedTriggerFired(seven, firedAtMillis = null))
    }
}
