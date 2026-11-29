# Coordination Detection for Attestor Collusion

**Issue:** casehubio/eidos#264
**Epic:** casehubio/eidos#261 (anti-gaming closure)
**Date:** 2026-11-29

## Problem

Qhorus's `CollusionAwareCredibilityPolicy` detects bilateral mutual endorsement (A↔B) by checking whether any single attestor concentrates their endorsements disproportionately on one subject. This catches the simplest collusion pattern but misses coordinated multi-party schemes:

- **Ring endorsement** — A endorses B's work, B endorses C's work, C endorses A's work. No pair exceeds the bilateral threshold, but the group inflates each member's trust score.
- **Temporal clustering** — A group of attestors submits identical verdicts on the same ledger entry within seconds of each other, suggesting coordination rather than independent evaluation.
- **Insular groups** — A group of attestors overwhelmingly attests for each other and rarely for agents outside the group, creating an isolated trust bubble.

**Layer boundary:** qhorus handles bilateral (pair) detection; eidos handles multi-party coordination detection. These are complementary layers, not replacements.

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
    │ CoordinationDetectionDecorator (eidos)    │
    │   @Decorator @Priority(APPLICATION + 10)  │
    │   wraps delegate AttestorCredibilityPolicy│
    │   reads CoordinationResultStore cache     │
    │   unions flags, passes through weights    │
    └───────────────┬───────────────────────────┘
                    │ @Delegate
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
    │   concurrentExecution = SKIP              │
    │                                           │
    │   ┌─────────────────────────────────────┐ │
    │   │ RingDetector                        │ │
    │   │ TemporalClusterDetector             │ │
    │   │ InsularGroupDetector                │ │
    │   └─────────────────────────────────────┘ │
    │                                           │
    │   → CoordinationResultStore.store()       │
    │   → Event<CoordinationAnalysisCompleted>  │
    └───────────────────────────────────────────┘
```

### CDI Wiring

`CoordinationDetectionDecorator` uses the CDI `@Decorator` pattern with `@Priority(Interceptor.Priority.APPLICATION + 10)`. This follows the existing platform convention documented in `cdi-decorator-agentprovider-cross-cutting.md` (PP-20260808-340f01) and demonstrated by `CallbackWorkerProvisionerDecorator` in casehub-engine.

```java
@Decorator
@Priority(Interceptor.Priority.APPLICATION + 10)
public class CoordinationDetectionDecorator implements AttestorCredibilityPolicy {

    @Inject @Delegate @Any AttestorCredibilityPolicy delegate;
    @Inject CoordinationResultStore resultStore;

    // ... assessBatch() wraps delegate, unions coordination flags
}
```

The decorator pattern avoids all producer ambiguity — no `@Produces` conflict with qhorus's `CollusionAwareCredibilityProducer`. The decorator transparently wraps whatever `AttestorCredibilityPolicy` bean wins the CDI resolution (qhorus's `CollusionAwareCredibilityPolicy` when present, `NoOpAttestorCredibilityPolicy` otherwise). No cross-repo changes to qhorus are needed.

### Data Access

Two new default methods on `LedgerEntryRepository` (cross-repo change in `casehub-ledger-api`):

```java
default Map<String, Map<String, Long>> findEndorsementPairCountsByTimeRange(
        Instant from, Instant to, String tenancyId) {
    return Map.of();
}

default List<LedgerAttestation> findAttestationsByTimeRange(
        Instant from, Instant to, String tenancyId) {
    return List.of();
}
```

**`findEndorsementPairCountsByTimeRange`** returns `Map<attestorId, Map<actorId, count>>` — the same shape as the existing `findPeerAttestationPairCounts`. The JPA implementation joins through `LedgerEntry` to resolve `actorId`:

```sql
SELECT a.attestorId, e.actorId, COUNT(a)
FROM LedgerAttestation a JOIN LedgerEntry e ON a.ledgerEntryId = e.id
WHERE a.occurredAt BETWEEN :from AND :to
  AND a.verdict IN (ENDORSED, CHALLENGED)
  AND e.tenancyId = :tenancyId
