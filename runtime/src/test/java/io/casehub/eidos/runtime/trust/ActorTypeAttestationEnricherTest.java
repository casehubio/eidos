package io.casehub.eidos.runtime.trust;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.casehub.ledger.api.model.LedgerAttestation;
import io.casehub.ledger.api.model.LedgerEntry;
import io.casehub.platform.api.identity.ActorType;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ActorTypeAttestationEnricherTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final ActorTypeAttestationEnricher enricher = new ActorTypeAttestationEnricher();

    @Test
    void writes_actor_type_to_empty_snapshot() throws Exception {
        var attestation = new LedgerAttestation();
        attestation.attestorType = ActorType.AGENT;
        var entry = new LedgerEntry() {};

        enricher.enrich(attestation, entry);

        var snapshot = MAPPER.readValue(attestation.relevanceSnapshot, MAP_TYPE);
        assertThat(snapshot.get("attestor-type")).isEqualTo("AGENT");
    }

    @Test
    void writes_actor_type_preserving_existing_snapshot() throws Exception {
        var attestation = new LedgerAttestation();
        attestation.attestorType = ActorType.HUMAN;
        attestation.relevanceSnapshot = "{\"org-distance\":3}";
        var entry = new LedgerEntry() {};

        enricher.enrich(attestation, entry);

        var snapshot = MAPPER.readValue(attestation.relevanceSnapshot, MAP_TYPE);
        assertThat(snapshot.get("attestor-type")).isEqualTo("HUMAN");
        assertThat(snapshot.get("org-distance")).isEqualTo(3);
    }

    @Test
    void skips_when_attestor_type_null() {
        var attestation = new LedgerAttestation();
        attestation.attestorType = null;
        attestation.relevanceSnapshot = "{\"org-distance\":3}";
        var entry = new LedgerEntry() {};

        enricher.enrich(attestation, entry);

        assertThat(attestation.relevanceSnapshot).isEqualTo("{\"org-distance\":3}");
    }

    @Test
    void writes_system_type() throws Exception {
        var attestation = new LedgerAttestation();
        attestation.attestorType = ActorType.SYSTEM;
        var entry = new LedgerEntry() {};

        enricher.enrich(attestation, entry);

        var snapshot = MAPPER.readValue(attestation.relevanceSnapshot, MAP_TYPE);
        assertThat(snapshot.get("attestor-type")).isEqualTo("SYSTEM");
    }

    @Test
    void name_returns_actor_type() {
        assertThat(enricher.name()).isEqualTo("actor-type");
    }
}
