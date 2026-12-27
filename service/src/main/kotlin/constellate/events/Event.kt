package constellate.events

import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.net.URI
import java.net.URISyntaxException
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/** Something with a date: a time, or whole days. */
@Serializable
data class Event(
    val title: String,
    @SerialName("starts_at") val startsAt: Instant? = null,
    @SerialName("ends_at") val endsAt: Instant? = null,
    @SerialName("first_day") val firstDay: LocalDate? = null,
    /** The last day of the event, included. */
    @SerialName("last_day") val lastDay: LocalDate? = null,
    val place: String? = null,
    val note: String? = null,
    val links: List<String> = emptyList(),
) {
    init {
        rule(title.isNotBlank(), "The title is blank.")
        rule((startsAt == null) != (firstDay == null), "Give either starts_at or first_day.")
        rule(endsAt == null || startsAt != null, "An end time needs a start time.")
        rule(
            endsAt == null || startsAt == null || endsAt >= startsAt,
            "The end is before the start.",
        )
        rule(lastDay == null || firstDay != null, "A last day needs a first day.")
        rule(
            lastDay == null || firstDay == null || lastDay >= firstDay,
            "The last day is before the first day.",
        )
        rule(links.all(::isWebAddress), "A link is not an http or https address.")
        // Postgres keeps no NUL, and a calendar writes four digits for a year, also for the day
        // after the last one.
        rule(listOfNotNull(title, place, note).none { '\u0000' in it }, "A text holds a NUL.")
        rule(
            listOfNotNull(startsAt, endsAt).all { it in INSTANTS } &&
                listOfNotNull(firstDay, lastDay).all { it in DAYS },
            "A year is outside 0001 to 9998.",
        )
    }
}

private val INSTANTS =
    Instant.parse("0001-01-01T00:00:00Z")..Instant.parse("9998-12-31T23:59:59Z")
private val DAYS = LocalDate(1, 1, 1)..LocalDate(9998, 12, 31)

/** Refuses an id that is no UUIDv7, the kind a caller mints for a new event. */
fun requireEventId(id: Uuid) =
    rule(id.toJavaUuid().let { it.version() == 7 && it.variant() == 2 }, "The id is no UUIDv7.")

private fun rule(holds: Boolean, message: String) {
    if (!holds) throw RuleViolated(message)
}

private fun isWebAddress(link: String): Boolean {
    val address = try {
        URI(link)
    } catch (_: URISyntaxException) {
        return false
    }
    return address.scheme?.lowercase() in setOf("http", "https") && address.rawAuthority != null
}
