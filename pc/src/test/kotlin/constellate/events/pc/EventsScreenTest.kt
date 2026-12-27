package constellate.events.pc

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid

private val PICKED = Uuid.generateV7()

private class Recorded : EventsActions {
    val saved = mutableListOf<EventForm>()
    val deleted = mutableListOf<Uuid>()

    /** Keeps a save running until this is completed. */
    var running: CompletableDeferred<String?>? = null

    override suspend fun save(form: EventForm): String? {
        saved += form
        return running?.await()
    }

    override suspend fun delete(id: Uuid): String? {
        deleted += id
        return null
    }
}

@OptIn(ExperimentalTestApi::class)
private fun screen(connected: Boolean, test: ComposeUiTest.(Recorded) -> Unit) = runComposeUiTest {
    val actions = Recorded()
    val state = EventsState(
        events = mapOf(PICKED to Event("Sock swap", firstDay = LocalDate(2030, 5, 5))),
        zone = TimeZone.UTC,
        now = Instant.parse("2030-01-01T12:00:00Z"),
        fetchedAt = Instant.parse("2030-01-01T11:59:00Z"),
        connected = connected,
    )
    setContent { MaterialTheme { EventsScreen(state, actions) } }
    test(actions)
}

@OptIn(ExperimentalTestApi::class)
class EventsScreenTest {
    @Test
    fun `a new event typed in is saved`() = screen(connected = true) { actions ->
        onNodeWithText("Title").performTextInput("Kite day")
        onNodeWithText("Starts").performTextInput("01.07.2030")
        onAllNodesWithText("Time").onFirst().performTextInput("15:00")
        onNodeWithText("Save").performClick()
        waitForIdle()

        val typed = actions.saved.single()
        assertEquals("Kite day", typed.title)
        assertEquals(Instant.parse("2030-07-01T15:00:00Z"), typed.event(TimeZone.UTC).startsAt)
    }

    @Test
    fun `without a connection nothing can be saved or deleted`() = screen(connected = false) {
        onNodeWithText("No connection since 11:59").assertExists()
        onNodeWithText("Sock swap").performClick()

        onNodeWithText("Save").assertIsNotEnabled()
        onNodeWithText("Delete").assertIsNotEnabled()
    }

    @Test
    fun `while a save runs, the form cannot be left`() = screen(connected = true) { actions ->
        val answer = CompletableDeferred<String?>()
        actions.running = answer
        onNodeWithText("Save").performClick()

        onNodeWithText("Sock swap").assertIsNotEnabled()
        onNodeWithText("New event").assertIsNotEnabled()
        onNodeWithText("Show past events").assertIsNotEnabled()
        onNodeWithText("Cancel").assertIsNotEnabled()
        onNodeWithText("Title").assertIsNotEnabled()
        onNode(isToggleable()).assertIsNotEnabled()

        answer.complete("An invented failure.")
        waitForIdle()
        onNodeWithText("An invented failure.").assertExists()
        onNodeWithText("Sock swap").assertIsEnabled()
    }

    @Test
    fun `delete asks before it deletes`() = screen(connected = true) { actions ->
        onNodeWithText("Sock swap").performClick()
        onNodeWithText("Delete").assertIsEnabled().performClick()
        assertEquals(emptyList(), actions.deleted)

        onNodeWithText("Delete event").performClick()
        waitForIdle()

        assertEquals(listOf(PICKED), actions.deleted)
    }
}
