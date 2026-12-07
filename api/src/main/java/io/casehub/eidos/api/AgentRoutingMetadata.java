package io.casehub.eidos.api;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public record AgentRoutingMetadata(
    Double epistemicScore,
    MatchDegree interactionTypeMatch,
    Map<DispositionAxis, MatchDegree> dispositionMatches
) {
    public AgentRoutingMetadata {
        dispositionMatches = dispositionMatches == null
            ? Map.of()
            : Collections.unmodifiableMap(new LinkedHashMap<>(dispositionMatches));
    }
}
