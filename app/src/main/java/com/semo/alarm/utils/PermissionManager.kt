package com.semo.alarm.utils

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import com.semo.alarm.R
import java.io.File
import java.io.IOException

/**
 * 알람이 기대는 권한. [minSdk]보다 낮은 Android에는 그 권한이 없다.
 * RECORD_AUDIO는 코골이 감지가 꺼져 있어 묻지 않는다.
 */
enum class AppPermission(@StringRes val nameRes: Int, val minSdk: Int) {
    NOTIFICATION(R.string.permission_notification, Build.VERSION_CODES.TIRAMISU),
    EXACT_ALARM(R.string.permission_exact_alarm, Build.VERSION_CODES.S),
    FULL_SCREEN(R.string.permission_full_screen, Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
}

/**
 * 권한의 지금 상태를 읽는다. 요청하고 보여 주는 일은 PermissionDialogFragment가 한다.
 */
object PermissionManager {

    private const val FIRST_RUN_MARKER = "permission_dialog_first_run"

    /** 이 기기의 Android 버전에 있는 권한 */
    val supported: List<AppPermission> =
        AppPermission.values().filter { Build.VERSION.SDK_INT >= it.minSdk }

    fun missing(context: Context): List<AppPermission> = supported.filterNot { isGranted(context, it) }

    fun isGranted(context: Context, permission: AppPermission): Boolean = when (permission) {
        AppPermission.NOTIFICATION ->
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED

        AppPermission.EXACT_ALARM ->
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()

        AppPermission.FULL_SCREEN ->
            Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
                (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                    .canUseFullScreenIntent()
    }

    /**
     * 설치한 뒤 처음 부를 때만 true.
     * 권한은 백업으로 돌아오지 않으므로, 이 표시도 백업에서 빠지는 곳에 두어 다시 설치하면 처음으로 본다.
     */
    fun consumeFirstRun(context: Context): Boolean = try {
        File(context.noBackupFilesDir, FIRST_RUN_MARKER).createNewFile()
    } catch (e: IOException) {
        // 표시를 남기지 못하면 열 때마다 창이 뜨게 되므로 띄우지 않는다
        false
    }
}
