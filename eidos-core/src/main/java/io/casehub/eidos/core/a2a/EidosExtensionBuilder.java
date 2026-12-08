package io.casehub.eidos.core.a2a;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.casehub.eidos.api.AgentCapability;
import io.casehub.eidos.api.AgentDescriptor;
import io.casehub.eidos.api.SystemPromptRenderer.RenderFormat;
import io.casehub.eidos.core.renderer.EidosRenderPipeline;

import java.util.LinkedHashMap;
import java.util.Map;

public final class EidosExtensionBuilder {

    private EidosExtensionBuilder() {}

    @SuppressWarnings("unchecked")
    public static Map<String, Object> build(AgentDescriptor descriptor,
                                             EidosRenderPipeline pipeline,
                                             ObjectMapper mapper) {
        ObjectNode payload = pipeline.buildDescriptorPayload(descriptor, RenderFormat.A2A_CARD);
        Map<String, Object> fullMap = mapper.convertValue(payload, Map.class);

        var ext = new LinkedHashMap<String, Object>();
        ext.put("schemaVersion", "1.0");

        if (descriptor.slot() != null) {
            var slotMap = new LinkedHashMap<String, Object>();
            slotMap.put("value", descriptor.slot());
            copyIfPresent(fullMap, slotMap, "slotLabel", "label");
            copyIfPresent(fullMap, slotMap, "slotVocabularyName", "vocabularyName");
            ext.put("slot", slotMap);
        }

        copyIfPresent(fullMap, ext, "avatar");
        copyIfPresent(fullMap, ext, "archetype");
        copyIfPresent(fullMap, ext, "disposition");
        copyIfPresent(fullMap, ext, "dispositionProfile");
        copyIfPresent(fullMap, ext, "frameworks");
        copyIfPresent(fullMap, ext, "goals");
        copyIfPresent(fullMap, ext, "constraints");
        copyIfPresent(fullMap, ext, "providerConfigs");

        if (descriptor.capabilities() != null && !descriptor.capabilities().isEmpty()) {
            var routing = new LinkedHashMap<String, Object>();
            for (AgentCapability cap : descriptor.capabilities()) {
                var signals = new LinkedHashMap<String, Object>();
                if (cap.qualityHint() != null) signals.put("qualityHint", cap.qualityHint());
                if (cap.latencyHintP50Ms() != null) signals.put("latencyHintP50Ms", cap.latencyHintP50Ms());
                if (cap.costHint() != null) signals.put("costHint", cap.costHint());
                if (cap.epistemicDomains() != null && !cap.epistemicDomains().isEmpty()) {
                    signals.put("epistemicDomains", new LinkedHashMap<>(cap.epistemicDomains()));
                }
                if (!signals.isEmpty()) {
                    routing.put(cap.name(), signals);
                }
            }
            if (!routing.isEmpty()) {
                ext.put("routingSignals", routing);
            }
        }

        return ext;
    }

    private static void copyIfPresent(Map<String, Object> src,
                                       Map<String, Object> dest,
                                       String key) {
        if (src.containsKey(key) && src.get(key) != null) {
            dest.put(key, src.get(key));
        }
    }

    private static void copyIfPresent(Map<String, Object> src,
                                       Map<String, Object> dest,
                                       String srcKey, String destKey) {
        if (src.containsKey(srcKey) && src.get(srcKey) != null) {
            dest.put(destKey, src.get(srcKey));
        }
    }
}
