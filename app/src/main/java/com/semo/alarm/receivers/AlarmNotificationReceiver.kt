package com.semo.alarm.receivers

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import android.os.PowerManager
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.semo.alarm.R
import com.semo.alarm.data.entities.Alarm
import com.semo.alarm.ui.activities.MainActivity
import com.semo.alarm.ui.activities.AlarmFullScreenActivity
import com.semo.alarm.utils.NotificationAlarmManager
import com.semo.alarm.data.repositories.AlarmRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 알람 알림을 직접 표시하고 사운드/진동을 재생하는 Receiver
 * 
 * 기존 AlarmReceiver + AlarmService의 기능을 통합하여
 * 더 확실한 알람 동작을 보장합니다.
 */
@AndroidEntryPoint
class AlarmNotificationReceiver : BroadcastReceiver() {
    
    @Inject
    lateinit var alarmRepository: AlarmRepository
    
    companion object {
        private const val TAG = "AlarmNotificationReceiver"
        private const val ACTION_DISMISS = "action_dismiss_notification"
        private const val ACTION_SNOOZE = "action_snooze_notification"
        private const val ACTION_DISMISS_TIMER = "DISMISS_TIMER_ALARM"
        
        // 전역 MediaPlayer 관리 - 알람 해제를 위해 필요
        private var activeMediaPlayer: MediaPlayer? = null
        private val activeMediaPlayers = mutableMapOf<Int, MediaPlayer>()
    }
    
    override fun onReceive(context: Context, intent: Intent) {
        Log.d(TAG, "🔔 AlarmNotificationReceiver triggered! Action: ${intent.action}")
        
        when (intent.action) {
            NotificationAlarmManager.ACTION_SHOW_ALARM -> {
                handleAlarmNotification(context, intent)
            }
            ACTION_DISMISS -> {
                handleDismissAlarm(context, intent)
            }
            ACTION_SNOOZE -> {
                handleSnoozeAlarm(context, intent)
            }
            ACTION_DISMISS_TIMER -> {
                handleDismissTimer(context, intent)
            }
            else -> {
                Log.w(TAG, "Unknown action: ${intent.action}")
            }
        }
    }
    
