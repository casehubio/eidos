package io.casehub.eidos.api;

public interface TrustObservabilityCollector {

    void record(TrustObservabilitySignal signal);

    TrustObservabilitySnapshot snapshot(String tenancyId);

    AgentObservabilitySnapshot snapshot(String tenancyId, String agentId);
}
