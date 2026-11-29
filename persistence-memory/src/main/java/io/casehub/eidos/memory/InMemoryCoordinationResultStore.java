package io.casehub.eidos.memory;

import io.casehub.eidos.api.CoordinationAnalysisResult;
import io.casehub.eidos.api.CoordinationResultStore;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import java.util.Comparator;
import java.util.concurrent.ConcurrentHashMap;

@Alternative
@Priority(1)
@ApplicationScoped
public class InMemoryCoordinationResultStore implements CoordinationResultStore {

    private final ConcurrentHashMap<String, CoordinationAnalysisResult> store =
            new ConcurrentHashMap<>();

    @Override
    public void store(String tenancyId, CoordinationAnalysisResult result) {
        store.put(tenancyId, result);
    }

    @Override
    public CoordinationAnalysisResult latest(String tenancyId) {
        if (tenancyId != null) {
            return store.get(tenancyId);
        }
        return store.values().stream()
                .max(Comparator.comparing(CoordinationAnalysisResult::analysedAt))
                .orElse(null);
    }

    @Override
    public boolean isFlaggedAsCoordinated(String attestorId, String tenancyId) {
        if (tenancyId != null) {
            var result = store.get(tenancyId);
            return result != null && result.flaggedAttestorIds().contains(attestorId);
        }
        return store.values().stream()
                .anyMatch(r -> r.flaggedAttestorIds().contains(attestorId));
    }
}
