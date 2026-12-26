package constellate.events

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.serialization.Serializable
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import javax.sql.DataSource
import kotlin.time.toJavaInstant
import kotlin.time.toKotlinInstant
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid

/** One event as it stands since a revision, or its deletion. */
@Serializable
data class Change(val id: Uuid, val revision: Long, val event: Event?)

/** The events in Postgres, and the order they changed in. The only SQL. */
class EventStore(private val database: DataSource) {
    /** Creates or replaces the event of this id, and returns it as kept. */
    suspend fun put(id: Uuid, event: Event): Event = write { revision ->
        val row = statement(
            PUT,
            id.toJavaUuid(),
            revision,
            event.title,
            event.startsAt?.toJavaInstant()?.atOffset(ZoneOffset.UTC),
            event.endsAt?.toJavaInstant()?.atOffset(ZoneOffset.UTC),
            event.firstDay?.toJavaLocalDate(),
            event.lastDay?.toJavaLocalDate(),
            event.place,
            event.note,
            createArrayOf("text", event.links.toTypedArray()),
        ).executeQuery()
        row.next()
        row.event()
    }

    /** False when no such event was ever kept. */
    suspend fun delete(id: Uuid): Boolean = write { revision ->
        // A deleted event keeps its revision, so a repeated call is no new change.
        statement(DELETE, revision, id.toJavaUuid()).executeUpdate()
        statement("SELECT 1 FROM event WHERE id = ?", id.toJavaUuid()).executeQuery().next()
    }

    /**
     * At most [limit] changes after the revision [after], in their order. Throws [CopyAhead] when
     * no write ever reached [after].
     */
    suspend fun changes(after: Long, limit: Int): List<Change> = connected {
        // A caller's number was committed before it was handed out, so it is never above what
        // is read here, however many writes commit beside this request.
        val counter = "SELECT revision FROM last_revision"
        val last = statement(counter).executeQuery().map { getLong(1) }.single()
        if (after > last) throw CopyAhead()
        val sql = "SELECT * FROM event WHERE revision > ? ORDER BY revision LIMIT ?"
        statement(sql, after, limit).executeQuery().map {
            val event = if (getBoolean("deleted")) null else event()
            Change(id(), getLong("revision"), event)
        }
    }

    /** Every event that is not deleted, for the calendar. */
    suspend fun all(): Map<Uuid, Event> = connected {
        statement("SELECT * FROM event WHERE NOT deleted").executeQuery()
            .map { id() to event() }
            .toMap()
    }

    /** Runs a write in one transaction, under the next revision. */
    private suspend fun <T> write(block: Connection.(revision: Long) -> T): T = connected {
        autoCommit = false
        // The lock on this one row lasts until the commit, so revisions become visible in order
        // and no reader passes by one that commits late. A sequence would not give that.
        val next = "UPDATE last_revision SET revision = revision + 1 RETURNING revision"
        val revision = statement(next).executeQuery().map { getLong(1) }.single()
        block(revision).also { commit() }
    }

    // Closing a connection before its commit rolls the transaction back.
    private suspend fun <T> connected(block: Connection.() -> T): T =
        withContext(Dispatchers.IO) { database.connection.use(block) }
}

private const val PUT = """
    INSERT INTO event (id, revision, deleted, title, starts_at, ends_at, first_day, last_day,
        place, note, links)
    VALUES (?, ?, false, ?, ?, ?, ?, ?, ?, ?, ?)
    ON CONFLICT (id) DO UPDATE SET (revision, deleted, title, starts_at, ends_at, first_day,
        last_day, place, note, links) = (excluded.revision, excluded.deleted, excluded.title,
        excluded.starts_at, excluded.ends_at, excluded.first_day, excluded.last_day,
        excluded.place, excluded.note, excluded.links)
    RETURNING *
"""

private const val DELETE = """
    UPDATE event SET revision = ?, deleted = true, title = NULL, starts_at = NULL, ends_at = NULL,
        first_day = NULL, last_day = NULL, place = NULL, note = NULL, links = '{}'
    WHERE id = ? AND NOT deleted
"""

private fun Connection.statement(sql: String, vararg values: Any?): PreparedStatement =
    prepareStatement(sql).apply {
        values.forEachIndexed { index, value -> setObject(index + 1, value) }
    }

private fun <T> ResultSet.map(row: ResultSet.() -> T): List<T> =
    buildList { while (next()) add(row()) }

private fun ResultSet.id(): Uuid = getObject("id", java.util.UUID::class.java).toKotlinUuid()

private fun ResultSet.instant(column: String) =
    getObject(column, OffsetDateTime::class.java)?.toInstant()?.toKotlinInstant()

private fun ResultSet.day(column: String) =
    getObject(column, LocalDate::class.java)?.toKotlinLocalDate()

private fun ResultSet.event() = Event(
    title = getString("title"),
    startsAt = instant("starts_at"),
    endsAt = instant("ends_at"),
    firstDay = day("first_day"),
    lastDay = day("last_day"),
    place = getString("place"),
    note = getString("note"),
    links = (getArray("links").array as Array<*>).map { it as String },
)
