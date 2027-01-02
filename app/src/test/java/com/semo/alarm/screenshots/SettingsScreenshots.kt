package com.semo.alarm.screenshots

import android.app.Activity
import android.view.View
import com.semo.alarm.R
import com.semo.alarm.character.CharacterTestActivity
import org.junit.Test
import java.time.Duration

/** 설정 탭과 개발자용 화면 */
class SettingsScreenshots : ScreenshotTest() {

    @Test
    fun settingsTab() {
        openSettings()
        capture()
    }

    @Test
    fun settingsLicense() {
        openSettings().findViewById<View>(R.id.layoutLicense).performClick()
        waitForText("Material Design Components")
        capture()
    }

    @Test
    fun settingsAppInfo() {
        openSettings().findViewById<View>(R.id.layoutAppInfo).performClick()
        waitForText("1.00 목표")
        capture()
    }

    @Test
    fun settingsDeveloper() {
        openSettings().findViewById<View>(R.id.layoutDeveloper).performClick()
        waitForText("제작 연도")
        capture()
    }

    private fun openSettings(): Activity =
        openTab(R.id.nav_settings).also { waitForText("허용됨") }

    /** 앱 이름을 길게 누르면 열리는 개발자용 화면 */
    @Test
    fun characterTest() {
        open<CharacterTestActivity>()
        waitForText("메리 애니메이션")
        capture(settle = Duration.ofSeconds(4))
    }
}
