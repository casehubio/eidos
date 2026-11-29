# Diversity Bonus for Trust Scores — Design Spec

**Issue:** casehubio/eidos#265
**Epic:** casehubio/eidos#261 (anti-gaming closure)
**Date:** 2026-11-29

## Summary

Add a selection-time diversity bonus so that agents whose trust scores are backed by structurally diverse attestor groups receive a small ranking advantage. This complements the independence cap's negative signal (#257) with a positive counterpart: the cap penalizes homogeneity, the bonus rewards heterogeneity.

The bonus operates at selection time in `SimpleAgentSelector`, not in the relevance factor pipeline (mass-preserving normalization makes relevance-factor bonuses a no-op — #266 spec). Trust scores measure observed performance; diversity adjusts selection preference based on evidence quality.

## Architecture

Five layers of change, four modules touched:

```
WRITE PATH (attestation time — org-runtime):
  OrgDistanceAttestationEnricher
    writes "org-distance" (existing)
    writes "attestor-unit-ids" (NEW — list of org unit IDs the attestor belongs to)

ASSESSMENT PATH (trust computation time — org-runtime):
  DefaultCrossUnitEvidenceAssessor
    reads enriched snapshots → computes distinctUnitCount, meanOrgDistance
    returns enriched CrossUnitEvidenceAssessment
    records DiversitySignal to TrustObservabilityCollector (existing)

DIVERSITY DATA PATH (caller-mediated — new SPI):
  DiversityAssessmentSource (eidos-api)
    record(tenancyId, agentId, assessment) ← called by trust pipeline caller
    latestAssessment(tenancyId, agentId) → CrossUnitEvidenceAssessment
    maxObservedDistance(tenancyId) → int
    CDI ladder: NoOp @DefaultBean, InMemory @Alternative @Priority(1)

SELECTION PATH (agent selection time — runtime):
  SimpleAgentSelector
    injects DiversityAssessmentSource
    queries latestAssessment per candidate
    computes graduated bonus
    ranks by trustScore + diversityBonus
    reports both on AgentSelection.Selected (new diversityBonus field)
    fires DiversityBonusAppliedEvent CDI event

OBSERVABILITY (selection-tier — api):
  DiversityBonusAppliedEvent (CDI event, not TrustObservabilitySignal)
    tenancyId, agentId, bonus, assessment, trustScoreBefore
```

## Deliverables

### 1. Snapshot enrichment — OrgDistanceAttestationEnricher

**Module:** `org-runtime`
**File:** `io.casehub.eidos.org.runtime.trust.OrgDistanceAttestationEnricher`

Add `attestor-unit-ids` to the attestation's `relevanceSnapshot` JSON alongside the existing `org-distance`. The enricher already injects `OrgAwareDispatch`. Add injection of `Instance<OrgRegistry>` to resolve the attestor's unit memberships.

```java
@Override
public void enrich(LedgerAttestation attestation, LedgerEntry entry) {
    int distance = orgAwareDispatch.orgDistance(
            attestation.attestorId, entry.actorId, entry.tenancyId);

    if (distance < 0) {
        return;
    }

    Map<String, Object> snapshot = parseOrCreateSnapshot(attestation);
    snapshot.put(OrgDistanceUtil.SNAPSHOT_KEY, distance);

    if (orgRegistryInstance.isResolvable()) {
        List<String> unitIds = orgRegistryInstance.get()
                .unitsFor(attestation.attestorId, entry.tenancyId).stream()
                .map(OrganizationalUnit::unitId)
                .toList();
        if (!unitIds.isEmpty()) {
            snapshot.put(OrgDistanceUtil.ATTESTOR_UNIT_IDS_KEY, unitIds);
        }
    }

    attestation.relevanceSnapshot = MAPPER.writeValueAsString(snapshot);
}
```

`Instance<OrgRegistry>` (not direct injection) because the enricher is `@ApplicationScoped` and `OrgRegistry` may not be resolvable in all deployment topologies. When unsatisfied, `attestor-unit-ids` is not written — downstream assessor falls back gracefully.

**OrgDistanceUtil** gains:
```java
static final String ATTESTOR_UNIT_IDS_KEY = "attestor-unit-ids";

@SuppressWarnings("unchecked")
public static List<String> extractUnitIds(Map<String, Object> snapshot) {
    if (snapshot == null || !snapshot.containsKey(ATTESTOR_UNIT_IDS_KEY)) {
        return List.of();
    }
    Object raw = snapshot.get(ATTESTOR_UNIT_IDS_KEY);
    if (!(raw instanceof List<?> list)) {
        return List.of();
    }
    return list.stream()
            .filter(String.class::isInstance)
            .map(String.class::cast)
            .toList();
}
```

### 2. Assessment enrichment — CrossUnitEvidenceAssessment

**Module:** `api` (eidos-api)
**File:** `io.casehub.eidos.api.CrossUnitEvidenceAssessment`

Add two fields:

```java
public record CrossUnitEvidenceAssessment(
        int sameUnitCount,
        int crossUnitCount,
        int unknownCount,
        int distinctUnitCount,
        double meanOrgDistance,
        EvidenceDiversityLevel level,
        List<String> warnings
) {
    public static final CrossUnitEvidenceAssessment UNKNOWN =
            new CrossUnitEvidenceAssessment(0, 0, 0, 0, 0.0,
                    EvidenceDiversityLevel.UNKNOWN, List.of());

    public CrossUnitEvidenceAssessment {
        Objects.requireNonNull(level, "level must not be null");
        Objects.requireNonNull(warnings, "warnings must not be null");
        if (sameUnitCount < 0 || crossUnitCount < 0 || unknownCount < 0) {
            throw new IllegalArgumentException("Counts must be non-negative");
        }
        if (distinctUnitCount < 0) {
            throw new IllegalArgumentException("distinctUnitCount must be non-negative");
        }
        if (meanOrgDistance < 0.0) {
            throw new IllegalArgumentException("meanOrgDistance must be non-negative");
        }
        warnings = List.copyOf(warnings);
    }
}
```

**Breaking change:** New fields in record constructor. All existing callers must be updated. Known callers:
- `DefaultCrossUnitEvidenceAssessor` (org-runtime) — will be redesigned
- `NoOpCrossUnitEvidenceAssessor` (eidos-core) — returns UNKNOWN constant
- Tests — mechanical migration

Pre-release stage — no backward compatibility concern.

### 3. Assessment computation — DefaultCrossUnitEvidenceAssessor

**Module:** `org-runtime`
**File:** `io.casehub.eidos.org.runtime.trust.DefaultCrossUnitEvidenceAssessor`

Revised `assess()` algorithm:

1. **Null/empty guard** — return `UNKNOWN` (unchanged)
2. **Classify and collect** — for each snapshot:
   - Extract `org-distance` via `OrgDistanceUtil.extractDistance()` → classify as same-unit (1), cross-unit (>1), unknown
   - Extract `attestor-unit-ids` via `OrgDistanceUtil.extractUnitIds()` → collect into a `Set<String>` for distinct counting
   - Accumulate distances for mean computation (exclude unknown/negative)
3. **Compute new metrics:**
   - `distinctUnitCount` = size of collected unit ID set. If no snapshots have `attestor-unit-ids`, this is 0 (graceful fallback for historical attestations).
   - `meanOrgDistance` = sum of valid distances / count of valid distances. If no valid distances, this is 0.0.
4. **Classify level** — unchanged (`crossUnit >= minCrossUnit` → DIVERSE, else HOMOGENEOUS)
5. **Build result** — include new fields
6. **Record DiversitySignal** — unchanged (observability)

### 4. DiversityAssessmentSource SPI

**Module:** `api` (eidos-api)
**File:** `io.casehub.eidos.api.DiversityAssessmentSource`

```java
package io.casehub.eidos.api;

public interface DiversityAssessmentSource {

    void record(String tenancyId, String agentId,
                CrossUnitEvidenceAssessment assessment);

    CrossUnitEvidenceAssessment latestAssessment(String tenancyId, String agentId);

    int maxObservedDistance(String tenancyId);
}
```

- `record()` — stores the latest assessment per (tenancyId, agentId) and updates the tenancy-wide `maxObservedDistance` from the assessment's `meanOrgDistance` data. Called by the trust computation pipeline's caller after invoking `CrossUnitEvidenceAssessor.assess()`.
- `latestAssessment()` — returns the most recent assessment. Returns `CrossUnitEvidenceAssessment.UNKNOWN` if no data.
- `maxObservedDistance()` — returns the maximum org-distance observed across all agents in the tenancy. Returns 0 if no data (bonus formula produces 0.0 when max is 0).

**NoOp implementation** — `eidos-core`:

```java
package io.casehub.eidos.core.trust;

public class NoOpDiversityAssessmentSource implements DiversityAssessmentSource {

    @Override
    public void record(String tenancyId, String agentId,
                       CrossUnitEvidenceAssessment assessment) {
    }

    @Override
    public CrossUnitEvidenceAssessment latestAssessment(String tenancyId, String agentId) {
        return CrossUnitEvidenceAssessment.UNKNOWN;
    }

    @Override
    public int maxObservedDistance(String tenancyId) {
        return 0;
    }
}
```

Wired via `@Produces @DefaultBean` in `EidosCoreProducer`.

**InMemory implementation** — `persistence-memory`:

```java
package io.casehub.eidos.memory;

@Alternative
@Priority(1)
@ApplicationScoped
public class InMemoryDiversityAssessmentSource implements DiversityAssessmentSource {

    private final ConcurrentHashMap<String, TenancyData> store = new ConcurrentHashMap<>();

    @Override
    public void record(String tenancyId, String agentId,
                       CrossUnitEvidenceAssessment assessment) {
        var data = store.computeIfAbsent(tenancyId, k -> new TenancyData());
        data.assessments.put(agentId, assessment);

        // Track max observed distance from the raw assessment data.
        // meanOrgDistance is not the max — we need the per-snapshot distances.
        // But we only have the assessment result, not the raw snapshots.
        // Use the integer ceiling of meanOrgDistance as a lower bound;
        // the actual max distance for this batch could be higher.
        // For a precise max, the assessor should report it.
        // See note below on maxDistance field.
        int observedMax = (int) Math.ceil(assessment.meanOrgDistance());
        data.maxDistance.accumulateAndGet(observedMax, Math::max);
    }

    @Override
    public CrossUnitEvidenceAssessment latestAssessment(String tenancyId, String agentId) {
        var data = store.get(tenancyId);
        if (data == null) return CrossUnitEvidenceAssessment.UNKNOWN;
        var assessment = data.assessments.get(agentId);
        return assessment != null ? assessment : CrossUnitEvidenceAssessment.UNKNOWN;
    }

    @Override
    public int maxObservedDistance(String tenancyId) {
        var data = store.get(tenancyId);
        return data != null ? data.maxDistance.get() : 0;
    }

    private static class TenancyData {
        final ConcurrentHashMap<String, CrossUnitEvidenceAssessment> assessments =
                new ConcurrentHashMap<>();
        final AtomicInteger maxDistance = new AtomicInteger(0);
    }
}
```

**Max distance precision:** `meanOrgDistance` is a mean, not a max. To track the actual maximum distance observed in the tenancy, `CrossUnitEvidenceAssessment` should also carry a `maxOrgDistance` field — the maximum distance in the assessed batch. Add to the record:

```java
int maxOrgDistance   // maximum org-distance in the assessed snapshot batch
```

The `InMemoryDiversityAssessmentSource.record()` then updates the tenancy max from `assessment.maxOrgDistance()` directly — no ceiling approximation needed.

### 5. Selection bonus — SimpleAgentSelector

**Module:** `runtime`
**File:** `io.casehub.eidos.runtime.selector.SimpleAgentSelector`

New injected dependencies:
```java
private final Instance<DiversityAssessmentSource> diversitySourceInstance;

@ConfigProperty(name = "casehub.eidos.selector.diversity.base-delta",
                defaultValue = "0.03")
double baseDelta;

@ConfigProperty(name = "casehub.eidos.selector.diversity.target-units",
                defaultValue = "4")
int targetUnits;
```

New method:
```java
private double computeDiversityBonus(String tenancyId, String agentId) {
    if (!diversitySourceInstance.isResolvable()) {
        return 0.0;
    }
    var source = diversitySourceInstance.get();
    var assessment = source.latestAssessment(tenancyId, agentId);
    if (assessment.level() == EvidenceDiversityLevel.UNKNOWN
            || assessment.distinctUnitCount() == 0) {
        return 0.0;
    }

    int maxDistance = source.maxObservedDistance(tenancyId);
    if (maxDistance <= 0) {
        return 0.0;
    }

    double breadth = Math.min((double) assessment.distinctUnitCount() / targetUnits, 1.0);
    double distanceQuality = Math.min(assessment.meanOrgDistance() / maxDistance, 1.0);
    return baseDelta * breadth * distanceQuality;
}
```

Updated `select()`: after scoring, compute diversity bonus per candidate and add to the ranking score. The `ScoredMatch` record gains `diversityBonus`:

```java
private record ScoredMatch(AgentMatch match, double score, double diversityBonus) {
    double rankingScore() { return score + diversityBonus; }
}
```

Sort by `rankingScore()` instead of `score()`. `AgentSelection.Selected` carries both:

```java
var best = scored.getFirst();
return new AgentSelection.Selected(
    best.match().descriptor(),
    best.match().resolvedCapability(),
    best.score(),           // original trust score
    best.diversityBonus(),  // diversity adjustment
    reason);
```

### 6. AgentSelection.Selected — new diversityBonus field

**Module:** `api` (eidos-api)
**File:** `io.casehub.eidos.api.AgentSelection`

```java
record Selected(
    AgentDescriptor agent,
    @Nullable ResolvedCapability resolvedCapability,
    double trustScore,
    double diversityBonus,
    String reason
) implements AgentSelection {}
```

**Breaking change:** New field in record constructor. All callers and pattern matches must be updated. Known callers:
- `SimpleAgentSelector` (runtime) — updated in this spec
- `EngineAwareAgentSelector` (routing) — passes `0.0` for `diversityBonus` (engine routing strategies handle diversity through their own mechanisms)
- Tests and examples — mechanical migration

The `reason` field includes a diversity summary when bonus > 0: `"highest trust score + diversity bonus +0.019 (3 units, mean distance 2.5)"`.

### 7. Selection observability — DiversityBonusAppliedEvent

**Module:** `api` (eidos-api)
**File:** `io.casehub.eidos.api.DiversityBonusAppliedEvent`

```java
package io.casehub.eidos.api;

public record DiversityBonusAppliedEvent(
        String tenancyId,
        String agentId,
        double trustScore,
        double diversityBonus,
        CrossUnitEvidenceAssessment assessment
) {}
```

Fired by `SimpleAgentSelector` via `Event<DiversityBonusAppliedEvent>` when `diversityBonus > 0.0`. Observers subscribe via `@Observes` / `@ObservesAsync`. No observer required — the event is a no-op if nobody listens.

### 8. Trust pipeline wiring prerequisite

`CrossUnitEvidenceAssessor.assess()` currently has zero production callers (verified via `ide_find_references`). The SPI and both implementations exist but are not wired into any trust computation pipeline.

For the diversity bonus to function, the caller of `CrossUnitEvidenceAssessor.assess()` must also call `DiversityAssessmentSource.record()` with the result. The expected integration point is the engine's trust computation pipeline — wherever `TrustScoreComputer.compute()` runs, the caller extracts attestation snapshots, calls the assessor, and records the result.

This wiring is a cross-repo concern (engine/ledger). It is NOT in scope for this eidos spec, but is a prerequisite for end-to-end operation. File a tracking issue in casehub-engine.

**Testability without engine wiring:** The in-memory implementation of `DiversityAssessmentSource` can be populated directly in tests. The `SimpleAgentSelector` diversity bonus is testable without the full trust computation pipeline — tests populate `InMemoryDiversityAssessmentSource` with predetermined assessments and verify selection ranking.

## Configuration

| Property | Default | Description |
|----------|---------|-------------|
| `casehub.eidos.selector.diversity.base-delta` | `0.03` | Maximum bonus magnitude |
| `casehub.eidos.selector.diversity.target-units` | `4` | Distinct units for full breadth factor |
| `casehub.eidos.trust.diversity.min-cross-unit` | `2` | Existing — minimum cross-unit attestations for DIVERSE (unchanged) |

## Interaction with existing mechanisms

| Mechanism | Relationship |
|-----------|-------------|
| `IndependenceAwareRelevanceFactor` | Complementary. The cap (relevance pipeline) prevents concentrated evidence from inflating scores. The bonus (selection time) rewards spread evidence with a small ranking advantage. They don't interfere — different layers, different signals. |
| `CrossUnitEvidenceAssessor` | The assessor computes the enriched assessment. The `DiversityAssessmentSource` stores it. The selector consumes it. Clean separation: compute → store → consume. |
| `TrustObservabilityCollector` | Unchanged. The assessor still records `DiversitySignal`s for dashboard observability. The `DiversityAssessmentSource` is a parallel path for selection-tier data. No SPI changes to the collector. |
| `EngineAwareAgentSelector` | Not affected. Passes `diversityBonus = 0.0` on `Selected`. Engine routing strategies can inject `DiversityAssessmentSource` independently if they choose to incorporate diversity. |
| `OrgProximityRelevanceFactor` | Unchanged. Per-attestation accuracy weighting operates independently of the selection-time bonus. |

## Edge cases

- **No diversity data** (NoOp source, no signals recorded): `latestAssessment()` returns UNKNOWN → bonus = 0.0. Selection falls back to pure trust score ranking.
- **Historical attestations without `attestor-unit-ids`**: `distinctUnitCount` = 0 → bonus = 0.0. The bonus only activates for attestations enriched after this change.
- **`maxObservedDistance` = 0** (no distance data yet): bonus = 0.0. The formula produces 0.0 when the denominator is 0.
- **Single candidate**: Bonus still computed (for observability), ranking trivially determined.
- **All candidates have same diversity**: Bonus is uniform → ranking by trust score (effectively a no-op, correct behavior).
- **Early tenancy lifecycle** (`maxObservedDistance` is small): All agents get distanceQuality near 1.0. As deeper attestations arrive, the max increases and distanceQuality differentiates more precisely. Correct convergence — conservative with limited data.
- **`TrustScoreSource` unsatisfied**: Trust scores are 0.0 (health-only mode). Diversity bonus still applies — an agent with better diversity gets +0.03 max. This is intentional: even without trust scores, diversity of evidence is a meaningful signal.

## Testing

### Unit tests (pure Java, no CDI)

**CrossUnitEvidenceAssessment enrichment:**
- New fields validated: distinctUnitCount >= 0, meanOrgDistance >= 0.0, maxOrgDistance >= 0
- UNKNOWN constant has correct new field values (0, 0.0, 0)
- Backward compatibility: existing tests updated with new constructor args

**OrgDistanceUtil additions:**
- `extractUnitIds`: null snapshot → empty, missing key → empty, non-List → empty, valid list → values
- `ATTESTOR_UNIT_IDS_KEY` constant

**DefaultCrossUnitEvidenceAssessor revised algorithm:**
- Empty/null snapshots → UNKNOWN (unchanged)
- Snapshots with `attestor-unit-ids`: distinct unit count correct across multiple units
- Snapshots without `attestor-unit-ids`: `distinctUnitCount = 0`, graceful fallback
- Mixed enriched/unenriched snapshots: distinct count from enriched only
- `meanOrgDistance`: correct computation, excludes unknowns
- `maxOrgDistance`: correct max from batch
- Level classification unchanged (DIVERSE/HOMOGENEOUS thresholds)

**DiversityAssessmentSource implementations:**
- `NoOpDiversityAssessmentSource`: record is no-op, latestAssessment returns UNKNOWN, maxObservedDistance returns 0
- `InMemoryDiversityAssessmentSource`: record + latestAssessment round-trip, per-tenancy isolation, maxObservedDistance tracks running max, concurrent recording

**SimpleAgentSelector diversity bonus:**
- No diversity source → bonus = 0.0, pure trust score ranking
- UNKNOWN assessment → bonus = 0.0
- `distinctUnitCount = 0` → bonus = 0.0
- `maxObservedDistance = 0` → bonus = 0.0
- Graduated bonus: 1 unit → small bonus, 4+ units → near-max bonus
- Distance quality: mean 1.0 / max 4 = 0.25 quality vs mean 3.0 / max 4 = 0.75 quality
- Ranking flip: agent A trust 0.72 + bonus 0.0 < agent B trust 0.70 + bonus 0.03
- `AgentSelection.Selected` carries original `trustScore` and separate `diversityBonus`
- `DiversityBonusAppliedEvent` fired when bonus > 0, not fired when bonus = 0

**OrgDistanceAttestationEnricher:**
- Writes `attestor-unit-ids` when OrgRegistry is resolvable and agent has unit memberships
- Skips `attestor-unit-ids` when OrgRegistry is unsatisfied (Instance)
- Existing `org-distance` behavior unchanged

**DiversityBonusAppliedEvent:**
- Record construction and field access

### CDI integration test (examples module)

- End-to-end: register agents in org units → populate `InMemoryDiversityAssessmentSource` → select best agent → verify diversity bonus affected ranking
- Verify CDI wiring: `DiversityAssessmentSource` resolves via `EidosCoreProducer` default, displaced by `InMemoryDiversityAssessmentSource` when persistence-memory on classpath

## Scope

**In scope:**
- `CrossUnitEvidenceAssessment` enrichment (distinctUnitCount, meanOrgDistance, maxOrgDistance)
- `OrgDistanceUtil` new methods (extractUnitIds, ATTESTOR_UNIT_IDS_KEY)
- `OrgDistanceAttestationEnricher` writes `attestor-unit-ids`
- `DefaultCrossUnitEvidenceAssessor` revised algorithm
- `DiversityAssessmentSource` SPI + NoOp + InMemory
- `SimpleAgentSelector` diversity bonus
- `AgentSelection.Selected` new `diversityBonus` field
- `DiversityBonusAppliedEvent` CDI event
- `EngineAwareAgentSelector` updated to pass `diversityBonus = 0.0`
- File tracking issue for actor type variety (deferred — D5)
- File tracking issue for engine pipeline wiring (prerequisite — deliverable 8)
- Unit tests for all new types and revised behavior
- CDI integration test

**Out of scope:**
- Engine trust computation pipeline wiring (cross-repo — tracking issue only)
- Actor type variety (deferred — tracking issue)
- Per-capability diversity (agent-level for now)
- Dashboard REST endpoints (consumer concern)
- JPA persistence of diversity assessments (compute on demand, store in-memory)

## References

- `IndependenceAwareRelevanceFactor.java` — existing negative signal for homogeneous groups
- `CrossUnitEvidenceAssessor.java` — existing SPI for diversity assessment
- `DefaultCrossUnitEvidenceAssessor.java` — existing implementation in org-runtime
- `OrgDistanceAttestationEnricher.java` — existing enricher that writes org-distance to snapshot
- `OrgDistanceUtil.java` — shared distance extraction utility
- `SimpleAgentSelector.java` — selection logic, first consumer of diversity bonus
- `EngineAwareAgentSelector.java` — engine-delegating selector, needs mechanical migration
- `AgentSelection.java` — Selected record shape
- `TrustObservabilityCollector.java` — observability SPI (NOT extended — D6 decision)
- `InMemoryTrustObservabilityCollector.java` — accumulator pattern reference
- `EidosCoreProducer.java` — CDI ladder `@Produces @DefaultBean` wiring pattern
- `OrgRegistry.unitsFor(agentId, tenancyId)` — org-api method for attestor unit resolution
- `TrustScoreComputer.java` (ledger) — mass-preserving normalization that blocks factor approach
- `RelevanceComposer.java` (ledger) — factor composition pipeline
- `AttestationRelevanceFactor.java` (ledger-api) — factor SPI (bonus cannot be a factor)
- casehubio/eidos#257 — IndependenceAwareRelevanceFactor (complementary negative signal)
- casehubio/eidos#266 — CrossUnitEvidenceAssessor (enriched in this spec)
- casehubio/eidos#267 — TrustObservabilityCollector (unchanged, parallel path)
- casehubio/eidos#261 — parent epic (anti-gaming closure)
- ARC42STORIES §Attestation Relevance Pipeline — mass-preserving normalization constraint
