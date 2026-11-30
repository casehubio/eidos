# Actor Type Variety in Diversity Assessment — Design Spec

**Issue:** casehubio/eidos#282
**Epic:** casehubio/eidos#261 (anti-gaming closure)
**Date:** 2026-11-30

## Summary

Add actor type (HUMAN/AGENT/SYSTEM) as a diversity dimension in the evidence diversity assessment, so that agents whose trust scores are backed by epistemically diverse attestor types receive a selection-time bonus. This complements the existing org-unit diversity signal: unit diversity measures structural independence, actor type diversity measures epistemic modality independence — fundamentally different observation mechanisms with uncorrelated failure modes.

## Architecture

Four layers of change, four modules touched:

```
WRITE PATH (attestation time — eidos-core):
  ActorTypeAttestationEnricher (NEW)
    implements LedgerAttestationEnricher
    writes "attestor-type" from attestation.attestorType into relevanceSnapshot
    null-safe: skips when attestorType is null (historical attestations)

ASSESSMENT (trust computation time — org-runtime):
  DefaultEvidenceDiversityAssessor (renamed from DefaultCrossUnitEvidenceAssessor)
    reads enriched snapshots → computes distinctActorTypeCount (NEW)
    returns enriched EvidenceDiversityAssessment

DIVERSITY DATA PATH (caller-mediated — existing SPI):
  DiversityAssessmentSource (eidos-api)
    unchanged — stores/retrieves EvidenceDiversityAssessment (renamed record)

SELECTION PATH (agent selection time — runtime):
  SimpleAgentSelector
    existing: baseDelta * breadth * distanceQuality
    NEW: + actorTypeDelta (binary, when distinctActorTypeCount >= 2)
    ranks by trustScore + totalDiversityBonus
```

## Renames

The record has evolved beyond cross-unit metrics to encompass evidence diversity generally. Pre-release is the cheapest time to fix naming before API versioning debt accumulates.

**Type renames:**
- `EvidenceDiversityAssessment` → `EvidenceDiversityAssessment` (api/)
- `EvidenceDiversityAssessor` → `EvidenceDiversityAssessor` (api/)
- `EvidenceDiversityAssessmentTest` → `EvidenceDiversityAssessmentTest` (api/)
- `DefaultEvidenceDiversityAssessor` → `DefaultEvidenceDiversityAssessor` (org-runtime/)
- `DefaultEvidenceDiversityAssessorTest` → `DefaultEvidenceDiversityAssessorTest` (org-runtime/)
- `NoOpEvidenceDiversityAssessor` → `NoOpEvidenceDiversityAssessor` (eidos-core/)
- `NoOpEvidenceDiversityAssessorTest` → `NoOpEvidenceDiversityAssessorTest` (eidos-core/)
- `SnapshotExtractionUtil` → `SnapshotExtractionUtil` (org-runtime/)
- `SnapshotExtractionUtilTest` → `SnapshotExtractionUtilTest` (org-runtime/)

**Field rename:**
- `EvidenceDiversityLevel level` → `EvidenceDiversityLevel unitDiversityLevel` — makes scope explicit now that the record carries both unit and actor type diversity metrics

**CDI wiring updates (non-mechanical):**
- `EidosCoreProducer.crossUnitEvidenceAssessor()` — rename producer method, update return type and instantiated class
- `NoOpDiversityAssessmentSource` (eidos-core/) — update import and method signatures

**Mechanical reference updates** in `DiversityAssessmentSource`, `InMemoryDiversityAssessmentSource`, `SimpleAgentSelector`, `DiversityAssessmentTrustCallback`, `DiversityBonusAppliedEvent`, `TrustObservabilitySignal.DiversitySignal`, `InMemoryTrustObservabilityCollectorTest`, and all tests.

## Deliverables

### 1. Record enrichment — EvidenceDiversityAssessment

**Module:** `api`

Add `distinctActorTypeCount` field and rename `level` → `EvidenceDiversityLevel`:

```java
public record EvidenceDiversityAssessment(
        int sameUnitCount,
        int crossUnitCount,
        int unknownCount,
        int distinctUnitCount,
        double meanOrgDistance,
        int maxOrgDistance,
        int distinctActorTypeCount,       // NEW
        EvidenceDiversityLevel unitDiversityLevel,  // RENAMED from level
        List<String> warnings
) { ... }
```

The `UNKNOWN` sentinel sets `distinctActorTypeCount = 0`. Compact constructor validates `distinctActorTypeCount >= 0`.

### 2. Enricher — ActorTypeAttestationEnricher

**Module:** `eidos-core` (not `org-runtime` — actor type is an identity concept, not an org concept)

A new `LedgerAttestationEnricher` that writes `attestor-type` into the `relevanceSnapshot` JSON. Follows the established enricher pattern for consistency and auditability — enricher-written data is persisted in the snapshot and can be inspected after the fact.

