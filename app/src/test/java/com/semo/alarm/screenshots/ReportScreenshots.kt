package com.semo.alarm.screenshots

import android.app.Activity
import android.view.View
import com.google.android.material.tabs.TabLayout
import com.semo.alarm.R
import com.semo.alarm.data.entities.AlarmHistory
import com.semo.alarm.data.entities.AlarmHistory.AlarmStatus
import com.semo.alarm.data.entities.AlarmHistory.AlarmType
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.time.LocalDate

/** 리포트 탭 */
class ReportScreenshots : ScreenshotTest() {

    @Test
    fun reportTabEmpty() {
        openTab(R.id.nav_report)
        waitForText("알람 기록이 없습니다")
        capture()
    }

    /** 앱에는 아직 알람 기록을 저장하는 코드가 없어, 지금 기기에서는 [reportTabEmpty]만 보인다. */
    @Test
    fun reportTab() {
        runBlocking {
            with(database.alarmHistoryDao()) {
                insertAlarmHistory(history("07:00", "출근 준비", AlarmType.ALARM, AlarmStatus.SNOOZED, snoozeCount = 2))
                insertAlarmHistory(history("12:40", "라면", AlarmType.TIMER, AlarmStatus.COMPLETED))
                insertAlarmHistory(history("13:30", "점심 약 먹기", AlarmType.ALARM, AlarmStatus.IGNORED))
            }
        }
        openTab(R.id.nav_report)
        waitForText("점심 약 먹기")
        capture()
    }

    @Test
    fun reportDate() {
        val activity = openTab(R.id.nav_report)
        waitForText("알람 기록이 없습니다")
        activity.findViewById<View>(R.id.cardDateSelector).performClick()
        waitForText("확인")
        capture()
    }

    @Test
    fun reportType() {
        openReportTypes()
        capture()
    }

    /** 제목을 눌러 주간 리포트로 바꾸면 나오는 오늘 탭 */
    @Test
    fun reportToday() {
        runBlocking { database.sleepRecordDao().insertFiveNights() }
        openReportTypes()
        chooseInDialog(1)
        waitForText("7시간 30분")
        capture()
    }

    @Test
    fun reportTodayEmpty() {
        openReportTypes()
        chooseInDialog(1)
        waitForText("오늘 기록이 없습니다")
        capture()
    }

    @Test
    fun reportWeek() {
        val activity = openReportTypes()
        chooseInDialog(1)
        waitForText("오늘 기록이 없습니다")
        activity.findViewById<TabLayout>(R.id.tabLayoutReport).run { selectTab(getTabAt(1)) }
        waitForText("준비 중")
        capture()
    }

    private fun openReportTypes(): Activity {
        val activity = openTab(R.id.nav_report)
        waitForText("일반 리포트")
        activity.findViewById<View>(R.id.textReportTitle).performClick()
        waitForText("리포트 종류")
        return activity
    }

    private fun history(time: String, label: String, type: AlarmType, status: AlarmStatus, snoozeCount: Int = 0) =
        AlarmHistory(
            alarmId = 1,
            triggeredTime = 0,
            dismissedTime = null,
            alarmTime = time,
            label = label,
            type = type,
            status = status,
            snoozeCount = snoozeCount,
            date = LocalDate.now().toString()
        )
}
