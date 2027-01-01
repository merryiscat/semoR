package com.semo.alarm.utils

import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * 반복 알람이 울린 뒤 리시버가 잡는 다음 반복. 2025-09-12는 금요일이다.
 * firedAt은 울린 예약에 실려 온 시각, now는 리시버가 예약 잠금을 얻은 시각, time·days는 그때 DB에 있는 값,
 * recorded는 기록에 남은, 걸어 두고 아직 받지 않은 본 예약의 시각이다. 본 예약이 울렸으면 리시버가 기록을 먼저 지운다.
 */
class NextRepeatAfterRingTest {

    private val seoul = TimeZone.getTimeZone("Asia/Seoul")
    private val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).apply { timeZone = seoul }

    private fun millis(text: String): Long = format.parse(text)!!.time

    private fun assertNextRepeat(
        expected: String,
        firedAt: String?,
        now: String,
        time: String,
        days: String,
        recorded: String? = null
    ) {
        val (hour, minute) = time.split(":").map { it.toInt() }
        val trigger = nextRepeatTriggerMillis(
            millis(now), recorded?.let { millis(it) }, firedAt?.let { millis(it) }, hour, minute, days, seoul
        )
        assertEquals("$expected:00.000", format.format(trigger))
    }

    // --- 평소 반복 ---

    @Test
    fun sameTime_isNotPickedAgain() {
        assertNextRepeat("2025-09-19 07:00", "2025-09-12 07:00:00.000", "2025-09-12 07:00:00.000", "07:00", "fri")
        assertNextRepeat("2025-09-19 07:00", "2025-09-12 07:00:00.000", "2025-09-12 07:00:00.300", "07:00", "fri")
        assertNextRepeat("2025-09-13 07:00", "2025-09-12 07:00:00.000", "2025-09-12 07:00:00.300", "07:00", "daily")
    }

    @Test
    fun clockSlightlyEarly_sameTimeIsNotPickedAgain() =
        assertNextRepeat("2025-09-19 07:00", "2025-09-12 07:00:00.000", "2025-09-12 06:59:59.200", "07:00", "fri")

    @Test
    fun deliveredLate_skipsRepeatsAlreadyPassed() =
        assertNextRepeat("2025-09-15 07:00", "2025-09-12 07:00:00.000", "2025-09-14 09:00:00.000", "07:00", "daily")

    // --- 발송된 직후 사용자가 고쳐 저장한 경우 ---

    @Test
    fun editedToOneMinuteLater_keepsTodaysNewTime() {
        assertNextRepeat("2025-09-12 07:01", "2025-09-12 07:00:00.000", "2025-09-12 07:00:00.500", "07:01", "fri")
        // 시계가 조금 일러도 같다
        assertNextRepeat("2025-09-12 07:01", "2025-09-12 07:00:00.000", "2025-09-12 06:59:59.500", "07:01", "fri")
    }

    @Test
    fun editedTime_matchesWhatSavingScheduled() {
        val savedAt = millis("2025-09-12 07:00:00.400")
        val receiverAt = millis("2025-09-12 07:00:00.500")
        val base = nextRepeatBaseMillis(receiverAt, millis("2025-09-12 07:00:00.000"))
        for ((hour, minute) in listOf(6 to 59, 7 to 0, 7 to 1, 7 to 2, 23 to 59)) {
            assertEquals(
                nextAlarmTimeMillis(savedAt, hour, minute, "mon,fri", seoul),
                nextAlarmTimeMillis(base, hour, minute, "mon,fri", seoul)
            )
        }
    }

    // --- 스누즈 ---

    @Test
    fun snoozeRang_picksNextRepeat() {
        assertNextRepeat("2025-09-19 07:00", "2025-09-12 07:05:12.345", "2025-09-12 07:05:12.400", "07:00", "fri")
        assertNextRepeat("2025-09-13 07:00", "2025-09-12 07:05:12.345", "2025-09-12 07:05:12.400", "07:00", "daily")
    }

    @Test
    fun snoozeRang_editedToNextMinute_keepsTodaysNewTime() =
        assertNextRepeat("2025-09-12 07:06", "2025-09-12 07:05:12.345", "2025-09-12 07:05:12.400", "07:06", "fri")

    // --- 울린 시각보다 뒤인 예약이 기록에 있는 경우 ---

    @Test
    fun snoozeFiredThenEditedToNextMinute_handledAfterThatMinute_keepsTodaysNewTime() {
        // 07:05:59.900에 스누즈 발송, 07:05:59.960에 07:06으로 저장, 07:06:00.010에 수신 처리
        val firedAt = "2025-09-12 07:05:59.900"
        val now = "2025-09-12 07:06:00.010"
        assertNextRepeat("2025-09-12 07:06", firedAt, now, "07:06", "fri", recorded = "2025-09-12 07:06:00.000")
        // 기록을 보지 않으면 아직 발송되지 않은 오늘 07:06이 다음 주로 바뀐다
        assertNextRepeat("2025-09-19 07:06", firedAt, now, "07:06", "fri")
    }

    @Test
    fun snoozeRang_keepsNextRepeatAlreadyReserved() =
        assertNextRepeat(
            "2025-09-19 07:00", "2025-09-12 07:05:12.345", "2025-09-12 07:05:12.400", "07:00", "fri",
            recorded = "2025-09-19 07:00:00.000"
        )

    @Test
    fun sameBroadcastHandledTwiceWithEarlyClock_doesNotRingAgain() =
        assertNextRepeat(
            "2025-09-19 07:00", "2025-09-12 07:00:00.000", "2025-09-12 06:59:59.900", "07:00", "fri",
            recorded = "2025-09-19 07:00:00.000"
        )

    @Test
    fun laterReservationLongOverdue_picksNextRepeat() =
        assertNextRepeat(
            "2025-09-19 07:06", "2025-09-12 07:05:00.000", "2025-09-12 07:30:00.000", "07:06", "fri",
            recorded = "2025-09-12 07:06:00.000"
        )

    @Test
    fun recordWithoutFiredAt_isNotUsed() =
        assertNextRepeat(
            "2025-09-13 07:00", null, "2025-09-12 07:00:00.300", "07:00", "daily",
            recorded = "2025-09-19 07:00:00.000"
        )

    // --- 울린 시각을 모르거나 믿을 수 없는 경우 ---

    @Test
    fun withoutFiredAt_usesMarginAfterNow() {
        assertEquals(millis("2025-09-12 07:01:00.000"), nextRepeatBaseMillis(millis("2025-09-12 07:00:00.000"), null))
        assertNextRepeat("2025-09-19 07:00", null, "2025-09-12 07:00:00.300", "07:00", "fri")
        assertNextRepeat("2025-09-19 07:00", null, "2025-09-12 06:59:59.200", "07:00", "fri")
    }

    @Test
    fun firedAtReplacedByNextWeeksTrigger_doesNotSkipAWeek() =
        assertNextRepeat("2025-09-19 07:00", "2025-09-19 07:00:00.000", "2025-09-12 07:00:00.300", "07:00", "fri")
}
