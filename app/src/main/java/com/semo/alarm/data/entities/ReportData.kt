package com.semo.alarm.data.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "report_data")
data class ReportData(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val date: String,                          // YYYY-MM-DD 형식
    val alarmDismissalTime: Int = 0,          // 평균 알람 해제 시간(초)
    val snoozeCount: Int = 0,                 // 스누즈 횟수
    val timerUsageMinutes: Int = 0,           // 총 타이머 사용 시간(분)
    val timerCompletionRate: Float = 0f,      // 타이머 완주율 (0.0-1.0)
    val sleepDuration: Int = 0,               // 수면 시간(분)
    val sleepQualityScore: Float = 0f,        // 수면 품질 점수 (1.0-5.0)
    val snoringPercentage: Float = 0f,        // 코골이 비율 (0.0-100.0)
    val productivityScore: Float = 0f,        // 생산성 점수 (0.0-100.0)
    val lifestyleScore: Float = 0f,           // 라이프스타일 점수 (0.0-100.0)
    val createdAt: Long = System.currentTimeMillis()
)
