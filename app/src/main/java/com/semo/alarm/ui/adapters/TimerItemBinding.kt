package com.semo.alarm.ui.adapters

import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.semo.alarm.R
import com.semo.alarm.data.entities.TimerTemplate
import com.semo.alarm.databinding.ItemTimerTemplateBinding

/**
 * 타이머 한 줄을 채운다. 타이머 탭의 독립 타이머와 카테고리 안의 타이머 목록이 같은 모습과 동작을 쓴다.
 *
 * 카드를 누르면 시작·일시정지, 길게 누르면 편집이다. 같은 일을 하는 버튼이 카드 안에 보인다.
 */
fun ItemTimerTemplateBinding.bindTimer(
    timer: TimerTemplate,
    onStartPause: (TimerTemplate) -> Unit,
    onReset: (TimerTemplate) -> Unit,
    onEdit: (TimerTemplate) -> Unit,
    onDelete: (TimerTemplate) -> Unit
) {
    val context = root.context
    val isStarted = timer.remainingSeconds > 0
    val shownSeconds = if (isStarted) timer.remainingSeconds else timer.totalDuration

    tvTemplateName.text = timer.name
    tvDuration.text = formatClock(shownSeconds)
    tvDuration.contentDescription = formatDuration(shownSeconds)
    tvDuration.setTextColor(
        ContextCompat.getColor(context, if (timer.isRunning) R.color.neon_blue else R.color.md_theme_onSurface)
    )

    tvTimerStatus.isVisible = isStarted
    tvTimerStatus.text = context.getString(
        if (timer.isRunning) R.string.timer_running else R.string.timer_paused,
        formatDuration(timer.totalDuration)
    )

    btnStartPause.isSelected = timer.isRunning
    btnStartPause.setIconResource(if (timer.isRunning) R.drawable.ic_pause else R.drawable.ic_play)
    btnStartPause.contentDescription =
        context.getString(if (timer.isRunning) R.string.timer_pause else R.string.timer_start)
    btnRefreshTimer.isVisible = isStarted || timer.isRunning

    root.setOnClickListener { onStartPause(timer) }
    root.setOnLongClickListener {
        onEdit(timer)
        true
    }
    btnStartPause.setOnClickListener { onStartPause(timer) }
    btnRefreshTimer.setOnClickListener { onReset(timer) }
    btnEditTemplate.setOnClickListener { onEdit(timer) }
    btnDeleteTemplate.setOnClickListener { onDelete(timer) }
}

/** 01:30, 1:05:00 */
private fun formatClock(totalSeconds: Int): String {
    val hours = totalSeconds / 3600
    val minutes = totalSeconds % 3600 / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}

/** 1분 30초, 1시간 5분 */
private fun formatDuration(totalSeconds: Int): String {
    val parts = listOf(
        totalSeconds / 3600 to "시간",
        totalSeconds % 3600 / 60 to "분",
        totalSeconds % 60 to "초"
    )
    return parts.filter { it.first > 0 }
        .joinToString(" ") { (value, unit) -> "$value$unit" }
        .ifEmpty { "0초" }
}
