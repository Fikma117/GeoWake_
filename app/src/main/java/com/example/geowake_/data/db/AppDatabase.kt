package com.geowake.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.geowake.data.dao.AlarmDao
import com.geowake.data.dao.LogDao
import com.geowake.data.dao.TemplateDao
import com.geowake.data.entity.AlarmEntity
import com.geowake.data.entity.TemplateEntity
import com.geowake.data.entity.TriggerLogEntity

/**
 * Локальная база GeoWake. Никакой сети, авторизации и экспорта —
 * только файл приложения.
 */
@Database(
    entities = [
        AlarmEntity::class,
        TemplateEntity::class,
        TriggerLogEntity::class
    ],
    version = 4,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun alarmDao(): AlarmDao
    abstract fun templateDao(): TemplateDao
    abstract fun logDao(): LogDao

    companion object {
        private const val DB_NAME = "geowake.db"

        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: build(context).also { instance = it }
            }

        private fun build(context: Context): AppDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                DB_NAME
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .addCallback(SeedCallback)
                .build()
    }
}

/**
 * Версия 2 добавила временные будильники, относительное время,
 * отложенный повтор и дату создания.
 */
private val MIGRATION_1_2 = Migration(1, 2) { db ->
    db.execSQL("ALTER TABLE alarms ADD COLUMN scheduleType TEXT NOT NULL DEFAULT 'GEO'")
    db.execSQL("ALTER TABLE alarms ADD COLUMN timeMode TEXT NOT NULL DEFAULT 'EXACT'")
    db.execSQL("ALTER TABLE alarms ADD COLUMN fixedTimeMinutes INTEGER")
    db.execSQL("ALTER TABLE alarms ADD COLUMN relativeMinutes INTEGER")
    db.execSQL("ALTER TABLE alarms ADD COLUMN triggerAtMillis INTEGER")
    db.execSQL("ALTER TABLE alarms ADD COLUMN snoozeMinutes INTEGER NOT NULL DEFAULT 5")
    db.execSQL("ALTER TABLE alarms ADD COLUMN createdAt INTEGER NOT NULL DEFAULT 0")
}

/**
 * Версия 3: режим предупреждения (по времени/расстоянию) и дистанция.
 */
private val MIGRATION_2_3 = Migration(2, 3) { db ->
    db.execSQL("ALTER TABLE alarms ADD COLUMN reminderMode TEXT NOT NULL DEFAULT 'TIME'")
    db.execSQL("ALTER TABLE alarms ADD COLUMN reminderDistanceMeters INTEGER NOT NULL DEFAULT 500")
}

/**
 * Версия 4: флаг «удалить после срабатывания».
 */
private val MIGRATION_3_4 = Migration(3, 4) { db ->
    db.execSQL("ALTER TABLE alarms ADD COLUMN deleteAfterTrigger INTEGER NOT NULL DEFAULT 0")
}

/**
 * Наполняет базу предустановленными шаблонами при первом создании.
 * Пишем напрямую через SupportSQLiteDatabase: колбэк onCreate уже выполняется
 * на потоке базы, и обращение к DAO здесь было бы реентрантным.
 */
private object SeedCallback : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        super.onCreate(db)
        TemplateSeeder.seed(db)
    }
}