GROUP BY a.attestorId, e.actorId
```

This follows the existing `findPeerAttestationPairCounts` pattern in `JpaLedgerEntryRepository`, which already performs this exact join. The difference: filtering by time range rather than by attestor ID set.

**`findAttestationsByTimeRange`** returns raw `LedgerAttestation` objects. This is used only by `TemporalClusterDetector`, which needs occurrence timing (`occurredAt`) and verdict but does not need actor resolution.

Both follow the established pattern of default methods returning empty results.

### CoordinationResultStore SPI

```java
// In eidos-api (Tier 1, pure Java)
public interface CoordinationResultStore {
    void store(String tenancyId, CoordinationAnalysisResult result);
    CoordinationAnalysisResult latest(String tenancyId);
    boolean isFlaggedAsCoordinated(String attestorId, String tenancyId);
}
```

**Global (null) tenancy semantics:** When `isFlaggedAsCoordinated(attestorId, null)` is called, the store performs query-time aggregation — iterating all stored tenancy results and returning `true` if the attestor is flagged in any tenancy. No null-tenancy union is stored; aggregation happens at query time.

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
    CoordinationEvidence evidence
) {}

public enum CoordinationPattern {
    RING_ENDORSEMENT,
    TEMPORAL_CLUSTER,
    INSULAR_GROUP
}
```

**Structured evidence** — `CoordinationEvidence` is a sealed interface with per-pattern subtypes:

```java
public sealed interface CoordinationEvidence {
    record RingEvidence(List<String> ringPath, long minEdgeCount) implements CoordinationEvidence {}
    record TemporalClusterEvidence(UUID ledgerEntryId, int clusterSize,
            Duration span) implements CoordinationEvidence {}
    record InsularGroupEvidence(double insularity, int groupSize,
            long internalAttestations, long totalAttestations) implements CoordinationEvidence {}
}
```

