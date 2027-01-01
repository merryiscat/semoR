package com.semo.alarm.services

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.CountDownTimer
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.semo.alarm.R
import com.semo.alarm.data.repositories.TimerRepository
import com.semo.alarm.receivers.TimerAlarmReceiver
import com.semo.alarm.ui.activities.MainActivity
import com.semo.alarm.utils.TimerClock
import com.semo.alarm.utils.TimerEnd
import com.semo.alarm.utils.TimerEndStore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

// ---------------------------------------------------------------------------------------------
// 끝나는 시각 계산. Android 클래스에 기대지 않는다.
// ---------------------------------------------------------------------------------------------

/**
 * 끝난 지 이만큼이 안 된 타이머는 되살릴 때 울린다. 그보다 오래됐으면 울리지 않고 끝난 것으로만 정리한다.
 */
internal const val TIMER_RING_GRACE_MILLIS = 60_000L

/**
 * [now]에서 [durationMillis] 뒤에 끝나는 타이머의 끝나는 시각
 */
internal fun timerEndAfter(now: TimerClock, durationMillis: Long, timerName: String): TimerEnd {
    return TimerEnd(
        elapsedMillis = now.elapsedMillis + durationMillis,
        wallMillis = now.wallMillis + durationMillis,
        bootCount = now.bootCount,
        timerName = timerName
    )
}

/**
 * 끝날 때까지 남은 시간. 이미 지났으면 0 이하이고, 절댓값이 지난 시간이다.
 *
 * 끝나는 시각을 적은 부팅과 지금 부팅이 같으면 부팅 뒤 흐른 시간으로 잰다(시계를 바꿔도 어긋나지 않는다).
 * 재부팅했거나 부팅 횟수를 알 수 없으면 시계 시각으로 잰다.
 */
internal fun timerRemainingMillis(end: TimerEnd, now: TimerClock): Long {
    val sameBoot = end.bootCount >= 0 && end.bootCount == now.bootCount
    return if (sameBoot) {
        end.elapsedMillis - now.elapsedMillis
    } else {
        end.wallMillis - now.wallMillis
    }
}

/**
 * 화면과 DB에 쓰는 남은 초. 1초가 안 되는 나머지는 버리고, 지났으면 0이다.
 */
internal fun timerRemainingSeconds(end: TimerEnd, now: TimerClock): Int {
    val seconds = timerRemainingMillis(end, now).coerceAtLeast(0L) / 1000L
    return seconds.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}

internal fun hasTimerEnded(end: TimerEnd, now: TimerClock): Boolean {
    return timerRemainingMillis(end, now) <= 0L
}

/**
 * 서비스가 지금 돌리고 있는 타이머의 끝나는 시각 기록을 지금 시계 기준으로 다시 적는다.
 *
 * 서비스가 돌리고 있다면 그 기록은 이번 부팅에서 적은 것이므로 남은 시간은 부팅 뒤 흐른 시간으로 잰다.
 * 그래서 [TimerEnd.elapsedMillis]는 그대로 두고(서비스의 카운트다운, 종료 알람과 같은 값이다) 시계 시각만 고친다.
 * 실행 중에 시계를 바꿨을 때 이렇게 해 두지 않으면, 재부팅한 뒤 시계 시각으로 잴 때 바꾼 만큼 어긋난다.
 */
internal fun refreshRunningTimerEnd(end: TimerEnd, now: TimerClock): TimerEnd {
    val remainingMillis = end.elapsedMillis - now.elapsedMillis
    return end.copy(
        wallMillis = now.wallMillis + remainingMillis,
        bootCount = now.bootCount
    )
}

/**
 * DB에 적힌 타이머의 상태
 */
internal enum class TimerDbState {
    /** DB에 없다 (지워졌다) */
    MISSING,

    /** DB에 있고 실행 중이 아니라고 적혀 있다 */
    NOT_RUNNING,

    /** DB에 있고 실행 중이라고 적혀 있다 */
    RUNNING
}

/**
 * 서비스가 돌리고 있지 않은 타이머를 어떻게 되돌릴지
 */
internal sealed class TimerRecovery {
    /** 아직 끝나지 않았다. [end]는 지금 부팅 기준으로 다시 적은 끝나는 시각이다. */
    data class Resume(val end: TimerEnd, val remainingSeconds: Int) : TimerRecovery()

    /** 이미 끝났다. 방금 끝난 것이면 [ring]이 true다. */
    data class Finish(val ring: Boolean) : TimerRecovery()

    /** 끝나는 시각 기록이 없어 언제 끝나는지 알 수 없다. 멈춘 상태로 돌린다. */
    object Pause : TimerRecovery()

    /** 지워진 타이머의 끝나는 시각 기록이다. 기록과 종료 알람을 없앤다. */
    object Discard : TimerRecovery()

    /** 맞출 것이 없다. */
    object Leave : TimerRecovery()
}

/**
 * 서비스가 돌리고 있지 않은 타이머를, DB의 상태([dbState])와 끝나는 시각 기록([end])에 비춰 어떻게 할지 정한다.
 *
 * 끝나는 시각 기록은 시작·시간 추가 때 곧바로 쓰이고 일시정지·리셋·삭제·종료 때 곧바로 지워진다. DB의 실행 상태는
 * 그보다 늦게 쓰이므로, 둘이 다르면 기록을 믿는다: 기록이 남아 있으면 DB가 실행 중이 아니라고 해도 실행 중인 타이머다
 * (시작을 받아들인 직후 DB에 쓰이기 전에 프로세스가 죽은 경우). 지워진 타이머의 기록만 버린다.
 */
