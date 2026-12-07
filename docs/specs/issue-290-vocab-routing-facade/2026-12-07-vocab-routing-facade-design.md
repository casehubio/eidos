# Vocabulary-Aware Routing Facade — Design Spec

**Issue:** casehubio/eidos#290
**Branch:** issue-290-vocab-routing-facade
**Date:** 2026-12-07

---

## Problem

Eidos offers vocabulary-grounded subsumption matching (`MatchDegree`), epistemic domain scoring, interaction type vocabularies, and disposition-sensitive agent identity. Consumers barely use it:

- **Qhorus** calls `AgentRegistry.find()` + `AgentSelector.select()` only. Ignores epistemic domains, interaction types, disposition.
- **Agency** does string-exact disposition matching (`"collaborative".equals(actual)`) when vocabulary subsumption exists.

The gap between what eidos offers and what consumers use is the biggest missed opportunity. The primitives work; the composition is missing.

## Solution

A thin routing facade SPI (`AgentRouter`) that bakes in three-dimensional vocabulary-aware matching — capability × interaction type × disposition — behind a single entry point. Consumers call `route(AgentRoutingRequest)` and get a `AgentRoutingResult` with full metadata on what drove the selection.

---

## New Types (api/)

### AgentRoutingRequest

Builder record carrying all optional filtering dimensions. `tenancyId` is required; everything else is optional.

```java
public record AgentRoutingRequest(
    String tenancyId,          // required
    String slot,               // optional — slot-based filtering
    String capabilityName,     // optional — capability to match
    String interactionType,    // optional — required interaction type (vocabulary-aware)
    String taskDomain,         // optional — epistemic domain pre-filter
    String goalName,           // optional — filter by declared goal
    Integer maxDepth,          // optional — max subsumption depth
    Map<DispositionAxis, String> dispositionPreferences  // optional — preferred values per axis
) {
    // compact constructor validates tenancyId not null
    // dispositionPreferences defensively copied
}
```

Builder follows existing eidos conventions (`AgentCapability.Builder`, `AgentDisposition.Builder`):

```java
AgentRoutingRequest.builder()
    .tenancyId("tenant-1")
    .slot("legal-review")
    .capability("code-review")
    .interactionType("QUERY")
    .taskDomain("java")
    .preferDisposition(DispositionAxis.AUTONOMY, "autonomous")
    .preferDisposition(DispositionAxis.CONFLICT_MODE, "competing")
    .build();
```

### AgentRoutingResult

Sealed type paralleling `AgentSelection` but carrying routing metadata:

```java
public sealed interface AgentRoutingResult {

    record Routed(
        AgentDescriptor agent,
        ResolvedCapability resolvedCapability,
        double trustScore,
        double diversityBonus,
        AgentRoutingMetadata metadata,
        String reason
    ) implements AgentRoutingResult {}

    record NoneAvailable(String reason) implements AgentRoutingResult {}

    record Escalated(
        String capabilityName,
        EscalationKind kind,
        String reason
    ) implements AgentRoutingResult {}
}
```

### AgentRoutingMetadata

Carries the per-dimension match information that drove the selection:

```java
public record AgentRoutingMetadata(
    Double epistemicScore,                          // confidence in taskDomain, null if no domain queried
    MatchDegree interactionTypeMatch,               // null if no interaction type queried
    Map<DispositionAxis, MatchDegree> dispositionMatches  // empty if no disposition queried
) {}
```

### AgentRoutingCandidate

Standalone record returned by `routeAll()`. Not part of the `AgentRoutingResult` sealed hierarchy — there is no polymorphic relationship between candidates (filter-pass, not trust-scored) and routing results (trust-scored selection outcomes). Keeping them separate avoids dead switch branches when consumers pattern-match on `route()` results.

```java
public record AgentRoutingCandidate(
    AgentDescriptor agent,
    ResolvedCapability resolvedCapability,
    AgentRoutingMetadata metadata
) {}
```

---

## SPI (api/)

### AgentRouter

```java
public interface AgentRouter {
    AgentRoutingResult route(AgentRoutingRequest request);
    List<AgentRoutingCandidate> routeAll(AgentRoutingRequest request);
}
```

- `route()` — returns the single best match, or `NoneAvailable`/`Escalated`. Runs the full pipeline including `AgentSelector.select()` for trust-scored final selection.
- `routeAll()` — returns all agents that pass the filtering and health pipeline (steps 1-4b) as `AgentRoutingCandidate` records. When `capabilityName` is specified, results are ranked by capability match quality (best first, per OWLS-MX ordering from `AgentRegistry.find()`). When no capability is queried, ordering is by agent ID (deterministic but without semantic ranking). `AgentRoutingCandidate` carries `AgentRoutingMetadata` but intentionally omits trust fields — trust scoring is a selection concern, not a filtering concern. This distinction is type-safe: consumers cannot confuse "trust not computed" with "trust score is zero." Empty list when none qualify. Consumers who need trust-scored selection use `route()`. Consumers who need a list of capable agents (for fan-out, delegation offers, or UI display) use `routeAll()`.

