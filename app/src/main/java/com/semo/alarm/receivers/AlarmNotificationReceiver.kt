package com.semo.alarm.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.semo.alarm.data.repositories.AlarmRepository
import com.semo.alarm.services.AlarmRingService
import com.semo.alarm.utils.NotificationAlarmManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 예약한 알람 시각에 AlarmManager가 부르는 리시버.
 *
 * 울림(소리·진동·알림·해제·스누즈)은 AlarmRingService가 맡는다.
 * 여기서는 그 서비스를 시작하고, 요일 반복 알람의 다음 반복을 예약하기만 한다.
 */
@AndroidEntryPoint
class AlarmNotificationReceiver : BroadcastReceiver() {

    @Inject
    lateinit var alarmRepository: AlarmRepository

    companion object {
        private const val TAG = "AlarmNotificationReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != NotificationAlarmManager.ACTION_SHOW_ALARM) {
            Log.w(TAG, "Unknown action: ${intent.action}")
            return
        }

        val alarmId = intent.getIntExtra(NotificationAlarmManager.EXTRA_ALARM_ID, -1)
        // 앱 업데이트 전에 걸린 예약에는 울릴 시각이 없다
        val firedAtMillis = intent.getLongExtra(NotificationAlarmManager.EXTRA_TRIGGER_AT, 0L).takeIf { it > 0L }
        Log.d(TAG, "Alarm fired: ID=$alarmId")

        // 울림을 가장 먼저, 예약 잠금을 기다리지 않고 시작한다. 지워졌거나 꺼진 알람인지는 서비스가 DB를 보고 거른다.
        AlarmRingService.ringAlarm(context, alarmId)

        // 울리는 쪽에서 문제가 생겨도 반복이 끊기지 않도록 다음 반복은 따로 예약한다
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Main).launch {
            try {
                NotificationAlarmManager.withScheduleLock {
                    val alarmManager = NotificationAlarmManager(context)
                    // DB를 읽지 못해도 울린 것은 울린 것이므로 먼저 한다
                    alarmManager.consumeFiredTrigger(alarmId, firedAtMillis)
                    
                    val alarm = alarmRepository.getAlarmById(alarmId)
                    if (alarm != null && alarm.isActive) {
                        alarmManager.scheduleNextRepeat(alarm, firedAtMillis)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to schedule the next repeat of alarm $alarmId", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
