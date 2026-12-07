package io.casehub.eidos.runtime.router;

import io.casehub.eidos.api.AgentCapability;
import io.casehub.eidos.api.AgentDescriptor;
import io.casehub.eidos.api.AgentDisposition;

import io.casehub.eidos.api.AgentMatch;
import io.casehub.eidos.api.AgentRegistry;
import io.casehub.eidos.api.AgentQuery;
import io.casehub.eidos.api.AgentRoutingCandidate;
import io.casehub.eidos.api.AgentRoutingRequest;
import io.casehub.eidos.api.AgentRoutingResult;
import io.casehub.eidos.api.AgentSelection;
import io.casehub.eidos.api.AgentSelector;
import io.casehub.eidos.api.CapabilityHealth;
import io.casehub.eidos.api.CapabilityHealth.CapabilityStatus;
import io.casehub.eidos.api.CapabilityHealth.ProbeContext;

import io.casehub.eidos.api.DispositionAxis;
import io.casehub.eidos.api.MatchDegree;
import io.casehub.eidos.api.ResolvedCapability;
import io.casehub.eidos.api.SelectionContext;
import io.casehub.eidos.api.VocabularyInfo;
import io.casehub.eidos.api.VocabularyRegistry;
import io.casehub.eidos.api.VocabularyTerm;
import io.casehub.eidos.runtime.EffectiveAgentResolver;
import io.casehub.eidos.runtime.TestEffectiveAgentResolverFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;


import static org.junit.jupiter.api.Assertions.*;

class DefaultAgentRouterTest {

    private SimpleRegistry registry;
    private StubSelector selector;
    private StubHealth health;
    private EffectiveAgentResolver resolver;
    private StubVocabRegistry vocabRegistry;
    private DefaultAgentRouter router;

    @BeforeEach
    void setUp() {
        registry = new SimpleRegistry();
        selector = new StubSelector();
        health = new StubHealth();
        vocabRegistry = new StubVocabRegistry();
        resolver = TestEffectiveAgentResolverFactory.noOverlays(registry);
        router = new DefaultAgentRouter(registry, selector, vocabRegistry, resolver, health);
    }

    // --- capability-only routing ---

    @Test
    void route_capability_only_returns_routed() {
        registry.register(agentWith("agent-1", "t1", "code-review"));
        var result = router.route(AgentRoutingRequest.builder()
            .tenancyId("t1").capability("code-review").build());
        assertInstanceOf(AgentRoutingResult.Routed.class, result);
        assertEquals("agent-1", ((AgentRoutingResult.Routed) result).agent().agentId());
    }

    @Test
    void route_no_agents_returns_none_available() {
        var result = router.route(AgentRoutingRequest.builder()
            .tenancyId("t1").capability("code-review").build());
        assertInstanceOf(AgentRoutingResult.NoneAvailable.class, result);
    }

    @Test
    void route_unhealthy_agent_filtered() {
        registry.register(agentWith("agent-1", "t1", "code-review"));
        health.markUnavailable("agent-1");
        var result = router.route(AgentRoutingRequest.builder()
            .tenancyId("t1").capability("code-review").build());
        assertInstanceOf(AgentRoutingResult.NoneAvailable.class, result);
    }

    @Test
    void routeAll_returns_candidates() {
        registry.register(agentWith("a1", "t1", "code-review"));
        registry.register(agentWith("a2", "t1", "code-review"));
        var candidates = router.routeAll(AgentRoutingRequest.builder()
            .tenancyId("t1").capability("code-review").build());
        assertEquals(2, candidates.size());
    }

    @Test
    void route_applies_effective_resolver() {
        registry.register(agentWith("agent-1", "t1", "code-review"));
        resolver = TestEffectiveAgentResolverFactory.withOverlay(registry,
            d -> d.toBuilder().name("OVERLAID").build());
        router = new DefaultAgentRouter(registry, selector, vocabRegistry, resolver, health);
        var result = router.route(AgentRoutingRequest.builder()
            .tenancyId("t1").capability("code-review").build());
        var routed = (AgentRoutingResult.Routed) result;
        assertEquals("OVERLAID", routed.agent().name());
    }

