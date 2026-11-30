# Actor Type Variety in Diversity Assessment — Design Spec

**Issue:** casehubio/eidos#282
**Epic:** casehubio/eidos#261 (anti-gaming closure)
**Date:** 2026-11-30

## Summary

Add actor type (HUMAN/AGENT/SYSTEM) as a diversity dimension in the evidence diversity assessment, so that agents whose trust scores are backed by epistemically diverse attestor types receive a selection-time bonus. This complements the existing org-unit diversity signal: unit diversity measures structural independence, actor type diversity measures epistemic modality independence — fundamentally different observation mechanisms with uncorrelated failure modes.

## Architecture

Four layers of change, four modules touched:

```
CALLBACK INJECTION (trust computation time — org-runtime):
  DiversityAssessmentTrustCallback
    already iterates LedgerAttestation objects and parses relevanceSnapshot
    NEW: injects "attestor-type" from attestation.attestorType into parsed
         snapshot maps before passing to the assessor
    No enricher needed — attestorType is a pre-existing typed field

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
    NEW: + actorTypeDelta * actorTypeRatio
    ranks by trustScore + totalDiversityBonus
```

## Rename: CrossUnitEvidenceAssessment → EvidenceDiversityAssessment

The record has evolved beyond cross-unit metrics to encompass evidence diversity generally. Pre-release is the cheapest time to fix naming before API versioning debt accumulates.

**Renames:**
- `CrossUnitEvidenceAssessment` → `EvidenceDiversityAssessment` (api/)
- `CrossUnitEvidenceAssessor` → `EvidenceDiversityAssessor` (api/)
- `CrossUnitEvidenceAssessmentTest` → `EvidenceDiversityAssessmentTest` (api/)
- `DefaultCrossUnitEvidenceAssessor` → `DefaultEvidenceDiversityAssessor` (org-runtime/)
- `DefaultCrossUnitEvidenceAssessorTest` → `DefaultEvidenceDiversityAssessorTest` (org-runtime/)
- `NoOpCrossUnitEvidenceAssessor` → `NoOpEvidenceDiversityAssessor` (eidos-core/)
- `NoOpCrossUnitEvidenceAssessorTest` → `NoOpEvidenceDiversityAssessorTest` (eidos-core/)

Downstream references in `DiversityAssessmentSource`, `InMemoryDiversityAssessmentSource`, `SimpleAgentSelector`, `DiversityAssessmentTrustCallback`, `DiversityBonusAppliedEvent`, `TrustObservabilitySignal.DiversitySignal`, and all tests update mechanically.

## Deliverables

### 1. Record enrichment — EvidenceDiversityAssessment

**Module:** `api`

Add `distinctActorTypeCount` field:

```java
public record EvidenceDiversityAssessment(
        int sameUnitCount,
        int crossUnitCount,
        int unknownCount,
        int distinctUnitCount,
        double meanOrgDistance,
        int maxOrgDistance,
        int distinctActorTypeCount,    // NEW
        EvidenceDiversityLevel level,
        List<String> warnings
) { ... }
```

The `UNKNOWN` sentinel sets `distinctActorTypeCount = 0`. Compact constructor validates `distinctActorTypeCount >= 0`.

### 2. Callback injection — DiversityAssessmentTrustCallback

**Module:** `org-runtime`

The callback currently skips attestations with null/blank `relevanceSnapshot` (line 50-52). To capture actor type for all attestations — including those without enricher-written data — the callback must create a map for attestations that have no snapshot:

```java
for (LedgerAttestation attestation : attestations) {
    Map<String, Object> snapshot;
    if (attestation.relevanceSnapshot != null
            && !attestation.relevanceSnapshot.isBlank()) {
        snapshot = MAPPER.readValue(attestation.relevanceSnapshot, MAP_TYPE);
    } else {
        snapshot = new LinkedHashMap<>();
    }
    snapshot.put("attestor-type", attestation.attestorType.name());
    snapshots.add(snapshot);
}
```

This avoids creating a new `LedgerAttestationEnricher` CDI bean. The `attestorType` field is always present on `LedgerAttestation` — no gating, no early-return, no dependency on org-distance availability.

