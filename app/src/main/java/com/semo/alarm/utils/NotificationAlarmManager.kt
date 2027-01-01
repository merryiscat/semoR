package com.semo.alarm.utils

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.semo.alarm.data.entities.Alarm
import com.semo.alarm.receivers.AlarmNotificationReceiver
import com.semo.alarm.services.AlarmRingService
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.*

private val DAY_OF_WEEK_BY_KEY = mapOf(
    "sun" to Calendar.SUNDAY,
    "mon" to Calendar.MONDAY,
    "tue" to Calendar.TUESDAY,
    "wed" to Calendar.WEDNESDAY,
    "thu" to Calendar.THURSDAY,
    "fri" to Calendar.FRIDAY,
    "sat" to Calendar.SATURDAY
)

/**
 * Alarm.days 값에서 반복할 요일(Calendar.SUNDAY..SATURDAY)을 뽑는다.
 * "mon,wed" 꼴이면 그 요일들, "daily"면 모든 요일, "once"/"twice"/"thrice"/빈 값이면 빈 집합이다.
 */
internal fun repeatDaysOfWeek(days: String): Set<Int> {
    if (days == "daily") return DAY_OF_WEEK_BY_KEY.values.toSet()
    return days.split(",").mapNotNull { DAY_OF_WEEK_BY_KEY[it.trim()] }.toSet()
}

/**
 * [nowMillis]보다 뒤에 오는 다음 울릴 시각을 구한다. Android 클래스에 기대지 않는다.
 *
 * 요일 반복이면 고른 요일 가운데 가장 가까운 때, 아니면 오늘 그 시각이고 이미 지났으면 내일이다.
 */
internal fun nextAlarmTimeMillis(
    nowMillis: Long,
    hour: Int,
    minute: Int,
    days: String,
    timeZone: TimeZone = TimeZone.getDefault()
): Long {
    val repeatDays = repeatDaysOfWeek(days)
    
    // 오늘 요일 하나만 골랐고 시각이 지났으면 7일 뒤가 답이므로 0..7을 본다.
    // 서머타임으로 하루 길이가 달라질 수 있어 밀리초를 더하지 않고 날짜마다 시각을 새로 맞춘다.
    for (daysAhead in 0..7) {
        val candidate = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_MONTH, daysAhead)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val isSelectedDay = repeatDays.isEmpty() || candidate.get(Calendar.DAY_OF_WEEK) in repeatDays
        if (isSelectedDay && candidate.timeInMillis > nowMillis) {
            return candidate.timeInMillis
        }
    }
    error("No next alarm time: $hour:$minute, days=$days")
}

/**
 * 알람 예약·취소와 울림용 알림 채널을 맡는다.
 * 예약한 시각이 되면 AlarmManager가 AlarmNotificationReceiver로 브로드캐스트를 보내고,
 * 울림 자체는 AlarmRingService가 한다.
 */
class NotificationAlarmManager(private val context: Context) {
    
    companion object {
        private const val TAG = "NotificationAlarmManager"
        
        // 울리는 알람·타이머의 알림 채널. 소리와 진동은 AlarmRingService가 직접 내므로 채널은 조용하다.
        const val RING_CHANNEL_ID = "alarm_ringing"
        
        // 소리와 진동이 걸려 있던 옛 채널. 채널 설정은 만든 뒤에 바꿀 수 없어 지우고 새 id를 쓴다.
        private const val LEGACY_ALARM_CHANNEL_ID = "alarm_notifications"
        
        const val ACTION_SHOW_ALARM = "SHOW_ALARM_NOTIFICATION"
        const val EXTRA_ALARM_ID = "alarm_id"
        
        // 스누즈 예약이 원래 예약을 덮어쓰지 않도록 requestCode만 다르게 쓴다
        private const val SNOOZE_REQUEST_CODE_OFFSET = 60000
        
        // 울린 직후 다음 반복을 구할 때, 시계가 조금 일러도 방금 울린 시각이 다시 잡히지 않게 하는 여유
        private const val RESCHEDULE_MARGIN_MILLIS = 60 * 1000L
        
        private val scheduleMutex = Mutex()
        
        /**
         * 알람을 DB에서 읽거나 쓰고 예약·취소하기까지를 앱 전체에서 한 번에 하나씩 처리한다.
         * 먼저 읽어 둔 옛 시각이 그 사이 저장된 새 예약을 덮지 않게 하려면 DB 읽기도 [block] 안에서 해야 한다.
         * 다시 들어갈 수 없는 잠금이므로 [block] 안에서 또 부르지 않는다.
         */
        suspend fun <T> withScheduleLock(block: suspend () -> T): T = scheduleMutex.withLock { block() }
    }
    
    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    
    init {
        createNotificationChannel()
    }
    
    /**
     * 알람 스케줄링 - 직접 알림 방식
     */
    fun scheduleAlarm(alarm: Alarm) {
        scheduleAlarmAfter(alarm, System.currentTimeMillis())
    }
    
