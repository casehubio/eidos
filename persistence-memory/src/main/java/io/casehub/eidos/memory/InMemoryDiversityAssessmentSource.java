package io.casehub.eidos.memory;

import io.casehub.eidos.api.EvidenceDiversityAssessment;
import io.casehub.eidos.api.DiversityAssessmentSource;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Alternative
@Priority(1)
@ApplicationScoped
public class InMemoryDiversityAssessmentSource implements DiversityAssessmentSource {

    private final ConcurrentHashMap<String, TenancyData> store = new ConcurrentHashMap<>();

    @Override
    public void record(String tenancyId, String agentId,
                       EvidenceDiversityAssessment assessment) {
        var data = store.computeIfAbsent(tenancyId, k -> new TenancyData());
        data.assessments.put(agentId, assessment);
        data.maxDistance.accumulateAndGet(assessment.maxOrgDistance(), Math::max);
    }

    @Override
    public EvidenceDiversityAssessment latestAssessment(String tenancyId, String agentId) {
        var data = store.get(tenancyId);
        if (data == null) return EvidenceDiversityAssessment.UNKNOWN;
        var assessment = data.assessments.get(agentId);
        return assessment != null ? assessment : EvidenceDiversityAssessment.UNKNOWN;
    }

    @Override
    public int maxObservedDistance(String tenancyId) {
        var data = store.get(tenancyId);
        return data != null ? data.maxDistance.get() : 0;
    }

    private static class TenancyData {
        final ConcurrentHashMap<String, EvidenceDiversityAssessment> assessments =
                new ConcurrentHashMap<>();
        final AtomicInteger                                          maxDistance = new AtomicInteger(0);
    }
}
