package io.casehub.eidos.api;

import io.casehub.platform.api.identity.ActorType;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EvidenceDiversityAssessmentTest {

    @Test
    void valid_construction() {
        var assessment = new EvidenceDiversityAssessment(5, 3, 1, 4, 2.5, 3,
                                                         Map.of(ActorType.HUMAN, 10, ActorType.AGENT, 15), EvidenceDiversityLevel.DIVERSE, List.of());
        assertThat(assessment.sameUnitCount()).isEqualTo(5);
        assertThat(assessment.crossUnitCount()).isEqualTo(3);
        assertThat(assessment.unknownCount()).isEqualTo(1);
        assertThat(assessment.distinctUnitCount()).isEqualTo(4);
        assertThat(assessment.meanOrgDistance()).isEqualTo(2.5);
        assertThat(assessment.maxOrgDistance()).isEqualTo(3);
        assertThat(assessment.actorTypeCounts()).containsEntry(ActorType.HUMAN, 10);
        assertThat(assessment.actorTypeCounts()).containsEntry(ActorType.AGENT, 15);
        assertThat(assessment.unitDiversityLevel()).isEqualTo(EvidenceDiversityLevel.DIVERSE);
        assertThat(assessment.warnings()).isEmpty();
    }

    @Test
    void negative_same_unit_count_rejected() {
        assertThatThrownBy(() -> new EvidenceDiversityAssessment(-1, 0, 0, 0, 0.0, 0,
                                                                 Map.of(), EvidenceDiversityLevel.UNKNOWN, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void negative_cross_unit_count_rejected() {
        assertThatThrownBy(() -> new EvidenceDiversityAssessment(0, -1, 0, 0, 0.0, 0,
                                                                 Map.of(), EvidenceDiversityLevel.UNKNOWN, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void negative_unknown_count_rejected() {
        assertThatThrownBy(() -> new EvidenceDiversityAssessment(0, 0, -1, 0, 0.0, 0,
                                                                 Map.of(), EvidenceDiversityLevel.UNKNOWN, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void negative_distinct_unit_count_rejected() {
        assertThatThrownBy(() -> new EvidenceDiversityAssessment(0, 0, 0, -1, 0.0, 0,
                                                                 Map.of(), EvidenceDiversityLevel.UNKNOWN, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void negative_mean_org_distance_rejected() {
        assertThatThrownBy(() -> new EvidenceDiversityAssessment(0, 0, 0, 0, -1.0, 0,
                                                                 Map.of(), EvidenceDiversityLevel.UNKNOWN, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void negative_max_org_distance_rejected() {
        assertThatThrownBy(() -> new EvidenceDiversityAssessment(0, 0, 0, 0, 0.0, -1,
                                                                 Map.of(), EvidenceDiversityLevel.UNKNOWN, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void warnings_are_immutable() {
        var mutable = new ArrayList<>(List.of("warning"));
        var assessment = new EvidenceDiversityAssessment(1, 0, 0, 0, 0.0, 0,
                                                         Map.of(), EvidenceDiversityLevel.HOMOGENEOUS, mutable);
        assertThatThrownBy(() -> assessment.warnings().add("another"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void unknown_constant_has_zero_counts() {
        var unknown = EvidenceDiversityAssessment.UNKNOWN;
        assertThat(unknown.sameUnitCount()).isEqualTo(0);
        assertThat(unknown.crossUnitCount()).isEqualTo(0);
        assertThat(unknown.unknownCount()).isEqualTo(0);
        assertThat(unknown.distinctUnitCount()).isEqualTo(0);
        assertThat(unknown.meanOrgDistance()).isEqualTo(0.0);
        assertThat(unknown.maxOrgDistance()).isEqualTo(0);
        assertThat(unknown.actorTypeCounts()).isEmpty();
        assertThat(unknown.unitDiversityLevel()).isEqualTo(EvidenceDiversityLevel.UNKNOWN);
        assertThat(unknown.warnings()).isEmpty();
    }

    @Test
    void null_actorTypeCounts_rejected() {
        assertThatThrownBy(() -> new EvidenceDiversityAssessment(0, 0, 0, 0, 0.0, 0,
                                                                 null, EvidenceDiversityLevel.UNKNOWN, List.of()))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void actorTypeCounts_defensively_copied() {
        var mutable = new HashMap<>(Map.of(ActorType.HUMAN, 1, ActorType.AGENT, 1));
        var assessment = new EvidenceDiversityAssessment(0, 0, 0, 0, 0.0, 0,
                                                         mutable, EvidenceDiversityLevel.UNKNOWN, List.of());
        mutable.put(ActorType.SYSTEM, 1);
        assertThat(assessment.actorTypeCounts()).hasSize(2);
    }

    @Test
    void actorTypeCounts_are_immutable() {
        var assessment = new EvidenceDiversityAssessment(0, 0, 0, 0, 0.0, 0,
                                                         Map.of(ActorType.HUMAN, 1), EvidenceDiversityLevel.UNKNOWN, List.of());
        assertThatThrownBy(() -> assessment.actorTypeCounts().put(ActorType.AGENT, 1))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void zero_count_in_actorTypeCounts_rejected() {
        assertThatThrownBy(() -> new EvidenceDiversityAssessment(0, 0, 0, 0, 0.0, 0,
                                                                 Map.of(ActorType.AGENT, 0),
                                                                 EvidenceDiversityLevel.UNKNOWN, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void negative_count_in_actorTypeCounts_rejected() {
        var counts = new HashMap<ActorType, Integer>();
        counts.put(ActorType.AGENT, -1);
        assertThatThrownBy(() -> new EvidenceDiversityAssessment(0, 0, 0, 0, 0.0, 0,
                                                                 counts, EvidenceDiversityLevel.UNKNOWN, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void evenness_two_types_balanced() {
        var assessment = new EvidenceDiversityAssessment(5, 3, 0, 4, 2.5, 3,
                                                         Map.of(ActorType.HUMAN, 25, ActorType.AGENT, 25),
                                                         EvidenceDiversityLevel.DIVERSE, List.of());
        assertThat(assessment.actorTypeEvenness()).isCloseTo(1.0, org.assertj.core.data.Offset.offset(0.001));
    }

    @Test
    void evenness_two_types_imbalanced() {
        var assessment = new EvidenceDiversityAssessment(5, 3, 0, 4, 2.5, 3,
                                                         Map.of(ActorType.AGENT, 50, ActorType.HUMAN, 1),
                                                         EvidenceDiversityLevel.DIVERSE, List.of());
        assertThat(assessment.actorTypeEvenness()).isCloseTo(0.039, org.assertj.core.data.Offset.offset(0.001));
    }

    @Test
    void evenness_three_types_imbalanced() {
        var assessment = new EvidenceDiversityAssessment(5, 3, 0, 4, 2.5, 3,
                                                         Map.of(ActorType.AGENT, 40, ActorType.HUMAN, 5, ActorType.SYSTEM, 5),
                                                         EvidenceDiversityLevel.DIVERSE, List.of());
        assertThat(assessment.actorTypeEvenness()).isCloseTo(0.30, org.assertj.core.data.Offset.offset(0.01));
    }

    @Test
    void evenness_three_types_balanced() {
        var assessment = new EvidenceDiversityAssessment(5, 3, 0, 4, 2.5, 3,
                                                         Map.of(ActorType.AGENT, 17, ActorType.HUMAN, 17, ActorType.SYSTEM, 16),
                                                         EvidenceDiversityLevel.DIVERSE, List.of());
        assertThat(assessment.actorTypeEvenness()).isCloseTo(0.98, org.assertj.core.data.Offset.offset(0.01));
    }

    @Test
    void evenness_single_type_returns_zero() {
        var assessment = new EvidenceDiversityAssessment(5, 0, 0, 1, 1.0, 1,
                                                         Map.of(ActorType.AGENT, 50),
                                                         EvidenceDiversityLevel.HOMOGENEOUS, List.of());
        assertThat(assessment.actorTypeEvenness()).isEqualTo(0.0);
    }

    @Test
    void evenness_empty_map_returns_zero() {
        assertThat(EvidenceDiversityAssessment.UNKNOWN.actorTypeEvenness()).isEqualTo(0.0);
    }

}
