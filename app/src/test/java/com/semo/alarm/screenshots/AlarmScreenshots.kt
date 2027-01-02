package com.semo.alarm.screenshots

import android.app.Activity
import android.app.KeyguardManager
import android.view.View
import androidx.lifecycle.MutableLiveData
import com.semo.alarm.R
import com.semo.alarm.data.entities.Alarm
import com.semo.alarm.services.AlarmRingService
import com.semo.alarm.ui.activities.AddEditAlarmActivity
import com.semo.alarm.ui.activities.AlarmFullScreenActivity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** 알람 탭, 알람 추가·편집, 울림 화면 */
class AlarmScreenshots : ScreenshotTest() {

    private val wakeUpAlarm = Alarm(id = 1, time = "07:00", label = "출근 준비", days = "mon,tue,wed,thu,fri")

    @Test
    fun alarmTabEmpty() {
        openTab(R.id.nav_alarm)
        waitForText("설정된 알람이 없습니다")
        capture()
    }

    @Test
    fun alarmTab() {
        openThreeAlarms()
        capture()
    }

    @Test
    fun alarmDelete() {
        openThreeAlarms().findViewById<View>(R.id.btnDelete).performClick()
        waitForText("삭제하시겠습니까")
        capture()
    }

    private fun openThreeAlarms(): Activity {
        runBlocking {
            with(database.alarmDao()) {
                insertAlarm(wakeUpAlarm)
                insertAlarm(Alarm(time = "13:30", label = "점심 약 먹기", days = "once", isActive = false))
                insertAlarm(Alarm(time = "22:30", label = "잠잘 준비", days = "once"))
            }
        }
        return openTab(R.id.nav_alarm).also { waitForText("잠잘 준비") }
    }

    @Test
    fun alarmAdd() {
        open<AddEditAlarmActivity>()
        waitForText("알람1")
        capture()
    }

    @Test
    fun alarmEdit() {
        openWakeUpAlarm()
        capture()
    }

    @Test
    fun alarmEditSound() {
        openWakeUpAlarm()
        scrollTo(R.id.sliderVolume)
        capture()
    }

    @Test
    fun alarmSoundChoice() {
        openWakeUpAlarm().findViewById<View>(R.id.buttonSelectSound).performClick()
        waitForText("알람음 선택")
        capture()
    }

    private fun openWakeUpAlarm(): Activity =
        open<AddEditAlarmActivity> {
            putExtra("alarm_id", wakeUpAlarm.id)
            putExtra("alarm", wakeUpAlarm)
        }.also { waitForText(wakeUpAlarm.label) }

    /** 위쪽 시각은 견본이 아니라 그릴 때의 시각이다. */
    @Test
    fun alarmRinging() {
        openRinging(AlarmRingService.Kind.ALARM, wakeUpAlarm.label)
        capture(settle = AFTER_MERRY_APPEARS)
    }

    /** 타이머에는 스누즈가 없다. */
    @Test
    fun timerRinging() {
        openRinging(AlarmRingService.Kind.TIMER, "라면")
        capture(settle = AFTER_MERRY_APPEARS)
    }

    /** 낮은 화면과 두 줄을 넘는 이름 */
    @Test
    @Config(qualifiers = "w320dp-h533dp")
    fun alarmRingingSmall() {
        openRinging(AlarmRingService.Kind.ALARM, "병원 예약 확인하고 신분증과 진료 의뢰서를 챙겨서 아홉 시 전에 집에서 나가기")
        capture(settle = AFTER_MERRY_APPEARS)
    }

    private fun openRinging(kind: AlarmRingService.Kind, title: String) {
        // 잠긴 기기에서 울리는 상황. 잠겨 있지 않으면 Robolectric의 KeyguardManager가 콜백 없는 호출에서 죽는다.
        shadowOf(application.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
        ringing.value = listOf(
            AlarmRingService.RingingItem(
                kind = kind,
                id = wakeUpAlarm.id,
                title = title,
                detail = "",
                soundUri = "",
                volume = wakeUpAlarm.volume,
                vibrate = true,
                canSnooze = kind == AlarmRingService.Kind.ALARM
            )
        )
        open<AlarmFullScreenActivity>()
        waitForText(title)
    }

    @After
    fun stopRinging() {
        ringing.value = emptyList()
    }

    private val ringing: MutableLiveData<List<AlarmRingService.RingingItem>>
        get() = AlarmRingService.ringingItems as MutableLiveData

    private companion object {
        /** 메리가 나타나는 3초가 지나 가만히 있는 모습 */
        val AFTER_MERRY_APPEARS: Duration = Duration.ofSeconds(4)
    }
}
