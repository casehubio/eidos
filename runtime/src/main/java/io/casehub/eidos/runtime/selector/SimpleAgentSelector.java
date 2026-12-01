package io.casehub.eidos.runtime.selector;

import io.casehub.eidos.api.AgentMatch;
import io.casehub.eidos.api.AgentSelection;
import io.casehub.eidos.api.AgentSelector;
import io.casehub.eidos.api.CapabilityHealth;
import io.casehub.eidos.api.CapabilityHealth.CapabilityStatus;
import io.casehub.eidos.api.CapabilityHealth.ProbeContext;
import io.casehub.eidos.api.DiversityAssessmentSource;
import io.casehub.eidos.api.DiversityBonusAppliedEvent;
import io.casehub.eidos.api.EvidenceDiversityAssessment;
import io.casehub.eidos.api.EvidenceDiversityLevel;
import io.casehub.eidos.api.MatchDegree;
import io.casehub.eidos.api.SelectionContext;
import io.casehub.ledger.api.spi.TrustScoreSource;
import io.casehub.platform.api.identity.ActorType;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalDouble;
import java.util.Set;

@ApplicationScoped
public class SimpleAgentSelector implements AgentSelector {

    private final CapabilityHealth capabilityHealth;
    private final Instance<TrustScoreSource> trustSourceInstance;
    private final Instance<DiversityAssessmentSource> diversitySourceInstance;
    private final Event<DiversityBonusAppliedEvent> diversityBonusEvent;

    @ConfigProperty(name = "casehub.eidos.selector.trust-threshold", defaultValue = "0.0")
    double trustThreshold;

    @ConfigProperty(name = "casehub.eidos.selector.bootstrap-default-score", defaultValue = "0.5")
    double bootstrapDefaultScore;

    @ConfigProperty(name = "casehub.eidos.selector.diversity.base-delta", defaultValue = "0.03")
    double baseDelta;

    @ConfigProperty(name = "casehub.eidos.selector.diversity.target-units", defaultValue = "4")
    int targetUnits;

    @ConfigProperty(name = "casehub.eidos.selector.diversity.actor-type-delta", defaultValue = "0.02")
    double actorTypeDelta;

    @Inject
    public SimpleAgentSelector(CapabilityHealth capabilityHealth,
                               Instance<TrustScoreSource> trustSourceInstance,
                               Instance<DiversityAssessmentSource> diversitySourceInstance,
                               Event<DiversityBonusAppliedEvent> diversityBonusEvent) {
        this.capabilityHealth = capabilityHealth;
        this.trustSourceInstance = trustSourceInstance;
        this.diversitySourceInstance = diversitySourceInstance;
        this.diversityBonusEvent = diversityBonusEvent;
    }

    SimpleAgentSelector(CapabilityHealth capabilityHealth,
                        Instance<TrustScoreSource> trustSourceInstance,
                        Instance<DiversityAssessmentSource> diversitySourceInstance,
                        double trustThreshold,
                        double bootstrapDefaultScore,
                        double baseDelta,
                        int targetUnits,
                        double actorTypeDelta) {
        this.capabilityHealth = capabilityHealth;
        this.trustSourceInstance = trustSourceInstance;
        this.diversitySourceInstance = diversitySourceInstance;
        this.diversityBonusEvent = null;
        this.trustThreshold = trustThreshold;
        this.bootstrapDefaultScore = bootstrapDefaultScore;
        this.baseDelta = baseDelta;
        this.targetUnits = targetUnits;
        this.actorTypeDelta = actorTypeDelta;
    }

    @Override
    public AgentSelection select(List<AgentMatch> candidates, SelectionContext context) {
        if (candidates.isEmpty()) {
            return new AgentSelection.NoneQualified("no candidates");
        }

        var healthy = filterHealthy(candidates, context);
        if (healthy.isEmpty()) {
            return new AgentSelection.NoneQualified(
                "all %d candidates unhealthy".formatted(candidates.size()));
        }

        var scored = scoreAndFilter(healthy, context);
        if (scored.isEmpty()) {
            return new AgentSelection.NoneQualified(
                "all %d candidates below trust threshold %.2f".formatted(
                    healthy.size(), trustThreshold));
        }

        scored.sort(Comparator
            .comparingDouble(ScoredMatch::rankingScore).reversed()
            .thenComparing(sm -> sm.match().resolvedCapability() != null
                ? sm.match().resolvedCapability().degree()
                : new MatchDegree.None())
            .thenComparing(sm -> sm.match().descriptor().agentId()));

        var best = scored.getFirst();
        String reason;
        if (best.diversityBonus() > 0.0 && diversitySourceInstance.isResolvable()) {
            var bestAssessment = diversitySourceInstance.get()
                    .latestAssessment(context.tenancyId(), best.match().descriptor().agentId());
            String actorTypePart = bestAssessment.actorTypeCounts().size() >= 2
                    ? ", %d actor types, evenness %.2f".formatted(
                            bestAssessment.actorTypeCounts().size(),
                            bestAssessment.actorTypeEvenness()) : "";
            reason = "highest trust score + diversity bonus +%.4f (%d units, mean distance %.1f%s) (simple selector)"
                    .formatted(best.diversityBonus(), bestAssessment.distinctUnitCount(),
                            bestAssessment.meanOrgDistance(), actorTypePart);
        } else {
            reason = "highest trust score (simple selector)";
        }

        if (best.diversityBonus() > 0.0 && diversityBonusEvent != null
                && diversitySourceInstance.isResolvable()) {
            var assessment = diversitySourceInstance.get()
                    .latestAssessment(context.tenancyId(), best.match().descriptor().agentId());
            diversityBonusEvent.fire(new DiversityBonusAppliedEvent(
                    context.tenancyId(), best.match().descriptor().agentId(),
                    best.score(), best.diversityBonus(), assessment));
        }

        return new AgentSelection.Selected(
            best.match().descriptor(),
            best.match().resolvedCapability(),
            best.score(),
            best.diversityBonus(),
            reason);
    }

