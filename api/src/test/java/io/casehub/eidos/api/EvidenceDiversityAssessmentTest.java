package io.casehub.eidos.api;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import static org.assertj.core.api.Assertions.*;

class EvidenceDiversityAssessmentTest {

    @Test
    void valid_construction() {
        var assessment = new EvidenceDiversityAssessment(5, 3, 1, 4, 2.5, 3,
                                                         0, EvidenceDiversityLevel.DIVERSE, List.of());
        assertThat(assessment.sameUnitCount()).isEqualTo(5);
        assertThat(assessment.crossUnitCount()).isEqualTo(3);
        assertThat(assessment.unknownCount()).isEqualTo(1);
        assertThat(assessment.distinctUnitCount()).isEqualTo(4);
        assertThat(assessment.meanOrgDistance()).isEqualTo(2.5);
        assertThat(assessment.maxOrgDistance()).isEqualTo(3);
        assertThat(assessment.distinctActorTypeCount()).isEqualTo(0);
        assertThat(assessment.unitDiversityLevel()).isEqualTo(EvidenceDiversityLevel.DIVERSE);
        assertThat(assessment.warnings()).isEmpty();
    }

    @Test
    void negative_same_unit_count_rejected() {
        assertThatThrownBy(() -> new EvidenceDiversityAssessment(-1, 0, 0, 0, 0.0, 0,
                                                                 0, EvidenceDiversityLevel.UNKNOWN, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void negative_cross_unit_count_rejected() {
        assertThatThrownBy(() -> new EvidenceDiversityAssessment(0, -1, 0, 0, 0.0, 0,
                                                                 0, EvidenceDiversityLevel.UNKNOWN, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void negative_unknown_count_rejected() {
        assertThatThrownBy(() -> new EvidenceDiversityAssessment(0, 0, -1, 0, 0.0, 0,
                                                                 0, EvidenceDiversityLevel.UNKNOWN, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void negative_distinct_unit_count_rejected() {
        assertThatThrownBy(() -> new EvidenceDiversityAssessment(0, 0, 0, -1, 0.0, 0,
                                                                 0, EvidenceDiversityLevel.UNKNOWN, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void negative_mean_org_distance_rejected() {
        assertThatThrownBy(() -> new EvidenceDiversityAssessment(0, 0, 0, 0, -1.0, 0,
                                                                 0, EvidenceDiversityLevel.UNKNOWN, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void negative_max_org_distance_rejected() {
        assertThatThrownBy(() -> new EvidenceDiversityAssessment(0, 0, 0, 0, 0.0, -1,
                                                                 0, EvidenceDiversityLevel.UNKNOWN, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void warnings_are_immutable() {
        var mutable = new ArrayList<>(List.of("warning"));
        var assessment = new EvidenceDiversityAssessment(1, 0, 0, 0, 0.0, 0,
                                                         0, EvidenceDiversityLevel.HOMOGENEOUS, mutable);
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
        assertThat(unknown.distinctActorTypeCount()).isEqualTo(0);
        assertThat(unknown.unitDiversityLevel()).isEqualTo(EvidenceDiversityLevel.UNKNOWN);
        assertThat(unknown.warnings()).isEmpty();
    }

    @Test
    void negative_distinct_actor_type_count_rejected() {
        assertThatThrownBy(() -> new EvidenceDiversityAssessment(0, 0, 0, 0, 0.0, 0,
                                                                 -1, EvidenceDiversityLevel.UNKNOWN, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
