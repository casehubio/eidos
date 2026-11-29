package io.casehub.eidos.runtime.health;

import io.casehub.eidos.api.CoordinationAnalysisResult;
import io.casehub.eidos.api.CoordinationResultStore;
import io.casehub.ledger.api.model.CredibilityFlag;
import io.casehub.ledger.api.spi.AttestorCredibilityPolicy;
import jakarta.annotation.Priority;
import jakarta.decorator.Decorator;
import jakarta.decorator.Delegate;
import jakarta.enterprise.inject.Any;
import jakarta.inject.Inject;
import jakarta.interceptor.Interceptor;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@Decorator
@Priority(Interceptor.Priority.APPLICATION + 10)
public class CoordinationDetectionDecorator implements AttestorCredibilityPolicy {

    @Inject @Delegate @Any AttestorCredibilityPolicy delegate;
    @Inject CoordinationResultStore resultStore;
    @Inject CoordinationConfig config;

    @Override
    public CredibilityAssessment assess(String attestorId) {
        return assessBatch(Set.of(attestorId))
                .getOrDefault(attestorId, CredibilityAssessment.NEUTRAL);
    }

    @Override
    public Map<String, CredibilityAssessment> assessBatch(Set<String> attestorIds) {
        Map<String, CredibilityAssessment> delegateResults = delegate.assessBatch(attestorIds);

        if (!config.enabled() || isStale()) {
            return delegateResults;
        }

        Map<String, CredibilityAssessment> result = new LinkedHashMap<>();
        for (Map.Entry<String, CredibilityAssessment> entry : delegateResults.entrySet()) {
            String attestorId = entry.getKey();
            CredibilityAssessment base = entry.getValue();

            if (resultStore.isFlaggedAsCoordinated(attestorId, null)) {
                Set<CredibilityFlag> flags = EnumSet.copyOf(
                        base.flags().isEmpty()
                                ? EnumSet.noneOf(CredibilityFlag.class)
                                : base.flags());
                flags.add(CredibilityFlag.COLLUSION_SUSPECT);
                result.put(attestorId, new CredibilityAssessment(
                        base.weight(),
                        appendReason(base.reason(), "coordination detected"),
                        flags));
            } else {
                result.put(attestorId, base);
            }
        }
        return result;
    }

    boolean isStale() {
        CoordinationAnalysisResult latest = resultStore.latest(null);
        if (latest == null) return true;
        Duration maxAge = config.analysisInterval()
                .multipliedBy(config.stalenessFactor());
        return latest.analysedAt().plus(maxAge).isBefore(Instant.now());
    }

    static String appendReason(String existing, String addition) {
        return existing != null ? existing + "; " + addition : addition;
    }
}
