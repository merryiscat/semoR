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

// 울린 시각을 모를 때, 시계가 조금 일러도 방금 울린 시각이 다시 잡히지 않게 하는 여유
private const val RESCHEDULE_MARGIN_MILLIS = 60 * 1000L

/**
 * 반복 알람이 울린 뒤 다음 반복을 찾기 시작할 기준 시각. 이 시각보다 뒤에 오는 첫 반복이 다음 반복이다.
 *
 * 예약해 둔 시각 [firedAtMillis]과 지금 가운데 늦은 쪽이다. 시계가 조금 일러도 방금 울린 시각은 다시 잡히지 않고,
 * 울린 직후 사용자가 몇 분 뒤로 고쳐 저장했으면 그 시각이 그대로 잡힌다.
 *
 * [firedAtMillis]가 없거나(앱 업데이트 전에 걸린 예약) 지금보다 한참 뒤면 쓰지 않고 지금에 여유를 더한다.
 * 한참 뒤인 값은 발송되는 순간 다음 예약이 같은 PendingIntent의 extra를 바꿨을 때 생기며, 믿으면 한 번을 건너뛴다.
 */
internal fun nextRepeatBaseMillis(nowMillis: Long, firedAtMillis: Long?): Long {
    val latestPlausible = nowMillis + RESCHEDULE_MARGIN_MILLIS
    return if (firedAtMillis == null || firedAtMillis > latestPlausible) {
        latestPlausible
    } else {
        maxOf(firedAtMillis, nowMillis)
    }
}

// 이만큼까지 늦은 예약은 아직 발송될 것으로 본다. 절전 중에는 시스템이 정확한 알람도 9분쯤 미룰 수 있다.
private const val OVERDUE_WINDOW_MILLIS = 10 * 60 * 1000L

/**
 * 앱을 열 때나 재부팅·시각 변경 뒤 예약을 되살릴 때 걸 시각.
 *
 * [recordedTriggerMillis]는 걸어 두고 아직 리시버가 받지 않은 예약의 시각이다. 그 시각이 막 지났으면 발송이
 * 늦어지는 중이므로 다음 반복으로 바꾸지 않고 같은 시각을 다시 건다. 지난 시각을 걸면 시스템이 5초 뒤 발송한다.
 * 강제 종료는 예약만 지우고 PendingIntent는 남길 수 있어, 예약이 아직 걸려 있는지 확실히 알 수 없다.
 * 그래서 건드리지 않고 두는 대신 다시 걸어, 어느 쪽이든 놓치지 않게 한다.
 * 그 밖에는 지금보다 뒤에 오는 다음 시각이다.
 */
internal fun restoreTriggerMillis(
    nowMillis: Long,
    recordedTriggerMillis: Long?,
    hour: Int,
    minute: Int,
    days: String,
    timeZone: TimeZone = TimeZone.getDefault()
): Long {
    val isOverdue = recordedTriggerMillis != null &&
        recordedTriggerMillis <= nowMillis &&
        recordedTriggerMillis > nowMillis - OVERDUE_WINDOW_MILLIS
    return if (isOverdue) recordedTriggerMillis!! else nextAlarmTimeMillis(nowMillis, hour, minute, days, timeZone)
}

/**
 * [firedAtMillis]에 울린 예약이 기록된 예약 [recordedTriggerMillis]인지.
 * 기록이 더 뒤면 발송된 사이에 고쳐 저장했거나 이미 다음 것이 걸린 것이므로 그 예약은 아직 울리지 않았다.
 */
internal fun isRecordedTriggerFired(recordedTriggerMillis: Long, firedAtMillis: Long?): Boolean =
    firedAtMillis != null && recordedTriggerMillis <= firedAtMillis

/**
 * [firedAtMillis]에 반복 알람이 울린 뒤 걸 시각.
 *
 * 울린 시각보다 뒤인 예약이 기록에 있으면 그 시각이다. 스누즈가 울려 본 예약이 이미 다음 반복에 걸려 있거나,
 * 발송된 사이에 사용자가 고쳐 저장한 것이다. 그 예약이 막 울릴 참이면 지금을 기준으로 다시 구한 시각이
 * 다음 주가 되어 오늘 것을 잃는다. 기록만 있고 예약은 걸리지 않았을 수도 있어, 건너뛰지 않고 그 시각을 다시 건다.
 * 그 밖에는 [nextRepeatBaseMillis]의 바로 다음 반복이다.
 */
