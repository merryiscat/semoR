package com.semo.alarm.services

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.semo.alarm.R
import com.semo.alarm.data.repositories.AlarmRepository
import com.semo.alarm.data.repositories.TimerRepository
import com.semo.alarm.ui.activities.AlarmFullScreenActivity
import com.semo.alarm.utils.NotificationAlarmManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 알람과 타이머 종료의 울림을 맡는 포그라운드 서비스.
 *
 * 소리·진동·알림·해제·스누즈가 모두 여기서 일어난다. 울리는 것이 여럿이면 가장 나중 것의 소리와 진동만 내고,
 * 알림은 항목마다 따로 띄워 하나씩 끌 수 있게 한다. 울리는 것이 없어지면 스스로 끝난다.
 * 모든 상태는 메인 스레드에서만 다룬다.
 */
@AndroidEntryPoint
class AlarmRingService : Service() {

    @Inject
    lateinit var alarmRepository: AlarmRepository

    @Inject
    lateinit var timerRepository: TimerRepository

    enum class Kind { ALARM, TIMER }

    /**
     * 지금 울리고 있는 알람 또는 타이머 하나
     */
    data class RingingItem(
        val kind: Kind,
        val id: Int,
        val title: String,
        val detail: String,
        val soundUri: String,
        val volume: Float,
        val vibrate: Boolean,
        val canSnooze: Boolean
    ) {
        val notificationId: Int get() = notificationIdFor(kind, id)
    }

    companion object {
        private const val TAG = "AlarmRingService"

        private const val ACTION_RING = "com.semo.alarm.ring.RING"
        private const val ACTION_DISMISS = "com.semo.alarm.ring.DISMISS"
        private const val ACTION_SNOOZE = "com.semo.alarm.ring.SNOOZE"
        private const val ACTION_STOP = "com.semo.alarm.ring.STOP"

        private const val EXTRA_KIND = "ring_kind"
        private const val EXTRA_ID = "ring_id"
        private const val EXTRA_TITLE = "ring_title"

        // 알림 id는 PendingIntent의 requestCode로도 쓴다. 항목마다 달라야 하나씩 끌 수 있다.
        private const val ALARM_NOTIFICATION_ID_BASE = 10000
        private const val TIMER_NOTIFICATION_ID_BASE = 40000

        // 울릴 내용을 DB에서 읽기 전에 잠깐 쓰는 포그라운드 알림
        private const val STARTING_NOTIFICATION_ID = 9000

        private const val SCREEN_WAKE_MILLIS = 10_000L
        private const val DEFAULT_TIMER_VOLUME = 0.7f
        private val VIBRATION_PATTERN = longArrayOf(0, 1000, 500)

        private val ringingState = MutableLiveData<List<RingingItem>>(emptyList())

        /**
         * 지금 울리는 것들. 마지막 것이 소리를 내고 있는 항목이다.
         */
        val ringingItems: LiveData<List<RingingItem>> = ringingState

        fun isRinging(): Boolean = ringingState.value.orEmpty().isNotEmpty()

        fun notificationIdFor(kind: Kind, id: Int): Int = when (kind) {
            Kind.ALARM -> ALARM_NOTIFICATION_ID_BASE + id
            Kind.TIMER -> TIMER_NOTIFICATION_ID_BASE + id
        }

        fun ringAlarm(context: Context, alarmId: Int) {
            startRing(context, commandIntent(context, ACTION_RING, Kind.ALARM, alarmId))
        }

        fun ringTimer(context: Context, timerId: Int, timerName: String) {
            val intent = commandIntent(context, ACTION_RING, Kind.TIMER, timerId)
                .putExtra(EXTRA_TITLE, timerName)
            startRing(context, intent)
        }

        fun dismiss(context: Context, kind: Kind, id: Int) {
            sendCommand(context, commandIntent(context, ACTION_DISMISS, kind, id))
        }

        fun snooze(context: Context, alarmId: Int) {
            sendCommand(context, commandIntent(context, ACTION_SNOOZE, Kind.ALARM, alarmId))
        }

        /**
         * 울리는 중에 알람을 끄거나 고치거나 지웠을 때 그 울림만 멈춘다. 알람의 켜짐 상태는 건드리지 않는다.
         */
        fun stopAlarm(context: Context, alarmId: Int) {
            val isRingingNow = ringingState.value.orEmpty().any { it.kind == Kind.ALARM && it.id == alarmId }
            if (isRingingNow) {
                sendCommand(context, commandIntent(context, ACTION_STOP, Kind.ALARM, alarmId))
            }
        }

        private fun commandIntent(context: Context, action: String, kind: Kind, id: Int): Intent {
            return Intent(context, AlarmRingService::class.java).apply {
                this.action = action
                putExtra(EXTRA_KIND, kind.name)
                putExtra(EXTRA_ID, id)
            }
        }

        private fun startRing(context: Context, intent: Intent) {
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                // 시스템이 백그라운드에서의 포그라운드 서비스 시작을 막은 경우. 보통 서비스로라도 울려 본다.
                Log.e(TAG, "Foreground start refused, trying a plain start", e)
                sendCommand(context, intent)
            }
        }

