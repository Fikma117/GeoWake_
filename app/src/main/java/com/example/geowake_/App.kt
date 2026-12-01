package com.example.geowake_

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import com.geowake.data.db.AppDatabase
import com.geowake.data.repository.AlarmRepository
import com.yandex.mapkit.MapKitFactory

/**
 * Точка входа приложения.
 *
 * Здесь инициализируется MapKit и создаются синглтоны слоя данных,
 * которые далее используются ViewModel'ями через [alarmRepository].
 */
class App : Application() {

    /** Единственный экземпляр Room-базы на процесс. */
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }

    /** Репозиторий будильников — единая точка доступа к AlarmDao. */
    val alarmRepository: AlarmRepository by lazy { AlarmRepository(database.alarmDao()) }

    override fun onCreate() {
        super.onCreate()

        // Тёмная тема — основная. Светлую можно включить через настройки
        // (AppCompatDelegate.MODE_NIGHT_NO) без изменения разметки.
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)

        // MapKit должен быть инициализирован до создания первой карты.
        // Ключ приходит из local.properties через BuildConfig.
        MapKitFactory.setApiKey(BuildConfig.MAPKIT_API_KEY)
        MapKitFactory.initialize(this)
    }
}
