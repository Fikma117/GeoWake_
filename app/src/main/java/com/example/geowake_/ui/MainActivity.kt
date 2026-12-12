package com.example.geowake_.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.commit
import com.example.geowake_.App
import com.example.geowake_.R
import com.example.geowake_.databinding.ActivityMainBinding
import com.example.geowake_.ui.alarm.AlarmListFragment
import com.yandex.mapkit.MapKitFactory

/**
 * Единственная Activity приложения: контейнер для списка будильников,
 * редактора и выбора места на карте.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Разрешение не критично для работы, просто не будет уведомлений. */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as App
        // Карта инициализируется только при открытии UI, а не в фоновых
        // процессах будильника/геозон. Повторные вызовы безопасны.
        app.ensureMapKitInitialized()
        // Восстанавливаем AlarmManager только при обычном запуске UI,
        // а не при каждом старте фонового сервиса или повороте экрана.
        if (savedInstanceState == null) {
            app.rescheduleAlarmsAsync()
        }
        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyWindowInsets()

        if (savedInstanceState == null) {
            supportFragmentManager.commit {
                replace(R.id.root, AlarmListFragment.newInstance())
            }
        }

        requestNotificationPermissionIfNeeded()
    }

    /** Учитываем системные бары, сохраняя базовый отступ экрана. */
    private fun applyWindowInsets() {
        val basePadding = resources.getDimensionPixelSize(R.dimen.screen_padding)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(
                basePadding + bars.left,
                basePadding + bars.top,
                basePadding + bars.right,
                basePadding + bars.bottom
            )
            insets
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onStart() {
        super.onStart()
        // MapKit/Search нужны и на экране редактора (поиск адреса), и на карте.
        MapKitFactory.getInstance().onStart()
    }

    override fun onStop() {
        MapKitFactory.getInstance().onStop()
        super.onStop()
    }
}
