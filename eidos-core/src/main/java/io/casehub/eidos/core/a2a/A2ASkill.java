package io.casehub.eidos.core.a2a;

import java.util.List;
import java.util.Objects;

public record A2ASkill(
        String id,
        String name,
        String description,
        List<String> tags,
        List<String> inputModes,
        List<String> outputModes
) {
    public A2ASkill {
        Objects.requireNonNull(id);
        Objects.requireNonNull(name);
        Objects.requireNonNull(description);
        Objects.requireNonNull(tags);
        tags = List.copyOf(tags);
        if (tags.isEmpty()) {
            throw new IllegalArgumentException("At least one tag required");
        }
        inputModes = inputModes != null ? List.copyOf(inputModes) : List.of();
        outputModes = outputModes != null ? List.copyOf(outputModes) : List.of();
    }
}
