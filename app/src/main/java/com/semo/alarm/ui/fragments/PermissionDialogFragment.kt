package com.semo.alarm.ui.fragments

import android.Manifest
import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.semo.alarm.R
import com.semo.alarm.databinding.DialogPermissionsBinding
import com.semo.alarm.databinding.ItemPermissionBinding
import com.semo.alarm.utils.AppPermission
import com.semo.alarm.utils.PermissionManager

/**
 * 권한을 보여 주고 요청하는 유일한 창. 이 Android 버전에 있는 권한을 한 줄씩 보여 준다.
 */
class PermissionDialogFragment : DialogFragment() {

    companion object {
        private const val TAG = "permissions"
        private const val STATE_RATIONALE_BEFORE_REQUEST = "rationale_before_request"

        /** 이미 떠 있으면 또 띄우지 않는다. */
        fun show(fragmentManager: FragmentManager) {
            if (fragmentManager.isStateSaved || fragmentManager.findFragmentByTag(TAG) != null) return
            PermissionDialogFragment().showNow(fragmentManager, TAG)
        }
    }

    private val rows = mutableMapOf<AppPermission, ItemPermissionBinding>()

    // 앞선 요청이 끝나기 전에 또 요청하면 시스템이 곧바로 거부로 답한다
    private var isRequestingNotification = false
    private var rationaleBeforeRequest = false

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        isRequestingNotification = false
        // 한 번 거부하면 요청 뒤에, 두 번째로 거부하면 요청 앞에 true다. 앞뒤 모두 false면 시스템이 묻지 않고 거부한 것이다.
        // 처음 묻는 창을 고르지 않고 닫은 경우도 이 값만으로는 구분되지 않아 같은 길로 간다.
        if (!isGranted && !rationaleBeforeRequest && !shouldShowNotificationRationale()) {
            openAppSettings()
        }
        refreshRows()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rationaleBeforeRequest = savedInstanceState?.getBoolean(STATE_RATIONALE_BEFORE_REQUEST) ?: false
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_RATIONALE_BEFORE_REQUEST, rationaleBeforeRequest)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val builder = MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_SemoR_PermissionDialog)
        val inflater = LayoutInflater.from(builder.context)
        val content = DialogPermissionsBinding.inflate(inflater)

        rows.clear()
        PermissionManager.supported.forEach { permission ->
            val row = ItemPermissionBinding.inflate(inflater, content.permissionRows, true)
            val name = getString(permission.nameRes)
            row.textPermissionName.text = name
            row.buttonAllow.contentDescription = getString(R.string.permission_allow_description, name)
            row.buttonAllow.setOnClickListener { request(permission) }
            rows[permission] = row
        }

        return builder
            .setTitle(R.string.permission_settings)
            .setView(content.root)
            .setPositiveButton(R.string.btn_close, null)
            .create()
    }

    override fun onResume() {
        super.onResume()
        isRequestingNotification = false
        refreshRows()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        rows.clear()
    }

    private fun refreshRows() {
        val context = context ?: return
        rows.forEach { (permission, row) ->
            val isGranted = PermissionManager.isGranted(context, permission)
            row.textPermissionStatus.setText(
                if (isGranted) R.string.permission_granted else R.string.permission_needed
            )
            row.textPermissionStatus.setTextColor(
                ContextCompat.getColor(context, if (isGranted) R.color.green else R.color.orange)
            )
            row.buttonAllow.visibility = if (isGranted) View.INVISIBLE else View.VISIBLE
        }
    }

    private fun request(permission: AppPermission) {
        when (permission) {
            AppPermission.NOTIFICATION -> requestNotification()
            AppPermission.EXACT_ALARM ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    openPermissionSettings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                }
            AppPermission.FULL_SCREEN ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    openPermissionSettings(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
                }
        }
    }

    private fun requestNotification() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || isRequestingNotification) return
        isRequestingNotification = true
        rationaleBeforeRequest = shouldShowNotificationRationale()
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun shouldShowNotificationRationale(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)

    /** 그 권한의 설정 화면이 없는 기기에서는 앱 설정 화면을 연다. */
    private fun openPermissionSettings(action: String) {
        if (!openSettings(action)) openAppSettings()
    }

    private fun openAppSettings() {
        if (!openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)) {
            Toast.makeText(requireContext(), R.string.msg_settings_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openSettings(action: String): Boolean = try {
        startActivity(Intent(action, Uri.parse("package:${requireContext().packageName}")))
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
}
