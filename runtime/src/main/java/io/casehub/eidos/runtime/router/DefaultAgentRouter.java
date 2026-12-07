package io.casehub.eidos.runtime.router;

import io.casehub.eidos.api.AgentCapability;
import io.casehub.eidos.api.AgentMatch;
import io.casehub.eidos.api.AgentQuery;
import io.casehub.eidos.api.AgentRegistry;
import io.casehub.eidos.api.AgentRouter;
import io.casehub.eidos.api.AgentRoutingCandidate;
import io.casehub.eidos.api.AgentRoutingMetadata;
import io.casehub.eidos.api.AgentRoutingRequest;
import io.casehub.eidos.api.AgentRoutingResult;
import io.casehub.eidos.api.AgentSelection;
import io.casehub.eidos.api.AgentSelector;
import io.casehub.eidos.api.AgentDescriptor;
import io.casehub.eidos.api.CapabilityHealth;
import io.casehub.eidos.api.CapabilityHealth.CapabilityStatus;
import io.casehub.eidos.api.CapabilityHealth.ProbeContext;
import io.casehub.eidos.api.DispositionAxis;
import io.casehub.eidos.api.MatchDegree;
import io.casehub.eidos.api.SelectionContext;
import io.casehub.eidos.api.VocabularyRegistry;
import io.casehub.eidos.runtime.EffectiveAgentResolver;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@ApplicationScoped
public class DefaultAgentRouter implements AgentRouter {

    private static final String INTERACTION_TYPE_VOCAB_URI = "urn:casehub:vocab:interaction-type";

    private final AgentRegistry registry;
    private final AgentSelector selector;
    private final VocabularyRegistry vocabularyRegistry;
    private final EffectiveAgentResolver effectiveAgentResolver;
    private final CapabilityHealth capabilityHealth;

    @Inject
    public DefaultAgentRouter(AgentRegistry registry,
                              AgentSelector selector,
                              VocabularyRegistry vocabularyRegistry,
                              EffectiveAgentResolver effectiveAgentResolver,
                              CapabilityHealth capabilityHealth) {
        this.registry = registry;
        this.selector = selector;
        this.vocabularyRegistry = vocabularyRegistry;
        this.effectiveAgentResolver = effectiveAgentResolver;
        this.capabilityHealth = capabilityHealth;
    }

    @Override
    public AgentRoutingResult route(AgentRoutingRequest request) {
        var filtered = runPipeline(request);
        if (filtered.isEmpty()) {
            return new AgentRoutingResult.NoneAvailable("no agents passed filtering");
        }
        var context = new SelectionContext(request.tenancyId(),
            request.capabilityName(), request.taskDomain());
        var selection = selector.select(filtered, context);
        return mapSelection(selection, request);
    }

    @Override
    public List<AgentRoutingCandidate> routeAll(AgentRoutingRequest request) {
        var filtered = runPipeline(request);
        return filtered.stream()
            .map(m -> new AgentRoutingCandidate(m.descriptor(),
                m.resolvedCapability(), buildMetadata(m, request)))
            .toList();
    }

    private List<AgentMatch> runPipeline(AgentRoutingRequest request) {
        var query = new AgentQuery(request.slot(), request.capabilityName(),
            request.tenancyId(), request.taskDomain(), request.goalName(),
            request.maxDepth());
        var matches = registry.find(query);
        matches = resolveEffective(matches);
        if (request.interactionType() != null) {
            matches = filterByInteractionType(matches, request.interactionType());
        }
        if (request.dispositionPreferences() != null && !request.dispositionPreferences().isEmpty()) {
            matches = filterByDisposition(matches, request.dispositionPreferences());
        }
        matches = filterHealthy(matches, request);
        return matches;
    }

    private List<AgentMatch> resolveEffective(List<AgentMatch> matches) {
        return matches.stream()
            .map(m -> new AgentMatch(
                effectiveAgentResolver.applyOverlays(m.descriptor()),
                m.resolvedCapability()))
            .toList();
    }

    private List<AgentMatch> filterByInteractionType(List<AgentMatch> matches,
                                                       String requestedType) {
        var result = new ArrayList<AgentMatch>(matches.size());
        for (var match : matches) {
            var degree = matchInteractionType(match, requestedType);
            if (degree == null || !(degree instanceof MatchDegree.None)) {
                result.add(match);
            }
        }
        return result;
    }

    MatchDegree matchInteractionType(AgentMatch match, String requestedType) {
        var capsToCheck = match.resolvedCapability() != null
            ? List.of(match.resolvedCapability().capability())
            : match.descriptor().capabilities();

        if (capsToCheck == null || capsToCheck.isEmpty()) {
            return null;
        }

        boolean anyHasInteractions = false;
        MatchDegree best = null;

        for (var cap : capsToCheck) {
            if (cap.supportedInteractions() == null || cap.supportedInteractions().isEmpty()) {
                continue;
            }
            anyHasInteractions = true;
            for (var declared : cap.supportedInteractions()) {
                if (declared.equals(requestedType)) {
                    return new MatchDegree.Exact();
                }
                var degree = vocabularyRegistry.match(INTERACTION_TYPE_VOCAB_URI, declared, requestedType);
                if (degree instanceof MatchDegree.Exact || degree instanceof MatchDegree.Plugin) {
                    if (best == null || degree.compareTo(best) < 0) {
                        best = degree;
                    }
                }
            }
        }

        if (!anyHasInteractions) {
            return null;
        }

        return best != null ? best : new MatchDegree.None();
    }

