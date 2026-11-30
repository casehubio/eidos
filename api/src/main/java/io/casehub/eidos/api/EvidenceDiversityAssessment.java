package io.casehub.eidos.api;

import io.casehub.platform.api.identity.ActorType;

import java.util.List;
import java.util.Objects;
import java.util.Set;

public record EvidenceDiversityAssessment(
        int sameUnitCount,
        int crossUnitCount,
        int unknownCount,
        int distinctUnitCount,
        double meanOrgDistance,
        int maxOrgDistance,
        Set<ActorType> actorTypes,
        EvidenceDiversityLevel unitDiversityLevel,
        List<String> warnings
) {
    public static final EvidenceDiversityAssessment UNKNOWN =
            new EvidenceDiversityAssessment(0, 0, 0, 0, 0.0, 0,
                                            Set.of(), EvidenceDiversityLevel.UNKNOWN, List.of());

    public EvidenceDiversityAssessment {
        Objects.requireNonNull(unitDiversityLevel, "level must not be null");
        Objects.requireNonNull(warnings, "warnings must not be null");
        Objects.requireNonNull(actorTypes, "actorTypes must not be null");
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
        actorTypes = Set.copyOf(actorTypes);
        warnings = List.copyOf(warnings);
    }
}
