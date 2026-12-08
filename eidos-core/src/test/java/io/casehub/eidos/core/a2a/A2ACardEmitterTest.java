package io.casehub.eidos.core.a2a;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.casehub.eidos.api.AgentCapability;
import io.casehub.eidos.api.AgentDescriptor;
import io.casehub.eidos.api.DescriptorTemplate;
import io.casehub.eidos.api.TemplateRegistry;
import io.casehub.eidos.core.renderer.EidosRenderPipeline;
import io.casehub.platform.api.signing.document.DetachedSignature;
import io.casehub.platform.api.signing.document.DocumentSigningService;
import io.casehub.platform.api.signing.document.SignedDocument;
import io.casehub.platform.api.signing.document.SigningIdentity;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class A2ACardEmitterTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void emit_produces_spec_compliant_card() {
        var emitter = createEmitter(noOpSigner());
        var descriptor = descriptorWithCaps("code-review");
        var config = defaultConfig();

        var card = emitter.emit(descriptor, config);

        assertEquals("Test Agent", card.name());
        assertNotNull(card.description());
        assertFalse(card.description().isBlank());
        assertEquals("1.0", card.version());
        assertEquals(1, card.supportedInterfaces().size());
        assertTrue(card.capabilities().extendedAgentCard());
        assertFalse(card.skills().isEmpty());
        assertEquals("code-review", card.skills().getFirst().id());
        assertTrue(card.signatures().isEmpty());
    }

    @Test
    void emit_maps_capabilities_to_skills() {
        var emitter = createEmitter(noOpSigner());
        var cap = AgentCapability.builder().name("estimation")
                .description("Estimates effort")
                .inputTypes(List.of("text"))
                .outputTypes(List.of("json"))
                .build();
        var descriptor = descriptorWith(List.of(cap));
        var config = defaultConfig();

        var card = emitter.emit(descriptor, config);

        assertEquals(1, card.skills().size());
        var skill = card.skills().getFirst();
        assertEquals("estimation", skill.id());
        assertEquals("estimation", skill.name());
        assertEquals("Estimates effort", skill.description());
        assertTrue(skill.tags().contains("estimation"));
    }

    @Test
    void emit_aggregates_input_output_modes() {
        var cap1 = AgentCapability.builder().name("review")
                .inputTypes(List.of("code", "text")).outputTypes(List.of("json")).build();
        var cap2 = AgentCapability.builder().name("plan")
                .inputTypes(List.of("text")).outputTypes(List.of("text", "json")).build();
        var descriptor = descriptorWith(List.of(cap1, cap2));
        var emitter = createEmitter(noOpSigner());

        var card = emitter.emit(descriptor, defaultConfig());

        assertTrue(card.defaultInputModes().contains("text/plain"));
        assertTrue(card.defaultOutputModes().contains("application/json"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void emit_includes_extension_block() {
        var emitter = createEmitter(noOpSigner());
        var cap = AgentCapability.builder().name("review")
                .qualityHint(0.9).build();
        var descriptor = descriptorWith(List.of(cap));

        var card = emitter.emit(descriptor, defaultConfig());

        assertFalse(card.capabilities().extensions().isEmpty());
        var ext = (Map<String, Object>) card.capabilities().extensions().getFirst();
        assertEquals("casehub-eidos", ext.get("name"));
        var data = (Map<String, Object>) ext.get("data");
        assertEquals("1.0", data.get("schemaVersion"));
    }

    @Test
    void emit_includes_provider_when_present() {
        var descriptor = AgentDescriptor.builder()
                .agentId("test").name("Test Agent").version("1.0")
                .provider("Acme Inc").tenancyId("test").slot("reviewer")
                .capabilities(List.of(AgentCapability.builder().name("test").build()))
                .build();
        var emitter = createEmitter(noOpSigner());

        var card = emitter.emit(descriptor, defaultConfig());

        assertNotNull(card.provider());
        assertEquals("Acme Inc", card.provider().organization());
    }

    @Test
    void emit_signs_when_signer_available() {
        DocumentSigningService signer = new DocumentSigningService() {
            @Override public Optional<DetachedSignature> signDetached(byte[] data, SigningIdentity identity) {
                return Optional.of(new DetachedSignature(new byte[]{1, 2, 3}, "CN=test",
                        Instant.now(), "key-1", null));
            }
            @Override public Optional<SignedDocument> signPdf(byte[] data, SigningIdentity identity) {
                return Optional.empty();
            }
        };
        var emitter = createEmitter(signer);
        var descriptor = descriptorWithCaps("test");

        var card = emitter.emit(descriptor, defaultConfig());

        assertFalse(card.signatures().isEmpty());
        assertNotNull(card.signatures().getFirst().protectedHeader());
        assertNotNull(card.signatures().getFirst().signature());
    }

    @Test
    void emit_defaults_version_when_null() {
        var descriptor = AgentDescriptor.builder()
                .agentId("test").name("Test").tenancyId("test")
                .slot("reviewer")
                .capabilities(List.of(AgentCapability.builder().name("t").build()))
                .build();
        var emitter = createEmitter(noOpSigner());

        var card = emitter.emit(descriptor, defaultConfig());

        assertEquals("0.1", card.version());
    }

    @Test
    void emit_defaults_modes_when_no_types() {
        var descriptor = descriptorWithCaps("plain-skill");
        var emitter = createEmitter(noOpSigner());

        var card = emitter.emit(descriptor, defaultConfig());

        assertEquals(List.of("text/plain"), card.defaultInputModes());
        assertEquals(List.of("text/plain"), card.defaultOutputModes());
    }

    private A2ACardEmitter createEmitter(DocumentSigningService signer) {
        var vocab = new StubVocabularyRegistry(Map.of());
        var pipeline = new EidosRenderPipeline(vocab, stubTemplateRegistry(), mapper);
        return new A2ACardEmitter(pipeline, vocab, null, signer, mapper);
    }

    private A2AServerConfig defaultConfig() {
        return new A2AServerConfig(
                List.of(new A2AInterface("https://example.com/a2a",
                        ProtocolBinding.JSONRPC, "1.0", null)),
                false, false);
    }

    private AgentDescriptor descriptorWithCaps(String... capNames) {
        var caps = Arrays.stream(capNames)
                .map(n -> AgentCapability.builder().name(n).build())
                .toList();
        return descriptorWith(caps);
    }

    private AgentDescriptor descriptorWith(List<AgentCapability> caps) {
        return AgentDescriptor.builder()
                .agentId("test-agent").name("Test Agent").version("1.0").tenancyId("test")
                .slot("reviewer").capabilities(caps).build();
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
