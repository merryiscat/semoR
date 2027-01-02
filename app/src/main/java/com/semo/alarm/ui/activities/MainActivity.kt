package com.semo.alarm.ui.activities

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.semo.alarm.R
import android.content.SharedPreferences
import javax.inject.Inject
import com.semo.alarm.databinding.ActivityMainBinding
import com.semo.alarm.services.AlarmRingService
import com.semo.alarm.ui.fragments.AlarmFragment
import com.semo.alarm.ui.fragments.CustomTimerFragment
import com.semo.alarm.ui.fragments.PermissionDialogFragment
import com.semo.alarm.ui.fragments.ReportFragment
import com.semo.alarm.ui.fragments.SettingsFragment
import com.semo.alarm.ui.fragments.SleepFragment
import com.semo.alarm.utils.PermissionManager
import com.semo.alarm.utils.NotificationAlarmManager
import android.widget.TextView
import com.semo.alarm.character.CharacterTestActivity
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    
    private lateinit var binding: ActivityMainBinding
    private lateinit var notificationAlarmManager: NotificationAlarmManager
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        fitContentInsideSystemBars(
            topBarColor = R.color.md_theme_surfaceContainerLow,
            bottomBarColor = R.color.md_theme_surfaceContainerLow
        )
        
        // 알람 매니저 초기화
        notificationAlarmManager = NotificationAlarmManager(this)
        
        setupPermissions()
        
        setupBottomNavigation()
        
        // 🐱 캐릭터 시스템 테스트용 히든 기능 (개발자 전용)
        setupCharacterTestAccess()
        
        // 기본 프래그먼트 설정 (알람 프래그먼트)
        if (savedInstanceState == null) {
            replaceFragment(AlarmFragment())
        }
    }
    
    /**
     * 🐱 캐릭터 시스템 테스트 접근 설정 (개발자용 히든 기능)
     * 앱 제목을 롱클릭하면 캐릭터 테스트 화면으로 이동
     */
    private fun setupCharacterTestAccess() {
        // 제목 TextView를 찾아서 롱클릭 리스너 설정
        val appTitle = findViewById<TextView>(R.id.appTitle)
        appTitle?.setOnLongClickListener {
            // 캐릭터 테스트 액티비티 시작
            val intent = Intent(this, CharacterTestActivity::class.java)
            startActivity(intent)
            true
        }
    }
    
    private fun setupBottomNavigation() {
        binding.bottomNavigation.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_alarm -> {
                    replaceFragment(AlarmFragment())
                    true
                }
                R.id.nav_custom_timer -> {
                    replaceFragment(CustomTimerFragment())
                    true
                }
                R.id.nav_sleep -> {
                    replaceFragment(SleepFragment())
                    true
                }
                R.id.nav_report -> {
                    replaceFragment(ReportFragment())
                    true
                }
                R.id.nav_settings -> {
                    replaceFragment(SettingsFragment())
                    true
                }
                else -> false
            }
        }
    }
    
    private fun replaceFragment(fragment: Fragment) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, fragment)
            .commit()
    }
    
    /**
     * 권한 창은 설치한 뒤 첫 실행에 없는 권한이 있을 때만 스스로 뜬다. 그 뒤에는 배너의 버튼과 설정 탭으로 연다.
     */
    private fun setupPermissions() {
        binding.buttonOpenPermissions.setOnClickListener {
            PermissionDialogFragment.show(supportFragmentManager)
        }
        
        val isFirstRun = PermissionManager.consumeFirstRun(this)
        if (isFirstRun && PermissionManager.missing(this).isNotEmpty()) {
            PermissionDialogFragment.show(supportFragmentManager)
        }
    }
    
    private fun updatePermissionBanner() {
        val missing = PermissionManager.missing(this)
        binding.permissionBanner.visibility = if (missing.isEmpty()) View.GONE else View.VISIBLE
        binding.textMissingPermissions.text = getString(
            R.string.permission_missing,
            missing.joinToString { getString(it.nameRes) }
        )
    }
    
    override fun onResume() {
        super.onResume()

        // 권한 창이나 시스템 설정에서 돌아왔을 때 다시 읽는다
        updatePermissionBanner()
        
        showRingScreenIfRinging()
    }
    
    /**
     * 알림 권한이 없으면 알림도 전체 화면도 뜨지 않는다. 울리는 동안 앱을 열면 해제 화면으로 잇는다.
     */
    private fun showRingScreenIfRinging() {
        if (AlarmRingService.isRinging()) {
            startActivity(AlarmFullScreenActivity.createIntent(this))
        }
    }
}
