package com.semo.alarm.screenshots

import android.content.Intent
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import androidx.recyclerview.widget.RecyclerView
import com.semo.alarm.R
import com.semo.alarm.data.entities.TimerCategory
import com.semo.alarm.data.entities.TimerTemplate
import com.semo.alarm.services.TimerForegroundService
import com.semo.alarm.ui.activities.AddEditCategoryActivity
import com.semo.alarm.ui.activities.AddEditTimerActivity
import com.semo.alarm.ui.activities.TimerListActivity
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** 타이머 탭, 타이머 목록, 타이머·카테고리 추가와 편집 */
class TimerScreenshots : ScreenshotTest() {

    // 앱에서 카테고리를 더하면 이름만 받고 아이콘과 색은 늘 이 값으로 저장한다
    private val workout = category(id = 10, name = "홈트레이닝🏠", sortOrder = 1)
    private val baking = category(id = 11, name = "베이킹🧁", sortOrder = 2)
    private val reading = category(id = 12, name = "독서📚", sortOrder = 3)

    private val plank = timer(id = 1, categoryId = workout.id, name = "플랭크", seconds = 90)
    private val squat = timer(id = 2, categoryId = workout.id, name = "스쿼트", seconds = 600, remaining = 380)
    private val stretching = timer(id = 3, categoryId = workout.id, name = "스트레칭", seconds = 900)

    @Test
    fun timerTab() {
        insertTimers()
        val activity = openTab(R.id.nav_custom_timer)
        waitForText("카테고리 4개, 독립 타이머 2개")
        // 독립 타이머가 먼저 뜬 뒤 카테고리가 그 위로 들어와, 그대로 두면 카테고리가 위로 밀려난 채 그려진다
        activity.findViewById<RecyclerView>(R.id.recyclerViewCategories).scrollToPosition(0)
        waitForText(workout.name)
        capture()
    }

    @Test
    fun timerList() {
        insertTimers()
        open<TimerListActivity> { putExtra("category", workout) }
        waitForText(stretching.name)
        showRunning(stretching, remainingSeconds = 754)
        waitForText("12분 34초")
        capture()
    }

    @Test
    fun timerAdd() {
        insertTimers()
        open<AddEditTimerActivity> { putExtra("category", workout) }
        waitForText("타이머1")
        capture()
    }

    @Test
    fun timerEdit() {
        openPlank()
        capture()
    }

    @Test
    fun timerEditSound() {
        openPlank()
        scrollTo(R.id.seekBarVolume)
        capture()
    }

    private fun openPlank() {
        insertTimers()
        open<AddEditTimerActivity> {
            putExtra("category", workout)
            putExtra("templateId", plank.id)
            putExtra("template", plank)
        }
        waitForText(plank.name)
    }

    @Test
    fun categoryAdd() {
        open<AddEditCategoryActivity>()
        waitForText("카테고리 추가")
        capture()
    }

    @Test
    fun categoryEdit() {
        open<AddEditCategoryActivity> { putExtra("category", workout) }
        waitForText(workout.name)
        capture()
    }

    private fun insertTimers() = runBlocking {
        database.timerCategoryDao().insertCategories(listOf(workout, baking, reading))
        database.timerTemplateDao().insertTemplates(
            listOf(
                plank,
                squat,
                stretching,
                timer(id = 4, categoryId = baking.id, name = "쿠키 굽기", seconds = 720),
                timer(id = 5, categoryId = null, name = "라면", seconds = 270),
                timer(id = 6, categoryId = null, name = "낮잠", seconds = 1200)
            )
        )
    }

    /** 카운트다운 서비스가 매초 보내는 소식을 한 번 보낸다. */
    private fun showRunning(timer: TimerTemplate, remainingSeconds: Int) {
        LocalBroadcastManager.getInstance(application).sendBroadcast(
            Intent(TimerForegroundService.BROADCAST_TIMER_UPDATE)
                .putExtra(TimerForegroundService.EXTRA_TIMER_ID, timer.id)
                .putExtra(TimerForegroundService.EXTRA_REMAINING_SECONDS, remainingSeconds)
                .putExtra(TimerForegroundService.EXTRA_IS_RUNNING, true)
        )
    }

    private fun category(id: Int, name: String, sortOrder: Int) =
        TimerCategory(id = id, name = name, icon = "", color = "#6B7280", sortOrder = sortOrder)

    private fun timer(id: Int, categoryId: Int?, name: String, seconds: Int, remaining: Int = 0) = TimerTemplate(
        id = id,
        categoryId = categoryId,
        name = name,
        description = "",
        totalDuration = seconds,
        remainingSeconds = remaining
    )
}
