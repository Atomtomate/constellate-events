package constellate.events

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.classic.spi.ThrowableProxyUtil
import ch.qos.logback.core.read.ListAppender
import com.atlassian.oai.validator.OpenApiInteractionValidator
import com.atlassian.oai.validator.model.Request
import com.atlassian.oai.validator.model.SimpleResponse
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.request
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.slf4j.LoggerFactory
import org.testcontainers.postgresql.PostgreSQLContainer
import java.sql.Connection
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

private const val TOKEN = "an-invented-token-for-the-tests-0123456789"
private const val CALENDAR = "/events/calendar/$TOKEN.ics"

private const val WALK = "01900000-0000-7000-8000-000000000001"
private const val FAIR = "01900000-0000-7000-8000-000000000002"
private const val SWAP = "01900000-0000-7000-8000-000000000003"

private const val TIMED = """{"title": "Lantern walk, invented; très long",
    "starts_at": "2030-03-14T18:00:00Z", "ends_at": "2030-03-14T20:30:00Z",
    "place": "Nowhere Hall", "note": "Bring a made-up lantern.",
    "links": ["https://example.org/walk", "http://example.net/map"]}"""
private const val WHOLE_DAYS =
    """{"title": "Imaginary fair", "first_day": "2030-04-01", "last_day": "2030-04-02"}"""
private const val ENDLESS = """{"title": "Sock swap", "starts_at": "2030-05-05T09:00:00Z"}"""

private val postgres by lazy { PostgreSQLContainer("postgres:17-alpine").apply { start() } }
// The validator would strip the base path from the contract's own `/events/{id}` as well, so it
// is told there is none and gets every path without it.
private val contract = OpenApiInteractionValidator
    .createForSpecificationUrl(System.getProperty("constellate.contract"))
    .withBasePathOverride("/")
    .build()

private fun contractReport(method: HttpMethod, path: String, answer: SimpleResponse.Builder) =
    contract.validateResponse(
        path.removePrefix(BASE_PATH),
        Request.Method.valueOf(method.value),
        answer.build(),
    )

private fun environment(token: String = TOKEN) = mapOf(
    "CONSTELLATE_EVENTS_DATABASE_URL" to postgres.jdbcUrl,
    "CONSTELLATE_EVENTS_DATABASE_USER" to postgres.username,
    "CONSTELLATE_EVENTS_DATABASE_PASSWORD" to postgres.password,
    "CONSTELLATE_EVENTS_FEED_TOKEN" to token,
)

private fun database(): Connection =
    DriverManager.getConnection(postgres.jdbcUrl, postgres.username, postgres.password)

private fun sql(statement: String) =
    database().use { it.createStatement().execute(statement) }

/** Runs a test against the whole service, on empty tables. */
private fun service(test: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
    application { standaloneEvents(Settings(environment())) }
    startApplication()
    sql("TRUNCATE event; UPDATE last_revision SET revision = 0")
    test()
}

/** Every request of these tests goes through here, so every answer is held to the contract. */
private suspend fun ApplicationTestBuilder.call(
    method: HttpMethod,
    path: String,
    body: String? = null,
    // The operation that describes the answer, where the request's own path has none.
    describedAs: Pair<HttpMethod, String> = method to path.substringBefore('?'),
    accept: String? = null,
): HttpResponse {
    val response = client.request(path) {
        this.method = method
        body?.let { setBody(it) }
        accept?.let { header(HttpHeaders.Accept, it) }
    }
    val answer = SimpleResponse.Builder.status(response.status.value)
        .withBody(response.bodyAsText())
    response.headers.forEach { name, values -> answer.withHeader(name, values) }
    val (asMethod, asPath) = describedAs
    val report = contractReport(asMethod, asPath, answer)
    assertFalse(report.hasErrors(), "${response.request.url}: ${report.messages}")
    return response
}

private suspend fun ApplicationTestBuilder.put(id: String, event: String) =
    call(HttpMethod.Put, "/events/events/$id", event)

private suspend fun ApplicationTestBuilder.delete(id: String) =
    call(HttpMethod.Delete, "/events/events/$id")

private suspend fun HttpResponse.json(): JsonObject =
    Json.parseToJsonElement(bodyAsText()).jsonObject

private fun parsed(json: String) = Json.parseToJsonElement(json).jsonObject

