package com.example.geowake_.ui.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel для экрана выбора места на карте.
 * Хранит состояние UI, но не ссылки на объекты MapView.
 */
class MapViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(MapUiState())
    val uiState: StateFlow<MapUiState> = _uiState.asStateFlow()

    /** Обновляет выбранное место */
    fun updateSelectedPlace(lat: Double?, lon: Double?) {
        _uiState.update { state ->
            state.copy(
                selectedLat = lat,
                selectedLon = lon,
                showBottomPanel = lat != null && lon != null
            )
        }
    }

    /** Обновляет радиус */
    fun updateRadius(radius: Int) {
        _uiState.update { it.copy(selectedRadius = radius) }
    }

    /** Обновляет адрес */
    fun updateAddress(address: String?) {
        _uiState.update { it.copy(addressHint = address) }
    }

    /** Обновляет название места */
    fun updatePlaceName(placeName: String?) {
        _uiState.update { it.copy(placeName = placeName) }
    }

    /** Переключает режим поиска/карты */
    fun toggleSearchMode() {
        _uiState.update { state ->
            state.copy(
                isSearchMode = !state.isSearchMode,
                // При переключении сбрасываем состояние поиска
                searchQuery = "",
                searchResults = emptyList(),
                isLoading = false
            )
        }
    }

    /** Обновляет поисковый запрос */
    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    /** Начинает загрузку */
    fun startLoading() {
        _uiState.update { it.copy(isLoading = true) }
    }

    /** Завершает загрузку */
    fun stopLoading() {
        _uiState.update { it.copy(isLoading = false) }
    }

    /** Показывает ошибку */
    fun showError(message: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = message) }
        }
    }

    /** Очищает ошибку */
    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    /** Вспомогательная функция для обновления состояния */
    fun update(transform: (MapUiState) -> MapUiState) {
        _uiState.update(transform)
    }
}

/**
 * Состояние UI экрана карты.
 */
data class MapUiState(
    // Выбранное место
    val selectedLat: Double? = null,
    val selectedLon: Double? = null,
    val selectedRadius: Int = 500,
    val addressHint: String? = null,
    val placeName: String? = null,

    // Режим работы
    val isSearchMode: Boolean = false,
    val showBottomPanel: Boolean = false,

    // Поиск
    val searchQuery: String = "",
    val searchResults: List<SearchResult> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,

    // Геолокация
    val hasLocationPermission: Boolean = false,
    val userLocationLat: Double? = null,
    val userLocationLon: Double? = null
)

/**
 * Результат поиска.
 */
data class SearchResult(
    val id: String,
    val name: String,
    val address: String?,
    val lat: Double,
    val lon: Double
)