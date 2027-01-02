package com.semo.alarm.screenshots

import android.content.DialogInterface
import androidx.appcompat.app.AlertDialog
import com.semo.alarm.ui.activities.MainActivity
import org.junit.Test
import org.robolectric.shadows.ShadowDialog

/** 권한이 없을 때 나오는 권한 창과 권한 상태 표시 */
class PermissionScreenshots : ScreenshotTest() {

    override val permissionsGranted = false

    /** 첫 실행에 스스로 뜨는 권한 창 */
    @Test
    fun permissionDialog() {
        open<MainActivity>()
        waitForText("전체 화면 알림")
        capture()
    }

    /** 권한 창을 닫은 뒤 탭 위에 남는 권한 상태 표시 */
    @Test
    fun permissionBanner() {
        open<MainActivity>()
        waitForText("전체 화면 알림")
        (ShadowDialog.getLatestDialog() as AlertDialog).getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        waitForText("권한 필요")
        capture()
    }
}
