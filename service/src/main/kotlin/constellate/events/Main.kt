package constellate.events

import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.callid.CallId
import io.ktor.server.plugins.callid.callIdMdc
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.request.path
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.serialization.json.Json
import org.flywaydb.core.Flyway
import org.postgresql.ds.PGSimpleDataSource
import java.util.UUID

/** Where the service's routes live; the contract's `servers` entry names it. */
const val BASE_PATH = "/events"

/** Starts the service with what the environment says. */
fun main() {
    val settings = Settings(System.getenv())
    embeddedServer(Netty, port = settings.port, host = "0.0.0.0") { standaloneEvents(settings) }
        .start(wait = true)
}

/**
 * The service as an application of its own, which the process and the tests run: what belongs to
 * a whole application, and [events] in it.
 *
 * Every response carries an `X-Request-ID` minted here and never read from the request, and every
 * log line of that request names it.
 */
fun Application.standaloneEvents(settings: Settings) {
    // Not Ktor's default Json, which is lenient and writes a `null` for every field left out.
    install(ContentNegotiation) { json(Json) }
    install(CallId) {
        generate { UUID.randomUUID().toString() }
        replyToHeader(HttpHeaders.XRequestId)
    }
    install(CallLogging) {
        callIdMdc("request_id")
        // A calendar's path holds the token.
        filter { "/calendar/" !in it.request.path() }
    }
    installErrorEnvelope()
    events(settings)
}

/**
 * The events' own part of an application: their tables brought up to date, their store, and their
 * routes under [BASE_PATH].
 *
 * An application that takes it in brings JSON with [Json]'s own settings, an error envelope that
 * maps [RuleViolated], [CopyAhead], `BadRequestException` and `PayloadTooLargeException`, and a
 * request log that leaves out the calendar's path.
 */
fun Application.events(settings: Settings) {
    val database = PGSimpleDataSource().apply {
        setURL(settings.databaseUrl)
        user = settings.databaseUser
        password = settings.databasePassword
    }
    Flyway.configure().dataSource(database).load().migrate()
    val store = EventStore(database)

    routing {
        route(BASE_PATH) {
            health()
            eventRoutes(store)
            calendar(store, settings.feedToken)
        }
    }
}
