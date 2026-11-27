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
| `tenancyId` | `String` | `AttestationRelevanceContext.tenancyId()` |
| `scoredAgentId` | `String` | `AttestationRelevanceContext.scoredActorId()` |
| `capabilityTag` | `String` | `AttestationRelevanceContext.capabilityTag()` — preserved for per-capability analysis |
| `trustDimension` | `String` | `AttestationRelevanceContext.trustDimension()` |
| `occurredAt` | `Instant` | `AttestationRelevanceContext.occurredAt()` |
| `sameUnitCount` | `int` | Attestations from same org unit |
| `crossUnitCount` | `int` | Attestations from different org units |
| `sameUnitShare` | `double` | `sameUnitCount / (sameUnitCount + crossUnitCount)` |
| `capActivated` | `boolean` | Whether `sameUnitShare > maxSameUnitShare` |
| `appliedWeight` | `double` | The downweight applied to same-unit attestations (1.0 when cap not activated) |

### DiversitySignal

Recorded by `DefaultCrossUnitEvidenceAssessor` after `assess()`.

| Field | Type | Source |
|-------|------|--------|
| `tenancyId` | `String` | From caller context (new SPI parameter) |
| `scoredAgentId` | `String` | From caller context (new SPI parameter) |
| `occurredAt` | `Instant` | `Instant.now()` at assessment time |
| `assessment` | `CrossUnitEvidenceAssessment` | The assessment result — reuses the existing type (sameUnitCount, crossUnitCount, unknownCount, level, warnings) |

`DiversitySignal` wraps the existing `CrossUnitEvidenceAssessment` rather than duplicating its fields.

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
    Instant occurredAt();

    record IndependenceSignal(String tenancyId, String scoredAgentId,
            String capabilityTag, String trustDimension, Instant occurredAt,
            int sameUnitCount, int crossUnitCount, double sameUnitShare,
            boolean capActivated, double appliedWeight)
            implements TrustObservabilitySignal {}

    record DiversitySignal(String tenancyId, String scoredAgentId,
            Instant occurredAt, CrossUnitEvidenceAssessment assessment)
            implements TrustObservabilitySignal {}
}
```

### TrustObservabilitySnapshot

Two types enforce one-level nesting:

```java
public record AgentObservabilitySnapshot(
        long independenceComputationCount,
        long independenceCapActivations,
        double avgSameUnitShare,
        long diversityComputationCount,
        Map<EvidenceDiversityLevel, Long> diversityDistribution) {

    public static final AgentObservabilitySnapshot EMPTY =
            new AgentObservabilitySnapshot(0, 0, 0.0, 0, Map.of());
}

