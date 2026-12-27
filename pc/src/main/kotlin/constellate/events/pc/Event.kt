package constellate.events.pc

import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Something with a date, as the contract writes it. */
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
)

/** One event as it stands since a revision, or its deletion. */
@Serializable
data class Change(val id: Uuid, val revision: Long, val event: Event?)

/** Some changes, and where to go on. */
@Serializable
data class ChangesPage(val items: List<Change>, val next: Long, val more: Boolean)
