package constellate.events.pc

import com.sun.net.httpserver.HttpServer
import constellate.events.Settings
import constellate.events.standaloneEvents
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.testcontainers.postgresql.PostgreSQLContainer
import java.net.InetSocketAddress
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
        // Of an id it never kept the service says not found, and that is done too.
        service.delete(Uuid.generateV7())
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
    fun `an answer that cannot be read is NotUnderstood`(): Unit = runBlocking {
        var answer = 200 to ""
        val other = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        other.createContext("/") {
            it.sendResponseHeaders(answer.first, 0)
            it.responseBody.use { body -> body.write(answer.second.toByteArray()) }
        }
        other.start()
        val foreign = HttpEventsService("http://127.0.0.1:${other.address.port}")
        val unreadable = listOf(
            200 to "<p>Some other page</p>",
            200 to """{"items":[],"next":0,"more":false,"colour":"red"}""",
            404 to "<p>Nothing here</p>",
            404 to """{"error":{"code":"not_found","message":"No such event."}}""",
        )
        for (next in unreadable) {
            answer = next
            assertFailsWith<NotUnderstood> { foreign.changes(0) }
        }
        answer = 200 to "<p>Some other page</p>"
        val fair = Event("Imaginary fair", firstDay = LocalDate(2030, 4, 1))
        assertFailsWith<NotUnderstood> { foreign.put(Uuid.generateV7(), fair) }
        answer = 409 to """{"error":{"code":"copy_ahead","message":"Too far."}}"""
        assertFailsWith<NotUnderstood> { foreign.put(Uuid.generateV7(), fair) }
        assertFailsWith<NotUnderstood> { foreign.delete(Uuid.generateV7()) }
        other.stop(0)
    }

    @Test
    fun `a position the service never reached is CopyAhead`(): Unit = runBlocking {
        assertFailsWith<CopyAhead> { service.changes(Long.MAX_VALUE) }
    }
}
