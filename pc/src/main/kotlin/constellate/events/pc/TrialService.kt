package constellate.events.pc

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlin.uuid.Uuid

/**
 * A stand-in that keeps made-up events until the program closes, for trying the program without a
 * server.
 */
class TrialService : EventsService {
    private val latest = mutableMapOf<Uuid, Change>()
    private var revision = 0L

    override suspend fun put(id: Uuid, event: Event) = keep(id, event)

    override suspend fun delete(id: Uuid) = keep(id, null)

    override suspend fun changes(after: Long): ChangesPage {
        val items = latest.values.filter { it.revision > after }.sortedBy { it.revision }
        return ChangesPage(items, revision, more = false)
    }

    private fun keep(id: Uuid, event: Event?) {
        latest[id] = Change(id, ++revision, event)
    }
}

/** Invented events around [today], for the trial to start with. */
fun trialEvents(today: LocalDate, zone: TimeZone): List<Event> {
    fun day(ahead: Int) = today.plus(ahead, DateTimeUnit.DAY)
    fun at(ahead: Int, hour: Int, minute: Int = 0) = day(ahead)
        .atTime(LocalTime(hour, minute))
        .toInstant(zone, TransitionHandler.USE_OFFSET_BEFORE)

    return listOf(
        Event("Board games at Milo's", at(2, 19), at(2, 23), place = "Milo's flat"),
        Event(
            "Concert: The Paper Lanterns",
            at(8, 20),
            place = "Old Mill, Exampletown",
            note = "Doors at 19:00",
            links = listOf("https://tickets.example.org/lanterns"),
        ),
        Event("Trip to the lake", firstDay = day(16), lastDay = day(17)),
        Event("Pottery class", at(27, 18, 30), at(27, 20), place = "Community centre"),
        Event("Spring market", firstDay = day(38), place = "Market square"),
        Event("Lantern walk", at(-12, 18), at(-12, 20, 30), place = "Nowhere Hall"),
    )
}
