package com.example.geowake_.ui.alarm

import android.content.Context
import android.location.Geocoder
import kotlinx.coroutines.*

class PlaceSearchHelper {
    private var job: Job? = null

    fun search(query: String, context: Context, onResult: (PlaceSearchResult) -> Unit, onError: () -> Unit) {
        cancel()
        val geocoder = Geocoder(context.applicationContext)
        job = CoroutineScope(Dispatchers.Main).launch {
            val address = withContext(Dispatchers.IO) {
                @Suppress("DEPRECATION")
                runCatching { geocoder.getFromLocationName(query, 1)?.firstOrNull() }.getOrNull()
            }
            if (address != null && address.hasLatitude() && address.hasLongitude()) {
                onResult(PlaceSearchResult(address.featureName, address.getAddressLine(0), address.latitude, address.longitude))
            } else onError()
        }
    }

    fun cancel() { job?.cancel() }

    data class PlaceSearchResult(val name: String?, val address: String?, val lat: Double, val lon: Double)
}
