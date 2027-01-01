package com.semo.alarm.ui.viewmodels

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.semo.alarm.data.entities.AlarmHistory
import com.semo.alarm.data.repositories.ReportRepository
import com.semo.alarm.data.repositories.TodayReport
import java.text.SimpleDateFormat
import java.util.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ReportViewModel @Inject constructor(
    private val application: Application,
    private val reportRepository: ReportRepository
) : AndroidViewModel(application) {
    
    // Private MutableLiveData for loading states and errors
    private val _isLoading = MutableLiveData<Boolean>(false)
    val isLoading: LiveData<Boolean> = _isLoading
    
    private val _errorMessage = MutableLiveData<String?>()
    val errorMessage: LiveData<String?> = _errorMessage
    
    private val _todayReport = MutableLiveData<TodayReport>()
    val todayReport: LiveData<TodayReport> = _todayReport
    
    // Recent alarms data
    private val _recentAlarms = MutableLiveData<List<AlarmHistory>>()
    val recentAlarms: LiveData<List<AlarmHistory>> = _recentAlarms
    
    fun loadTodayReport() {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                _todayReport.value = reportRepository.getTodayReport()
            } catch (e: Exception) {
                _errorMessage.value = "오늘 리포트 로딩 오류: ${e.message}"
            } finally {
                _isLoading.value = false
            }
        }
    }
    
    fun clearErrorMessage() {
        _errorMessage.value = null
    }
    
    fun loadRecentAlarmsForDate(date: Date) {
        viewModelScope.launch {
            try {
                val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
                val dateString = dateFormat.format(date)
                val alarms = reportRepository.getAlarmHistoryByDate(dateString)
                _recentAlarms.value = alarms
            } catch (e: Exception) {
                _errorMessage.value = "알람 기록 로딩 오류: ${e.message}"
            }
        }
    }
    
    fun deleteAlarmHistory(alarmHistory: AlarmHistory) {
        viewModelScope.launch {
            try {
                reportRepository.deleteAlarmHistory(alarmHistory)
                // Reload the current date's alarms
                val currentAlarms = _recentAlarms.value ?: emptyList()
                _recentAlarms.value = currentAlarms.filter { it.id != alarmHistory.id }
            } catch (e: Exception) {
                _errorMessage.value = "알람 기록 삭제 오류: ${e.message}"
            }
        }
    }
}