    @Test
    void route_extracts_epistemic_score() {
        var agent = AgentDescriptor.builder()
            .agentId("a1").name("a1").slot("test").tenancyId("t1")
            .capabilities(List.of(AgentCapability.builder()
                .name("code-review")
                .epistemicDomains(Map.of("java", 0.95, "rust", 0.4))
                .build()))
            .build();
        registry.register(agent);
        var result = router.route(AgentRoutingRequest.builder()
            .tenancyId("t1").capability("code-review").taskDomain("java").build());
        var routed = (AgentRoutingResult.Routed) result;
        assertEquals(0.95, routed.metadata().epistemicScore());
    }

    // --- interaction type filtering ---

    @Test
    void route_filters_by_interaction_type_exact() {
        registry.register(agentWithInteraction("a1", "t1", "code-review", List.of("QUERY")));
        var result = router.route(AgentRoutingRequest.builder()
            .tenancyId("t1").capability("code-review")
            .interactionType("QUERY").build());
        assertInstanceOf(AgentRoutingResult.Routed.class, result);
    }

    @Test
    void route_filters_out_incompatible_interaction_type() {
        registry.register(agentWithInteraction("a1", "t1", "code-review", List.of("QUERY")));
        var result = router.route(AgentRoutingRequest.builder()
            .tenancyId("t1").capability("code-review")
            .interactionType("COMMAND").build());
        assertInstanceOf(AgentRoutingResult.NoneAvailable.class, result);
    }

    @Test
    void route_absent_supportedInteractions_passes() {
        registry.register(agentWith("a1", "t1", "code-review"));
        var result = router.route(AgentRoutingRequest.builder()
            .tenancyId("t1").capability("code-review")
            .interactionType("QUERY").build());
        assertInstanceOf(AgentRoutingResult.Routed.class, result);
    }

    // --- disposition filtering ---

    @Test
    void route_filters_by_disposition_exact_match() {
        registry.register(agentWithDisposition("a1", "t1", "code-review",
            DispositionAxis.AUTONOMY, "autonomous"));
        var result = router.route(AgentRoutingRequest.builder()
            .tenancyId("t1").capability("code-review")
            .preferDisposition(DispositionAxis.AUTONOMY, "autonomous").build());
        assertInstanceOf(AgentRoutingResult.Routed.class, result);
    }

    @Test
    void route_filters_out_incompatible_disposition() {
        registry.register(agentWithDisposition("a1", "t1", "code-review",
            DispositionAxis.AUTONOMY, "guided"));
        var result = router.route(AgentRoutingRequest.builder()
            .tenancyId("t1").capability("code-review")
            .preferDisposition(DispositionAxis.AUTONOMY, "autonomous").build());
        assertInstanceOf(AgentRoutingResult.NoneAvailable.class, result);
    }

    @Test
    void route_absent_disposition_axis_passes() {
        registry.register(agentWith("a1", "t1", "code-review"));
        var result = router.route(AgentRoutingRequest.builder()
            .tenancyId("t1").capability("code-review")
            .preferDisposition(DispositionAxis.AUTONOMY, "autonomous").build());
        assertInstanceOf(AgentRoutingResult.Routed.class, result);
        var routed = (AgentRoutingResult.Routed) result;
        assertNull(routed.metadata().dispositionMatches().get(DispositionAxis.AUTONOMY));
    }

    @Test
    void routeAll_metadata_includes_disposition_matches() {
        registry.register(agentWithDisposition("a1", "t1", "code-review",
            DispositionAxis.AUTONOMY, "autonomous"));
        var candidates = router.routeAll(AgentRoutingRequest.builder()
            .tenancyId("t1").capability("code-review")
            .preferDisposition(DispositionAxis.AUTONOMY, "autonomous").build());
        assertEquals(1, candidates.size());
        var match = candidates.getFirst().metadata()
            .dispositionMatches().get(DispositionAxis.AUTONOMY);
        assertNotNull(match);
        assertInstanceOf(MatchDegree.Exact.class, match);
    }

    @Test
    void route_no_capability_no_health_check() {
        registry.register(agentWith("a1", "t1", "code-review"));
        health.markUnavailable("a1");
        var result = router.route(AgentRoutingRequest.builder()
            .tenancyId("t1").build());
        assertInstanceOf(AgentRoutingResult.Routed.class, result);
    }

    // --- vocab subsumption paths ---

