package constellate.events

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.application.log
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.PayloadTooLargeException
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respondText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The closed set of error codes, an enum in the contract so a generated client can switch on it.
 * A code is added by the endpoint that needs it, here and in service/openapi.yaml.
 */
@Serializable
enum class ErrorCode {
    @SerialName("not_found") NOT_FOUND,
    @SerialName("invalid_request") INVALID_REQUEST,
    @SerialName("internal_error") INTERNAL_ERROR,
    @SerialName("rule_violated") RULE_VIOLATED,
    @SerialName("copy_ahead") COPY_AHEAD,
}

/** What an error says: its code and a sentence for a person. */
@Serializable
data class ErrorDetail(val code: ErrorCode, val message: String)

/** The one shape every error leaves in, `{"error": {...}}`. */
@Serializable
data class ErrorBody(val error: ErrorDetail)

/** A request that can be read but breaks a rule of events; its message is for a person. */
class RuleViolated(message: String) : Exception(message)

/** A caller has a revision this service never reached: it was set back to a backup. */
class CopyAhead : Exception("The service was set back. Throw the copy away and start from 0.")

/**
 * Turns every failure into the envelope. A status the code set does not name, a wrong method or
 * a caller that accepts no JSON, travels as `invalid_request` with that status; an unexpected
 * exception is a 500 with a fixed message, so no stack detail reaches a client.
 */
fun Application.installErrorEnvelope() {
    install(StatusPages) {
        status(HttpStatusCode.NotFound) { call, status ->
            call.respondError(status, ErrorCode.NOT_FOUND, "Nothing is at this path.")
        }
        status(HttpStatusCode.MethodNotAllowed) { call, status ->
            val message = "This path does not take that method."
            call.respondError(status, ErrorCode.INVALID_REQUEST, message)
        }
        status(HttpStatusCode.NotAcceptable) { call, status ->
            call.respondError(status, ErrorCode.INVALID_REQUEST, "This path answers only in JSON.")
        }
        exception<BadRequestException> { call, cause ->
            val status = HttpStatusCode.UnprocessableEntity
            call.respondError(status, ErrorCode.INVALID_REQUEST, cause.message.orEmpty())
        }
        exception<RuleViolated> { call, cause ->
            val status = HttpStatusCode.UnprocessableEntity
            call.respondError(status, ErrorCode.RULE_VIOLATED, cause.message.orEmpty())
        }
        exception<CopyAhead> { call, cause ->
            val status = HttpStatusCode.Conflict
            call.respondError(status, ErrorCode.COPY_AHEAD, cause.message.orEmpty())
        }
        exception<PayloadTooLargeException> { call, cause ->
            val status = HttpStatusCode.PayloadTooLarge
            call.respondError(status, ErrorCode.INVALID_REQUEST, cause.message.orEmpty())
        }
        exception<Throwable> { call, cause ->
            call.application.log.error("Unhandled error", cause)
            val message = "Something went wrong on the server."
            call.respondError(HttpStatusCode.InternalServerError, ErrorCode.INTERNAL_ERROR, message)
        }
    }
}

/**
 * Sends the envelope as JSON whatever the request's `Accept` names: an error has no other form,
 * and content negotiation would answer a caller that accepts no JSON with an empty 406 instead.
 */
private suspend fun ApplicationCall.respondError(
    status: HttpStatusCode,
    code: ErrorCode,
    message: String,
) {
    val body = Json.encodeToString(ErrorBody.serializer(), ErrorBody(ErrorDetail(code, message)))
    respondText(body, ContentType.Application.Json, status)
}
