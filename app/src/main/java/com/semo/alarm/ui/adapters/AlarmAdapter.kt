package com.semo.alarm.ui.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.semo.alarm.R
import com.semo.alarm.data.entities.Alarm
import com.semo.alarm.databinding.ItemAlarmBinding

class AlarmAdapter(
    private val onAlarmClick: (Alarm) -> Unit,
    private val onAlarmToggle: (Alarm, Boolean) -> Unit,
    private val onAlarmDelete: (Alarm) -> Unit
) : ListAdapter<Alarm, AlarmAdapter.AlarmViewHolder>(AlarmDiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AlarmViewHolder {
        val binding = ItemAlarmBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return AlarmViewHolder(binding)
    }

    override fun onBindViewHolder(holder: AlarmViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class AlarmViewHolder(
        private val binding: ItemAlarmBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        init {
            binding.root.setOnClickListener {
                val position = adapterPosition
                if (position != RecyclerView.NO_POSITION) {
                    onAlarmClick(getItem(position))
                }
            }
            
            binding.btnEdit.setOnClickListener {
                val position = adapterPosition
                if (position != RecyclerView.NO_POSITION) {
                    onAlarmClick(getItem(position))
                }
            }
            
            binding.btnDelete.setOnClickListener {
                val position = adapterPosition
                if (position != RecyclerView.NO_POSITION) {
                    onAlarmDelete(getItem(position))
                }
            }
        }

        fun bind(alarm: Alarm) {
            binding.textViewTime.text = alarm.time
            binding.textViewLabel.text = alarm.label.ifEmpty { "알람" }
            binding.textViewDays.text = formatDays(alarm.getDaysAsList())
            
            // 값을 넣는 동안에는 리스너를 떼어 사용자가 누를 때만 반응하게 한다
            binding.switchAlarm.setOnCheckedChangeListener(null)
            binding.switchAlarm.isChecked = alarm.isActive
            binding.switchAlarm.setOnCheckedChangeListener { _, isChecked ->
                val position = adapterPosition
                if (position != RecyclerView.NO_POSITION) {
                    onAlarmToggle(getItem(position), isChecked)
                }
            }
            
            // 꺼진 알람은 글자를 딥 그레이로 가라앉힌다
            val context = binding.root.context
            val timeColor = if (alarm.isActive) R.color.md_theme_onSurface else R.color.deep_gray
            val labelColor = if (alarm.isActive) R.color.md_theme_onSurface else R.color.md_theme_onSurfaceVariant
            binding.textViewTime.setTextColor(ContextCompat.getColor(context, timeColor))
            binding.textViewLabel.setTextColor(ContextCompat.getColor(context, labelColor))
        }
        
        private fun formatDays(days: List<String>): String {
            if (days.isEmpty()) return "한 번만"
            
            val dayNames = mapOf(
                "mon" to "월",
                "tue" to "화", 
                "wed" to "수",
                "thu" to "목",
                "fri" to "금",
                "sat" to "토",
                "sun" to "일"
            )
            
            return days.mapNotNull { dayNames[it] }.joinToString(", ")
        }
    }

    class AlarmDiffCallback : DiffUtil.ItemCallback<Alarm>() {
        override fun areItemsTheSame(oldItem: Alarm, newItem: Alarm): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: Alarm, newItem: Alarm): Boolean {
            return oldItem == newItem
        }
    }
}