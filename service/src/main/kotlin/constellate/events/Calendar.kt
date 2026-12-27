package constellate.events

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.plus
import kotlinx.datetime.toJavaLocalDate
import net.fortuna.ical4j.data.CalendarOutputter
import net.fortuna.ical4j.model.Calendar
import net.fortuna.ical4j.model.component.VEvent
import net.fortuna.ical4j.model.property.Description
import net.fortuna.ical4j.model.property.Location
import net.fortuna.ical4j.model.property.ProdId
import net.fortuna.ical4j.model.property.Uid
import net.fortuna.ical4j.model.property.immutable.ImmutableVersion
import java.io.StringWriter
import kotlin.time.toJavaInstant
import kotlin.uuid.Uuid

/** The events as one iCalendar text, for the calendars that subscribe. */
fun calendarOf(events: Map<Uuid, Event>): String {
    val calendar = Calendar()
    calendar.add<Calendar>(ProdId("-//Constellate//Events//EN"))
    calendar.add<Calendar>(ImmutableVersion.VERSION_2_0)
    events.forEach { (id, event) -> calendar.add<Calendar>(component(id, event)) }
    val text = StringWriter()
    // Without ical4j's own check, which refuses a calendar with nothing in it.
    CalendarOutputter(false).output(calendar, text)
    return text.toString()
}

private fun component(id: Uuid, event: Event): VEvent {
    val component = if (event.firstDay != null) {
        // iCalendar's end is the first day after the event.
        val end = (event.lastDay ?: event.firstDay).plus(DatePeriod(days = 1))
        VEvent(event.firstDay.toJavaLocalDate(), end.toJavaLocalDate(), event.title)
    } else {
        val start = event.startsAt!!.toJavaInstant()
        // iCalendar allows no end at the start itself.
        val end = event.endsAt?.toJavaInstant()?.takeIf { it > start }
        if (end == null) VEvent(start, event.title) else VEvent(start, end, event.title)
    }
    component.add<VEvent>(Uid(id.toString()))
    event.place?.let { component.add<VEvent>(Location(it)) }
    val description = (listOfNotNull(event.note) + event.links).joinToString("\n")
    if (description.isNotEmpty()) component.add<VEvent>(Description(description))
    return component
}