public record TrustObservabilitySnapshot(
        long independenceComputationCount,
        long independenceCapActivations,
        double avgSameUnitShare,
        long diversityComputationCount,
        Map<EvidenceDiversityLevel, Long> diversityDistribution,
        Map<String, AgentObservabilitySnapshot> perAgent) {

    public static final TrustObservabilitySnapshot EMPTY =
            new TrustObservabilitySnapshot(0, 0, 0.0, 0, Map.of(), Map.of());
}
```

- Tenancy-level snapshots populate `perAgent` with per-agent breakdowns.
- Agent-level queries return an `AgentObservabilitySnapshot` (no nested map).
- `independenceCapActivations / independenceComputationCount` gives the cap activation rate.
- `avgSameUnitShare` is the mean same-unit share across all independence computations. Under concurrent writes, this is an approximation — the `DoubleAdder` and `AtomicLong` reads are not atomic with respect to each other.
- `diversityDistribution` values summed should equal `diversityComputationCount`.
- Snapshot aggregation is at the agent level. Per-capability/dimension breakdown is deferred — the signal records carry `capabilityTag` and `trustDimension` for future use.

## CDI Ladder

| Artifact | What | Annotation |
|----------|------|------------|
| `NoOpTrustObservabilityCollector` | Plain POJO in `eidos-core` | None — zero-CDI module |
| `EidosCoreProducer` | `@Produces @DefaultBean` method in `runtime` | Returns the NoOp POJO |
| `InMemoryTrustObservabilityCollector` | `@Alternative @Priority(1)` in `persistence-memory` | CDI bean |

This follows the established pattern: every existing NoOp (e.g., `NoOpCrossUnitEvidenceAssessor`, `NoOpBehavioralSignalStore`) is a plain POJO in `eidos-core`, wired via a producer method in `EidosCoreProducer`.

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

No windowing, no TTL, no `clear()`. Counters grow monotonically — the standard Prometheus/Grafana pattern where dashboards compute rates from counter deltas. Resettable counters cause rate computation artifacts when Prometheus interprets the decrease as a process restart. Memory is bounded by number of agents, not signal volume.

### Concurrency note

Computing `avgSameUnitShare` reads `sameUnitShareSum.sum()` and `independenceCount.get()` — two separate atomic variables. Under concurrent recording, the ratio is an approximation. For monotonic counters consumed by dashboard rate queries, this imprecision is acceptable and does not warrant synchronized snapshot reads.

### Separate counters per signal type

`IndependenceSignal` and `DiversitySignal` run in different pipelines — the independence factor runs in `RelevanceComposer` (per attestation batch), while `CrossUnitEvidenceAssessor` is called by the trust score computer or engine. They are not guaranteed to fire together.

Each signal type maintains its own computation count. No deduplication needed.

## Factor Instrumentation

### IndependenceAwareRelevanceFactor

Currently a pure function. Changes:
- Inject `TrustObservabilityCollector` via constructor
- After `assessBatch()` computes same-unit share and cap activation, record an `IndependenceSignal`
- Recording happens regardless of whether the cap activated (need both sides for rates)
- `scoredActorId`, `tenancyId`, `capabilityTag`, `trustDimension`, and `occurredAt` are all available on `AttestationRelevanceContext` — read from the first element of the batch (all items share the same scored actor, tenancy, capability, and dimension)

### DefaultCrossUnitEvidenceAssessor

Currently in `org-runtime`. Changes:
- Inject `TrustObservabilityCollector` via constructor
- Change `CrossUnitEvidenceAssessor` SPI signature to accept context:

```java
public interface CrossUnitEvidenceAssessor {
    CrossUnitEvidenceAssessment assess(String tenancyId, String scoredAgentId,
            List<Map<String, Object>> snapshots);
}
```

The SPI has zero callers within eidos (verified via `ide_find_references`). Callers are in engine/ledger — the migration is mechanical since they already have `tenancyId` and `scoredAgentId` when calling `assess()`. `NoOpCrossUnitEvidenceAssessor` ignores the new parameters. `DefaultCrossUnitEvidenceAssessor` uses them to record a `DiversitySignal` after computing the assessment.

No backward-compatibility overload. Pre-release stage — change the design directly.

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
- `AgentObservabilitySnapshot` and `TrustObservabilitySnapshot` empty/non-empty construction
- `InMemoryTrustObservabilityCollector`: record + snapshot round-trip, per-agent breakdown, concurrent recording
- `NoOpTrustObservabilityCollector`: record is silent, snapshot returns EMPTY

### Integration tests

- `IndependenceAwareRelevanceFactor` records `IndependenceSignal` on cap activation and non-activation
- `DefaultCrossUnitEvidenceAssessor` records `DiversitySignal` with correct level via updated SPI
- End-to-end: factors record → collector accumulates → snapshot reflects correct rates

## Out of Scope

- REST endpoint for dashboard data (consumer concern)
- Micrometer/Prometheus integration (consumer concern)
- Grafana dashboard definition (ops concern)
- Per-attestation forensic drill-down (future enhancement)
- Windowed/TTL-based signal expiry (counters are monotonic; consumer computes rates)
- Per-capability/dimension snapshot breakdown (signals carry the data; aggregation deferred)

## References

- `IndependenceAwareRelevanceFactor.java` — transient same-unit share computation
- `DefaultCrossUnitEvidenceAssessor.java` — diversity level classification
- `CrossUnitEvidenceAssessment.java` — reused by DiversitySignal
- `BehavioralSignalStore.java` — CDI ladder pattern precedent
- `EidosCoreProducer.java` — `@Produces @DefaultBean` wiring for NoOp implementations
- `CredibilityFlag.java` (ledger-api) — persisted credibility flags
- `RelevanceComposer.java` (ledger) — factor orchestration pipeline
- `AttestationRelevanceFactor.java` (ledger-api) — factor SPI
- `AttestationRelevanceContext.java` (ledger-api) — provides scoredActorId, tenancyId, capabilityTag, trustDimension, occurredAt
- casehubio/eidos#261 — anti-gaming closure epic
