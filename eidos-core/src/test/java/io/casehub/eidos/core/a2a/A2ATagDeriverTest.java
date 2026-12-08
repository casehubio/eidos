package io.casehub.eidos.core.a2a;

import io.casehub.eidos.api.AgentCapability;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class A2ATagDeriverTest {

    @Test
    void capability_name_always_included_as_tag() {
        var cap = AgentCapability.builder().name("code-review").build();
        var tags = A2ATagDeriver.deriveTags(cap, new StubVocabularyRegistry(Map.of()));
        assertTrue(tags.contains("code-review"));
    }

    @Test
    void epistemic_domains_added_as_tags() {
        var cap = AgentCapability.builder().name("review")
                .epistemicDomains(Map.of("java", 0.95, "rust", 0.3)).build();
        var tags = A2ATagDeriver.deriveTags(cap, new StubVocabularyRegistry(Map.of()));
        assertTrue(tags.contains("java"));
        assertTrue(tags.contains("rust"));
        assertTrue(tags.contains("review"));
    }

    @Test
    void vocabulary_ancestors_limited_to_depth_3() {
        var cap = AgentCapability.builder().name("java-code-review")
                .capabilityVocabulary("urn:test:vocab").build();
        var registry = new StubVocabularyRegistry(Map.of(
                "urn:test:vocab:java-code-review",
                List.of("code-review", "review", "analysis", "assessment", "root")));
        var tags = A2ATagDeriver.deriveTags(cap, registry);
        assertTrue(tags.contains("java-code-review"));
        assertTrue(tags.contains("code-review"));
        assertTrue(tags.contains("review"));
        assertTrue(tags.contains("analysis"));
        assertFalse(tags.contains("assessment"));
        assertFalse(tags.contains("root"));
    }

    @Test
    void tags_deduplicated() {
        var cap = AgentCapability.builder().name("review")
                .capabilityVocabulary("urn:test:vocab")
                .epistemicDomains(Map.of("review", 1.0)).build();
        var registry = new StubVocabularyRegistry(Map.of());
        var tags = A2ATagDeriver.deriveTags(cap, registry);
        assertEquals(1, tags.stream().filter(t -> t.equals("review")).count());
    }

    @Test
    void no_vocabulary_grounding_uses_name_only() {
        var cap = AgentCapability.builder().name("custom-skill").build();
        var tags = A2ATagDeriver.deriveTags(cap, new StubVocabularyRegistry(Map.of()));
        assertEquals(List.of("custom-skill"), tags);
    }
}
