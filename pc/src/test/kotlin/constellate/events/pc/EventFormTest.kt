package constellate.events.pc

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Instant

private val BERLIN = TimeZoneContext.System.get("Europe/Berlin")

private fun instant(text: String) = Instant.parse(text)

class EventFormTest {
    @Test
    fun `typed times are times of the given zone, summer and winter`() {
        val winter = EventForm(title = "Lantern walk", startDay = "15.01.2027", startTime = "20:00")
        val summer = winter.copy(startDay = "5.7.2027", startTime = "8:05", endTime = "23:00")

        assertEquals(instant("2027-01-15T19:00:00Z"), winter.event(BERLIN).startsAt)
        assertEquals(null, winter.event(BERLIN).endsAt)
        assertEquals(instant("2027-07-05T06:05:00Z"), summer.event(BERLIN).startsAt)
        // An end time alone ends on the first day.
        assertEquals(instant("2027-07-05T21:00:00Z"), summer.event(BERLIN).endsAt)
    }

    @Test
    fun `an event over midnight ends on its own day, and reads back as it was typed`() {
        val night = EventForm(
            title = "Night hike",
            startDay = "31.01.2027",
            startTime = "22:00",
            endDay = "01.02.2027",
            endTime = "01:30",
            place = "Nowhere Hall",
            links = "https://example.org/hike\nhttps://example.org/map",
            note = "Bring a made-up lantern.",
        )

        val event = night.event(BERLIN)

        assertEquals(instant("2027-02-01T00:30:00Z"), event.endsAt)
        assertEquals(night, EventForm.of(night.id, event, BERLIN))
    }

    @Test
    fun `an end time earlier than the start is on the next day, unless a date is typed`() {
        val night = EventForm(
            title = "Night hike",
            startDay = "31.01.2027",
            startTime = "22:00",
            endTime = "01:00",
        )

        assertEquals(instant("2027-02-01T00:00:00Z"), night.event(BERLIN).endsAt)
        val typed = night.copy(endDay = "31.01.2027")
        assertEquals(instant("2027-01-31T00:00:00Z"), typed.event(BERLIN).endsAt)
    }

    @Test
    fun `whole days have no time, and blank fields are left out`() {
        val days = EventForm(
            title = " Imaginary fair ",
            wholeDays = true,
            startDay = "01.04.2027",
            startTime = "left over",
            endDay = "02.04.2027",
            place = " ",
            links = "\n",
        )

        val expected = Event(
            "Imaginary fair",
            firstDay = LocalDate(2027, 4, 1),
            lastDay = LocalDate(2027, 4, 2),
        )
        assertEquals(expected, days.event(BERLIN))
    }

    @Test
    fun `what cannot be read is said in words`() {
        val good = EventForm(title = "x", startDay = "15.01.2027", startTime = "20:00")
        val unreadable = listOf(
            good.copy(startDay = "") to "Type the start date like 15.01.2027.",
            good.copy(startDay = "31.02.2027") to "Type the start date like 15.01.2027.",
            good.copy(startTime = "8 pm") to "Type the start time like 20:00.",
            good.copy(endDay = "soon") to "Type the end date like 15.01.2027.",
            good.copy(endDay = "16.01.2027") to "Type the end time like 20:00.",
        )
        for ((form, words) in unreadable) {
            assertEquals(words, assertFailsWith<Unreadable> { form.event(BERLIN) }.message)
        }
    }
}
