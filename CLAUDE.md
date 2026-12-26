# Constellate events

The events, the calendar and the to-do list of
[Constellate](https://github.com/Atomtomate/constellate), its owner's personal system: enter an
event or a to-do, and see what is coming. It is one service of that system, in a repository of its
own. Nothing is built yet; the first piece is being chosen with the owner.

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
- **`pr-review` runs once on every pull request when its code is done**, briefed by the output of
  `python scripts/review_briefs.py` and nothing else. A second pass runs only over a fix that
  brought new logic. Without `.claude/agents/pr-review.md` there is no review, and the pull request
  stays a draft. Check a finding at its source before acting on it; say what was dismissed and why.
- **Ready means** green, going into `main`, waiting on nothing ("merge after #N"), and reviewed. The
  Review section opens "Reviewed at `<commit>`", or "Reviewed at `<commit>`, folded at `<commit>`"
  where findings were fixed. Where nothing but documents and the agents' version changed it may
  open "Not run: <why>". `scripts/check_pr.py` holds a ready pull request to this and lets a draft
  pass, so merge only once the run that the ready mark starts is green and its last line says
  "ready".

Implementation goes through the shared agents, by their manual,
[`.claude/agents/CLAUDE.md`](.claude/agents/CLAUDE.md). What that manual leaves to a project, and
which of its steps have no counterpart here, is in
[`.claude/agents.local.md`](.claude/agents.local.md).

## Decisions

One line each, dated. A decision that needs its reasons argued gets a file under `docs/` then.

- Events, calendar and to-dos are a project of their own, with this repository (the owner,
  2026-12-26).
- What binds every service of Constellate binds this one:
  [ADR-0006](https://github.com/Atomtomate/constellate/blob/main/docs/adr/0006-a-core-with-topic-services.md)
  (HTTP with JSON against a committed OpenAPI file that the build checks; its own data, which no
  other part reads; one language per deployable; the calendar feed only under an unguessable token)
  and the
  [conventions](https://github.com/Atomtomate/constellate/blob/main/docs/03-architecture.md#conventions)
  for errors, request ids, paging and times.

## Where things are

| Path | What |
|---|---|
| `scripts/` | The checks, and what makes a checkout ready: [`scripts/README.md`](scripts/README.md). |
| `docs/friction/` | One note per time the way of working failed an agent. |
| `.claude/agents/` | The shared agents, a submodule. Changed in `Atomtomate/agents`, never here. |
| `.claude/agents.local.md` | This project's answers to them. |
| `.githooks/` | `post-checkout` fills the submodule; `pre-commit` runs the build's checks. |

## Style

How code is written is the agents' [`coding.md`](.claude/agents/coding/coding.md). Lines wrap at 100
columns.
