package io.casehub.eidos.api;

import io.casehub.platform.api.identity.ActorType;

import java.util.List;
import java.util.Map;
import java.util.Objects;

public record EvidenceDiversityAssessment(
        int sameUnitCount,
        int crossUnitCount,
        int unknownCount,
        int distinctUnitCount,
        double meanOrgDistance,
        int maxOrgDistance,
        Map<ActorType, Integer> actorTypeCounts,
        EvidenceDiversityLevel unitDiversityLevel,
        List<String> warnings
) {
    public static final EvidenceDiversityAssessment UNKNOWN =
            new EvidenceDiversityAssessment(0, 0, 0, 0, 0.0, 0,
                                            Map.of(), EvidenceDiversityLevel.UNKNOWN, List.of());

    public EvidenceDiversityAssessment {
        Objects.requireNonNull(unitDiversityLevel, "level must not be null");
        Objects.requireNonNull(warnings, "warnings must not be null");
        Objects.requireNonNull(actorTypeCounts, "actorTypeCounts must not be null");
        for (var entry : actorTypeCounts.entrySet()) {
            if (entry.getValue() <= 0) {
                throw new IllegalArgumentException(
                        "actorTypeCounts values must be positive, got " + entry.getValue()
                        + " for " + entry.getKey());
            }
        }
        if (sameUnitCount < 0 || crossUnitCount < 0 || unknownCount < 0) {
            throw new IllegalArgumentException("Counts must be non-negative");
        }
        if (distinctUnitCount < 0) {
            throw new IllegalArgumentException("distinctUnitCount must be non-negative");
        }
        if (meanOrgDistance < 0.0) {
            throw new IllegalArgumentException("meanOrgDistance must be non-negative");
        }
        if (maxOrgDistance < 0) {
            throw new IllegalArgumentException("maxOrgDistance must be non-negative");
        }
        actorTypeCounts = Map.copyOf(actorTypeCounts);
        warnings        = List.copyOf(warnings);
    }

    public double actorTypeEvenness() {
        int s = actorTypeCounts.size();
        if (s <= 1) {return 0.0;}
        int total = 0;
        for (int c : actorTypeCounts.values()) {total += c;}
        if (total == 0) {return 0.0;}
        double invS = 1.0 / s;
        double o    = 0.0;
        for (int c : actorTypeCounts.values()) {
            o += Math.min((double) c / total, invS);
        }
        return (o - invS) / (1.0 - invS);
    }
}
