package com.semo.alarm.ui.activities

import android.content.res.ColorStateList
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.semo.alarm.R
import com.semo.alarm.databinding.ActivityAddEditTimerBinding
import com.semo.alarm.data.entities.TimerCategory
import com.semo.alarm.data.entities.TimerTemplate
import com.semo.alarm.data.entities.TimerRound
import com.semo.alarm.data.enums.TimerType
import com.semo.alarm.ui.viewmodels.CustomTimerViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@AndroidEntryPoint
class AddEditTimerActivity : AppCompatActivity() {
    
    companion object {
        private const val TAG = "AddEditTimerActivity"
    }
    
    private lateinit var binding: ActivityAddEditTimerBinding
    private val viewModel: CustomTimerViewModel by viewModels()
    
    private var category: TimerCategory? = null
    private var categoryId: Int = -1
    private var templateId: Int = -1
    private var isEditMode = false
    private var currentTemplate: TimerTemplate? = null
    
    // 소리 & 진동 설정
    private var selectedSoundUri: String = ""
    private var currentVolume: Float = 0.7f
    private var isVibrationEnabled: Boolean = false
    private var testMediaPlayer: MediaPlayer? = null
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAddEditTimerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        fitContentInsideSystemBars()
        
        // Intent에서 데이터 받기
        category = intent.getParcelableExtra("category")
        categoryId = intent.getIntExtra("categoryId", -1)
        templateId = intent.getIntExtra("templateId", -1)
        currentTemplate = intent.getParcelableExtra("template")

        // 편집 모드 판단: templateId가 있거나 currentTemplate이 전달된 경우
        isEditMode = templateId != -1 || currentTemplate != null

        // currentTemplate이 있으면 templateId 설정
        if (currentTemplate != null && templateId == -1) {
            templateId = currentTemplate!!.id
        }
        
        // category가 있으면 categoryId 설정, 없으면 categoryId를 직접 사용
        if (category != null) {
            categoryId = category!!.id
        }
        
        Log.d(TAG, "AddEditTimerActivity - Category: ${category?.name}, CategoryId: $categoryId, TemplateId: $templateId, EditMode: $isEditMode")
        
        setupUI()
        setupTimePickers()
        setupSoundAndVibrationSettings()
        setupButtons()
        