---

## Default Implementation (runtime/)

### DefaultAgentRouter

`@ApplicationScoped` bean composing existing SPIs. Pipeline:

```
AgentRoutingRequest
    │
    ▼
┌─────────────────────────┐
│ 1. Build AgentQuery     │  Translate AgentRoutingRequest fields to AgentQuery
│    from request         │  (slot, capabilityName, tenancyId, taskDomain, goalName, maxDepth)
└────────┬────────────────┘
         │
         ▼
┌─────────────────────────┐
│ 2. AgentRegistry.find() │  Vocabulary-aware capability matching (existing)
│                         │  Returns List<AgentMatch> ordered by match quality
└────────┬────────────────┘
         │
         ▼
┌─────────────────────────┐
│ 2b. Resolve effective   │  For each AgentMatch, call
│     descriptors         │  effectiveAgentResolver.applyOverlays(match.descriptor())
│                         │  to get the runtime-effective identity. Reconstruct:
│                         │  new AgentMatch(effectiveDesc, match.resolvedCapability())
│                         │  All subsequent steps (3-5) operate on effective descriptors.
└────────┬────────────────┘
         │
         ▼
┌─────────────────────────┐
│ 3. Interaction type     │  If interactionType specified:
│    filter               │  For each AgentMatch:
│                         │    - resolvedCapability != null: check its supportedInteractions
│                         │    - resolvedCapability == null: check ALL agent capabilities
│                         │  Match via VocabularyRegistry.match()
│                         │  Only Exact and Plugin degrees pass (not Specialization)
│                         │  Absent supportedInteractions on a capability = pass (open-world)
│                         │  Remove agents with no matching interaction type
└────────┬────────────────┘
         │
         ▼
┌─────────────────────────┐
│ 4. Disposition filter   │  If dispositionPreferences specified:
│    + scoring            │  For each remaining agent, for each requested axis:
│                         │    - Absent axis (agent has no value): pass with null
│                         │      MatchDegree in metadata (open-world assumption)
│                         │    - Present axis: resolve vocab URI via vocabUriForAxis()
│                         │      • URI present: VocabularyRegistry.match() subsumption
│                         │      • URI absent: string-exact comparison (Exact or None)
│                         │    - Match result None: filtered out
│                         │  Capture per-axis MatchDegree in AgentRoutingMetadata
│                         │  (null = axis not declared by agent, not a filter-out)
└────────┬────────────────┘
         │
         ▼
┌─────────────────────────┐
│ 4b. Health filter       │  For each remaining agent:
│                         │    - Capability tag from resolvedCapability.capability().name()
│                         │      or request capabilityName; if both null → skip (agent passes)
│                         │    - Probe CapabilityHealth with resolved tag
│                         │  Pass: Ready, Degraded, EpistemicallyWeak, BehavioralViolation
│                         │  Filter out: Overloaded, Unavailable, Excluded
│                         │  Runs for BOTH route() and routeAll().
│                         │  routeAll() exits here → build AgentRoutingCandidate list.
│                         │  route() continues to step 5.
└────────┬────────────────┘
         │
         ▼
┌─────────────────────────┐
│ 5. AgentSelector.select │  Delegate to existing selector for trust scoring,
│    (route() only)       │  diversity bonus, escalation. The selector may
│                         │  redundantly re-check health (harmless — idempotent).
└────────┬────────────────┘
         │
         ▼
┌─────────────────────────┐
│ 6. Build AgentRoutingResult  │  Compose AgentSelection result with AgentRoutingMetadata
│                         │  (epistemic score, interaction match, disposition matches)
└─────────────────────────┘
```

### Epistemic Score Extraction

