package io.casehub.eidos.api;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

public sealed interface CoordinationEvidence {

    record RingEvidence(List<String> ringPath, long minEdgeCount)
            implements CoordinationEvidence {
        public RingEvidence {
            if (ringPath == null || ringPath.size() < 3) {
                throw new IllegalArgumentException("Ring path must have at least 3 nodes");
            }
            if (minEdgeCount < 1) {
                throw new IllegalArgumentException("minEdgeCount must be positive");
            }
        }
    }

    record TemporalClusterEvidence(UUID ledgerEntryId, int clusterSize, Duration span)
            implements CoordinationEvidence {
        public TemporalClusterEvidence {
            if (ledgerEntryId == null) {
                throw new IllegalArgumentException("ledgerEntryId must not be null");
            }
            if (clusterSize < 2) {
                throw new IllegalArgumentException("clusterSize must be at least 2");
            }
            if (span == null || span.isNegative()) {
                throw new IllegalArgumentException("span must be non-negative");
            }
        }
    }

    record InsularGroupEvidence(double insularity, int groupSize,
                                long internalAttestations, long totalAttestations)
            implements CoordinationEvidence {
        public InsularGroupEvidence {
            if (Double.isNaN(insularity) || insularity < 0.0 || insularity > 1.0) {
                throw new IllegalArgumentException("insularity must be in [0.0, 1.0]");
            }
            if (groupSize < 2) {
                throw new IllegalArgumentException("groupSize must be at least 2");
            }
        }
    }
}
