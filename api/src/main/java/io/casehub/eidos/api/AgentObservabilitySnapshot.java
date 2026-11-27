package io.casehub.eidos.api;

import java.util.Map;
import java.util.Objects;

public record AgentObservabilitySnapshot(
        long independenceComputationCount,
        long independenceCapActivations,
        double avgSameUnitShare,
        long diversityComputationCount,
        Map<EvidenceDiversityLevel, Long> diversityDistribution) {

    public static final AgentObservabilitySnapshot EMPTY =
            new AgentObservabilitySnapshot(0, 0, 0.0, 0, Map.of());

    public AgentObservabilitySnapshot {
        Objects.requireNonNull(diversityDistribution, "diversityDistribution must not be null");
        if (independenceComputationCount < 0) throw new IllegalArgumentException("independenceComputationCount must be >= 0");
        if (independenceCapActivations < 0) throw new IllegalArgumentException("independenceCapActivations must be >= 0");
        if (diversityComputationCount < 0) throw new IllegalArgumentException("diversityComputationCount must be >= 0");
        if (Double.isNaN(avgSameUnitShare)) throw new IllegalArgumentException("avgSameUnitShare must not be NaN");
        diversityDistribution = Map.copyOf(diversityDistribution);
    }
}
