package com.semo.alarm.utils

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.semo.alarm.R
import com.semo.alarm.data.entities.Alarm
import com.semo.alarm.receivers.AlarmNotificationReceiver
import com.semo.alarm.ui.activities.MainActivity
import com.semo.alarm.ui.activities.AlarmFullScreenActivity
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
 * 알람 예약·취소와 알림 채널을 맡는다.
 * 예약한 시각이 되면 AlarmManager가 AlarmNotificationReceiver로 브로드캐스트를 보낸다.
 */
class NotificationAlarmManager(private val context: Context) {
    
    companion object {
        private const val TAG = "NotificationAlarmManager"
        const val ALARM_CHANNEL_ID = "alarm_notifications"
        const val NOTIFICATION_ID_BASE = 10000
        const val ACTION_SHOW_ALARM = "SHOW_ALARM_NOTIFICATION"
        const val EXTRA_ALARM_ID = "alarm_id"
        
        // 스누즈 예약이 원래 예약을 덮어쓰지 않도록 requestCode만 다르게 쓴다
        private const val SNOOZE_REQUEST_CODE_OFFSET = 60000
        
        // 울린 직후 다음 반복을 구할 때, 시계가 조금 일러도 방금 울린 시각이 다시 잡히지 않게 하는 여유
        private const val RESCHEDULE_MARGIN_MILLIS = 60 * 1000L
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
     * 알람 취소 - 스누즈로 잡아 둔 예약도 함께 취소한다
     */
    fun cancelAlarm(alarmId: Int) {
        Log.d(TAG, "Canceling notification alarm: ID=$alarmId")
        
        alarmManager.cancel(createAlarmPendingIntent(alarmId))
        alarmManager.cancel(createAlarmPendingIntent(alarmId, isSnooze = true))
        
        // 기존 알림도 취소
        notificationManager.cancel(NOTIFICATION_ID_BASE + alarmId)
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
     * 알림 채널 생성
     */
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                ALARM_CHANNEL_ID,
                "🐱 메리 캐릭터 알람",
                NotificationManager.IMPORTANCE_MAX
            ).apply {
                description = "메리가 알람 시간에 풀스크린으로 나타납니다"
                setShowBadge(true)
                setBypassDnd(true)
                enableLights(true)
                lightColor = 0xFF00D4FF.toInt() // 네온 블루
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 1000, 500, 1000)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                
                // 풀스크린 인텐트 허용을 위한 설정
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setAllowBubbles(true)
                }
                
                // 알람음 설정
                val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                val audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
                setSound(alarmSound, audioAttributes)
            }
            
            notificationManager.createNotificationChannel(channel)
            Log.d(TAG, "Notification channel created")
        }
    }
    
    /**
     * 타이머 완료 알림 표시 - 지속적인 알람
     */
    fun showTimerCompleteNotification(timerName: String) {
        Log.d(TAG, "Showing persistent timer complete notification: $timerName")
        
        // 🐱 메리 캐릭터 풀스크린 타이머 Intent (타이머용 더미 알람 생성)
        val timerAlarm = Alarm(
            id = -1,
            time = "00:00",
            label = "⏰ $timerName 완료!",
            isActive = true,
            days = "once",
            soundUri = "",
            volume = 1.0f,
            vibrationEnabled = true,
            snoozeEnabled = false,
            snoozeInterval = 5
        )
        
        val fullScreenIntent = Intent(context, AlarmFullScreenActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra(AlarmFullScreenActivity.EXTRA_ALARM, timerAlarm)
            putExtra(AlarmFullScreenActivity.EXTRA_ALARM_ID, -1)
        }
        
        val fullScreenPendingIntent = PendingIntent.getActivity(
            context,
            0,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        )

        // 백업용 MainActivity Intent
        val mainIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        
        val mainPendingIntent = PendingIntent.getActivity(
            context,
            1,
            mainIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        )
        
        // Dismiss action
        val dismissIntent = Intent(context, AlarmNotificationReceiver::class.java).apply {
            action = "DISMISS_TIMER_ALARM"
            putExtra("timer_name", timerName)
        }
        val dismissPendingIntent = PendingIntent.getBroadcast(
            context,
            NOTIFICATION_ID_BASE + 1001,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        )
        
        val notification = NotificationCompat.Builder(context, ALARM_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_timer)
            .setContentTitle("🐱 메리가 타이머 완료를 알려줘요!")
            .setContentText("⏰ $timerName - 메리를 만나보세요")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(false)
            .setOngoing(true)
            .setVibrate(longArrayOf(0, 1000, 500, 1000, 500, 1000))
            .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
            .setContentIntent(fullScreenPendingIntent)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .addAction(R.drawable.ic_close_white, "끄기", dismissPendingIntent)
            .build()
        
        // Make notification persistent and high priority
        notification.flags = notification.flags or android.app.Notification.FLAG_INSISTENT or android.app.Notification.FLAG_NO_CLEAR
        
        notificationManager.notify(NOTIFICATION_ID_BASE + 1000, notification)
        Log.d(TAG, "Persistent timer complete notification displayed: $timerName")
    }
    
    /**
     * 타이머 알람 해제
     */
    fun dismissTimerAlarm() {
        notificationManager.cancel(NOTIFICATION_ID_BASE + 1000)
        Log.d(TAG, "Timer alarm dismissed")
    }
}