```java
@ApplicationScoped
public class ActorTypeAttestationEnricher implements LedgerAttestationEnricher {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    @Override
    public void enrich(LedgerAttestation attestation, LedgerEntry entry) {
        if (attestation.attestorType == null) {
            return;
        }

        try {
            Map<String, Object> snapshot = attestation.relevanceSnapshot != null
                    ? MAPPER.readValue(attestation.relevanceSnapshot, MAP_TYPE)
                    : new LinkedHashMap<>();
            snapshot.put(SnapshotExtractionUtil.ATTESTOR_TYPE_KEY,
                         attestation.attestorType.name());
            attestation.relevanceSnapshot = MAPPER.writeValueAsString(snapshot);
        } catch (JsonProcessingException e) {
            // non-fatal — actor type simply won't be counted for this attestation
        }
    }

    @Override
    public String name() {
        return "actor-type";
    }
}
```

**Why an enricher, not callback injection:** The `relevanceSnapshot` is the established extension point for new snapshot-level data per ARC42STORIES §4. Enricher-written data is persisted and auditable; callback-injected data is transient. If a trust computation is questioned, the stored snapshot shows which actor types were present. The enricher is ~15 lines and follows the pattern used by `OrgDistanceAttestationEnricher` and `CapabilityOverlapAttestationEnricher`.

**Module choice:** `eidos-core` already depends on `casehub-ledger-api` (for `LedgerAttestationEnricher` SPI) and `casehub-platform-api` (for `ActorType`). Actor type is an identity concept, not an organizational one — placing it in `org-runtime` would couple org structure to identity classification.

### 3. Assessor extraction — DefaultEvidenceDiversityAssessor

**Module:** `org-runtime`

Add actor type counting to the assessment loop:

```java
Set<String> distinctActorTypes = new HashSet<>();

for (Map<String, Object> snapshot : snapshots) {
    // ... existing org-distance extraction ...

    String actorType = SnapshotExtractionUtil.extractActorType(snapshot);
    if (actorType != null) {
        distinctActorTypes.add(actorType);
    }
}
```

Add `extractActorType` to `SnapshotExtractionUtil` (renamed from `SnapshotExtractionUtil`):

```java
public static final String ATTESTOR_TYPE_KEY = "attestor-type";

public static String extractActorType(Map<String, Object> snapshot) {
    if (snapshot == null || !snapshot.containsKey(ATTESTOR_TYPE_KEY)) {
        return null;
    }
    Object raw = snapshot.get(ATTESTOR_TYPE_KEY);
    return raw instanceof String s ? s : null;
}
```

### 4. Selection formula — SimpleAgentSelector

**Module:** `runtime`

New config property:

```java
@ConfigProperty(name = "casehub.eidos.selector.diversity.actor-type-delta",
                defaultValue = "0.02")
double actorTypeDelta;
```

The actor type bonus is binary: 0 or `actorTypeDelta`. With only 3 possible actor types and `targetActorTypes` defaulting to 2, a graduated formula produces no meaningful gradient (see Formula Summary). Simplifying to binary avoids configuration complexity for a non-existent gradient. If the type space grows in the future, graduation can be reintroduced.

Updated `computeDiversityBonus()`:

```java
private double computeDiversityBonus(String tenancyId, String agentId) {
    if (!diversitySourceInstance.isResolvable()) {
        return 0.0;
    }
    var source = diversitySourceInstance.get();
    var assessment = source.latestAssessment(tenancyId, agentId);

    double unitComponent = computeUnitDiversityComponent(assessment, source, tenancyId);
    double actorTypeComponent = computeActorTypeDiversityComponent(assessment);

    return unitComponent + actorTypeComponent;
}

private double computeUnitDiversityComponent(EvidenceDiversityAssessment assessment,
                                              DiversityAssessmentSource source,
                                              String tenancyId) {
    if (baseDelta <= 0.0 || targetUnits <= 0) return 0.0;
    if (assessment.unitDiversityLevel() == EvidenceDiversityLevel.UNKNOWN
            || assessment.distinctUnitCount() == 0) return 0.0;

    int maxDistance = source.maxObservedDistance(tenancyId);
    if (maxDistance <= 0) return 0.0;

    double breadth = Math.min((double) assessment.distinctUnitCount() / targetUnits, 1.0);
    double distanceQuality = Math.min(assessment.meanOrgDistance() / maxDistance, 1.0);
    return baseDelta * breadth * distanceQuality;
}

private double computeActorTypeDiversityComponent(EvidenceDiversityAssessment assessment) {
    if (actorTypeDelta <= 0.0) return 0.0;
    if (assessment.distinctActorTypeCount() < 2) return 0.0;
    return actorTypeDelta;
}
```

### 5. DiversityBonusAppliedEvent — updated reason string

The existing reason string in `SimpleAgentSelector` includes unit count and mean distance. Extend to include actor type count when present:

```
"highest trust score + diversity bonus +0.0450 (3 units, mean distance 2.5, 2 actor types) (simple selector)"
```

### 6. InMemoryDiversityAssessmentSource — no changes needed

