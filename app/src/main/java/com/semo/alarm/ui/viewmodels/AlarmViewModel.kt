package com.semo.alarm.ui.viewmodels

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.viewModelScope
import com.semo.alarm.data.entities.Alarm
import com.semo.alarm.data.repositories.AlarmRepository
import com.semo.alarm.utils.NotificationAlarmManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class AlarmViewModel @Inject constructor(
    application: Application,
    private val repository: AlarmRepository
) : AndroidViewModel(application) {
    
    private val notificationAlarmManager = NotificationAlarmManager(application)
    
    val allAlarms: LiveData<List<Alarm>> = repository.getAllAlarms()
    val activeAlarms: LiveData<List<Alarm>> = repository.getActiveAlarms()
    
    /**
     * DB 저장과 예약은 함께 끝나야 한다. 저장하자마자 화면이 닫혀 ViewModel이 정리돼도
     * 켜진 알람이 예약 없이 남지 않도록 취소를 막는다.
     */
    private fun launchToCompletion(block: suspend () -> Unit) {
        viewModelScope.launch {
            withContext(NonCancellable) { block() }
        }
    }
    
    fun insertAlarm(alarm: Alarm) {
        launchToCompletion {
            val alarmId = repository.insertAlarm(alarm)
            val savedAlarm = alarm.copy(id = alarmId.toInt())
            
            if (savedAlarm.isActive) {
                notificationAlarmManager.scheduleAlarm(savedAlarm)
            }
        }
    }
    
    fun updateAlarm(alarm: Alarm) {
        launchToCompletion {
            repository.updateAlarm(alarm)
            
            // 기존 알람 취소 후 재설정
            notificationAlarmManager.cancelAlarm(alarm.id)
            if (alarm.isActive) {
                notificationAlarmManager.scheduleAlarm(alarm)
            }
        }
    }
    
    fun deleteAlarm(alarm: Alarm) {
        launchToCompletion {
            repository.deleteAlarm(alarm)
            notificationAlarmManager.cancelAlarm(alarm.id)
        }
    }
    
    fun deleteAlarmById(id: Int) {
        launchToCompletion {
            repository.deleteAlarmById(id)
            notificationAlarmManager.cancelAlarm(id)
        }
    }
    
    fun toggleAlarmStatus(id: Int, isActive: Boolean) {
        launchToCompletion {
            try {
                repository.updateAlarmStatus(id, isActive)
                
                // 빠르게 여러 번 눌러도 예약이 DB와 어긋나지 않게 저장된 값을 따른다
                val alarm = repository.getAlarmById(id)
                if (alarm != null && alarm.isActive) {
                    notificationAlarmManager.scheduleAlarm(alarm)
                } else {
                    notificationAlarmManager.cancelAlarm(id)
                }
            } catch (e: Exception) {
                // Log error but don't crash
                e.printStackTrace()
            }
        }
    }
    
    suspend fun getAlarmById(id: Int): Alarm? {
        return repository.getAlarmById(id)
    }
    
    suspend fun getAlarmCount(): Int {
        return repository.getAlarmCount()
    }
}