    private List<AgentMatch> filterByDisposition(List<AgentMatch> matches,
                                                   Map<DispositionAxis, String> preferences) {
        var result = new ArrayList<AgentMatch>(matches.size());
        for (var match : matches) {
            if (matchesDisposition(match.descriptor(), preferences)) {
                result.add(match);
            }
        }
        return result;
    }

    private boolean matchesDisposition(AgentDescriptor descriptor,
                                         Map<DispositionAxis, String> preferences) {
        for (var entry : preferences.entrySet()) {
            var axis = entry.getKey();
            var requested = entry.getValue();
            var agentTerm = descriptor.disposition() != null
                ? descriptor.disposition().primaryTerm(axis) : null;
            if (agentTerm == null) {
                continue;
            }
            var degree = matchDispositionAxis(descriptor, axis, agentTerm, requested);
            if (degree instanceof MatchDegree.None) {
                return false;
            }
        }
        return true;
    }

    MatchDegree matchDispositionAxis(AgentDescriptor descriptor,
                                       DispositionAxis axis,
                                       String agentTerm, String requested) {
        if (agentTerm.equals(requested)) {
            return new MatchDegree.Exact();
        }
        var vocabUri = descriptor.vocabUriForAxis(axis);
        if (vocabUri.isPresent()) {
            return vocabularyRegistry.match(vocabUri.get(), agentTerm, requested);
        }
        return new MatchDegree.None();
    }

    private List<AgentMatch> filterHealthy(List<AgentMatch> matches,
                                            AgentRoutingRequest request) {
        var result = new ArrayList<AgentMatch>(matches.size());
        for (var match : matches) {
            var capTag = match.resolvedCapability() != null
                ? match.resolvedCapability().capability().name()
                : request.capabilityName();
            if (capTag == null) {
                result.add(match);
                continue;
            }
            var status = capabilityHealth.probe(match.descriptor(), capTag,
                ProbeContext.of(request.taskDomain()));
            if (status instanceof CapabilityStatus.Ready
                || status instanceof CapabilityStatus.Degraded
                || status instanceof CapabilityStatus.EpistemicallyWeak
                || status instanceof CapabilityStatus.BehavioralViolation) {
                result.add(match);
            }
        }
        return result;
    }

    private AgentRoutingResult mapSelection(AgentSelection selection,
                                             AgentRoutingRequest request) {
        return switch (selection) {
            case AgentSelection.Selected s -> new AgentRoutingResult.Routed(
                s.agent(), s.resolvedCapability(), s.trustScore(),
                s.diversityBonus(),
                buildMetadata(new AgentMatch(s.agent(), s.resolvedCapability()), request),
                s.reason());
            case AgentSelection.NoneQualified n ->
                new AgentRoutingResult.NoneAvailable(n.reason());
            case AgentSelection.Escalated e ->
                new AgentRoutingResult.Escalated(e.capabilityName(), e.kind(), e.reason());
        };
    }

    AgentRoutingMetadata buildMetadata(AgentMatch match,
                                        AgentRoutingRequest request) {
        Double epistemicScore = extractEpistemicScore(match, request);
        MatchDegree interactionMatch = request.interactionType() != null
            ? matchInteractionType(match, request.interactionType())
            : null;
        Map<DispositionAxis, MatchDegree> dispositionMatches =
            buildDispositionMatches(match.descriptor(), request);
        return new AgentRoutingMetadata(epistemicScore, interactionMatch, dispositionMatches);
    }

    private Map<DispositionAxis, MatchDegree> buildDispositionMatches(
            AgentDescriptor descriptor, AgentRoutingRequest request) {
        if (request.dispositionPreferences() == null || request.dispositionPreferences().isEmpty()) {
            return Map.of();
        }
        var result = new LinkedHashMap<DispositionAxis, MatchDegree>();
        for (var entry : request.dispositionPreferences().entrySet()) {
            var axis = entry.getKey();
            var requested = entry.getValue();
            var agentTerm = descriptor.disposition() != null
                ? descriptor.disposition().primaryTerm(axis) : null;
            if (agentTerm == null) {
                result.put(axis, null);
            } else {
                result.put(axis, matchDispositionAxis(descriptor, axis, agentTerm, requested));
            }
        }
        return Collections.unmodifiableMap(result);
    }

    private Double extractEpistemicScore(AgentMatch match,
                                          AgentRoutingRequest request) {
        if (request.taskDomain() == null || match.resolvedCapability() == null) {
            return null;
        }
        var domains = match.resolvedCapability().capability().epistemicDomains();
        if (domains == null) return null;
        return domains.get(request.taskDomain());
    }
}
