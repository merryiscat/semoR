package com.semo.alarm.ui.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.text.buildSpannedString
import androidx.core.text.color
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.semo.alarm.R
import com.semo.alarm.data.entities.AlarmHistory
import com.semo.alarm.databinding.ItemRecentAlarmBinding

/**
 * 고른 날짜의 알람 기록. 한 줄에 시각, 이름, 종류와 상태, 삭제 버튼이 있다.
 */
class RecentAlarmsAdapter(
    private val onDeleteClick: (AlarmHistory) -> Unit
) : ListAdapter<AlarmHistory, RecentAlarmsAdapter.AlarmHistoryViewHolder>(AlarmHistoryDiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AlarmHistoryViewHolder {
        val binding = ItemRecentAlarmBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return AlarmHistoryViewHolder(binding)
    }

    override fun onBindViewHolder(holder: AlarmHistoryViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class AlarmHistoryViewHolder(
        private val binding: ItemRecentAlarmBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(alarmHistory: AlarmHistory) {
            binding.textAlarmTime.text = alarmHistory.getFormattedTime()
            binding.textAlarmLabel.text = alarmHistory.label.ifEmpty { "알람" }
            binding.textAlarmDetail.text = buildSpannedString {
                append(alarmHistory.type.displayName)
                append(" · ")
                color(ContextCompat.getColor(binding.root.context, statusColor(alarmHistory.status))) {
                    append(alarmHistory.getStatusWithSnooze())
                }
            }
            binding.buttonDeleteAlarm.setOnClickListener { onDeleteClick(alarmHistory) }
        }

        private fun statusColor(status: AlarmHistory.AlarmStatus): Int = when (status) {
            AlarmHistory.AlarmStatus.COMPLETED -> R.color.green
            AlarmHistory.AlarmStatus.SNOOZED -> R.color.orange
            AlarmHistory.AlarmStatus.IGNORED -> R.color.md_theme_error
            AlarmHistory.AlarmStatus.RUNNING -> R.color.neon_blue
        }
    }

    class AlarmHistoryDiffCallback : DiffUtil.ItemCallback<AlarmHistory>() {
        override fun areItemsTheSame(oldItem: AlarmHistory, newItem: AlarmHistory): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: AlarmHistory, newItem: AlarmHistory): Boolean {
            return oldItem == newItem
        }
    }
}
