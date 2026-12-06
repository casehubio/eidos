package io.casehub.eidos.api;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AgentIdentityOverlayTest {

    @Test
    void overlay_returns_modified_descriptor() {
        var descriptor = AgentDescriptor.builder()
                .agentId("a1").name("Agent").slot("default").tenancyId("t1")
                .briefing("original").build();

        AgentIdentityOverlay overlay = authored ->
                authored.toBuilder().briefing("modified").build();

        var result = overlay.apply(descriptor);
        assertThat(result.briefing()).isEqualTo("modified");
        assertThat(result.agentId()).isEqualTo("a1");
    }

    @Test
    void default_priority_is_zero() {
        AgentIdentityOverlay overlay = authored -> authored;
        assertThat(overlay.priority()).isZero();
    }

    @Test
    void identity_overlay_returns_same_reference() {
        var descriptor = AgentDescriptor.builder()
                .agentId("a1").name("Agent").slot("default").tenancyId("t1")
                .build();

        AgentIdentityOverlay noOp = authored -> authored;

        assertThat(noOp.apply(descriptor)).isSameAs(descriptor);
    }
}
