package io.casehub.eidos.memory;

import io.casehub.eidos.api.AgentObservabilitySnapshot;
import io.casehub.eidos.api.EvidenceDiversityLevel;
import io.casehub.eidos.api.TrustObservabilityCollector;
import io.casehub.eidos.api.TrustObservabilitySignal;
import io.casehub.eidos.api.TrustObservabilitySnapshot;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.DoubleAdder;

@Alternative
@Priority(1)
@ApplicationScoped
public class InMemoryTrustObservabilityCollector implements TrustObservabilityCollector {

    private final ConcurrentHashMap<String, ConcurrentHashMap<String, AgentAccumulator>> store =
            new ConcurrentHashMap<>();

    @Override
    public void record(TrustObservabilitySignal signal) {
        var tenancyMap = store.computeIfAbsent(signal.tenancyId(), k -> new ConcurrentHashMap<>());
        var acc = tenancyMap.computeIfAbsent(signal.scoredAgentId(), k -> new AgentAccumulator());

        switch (signal) {
            case TrustObservabilitySignal.IndependenceSignal s -> {
                acc.independenceCount.incrementAndGet();
                if (s.capActivated()) acc.capActivations.incrementAndGet();
                acc.sameUnitShareSum.add(s.sameUnitShare());
            }
            case TrustObservabilitySignal.DiversitySignal s -> {
                acc.diversityCount.incrementAndGet();
                acc.diversityCounts
                        .computeIfAbsent(s.assessment().unitDiversityLevel(), k -> new AtomicLong())
                        .incrementAndGet();
            }
        }
    }

    @Override
    public TrustObservabilitySnapshot snapshot(String tenancyId) {
        var tenancyMap = store.get(tenancyId);
        if (tenancyMap == null) return TrustObservabilitySnapshot.EMPTY;

        long totalIndependence = 0, totalCap = 0, totalDiversity = 0;
        double                                  totalWeightedShare = 0.0;
        Map<EvidenceDiversityLevel, Long>       totalDiversityDist = new EnumMap<>(EvidenceDiversityLevel.class);
        Map<String, AgentObservabilitySnapshot> perAgent           = new LinkedHashMap<>();

        for (var entry : tenancyMap.entrySet()) {
            var agentSnap = buildAgentSnapshot(entry.getValue());
            perAgent.put(entry.getKey(), agentSnap);

            totalIndependence += agentSnap.independenceComputationCount();
            totalCap += agentSnap.independenceCapActivations();
            totalDiversity += agentSnap.diversityComputationCount();
            totalWeightedShare += agentSnap.avgSameUnitShare() * agentSnap.independenceComputationCount();

            agentSnap.diversityDistribution().forEach((level, count) ->
                    totalDiversityDist.merge(level, count, Long::sum));
        }

        double avgShare = totalIndependence > 0 ? totalWeightedShare / totalIndependence : 0.0;

        return new TrustObservabilitySnapshot(
                totalIndependence, totalCap, avgShare,
                totalDiversity, totalDiversityDist, perAgent);
    }

    @Override
    public AgentObservabilitySnapshot snapshot(String tenancyId, String agentId) {
        var tenancyMap = store.get(tenancyId);
        if (tenancyMap == null) return AgentObservabilitySnapshot.EMPTY;
        var acc = tenancyMap.get(agentId);
        if (acc == null) return AgentObservabilitySnapshot.EMPTY;
        return buildAgentSnapshot(acc);
    }

    private AgentObservabilitySnapshot buildAgentSnapshot(AgentAccumulator acc) {
        long indCount = acc.independenceCount.get();
        long capCount = acc.capActivations.get();
        double shareSum = acc.sameUnitShareSum.sum();
        long divCount = acc.diversityCount.get();

        double avgShare = indCount > 0 ? shareSum / indCount : 0.0;

        Map<EvidenceDiversityLevel, Long> dist = new EnumMap<>(EvidenceDiversityLevel.class);
        acc.diversityCounts.forEach((level, count) -> {
            long val = count.get();
            if (val > 0) dist.put(level, val);
        });

        return new AgentObservabilitySnapshot(indCount, capCount, avgShare, divCount, dist);
    }

    private static class AgentAccumulator {
        final AtomicLong independenceCount = new AtomicLong();
        final AtomicLong capActivations = new AtomicLong();
        final DoubleAdder sameUnitShareSum = new DoubleAdder();
        final AtomicLong                                            diversityCount  = new AtomicLong();
        final ConcurrentHashMap<EvidenceDiversityLevel, AtomicLong> diversityCounts = new ConcurrentHashMap<>();
    }
}
