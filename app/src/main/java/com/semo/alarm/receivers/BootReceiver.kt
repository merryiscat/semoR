package com.semo.alarm.receivers

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.semo.alarm.data.repositories.AlarmRepository
import com.semo.alarm.utils.NotificationAlarmManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 예약이 사라지거나(재부팅, 앱 업데이트, 정확한 알람 권한 해제) 어긋나는(시각·시간대 변경) 일이 생기면
 * 켜진 알람을 모두 다시 예약한다.
 */
@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {
    
    @Inject
    lateinit var alarmRepository: AlarmRepository
    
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
                val alarms = alarmRepository.getActiveAlarmList()
                val notificationAlarmManager = NotificationAlarmManager(context)
                alarms.forEach { notificationAlarmManager.scheduleAlarm(it) }
                Log.d(TAG, "Rescheduled ${alarms.size} alarms after ${intent.action}")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to reschedule alarms after ${intent.action}", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
