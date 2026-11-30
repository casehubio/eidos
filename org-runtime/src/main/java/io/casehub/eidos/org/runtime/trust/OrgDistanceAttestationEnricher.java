package io.casehub.eidos.org.runtime.trust;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.casehub.eidos.api.OrgAwareDispatch;
import io.casehub.eidos.org.api.OrgRegistry;
import io.casehub.eidos.org.api.OrganizationalUnit;
import io.casehub.ledger.api.model.LedgerAttestation;
import io.casehub.ledger.api.model.LedgerEntry;
import io.casehub.ledger.api.spi.LedgerAttestationEnricher;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@ApplicationScoped
public class OrgDistanceAttestationEnricher implements LedgerAttestationEnricher {

    private static final Logger LOG = Logger.getLogger(OrgDistanceAttestationEnricher.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final OrgAwareDispatch orgAwareDispatch;
    private final Instance<OrgRegistry> orgRegistryInstance;

    @Inject
    public OrgDistanceAttestationEnricher(OrgAwareDispatch orgAwareDispatch,
                                           Instance<OrgRegistry> orgRegistryInstance) {
        this.orgAwareDispatch = orgAwareDispatch;
        this.orgRegistryInstance = orgRegistryInstance;
    }

    @Override
    public void enrich(LedgerAttestation attestation, LedgerEntry entry) {
        int distance = orgAwareDispatch.orgDistance(
                attestation.attestorId, entry.actorId, entry.tenancyId);

        if (distance < 0) {
            return;
        }

        try {
            Map<String, Object> snapshot = attestation.relevanceSnapshot != null
                    ? MAPPER.readValue(attestation.relevanceSnapshot, MAP_TYPE)
                    : new LinkedHashMap<>();
            snapshot.put(SnapshotExtractionUtil.SNAPSHOT_KEY, distance);

            if (orgRegistryInstance.isResolvable()) {
                List<String> unitIds = orgRegistryInstance.get()
                        .unitsFor(attestation.attestorId, entry.tenancyId).stream()
                        .map(OrganizationalUnit::unitId)
                        .toList();
                if (!unitIds.isEmpty()) {
                    snapshot.put(SnapshotExtractionUtil.ATTESTOR_UNIT_IDS_KEY, unitIds);
                }
            }

            attestation.relevanceSnapshot = MAPPER.writeValueAsString(snapshot);
        } catch (JsonProcessingException e) {
            LOG.warnf("Failed to write org-distance to relevance snapshot: %s", e.getMessage());
        }
    }

    @Override
    public String name() {
        return "org-distance";
    }
}
