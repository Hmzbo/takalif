# Documentation

Technical documentation for engineers working on Takalif.

Read these in rough order:

| Document | What it covers |
|---|---|
| [`overview.md`](overview.md) | The idea, what it is, and what it deliberately is not |
| [`requirements.md`](requirements.md) | Functional and non-functional requirements |
| [`features.md`](features.md) | Feature-level behaviour, described precisely |
| [`architecture.md`](architecture.md) | App layers, data flow, materialisation, timezone and deployment |
| [`data-model.md`](data-model.md) | Entities, schema, and the invariants that protect user data |
| [`statistics.md`](statistics.md) | The adherence formulas, worked through |
| [`calendars.md`](calendars.md) | Recurrence, RFC 5545 RRULE, and Gregorian + Hijri support |
| [`releasing.md`](releasing.md) | Signing setup, the release workflow, and tagging a release |

[`adr/`](adr/index.md) records why each architectural decision was made. When a
decision is superseded, write a new ADR that supersedes it rather than editing
history.

[`Agents.md`](../Agents.md) covers the practical rules of working in this
repository: domain invariants, where logic belongs, testing expectations, and the
git workflow.
