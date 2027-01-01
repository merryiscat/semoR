package com.semo.alarm.ui.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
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
        with(binding) {
            textTodaySleep.text = report.sleep?.let { formatMinutes(it.durationMinutes) } ?: NO_RECORD
            setStatus(textTodaySleepStatus, report.sleep?.qualityScore?.let { sleepQualityText(it) })
            
            textTodayAlarm.text = report.alarmDismissalSeconds?.let { "${it / 60}분 ${it % 60}초" } ?: NO_RECORD
            setStatus(textTodayAlarmStatus, report.alarmDismissalSeconds?.let { if (it <= 120) "빠름" else "보통" })
            
            val averageSleep = report.averageDailySleepMinutes
            textSuggestion.text = when {
                averageSleep == null -> NO_RECORD
                averageSleep < ENOUGH_SLEEP_MINUTES -> "평균 수면 시간이 부족합니다. 30분 일찍 잠자리에 들어보세요."
                else -> "제안 없음"
            }
        }
    }
    
    private fun setStatus(view: TextView, status: String?) {
        view.text = status
        view.visibility = if (status == null) View.GONE else View.VISIBLE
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
        private const val NO_RECORD = "기록 없음"
        private const val ENOUGH_SLEEP_MINUTES = 420 // 7시간
    }
}

// Placeholder fragments for other tabs (to be implemented later)
class ReportWeeklyFragment : Fragment() {
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        return inflater.inflate(android.R.layout.simple_list_item_1, container, false).apply {
            findViewById<android.widget.TextView>(android.R.id.text1).text = "주간 리포트\n\n구현 예정..."
        }
    }
}

class ReportFourWeekFragment : Fragment() {
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        return inflater.inflate(android.R.layout.simple_list_item_1, container, false).apply {
            findViewById<android.widget.TextView>(android.R.id.text1).text = "4주간 리포트\n\n• 4주 요약 통계\n• 주차별 트렌드 차트\n• 생활 패턴 인사이트\n\n85% 메모리 절약 설계\n구현 예정..."
        }
    }
}

class ReportOverallFragment : Fragment() {
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        return inflater.inflate(android.R.layout.simple_list_item_1, container, false).apply {
            findViewById<android.widget.TextView>(android.R.id.text1).text = "종합 리포트\n\n구현 예정..."
        }
    }
}