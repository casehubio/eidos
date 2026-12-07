package io.casehub.eidos.examples;

import io.casehub.eidos.api.AgentCapability;
import io.casehub.eidos.api.AgentDescriptor;
import io.casehub.eidos.api.AgentQuery;
import io.casehub.eidos.api.AgentRegistry;
import io.casehub.eidos.api.AgentValidationException;
import io.casehub.eidos.api.VocabularyRegistry;
import io.casehub.eidos.api.CapabilityVocabularyValidator;
import io.casehub.eidos.vocab.InteractionTypeTerm;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatNoException;

@QuarkusTest
class InteractionTypeIntegrationTest {

    @Inject VocabularyRegistry vocabularyRegistry;
    @Inject AgentRegistry agentRegistry;

    @Test
    void interaction_type_vocabulary_is_registered() {
        assertThat(vocabularyRegistry.isRegistered(InteractionTypeTerm.URI)).isTrue();
    }

    @Test
    void query_resolves_in_registry() {
        assertThat(vocabularyRegistry.resolve(InteractionTypeTerm.URI, "query")).isPresent();
    }

    @Test
    void subsumption_via_specializes_works() {
        var directive = vocabularyRegistry.resolve(InteractionTypeTerm.URI, "directive");
        assertThat(directive).isPresent();
        var query = vocabularyRegistry.resolve(InteractionTypeTerm.URI, "query");
        assertThat(query).isPresent();
        assertThat(vocabularyRegistry.match(InteractionTypeTerm.URI, "query", "directive"))
            .isNotNull();
    }

    @Test
    void valid_interaction_terms_pass_validation() {
        var descriptor = AgentDescriptor.builder()
            .agentId("interaction-test-valid")
            .tenancyId("test")
            .name("Interaction Test Agent")
            .slot("reviewer")
            .capabilities(List.of(
                AgentCapability.builder()
                    .name("review")
                    .supportedInteractions(List.of("query", "response", "judgment"))
                    .build()))
            .build();
        assertThatNoException().isThrownBy(() ->
            CapabilityVocabularyValidator.validate(descriptor, vocabularyRegistry));
    }

    @Test
    void invalid_interaction_term_rejected() {
        var descriptor = AgentDescriptor.builder()
            .agentId("interaction-test-invalid")
            .tenancyId("test")
            .name("Invalid Interaction Agent")
            .slot("reviewer")
            .capabilities(List.of(
                AgentCapability.builder()
                    .name("review")
                    .supportedInteractions(List.of("query", "made-up-type"))
                    .build()))
            .build();
        assertThatThrownBy(() ->
            CapabilityVocabularyValidator.validate(descriptor, vocabularyRegistry))
            .isInstanceOf(AgentValidationException.class)
            .hasMessageContaining("made-up-type");
    }

    @Test
    void agent_with_interactions_registers_and_queries() {
        var descriptor = AgentDescriptor.builder()
            .agentId("interaction-review-agent")
            .tenancyId("interaction-test")
            .name("Review Agent")
            .slot("reviewer")
            .capabilities(List.of(
                AgentCapability.builder()
                    .name("code-review")
                    .supportedInteractions(List.of("query", "response", "judgment"))
                    .build()))
            .build();

        agentRegistry.register(descriptor);

        var matches = agentRegistry.find(
            AgentQuery.byCapability("code-review", "interaction-test"));
        assertThat(matches).hasSize(1);
        assertThat(matches.get(0).descriptor().capabilities().get(0).supportedInteractions())
            .containsExactly("query", "response", "judgment");
    }

    @Test
    void searle_category_terms_resolve() {
        for (String category : List.of("directive", "assertive", "commissive", "declarative")) {
            assertThat(vocabularyRegistry.resolve(InteractionTypeTerm.URI, category))
                .as("Searle category '%s' should resolve", category)
                .isPresent();
        }
    }

    @Test
    void all_concrete_terms_resolve() {
        for (String term : List.of("query", "command", "response", "status", "decline",
                                    "propose", "judgment", "handoff", "done", "failure", "event")) {
            assertThat(vocabularyRegistry.resolve(InteractionTypeTerm.URI, term))
                .as("Concrete term '%s' should resolve", term)
                .isPresent();
        }
    }
}
