package com.semo.alarm.ui.fragments

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.SimpleItemAnimator
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.semo.alarm.R
import com.semo.alarm.data.entities.TimerTemplate
import com.semo.alarm.databinding.FragmentTimerCategoryBinding
import com.semo.alarm.services.TimerForegroundService
import com.semo.alarm.ui.activities.AddEditTimerActivity
import com.semo.alarm.ui.adapters.TimerTemplateAdapter
import com.semo.alarm.ui.viewmodels.CustomTimerViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class TimerCategoryFragment : Fragment() {
    
    private var _binding: FragmentTimerCategoryBinding? = null
    private val binding get() = _binding!!
    
    private val viewModel: CustomTimerViewModel by viewModels()
    private lateinit var adapter: TimerTemplateAdapter
    
    private var categoryId: Int? = null
    
    // Timer update broadcast receiver
    private val timerUpdateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                TimerForegroundService.BROADCAST_TIMER_UPDATE -> {
                    val timerId = intent.getIntExtra(TimerForegroundService.EXTRA_TIMER_ID, -1)
                    val remainingSeconds = intent.getIntExtra(TimerForegroundService.EXTRA_REMAINING_SECONDS, 0)
                    val isRunning = intent.getBooleanExtra(TimerForegroundService.EXTRA_IS_RUNNING, false)
                    
                    Log.d("TimerCategoryFragment", "🔄 Timer update: ID=$timerId, ${remainingSeconds}초 남음")
                    updateTimerInAdapter(timerId, remainingSeconds, isRunning)
                }
                TimerForegroundService.BROADCAST_TIMER_COMPLETE -> {
                    val timerId = intent.getIntExtra(TimerForegroundService.EXTRA_TIMER_ID, -1)
                    Log.d("TimerCategoryFragment", "Received timer complete: ID=$timerId")
                    updateTimerInAdapter(timerId, 0, false)
                }
                TimerForegroundService.BROADCAST_TIMER_STOPPED -> {
                    val timerId = intent.getIntExtra(TimerForegroundService.EXTRA_TIMER_ID, -1)
                    Log.d("TimerCategoryFragment", "Received timer stopped: ID=$timerId")
                    updateTimerInAdapter(timerId, 0, false)
                }
            }
        }
    }
    
    companion object {
        private const val ARG_CATEGORY_ID = "category_id"
        
        fun newInstance(categoryId: Int): TimerCategoryFragment {
            return TimerCategoryFragment().apply {
                arguments = Bundle().apply {
                    putInt(ARG_CATEGORY_ID, categoryId)
                }
            }
        }
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        categoryId = arguments?.getInt(ARG_CATEGORY_ID)
    }
    
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTimerCategoryBinding.inflate(inflater, container, false)
        return binding.root
    }
    
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        setupRecyclerView()
        setupAddButtons()
        observeTemplates()
        
        // Register broadcast receiver for timer updates
        registerTimerUpdateReceiver()
        
        // Load templates for this category
        categoryId?.let { id ->
            viewModel.loadTemplatesByCategory(id)
        }
    }
    
    private fun setupRecyclerView() {
        adapter = TimerTemplateAdapter(
            onItemClick = { template -> onTemplateClicked(template) },
            onDeleteClick = { template -> onDeleteTemplate(template) },
            onResetTimer = { template -> onResetTimer(template) },
            onEditClick = { template -> onEditTemplate(template) }
        )
        
        binding.recyclerViewTemplates.apply {
            layoutManager = LinearLayoutManager(context)
            adapter = this@TimerCategoryFragment.adapter
            // 남은 시간이 매초 바뀐다. 바뀔 때마다 줄이 깜박이지 않게 한다
            (itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
        }
    }
    
    private fun setupAddButtons() {
        val openAddScreen = View.OnClickListener {
            categoryId?.let { id ->
                // 타이머 생성 화면으로 이동
                val intent = Intent(requireContext(), AddEditTimerActivity::class.java)
                intent.putExtra("categoryId", id)
                startActivity(intent)
            }
        }
        binding.fabAddTimer.setOnClickListener(openAddScreen)
        binding.buttonAddFirstTimer.setOnClickListener(openAddScreen)
    }
    
    private fun observeTemplates() {
        viewModel.templates.observe(viewLifecycleOwner) { templates ->
            adapter.submitList(templates)
            binding.emptyStateLayout.isVisible = templates.isEmpty()
            binding.recyclerViewTemplates.isVisible = templates.isNotEmpty()
            binding.fabAddTimer.isVisible = templates.isNotEmpty()
        }
    }
    
    private fun onTemplateClicked(template: TimerTemplate) {
        if (template.isRunning) {
            // Pause timer
            viewModel.pauseTimer(template.id)
            Toast.makeText(context, "${template.name} 타이머 일시정지", Toast.LENGTH_SHORT).show()
        } else {
            // Start timer (resume from where it was paused or start fresh)
            viewModel.startTimer(template.id)
            Toast.makeText(context, "${template.name} 타이머 시작!", Toast.LENGTH_SHORT).show()
        }
    }
    
    private fun onResetTimer(template: TimerTemplate) {
        // Reset timer
        viewModel.resetTimer(template.id)
        Toast.makeText(context, "${template.name} 타이머 리셋", Toast.LENGTH_SHORT).show()
    }
    
    private fun onDeleteTemplate(template: TimerTemplate) {
        MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_SemoR_Dialog_Destructive)
            .setTitle(R.string.timer_delete_title)
            .setMessage(getString(R.string.timer_delete_message, template.name))
            .setPositiveButton(R.string.btn_delete) { _, _ ->
                viewModel.deleteTemplate(template.id)
                Toast.makeText(context, "${template.name} 타이머가 삭제되었습니다", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }
    
    private fun onEditTemplate(template: TimerTemplate) {
        // 편집 화면으로 이동
        val intent = Intent(requireContext(), AddEditTimerActivity::class.java)
        intent.putExtra("categoryId", categoryId)
        intent.putExtra("templateId", template.id)
        intent.putExtra("template", template)
        startActivity(intent)
        
        Toast.makeText(context, "${template.name} 편집", Toast.LENGTH_SHORT).show()
    }
    
    override fun onDestroyView() {
        super.onDestroyView()
        
        // Unregister broadcast receiver
        unregisterTimerUpdateReceiver()
        
        _binding = null
    }
    
    /**
     * 타이머 업데이트 브로드캐스트 수신기 등록
     */
    private fun registerTimerUpdateReceiver() {
        val filter = IntentFilter().apply {
            addAction(TimerForegroundService.BROADCAST_TIMER_UPDATE)
            addAction(TimerForegroundService.BROADCAST_TIMER_COMPLETE)
            addAction(TimerForegroundService.BROADCAST_TIMER_STOPPED)
        }
        LocalBroadcastManager.getInstance(requireContext()).registerReceiver(timerUpdateReceiver, filter)
        Log.d("TimerCategoryFragment", "Timer update receiver registered")
    }
    
    /**
     * 타이머 업데이트 브로드캐스트 수신기 해제
     */
    private fun unregisterTimerUpdateReceiver() {
        LocalBroadcastManager.getInstance(requireContext()).unregisterReceiver(timerUpdateReceiver)
        Log.d("TimerCategoryFragment", "Timer update receiver unregistered")
    }
    
    /**
     * 어댑터에서 특정 타이머 상태 업데이트
     */
    private fun updateTimerInAdapter(timerId: Int, remainingSeconds: Int, isRunning: Boolean) {
        val currentList = adapter.currentList.toMutableList()
        val index = currentList.indexOfFirst { it.id == timerId }
        
        if (index != -1) {
            val updatedTemplate = currentList[index].copy(
                isRunning = isRunning,
                remainingSeconds = remainingSeconds
            )
            currentList[index] = updatedTemplate
            adapter.submitList(currentList)
            
            Log.d("TimerCategoryFragment", "✅ UI 업데이트: '${updatedTemplate.name}' ${remainingSeconds}초")
        } else {
            Log.w("TimerCategoryFragment", "❌ Timer ID $timerId not found in adapter")
        }
    }
}
