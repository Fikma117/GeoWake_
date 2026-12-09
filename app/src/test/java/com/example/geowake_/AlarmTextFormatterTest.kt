package com.example.geowake_

import com.example.geowake_.util.AlarmTextFormatter
import com.geowake.data.entity.AlarmEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class AlarmTextFormatterTest {

    @Test
    fun `formats minutes from midnight with zero padding`() {
        assertEquals("00:00", AlarmTextFormatter.formatTime(0))
        assertEquals("07:05", AlarmTextFormatter.formatTime(7 * 60 + 5))
        assertEquals("23:59", AlarmTextFormatter.formatTime(23 * 60 + 59))
    }

    @Test
    fun `clamps out of range minutes instead of crashing`() {
        assertEquals("00:00", AlarmTextFormatter.formatTime(-1))
        assertEquals("23:00", AlarmTextFormatter.formatTime(24 * 60))
        // Int.MAX_VALUE % 60 == 7, часы зажимаются до 23.
        assertEquals("23:07", AlarmTextFormatter.formatTime(Int.MAX_VALUE))
    }

    @Test
    fun `place label uses dot as decimal separator regardless of locale`() {
        val alarm = AlarmEntity(title = "Тест", lat = 55.75, lon = 37.61)
        assertEquals("55.75000, 37.61000", AlarmTextFormatter.placeLabel(alarm))
    }

    @Test
    fun `place label prefers saved address`() {
        val alarm = AlarmEntity(
            title = "Тест",
            lat = 55.75,
            lon = 37.61,
            addressHint = "Москва, Ленинские горы, 1"
        )
        assertEquals("Москва, Ленинские горы, 1", AlarmTextFormatter.placeLabel(alarm))
    }
}
