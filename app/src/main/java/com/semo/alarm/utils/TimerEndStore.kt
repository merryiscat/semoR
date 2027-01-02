package com.semo.alarm.utils

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

/**
 * 실행 중인 타이머가 끝나는 시각.
 *
 * 같은 부팅 안에서는 시계를 바꿔도 어긋나지 않는 [elapsedMillis](SystemClock.elapsedRealtime 기준)를 쓰고,
 * 재부팅으로 그 값이 0부터 다시 시작한 뒤에는 [wallMillis](System.currentTimeMillis 기준)를 쓴다.
 * 어느 쪽을 쓸지는 [bootCount]가 지금과 같은지로 가린다.
 */
data class TimerEnd(
    val elapsedMillis: Long,
    val wallMillis: Long,
    val bootCount: Int,
    val timerName: String = ""
)

/**
 * 지금 시각. [bootCount]는 기기가 부팅한 횟수이고, 알 수 없으면 음수다.
 */
data class TimerClock(
    val elapsedMillis: Long,
    val wallMillis: Long,
    val bootCount: Int
)

/**
 * 실행 중인 타이머의 끝나는 시각을 SharedPreferences에 둔다.
 *
 * 프로세스가 죽거나 기기가 재부팅돼도 남아, 타이머를 이어 돌릴지 끝난 것으로 정리할지 정하는 근거가 된다.
 * 기록이 있다는 것은 그 타이머가 아직 끝나지 않은 채 돌고 있다는 뜻이다. 종료를 처리하는 쪽은 [remove]로 기록을
 * 가져가고, 가져간 쪽만 종료를 처리한다.
 */
class TimerEndStore(context: Context) {

    companion object {
        private const val PREFS_NAME = "timer_ends"
        private const val KEY_END_PREFIX = "end_"
        private const val KEY_NAME_PREFIX = "name_"
        private const val UNKNOWN_BOOT_COUNT = -1

        // 같은 파일을 여러 인스턴스가 다루므로 잠금은 하나만 둔다
        private val lock = Any()
    }

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun now(): TimerClock {
        val bootCount = try {
            Settings.Global.getInt(appContext.contentResolver, Settings.Global.BOOT_COUNT, UNKNOWN_BOOT_COUNT)
        } catch (e: Exception) {
            UNKNOWN_BOOT_COUNT
        }
        return TimerClock(
            elapsedMillis = SystemClock.elapsedRealtime(),
            wallMillis = System.currentTimeMillis(),
            bootCount = bootCount
        )
    }

    fun put(timerId: Int, end: TimerEnd) {
        synchronized(lock) {
            prefs.edit()
                .putString(KEY_END_PREFIX + timerId, "${end.elapsedMillis},${end.wallMillis},${end.bootCount}")
                .putString(KEY_NAME_PREFIX + timerId, end.timerName)
                .apply()
        }
    }

    fun get(timerId: Int): TimerEnd? {
        synchronized(lock) {
            return read(timerId)
        }
    }

    /**
     * 기록을 지우고 지운 것을 돌려준다. 기록이 없었으면 null이다.
     */
    fun remove(timerId: Int): TimerEnd? {
        synchronized(lock) {
            val end = read(timerId)
            if (prefs.contains(KEY_END_PREFIX + timerId) || prefs.contains(KEY_NAME_PREFIX + timerId)) {
                prefs.edit()
                    .remove(KEY_END_PREFIX + timerId)
                    .remove(KEY_NAME_PREFIX + timerId)
                    .apply()
            }
            return end
        }
    }

    /**
     * 기록이 남아 있는 타이머 ID
     */
    fun timerIds(): Set<Int> {
        synchronized(lock) {
            return prefs.all.keys
                .filter { it.startsWith(KEY_END_PREFIX) }
                .mapNotNull { it.removePrefix(KEY_END_PREFIX).toIntOrNull() }
                .toSet()
        }
    }

    private fun read(timerId: Int): TimerEnd? {
        val raw = try {
            prefs.getString(KEY_END_PREFIX + timerId, null)
        } catch (e: ClassCastException) {
            null
        } ?: return null

        val parts = raw.split(",")
        if (parts.size != 3) return null
        val elapsedMillis = parts[0].toLongOrNull() ?: return null
        val wallMillis = parts[1].toLongOrNull() ?: return null
        val bootCount = parts[2].toIntOrNull() ?: return null

        val name = try {
            prefs.getString(KEY_NAME_PREFIX + timerId, null)
        } catch (e: ClassCastException) {
            null
        }
        return TimerEnd(elapsedMillis, wallMillis, bootCount, name.orEmpty())
    }
}