    @Test
    void route_disposition_specialization_passes() {
        var agent = AgentDescriptor.builder()
            .agentId("a1").name("a1").slot("test").tenancyId("t1")
            .capabilities(List.of(AgentCapability.builder().name("code-review").build()))
            .disposition(AgentDisposition.builder().autonomy("highly-autonomous").build())
            .dispositionVocabulary("urn:test:vocab")
            .build();
        registry.register(agent);
        vocabRegistry.setMatchResult("highly-autonomous", "autonomous", new MatchDegree.Specialization(1));
        var result = router.route(AgentRoutingRequest.builder()
            .tenancyId("t1").capability("code-review")
            .preferDisposition(DispositionAxis.AUTONOMY, "autonomous").build());
        assertInstanceOf(AgentRoutingResult.Routed.class, result);
    }

    @Test
    void route_interaction_type_plugin_passes() {
        var agent = agentWithInteraction("a1", "t1", "code-review", List.of("directive"));
        registry.register(agent);
        vocabRegistry.setMatchResult("directive", "query", new MatchDegree.Plugin(1));
        var result = router.route(AgentRoutingRequest.builder()
            .tenancyId("t1").capability("code-review")
            .interactionType("query").build());
        assertInstanceOf(AgentRoutingResult.Routed.class, result);
    }

    @Test
    void route_interaction_type_specialization_filtered_out() {
        var agent = agentWithInteraction("a1", "t1", "code-review", List.of("query"));
        registry.register(agent);
        vocabRegistry.setMatchResult("query", "directive", new MatchDegree.Specialization(1));
        var result = router.route(AgentRoutingRequest.builder()
            .tenancyId("t1").capability("code-review")
            .interactionType("directive").build());
        assertInstanceOf(AgentRoutingResult.NoneAvailable.class, result);
    }

    @Test
    void route_interaction_type_checks_all_capabilities_when_no_capability_queried() {
        var agent = AgentDescriptor.builder()
            .agentId("a1").name("a1").slot("test").tenancyId("t1")
            .capabilities(List.of(
                AgentCapability.builder().name("review").supportedInteractions(List.of("command")).build(),
                AgentCapability.builder().name("analyze").supportedInteractions(List.of("query")).build()
            ))
            .build();
        registry.register(agent);
        var result = router.route(AgentRoutingRequest.builder()
            .tenancyId("t1")
            .interactionType("query").build());
        assertInstanceOf(AgentRoutingResult.Routed.class, result);
    }

    // --- helpers ---

    private static AgentDescriptor agentWith(String id, String tenancyId, String capability) {
        return AgentDescriptor.builder()
            .agentId(id).name(id).slot("test").tenancyId(tenancyId)
            .capabilities(List.of(AgentCapability.builder().name(capability).build()))
            .build();
    }

    private static AgentDescriptor agentWithInteraction(String id, String tenancyId,
                                                          String capability, List<String> interactions) {
        return AgentDescriptor.builder()
            .agentId(id).name(id).slot("test").tenancyId(tenancyId)
            .capabilities(List.of(AgentCapability.builder()
                .name(capability).supportedInteractions(interactions).build()))
            .build();
    }

    private static AgentDescriptor agentWithDisposition(String id, String tenancyId,
                                                          String capability,
                                                          DispositionAxis axis, String value) {
        var disp = switch (axis) {
            case AUTONOMY -> AgentDisposition.builder().autonomy(value).build();
            case CONFLICT_MODE -> AgentDisposition.builder().conflictMode(value).build();
            case SOCIAL_ORIENTATION -> AgentDisposition.builder().socialOrient(value).build();
            case RULE_FOLLOWING -> AgentDisposition.builder().ruleFollowing(value).build();
            case RISK_APPETITE -> AgentDisposition.builder().riskAppetite(value).build();
        };
        return AgentDescriptor.builder()
            .agentId(id).name(id).slot("test").tenancyId(tenancyId)
            .capabilities(List.of(AgentCapability.builder().name(capability).build()))
            .disposition(disp)
            .build();
    }

    // --- stubs ---

    static class SimpleRegistry implements AgentRegistry {
        private final List<AgentDescriptor> agents = new CopyOnWriteArrayList<>();

        @Override public void register(AgentDescriptor descriptor) { agents.add(descriptor); }

        @Override public Optional<AgentDescriptor> findById(String agentId, String tenancyId) {
            return agents.stream()
                .filter(a -> a.agentId().equals(agentId) && a.tenancyId().equals(tenancyId))
                .findFirst();
        }

