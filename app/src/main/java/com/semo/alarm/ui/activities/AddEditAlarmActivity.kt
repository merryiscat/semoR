package com.semo.alarm.ui.activities

import android.content.res.ColorStateList
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.semo.alarm.R
import com.semo.alarm.data.entities.Alarm
import com.semo.alarm.databinding.ActivityAddEditAlarmBinding
import com.semo.alarm.ui.viewmodels.AlarmViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@AndroidEntryPoint
class AddEditAlarmActivity : AppCompatActivity() {
    
    private lateinit var binding: ActivityAddEditAlarmBinding
    private val viewModel: AlarmViewModel by viewModels()
    
    private var alarmId: Int = -1
    private var testMediaPlayer: MediaPlayer? = null
    private var isEditMode: Boolean = false
    private var currentAlarm: Alarm? = null
    
    private val dayChips by lazy {
        mapOf(
            "mon" to binding.chipMon,
            "tue" to binding.chipTue,
            "wed" to binding.chipWed,
            "thu" to binding.chipThu,
            "fri" to binding.chipFri,
            "sat" to binding.chipSat,
            "sun" to binding.chipSun
        )
    }
    
    private val repeatChips by lazy {
        listOf(binding.chipOnce, binding.chipTwice, binding.chipThrice)
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        binding = ActivityAddEditAlarmBinding.inflate(layoutInflater)
        setContentView(binding.root)
        fitContentInsideSystemBars()
        
        setupToolbar()
        setupViews()
        checkEditMode()
    }
    
    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        
        binding.toolbar.setNavigationOnClickListener {
            finish()
        }
    }
    
    private fun setupViews() {
        // Custom NumberPicker TimePicker 설정
        setupCustomTimePicker()
        
        binding.buttonSave.setOnClickListener {
            saveAlarm()
        }
        
        binding.buttonCancel.setOnClickListener {
            finish()
        }
        
        // 반복 옵션 설정
        setupRepeatOptions()
        
        // 전체 선택/해제 버튼
        binding.btnSelectAll.setOnClickListener {
            selectAllDays()
        }
        
        binding.btnDeselectAll.setOnClickListener {
            deselectAllDays()
        }
        
        // 소리 & 진동 설정
        setupSoundAndVibrationSettings()
    }
    
    private fun setupCustomTimePicker() {
        // AM/PM NumberPicker 설정
        binding.amPmPicker.apply {
            minValue = 0
            maxValue = 1
            displayedValues = arrayOf("오전", "오후")
            wrapSelectorWheel = false
        }
        
        // 시간 NumberPicker 설정 (1-12)
        binding.hourPicker.apply {
            minValue = 1
            maxValue = 12
            wrapSelectorWheel = true
            
            // 12→1 또는 1→12 변경 시 AM/PM 자동 전환
            setOnValueChangedListener { _, oldVal, newVal ->
                when {
                    oldVal == 12 && newVal == 1 -> {
                        // 12 → 1: AM/PM 전환
                        binding.amPmPicker.value = if (binding.amPmPicker.value == 0) 1 else 0
                    }
                    oldVal == 1 && newVal == 12 -> {
                        // 1 → 12: AM/PM 전환  
                        binding.amPmPicker.value = if (binding.amPmPicker.value == 0) 1 else 0
                    }
                }
            }
        }
        
        // 분 NumberPicker 설정 (0-59)
        binding.minutePicker.apply {
            minValue = 0
            maxValue = 59
            wrapSelectorWheel = true
            // 2자리 표시를 위한 formatter
            setFormatter { value -> String.format("%02d", value) }
            
            // 59→00 또는 00→59 변경 시 시간 증감
            setOnValueChangedListener { _, oldVal, newVal ->
                when {
                    oldVal == 59 && newVal == 0 -> {
                        // 59분 → 00분: 시간 +1
                        incrementHour()
                    }
                    oldVal == 0 && newVal == 59 -> {
                        // 00분 → 59분: 시간 -1
                        decrementHour()
                    }
                }
            }
        }
    }
    
    private fun incrementHour() {
        val currentHour = binding.hourPicker.value
        if (currentHour == 12) {
            binding.hourPicker.value = 1
            // 12 → 1이므로 AM/PM 전환
            binding.amPmPicker.value = if (binding.amPmPicker.value == 0) 1 else 0
        } else {
            binding.hourPicker.value = currentHour + 1
        }
    }
    
    private fun decrementHour() {
        val currentHour = binding.hourPicker.value
        if (currentHour == 1) {
            binding.hourPicker.value = 12
            // 1 → 12이므로 AM/PM 전환
            binding.amPmPicker.value = if (binding.amPmPicker.value == 0) 1 else 0
        } else {
            binding.hourPicker.value = currentHour - 1
        }
    }
    
    private fun checkEditMode() {
        val alarm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra("alarm", Alarm::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra("alarm")
        }
        
        alarmId = intent.getIntExtra("alarm_id", -1)
        
        if (alarm != null && alarmId != -1) {
            isEditMode = true
            currentAlarm = alarm
            binding.toolbar.title = getString(R.string.alarm_edit_title)
            populateFields(alarm)
        } else {
            binding.toolbar.title = getString(R.string.alarm_add)
            // 새 알람일 때 기본 이름 설정
            setDefaultAlarmName()
        }
    }
    
    private fun setupRepeatOptions() {
        // 반복 옵션 Chip들을 그룹처럼 동작하도록 설정
        repeatChips.forEach { chip ->
            chip.setOnCheckedChangeListener { _, isChecked ->
                if (isChecked) {
                    repeatChips.filter { it != chip }.forEach { it.isChecked = false }
                    
                    // 2회, 3회 반복은 요일을 그대로 둔다
                    if (chip == binding.chipOnce) {
                        dayChips.values.forEach { it.isChecked = false }
                    }
                } else {
                    selectOnceIfNothingSelected()
                }
            }
        }
        
        // 요일을 고르면 한 번만 옵션을 해제한다
        dayChips.values.forEach { chip ->
            chip.setOnCheckedChangeListener { _, isChecked ->
                if (isChecked) {
                    binding.chipOnce.isChecked = false
                }
                // 모든 요일이 해제되면 한 번만 자동 선택
                if (dayChips.values.none { it.isChecked }) {
                    binding.chipOnce.isChecked = true
                }
            }
        }
    }
    
    /** 아무것도 고르지 않은 알람은 한 번만 울리는 알람으로 저장된다. 화면에도 그렇게 보인다. */
    private fun selectOnceIfNothingSelected() {
        if (repeatChips.none { it.isChecked } && dayChips.values.none { it.isChecked }) {
            binding.chipOnce.isChecked = true
        }
    }
    
    private fun selectAllDays() {
        dayChips.values.forEach { it.isChecked = true }
    }
    
    private fun deselectAllDays() {
        dayChips.values.forEach { it.isChecked = false }
        binding.chipOnce.isChecked = true
    }
    
    private fun setDefaultAlarmName() {
        lifecycleScope.launch {
            try {
                val alarmCount = viewModel.getAlarmCount()
                val defaultName = "알람${alarmCount + 1}"
                binding.editTextAlarmLabel.setText(defaultName)
            } catch (e: Exception) {
                binding.editTextAlarmLabel.setText("알람1")
            }
        }
    }
    
    private fun populateFields(alarm: Alarm) {
        val (hour, minute) = alarm.getTimeAsHourMinute()
        
        // 24시간 형식을 12시간 형식으로 변환
        val (hour12, amPm) = convertTo12HourFormat(hour, minute)
        
        binding.amPmPicker.value = amPm
        binding.hourPicker.value = hour12
        binding.minutePicker.value = minute
        
        binding.editTextAlarmLabel.setText(alarm.label)
        
        // 반복 설정 복원
        when (alarm.days) {
            "once" -> binding.chipOnce.isChecked = true
            "twice" -> binding.chipTwice.isChecked = true
            "thrice" -> binding.chipThrice.isChecked = true
            else -> {
                // 요일별 반복
                val selectedDays = alarm.getDaysAsList()
                dayChips.forEach { (day, chip) -> chip.isChecked = selectedDays.contains(day) }
            }
        }
        
        // 소리 & 진동 설정 복원. 슬라이더는 범위를 벗어난 값이나 1% 단위가 아닌 값을 받으면 예외를 낸다
        binding.sliderVolume.value = (alarm.volume * 100).roundToInt().coerceIn(0, 100).toFloat()
        
        binding.buttonSelectSound.text = if (alarm.soundUri.isEmpty()) "기본 알람음" else alarm.soundUri
        binding.switchVibrationMode.isChecked = alarm.silentMode
    }
    
    private val volumePercent: Int
        get() = binding.sliderVolume.value.roundToInt()
    
    private fun setupSoundAndVibrationSettings() {
        setupVolumeTestButton()
        
        binding.sliderVolume.setLabelFormatter { getString(R.string.alarm_volume_percent, it.roundToInt()) }
        binding.sliderVolume.addOnChangeListener { _, _, fromUser ->
            showVolume()
            
            // 볼륨이 0%가 되면 자동으로 진동 모드 활성화
            if (fromUser && volumePercent == 0) {
                binding.switchVibrationMode.isChecked = true
            }
        }
        showVolume()
        
        // 알람음 선택 버튼
        binding.buttonSelectSound.setOnClickListener {
            showSoundSelectionDialog()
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
    
    private fun setupVolumeTestButton() {
        binding.buttonTestVolume.setOnClickListener {
            val currentVolume = volumePercent / 100.0f
            val currentSoundUri = if (binding.buttonSelectSound.text == "기본 알람음") "" else binding.buttonSelectSound.text.toString()
            
            Log.d("VolumeTest", "Testing volume: $currentVolume")
            
            // 볼륨이 0%여도 테스트 가능 (진동 + 무음 테스트)
            if (currentVolume > 0) {
                testAlarmSound(currentVolume, currentSoundUri)
            } else {
                Toast.makeText(this, "볼륨 0% - 진동만 테스트됩니다", Toast.LENGTH_SHORT).show()
                // TODO: 진동 테스트 추가 가능
            }
        }
    }
    
    private fun testAlarmSound(volume: Float, soundUri: String) {
        try {
            // 기존 테스트 MediaPlayer 정리
            testMediaPlayer?.let { player ->
                if (player.isPlaying) {
                    player.stop()
                }
                player.release()
            }
            
            // 사운드 URI 설정
            val uri = if (soundUri.isNotEmpty()) {
                android.net.Uri.parse(soundUri)
            } else {
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            }
            
            // 새로운 MediaPlayer 생성
            testMediaPlayer = MediaPlayer().apply {
                setDataSource(this@AddEditAlarmActivity, uri)
                
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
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
                
                isLooping = false // 테스트는 한 번만 재생
                prepare()
                setVolume(volume, volume) // 사용자 설정 볼륨 적용
                start()
                
                Log.d("VolumeTest", "🔊 Volume test started with volume: $volume (${(volume * 100).toInt()}%)")
                
                // 3초 후 자동 중지
                setOnCompletionListener { mp ->
                    mp.release()
                    testMediaPlayer = null
                    Log.d("VolumeTest", "🔇 Volume test completed")
                }
            }
            
            Toast.makeText(this, "볼륨 테스트: ${(volume * 100).toInt()}%", Toast.LENGTH_SHORT).show()
            
        } catch (e: Exception) {
            Log.e("VolumeTest", "Failed to test alarm sound", e)
            Toast.makeText(this, "알람음 테스트 실패: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
    
    private fun showSoundSelectionDialog() {
        val soundOptions = arrayOf("기본 알람음", "벨소리 1", "벨소리 2", "자연 소리", "음악 파일에서 선택")
        val selected = soundOptions.indexOf(binding.buttonSelectSound.text.toString())
        
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.alarm_sound_choice)
            .setSingleChoiceItems(soundOptions, selected) { dialog, which ->
                binding.buttonSelectSound.text = soundOptions[which]
                dialog.dismiss()
            }
            .show()
    }

    private fun saveAlarm() {
        // 12시간 형식을 24시간 형식으로 변환
        val hour12 = binding.hourPicker.value
        val minute = binding.minutePicker.value
        val isAM = binding.amPmPicker.value == 0
        
        val hour24 = convertTo24HourFormat(hour12, isAM)
        
        val time = String.format("%02d:%02d", hour24, minute)
        
        // 알람명 처리: 입력된 값을 그대로 사용 (기본값이 이미 설정되어 있음)
        val label = binding.editTextAlarmLabel.text.toString().trim().ifEmpty { "알람" }
        
        // 반복 옵션 및 요일 처리
        val daysString = when {
            binding.chipOnce.isChecked -> "once"
            binding.chipTwice.isChecked -> "twice"
            binding.chipThrice.isChecked -> "thrice"
            else -> {
                val selectedDays = dayChips.filter { it.value.isChecked }.keys.toList()
                if (selectedDays.isEmpty()) "once" else selectedDays.joinToString(",")
            }
        }
        
        // 소리 & 진동 설정값 가져오기
        val volume = volumePercent / 100.0f
        val soundUri = if (binding.buttonSelectSound.text == "기본 알람음") "" else binding.buttonSelectSound.text.toString()
        val vibrationEnabled = binding.switchVibrationMode.isChecked || volume == 0.0f // 진동 스위치 ON이거나 볼륨이 0%면 진동 활성화
        val silentMode = binding.switchVibrationMode.isChecked
        
        val alarm = if (isEditMode && currentAlarm != null) {
            currentAlarm!!.copy(
                time = time,
                label = label,
                days = daysString,
                volume = volume,
                soundUri = soundUri,
                vibrationEnabled = vibrationEnabled,
                silentMode = silentMode,
                updatedAt = System.currentTimeMillis()
            )
        } else {
            Alarm(
                time = time,
                label = label,
                days = daysString,
                volume = volume,
                soundUri = soundUri,
                vibrationEnabled = vibrationEnabled,
                silentMode = silentMode
            )
        }
        
        if (isEditMode) {
            viewModel.updateAlarm(alarm)
        } else {
            viewModel.insertAlarm(alarm)
        }
        
        Toast.makeText(this, getString(R.string.msg_alarm_saved), Toast.LENGTH_SHORT).show()
        finish()
    }
    
    /**
     * 24시간 형식을 12시간 형식으로 변환
     * @return Pair<시간(1-12), AM/PM(0=AM, 1=PM)>
     */
    private fun convertTo12HourFormat(hour24: Int, minute: Int): Pair<Int, Int> {
        return when {
            hour24 == 0 -> Pair(12, 0) // 00:xx -> 12:xx AM
            hour24 < 12 -> Pair(hour24, 0) // 01:xx~11:xx -> 1:xx~11:xx AM
            hour24 == 12 -> Pair(12, 1) // 12:xx -> 12:xx PM
            else -> Pair(hour24 - 12, 1) // 13:xx~23:xx -> 1:xx~11:xx PM
        }
    }
    
    /**
     * 12시간 형식을 24시간 형식으로 변환
     */
    private fun convertTo24HourFormat(hour12: Int, isAM: Boolean): Int {
        return when {
            isAM && hour12 == 12 -> 0 // 12 AM -> 00
            isAM -> hour12 // 1~11 AM -> 1~11
            !isAM && hour12 == 12 -> 12 // 12 PM -> 12
            else -> hour12 + 12 // 1~11 PM -> 13~23
        }
    }
    
    override fun onDestroy() {
        super.onDestroy()
        // 테스트 MediaPlayer 정리
        testMediaPlayer?.let { player ->
            try {
                if (player.isPlaying) {
                    player.stop()
                }
                player.release()
            } catch (e: Exception) {
                Log.e("AddEditAlarmActivity", "Error releasing test MediaPlayer", e)
            }
        }
        testMediaPlayer = null
    }
}