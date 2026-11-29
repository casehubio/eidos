package io.casehub.eidos.memory;

import io.casehub.eidos.api.CoordinationAnalysisResult;
import io.casehub.eidos.api.CoordinationEvidence;
import io.casehub.eidos.api.CoordinationFinding;
import io.casehub.eidos.api.CoordinationPattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class InMemoryCoordinationResultStoreTest {

    private InMemoryCoordinationResultStore store;

    @BeforeEach
    void setUp() {
        store = new InMemoryCoordinationResultStore();
    }

    @Test
    void latestReturnsNullWhenEmpty() {
        assertNull(store.latest("t1"));
    }

    @Test
    void storeAndRetrieve() {
        var result = result("t1", Set.of("A", "B"), Instant.now());
        store.store("t1", result);
        assertEquals(result, store.latest("t1"));
    }

    @Test
    void latestReplacesOlder() {
        var older = result("t1", Set.of("A"), Instant.now().minusSeconds(60));
        var newer = result("t1", Set.of("B"), Instant.now());
        store.store("t1", older);
        store.store("t1", newer);
        assertEquals(newer, store.latest("t1"));
    }

    @Test
    void isFlaggedReturnsTrueForFlaggedAttestor() {
        store.store("t1", result("t1", Set.of("A", "B"), Instant.now()));
        assertTrue(store.isFlaggedAsCoordinated("A", "t1"));
        assertTrue(store.isFlaggedAsCoordinated("B", "t1"));
        assertFalse(store.isFlaggedAsCoordinated("C", "t1"));
    }

    @Test
    void nullTenancyAggregatesAcrossAll() {
        store.store("t1", result("t1", Set.of("A"), Instant.now()));
        store.store("t2", result("t2", Set.of("B"), Instant.now()));
        assertTrue(store.isFlaggedAsCoordinated("A", null));
        assertTrue(store.isFlaggedAsCoordinated("B", null));
        assertFalse(store.isFlaggedAsCoordinated("C", null));
    }

    @Test
    void latestWithNullTenancyReturnsMostRecent() {
        Instant earlier = Instant.now().minusSeconds(60);
        Instant later = Instant.now();
        store.store("t1", result("t1", Set.of("A"), earlier));
        store.store("t2", result("t2", Set.of("B"), later));
        var latest = store.latest(null);
        assertNotNull(latest);
        assertEquals(later, latest.analysedAt());
    }

    @Test
    void separateTenanciesDontInterfere() {
        store.store("t1", result("t1", Set.of("A"), Instant.now()));
        assertFalse(store.isFlaggedAsCoordinated("A", "t2"));
    }

    private static CoordinationAnalysisResult result(String tenancyId,
                                                     Set<String> flagged, Instant at) {
        List<CoordinationFinding> findings = flagged.size() >= 2 ? List.of(
                new CoordinationFinding(CoordinationPattern.INSULAR_GROUP, flagged,
                                        new CoordinationEvidence.InsularGroupEvidence(
                                                0.9, flagged.size(), 10, 11))) : List.of();
        return new CoordinationAnalysisResult(at, tenancyId, flagged, findings);
    }
}
