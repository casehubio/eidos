package io.casehub.eidos.core.trust;

import io.casehub.eidos.api.EvidenceDiversityAssessment;
import io.casehub.eidos.api.EvidenceDiversityLevel;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;

class NoOpEvidenceDiversityAssessorTest {

    private final NoOpEvidenceDiversityAssessor assessor = new NoOpEvidenceDiversityAssessor();

    @Test
    void returns_unknown_for_null() {
        var result = assessor.assess("t1", "a1", null);
        assertThat(result).isEqualTo(EvidenceDiversityAssessment.UNKNOWN);
    }

    @Test
    void returns_unknown_for_populated_snapshots() {
        var result = assessor.assess("t1", "a1", List.of(Map.of("org-distance", 1)));
        assertThat(result.unitDiversityLevel()).isEqualTo(EvidenceDiversityLevel.UNKNOWN);
    }
}
