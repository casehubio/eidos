# Weighted Actor Type Boundaries for Diversity Bonus — Design Spec

**Issue:** casehubio/eidos#284
**Parent:** casehubio/eidos#282 (actor type variety in diversity assessment)
**Date:** 2026-11-30

## Summary

Replace the binary actor type diversity gate in `SimpleAgentSelector` with
weighted pair boundaries that reflect the epistemic independence between
observation mechanism types. HUMAN↔AGENT represents fully independent
failure modes (biological cognition vs. statistical inference).
AGENT↔SYSTEM shares infrastructure and provider, giving weaker epistemic
independence. The current flat gate treats all type transitions equally,
overvaluing AGENT↔SYSTEM diversity.

## Design Principles

1. **Fact vs. policy separation.** The assessor reports which actor types
   are present (factual observation). The selector applies pair weights
   (epistemic judgment) at selection time.

2. **Fixed constants, not config.** Pair weights are epistemic properties
   of the type system — HUMAN↔AGENT independence doesn't vary by
   deployment. The sole config knob is `actorTypeDelta` (how much to
   reward diversity, existing from #282). What to reward = configurable.
   How to measure = fixed.

3. **Cardinality assumption.** The design assumes `ActorType` has exactly
   3 values: HUMAN, AGENT, SYSTEM. The direct lookup approach and fixed
   constants depend on this. If `ActorType` grows to 4+, the pair count
   grows and the lookup must be extended — triggering re-evaluation of
   whether a general pair-weight mechanism is warranted.

## Deliverables

### 1. Assessment record — EvidenceDiversityAssessment

**Module:** `api`

Replace `int distinctActorTypeCount` with `Set<ActorType> actorTypes`:

```java
public record EvidenceDiversityAssessment(
        int sameUnitCount,
        int crossUnitCount,
        int unknownCount,
        int distinctUnitCount,
        double meanOrgDistance,
        int maxOrgDistance,
        Set<ActorType> actorTypes,          // CHANGED: was int distinctActorTypeCount
        EvidenceDiversityLevel unitDiversityLevel,
        List<String> warnings
) {
    public static final EvidenceDiversityAssessment UNKNOWN =
            new EvidenceDiversityAssessment(0, 0, 0, 0, 0.0, 0,
                                            Set.of(), EvidenceDiversityLevel.UNKNOWN, List.of());

    public EvidenceDiversityAssessment {
        // ... existing validations ...
        Objects.requireNonNull(actorTypes, "actorTypes must not be null");
        actorTypes = Set.copyOf(actorTypes);
    }
}
```

**Rationale for removal of `distinctActorTypeCount`:** The count is
derivable as `actorTypes().size()`. Keeping both creates an unvalidated
semantic invariant (count must equal set size) that the compact
constructor does not enforce. Pre-release code with zero external
consumers — no backward-compat concern.

**Rationale for `Set<ActorType>` not `Set<String>`:**
`casehub-eidos-api` already depends on `casehub-platform-api` which
contains `ActorType`. Using the enum provides compile-time safety and
compiler-surfaced coverage when ActorType evolves.

### 2. Snapshot extraction — SnapshotExtractionUtil

**Module:** `org-runtime`

Change `extractActorType` to return `ActorType` (nullable):

```java
public static ActorType extractActorType(Map<String, Object> snapshot) {
    if (snapshot == null || !snapshot.containsKey(ATTESTOR_TYPE_KEY)) {
        return null;
    }
    Object raw = snapshot.get(ATTESTOR_TYPE_KEY);
    if (!(raw instanceof String s)) {
        return null;
    }
    try {
        return ActorType.valueOf(s);
    } catch (IllegalArgumentException e) {
        return null;
    }
}
```

Null-safe: returns null for missing keys, non-string values, and
unrecognised type strings (future-proofing against schema evolution).

### 3. Assessor update — DefaultEvidenceDiversityAssessor

**Module:** `org-runtime`

Change from `Set<String>` collection to `Set<ActorType>`:

```java
Set<ActorType> distinctActorTypes = EnumSet.noneOf(ActorType.class);

for (Map<String, Object> snapshot : snapshots) {
    // ... existing org-distance extraction ...

    ActorType actorType = SnapshotExtractionUtil.extractActorType(snapshot);
    if (actorType != null) {
        distinctActorTypes.add(actorType);
    }
}
```

Pass `Set.copyOf(distinctActorTypes)` (or the EnumSet directly) into
the `EvidenceDiversityAssessment` constructor.

### 4. Selector — SimpleAgentSelector

**Module:** `runtime`

Replace the binary gate with weighted pair lookup using fixed constants:

```java
// Fixed epistemic pair weights — properties of the type system, not deployment config
private static final double WEIGHT_HUMAN_AGENT  = 1.0;
private static final double WEIGHT_HUMAN_SYSTEM = 0.7;
private static final double WEIGHT_AGENT_SYSTEM = 0.3;

private double computeActorTypeDiversityComponent(EvidenceDiversityAssessment assessment) {
    if (actorTypeDelta <= 0.0) return 0.0;
    double w = strongestPairWeight(assessment.actorTypes());
    if (w <= 0.0) return 0.0;
    return actorTypeDelta * w;
}

private static double strongestPairWeight(Set<ActorType> types) {
    if (types.size() < 2) return 0.0;
    boolean hasHuman = types.contains(ActorType.HUMAN);
    boolean hasAgent = types.contains(ActorType.AGENT);
    boolean hasSystem = types.contains(ActorType.SYSTEM);
    if (hasHuman && hasAgent)  return WEIGHT_HUMAN_AGENT;
    if (hasHuman && hasSystem) return WEIGHT_HUMAN_SYSTEM;
    if (hasAgent && hasSystem) return WEIGHT_AGENT_SYSTEM;
    return 0.0;
}
```

The order of if-checks implements max-weight selection: HUMAN↔AGENT
(1.0) is checked first; if present, the lower-weight pairs are
irrelevant. No pair enumeration, no weight map traversal.

**Existing config property retained:**
`casehub.eidos.selector.diversity.actor-type-delta=0.02` — controls
how much diversity is rewarded. Set to 0 to disable.

**Effective bonus examples:**
- HUMAN + AGENT attestors: `0.02 × 1.0 = 0.020` (unchanged from #282)
- HUMAN + SYSTEM attestors: `0.02 × 0.7 = 0.014`
- AGENT + SYSTEM attestors: `0.02 × 0.3 = 0.006` (70% reduction from flat gate)
- All three types: `0.02 × 1.0 = 0.020` (HUMAN↔AGENT dominates)
- Single type: `0.0` (unchanged)

### 5. Reason string and event updates

Update the reason string in `SimpleAgentSelector.select()` to use
`actorTypes().size()` instead of `distinctActorTypeCount()`.

Update `DiversityBonusAppliedEvent` consumers if they read the
removed field (they receive the full `EvidenceDiversityAssessment`
record, so the field change propagates automatically).

### 6. Cascade updates

All consumers of `distinctActorTypeCount` must migrate to
`actorTypes().size()`:

- `SimpleAgentSelectorTest` — update test setup and assertions
- `EvidenceDiversityAssessmentTest` — update constructor tests
- `DefaultEvidenceDiversityAssessorTest` — update assertions
- `NoOpEvidenceDiversityAssessor` — return `Set.of()` instead of `0`
- `InMemoryDiversityAssessmentSource` — no change (stores the record)
- `DiversityAssessmentTrustCallbackTest` — update assertions
- `InMemoryTrustObservabilityCollectorTest` — update if it reads count

## Formula Summary

```
totalDiversityBonus = unitComponent + actorTypeComponent

unitComponent = baseDelta × breadth × distanceQuality    (unchanged)

actorTypeComponent = actorTypeDelta × strongestPairWeight(actorTypes)
  actorTypeDelta         = 0.02 (default, configurable)
  strongestPairWeight    = max(pairWeight for present type pairs)

  Fixed pair weights:
    HUMAN↔AGENT  = 1.0  (fully independent — uncorrelated failure modes)
    HUMAN↔SYSTEM = 0.7  (moderate — different mechanism, SYSTEM deterministic)
    AGENT↔SYSTEM = 0.3  (weak — shared infra, correlated failure modes)

  gated on: actorTypes.size() ≥ 2

Maximum total bonus at defaults: 0.03 + 0.02 = 0.05  (unchanged)
```

## Testing Strategy

### Unit tests

- **EvidenceDiversityAssessmentTest:**
  - Constructor validation: `actorTypes` non-null, defensively copied
  - `UNKNOWN` sentinel has empty set
  - `actorTypes().size()` derivation works correctly

- **SnapshotExtractionUtilTest:**
  - `extractActorType()` returns `ActorType` enum for valid strings
  - Returns null for unrecognised strings, non-string values, missing key

- **DefaultEvidenceDiversityAssessorTest:**
  - Single type → `actorTypes` has 1 element
  - Mixed types → correct distinct set
  - Missing attestor-type key → empty set
  - Null snapshots → UNKNOWN with empty set

- **SimpleAgentSelectorTest:**
  - HUMAN + AGENT → full `actorTypeDelta` (weight 1.0)
  - HUMAN + SYSTEM → `actorTypeDelta × 0.7`
  - AGENT + SYSTEM → `actorTypeDelta × 0.3`
  - All three types → full `actorTypeDelta` (HUMAN↔AGENT dominates)
  - Single type → 0
  - `actorTypeDelta = 0` → disabled regardless of types
  - Combined unit + actor type bonus

## References

- [arXiv 2609.01873](https://arxiv.org/abs/2609.01873) — Bara 2026, "Epistemic Sybil Resistance"
- `docs/specs/issue-282-actor-type-diversity/2026-11-30-actor-type-diversity-design.md` — parent design
- `docs/blog/2026-11-30-mdp02-different-eyes-different-evidence.md` — epistemic independence rationale
- `runtime/.../SimpleAgentSelector.java` — current binary gate
- `api/.../EvidenceDiversityAssessment.java` — current assessment record
- `org-runtime/.../DefaultEvidenceDiversityAssessor.java` — current assessor
- `org-runtime/.../SnapshotExtractionUtil.java` — snapshot extraction
- Issue #285 — actor type evenness (deferred, type space stability assumption)
