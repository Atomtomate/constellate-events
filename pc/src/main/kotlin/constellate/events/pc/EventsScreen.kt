package constellate.events.pc

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.format.DayOfWeekNames
import kotlinx.datetime.format.MonthNames
import kotlinx.datetime.format.Padding
import kotlinx.datetime.format.char
import kotlinx.datetime.toLocalDateTime
import kotlin.uuid.Uuid

private val MONTH = LocalDate.Format {
    monthName(MonthNames.ENGLISH_FULL)
    char(' ')
    year()
}
private val WEEKDAY = LocalDate.Format { dayOfWeek(DayOfWeekNames.ENGLISH_ABBREVIATED) }
private val DAY_OF_WEEK_AND_MONTH = LocalDate.Format {
    dayOfWeek(DayOfWeekNames.ENGLISH_ABBREVIATED)
    char(' ')
    day(Padding.NONE)
}
private val SHORT_MONTH = LocalDate.Format { monthName(MonthNames.ENGLISH_ABBREVIATED) }

/** The coming events and the form beside them. */
@Composable
fun EventsScreen(state: EventsState, actions: EventsActions, trial: Boolean = false) {
    var form by remember { mutableStateOf(EventForm()) }
    var message by remember { mutableStateOf<String?>(null) }
    var past by remember { mutableStateOf(false) }
    var writing by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val canWrite = state.connected == true && !writing

    fun open(next: EventForm) {
        form = next
        message = null
        asking = false
    }

    fun write(call: suspend () -> String?) {
        writing = true
        scope.launch {
            val failure = call()
            writing = false
            if (failure == null) open(EventForm()) else message = failure
        }
    }

    Surface(Modifier.fillMaxSize()) {
        Column {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    if (past) "Past events" else "Coming up",
                    style = MaterialTheme.typography.headlineSmall,
                )
                TextButton({ past = !past }, enabled = !writing) {
                    Text(if (past) "Show coming events" else "Show past events")
                }
                Spacer(Modifier.weight(1f))
                Quiet(if (trial) "Trial: nothing is kept" else freshness(state))
                Button({ open(EventForm()) }, enabled = !writing) { Text("New event") }
            }
            state.oldCopy?.let {
                Text(
                    "The service was set back to a backup. What was here before is kept in $it",
                    Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            HorizontalDivider()
            Row(Modifier.weight(1f)) {
                // Leaving the form during a write would lose what the write answers.
                EventList(state, past, form.id, !writing, Modifier.weight(1f)) { id, event ->
                    open(EventForm.of(id, event, state.zone))
                }
                VerticalDivider()
                FormPane(form, !writing, { form = it }) {
                    message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (form.id in state.events) {
                            DeleteButton("Delete", canWrite) { asking = true }
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton({ open(EventForm()) }, enabled = !writing) { Text("Cancel") }
                        val save = {
                            val typed = form
                            write { actions.save(typed) }
                        }
                        Button(save, enabled = canWrite) { Text("Save") }
                    }
                }
            }
        }
    }

    val doomed = state.events[form.id]
    if (asking && doomed != null) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text("Delete this event?") },
            text = { Text(doomed.title) },
            confirmButton = {
                DeleteButton("Delete event", canWrite) {
                    asking = false
                    val id = form.id
                    write { actions.delete(id) }
                }
            },
            dismissButton = { TextButton({ asking = false }) { Text("Keep it") } },
        )
    }
}

/** How fresh the list is, in one line. */
private fun freshness(state: EventsState): String {
    if (state.connected == null) return "Connecting…"
    val failure = if (state.notUnderstood) "Answer not understood" else "No connection"
    val advice = if (state.notUnderstood) "; the program may need an update" else ""
    val at = state.fetchedAt?.toLocalDateTime(state.zone)
    if (at == null) return failure + advice
    val today = state.now.toLocalDateTime(state.zone).date
    val day = if (at.date == today) "" else "${TYPED_DAY.format(at.date)}, "
    val since = day + TYPED_TIME.format(at.time)
    return if (state.connected) "Up to date, $since" else "$failure since $since$advice"
}

