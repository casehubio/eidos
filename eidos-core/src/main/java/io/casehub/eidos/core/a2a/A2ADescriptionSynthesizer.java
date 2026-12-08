package io.casehub.eidos.core.a2a;

import dev.langchain4j.model.chat.ChatModel;
import io.casehub.eidos.api.AgentCapability;
import io.casehub.eidos.api.AgentDescriptor;

import java.util.stream.Collectors;

public final class A2ADescriptionSynthesizer {

    private static final int MAX_BRIEFING_LENGTH = 200;

    private A2ADescriptionSynthesizer() {}

    public static String synthesize(AgentDescriptor descriptor, ChatModel llm) {
        if (descriptor.briefing() != null
                && !descriptor.briefing().isBlank()
                && descriptor.briefing().length() <= MAX_BRIEFING_LENGTH) {
            return descriptor.briefing();
        }
        if (llm != null && descriptor.briefing() != null && !descriptor.briefing().isBlank()) {
            var generated = generateWithLlm(llm, descriptor);
            if (generated != null && !generated.isBlank()) {
                return generated;
            }
        }
        return structuralFallback(descriptor);
    }

    private static String generateWithLlm(ChatModel llm, AgentDescriptor descriptor) {
        try {
            var prompt = "Write a one-sentence description of an AI agent with these traits: "
                    + "role=" + descriptor.slot()
                    + (descriptor.archetype() != null ? ", archetype=" + descriptor.archetype() : "")
                    + ", briefing=" + descriptor.briefing()
                    + ". Capabilities: " + descriptor.capabilities().stream()
                            .map(AgentCapability::name).collect(Collectors.joining(", "))
                    + ". Write in third person. One sentence only. No quotes.";
            var response = llm.chat(prompt);
            return response.trim();
        } catch (Exception e) {
            return null;
        }
    }

    static String structuralFallback(AgentDescriptor descriptor) {
        var sb = new StringBuilder("A ");
        sb.append(descriptor.slot()).append(" agent");
        if (descriptor.capabilities() != null && !descriptor.capabilities().isEmpty()) {
            sb.append(" with ");
            sb.append(descriptor.capabilities().stream()
                    .map(AgentCapability::name)
                    .collect(Collectors.joining(", ")));
            sb.append(descriptor.capabilities().size() == 1 ? " capability" : " capabilities");
        }
        if (descriptor.archetype() != null) {
            sb.append(", embodying the ").append(descriptor.archetype()).append(" archetype");
        }
        sb.append(".");
        return sb.toString();
    }
}
