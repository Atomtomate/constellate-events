# `agents.local.md`: this repository's answers to the shared agents

The agents in `.claude/agents/` know nothing about this repository. A definition that says "read
`../agents.local.md`" means this file. A section that says *not yet* stays so until the first piece's
plan fills it; an agent that needs it reports that instead of inventing an answer.

## File ownership

| Agent | Owns | Never touches |
|-------|------|---------------|
| `impl-backend` | `service/`, its migrations, SQL and contract included | everything else |
| `impl-frontend` | `pc/`, the program on the owner's PC, its copy's SQL included | everything else |
| `impl-database` | not used: the service is one small program | |

`scripts/`, `.githooks/`, `.github/`, the documents and this file belong to the session. `deploy/`
belongs to the operations session, which keeps the owner's server for all their projects.

## The contract, and the order

`service/openapi.yaml`, written by hand before the code, and checked against the service's answers by
its tests. A change to what the service answers changes it in the same commit. The program on the
owner's PC reads it strictly: with any field added, renamed or gone it still shows its copy, but
saves nothing until it is updated. So the program is updated first.

## The architecture standard

For `service/`, by file. There is no service layer, since nothing would stand between a route and the
store; one comes with the first use case that is more than one call to the store.

- `Event.kt` and `Calendar.kt` hold the rules and the calendar's text, and know neither HTTP nor SQL.
- `EventStore.kt` holds the only SQL, and knows no HTTP.
- The routes read the request, call those, and write the answer. They hold no rule.
- `Application.events` holds what is the service's own, and `Main.kt` puts around it what belongs to
  a whole application (JSON, errors, request ids, the log).

For `pc/`, by file. The four places are the shared design's app framework.

- Message: `EventsService.kt` holds the only HTTP. `Event.kt` has the contract's shapes and no rules:
  the service says what it refuses, and the program shows it.
- Database: `EventsCopy.kt` holds the only SQL.
- Core logic: `Events.kt` syncs, saves and deletes, and is the only one to call the two above.
  `EventForm.kt` turns typed text into an event. Neither draws.
- UI: `EventsScreen.kt` gets a state and actions, and knows no window, so that the hub can show it.

## Where direction and the record live

- Direction: the root [`CLAUDE.md`](../CLAUDE.md#decisions)'s decisions, and Constellate's documents
  where it links them.
- The plan of a piece, and what is in flight: the open pull requests' texts.
- Friction notes: [`docs/friction/`](../docs/friction/README.md).

Where the manual names a file or script that is not here:

| The manual says | Here |
|---|---|
| a handoff, its "What remains open" | sections of the pull request's text; what outlives it becomes an issue |
| a review report in `docs/reviews/` | `.work/review.md`, which git ignores |
| `open_work.py` | `git log origin/main`, and `gh api` for the open pull requests |
| `worktree_status.py`, `close_report.py`, `check_board.py` | nothing; `git status` before the turn ends |
| a roadmap, open questions, ADRs, boards | none yet |

A decision that touches Constellate beyond this project (addresses, the feed's place behind the
front door, the core's contract) goes to Constellate's coordinator. A change to the agents goes to
the agents' coordinator.

## Sessions

Names only: ids, links and anything private stay out of this public repository.

- Coordinator: "Constellate events: setup and first piece", a cloud session. Constellate's
  coordinator: "Constellate coordinator". The agents' coordinator, for changes to the agents:
  "Coordinator Agents" (2026-12-26)
- Operations, for the owner's server and PC: "Operations: server and PC", a cloud session
  (2026-12-27)
- Desk: none yet; the coordinator asks the owner in its own chat until they choose (2026-12-26)
- Documentation session: none (2026-12-26)
- Standing reviewer: none (2026-12-26)
- Boards: none (2026-12-26)
- Scheduled tasks: none (2026-12-26)
- Pre-approved kinds of change: none (2026-12-26)
- Exempt from `pr-review`: nothing (2026-12-26)
- Busy mode: off (2026-12-26)
- Facts and permissions the owner gave: the dated decisions in the root `CLAUDE.md` (2026-12-26)

## Review reports and modes

The plan's size and test time go into the `--known` file of `scripts/review_briefs.py`. The report
is `.work/review.md`. The caller puts the commit, the `Reviewer:` line, the verdict and each finding
with what was done about it under **Review** in the pull request's text.

| Mode | When | Plan | Who builds |
|------|------|------|-----------|
| small | the manual's **tiny** bar | a paragraph | the specialist that owns the files, or the session where none does |
| large | everything else | one short plan with its size and test time, which the owner says yes to and `pr-review` reads before code | the specialists |

Session size: one session per pull request, the coordinator aside; `autoCompactWindow` is set in
`.claude/settings.json`.

## Invariants the reviewer enforces

- Nothing private in the repository (root [`CLAUDE.md`](../CLAUDE.md#nothing-private-in-here)).
- No other part reads this service's database, and it reads no other part's
  ([decisions](../CLAUDE.md#decisions)).

## Anti-patterns of this project

None yet.

## Toolchain

`python scripts/gates.py` runs the checks of `record.yml`; the commit hook runs it too. Each script's
job is in [`scripts/README.md`](../scripts/README.md).

The service is Kotlin on a JDK 21. `./gradlew test` in `service/` runs its tests, which need Docker
for their Postgres. They are not in `gates.py`, so that a commit does not wait for them;
`service.yml` runs them on GitHub.

The program is Kotlin with Compose for the desktop, a Gradle build of its own. `./gradlew test` in
`pc/` runs its tests; one starts the real service from `service/`, so they need Docker too.
`pc.yml` runs them when either folder changes, and builds the package for Windows.

## The running stack, and walking the product

On the owner's server, as [`deploy/README.md`](../deploy/README.md) sets it up; what each night
did is in `deploy/update.log` there. No session reaches the server: the owner runs what has to be
run there. `ops` and `qa` have nothing to work on yet.
