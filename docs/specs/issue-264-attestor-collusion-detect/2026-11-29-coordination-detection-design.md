# Coordination Detection for Attestor Collusion

**Issue:** casehubio/eidos#264
**Epic:** casehubio/eidos#261 (anti-gaming closure)
**Date:** 2026-11-29

## Problem

Qhorus's `CollusionAwareCredibilityPolicy` detects bilateral mutual endorsement (A↔B) by checking whether any single attestor concentrates their endorsements disproportionately on one subject. This catches the simplest collusion pattern but misses coordinated multi-party schemes:

- **Ring endorsement** — A endorses B's work, B endorses C's work, C endorses A's work. No pair exceeds the bilateral threshold, but the group inflates each member's trust score.
- **Temporal clustering** — A group of attestors submits identical verdicts on the same ledger entry within seconds of each other, suggesting coordination rather than independent evaluation.
- **Attestor cliques** — A group of attestors overwhelmingly attests for each other and rarely for agents outside the group, creating an isolated trust bubble.

## Design

### Module Placement

All coordination detection lives in `casehub-eidos`. This follows the established pattern: eidos implements ledger SPIs for trust-related concerns (`AttestationRelevanceFactor` via `IndependenceAwareRelevanceFactor` and `OrgProximityRelevanceFactor`, `TrustScoreSource` via `SimpleAgentSelector`).

The detection logic is pure Java with no CDI dependencies — it can live in `eidos-core`. CDI wiring, caching, and the background service live in `eidos` runtime.

### Architecture

```
┌────────────────────────────────────────────────────────┐
│ TrustScoreCalculator (ledger-core)                     │
│   calls credibilityPolicy.assessBatch()                │
└───────────────────┬────────────────────────────────────┘
                    │
    ┌───────────────▼───────────────────────────┐
    │ CoordinationDetectionPolicy (eidos)       │
    │   @ApplicationScoped                      │
    │   wraps delegate AttestorCredibilityPolicy│
    │   reads CoordinationResultStore cache     │
    │   unions flags, passes through weights    │
    └───────────────┬───────────────────────────┘
                    │ delegate
    ┌───────────────▼───────────────────────────┐
    │ CollusionAwareCredibilityPolicy (qhorus)  │
    │   pair-based bilateral detection          │
    └───────────────┬───────────────────────────┘
                    │ delegate
    ┌───────────────▼───────────────────────────┐
    │ AgreementCredibilityPolicy (qhorus)       │
    │   Bayesian Beta agreement scoring         │
    └───────────────────────────────────────────┘

    ┌───────────────────────────────────────────┐
    │ CoordinationAnalysisService (eidos)       │
    │   @ApplicationScoped, @Scheduled          │
    │                                           │
    │   ┌─────────────────────────────────────┐ │
    │   │ RingDetector                        │ │
    │   │ TemporalClusterDetector             │ │
    │   │ CliqueDetector                      │ │
    │   └─────────────────────────────────────┘ │
    │                                           │
    │   → CoordinationResultStore.store()       │
    └───────────────────────────────────────────┘
```

### CDI Wiring

`CoordinationDetectionPolicy` is `@ApplicationScoped` and produced by a `CoordinationDetectionPolicyProducer` that injects the existing `AttestorCredibilityPolicy` bean as the delegate. The producer uses `@Produces @ApplicationScoped` with `@io.quarkus.arc.DefaultBean` semantics — it only activates when no higher-priority alternative exists.

The CDI ordering works because:
1. Qhorus's `CollusionAwareCredibilityProducer` produces the base `AttestorCredibilityPolicy` (wrapping `AgreementCredibilityPolicy`)
2. Eidos's `CoordinationDetectionPolicyProducer` produces an `AttestorCredibilityPolicy` that wraps the qhorus-produced one

To avoid a circular dependency, eidos's producer injects `Instance<AttestorCredibilityPolicy>` qualified with a marker `@Delegate` qualifier, and qhorus's produced bean is the unqualified default. Alternatively, eidos uses `@Priority` on the producer to ensure it runs after qhorus's producer. The exact CDI wiring mechanism will be determined during implementation — the key constraint is that eidos wraps qhorus, not the reverse.

