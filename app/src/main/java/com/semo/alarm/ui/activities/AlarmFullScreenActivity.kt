package com.semo.alarm.ui.activities

import android.content.Context
import android.content.Intent
import android.os.*
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Observer
import com.semo.alarm.R
import com.semo.alarm.services.AlarmRingService
import com.semo.alarm.services.AlarmRingService.RingingItem
import com.semo.alarm.character.AlarmCharacterView
import com.semo.alarm.character.CharacterAnimationManager
import com.semo.alarm.character.CharacterState
import dagger.hilt.android.AndroidEntryPoint
import java.text.SimpleDateFormat
import java.util.*

/**
 * 울리는 알람·타이머를 끄는 전체 화면.
 *
 * 무엇을 보여 줄지는 인텐트가 아니라 AlarmRingService가 알려 주는 "지금 울리는 것"을 따른다.
 * 소리를 내고 있는 항목을 보여 주고, 그것을 끄면 남은 항목으로 넘어가며, 울리는 것이 없으면 닫힌다.
 */
@AndroidEntryPoint
class AlarmFullScreenActivity : AppCompatActivity() {
    
    companion object {
        private const val TAG = "AlarmFullScreenActivity"
        private const val EXTRA_RING_KIND = "extra_ring_kind"
        private const val EXTRA_RING_ID = "extra_ring_id"
        
        /**
         * 해제 화면을 여는 인텐트. [kind]와 [id]는 알림마다 인텐트를 구분하는 데만 쓴다.
         */
        fun createIntent(
            context: Context,
            kind: AlarmRingService.Kind? = null,
            id: Int = -1
        ): Intent {
            return Intent(context, AlarmFullScreenActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION
                if (kind != null) {
                    putExtra(EXTRA_RING_KIND, kind.name)
                    putExtra(EXTRA_RING_ID, id)
                }
            }
        }
    }
    
    // UI 컴포넌트
    private lateinit var timeDisplay: TextView
    private lateinit var alarmLabel: TextView
    private lateinit var characterView: AlarmCharacterView
    private lateinit var dismissButton: Button
    private lateinit var snoozeButton: Button
    
    // 🐱 메리 캐릭터 애니메이션 시스템
    private lateinit var animationManager: CharacterAnimationManager
    private var phaseTimer: Handler = Handler(Looper.getMainLooper())
    
    // 지금 화면에 보여 주는 항목
    private var shownItem: RingingItem? = null
    
