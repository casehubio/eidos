package io.casehub.eidos.runtime.health;

import io.casehub.eidos.api.CoordinationAnalysisResult;
import io.casehub.eidos.api.CoordinationResultStore;
import io.casehub.ledger.api.model.CredibilityFlag;
import io.casehub.ledger.api.spi.AttestorCredibilityPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CoordinationDetectionDecoratorTest {

    private TestCoordinationResultStore resultStore;
    private CoordinationDetectionDecorator decorator;

    @BeforeEach
    void setUp() {
        resultStore = new TestCoordinationResultStore();
        decorator = new CoordinationDetectionDecorator();
        decorator.delegate = new PassthroughPolicy();
        decorator.resultStore = resultStore;
        decorator.config = testConfig(true);
    }

    @Test
    void passesThrough_whenNoResults() {
        var result = decorator.assessBatch(Set.of("A", "B"));
        assertEquals(2, result.size());
        assertTrue(result.get("A").flags().isEmpty());
    }

    @Test
    void flagsFlaggedAttestor() {
        resultStore.store("t1", new CoordinationAnalysisResult(
                Instant.now(), "t1", Set.of("A"), List.of()));
        var result = decorator.assessBatch(Set.of("A", "B"));
        assertTrue(result.get("A").flags().contains(CredibilityFlag.COLLUSION_SUSPECT));
        assertTrue(result.get("B").flags().isEmpty());
    }

    @Test
    void passesThrough_whenDisabled() {
        decorator.config = testConfig(false);
        resultStore.store("t1", new CoordinationAnalysisResult(
                Instant.now(), "t1", Set.of("A"), List.of()));
        var result = decorator.assessBatch(Set.of("A"));
        assertTrue(result.get("A").flags().isEmpty());
    }

    @Test
    void passesThrough_whenStale() {
        resultStore.store("t1", new CoordinationAnalysisResult(
                Instant.now().minus(Duration.ofHours(5)), "t1", Set.of("A"), List.of()));
        var result = decorator.assessBatch(Set.of("A"));
        assertTrue(result.get("A").flags().isEmpty());
    }

    @Test
    void preservesDelegateWeight() {
        resultStore.store("t1", new CoordinationAnalysisResult(
                Instant.now(), "t1", Set.of("A"), List.of()));
        var result = decorator.assessBatch(Set.of("A"));
        assertEquals(1.0, result.get("A").weight());
    }

    @Test
    void appendsReason() {
        assertEquals("existing; coordination detected",
                CoordinationDetectionDecorator.appendReason("existing", "coordination detected"));
        assertEquals("coordination detected",
                CoordinationDetectionDecorator.appendReason(null, "coordination detected"));
    }

    private static CoordinationConfig testConfig(boolean enabled) {
        return new CoordinationConfig() {
            @Override public boolean enabled() { return enabled; }
            @Override public Optional<List<String>> tenancyIds() { return Optional.of(List.of("t1")); }
            @Override public Duration analysisInterval() { return Duration.ofHours(1); }
            @Override public Duration analysisWindow() { return Duration.ofDays(30); }
            @Override public int stalenessFactor() { return 2; }
            @Override public RingConfig ring() { return new RingConfig() {
                @Override public int minRingLength() { return 3; }
                @Override public int maxDepth() { return 5; }
                @Override public int minEndorsements() { return 2; }
            }; }
            @Override public TemporalConfig temporal() { return new TemporalConfig() {
                @Override public Duration clusterWindow() { return Duration.ofSeconds(60); }
                @Override public int minClusterSize() { return 3; }
            }; }
            @Override public InsularGroupConfig insularGroup() { return new InsularGroupConfig() {
                @Override public int minGroupSize() { return 3; }
                @Override public int minCoAttestations() { return 2; }
                @Override public double insularityThreshold() { return 0.8; }
            }; }
        };
    }


    private static class TestCoordinationResultStore implements CoordinationResultStore {
        private final java.util.concurrent.ConcurrentHashMap<String, CoordinationAnalysisResult> store =
                new java.util.concurrent.ConcurrentHashMap<>();

        @Override
        public void store(String tenancyId, CoordinationAnalysisResult result) {
            store.put(tenancyId, result);
        }

        @Override
        public CoordinationAnalysisResult latest(String tenancyId) {
            if (tenancyId != null) {return store.get(tenancyId);}
            return store.values().stream()
                        .max(java.util.Comparator.comparing(CoordinationAnalysisResult::analysedAt))
                        .orElse(null);
        }

        @Override
        public boolean isFlaggedAsCoordinated(String attestorId, String tenancyId) {
            if (tenancyId != null) {
                var result = store.get(tenancyId);
                return result != null && result.flaggedAttestorIds().contains(attestorId);
            }
            return store.values().stream()
                        .anyMatch(r -> r.flaggedAttestorIds().contains(attestorId));
        }
    }

    private static class PassthroughPolicy implements AttestorCredibilityPolicy {
        @Override
        public CredibilityAssessment assess(String attestorId) {
            return CredibilityAssessment.NEUTRAL;
        }

        @Override
        public Map<String, CredibilityAssessment> assessBatch(Set<String> attestorIds) {
            Map<String, CredibilityAssessment> result = new LinkedHashMap<>();
            for (String id : attestorIds) {
                result.put(id, CredibilityAssessment.NEUTRAL);
            }
            return result;
        }
    }
}
