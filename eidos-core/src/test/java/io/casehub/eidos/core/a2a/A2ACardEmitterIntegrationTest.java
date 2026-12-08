package io.casehub.eidos.core.a2a;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.casehub.eidos.api.AgentCapability;
import io.casehub.eidos.api.AgentConstraint;
import io.casehub.eidos.api.AgentDescriptor;
import io.casehub.eidos.api.AgentGoal;
import io.casehub.eidos.api.ConstraintSeverity;
import io.casehub.eidos.api.DescriptorTemplate;
import io.casehub.eidos.api.GoalPriority;
import io.casehub.eidos.api.TemplateRegistry;
import io.casehub.eidos.api.Visibility;
import io.casehub.eidos.core.renderer.EidosRenderPipeline;
import io.casehub.platform.api.signing.document.DetachedSignature;
import io.casehub.platform.api.signing.document.DocumentSigningService;
import io.casehub.platform.api.signing.document.SignedDocument;
import io.casehub.platform.api.signing.document.SigningIdentity;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class A2ACardEmitterIntegrationTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void full_pipeline_produces_valid_card_json() throws Exception {
        var vocab = new StubVocabularyRegistry(Map.of());
        var pipeline = new EidosRenderPipeline(vocab, stubTemplateRegistry(), mapper);
        var emitter = new A2ACardEmitter(pipeline, vocab, null, noOpSigner(), mapper);

        var cap = AgentCapability.builder()
                .name("code-review")
                .description("Reviews source code for quality and correctness")
                .qualityHint(0.95)
                .latencyHintP50Ms(150L)
                .inputTypes(List.of("code"))
                .outputTypes(List.of("json", "text"))
                .epistemicDomains(Map.of("java", 0.95, "python", 0.6))
                .build();
        var descriptor = AgentDescriptor.builder()
                .agentId("reviewer-01").name("Code Reviewer").version("2.0")
                .provider("CaseHub").tenancyId("test").slot("reviewer")
                .archetype("detective").capabilities(List.of(cap))
                .briefing("Expert code reviewer")
                .goals(List.of(new AgentGoal("quality", "Ensure code quality",
                        GoalPriority.PRIMARY, Visibility.PUBLIC, List.of(), Map.of())))
                .constraints(List.of(new AgentConstraint("no-bias", "No personal bias",
                        Visibility.PUBLIC, ConstraintSeverity.HARD)))
                .build();

        var config = new A2AServerConfig(
                List.of(new A2AInterface("https://casehub.io/a2a",
                        ProtocolBinding.JSONRPC, "1.0", null)),
                true, false);

        var card = emitter.emit(descriptor, config);
        var json = A2ACardSerializer.toJson(card, mapper);
        var node = mapper.readTree(json);

        assertEquals("Code Reviewer", node.get("name").asText());
        assertEquals("Expert code reviewer", node.get("description").asText());
        assertEquals("2.0", node.get("version").asText());
        assertEquals(1, node.get("supportedInterfaces").size());
        assertTrue(node.get("capabilities").get("streaming").asBoolean());
        assertTrue(node.get("capabilities").get("extendedAgentCard").asBoolean());

        var skill = node.get("skills").get(0);
        assertEquals("code-review", skill.get("id").asText());
        assertTrue(skill.get("tags").toString().contains("java"));
        assertTrue(skill.get("tags").toString().contains("python"));

        var ext = node.get("capabilities").get("extensions").get(0);
        assertEquals("casehub-eidos", ext.get("name").asText());
        var data = ext.get("data");
        assertEquals("1.0", data.get("schemaVersion").asText());
        assertTrue(data.has("routingSignals"));

        assertEquals("CaseHub", node.get("provider").get("organization").asText());
        assertTrue(node.get("defaultInputModes").toString().contains("text/plain"));
        assertTrue(node.get("defaultOutputModes").toString().contains("application/json"));
        assertFalse(node.has("signatures"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void roundtrip_extension_data_matches_internal_card() {
        var vocab = new StubVocabularyRegistry(Map.of());
        var pipeline = new EidosRenderPipeline(vocab, stubTemplateRegistry(), mapper);
        var emitter = new A2ACardEmitter(pipeline, vocab, null, noOpSigner(), mapper);

        var cap = AgentCapability.builder().name("review")
                .qualityHint(0.9).latencyHintP50Ms(200L).build();
        var descriptor = AgentDescriptor.builder()
                .agentId("test").name("Test").version("1.0").tenancyId("test")
                .slot("reviewer").capabilities(List.of(cap)).build();

        var card = emitter.emit(descriptor, defaultConfig());

        var ext = (Map<String, Object>) card.capabilities().extensions().getFirst();
        var extData = (Map<String, Object>) ext.get("data");
        var routing = (Map<String, Object>) extData.get("routingSignals");
        var reviewSignals = (Map<String, Object>) routing.get("review");

        assertEquals(0.9, ((Number) reviewSignals.get("qualityHint")).doubleValue(), 0.001);
        assertEquals(200, ((Number) reviewSignals.get("latencyHintP50Ms")).longValue());
    }

    @Test
    void goals_and_constraints_in_extension() throws Exception {
        var vocab = new StubVocabularyRegistry(Map.of());
        var pipeline = new EidosRenderPipeline(vocab, stubTemplateRegistry(), mapper);
        var emitter = new A2ACardEmitter(pipeline, vocab, null, noOpSigner(), mapper);

        var descriptor = AgentDescriptor.builder()
                .agentId("test").name("Test").version("1.0").tenancyId("test")
                .slot("reviewer")
                .capabilities(List.of(AgentCapability.builder().name("test").build()))
                .goals(List.of(new AgentGoal("g1", "Goal one",
                        GoalPriority.PRIMARY, Visibility.PUBLIC, List.of(), Map.of())))
                .constraints(List.of(new AgentConstraint("c1", "Constraint one",
                        Visibility.PUBLIC, ConstraintSeverity.HARD)))
                .build();

        var card = emitter.emit(descriptor, defaultConfig());
        var json = A2ACardSerializer.toJson(card, mapper);
        var node = mapper.readTree(json);

        var ext = node.get("capabilities").get("extensions").get(0).get("data");
        assertTrue(ext.has("goals"));
        assertTrue(ext.has("constraints"));
        assertEquals("g1", ext.get("goals").get(0).get("name").asText());
        assertEquals("c1", ext.get("constraints").get(0).get("name").asText());
    }

    private A2AServerConfig defaultConfig() {
        return new A2AServerConfig(
                List.of(new A2AInterface("https://example.com/a2a",
                        ProtocolBinding.JSONRPC, "1.0", null)),
                false, false);
    }

    private DocumentSigningService noOpSigner() {
        return new DocumentSigningService() {
            @Override public Optional<DetachedSignature> signDetached(byte[] data, SigningIdentity identity) {
                return Optional.empty();
            }
            @Override public Optional<SignedDocument> signPdf(byte[] data, SigningIdentity identity) {
                return Optional.empty();
            }
        };
    }

    private TemplateRegistry stubTemplateRegistry() {
        return new TemplateRegistry() {
            @Override public void register(DescriptorTemplate t) {}
            @Override public Optional<DescriptorTemplate> resolve(String id) { return Optional.empty(); }
            @Override public List<DescriptorTemplate> all() { return List.of(); }
        };
    }
}
