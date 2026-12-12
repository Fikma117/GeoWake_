package com.example.geowake_.ui.map

import android.Manifest
import android.animation.ValueAnimator
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PointF
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.InputMethodManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.fragment.app.Fragment
import androidx.fragment.app.setFragmentResult
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.geowake_.BuildConfig
import com.example.geowake_.R
import com.example.geowake_.databinding.FragmentMapBinding
import com.yandex.mapkit.Animation
import com.yandex.mapkit.MapKitFactory
import com.yandex.mapkit.geometry.Circle
import com.yandex.mapkit.geometry.Geometry
import com.yandex.mapkit.geometry.Point
import com.yandex.mapkit.layers.ObjectEvent
import com.yandex.mapkit.map.CameraPosition
import com.yandex.mapkit.map.CircleMapObject
import com.yandex.mapkit.map.IconStyle
import com.yandex.mapkit.map.InputListener
import com.yandex.mapkit.map.Map
import com.yandex.mapkit.map.MapObjectCollection
import com.yandex.mapkit.map.PlacemarkMapObject
import com.yandex.mapkit.search.BusinessObjectMetadata
import com.yandex.mapkit.search.Response
import com.yandex.mapkit.search.SearchFactory
import com.yandex.mapkit.search.SearchManager
import com.yandex.mapkit.search.SearchManagerType
import com.yandex.mapkit.search.SearchOptions
import com.yandex.mapkit.search.SearchType
import com.yandex.mapkit.search.Session
import com.yandex.mapkit.search.ToponymObjectMetadata
import com.yandex.mapkit.user_location.UserLocationLayer
import com.yandex.mapkit.user_location.UserLocationObjectListener
import com.yandex.mapkit.user_location.UserLocationView
import com.yandex.runtime.image.ImageProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Фрагмент для выбора места на карте с поддержкой поиска и ручного выбора.
 *
 * API Yandex MapKit 4.x: у MapView нет onCreate/onSaveInstanceState,
 * жизненный цикл ограничен onStart/onStop + destroy().
 */
class MapFragment : Fragment() {

    private var _binding: FragmentMapBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: MapViewModel

    /** Карта инициализирована и готова к работе. */
    private var mapReady = false
    private var hasCenteredOnUserLocation = false

    /** Режим просмотра: только показать пользователю, где он находится. */
    private var viewOnly = false

    // Ссылки на объекты карты
    private var mapObjectCollection: MapObjectCollection? = null
    private var selectedPlacemark: PlacemarkMapObject? = null
    private var radiusCircle: CircleMapObject? = null
    private var userLocationLayer: UserLocationLayer? = null
    private var placemarkIcon: ImageProvider? = null
    private var pulseAnimator: ValueAnimator? = null
    private var errorHideJob: Job? = null

    // Поиск
    private var searchManager: SearchManager? = null
    private var searchSession: Session? = null

    // Регистрация для запроса разрешений
    private val locationPermissionRequest = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val hasFineLocation = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val hasCoarseLocation = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        val hasPermission = hasFineLocation || hasCoarseLocation

        viewModel.update { it.copy(hasLocationPermission = hasPermission) }

        if (_binding == null) return@registerForActivityResult

        userLocationLayer?.setVisible(hasPermission)
        if (hasPermission) {
            centerOnUserLocation()
        } else {
            showLocationPermissionRequired()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        viewModel = ViewModelProvider(this)[MapViewModel::class.java]

        // Проверка разрешений при создании
        checkLocationPermissions()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMapBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        viewOnly = arguments
            ?.let { PlacePickerContract.bundleToArgs(it).viewOnly }
            ?: false

        // Проверка наличия ключа MapKit
        if (!isMapKitKeyValid()) {
            showNoMapKitKeyError()
            return
        }

        // MapKit инициализируется лениво при входе в UI (App.ensureMapKitInitialized).
        setupMap()
        setupUI()
        observeViewModel()
        loadInitialState()

        if (viewOnly) {
            binding.toolbar.setTitle(R.string.map_title_view)
            binding.toggleModeButton.visibility = View.GONE
            binding.mapHint.visibility = View.GONE
            // Экран «где я» бесполезен без геолокации — сразу просим доступ.
            if (!viewModel.uiState.value.hasLocationPermission) {
                requestLocationPermission()
            }
        }
    }

