package io.casehub.eidos.vocab;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InteractionTypeTermTest {

    @Test
    void uri_constant_is_defined() {
        assertThat(InteractionTypeTerm.URI)
            .isEqualTo("urn:casehub:vocab:interaction-type");
    }

    @Test
    void all_concrete_terms_present() {
        var values = new String[] {
            InteractionTypeTerm.QUERY.value(),
            InteractionTypeTerm.COMMAND.value(),
            InteractionTypeTerm.RESPONSE.value(),
            InteractionTypeTerm.STATUS.value(),
            InteractionTypeTerm.DECLINE.value(),
            InteractionTypeTerm.HANDOFF.value(),
            InteractionTypeTerm.DONE.value(),
            InteractionTypeTerm.FAILURE.value(),
            InteractionTypeTerm.PROPOSE.value(),
            InteractionTypeTerm.JUDGMENT.value(),
            InteractionTypeTerm.EVENT.value()
        };
        assertThat(values).contains(
            "query", "command", "response", "status", "decline",
            "handoff", "done", "failure", "propose", "judgment", "event");
    }

    @Test
    void searle_category_terms_present() {
        assertThat(InteractionTypeTerm.DIRECTIVE.value()).isEqualTo("directive");
        assertThat(InteractionTypeTerm.ASSERTIVE.value()).isEqualTo("assertive");
        assertThat(InteractionTypeTerm.COMMISSIVE.value()).isEqualTo("commissive");
        assertThat(InteractionTypeTerm.DECLARATIVE.value()).isEqualTo("declarative");
    }

    @Test
    void query_specializes_directive() {
        assertThat(InteractionTypeTerm.QUERY.specializes())
            .containsExactly(InteractionTypeTerm.DIRECTIVE);
    }

    @Test
    void command_specializes_directive() {
        assertThat(InteractionTypeTerm.COMMAND.specializes())
            .containsExactly(InteractionTypeTerm.DIRECTIVE);
    }

    @Test
    void response_specializes_assertive() {
        assertThat(InteractionTypeTerm.RESPONSE.specializes())
            .containsExactly(InteractionTypeTerm.ASSERTIVE);
    }

    @Test
    void status_specializes_assertive() {
        assertThat(InteractionTypeTerm.STATUS.specializes())
            .containsExactly(InteractionTypeTerm.ASSERTIVE);
    }

    @Test
    void decline_specializes_assertive() {
        assertThat(InteractionTypeTerm.DECLINE.specializes())
            .containsExactly(InteractionTypeTerm.ASSERTIVE);
    }

    @Test
    void propose_specializes_commissive() {
        assertThat(InteractionTypeTerm.PROPOSE.specializes())
            .containsExactly(InteractionTypeTerm.COMMISSIVE);
    }

    @Test
    void judgment_specializes_commissive() {
        assertThat(InteractionTypeTerm.JUDGMENT.specializes())
            .containsExactly(InteractionTypeTerm.COMMISSIVE);
    }

    @Test
    void handoff_specializes_declarative() {
        assertThat(InteractionTypeTerm.HANDOFF.specializes())
            .containsExactly(InteractionTypeTerm.DECLARATIVE);
    }

    @Test
    void done_specializes_declarative() {
        assertThat(InteractionTypeTerm.DONE.specializes())
            .containsExactly(InteractionTypeTerm.DECLARATIVE);
    }

    @Test
    void failure_specializes_declarative() {
        assertThat(InteractionTypeTerm.FAILURE.specializes())
            .containsExactly(InteractionTypeTerm.DECLARATIVE);
    }

    @Test
    void root_terms_have_no_specializations() {
        assertThat(InteractionTypeTerm.DIRECTIVE.specializes()).isEmpty();
        assertThat(InteractionTypeTerm.ASSERTIVE.specializes()).isEmpty();
        assertThat(InteractionTypeTerm.COMMISSIVE.specializes()).isEmpty();
        assertThat(InteractionTypeTerm.DECLARATIVE.specializes()).isEmpty();
        assertThat(InteractionTypeTerm.EVENT.specializes()).isEmpty();
    }
}