internal fun recoverTimer(dbState: TimerDbState, end: TimerEnd?, now: TimerClock): TimerRecovery {
    if (end == null) {
        return if (dbState == TimerDbState.RUNNING) TimerRecovery.Pause else TimerRecovery.Leave
    }
    if (dbState == TimerDbState.MISSING) return TimerRecovery.Discard
    return recoverRunningTimer(end, now)
}

/**
 * 실행 중인 타이머(서비스가 돌리고 있지는 않다)를 끝나는 시각 기록([end])에 비춰 어떻게 할지 정한다.
 */
internal fun recoverRunningTimer(end: TimerEnd?, now: TimerClock): TimerRecovery {
    if (end == null) return TimerRecovery.Pause

    val remainingMillis = timerRemainingMillis(end, now)
    if (remainingMillis <= 0L) {
        return TimerRecovery.Finish(ring = -remainingMillis <= TIMER_RING_GRACE_MILLIS)
    }
    return TimerRecovery.Resume(
        end = timerEndAfter(now, remainingMillis, end.timerName),
        remainingSeconds = timerRemainingSeconds(end, now)
    )
}

/**
 * 아직 서비스가 받아들이지 않은 타이머 시작 요청. Android 클래스에 기대지 않는다.
 *
 * 시작을 누르고 서비스가 실제로 타이머를 돌리기까지는 틈이 있다(DB를 읽고, 서비스에 명령이 전달되는 동안).
 * 그 틈에 리셋하거나 지운 타이머가 뒤늦게 도착한 시작 명령으로 되살아나지 않게, 시작을 누른 순간 [issue]로
 * 번호를 받아 명령에 싣고 서비스는 [accept]가 true일 때만 시작한다. 리셋·삭제는 [cancel]로 그때까지의 요청을 버린다.
 * 타이머마다 가장 나중 요청 하나만 살아 있다.
 */
internal class TimerStartRequests {
    private val pending = HashMap<Int, Long>()
    private var lastNumber = 0L

    /**
     * 새 시작 요청의 번호. 같은 타이머의 앞선 요청은 이것으로 바뀐다.
     */
    @Synchronized
    fun issue(timerId: Int): Long {
        lastNumber++
        pending[timerId] = lastNumber
        return lastNumber
    }

    /**
     * 요청이 아직 살아 있는지
     */
    @Synchronized
    fun isPending(timerId: Int, number: Long): Boolean {
        return pending[timerId] == number
    }

    /**
     * 요청이 아직 살아 있으면 받아들인다. 받아들인 요청은 더는 기다리는 요청이 아니다.
     *
     * @return 받아들였으면 true. 버려졌거나 새 요청으로 바뀌었거나 이미 받아들인 요청이면 false.
     */
    @Synchronized
    fun accept(timerId: Int, number: Long): Boolean {
        if (pending[timerId] != number) return false
        pending.remove(timerId)
        return true
    }

    /**
     * 그 타이머의 기다리는 요청을 버린다. 이 뒤에 [issue]로 받은 요청은 살아 있다.
     */
    @Synchronized
    fun cancel(timerId: Int) {
        pending.remove(timerId)
    }
}

/**
 * 타이머 백그라운드 실행을 위한 Foreground Service
 * 앱이 종료되어도 타이머가 계속 실행되도록 함
 * 여러 타이머를 동시에 관리하는 다중 타이머 시스템
 *
 * 타이머가 언제 끝나는지는 TimerEndStore에 적어 두고 같은 시각에 TimerAlarmReceiver로 가는 알람을 건다.
 * 이 서비스의 카운트다운은 화면 표시용이고, 화면이 꺼져 카운트다운이 멈추거나 프로세스가 죽었을 때는 그 알람이
 * 종료를 처리한다. 서비스의 상태는 모두 메인 스레드에서만 다룬다.
 */
@AndroidEntryPoint
class TimerForegroundService : Service() {
    