        private fun sendCommand(context: Context, intent: Intent) {
            try {
                context.startService(intent)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to deliver ${intent.action}", e)
            }
        }
    }

    private data class RingKey(val kind: Kind, val id: Int)

    private val RingingItem.key: RingKey get() = RingKey(kind, id)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // 울리기 시작한 순서대로 담는다. 마지막 것이 소리를 내는 항목이다.
    private val ringing = LinkedHashMap<RingKey, RingingItem>()

    // 전체 화면 인텐트를 이미 보낸 항목. 알림을 다시 띄울 때 화면이 또 뜨지 않게 한다.
    private val announced = mutableSetOf<RingKey>()

    // 울릴 내용을 DB에서 읽고 있는 요청. 읽는 사이에 해제·정지가 오면 지워서 뒤늦게 울리지 않게 한다.
    private val loadingRequests = HashMap<RingKey, Int>()
    private var nextRequestNumber = 0

    private lateinit var notificationManager: NotificationManager
    private lateinit var alarmScheduler: NotificationAlarmManager

    private var foregroundNotificationId: Int? = null
    private var lastStartId = 0
    private var pendingWork = 0
    private var destroyed = false

    private var soundingItem: RingingItem? = null
    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var largeIcon: Bitmap? = null

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // 만들면서 울림용 알림 채널도 준비된다
        alarmScheduler = NotificationAlarmManager(this)
        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId

        val action = intent?.action
        val kind = intent?.getStringExtra(EXTRA_KIND)?.let { name -> Kind.values().firstOrNull { it.name == name } }
        val id = intent?.getIntExtra(EXTRA_ID, -1) ?: -1
        Log.d(TAG, "onStartCommand: action=$action, kind=$kind, id=$id")

        if (action == ACTION_RING) {
            // startForegroundService로 시작됐으므로 DB를 읽기 전에 곧바로 포그라운드가 돼야 한다
            enterForegroundWhileLoading(kind ?: Kind.ALARM)
        }

        when {
            kind == null -> stopIfIdle()
            action == ACTION_RING -> handleRing(kind, id, intent.getStringExtra(EXTRA_TITLE))
            action == ACTION_DISMISS -> handleDismiss(kind, id)
            action == ACTION_SNOOZE && kind == Kind.ALARM -> handleSnooze(id)
            action == ACTION_STOP -> {
                stopRinging(RingKey(kind, id))
                stopIfIdle()
            }
            else -> stopIfIdle()
        }

        // 울리는 도중 프로세스가 죽었다 살아나면 같은 명령을 다시 받아 이어서 울린다
        return START_REDELIVER_INTENT
    }

    // ---------------------------------------------------------------------------------------------
    // 명령 처리
    // ---------------------------------------------------------------------------------------------

    private fun handleRing(kind: Kind, id: Int, titleFromCaller: String?) {
        val key = RingKey(kind, id)
        val requestNumber = ++nextRequestNumber
        loadingRequests[key] = requestNumber

        launchWork {
            val item = when (kind) {
                Kind.ALARM -> loadAlarmItem(id)
                Kind.TIMER -> loadTimerItem(id, titleFromCaller)
            }
            if (loadingRequests[key] != requestNumber) {
                Log.d(TAG, "Not ringing $kind $id - dismissed or requested again while loading")
                return@launchWork
            }
            loadingRequests.remove(key)

            if (item == null) {
                Log.w(TAG, "Not ringing $kind $id - deleted or turned off")
            } else {
                startRinging(item)
            }
        }
    }

    private fun handleDismiss(kind: Kind, id: Int) {
        Log.d(TAG, "Dismissing $kind $id")
        stopRinging(RingKey(kind, id))

        if (kind == Kind.ALARM) {
            // "한 번만" 알람은 해제하면 꺼진다 (스누즈를 거쳤어도 id는 원래 알람 것)
            launchWork {
                val alarm = alarmRepository.getAlarmById(id)
                if (alarm != null && alarm.days == "once") {
                    alarmRepository.updateAlarmStatus(id, false)
                    // 울린 뒤 재부팅·시각 변경으로 다음 날 예약이 다시 잡혔을 수 있다
                    alarmScheduler.cancelAlarm(id)
                    Log.d(TAG, "Disabled 'once only' alarm $id")
                }
            }
        } else {
            stopIfIdle()
        }
    }

    private fun handleSnooze(alarmId: Int) {
        Log.d(TAG, "Snoozing alarm $alarmId")
        stopRinging(RingKey(Kind.ALARM, alarmId))

        launchWork {
            val alarm = alarmRepository.getAlarmById(alarmId)
            if (alarm != null && alarm.isActive && alarm.snoozeEnabled) {
                alarmScheduler.scheduleSnoozeAlarm(alarm)
            } else {
                Log.w(TAG, "Not snoozing alarm $alarmId - deleted, turned off or snooze disabled")
            }
        }
    }

    /**
     * 예약이 남아 있었더라도 DB에 없거나 꺼진 알람은 울리지 않는다.
     * DB를 읽지 못하면 울려야 할 알람을 놓치지 않도록 기본값으로 울린다.
     */
    private suspend fun loadAlarmItem(alarmId: Int): RingingItem? {
        val alarm = try {
            alarmRepository.getAlarmById(alarmId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to read alarm $alarmId, ringing with defaults", e)
            return RingingItem(
                kind = Kind.ALARM,
                id = alarmId,
                title = "알람",
                detail = "",
                soundUri = "",
                volume = 1.0f,
                vibrate = true,
                canSnooze = false
            )
        }
        if (alarm == null || !alarm.isActive) return null

        return RingingItem(
            kind = Kind.ALARM,
            id = alarm.id,
            title = alarm.label.ifEmpty { "알람" },
            detail = alarm.time,
            soundUri = alarm.soundUri,
            volume = alarm.volume,
            // 볼륨 0%는 진동만 모드다
            vibrate = alarm.vibrationEnabled || alarm.volume <= 0f,
            canSnooze = alarm.snoozeEnabled
        )
    }

    private suspend fun loadTimerItem(timerId: Int, titleFromCaller: String?): RingingItem {
        val template = try {
            timerRepository.getTemplateById(timerId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to read timer $timerId, ringing with defaults", e)
            null
        }
        val name = titleFromCaller ?: template?.name ?: "타이머"
        val volume = template?.volume ?: DEFAULT_TIMER_VOLUME

        return RingingItem(
            kind = Kind.TIMER,
            id = timerId,
            title = "⏰ $name 완료!",
            detail = "타이머",
            soundUri = template?.soundUri.orEmpty(),
            volume = volume,
            vibrate = template?.vibrationEnabled == true || volume <= 0f,
            canSnooze = false
        )
    }

    // ---------------------------------------------------------------------------------------------
    // 울림 시작과 끝
    // ---------------------------------------------------------------------------------------------

    private fun startRinging(item: RingingItem) {
        // 같은 것이 다시 울리면 맨 뒤로 옮긴다
        ringing.remove(item.key)
        ringing[item.key] = item
        announced.remove(item.key)
        publishState()

        acquireWakeLock()
        wakeScreen()
        showFrontNotification()
        applyOutput()
        openRingScreen(item)

        Log.d(TAG, "Ringing ${item.kind} ${item.id} (${ringing.size} ringing)")
    }

    /**
     * 한 항목의 울림을 멈춘다. 남은 것이 있으면 그중 마지막 것이 이어서 소리를 낸다.
     */
    private fun stopRinging(key: RingKey) {
        val removed = ringing.remove(key)
        announced.remove(key)
        loadingRequests.remove(key)
        val notificationId = notificationIdFor(key.kind, key.id)

        if (removed != null) {
            publishState()
            applyOutput()
            if (ringing.isEmpty()) {
                leaveForeground()
                releaseWakeLock()
            } else if (foregroundNotificationId == notificationId) {
                showFrontNotification()
            }
        }

        // 프로세스가 죽었다 살아난 뒤 남아 있던 알림도 함께 지운다
        notificationManager.cancel(notificationId)
    }

    private fun publishState() {
        ringingState.value = ringing.values.toList()
    }

    /**
     * DB 작업이 끝날 때까지 서비스가 끝나지 않게 붙잡는다.
     */
    private fun launchWork(block: suspend () -> Unit) {
        pendingWork++
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Ring command failed", e)
            } finally {
                pendingWork--
                stopIfIdle()
            }
        }
    }

    private fun stopIfIdle() {
        if (destroyed || ringing.isNotEmpty() || pendingWork > 0) return

        leaveForeground()
        // 그사이 새 명령이 왔으면 시스템이 멈추지 않고 그 명령을 넘겨 준다
        val stopping = stopSelfResult(lastStartId)
        Log.d(TAG, "Nothing ringing, stopSelf=$stopping")
    }

    override fun onDestroy() {
        destroyed = true
        scope.cancel()

        // 정상 종료라면 이미 비어 있다. 시스템이 서비스를 내리는 경우에도 남는 것이 없게 한다.
        ringing.values.forEach { notificationManager.cancel(it.notificationId) }
        ringing.clear()
        announced.clear()
        loadingRequests.clear()
        publishState()

        stopSound()
        stopVibration()
        soundingItem = null
        releaseWakeLock()
        leaveForeground()

        Log.d(TAG, "AlarmRingService destroyed")
        super.onDestroy()
    }

    // ---------------------------------------------------------------------------------------------
    // 소리와 진동
    // ---------------------------------------------------------------------------------------------

    /**
     * 소리와 진동을 맨 뒤 항목의 설정에 맞춘다. 울리는 것이 없으면 모두 끈다.
     */
    private fun applyOutput() {
        val front = ringing.values.lastOrNull()
        if (front === soundingItem) return

        stopSound()
        stopVibration()
        soundingItem = front
        if (front == null) return

        if (front.vibrate) startVibration()
        if (front.volume > 0f) {
            playSound(front, soundCandidates(front.soundUri), 0)
        } else {
            Log.d(TAG, "Volume is 0% - vibration only")
        }
    }

    /**
     * 저장된 소리부터 기본 알람음·알림음·벨소리 차례로 시도할 목록.
     * 저장된 값이 주소가 아니라 화면에 보이던 글자("벨소리 1" 등)일 수 있어 그런 값은 뺀다.
     */
    private fun soundCandidates(savedSoundUri: String): List<Uri> {
        val candidates = LinkedHashSet<Uri>()
        if (savedSoundUri.isNotBlank()) {
            val saved = Uri.parse(savedSoundUri)
            if (!saved.scheme.isNullOrEmpty()) {
                candidates.add(saved)
            } else {
                Log.w(TAG, "Saved sound is not a URI, using the default alarm sound: $savedSoundUri")
            }
        }
        listOf(RingtoneManager.TYPE_ALARM, RingtoneManager.TYPE_NOTIFICATION, RingtoneManager.TYPE_RINGTONE)
            .mapNotNullTo(candidates) { RingtoneManager.getDefaultUri(it) }
        return candidates.toList()
    }

    /**
     * [candidates]의 [startIndex]번째부터 재생되는 것이 나올 때까지 시도한다.
     * 하나도 재생하지 못하면 무음으로 끝나지 않도록 진동을 켠다.
     */
    private fun playSound(item: RingingItem, candidates: List<Uri>, startIndex: Int) {
        val volume = item.volume.coerceIn(0f, 1f)

        for (index in startIndex until candidates.size) {
            val uri = candidates[index]
            val player = MediaPlayer()
            try {
                player.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                player.setDataSource(this, uri)
                player.isLooping = true
                player.prepare()
                player.setVolume(volume, volume)
                player.setOnErrorListener { failed, what, extra ->
                    Log.e(TAG, "Playback error what=$what extra=$extra for $uri")
                    // 재생 도중 끊기면 다음 후보로 넘어간다
                    if (mediaPlayer === failed && soundingItem === item) {
                        stopSound()
                        playSound(item, candidates, index + 1)
                    }
                    true
                }
                player.start()
                mediaPlayer = player
                Log.d(TAG, "Playing $uri at ${(volume * 100).toInt()}%")
                return
            } catch (e: Exception) {
                Log.w(TAG, "Cannot play $uri, trying the next sound", e)
                player.release()
            }
        }

        Log.e(TAG, "No playable alarm sound - falling back to vibration")
        startVibration()
    }

    private fun stopSound() {
        val player = mediaPlayer ?: return
        mediaPlayer = null
        try {
            player.setOnErrorListener(null)
            if (player.isPlaying) player.stop()
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping MediaPlayer", e)
        } finally {
            player.release()
        }
    }

    private fun startVibration() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(
                    VibrationEffect.createWaveform(VIBRATION_PATTERN, 0),
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .build()
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(VIBRATION_PATTERN, 0)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start vibration", e)
        }
    }

    private fun stopVibration() {
        try {
            vibrator?.cancel()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to stop vibration", e)
        }
    }

    /**
     * 화면이 꺼진 채로도 소리가 이어지도록 울리는 동안 CPU를 깨워 둔다.
     * 울림에는 시간 제한이 없으므로 제한 없이 잡고, 울리는 것이 없어지거나 서비스가 끝날 때 놓는다.
     */
    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        try {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SemoAlarm:Ringing").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to acquire wake lock", e)
        }
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to release wake lock", e)
        }
        wakeLock = null
    }

    /**
     * 전체 화면 인텐트가 허용되지 않은 기기에서도 알림의 해제 버튼이 보이도록 화면을 잠깐 켠다.
     * 시간이 지나면 스스로 풀린다.
     */
    private fun wakeScreen() {
        try {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (powerManager.isInteractive) return

            @Suppress("DEPRECATION")
            powerManager.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "SemoAlarm:RingScreen"
            ).acquire(SCREEN_WAKE_MILLIS)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to wake the screen", e)
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 알림과 화면
    // ---------------------------------------------------------------------------------------------

    private fun enterForegroundWhileLoading(kind: Kind) {
        val front = ringing.values.lastOrNull()
        if (front != null) {
            showForeground(front.notificationId, buildNotification(front))
        } else {
            showForeground(STARTING_NOTIFICATION_ID, buildLoadingNotification(kind))
        }
    }

    /**
     * 맨 뒤 항목의 알림을 포그라운드 알림으로 삼는다.
     * 포그라운드 알림의 id가 바뀌면 시스템이 앞의 것을 지우므로, 아직 울리는 항목이면 보통 알림으로 다시 띄운다.
     */
    private fun showFrontNotification() {
        val front = ringing.values.lastOrNull() ?: return
        val previousId = foregroundNotificationId

        showForeground(front.notificationId, buildNotification(front))

        if (previousId != null && previousId != front.notificationId) {
            val previous = ringing.values.firstOrNull { it.notificationId == previousId }
            if (previous != null) {
                notificationManager.notify(previousId, buildNotification(previous))
            } else {
                notificationManager.cancel(previousId)
            }
        }
    }

    private fun showForeground(notificationId: Int, notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
            } else {
                startForeground(notificationId, notification)
            }
        } catch (e: Exception) {
            // 포그라운드가 되지 못해도 울림과 알림은 이어 간다
            Log.e(TAG, "startForeground refused, posting a plain notification", e)
            try {
                notificationManager.notify(notificationId, notification)
            } catch (notifyError: Exception) {
                Log.e(TAG, "Failed to post notification $notificationId", notifyError)
            }
        }
        foregroundNotificationId = notificationId
    }

    private fun leaveForeground() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        foregroundNotificationId?.let { notificationManager.cancel(it) }
        foregroundNotificationId = null
    }

    private fun buildNotification(item: RingingItem): Notification {
        val screenIntent = PendingIntent.getActivity(
            this,
            item.notificationId,
            AlarmFullScreenActivity.createIntent(this, item.kind, item.id),
            pendingIntentFlags()
        )
        val dismissIntent = PendingIntent.getService(
            this,
            item.notificationId,
            commandIntent(this, ACTION_DISMISS, item.kind, item.id),
            pendingIntentFlags()
        )

        val builder = NotificationCompat.Builder(this, NotificationAlarmManager.RING_CHANNEL_ID)
            .setSmallIcon(if (item.kind == Kind.TIMER) R.drawable.ic_timer else R.drawable.ic_alarm)
            .setLargeIcon(loadLargeIcon())
            .setContentTitle(item.title)
            .setContentText(item.detail)
            .setColor(0xFF00D4FF.toInt())
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(screenIntent)
            .addAction(R.drawable.ic_alarm_off, "해제", dismissIntent)

        if (item.canSnooze) {
            val snoozeIntent = PendingIntent.getService(
                this,
                item.notificationId,
                commandIntent(this, ACTION_SNOOZE, item.kind, item.id),
                pendingIntentFlags()
            )
            builder.addAction(R.drawable.ic_snooze, "스누즈", snoozeIntent)
        }

        // 전체 화면은 항목이 울리기 시작할 때 한 번만 띄운다
        if (announced.add(item.key)) {
            builder.setFullScreenIntent(screenIntent, true)
        }

        return builder.build()
    }

    private fun buildLoadingNotification(kind: Kind): Notification {
        return NotificationCompat.Builder(this, NotificationAlarmManager.RING_CHANNEL_ID)
            .setSmallIcon(if (kind == Kind.TIMER) R.drawable.ic_timer else R.drawable.ic_alarm)
            .setContentTitle(if (kind == Kind.TIMER) "타이머" else "알람")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun pendingIntentFlags(): Int {
        return PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
    }

    private fun loadLargeIcon(): Bitmap? {
        if (largeIcon == null) {
            largeIcon = BitmapFactory.decodeResource(resources, R.drawable.character_merry_idle_01)
        }
        return largeIcon
    }

    /**
     * 앱이 화면에 보이는 중이면 해제 화면을 바로 연다.
     * 백그라운드에서는 시스템이 이 호출을 조용히 막으며, 그때는 알림의 전체 화면 인텐트가 화면을 띄운다.
     */
    private fun openRingScreen(item: RingingItem) {
        try {
            startActivity(AlarmFullScreenActivity.createIntent(this, item.kind, item.id))
        } catch (e: Exception) {
            Log.w(TAG, "Could not open the ring screen directly", e)
        }
    }
}
