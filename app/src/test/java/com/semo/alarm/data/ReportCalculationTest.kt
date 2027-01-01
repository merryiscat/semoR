package com.semo.alarm.data

import com.semo.alarm.data.entities.AlarmHistory
import com.semo.alarm.data.entities.SleepRecord
import com.semo.alarm.data.repositories.calculateAlarmDismissalSeconds
import com.semo.alarm.data.repositories.calculateAverageDailySleepMinutes
import com.semo.alarm.data.repositories.calculateSleepStats
import com.semo.alarm.data.repositories.startOfDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class ReportCalculationTest {

    private fun time(day: Int, hour: Int, minute: Int = 0): Long =
        Calendar.getInstance().apply {
            clear()
            set(2026, Calendar.MARCH, day, hour, minute)
        }.timeInMillis

    private fun sleep(bedtime: Long, wakeup: Long, quality: Float = 0f) = SleepRecord(
        bedtime = bedtime,
        wakeupTime = wakeup,
        totalDuration = wakeup - bedtime,
        qualityScore = quality,
        createdAt = bedtime
    )

    private fun alarm(
        triggered: Long,
        dismissed: Long?,
        type: AlarmHistory.AlarmType = AlarmHistory.AlarmType.ALARM
    ) = AlarmHistory(
        alarmId = 1,
        triggeredTime = triggered,
        dismissedTime = dismissed,
        alarmTime = "07:00",
        label = "",
        type = type,
        status = AlarmHistory.AlarmStatus.COMPLETED,
        date = "2026-03-10"
    )

    @Test
    fun noRecords_giveNoValues() {
        assertNull(calculateSleepStats(emptyList()))
        assertNull(calculateAverageDailySleepMinutes(emptyList()))
        assertNull(calculateAlarmDismissalSeconds(emptyList()))
    }

    @Test
    fun sleepInProgress_isNotCounted() {
        val active = SleepRecord(bedtime = time(9, 23), isActive = true)
        assertNull(calculateSleepStats(listOf(active)))
        assertNull(calculateAverageDailySleepMinutes(listOf(active)))
    }

    @Test
    fun sleepAcrossMidnight_usesRecordedDuration_andHasNoQualityWhenUnscored() {
        val stats = calculateSleepStats(listOf(sleep(time(9, 23, 30), time(10, 7, 15))))!!
        assertEquals(465, stats.durationMinutes)
        assertNull(stats.qualityScore)
    }

    @Test
    fun severalSleepsInADay_areSummed_andUnscoredOnesDoNotLowerQuality() {
        val stats = calculateSleepStats(
            listOf(
                sleep(time(10, 0), time(10, 6), quality = 4f),
                sleep(time(10, 13), time(10, 13, 30))
            )
        )!!
        assertEquals(390, stats.durationMinutes)
        assertEquals(4f, stats.qualityScore!!, 0.001f)
    }

    @Test
    fun averageDailySleep_groupsByWakeupDay_andSkipsDaysWithoutRecords() {
        val average = calculateAverageDailySleepMinutes(
            listOf(
                sleep(time(7, 23), time(8, 5)),       // 8일: 360분
                sleep(time(9, 23), time(10, 6)),      // 10일: 420분 + 낮잠 60분
                sleep(time(10, 13), time(10, 14))
            )
        )
        assertEquals(420, average)
    }

    @Test
    fun alarmDismissal_ignoresUndismissedAndTimers() {
        val seven = time(10, 7)
        val seconds = calculateAlarmDismissalSeconds(
            listOf(
                alarm(seven, seven + 60_000),
                alarm(seven, seven + 120_000),
                alarm(seven, null),
                alarm(seven, seven + 999_000, AlarmHistory.AlarmType.TIMER)
            )
        )
        assertEquals(90, seconds)
    }

    @Test
    fun startOfDay_appliesOffset() {
        assertEquals(time(10, 0), startOfDay(time(10, 23, 59)))
        assertEquals(time(11, 0), startOfDay(time(10, 23, 59), dayOffset = 1))
        assertEquals(time(4, 0), startOfDay(time(10, 0), dayOffset = -6))
    }
}
