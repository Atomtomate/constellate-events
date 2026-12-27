# The role of Events

Events holds what is entered here with a date, and is the one place where the dates of all
Constellate's projects are shown together and passed on. The sections are the
[shared design](https://github.com/Atomtomate/constellate/blob/main/docs/design/README.md)'s.

## Holds

- An event: its title, its time or days, its place, a note and links. A concert, a meeting and a
  board game evening still to come are events.
- To-dos (not built yet).
- The calendar address that other calendars read.

## Leaves to others

- The dates that belong to something in another project, such as a person's birthday or a reminder to
  write to them, which Contacts holds. Events shows them and passes them on, and keeps none of its
  own.
- Who a person is and how to reach them is Contacts'. Bands are Music's. Games, finished plays and
  their results are the board game tracker's.
- The hub, the program on the owner's PC, is Constellate's.

## Offers

- Over HTTP, by [`service/openapi.yaml`](service/openapi.yaml): events to read and change, a numbered
  list of their changes, and the calendar address.
- Over the broker: nothing yet.

## Uses

Nothing yet; it runs alone. To come, over the broker: the dates of the other projects, Contacts'
first.

## Must read

- [`general.md`](https://github.com/Atomtomate/constellate/blob/main/docs/design/general.md) and
  [`changes.md`](https://github.com/Atomtomate/constellate/blob/main/docs/design/changes.md): always.
- [`exchange.md`](https://github.com/Atomtomate/constellate/blob/main/docs/design/exchange.md): before
  anything goes to another project or comes from one.
- [`hub.md`](https://github.com/Atomtomate/constellate/blob/main/docs/design/hub.md) and
  [`app-framework.md`](https://github.com/Atomtomate/constellate/blob/main/docs/design/app-framework.md):
  before the first interface.

## Follows

Follows the shared design up to change 1.

## Open

- What a dated thing looks like when another project hands it over, invitations included.
- Whether the calendar address stays here:
  [ADR-0007](https://github.com/Atomtomate/constellate/blob/main/docs/adr/0007-separate-apps-over-a-broker.md)
  leaves that open.
