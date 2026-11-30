package io.casehub.eidos.org.runtime.trust;

import io.casehub.platform.api.identity.ActorType;
import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;

class SnapshotExtractionUtilTest {

    @Test
    void null_snapshot_returns_negative_one() {
        assertThat(SnapshotExtractionUtil.extractDistance(null)).isEqualTo(-1);
    }

    @Test
    void missing_key_returns_negative_one() {
        assertThat(SnapshotExtractionUtil.extractDistance(Map.of("other", 5))).isEqualTo(-1);
    }

    @Test
    void non_number_value_returns_negative_one() {
        assertThat(SnapshotExtractionUtil.extractDistance(Map.of("org-distance", "two"))).isEqualTo(-1);
    }

    @Test
    void integer_distance_returned() {
        assertThat(SnapshotExtractionUtil.extractDistance(Map.of("org-distance", 3))).isEqualTo(3);
    }

    @Test
    void double_distance_truncated_to_int() {
        assertThat(SnapshotExtractionUtil.extractDistance(Map.of("org-distance", 2.7))).isEqualTo(2);
    }

    @Test
    void zero_distance_returned() {
        assertThat(SnapshotExtractionUtil.extractDistance(Map.of("org-distance", 0))).isEqualTo(0);
    }

    @Test
    void snapshot_key_matches_existing_enricher() {
        assertThat(SnapshotExtractionUtil.SNAPSHOT_KEY).isEqualTo("org-distance");
    }

    @Test
    void extractUnitIds_null_snapshot_returns_empty() {
        assertThat(SnapshotExtractionUtil.extractUnitIds(null)).isEmpty();
    }

    @Test
    void extractUnitIds_missing_key_returns_empty() {
        assertThat(SnapshotExtractionUtil.extractUnitIds(Map.of("other", "value"))).isEmpty();
    }

    @Test
    void extractUnitIds_non_list_returns_empty() {
        assertThat(SnapshotExtractionUtil.extractUnitIds(
                Map.of(SnapshotExtractionUtil.ATTESTOR_UNIT_IDS_KEY, "not-a-list"))).isEmpty();
    }

    @Test
    void extractUnitIds_valid_list() {
        var snapshot = Map.<String, Object>of(
                SnapshotExtractionUtil.ATTESTOR_UNIT_IDS_KEY, java.util.List.of("unit-a", "unit-b"));
        assertThat(SnapshotExtractionUtil.extractUnitIds(snapshot))
                .containsExactly("unit-a", "unit-b");
    }

    @Test
    void extractUnitIds_filters_non_string_elements() {
        java.util.List<Object> mixed = java.util.List.of("unit-a", 42, "unit-b");
        var snapshot = Map.<String, Object>of(
                SnapshotExtractionUtil.ATTESTOR_UNIT_IDS_KEY, mixed);
        assertThat(SnapshotExtractionUtil.extractUnitIds(snapshot))
                .containsExactly("unit-a", "unit-b");
    }

    @Test
    void attestor_unit_ids_key_constant() {
        assertThat(SnapshotExtractionUtil.ATTESTOR_UNIT_IDS_KEY).isEqualTo("attestor-unit-ids");
    }

    @Test
    void extractActorType_valid_human() {
        assertThat(SnapshotExtractionUtil.extractActorType(
                Map.of("attestor-type", "HUMAN"))).isEqualTo(ActorType.HUMAN);
    }

    @Test
    void extractActorType_valid_agent() {
        assertThat(SnapshotExtractionUtil.extractActorType(
                Map.of("attestor-type", "AGENT"))).isEqualTo(ActorType.AGENT);
    }

    @Test
    void extractActorType_valid_system() {
        assertThat(SnapshotExtractionUtil.extractActorType(
                Map.of("attestor-type", "SYSTEM"))).isEqualTo(ActorType.SYSTEM);
    }

    @Test
    void extractActorType_unrecognised_string() {
        assertThat(SnapshotExtractionUtil.extractActorType(
                Map.of("attestor-type", "UNKNOWN_TYPE"))).isNull();
    }

    @Test
    void extractActorType_missing_key() {
        assertThat(SnapshotExtractionUtil.extractActorType(Map.of())).isNull();
    }

    @Test
    void extractActorType_non_string_value() {
        assertThat(SnapshotExtractionUtil.extractActorType(
                Map.of("attestor-type", 42))).isNull();
    }

    @Test
    void extractActorType_null_snapshot() {
        assertThat(SnapshotExtractionUtil.extractActorType(null)).isNull();
    }

    @Test
    void attestor_type_key_constant() {
        assertThat(SnapshotExtractionUtil.ATTESTOR_TYPE_KEY).isEqualTo("attestor-type");
    }
}
