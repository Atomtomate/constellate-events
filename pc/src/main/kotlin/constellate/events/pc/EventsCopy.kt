package constellate.events.pc

import kotlinx.serialization.json.Json
import java.nio.file.Path
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.io.path.moveTo
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** The events as last fetched, and the position to go on from. The only SQL. */
class EventsCopy(private val file: Path) : AutoCloseable {
    private var database = open()

    fun events(): Map<Uuid, Event> = rows("SELECT id, body FROM event") {
        Uuid.parse(getString("id")) to Json.decodeFromString<Event>(getString("body"))
    }.toMap()

    /** What to ask the service for the changes after. */
    fun position(): Long = rows("SELECT revision FROM position") { getLong(1) }.single()

    /** When the copy was last brought up to date. */
    fun fetchedAt(): Instant? =
        rows("SELECT fetched_at FROM position") { getString(1)?.let(Instant::parse) }.single()

    /** Takes the changes in, and the position after them, all in one transaction. */
    fun apply(changes: List<Change>, next: Long, at: Instant) {
        database.autoCommit = false
        for (change in changes) {
            val event = change.event
            if (event == null) {
                run("DELETE FROM event WHERE id = ?", change.id.toString())
            } else {
                val body = Json.encodeToString(event)
                run("INSERT OR REPLACE INTO event VALUES (?, ?)", change.id.toString(), body)
            }
        }
        run("UPDATE position SET revision = ?, fetched_at = ?", next, at.toString())
        database.commit()
        database.autoCommit = true
    }

    /**
     * Keeps the file, renamed with the date and time, and goes on with an empty one. Returns where
     * the old one lies.
     */
    fun setAside(): Path {
        database.close()
        val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss").format(LocalDateTime.now())
        val old = file.moveTo(file.resolveSibling("events-until-$stamp.sqlite"))
        database = open()
        return old
    }

    override fun close() = database.close()

    private fun open(): Connection {
        val connection = DriverManager.getConnection("jdbc:sqlite:$file")
        connection.createStatement().use {
            it.execute("CREATE TABLE IF NOT EXISTS event (id TEXT PRIMARY KEY, body TEXT NOT NULL)")
            it.execute("CREATE TABLE IF NOT EXISTS position (revision INTEGER, fetched_at TEXT)")
            it.execute(
                "INSERT INTO position SELECT 0, NULL WHERE NOT EXISTS (SELECT 1 FROM position)",
            )
        }
        return connection
    }

    private fun run(sql: String, vararg values: Any) {
        database.prepareStatement(sql).use { statement ->
            values.forEachIndexed { index, value -> statement.setObject(index + 1, value) }
            statement.executeUpdate()
        }
    }

    private fun <T> rows(sql: String, row: ResultSet.() -> T): List<T> =
        database.createStatement().use { statement ->
            val result = statement.executeQuery(sql)
            buildList { while (result.next()) add(result.row()) }
        }
}
