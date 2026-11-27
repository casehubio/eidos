package io.casehub.eidos.core.trust;

import io.casehub.eidos.api.AgentObservabilitySnapshot;
import io.casehub.eidos.api.TrustObservabilityCollector;
import io.casehub.eidos.api.TrustObservabilitySignal;
import io.casehub.eidos.api.TrustObservabilitySnapshot;

public class NoOpTrustObservabilityCollector implements TrustObservabilityCollector {

    @Override
    public void record(TrustObservabilitySignal signal) {
    }

    @Override
    public TrustObservabilitySnapshot snapshot(String tenancyId) {
        return TrustObservabilitySnapshot.EMPTY;
    }

    @Override
    public AgentObservabilitySnapshot snapshot(String tenancyId, String agentId) {
        return AgentObservabilitySnapshot.EMPTY;
    }
}
