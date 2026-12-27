# Constellate events

The events, the calendar and the to-do list of
[Constellate](https://github.com/Atomtomate/constellate), its owner's personal system: enter an
event or a to-do, and see what is coming. It is one service of that system, in a repository of its
own. What there is so far: the service that keeps the events, and the program that shows them on the
owner's PC.

## Nothing private in here

This repository is public. No real event, to-do, name, place or contact of the owner's goes into a
file, a commit, a pull request or a test: examples are invented, and the real data lives only in
the running service's database. No session ids or links to sessions either, the line a tool adds
under a commit or a pull request aside. A decision of the owner's is written as the decision and
its date, never in their own sentences.

## Working agreement

- **Ask before a major decision**: one that is expensive to reverse, changes a rule here, or
  contradicts Constellate's decisions. Every question comes with options and a recommendation.
- **Work starts from what the owner approved**, and what may be merged without asking them is
  small: [`coordinator.md`](.claude/agents/coordinator/coordinator.md), "The plan" and "Merging".
- **One short plan per piece, and no other plan documents.** It names the piece's size in lines and
  its test time, and is part of the pull request's text.
- **A branch per task, a pull request at its end, never a commit to `main`.** It opens as a draft.
  Its text is the only text of the change and becomes the message of the squash commit, the one way
  a pull request is merged: what was done and why, how it was checked, **Review**, **Measured**
  (lines added and test time, beside the plan's), what fought back, and what is left open.
- **Every pull request gets its `pr-review` pass**, by the manual's
  [rules](.claude/agents/CLAUDE.md#the-two-families). Its brief is the output of
  `python scripts/review_briefs.py` and nothing else. Say what was dismissed and why.
- **Ready means** green, going into `main`, waiting on nothing ("merge after #N"), and reviewed. The
  Review section opens "Reviewed at `<commit>`", or "Reviewed at `<commit>`, folded at `<commit>`"
  where findings were fixed. `scripts/check_pr.py` holds a ready pull request to this and lets a
  draft pass, so merge only once the run that the ready mark starts is green and its last line says
  "ready". It would also accept "Not run: <why>" for documents alone; the owner has exempted
  nothing here, so that is not used.

Implementation goes through the shared agents, by their manual,
[`.claude/agents/CLAUDE.md`](.claude/agents/CLAUDE.md). What that manual leaves to a project, and
which of its steps have no counterpart here, is in
[`.claude/agents.local.md`](.claude/agents.local.md).

## Decisions

One line each, dated. A decision that needs its reasons argued gets a file under `docs/` then.

- Events, calendar and to-dos are a project of their own, with this repository (the owner,
  2026-12-26).
- The service on the owner's server holds the one true copy. A program on their PC keeps a copy of
  its own up to date over the service's contract, never by reading its database, and can only read
  while offline (the owner, 2026-12-26).
- Music and Contacts are projects of their own from the start, so that a change finds its place (the
  owner, 2026-12-26).
- Every project of Constellate has a `ROLE.md` that says what it holds and what it leaves to the
  others, and its `CLAUDE.md` names this rule (the owner, 2026-12-26). Here: [`ROLE.md`](ROLE.md).
- Birthdays, and other dates that belong to a person, are Contacts'; the calendar only shows them
  and passes them on (the owner, 2026-12-26).
- Events brings together what has a date in the other programs, and passes it on: board game
  evenings, video game sessions, concerts, invitations from contacts, birthdays, reminders to write
  to someone (the owner, 2026-12-26). They reach it over the message broker; their form is not
  designed yet.
- Events serves the calendar address that other calendars read (the owner, 2026-12-27).
- The hub, the program on the owner's PC (Windows), keeps running, and the events' part in it
  most likely does too. What the hub is and does is settled in Constellate, not here (the owner,
  2026-12-26).
- The owner's server and PC have an operations session of their own; what this project needs from
  either is asked there (the owner, 2026-12-27).
- What every project of Constellate shares binds this one: the decisions of the
  [general design](https://github.com/Atomtomate/constellate/blob/main/docs/design/general.md) (the
  owner, 2026-12-27), and what the table in
  [ADR-0007](https://github.com/Atomtomate/constellate/blob/main/docs/adr/0007-separate-apps-over-a-broker.md)
  marks as staying.
- This service's own interface is HTTP with JSON, against a committed OpenAPI file that the build
  checks, and keeps Constellate's
  [conventions](https://github.com/Atomtomate/constellate/blob/main/docs/03-architecture.md#conventions)
  for errors, request ids, paging and times.
- The service runs on the owner's server, as [`deploy/`](deploy/README.md) sets it up, and takes
  the newest `main` every night: a merge here is live the next morning. From outside only the
  calendar address answers; the PC reaches the rest by an SSH tunnel, as a trial (the owner,
  2026-12-27).

## Where things are

| Path | What |
|---|---|
| `ROLE.md` | What this project holds, and what it leaves to the others. |
| `service/` | The events service: its contract (`openapi.yaml`), code and tests. |
| `pc/` | The events program for the owner's PC. |
| `deploy/` | The service on the owner's server: [`deploy/README.md`](deploy/README.md). |
| `scripts/` | The checks, and what makes a checkout ready: [`scripts/README.md`](scripts/README.md). |
| `docs/friction/` | One note per time the way of working failed an agent. |
| `.claude/agents/` | The shared agents, a submodule. Changed in `Atomtomate/agents`, never here. |
| `.claude/agents.local.md` | This project's answers to them. |
| `.githooks/` | `post-checkout` fills the submodule; `pre-commit` runs `scripts/gates.py`. |

## Style

How code is written is the agents' [`coding.md`](.claude/agents/coding/coding.md). Lines wrap at 100
columns.
