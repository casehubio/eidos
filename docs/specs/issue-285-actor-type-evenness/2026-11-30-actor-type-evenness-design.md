# Actor Type Evenness in Diversity Assessment

**Issue:** casehubio/eidos#285
**Date:** 2026-11-30
**Status:** Approved

## Problem

The actor type diversity signal uses pure richness (which types are present), not evenness (how evenly distributed they are). 50 AI agents + 1 human gives the same bonus as 25 AI + 25 human — both produce `{HUMAN, AGENT}` and the same pair weight of 1.0.

## Solution

Add per-type counts to `EvidenceDiversityAssessment` and multiply the actor type bonus by Bulla O evenness.

### Bulla O (Bulla 1994)

Selected via literature review against Smith & Wilson (1996) criteria. The critical property is **richness-independence** — the metric doesn't shift when ActorType grows from 3 to 6 with the same proportional split. Only a few indices pass this test; Pielou J (normalized Shannon) and Simpson E fail it.

Formula: `O = Σ min(pᵢ, 1/S)` where pᵢ = proportion of type i, S = number of present types.
Normalized to [0,1]: `E = (O - 1/S) / (1 - 1/S)`

Properties:
- 0 when only one type is present
- 1.0 when perfectly balanced
- Maps near-linearly to the minority's proportion of the whole
- No logarithms — sum of `min()` and one normalization step

### Concrete impact

| Distribution | Pair weight | Evenness | Bonus (δ=0.02) |
|---|---|---|---|
| 50 AGENT + 1 HUMAN | 1.0 | 0.04 | 0.0008 |
| 25 AGENT + 25 HUMAN | 1.0 | 1.00 | 0.0200 |
| 40 AGENT + 5 HUMAN + 5 SYSTEM | 1.0 | 0.30 | 0.0060 |
| 30 AGENT + 10 HUMAN + 10 SYSTEM | 1.0 | 0.60 | 0.0120 |
| 17 AGENT + 17 HUMAN + 16 SYSTEM | 1.0 | 0.98 | 0.0196 |

## Changes

### 1. EvidenceDiversityAssessment (api/)

Replace `Set<ActorType> actorTypes` with `Map<ActorType, Integer> actorTypeCounts`.

- Compact constructor validates: non-null, no zero or negative counts (absent type = zero; map only contains types with attestations), defensively copies to unmodifiable map
- `UNKNOWN` constant uses `Map.of()` instead of `Set.of()`
- Add `actorTypeEvenness()` instance method computing Bulla O from the counts
- Returns 0.0 when fewer than 2 types present or total count is 0

### 2. DefaultEvidenceDiversityAssessor (org-runtime/)

Change collection from `EnumSet<ActorType>` + `add()` to `EnumMap<ActorType, Integer>` + `merge(type, 1, Integer::sum)`.

Pass the map to the assessment constructor instead of `Set.copyOf(distinctActorTypes)`.

### 3. SimpleAgentSelector (runtime/)

In `computeActorTypeDiversityComponent()`:

- Call `assessment.actorTypeEvenness()` to get the [0,1] scalar
- Short-circuit on 0.0
- Call `strongestPairWeight(assessment.actorTypeCounts().keySet())` for pair quality
- Return `actorTypeDelta * pairWeight * evenness`

### 4. Cascading updates

- `EvidenceDiversityAssessmentTest`: update constructor calls, add evenness computation tests
- `DefaultEvidenceDiversityAssessorTest`: update to verify per-type counts
- `SimpleAgentSelectorTest`: update assessment construction, add evenness-aware bonus tests
- `NoOpEvidenceDiversityAssessor` / its test: update assessment construction
- `DiversityBonusAppliedEvent` reason string: include evenness value
- `actorTypeCardinalityAssumption` test: unchanged — still guards pair-weight lookup

### 5. What doesn't change

- `strongestPairWeight()` logic — pair quality weighting stays binary per pair
- `actorTypeDelta` config property — same default (0.02), same meaning (max actor type bonus)
- `ActorTypeAttestationEnricher` — writes individual attestor types to snapshots, unchanged
- `SnapshotExtractionUtil.extractActorType()` — extracts single type per snapshot, unchanged
- Unit diversity component — completely independent path

## Trade-offs

Bulla O values are systematically lower than Pielou J for the same distribution (e.g., 80:20 → Bulla 0.40 vs Pielou 0.72). This reduces the effective actor type bonus on average compared to today's binary approach. This is correct — a token minority attestor should not receive the full bonus.

The `actorTypeDelta` default (0.02) doesn't need adjustment. Today's binary approach gave the full 0.02 to any agent with 2+ types regardless of balance. The new approach graduates within [0, 0.02] based on actual evenness. The ceiling is unchanged; the floor is tighter.

## References

- Smith & Wilson (1996) "A consumer's guide to evenness indices" — richness-independence criterion
- Bulla (1994) — original Bulla O index
- Krebs Ch.13 Species Diversity Measures (2017) — metric comparison
- Kvålseth (2015) "Evenness indices once again: critical analysis of properties"
- `api/src/main/java/io/casehub/eidos/api/EvidenceDiversityAssessment.java` — record to modify
- `org-runtime/src/main/java/io/casehub/eidos/org/runtime/trust/DefaultEvidenceDiversityAssessor.java` — assessor loop
- `runtime/src/main/java/io/casehub/eidos/runtime/selector/SimpleAgentSelector.java:222-242` — actor type bonus computation
- casehubio/eidos#282 — parent issue (deferred this work)
- casehubio/eidos#284 — weighted actor type boundaries (predecessor)
