package io.casehub.eidos.runtime.trust;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.casehub.ledger.api.model.LedgerAttestation;
import io.casehub.ledger.api.model.LedgerEntry;
import io.casehub.ledger.api.spi.LedgerAttestationEnricher;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.LinkedHashMap;
import java.util.Map;

@ApplicationScoped
public class ActorTypeAttestationEnricher implements LedgerAttestationEnricher {

    static final String ATTESTOR_TYPE_KEY = "attestor-type";

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    @Override
    public void enrich(LedgerAttestation attestation, LedgerEntry entry) {
        if (attestation.attestorType == null) {
            return;
        }

        try {
            Map<String, Object> snapshot = attestation.relevanceSnapshot != null
                    ? MAPPER.readValue(attestation.relevanceSnapshot, MAP_TYPE)
                    : new LinkedHashMap<>();
            snapshot.put(ATTESTOR_TYPE_KEY, attestation.attestorType.name());
            attestation.relevanceSnapshot = MAPPER.writeValueAsString(snapshot);
        } catch (JsonProcessingException e) {
            // non-fatal
        }
    }

    @Override
    public String name() {
        return "actor-type";
    }
}
