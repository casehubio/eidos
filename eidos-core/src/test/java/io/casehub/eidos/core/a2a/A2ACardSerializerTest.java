package io.casehub.eidos.core.a2a;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class A2ACardSerializerTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void serializes_required_fields() throws Exception {
        var card = minimalCard();
        var json = A2ACardSerializer.toJson(card, mapper);
        var node = mapper.readTree(json);

        assertTrue(node.has("name"));
        assertTrue(node.has("description"));
        assertTrue(node.has("version"));
        assertTrue(node.has("supportedInterfaces"));
        assertTrue(node.has("capabilities"));
        assertTrue(node.has("defaultInputModes"));
        assertTrue(node.has("defaultOutputModes"));
        assertTrue(node.has("skills"));
    }

    @Test
    void interface_uses_correct_field_names() throws Exception {
        var card = minimalCard();
        var json = A2ACardSerializer.toJson(card, mapper);
        var node = mapper.readTree(json);

        var iface = node.get("supportedInterfaces").get(0);
        assertTrue(iface.has("url"));
        assertTrue(iface.has("protocolBinding"));
        assertTrue(iface.has("protocolVersion"));
    }

    @Test
    void omits_null_optional_fields() throws Exception {
        var card = minimalCard();
        var json = A2ACardSerializer.toJson(card, mapper);
        var node = mapper.readTree(json);

        assertFalse(node.has("provider"));
        assertFalse(node.has("signatures"));
    }

    @Test
    void includes_provider_when_present() throws Exception {
        var card = new A2AAgentCard("Test", "desc", "1.0",
                List.of(new A2AInterface("https://x.com", ProtocolBinding.JSONRPC, "1.0", null)),
                new A2ACapabilities(null, null, true, List.of()),
                List.of("text/plain"), List.of("text/plain"),
                List.of(new A2ASkill("t", "t", "d", List.of("t"), List.of(), List.of())),
                new A2AProvider("Acme"), List.of());
        var json = A2ACardSerializer.toJson(card, mapper);
        var node = mapper.readTree(json);

        assertTrue(node.has("provider"));
        assertEquals("Acme", node.get("provider").get("organization").asText());
    }

    @Test
    void extensions_nested_under_capabilities() throws Exception {
        var ext = new LinkedHashMap<String, Object>();
        ext.put("name", "casehub-eidos");
        ext.put("data", Map.of("schemaVersion", "1.0"));
        var card = new A2AAgentCard("Test", "desc", "1.0",
                List.of(new A2AInterface("https://x.com", ProtocolBinding.JSONRPC, "1.0", null)),
                new A2ACapabilities(null, null, true, List.of(ext)),
                List.of("text/plain"), List.of("text/plain"),
                List.of(new A2ASkill("t", "t", "d", List.of("t"), List.of(), List.of())),
                null, List.of());
        var json = A2ACardSerializer.toJson(card, mapper);
        var node = mapper.readTree(json);

        var caps = node.get("capabilities");
        assertTrue(caps.has("extendedAgentCard"));
        assertTrue(caps.get("extendedAgentCard").asBoolean());
        assertTrue(caps.has("extensions"));
        assertEquals("casehub-eidos", caps.get("extensions").get(0).get("name").asText());
    }

    @Test
    void signatures_included_when_present() throws Exception {
        var card = new A2AAgentCard("Test", "desc", "1.0",
                List.of(new A2AInterface("https://x.com", ProtocolBinding.JSONRPC, "1.0", null)),
                new A2ACapabilities(null, null, true, List.of()),
                List.of("text/plain"), List.of("text/plain"),
                List.of(new A2ASkill("t", "t", "d", List.of("t"), List.of(), List.of())),
                null, List.of(new A2ASignature("eyJhbGciOiJSUzI1NiJ9", "c2lnbmF0dXJl")));
        var json = A2ACardSerializer.toJson(card, mapper);
        var node = mapper.readTree(json);

        assertTrue(node.has("signatures"));
        assertEquals("eyJhbGciOiJSUzI1NiJ9", node.get("signatures").get(0).get("protected").asText());
    }

    @Test
    void skill_io_modes_omitted_when_empty() throws Exception {
        var card = minimalCard();
        var json = A2ACardSerializer.toJson(card, mapper);
        var node = mapper.readTree(json);

        var skill = node.get("skills").get(0);
        assertFalse(skill.has("inputModes"));
        assertFalse(skill.has("outputModes"));
    }

    private A2AAgentCard minimalCard() {
        return new A2AAgentCard("Test", "A test agent", "1.0",
                List.of(new A2AInterface("https://example.com/a2a",
                        ProtocolBinding.JSONRPC, "1.0", null)),
                new A2ACapabilities(null, null, true, List.of()),
                List.of("text/plain"), List.of("text/plain"),
                List.of(new A2ASkill("test", "test", "A test skill",
                        List.of("test"), List.of(), List.of())),
                null, List.of());
    }
}
