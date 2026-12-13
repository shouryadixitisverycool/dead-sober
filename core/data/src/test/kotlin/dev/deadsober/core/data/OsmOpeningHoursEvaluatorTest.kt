package dev.deadsober.core.data

import dev.deadsober.core.data.hours.OsmOpeningHoursEvaluator
import dev.deadsober.core.model.OpeningStatus
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

class OsmOpeningHoursEvaluatorTest {
    private val utc = OsmOpeningHoursEvaluator(ZoneOffset.UTC, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))

    @Test
    fun twentyFourSevenIsAlwaysOpen() {
        assertEquals(OpeningStatus.OPEN, utc.evaluate("24/7", at(DayOfWeek.MONDAY, 23, 50)))
        assertEquals(OpeningStatus.OPEN, utc.evaluate("24/7", at(DayOfWeek.SUNDAY, 3, 0)))
    }

    @Test
    fun weekdayRangeAndCommaList() {
        val hours = "Mo-Fr 09:00-17:00"
        assertEquals(OpeningStatus.OPEN, utc.evaluate(hours, at(DayOfWeek.MONDAY, 9, 0)))
        assertEquals(OpeningStatus.OPEN, utc.evaluate(hours, at(DayOfWeek.WEDNESDAY, 15, 0)))
        assertEquals(OpeningStatus.CLOSED, utc.evaluate(hours, at(DayOfWeek.MONDAY, 8, 59)))
        assertEquals(OpeningStatus.CLOSED, utc.evaluate(hours, at(DayOfWeek.MONDAY, 17, 0)))
        assertEquals(OpeningStatus.CLOSED, utc.evaluate(hours, at(DayOfWeek.SATURDAY, 12, 0)))

        val commaDays = "Mo,We,Fr 10:00-18:00"
        assertEquals(OpeningStatus.CLOSED, utc.evaluate(commaDays, at(DayOfWeek.TUESDAY, 12, 0)))
        assertEquals(OpeningStatus.OPEN, utc.evaluate(commaDays, at(DayOfWeek.WEDNESDAY, 12, 0)))
        assertEquals(OpeningStatus.OPEN, utc.evaluate(commaDays, at(DayOfWeek.FRIDAY, 17, 0)))
    }

    @Test
    fun wrappedDayRangeIncludesWeekendAndMonday() {
        val hours = "Sa-Mo 11:00-18:00"
        assertEquals(OpeningStatus.OPEN, utc.evaluate(hours, at(DayOfWeek.SATURDAY, 12, 0)))
        assertEquals(OpeningStatus.OPEN, utc.evaluate(hours, at(DayOfWeek.SUNDAY, 12, 0)))
        assertEquals(OpeningStatus.OPEN, utc.evaluate(hours, at(DayOfWeek.MONDAY, 12, 0)))
        assertEquals(OpeningStatus.CLOSED, utc.evaluate(hours, at(DayOfWeek.TUESDAY, 12, 0)))
        assertEquals(OpeningStatus.CLOSED, utc.evaluate(hours, at(DayOfWeek.FRIDAY, 12, 0)))
    }

    @Test
    fun multipleWindowsAndSemicolonRules() {
        val splitDay = "Mo-Fr 10:00-14:00,17:00-23:00"
        assertEquals(OpeningStatus.OPEN, utc.evaluate(splitDay, at(DayOfWeek.MONDAY, 13, 14)))
        assertEquals(OpeningStatus.CLOSING_SOON, utc.evaluate(splitDay, at(DayOfWeek.MONDAY, 13, 20)))
        assertEquals(OpeningStatus.CLOSED, utc.evaluate(splitDay, at(DayOfWeek.MONDAY, 15, 0)))
        assertEquals(OpeningStatus.OPEN, utc.evaluate(splitDay, at(DayOfWeek.MONDAY, 18, 0)))
        assertEquals(OpeningStatus.CLOSING_SOON, utc.evaluate(splitDay, at(DayOfWeek.MONDAY, 22, 30)))

        val week = "Mo-Th 10:00-22:00; Fr-Sa 10:00-02:00; Su off"
        assertEquals(OpeningStatus.OPEN, utc.evaluate(week, at(DayOfWeek.WEDNESDAY, 12, 0)))
        assertEquals(OpeningStatus.CLOSING_SOON, utc.evaluate(week, at(DayOfWeek.WEDNESDAY, 21, 20)))
        assertEquals(OpeningStatus.CLOSED, utc.evaluate(week, at(DayOfWeek.WEDNESDAY, 22, 30)))
        assertEquals(OpeningStatus.OPEN, utc.evaluate(week, at(DayOfWeek.FRIDAY, 23, 0)))
        assertEquals(OpeningStatus.OPEN, utc.evaluate(week, at(DayOfWeek.SATURDAY, 1, 0)))
        assertEquals(OpeningStatus.CLOSED, utc.evaluate(week, at(DayOfWeek.SATURDAY, 3, 0)))
        assertEquals(OpeningStatus.OPEN, utc.evaluate(week, at(DayOfWeek.SUNDAY, 1, 0)))
        assertEquals(OpeningStatus.CLOSED, utc.evaluate(week, at(DayOfWeek.SUNDAY, 15, 0)))
    }

    @Test
    fun overnightSpanChecksYesterdaySpill() {
        val hours = "Fr-Sa 18:00-02:00"
        assertEquals(OpeningStatus.OPEN, utc.evaluate(hours, at(DayOfWeek.FRIDAY, 23, 0)))
        assertEquals(OpeningStatus.OPEN, utc.evaluate(hours, at(DayOfWeek.SATURDAY, 0, 30)))
        assertEquals(OpeningStatus.CLOSING_SOON, utc.evaluate(hours, at(DayOfWeek.SATURDAY, 1, 20)))
        assertEquals(OpeningStatus.CLOSED, utc.evaluate(hours, at(DayOfWeek.SATURDAY, 3, 0)))
        assertEquals(OpeningStatus.OPEN, utc.evaluate(hours, at(DayOfWeek.SATURDAY, 19, 0)))
        assertEquals(OpeningStatus.OPEN, utc.evaluate(hours, at(DayOfWeek.SUNDAY, 0, 30)))
        assertEquals(OpeningStatus.CLOSED, utc.evaluate(hours, at(DayOfWeek.SUNDAY, 3, 0)))
        assertEquals(OpeningStatus.CLOSED, utc.evaluate(hours, at(DayOfWeek.THURSDAY, 23, 0)))

        val everyNight = "20:00-04:00"
        assertEquals(OpeningStatus.OPEN, utc.evaluate(everyNight, at(DayOfWeek.TUESDAY, 21, 0)))
        assertEquals(OpeningStatus.CLOSING_SOON, utc.evaluate(everyNight, at(DayOfWeek.WEDNESDAY, 3, 30)))
        assertEquals(OpeningStatus.CLOSED, utc.evaluate(everyNight, at(DayOfWeek.WEDNESDAY, 5, 0)))
    }

    @Test
    fun laterRuleReplacesTheDayAndAdjacentWindowsMerge() {
        val narrowedSunday = "Mo-Su 09:00-21:00; Su 10:00-18:00"
        assertEquals(OpeningStatus.CLOSED, utc.evaluate(narrowedSunday, at(DayOfWeek.SUNDAY, 9, 30)))
        assertEquals(OpeningStatus.OPEN, utc.evaluate(narrowedSunday, at(DayOfWeek.SUNDAY, 12, 0)))
        assertEquals(OpeningStatus.OPEN, utc.evaluate(narrowedSunday, at(DayOfWeek.MONDAY, 9, 30)))

        val sundayOff = "Mo-Su 18:00-02:00; Su off"
        assertEquals(OpeningStatus.CLOSED, utc.evaluate(sundayOff, at(DayOfWeek.MONDAY, 1, 0)))
        assertEquals(OpeningStatus.CLOSED, utc.evaluate(sundayOff, at(DayOfWeek.SUNDAY, 20, 0)))
        assertEquals(OpeningStatus.OPEN, utc.evaluate(sundayOff, at(DayOfWeek.SATURDAY, 20, 0)))

        val adjacent = "Mo-Fr 10:00-14:00,14:00-18:00"
        assertEquals(OpeningStatus.OPEN, utc.evaluate(adjacent, at(DayOfWeek.MONDAY, 13, 30)))
        assertEquals(OpeningStatus.CLOSING_SOON, utc.evaluate(adjacent, at(DayOfWeek.MONDAY, 17, 30)))
    }

    @Test
    fun closingSoonIsWithinFortyFiveMinutes() {
        val hours = "Mo-Fr 09:00-17:00"
        assertEquals(OpeningStatus.OPEN, utc.evaluate(hours, at(DayOfWeek.MONDAY, 16, 14)))
        assertEquals(OpeningStatus.CLOSING_SOON, utc.evaluate(hours, at(DayOfWeek.MONDAY, 16, 15)))
        assertEquals(OpeningStatus.CLOSING_SOON, utc.evaluate(hours, at(DayOfWeek.MONDAY, 16, 59)))
        assertEquals(OpeningStatus.CLOSED, utc.evaluate(hours, at(DayOfWeek.MONDAY, 17, 0)))
    }

    @Test
    fun offAndPublicHolidays() {
        assertEquals(OpeningStatus.CLOSED, utc.evaluate("off", at(DayOfWeek.MONDAY, 12, 0)))
        assertEquals(OpeningStatus.CLOSED, utc.evaluate("Su off", at(DayOfWeek.SUNDAY, 12, 0)))
        assertEquals(
            OpeningStatus.OPEN,
            utc.evaluate("Mo-Fr,PH 09:00-17:00", at(DayOfWeek.MONDAY, 10, 0)),
        )
        assertEquals(
            OpeningStatus.OPEN,
            utc.evaluate("Mo-Fr 09:00-17:00; PH off", at(DayOfWeek.TUESDAY, 11, 0)),
        )
        assertEquals(OpeningStatus.UNKNOWN, utc.evaluate("PH off", at(DayOfWeek.MONDAY, 11, 0)))
    }

    @Test
    fun malformedInputIsUnknownAndNeverThrows() {
        val now = at(DayOfWeek.MONDAY, 12, 0)
        assertEquals(OpeningStatus.UNKNOWN, utc.evaluate(null, now))
        assertEquals(OpeningStatus.UNKNOWN, utc.evaluate("", now))
        assertEquals(OpeningStatus.UNKNOWN, utc.evaluate("   ", now))
        assertEquals(OpeningStatus.UNKNOWN, utc.evaluate("banana", now))
        assertEquals(OpeningStatus.UNKNOWN, utc.evaluate("Mo-Fr sunrise-sunset", now))
        assertEquals(OpeningStatus.UNKNOWN, utc.evaluate("Mo-Fr 25:00-26:00", now))
        assertEquals(OpeningStatus.UNKNOWN, utc.evaluate("Mo-Fx 10:00-12:00", now))
        assertEquals(OpeningStatus.UNKNOWN, utc.evaluate("!!!", now))
    }

    @Test
    fun zoneAndClockAreHonored() {
        val instant = Instant.parse("2026-06-15T03:30:00Z")
        val newYork = ZoneId.of("America/New_York")
        val local = instant.atZone(newYork)
        assertEquals(DayOfWeek.SUNDAY, local.dayOfWeek)
        assertEquals(23, local.hour)
        assertEquals(30, local.minute)

        val clock = Clock.fixed(instant, newYork)
        val nyc = OsmOpeningHoursEvaluator(newYork, clock)
        val utc = OsmOpeningHoursEvaluator(ZoneOffset.UTC, clock)
        assertEquals(OpeningStatus.OPEN, nyc.evaluate("Su 18:00-02:00", clock.millis()))
        assertEquals(OpeningStatus.CLOSING_SOON, nyc.evaluate("Su 12:00-00:00", clock.millis()))
        assertEquals(OpeningStatus.CLOSED, utc.evaluate("Su 18:00-02:00", clock.millis()))
        assertEquals(OpeningStatus.OPEN, nyc.evaluateNow("Su 18:00-02:00"))
    }

    private fun at(day: DayOfWeek, hour: Int, minute: Int): Long {
        var date = LocalDate.of(2026, 6, 15)
        while (date.dayOfWeek != day) date = date.plusDays(1)
        return ZonedDateTime.of(date, LocalTime.of(hour, minute), ZoneOffset.UTC).toInstant().toEpochMilli()
    }
}
