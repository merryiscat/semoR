package com.semo.alarm.receivers

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.semo.alarm.data.repositories.AlarmRepository
import com.semo.alarm.data.repositories.TimerRepository
import com.semo.alarm.services.TimerForegroundService
import com.semo.alarm.utils.NotificationAlarmManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 예약이 사라지거나(재부팅, 앱 업데이트, 정확한 알람 권한 해제) 어긋나는(시각·시간대 변경) 일이 생기면
 * 켜진 알람을 모두 다시 예약한다. 돌던 타이머도 끝나는 시각 기록에 맞춰 이어 돌리거나 정리한다.
 */
@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {
    
    @Inject
    lateinit var alarmRepository: AlarmRepository
    
    @Inject
    lateinit var timerRepository: TimerRepository
    
    companion object {
        private const val TAG = "BootReceiver"
        private val RESCHEDULE_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED, // 매니페스트에는 android.intent.action.TIME_SET으로 적는다
            Intent.ACTION_MY_PACKAGE_REPLACED,
            // Android 12 이상에서 정확한 알람 권한이 다시 켜졌을 때만 온다
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        )
    }
    
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in RESCHEDULE_ACTIONS) return
        
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                rescheduleAlarms(context, intent.action)
                restoreTimers(context, intent.action)
            } finally {
                pendingResult.finish()
            }
        }
    }
    
    private suspend fun rescheduleAlarms(context: Context, cause: String?) {
        try {
            val notificationAlarmManager = NotificationAlarmManager(context)
            NotificationAlarmManager.withScheduleLock {
                val alarms = alarmRepository.getActiveAlarmList()
                alarms.forEach { notificationAlarmManager.scheduleAlarm(it) }
                Log.d(TAG, "Rescheduled ${alarms.size} alarms after $cause")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to reschedule alarms after $cause", e)
        }
    }
    
    /**
     * 재부팅하면 타이머의 종료 알람과 서비스가 모두 사라진다.
     * 끝나는 시각 기록에 맞춰 이어 돌리거나 끝난 것으로 정리한다.
     */
    private suspend fun restoreTimers(context: Context, cause: String?) {
        try {
            TimerForegroundService.restoreTimers(context, timerRepository)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to restore timers after $cause", e)
        }
    }
}
