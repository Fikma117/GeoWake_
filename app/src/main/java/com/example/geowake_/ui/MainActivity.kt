package com.example.geowake_.ui

import android.os.Bundle
import android.view.MotionEvent
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.commit
import com.example.geowake_.R
import com.example.geowake_.databinding.ActivityMainBinding
import com.example.geowake_.ui.map.MapFragment
import com.example.geowake_.ui.map.PlacePickerContract

/**
 * Главный экран приложения.
 * Открывает MapFragment для выбора места и показывает результат.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyWindowInsets()
        setupMapButton()
        
        // Подписываемся на результат выбора места
        supportFragmentManager.setFragmentResultListener(
            PlacePickerContract.RESULT_KEY,
            this
        ) { requestKey, bundle ->
            if (requestKey == PlacePickerContract.RESULT_KEY) {
                PlacePickerContract.bundleToResult(bundle)?.let { result ->
                    showSelectedPlace(result)
                }
            }
        }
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

    /** Открывает MapFragment для выбора места. */
    private fun setupMapButton() {
        val button = binding.checkBuildButton

        button.setOnClickListener {
            openMapFragment()
        }

        button.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> view.animate()
                    .scaleX(0.94f)
                    .scaleY(0.94f)
                    .setDuration(90L)
                    .setInterpolator(DecelerateInterpolator())
                    .start()

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(240L)
                    .setInterpolator(OvershootInterpolator(2.2f))
                    .start()
            }
            // false — отдаём событие кнопке, чтобы работали ripple и клик
            false
        }
    }

    /** Открывает фрагмент карты. */
    private fun openMapFragment() {
        supportFragmentManager.commit {
            replace(R.id.root, MapFragment.newInstance())
            addToBackStack(null)
        }
    }

    /** Показывает выбранное место. */
    private fun showSelectedPlace(result: PlacePickerContract.Result) {
        val message = getString(
            R.string.main_selected_place,
            result.lat,
            result.lon,
            result.radius
        )
        
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }
}
