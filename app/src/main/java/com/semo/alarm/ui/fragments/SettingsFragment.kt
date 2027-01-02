package com.semo.alarm.ui.fragments

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.semo.alarm.R
import com.semo.alarm.databinding.DialogAppInfoBinding
import com.semo.alarm.databinding.FragmentSettingsBinding
import com.semo.alarm.utils.PermissionManager
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class SettingsFragment : Fragment() {
    
    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!
    
    @Inject
    lateinit var sharedPreferences: SharedPreferences
    
    private lateinit var audioManager: AudioManager
    
    companion object {
        private const val CONTACT_MAIL = "merryiscat20@gmail.com"
    }
    
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }
    
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        audioManager = requireContext().getSystemService(Context.AUDIO_SERVICE) as AudioManager
        
        setupUI()
        setupClickListeners()
        loadSettings()
    }
    
    override fun onResume() {
        super.onResume()
        // 외부 설정에서 돌아왔을 때 권한 상태 새로고침
        updatePermissionStatus()
    }
    
    private fun setupUI() {
        binding.textAppVersion.text = appVersion
    }
    
    private fun setupClickListeners() {
        // 앱 정보
        binding.layoutAppInfo.setOnClickListener {
            showAppInfoDialog()
        }

        // 권한 설정
        binding.layoutPermissions.setOnClickListener {
            PermissionDialogFragment.show(parentFragmentManager)
        }

        // 개발자 정보
        binding.layoutDeveloper.setOnClickListener {
            showDeveloperInfo()
        }

        // 라이선스
        binding.layoutLicense.setOnClickListener {
            showLicenseDialog()
        }
    }
    
    private fun loadSettings() {
        // 권한 상태 업데이트
        updatePermissionStatus()
    }
    
    
    private fun updatePermissionStatus() {
        // Android 11 이하에는 물을 권한이 없다
        binding.cardPermissions.visibility =
            if (PermissionManager.supported.isEmpty()) View.GONE else View.VISIBLE

        val allGranted = PermissionManager.missing(requireContext()).isEmpty()
        binding.textPermissionStatus.setText(
            if (allGranted) R.string.permission_granted else R.string.permission_needed
        )
        binding.textPermissionStatus.setTextColor(
            ContextCompat.getColor(requireContext(), if (allGranted) R.color.green else R.color.orange)
        )
    }

    private val appVersion: String
        get() = requireContext().run { packageManager.getPackageInfo(packageName, 0).versionName.orEmpty() }

    private fun showAppInfoDialog() {
        val builder = MaterialAlertDialogBuilder(requireContext())
        val content = DialogAppInfoBinding.inflate(LayoutInflater.from(builder.context))
        content.textInfoVersion.text = appVersion
        content.textInfoContact.text = CONTACT_MAIL

        builder
            .setTitle(R.string.app_info)
            .setView(content.root)
            .setPositiveButton(R.string.btn_ok, null)
            .setNeutralButton(R.string.send_mail) { _, _ -> sendFeedbackEmail() }
            .show()
    }

    private fun sendFeedbackEmail() {
        val emailIntent = Intent(Intent.ACTION_SEND).apply {
            type = "message/rfc822"
            putExtra(Intent.EXTRA_EMAIL, arrayOf(CONTACT_MAIL))
            putExtra(Intent.EXTRA_SUBJECT, "[세모알] 피드백")
            putExtra(Intent.EXTRA_TEXT, "앱 버전: $appVersion\n\n피드백 내용:\n")
        }

        try {
            startActivity(Intent.createChooser(emailIntent, "이메일 앱 선택"))
        } catch (e: Exception) {
            Toast.makeText(requireContext(), "이메일 앱을 찾을 수 없습니다", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showDeveloperInfo() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.developer)
            .setMessage("MerryisCat\n$CONTACT_MAIL\n제작 연도 2024")
            .setPositiveButton(R.string.btn_ok, null)
            .setNeutralButton(R.string.send_mail) { _, _ -> sendFeedbackEmail() }
            .show()
    }
    
    private fun showLicenseDialog() {
        val licenseText = """
            세모알은 다음 오픈소스 라이브러리를 사용합니다:

            • Android Jetpack Components
            • Material Design Components
            • Hilt (의존성 주입)
            • Room Database
            • MPAndroidChart (차트)
            • Kotlin Coroutines

            각 라이브러리는 해당 라이선스를 따릅니다.
            자세한 내용은 Apache License 2.0을 확인하세요.

            글꼴은 Pretendard를 사용합니다:

            • Copyright (c) 2021, Kil Hyung-jin
            • SIL Open Font License 1.1
        """.trimIndent()

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.open_source_license)
            .setMessage(licenseText)
            .setPositiveButton(R.string.btn_ok, null)
            .show()
    }
    
    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
