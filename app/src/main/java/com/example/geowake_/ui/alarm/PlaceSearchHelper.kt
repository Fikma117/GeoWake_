package com.example.geowake_.ui.alarm

import android.os.Handler
import android.os.Looper
import com.yandex.mapkit.geometry.Geometry
import com.yandex.mapkit.geometry.Point
import com.yandex.mapkit.search.BusinessObjectMetadata
import com.yandex.mapkit.search.Response
import com.yandex.mapkit.search.SearchFactory
import com.yandex.mapkit.search.SearchManager
import com.yandex.mapkit.search.SearchManagerType
import com.yandex.mapkit.search.SearchOptions
import com.yandex.mapkit.search.SearchType
import com.yandex.mapkit.search.Session
import com.yandex.mapkit.search.ToponymObjectMetadata

/** Поиск адреса через MapKit для текстового ввода места. */
class PlaceSearchHelper {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var manager: SearchManager? = null
    private var session: Session? = null

    fun search(
        query: String,
        center: Point,
        onResult: (PlaceSearchResult) -> Unit,
        onError: () -> Unit
    ) {
        cancel()
        val searchManager = try {
            manager ?: SearchFactory.getInstance()
                .createSearchManager(SearchManagerType.COMBINED)
                .also { manager = it }
        } catch (e: Exception) {
            onError()
            return
        }

        val options = SearchOptions()
            .setSearchTypes(SearchType.GEO.value or SearchType.BIZ.value)
            .setResultPageSize(10)

        session = searchManager.submit(
            query,
            Geometry.fromPoint(center),
            options,
            object : Session.SearchListener {
                override fun onSearchResponse(response: Response) {
                    val item = response.collection.children.firstOrNull()?.obj
                    val point = item?.geometry?.firstOrNull()?.point
                    if (item == null || point == null) {
                        mainHandler.post { onError() }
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

                    val result = PlaceSearchResult(
                        name = item.name?.takeIf { it.isNotBlank() },
                        address = address,
                        lat = point.latitude,
                        lon = point.longitude
                    )
                    mainHandler.post { onResult(result) }
                }

                override fun onSearchError(error: com.yandex.runtime.Error) {
                    mainHandler.post { onError() }
                }
            }
        )
    }

    fun cancel() {
        session?.cancel()
        session = null
    }

    data class PlaceSearchResult(
        val name: String?,
        val address: String?,
        val lat: Double,
        val lon: Double
    )
}
