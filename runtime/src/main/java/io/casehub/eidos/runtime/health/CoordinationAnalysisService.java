package io.casehub.eidos.runtime.health;

import io.casehub.eidos.api.CoordinationAnalysisCompleted;
import io.casehub.eidos.api.CoordinationAnalysisResult;
import io.casehub.eidos.api.CoordinationFinding;
import io.casehub.eidos.api.CoordinationResultStore;
import io.casehub.eidos.core.trust.InsularGroupDetector;
import io.casehub.eidos.core.trust.RingDetector;
import io.casehub.eidos.core.trust.TemporalClusterDetector;
import io.casehub.ledger.api.model.LedgerAttestation;
import io.casehub.ledger.api.spi.LedgerEntryRepository;
import io.quarkus.scheduler.Scheduled;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@ApplicationScoped
public class CoordinationAnalysisService {

    private static final Logger log = Logger.getLogger(CoordinationAnalysisService.class);

    @Inject jakarta.enterprise.inject.Instance<LedgerEntryRepository> ledgerInstance;
    @Inject CoordinationResultStore resultStore;
    @Inject CoordinationConfig config;
    @Inject Event<CoordinationAnalysisCompleted> analysisEvent;

    private RingDetector ringDetector;
    private TemporalClusterDetector temporalDetector;
    private InsularGroupDetector insularGroupDetector;

    @PostConstruct
    void init() {
        var ringConfig = config.ring();
        var temporalConfig = config.temporal();
        var insularConfig = config.insularGroup();
        ringDetector = new RingDetector(
                ringConfig.minRingLength(), ringConfig.maxDepth(), ringConfig.minEndorsements());
        temporalDetector = new TemporalClusterDetector(
                temporalConfig.clusterWindow(), temporalConfig.minClusterSize());
        insularGroupDetector = new InsularGroupDetector(
                insularConfig.minGroupSize(), insularConfig.minCoAttestations(),
                insularConfig.insularityThreshold());
    }

    @Scheduled(every = "${casehub.eidos.coordination.analysis-interval:1h}",
               delay = 1, delayUnit = TimeUnit.MINUTES,
               concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void analyse() {
        if (!config.enabled()) return;
        if (ledgerInstance.isUnsatisfied()) return;
        var tenancyIds = config.tenancyIds();
        if (tenancyIds.isEmpty() || tenancyIds.get().isEmpty()) {
            log.warn("Coordination analysis enabled but no tenancy-ids configured");
            return;
        }
        for (String tenancyId : tenancyIds.get()) {
            try {
                analyseForTenancy(tenancyId);
            } catch (Exception e) {
                log.warnf(e, "Coordination analysis failed for tenancy %s", tenancyId);
            }
        }
    }

    void analyseForTenancy(String tenancyId) {
        Instant from = Instant.now().minus(config.analysisWindow());
        Instant to = Instant.now();
        LedgerEntryRepository ledger = ledgerInstance.get();

        Map<String, Map<String, Long>> endorsementGraph =
                ledger.findEndorsementPairCountsByTimeRange(from, to, tenancyId);
        List<CoordinationFinding> ringFindings = ringDetector.detect(endorsementGraph);

        List<LedgerAttestation> attestations =
                ledger.findAttestationsByTimeRange(from, to, tenancyId);
        List<CoordinationFinding> temporalFindings = temporalDetector.detect(attestations);

        Map<String, Long> totalsByAttestor = computeTotals(endorsementGraph);
        List<CoordinationFinding> insularFindings =
                insularGroupDetector.detect(endorsementGraph, totalsByAttestor);

        List<CoordinationFinding> allFindings = new ArrayList<>();
        allFindings.addAll(ringFindings);
        allFindings.addAll(temporalFindings);
        allFindings.addAll(insularFindings);

        Set<String> flaggedIds = allFindings.stream()
                .flatMap(f -> f.participantIds().stream())
                .collect(Collectors.toSet());

        resultStore.store(tenancyId, new CoordinationAnalysisResult(
                Instant.now(), tenancyId, flaggedIds, allFindings));

        int dataPoints = endorsementGraph.values().stream()
                .mapToInt(Map::size).sum() + attestations.size();

        analysisEvent.fire(new CoordinationAnalysisCompleted(
                tenancyId, Instant.now(), dataPoints,
                ringFindings.size(), temporalFindings.size(),
                insularFindings.size(), flaggedIds.size()));

        log.infof("Coordination analysis for %s: %d rings, %d temporal clusters, " +
                  "%d insular groups, %d flagged attestors",
                tenancyId, ringFindings.size(), temporalFindings.size(),
                insularFindings.size(), flaggedIds.size());
    }

    static Map<String, Long> computeTotals(Map<String, Map<String, Long>> graph) {
        Map<String, Long> totals = new LinkedHashMap<>();
        for (var entry : graph.entrySet()) {
            long total = entry.getValue().values().stream().mapToLong(Long::longValue).sum();
            totals.put(entry.getKey(), total);
        }
        return totals;
    }
}
