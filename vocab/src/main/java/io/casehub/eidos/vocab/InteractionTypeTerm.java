package io.casehub.eidos.vocab;

import io.casehub.eidos.api.VocabularyMetadata;
import io.casehub.eidos.api.VocabularyTerm;

import java.util.List;

@VocabularyMetadata(uri = "urn:casehub:vocab:interaction-type",
                    name = "Interaction Type", version = "1.0",
                    description = "Speech act taxonomy for agent interaction types, grounded in Searle's illocutionary categories. Concrete terms specialise their Searle category, enabling subsumption matching.")
public enum InteractionTypeTerm implements VocabularyTerm {

    DIRECTIVE("directive", "Directive",
        "Getting someone to act or inform",
        List.of()),

    ASSERTIVE("assertive", "Assertive",
        "Committing to the truth of something",
        List.of()),

    COMMISSIVE("commissive", "Commissive",
        "Committing to a future action conditional on agreement",
        List.of()),

    DECLARATIVE("declarative", "Declarative",
        "Changing state by saying it",
        List.of("declaration")),

    QUERY("query", "Query",
        "Ask for information. Receiver must respond or decline",
        List.of("ask", "question")) {
        @Override public List<VocabularyTerm> specializes() {
            return List.of(DIRECTIVE);
        }
    },

    COMMAND("command", "Command",
        "Ask for action. Receiver must execute then report done or failure",
        List.of("request", "instruct")) {
        @Override public List<VocabularyTerm> specializes() {
            return List.of(DIRECTIVE);
        }
    },

    RESPONSE("response", "Response",
        "Answer a query. Discharges the query obligation",
        List.of("answer", "reply")) {
        @Override public List<VocabularyTerm> specializes() {
            return List.of(ASSERTIVE);
        }
    },

    STATUS("status", "Status",
        "Report progress on an open command. Extends the deadline window",
        List.of("progress", "update")) {
        @Override public List<VocabularyTerm> specializes() {
            return List.of(ASSERTIVE);
        }
    },

    DECLINE("decline", "Decline",
        "Refuse a query or command",
        List.of("refuse", "reject")) {
        @Override public List<VocabularyTerm> specializes() {
            return List.of(ASSERTIVE);
        }
    },

    PROPOSE("propose", "Propose",
        "Offer conditional commitment. Sender binds to action contingent on receiver acceptance",
        List.of("offer", "suggest")) {
        @Override public List<VocabularyTerm> specializes() {
            return List.of(COMMISSIVE);
        }
    },

    JUDGMENT("judgment", "Judgment",
        "Request a decision with evidence. Receiver must respond with decision and evidence, or decline",
        List.of("decide", "evaluate")) {
        @Override public List<VocabularyTerm> specializes() {
            return List.of(COMMISSIVE);
        }
    },

    HANDOFF("handoff", "Handoff",
        "Transfer obligation to named target. Original receiver is discharged",
        List.of("delegate", "transfer")) {
        @Override public List<VocabularyTerm> specializes() {
            return List.of(DECLARATIVE);
        }
    },

    DONE("done", "Done",
        "Signal successful completion of a command",
        List.of("complete", "finished")) {
        @Override public List<VocabularyTerm> specializes() {
            return List.of(DECLARATIVE);
        }
    },

    FAILURE("failure", "Failure",
        "Signal unsuccessful termination of a command",
        List.of("fail", "error")) {
        @Override public List<VocabularyTerm> specializes() {
            return List.of(DECLARATIVE);
        }
    },

    EVENT("event", "Event",
        "Observer-only telemetry. No deontic footprint",
        List.of("telemetry", "notification"));

    public static final String URI = "urn:casehub:vocab:interaction-type";

    private final String value, label, description;
    private final List<String> aliases;

    InteractionTypeTerm(String value, String label, String description, List<String> aliases) {
        this.value = value;
        this.label = label;
        this.description = description;
        this.aliases = aliases;
    }

    @Override public String value()         { return value; }
    @Override public String label()         { return label; }
    @Override public String description()   { return description; }
    @Override public List<String> aliases() { return aliases; }
}