    /**
     * DB 작업이 끝날 때까지 브로드캐스트를 붙잡아 프로세스가 먼저 정리되지 않게 한다.
     * 소리·화면은 메인 스레드에서 다루고, DB 조회는 Room이 알아서 백그라운드로 보낸다.
     */
    private fun launchAsync(block: suspend () -> Unit) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Main).launch {
            try {
                block()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to handle alarm broadcast", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
    
    /**
     * 알람 알림 표시 및 사운드/진동 시작
     * 예약이 남아 있었더라도 DB에 없거나 꺼진 알람은 울리지 않는다.
     */
    private fun handleAlarmNotification(context: Context, intent: Intent) {
        val alarmId = intent.getIntExtra(NotificationAlarmManager.EXTRA_ALARM_ID, -1)
        
        launchAsync {
            val alarm = alarmRepository.getAlarmById(alarmId)
            if (alarm == null || !alarm.isActive) {
                Log.w(TAG, "Ignoring alarm $alarmId - deleted or turned off")
                return@launchAsync
            }
            
            Log.d(TAG, "Processing alarm notification: ID=$alarmId, Time=${alarm.time}")
            
            // 울리는 쪽에서 문제가 생겨도 반복이 끊기지 않도록 다음 반복부터 예약
            NotificationAlarmManager(context).scheduleNextRepeat(alarm)
            
            // 🔥 최우선: 화면 켜기 및 풀스크린 실행 (알림보다 먼저)
            wakeUpScreenAndStartFullScreen(context, alarm)
            
            // 알림 표시 (백업용)
            showAlarmNotification(context, alarm)
            
            // 사운드와 진동 시작  
            playAlarmSound(context, alarm)
            startVibration(context, alarm)
        }
    }
    
    /**
     * 알람 해제 처리
     */
    private fun handleDismissAlarm(context: Context, intent: Intent) {
        val alarmId = intent.getIntExtra("alarm_id", -1)
        Log.d(TAG, "🔇 Dismissing alarm: $alarmId")
        
        stopRinging(context, alarmId)
        
        // 🔧 "한 번만" 알람인 경우 DB에서 자동 비활성화 (스누즈를 거쳤어도 id는 원래 알람 것)
        if (alarmId != -1) {
            launchAsync {
                val alarm = alarmRepository.getAlarmById(alarmId)
                if (alarm != null && alarm.days == "once") {
                    alarmRepository.updateAlarmStatus(alarmId, false)
                    // 울린 뒤 재부팅·시각 변경으로 다음 날 예약이 다시 잡혔을 수 있다
                    NotificationAlarmManager(context).cancelAlarm(alarmId)
                    Log.d(TAG, "✅ Disabled 'once only' alarm $alarmId")
                }
            }
        }
        
        Log.d(TAG, "✅ Alarm $alarmId completely dismissed")
    }
    
    /**
     * 울리고 있는 알람의 알림·소리·진동을 멈춘다
     */
    private fun stopRinging(context: Context, alarmId: Int) {
        // 1. 알림 취소
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancel(NotificationAlarmManager.NOTIFICATION_ID_BASE + alarmId)
        
        // 2. 해당 알람의 MediaPlayer 중지 및 해제
        activeMediaPlayers[alarmId]?.let { mediaPlayer ->
            try {
                if (mediaPlayer.isPlaying) {
                    mediaPlayer.stop()
                    Log.d(TAG, "🔇 MediaPlayer stopped for alarm $alarmId")
                }
                mediaPlayer.release()
                Log.d(TAG, "🔇 MediaPlayer released for alarm $alarmId")
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping MediaPlayer for alarm $alarmId", e)
            }
            activeMediaPlayers.remove(alarmId)
        }
        
        // 3. 전역 MediaPlayer도 확인
        activeMediaPlayer?.let { mediaPlayer ->
            try {
                if (mediaPlayer.isPlaying) {
                    mediaPlayer.stop()
                    Log.d(TAG, "🔇 Global MediaPlayer stopped")
                }
                mediaPlayer.release()
                Log.d(TAG, "🔇 Global MediaPlayer released")
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping global MediaPlayer", e)
            }
            activeMediaPlayer = null
        }
        
        // 4. 진동 중지
        stopVibration(context)
    }
    
    /**
     * 스누즈 처리
     */
    private fun handleSnoozeAlarm(context: Context, intent: Intent) {
        val alarmId = intent.getIntExtra("alarm_id", -1)
        Log.d(TAG, "😴 Snoozing alarm: $alarmId")
        
        stopRinging(context, alarmId)
        
        launchAsync {
            val alarm = alarmRepository.getAlarmById(alarmId)
            if (alarm != null && alarm.isActive && alarm.snoozeEnabled) {
                NotificationAlarmManager(context).scheduleSnoozeAlarm(alarm)
                Log.d(TAG, "😴 Alarm $alarmId snoozed for ${alarm.snoozeInterval} minutes")
            } else {
                Log.w(TAG, "Not snoozing alarm $alarmId - deleted, turned off or snooze disabled")
            }
        }
    }
    
    /**
     * 타이머 알람 해제 처리
     */
    private fun handleDismissTimer(context: Context, intent: Intent) {
        val timerName = intent.getStringExtra("timer_name") ?: "타이머"
        Log.d(TAG, "⏰ Dismissing timer alarm: $timerName")
        
        // NotificationAlarmManager를 통해 타이머 알람 해제
        val alarmManager = NotificationAlarmManager(context)
        alarmManager.dismissTimerAlarm()
        
        Log.d(TAG, "✅ Timer alarm '$timerName' dismissed successfully")
    }
    
    /**
     * 알람 알림 표시
     */
    private fun showAlarmNotification(context: Context, alarm: Alarm) {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        
        // 🐱 메리 캐릭터 풀스크린 알람 Intent
        val fullScreenIntent = Intent(context, AlarmFullScreenActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra(AlarmFullScreenActivity.EXTRA_ALARM, alarm)
            putExtra(AlarmFullScreenActivity.EXTRA_ALARM_ID, alarm.id)
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            context, 0, fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or 
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        )

        // 백업용 MainActivity Intent (알림 탭)
        val mainIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val mainPendingIntent = PendingIntent.getActivity(
            context, 1, mainIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or 
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        )
        
        // 🚫 해제/스누즈 PendingIntent 제거 - 풀스크린에서만 상호작용 가능
        
        // 🔧 알림 생성 - 해제/스누즈 버튼 제거하여 풀스크린만 강제
        val notification = NotificationCompat.Builder(context, NotificationAlarmManager.ALARM_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm)
            .setLargeIcon(android.graphics.BitmapFactory.decodeResource(context.resources, R.drawable.character_merry_idle_01))
            .setContentTitle(alarm.label.ifEmpty { "🐱 메리가 깨우고 있어요!" })
            .setContentText("${alarm.time} - 메리를 터치해서 만나보세요!")
            .setSubText("💤 화면을 터치하면 메리가 나타나요")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setContentIntent(fullScreenPendingIntent)
            .setAutoCancel(false)
            .setOngoing(true)
            .setVibrate(longArrayOf(0, 1000, 500, 1000))
            .setLights(0xFF00D4FF.toInt(), 1000, 500)
            .setDefaults(0) // 기본값 제거하고 수동 설정
            .setSound(android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM))
            .setOnlyAlertOnce(false) // 반복 알림 허용
            // 🚫 액션 버튼들 모두 제거 - 풀스크린 상호작용만 가능
            .build()
        
        // 풀스크린 강제 실행을 위한 플래그 추가
        notification.flags = notification.flags or 
                android.app.Notification.FLAG_INSISTENT or // 계속 알림
                android.app.Notification.FLAG_NO_CLEAR or  // 삭제 방지
                android.app.Notification.FLAG_SHOW_LIGHTS // LED 표시
        
        notificationManager.notify(
            NotificationAlarmManager.NOTIFICATION_ID_BASE + alarm.id,
            notification
        )
        
        Log.d(TAG, "🐱 High-priority alarm notification with fullscreen intent displayed: ${alarm.label}")
        
        // Android 14+ 추가 디버그 로그
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val canUseFullScreen = notificationManager.canUseFullScreenIntent()
            Log.d(TAG, "📱 Full Screen Intent Permission Status: $canUseFullScreen")
            if (!canUseFullScreen) {
                Log.w(TAG, "⚠️ Full Screen Intent permission not granted! Please enable it in Settings.")
            }
        }
    }
    
    /**
     * 알람음 재생
     */
    private fun playAlarmSound(context: Context, alarm: Alarm) {
        // 볼륨이 0이면 소리를 재생하지 않음 (진동만 모드)
        if (alarm.volume == 0.0f) {
            Log.d(TAG, "🔇 Volume is 0% - skipping sound playback (vibration only mode)")
            return
        }
        
        try {
            // 기존 MediaPlayer 정리
            activeMediaPlayers[alarm.id]?.let { existingPlayer ->
                try {
                    if (existingPlayer.isPlaying) {
                        existingPlayer.stop()
                    }
                    existingPlayer.release()
                } catch (e: Exception) {
                    Log.w(TAG, "Error releasing existing MediaPlayer", e)
                }
            }
            
            val soundUri = if (alarm.soundUri.isNotEmpty()) {
                android.net.Uri.parse(alarm.soundUri)
            } else {
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            }
            
            Log.d(TAG, "🔊 Playing alarm sound with volume: ${alarm.volume}")
            
            val mediaPlayer = MediaPlayer().apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setDataSource(context.createAttributionContext("alarm_sound"), soundUri)
                } else {
                    setDataSource(context, soundUri)
                }
                
                // 먼저 오디오 속성 설정
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                } else {
                    @Suppress("DEPRECATION")
                    setAudioStreamType(android.media.AudioManager.STREAM_ALARM)
                }
                
                isLooping = true // 계속 반복 재생 (알람이 확실히 들리도록)
                prepare()
                
                // prepare() 후에 볼륨 설정 (더 확실한 적용을 위해)
                setVolume(alarm.volume, alarm.volume)
                Log.d(TAG, "🔊 MediaPlayer volume set to: ${alarm.volume} (${(alarm.volume * 100).toInt()}%)")
                
                start()
                
                // 완료 리스너 - 루핑이므로 일반적으로 호출되지 않음
                setOnCompletionListener { mp ->
                    Log.d(TAG, "MediaPlayer completed for alarm ${alarm.id}")
                    activeMediaPlayers.remove(alarm.id)
                    mp.release()
                }
            }
            
            // MediaPlayer를 저장하여 나중에 중지할 수 있도록 함
            activeMediaPlayers[alarm.id] = mediaPlayer
            activeMediaPlayer = mediaPlayer
            
            Log.d(TAG, "🔊 Alarm sound started and stored for alarm ${alarm.id}")
            
        } catch (e: Exception) {
            Log.e(TAG, "Failed to play alarm sound", e)
        }
    }
    
    /**
     * 진동 시작
     */
    private fun startVibration(context: Context, alarm: Alarm) {
        // 진동 조건: vibrationEnabled이거나 볼륨이 0%인 경우
        val shouldVibrate = alarm.vibrationEnabled || alarm.volume == 0.0f
        
        if (!shouldVibrate) {
            Log.d(TAG, "Vibration disabled - vibrationEnabled: ${alarm.vibrationEnabled}, volume: ${alarm.volume}")
            return
        }
        
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vibratorManager.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            
            // 더 긴 진동 패턴으로 알람 진동 강화
            val pattern = longArrayOf(0, 1000, 500, 1000, 500, 1000, 500, 1000)
            
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(
                    VibrationEffect.createWaveform(pattern, 0), // 무한 반복 진동
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .build()
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(pattern, 0) // 무한 반복
            }
            
            Log.d(TAG, "🔊 Vibration started - vibrationEnabled: ${alarm.vibrationEnabled}, volume: ${alarm.volume}")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start vibration", e)
        }
    }
    
    /**
     * 진동 중지
     */
    private fun stopVibration(context: Context) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vibratorManager.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            
            vibrator.cancel()
            Log.d(TAG, "Vibration stopped")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to stop vibration", e)
        }
    }
    
    /**
     * 🔥 화면 켜기 및 풀스크린 알람 강제 실행
     */
    private fun wakeUpScreenAndStartFullScreen(context: Context, alarm: Alarm) {
        try {
            Log.d(TAG, "🔥 Attempting to wake up screen and start fullscreen alarm")
            
            // 1. 화면 켜기 - 더 강력한 WakeLock
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            val wakeLock = powerManager.newWakeLock(
                PowerManager.FULL_WAKE_LOCK or 
                PowerManager.ACQUIRE_CAUSES_WAKEUP or 
                PowerManager.ON_AFTER_RELEASE,
                "SemoAlarm:FullWakeUp"
            )
            
            wakeLock.acquire(10000) // 10초 동안 화면 유지
            Log.d(TAG, "🔥 WakeLock acquired - screen should turn on")
            
            // 2. 짧은 지연 후 풀스크린 액티비티 실행 (화면이 완전히 켜진 후)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                try {
                    val fullScreenIntent = Intent(context, AlarmFullScreenActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or 
                                Intent.FLAG_ACTIVITY_CLEAR_TASK or  // CLEAR_TASK로 변경
                                Intent.FLAG_ACTIVITY_NO_ANIMATION or
                                Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                        putExtra(AlarmFullScreenActivity.EXTRA_ALARM, alarm)
                        putExtra(AlarmFullScreenActivity.EXTRA_ALARM_ID, alarm.id)
                        putExtra("WAKE_UP_SCREEN", true) // 추가 플래그
                    }
                    
                    context.startActivity(fullScreenIntent)
                    Log.d(TAG, "🔥 AlarmFullScreenActivity started with enhanced flags!")
                    
                } catch (activityException: Exception) {
                    Log.e(TAG, "🚫 Failed to start AlarmFullScreenActivity", activityException)
                    
                    // 백업: MainActivity 실행
                    try {
                        val backupIntent = Intent(context, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            putExtra("SHOW_ALARM_NOTIFICATION", alarm.id)
                        }
                        context.startActivity(backupIntent)
                        Log.d(TAG, "🔄 Backup: MainActivity started instead")
                    } catch (backupException: Exception) {
                        Log.e(TAG, "🚫 Even backup MainActivity failed!", backupException)
                    }
                }
            }, 500) // 500ms 지연
            
            // 10초 후 WakeLock 해제
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                if (wakeLock.isHeld) {
                    wakeLock.release()
                    Log.d(TAG, "🔥 WakeLock released after 10 seconds")
                }
            }, 10000)
            
        } catch (e: Exception) {
            Log.e(TAG, "🚫 Failed to wake up screen and start fullscreen", e)
            
            // 최후의 수단: 알림만으로라도 사용자 알림
            Log.w(TAG, "⚠️ Fallback: Relying on high-priority notification only")
        }
    }
}