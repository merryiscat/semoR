package com.semo.alarm.data.database

import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import android.content.Context
import com.semo.alarm.data.dao.AlarmDao
import com.semo.alarm.data.dao.AlarmHistoryDao
import com.semo.alarm.data.dao.TimerTemplateDao
import com.semo.alarm.data.dao.TimerRoundDao
import com.semo.alarm.data.dao.TimerCategoryDao
import com.semo.alarm.data.dao.SleepRecordDao
import com.semo.alarm.data.dao.ReportDao
import com.semo.alarm.data.entities.Alarm
import com.semo.alarm.data.entities.AlarmHistory
import com.semo.alarm.data.entities.TimerTemplate
import com.semo.alarm.data.entities.TimerRound
import com.semo.alarm.data.entities.TimerCategory
import com.semo.alarm.data.entities.SleepRecord
import com.semo.alarm.data.entities.ReportData

@Database(
    entities = [Alarm::class, AlarmHistory::class, TimerTemplate::class, TimerRound::class, TimerCategory::class, SleepRecord::class, ReportData::class],
    version = 12,
    exportSchema = true
)
abstract class AlarmDatabase : RoomDatabase() {
    
    abstract fun alarmDao(): AlarmDao
    abstract fun alarmHistoryDao(): AlarmHistoryDao
    abstract fun timerTemplateDao(): TimerTemplateDao
    abstract fun timerRoundDao(): TimerRoundDao
    abstract fun timerCategoryDao(): TimerCategoryDao
    abstract fun sleepRecordDao(): SleepRecordDao
    abstract fun reportDao(): ReportDao
    
    companion object {
        @Volatile
        private var INSTANCE: AlarmDatabase? = null
        
        /**
         * 스키마를 내보내기 시작한 버전. 이 버전의 스키마가 app/schemas/.../12.json이다.
         * 이보다 앞선 버전(1~11)은 스키마 기록이 없어, 거기서 올라올 때만 데이터를 지우고 새로 만든다.
         */
        private const val FIRST_EXPORTED_VERSION = 12

        private val DESTRUCTIVE_FROM_VERSIONS: IntArray =
            IntArray(FIRST_EXPORTED_VERSION - 1) { it + 1 } // 1..11

        /**
         * 버전 12부터의 마이그레이션. `@Database`의 version을 올릴 때는 반드시 여기에
         * `Migration(이전, 다음)`을 더한다(또는 `@Database(autoMigrations = ...)`).
         * 빠뜨리면 Room이 데이터를 지우지 않고 IllegalStateException을 던진다.
         * 버전을 올리면 app/schemas에 새 <버전>.json이 생기므로 함께 커밋한다.
         */
        private val MIGRATIONS: Array<Migration> = arrayOf()

        fun getDatabase(context: Context): AlarmDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AlarmDatabase::class.java,
                    "alarm_database"
                )
                .addMigrations(*MIGRATIONS)
                .fallbackToDestructiveMigrationFrom(*DESTRUCTIVE_FROM_VERSIONS)
                .build()
                
                INSTANCE = instance
                instance
            }
        }
    }
}