private suspend fun ApplicationTestBuilder.changes(query: String = "") =
    call(HttpMethod.Get, "/events/changes$query").json()

private fun JsonObject.items() = getValue("items").jsonArray.map { it.jsonObject }

private fun JsonObject.ids() = items().map { it.getValue("id").jsonPrimitive.content }

private fun JsonObject.text(name: String) = getValue(name).jsonPrimitive.content

private suspend fun HttpResponse.message() =
    json().getValue("error").jsonObject.text("message")

private suspend fun HttpResponse.statusAndCode() =
    status.value to json().getValue("error").jsonObject.text("code")

class EventsTest {
    @Test
    fun `an event comes back as it was put, timed or whole days`() = service {
        assertEquals(parsed(TIMED), put(WALK, TIMED).json())
        assertEquals(parsed(WHOLE_DAYS), put(FAIR, WHOLE_DAYS).json())
        val kept = changes().items().map { it.getValue("event") }
        assertEquals(listOf(parsed(TIMED), parsed(WHOLE_DAYS)), kept)
    }

    @Test
    fun `what breaks a rule is refused as rule_violated`() = service {
        val day = """"first_day": "2030-01-02""""
        val time = """"starts_at": "2030-01-02T10:00:00Z""""
        val broken = listOf(
            """{"title": " ", $day}""",
            """{"title": "x", $day, $time}""",
            """{"title": "x"}""",
            """{"title": "x", $day, "ends_at": "2030-01-02T11:00:00Z"}""",
            """{"title": "x", $time, "ends_at": "2030-01-02T09:00:00Z"}""",
            """{"title": "x", $time, "last_day": "2030-01-03"}""",
            """{"title": "x", $day, "last_day": "2030-01-01"}""",
            """{"title": "x", $day, "links": ["ftp://example.org/x"]}""",
            """{"title": "x", $day, "links": ["not an address"]}""",
            """{"title": "x", $day, "note": "a\u0000b"}""",
            // A whole day's calendar end is the day after it, which needs four digits too.
            """{"title": "x", "first_day": "9999-12-31"}""",
            """{"title": "x", "starts_at": "+12030-01-02T10:00:00Z"}""",
        )
        for (body in broken) {
            assertEquals(422 to "rule_violated", put(WALK, body).statusAndCode(), body)
        }
        val endFirst = put(WALK, """{"title": "x", $time, "ends_at": "2030-01-02T09:00:00Z"}""")
        assertEquals("The end is before the start.", endFirst.message())
        val lastFirst = put(WALK, """{"title": "x", $day, "last_day": "2030-01-01"}""")
        assertEquals("The last day is before the first day.", lastFirst.message())
        val notVersionSeven = put("01900000-0000-4000-8000-000000000001", WHOLE_DAYS)
        assertEquals(422 to "rule_violated", notVersionSeven.statusAndCode())
        assertEquals(emptyList(), changes().items())
    }

    @Test
    fun `what cannot be read is refused as invalid_request`() = service {
        val unreadable = listOf(
            "",
            """{"title": """,
            """{"title": 5, "first_day": "2030-01-02"}""",
            """{"title": null, "first_day": "2030-01-02"}""",
            """{"first_day": "2030-01-02"}""",
            """{"title": "x", "first_day": "2030-01-02", "colour": "blue"}""",
            """{"title": "x", "first_day": "2030-13-45"}""",
            """{"title": "x", "starts_at": "tomorrow"}""",
        )
        for (body in unreadable) {
            assertEquals(422 to "invalid_request", put(WALK, body).statusAndCode(), body)
        }
        assertEquals(422 to "invalid_request", put("seven", WHOLE_DAYS).statusAndCode())
        for (query in listOf("limit=0", "limit=201", "limit=ten", "after=-1")) {
            val answer = call(HttpMethod.Get, "/events/changes?$query")
            assertEquals(422 to "invalid_request", answer.statusAndCode(), query)
        }
        val health = HttpMethod.Get to "/events/health"
        val wrongMethod = call(HttpMethod.Post, "/events/health", describedAs = health)
        assertEquals(405 to "invalid_request", wrongMethod.statusAndCode())
    }

