package io.casehub.eidos.core.trust;

import io.casehub.eidos.api.CoordinationAnalysisResult;
import io.casehub.eidos.api.CoordinationResultStore;

public class NoOpCoordinationResultStore implements CoordinationResultStore {

    @Override
    public void store(String tenancyId, CoordinationAnalysisResult result) {
    }

    @Override
    public CoordinationAnalysisResult latest(String tenancyId) {
        return null;
    }

    @Override
    public boolean isFlaggedAsCoordinated(String attestorId, String tenancyId) {
        return false;
    }
}