This enables programmatic consumers (the #267 dashboard) to render pattern-specific details without parsing strings.

CDI ladder: `NoOpCoordinationResultStore` `@DefaultBean` in eidos-core, `InMemoryCoordinationResultStore` `@Alternative @Priority(1)` in persistence-memory.

### CoordinationDetectionDecorator

```java
@Decorator
@Priority(Interceptor.Priority.APPLICATION + 10)
public class CoordinationDetectionDecorator implements AttestorCredibilityPolicy {

    @Inject @Delegate @Any AttestorCredibilityPolicy delegate;
    @Inject CoordinationResultStore resultStore;
    @Inject CoordinationConfig config;

    @Override
    public CredibilityAssessment assess(String attestorId) {
        return assessBatch(Set.of(attestorId))
                .getOrDefault(attestorId, CredibilityAssessment.NEUTRAL);
    }

    @Override
    public Map<String, CredibilityAssessment> assessBatch(Set<String> attestorIds) {
        Map<String, CredibilityAssessment> delegateResults = delegate.assessBatch(attestorIds);
        Map<String, CredibilityAssessment> result = new LinkedHashMap<>();

        for (Map.Entry<String, CredibilityAssessment> entry : delegateResults.entrySet()) {
            String attestorId = entry.getKey();
            CredibilityAssessment base = entry.getValue();

            if (isStale()) {
                result.put(attestorId, base);
                continue;
            }

            if (resultStore.isFlaggedAsCoordinated(attestorId, null)) {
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

    private boolean isStale() {
        // Check any tenancy result for staleness — if the most recent
        // analysis is older than 2× the analysis interval, treat as stale
        // and return unflagged to avoid indefinite flag persistence
        CoordinationAnalysisResult latest = resultStore.latest(null);
        if (latest == null) return true;
        Duration maxAge = config.analysisInterval().multipliedBy(2);
        return latest.analysedAt().plus(maxAge).isBefore(Instant.now());
    }
}
```

Key design choices:
- **Flags are unioned** — if the delegate already flagged `COLLUSION_SUSPECT` (from qhorus pair detection), adding it again is a no-op (EnumSet).
- **Weights are pass-through** — coordination detection does not modify the credibility weight. The flag is the signal; weight adjustment is a separate concern.
- **Reason is appended** — the reason string accumulates evidence from all layers.
- **Tenancy resolution** — `AttestorCredibilityPolicy.assess(attestorId)` does not pass tenancyId. Following the same convention as qhorus's `CollusionAwareCredibilityPolicy` (which passes `null` to `findPeerAttestationPairCounts`), the decorator queries the result store with `null` tenancyId for global-scope (query-time cross-tenancy aggregation).
- **Staleness guard** — if the latest analysis result is older than `2 × analysis-interval`, the decorator passes through without flagging. This prevents flags from persisting indefinitely if the analysis service fails or is disabled.

### Three Detectors

All detectors are pure Java classes in `eidos-core` (no CDI). They take attestation data and return findings.

#### RingDetector

**Input:** Directed graph of endorsements (attestor → actorId → count), as returned by `findEndorsementPairCountsByTimeRange`.

**Algorithm:** Depth-limited DFS from each node. For each unvisited node, explore outgoing edges up to `maxDepth` (default 5). Track the path; if we revisit a node already on the current path, we've found a ring.

```java
public class RingDetector {
    private final int minRingLength;   // default 3 — length 2 is bilateral, caught by qhorus
    private final int maxDepth;        // default 5
    private final int minEndorsements; // minimum endorsement count per edge (default 2)

    public List<CoordinationFinding> detect(Map<String, Map<String, Long>> endorsementGraph) {
        // Build adjacency from endorsement graph, filtering edges below minEndorsements
        // DFS from each node, tracking path
        // Skip rings shorter than minRingLength
        // Report cycles as RING_ENDORSEMENT findings with RingEvidence
    }
}
```

**Minimum ring length 3** — A→B→A rings (length 2) are bilateral mutual endorsement, already detected by qhorus's `CollusionAwareCredibilityPolicy` via `findPeerAttestationPairCounts`. Setting `minRingLength = 3` avoids redundant detection and keeps the layer boundary clean.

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
        // Evidence: TemporalClusterEvidence with entry ID, cluster size, time span
    }
}
```

**Verdict matching:** Only identical verdicts count as clustered (all ENDORSED or all CHALLENGED). Mixed verdicts within a time window are not suspicious — they suggest independent evaluation.

#### InsularGroupDetector

**Input:** Endorsement pair counts (attestor → actorId → count), and total attestation counts per attestor.

**Algorithm:**
1. Build an undirected co-attestation graph from the directed endorsement data. Edge between A and B exists if A has endorsed B's work AND B has endorsed A's work (symmetric relationship), each at least `minCoAttestations` times (default 2).
2. Apply k-core decomposition (k = `minCoAttestations`): iteratively remove nodes with fewer than k edges until stable. This strips peripheral connectors — nodes that have sparse connections to a dense group — preventing them from diluting the group's insularity score.
3. Find connected components (BFS) on the pruned graph.
4. For each component with 3+ members, compute insularity: `internal_attestations / total_attestations`, where internal means both attestor and subject are in the component.
5. Components exceeding `insularityThreshold` (default 0.8) are flagged.

```java
public class InsularGroupDetector {
    private final int minGroupSize;        // default 3 (pairs already caught by qhorus)
    private final int minCoAttestations;   // default 2
    private final double insularityThreshold; // default 0.8

    public List<CoordinationFinding> detect(
            Map<String, Map<String, Long>> endorsementGraph,
            Map<String, Long> totalAttestationsByAttestor) {
        // Build undirected co-attestation graph from directed endorsement data
        // K-core decomposition: strip peripheral nodes
        // Find connected components via BFS on pruned graph
        // Filter: size >= minGroupSize
        // Compute insularity ratio for each component
        // Flag components exceeding threshold
        // Evidence: InsularGroupEvidence with insularity, group size, counts
    }
}
```

**Why k-core decomposition:** Connected components without pre-filtering are vulnerable to false negatives. A peripheral connector (D) who co-attests with one member of a genuine insular group {A, B, C} but attests broadly for 50 other agents merges into the component and dilutes the insularity score below the threshold, hiding the genuine group. K-core decomposition is O(V+E), simple to implement in pure Java, and handles this case by stripping D before component analysis.

**Minimum group size 3** — pairs (size 2) are already handled by qhorus's bilateral detection. Insular group detection targets coordinated groups.

**Interaction with org-proximity:** Teams that work together naturally attest for each other more. The insularity threshold (default 0.8) is intentionally high — a team where 80%+ of attestations are purely internal, with almost no cross-team attestation, is suspicious even for a cohesive unit. The `IndependenceAwareRelevanceFactor` already caps same-unit attestation share at 60% in the relevance layer; insular group detection operates at the credibility layer with a higher threshold.

### CoordinationAnalysisService

```java
@ApplicationScoped
public class CoordinationAnalysisService {
    private final LedgerEntryRepository ledger;
    private final CoordinationResultStore resultStore;
    private final RingDetector ringDetector;
    private final TemporalClusterDetector temporalDetector;
    private final InsularGroupDetector insularGroupDetector;
    private final Event<CoordinationAnalysisCompleted> analysisEvent;
    private final CoordinationConfig config;

