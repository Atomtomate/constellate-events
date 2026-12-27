package constellate.events.pc

import constellate.events.Settings
import constellate.events.standaloneEvents
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.testcontainers.postgresql.PostgreSQLContainer
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** The real service on a real port, with its own Postgres; both last as long as the tests. */
private val address by lazy {
    val postgres = PostgreSQLContainer("postgres:17-alpine").apply { start() }
    val settings = Settings(
        mapOf(
            "CONSTELLATE_EVENTS_DATABASE_URL" to postgres.jdbcUrl,
            "CONSTELLATE_EVENTS_DATABASE_USER" to postgres.username,
            "CONSTELLATE_EVENTS_DATABASE_PASSWORD" to postgres.password,
            "CONSTELLATE_EVENTS_FEED_TOKEN" to "an-invented-token-for-the-tests-0123456789",
        ),
    )
    val server = embeddedServer(Netty, port = 0, host = "127.0.0.1") { standaloneEvents(settings) }
    server.start()
    val port = runBlocking { server.engine.resolvedConnectors().first().port }
    "http://127.0.0.1:$port"
}

class HttpEventsServiceTest {
    private val service = HttpEventsService(address)

    @Test
    fun `what is written, changed and deleted comes back as changes`() = runBlocking {
        val walk = Uuid.generateV7()
        val fair = Uuid.generateV7()
        val timed = Event(
            "Lantern walk, invented; très long",
            startsAt = Instant.parse("2030-03-14T18:00:00Z"),
            endsAt = Instant.parse("2030-03-14T20:30:00Z"),
            place = "Nowhere Hall",
            note = "Bring a made-up lantern.",
            links = listOf("https://example.org/walk"),
        )
        val days = Event(
            "Imaginary fair",
            firstDay = LocalDate(2030, 4, 1),
            lastDay = LocalDate(2030, 4, 2),
        )

        service.put(walk, timed)
        service.put(fair, days)
        val written = service.changes(0)
        assertEquals(listOf(timed, days), written.items.map { it.event })

        service.put(walk, timed.copy(title = "Lantern walk, moved"))
        service.delete(fair)
        val since = service.changes(written.next)
        assertEquals(listOf(walk, fair), since.items.map { it.id })
        assertEquals(listOf("Lantern walk, moved", null), since.items.map { it.event?.title })
        assertEquals(false, since.more)
    }

    @Test
    fun `what the service refuses arrives in its own words`(): Unit = runBlocking {
        val blank = Event(" ", firstDay = LocalDate(2030, 1, 2))
        val rule = assertFailsWith<Refused> { service.put(Uuid.generateV7(), blank) }
        assertEquals("The title is blank.", rule.message)

        val long = blank.copy(title = "Long", note = "x".repeat(4096))
        val size = assertFailsWith<Refused> { service.put(Uuid.generateV7(), long) }
        assertContains(size.message.orEmpty(), "4096")
    }

    @Test
    fun `a position the service never reached is CopyAhead`(): Unit = runBlocking {
        assertFailsWith<CopyAhead> { service.changes(Long.MAX_VALUE) }
    }
}