When qhorus is not on the classpath (and no other credibility policy exists), `NoOpAttestorCredibilityPolicy` from ledger-core serves as the delegate, and coordination detection still works independently.

### Data Access

A new default method on `LedgerEntryRepository` (cross-repo change in `casehub-ledger-api`):

```java
default List<LedgerAttestation> findAttestationsByTimeRange(
        Instant from, Instant to, String tenancyId) {
    return List.of();
}
```

This follows the established pattern of default methods that return empty results, allowing implementations to override with optimised queries. The JPA implementation in `casehub-ledger` will add the actual query.

### CoordinationResultStore SPI

```java
// In eidos-api (Tier 1, pure Java)
public interface CoordinationResultStore {
    void store(String tenancyId, CoordinationAnalysisResult result);
    CoordinationAnalysisResult latest(String tenancyId);
    boolean isFlaggedAsCoordinated(String attestorId, String tenancyId);
}
```

```java
public record CoordinationAnalysisResult(
    Instant analysedAt,
    String tenancyId,
    Set<String> flaggedAttestorIds,
    List<CoordinationFinding> findings
) {}

public record CoordinationFinding(
    CoordinationPattern pattern,
    Set<String> participantIds,
    String evidence
) {}

public enum CoordinationPattern {
    RING_ENDORSEMENT,
    TEMPORAL_CLUSTER,
    ATTESTOR_CLIQUE
}
```

CDI ladder: `NoOpCoordinationResultStore` `@DefaultBean` in eidos-core, `InMemoryCoordinationResultStore` `@Alternative @Priority(1)` in persistence-memory.

### CoordinationDetectionPolicy

```java
@ApplicationScoped
public class CoordinationDetectionPolicy implements AttestorCredibilityPolicy {

    private final AttestorCredibilityPolicy delegate;
    private final CoordinationResultStore resultStore;
    private final TrustObservabilityCollector observabilityCollector;

    // Constructor injection

    @Override
    public CredibilityAssessment assess(String attestorId) {
        return assessBatch(Set.of(attestorId))
                .getOrDefault(attestorId, CredibilityAssessment.NEUTRAL);
    }

    @Override
    public Map<String, CredibilityAssessment> assessBatch(Set<String> attestorIds) {
        Map<String, CredibilityAssessment> delegateResults = delegate.assessBatch(attestorIds);
        // tenancyId resolution — from context or null for global
        Map<String, CredibilityAssessment> result = new LinkedHashMap<>();

        for (Map.Entry<String, CredibilityAssessment> entry : delegateResults.entrySet()) {
            String attestorId = entry.getKey();
            CredibilityAssessment base = entry.getValue();

            if (resultStore.isFlaggedAsCoordinated(attestorId, tenancyId)) {
                Set<CredibilityFlag> flags = EnumSet.copyOf(
                    base.flags().isEmpty()
                        ? EnumSet.noneOf(CredibilityFlag.class)
                        : base.flags());
                flags.add(CredibilityFlag.COLLUSION_SUSPECT);
                result.put(attestorId, new CredibilityAssessment(
                    base.weight(), appendReason(base.reason(), "coordination detected"),
                    flags));
            } else {
                result.put(attestorId, base);
            }
        }
        return result;
    }
}
```

Key design choices:
- **Flags are unioned** — if the delegate already flagged `COLLUSION_SUSPECT` (from qhorus pair detection), adding it again is a no-op (EnumSet).
- **Weights are pass-through** — coordination detection does not modify the credibility weight. The flag is the signal; weight adjustment is a separate concern.
- **Reason is appended** — the reason string accumulates evidence from all layers.
- **Tenancy resolution** — `AttestorCredibilityPolicy.assess(attestorId)` does not pass tenancyId. Following the same convention as qhorus's `CollusionAwareCredibilityPolicy` (which passes `null` to `findPeerAttestationPairCounts`), the policy queries the result store with `null` tenancyId for global-scope analysis. The background analysis service iterates over tenancies independently and stores results per-tenancy; the global (null) result is the union. Multi-tenant deployments can override via CDI request context if needed.

