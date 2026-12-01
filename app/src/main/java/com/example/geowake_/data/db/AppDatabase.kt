package com.geowake.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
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
    version = 1,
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
                .addCallback(SeedCallback)
                .build()
    }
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
