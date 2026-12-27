package constellate.events.pc

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

private val FAIR = Event("Imaginary fair", firstDay = LocalDate(2030, 4, 1))
private val SWAP = Event("Sock swap", startsAt = Instant.parse("2030-05-05T09:00:00Z"))
private val RACE = Event("Slow snail race", firstDay = LocalDate(2030, 6, 1))

/** The trial's service, with the ways of failing that a real one has. */
private class Flaky(var service: TrialService = TrialService()) : EventsService {
    /** Gives one change a page, and no more pages once this many were given. */
    var pagesLeft: Int? = null
    var answers = true
    var setBack = false
    /** Set back even as seen from the start. */
    var stillAhead = false
    var garbled = false
    var refusal: String? = null
    var puts = 0

    override suspend fun put(id: Uuid, event: Event) {
        puts++
        if (!answers) throw IOException("cut off")
        if (garbled) throw NotUnderstood()
        refusal?.let { throw Refused(it) }
        service.put(id, event)
    }

    override suspend fun delete(id: Uuid) = service.delete(id)

    override suspend fun changes(after: Long): ChangesPage {
        if (setBack && after > 0 || stillAhead) throw CopyAhead()
        if (garbled) throw NotUnderstood()
        val all = service.changes(after)
        val left = pagesLeft ?: return all
        if (left == 0) throw IOException("cut off")
        pagesLeft = left - 1
        val first = all.items.take(1)
        return ChangesPage(first, first.single().revision, more = all.items.size > 1)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class EventsTest {
    @TempDir
    lateinit var folder: Path

    private val service = Flaky()

    /** Runs the syncing on virtual time, from its first sync on. */
    private fun syncing(test: suspend TestScope.(Events) -> Unit) = runTest {
        EventsCopy(folder.resolve("events.sqlite")).use { copy ->
            val io = StandardTestDispatcher(testScheduler)
            val events = Events(copy, service, TimeZone.UTC, io)
            val job = launch { events.keepUpToDate() }
            runCurrent()
            test(events)
            job.cancel()
        }
    }

    private fun TestScope.nextSync() {
        advanceTimeBy(30.seconds)
        runCurrent()
    }

    private fun Events.titles() = state.value.events.values.map { it.title }.toSet()

    @Test
    fun `an event is coming until it is over`() {
        val now = Instant.parse("2030-05-05T12:00:00Z")
        fun at(time: String) = Instant.parse("2030-05-05T$time:00Z")
        val events = listOf(
            Event("ran out", startsAt = at("09:00"), endsAt = at("11:00")),
            Event("running", startsAt = at("09:00"), endsAt = at("13:00")),
            Event("no end, today", startsAt = at("10:00")),
            Event("last day today", firstDay = LocalDate(2030, 5, 3), lastDay = now.date()),
            Event("yesterday", firstDay = LocalDate(2030, 5, 4)),
        ).associateBy { Uuid.generateV7() }
        val state = EventsState(events, TimeZone.UTC, now, fetchedAt = null, connected = null)

        fun titles(past: Boolean) = state.listed(past).map { it.second.title }
        assertEquals(listOf("last day today", "running", "no end, today"), titles(past = false))
        assertEquals(listOf("ran out", "yesterday"), titles(past = true))
    }

    private fun Instant.date() = toLocalDateTime(TimeZone.UTC).date

    @Test
    fun `changes and deletions made elsewhere arrive, and stay in the copy`() = syncing { events ->
        val fair = Uuid.generateV7()
        service.service.put(fair, FAIR)
        service.service.put(Uuid.generateV7(), SWAP)
        nextSync()
        assertEquals(setOf("Imaginary fair", "Sock swap"), events.titles())

        service.service.delete(fair)
        nextSync()
        assertEquals(setOf("Sock swap"), events.titles())

        EventsCopy(folder.resolve("events.sqlite")).use {
            assertEquals(listOf(SWAP), it.events().values.toList())
            assertEquals(3, it.position())
        }
    }

    @Test
    fun `a connection lost between two pages leaves the list as it was`() = syncing { events ->
        val fair = Uuid.generateV7()
        service.service.put(fair, FAIR)
        nextSync()
        val before = events.state.value

        service.service.delete(fair)
        service.service.put(Uuid.generateV7(), SWAP)
        service.pagesLeft = 1
        nextSync()

        assertEquals(false, events.state.value.connected)
        assertEquals(before.events, events.state.value.events)
        assertEquals(before.fetchedAt, events.state.value.fetchedAt)
        service.pagesLeft = null
        nextSync()
        assertEquals(setOf("Sock swap"), events.titles())
    }

    @Test
    fun `after the service was set back the old copy is kept and all is fetched anew`() =
        syncing { events ->
            service.service.put(Uuid.generateV7(), FAIR)
            service.service.put(Uuid.generateV7(), SWAP)
            nextSync()

            service.service = TrialService().apply { put(Uuid.generateV7(), RACE) }
            service.setBack = true
            nextSync()

            assertEquals(setOf("Slow snail race"), events.titles())
            val old = assertNotNull(events.state.value.oldCopy)
            assert(old.exists())
            EventsCopy(old).use { assertEquals(2, it.events().size) }
        }

    @Test
    fun `a save without an answer is not repeated by itself`() = syncing { events ->
        service.answers = false
        val form = EventForm(title = "Kite day", wholeDays = true, startDay = "01.07.2030")

        assertNotNull(events.save(form))
        service.answers = true
        advanceTimeBy(5.minutes)
        runCurrent()

        assertEquals(1, service.puts)
        assertEquals(emptySet(), events.titles())
        // Saving again is the person's doing, and writes the same event.
        assertEquals(null, events.save(form))
        assertEquals(setOf(form.id), events.state.value.events.keys)
    }

    @Test
    fun `an answer that is not understood keeps the list, and is tried again`() =
        syncing { events ->
            service.service.put(Uuid.generateV7(), FAIR)
            nextSync()

            // Also as the second fetch, the one from the start after a set-back.
            service.garbled = true
            service.setBack = true
            nextSync()

            assertEquals(false, events.state.value.connected)
            assertEquals(true, events.state.value.notUnderstood)
            assertEquals(null, events.state.value.oldCopy)
            assertEquals(setOf("Imaginary fair"), events.titles())
            val form = EventForm(title = "Kite day", wholeDays = true, startDay = "01.07.2030")
            assertContains(events.save(form).orEmpty(), "not understood")

            service.garbled = false
            service.setBack = false
            nextSync()
            assertEquals(true, events.state.value.connected)
            assertEquals(false, events.state.value.notUnderstood)
        }

    @Test
    fun `a set-back reported even from the start keeps the copy`() = syncing { events ->
        service.service.put(Uuid.generateV7(), FAIR)
        nextSync()
        service.stillAhead = true
        nextSync()

        assertEquals(true, events.state.value.notUnderstood)
        assertEquals(null, events.state.value.oldCopy)
        assertEquals(setOf("Imaginary fair"), events.titles())
    }

    @Test
    fun `what the service refuses is told to the one who saves`() = syncing { events ->
        service.service.put(Uuid.generateV7(), FAIR)
        nextSync()
        service.refusal = "An invented refusal."
        val form = EventForm(title = "Kite day", wholeDays = true, startDay = "01.07.2030")

        assertEquals("An invented refusal.", events.save(form))
        assertEquals(setOf("Imaginary fair"), events.titles())
    }
}
