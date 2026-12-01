package io.casehub.eidos.memory;

import io.casehub.eidos.api.EvidenceDiversityAssessment;
import io.casehub.eidos.api.EvidenceDiversityLevel;
import java.util.Map;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class InMemoryDiversityAssessmentSourceTest {

    @Test
    void record_and_retrieve_latest_assessment() {
        var source = new InMemoryDiversityAssessmentSource();
        var assessment = new EvidenceDiversityAssessment(3, 2, 0, 3, 2.0, 3,
                                                         Map.of(), EvidenceDiversityLevel.DIVERSE, List.of());
        source.record("t1", "agent-1", assessment);
        assertThat(source.latestAssessment("t1", "agent-1")).isEqualTo(assessment);
    }

    @Test
    void no_data_returns_unknown() {
        var source = new InMemoryDiversityAssessmentSource();
        assertThat(source.latestAssessment("t1", "agent-1"))
                .isEqualTo(EvidenceDiversityAssessment.UNKNOWN);
    }

    @Test
    void per_tenancy_isolation() {
        var source = new InMemoryDiversityAssessmentSource();
        var a1 = new EvidenceDiversityAssessment(3, 2, 0, 3, 2.0, 3,
                                                 Map.of(), EvidenceDiversityLevel.DIVERSE, List.of());
        source.record("t1", "agent-1", a1);
        assertThat(source.latestAssessment("t2", "agent-1"))
                .isEqualTo(EvidenceDiversityAssessment.UNKNOWN);
    }

    @Test
    void maxObservedDistance_tracks_running_max() {
        var source = new InMemoryDiversityAssessmentSource();
        source.record("t1", "agent-1",
                new EvidenceDiversityAssessment(2, 1, 0, 2, 1.5, 2,
                                                Map.of(), EvidenceDiversityLevel.HOMOGENEOUS, List.of()));
        assertThat(source.maxObservedDistance("t1")).isEqualTo(2);

        source.record("t1", "agent-2",
                new EvidenceDiversityAssessment(1, 3, 0, 4, 3.0, 5,
                                                Map.of(), EvidenceDiversityLevel.DIVERSE, List.of()));
        assertThat(source.maxObservedDistance("t1")).isEqualTo(5);
    }

    @Test
    void maxObservedDistance_zero_when_no_data() {
        var source = new InMemoryDiversityAssessmentSource();
        assertThat(source.maxObservedDistance("t1")).isEqualTo(0);
    }

    @Test
    void latest_overwrites_previous() {
        var source = new InMemoryDiversityAssessmentSource();
        var first = new EvidenceDiversityAssessment(3, 1, 0, 2, 1.5, 2,
                                                    Map.of(), EvidenceDiversityLevel.HOMOGENEOUS, List.of());
        var second = new EvidenceDiversityAssessment(2, 3, 0, 4, 3.0, 4,
                                                     Map.of(), EvidenceDiversityLevel.DIVERSE, List.of());
        source.record("t1", "agent-1", first);
        source.record("t1", "agent-1", second);
        assertThat(source.latestAssessment("t1", "agent-1")).isEqualTo(second);
    }

    @Test
    void maxObservedDistance_does_not_decrease() {
        var source = new InMemoryDiversityAssessmentSource();
        source.record("t1", "agent-1",
                new EvidenceDiversityAssessment(1, 3, 0, 3, 3.0, 5,
                                                Map.of(), EvidenceDiversityLevel.DIVERSE, List.of()));
        source.record("t1", "agent-1",
                new EvidenceDiversityAssessment(2, 2, 0, 2, 1.5, 2,
                                                Map.of(), EvidenceDiversityLevel.DIVERSE, List.of()));
        assertThat(source.maxObservedDistance("t1")).isEqualTo(5);
    }
}
