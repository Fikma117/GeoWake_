package com.example.geowake_

import com.example.geowake_.alarm.GpsLossPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GpsLossPolicyTest {

    private val now = 1_000_000_000L

    @Test
    fun `location off does not fire immediately`() {
        assertFalse(
            GpsLossPolicy.shouldReport(
                now = now,
                locationEnabled = false,
                locationDisabledAt = now,
                serviceStartedAt = now - 60_000L,
                lastGoodFixAt = now - 1_000L
            )
        )
    }

    @Test
    fun `location off fires after short confirmation`() {
        assertTrue(
            GpsLossPolicy.shouldReport(
                now = now,
                locationEnabled = false,
                locationDisabledAt = now - GpsLossPolicy.LOCATION_OFF_CONFIRM_MILLIS,
                serviceStartedAt = now - 60_000L,
                lastGoodFixAt = now - 1_000L
            )
        )
    }

    @Test
    fun `location off without stored moment never fires`() {
        assertFalse(
            GpsLossPolicy.shouldReport(
                now = now,
                locationEnabled = false,
                locationDisabledAt = 0L,
                serviceStartedAt = 0L,
                lastGoodFixAt = 0L
            )
        )
    }

    @Test
    fun `no fix fires only after grace period`() {
        val sinceStart = GpsLossPolicy.NO_FIX_GRACE_MILLIS

        assertFalse(
            GpsLossPolicy.shouldReport(
                now = now - 1,
                locationEnabled = true,
                locationDisabledAt = 0L,
                serviceStartedAt = now - sinceStart,
                lastGoodFixAt = 0L
            )
        )
        assertTrue(
            GpsLossPolicy.shouldReport(
                now = now,
                locationEnabled = true,
                locationDisabledAt = 0L,
                serviceStartedAt = now - sinceStart,
                lastGoodFixAt = 0L
            )
        )
    }

    @Test
    fun `old good fix fires only after timeout`() {
        assertFalse(
            GpsLossPolicy.shouldReport(
                now = now,
                locationEnabled = true,
                locationDisabledAt = 0L,
                serviceStartedAt = now - 10 * 60_000L,
                lastGoodFixAt = now - GpsLossPolicy.NO_GOOD_FIX_TIMEOUT_MILLIS + 1
            )
        )
        assertTrue(
            GpsLossPolicy.shouldReport(
                now = now,
                locationEnabled = true,
                locationDisabledAt = 0L,
                serviceStartedAt = now - 10 * 60_000L,
                lastGoodFixAt = now - GpsLossPolicy.NO_GOOD_FIX_TIMEOUT_MILLIS
            )
        )
    }

    @Test
    fun `good fix disables loss detection`() {
        assertFalse(
            GpsLossPolicy.shouldReport(
                now = now,
                locationEnabled = true,
                locationDisabledAt = 0L,
                serviceStartedAt = now - 60_000L,
                lastGoodFixAt = now - 1_000L
            )
        )
    }
}
