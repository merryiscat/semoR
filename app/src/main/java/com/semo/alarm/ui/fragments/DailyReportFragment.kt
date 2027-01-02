package com.semo.alarm.ui.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.CompositeDateValidator
import com.google.android.material.datepicker.DateValidatorPointBackward
import com.google.android.material.datepicker.DateValidatorPointForward
import com.google.android.material.datepicker.MaterialDatePicker
import com.semo.alarm.R
import com.semo.alarm.data.entities.AlarmHistory
import com.semo.alarm.ui.adapters.RecentAlarmsAdapter
import com.semo.alarm.ui.viewmodels.ReportViewModel
import dagger.hilt.android.AndroidEntryPoint
import java.text.SimpleDateFormat
import java.util.*

@AndroidEntryPoint
class DailyReportFragment : Fragment() {
    
    private val reportViewModel: ReportViewModel by activityViewModels()
    private lateinit var dateSelector: TextView
    private lateinit var recentAlarmsRecyclerView: RecyclerView
    private lateinit var emptyStateLayout: LinearLayout
    private lateinit var recentAlarmsAdapter: RecentAlarmsAdapter
    
    private val calendar = Calendar.getInstance()
    private val dateFormat = SimpleDateFormat("yyyy년 MM월 dd일 (E)", Locale.KOREAN)
    private val maxDaysBack = 31 // 최대 31일 전까지
    
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_daily_report, container, false)
    }
    
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupViews(view)
        setupRecyclerView()
        observeViewModel()
        
        // 초기 데이터 로드 (오늘 날짜)
        loadRecentAlarms(calendar.time)
    }
    
    private fun setupViews(view: View) {
        dateSelector = view.findViewById(R.id.textDateSelector)
        recentAlarmsRecyclerView = view.findViewById(R.id.recyclerViewRecentAlarms)
        emptyStateLayout = view.findViewById(R.id.layoutEmptyState)
        
        // 초기 날짜 설정 (오늘)
        updateDateDisplay()
        
        // 날짜 선택기 클릭 리스너
        view.findViewById<View>(R.id.cardDateSelector).setOnClickListener {
            showDatePicker()
        }
        
        // 화면을 돌리면 창은 되살아나지만 리스너는 사라진다
        @Suppress("UNCHECKED_CAST")
        (childFragmentManager.findFragmentByTag(DATE_PICKER_TAG) as? MaterialDatePicker<Long>)
            ?.let { listenToDatePicker(it) }
    }
    
    private fun setupRecyclerView() {
        recentAlarmsAdapter = RecentAlarmsAdapter(
            onDeleteClick = { alarmHistory ->
                deleteAlarmHistory(alarmHistory)
            }
        )
        
        recentAlarmsRecyclerView.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = recentAlarmsAdapter
        }
    }
    
    private fun observeViewModel() {
        reportViewModel.recentAlarms.observe(viewLifecycleOwner) { alarms ->
            recentAlarmsAdapter.submitList(alarms)
            updateEmptyState(alarms.isEmpty())
        }
        
        reportViewModel.isLoading.observe(viewLifecycleOwner) { isLoading ->
            // TODO: 로딩 상태 표시
        }
    }
    
    private fun updateEmptyState(isEmpty: Boolean) {
        if (isEmpty) {
            recentAlarmsRecyclerView.visibility = View.GONE
            emptyStateLayout.visibility = View.VISIBLE
        } else {
            recentAlarmsRecyclerView.visibility = View.VISIBLE
            emptyStateLayout.visibility = View.GONE
        }
    }
    
    private fun showDatePicker() {
        if (childFragmentManager.findFragmentByTag(DATE_PICKER_TAG) != null) return
        
        val earliest = (calendar.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -maxDaysBack) }
        val earliestDay = utcMidnight(earliest)
        val today = utcMidnight(Calendar.getInstance())
        
        val constraints = CalendarConstraints.Builder()
            .setStart(earliestDay)
            .setEnd(today)
            .setValidator(
                CompositeDateValidator.allOf(
                    listOf(DateValidatorPointForward.from(earliestDay), DateValidatorPointBackward.before(today))
                )
            )
            .build()
        
        val datePicker = MaterialDatePicker.Builder.datePicker()
            .setSelection(utcMidnight(calendar))
            .setCalendarConstraints(constraints)
            .build()
        listenToDatePicker(datePicker)
        datePicker.show(childFragmentManager, DATE_PICKER_TAG)
    }
    
    private fun listenToDatePicker(datePicker: MaterialDatePicker<Long>) {
        datePicker.addOnPositiveButtonClickListener { selectedDay ->
            val selected = Calendar.getInstance(UTC).apply { timeInMillis = selectedDay }
            calendar.set(
                selected.get(Calendar.YEAR),
                selected.get(Calendar.MONTH),
                selected.get(Calendar.DAY_OF_MONTH)
            )
            updateDateDisplay()
            loadRecentAlarms(calendar.time)
        }
    }
    
    /** MaterialDatePicker는 날짜를 그날의 UTC 자정으로 주고받는다. */
    private fun utcMidnight(day: Calendar): Long =
        Calendar.getInstance(UTC).apply {
            clear()
            set(day.get(Calendar.YEAR), day.get(Calendar.MONTH), day.get(Calendar.DAY_OF_MONTH))
        }.timeInMillis
    
    private fun updateDateDisplay() {
        dateSelector.text = dateFormat.format(calendar.time)
    }
    
    private fun loadRecentAlarms(date: Date) {
        reportViewModel.loadRecentAlarmsForDate(date)
    }
    
    private fun deleteAlarmHistory(alarmHistory: AlarmHistory) {
        reportViewModel.deleteAlarmHistory(alarmHistory)
    }
    
    private companion object {
        const val DATE_PICKER_TAG = "date_picker"
        val UTC: TimeZone = TimeZone.getTimeZone("UTC")
    }
}
