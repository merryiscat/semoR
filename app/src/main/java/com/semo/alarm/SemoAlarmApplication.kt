package com.semo.alarm

import android.app.Application
import android.util.Log
import com.semo.alarm.data.DatabaseInitializer
import com.semo.alarm.data.repositories.TimerRepository
import com.semo.alarm.services.TimerForegroundService
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class SemoAlarmApplication : Application() {
    
    @Inject
    lateinit var databaseInitializer: DatabaseInitializer
    
    @Inject
    lateinit var timerRepository: TimerRepository
    
    override fun onCreate() {
        super.onCreate()
        
        // 기본 카테고리 및 타이머 템플릿들 초기화
        databaseInitializer.initializeDefaultDataIfNeeded()
        
        // 프로세스가 죽기 전에 돌던 타이머를 실제 상태와 맞춘다
        CoroutineScope(Dispatchers.Main).launch {
            try {
                TimerForegroundService.restoreTimers(this@SemoAlarmApplication, timerRepository)
            } catch (e: Exception) {
                Log.e("SemoAlarmApplication", "Failed to restore timers", e)
            }
        }
    }
}
