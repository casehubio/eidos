package io.casehub.eidos.core.a2a;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.model.chat.ChatModel;
import io.casehub.eidos.api.AgentCapability;
import io.casehub.eidos.api.AgentDescriptor;
import io.casehub.eidos.api.VocabularyRegistry;
import io.casehub.eidos.core.renderer.EidosRenderPipeline;
import io.casehub.platform.api.signing.document.DocumentSigningService;
import io.casehub.platform.api.signing.document.SigningIdentity;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;

public class A2ACardEmitter {

    private final EidosRenderPipeline pipeline;
    private final VocabularyRegistry vocab;
    private final ChatModel llm;
    private final DocumentSigningService signer;
    private final ObjectMapper mapper;

    public A2ACardEmitter(EidosRenderPipeline pipeline,
                          VocabularyRegistry vocab,
                          ChatModel llm,
                          DocumentSigningService signer,
                          ObjectMapper mapper) {
        this.pipeline = pipeline;
        this.vocab = vocab;
        this.llm = llm;
        this.signer = signer;
        this.mapper = mapper;
    }

    public A2AAgentCard emit(AgentDescriptor descriptor,
                              A2AServerConfig serverConfig) {
        var description = A2ADescriptionSynthesizer.synthesize(descriptor, llm);
        var skills = mapSkills(descriptor);
        var inputModes = aggregateModes(descriptor, true);
        var outputModes = aggregateModes(descriptor, false);

        var extensionData = EidosExtensionBuilder.build(descriptor, pipeline, mapper);
        var extension = new LinkedHashMap<String, Object>();
        extension.put("name", "casehub-eidos");
        extension.put("data", extensionData);

        var capabilities = new A2ACapabilities(
                serverConfig.streaming() ? true : null,
                serverConfig.pushNotifications() ? true : null,
                true,
                List.of(extension));

        var provider = descriptor.provider() != null
                ? new A2AProvider(descriptor.provider()) : null;

        var card = new A2AAgentCard(
                descriptor.name(),
                description,
                descriptor.version() != null ? descriptor.version() : "0.1",
                new ArrayList<>(serverConfig.interfaces()),
                capabilities,
                inputModes.isEmpty() ? List.of("text/plain") : inputModes,
                outputModes.isEmpty() ? List.of("text/plain") : outputModes,
                skills,
                provider,
                List.of());

        var signatures = sign(card, descriptor);
        if (signatures.isEmpty()) {
            return card;
        }
        return new A2AAgentCard(
                card.name(), card.description(), card.version(),
                card.supportedInterfaces(), card.capabilities(),
                card.defaultInputModes(), card.defaultOutputModes(),
                card.skills(), card.provider(), signatures);
    }

    private List<A2ASkill> mapSkills(AgentDescriptor descriptor) {
        if (descriptor.capabilities() == null || descriptor.capabilities().isEmpty()) {
            return List.of();
        }
        return descriptor.capabilities().stream().map(cap -> {
            var tags = A2ATagDeriver.deriveTags(cap, vocab);
            var desc = cap.description() != null ? cap.description()
                    : "Capability: " + cap.name();
            var inModes = cap.inputTypes() != null
                    ? cap.inputTypes().stream().map(A2AMimeMapper::toMimeType).toList()
                    : List.<String>of();
            var outModes = cap.outputTypes() != null
                    ? cap.outputTypes().stream().map(A2AMimeMapper::toMimeType).toList()
                    : List.<String>of();
            return new A2ASkill(cap.name(), cap.name(), desc, tags, inModes, outModes);
        }).toList();
    }

    private List<String> aggregateModes(AgentDescriptor descriptor, boolean input) {
        if (descriptor.capabilities() == null) return List.of();
        return descriptor.capabilities().stream()
                .flatMap(cap -> {
                    var types = input ? cap.inputTypes() : cap.outputTypes();
                    return types != null ? types.stream() : java.util.stream.Stream.empty();
                })
                .map(A2AMimeMapper::toMimeType)
                .distinct()
                .collect(Collectors.toList());
    }

    private List<A2ASignature> sign(A2AAgentCard card, AgentDescriptor descriptor) {
        try {
            var json = A2ACardSerializer.toJson(card, mapper);
            var canonical = json.getBytes(StandardCharsets.UTF_8);
            var identity = new SigningIdentity(
                    descriptor.agentId(),
                    descriptor.tenancyId());
            var sig = signer.signDetached(canonical, identity);
            return sig.map(s -> List.of(new A2ASignature(
                    Base64.getUrlEncoder().withoutPadding()
                            .encodeToString("{\"alg\":\"RS256\"}".getBytes(StandardCharsets.UTF_8)),
                    Base64.getUrlEncoder().withoutPadding()
                            .encodeToString(s.signatureBytes())
            ))).orElse(List.of());
        } catch (Exception e) {
            return List.of();
        }
    }
}
