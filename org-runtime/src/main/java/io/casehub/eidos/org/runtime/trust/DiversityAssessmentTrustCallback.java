package io.casehub.eidos.org.runtime.trust;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.casehub.eidos.api.EvidenceDiversityAssessment;
import io.casehub.eidos.api.CrossUnitEvidenceAssessor;
import io.casehub.eidos.api.DiversityAssessmentSource;
import io.casehub.ledger.api.model.LedgerAttestation;
import io.casehub.ledger.api.model.LedgerEntry;
import io.casehub.ledger.api.spi.TrustComputationCallback;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

@ApplicationScoped
public class DiversityAssessmentTrustCallback implements TrustComputationCallback {

    private static final Logger LOG =
            Logger.getLogger(DiversityAssessmentTrustCallback.class.getName());
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final CrossUnitEvidenceAssessor assessor;
    private final DiversityAssessmentSource source;

    public DiversityAssessmentTrustCallback(CrossUnitEvidenceAssessor assessor,
                                            DiversityAssessmentSource source) {
        this.assessor = assessor;
        this.source = source;
    }

    @Override
    public void afterActorComputation(String actorId,
                                      List<LedgerEntry> decisions,
                                      Map<UUID, List<LedgerAttestation>> attestationsByEntry) {
        if (decisions.isEmpty() || attestationsByEntry.isEmpty()) {
            return;
        }

        String tenancyId = decisions.getFirst().tenancyId;

        List<Map<String, Object>> snapshots = new ArrayList<>();
        for (List<LedgerAttestation> attestations : attestationsByEntry.values()) {
            for (LedgerAttestation attestation : attestations) {
                if (attestation.relevanceSnapshot == null
                        || attestation.relevanceSnapshot.isBlank()) {
                    continue;
                }
                try {
                    Map<String, Object> snapshot =
                            MAPPER.readValue(attestation.relevanceSnapshot, MAP_TYPE);
                    snapshots.add(snapshot);
                } catch (Exception e) {
                    LOG.log(Level.FINE, "Failed to parse relevanceSnapshot for attestation "
                            + attestation.id, e);
                }
            }
        }

        if (snapshots.isEmpty()) {
            return;
        }

        EvidenceDiversityAssessment assessment = assessor.assess(tenancyId, actorId, snapshots);
        source.record(tenancyId, actorId, assessment);
    }
}
