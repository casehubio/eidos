<!-- GENERATED FILE — do not edit directly.
     Edit claude-md.yaml in this repo + platform.yaml in parent,
     then run: python3 ../parent/docs/claude-md/generate.py
     Source: docs/claude-md/template.md + platform.yaml + claude-md.yaml -->

# CLAUDE.md

**Name:** casehub-eidos

## CaseHub Platform Context

**This repo:** Structured agent identity, capability health, A2A agent cards

**CaseHub** is a 31-repo Quarkus/Java platform for accountable multi-agent AI systems.
Four tiers:
- **Foundation:** platform, ledger, work, qhorus, eidos, neocortex, connectors, worker, ras, desiredstate, iot, pages, mosaic
- **Orchestration:** engine
- **Integration:** agency, claudony, workers, openclaw, ops, chat-app, casehub-langchain4j
- **Applications:** aml, clinical, devtown, life, drafthouse, quarkmind, soc, fsitrading, scaffold

This repo sits in the **foundation** tier.

**Pre-release discipline:**
- Best design is paramount — APIs can change across repos. No backward compatibility constraints.
- Right work in the right repo. Check platform docs first: does this already exist? Is this the right owner?
- Check decisions against the platform for coherence. Don't reinvent what another repo provides.

**Documentation — read via parent, write locally:**

Read all docs — including this repo's — through parent:
- `../parent/docs/INDEX.md` — start here, links to every repo and topic
- `../parent/docs/brief/PLATFORM-BRIEF.md` — full capability catalog
- `../parent/docs/repos/<name>/` — any repo's guides via submodule
- GitHub fallback: `https://raw.githubusercontent.com/casehubio/parent/main/docs/`

Parent aggregates all 31 repos as submodules under `docs/repos/<name>/`.
That includes this repo — don't follow links back into your own repo
through parent; you're already here.

Parent is READ-ONLY. Never commit or write to parent.

Write guide updates to this repo's local copies:
- `docs/guides/consumer-guide.md`
- `docs/guides/contributor-guide.md`

CI syncs local guides into parent's copies automatically.

---

## Project Type

**Type:** java
**Stack:** Java 21 (on Java 26 JVM), Quarkus 3.39.3

---

## Work Tracking

**Issue tracking:** enabled
**Repository:** casehubio/eidos

All commits reference an issue — `Refs #N` or `Closes #N`. Before implementation,
check for an active issue. If none, run issue-workflow Phase 1 first.

---

## Routing

| Artifact | Destination | Notes |
|----------|-------------|-------|
| adr | project | `docs/adr/` — promoted at epic close |
| specs | project | `docs/specs/` — promoted at epic close |
| arc42stories | project | `ARC42STORIES.MD` at project root |
| blog | project | `docs/blog/` — promoted at work end |
| plans | workspace | stay permanently |
| design | workspace | epic journal stays in workspace |
| snapshots | workspace | stay permanently |
| handover | workspace |  |

---

## Documentation Index

| Topic | Document | Section |
|-------|----------|---------|
| Module structure | `docs/guides/contributor-guide.md` | §Module Structure |
| BehavioralSignalStore, AgentStateStore | `docs/guides/contributor-guide.md` | §Internal Architecture |
| Behavioral contracts & compliance | `docs/guides/contributor-guide.md` | §Behavioral Contracts |
| Identity composition (EffectiveAgentResolver) | `docs/guides/contributor-guide.md` | §Identity Composition |
| Agent selection & diversity | `docs/guides/contributor-guide.md` | §Agent Selection and Diversity Assessment |
| Render pipeline & A2A_CARD | `docs/guides/contributor-guide.md` | §Render Pipeline |
| Jungian personality framework (JPAF) | `docs/guides/contributor-guide.md` | §Jungian Personality Framework |
| Eval harness (judges, profiles) | `docs/guides/contributor-guide.md` | §Eval Harness |
| Flyway migrations | `docs/guides/contributor-guide.md` | §Flyway Migrations |
| Consumer APIs (AgentDescriptor, Registry, Health) | `docs/guides/consumer-guide.md` | §Key Abstractions |
| Vocabulary system | `docs/guides/consumer-guide.md` | §VocabularyRegistry |
| Organizational model | `docs/guides/consumer-guide.md` | §Organizational Model |
| Configuration | `docs/guides/consumer-guide.md` | §Configuration |
| Modules to depend on | `docs/guides/consumer-guide.md` | §Modules to Depend On |
| System prompt rendering | `docs/guides/consumer-guide.md` | §SystemPromptRenderer |
| Knowledge graph | `docs/guides/consumer-guide.md` | §Knowledge Graph |
| A2A agent card bridge | `docs/guides/consumer-guide.md` | §A2A Agent Card Bridge |

---

## Build & Test

```bash
mvn clean install                        # build all modules
mvn test                                  # full test suite
mvn test -pl api                          # single module
```

**Use `mvn` not `./mvnw`** — wrapper not configured.

**Versions:** Quarkus `3.39.3`, casehub `0.4-SNAPSHOT`. Bump together across all repos.

---

## Key Design Rules

- **Nothing goes in `casehub-platform-api`** — `AgentDescriptor` et al. are Eidos domain types. Repos that need them depend on `casehub-eidos-api`.
- **Slot is an open String** — domain apps define their own vocabulary. Platform never constrains.
- **No existing installations** — no deployed instances. All schema changes go directly into base migration files.


---

## Critical Gotchas

These cause silent failures — read before making changes in the relevant area.

- **Two-layer capability model.** `AgentDescriptor` (static, declared) + `CapabilityHealth.probe()` (dynamic, dispatch-time). Missing probe → stale capabilities silently dispatched to.
- **`MAX_CAPABILITIES = 20` per descriptor.** Validated in compact constructor and DDL. Exceeding silently drops capabilities.
- **Memory backend exclusivity.** Do NOT combine `InMemoryAgentStateStore` with JPA in the same scope — silent store split.
- **`@ApplicationScoped` not `@DefaultBean` on `EidosSystemPromptRenderer`.** Consumers displace with `@DefaultBean` fallback per Pattern B — if you add `@DefaultBean` here, the renderer silently deactivates when any consumer provides one.
- **`BehavioralSignalStore.record()` requires declared capability name** — use `CapabilityResolver.resolve()` first. Recording against a query tag silently skips compliance signals.

---

## IntelliJ MCP Tools

Two servers available: `mcp__intellij__*` and `mcp__intellij-index__*`. Prefer IntelliJ over Bash for all code navigation. Check availability at session start.


---

## Writing Style Guide

Blog and diary entries: load `~/claude-workspace/writing-styles/blog-technical.md` before drafting.