        if (isEditMode) {
            loadExistingTemplate()
        } else {
            setupNewTimer()
        }
    }
    
    private fun setupUI() {
        binding.toolbar.setNavigationOnClickListener { finish() }
        
        binding.toolbar.title = if (isEditMode) {
            getString(R.string.timer_edit_title)
        } else {
            category?.let { getString(R.string.timer_add_in_category, it.name) } ?: getString(R.string.timer_add)
        }
    }
    
    private fun setupTimePickers() {
        // 시간 NumberPicker (0-23)
        binding.hourPicker.apply {
            minValue = 0
            maxValue = 23
            value = 0
        }
        
        // 분 NumberPicker (0-59) 
        binding.minutePicker.apply {
            minValue = 0
            maxValue = 59
            value = 0 // 기본값 0분
            setOnValueChangedListener { _, oldVal, newVal -> 
                handleMinuteChange(oldVal, newVal)
            }
        }
        
        // 초 NumberPicker (0-59)
        binding.secondPicker.apply {
            minValue = 0
            maxValue = 59
            value = 0
            setOnValueChangedListener { _, oldVal, newVal -> 
                handleSecondChange(oldVal, newVal)
            }
        }
    }
    
    private fun setupButtons() {
        // 저장 버튼
        binding.btnSaveTimer.setOnClickListener {
            saveTimer()
        }

        binding.btnCancel.setOnClickListener {
            finish()
        }

        // 빠른 시간 추가 버튼들 (누적 방식)
        binding.btnSet1Min.setOnClickListener { addQuickTime(0, 1, 0) } // +1분
        binding.btnSet5Min.setOnClickListener { addQuickTime(0, 5, 0) } // +5분
        binding.btnSet10Min.setOnClickListener { addQuickTime(0, 10, 0) } // +10분
        binding.btnSet15Min.setOnClickListener { addQuickTime(0, 15, 0) } // +15분
        binding.btnSet30Min.setOnClickListener { addQuickTime(0, 30, 0) } // +30분
        binding.btnSet1Hour.setOnClickListener { addQuickTime(1, 0, 0) } // +1시간
    }

 /**
   * 빠른 시간 추가 (누적 방식)
   * Accumulates time instead of replacing it
   */
  private fun addQuickTime(hoursToAdd: Int, minutesToAdd: Int, secondsToAdd: Int) {
      // 1️⃣ 현재 값 읽기
      val currentHours = binding.hourPicker.value
      val currentMinutes = binding.minutePicker.value
      val currentSeconds = binding.secondPicker.value

      // 2️⃣ 추가할 시간 더하기
      var newSeconds = currentSeconds + secondsToAdd
      var newMinutes = currentMinutes + minutesToAdd
      var newHours = currentHours + hoursToAdd

      // 3️⃣ Overflow 처리 (초→분→시간)
      if (newSeconds >= 60) {
          newMinutes += newSeconds / 60
          newSeconds %= 60
      }

      if (newMinutes >= 60) {
          newHours += newMinutes / 60
          newMinutes %= 60
      }

      // 4️⃣ 최대값 제한 (23시간 59분 59초)
      if (newHours > 23) {
          newHours = 23
          newMinutes = 59
          newSeconds = 59
      }

      // 5️⃣ NumberPicker 업데이트
      binding.hourPicker.value = newHours
      binding.minutePicker.value = newMinutes
      binding.secondPicker.value = newSeconds
  }
    
    private val volumePercent: Int
        get() = binding.sliderVolume.value.roundToInt()
    
    private fun setupSoundAndVibrationSettings() {
        binding.buttonTestVolume.setOnClickListener { testVolume() }
        binding.buttonSelectSound.setOnClickListener { showSoundSelectionDialog() }
        
        binding.sliderVolume.setLabelFormatter { getString(R.string.alarm_volume_percent, it.roundToInt()) }
        binding.sliderVolume.addOnChangeListener { _, _, fromUser ->
            currentVolume = volumePercent / 100f
            showVolume()
            
            // 볼륨이 0%가 되면 자동으로 진동을 켠다. 볼륨을 올려도 진동은 스스로 꺼지지 않는다
            if (fromUser && volumePercent == 0) {
                binding.switchVibrationMode.isChecked = true
            }
        }
        showVolume()
        
        binding.switchVibrationMode.setOnCheckedChangeListener { _, isChecked ->
            isVibrationEnabled = isChecked
            
            // 소리도 진동도 없는 타이머가 되지 않게 한다
            if (!isChecked && volumePercent == 0) {
                binding.sliderVolume.value = 1f
            }
        }
    }
    
    /** 0%는 소리 없이 진동만 하는 꺼진 상태라 손잡이도 회색이다. */
    private fun showVolume() {
        val isSilent = volumePercent == 0
        binding.textViewVolumePercent.text = if (isSilent) {
            getString(R.string.alarm_volume_vibrate_only)
        } else {
            getString(R.string.alarm_volume_percent, volumePercent)
        }
        binding.sliderVolume.thumbTintList = ColorStateList.valueOf(
            ContextCompat.getColor(this, if (isSilent) R.color.deep_gray else R.color.neon_blue)
        )
    }
    
    /** 이름과 저장되는 주소. 빈 주소는 기본 알람음이다. */
    private val soundChoices by lazy {
        listOf(
            "기본 알람음" to "",
            "기본 벨소리" to RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE).toString(),
            "알림음" to RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION).toString()
        )
    }
    
    private fun selectSound(uri: String) {
        selectedSoundUri = uri
        binding.buttonSelectSound.text = soundChoices.firstOrNull { it.second == uri }?.first ?: uri
    }
    
    private fun showSoundSelectionDialog() {
        val names = soundChoices.map { it.first } + "음악 파일 선택"
        
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.alarm_sound_choice)
            .setSingleChoiceItems(
                names.toTypedArray(),
                soundChoices.indexOfFirst { it.second == selectedSoundUri }
            ) { dialog, which ->
                val choice = soundChoices.getOrNull(which)
                if (choice != null) {
                    selectSound(choice.second)
                } else {
                    // 파일 선택 (나중에 구현)
                    Toast.makeText(this, "음악 파일 선택 기능은 추후 지원될 예정입니다", Toast.LENGTH_SHORT).show()
                }
                dialog.dismiss()
            }
            .show()
    }
    
    private fun testVolume() {
        try {
            // 기존 테스트 재생 중지
            testMediaPlayer?.release()
            
            val soundUri = if (selectedSoundUri.isNotEmpty()) {
                Uri.parse(selectedSoundUri)
            } else {
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            }
            
            testMediaPlayer = MediaPlayer().apply {
                setDataSource(this@AddEditTimerActivity, soundUri)
                
                // 오디오 속성 설정
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                } else {
                    @Suppress("DEPRECATION")
                    setAudioStreamType(android.media.AudioManager.STREAM_ALARM)
                }
                
                isLooping = false
                prepare()
                setVolume(currentVolume, currentVolume)
                start()
                
                setOnCompletionListener { mp ->
                    mp.release()
                    testMediaPlayer = null
                }
            }
            
            Log.d(TAG, "🔊 Testing volume: ${(currentVolume * 100).toInt()}%")
            
        } catch (e: Exception) {
            Log.e(TAG, "Failed to test volume", e)
            Toast.makeText(this, "알람음 테스트 중 오류가 발생했습니다", Toast.LENGTH_SHORT).show()
        }
    }
    
    private fun setupNewTimer() {
        // 자동 타이머 이름 생성
        lifecycleScope.launch {
            val autoName = viewModel.generateAutoTimerName(if (categoryId == -1) null else categoryId)
            binding.editTextTimerName.setText(autoName)

            Log.d(TAG, "Auto-generated timer name: $autoName (categoryId: $categoryId)")
        }
    }
    
    private fun loadExistingTemplate() {
        currentTemplate?.let { template ->
            Log.d(TAG, "Loading existing template: ${template.name}")
            
            // 타이머 이름 설정
            binding.editTextTimerName.setText(template.name)
            
            // TimerTemplate의 totalDuration을 사용하여 시간 설정
            val totalSeconds = template.totalDuration
            val hours = totalSeconds / 3600
            val minutes = (totalSeconds % 3600) / 60
            val seconds = totalSeconds % 60
            
            // 시간 설정
            binding.hourPicker.value = hours
            binding.minutePicker.value = minutes
            binding.secondPicker.value = seconds
            
            Log.d(TAG, "Loaded time: ${hours}h ${minutes}m ${seconds}s (total: ${totalSeconds}s)")
            
            // 소리 설정
            selectSound(template.soundUri)
            // 슬라이더는 범위를 벗어난 값이나 1% 단위가 아닌 값을 받으면 예외를 낸다
            binding.sliderVolume.value = (template.volume * 100).roundToInt().coerceIn(0, 100).toFloat()
            binding.switchVibrationMode.isChecked = template.vibrationEnabled
            
            Log.d(TAG, "Template loaded successfully: name=${template.name}, volume=${currentVolume}, vibration=${isVibrationEnabled}")
        } ?: run {
            Log.w(TAG, "No template data found in intent")
            Toast.makeText(this, "편집할 타이머 데이터를 찾을 수 없습니다", Toast.LENGTH_SHORT).show()
        }
    }
    
    /**
     * 분 변경 핸들러: 59→00 시 시간 +1, 00→59 시 시간 -1
     */
    private fun handleMinuteChange(oldValue: Int, newValue: Int) {
        when {
            // 분: 59 → 00 (증가): 시간 +1
            oldValue == 59 && newValue == 0 -> {
                val currentHour = binding.hourPicker.value
                if (currentHour < 23) {
                    binding.hourPicker.value = currentHour + 1
                    Log.d(TAG, "분 59→00: 시간 ${currentHour} → ${currentHour + 1}")
                }
            }
            // 분: 00 → 59 (감소): 시간 -1  
            oldValue == 0 && newValue == 59 -> {
                val currentHour = binding.hourPicker.value
                if (currentHour > 0) {
                    binding.hourPicker.value = currentHour - 1
                    Log.d(TAG, "분 00→59: 시간 ${currentHour} → ${currentHour - 1}")
                }
            }
        }
    }
    
    /**
     * 초 변경 핸들러: 59→00 시 분 +1, 00→59 시 분 -1
     */
    private fun handleSecondChange(oldValue: Int, newValue: Int) {
        when {
            // 초: 59 → 00 (증가): 분 +1
            oldValue == 59 && newValue == 0 -> {
                val currentMinute = binding.minutePicker.value
                if (currentMinute < 59) {
                    binding.minutePicker.value = currentMinute + 1
                    Log.d(TAG, "초 59→00: 분 ${currentMinute} → ${currentMinute + 1}")
                } else {
                    // 분이 59일 때 시간도 증가 (연쇄 효과)
                    binding.minutePicker.value = 0
                    val currentHour = binding.hourPicker.value
                    if (currentHour < 23) {
                        binding.hourPicker.value = currentHour + 1
                        Log.d(TAG, "초 59→00 + 분 59→00: 시간 ${currentHour} → ${currentHour + 1}")
                    }
                }
            }
            // 초: 00 → 59 (감소): 분 -1
            oldValue == 0 && newValue == 59 -> {
                val currentMinute = binding.minutePicker.value
                if (currentMinute > 0) {
                    binding.minutePicker.value = currentMinute - 1
                    Log.d(TAG, "초 00→59: 분 ${currentMinute} → ${currentMinute - 1}")
                } else {
                    // 분이 0일 때 시간도 감소 (연쇄 효과)
                    binding.minutePicker.value = 59
                    val currentHour = binding.hourPicker.value
                    if (currentHour > 0) {
                        binding.hourPicker.value = currentHour - 1
                        Log.d(TAG, "초 00→59 + 분 00→59: 시간 ${currentHour} → ${currentHour - 1}")
                    }
                }
            }
        }
    }
    
    private fun saveTimer() {
        val name = binding.editTextTimerName.text.toString().trim()
        
        if (name.isEmpty()) {
            Toast.makeText(this, "타이머 이름을 입력해주세요", Toast.LENGTH_SHORT).show()
            return
        }
        
        val hours = binding.hourPicker.value
        val minutes = binding.minutePicker.value
        val seconds = binding.secondPicker.value
        val totalDuration = hours * 3600 + minutes * 60 + seconds
        
        if (totalDuration == 0) {
            Toast.makeText(this, "시간을 설정해주세요", Toast.LENGTH_SHORT).show()
            return
        }

        // categoryId == -1 means independent timer (null categoryId)
        
        // 단순 타이머 템플릿 생성 (소리 & 진동 설정 포함)
        val template = TimerTemplate(
            categoryId = if (categoryId == -1) null else categoryId,
            name = name,
            description = "", // 설명 제거
            totalDuration = totalDuration,
            timerType = TimerType.SIMPLE.name, // 단순 타이머만 지원
            isDefault = false,
            createdBy = "user",
            // 소리 & 진동 설정 추가
            soundUri = selectedSoundUri,
            volume = currentVolume,
            vibrationEnabled = isVibrationEnabled
        )
        
        // 하나의 라운드만 생성 (단순 타이머)
        val timerRound = TimerRound(
            templateId = 0,
            roundIndex = 0,
            name = name,
            duration = totalDuration,
            color = "#3B82F6"
        )
        
        Log.d(TAG, "Saving timer: $name, Duration: $totalDuration seconds, EditMode: $isEditMode")
        
        if (isEditMode && currentTemplate != null) {
            // 편집 모드: 기존 타이머 업데이트
            val updatedTemplate = currentTemplate!!.copy(
                name = name,
                totalDuration = totalDuration,
                soundUri = selectedSoundUri,
                volume = currentVolume,
                vibrationEnabled = isVibrationEnabled,
                updatedAt = System.currentTimeMillis()
            )
            
            // 새로운 라운드 생성 (단순 타이머이므로 1개 라운드)
            val updatedRound = TimerRound(
                templateId = updatedTemplate.id,
                roundIndex = 0,
                name = name,
                duration = totalDuration,
                color = "#3B82F6"
            )
            
            // TODO: updateTimerTemplate 메서드가 ViewModel에 있는지 확인 필요
            // 임시로 기존 방식 사용
            viewModel.insertTimerTemplate(updatedTemplate, listOf(updatedRound))
            
            Log.d(TAG, "Updating existing timer: ${updatedTemplate.name}")
            Toast.makeText(this, "타이머가 수정되었습니다: $name", Toast.LENGTH_SHORT).show()
        } else {
            // 새로 만들기 모드: 새 타이머 생성
            viewModel.insertTimerTemplate(template, listOf(timerRound))
            
            Log.d(TAG, "Creating new timer: ${template.name}")
            Toast.makeText(this, "타이머가 생성되었습니다: $name", Toast.LENGTH_SHORT).show()
        }
        
        // 저장 결과 관찰 (일회성)
        viewModel.loading.observe(this) { isLoading ->
            if (!isLoading) {
                // 로딩이 끝나면 성공/실패 확인
                viewModel.error.observe(this) { errorMessage ->
                    if (errorMessage != null) {
                        Toast.makeText(this, errorMessage, Toast.LENGTH_LONG).show()
                    } else {
                        finish()
                    }
                }
            }
        }
    }
    
    override fun onDestroy() {
        super.onDestroy()
        // MediaPlayer 정리
        testMediaPlayer?.release()
        testMediaPlayer = null
    }
}
