package com.semo.alarm.ui.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import com.semo.alarm.R
import com.semo.alarm.data.repositories.TodayReport
import com.semo.alarm.databinding.FragmentReportTodayBinding
import com.semo.alarm.ui.viewmodels.ReportViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class ReportTodayFragment : Fragment() {
    
    private var _binding: FragmentReportTodayBinding? = null
    private val binding get() = _binding!!
    
    private val reportViewModel: ReportViewModel by activityViewModels()
    
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentReportTodayBinding.inflate(inflater, container, false)
        return binding.root
    }
    
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        observeViewModel()
    }
    
    override fun onResume() {
        super.onResume()
        // 화면에 들어올 때마다 그 시점의 날짜와 기록으로 다시 계산
        reportViewModel.loadTodayReport()
    }
    
    private fun observeViewModel() {
        reportViewModel.todayReport.observe(viewLifecycleOwner) { updateUI(it) }
    }
    
    private fun updateUI(report: TodayReport) {
        val suggestion = report.averageDailySleepMinutes
            ?.takeIf { it < ENOUGH_SLEEP_MINUTES }
            ?.let { "평균 수면 시간이 부족합니다. 30분 일찍 잠자리에 들어보세요." }
        val hasRecord = report.sleep != null || report.alarmDismissalSeconds != null
        
        with(binding) {
            cardTodaySleep.isVisible = report.sleep != null
            textTodaySleep.text = report.sleep?.let { formatMinutes(it.durationMinutes) }
            setStatus(textTodaySleepStatus, report.sleep?.qualityScore?.let { sleepQualityText(it) })
            
            cardTodayAlarm.isVisible = report.alarmDismissalSeconds != null
            textTodayAlarm.text = report.alarmDismissalSeconds?.let { "${it / 60}분 ${it % 60}초" }
            setStatus(textTodayAlarmStatus, report.alarmDismissalSeconds?.let { if (it <= 120) "빠름" else "보통" })
            
            cardSuggestion.isVisible = suggestion != null
            textSuggestion.text = suggestion
            
            // 타이머와 두 점수는 계산할 기록이 쌓이는 곳이 아직 없다
            textNoRecordNames.text = listOfNotNull(
                R.string.report_sleep.takeIf { report.sleep == null },
                R.string.report_alarm.takeIf { report.alarmDismissalSeconds == null },
                R.string.report_timer,
                R.string.report_productivity,
                R.string.report_lifestyle
            ).joinToString { getString(it) }
            
            scrollToday.isVisible = hasRecord || suggestion != null
            layoutTodayEmpty.isVisible = !scrollToday.isVisible
        }
    }
    
    private fun setStatus(view: TextView, status: String?) {
        view.text = status
        view.isVisible = status != null
    }
    
    private fun formatMinutes(totalMinutes: Int): String {
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return if (hours > 0) "${hours}시간 ${minutes}분" else "${minutes}분"
    }
    
    private fun sleepQualityText(score: Float): String = when {
        score >= 4.5f -> "매우 좋음"
        score >= 3.5f -> "좋음"
        score >= 2.5f -> "보통"
        score >= 1.5f -> "나쁨"
        else -> "매우 나쁨"
    }
    
    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
    
    companion object {
        private const val ENOUGH_SLEEP_MINUTES = 420 // 7시간
    }
}

/** 아직 만들지 않은 주간·4주간·종합 탭 */
class ReportPreparingFragment : Fragment(R.layout.fragment_report_preparing)
