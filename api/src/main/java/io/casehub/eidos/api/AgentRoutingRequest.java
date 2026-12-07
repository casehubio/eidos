package io.casehub.eidos.api;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public record AgentRoutingRequest(
    String tenancyId,
    String slot,
    String capabilityName,
    String interactionType,
    String taskDomain,
    String goalName,
    Integer maxDepth,
    Map<DispositionAxis, String> dispositionPreferences
) {
    public AgentRoutingRequest {
        Objects.requireNonNull(tenancyId, "tenancyId");
        if (maxDepth != null && maxDepth < 1) {
            throw new IllegalArgumentException("maxDepth must be >= 1");
        }
        dispositionPreferences = dispositionPreferences == null
            ? Map.of()
            : Map.copyOf(dispositionPreferences);
    }

    public static Builder builder() { return new Builder(); }

    public static final class Builder {
        private String tenancyId;
        private String slot;
        private String capabilityName;
        private String interactionType;
        private String taskDomain;
        private String goalName;
        private Integer maxDepth;
        private final Map<DispositionAxis, String> dispositionPreferences = new LinkedHashMap<>();

        public Builder tenancyId(String v)        { this.tenancyId = v; return this; }
        public Builder slot(String v)             { this.slot = v; return this; }
        public Builder capability(String v)       { this.capabilityName = v; return this; }
        public Builder interactionType(String v)  { this.interactionType = v; return this; }
        public Builder taskDomain(String v)       { this.taskDomain = v; return this; }
        public Builder goalName(String v)         { this.goalName = v; return this; }
        public Builder maxDepth(Integer v)        { this.maxDepth = v; return this; }

        public Builder preferDisposition(DispositionAxis axis, String value) {
            this.dispositionPreferences.put(axis, value);
            return this;
        }

        public AgentRoutingRequest build() {
            return new AgentRoutingRequest(tenancyId, slot, capabilityName,
                interactionType, taskDomain, goalName, maxDepth, dispositionPreferences);
        }
    }
}
