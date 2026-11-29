package io.casehub.eidos.api;

public interface CoordinationResultStore {

    void store(String tenancyId, CoordinationAnalysisResult result);

    CoordinationAnalysisResult latest(String tenancyId);

    boolean isFlaggedAsCoordinated(String attestorId, String tenancyId);
}