    @Inject
    lateinit var timerRepository: TimerRepository
    
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    
    companion object {
        private const val TAG = "TimerForegroundService"
        private const val NOTIFICATION_ID_BASE = 2000 // 기본 ID
        private const val CHANNEL_ID = "timer_foreground_channel"
        private const val DEFAULT_TIMER_NAME = "타이머"
        private const val NO_RUN = -1L
        private const val NO_START_REQUEST = -1L
        
        // Service actions
        private const val ACTION_START_TIMER = "START_TIMER" // requestStart로만 보낸다
        const val ACTION_PAUSE_TIMER = "PAUSE_TIMER"
        const val ACTION_STOP_TIMER = "STOP_TIMER"
        const val ACTION_TIMER_COMPLETE = "TIMER_COMPLETE"
        const val ACTION_ADD_TIME = "ADD_TIME"
        private const val ACTION_RESUME_TIMERS = "RESUME_TIMERS"

        // Intent extras
        private const val EXTRA_TIMER_NAME = "timer_name"
        private const val EXTRA_TIMER_DURATION = "timer_duration"
        private const val EXTRA_START_REQUEST = "start_request"
        const val EXTRA_TIMER_ID = "timer_id"
        const val EXTRA_ADD_SECONDS = "add_seconds"
        private const val EXTRA_TIMER_IDS = "timer_ids"
        private const val EXTRA_END_ELAPSED_MILLIS = "end_elapsed_millis"
        
        // Broadcast actions for UI updates
        const val BROADCAST_TIMER_UPDATE = "com.semo.alarm.TIMER_UPDATE"
        const val BROADCAST_TIMER_COMPLETE = "com.semo.alarm.TIMER_COMPLETE"
        const val BROADCAST_TIMER_STOPPED = "com.semo.alarm.TIMER_STOPPED"
        
        // Broadcast extras
        const val EXTRA_REMAINING_SECONDS = "remaining_seconds"
        const val EXTRA_IS_RUNNING = "is_running"
        
        // 지금 서비스가 메모리에 들고 있는 타이머(일시정지 포함). 서비스 밖에서 서비스에 알릴지 정할 때 본다.
        private val trackedTimerIds: MutableSet<Int> = ConcurrentHashMap.newKeySet()
        
        // 시작을 눌렀지만 서비스가 아직 받아들이지 않은 요청
        private val startRequests = TimerStartRequests()
        
        // 타이머 상태를 DB에 쓰는 일과 되살리는 일을 한 줄로 세운다. 나중에 정한 상태가 나중에 쓰인다.
        private val stateMutex = Mutex()
        private val stateScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        
        /**
         * 타이머 ID 기반 고유 Notification ID 생성
         * 각 타이머마다 고유한 알림 ID를 사용하여 중첩 방지
         */
        fun getNotificationId(timerId: Int): Int = NOTIFICATION_ID_BASE + timerId
        
        /**
         * 타이머 종료를 처리한다: 끝나는 시각 기록과 종료 알람, 진행 알림을 없애고 화면에 알린 뒤 울린다.
         *
         * 카운트다운과 종료 알람이 둘 다 불러도 끝나는 시각 기록을 먼저 가져간 쪽만 처리한다.
         * DB는 true를 받은 쪽이 [saveTimerState]로 (정지, 0)을 쓴다. 메인 스레드에서 부른다.
         *
         * @return 이번 호출이 종료를 처리했으면 true. 이미 끝났거나 멈췄거나 지워진 타이머면 false.
         */
        fun finishTimer(context: Context, timerId: Int): Boolean {
            val appContext = context.applicationContext
            val end = TimerEndStore(appContext).remove(timerId) ?: return false
            
            TimerAlarmReceiver.cancel(appContext, timerId)
            cancelProgressNotification(appContext, timerId)
            sendStateBroadcast(appContext, BROADCAST_TIMER_COMPLETE, timerId)
            
            // 종료를 울린다. 타이머 서비스가 돌고 있다면 아직 포그라운드인 지금 울림 서비스를 시작해야 한다.
            AlarmRingService.ringTimer(appContext, timerId, end.timerName.ifEmpty { DEFAULT_TIMER_NAME })
            
            // 서비스가 이 타이머의 카운트다운을 들고 있으면 내려놓게 한다.
            // 어느 실행이 끝났는지 함께 알려, 그사이 같은 타이머가 다시 시작됐더라도 새 실행은 건드리지 않게 한다.
            if (timerId in trackedTimerIds) {
                sendCommand(appContext, ACTION_TIMER_COMPLETE, timerId, endElapsedMillis = end.elapsedMillis)
            }
            return true
        }
        
        /**
         * 사용자가 시작을 누른 순간 부른다. 돌려받은 번호를 [requestStart]에 넘긴다.
         * 그사이 [discardTimer](리셋·삭제)가 불리면 이 요청은 버려져 타이머가 시작되지 않는다.
         */
        fun newStartRequest(timerId: Int): Long = startRequests.issue(timerId)
        
        /**
         * 시작 요청이 아직 살아 있으면 서비스에 타이머 시작을 보낸다.
         * DB의 실행 상태는 서비스가 요청을 받아들일 때 쓴다.
         *
         * @return 보냈으면 true. 그사이 리셋·삭제됐거나 같은 타이머를 다시 눌러 새 요청이 나갔으면 false.
         */
        fun requestStart(
            context: Context,
            timerId: Int,
            startRequest: Long,
            timerName: String,
            durationSeconds: Int
        ): Boolean {
            if (!startRequests.isPending(timerId, startRequest)) {
                Log.d(TAG, "Start of timer $timerId dropped - reset, deleted or started again meanwhile")
                return false
            }
            
            val appContext = context.applicationContext
            val intent = Intent(appContext, TimerForegroundService::class.java).apply {
                action = ACTION_START_TIMER
                putExtra(EXTRA_TIMER_ID, timerId)
                putExtra(EXTRA_TIMER_NAME, timerName)
                putExtra(EXTRA_TIMER_DURATION, durationSeconds)
                putExtra(EXTRA_START_REQUEST, startRequest)
            }
            try {
                ContextCompat.startForegroundService(appContext, intent)
            } catch (e: Exception) {
                abandonStartRequest(timerId, startRequest)
                throw e
            }
            return true
        }
        
        /**
         * 보내지 않기로 한 시작 요청을 거둔다 (이미 실행 중인 타이머, 지워진 타이머, 시작 실패)
         */
        fun abandonStartRequest(timerId: Int, startRequest: Long) {
            startRequests.accept(timerId, startRequest)
        }
        
        /**
         * 타이머를 지우거나 리셋할 때 부른다. 끝나는 시각 기록과 종료 알람, 진행 알림을 곧바로 없애고,
         * 서비스가 그 타이머를 돌리고 있으면 카운트다운도 멈추게 한다. 아직 서비스가 받아들이지 않은 시작 요청도
         * 버려, 뒤늦게 도착한 시작 명령이 타이머를 되살리지 못하게 한다. 메인 스레드에서 부른다.
         */
        fun discardTimer(context: Context, timerId: Int) {
            val appContext = context.applicationContext
            startRequests.cancel(timerId)
            clearEnd(appContext, timerId)
            if (timerId in trackedTimerIds) {
                sendCommand(appContext, ACTION_STOP_TIMER, timerId)
            }
        }
        
        /**
         * 타이머의 실행 상태를 DB에 쓴다. 부른 순서대로 쓰인다. 메인 스레드에서 부른다.
         */
        fun saveTimerState(
            repository: TimerRepository,
            timerId: Int,
            isRunning: Boolean,
            remainingSeconds: Int,
            onDone: (() -> Unit)? = null
        ) {
            stateScope.launch {
                try {
                    stateMutex.withLock {
                        repository.updateTimerState(timerId, isRunning, remainingSeconds)
                    }
                    Log.d(TAG, "✅ Timer state saved: ID=$timerId, isRunning=$isRunning, remainingSeconds=$remainingSeconds")
                } catch (e: Exception) {
                    Log.e(TAG, "❌ Failed to save timer state: ID=$timerId", e)
                } finally {
                    onDone?.invoke()
                }
            }
        }
        
        /**
         * DB에 실행 중으로 남은 타이머를 실제 상태와 맞추고, 아직 끝나지 않은 것은 서비스에서 이어 돌린다.
         * 앱을 시작할 때, 재부팅 뒤, 타이머 화면을 열 때 부른다. 여러 번 불러도 된다.
         */
        suspend fun restoreTimers(context: Context, repository: TimerRepository) {
            val appContext = context.applicationContext
            val resumable = reconcileRunningTimers(appContext, repository)
            if (resumable.isEmpty()) return
            
            val intent = Intent(appContext, TimerForegroundService::class.java).apply {
                action = ACTION_RESUME_TIMERS
                putExtra(EXTRA_TIMER_IDS, resumable.toIntArray())
            }
            try {
                ContextCompat.startForegroundService(appContext, intent)
            } catch (e: Exception) {
                // 화면 없이 뜬 프로세스에서는 시스템이 포그라운드 서비스 시작을 막을 수 있다.
                // 종료 알람은 이미 걸려 있으므로 종료는 그대로 처리되고, 타이머 화면을 열 때 다시 이어 돌린다.
                Log.w(TAG, "Could not start the service to resume timers $resumable", e)
            }
        }
        
        /**
         * 서비스가 돌리고 있지 않은 타이머의 DB 상태를 끝나는 시각 기록에 맞춘다.
         * DB에 실행 중으로 적힌 타이머와 끝나는 시각 기록이 남은 타이머를 모두 본다([recoverTimer]).
         *
         * - 기록이 있고 아직 끝나지 않았으면 DB를 실행 중으로 맞추고 종료 알람을 다시 건 뒤 이어 돌릴 것으로 돌려준다.
         *   DB에 실행 중이 아니라고 적혀 있어도 그렇게 한다: 시작을 받아들인 직후 DB에 쓰이기 전에 프로세스가 죽은 것이다.
         * - 기록이 있고 이미 끝났으면 끝난 것으로 정리한다. 방금 끝난 것만 울린다.
         * - DB에는 실행 중인데 기록이 없으면 멈춘 상태로 돌린다.
         * - 타이머가 DB에 없으면(지워졌다) 기록과 종료 알람을 없앤다.
         *
         * @return 서비스가 카운트다운을 이어 가야 할 타이머 ID
         */
        private suspend fun reconcileRunningTimers(context: Context, repository: TimerRepository): List<Int> {
            return withContext(Dispatchers.Main.immediate) {
                stateMutex.withLock {
                    val store = TimerEndStore(context)
                    val runningTemplates = repository.getRunningTemplates().associateBy { it.id }
                    val resumable = mutableListOf<Int>()
                    
                    for (timerId in runningTemplates.keys + store.timerIds()) {
                        // 기록만 남은 타이머는 DB에 아직 있는지, 지워졌는지부터 본다
                        val template = runningTemplates[timerId] ?: repository.getTemplateById(timerId)
                        
                        // 기록은 DB를 읽은 뒤에 읽는다. 여기서부터 기록을 다시 쓰거나 지울 때까지 멈추는 곳이 없어,
                        // 그사이 리셋·삭제·종료가 지운 기록을 되살리지 못한다.
                        val end = store.get(timerId)
                        
                        if (timerId in trackedTimerIds) {
                            // 서비스가 돌리고 있다. 시계가 바뀌었을 수 있으므로 끝나는 시각 기록을 지금 시계 기준으로
                            // 다시 적고(남은 시간과 실행을 가리키는 값은 그대로다), 권한 변경으로 사라졌을 수 있는
                            // 종료 알람을 다시 건다.
                            if (end != null) {
                                val refreshed = refreshRunningTimerEnd(end, store.now())
                                store.put(timerId, refreshed)
                                TimerAlarmReceiver.schedule(context, timerId, refreshed)
                            }
                            continue
                        }
                        
                        val dbState = when {
                            template == null -> TimerDbState.MISSING
                            template.isRunning -> TimerDbState.RUNNING
                            else -> TimerDbState.NOT_RUNNING
                        }
                        when (val recovery = recoverTimer(dbState, end, store.now())) {
                            is TimerRecovery.Resume -> {
                                store.put(timerId, recovery.end)
                                TimerAlarmReceiver.schedule(context, timerId, recovery.end)
                                repository.updateTimerState(timerId, isRunning = true, remainingSeconds = recovery.remainingSeconds)
                                resumable.add(timerId)
                                Log.d(TAG, "Timer $timerId still running ($dbState in DB), ${recovery.remainingSeconds}s left")
                            }
                            is TimerRecovery.Finish -> {
                                if (recovery.ring) {
                                    // 종료 알람이 같은 때 와서 먼저 처리했으면 false다. DB는 처리한 쪽이 쓴다.
                                    if (finishTimer(context, timerId)) {
                                        repository.updateTimerState(timerId, isRunning = false, remainingSeconds = 0)
                                    }
                                } else {
                                    clearEnd(context, timerId)
                                    repository.updateTimerState(timerId, isRunning = false, remainingSeconds = 0)
                                }
                                Log.d(TAG, "Timer $timerId ended while not running here, ring=${recovery.ring}")
                            }
                            TimerRecovery.Pause -> {
                                val remainingSeconds = template?.remainingSeconds ?: 0
                                clearEnd(context, timerId)
                                repository.updateTimerState(timerId, isRunning = false, remainingSeconds = remainingSeconds)
                                Log.d(TAG, "Timer $timerId has no end time, paused at ${remainingSeconds}s")
                            }
                            TimerRecovery.Discard -> {
                                clearEnd(context, timerId)
                                Log.d(TAG, "Timer $timerId was deleted, its end time is cleared")
                            }
                            TimerRecovery.Leave -> Unit
                        }
                    }
                    
                    // 프로세스가 죽기 전에 띄운 진행 알림 가운데 주인이 없는 것을 지운다
                    cancelStaleProgressNotifications(context, trackedTimerIds + resumable)
                    
                    resumable
                }
            }
        }
        
        private fun clearEnd(context: Context, timerId: Int) {
            TimerEndStore(context).remove(timerId)
            TimerAlarmReceiver.cancel(context, timerId)
            cancelProgressNotification(context, timerId)
        }
        
        private fun cancelProgressNotification(context: Context, timerId: Int) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.cancel(getNotificationId(timerId))
        }
        
