package com.semo.alarm.data.repositories

import androidx.lifecycle.LiveData
import com.semo.alarm.data.dao.ReportDao
import com.semo.alarm.data.dao.AlarmHistoryDao
import com.semo.alarm.data.entities.AlarmHistory
import com.semo.alarm.data.entities.SleepRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReportRepository @Inject constructor(
    private val reportDao: ReportDao,
    private val alarmHistoryDao: AlarmHistoryDao
) {
    
    companion object {
        private const val RECENT_DAYS = 7
    }
    
    /**
     * 오늘 리포트를 실제 기록에서 계산한다. 결과는 저장하지 않는다.
     * report_data에는 예전 버전이 넣은 고정값 행이 남아 있어 읽지도 않는다.
     */
    suspend fun getTodayReport(): TodayReport = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val todayStart = startOfDay(now)
        val tomorrowStart = startOfDay(now, dayOffset = 1)
        val recentStart = startOfDay(now, dayOffset = -(RECENT_DAYS - 1))
        
        val recentSleeps = reportDao.getSleepRecordsByWakeupTime(recentStart, tomorrowStart)
        val todaySleeps = recentSleeps.filter { (it.wakeupTime ?: 0L) >= todayStart }
        val todayAlarms = alarmHistoryDao.getAlarmHistoryByDate(formatDate(now))
        
        TodayReport(
            sleep = calculateSleepStats(todaySleeps),
            averageDailySleepMinutes = calculateAverageDailySleepMinutes(recentSleeps),
            alarmDismissalSeconds = calculateAlarmDismissalSeconds(todayAlarms)
        )
    }
    
    // AlarmHistory 관련 메서드들
    suspend fun getAlarmHistoryByDate(date: String): List<AlarmHistory> = withContext(Dispatchers.IO) {
        alarmHistoryDao.getAlarmHistoryByDate(date)
    }
    
    fun getAlarmHistoryByDateLive(date: String): LiveData<List<AlarmHistory>> = 
        alarmHistoryDao.getAlarmHistoryByDateLive(date)
    
    suspend fun insertAlarmHistory(alarmHistory: AlarmHistory): Long = 
        alarmHistoryDao.insertAlarmHistory(alarmHistory)
    
    suspend fun deleteAlarmHistory(alarmHistory: AlarmHistory) = 
        alarmHistoryDao.deleteAlarmHistory(alarmHistory)
    
    suspend fun deleteOldAlarmHistory(daysToKeep: Int = 31) {
        val cutoffDate = formatDate(startOfDay(System.currentTimeMillis(), dayOffset = -daysToKeep))
        alarmHistoryDao.deleteOldAlarmHistory(cutoffDate)
    }
}

/**
 * 오늘 리포트. null은 그 항목의 기록이 없다는 뜻이다.
 * 타이머 사용량과 생산성·라이프스타일 점수는 쌓이는 원천 기록이 없어 여기에 없다.
 */
data class TodayReport(
    val sleep: SleepStats?,
    val averageDailySleepMinutes: Int?,
    val alarmDismissalSeconds: Int?
)

data class SleepStats(
    val durationMinutes: Int,
    val qualityScore: Float? // 1.0-5.0, 점수가 매겨진 기록이 없으면 null
)

/** 끝난 수면 기록들의 합계. 낮잠처럼 하루에 여러 번 잔 기록은 더한다. */
internal fun calculateSleepStats(records: List<SleepRecord>): SleepStats? {
    val completed = records.filter { it.isCompleted() && it.totalDuration > 0 }
    if (completed.isEmpty()) return null
    
    // qualityScore 0은 점수가 매겨지지 않은 기록이다
    val scores = completed.map { it.qualityScore }.filter { it > 0f }
    return SleepStats(
        durationMinutes = (completed.sumOf { it.totalDuration } / 60_000L).toInt(),
        qualityScore = if (scores.isEmpty()) null else scores.average().toFloat()
    )
}

/** 일어난 날짜별 수면 합계의 평균(분). 기록이 없는 날은 평균에 넣지 않는다. */
internal fun calculateAverageDailySleepMinutes(records: List<SleepRecord>): Int? {
    val dailyMinutes = records
        .filter { it.wakeupTime != null }
        .groupBy { startOfDay(it.wakeupTime!!) }
        .values
        .mapNotNull { calculateSleepStats(it)?.durationMinutes }
    return if (dailyMinutes.isEmpty()) null else dailyMinutes.average().toInt()
}

/** 알람이 울린 뒤 해제할 때까지 걸린 평균 시간(초). */
internal fun calculateAlarmDismissalSeconds(histories: List<AlarmHistory>): Int? {
    val durations = histories
        .filter { it.type == AlarmHistory.AlarmType.ALARM }
        .mapNotNull { it.getDismissalDuration() }
    return if (durations.isEmpty()) null else (durations.average() / 1000).toInt()
}

internal fun startOfDay(timestamp: Long, dayOffset: Int = 0): Long =
    Calendar.getInstance().apply {
        timeInMillis = timestamp
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_YEAR, dayOffset)
    }.timeInMillis

private fun formatDate(timestamp: Long): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(timestamp))