    @Scheduled(every = "${casehub.eidos.coordination.analysis-interval:1h}",
               delay = 1, delayUnit = TimeUnit.MINUTES,
               concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void analyse() {
        if (!config.enabled()) return;
        for (String tenancyId : config.tenancyIds()) {
            try {
                analyseForTenancy(tenancyId);
            } catch (Exception e) {
                log.warnf(e, "Coordination analysis failed for tenancy %s", tenancyId);
            }
        }
    }

    void analyseForTenancy(String tenancyId) {
        Instant from = Instant.now().minus(config.analysisWindow()); // default 30 days
        Instant to = Instant.now();

        // Ring and insular group detection use the endorsement graph
        // (joins attestation → entry to resolve actorId server-side)
        Map<String, Map<String, Long>> endorsementGraph =
            ledger.findEndorsementPairCountsByTimeRange(from, to, tenancyId);
        List<CoordinationFinding> ringFindings = ringDetector.detect(endorsementGraph);

        // Temporal cluster detection uses raw attestations (needs occurredAt timing)
        List<LedgerAttestation> attestations =
            ledger.findAttestationsByTimeRange(from, to, tenancyId);
        List<CoordinationFinding> temporalFindings = temporalDetector.detect(attestations);

        // Insular group detection derives co-attestation from the endorsement graph
        Map<String, Long> totalsByAttestor = computeTotals(endorsementGraph);
        List<CoordinationFinding> insularFindings =
            insularGroupDetector.detect(endorsementGraph, totalsByAttestor);

        // Merge findings, deduplicate attestor IDs
        List<CoordinationFinding> allFindings = new ArrayList<>();
        allFindings.addAll(ringFindings);
        allFindings.addAll(temporalFindings);
        allFindings.addAll(insularFindings);

        Set<String> flaggedIds = allFindings.stream()
            .flatMap(f -> f.participantIds().stream())
            .collect(Collectors.toSet());

        resultStore.store(tenancyId, new CoordinationAnalysisResult(
            Instant.now(), tenancyId, flaggedIds, allFindings));

        // Fire CDI event for observability consumers
        analysisEvent.fire(new CoordinationAnalysisCompleted(
            tenancyId, Instant.now(),
            endorsementGraph.size() + attestations.size(),
            ringFindings.size(), temporalFindings.size(),
            insularFindings.size(), flaggedIds.size()));
    }
}
```

**Tenancy resolution:** Configured via `casehub.eidos.coordination.tenancy-ids` — a comma-separated list of tenancy IDs to analyse. If not configured, the analysis service logs a warning and does nothing. This is explicit opt-in, appropriate for a background analysis job.

**Failure handling:** Each tenancy is analysed independently. If `analyseForTenancy(t2)` throws after `analyseForTenancy(t1)` succeeded, t1's new results are stored; t2 retains its previous results. The staleness guard in `CoordinationDetectionDecorator` handles the case where results become too old.

**Startup delay:** `delay = 1` minute after startup before first analysis. This lets the application stabilize (CDI context fully initialized, database connections established) before the first analysis cycle.

**Concurrent execution:** `ConcurrentExecution.SKIP` prevents overlapping analysis if a cycle takes longer than the interval.

**Sizing guidance:** For a deployment with 100 agents, 10 attestations per work item, and 50 items per day: ~15,000 attestations per tenancy per month. The endorsement graph query returns aggregated counts (not raw attestations), so the ring/insular group detectors operate on a graph of ~100 nodes × ~100 edges. The temporal detector loads raw attestations but only for time-based grouping. These are well within in-memory bounds. For significantly larger deployments (1000+ agents), the `findEndorsementPairCountsByTimeRange` query should be monitored — the GROUP BY keeps the result set bounded, but the underlying scan may need indexing on `occurredAt`.

### Configuration

All configuration under `casehub.eidos.coordination.*`:

| Property | Default | Description |
|----------|---------|-------------|
| `enabled` | `true` | Master switch |
| `tenancy-ids` | (none) | Comma-separated tenancy IDs to analyse. Required for analysis to run. |
| `analysis-interval` | `1h` | How often background analysis runs |
| `analysis-window` | `30d` | How far back to look for attestations |
| `staleness-factor` | `2` | Multiplied by analysis-interval to determine staleness threshold |
| `ring.min-ring-length` | `3` | Minimum ring length (2 = bilateral, already caught by qhorus) |
| `ring.max-depth` | `5` | Maximum ring length to detect |
| `ring.min-endorsements` | `2` | Minimum endorsement count per edge |
| `temporal.cluster-window` | `60s` | Time window for temporal clustering |
| `temporal.min-cluster-size` | `3` | Minimum attestors in a temporal cluster |
| `insular-group.min-group-size` | `3` | Minimum members for an insular group (2 = pair, already caught) |
| `insular-group.min-co-attestations` | `2` | Minimum co-attestation count for an edge |
| `insular-group.insularity-threshold` | `0.8` | Internal attestation ratio to flag |

### Observability

Coordination analysis emits a CDI event after each analysis cycle:

```java
public record CoordinationAnalysisCompleted(
    String tenancyId,
    Instant completedAt,
    int dataPointsAnalysed,
    int ringsFound,
    int temporalClustersFound,
    int insularGroupsFound,
    int totalFlaggedAttestors
) {}
```

This is a CDI `Event<CoordinationAnalysisCompleted>`, not a `TrustObservabilitySignal` subtype. The existing `TrustObservabilitySignal` is a sealed interface with per-agent semantics (`scoredAgentId()`) designed for signals emitted inline during individual trust computations. Coordination analysis is a tenancy-wide background batch result — fundamentally different in scope (aggregate vs. per-agent), timing (periodic batch vs. inline computation), and shape (no `scoredAgentId`). Forcing it into the sealed hierarchy would require fabricating a meaningless `scoredAgentId` and would cascade changes into `TrustObservabilitySnapshot`, `AgentObservabilitySnapshot`, and the `InMemoryTrustObservabilityCollector` accumulation logic.

The CDI event integrates with the anti-gaming dashboard (#267) — a dashboard-specific observer can record these events into whatever representation the dashboard needs (Micrometer gauges, persisted summaries, etc.) without coupling the analysis service to the dashboard's storage model.

### Testing Strategy

**Unit tests (eidos-core):**
- `RingDetectorTest` — no-ring graph, A→B→C→A ring (length 3), longer rings up to max depth, ring exceeding max depth (not detected), edge below minEndorsements (filtered), cycle deduplication, A→B→A ring below minRingLength (not detected)
- `TemporalClusterDetectorTest` — no cluster, cluster of 3 within window, cluster spanning window boundary, mixed verdicts (not flagged), cluster at exactly minClusterSize
- `InsularGroupDetectorTest` — no insular group, group of 3 with 100% insularity, group at threshold boundary, group below minGroupSize (not flagged), group with low insularity (not flagged), peripheral connector stripped by k-core (genuine core group still detected)

**Integration tests (examples/):**
- Scenario: team of 5 agents, 3 form a ring. Verify ring detected, other 2 not flagged.
- Scenario: 4 attestors submit identical verdicts within 10 seconds. Verify temporal cluster detected.
- Scenario: closed group of 4 that only attests for each other. Verify insular group detected.
- Scenario: legitimate team with high but sub-threshold internal attestation. Verify not flagged.
- Scenario: genuine insular group {A, B, C} with peripheral connector D. Verify k-core strips D and group is still detected.

**Property-based tests:**
- Any ring of length in [minRingLength, maxDepth] must be detected
- Any attestor not in a ring, cluster, or insular group must not be flagged

### Cross-Repo Changes

1. **casehub-ledger-api** — add `findEndorsementPairCountsByTimeRange` and `findAttestationsByTimeRange` default methods to `LedgerEntryRepository`
2. **casehub-ledger** — implement both queries in JPA repository
3. **casehub-eidos-api** — `CoordinationResultStore` SPI, `CoordinationAnalysisResult`, `CoordinationFinding`, `CoordinationPattern`, `CoordinationEvidence`, `CoordinationAnalysisCompleted`
4. **casehub-eidos-core** — `RingDetector`, `TemporalClusterDetector`, `InsularGroupDetector`, `NoOpCoordinationResultStore`
5. **casehub-eidos** (runtime) — `CoordinationDetectionDecorator`, `CoordinationAnalysisService`, `CoordinationConfig`
6. **casehub-eidos-memory** — `InMemoryCoordinationResultStore`
7. **casehub-eidos** (examples) — integration test scenarios
8. **casehub-eidos** — ARC42STORIES.MD update: add coordination detection as an L-layer concern in §4 (Attestation Relevance Pipeline) and §Active Risks

### Module Tier Placement

| Type | Tier | Module |
|------|------|--------|
| `CoordinationResultStore` | 1 (pure Java) | eidos-api |
| `CoordinationAnalysisResult` | 1 | eidos-api |
| `CoordinationFinding` | 1 | eidos-api |
| `CoordinationPattern` | 1 | eidos-api |
| `CoordinationEvidence` | 1 | eidos-api |
| `CoordinationAnalysisCompleted` | 1 | eidos-api |
| `RingDetector` | 1 | eidos-core |
| `TemporalClusterDetector` | 1 | eidos-core |
| `InsularGroupDetector` | 1 | eidos-core |
| `NoOpCoordinationResultStore` | 1 | eidos-core |
| `CoordinationDetectionDecorator` | 2 (CDI) | eidos runtime |
| `CoordinationAnalysisService` | 2 | eidos runtime |
| `CoordinationConfig` | 2 | eidos runtime |
| `InMemoryCoordinationResultStore` | 2 | eidos-memory |

### Sequence: Trust Score Computation

```
TrustScoreCalculator.computeAll()
  → credibilityPolicy.assessBatch(attestorIds)
    → CoordinationDetectionDecorator.assessBatch()   // @Decorator wraps
      → delegate.assessBatch()                       // qhorus chain (or NoOp)
        → CollusionAwareCredibilityPolicy.assessBatch()
          → AgreementCredibilityPolicy.assessBatch()
      → isStale() check
      → resultStore.isFlaggedAsCoordinated(attestorId, null)
      → union flags, return
  → relevanceComposer.assess(contexts)  // relevance factors
  → TrustScoreComputer.compute()         // Bayesian Beta scoring
```

### Sequence: Background Analysis

```
@Scheduled every 1h (delay 1m, concurrentExecution = SKIP)
CoordinationAnalysisService.analyse()
  → config.tenancyIds()
  → for each tenancyId:
    → ledger.findEndorsementPairCountsByTimeRange(now-30d, now, tenancyId)
    → ringDetector.detect(endorsementGraph)
    → ledger.findAttestationsByTimeRange(now-30d, now, tenancyId)
    → temporalDetector.detect(attestations)
    → insularGroupDetector.detect(endorsementGraph, totals)
    → resultStore.store(tenancyId, result)
    → analysisEvent.fire(CoordinationAnalysisCompleted)
    → catch + log on per-tenancy failure
```

## References

- `CollusionAwareCredibilityPolicy.java` (qhorus) — existing pair-based detection
- `CollusionAwareCredibilityProducer.java` (qhorus) — CDI producer for `AttestorCredibilityPolicy`
- `AgreementCredibilityPolicy.java` (qhorus) — base credibility scoring
- `AttestorCredibilityPolicy.java` (ledger-api) — SPI interface
- `CredibilityFlag.java` (ledger-api) — existing COLLUSION_SUSPECT flag
- `LedgerEntryRepository.java` (ledger-api) — data access SPI; `findPeerAttestationPairCounts` is the pattern for the new endorsement graph query
- `LedgerAttestation.java` (ledger-api) — attestation model; `subjectId` is a UUID (entity subject), not actor ID; actor resolution requires `LedgerEntry.actorId` join
- `TrustScoreCalculator.java` (ledger-core) — trust computation pipeline
- `IndependenceAwareRelevanceFactor.java` (eidos org-runtime) — complementary anti-gaming measure
- `CallbackWorkerProvisionerDecorator.java` (casehub-engine) — CDI decorator pattern exemplar
- `TrustObservabilitySignal.java` (eidos-api) — sealed per-agent signal interface (not used for coordination analysis)
- `cdi-decorator-agentprovider-cross-cutting.md` (PP-20260808-340f01) — CDI decorator pattern protocol
- casehubio/eidos#261 — anti-gaming closure epic
- casehubio/eidos#264 — this issue
- casehubio/eidos#267 — anti-gaming dashboard signals (observability consumer)
