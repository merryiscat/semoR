package com.semo.alarm.screenshots

import com.semo.alarm.R
import com.semo.alarm.data.dao.SleepRecordDao
import com.semo.alarm.data.entities.SleepRecord
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** 수면 탭 */
class SleepScreenshots : ScreenshotTest() {

    @Test
    fun sleepTab() {
        runBlocking { database.sleepRecordDao().insertFiveNights() }
        openTab(R.id.nav_sleep)
        waitForText("23:30 → 07:00")
        waitForText("기록 개수: 5일")
        capture()
    }
}

/** 오늘 아침까지 닷새치 수면 기록. 오늘 것은 23:30부터 07:00까지 7시간 30분이다. */
internal suspend fun SleepRecordDao.insertFiveNights() {
    insertNight(daysAgo = 4, bedtime = "00:20", wakeup = "06:40")
    insertNight(daysAgo = 3, bedtime = "23:50", wakeup = "07:10")
    insertNight(daysAgo = 2, bedtime = "01:05", wakeup = "06:50")
    insertNight(daysAgo = 1, bedtime = "23:10", wakeup = "06:30")
    insertNight(daysAgo = 0, bedtime = "23:30", wakeup = "07:00")
}

private suspend fun SleepRecordDao.insertNight(daysAgo: Long, bedtime: String, wakeup: String) {
    val wakeupDay = LocalDate.now().minusDays(daysAgo)
    val bedtimeDay = if (bedtime > wakeup) wakeupDay.minusDays(1) else wakeupDay
    val start = millis(bedtimeDay, bedtime)
    val end = millis(wakeupDay, wakeup)
    insertSleepRecord(
        SleepRecord(bedtime = start, wakeupTime = end, totalDuration = end - start, createdAt = start)
    )
}

private fun millis(day: LocalDate, time: String): Long =
    day.atTime(LocalTime.parse(time)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
