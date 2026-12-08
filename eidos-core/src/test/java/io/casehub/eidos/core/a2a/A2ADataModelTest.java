package io.casehub.eidos.core.a2a;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class A2ADataModelTest {

    @Test
    void serverConfig_requires_at_least_one_interface() {
        var iface = new A2AInterface("https://example.com/a2a",
                ProtocolBinding.JSONRPC, "1.0", null);
        var config = new A2AServerConfig(List.of(iface), false, false);
        assertEquals(1, config.interfaces().size());
        assertThrows(IllegalArgumentException.class,
                () -> new A2AServerConfig(List.of(), false, false));
    }

    @Test
    void skill_requires_id_name_description_tags() {
        var skill = new A2ASkill("code-review", "code-review",
                "Reviews code", List.of("review"), List.of(), List.of());
        assertEquals("code-review", skill.id());
        assertThrows(NullPointerException.class,
                () -> new A2ASkill(null, "x", "x", List.of("t"), List.of(), List.of()));
        assertThrows(NullPointerException.class,
                () -> new A2ASkill("x", null, "x", List.of("t"), List.of(), List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new A2ASkill("x", "x", "x", List.of(), List.of(), List.of()));
    }

    @Test
    void agentCard_requires_all_mandatory_fields() {
        var iface = new A2AInterface("https://example.com/a2a",
                ProtocolBinding.JSONRPC, "1.0", null);
        var caps = new A2ACapabilities(false, false, true, List.of());
        var skill = new A2ASkill("test", "test", "A test skill",
                List.of("test"), List.of(), List.of());
        var card = new A2AAgentCard("Test Agent", "A test agent", "1.0",
                List.of(iface), caps,
                List.of("text/plain"), List.of("text/plain"),
                List.of(skill), null, List.of());
        assertEquals("Test Agent", card.name());
        assertEquals("A test agent", card.description());
    }

    @Test
    void protocolBinding_values() {
        assertEquals(3, ProtocolBinding.values().length);
        assertNotNull(ProtocolBinding.JSONRPC);
        assertNotNull(ProtocolBinding.GRPC);
        assertNotNull(ProtocolBinding.HTTP_JSON);
    }

    @Test
    void interface_requires_url_binding_version() {
        assertThrows(NullPointerException.class,
                () -> new A2AInterface(null, ProtocolBinding.JSONRPC, "1.0", null));
        assertThrows(NullPointerException.class,
                () -> new A2AInterface("https://x.com", null, "1.0", null));
        assertThrows(NullPointerException.class,
                () -> new A2AInterface("https://x.com", ProtocolBinding.JSONRPC, null, null));
    }

    @Test
    void agentCard_signatures_default_to_empty() {
        var iface = new A2AInterface("https://example.com/a2a",
                ProtocolBinding.JSONRPC, "1.0", null);
        var caps = new A2ACapabilities(null, null, true, List.of());
        var skill = new A2ASkill("t", "t", "d", List.of("t"), List.of(), List.of());
        var card = new A2AAgentCard("Test", "desc", "1.0",
                List.of(iface), caps, List.of("text/plain"), List.of("text/plain"),
                List.of(skill), null, null);
        assertNotNull(card.signatures());
        assertTrue(card.signatures().isEmpty());
    }

    @Test
    void capabilities_extensions_default_to_empty() {
        var caps = new A2ACapabilities(null, null, false, null);
        assertNotNull(caps.extensions());
        assertTrue(caps.extensions().isEmpty());
    }
}
