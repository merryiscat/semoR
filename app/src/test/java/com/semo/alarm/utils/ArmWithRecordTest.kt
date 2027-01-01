package com.semo.alarm.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** 예약 걸기가 실패했을 때 기록에 남는 시각과, 그 기록으로 다음에 거는 시각. 2025-09-12는 금요일이다. */
class ArmWithRecordTest {

    private val seoul = TimeZone.getTimeZone("Asia/Seoul")
    private val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { timeZone = seoul }

    private var record: Long? = null

    private fun millis(text: String): Long = format.parse(text)!!.time

    private fun arm(triggerAt: Long, call: () -> Unit) = armWithRecord(record, triggerAt, { record = it }, call)

    private fun failToArm(triggerAt: Long) {
        assertThrows(IllegalStateException::class.java) {
            arm(triggerAt) { throw IllegalStateException("system refused") }
        }
    }

    private fun restoreTrigger(now: String, days: String) =
        restoreTriggerMillis(millis(now), record, 7, 0, days, seoul)

    @Test
    fun success_recordsTriggerBeforeArming() {
        val trigger = millis("2025-09-12 07:00:00")
        var recordedWhenArming: Long? = null
        arm(trigger) { recordedWhenArming = record }
        assertEquals(trigger, recordedWhenArming)
        assertEquals(trigger, record)
    }

    @Test
    fun restoreFailsAfterReboot_openingAppAfterDueTimeStillRingsIt() {
        for (days in listOf("fri", "once")) {
            // 금요일 07:00 예약이 기록된 채 재부팅하고, 06:59에 되살리다 실패한다
            record = millis("2025-09-12 07:00:00")
            failToArm(restoreTrigger("2025-09-12 06:59:00", days))
            // 07:01에 앱을 열면 다음 주(한 번만은 내일)로 넘어가지 않고 같은 시각을 다시 건다
            assertEquals(millis("2025-09-12 07:00:00"), restoreTrigger("2025-09-12 07:01:00", days))
        }
    }

    @Test
    fun failureWithDifferentTrigger_bringsBackPreviousRecord() {
        record = millis("2025-09-12 07:00:00")
        failToArm(millis("2025-09-12 06:00:00"))
        assertEquals(millis("2025-09-12 07:00:00"), record)
    }

    @Test
    fun failureWithoutPreviousRecord_leavesNone() {
        failToArm(millis("2025-09-19 07:00:00"))
        assertNull(record)
    }

    @Test
    fun nextRepeatFailsAfterRing_snoozeRingArmsItAgain() {
        // 07:00에 울려 기록을 지운 뒤 다음 반복 걸기가 실패했다
        failToArm(millis("2025-09-19 07:00:00"))
        val snoozeAt = millis("2025-09-12 07:05:00")
        val trigger = nextRepeatTriggerMillis(snoozeAt, record, snoozeAt, 7, 0, "fri", seoul)
        assertEquals(millis("2025-09-19 07:00:00"), trigger)
    }

    @Test
    fun recordLeftWithoutReservation_snoozeRingArmsRecordedTime() {
        // 되살리기가 실패해 기록만 남았거나, 기록을 적은 직후 프로세스가 죽었다
        record = millis("2025-09-19 07:00:00")
        failToArm(millis("2025-09-19 07:00:00"))
        val snoozeAt = millis("2025-09-12 07:05:00")
        val trigger = nextRepeatTriggerMillis(snoozeAt, record, snoozeAt, 7, 0, "fri", seoul)
        assertEquals(millis("2025-09-19 07:00:00"), trigger)
    }
}