    @Test
    fun `a body over 4 KiB is refused`() = service {
        val long = """{"title": "${"x".repeat(4096)}", "first_day": "2030-01-02"}"""
        assertEquals(413 to "invalid_request", put(WALK, long).statusAndCode())
    }

    @Test
    fun `an error is the JSON envelope whatever the caller accepts`() = service {
        val html = call(HttpMethod.Get, "/events/changes", accept = "text/html")
        assertEquals(406 to "invalid_request", html.statusAndCode())
        val wrong = call(HttpMethod.Get, "/events/calendar/wrong.ics", accept = "text/calendar")
        assertEquals(404 to "not_found", wrong.statusAndCode())
    }

    @Test
    fun `put and delete can be repeated, and a put brings a deleted event back`() = service {
        assertEquals(200, put(WALK, TIMED).status.value)
        assertEquals(200, put(WALK, TIMED).status.value)
        assertEquals(204, delete(WALK).status.value)
        val afterDelete = changes()
        assertEquals(204, delete(WALK).status.value)
        assertEquals(afterDelete, changes())
        assertEquals(404 to "not_found", delete(FAIR).statusAndCode())
        put(WALK, WHOLE_DAYS)
        assertEquals(parsed(WHOLE_DAYS), changes().items().single().getValue("event"))
    }

    @Test
    fun `changes gives each change once, page by page, and reports a deletion`() = service {
        put(WALK, TIMED)
        put(FAIR, WHOLE_DAYS)
        put(SWAP, ENDLESS)
        put(WALK, TIMED)
        delete(FAIR)

        val page = call(HttpMethod.Get, "/events/changes")
        assertEquals("no-store", page.headers["Cache-Control"])
        val first = changes("?limit=2")
        assertEquals(listOf(SWAP, WALK), first.ids())
        assertEquals("true", first.text("more"))
        val second = changes("?limit=2&after=${first.text("next")}")
        assertEquals(listOf(FAIR), second.ids())
        assertEquals(JsonNull, second.items().single().getValue("event"))
        assertEquals("false", second.text("more"))
        val third = changes("?after=${second.text("next")}")
        assertEquals(emptyList(), third.ids())
        assertEquals(second.text("next"), third.text("next"))
    }

    @Test
    fun `a copy that is ahead of the service is told to start over`() = service {
        put(WALK, TIMED)
        val last = changes().text("next").toLong()
        assertEquals(emptyList(), changes("?after=$last").ids())
        val ahead = call(HttpMethod.Get, "/events/changes?after=${last + 1}")
        assertEquals(409 to "copy_ahead", ahead.statusAndCode())
    }

    @Test
    fun `a write that commits late is not skipped`() = service {
        database().use { late ->
            late.autoCommit = false
            late.createStatement().execute(
                """
                UPDATE last_revision SET revision = revision + 1;
                INSERT INTO event (id, revision, deleted, title, first_day, links)
                SELECT '$WALK', revision, false, 'Slow snail race', '2030-06-01', '{}'
                FROM last_revision
                """,
            )
            coroutineScope {
                val beside = async { put(FAIR, WHOLE_DAYS) }
                try {
                    // Either the write stands behind the open one, or it has gone past it.
                    withTimeout(5.seconds) {
                        while (!beside.isCompleted && !aWriteWaits()) delay(10)
                    }
                    assertEquals(emptyList(), changes().ids())
                } finally {
                    late.commit()
                }
                withTimeout(5.seconds) { beside.await() }
            }
        }
        assertEquals(listOf(WALK, FAIR), changes().ids())
    }

