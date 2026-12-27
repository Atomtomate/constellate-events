package constellate.events.pc

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toLocalDateTime
import java.io.IOException
import java.nio.file.Path
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** What the window shows of the events. */
data class EventsState(
    val events: Map<Uuid, Event>,
    val zone: TimeZone,
    val now: Instant,
    /** When the list was last up to date. */
    val fetchedAt: Instant?,
    /** Whether the last try reached the service; null before the first. */
    val connected: Boolean?,
    /** Where the copy lies that was set aside after the service had been set back. */
    val oldCopy: Path? = null,
    /** Whether the last try was answered in a way the program does not understand. */
    val notUnderstood: Boolean = false,
)

/** When the event begins on the clock of [zone]; whole days begin at midnight. */
fun Event.begins(zone: TimeZone): LocalDateTime =
    startsAt?.toLocalDateTime(zone) ?: firstDay!!.atTime(0, 0)

/** The coming events in their order, or with [past] those that are over, the latest first. */
fun EventsState.listed(past: Boolean): List<Pair<Uuid, Event>> {
    val today = now.toLocalDateTime(zone).date
    val wanted = events.toList().filter { (_, event) ->
        // An event without an end counts until its day is over.
        val over = event.endsAt?.let { it < now }
            ?: ((event.lastDay ?: event.begins(zone).date) < today)
        over == past
    }
    val ordered = wanted.sortedBy { (_, event) -> event.begins(zone) }
    return if (past) ordered.asReversed() else ordered
}

/** What the window can ask to have done. Each returns what to tell a person when it failed. */
interface EventsActions {
    suspend fun save(form: EventForm): String?

    suspend fun delete(id: Uuid): String?
}

/** What the program can do with events: show the copy, keep it up to date, save and delete. */
class Events(
    private val copy: EventsCopy,
    private val service: EventsService,
    private val zone: TimeZone,
    /** Where the copy and the service are called, away from the drawing. */
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : EventsActions {
    private val oneAtATime = Mutex()
    private val current = MutableStateFlow(
        EventsState(copy.events(), zone, Clock.System.now(), copy.fetchedAt(), connected = null),
    )
    val state = current.asStateFlow()

    /** Brings the copy up to date every 30 seconds, until cancelled. */
    suspend fun keepUpToDate(): Nothing {
        while (true) {
            oneAtATime.withLock { sync() }
            delay(30.seconds)
        }
    }

    override suspend fun save(form: EventForm): String? {
        val event = try {
            form.event(zone)
        } catch (e: Unreadable) {
            return e.message
        }
        return write { service.put(form.id, event) }
    }

    override suspend fun delete(id: Uuid): String? = write { service.delete(id) }

    // A write that got no answer is not repeated here: it could bring back an event that was
    // deleted in between.
    private suspend fun write(call: suspend () -> Unit): String? = oneAtATime.withLock {
        val failure = withContext(io) {
            try {
                call()
                null
            } catch (e: Refused) {
                e.message
            } catch (_: NotUnderstood) {
                "The answer was not understood, so this may not have arrived. " +
                    "The program may need an update."
            } catch (_: IOException) {
                "No answer from the service, so this may not have arrived. Try again."
            }
        }
        sync()
        failure
    }

    private suspend fun sync() = withContext(io) {
        var setBack = false
        var notUnderstood = false
        // Every page is here before the copy changes, so it never holds half of them.
        val changes = try {
            try {
                everyChangeAfter(copy.position())
            } catch (_: CopyAhead) {
                setBack = true
                everyChangeAfter(0)
            }
        } catch (e: IOException) {
            notUnderstood = e is NotUnderstood
            null
        } catch (_: CopyAhead) {
            // From the second fetch: nothing is ahead of the start, so this makes no sense.
            notUnderstood = true
            null
        }
        val now = Clock.System.now()
        var oldCopy = current.value.oldCopy
        if (changes != null) {
            if (setBack) oldCopy = copy.setAside()
            copy.apply(changes.items, changes.next, now)
        }
        current.value = EventsState(
            copy.events(), zone, now, copy.fetchedAt(), connected = changes != null, oldCopy,
            notUnderstood,
        )
    }

    private suspend fun everyChangeAfter(after: Long): ChangesPage {
        var page = service.changes(after)
        val items = page.items.toMutableList()
        while (page.more) {
            page = service.changes(page.next)
            items += page.items
        }
        return ChangesPage(items, page.next, more = false)
    }
}
