package io.casehub.eidos.core.a2a;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

public final class A2ACardSerializer {

    private A2ACardSerializer() {}

    public static String toJson(A2AAgentCard card, ObjectMapper mapper) {
        try {
            return mapper.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(toJsonNode(card, mapper));
        } catch (Exception e) {
            throw new IllegalStateException("A2A card serialization failed", e);
        }
    }

    public static ObjectNode toJsonNode(A2AAgentCard card, ObjectMapper mapper) {
        var node = mapper.createObjectNode();
        node.put("name", card.name());
        node.put("description", card.description());
        node.put("version", card.version());

        var ifacesArray = node.putArray("supportedInterfaces");
        for (var iface : card.supportedInterfaces()) {
            var ifaceNode = ifacesArray.addObject();
            ifaceNode.put("url", iface.url());
            ifaceNode.put("protocolBinding", iface.protocolBinding().name());
            ifaceNode.put("protocolVersion", iface.protocolVersion());
            if (iface.tenant() != null) ifaceNode.put("tenant", iface.tenant());
        }

        var capsNode = node.putObject("capabilities");
        if (card.capabilities().streaming() != null)
            capsNode.put("streaming", card.capabilities().streaming());
        if (card.capabilities().pushNotifications() != null)
            capsNode.put("pushNotifications", card.capabilities().pushNotifications());
        capsNode.put("extendedAgentCard", card.capabilities().extendedAgentCard());
        if (!card.capabilities().extensions().isEmpty()) {
            var extArray = capsNode.putArray("extensions");
            for (var ext : card.capabilities().extensions()) {
                extArray.add(mapper.valueToTree(ext));
            }
        }

        addStringArray(node, "defaultInputModes", card.defaultInputModes());
        addStringArray(node, "defaultOutputModes", card.defaultOutputModes());

        var skillsArray = node.putArray("skills");
        for (var skill : card.skills()) {
            var skillNode = skillsArray.addObject();
            skillNode.put("id", skill.id());
            skillNode.put("name", skill.name());
            skillNode.put("description", skill.description());
            addStringArray(skillNode, "tags", skill.tags());
            if (!skill.inputModes().isEmpty())
                addStringArray(skillNode, "inputModes", skill.inputModes());
            if (!skill.outputModes().isEmpty())
                addStringArray(skillNode, "outputModes", skill.outputModes());
        }

        if (card.provider() != null) {
            var provNode = node.putObject("provider");
            provNode.put("organization", card.provider().organization());
        }

        if (!card.signatures().isEmpty()) {
            var sigArray = node.putArray("signatures");
            for (var sig : card.signatures()) {
                var sigNode = sigArray.addObject();
                sigNode.put("protected", sig.protectedHeader());
                sigNode.put("signature", sig.signature());
            }
        }

        return node;
    }

    private static void addStringArray(ObjectNode parent, String key,
                                        java.util.List<String> values) {
        var arr = parent.putArray(key);
        values.forEach(arr::add);
    }
}