    @Test
    fun `the calendar shows timed and whole-day events`() = service {
        assertContains(call(HttpMethod.Get, CALENDAR).bodyAsText(), "BEGIN:VCALENDAR")
        put(WALK, TIMED)
        put(FAIR, WHOLE_DAYS)
        put(SWAP, ENDLESS)
        val gone = "01900000-0000-7000-8000-000000000004"
        put(gone, """{"title": "Cancelled kite day", "first_day": "2030-07-01"}""")
        delete(gone)

        val answer = call(HttpMethod.Get, CALENDAR)
        assertEquals("text/calendar; charset=UTF-8", answer.headers["Content-Type"])
        assertEquals("no-store", answer.headers["Cache-Control"])
        // Long lines are folded; unfold before looking into them.
        val text = answer.bodyAsText().replace("\r\n ", "")
        val events = text.split("BEGIN:VEVENT").drop(1).associateBy { block ->
            block.lines().single { it.startsWith("UID:") }.removePrefix("UID:")
        }
        assertEquals(setOf(WALK, FAIR, SWAP), events.keys)
        val walk = events.getValue(WALK).lines()
        assertContains(walk, "SUMMARY:Lantern walk\\, invented\\; très long")
        assertContains(walk, "DTSTART:20300314T180000Z")
        assertContains(walk, "DTEND:20300314T203000Z")
        assertContains(walk, "LOCATION:Nowhere Hall")
        assertContains(
            walk,
            "DESCRIPTION:Bring a made-up lantern.\\nhttps://example.org/walk\\n" +
                "http://example.net/map",
        )
        val fair = events.getValue(FAIR).lines()
        assertContains(fair, "DTSTART;VALUE=DATE:20300401")
        assertContains(fair, "DTEND;VALUE=DATE:20300403")
        assertFalse("DTEND" in events.getValue(SWAP))
    }

    @Test
    fun `a wrong token is the same 404 as an unknown path`() = service {
        val calendar = HttpMethod.Get to CALENDAR
        val wrong = "/events/calendar/${TOKEN.dropLast(1)}x.ics"
        val refused = call(HttpMethod.Get, wrong, describedAs = calendar)
        val unknown = call(HttpMethod.Get, "/events/nothing-here", describedAs = calendar)
        assertEquals(404 to "not_found", refused.statusAndCode())
        assertEquals(unknown.bodyAsText(), refused.bodyAsText())
    }

    @Test
    fun `the token is in no log line, whether the calendar answers or fails`() = service {
        val log = ListAppender<ILoggingEvent>().apply { start() }
        val root = LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME) as Logger
        root.addAppender(log)
        try {
            call(HttpMethod.Get, CALENDAR)
            sql("ALTER TABLE event RENAME TO elsewhere")
            try {
                val failed = call(HttpMethod.Get, CALENDAR)
                assertEquals(500 to "internal_error", failed.statusAndCode())
            } finally {
                sql("ALTER TABLE elsewhere RENAME TO event")
            }
            call(HttpMethod.Get, "/events/health")
            // A request's line is written after its answer has left.
            withTimeout(5.seconds) {
                while (log.lines().none { "/events/health" in it }) delay(10)
            }
        } finally {
            root.detachAppender(log)
        }
        assertTrue(log.lines().any { "Unhandled error" in it })
        assertEquals(emptyList(), log.lines().filter { TOKEN in it })
    }

    @Test
    fun `the service does not start on a short token or a missing value`() {
        assertFailsWith<IllegalArgumentException> { Settings(environment("a".repeat(31))) }
        assertFailsWith<IllegalArgumentException> {
            Settings(environment() - "CONSTELLATE_EVENTS_DATABASE_PASSWORD")
        }
    }

    @Test
    fun `the contract check fails on an answer the file does not allow`() {
        fun allows(event: String, requestId: Boolean = true): Boolean {
            val answer = SimpleResponse.Builder.status(200)
                .withContentType("application/json")
                .withHeader("Cache-Control", "no-store")
                .withBody(
                    """{"items": [{"id": "$WALK", "revision": 1, "event": $event}],
                        "next": 1, "more": false}""",
                )
            if (requestId) answer.withHeader("X-Request-ID", "any")
            return !contractReport(HttpMethod.Get, "/events/changes", answer).hasErrors()
        }
        assertTrue(allows(WHOLE_DAYS))
        assertTrue(allows("null"))
        assertFalse(allows("""{"title": 5}"""))
        assertFalse(allows("""{"title": "x", "colour": "blue"}"""))
        assertFalse(allows(WHOLE_DAYS, requestId = false))
    }

    private fun aWriteWaits() = database().use {
        val waiting = "SELECT 1 FROM pg_stat_activity WHERE wait_event_type = 'Lock'"
        it.createStatement().executeQuery(waiting).next()
    }

    private fun ListAppender<ILoggingEvent>.lines() = synchronized(this) { list.toList() }.map {
        val thrown = it.throwableProxy?.let(ThrowableProxyUtil::asString).orEmpty()
        "${it.formattedMessage} ${it.mdcPropertyMap} $thrown"
    }
}
