package constellate.events

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import java.security.MessageDigest

/** `GET /calendar/{token}.ics`: every event, for whoever knows the token. */
fun Route.calendar(store: EventStore, token: String) {
    get("/calendar/{token}.ics") {
        val given = call.parameters["token"]!!
        // Takes as long for a near miss as for a far one.
        if (MessageDigest.isEqual(given.toByteArray(), token.toByteArray())) {
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respondText(calendarOf(store.all()), ContentType("text", "calendar"))
        } else {
            call.respond(HttpStatusCode.NotFound)
        }
    }
}