@Composable
private fun EventList(
    state: EventsState,
    past: Boolean,
    picked: Uuid,
    enabled: Boolean,
    modifier: Modifier,
    pick: (Uuid, Event) -> Unit,
) {
    val months = state.listed(past).groupBy { (_, event) ->
        MONTH.format(event.begins(state.zone).date)
    }
    val scroll = remember(past) { LazyListState() }
    Box(modifier.fillMaxHeight()) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), scroll) {
            if (months.isEmpty()) {
                item {
                    val none = if (past) "No past events." else "Nothing is coming up."
                    Quiet(none, Modifier.padding(12.dp))
                }
            }
            for ((month, events) in months) {
                item(key = month) {
                    Text(
                        month,
                        Modifier.padding(start = 12.dp, top = 16.dp, bottom = 4.dp),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                items(events, key = { it.first.toString() }) { (id, event) ->
                    EventRow(state, event, id == picked, enabled) { pick(id, event) }
                }
            }
        }
        VerticalScrollbar(
            rememberScrollbarAdapter(scroll),
            Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
        )
    }
}

@Composable
private fun EventRow(
    state: EventsState,
    event: Event,
    picked: Boolean,
    enabled: Boolean,
    pick: () -> Unit,
) {
    val date = event.begins(state.zone).date
    Surface(
        color = if (picked) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.clickable(enabled, onClick = pick)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.width(48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Quiet(WEEKDAY.format(date))
                Text("${date.day}", style = MaterialTheme.typography.titleLarge)
            }
            Column {
                Text(
                    event.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Quiet(listOfNotNull(timeSpan(state, event), event.place).joinToString("  ·  "))
            }
        }
    }
}

/** When on its first day an event is, and until when: `19:00 – 23:00`, `all day, until Sun 24`. */
private fun timeSpan(state: EventsState, event: Event): String {
    val first = event.begins(state.zone)
    val end = event.endsAt?.toLocalDateTime(state.zone)
    val from = if (event.startsAt == null) "all day" else TYPED_TIME.format(first.time)
    val lastDay = event.lastDay ?: end?.date ?: first.date
    if (lastDay == first.date) {
        return if (end == null) from else "$from – ${TYPED_TIME.format(end.time)}"
    }
    var until = DAY_OF_WEEK_AND_MONTH.format(lastDay)
    if (lastDay.month != first.month || lastDay.year != first.year) {
        until += " ${SHORT_MONTH.format(lastDay)}"
    }
    if (end != null) until += ", ${TYPED_TIME.format(end.time)}"
    return "$from, until $until"
}

@Composable
private fun FormPane(
    form: EventForm,
    enabled: Boolean,
    change: (EventForm) -> Unit,
    below: @Composable () -> Unit,
) {
    val scroll = rememberScrollState()
    Box(Modifier.width(420.dp).fillMaxHeight()) {
        Column(
            Modifier.verticalScroll(scroll).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Field("Title", form.title, enabled) { change(form.copy(title = it)) }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Switch(form.wholeDays, { change(form.copy(wholeDays = it)) }, enabled = enabled)
                Text("Whole days")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Field("Starts", form.startDay, enabled, Modifier.weight(3f), hint = "15.01.2027") {
                    change(form.copy(startDay = it))
                }
                if (!form.wholeDays) {
                    Field("Time", form.startTime, enabled, Modifier.weight(2f), hint = "20:00") {
                        change(form.copy(startTime = it))
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Field("Ends (optional)", form.endDay, enabled, Modifier.weight(3f)) {
                    change(form.copy(endDay = it))
                }
                if (!form.wholeDays) {
                    Field("Time", form.endTime, enabled, Modifier.weight(2f)) {
                        change(form.copy(endTime = it))
                    }
                }
            }
            Field("Place", form.place, enabled) { change(form.copy(place = it)) }
            Field("Links, one per line", form.links, enabled, lines = 2) {
                change(form.copy(links = it))
            }
            Field("Note", form.note, enabled, lines = 3) { change(form.copy(note = it)) }
            below()
        }
        VerticalScrollbar(
            rememberScrollbarAdapter(scroll),
            Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
        )
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    enabled: Boolean,
    modifier: Modifier = Modifier.fillMaxWidth(),
    lines: Int = 1,
    hint: String? = null,
    change: (String) -> Unit,
) = OutlinedTextField(
    value,
    change,
    modifier,
    enabled = enabled,
    label = { Text(label) },
    placeholder = hint?.let { { Quiet(it) } },
    singleLine = lines == 1,
    minLines = lines,
)

@Composable
private fun DeleteButton(label: String, enabled: Boolean, delete: () -> Unit) = TextButton(
    delete,
    enabled = enabled,
    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
) { Text(label) }

/** Text that stands back. */
@Composable
private fun Quiet(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.bodyMedium,
)