    private fun isMapKitKeyValid(): Boolean {
        val apiKey = BuildConfig.MAPKIT_API_KEY
        return apiKey.isNotBlank() && apiKey != "ЗАМЕНИ_МЕНЯ"
    }

    private fun showNoMapKitKeyError() {
        binding.mapView.visibility = View.GONE
        binding.errorContainer.visibility = View.VISIBLE
        binding.errorTitle.text = getString(R.string.map_error_no_key_title)
        binding.errorMessage.text = getString(R.string.map_error_no_key_message)
        binding.retryButton.visibility = View.GONE
    }

    // ---------------------------------------------------------------------
    // Инициализация карты
    // ---------------------------------------------------------------------

    private fun setupMap() {
        val map = binding.mapView.mapWindow.map
        map.setNightModeEnabled(true)

        mapObjectCollection = map.mapObjects
        map.addInputListener(WeakReference(mapInputListener))

        userLocationLayer = MapKitFactory.getInstance()
            .createUserLocationLayer(binding.mapView.mapWindow)
            .apply {
                setHeadingModeActive(false)
                setAutoZoomEnabled(false)
                setObjectListener(WeakReference(userLocationObjectListener))
                setVisible(viewModel.uiState.value.hasLocationPermission)
            }

        mapReady = true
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
                updateRadiusCircle(radius)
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
        updateRadiusCircle(radius)
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            // Собираем состояние только пока экран виден: в фоне не тратим кадры.
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    updateUI(state)
                }
            }
        }
    }

    private fun updateUI(state: MapUiState) {
        // Обновление видимости элементов
        binding.searchContainer.visibility =
            if (!viewOnly && state.isSearchMode) View.VISIBLE else View.GONE
        binding.mapHint.visibility =
            if (!viewOnly && !state.isSearchMode) View.VISIBLE else View.GONE
        binding.toggleModeButton.visibility = if (viewOnly) View.GONE else View.VISIBLE
        binding.bottomPanel.visibility = if (state.showBottomPanel) View.VISIBLE else View.GONE

        // Обновление текста кнопки переключения режима
        val modeText = if (state.isSearchMode) {
            getString(R.string.map_mode_map)
        } else {
            getString(R.string.map_mode_search)
        }
        if (binding.toggleModeButton.text?.toString() != modeText) {
            binding.toggleModeButton.text = modeText
        }

        // Слайдер и подпись радиуса всегда соответствуют состоянию
        val radiusValue = state.selectedRadius.toFloat()
        if (binding.radiusSlider.value != radiusValue) {
            binding.radiusSlider.value = radiusValue
        }
        val radiusText = getString(R.string.map_radius_meters, state.selectedRadius)
        if (binding.radiusValue.text?.toString() != radiusText) {
            binding.radiusValue.text = radiusText
        }

        // Обновление информации о месте
        if (state.selectedLat != null && state.selectedLon != null) {
            val placeInfo = buildPlaceInfo(state)
            if (binding.selectedPlaceInfo.text?.toString() != placeInfo) {
                binding.selectedPlaceInfo.text = placeInfo
            }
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
            append(String.format(Locale.US, "%.6f, %.6f", state.selectedLat, state.selectedLon))
            state.addressHint?.let {
                append("\n")
                append(it)
            }
        }
    }

    private fun loadInitialState() {
        val args = arguments?.let { PlacePickerContract.bundleToArgs(it) }
        if (args?.lat != null && args.lon != null) {
            // Открылись с уже выбранной точкой — не «прыгаем» на геопозицию пользователя
            hasCenteredOnUserLocation = true

            viewModel.updateSelectedPlace(args.lat, args.lon)
            viewModel.updateRadius(args.radius)
            viewModel.updateAddress(args.addressHint)
            viewModel.updatePlaceName(args.placeName)

            binding.radiusSlider.value = args.radius.toFloat()
            moveCameraToPoint(args.lat, args.lon, animate = false)
            addPlacemark(args.lat, args.lon)
            updateRadiusCircle(args.radius)
        } else {
            viewModel.updateRadius(binding.radiusSlider.value.roundToInt())
            // Стартовая камера по умолчанию; если есть разрешение —
            // центр переедет на пользователя, как только MapKit получит координаты.
            moveCameraToPoint(DEFAULT_LAT, DEFAULT_LON, animate = false)
        }
    }

    // ---------------------------------------------------------------------
    // Разрешения и геолокация
    // ---------------------------------------------------------------------

    private fun checkLocationPermissions() {
        val hasFineLocation = ContextCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val hasCoarseLocation = ContextCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        viewModel.update { it.copy(hasLocationPermission = hasFineLocation || hasCoarseLocation) }
    }

    private fun requestLocationPermission() {
        locationPermissionRequest.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }

    private fun centerOnUserLocation() {
        if (_binding == null) return

        val camera = userLocationLayer?.cameraPosition()
        if (camera == null) {
            // Координаты ещё не получены — слой уже виден и запросит их сам.
            userLocationLayer?.setVisible(true)
            showError(getString(R.string.map_location_pending))
            return
        }

        hasCenteredOnUserLocation = true
        binding.mapView.mapWindow.map
            .move(camera, Animation(Animation.Type.SMOOTH, 0.5f), null)
    }

    private fun showLocationPermissionRequired() {
        showError(getString(R.string.map_error_location_permission))
    }

    private val userLocationObjectListener = object : UserLocationObjectListener {
        override fun onObjectAdded(view: UserLocationView) {
            if (hasCenteredOnUserLocation) return
            val mapView = _binding?.mapView ?: return
            val camera = userLocationLayer?.cameraPosition() ?: return

            hasCenteredOnUserLocation = true
            mapView.mapWindow.map
                .move(camera, Animation(Animation.Type.SMOOTH, 0.5f), null)
        }

        override fun onObjectRemoved(view: UserLocationView) = Unit

        override fun onObjectUpdated(view: UserLocationView, event: ObjectEvent) = Unit
    }

    // ---------------------------------------------------------------------
    // Поиск
    // ---------------------------------------------------------------------

    private fun ensureSearchManager(): SearchManager {
        return searchManager ?: SearchFactory.getInstance()
            .createSearchManager(SearchManagerType.COMBINED)
            .also { searchManager = it }
    }

    private fun performSearch() {
        val query = binding.searchEditText.text.toString().trim()
        if (query.isEmpty()) return

        hideKeyboard()
        viewModel.updateSearchQuery(query)
        viewModel.startLoading()

        val manager = try {
            ensureSearchManager()
        } catch (e: Exception) {
            viewModel.stopLoading()
            showError(getString(R.string.map_search_error))
            return
        }

        searchSession?.cancel()

        val options = SearchOptions()
            .setSearchTypes(SearchType.GEO.value or SearchType.BIZ.value)
            .setResultPageSize(10)

        val searchArea = Geometry.fromPoint(
            binding.mapView.mapWindow.map.cameraPosition.target
                ?: Point(DEFAULT_LAT, DEFAULT_LON)
        )

        searchSession = manager.submit(
            query,
            searchArea,
            options,
            object : Session.SearchListener {
                override fun onSearchResponse(response: Response) {
                    if (_binding == null) return
                    viewModel.stopLoading()

                    val item = response.collection.children.firstOrNull()?.obj
                    val point = item?.geometry?.firstOrNull()?.point
                    if (item == null || point == null) {
                        showError(getString(R.string.map_search_empty))
                        return
                    }

                    val address = item.metadataContainer
                        .getItem(ToponymObjectMetadata::class.java)
                        ?.address
                        ?.formattedAddress
                        ?: item.metadataContainer
                            .getItem(BusinessObjectMetadata::class.java)
                            ?.address
                            ?.formattedAddress

                    viewModel.updatePlaceName(item.name?.takeIf { it.isNotBlank() })
                    viewModel.updateAddress(address)
                    selectPlace(point.latitude, point.longitude, zoom = 16f)
                }

                override fun onSearchError(error: com.yandex.runtime.Error) {
                    if (_binding == null) return
                    viewModel.stopLoading()
                    showError(getString(R.string.map_search_error))
                }
            }
        )
    }

    private fun hideKeyboard() {
        val imm = requireContext()
            .getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(binding.searchEditText.windowToken, 0)
    }

    // ---------------------------------------------------------------------
    // Работа с картой
    // ---------------------------------------------------------------------

    private fun showError(message: String) {
        if (_binding == null) return

        binding.errorContainer.visibility = View.VISIBLE
        binding.errorMessage.text = message
        binding.errorTitle.text = getString(R.string.map_error_title)
        binding.retryButton.visibility = View.GONE

        errorHideJob?.cancel()
        errorHideJob = viewLifecycleOwner.lifecycleScope.launch {
            delay(3000)
            if (_binding != null) {
                binding.errorContainer.visibility = View.GONE
            }
        }
    }

    private fun moveCameraToPoint(
        lat: Double,
        lon: Double,
        animate: Boolean,
        zoom: Float = DEFAULT_ZOOM
    ) {
        val map = binding.mapView.mapWindow.map
        val cameraPosition = CameraPosition(Point(lat, lon), zoom, 0f, 0f)

        if (animate) {
            map.move(cameraPosition, Animation(Animation.Type.SMOOTH, 0.5f), null)
        } else {
            map.move(cameraPosition)
        }
    }

    /** Выбирает точку: обновляет состояние, метку, круг и камеру. */
    private fun selectPlace(lat: Double, lon: Double, zoom: Float = DEFAULT_ZOOM) {
        viewModel.updateSelectedPlace(lat, lon)
        addPlacemark(lat, lon)
        moveCameraToPoint(lat, lon, animate = true, zoom = zoom)
        updateRadiusCircle(viewModel.uiState.value.selectedRadius)
    }

    private fun addPlacemark(lat: Double, lon: Double) {
        val collection = mapObjectCollection ?: return
        val context = context ?: return

        pulseAnimator?.cancel()

        // Удаляем предыдущую метку
        selectedPlacemark?.let { collection.remove(it) }

        val icon = placemarkIcon
            ?: createPlacemarkIcon(context)?.also { placemarkIcon = it }
            ?: return

        val iconStyle = IconStyle().apply {
            setAnchor(PointF(0.5f, 1f))
            setScale(1f)
        }

        // Создаем новую метку и задаём геометрию/иконку
        val placemark = collection.addPlacemark()
        placemark.geometry = Point(lat, lon)
        placemark.setIcon(icon, iconStyle)
        selectedPlacemark = placemark

        pulsePlacemark(placemark)
    }

    /**
     * MapKit не умеет рисовать VectorDrawable напрямую
     * (ImageProvider.fromResource использует BitmapFactory),
     * поэтому конвертируем иконку в Bitmap.
     */
    private fun createPlacemarkIcon(context: Context): ImageProvider? {
        val drawable = ContextCompat.getDrawable(context, R.drawable.ic_map_pin)
            ?: return null
        val density = resources.displayMetrics.density
        val width = drawable.intrinsicWidth.takeIf { it > 0 }
            ?: (PIN_WIDTH_DP * density).roundToInt()
        val height = drawable.intrinsicHeight.takeIf { it > 0 }
            ?: (PIN_HEIGHT_DP * density).roundToInt()
        val bitmap = drawable.toBitmap(width, height)
        return ImageProvider.fromBitmap(bitmap)
    }

    /** Короткая анимация появления метки. */
    private fun pulsePlacemark(placemark: PlacemarkMapObject) {
        pulseAnimator?.cancel()
        // Один стиль на всю анимацию вместо нового объекта в каждом кадре.
        val iconStyle = IconStyle().apply {
            setAnchor(PointF(0.5f, 1f))
            setScale(1f)
        }
        pulseAnimator = ValueAnimator.ofFloat(0.75f, 1.25f, 1f).apply {
            duration = 350L
            interpolator = OvershootInterpolator()
            addUpdateListener { animator ->
                iconStyle.setScale(animator.animatedValue as Float)
                placemark.setIconStyle(iconStyle)
            }
            start()
        }
    }

    private fun updateRadiusCircle(radius: Int) {
        val collection = mapObjectCollection ?: return
        val center = selectedPlacemark?.geometry ?: return
        val circle = Circle(center, radius.toFloat())

        // При движении слайдера меняем геометрию существующего круга,
        // а не удаляем/создаём объект на каждое событие.
        radiusCircle?.let {
            it.geometry = circle
            return
        }

        // В MapKit 4.x стиль круга задаётся на самом объекте, а радиус — Float.
        radiusCircle = collection.addCircle(circle).apply {
            fillColor = Color.argb(30, 180, 245, 49) // Полупрозрачный лаймовый
            strokeColor = Color.argb(180, 180, 245, 49) // Лаймовый контур
            strokeWidth = 2f
        }
    }

    private fun confirmSelection() {
        if (viewOnly) return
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

    // Реализация InputListener для обработки долгого нажатия
    private val mapInputListener = object : InputListener {
        override fun onMapTap(map: Map, point: Point) {
            // Обычное нажатие - ничего не делаем
        }

        override fun onMapLongTap(map: Map, point: Point) {
            // В режиме просмотра место не выбирается.
            if (viewOnly) return
            hasCenteredOnUserLocation = true
            viewModel.updatePlaceName(null)
            viewModel.updateAddress(null)
            selectPlace(point.latitude, point.longitude)
        }
    }

    // ---------------------------------------------------------------------
    // Жизненный цикл MapView
    // ---------------------------------------------------------------------

    override fun onStart() {
        super.onStart()
        if (!mapReady) return
        // Глобальный MapKitFactory.onStart/onStop управляется MainActivity,
        // чтобы поиск адреса работал и на экране редактора.
        _binding?.mapView?.onStart()
    }

    override fun onStop() {
        if (mapReady) {
            _binding?.mapView?.onStop()
        }
        hideKeyboard()
        super.onStop()
    }

    override fun onDestroyView() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        errorHideJob?.cancel()
        searchSession?.cancel()
        searchSession = null

        if (mapReady) {
            _binding?.let {
                it.mapView.mapWindow.map.removeInputListener(WeakReference(mapInputListener))
                it.mapView.destroy()
            }
        }
        mapReady = false

        mapObjectCollection = null
        selectedPlacemark = null
        radiusCircle = null
        userLocationLayer = null
        placemarkIcon = null

        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val DEFAULT_LAT = 55.7558
        private const val DEFAULT_LON = 37.6173
        private const val DEFAULT_ZOOM = 15f
        private const val PIN_WIDTH_DP = 36
        private const val PIN_HEIGHT_DP = 48

        fun newInstance(args: PlacePickerContract.Args? = null): MapFragment {
            return MapFragment().apply {
                args?.let {
                    arguments = PlacePickerContract.argsToBundle(it)
                }
            }
        }
    }
}
