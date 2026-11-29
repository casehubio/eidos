package io.casehub.eidos.core.trust;

import io.casehub.eidos.api.CoordinationAnalysisResult;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class NoOpCoordinationResultStoreTest {

    private final NoOpCoordinationResultStore store = new NoOpCoordinationResultStore();

    @Test
    void storeDoesNothing() {
        var result = new CoordinationAnalysisResult(
                Instant.now(), "t1", Set.of("a1"), List.of());
        assertDoesNotThrow(() -> store.store("t1", result));
    }

    @Test
    void latestReturnsNull() {
        assertNull(store.latest("t1"));
        assertNull(store.latest(null));
    }

    @Test
    void isFlaggedReturnsFalse() {
        assertFalse(store.isFlaggedAsCoordinated("a1", "t1"));
        assertFalse(store.isFlaggedAsCoordinated("a1", null));
    }
}
