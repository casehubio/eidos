package io.casehub.eidos.api;

import io.casehub.platform.api.identity.ActorType;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import static org.assertj.core.api.Assertions.*;

class EvidenceDiversityAssessmentTest {

    @Test
    void valid_construction() {
        var assessment = new EvidenceDiversityAssessment(5, 3, 1, 4, 2.5, 3,
                                                         Set.of(ActorType.HUMAN, ActorType.AGENT), EvidenceDiversityLevel.DIVERSE, List.of());
        assertThat(assessment.sameUnitCount()).isEqualTo(5);
        assertThat(assessment.crossUnitCount()).isEqualTo(3);
        assertThat(assessment.unknownCount()).isEqualTo(1);
        assertThat(assessment.distinctUnitCount()).isEqualTo(4);
        assertThat(assessment.meanOrgDistance()).isEqualTo(2.5);
        assertThat(assessment.maxOrgDistance()).isEqualTo(3);
        assertThat(assessment.actorTypes()).containsExactlyInAnyOrder(ActorType.HUMAN, ActorType.AGENT);
        assertThat(assessment.unitDiversityLevel()).isEqualTo(EvidenceDiversityLevel.DIVERSE);
        assertThat(assessment.warnings()).isEmpty();
    }

    @Test
    void negative_same_unit_count_rejected() {
        assertThatThrownBy(() -> new EvidenceDiversityAssessment(-1, 0, 0, 0, 0.0, 0,
                                                                 Set.of(), EvidenceDiversityLevel.UNKNOWN, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void negative_cross_unit_count_rejected() {
        assertThatThrownBy(() -> new EvidenceDiversityAssessment(0, -1, 0, 0, 0.0, 0,
                                                                 Set.of(), EvidenceDiversityLevel.UNKNOWN, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void negative_unknown_count_rejected() {
        assertThatThrownBy(() -> new EvidenceDiversityAssessment(0, 0, -1, 0, 0.0, 0,
                                                                 Set.of(), EvidenceDiversityLevel.UNKNOWN, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void negative_distinct_unit_count_rejected() {
        assertThatThrownBy(() -> new EvidenceDiversityAssessment(0, 0, 0, -1, 0.0, 0,
                                                                 Set.of(), EvidenceDiversityLevel.UNKNOWN, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void negative_mean_org_distance_rejected() {
        assertThatThrownBy(() -> new EvidenceDiversityAssessment(0, 0, 0, 0, -1.0, 0,
                                                                 Set.of(), EvidenceDiversityLevel.UNKNOWN, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void negative_max_org_distance_rejected() {
        assertThatThrownBy(() -> new EvidenceDiversityAssessment(0, 0, 0, 0, 0.0, -1,
                                                                 Set.of(), EvidenceDiversityLevel.UNKNOWN, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void warnings_are_immutable() {
        var mutable = new ArrayList<>(List.of("warning"));
        var assessment = new EvidenceDiversityAssessment(1, 0, 0, 0, 0.0, 0,
                                                         Set.of(), EvidenceDiversityLevel.HOMOGENEOUS, mutable);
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
        assertThat(unknown.actorTypes()).isEmpty();
        assertThat(unknown.unitDiversityLevel()).isEqualTo(EvidenceDiversityLevel.UNKNOWN);
        assertThat(unknown.warnings()).isEmpty();
    }

    @Test
    void null_actorTypes_rejected() {
        assertThatThrownBy(() -> new EvidenceDiversityAssessment(0, 0, 0, 0, 0.0, 0,
                                                                 null, EvidenceDiversityLevel.UNKNOWN, List.of()))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void actorTypes_defensively_copied() {
        var mutable = new HashSet<>(Set.of(ActorType.HUMAN, ActorType.AGENT));
        var assessment = new EvidenceDiversityAssessment(0, 0, 0, 0, 0.0, 0,
                                                         mutable, EvidenceDiversityLevel.UNKNOWN, List.of());
        mutable.add(ActorType.SYSTEM);
        assertThat(assessment.actorTypes()).hasSize(2);
    }

    @Test
    void actorTypes_are_immutable() {
        var assessment = new EvidenceDiversityAssessment(0, 0, 0, 0, 0.0, 0,
                                                         Set.of(ActorType.HUMAN), EvidenceDiversityLevel.UNKNOWN, List.of());
        assertThatThrownBy(() -> ((java.util.Collection<ActorType>) assessment.actorTypes()).add(ActorType.AGENT))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
