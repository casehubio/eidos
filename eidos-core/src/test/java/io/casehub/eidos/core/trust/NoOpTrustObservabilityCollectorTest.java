package io.casehub.eidos.core.trust;

import io.casehub.eidos.api.AgentObservabilitySnapshot;
import io.casehub.eidos.api.TrustObservabilitySignal;
import io.casehub.eidos.api.TrustObservabilitySnapshot;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class NoOpTrustObservabilityCollectorTest {

    private final NoOpTrustObservabilityCollector collector = new NoOpTrustObservabilityCollector();

    @Test
    void recordDoesNotThrow() {
        var signal = new TrustObservabilitySignal.IndependenceSignal(
                "t", "a", "cap", "dim", Instant.now(), 1, 1, 0.5, false, 1.0);
        assertDoesNotThrow(() -> collector.record(signal));
    }

    @Test
    void tenancySnapshotReturnsEmpty() {
        assertEquals(TrustObservabilitySnapshot.EMPTY, collector.snapshot("tenant-1"));
    }

    @Test
    void agentSnapshotReturnsEmpty() {
        assertEquals(AgentObservabilitySnapshot.EMPTY, collector.snapshot("tenant-1", "agent-1"));
    }
}
