package constellate.events.pc

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.atTime
import kotlinx.datetime.format.Padding
import kotlinx.datetime.format.char
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.uuid.Uuid

/** A date as the form writes it: `15.01.2027`. */
val TYPED_DAY = LocalDate.Format {
    day()
    char('.')
    monthNumber()
    char('.')
    year()
}

/** A time as the form writes it: `20:00`. */
val TYPED_TIME = LocalTime.Format {
    hour()
    char(':')
    minute()
}

// What is read may leave out a leading zero.
private val DAY_AS_TYPED = LocalDate.Format {
    day(Padding.NONE)
    char('.')
    monthNumber(Padding.NONE)
    char('.')
    year()
}
private val TIME_AS_TYPED = LocalTime.Format {
    hour(Padding.NONE)
    char(':')
    minute()
}

/** Something typed is no date or time; the message is for a person. */
class Unreadable(message: String) : Exception(message)

/** What is typed, as text, and the event it makes, or what cannot be read. */
data class EventForm(
    /** Of the event a save writes, so that saving twice makes one event. */
    val id: Uuid = Uuid.generateV7(),
    val title: String = "",
    val wholeDays: Boolean = false,
    val startDay: String = "",
    val startTime: String = "",
    /**
     * Left empty beside an end time, the event ends on its first day, or on the next one if that
     * time is earlier than the start's.
     */
    val endDay: String = "",
    val endTime: String = "",
    val place: String = "",
    val links: String = "",
    val note: String = "",
) {
    fun event(zone: TimeZone): Event {
        val dateless = Event(
            title = title.trim(),
            place = place.trim().ifEmpty { null },
            note = note.trim().ifEmpty { null },
            links = links.lines().map { it.trim() }.filter { it.isNotEmpty() },
        )
        val first = day(startDay, "start")
        if (wholeDays) {
            val last = if (endDay.isBlank()) null else day(endDay, "end")
            return dateless.copy(firstDay = first, lastDay = last)
        }
        val from = time(startTime, "start")
        val startsAt = instant(first, from, zone)
        if (endDay.isBlank() && endTime.isBlank()) return dateless.copy(startsAt = startsAt)
        val typedLast = if (endDay.isBlank()) null else day(endDay, "end")
        val until = time(endTime, "end")
        val last = typedLast ?: if (until < from) first.plus(1, DateTimeUnit.DAY) else first
        val endsAt = instant(last, until, zone)
        return dateless.copy(startsAt = startsAt, endsAt = endsAt)
    }

    // A time the clocks skip is moved on, and of one they show twice the first is meant.
    private fun instant(day: LocalDate, time: LocalTime, zone: TimeZone) =
        day.atTime(time).toInstant(zone, TransitionHandler.USE_OFFSET_BEFORE)

    private fun day(text: String, which: String) = DAY_AS_TYPED.parseOrNull(text.trim())
        ?: throw Unreadable("Type the $which date like 15.01.2027.")

    private fun time(text: String, which: String) = TIME_AS_TYPED.parseOrNull(text.trim())
        ?: throw Unreadable("Type the $which time like 20:00.")

    companion object {
        /** The form of an event that is there already. */
        fun of(id: Uuid, event: Event, zone: TimeZone): EventForm {
            val start = event.startsAt?.toLocalDateTime(zone)
            val end = event.endsAt?.toLocalDateTime(zone)
            val endDay = event.lastDay ?: end?.date?.takeIf { it != start?.date }
            return EventForm(
                id = id,
                title = event.title,
                wholeDays = start == null,
                startDay = TYPED_DAY.format(event.begins(zone).date),
                startTime = start?.let { TYPED_TIME.format(it.time) }.orEmpty(),
                endDay = endDay?.let(TYPED_DAY::format).orEmpty(),
                endTime = end?.let { TYPED_TIME.format(it.time) }.orEmpty(),
                place = event.place.orEmpty(),
                links = event.links.joinToString("\n"),
                note = event.note.orEmpty(),
            )
        }
    }
}