    /**
     * 요일 반복 알람이 울린 직후 다음 반복을 예약한다. 반복이 아니면 아무것도 하지 않는다.
     */
    fun scheduleNextRepeat(alarm: Alarm) {
        if (repeatDaysOfWeek(alarm.days).isNotEmpty()) {
            scheduleAlarmAfter(alarm, System.currentTimeMillis() + RESCHEDULE_MARGIN_MILLIS)
        }
    }
    
    private fun scheduleAlarmAfter(alarm: Alarm, afterMillis: Long) {
        Log.d(TAG, "Scheduling notification-based alarm: ID=${alarm.id}, Time=${alarm.time}")
        
        // 권한 체크
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (!alarmManager.canScheduleExactAlarms()) {
                Log.e(TAG, "Cannot schedule exact alarms - permission not granted!")
                return
            }
        }
        
        try {
            val (hour, minute) = alarm.getTimeAsHourMinute()
            val targetTime = nextAlarmTimeMillis(afterMillis, hour, minute, alarm.days)
            Log.d(TAG, "Target time: ${Date(targetTime)}")
            
            val notificationIntent = createAlarmPendingIntent(alarm.id)
            
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.M -> {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        targetTime,
                        notificationIntent
                    )
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT -> {
                    alarmManager.setExact(
                        AlarmManager.RTC_WAKEUP,
                        targetTime,
                        notificationIntent
                    )
                }
                else -> {
                    @Suppress("DEPRECATION")
                    alarmManager.set(
                        AlarmManager.RTC_WAKEUP,
                        targetTime,
                        notificationIntent
                    )
                }
            }
            Log.d(TAG, "Notification alarm scheduled successfully for ${alarm.time}")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to schedule notification alarm", e)
        }
    }
    
    /**
     * 알람 취소 - 스누즈로 잡아 둔 예약도 함께 취소하고, 지금 울리는 중이면 울림도 멈춘다
     */
    fun cancelAlarm(alarmId: Int) {
        Log.d(TAG, "Canceling notification alarm: ID=$alarmId")
        
        alarmManager.cancel(createAlarmPendingIntent(alarmId))
        alarmManager.cancel(createAlarmPendingIntent(alarmId, isSnooze = true))
        
        AlarmRingService.stopAlarm(context, alarmId)
    }
    
    /**
     * 스누즈 알람 설정
     */
    fun scheduleSnoozeAlarm(alarm: Alarm) {
        Log.d(TAG, "Scheduling snooze alarm for ${alarm.snoozeInterval} minutes")
        
        try {
            val currentTime = System.currentTimeMillis()
            val snoozeTime = currentTime + (alarm.snoozeInterval * 60 * 1000L) // 분을 밀리초로 변환
            
            val snoozeIntent = createAlarmPendingIntent(alarm.id, isSnooze = true)
            
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (alarmManager.canScheduleExactAlarms()) {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        snoozeTime,
                        snoozeIntent
                    )
                } else {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        snoozeTime,
                        snoozeIntent
                    )
                }
            } else {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    snoozeTime,
                    snoozeIntent
                )
            }
            
            Log.d(TAG, "Snooze alarm scheduled for ${java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(snoozeTime)}")
            
        } catch (e: Exception) {
            Log.e(TAG, "Failed to schedule snooze alarm", e)
        }
    }
    
    
    /**
     * 예약과 취소가 함께 쓰는 PendingIntent.
     * 같은 알람이면 action과 requestCode가 늘 같아야 취소가 듣는다.
     * 알람 내용은 싣지 않고 id만 실으며, 스누즈도 원래 알람 id를 싣는다.
     */
    private fun createAlarmPendingIntent(alarmId: Int, isSnooze: Boolean = false): PendingIntent {
        val intent = Intent(context, AlarmNotificationReceiver::class.java).apply {
            action = ACTION_SHOW_ALARM
            putExtra(EXTRA_ALARM_ID, alarmId)
        }
        
        return PendingIntent.getBroadcast(
            context,
            if (isSnooze) alarmId + SNOOZE_REQUEST_CODE_OFFSET else alarmId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        )
    }
    
    /**
     * 울림용 알림 채널 생성.
     * 전체 화면 인텐트와 헤드업이 뜨도록 중요도는 높게 두되 소리와 진동은 끈다.
     */
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notificationManager.deleteNotificationChannel(LEGACY_ALARM_CHANNEL_ID)
            
            val channel = NotificationChannel(
                RING_CHANNEL_ID,
                "알람·타이머 울림",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "울리는 알람과 끝난 타이머"
                setShowBadge(false)
                setBypassDnd(true)
                setSound(null, null)
                enableVibration(false)
                enableLights(true)
                lightColor = 0xFF00D4FF.toInt() // 네온 블루
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }
            
            notificationManager.createNotificationChannel(channel)
        }
    }
}