        private fun cancelStaleProgressNotifications(context: Context, keepTimerIds: Set<Int>) {
            // 어느 알림이 타이머 진행 알림인지는 채널로 가린다
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            try {
                val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                notificationManager.activeNotifications
                    .filter { it.notification.channelId == CHANNEL_ID && it.id != NOTIFICATION_ID_BASE }
                    .filter { (it.id - NOTIFICATION_ID_BASE) !in keepTimerIds }
                    .forEach { notificationManager.cancel(it.id) }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to clear stale timer notifications", e)
            }
        }
        
        /**
         * UI에 타이머 완료·중지 브로드캐스트
         */
        private fun sendStateBroadcast(context: Context, broadcastAction: String, timerId: Int) {
            val intent = Intent(broadcastAction).apply {
                putExtra(EXTRA_TIMER_ID, timerId)
                putExtra(EXTRA_REMAINING_SECONDS, 0)
                putExtra(EXTRA_IS_RUNNING, false)
            }
            LocalBroadcastManager.getInstance(context).sendBroadcast(intent)
        }
        
        private fun sendCommand(
            context: Context,
            commandAction: String,
            timerId: Int,
            endElapsedMillis: Long? = null
        ) {
            val intent = Intent(context, TimerForegroundService::class.java).apply {
                action = commandAction
                putExtra(EXTRA_TIMER_ID, timerId)
                if (endElapsedMillis != null) putExtra(EXTRA_END_ELAPSED_MILLIS, endElapsedMillis)
            }
            try {
                context.startService(intent)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to deliver $commandAction for timer $timerId", e)
            }
        }
    }
    
    /**
     * 타이머 정보를 담는 데이터 클래스
     */
    data class TimerInfo(
        val timerId: Int,
        val timerName: String,
        var remainingSeconds: Int,
        var isRunning: Boolean,
        var countDownTimer: CountDownTimer? = null,
        // 지금 실행이 끝나는 시각(TimerEnd.elapsedMillis). 같은 타이머의 어느 실행인지 가리는 데 쓴다.
        val endElapsedMillis: Long = NO_RUN
    )
    
    // 여러 타이머를 동시에 관리하는 Map (Key: timerId, Value: TimerInfo)
    private val activeTimers = mutableMapOf<Int, TimerInfo>()

    // 알림 업데이트 전용 타이머 (모든 타이머 알림을 동시에 업데이트)
    private var notificationUpdateTimer: CountDownTimer? = null
    
    private lateinit var endStore: TimerEndStore
    private lateinit var notificationManager: NotificationManager
    
    private var isForeground = false
    private var lastStartId = 0
    private var pendingRestores = 0
    private var destroyed = false
    
    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "TimerForegroundService created")
        endStore = TimerEndStore(this)
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannel()
    }
    
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        
        val action = intent?.action
        val timerId = intent?.getIntExtra(EXTRA_TIMER_ID, 0) ?: 0
        
        Log.d(TAG, "onStartCommand: action = $action, timerId = $timerId")
        
        when (action) {
            null -> {
                // 프로세스가 죽은 뒤 시스템이 서비스를 다시 띄웠다(START_STICKY). 메모리의 타이머는 사라졌다.
                Log.d(TAG, "♻️ Service restarted by the system, restoring timers")
                restoreAfterRestart()
            }
            ACTION_START_TIMER -> {
                val timerName = intent.getStringExtra(EXTRA_TIMER_NAME) ?: DEFAULT_TIMER_NAME
                val durationSeconds = intent.getIntExtra(EXTRA_TIMER_DURATION, 0)
                val startRequest = intent.getLongExtra(EXTRA_START_REQUEST, NO_START_REQUEST)

                // startForegroundService로 시작됐으므로 요청이 버려졌더라도 먼저 포그라운드가 돼야 한다
                enterForeground()
                
                if (startRequests.accept(timerId, startRequest)) {
                    Log.d(TAG, "🚀 Starting timer: ID=$timerId, name=$timerName, duration=${durationSeconds}s")
                    startTimer(timerId, timerName, durationSeconds)
                } else {
                    // 시작을 누른 뒤 이 명령이 오기 전에 리셋·삭제했거나 다시 시작을 눌렀다
                    Log.d(TAG, "🚫 Start of timer $timerId ignored - the request was discarded")
                }
            }
            ACTION_RESUME_TIMERS -> {
                val timerIds = intent.getIntArrayExtra(EXTRA_TIMER_IDS) ?: IntArray(0)
                Log.d(TAG, "♻️ Resuming timers: ${timerIds.toList()}")
                // startForegroundService로 시작됐으므로 이어 돌릴 것이 없어졌더라도 먼저 포그라운드가 돼야 한다
                enterForeground()
                timerIds.forEach { resumeTimer(it) }
            }
            ACTION_PAUSE_TIMER -> {
                Log.d(TAG, "⏸️ Pausing timer: ID=$timerId")
                pauseTimer(timerId)
            }
            ACTION_STOP_TIMER -> {
                Log.d(TAG, "⏹️ Stopping timer: ID=$timerId")
                stopTimer(timerId)
            }
            ACTION_TIMER_COMPLETE -> {
                val endElapsedMillis = intent.getLongExtra(EXTRA_END_ELAPSED_MILLIS, NO_RUN)
                Log.d(TAG, "✅ Timer finished by the end alarm: ID=$timerId")
                onTimerFinishedElsewhere(timerId, endElapsedMillis)
            }
            ACTION_ADD_TIME -> {
                val addSeconds = intent.getIntExtra(EXTRA_ADD_SECONDS, 0)
                Log.d(TAG, "➕ Adding $addSeconds seconds to timer: ID=$timerId")
                addTime(timerId, addSeconds)
            }
        }
        
        stopIfIdle()
        
        return START_STICKY // 시스템이 서비스를 종료해도 재시작
    }
    
    override fun onBind(intent: Intent?): IBinder? = null
    
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "타이머 실행 중",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "백그라운드에서 실행 중인 타이머"
                setShowBadge(false)
                setSound(null, null) // 조용한 알림
            }
            
            notificationManager.createNotificationChannel(channel)
        }
    }
    
    /**
     * Foreground notification 시작 (실제 타이머 알림은 타이머마다 별도로 표시)
     */
    private fun enterForeground() {
        if (isForeground) return
        try {
            startForeground(NOTIFICATION_ID_BASE, createSummaryNotification())
            isForeground = true
        } catch (e: Exception) {
            // 시스템이 화면 없이 다시 띄운 서비스는 포그라운드가 되지 못할 수 있다.
            // 그래도 종료 알람이 걸려 있어 종료는 제때 처리된다.
            Log.e(TAG, "startForeground refused, running in the background", e)
        }
    }
    
    /**
     * 돌리는 타이머도 진행 중인 복구도 없으면 서비스를 끝낸다
     */
    private fun stopIfIdle() {
        if (destroyed || activeTimers.isNotEmpty() || pendingRestores > 0) return
        
        stopForeground(STOP_FOREGROUND_REMOVE)
        isForeground = false
        // 그사이 새 명령이 왔으면 시스템이 멈추지 않고 그 명령을 넘겨 준다
        val stopping = stopSelfResult(lastStartId)
        Log.d(TAG, "🛑 No active timers, stopSelf=$stopping")
    }
    
    private fun startTimer(timerId: Int, timerName: String, durationSeconds: Int) {
        // startForegroundService로 시작됐으므로 가장 먼저 포그라운드가 된다
        enterForeground()
        
        // 끝나는 시각을 남기고 그 시각에 종료 알람을 건다
        val end = timerEndAfter(endStore.now(), durationSeconds * 1000L, timerName)
        endStore.put(timerId, end)
        TimerAlarmReceiver.schedule(this, timerId, end)
        
        // DB에 타이머 실행 상태 업데이트
        saveTimerState(timerRepository, timerId, isRunning = true, remainingSeconds = durationSeconds)
        
        beginCountdown(timerId, end)
        
        Log.d(TAG, "📊 Active timers count: ${activeTimers.size}")
    }
    
    /**
     * 끝나는 시각 기록이 남은 타이머의 카운트다운을 이어 간다 (프로세스가 죽었다 살아난 뒤)
     */
    private fun resumeTimer(timerId: Int) {
        if (activeTimers[timerId]?.isRunning == true) return
        
        val end = endStore.get(timerId) ?: run {
            Log.w(TAG, "⚠️ Timer $timerId has no end time to resume from")
            return
        }
        beginCountdown(timerId, end)
    }
    
    /**
     * [end]까지 남은 시간으로 카운트다운을 돌린다. 같은 타이머의 앞선 카운트다운은 이것으로 바뀐다.
     */
    private fun beginCountdown(timerId: Int, end: TimerEnd) {
        // 기존 타이머가 있으면 취소
        activeTimers[timerId]?.countDownTimer?.cancel()
        
        val now = endStore.now()
        val remainingMillis = timerRemainingMillis(end, now)
        val timerInfo = TimerInfo(
            timerId = timerId,
            timerName = end.timerName.ifEmpty { DEFAULT_TIMER_NAME },
            remainingSeconds = timerRemainingSeconds(end, now),
            isRunning = true,
            endElapsedMillis = end.elapsedMillis
        )
        activeTimers[timerId] = timerInfo
        trackedTimerIds.add(timerId)
        
        if (remainingMillis <= 0L) {
            // 이어 돌리려는 사이에 끝났다
            onTimerComplete(timerId)
            return
        }
        
        enterForeground()
        
        // 개별 타이머 알림 표시 (Foreground와 별개)
        showIndividualNotification(timerInfo)
        
        // CountDownTimer 시작
        timerInfo.countDownTimer = object : CountDownTimer(remainingMillis, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                timerInfo.remainingSeconds = (millisUntilFinished / 1000).toInt()

                // UI에 상태 브로드캐스트 전송
                sendTimerUpdateBroadcast(timerInfo)

                // 개별 알림 업데이트 (setOnlyAlertOnce로 조용히 갱신)
                updateIndividualNotification(timerInfo)

                Log.d(TAG, "⏱️ Timer $timerId tick: ${formatTime(timerInfo.remainingSeconds)}")
            }

            override fun onFinish() {
                Log.d(TAG, "⏰ Timer $timerId finished")
                onTimerComplete(timerId)
                stopIfIdle()
            }
        }.also { it.start() }
    }
    
    private fun pauseTimer(timerId: Int) {
        // 종료 알람이 같은 때 와도 종료로 처리되지 않게 끝나는 시각 기록부터 가져온다
        val now = endStore.now()
        val end = endStore.remove(timerId)
        TimerAlarmReceiver.cancel(this, timerId)
        
        val timerInfo = activeTimers[timerId]
        if (timerInfo == null) {
            // 서비스가 모르는 타이머다: 프로세스가 죽었다 살아난 뒤 아직 이어 돌리지 못한 것
            Log.w(TAG, "⚠️ Timer $timerId not in memory for pause")
            notificationManager.cancel(getNotificationId(timerId))
            if (end != null) {
                val remainingSeconds = timerRemainingSeconds(end, now)
                saveTimerState(timerRepository, timerId, isRunning = false, remainingSeconds = remainingSeconds)
                sendTimerUpdateBroadcast(TimerInfo(timerId, end.timerName, remainingSeconds, isRunning = false))
            } else {
                // 끝나는 시각 기록도 없으면 DB에만 실행 중으로 남은 것이다. DB를 실제 상태와 맞춘다.
                restoreAfterRestart()
            }
            return
        }
        
        if (!timerInfo.isRunning) return
        
        if (end == null) {
            // 종료 알람이 방금 종료를 처리했다. 서비스 쪽 상태만 치운다.
            dropTimer(timerId)
            return
        }
        
        timerInfo.countDownTimer?.cancel()
        timerInfo.isRunning = false
        // 화면이 꺼져 카운트다운이 멈춰 있었을 수 있으므로 남은 시간은 끝나는 시각에서 구한다
        timerInfo.remainingSeconds = timerRemainingSeconds(end, now)

        // DB에 일시정지 상태 및 현재 남은 시간 저장
        saveTimerState(timerRepository, timerId, isRunning = false, remainingSeconds = timerInfo.remainingSeconds)

        // UI에 일시정지 브로드캐스트
        sendTimerUpdateBroadcast(timerInfo)

        // 알림 업데이트
        updateIndividualNotification(timerInfo)
    }

    private fun addTime(timerId: Int, secondsToAdd: Int) {
        val timerInfo = activeTimers[timerId] ?: run {
            Log.w(TAG, "⚠️ Timer $timerId not found for add time")
            return
        }
        
        if (!timerInfo.isRunning) {
            Log.w(TAG, "⚠️ Cannot add time - timer $timerId is not running")
            return
        }
        
        val oldEnd = endStore.get(timerId) ?: run {
            Log.w(TAG, "⚠️ Cannot add time - timer $timerId has already ended")
            return
        }

        // 끝나는 시각을 늦추고 종료 알람을 다시 건다
        val now = endStore.now()
        val newRemainingMillis = timerRemainingMillis(oldEnd, now).coerceAtLeast(0L) + secondsToAdd * 1000L
        val end = timerEndAfter(now, newRemainingMillis, oldEnd.timerName)
        endStore.put(timerId, end)
        TimerAlarmReceiver.schedule(this, timerId, end)

        Log.d(TAG, "⏱️ Added $secondsToAdd seconds to timer $timerId. New remaining: ${newRemainingMillis / 1000}s")

        // DB에 업데이트된 시간 저장
        saveTimerState(timerRepository, timerId, isRunning = true, remainingSeconds = timerRemainingSeconds(end, now))

        // 새로운 시간으로 타이머 재시작
        beginCountdown(timerId, end)
    }
    
    private fun stopTimer(timerId: Int) {
        // 서비스가 모르는 타이머여도(프로세스가 죽기 전에 띄운 알림의 '중지') 기록·알람·알림은 지운다
        endStore.remove(timerId)
        TimerAlarmReceiver.cancel(this, timerId)
        
        val timerInfo = activeTimers.remove(timerId)
        trackedTimerIds.remove(timerId)
        timerInfo?.countDownTimer?.cancel()
        
        // DB에 타이머 중지 상태 업데이트 (리셋)
        saveTimerState(timerRepository, timerId, isRunning = false, remainingSeconds = 0)
        
        // UI에 중지 브로드캐스트
        sendStateBroadcast(this, BROADCAST_TIMER_STOPPED, timerId)
        
        // 개별 알림 제거
        notificationManager.cancel(getNotificationId(timerId))
        
        Log.d(TAG, "📊 Remaining active timers: ${activeTimers.size}")
    }
    
    /**
     * 이 서비스의 카운트다운이 끝났다. 서비스 쪽 상태를 치우고 종료를 처리한다.
     * 종료 알람이 먼저 처리했으면 끝나는 시각 기록이 이미 없어 울림과 DB는 다시 하지 않는다.
     */
    private fun onTimerComplete(timerId: Int) {
        val timerInfo = dropTimer(timerId)
        
        // 종료 알람이 먼저 처리했거나 그사이 지워진 타이머면 false다
        if (finishTimer(this, timerId)) {
            saveTimerState(timerRepository, timerId, isRunning = false, remainingSeconds = 0)
            Log.d(TAG, "⏰ Timer '${timerInfo?.timerName}' completed successfully")
        }
    }
    
    /**
     * 종료 알람 쪽이 종료를 이미 처리했다([finishTimer]가 보낸 명령). 끝난 그 실행을 아직 들고 있을 때만 내려놓는다.
     * 종료는 여기서 다시 처리하지 않는다: 같은 타이머가 그사이 다시 시작됐다면 끝나는 시각 기록은 새 실행의 것이다.
     */
    private fun onTimerFinishedElsewhere(timerId: Int, endElapsedMillis: Long) {
        val timerInfo = activeTimers[timerId]
        if (timerInfo == null || !timerInfo.isRunning || timerInfo.endElapsedMillis != endElapsedMillis) {
            Log.d(TAG, "Timer $timerId is not on the run that finished, nothing to drop")
            return
        }
        dropTimer(timerId)
    }
    
    /**
     * 서비스가 들고 있는 타이머를 내려놓는다: 카운트다운과 진행 알림만 없앤다. 끝나는 시각 기록과 DB는 건드리지 않는다.
     */
    private fun dropTimer(timerId: Int): TimerInfo? {
        val timerInfo = activeTimers.remove(timerId)
        trackedTimerIds.remove(timerId)
        timerInfo?.countDownTimer?.cancel()
        
        // 고유 Notification ID 사용하여 진행 중 알림 제거
        notificationManager.cancel(getNotificationId(timerId))
        
        Log.d(TAG, "📊 Remaining active timers: ${activeTimers.size}")
        return timerInfo
    }
    
    /**
     * DB에 실행 중으로 남은 타이머를 실제 상태와 맞추고, 아직 끝나지 않은 것은 이 서비스에서 이어 돌린다
     */
    private fun restoreAfterRestart() {
        pendingRestores++
        serviceScope.launch {
            try {
                val resumable = reconcileRunningTimers(applicationContext, timerRepository)
                if (!destroyed) resumable.forEach { resumeTimer(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "❌ Failed to restore timers", e)
            } finally {
                pendingRestores--
                stopIfIdle()
            }
        }
    }
    
    /**
     * UI에 타이머 상태 업데이트 브로드캐스트
     */
    private fun sendTimerUpdateBroadcast(timerInfo: TimerInfo) {
        val intent = Intent(BROADCAST_TIMER_UPDATE).apply {
            putExtra(EXTRA_TIMER_ID, timerInfo.timerId)
            putExtra(EXTRA_REMAINING_SECONDS, timerInfo.remainingSeconds)
            putExtra(EXTRA_IS_RUNNING, timerInfo.isRunning)
        }
        LocalBroadcastManager.getInstance(this).sendBroadcast(intent)
        Log.d(TAG, "📡 브로드캐스트 전송: ID=${timerInfo.timerId}, ${timerInfo.remainingSeconds}초")
    }
    
    /**
     * Foreground Service를 위한 요약 알림 생성
     * (첫 번째 타이머 시작 시 Foreground Service에 필요한 알림)
     */
    private fun createSummaryNotification(): android.app.Notification {
        val mainIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val mainPendingIntent = PendingIntent.getActivity(
            this, 0, mainIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_timer)
            .setContentTitle("타이머 실행 중")
            .setContentText("백그라운드에서 타이머가 실행되고 있습니다")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setShowWhen(false)
            .setSilent(true)
            .setContentIntent(mainPendingIntent)
            .build()
    }
    /**
     * 개별 타이머의 알림 생성
     */
    private fun createIndividualNotification(timerInfo: TimerInfo): android.app.Notification {
        // 메인 액티비티로 이동하는 인텐트
        val mainIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val mainPendingIntent = PendingIntent.getActivity(
            this, timerInfo.timerId, mainIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        )

        // 중지 버튼 인텐트
        val stopIntent = Intent(this, TimerForegroundService::class.java).apply {
            action = ACTION_STOP_TIMER
            putExtra(EXTRA_TIMER_ID, timerInfo.timerId)
        }
        val stopPendingIntent = PendingIntent.getService(
            this, timerInfo.timerId, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        )

        val title = "${timerInfo.timerName} 실행 중"
        val text = if (timerInfo.isRunning) {
            "남은 시간: ${formatTime(timerInfo.remainingSeconds)}"
        } else {
            "일시정지"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_timer)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setOngoing(true)
            .setOnlyAlertOnce(true)  // 🔑 핵심: 업데이트 시 조용히 갱신
            .setShowWhen(false)  // 타임스탬프 표시 안 함
            .setSilent(true)  // 조용한 업데이트
            .setSortKey(String.format("%04d", timerInfo.timerId))  // 🔑 타이머 ID 순서로 정렬
            .setWhen(System.currentTimeMillis() - (timerInfo.timerId * 1000L))  // 🔑 생성 시간 고정
            .setContentIntent(mainPendingIntent)
            .addAction(R.drawable.ic_alarm, "중지", stopPendingIntent)
            .build()
    }
    
    /**
     * 개별 타이머의 알림을 표시 (Foreground Service가 아닌 일반 알림)
     */
    private fun showIndividualNotification(timerInfo: TimerInfo) {
        val notification = createIndividualNotification(timerInfo)
        notificationManager.notify(getNotificationId(timerInfo.timerId), notification)
        Log.d(TAG, "🔔 Individual notification shown for timer ${timerInfo.timerId}")
    }

    /**
     * 개별 타이머의 알림 업데이트
     */
    private fun updateIndividualNotification(timerInfo: TimerInfo) {
        val notification = createIndividualNotification(timerInfo)
        notificationManager.notify(getNotificationId(timerInfo.timerId), notification)
    }
    
    private fun formatTime(seconds: Int): String {
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        val secs = seconds % 60
        
        return when {
            hours > 0 -> String.format("%d:%02d:%02d", hours, minutes, secs)
            else -> String.format("%02d:%02d", minutes, secs)
        }
    }
    
    override fun onDestroy() {
        destroyed = true
        serviceScope.cancel()
        
        // 모든 타이머 취소. 끝나는 시각 기록과 종료 알람은 남겨 둔다: 아직 끝나지 않은 타이머가 있는 채로
        // 시스템이 서비스를 내렸다면 종료 알람이 종료를 처리하고, 다음에 되살릴 때 이어 돌린다.
        activeTimers.values.forEach { it.countDownTimer?.cancel() }
        activeTimers.clear()
        trackedTimerIds.clear()

        Log.d(TAG, "🛑 TimerForegroundService destroyed")
        super.onDestroy()
    }
}
