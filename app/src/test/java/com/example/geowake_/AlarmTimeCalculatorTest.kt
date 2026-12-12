package com.example.geowake_

import com.example.geowake_.alarm.AlarmTimeCalculator
import com.geowake.data.entity.AlarmEntity
import com.geowake.data.entity.ScheduleType
import com.geowake.data.entity.TimeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class AlarmTimeCalculatorTest {

    private val zone: ZoneId = ZoneId.systemDefault()

    private fun millis(dateTime: LocalDateTime): Long =
        dateTime.atZone(zone).toInstant().toEpochMilli()

    private fun nextTimeAlarm(
        fixedMinutes: Int,
        days: List<Int> = emptyList()
    ) = AlarmEntity(
        title = "Тест",
        scheduleType = ScheduleType.TIME,
        timeMode = TimeMode.EXACT,
        fixedTimeMinutes = fixedMinutes,
        daysOfWeek = days
    )

    @Test
    fun `exact alarm today returns today when time is in the future`() {
        val now = millis(LocalDateTime.of(2026, 12, 7, 7, 0, 0))
        val alarm = nextTimeAlarm(fixedMinutes = 8 * 60)

        val expected = millis(LocalDateTime.of(2026, 12, 7, 8, 0))
        assertEquals(expected, AlarmTimeCalculator.nextTriggerAt(alarm, now))
    }

    @Test
    fun `alarm saved one second before target fires today`() {
        val now = millis(LocalDateTime.of(2026, 12, 7, 7, 59, 59))
        val alarm = nextTimeAlarm(fixedMinutes = 8 * 60)

        val expected = millis(LocalDateTime.of(2026, 12, 7, 8, 0))
        assertEquals(expected, AlarmTimeCalculator.nextTriggerAt(alarm, now))
    }

    @Test
    fun `alarm exactly at the current time moves to the next day`() {
        val now = millis(LocalDateTime.of(2026, 12, 7, 8, 0, 0))
        val alarm = nextTimeAlarm(fixedMinutes = 8 * 60)

        val expected = millis(LocalDateTime.of(2026, 12, 8, 8, 0))
        assertEquals(expected, AlarmTimeCalculator.nextTriggerAt(alarm, now))
    }

    @Test
    fun `repeating alarm skips days that are not selected`() {
        // 7 декабря 2026 — понедельник. Оставляем только среду (3).
        val now = millis(LocalDateTime.of(2026, 12, 7, 9, 0, 0))
        val alarm = nextTimeAlarm(fixedMinutes = 8 * 60, days = listOf(3))

        val expected = millis(LocalDateTime.of(2026, 12, 9, 8, 0))
        assertEquals(expected, AlarmTimeCalculator.nextTriggerAt(alarm, now))
    }

    @Test
    fun `relative alarm returns its absolute timestamp only while it is in the future`() {
        val now = millis(LocalDateTime.of(2026, 12, 7, 9, 0, 0))
        val alarm = AlarmEntity(
            title = "Тест",
            scheduleType = ScheduleType.TIME,
            timeMode = TimeMode.RELATIVE,
            triggerAtMillis = now + 60_000L
        )

        assertEquals(now + 60_000L, AlarmTimeCalculator.nextTriggerAt(alarm, now))
        assertNull(AlarmTimeCalculator.nextTriggerAt(alarm, now + 60_000L))
    }

    @Test
    fun `expired relative alarm is detected after reboot`() {
        val now = millis(LocalDateTime.of(2026, 12, 7, 9, 0, 0))
        val expired = AlarmEntity(
            title = "Тест",
            scheduleType = ScheduleType.TIME,
            timeMode = TimeMode.RELATIVE,
            triggerAtMillis = now - 1
        )

        assertTrue(AlarmTimeCalculator.isExpiredRelative(expired, now))
        // Ровно текущий момент тоже просрочен: nextTriggerAt требует строго > now.
        assertTrue(AlarmTimeCalculator.isExpiredRelative(expired.copy(triggerAtMillis = now), now))
        assertFalse(
            AlarmTimeCalculator.isExpiredRelative(expired.copy(triggerAtMillis = now + 1), now)
        )
    }

    @Test
    fun `only relative alarms with a past timestamp count as expired`() {
        val now = millis(LocalDateTime.of(2026, 12, 7, 9, 0, 0))

        assertFalse(AlarmTimeCalculator.isExpiredRelative(nextTimeAlarm(8 * 60), now))
        assertFalse(
            AlarmTimeCalculator.isExpiredRelative(
                AlarmEntity(title = "Тест", scheduleType = ScheduleType.GEO),
                now
            )
        )
        assertFalse(
            AlarmTimeCalculator.isExpiredRelative(
                AlarmEntity(
                    title = "Тест",
                    scheduleType = ScheduleType.TIME,
                    timeMode = TimeMode.RELATIVE,
                    triggerAtMillis = null
                ),
                now
            )
        )
    }

    @Test
    fun `geo alarm has no scheduled time`() {
        assertNull(
            AlarmTimeCalculator.nextTriggerAt(
                AlarmEntity(title = "Тест", scheduleType = ScheduleType.GEO),
                0L
            )
        )
    }

    @Test
    fun `one-time detection matches relative and no-days alarms`() {
        assertTrue(AlarmTimeCalculator.isOneTime(nextTimeAlarm(8 * 60)))
        assertFalse(
            AlarmTimeCalculator.isOneTime(
                nextTimeAlarm(8 * 60, days = listOf(1, 2, 3, 4, 5))
            )
        )
        assertTrue(
            AlarmTimeCalculator.isOneTime(
                AlarmEntity(
                    title = "Тест",
                    scheduleType = ScheduleType.TIME,
                    timeMode = TimeMode.RELATIVE
                )
            )
        )
    }

    @Test
    fun `time window works across midnight`() {
        val alarm = AlarmEntity(
            title = "Тест",
            timeWindowStart = 22 * 60,
            timeWindowEnd = 6 * 60
        )
        val zone = ZoneId.systemDefault()

        val lateEvening = LocalDateTime.of(LocalDate.of(2026, 12, 7), LocalTime.of(23, 30))
            .atZone(zone).toInstant().toEpochMilli()
        val earlyMorning = LocalDateTime.of(LocalDate.of(2026, 12, 7), LocalTime.of(3, 0))
            .atZone(zone).toInstant().toEpochMilli()
        val noon = LocalDateTime.of(LocalDate.of(2026, 12, 7), LocalTime.of(12, 0))
            .atZone(zone).toInstant().toEpochMilli()

        assertTrue(AlarmTimeCalculator.isInTimeWindow(alarm, lateEvening))
        assertTrue(AlarmTimeCalculator.isInTimeWindow(alarm, earlyMorning))
        assertFalse(AlarmTimeCalculator.isInTimeWindow(alarm, noon))
    }
}