**Behavioral change:** Attestations without a `relevanceSnapshot` are no longer skipped. They contribute an `attestor-type` key (and nothing else) to the snapshot list. The assessor's existing logic handles this gracefully: `extractDistance()` returns -1 (counted as `unknown`), `extractUnitIds()` returns empty list, and the new `extractActorType()` returns the type string.

**Key for extraction:** `attestor-type` (string value: `"HUMAN"`, `"AGENT"`, or `"SYSTEM"`).

### 3. Assessor extraction — DefaultEvidenceDiversityAssessor

**Module:** `org-runtime`

Add actor type counting to the assessment loop:

```java
Set<String> distinctActorTypes = new HashSet<>();

for (Map<String, Object> snapshot : snapshots) {
    // ... existing org-distance extraction ...

    String actorType = extractActorType(snapshot);
    if (actorType != null) {
        distinctActorTypes.add(actorType);
    }
}
```

Add `extractActorType` to `OrgDistanceUtil` (or a renamed utility):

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

New config properties:

```java
@ConfigProperty(name = "casehub.eidos.selector.diversity.actor-type-delta",
                defaultValue = "0.02")
double actorTypeDelta;

@ConfigProperty(name = "casehub.eidos.selector.diversity.target-actor-types",
                defaultValue = "2")
int targetActorTypes;
```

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
    if (assessment.level() == EvidenceDiversityLevel.UNKNOWN
            || assessment.distinctUnitCount() == 0) return 0.0;

    int maxDistance = source.maxObservedDistance(tenancyId);
    if (maxDistance <= 0) return 0.0;

    double breadth = Math.min((double) assessment.distinctUnitCount() / targetUnits, 1.0);
    double distanceQuality = Math.min(assessment.meanOrgDistance() / maxDistance, 1.0);
    return baseDelta * breadth * distanceQuality;
}

private double computeActorTypeDiversityComponent(EvidenceDiversityAssessment assessment) {
    if (actorTypeDelta <= 0.0 || targetActorTypes <= 0) return 0.0;
    if (assessment.distinctActorTypeCount() < 2) return 0.0;

    double actorTypeRatio = Math.min(
            (double) assessment.distinctActorTypeCount() / targetActorTypes, 1.0);
    return actorTypeDelta * actorTypeRatio;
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
  gated on: level ≠ UNKNOWN, distinctUnitCount > 0, maxObservedDistance > 0

actorTypeComponent = actorTypeDelta × actorTypeRatio
  actorTypeDelta    = 0.02 (default, configurable — smaller than baseDelta)
  actorTypeRatio    = min(distinctActorTypeCount / targetActorTypes, 1.0)
  gated on: distinctActorTypeCount ≥ 2

Maximum total bonus at defaults: 0.03 + 0.02 = 0.05
```

## Known Limitations

1. **Equal type boundaries:** All actor type distinctions are treated as equally epistemically significant. In practice, HUMAN↔AGENT has stronger epistemic independence than AGENT↔SYSTEM (shared infrastructure/failure modes). Weighted boundaries could be a future refinement but add complexity for marginal precision with only 3 types.

2. **Richness only, not evenness:** 50 AI agents + 1 human gives `distinctActorTypeCount = 2`, same as 25 AI + 25 human. With only 3 possible types, evenness measurement is too noisy to be meaningful. If the type space expands, evenness should be revisited.

3. **DiversityAssessmentSource coupling:** The SPI stores the renamed `EvidenceDiversityAssessment` record. Future diversity dimensions that don't fit this record's structure would require SPI evolution.

## Testing Strategy

### Unit tests

- `EvidenceDiversityAssessmentTest` — constructor validation for `distinctActorTypeCount` (non-negative, included in UNKNOWN sentinel)
- `DefaultEvidenceDiversityAssessorTest` — actor type extraction: single type → count 1, mixed types → correct distinct count, missing `attestor-type` key → count 0, null snapshots → UNKNOWN
- `SimpleAgentSelectorTest` — actor type bonus calculation: `distinctActorTypeCount < 2` → no bonus, `distinctActorTypeCount = 2` → `actorTypeDelta * 1.0`, `distinctActorTypeCount = 3` → `actorTypeDelta * min(3/targetActorTypes, 1.0)`, combined unit + actor type bonus, `actorTypeDelta = 0` disables actor type bonus
- `OrgDistanceUtilTest` — `extractActorType()`: present string → extracted, non-string → null, missing key → null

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