        @Override public List<AgentMatch> find(AgentQuery query) {
            return agents.stream()
                .filter(a -> a.tenancyId().equals(query.tenancyId()))
                .filter(a -> query.slot() == null || query.slot().equals(a.slot()))
                .filter(a -> query.taskDomain() == null || a.capabilities().stream()
                    .noneMatch(c -> c.excludedDomains() != null && c.excludedDomains().contains(query.taskDomain())))
                .map(a -> {
                    ResolvedCapability rc = null;
                    if (query.capabilityName() != null) {
                        for (var cap : a.capabilities()) {
                            if (cap.name().equals(query.capabilityName())) {
                                rc = new ResolvedCapability(cap, new MatchDegree.Exact());
                                break;
                            }
                        }
                        if (rc == null) return null;
                    }
                    return new AgentMatch(a, rc);
                })
                .filter(m -> m != null)
                .toList();
        }
    }

    static class StubSelector implements AgentSelector {
        @Override public AgentSelection select(List<AgentMatch> candidates, SelectionContext context) {
            if (candidates.isEmpty()) {
                return new AgentSelection.NoneQualified("no candidates");
            }
            var best = candidates.getFirst();
            return new AgentSelection.Selected(best.descriptor(), best.resolvedCapability(),
                0.5, 0.0, "stub selector");
        }
    }

    static class StubHealth implements CapabilityHealth {
        private final Set<String> unavailable = new java.util.HashSet<>();

        void markUnavailable(String agentId) { unavailable.add(agentId); }

        @Override public CapabilityStatus probe(AgentDescriptor descriptor, String capabilityTag, ProbeContext context) {
            if (unavailable.contains(descriptor.agentId())) {
                return new CapabilityStatus.Unavailable("test");
            }
            return new CapabilityStatus.Ready();
        }
    }

    static class StubVocabRegistry implements VocabularyRegistry {
        private final Map<String, MatchDegree> matchOverrides = new java.util.HashMap<>();

        void setMatchResult(String declared, String requested, MatchDegree degree) {
            matchOverrides.put(declared + "|" + requested, degree);
        }

        @Override public <T extends Enum<T> & VocabularyTerm> void register(Class<T> vocabEnum) {}
        @Override public void register(String uri, String name, String version, String description, List<? extends VocabularyTerm> terms) {}
        @Override public boolean isRegistered(String uri) { return false; }
        @Override public Set<String> registeredUris() { return Set.of(); }
        @Override public Optional<VocabularyTerm> resolve(String uri, String value) { return Optional.empty(); }
        @Override public List<? extends VocabularyTerm> allTerms(String uri) { return List.of(); }
        @Override public Optional<String> equivalentValues(String fromUri, String value, String toUri) { return Optional.empty(); }
        @Override public Optional<String> equivalentValues(String fromUri, String value, String toUri, DispositionAxis axis) { return Optional.empty(); }
        @Override public <T extends Enum<T> & VocabularyTerm> Optional<T> resolve(Class<T> vocab, String value) { return Optional.empty(); }
        @Override public <S extends Enum<S> & VocabularyTerm, T extends Enum<T> & VocabularyTerm> Optional<T> equivalentValues(S from, Class<T> targetVocab) { return Optional.empty(); }
        @Override public <S extends Enum<S> & VocabularyTerm, T extends Enum<T> & VocabularyTerm> Optional<T> equivalentValues(S from, Class<T> targetVocab, DispositionAxis axis) { return Optional.empty(); }
        @Override public Optional<VocabularyInfo> vocabularyMetadata(String uri) { return Optional.empty(); }
        @Override public MatchDegree match(String vocabUri, String declaredValue, String requestedValue) {
            var key = declaredValue + "|" + requestedValue;
            return matchOverrides.getOrDefault(key, new MatchDegree.None());
        }
        @Override public List<? extends VocabularyTerm> ancestors(String vocabUri, String value) { return List.of(); }
        @Override public List<? extends VocabularyTerm> descendants(String vocabUri, String value) { return List.of(); }
        @Override public boolean subsumes(String vocabUri, String parentValue, String childValue) { return false; }
        @Override public Map<String, Set<String>> expandForMatchingByVocabulary(String value) { return Map.of(); }
    }
}