### Three Detectors

All detectors are pure Java classes in `eidos-core` (no CDI). They take attestation data and return findings.

#### RingDetector

**Input:** Directed graph of endorsements (attestor → subjectActorId for ENDORSED verdicts).

**Algorithm:** Depth-limited DFS from each node. For each unvisited node, explore outgoing edges up to `maxDepth` (default 5). Track the path; if we revisit a node already on the current path, we've found a ring.

```java
public class RingDetector {
    private final int maxDepth;
    private final int minEndorsements; // minimum endorsement count per edge to be considered (default 2)

    public List<CoordinationFinding> detect(Map<String, Map<String, Long>> endorsementGraph) {
        // Build adjacency from endorsement graph, filtering edges below minEndorsements
        // DFS from each node, tracking path
        // Report cycles as RING_ENDORSEMENT findings
    }
}
```

**Edge filtering:** An edge A→B exists only if A has endorsed B's work at least `minEndorsements` times (default 2). This prevents false positives from single incidental endorsements.

**Deduplication:** A ring A→B→C→A is the same as B→C→A→B. Canonical form: start from the lexicographically smallest participant ID.

#### TemporalClusterDetector

**Input:** List of `LedgerAttestation` objects.

**Algorithm:** Group attestations by `ledgerEntryId`. Within each group, sort by `occurredAt`. Sliding window of `clusterWindowSeconds` (default 60). When `minClusterSize` (default 3) or more attestations with identical verdicts fall within the window, flag all participants.

```java
public class TemporalClusterDetector {
    private final Duration clusterWindow;
    private final int minClusterSize;

    public List<CoordinationFinding> detect(List<LedgerAttestation> attestations) {
        // Group by ledgerEntryId
        // Within each group, sort by occurredAt
        // Sliding window: find clusters of identical verdicts within the window
        // Flag groups meeting minClusterSize threshold
    }
}
```

**Verdict matching:** Only identical verdicts count as clustered (all ENDORSED or all CHALLENGED). Mixed verdicts within a time window are not suspicious — they suggest independent evaluation.

#### CliqueDetector

**Input:** Co-attestation data — who attests for whom, and how often.

**Algorithm:**
1. Build an undirected co-attestation graph. Edge between A and B if they have attested for each other (A endorsed B's work OR B endorsed A's work) at least `minCoAttestations` times (default 2).
2. Find connected components (BFS/DFS).
3. For each component with 3+ members, compute insularity: `internal_attestations / total_attestations`, where internal means both attestor and subject are in the component.
4. Components exceeding `insularityThreshold` (default 0.8) are flagged.

```java
public class CliqueDetector {
    private final int minGroupSize;        // default 3 (pairs already caught by qhorus)
    private final int minCoAttestations;   // default 2
    private final double insularityThreshold; // default 0.8

    public List<CoordinationFinding> detect(
            Map<String, Map<String, Long>> coAttestationGraph,
            Map<String, Long> totalAttestationsByAttestor) {
        // Build undirected graph from co-attestation counts
        // Find connected components via BFS
        // Filter: size >= minGroupSize
        // Compute insularity ratio for each component
        // Flag components exceeding threshold
    }
}
```

**Minimum group size 3** — pairs (size 2) are already handled by qhorus's bilateral detection. Clique detection targets coordinated groups.

**Interaction with org-proximity:** Teams that work together naturally attest for each other more. The insularity threshold (default 0.8) is intentionally high — a team where 80%+ of attestations are purely internal, with almost no cross-team attestation, is suspicious even for a cohesive unit. The `IndependenceAwareRelevanceFactor` already caps same-unit attestation share at 60% in the relevance layer; clique detection operates at the credibility layer with a higher threshold.

### CoordinationAnalysisService

