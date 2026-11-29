package io.casehub.eidos.api;

import java.util.Set;

public record CoordinationFinding(
        CoordinationPattern pattern,
        Set<String> participantIds,
        CoordinationEvidence evidence) {

    public CoordinationFinding {
        if (pattern == null) {
            throw new IllegalArgumentException("pattern must not be null");
        }
        if (participantIds == null || participantIds.size() < 2) {
            throw new IllegalArgumentException("participantIds must have at least 2 members");
        }
        if (evidence == null) {
            throw new IllegalArgumentException("evidence must not be null");
        }
    }
}
