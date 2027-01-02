package com.semo.alarm.screenshots

import android.view.View
import com.semo.alarm.R
import org.junit.Test

/** 설정 탭 */
class SettingsScreenshots : ScreenshotTest() {

    @Test
    fun settingsTab() {
        openTab(R.id.nav_settings)
        waitForText("허용됨")
        capture()
    }

    @Test
    fun settingsLicense() {
        val activity = openTab(R.id.nav_settings)
        waitForText("오픈소스 라이선스")
        activity.findViewById<View>(R.id.layoutLicense).performClick()
        waitForText("Material Design Components")
        capture()
    }
}