```java
@ApplicationScoped
public class CoordinationAnalysisService {
    private final LedgerEntryRepository ledger;
    private final CoordinationResultStore resultStore;
    private final RingDetector ringDetector;
    private final TemporalClusterDetector temporalDetector;
    private final CliqueDetector cliqueDetector;
    private final TrustObservabilityCollector observabilityCollector;

    @Scheduled(every = "${casehub.eidos.coordination.analysis-interval:1h}")
    void analyse() {
        for (String tenancyId : resolveTenancies()) {
            analyseForTenancy(tenancyId);
        }
    }

    void analyseForTenancy(String tenancyId) {
        Instant from = Instant.now().minus(analysisWindow); // default 30 days
        Instant to = Instant.now();

        List<LedgerAttestation> attestations =
            ledger.findAttestationsByTimeRange(from, to, tenancyId);

        // Build endorsement graph for ring detection
        Map<String, Map<String, Long>> endorsementGraph = buildEndorsementGraph(attestations);
        List<CoordinationFinding> ringFindings = ringDetector.detect(endorsementGraph);

        // Temporal cluster detection (operates on raw attestations)
        List<CoordinationFinding> temporalFindings = temporalDetector.detect(attestations);

        // Build co-attestation graph for clique detection
        Map<String, Map<String, Long>> coAttestationGraph = buildCoAttestationGraph(attestations);
        Map<String, Long> totalsByAttestor = computeTotals(attestations);
        List<CoordinationFinding> cliqueFindings =
            cliqueDetector.detect(coAttestationGraph, totalsByAttestor);

        // Merge findings, deduplicate attestor IDs
        List<CoordinationFinding> allFindings = new ArrayList<>();
        allFindings.addAll(ringFindings);
        allFindings.addAll(temporalFindings);
        allFindings.addAll(cliqueFindings);

        Set<String> flaggedIds = allFindings.stream()
            .flatMap(f -> f.participantIds().stream())
            .collect(Collectors.toSet());

        resultStore.store(tenancyId, new CoordinationAnalysisResult(
            Instant.now(), tenancyId, flaggedIds, allFindings));

        // Emit observability signal
        emitSignal(tenancyId, allFindings);
    }
}
```

### Configuration

All configuration under `casehub.eidos.coordination.*`:

| Property | Default | Description |
|----------|---------|-------------|
| `enabled` | `true` | Master switch |
| `analysis-interval` | `1h` | How often background analysis runs |
| `analysis-window` | `30d` | How far back to look for attestations |
| `ring.max-depth` | `5` | Maximum ring length to detect |
| `ring.min-endorsements` | `2` | Minimum endorsement count per edge |
| `temporal.cluster-window` | `60s` | Time window for temporal clustering |
| `temporal.min-cluster-size` | `3` | Minimum attestors in a temporal cluster |
| `clique.min-group-size` | `3` | Minimum members for a clique (2 = pair, already caught) |
| `clique.min-co-attestations` | `2` | Minimum co-attestation count for an edge |
| `clique.insularity-threshold` | `0.8` | Internal attestation ratio to flag |

### Observability

Emit `TrustObservabilitySignal.CoordinationSignal` after each analysis cycle:

```java
public record CoordinationSignal(
    String tenancyId,
    Instant analysedAt,
    int attestationsAnalysed,
    int ringsFound,
    int temporalClustersFound,
    int cliquesFound,
    int totalFlaggedAttestors
) implements TrustObservabilitySignal {}
```

