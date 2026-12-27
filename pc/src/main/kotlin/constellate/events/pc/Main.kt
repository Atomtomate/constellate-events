package constellate.events.pc

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.time.Clock
import kotlin.uuid.Uuid
import java.nio.file.Path

/** Opens the window. With `--trial` it starts with made-up events and keeps nothing. */
fun main(arguments: Array<String>) {
    val trial = "--trial" in arguments
    val zone = TimeZoneContext.System.currentTimeZone()
    val service = if (trial) {
        val today = Clock.System.now().toLocalDateTime(zone).date
        TrialService().also {
            runBlocking { trialEvents(today, zone).forEach { e -> it.put(Uuid.generateV7(), e) } }
        }
    } else {
        HttpEventsService(System.getenv("CONSTELLATE_EVENTS_ADDRESS") ?: "http://127.0.0.1:3002")
    }
    val folder = if (trial) createTempDirectory("constellate-events-trial") else dataFolder()

    EventsCopy(folder.resolve("events.sqlite")).use { copy ->
        val events = Events(copy, service, zone)
        // The process goes on after the window, to close the copy.
        application(exitProcessOnExit = false) {
            Window(
                onCloseRequest = ::exitApplication,
                title = "Constellate events",
                state = rememberWindowState(size = DpSize(1100.dp, 760.dp)),
            ) {
                val state by events.state.collectAsState()
                LaunchedEffect(events) { events.keepUpToDate() }
                MaterialTheme(COLOURS) { EventsScreen(state, events, trial) }
            }
        }
    }
    if (trial) folder.toFile().deleteRecursively()
}

/** Where the copy stays: the user's folder for application data. */
private fun dataFolder(): Path {
    val base = System.getenv("LOCALAPPDATA") ?: "${System.getProperty("user.home")}/.local/share"
    return Path(base, "Constellate", "events").createDirectories()
}

private val COLOURS = lightColorScheme(
    primary = Color(0xFF4A5A9C),
    secondaryContainer = Color(0xFFE3E6F7),
    surface = Color.White,
    background = Color.White,
)
