package constellate.events

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.bodylimit.RequestBodyLimit
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.put
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.uuid.Uuid

/** One page of `GET /changes`: the changes, what to ask after next, and whether more wait. */
@Serializable
data class ChangesPage(val items: List<Change>, val next: Long, val more: Boolean)

/** The most a body that is read may hold (Constellate's convention). */
private const val MAX_BODY_BYTES = 4096L

/** The events and their changes, as the contract (service/openapi.yaml) describes them. */
fun Route.eventRoutes(store: EventStore) {
    put("/events/{id}") {
        val id = call.eventId()
        requireEventId(id)
        call.respond(store.put(id, call.receiveEvent()))
    }.install(RequestBodyLimit) { bodyLimit { MAX_BODY_BYTES } }
    delete("/events/{id}") {
        val known = store.delete(call.eventId())
        call.respond(if (known) HttpStatusCode.NoContent else HttpStatusCode.NotFound)
    }
    get("/changes") {
        val after = call.number("after", default = 0, 0..Long.MAX_VALUE)
        val limit = call.number("limit", default = 50, 1..200L).toInt()
        // One more than the page, to know whether another page waits.
        val changes = store.changes(after, limit + 1)
        val items = changes.take(limit)
        val next = items.lastOrNull()?.revision ?: after
        call.response.header(HttpHeaders.CacheControl, "no-store")
        call.respond(ChangesPage(items, next, more = changes.size > limit))
    }
}

private fun ApplicationCall.eventId(): Uuid =
    Uuid.parseOrNull(parameters["id"]!!) ?: throw BadRequestException("The id is no UUID.")

private suspend fun ApplicationCall.receiveEvent(): Event {
    val body = receiveText()
    return try {
        Json.decodeFromString<Event>(body)
    } catch (e: IllegalArgumentException) {
        // Broken JSON, a wrong type, an unknown field and an unreadable date all arrive as this.
        throw BadRequestException("The body cannot be read as an event.", e)
    }
}

private fun ApplicationCall.number(name: String, default: Long, range: LongRange): Long {
    val text = request.queryParameters[name] ?: return default
    return text.toLongOrNull()?.takeIf { it in range }
        ?: throw BadRequestException("$name is no number from ${range.first} to ${range.last}.")
}