This integrates with the anti-gaming dashboard (#267).

### Testing Strategy

**Unit tests (eidos-core):**
- `RingDetectorTest` — no-ring graph, simple A→B→A ring (length 2), A→B→C→A (length 3), longer rings up to max depth, ring exceeding max depth (not detected), edge below minEndorsements (filtered), cycle deduplication
- `TemporalClusterDetectorTest` — no cluster, cluster of 3 within window, cluster spanning window boundary, mixed verdicts (not flagged), cluster at exactly minClusterSize
- `CliqueDetectorTest` — no clique, group of 3 with 100% insularity, group at threshold boundary, group below minGroupSize (not flagged), group with low insularity (not flagged)

**Integration tests (examples/):**
- Scenario: team of 5 agents, 3 form a ring. Verify ring detected, other 2 not flagged.
- Scenario: 4 attestors submit identical verdicts within 10 seconds. Verify temporal cluster detected.
- Scenario: closed group of 4 that only attests for each other. Verify clique detected.
- Scenario: legitimate team with high but sub-threshold internal attestation. Verify not flagged.

**Property-based tests:**
- Any ring of length ≤ maxDepth must be detected
- Any attestor not in a ring, cluster, or clique must not be flagged

### Cross-Repo Changes

1. **casehub-ledger-api** — add `findAttestationsByTimeRange` default method to `LedgerEntryRepository`
2. **casehub-ledger** — implement the query in JPA repository
3. **casehub-eidos-api** — `CoordinationResultStore` SPI, `CoordinationAnalysisResult`, `CoordinationFinding`, `CoordinationPattern`
4. **casehub-eidos-core** — `RingDetector`, `TemporalClusterDetector`, `CliqueDetector`, `NoOpCoordinationResultStore`
5. **casehub-eidos** (runtime) — `CoordinationDetectionPolicy`, `CoordinationDetectionPolicyProducer`, `CoordinationAnalysisService`
6. **casehub-eidos-memory** — `InMemoryCoordinationResultStore`
7. **casehub-eidos** (examples) — integration test scenarios

### Module Tier Placement

| Type | Tier | Module |
|------|------|--------|
| `CoordinationResultStore` | 1 (pure Java) | eidos-api |
| `CoordinationAnalysisResult` | 1 | eidos-api |
| `CoordinationFinding` | 1 | eidos-api |
| `CoordinationPattern` | 1 | eidos-api |
| `RingDetector` | 1 | eidos-core |
| `TemporalClusterDetector` | 1 | eidos-core |
| `CliqueDetector` | 1 | eidos-core |
| `NoOpCoordinationResultStore` | 1 | eidos-core |
| `CoordinationDetectionPolicy` | 2 (CDI) | eidos runtime |
| `CoordinationDetectionPolicyProducer` | 2 | eidos runtime |
| `CoordinationAnalysisService` | 2 | eidos runtime |
| `InMemoryCoordinationResultStore` | 2 | eidos-memory |

### Sequence: Trust Score Computation

```
TrustScoreCalculator.computeAll()
  → credibilityPolicy.assessBatch(attestorIds)
    → CoordinationDetectionPolicy.assessBatch()
      → delegate.assessBatch()  // qhorus chain
        → CollusionAwareCredibilityPolicy.assessBatch()
          → AgreementCredibilityPolicy.assessBatch()
      → resultStore.isFlaggedAsCoordinated(attestorId, tenancyId)
      → union flags, return
  → relevanceComposer.assess(contexts)  // relevance factors
  → TrustScoreComputer.compute()         // Bayesian Beta scoring
```

### Sequence: Background Analysis

```
@Scheduled every 1h
CoordinationAnalysisService.analyse()
  → ledger.findAttestationsByTimeRange(now-30d, now, tenancyId)
  → buildEndorsementGraph(attestations)
  → ringDetector.detect(graph)
  → temporalDetector.detect(attestations)
  → buildCoAttestationGraph(attestations)
  → cliqueDetector.detect(graph, totals)
  → resultStore.store(tenancyId, result)
  → observabilityCollector.record(CoordinationSignal)
```

## References

- `CollusionAwareCredibilityPolicy.java` (qhorus) — existing pair-based detection
- `AgreementCredibilityPolicy.java` (qhorus) — base credibility scoring
- `AttestorCredibilityPolicy.java` (ledger-api) — SPI interface
- `CredibilityFlag.java` (ledger-api) — existing COLLUSION_SUSPECT flag
- `LedgerEntryRepository.java` (ledger-api) — data access SPI
- `LedgerAttestation.java` (ledger-api) — attestation model with occurredAt
- `TrustScoreCalculator.java` (ledger-core) — trust computation pipeline
- `EigenTrustComputer.java` (ledger-core) — batch graph analysis pattern
- `IndependenceAwareRelevanceFactor.java` (eidos org-runtime) — complementary anti-gaming measure
- `CausalGraphService.java` (qhorus) — in-memory graph construction pattern
- casehubio/eidos#261 — anti-gaming closure epic
- casehubio/eidos#264 — this issue
- casehubio/eidos#267 — anti-gaming dashboard signals (observability consumer)
