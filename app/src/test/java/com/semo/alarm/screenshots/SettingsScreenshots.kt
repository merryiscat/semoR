package com.semo.alarm.screenshots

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
}