When `taskDomain` is specified and the selected agent has `epistemicDomains` on its resolved capability, the facade extracts the confidence score for that domain and includes it in `AgentRoutingMetadata.epistemicScore()`. This is read-only extraction — no filtering by epistemic score (that's a consumer policy decision).

### Interaction Type Matching

Uses `VocabularyRegistry.match(vocabUri, agentDeclaredValue, requestedValue)` with the interaction type vocabulary URI (`urn:casehub:vocab:interaction-type`).

**Only `Exact` and `Plugin` match degrees pass.** Plugin means the agent declares a broader interaction type than requested — the agent can handle the request and more (e.g., agent declares `DIRECTIVE`, request is `QUERY` → Plugin(1) because DIRECTIVE subsumes QUERY). Specialization means the agent declares a narrower type than requested — the agent handles only a subset (e.g., agent declares `QUERY`, request is `DIRECTIVE` → Specialization(1)) and is **filtered out**. This prevents routing a DIRECTIVE request to an agent that only handles QUERY interactions.

When `capabilityName` is null (no resolved capability), the filter checks **all capabilities** on the agent's descriptor: if any capability has a `supportedInteractions` list containing a passing match (Exact or Plugin), the agent passes. The best match degree across all capabilities is captured in `AgentRoutingMetadata.interactionTypeMatch()`.

If a capability has no `supportedInteractions` declared, it passes the filter — absence means "supports all interaction types" (open-world assumption, consistent with how eidos treats absent fields). When an agent passes solely due to absent `supportedInteractions`, `interactionTypeMatch` in metadata is `null`.

### Disposition Matching

For each axis in `dispositionPreferences`:

1. Get the agent's primary term for that axis via `descriptor.disposition().primaryTerm(axis)`
2. If the agent has no value on that axis: **pass** — the axis entry in `AgentRoutingMetadata.dispositionMatches()` is `null` (open-world assumption: absent means "no information," not "incompatible")
3. Resolve the vocabulary URI for that axis on the candidate's descriptor via `vocabUriForAxis(axis)`
4. If `vocabUriForAxis` returns a URI: call `VocabularyRegistry.match(vocabUri, agentTerm, requestedTerm)` for subsumption
5. If `vocabUriForAxis` returns empty: fall back to **string-exact comparison** — `Exact` if the agent's primary term equals the requested value, `None` otherwise. This is the natural degradation path for vocabulary-ungrounded disposition values (consistent with how Agency currently does `"collaborative".equals(actual)`)
6. If the match result is `MatchDegree.None` (agent declares a value that is semantically incompatible): **filtered out**

Unlike interaction type filtering (step 3), **Specialization passes for disposition.** An agent declaring a more specific value than requested is compatible, not insufficient — if the request asks for `"cooperative"` and the agent declares `"collaborative"` (which specializes cooperative), the agent IS cooperative, just more specifically. This is the opposite of interaction types, where an agent declaring QUERY (specializing DIRECTIVE) cannot handle all DIRECTIVE subtypes.

This applies the same open-world semantics as interaction type absence ("no declaration" = pass). Only agents that **declare** an incompatible value are filtered. Consumers can inspect `AgentRoutingMetadata.dispositionMatches()` to distinguish matched axes (non-null `MatchDegree`) from undeclared axes (`null`) and make their own policy decisions.

### EffectiveAgentResolver Integration

Steps 3-5 operate on **effective** descriptors — after `EffectiveAgentResolver` has applied all `AgentIdentityOverlay` chains. The router calls `effectiveAgentResolver.applyOverlays(descriptor)` — a new public method on `EffectiveAgentResolver` that applies the overlay chain to an already-fetched descriptor. The existing `resolve(agentId, tenancyId)` re-queries the registry internally via `findById()`, which creates N+1 registry queries when the router already has descriptors from step 2. Exposing `applyOverlays` eliminates this redundancy with zero additional registry queries.

The router then reconstructs `AgentMatch` records with effective descriptors: `new AgentMatch(effectiveDesc, match.resolvedCapability())`. This ensures that **all subsequent pipeline steps, including `AgentSelector.select()` in step 5**, see overlay-modified identity. Without this reconstruction, the selector's health filtering and trust scoring would operate on pre-overlay descriptors — the router and selector would disagree about an agent's identity.

**Overlay capability-invariance:** The reconstructed `AgentMatch` retains the original `resolvedCapability` from step 2. This is correct because the overlay contract prohibits capability modification — the only production overlay (`DispositionOverlayAdapter`) modifies disposition exclusively, and the `AgentIdentityOverlay` interface's `assertIdentityInvariance` check enforces that `agentId` and `tenancyId` are immutable. If a future `AgentIdentityOverlay` implementation modifies capabilities (adds, removes, or renames them), the `resolvedCapability` coherence between the original and effective descriptors must be re-evaluated at the overlay contract level — not in the routing facade. At that point, `EffectiveAgentResolver.applyOverlays` should either re-resolve capabilities or extend its invariance check to cover capability identity.

### CDI Wiring

```java
@ApplicationScoped
public class DefaultAgentRouter implements AgentRouter {

    private final AgentRegistry registry;
    private final AgentSelector selector;
    private final VocabularyRegistry vocabularyRegistry;
    private final EffectiveAgentResolver effectiveAgentResolver;
    private final CapabilityHealth capabilityHealth;

    @Inject
    public DefaultAgentRouter(AgentRegistry registry,
                              AgentSelector selector,
                              VocabularyRegistry vocabularyRegistry,
                              EffectiveAgentResolver effectiveAgentResolver,
                              CapabilityHealth capabilityHealth) {
        this.registry = registry;
        this.selector = selector;
        this.vocabularyRegistry = vocabularyRegistry;
        this.effectiveAgentResolver = effectiveAgentResolver;
        this.capabilityHealth = capabilityHealth;
    }
}
```

No `@DefaultBean` — this is a concrete `@ApplicationScoped`. Consumers displace it with `@Alternative @Priority(1)` following the standard eidos pattern. The engine's routing module (`casehub-eidos-routing` in casehub-engine) can later provide an `EngineAwareAgentRouter` if engine-specific logic is needed — importing the `AgentRouter` SPI from eidos-api and providing its own implementation, following the same pattern as `EngineAwareAgentSelector`.

---

## What This Does NOT Do

- **Does not replace AgentRegistry or AgentSelector** — composes them. Consumers using those directly continue to work.
- **Does not add JPA or persistence** — pure CDI composition of existing beans.
- **Does not change existing consumers** — purely additive. Migration is optional.
- **Does not filter by epistemic score** — surfaces the score in metadata for consumer-side policy decisions.
- **Does not introduce a new module** — lives in api/ (SPI) and runtime/ (impl).

---

## Consumer Migration Path

### Before (qhorus-style)

```java
var query = AgentQuery.byCapabilityAndDomain("code-review", "java", tenancyId);
var matches = registry.find(query);
var selection = selector.select(matches, SelectionContext.of(tenancyId, "code-review", "java"));
// pattern match on AgentSelection...
// no interaction type filtering, no disposition matching, no epistemic visibility
```

### After

```java
var result = router.route(AgentRoutingRequest.builder()
    .tenancyId(tenancyId)
    .capability("code-review")
    .interactionType("QUERY")
    .taskDomain("java")
    .preferDisposition(DispositionAxis.AUTONOMY, "autonomous")
    .build());

switch (result) {
    case AgentRoutingResult.Routed r -> {
        // r.agent(), r.metadata().epistemicScore(), r.metadata().dispositionMatches()
    }
    case AgentRoutingResult.NoneAvailable n -> { /* ... */ }
    case AgentRoutingResult.Escalated e -> { /* ... */ }
}
```

---

## Testing Strategy

- **Unit tests (api/):** AgentRoutingRequest validation, AgentRoutingMetadata construction, AgentRoutingResult sealed type exhaustiveness
- **Unit tests (runtime/):** DefaultAgentRouter with in-memory implementations — test each pipeline stage in isolation:
  - Capability-only routing (delegates to find + select)
  - Interaction type filtering (with and without vocabulary grounding)
  - Disposition filtering + scoring (subsumption, absent values, partial axis matches)
  - Epistemic score extraction
  - Health filtering (tag resolution from resolvedCapability/request, null-tag pass-through)
  - routeAll ordering (by match quality when capability queried, by agent ID otherwise)
- **Integration tests (examples/):** End-to-end scenario combining all three dimensions with registered vocabularies

---

## References

- `api/src/main/java/io/casehub/eidos/api/AgentRegistry.java` — SPI being composed
- `api/src/main/java/io/casehub/eidos/api/AgentSelector.java` — SPI being composed
- `api/src/main/java/io/casehub/eidos/api/CapabilityResolver.java` — subsumption matching utility
- `api/src/main/java/io/casehub/eidos/api/AgentQuery.java` — existing query type (translated from AgentRoutingRequest)
- `api/src/main/java/io/casehub/eidos/api/AgentSelection.java` — sealed result pattern (paralleled by AgentRoutingResult)
- `api/src/main/java/io/casehub/eidos/api/AgentCapability.java` — capability metadata fields surfaced in AgentRoutingMetadata
- `api/src/main/java/io/casehub/eidos/api/AgentDisposition.java` — disposition axes used in filtering
- `api/src/main/java/io/casehub/eidos/api/MatchDegree.java` — OWLS-MX match degree used throughout
- `runtime/src/main/java/io/casehub/eidos/runtime/selector/SimpleAgentSelector.java` — default selector composed by router
- `docs/protocols/universal/module-tier-structure.md` — Tier 1 api/ placement rationale
- `docs/protocols/casehub/platform-api-scope.md` — eidos types stay in eidos-api
- `docs/protocols/casehub/eidos-spi-agent-scope-requires-tenancy-id.md` — tenancyId required on agent-scoped methods
- casehubio/eidos#290 — issue describing the routing facade
- casehubio/eidos#288 — InteractionTypeTerm vocabulary (CLOSED — dependency satisfied, `InteractionTypeTerm` exists in `vocab/`)