The store records and retrieves `EvidenceDiversityAssessment` (renamed). The new `distinctActorTypeCount` field flows through automatically as part of the record. `maxObservedDistance()` is unaffected.

## Formula Summary

```
totalDiversityBonus = unitComponent + actorTypeComponent

unitComponent = baseDelta × breadth × distanceQuality
  baseDelta       = 0.03 (default, configurable)
  breadth         = min(distinctUnitCount / targetUnits, 1.0)
  distanceQuality = min(meanOrgDistance / maxObservedDistance, 1.0)
  gated on: unitDiversityLevel ≠ UNKNOWN, distinctUnitCount > 0, maxObservedDistance > 0

actorTypeComponent = actorTypeDelta (binary)
  actorTypeDelta    = 0.02 (default, configurable — smaller than baseDelta)
  gated on: distinctActorTypeCount ≥ 2
  Rationale for binary: with 3 possible actor types and a threshold of 2,
  the graduated formula min(count/target, 1.0) produces only two values:
  0 (count < 2) or 1.0 (count >= 2). Graduation adds configuration
  complexity for no actual gradient. Reintroduce if the type space grows.

Maximum total bonus at defaults: 0.03 + 0.02 = 0.05
```

**Dimension correlation note:** Unit diversity and actor type diversity are correlated in practice — human attestors and AI agents typically belong to different org units, so diverse actor types often imply diverse units. The additive formula can reward the same underlying diversity signal partially. At a combined maximum of 0.05, the double-counting has negligible ranking impact and both signals capture genuinely different epistemic properties worth rewarding independently (structural independence vs modality independence).

## Known Limitations

1. **Equal type boundaries:** All actor type distinctions are treated as equally epistemically significant. In practice, HUMAN↔AGENT has stronger epistemic independence than AGENT↔SYSTEM (shared infrastructure/failure modes). Weighted boundaries are deferred — see casehubio/eidos#284.

2. **Richness only, not evenness:** 50 AI agents + 1 human gives `distinctActorTypeCount = 2`, same as 25 AI + 25 human. With only 3 possible types, evenness measurement is too noisy to be meaningful. Revisit if the type space expands — see casehubio/eidos#285.

3. **DiversityAssessmentSource coupling:** The SPI stores the renamed `EvidenceDiversityAssessment` record. Future diversity dimensions that don't fit this record's structure would require SPI evolution — see casehubio/eidos#286.

## Testing Strategy

### Unit tests

- `EvidenceDiversityAssessmentTest` — constructor validation for `distinctActorTypeCount` (non-negative, included in UNKNOWN sentinel)
- `DefaultEvidenceDiversityAssessorTest` — actor type extraction: single type → count 1, mixed types → correct distinct count, missing `attestor-type` key → count 0, null snapshots → UNKNOWN
- `SimpleAgentSelectorTest` — actor type bonus: `distinctActorTypeCount < 2` → 0, `distinctActorTypeCount >= 2` → `actorTypeDelta`, combined unit + actor type bonus, `actorTypeDelta = 0` disables
- `SnapshotExtractionUtilTest` — `extractActorType()`: present string → extracted, non-string → null, missing key → null
- `ActorTypeAttestationEnricherTest` — writes `attestor-type` to snapshot; null `attestorType` → skipped; existing snapshot preserved; null snapshot → creates new map
- `DiversityAssessmentTrustCallbackTest` — no behavioral change (callback continues to skip null snapshots)

### Integration tests (examples/agent-scenarios)

- Scenario with mixed actor types (HUMAN + AGENT attestors) — verify non-zero actor type component in diversity bonus
- Scenario with single actor type — verify zero actor type component
- Scenario with actor type diversity but no org-unit diversity — verify additive (actor type bonus alone)

## References

- [arXiv 2609.01873](https://arxiv.org/abs/2609.01873) — Bara 2026, "Epistemic Sybil Resistance: Multiplying AI Agents Without Multiplying Evidence"
- [arXiv 2611.35547](https://arxiv.org/abs/2611.35547) — "Collective Intelligence or Collective Error? Social-Epistemic Dynamics in Diverse Multi-Agent Societies"
- Villéger, Mason & Mouillot 2008, "New multidimensional functional diversity indices" — richness/evenness/disparity framework
- Wojcik et al. 2025, "Measuring overall functional diversity by aggregating its multiple facets" — geometric mean K index
- `docs/specs/issue-265-diversity-bonus/2026-11-29-diversity-bonus-design.md` — #265 diversity bonus design (predecessor)
- `org-runtime/.../OrgDistanceAttestationEnricher.java` — enricher pattern
- `org-runtime/.../DefaultCrossUnitEvidenceAssessor.java` — existing assessor
- `org-runtime/.../DiversityAssessmentTrustCallback.java` — callback that feeds the assessor
- `runtime/.../SimpleAgentSelector.java` — selection-time diversity bonus
- `api/.../CrossUnitEvidenceAssessment.java` — existing assessment record