    private List<AgentMatch> filterHealthy(List<AgentMatch> candidates,
                                            SelectionContext context) {
        var result = new ArrayList<AgentMatch>(candidates.size());
        for (var match : candidates) {
            var capTag = match.resolvedCapability() != null
                ? match.resolvedCapability().capability().name()
                : context.capabilityName();
            if (capTag == null) {
                result.add(match);
                continue;
            }
            var status = capabilityHealth.probe(
                match.descriptor(), capTag,
                ProbeContext.of(context.taskDomain()));
            if (status instanceof CapabilityStatus.Ready
                || status instanceof CapabilityStatus.Degraded
                || status instanceof CapabilityStatus.EpistemicallyWeak
                || status instanceof CapabilityStatus.BehavioralViolation) {
                result.add(match);
            }
        }
        return result;
    }

    private List<ScoredMatch> scoreAndFilter(List<AgentMatch> healthy,
                                              SelectionContext context) {
        var result = new ArrayList<ScoredMatch>(healthy.size());
        for (var match : healthy) {
            double score = resolveTrustScore(
                match.descriptor().agentId(), context.capabilityName());
            if (score >= trustThreshold) {
                double bonus = computeDiversityBonus(
                    context.tenancyId(), match.descriptor().agentId());
                result.add(new ScoredMatch(match, score, bonus));
            }
        }
        return result;
    }

    private double resolveTrustScore(String agentId, String capabilityName) {
        if (!trustSourceInstance.isResolvable()) {
            return 0.0;
        }
        var source = trustSourceInstance.get();
        var capScore = capabilityName != null
            ? source.capabilityScore(agentId, capabilityName)
            : OptionalDouble.empty();
        if (capScore.isPresent()) {
            return capScore.getAsDouble();
        }
        var globalScore = source.globalScore(agentId);
        return globalScore.orElse(bootstrapDefaultScore);
    }

    private double computeDiversityBonus(String tenancyId, String agentId) {
        if (!diversitySourceInstance.isResolvable()) {
            return 0.0;
        }
        var source = diversitySourceInstance.get();
        var assessment = source.latestAssessment(tenancyId, agentId);

        double unitComponent = computeUnitDiversityComponent(assessment, source, tenancyId);
        double actorTypeComponent = computeActorTypeDiversityComponent(assessment);

        return unitComponent + actorTypeComponent;
    }

    private double computeUnitDiversityComponent(EvidenceDiversityAssessment assessment,
                                                  DiversityAssessmentSource source,
                                                  String tenancyId) {
        if (baseDelta <= 0.0 || targetUnits <= 0) return 0.0;
        if (assessment.unitDiversityLevel() == EvidenceDiversityLevel.UNKNOWN
                || assessment.distinctUnitCount() == 0) return 0.0;

        int maxDistance = source.maxObservedDistance(tenancyId);
        if (maxDistance <= 0) return 0.0;

        double breadth = Math.min((double) assessment.distinctUnitCount() / targetUnits, 1.0);
        double distanceQuality = Math.min(assessment.meanOrgDistance() / maxDistance, 1.0);
        return baseDelta * breadth * distanceQuality;
    }


    private static final double WEIGHT_HUMAN_AGENT  = 1.0;
    private static final double WEIGHT_HUMAN_SYSTEM = 0.7;
    private static final double WEIGHT_AGENT_SYSTEM = 0.3;

    private double computeActorTypeDiversityComponent(EvidenceDiversityAssessment assessment) {
        if (actorTypeDelta <= 0.0) {return 0.0;}
        double evenness = assessment.actorTypeEvenness();
        if (evenness <= 0.0) {return 0.0;}
        double w = strongestPairWeight(assessment.actorTypeCounts().keySet());
        if (w <= 0.0) {return 0.0;}
        return actorTypeDelta * w * evenness;
    }

    private static double strongestPairWeight(Set<ActorType> types) {
        if (types.size() < 2) {return 0.0;}
        boolean hasHuman  = types.contains(ActorType.HUMAN);
        boolean hasAgent  = types.contains(ActorType.AGENT);
        boolean hasSystem = types.contains(ActorType.SYSTEM);
        if (hasHuman && hasAgent) {return WEIGHT_HUMAN_AGENT;}
        if (hasHuman && hasSystem) {return WEIGHT_HUMAN_SYSTEM;}
        if (hasAgent && hasSystem) {return WEIGHT_AGENT_SYSTEM;}
        return 0.0;
    }


    private record ScoredMatch(AgentMatch match, double score, double diversityBonus) {
        double rankingScore() { return score + diversityBonus; }
    }
}
