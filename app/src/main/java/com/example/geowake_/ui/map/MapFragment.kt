package com.example.geowake_.ui.map

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.setFragmentResult
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import com.example.geowake_.BuildConfig
import com.example.geowake_.R
import com.example.geowake_.databinding.FragmentMapBinding
import com.example.geowake_.ui.alarm.PlaceSearchHelper
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.*
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.io.File
import kotlin.math.roundToInt

class MapFragment : Fragment(R.layout.fragment_map) {
    private var _binding: FragmentMapBinding? = null
    private val binding get() = _binding!!
    private val viewModel: MapViewModel by viewModels()
    private val search = PlaceSearchHelper()
    private lateinit var marker: Marker
    private lateinit var circle: Polygon
    private var location: MyLocationNewOverlay? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val context = requireContext()
        Configuration.getInstance().apply {
            userAgentValue = "GeoWake/${BuildConfig.VERSION_NAME} (+https://github.com/Fikma117/GeoWake_)"
            osmdroidBasePath = File(context.cacheDir, "osm")
            osmdroidTileCache = File(osmdroidBasePath, "street-tiles")
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentMapBinding.bind(view)
        val map = binding.mapView
        map.setTileSource(TileSourceFactory.MAPNIK)
        map.setMultiTouchControls(true)
        map.overlays.add(MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint) = select(p)
            override fun longPressHelper(p: GeoPoint) = select(p)
        }))
        circle = Polygon(map)
        circle.fillPaint.color = 0x333586ff
        marker = Marker(map)
        marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        marker.setInfoWindow(null)
        map.overlays.add(circle)
        map.overlays.add(marker)
        map.overlays.add(CopyrightOverlay(requireContext()))
        val args = arguments?.let(PlacePickerContract::bundleToArgs)
        if (viewModel.uiState.value.selectedLat == null && args != null) {
            viewModel.updateSelectedPlace(args.lat, args.lon)
            viewModel.updateRadius(args.radius)
            viewModel.updateAddress(args.addressHint)
            viewModel.updatePlaceName(args.placeName)
        }
        val state = viewModel.uiState.value
        map.controller.setZoom(15.0)
        map.controller.setCenter(GeoPoint(state.selectedLat ?: 55.7558, state.selectedLon ?: 37.6173))
        drawSelection()
        setupUI()
        observeViewModel()
    }

    private fun select(point: GeoPoint, address: String? = null): Boolean {
        viewModel.updateSelectedPlace(point.latitude, point.longitude)
        viewModel.updatePlaceName(null)
        viewModel.updateAddress(address)
        drawSelection()
        return true
    }

    private fun drawSelection() {
        val state = viewModel.uiState.value
        val visible = state.selectedLat != null && state.selectedLon != null
        marker.isEnabled = visible
        circle.isEnabled = visible
        if (state.selectedLat != null && state.selectedLon != null) {
            marker.position = GeoPoint(state.selectedLat, state.selectedLon)
            circle.points = Polygon.pointsAsCircle(marker.position, state.selectedRadius.toDouble())
        }
        binding.mapView.invalidate()
    }

    private val permission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (it.values.any { granted -> granted }) centerOnUserLocation()
        else showError(getString(R.string.map_error_location_permission))
    }

    private fun requestLocationPermission() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            centerOnUserLocation()
        } else permission.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
    }

    private fun centerOnUserLocation() {
        val map = binding.mapView
        val layer = location ?: MyLocationNewOverlay(GpsMyLocationProvider(requireContext()), map).also {
            location = it
            map.overlays.add(it)
        }
        layer.enableMyLocation()
        layer.runOnFirstFix { map.post { if (_binding?.mapView === map) layer.myLocation?.let { map.controller.animateTo(it) } } }
    }

    private fun performSearch() {
        val query = binding.searchEditText.text.toString().trim()
        if (query.isBlank()) return
        viewModel.startLoading()
        search.search(query, requireContext(), { result ->
            viewModel.stopLoading()
            val point = GeoPoint(result.lat, result.lon)
            select(point, result.address ?: result.name)
            binding.mapView.controller.animateTo(point)
            viewModel.toggleSearchMode()
        }, {
            viewModel.stopLoading()
            showError(getString(R.string.editor_search_failed))
        })
    }

    private fun showError(message: String) {
        Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
    }

    private fun setupUI() {
        // Настройка кнопок
        binding.myLocationButton.setOnClickListener {
            if (viewModel.uiState.value.hasLocationPermission) {
                centerOnUserLocation()
            } else {
                requestLocationPermission()
            }
        }

        binding.toggleModeButton.setOnClickListener {
            viewModel.toggleSearchMode()
        }

        binding.confirmButton.setOnClickListener {
            confirmSelection()
        }

        binding.cancelButton.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        // Настройка слайдера радиуса
        binding.radiusSlider.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                val radius = value.roundToInt()
                viewModel.updateRadius(radius)
                drawSelection()
            }
        }

        // Пресеты радиуса
        binding.radiusPreset100.setOnClickListener { setRadius(100) }
        binding.radiusPreset500.setOnClickListener { setRadius(500) }
        binding.radiusPreset1000.setOnClickListener { setRadius(1000) }

        // Настройка поиска
        binding.searchEditText.setOnEditorActionListener { _, _, _ ->
            performSearch()
            true
        }

        binding.searchButton.setOnClickListener {
            performSearch()
        }
    }

    private fun setRadius(radius: Int) {
        viewModel.updateRadius(radius)
        binding.radiusSlider.value = radius.toFloat()
        drawSelection()
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.uiState.collect { state ->
                updateUI(state)
            }
        }
    }

    private fun updateUI(state: MapUiState) {
        // Обновление видимости элементов
        binding.searchContainer.visibility = if (state.isSearchMode) View.VISIBLE else View.GONE
        binding.mapHint.visibility = if (!state.isSearchMode) View.VISIBLE else View.GONE
        binding.bottomPanel.visibility = if (state.showBottomPanel) View.VISIBLE else View.GONE

        // Обновление текста кнопки переключения режима
        val modeText = if (state.isSearchMode) {
            getString(R.string.map_mode_map)
        } else {
            getString(R.string.map_mode_search)
        }
        binding.toggleModeButton.text = modeText

        // Слайдер и подпись радиуса всегда соответствуют состоянию
        val radiusValue = state.selectedRadius.toFloat()
        if (binding.radiusSlider.value != radiusValue) {
            binding.radiusSlider.value = radiusValue
        }
        binding.radiusValue.text = getString(R.string.map_radius_meters, state.selectedRadius)

        // Обновление информации о месте
        if (state.selectedLat != null && state.selectedLon != null) {
            binding.selectedPlaceInfo.text = buildPlaceInfo(state)
        }

        // Обновление состояния загрузки
        binding.loadingIndicator.visibility = if (state.isLoading) View.VISIBLE else View.GONE

        // Показ ошибок
        state.errorMessage?.let { error ->
            showError(error)
            viewModel.clearError()
        }
    }

    private fun buildPlaceInfo(state: MapUiState): String {
        return buildString {
            if (state.placeName != null) {
                append(state.placeName)
                append("\n")
            }
            append(String.format("%.6f, %.6f", state.selectedLat, state.selectedLon))
            state.addressHint?.let {
                append("\n")
                append(it)
            }
        }
    }

    private fun confirmSelection() {
        val state = viewModel.uiState.value
        if (state.selectedLat == null || state.selectedLon == null) {
            showError(getString(R.string.map_error_no_place_selected))
            return
        }

        val result = PlacePickerContract.Result(
            lat = state.selectedLat,
            lon = state.selectedLon,
            radius = state.selectedRadius,
            addressHint = state.addressHint,
            placeName = state.placeName
        )

        setFragmentResult(PlacePickerContract.RESULT_KEY, PlacePickerContract.resultToBundle(result))
        parentFragmentManager.popBackStack()
    }

    override fun onResume() {
        super.onResume()
        binding.mapView.onResume()
    }

    override fun onPause() {
        binding.mapView.onPause()
        super.onPause()
    }

    override fun onDestroyView() {
        search.cancel()
        location?.disableMyLocation()
        location = null
        binding.mapView.onDetach()
        _binding = null
        super.onDestroyView()
    }

    companion object {
        fun newInstance(args: PlacePickerContract.Args) = MapFragment().apply {
            arguments = PlacePickerContract.argsToBundle(args)
        }
    }
}