    // 화면이 가려져 있을 때 울림이 끝나도 바로 닫히도록 화면 수명과 상관없이 지켜본다
    private val ringingObserver = Observer<List<RingingItem>> { items -> showFrontItem(items) }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_alarm_fullscreen)
        
        android.util.Log.d(TAG, "🔥 AlarmFullScreenActivity.onCreate() started!")
        
        setupFullScreenMode()
        keepContentClearOfCutout()
        ignoreBackButton()
        ensureScreenIsActive()
        
        initializeViews()
        setupButtonListeners()
        startAlarmScenario()
        
        AlarmRingService.ringingItems.observeForever(ringingObserver)
        
        android.util.Log.d(TAG, "🔥 AlarmFullScreenActivity.onCreate() completed!")
    }
    
    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        // 이미 떠 있는 화면이 다시 불린 경우. 보여 줄 항목은 서비스 상태가 정하므로 할 일이 없다.
        setIntent(intent)
    }
    
    private fun setupFullScreenMode() {
        // 풀스크린 모드 설정
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        
        // Status Bar, Navigation Bar 숨기기
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        
        // 잠금 화면 위에 표시 (현대적 접근법)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            // Android 10+에서는 keyguard manager 사용
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val keyguardManager = getSystemService(KEYGUARD_SERVICE) as android.app.KeyguardManager
                keyguardManager.requestDismissKeyguard(this, null)
            }
        } else {
            // 구버전 Android 지원
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        
        // 화면 켜짐 유지
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    
    /**
     * 화면을 끝까지 쓰므로 카메라 구멍과 (숨기지 못한 경우의) 시스템 바만큼 내용을 안쪽으로 들인다.
     * 레이아웃에 적힌 여백에 더한다.
     *
     * 창이 카메라 구멍 자리까지 그려지는 Android 15 이상에서만 한다. Android 14 이하에서는 창이 구멍을 피해 놓이고,
     * Android 10 이하에서는 숨긴 내비게이션 바의 높이도 여백으로 전달되어 여기서 들이면 아래가 그만큼 빈다.
     */
    private fun keepContentClearOfCutout() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return

        val root = findViewById<ViewGroup>(android.R.id.content).getChildAt(0) ?: return
        val baseLeft = root.paddingLeft
        val baseTop = root.paddingTop
        val baseRight = root.paddingRight
        val baseBottom = root.paddingBottom
        
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(
                baseLeft + insets.left,
                baseTop + insets.top,
                baseRight + insets.right,
                baseBottom + insets.bottom
            )
            WindowInsetsCompat.CONSUMED
        }
    }
    
    /**
     * 뒤로 가기로는 닫히지 않는다. 울림은 해제나 스누즈로만 끝난다.
     * targetSdk 36부터 Android 16 이상에서는 onBackPressed()가 불리지 않으므로 콜백으로 막는다.
     */
    private fun ignoreBackButton() {
        onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                android.util.Log.d(TAG, "⬅️ Back ignored while ringing")
            }
        })
    }
    
    /**
     * 화면이 확실히 활성화되도록 보장 (알람 시나리오용)
     */
    private fun ensureScreenIsActive() {
        try {
            android.util.Log.d(TAG, "🔥 Ensuring screen is fully active...")
            
            // 추가 window flags 설정 (구버전 호환성 유지)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) {
                @Suppress("DEPRECATION")
                window.addFlags(
                    WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD or
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                )
            } else {
                // 최신 API는 이미 setupFullScreenMode()에서 처리됨
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            
            // PowerManager를 통한 추가 화면 켜기 (현대적 접근법)
            val powerManager = getSystemService(POWER_SERVICE) as PowerManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT_WATCH) {
                if (!powerManager.isInteractive) {
                    android.util.Log.d(TAG, "🔥 Screen is not interactive - attempting to activate")
                    
                    // 최신 API에서는 SCREEN_BRIGHT_WAKE_LOCK 사용 권장
                    val wakeLockType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                        PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP
                    } else {
                        @Suppress("DEPRECATION")
                        PowerManager.FULL_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP
                    }
                    
                    val wakeLock = powerManager.newWakeLock(
                        wakeLockType,
                        "SemoAlarm:ActivityWakeUp"
                    )
                    wakeLock.acquire(3000L) // 3초 동안
                    
                    // 3초 후 해제
                    Handler(Looper.getMainLooper()).postDelayed({
                        if (wakeLock.isHeld) {
                            wakeLock.release()
                            android.util.Log.d(TAG, "🔥 Activity WakeLock released")
                        }
                    }, 3000L)
                }
            }
            
            android.util.Log.d(TAG, "✅ Screen activation measures applied")
            
        } catch (e: Exception) {
            android.util.Log.e(TAG, "🚫 Failed to ensure screen is active", e)
        }
    }
    
    private fun initializeViews() {
        timeDisplay = findViewById(R.id.tv_alarm_time)
        alarmLabel = findViewById(R.id.tv_alarm_label)
        characterView = findViewById(R.id.alarm_character_view)
        dismissButton = findViewById(R.id.btn_dismiss)
        snoozeButton = findViewById(R.id.btn_snooze)
        
        // 🐱 메리 캐릭터 애니메이션 매니저 초기화
        animationManager = CharacterAnimationManager(characterView)
        
        // 현재 시간 표시
        updateTimeDisplay()
        
        android.util.Log.d(TAG, "✅ Views initialized with AlarmCharacterView")
    }
    
    /**
     * 소리를 내고 있는 항목(목록의 마지막)을 보여 준다. 울리는 것이 없으면 화면을 닫는다.
     */
    private fun showFrontItem(items: List<RingingItem>) {
        val front = items.lastOrNull()
        if (front == null) {
            closeScreen()
            return
        }
        if (front == shownItem) return
        
        shownItem = front
        alarmLabel.text = front.title
        snoozeButton.visibility = if (front.canSnooze) View.VISIBLE else View.GONE
        updateTimeDisplay()
    }
    
    private fun setupButtonListeners() {
        dismissButton.setOnClickListener {
            handleDismissAlarm()
        }
        
        snoozeButton.setOnClickListener {
            handleSnoozeAlarm()
        }
    }
    
    /**
     * 🚀 알람 시나리오를 시작합니다
     * 등장 → 대기 → 관심 끌기 → 회전 → 독촉 단계로 진행
     */
    private fun startAlarmScenario() {
        android.util.Log.d(TAG, "🚀 Starting alarm scenario with CharacterAnimationManager")
        
        // 등장 애니메이션으로 시작
        characterView.setState(CharacterState.APPEARING)
        characterView.applyBrandHighlight(true) // 네온 블루 효과
        
        // 3초 후 대기 상태로 전환
        phaseTimer.postDelayed({
            characterView.setState(CharacterState.IDLE)
        }, 3000L)
        
        // 15초 후 관심 끌기 모드
        phaseTimer.postDelayed({
            characterView.setState(CharacterState.ATTENTION)
            android.util.Log.d(TAG, "👀 Switching to ATTENTION mode")
        }, 15000L)
        
        // 25초 후 회전 모드 (핵심 기능!)
        phaseTimer.postDelayed({
            characterView.setState(CharacterState.SPINNING)
            android.util.Log.d(TAG, "🌪️ Switching to SPINNING mode - Core feature!")
        }, 25000L)
        
        // 40초 후 독촉 모드
        phaseTimer.postDelayed({
            characterView.setState(CharacterState.URGENT)
            android.util.Log.d(TAG, "🚨 Switching to URGENT mode")
        }, 40000L)
    }
    
    private fun updateTimeDisplay() {
        val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
        val currentTime = timeFormat.format(Date())
        timeDisplay.text = currentTime
    }
    
    private fun handleDismissAlarm() {
        val item = shownItem ?: return
        android.util.Log.d(TAG, "Dismiss pressed for ${item.kind} ${item.id}")
        AlarmRingService.dismiss(this, item.kind, item.id)
    }
    
    private fun handleSnoozeAlarm() {
        val item = shownItem ?: return
        if (!item.canSnooze) return
        android.util.Log.d(TAG, "Snooze pressed for ${item.kind} ${item.id}")
        AlarmRingService.snooze(this, item.id)
    }
    
    private fun closeScreen() {
        if (isFinishing) return
        stopAlarmScenario()
        finishAndRemoveTask()
    }
    
    /**
     * 🛑 알람 시나리오를 중지합니다
     */
    private fun stopAlarmScenario() {
        android.util.Log.d(TAG, "🛑 Stopping alarm scenario")
        
        // 모든 예약된 타이머 취소
        phaseTimer.removeCallbacksAndMessages(null)
        
        // 캐릭터 애니메이션 중지
        characterView.stopAnimation()
        animationManager.cleanup()
    }
    
    override fun onDestroy() {
        super.onDestroy()
        AlarmRingService.ringingItems.removeObserver(ringingObserver)
        stopAlarmScenario()
        android.util.Log.d(TAG, "🗑️ AlarmFullScreenActivity destroyed")
    }
    
}