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

---

## SPI (api/)

### AgentRouter

```java
public interface AgentRouter {
    AgentRoutingResult route(AgentRoutingRequest request);
    List<AgentRoutingResult> routeAll(AgentRoutingRequest request);
}
```

- `route()` — returns the single best match, or `NoneAvailable`/`Escalated`. Runs the full pipeline including `AgentSelector.select()` for trust-scored final selection.
- `routeAll()` — returns all agents that pass the filtering pipeline (steps 1-4), ranked by capability match quality (best first). Each entry carries `AgentRoutingMetadata` but `trustScore` and `diversityBonus` are 0.0 (trust scoring is an `AgentSelector` concern, and the selector API returns a single winner). Empty list when none qualify. Consumers who need trust-scored selection use `route()`. Consumers who need a list of capable agents (for fan-out, delegation offers, or UI display) use `routeAll()`.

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
│    from request         │  (capabilityName, tenancyId, taskDomain, goalName, maxDepth)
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
│ 2b. Resolve effective   │  For each AgentMatch, apply EffectiveAgentResolver
│     descriptors         │  overlay chain to get the runtime-effective identity.
│                         │  Overlays can modify disposition, capabilities, etc.
│                         │  Steps 3-4 operate on effective descriptors.
└────────┬────────────────┘
         │
         ▼
┌─────────────────────────┐
│ 3. Interaction type     │  If interactionType specified:
│    filter               │  For each AgentMatch, check resolved capability's
│                         │  supportedInteractions via VocabularyRegistry.match()
│                         │  Remove agents with no matching interaction type
└────────┬────────────────┘
         │
         ▼
┌─────────────────────────┐
│ 4. Disposition filter   │  If dispositionPreferences specified:
│    + scoring            │  For each remaining agent, for each requested axis:
│                         │    - Resolve vocab URI via descriptor.vocabUriForAxis()
│                         │    - Match requested value against agent's primary term
│                         │      using VocabularyRegistry.match()
│                         │    - Absent axis (agent has no value): pass with null
│                         │      MatchDegree in metadata (open-world assumption)
│                         │    - Present axis with None match: filtered out
│                         │  Capture per-axis MatchDegree in AgentRoutingMetadata
│                         │  (null = axis not declared by agent, not a filter-out)
└────────┬────────────────┘
         │
         ▼
┌─────────────────────────┐
│ 5. AgentSelector.select │  Delegate to existing selector for trust scoring,
│                         │  diversity bonus, health filtering, escalation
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

Uses `VocabularyRegistry.match()` with the interaction type vocabulary URI (`urn:casehub:vocab:interaction-type`). This means requesting `QUERY` will match agents declaring `DIRECTIVE` (since QUERY specializes DIRECTIVE in the Searle hierarchy). The match degree is captured in `AgentRoutingMetadata.interactionTypeMatch()`.

If a capability has no `supportedInteractions` declared, it passes the filter — absence means "supports all interaction types" (open-world assumption, consistent with how eidos treats absent fields).

### Disposition Matching

For each axis in `dispositionPreferences`:

1. Resolve the vocabulary URI for that axis on the candidate's descriptor via `vocabUriForAxis(axis)`
2. Get the agent's primary term for that axis via `descriptor.disposition().primaryTerm(axis)`
3. If the agent has no value on that axis: **pass** — the axis entry in `AgentRoutingMetadata.dispositionMatches()` is `null` (open-world assumption: absent means "no information," not "incompatible")
4. If the agent has a value: call `VocabularyRegistry.match(vocabUri, agentTerm, requestedTerm)` for subsumption
5. If the match result is `MatchDegree.None` (agent declares a value that is semantically incompatible): **filtered out**

This applies the same open-world semantics as interaction type absence ("no declaration" = pass). Only agents that **declare** an incompatible value are filtered. Consumers can inspect `AgentRoutingMetadata.dispositionMatches()` to distinguish matched axes (non-null `MatchDegree`) from undeclared axes (`null`) and make their own policy decisions.

### EffectiveAgentResolver Integration

Steps 3-4 operate on **effective** descriptors — after `EffectiveAgentResolver` has applied all `AgentIdentityOverlay` chains. This ensures that tenancy-specific disposition overrides, lived disposition adaptations, and other overlay modifications are reflected in routing decisions. Without this, an overlay that changes an agent's disposition value would have no effect on disposition-filtered routing.

### CDI Wiring

```java
@ApplicationScoped
public class DefaultAgentRouter implements AgentRouter {

    private final AgentRegistry registry;
    private final AgentSelector selector;
    private final VocabularyRegistry vocabularyRegistry;
    private final EffectiveAgentResolver effectiveAgentResolver;

    @Inject
    public DefaultAgentRouter(AgentRegistry registry,
                              AgentSelector selector,
                              VocabularyRegistry vocabularyRegistry,
                              EffectiveAgentResolver effectiveAgentResolver) {
        this.registry = registry;
        this.selector = selector;
        this.vocabularyRegistry = vocabularyRegistry;
        this.effectiveAgentResolver = effectiveAgentResolver;
    }
}
```

No `@DefaultBean` — this is a concrete `@ApplicationScoped`. Consumers displace it with `@Alternative @Priority(1)` following the standard eidos pattern. The routing module (`casehub-eidos-routing`) can later provide an `EngineAwareAgentRouter` if engine-specific logic is needed.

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
  - routeAll ordering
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
- casehubio/eidos#288 — InteractionTypeTerm vocabulary (dependency)
