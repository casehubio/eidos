package io.casehub.eidos.examples;

import io.casehub.eidos.api.AgentCapability;
import io.casehub.eidos.api.AgentDescriptor;
import io.casehub.eidos.api.AgentDisposition;
import io.casehub.eidos.api.AgentRegistry;
import io.casehub.eidos.api.AgentRouter;
import io.casehub.eidos.api.AgentRoutingRequest;
import io.casehub.eidos.api.AgentRoutingResult;
import io.casehub.eidos.api.DispositionAxis;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class AgentRouterScenarioTest {

    @Inject AgentRouter router;
    @Inject AgentRegistry registry;

    @BeforeEach
    void setUp() {
        var autonomous = AgentDescriptor.builder()
            .agentId("reviewer-auto").name("Autonomous Reviewer").slot("reviewer").tenancyId("t1")
            .capabilities(List.of(AgentCapability.builder()
                .name("code-review")
                .supportedInteractions(List.of("query", "response"))
                .epistemicDomains(Map.of("java", 0.95, "python", 0.4))
                .build()))
            .disposition(AgentDisposition.builder()
                .autonomy("autonomous").conflictMode("competing").build())
            .build();

        var guided = AgentDescriptor.builder()
            .agentId("reviewer-guided").name("Guided Reviewer").slot("reviewer").tenancyId("t1")
            .capabilities(List.of(AgentCapability.builder()
                .name("code-review")
                .supportedInteractions(List.of("query"))
                .build()))
            .disposition(AgentDisposition.builder()
                .autonomy("guided").conflictMode("avoiding").build())
            .build();

        registry.register(autonomous);
        registry.register(guided);
    }

    @Test
    void three_dimensional_routing() {
        var result = router.route(AgentRoutingRequest.builder()
            .tenancyId("t1")
            .capability("code-review")
            .interactionType("query")
            .taskDomain("java")
            .preferDisposition(DispositionAxis.AUTONOMY, "autonomous")
            .build());

        assertThat(result).isInstanceOf(AgentRoutingResult.Routed.class);
        var routed = (AgentRoutingResult.Routed) result;
        assertThat(routed.agent().agentId()).isEqualTo("reviewer-auto");
        assertThat(routed.metadata().epistemicScore()).isEqualTo(0.95);
        assertThat(routed.metadata().interactionTypeMatch()).isNotNull();
    }

    @Test
    void routeAll_returns_both_capable_agents() {
        var candidates = router.routeAll(AgentRoutingRequest.builder()
            .tenancyId("t1")
            .capability("code-review")
            .interactionType("query")
            .build());
        assertThat(candidates).hasSize(2);
    }

    @Test
    void disposition_filter_excludes_incompatible() {
        var candidates = router.routeAll(AgentRoutingRequest.builder()
            .tenancyId("t1")
            .capability("code-review")
            .preferDisposition(DispositionAxis.CONFLICT_MODE, "competing")
            .build());
        assertThat(candidates).hasSize(1);
        assertThat(candidates.getFirst().agent().agentId()).isEqualTo("reviewer-auto");
    }
}
