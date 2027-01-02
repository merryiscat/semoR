package com.semo.alarm.receivers

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.util.Log
import com.semo.alarm.data.repositories.TimerRepository
import com.semo.alarm.services.TimerForegroundService
import com.semo.alarm.services.timerRemainingMillis
import com.semo.alarm.utils.TimerEnd
import com.semo.alarm.utils.TimerEndStore
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * 타이머가 끝나는 시각에 AlarmManager가 부르는 리시버.
 *
 * 화면이 꺼져 서비스의 카운트다운이 멈춰 있어도, 서비스의 프로세스가 죽어 있어도 이 알람이 종료를 처리한다.
 * 카운트다운이 먼저 끝을 처리했으면 끝나는 시각 기록이 이미 없으므로 여기서는 아무것도 하지 않는다.
 */
@AndroidEntryPoint
class TimerAlarmReceiver : BroadcastReceiver() {

    @Inject
    lateinit var timerRepository: TimerRepository

    companion object {
        private const val TAG = "TimerAlarmReceiver"

        const val ACTION_TIMER_END = "com.semo.alarm.TIMER_END"
        const val EXTRA_TIMER_ID = "timer_id"

        // 울림 서비스가 제 WakeLock을 잡을 때까지 CPU가 다시 잠들지 않게 잠깐 잡아 둔다. 시간이 지나면 스스로 풀린다.
        private const val HANDOFF_WAKE_MILLIS = 10_000L

        /**
         * [end]에 울리는 알람을 건다. 같은 타이머에 이미 걸린 알람은 새것으로 바뀐다.
         * 기기가 잠들어 있어도(Doze 포함) 깨워서 울린다.
         *
         * 걸지 못해도 예외를 내지 않는다. 그때는 서비스의 카운트다운이 종료를 맡고(화면이 꺼져 있으면 늦을 수 있다),
         * 다음에 타이머를 되살릴 때 다시 건다.
         */
        fun schedule(context: Context, timerId: Int, end: TimerEnd) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val now = TimerEndStore(context).now()
            val triggerAtElapsed = now.elapsedMillis + timerRemainingMillis(end, now).coerceAtLeast(0L)
            val pendingIntent = createPendingIntent(context, timerId)

            try {
                val canScheduleExact =
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
                if (canScheduleExact) {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAtElapsed, pendingIntent
                    )
                } else {
                    // 정확한 알람 권한이 없으면 조금 늦을 수 있는 알람이라도 건다
                    Log.w(TAG, "Exact alarms not allowed, scheduling an inexact alarm for timer $timerId")
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAtElapsed, pendingIntent
                    )
                }
                Log.d(TAG, "Scheduled end alarm: timer=$timerId, in ${triggerAtElapsed - now.elapsedMillis}ms")
            } catch (e: SecurityException) {
                Log.e(TAG, "Exact alarm refused for timer $timerId, scheduling an inexact alarm", e)
                try {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAtElapsed, pendingIntent
                    )
                } catch (fallbackError: Exception) {
                    Log.e(TAG, "Failed to schedule end alarm for timer $timerId", fallbackError)
                }
            } catch (e: Exception) {
                // 앱의 예약 수가 시스템 상한에 닿았거나(IllegalStateException) 시스템과의 연결이 끊긴 경우다.
                // 상한에서는 부정확한 예약도 같은 검사에 걸리므로 다시 걸지 않는다.
                // 여기서 예외가 나가면 부른 쪽(타이머 시작, 복구)이 끊겨 카운트다운조차 돌지 못한다.
                Log.e(TAG, "Failed to schedule end alarm for timer $timerId, the countdown will end it", e)
            }
        }

        fun cancel(context: Context, timerId: Int) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarmManager.cancel(createPendingIntent(context, timerId))
        }

        /**
         * 예약과 취소가 함께 쓰는 PendingIntent. 타이머마다 requestCode가 달라 따로 걸리고 따로 취소된다.
         */
        private fun createPendingIntent(context: Context, timerId: Int): PendingIntent {
            val intent = Intent(context, TimerAlarmReceiver::class.java).apply {
                action = ACTION_TIMER_END
                putExtra(EXTRA_TIMER_ID, timerId)
            }
            return PendingIntent.getBroadcast(
                context,
                timerId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_TIMER_END) return
        val timerId = intent.getIntExtra(EXTRA_TIMER_ID, -1)
        if (timerId < 0) return

        val appContext = context.applicationContext
        val store = TimerEndStore(appContext)
        val end = store.get(timerId)
        if (end == null) {
            Log.d(TAG, "End alarm for timer $timerId ignored - already finished, paused or removed")
            return
        }

        val remainingMillis = timerRemainingMillis(end, store.now())
        if (remainingMillis > 0) {
            // 끝나는 시각이 바뀌기 전에 걸린 알람이 늦게 온 경우다. 지금 기록대로 다시 건다.
            Log.w(TAG, "End alarm for timer $timerId came ${remainingMillis}ms early, scheduling again")
            schedule(appContext, timerId, end)
            return
        }

        holdCpuForHandoff(appContext)

        // 종료 처리와 울림 시작은 DB를 기다리지 않고 여기서 곧바로 한다
        if (!TimerForegroundService.finishTimer(appContext, timerId)) return
        Log.d(TAG, "Timer $timerId finished by the end alarm")

        // DB에 쓰는 동안 프로세스가 정리되지 않게 붙잡는다
        val pendingResult = goAsync()
        TimerForegroundService.saveTimerState(
            timerRepository, timerId, isRunning = false, remainingSeconds = 0
        ) {
            pendingResult.finish()
        }
    }

    private fun holdCpuForHandoff(context: Context) {
        try {
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SemoAlarm:TimerEnd")
                .acquire(HANDOFF_WAKE_MILLIS)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to hold the CPU for the ring handoff", e)
        }
    }
}