internal fun nextRepeatTriggerMillis(
    nowMillis: Long,
    recordedTriggerMillis: Long?,
    firedAtMillis: Long?,
    hour: Int,
    minute: Int,
    days: String,
    timeZone: TimeZone = TimeZone.getDefault()
): Long {
    val hasLaterReservation = recordedTriggerMillis != null &&
        firedAtMillis != null &&
        recordedTriggerMillis > firedAtMillis &&
        recordedTriggerMillis > nowMillis - OVERDUE_WINDOW_MILLIS
    if (hasLaterReservation) return recordedTriggerMillis!!
    
    val baseMillis = nextRepeatBaseMillis(nowMillis, firedAtMillis)
    return nextAlarmTimeMillis(baseMillis, hour, minute, days, timeZone)
}

/**
 * 걸 시각을 먼저 적고 예약을 건다. 걸지 못하면 기록을 시도 전 값으로 되돌리고 예외를 그대로 던진다.
 *
 * 먼저 적는 것은 거는 도중에 죽어도 다음에 되살릴 때 바로잡기 위해서다.
 * 되돌리는 것은 아직 받지 않은 앞 예약의 시각이 남아야 다음 되살리기가 늦게라도 다시 걸 수 있기 때문이다.
 */
internal fun armWithRecord(
    previousTriggerMillis: Long?,
    triggerAtMillis: Long,
    writeRecord: (Long?) -> Unit,
    arm: () -> Unit
) {
    writeRecord(triggerAtMillis)
    try {
        arm()
    } catch (e: Exception) {
        writeRecord(previousTriggerMillis)
        throw e
    }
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
        
        // 이 예약이 울릴 시각(밀리초). extra는 PendingIntent의 일치에 영향이 없어 취소는 그대로 듣는다.
        const val EXTRA_TRIGGER_AT = "trigger_at"
        
        // 스누즈 예약이 원래 예약을 덮어쓰지 않도록 requestCode만 다르게 쓴다
        private const val SNOOZE_REQUEST_CODE_OFFSET = 60000
        
        // 알람 id별로, 걸어 두고 아직 리시버가 받지 않은 본 예약의 시각. 스누즈는 적지 않는다.
        private const val TRIGGER_PREFS_NAME = "alarm_triggers"
        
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
    private val triggerPrefs = context.getSharedPreferences(TRIGGER_PREFS_NAME, Context.MODE_PRIVATE)
    
    init {
        createNotificationChannel()
    }
    
    /**
     * 사용자가 저장하거나 켠 알람을 지금보다 뒤에 오는 다음 시각으로 예약한다.
     */
    fun scheduleAlarm(alarm: Alarm) {
        armAlarm(alarm) { hour, minute ->
            nextAlarmTimeMillis(System.currentTimeMillis(), hour, minute, alarm.days)
        }
    }
    
    /**
     * 사라졌거나 어긋났을 수 있는 예약을 되살린다. 울릴 시각이 됐지만 아직 발송되지 않은 예약은 잃지 않는다.
     */
    fun restoreAlarm(alarm: Alarm) {
        armAlarm(alarm) { hour, minute ->
            restoreTriggerMillis(System.currentTimeMillis(), recordedTrigger(alarm.id), hour, minute, alarm.days)
        }
    }
    
    /**
     * 울린 예약의 기록을 지운다. 알람을 DB에서 읽지 못하거나 알람이 꺼졌거나 지워졌어도 해야 한다.
     * 기록이 남으면 되살리기가 아직 받지 않은 예약으로 보고 한 번 더 울린다.
     * [firedAtMillis]는 울린 예약에 실려 온 EXTRA_TRIGGER_AT 값이고, 없으면 null이다.
     */
    fun consumeFiredTrigger(alarmId: Int, firedAtMillis: Long?) {
        val recorded = recordedTrigger(alarmId) ?: return
        if (isRecordedTriggerFired(recorded, firedAtMillis)) {
            writeTrigger(alarmId, null)
            // 발송된 것을 리시버가 처리하기 전에 되살리기가 같은 시각을 다시 걸었을 수 있다
            cancelReservation(alarmId, isSnooze = false)
        }
    }
    
    /**
     * 요일 반복 알람이 울린 직후 다음 반복을 예약한다. 더 뒤의 예약이 이미 있으면 그 시각을 지키고, 반복이 아니면
     * 아무것도 하지 않는다.
     * [consumeFiredTrigger]를 먼저 부른다.
     */
    fun scheduleNextRepeat(alarm: Alarm, firedAtMillis: Long?) {
        if (repeatDaysOfWeek(alarm.days).isEmpty()) return
        
        armAlarm(alarm) { hour, minute ->
            nextRepeatTriggerMillis(
                System.currentTimeMillis(), recordedTrigger(alarm.id), firedAtMillis, hour, minute, alarm.days
            )
        }
    }
    
    private fun armAlarm(alarm: Alarm, triggerAt: (hour: Int, minute: Int) -> Long) {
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
            val targetTime = triggerAt(hour, minute)
            Log.d(TAG, "Target time: ${Date(targetTime)}")
            
            armWithRecord(
                previousTriggerMillis = recordedTrigger(alarm.id),
                triggerAtMillis = targetTime,
                writeRecord = { writeTrigger(alarm.id, it) },
                arm = { setExactAlarm(targetTime, createAlarmPendingIntent(alarm.id, targetTime)) }
            )
            Log.d(TAG, "Notification alarm scheduled successfully for ${alarm.time}")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to schedule notification alarm", e)
        }
    }
    
    private fun setExactAlarm(triggerAtMillis: Long, pendingIntent: PendingIntent) {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.M -> {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT -> {
                alarmManager.setExact(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            }
            else -> {
                @Suppress("DEPRECATION")
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            }
        }
    }
    
    /**
     * 알람 취소 - 스누즈로 잡아 둔 예약도 함께 취소하고, 지금 울리는 중이면 울림도 멈춘다
     */
    fun cancelAlarm(alarmId: Int) {
        Log.d(TAG, "Canceling notification alarm: ID=$alarmId")
        
        writeTrigger(alarmId, null)
        cancelReservation(alarmId, isSnooze = false)
        cancelReservation(alarmId, isSnooze = true)
        
        AlarmRingService.stopAlarm(context, alarmId)
    }
    
    private fun cancelReservation(alarmId: Int, isSnooze: Boolean) {
        findAlarmPendingIntent(alarmId, isSnooze)?.let { alarmManager.cancel(it) }
    }
    
    private fun recordedTrigger(alarmId: Int): Long? =
        triggerPrefs.getLong(alarmId.toString(), 0L).takeIf { it > 0L }
    
    private fun writeTrigger(alarmId: Int, triggerAtMillis: Long?) {
        val editor = triggerPrefs.edit()
        if (triggerAtMillis != null) {
            editor.putLong(alarmId.toString(), triggerAtMillis)
        } else {
            editor.remove(alarmId.toString())
        }
        editor.apply()
    }
    
    /**
     * 스누즈 알람 설정
     */
    fun scheduleSnoozeAlarm(alarm: Alarm) {
        Log.d(TAG, "Scheduling snooze alarm for ${alarm.snoozeInterval} minutes")
        
        try {
            val currentTime = System.currentTimeMillis()
            val snoozeTime = currentTime + (alarm.snoozeInterval * 60 * 1000L) // 분을 밀리초로 변환
            
            val snoozeIntent = createAlarmPendingIntent(alarm.id, snoozeTime, isSnooze = true)
            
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
     * 예약에 쓰는 PendingIntent.
     * 알람 내용은 싣지 않고 id와 울릴 시각만 실으며, 스누즈도 원래 알람 id를 싣는다.
     */
    private fun createAlarmPendingIntent(
        alarmId: Int,
        triggerAtMillis: Long,
        isSnooze: Boolean = false
    ): PendingIntent {
        val intent = alarmIntent().apply {
            putExtra(EXTRA_ALARM_ID, alarmId)
            putExtra(EXTRA_TRIGGER_AT, triggerAtMillis)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCodeFor(alarmId, isSnooze),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag()
        )
    }
    
    /**
     * 취소할 때 쓰는, 이미 걸려 있는 PendingIntent. 걸린 것이 없으면 null이다.
     * 막 발송되는 예약의 extra를 지우지 않도록 새로 만들거나 고치지 않고 찾기만 한다.
     */
    private fun findAlarmPendingIntent(alarmId: Int, isSnooze: Boolean): PendingIntent? {
        return PendingIntent.getBroadcast(
            context,
            requestCodeFor(alarmId, isSnooze),
            alarmIntent(),
            PendingIntent.FLAG_NO_CREATE or immutableFlag()
        )
    }
    
    // 예약과 취소가 같은 PendingIntent를 가리키려면 Intent의 action과 대상, requestCode, immutable 여부가 같아야 한다
    private fun alarmIntent(): Intent =
        Intent(context, AlarmNotificationReceiver::class.java).setAction(ACTION_SHOW_ALARM)
    
    private fun requestCodeFor(alarmId: Int, isSnooze: Boolean): Int =
        if (isSnooze) alarmId + SNOOZE_REQUEST_CODE_OFFSET else alarmId
    
    private fun immutableFlag(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
    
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
