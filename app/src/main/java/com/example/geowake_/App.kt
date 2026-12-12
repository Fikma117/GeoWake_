package com.example.geowake_

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import com.example.geowake_.alarm.AlarmNotifier
import com.example.geowake_.alarm.AlarmScheduler
import com.geowake.data.db.AppDatabase
import com.geowake.data.repository.AlarmRepository
import com.geowake.data.repository.TemplateRepository
import com.yandex.mapkit.MapKitFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Точка входа приложения.
 *
 * Здесь создаются синглтоны слоя данных, которые далее используются
 * ViewModel'ями через [alarmRepository]. MapKit инициализируется лениво —
 * только когда пользователь открывает UI.
 */
class App : Application() {

    /** Единственный экземпляр Room-базы на процесс. */
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }

    /** Репозиторий будильников — единая точка доступа к AlarmDao. */
    val alarmRepository: AlarmRepository by lazy { AlarmRepository(database.alarmDao()) }

    /** Локальные шаблоны. */
    val templateRepository: TemplateRepository by lazy {
        TemplateRepository(database.templateDao())
    }

    /** Планировщик AlarmManager и геозон. */
    val alarmScheduler: AlarmScheduler by lazy { AlarmScheduler(this, alarmRepository) }

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var mapKitInitialized = false

    /**
     * MapKit нужен только экранам карты и поиска. Инициализируем его лениво:
     * фоновые процессы (звонок будильника, геозоны) не должны загружать тяжёлые
     * нативные библиотеки карты при каждом холодном старте.
     */
    fun ensureMapKitInitialized() {
        if (mapKitInitialized) return
        synchronized(this) {
            if (mapKitInitialized) return
            MapKitFactory.setApiKey(BuildConfig.MAPKIT_API_KEY)
            MapKitFactory.initialize(this)
            mapKitInitialized = true
        }
    }

    /**
     * Восстанавливает будильники в AlarmManager при открытии UI
     * (например, после force-stop). В фоновых процессах звонка и геозон
     * полный перепланировщик не нужен: там важна скорость старта.
     */
    fun rescheduleAlarmsAsync() {
        applicationScope.launch {
            runCatching { alarmScheduler.rescheduleAll() }
        }
    }

    override fun onCreate() {
        super.onCreate()

        // Тёмная тема — основная. Светлую можно включить через настройки
        // (AppCompatDelegate.MODE_NIGHT_NO) без изменения разметки.
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)

        AlarmNotifier.createChannels(this)
    }
}
