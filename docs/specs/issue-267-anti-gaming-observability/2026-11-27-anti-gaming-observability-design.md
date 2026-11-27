# Anti-Gaming Observability Dashboard Signals

**Issue:** casehubio/eidos#267
**Epic:** casehubio/eidos#261 (anti-gaming closure)
**Date:** 2026-11-27

## Summary

Surface per-agent and per-unit concentration metrics for operational monitoring of the anti-gaming countermeasures in the attestation relevance pipeline. Operators need to know how often independence caps activate, how diverse the evidence base is per agent, and how credibility flags distribute — without these signals, the countermeasures are invisible and impossible to tune.

## Architecture

Two data sources, one dashboard concern:

1. **Transient relevance signals** — independence cap activation, same-unit share, evidence diversity. Computed during trust scoring and discarded. These need a recording SPI in eidos.
2. **Persisted credibility signals** — `CredibilityFlag` values (`COLLUSION_SUSPECT`, etc.) already stored on attestations. These need a query service in ledger (separate issue, coordinated landing).

The consumer app's dashboard endpoint joins both sources.

## Signal Types

### IndependenceSignal

Recorded by `IndependenceAwareRelevanceFactor` after `assessBatch()`.

| Field | Type | Source |
|-------|------|--------|
| `tenancyId` | `String` | From attestation context |
| `scoredAgentId` | `String` | The agent whose trust is being computed |
| `sameUnitCount` | `int` | Attestations from same org unit |
| `crossUnitCount` | `int` | Attestations from different org units |
| `sameUnitShare` | `double` | `sameUnitCount / (sameUnitCount + crossUnitCount)` |
| `capActivated` | `boolean` | Whether `sameUnitShare > maxSameUnitShare` |
| `appliedWeight` | `double` | The downweight applied to same-unit attestations (1.0 when cap not activated) |

### DiversitySignal

Recorded by `DefaultCrossUnitEvidenceAssessor` after `assess()`.

| Field | Type | Source |
|-------|------|--------|
| `tenancyId` | `String` | From caller context |
| `scoredAgentId` | `String` | The agent whose evidence is being assessed |
| `sameUnitCount` | `int` | From assessment result |
| `crossUnitCount` | `int` | From assessment result |
| `unknownCount` | `int` | Attestations with unknown org distance |
| `level` | `EvidenceDiversityLevel` | DIVERSE, HOMOGENEOUS, or UNKNOWN |

### CredibilityFlagDistribution (ledger query — separate issue)

Queried from persisted attestation data, not recorded through the collector.

| Field | Type | Source |
|-------|------|--------|
| `tenancyId` | `String` | Query parameter |
| `since` | `Instant` | Time window start |
| Counts per `CredibilityFlag` | `Map<CredibilityFlag, Long>` | Aggregated from attestation table |

## SPI: TrustObservabilityCollector

Located in `eidos-api`. Follows the existing CDI ladder pattern.

```java
public interface TrustObservabilityCollector {

    void record(TrustObservabilitySignal signal);

    TrustObservabilitySnapshot snapshot(String tenancyId);

    TrustObservabilitySnapshot snapshot(String tenancyId, String agentId);
}
```

### TrustObservabilitySignal

Sealed interface in `eidos-api`:

```java
public sealed interface TrustObservabilitySignal {
    String tenancyId();
    String scoredAgentId();

    record IndependenceSignal(String tenancyId, String scoredAgentId,
            int sameUnitCount, int crossUnitCount, double sameUnitShare,
            boolean capActivated, double appliedWeight)
            implements TrustObservabilitySignal {}

    record DiversitySignal(String tenancyId, String scoredAgentId,
            int sameUnitCount, int crossUnitCount, int unknownCount,
            EvidenceDiversityLevel level)
            implements TrustObservabilitySignal {}
}
```

### TrustObservabilitySnapshot

Aggregated metrics record:

```java
public record TrustObservabilitySnapshot(
        long independenceComputationCount,
        long independenceCapActivations,
        double avgSameUnitShare,
        long diversityComputationCount,
        Map<EvidenceDiversityLevel, Long> diversityDistribution,
        Map<String, TrustObservabilitySnapshot> perAgent) {

    public static final TrustObservabilitySnapshot EMPTY =
            new TrustObservabilitySnapshot(0, 0, 0.0, 0, Map.of(), Map.of());
}
```

- Tenancy-level snapshots populate `perAgent` with per-agent breakdowns.
- Agent-level snapshots have an empty `perAgent` map.
- `independenceCapActivations / independenceComputationCount` gives the cap activation rate.
- `avgSameUnitShare` is the mean same-unit share across all independence computations.
- `diversityDistribution` values summed should equal `diversityComputationCount`.

## CDI Ladder

| Bean | Module | Annotation |
|------|--------|------------|
| `NoOpTrustObservabilityCollector` | `eidos-core` | `@DefaultBean` |
| `InMemoryTrustObservabilityCollector` | `persistence-memory` | `@Alternative @Priority(1)` |

