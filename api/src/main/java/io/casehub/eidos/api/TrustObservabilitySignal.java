package io.casehub.eidos.api;

import java.time.Instant;
import java.util.Objects;

public sealed interface TrustObservabilitySignal {

    String tenancyId();

    String scoredAgentId();

    Instant occurredAt();

    record IndependenceSignal(String tenancyId, String scoredAgentId,
            String capabilityTag, String trustDimension, Instant occurredAt,
            int sameUnitCount, int crossUnitCount, double sameUnitShare,
            boolean capActivated, double appliedWeight)
            implements TrustObservabilitySignal {

        public IndependenceSignal {
            Objects.requireNonNull(tenancyId, "tenancyId must not be null");
            Objects.requireNonNull(scoredAgentId, "scoredAgentId must not be null");
            Objects.requireNonNull(occurredAt, "occurredAt must not be null");
            if (sameUnitCount < 0) throw new IllegalArgumentException("sameUnitCount must be >= 0");
            if (crossUnitCount < 0) throw new IllegalArgumentException("crossUnitCount must be >= 0");
            if (Double.isNaN(sameUnitShare) || sameUnitShare < 0.0 || sameUnitShare > 1.0) {
                throw new IllegalArgumentException("sameUnitShare must be in [0.0, 1.0], got: " + sameUnitShare);
            }
            if (Double.isNaN(appliedWeight) || appliedWeight < 0.0 || appliedWeight > 1.0) {
                throw new IllegalArgumentException("appliedWeight must be in [0.0, 1.0], got: " + appliedWeight);
            }
        }
    }

    record DiversitySignal(String tenancyId, String scoredAgentId,
            Instant occurredAt, EvidenceDiversityAssessment assessment)
            implements TrustObservabilitySignal {

        public DiversitySignal {
            Objects.requireNonNull(tenancyId, "tenancyId must not be null");
            Objects.requireNonNull(scoredAgentId, "scoredAgentId must not be null");
            Objects.requireNonNull(occurredAt, "occurredAt must not be null");
            Objects.requireNonNull(assessment, "assessment must not be null");
        }
    }
}
