package io.casehub.eidos.api;

import java.util.List;
import java.util.Objects;

public record CrossUnitEvidenceAssessment(
        int sameUnitCount,
        int crossUnitCount,
        int unknownCount,
        int distinctUnitCount,
        double meanOrgDistance,
        int maxOrgDistance,
        EvidenceDiversityLevel level,
        List<String> warnings
) {
    public static final CrossUnitEvidenceAssessment UNKNOWN =
            new CrossUnitEvidenceAssessment(0, 0, 0, 0, 0.0, 0,
                    EvidenceDiversityLevel.UNKNOWN, List.of());

    public CrossUnitEvidenceAssessment {
        Objects.requireNonNull(level, "level must not be null");
        Objects.requireNonNull(warnings, "warnings must not be null");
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
        warnings = List.copyOf(warnings);
    }
}
