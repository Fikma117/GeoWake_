package com.example.geowake_.ui.map

import android.os.Bundle

/**
 * Контракт для выбора места через MapFragment.
 * Результат содержит координаты, радиус и дополнительную информацию о месте.
 */
object PlacePickerContract {

    /** Ключ для передачи аргументов в MapFragment */
    const val ARGS_KEY = "place_picker_args"

    /** Ключ для получения результата из MapFragment */
    const val RESULT_KEY = "place_picker_result"

    /**
     * Аргументы для открытия MapFragment с предустановленными значениями.
     */
    data class Args(
        val lat: Double? = null,
        val lon: Double? = null,
        val radius: Int = 500,
        val addressHint: String? = null,
        val placeName: String? = null
    )

    /**
     * Результат выбора места.
     */
    data class Result(
        val lat: Double,
        val lon: Double,
        val radius: Int,
        val addressHint: String? = null,
        val placeName: String? = null
    )

    /** Упаковка аргументов в Bundle */
    fun argsToBundle(args: Args): Bundle = Bundle().apply {
        args.lat?.let { putDouble(KEY_LAT, it) }
        args.lon?.let { putDouble(KEY_LON, it) }
        putInt(KEY_RADIUS, args.radius)
        args.addressHint?.let { putString(KEY_ADDRESS_HINT, it) }
        args.placeName?.let { putString(KEY_PLACE_NAME, it) }
    }

    /** Распаковка аргументов из Bundle */
    fun bundleToArgs(bundle: Bundle): Args = Args(
        lat = bundle.getDouble(KEY_LAT).takeIf { bundle.containsKey(KEY_LAT) },
        lon = bundle.getDouble(KEY_LON).takeIf { bundle.containsKey(KEY_LON) },
        radius = bundle.getInt(KEY_RADIUS, 500),
        addressHint = bundle.getString(KEY_ADDRESS_HINT),
        placeName = bundle.getString(KEY_PLACE_NAME)
    )

    /** Упаковка результата в Bundle */
    fun resultToBundle(result: Result): Bundle = Bundle().apply {
        putDouble(KEY_LAT, result.lat)
        putDouble(KEY_LON, result.lon)
        putInt(KEY_RADIUS, result.radius)
        result.addressHint?.let { putString(KEY_ADDRESS_HINT, it) }
        result.placeName?.let { putString(KEY_PLACE_NAME, it) }
    }

    /** Распаковка результата из Bundle */
    fun bundleToResult(bundle: Bundle): Result? = try {
        Result(
            lat = bundle.getDouble(KEY_LAT),
            lon = bundle.getDouble(KEY_LON),
            radius = bundle.getInt(KEY_RADIUS),
            addressHint = bundle.getString(KEY_ADDRESS_HINT),
            placeName = bundle.getString(KEY_PLACE_NAME)
        )
    } catch (e: Exception) {
        null
    }

    private const val KEY_LAT = "lat"
    private const val KEY_LON = "lon"
    private const val KEY_RADIUS = "radius"
    private const val KEY_ADDRESS_HINT = "address_hint"
    private const val KEY_PLACE_NAME = "place_name"
}