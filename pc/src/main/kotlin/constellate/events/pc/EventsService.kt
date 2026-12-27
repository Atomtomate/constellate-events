package constellate.events.pc

import kotlinx.coroutines.future.await
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpRequest.BodyPublishers
import java.net.http.HttpResponse.BodyHandlers
import java.time.Duration
import kotlin.uuid.Uuid

/** The three calls the program makes. An [IOException] means that no usable answer came. */
interface EventsService {
    suspend fun put(id: Uuid, event: Event)

    suspend fun delete(id: Uuid)

    /** One page of the changes after the revision [after]. */
    suspend fun changes(after: Long): ChangesPage
}

/** The service said no; its message is for a person. */
class Refused(message: String) : Exception(message)

/** The copy knows changes the service has lost: it was set back to a backup. */
class CopyAhead : Exception()

/** The real service, over HTTP. */
class HttpEventsService(address: String) : EventsService {
    private val base = "${address.trimEnd('/')}/events"
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()

    override suspend fun put(id: Uuid, event: Event) {
        val body = BodyPublishers.ofString(Json.encodeToString(event))
        send(request("/events/$id").PUT(body))
    }

    override suspend fun delete(id: Uuid) {
        send(request("/events/$id").DELETE())
    }

    override suspend fun changes(after: Long): ChangesPage =
        Json.decodeFromString(send(request("/changes?after=$after&limit=200")))

    private fun request(path: String) =
        HttpRequest.newBuilder(URI(base + path)).timeout(Duration.ofSeconds(10))

    /** The body of a success; every other answer is thrown. */
    private suspend fun send(request: HttpRequest.Builder): String {
        val answer = client.sendAsync(request.build(), BodyHandlers.ofString()).await()
        val status = answer.statusCode()
        if (status in 200..299) return answer.body()
        if (status >= 500) throw IOException("The service answered $status.")
        val error = Json.decodeFromString<ErrorBody>(answer.body()).error
        if (error.code == "rule_violated" || status == 413) throw Refused(error.message)
        if (error.code == "copy_ahead") throw CopyAhead()
        error("The service answered $status ${error.code}: ${error.message}")
    }
}

@Serializable
private data class ErrorBody(val error: ErrorDetail)

@Serializable
private data class ErrorDetail(val code: String, val message: String)
