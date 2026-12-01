package io.casehub.eidos.org.runtime.trust;

import io.casehub.eidos.api.AgentObservabilitySnapshot;
import io.casehub.eidos.api.EvidenceDiversityLevel;
import io.casehub.eidos.api.TrustObservabilityCollector;
import io.casehub.eidos.api.TrustObservabilitySignal;
import io.casehub.eidos.api.TrustObservabilitySnapshot;
import io.casehub.platform.api.identity.ActorType;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DefaultEvidenceDiversityAssessorTest {

    private static final TrustObservabilityCollector NOOP = new TrustObservabilityCollector() {
        @Override public void record(TrustObservabilitySignal signal) {}
        @Override public TrustObservabilitySnapshot snapshot(String t) { return TrustObservabilitySnapshot.EMPTY; }
        @Override public AgentObservabilitySnapshot snapshot(String t, String a) { return AgentObservabilitySnapshot.EMPTY; }
    };

    private final DefaultEvidenceDiversityAssessor assessor =
            new DefaultEvidenceDiversityAssessor(2, NOOP);

    @Test
    void null_snapshots_returns_unknown() {
        var result = assessor.assess("t1", "a1", null);
        assertThat(result.unitDiversityLevel()).isEqualTo(EvidenceDiversityLevel.UNKNOWN);
    }

    @Test
    void empty_snapshots_returns_unknown() {
        var result = assessor.assess("t1", "a1", List.of());
        assertThat(result.unitDiversityLevel()).isEqualTo(EvidenceDiversityLevel.UNKNOWN);
    }

    @Test
    void all_same_unit_returns_homogeneous() {
        var snapshots = List.of(
                Map.<String, Object>of("org-distance", 1),
                Map.<String, Object>of("org-distance", 1),
                Map.<String, Object>of("org-distance", 1));
        var result = assessor.assess("t1", "a1", snapshots);
        assertThat(result.unitDiversityLevel()).isEqualTo(EvidenceDiversityLevel.HOMOGENEOUS);
        assertThat(result.sameUnitCount()).isEqualTo(3);
        assertThat(result.crossUnitCount()).isEqualTo(0);
        assertThat(result.warnings()).hasSize(1);
    }

    @Test
    void cross_unit_at_threshold_returns_diverse() {
        var snapshots = List.of(
                Map.<String, Object>of("org-distance", 1),
                Map.<String, Object>of("org-distance", 2),
                Map.<String, Object>of("org-distance", 3));
        var result = assessor.assess("t1", "a1", snapshots);
        assertThat(result.unitDiversityLevel()).isEqualTo(EvidenceDiversityLevel.DIVERSE);
        assertThat(result.sameUnitCount()).isEqualTo(1);
        assertThat(result.crossUnitCount()).isEqualTo(2);
        assertThat(result.warnings()).isEmpty();
    }

    @Test
    void cross_unit_below_threshold_returns_homogeneous() {
        var snapshots = List.of(
                Map.<String, Object>of("org-distance", 1),
                Map.<String, Object>of("org-distance", 1),
                Map.<String, Object>of("org-distance", 2));
        var result = assessor.assess("t1", "a1", snapshots);
        assertThat(result.unitDiversityLevel()).isEqualTo(EvidenceDiversityLevel.HOMOGENEOUS);
        assertThat(result.crossUnitCount()).isEqualTo(1);
    }

    @Test
    void all_unknown_snapshots_returns_unknown() {
        var snapshots = List.of(
                Map.<String, Object>of("other-key", "value"),
                Map.<String, Object>of("other-key", "value"));
        var result = assessor.assess("t1", "a1", snapshots);
        assertThat(result.unitDiversityLevel()).isEqualTo(EvidenceDiversityLevel.UNKNOWN);
        assertThat(result.unknownCount()).isEqualTo(2);
    }

    @Test
    void mixed_known_and_unknown_uses_known_counts() {
        var snapshots = List.of(
                Map.<String, Object>of("org-distance", 1),
                Map.<String, Object>of("org-distance", 2),
                Map.<String, Object>of("org-distance", 3),
                Map.<String, Object>of("other-key", "value"));
        var result = assessor.assess("t1", "a1", snapshots);
        assertThat(result.unitDiversityLevel()).isEqualTo(EvidenceDiversityLevel.DIVERSE);
        assertThat(result.unknownCount()).isEqualTo(1);
        assertThat(result.crossUnitCount()).isEqualTo(2);
    }

    @Test
    void null_entries_in_list_treated_as_unknown() {
        List<Map<String, Object>> snapshots = new ArrayList<>();
        snapshots.add(Map.of("org-distance", 1));
        snapshots.add(null);
        snapshots.add(Map.of("org-distance", 2));
        snapshots.add(Map.of("org-distance", 3));
        var result = assessor.assess("t1", "a1", snapshots);
        assertThat(result.unitDiversityLevel()).isEqualTo(EvidenceDiversityLevel.DIVERSE);
        assertThat(result.unknownCount()).isEqualTo(1);
    }

    @Test
    void threshold_one_makes_single_cross_unit_sufficient() {
        var assessor1 = new DefaultEvidenceDiversityAssessor(1, NOOP);
        var snapshots = List.of(
                Map.<String, Object>of("org-distance", 1),
                Map.<String, Object>of("org-distance", 2));
        var result = assessor1.assess("t1", "a1", snapshots);
        assertThat(result.unitDiversityLevel()).isEqualTo(EvidenceDiversityLevel.DIVERSE);
    }

    @Test
    void invalid_threshold_rejected() {
        assertThatThrownBy(() -> new DefaultEvidenceDiversityAssessor(0, NOOP))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DefaultEvidenceDiversityAssessor(-1, NOOP))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void homogeneous_warning_includes_counts_and_threshold() {
        var snapshots = List.of(
                Map.<String, Object>of("org-distance", 1),
                Map.<String, Object>of("org-distance", 1));
        var result = assessor.assess("t1", "a1", snapshots);
        assertThat(result.warnings().get(0))
                .contains("cross-unit: 0/2")
                .contains("threshold: 2");
    }

    @Test
    void all_cross_unit_returns_diverse() {
        var snapshots = List.of(
                Map.<String, Object>of("org-distance", 2),
                Map.<String, Object>of("org-distance", 3));
        var result = assessor.assess("t1", "a1", snapshots);
        assertThat(result.unitDiversityLevel()).isEqualTo(EvidenceDiversityLevel.DIVERSE);
        assertThat(result.sameUnitCount()).isEqualTo(0);
    }

    @Test
    void assessRecordsDiversitySignal() {
        var signals = new java.util.ArrayList<TrustObservabilitySignal>();
        TrustObservabilityCollector collector = new TrustObservabilityCollector() {
            @Override
            public void record(TrustObservabilitySignal signal)            {signals.add(signal);}

            @Override
            public TrustObservabilitySnapshot snapshot(String t)           {return TrustObservabilitySnapshot.EMPTY;}

            @Override
            public AgentObservabilitySnapshot snapshot(String t, String a) {return AgentObservabilitySnapshot.EMPTY;}
        };
        var a = new DefaultEvidenceDiversityAssessor(2, collector);
        var snapshots = List.of(
                Map.<String, Object>of("org-distance", 1),
                Map.<String, Object>of("org-distance", 2),
                Map.<String, Object>of("org-distance", 3));
        a.assess("tenant-1", "agent-1", snapshots);
        assertThat(signals).hasSize(1);
        var signal = (TrustObservabilitySignal.DiversitySignal) signals.getFirst();
        assertThat(signal.tenancyId()).isEqualTo("tenant-1");
        assertThat(signal.scoredAgentId()).isEqualTo("agent-1");
        assertThat(signal.assessment().unitDiversityLevel()).isEqualTo(EvidenceDiversityLevel.DIVERSE);
    }

    @Test
    void enriched_snapshots_compute_distinct_units() {
        var snapshots = List.of(
                Map.<String, Object>of("org-distance", 1,
                                       "attestor-unit-ids", List.of("eng")),
                Map.<String, Object>of("org-distance", 1,
                                       "attestor-unit-ids", List.of("eng")),
                Map.<String, Object>of("org-distance", 2,
                                       "attestor-unit-ids", List.of("sales")),
                Map.<String, Object>of("org-distance", 3,
                                       "attestor-unit-ids", List.of("ops")));
        var result = assessor.assess("t1", "a1", snapshots);
        assertThat(result.distinctUnitCount()).isEqualTo(3);
        assertThat(result.meanOrgDistance()).isCloseTo(1.75, org.assertj.core.data.Offset.offset(0.01));
        assertThat(result.maxOrgDistance()).isEqualTo(3);
    }

    @Test
    void unenriched_snapshots_give_zero_distinct_units() {
        var snapshots = List.of(
                Map.<String, Object>of("org-distance", 1),
                Map.<String, Object>of("org-distance", 2));
        var result = assessor.assess("t1", "a1", snapshots);
        assertThat(result.distinctUnitCount()).isEqualTo(0);
        assertThat(result.meanOrgDistance()).isCloseTo(1.5, org.assertj.core.data.Offset.offset(0.01));
        assertThat(result.maxOrgDistance()).isEqualTo(2);
    }

    @Test
    void mixed_enriched_and_unenriched_counts_only_enriched_units() {
        var snapshots = List.of(
                Map.<String, Object>of("org-distance", 1,
                                       "attestor-unit-ids", List.of("eng")),
                Map.<String, Object>of("org-distance", 2));
        var result = assessor.assess("t1", "a1", snapshots);
        assertThat(result.distinctUnitCount()).isEqualTo(1);
    }

    @Test
    void multi_unit_attestor_all_units_counted() {
        var snapshots = List.of(
                Map.<String, Object>of("org-distance", 1,
                                       "attestor-unit-ids", List.of("eng", "sales")),
                Map.<String, Object>of("org-distance", 2,
                                       "attestor-unit-ids", List.of("sales", "ops")));
        var result = assessor.assess("t1", "a1", snapshots);
        assertThat(result.distinctUnitCount()).isEqualTo(3);
    }

    @Test
    void assess_counts_distinct_actor_types() {
        var snapshots = List.of(
                Map.<String, Object>of("org-distance", 2,
                        "attestor-unit-ids", List.of("eng"),
                        "attestor-type", "AGENT"),
                Map.<String, Object>of("org-distance", 3,
                        "attestor-unit-ids", List.of("sales"),
                        "attestor-type", "HUMAN"),
                Map.<String, Object>of("org-distance", 2,
                        "attestor-unit-ids", List.of("ops"),
                        "attestor-type", "AGENT"));
        var result = assessor.assess("t1", "a1", snapshots);
        assertThat(result.actorTypeCounts().keySet()).containsExactlyInAnyOrder(ActorType.AGENT, ActorType.HUMAN);
        assertThat(result.actorTypeCounts().get(ActorType.AGENT)).isEqualTo(2);
        assertThat(result.actorTypeCounts().get(ActorType.HUMAN)).isEqualTo(1);
    }

    @Test
    void assess_missing_actor_type_key_gives_zero() {
        var snapshots = List.of(
                Map.<String, Object>of("org-distance", 2,
                        "attestor-unit-ids", List.of("eng")));
        var result = assessor.assess("t1", "a1", snapshots);
        assertThat(result.actorTypeCounts()).isEmpty();
    }

    @Test
    void assess_single_actor_type() {
        var snapshots = List.of(
                Map.<String, Object>of("org-distance", 2, "attestor-type", "AGENT"),
                Map.<String, Object>of("org-distance", 3, "attestor-type", "AGENT"));
        var result = assessor.assess("t1", "a1", snapshots);
        assertThat(result.actorTypeCounts()).containsOnlyKeys(ActorType.AGENT);
        assertThat(result.actorTypeCounts().get(ActorType.AGENT)).isEqualTo(2);
    }

    @Test
    void assess_all_three_actor_types() {
        var snapshots = List.of(
                Map.<String, Object>of("org-distance", 2, "attestor-type", "HUMAN"),
                Map.<String, Object>of("org-distance", 3, "attestor-type", "AGENT"),
                Map.<String, Object>of("org-distance", 2, "attestor-type", "SYSTEM"));
        var result = assessor.assess("t1", "a1", snapshots);
        assertThat(result.actorTypeCounts().keySet()).containsExactlyInAnyOrder(ActorType.HUMAN, ActorType.AGENT, ActorType.SYSTEM);
    }

    @Test
    void assess_counts_per_actor_type() {
        var snapshots = List.of(
                Map.<String, Object>of("org-distance", 2, "attestor-type", "AGENT"),
                Map.<String, Object>of("org-distance", 3, "attestor-type", "HUMAN"),
                Map.<String, Object>of("org-distance", 2, "attestor-type", "AGENT"),
                Map.<String, Object>of("org-distance", 3, "attestor-type", "AGENT"));
        var result = assessor.assess("t1", "a1", snapshots);
        assertThat(result.actorTypeCounts()).containsEntry(io.casehub.platform.api.identity.ActorType.AGENT, 3);
        assertThat(result.actorTypeCounts()).containsEntry(io.casehub.platform.api.identity.ActorType.HUMAN, 1);
        assertThat(result.actorTypeCounts()).hasSize(2);
    }

}
