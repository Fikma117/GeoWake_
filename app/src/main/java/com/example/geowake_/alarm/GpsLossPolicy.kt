package com.example.geowake_.alarm

/**
 * Правила, по которым [GeofenceService] решает, что сигнал геолокации потерян.
 *
 * Вынесены из сервиса, чтобы поведение можно было проверить юнит-тестами
 * без Android-эмулятора.
 */
internal object GpsLossPolicy {

    /**
     * Пауза после выключения геолокации. Даёт пользователю шанс включить её
     * обратно (например, случайно задел переключатель) и не будит ложным
     * срабатыванием.
     */
    const val LOCATION_OFF_CONFIRM_MILLIS = 8_000L

    /** Сколько ждём первый хороший фикс после старта службы. */
    const val NO_FIX_GRACE_MILLIS = 90_000L

    /** Сколько может не быть хорошего фикса, пока геолокация включена. */
    const val NO_GOOD_FIX_TIMEOUT_MILLIS = 120_000L

    /**
     * Пора ли срабатывать защите от потери сигнала.
     *
     * Выключенная геолокация — самый явный признак потери: не ждём обычные
     * две минуты, а подтверждаем выключение короткой паузой.
     */
    fun shouldReport(
        now: Long,
        locationEnabled: Boolean,
        locationDisabledAt: Long,
        serviceStartedAt: Long,
        lastGoodFixAt: Long
    ): Boolean {
        if (!locationEnabled) {
            return locationDisabledAt > 0L &&
                now - locationDisabledAt >= LOCATION_OFF_CONFIRM_MILLIS
        }

        return if (lastGoodFixAt == 0L) {
            now - serviceStartedAt >= NO_FIX_GRACE_MILLIS
        } else {
            now - lastGoodFixAt >= NO_GOOD_FIX_TIMEOUT_MILLIS
        }
    }
}