No JPA implementation — observability data is ephemeral, meant for live dashboards. Consumers wanting persistence wire Micrometer or export from the snapshot.

## In-Memory Strategy

Counter-based accumulators keyed by `(tenancyId, scoredAgentId)`:

| Accumulator | Type | Updated by |
|-------------|------|------------|
| `independenceCount` | `AtomicLong` | `IndependenceSignal` |
| `capActivations` | `AtomicLong` | `IndependenceSignal` when `capActivated == true` |
| `sameUnitShareSum` | `DoubleAdder` | `IndependenceSignal` — divided by `independenceCount` for average |
| `diversityCount` | `AtomicLong` | `DiversitySignal` |
| `diversityCounts` | `Map<EvidenceDiversityLevel, AtomicLong>` | `DiversitySignal` |

No windowing, no TTL. Counters grow monotonically — the standard Prometheus/Grafana pattern where dashboards compute rates from counter deltas. Memory is bounded by number of agents, not signal volume.

`clear(String tenancyId)` method resets all accumulators for a tenancy.

### Separate counters per signal type

`IndependenceSignal` and `DiversitySignal` run in different pipelines — the independence factor runs in `RelevanceComposer` (per attestation batch), while `CrossUnitEvidenceAssessor` runs independently (e.g., from trust score computer). They are not guaranteed to fire together.

Each signal type maintains its own `computationCount`. The snapshot exposes both: `independenceComputationCount` for cap activation rate, `diversityComputationCount` for diversity distribution rate. No deduplication needed.

## Factor Instrumentation

### IndependenceAwareRelevanceFactor

Currently a pure function. Changes:
- Inject `TrustObservabilityCollector` via constructor
- After `assessBatch()` computes same-unit share and cap activation, record an `IndependenceSignal`
- Recording happens regardless of whether the cap activated (need both sides for rates)

The factor needs `scoredAgentId` to record the signal. This is not currently available in `AttestationRelevanceContext`. Two options:
- Add `scoredAgentId()` to `AttestationRelevanceContext` (ledger-api change)
- Extract from `LedgerEntry.actorId` via the context's `snapshot()` metadata

The snapshot already contains enrichment metadata. Adding `scoredAgentId` as a standard field in the snapshot (populated by the enrichment pipeline) is the least invasive path — no ledger-api signature change.

### DefaultCrossUnitEvidenceAssessor

Currently in `org-runtime`. Changes:
- Inject `TrustObservabilityCollector` via constructor
- `assess()` currently takes `List<Map<String, Object>> snapshots` — no tenancyId or agentId available
- Need to add an overload: `assess(String tenancyId, String scoredAgentId, List<Map<String, Object>> snapshots)` or change the signature

The clean path: add a context-aware overload that records into the collector, while keeping the existing signature for backward compatibility. The new overload delegates to the existing method and records the signal.

## Modules NOT Instrumented

- `OrgProximityRelevanceFactor` — per-attestation distance-based weight, not an anti-gaming signal
- `CapabilityOverlapRelevanceFactor` — per-attestation capability overlap, not concentration-related
- `CollaborationRecencyRelevanceFactor` — per-attestation recency decay, not concentration-related

These factors influence trust scores but don't produce anti-gaming dashboard signals.

## Ledger Side (Separate Issue)

A `CredibilityFlagQuery` capability — either a new SPI or a method on an existing service:

```java
Map<CredibilityFlag, Long> countByFlag(String tenancyId, Instant since);
```

This queries the attestation table for credibility flag distribution within a time window. Filed as a child of #261 (anti-gaming epic). Lands when this eidos branch lands.

## Testing

### Unit tests

- `TrustObservabilitySignal` compact constructor validation (non-null, range checks)
- `TrustObservabilitySnapshot` empty/non-empty construction
- `InMemoryTrustObservabilityCollector`: record + snapshot round-trip, per-agent breakdown, clear, concurrent recording
- `NoOpTrustObservabilityCollector`: record is silent, snapshot returns EMPTY

### Integration tests

- `IndependenceAwareRelevanceFactor` records `IndependenceSignal` on cap activation and non-activation
- `DefaultCrossUnitEvidenceAssessor` records `DiversitySignal` with correct level
- End-to-end: factors record → collector accumulates → snapshot reflects correct rates

## Out of Scope

- REST endpoint for dashboard data (consumer concern)
- Micrometer/Prometheus integration (consumer concern)
- Grafana dashboard definition (ops concern)
- Per-attestation forensic drill-down (future enhancement)
- Windowed/TTL-based signal expiry (counters are monotonic; consumer computes rates)

## References

- `IndependenceAwareRelevanceFactor.java` — transient same-unit share computation
- `DefaultCrossUnitEvidenceAssessor.java` — diversity level classification
- `BehavioralSignalStore.java` — CDI ladder pattern precedent
- `CredibilityFlag.java` (ledger-api) — persisted credibility flags
- `RelevanceComposer.java` (ledger) — factor orchestration pipeline
- `AttestationRelevanceFactor.java` (ledger-api) — factor SPI
- casehubio/eidos#261 — anti-gaming closure epic
