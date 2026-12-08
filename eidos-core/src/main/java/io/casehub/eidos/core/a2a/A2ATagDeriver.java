package io.casehub.eidos.core.a2a;

import io.casehub.eidos.api.AgentCapability;
import io.casehub.eidos.api.VocabularyRegistry;
import io.casehub.eidos.api.VocabularyTerm;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

public final class A2ATagDeriver {

    static final int MAX_ANCESTOR_DEPTH = 3;

    private A2ATagDeriver() {}

    public static List<String> deriveTags(AgentCapability capability,
                                           VocabularyRegistry vocab) {
        var tags = new LinkedHashSet<String>();
        tags.add(capability.name());

        if (capability.capabilityVocabulary() != null
                && vocab.isRegistered(capability.capabilityVocabulary())) {
            var ancestors = vocab.ancestors(
                    capability.capabilityVocabulary(), capability.name());
            int count = 0;
            for (var ancestor : ancestors) {
                if (count >= MAX_ANCESTOR_DEPTH) break;
                tags.add(ancestor.value());
                count++;
            }
        }

        if (capability.epistemicDomains() != null) {
            tags.addAll(capability.epistemicDomains().keySet());
        }

        return new ArrayList<>(tags);
    }
}
