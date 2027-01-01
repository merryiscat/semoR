package com.semo.alarm.data.dao

import androidx.lifecycle.LiveData
import androidx.room.*
import com.semo.alarm.data.entities.SleepRecord

@Dao
interface SleepRecordDao {
    
    @Query("SELECT * FROM sleep_records ORDER BY createdAt DESC")
    fun getAllSleepRecords(): LiveData<List<SleepRecord>>
    
    @Query("SELECT * FROM sleep_records ORDER BY createdAt DESC LIMIT :limit")
    fun getRecentSleepRecords(limit: Int = 7): LiveData<List<SleepRecord>>
    
    @Query("SELECT * FROM sleep_records WHERE isActive = 1 LIMIT 1")
    fun getActiveSleepRecord(): LiveData<SleepRecord?>
    
    @Query("SELECT * FROM sleep_records WHERE isActive = 1 LIMIT 1")
    suspend fun getActiveSleepRecordSync(): SleepRecord?
    
    @Query("SELECT * FROM sleep_records WHERE id = :id")
    suspend fun getSleepRecordById(id: Long): SleepRecord?
    
    @Query("SELECT AVG(totalDuration) FROM sleep_records WHERE isActive = 0 AND totalDuration > 0")
    suspend fun getAverageSleepDuration(): Long?
    
    @Query("SELECT AVG(CASE WHEN snoringData != '' THEN 1.0 ELSE 0.0 END) * 100 FROM sleep_records WHERE isActive = 0")
    suspend fun getAverageSnoringPercentage(): Float?
    
    @Query("SELECT COUNT(*) FROM sleep_records WHERE isActive = 0 AND DATE(createdAt/1000, 'unixepoch', 'localtime') >= DATE('now', 'localtime', '-7 days')")
    suspend fun getSleepRecordsCountLast7Days(): Int
    
    /**
     * 오늘 일어난 기록. 자정 전에 잠든 기록도 나오도록 취침일이 아니라 기상일로 찾고,
     * 여럿이면 가장 최근에 일어난 것을 돌려준다.
     */
    @Query("SELECT * FROM sleep_records WHERE isActive = 0 AND DATE(wakeupTime/1000, 'unixepoch', 'localtime') = DATE('now', 'localtime') ORDER BY wakeupTime DESC, id DESC LIMIT 1")
    suspend fun getTodaysSleepRecord(): SleepRecord?
    
    @Insert
    suspend fun insertSleepRecord(sleepRecord: SleepRecord): Long
    
    @Update
    suspend fun updateSleepRecord(sleepRecord: SleepRecord)
    
    @Delete
    suspend fun deleteSleepRecord(sleepRecord: SleepRecord)
    
    @Query("DELETE FROM sleep_records WHERE id = :id")
    suspend fun deleteSleepRecordById(id: Long)
    
    /**
     * 진행 중인 기록만 끝낸다. 앱과 알림에서 겹쳐 불려도 먼저 온 쪽만 반영된다.
     * @return 이번 호출로 끝난 기록 수 (이미 끝난 기록이면 0)
     */
    @Query("UPDATE sleep_records SET isActive = 0, wakeupTime = :wakeupTime, totalDuration = :wakeupTime - bedtime WHERE id = :id AND isActive = 1")
    suspend fun finishSleepRecord(id: Long, wakeupTime: Long): Int
    
    @Query("UPDATE sleep_records SET snoringData = :snoringData, snoringDetected = :snoringDetected WHERE id = :id")
    suspend fun updateSnoringData(id: Long, snoringData: String, snoringDetected: Boolean)
}