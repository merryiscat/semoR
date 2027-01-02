package com.semo.alarm.ui.fragments

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.semo.alarm.R
import com.semo.alarm.data.entities.Alarm
import com.semo.alarm.databinding.FragmentAlarmBinding
import com.semo.alarm.ui.activities.AddEditAlarmActivity
import com.semo.alarm.ui.adapters.AlarmAdapter
import com.semo.alarm.ui.viewmodels.AlarmViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class AlarmFragment : Fragment() {
    
    private var _binding: FragmentAlarmBinding? = null
    private val binding get() = _binding!!
    
    private val viewModel: AlarmViewModel by viewModels()
    private lateinit var alarmAdapter: AlarmAdapter
    
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAlarmBinding.inflate(inflater, container, false)
        return binding.root
    }
    
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        setupRecyclerView()
        setupAddButtons()
        observeAlarms()
    }
    
    private fun setupRecyclerView() {
        alarmAdapter = AlarmAdapter(
            onAlarmClick = { alarm ->
                val intent = Intent(requireContext(), AddEditAlarmActivity::class.java).apply {
                    putExtra("alarm_id", alarm.id)
                    putExtra("alarm", alarm)
                }
                startActivity(intent)
            },
            onAlarmToggle = { alarm, isActive ->
                viewModel.toggleAlarmStatus(alarm.id, isActive)
            },
            onAlarmDelete = { alarm ->
                showDeleteConfirmDialog(alarm)
            }
        )
        
        binding.recyclerViewAlarms.apply {
            adapter = alarmAdapter
            layoutManager = LinearLayoutManager(requireContext())
        }
    }
    
    private fun setupAddButtons() {
        val openAddScreen = View.OnClickListener {
            startActivity(Intent(requireContext(), AddEditAlarmActivity::class.java))
        }
        binding.fabAddAlarm.setOnClickListener(openAddScreen)
        binding.buttonAddFirstAlarm.setOnClickListener(openAddScreen)
    }
    
    private fun observeAlarms() {
        try {
            viewModel.allAlarms.observe(viewLifecycleOwner) { alarms ->
                alarmAdapter.submitList(alarms)
                binding.alarmCountText.text =
                    getString(R.string.alarm_active_count, alarms.count { it.isActive })
                
                // 추가 버튼은 빈 상태의 버튼과 떠 있는 버튼 가운데 하나만 보인다
                binding.emptyStateLayout.isVisible = alarms.isEmpty()
                binding.recyclerViewAlarms.isVisible = alarms.isNotEmpty()
                binding.fabAddAlarm.isVisible = alarms.isNotEmpty()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
    
    private fun showDeleteConfirmDialog(alarm: Alarm) {
        MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_SemoR_Dialog_Destructive)
            .setTitle(R.string.alarm_delete_title)
            .setMessage(getString(R.string.alarm_delete_message, alarm.label.ifEmpty { "알람" }))
            .setPositiveButton(R.string.btn_delete) { _, _ ->
                viewModel.deleteAlarm(alarm)
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }
    
    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}