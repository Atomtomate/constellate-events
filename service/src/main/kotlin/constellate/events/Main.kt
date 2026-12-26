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
    embeddedServer(Netty, port = settings.port, host = "0.0.0.0") { events(settings) }
        .start(wait = true)
}

/**
 * The whole service as one Ktor module, so that a test runs what the process runs. It brings the
 * database's tables up to date first.
 *
 * Every response carries an `X-Request-ID` minted here and never read from the request, and every
 * log line of that request names it.
 */
fun Application.events(settings: Settings) {
    val database = PGSimpleDataSource().apply {
        setURL(settings.databaseUrl)
        user = settings.databaseUser
        password = settings.databasePassword
    }
    Flyway.configure().dataSource(database).load().migrate()
    val store = EventStore(database)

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
    routing {
        route(BASE_PATH) {
            health()
            eventRoutes(store)
            calendar(store, settings.feedToken)
        }
    }
}
