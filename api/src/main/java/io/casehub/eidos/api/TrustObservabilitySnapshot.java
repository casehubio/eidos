package io.casehub.eidos.api;

import java.util.Map;
import java.util.Objects;

public record TrustObservabilitySnapshot(
        long independenceComputationCount,
        long independenceCapActivations,
        double avgSameUnitShare,
        long diversityComputationCount,
        Map<EvidenceDiversityLevel, Long> diversityDistribution,
        Map<String, AgentObservabilitySnapshot> perAgent) {

    public static final TrustObservabilitySnapshot EMPTY =
            new TrustObservabilitySnapshot(0, 0, 0.0, 0, Map.of(), Map.of());

    public TrustObservabilitySnapshot {
        Objects.requireNonNull(diversityDistribution, "diversityDistribution must not be null");
        Objects.requireNonNull(perAgent, "perAgent must not be null");
        if (independenceComputationCount < 0) throw new IllegalArgumentException("independenceComputationCount must be >= 0");
        if (independenceCapActivations < 0) throw new IllegalArgumentException("independenceCapActivations must be >= 0");
        if (diversityComputationCount < 0) throw new IllegalArgumentException("diversityComputationCount must be >= 0");
        if (Double.isNaN(avgSameUnitShare)) throw new IllegalArgumentException("avgSameUnitShare must not be NaN");
        diversityDistribution = Map.copyOf(diversityDistribution);
        perAgent = Map.copyOf(perAgent);
    }
}
