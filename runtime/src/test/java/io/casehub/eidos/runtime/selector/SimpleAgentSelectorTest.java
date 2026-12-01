package io.casehub.eidos.runtime.selector;

import io.casehub.eidos.api.AgentCapability;
import io.casehub.eidos.api.AgentDescriptor;
import io.casehub.eidos.api.AgentMatch;
import io.casehub.eidos.api.AgentSelection;
import io.casehub.eidos.api.CapabilityHealth;
import io.casehub.eidos.api.CapabilityHealth.CapabilityStatus;
import io.casehub.eidos.api.DegradationReason;
import io.casehub.eidos.api.DiversityAssessmentSource;
import io.casehub.eidos.api.EvidenceDiversityAssessment;
import io.casehub.eidos.api.EvidenceDiversityLevel;
import io.casehub.eidos.api.MatchDegree;
import io.casehub.eidos.api.ResolvedCapability;
import io.casehub.eidos.api.SelectionContext;
import io.casehub.ledger.api.spi.TrustScoreSource;
import io.casehub.platform.api.identity.ActorType;
import jakarta.enterprise.inject.Instance;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SimpleAgentSelectorTest {

    private CapabilityHealth healthMock;
    private TrustScoreSource trustSourceMock;
    private Instance<TrustScoreSource> trustSourceInstance;
    @SuppressWarnings("unchecked")
    private final Instance<DiversityAssessmentSource> noDiversitySource = mock(Instance.class);
    private SimpleAgentSelector selector;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        healthMock = mock(CapabilityHealth.class);
        trustSourceMock = mock(TrustScoreSource.class);
        trustSourceInstance = mock(Instance.class);
        when(trustSourceInstance.isResolvable()).thenReturn(true);
        when(trustSourceInstance.get()).thenReturn(trustSourceMock);
        when(noDiversitySource.isResolvable()).thenReturn(false);
        selector = new SimpleAgentSelector(healthMock, trustSourceInstance,
                noDiversitySource, 0.0, 0.5, 0.03, 4, 0.02);
    }

    @Test
    void emptyListReturnsNoneQualified() {
        var result = selector.select(List.of(), SelectionContext.of("t1", "cap"));
        assertInstanceOf(AgentSelection.NoneQualified.class, result);
    }

    @Test
    void allUnhealthyReturnsNoneQualified() {
        var match = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), eq("cap-1"), any()))
            .thenReturn(new CapabilityStatus.Unavailable("down"));
        var result = selector.select(List.of(match), SelectionContext.of("t1", "cap-1"));
        assertInstanceOf(AgentSelection.NoneQualified.class, result);
    }

    @Test
    void singleHealthyCandidateSelected() {
        var match = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), eq("cap-1"), any()))
            .thenReturn(new CapabilityStatus.Ready());
        when(trustSourceMock.capabilityScore("agent-1", "cap-1"))
            .thenReturn(OptionalDouble.of(0.8));
        var result = selector.select(List.of(match), SelectionContext.of("t1", "cap-1"));
        assertInstanceOf(AgentSelection.Selected.class, result);
        var selected = (AgentSelection.Selected) result;
        assertEquals("agent-1", selected.agent().agentId());
        assertEquals(0.8, selected.trustScore());
    }

    @Test
    void highestTrustScoreWins() {
        var m1 = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        var m2 = matchWith("agent-2", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), any(), any()))
            .thenReturn(new CapabilityStatus.Ready());
        when(trustSourceMock.capabilityScore("agent-1", "cap-1"))
            .thenReturn(OptionalDouble.of(0.6));
        when(trustSourceMock.capabilityScore("agent-2", "cap-1"))
            .thenReturn(OptionalDouble.of(0.9));
        var result = selector.select(List.of(m1, m2), SelectionContext.of("t1", "cap-1"));
        var selected = (AgentSelection.Selected) result;
        assertEquals("agent-2", selected.agent().agentId());
    }

    @Test
    void tieBreakByMatchDegree() {
        var m1 = matchWith("agent-1", "cap-1", new MatchDegree.Plugin(1));
        var m2 = matchWith("agent-2", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), any(), any()))
            .thenReturn(new CapabilityStatus.Ready());
        when(trustSourceMock.capabilityScore(any(), eq("cap-1")))
            .thenReturn(OptionalDouble.of(0.8));
        var result = selector.select(List.of(m1, m2), SelectionContext.of("t1", "cap-1"));
        var selected = (AgentSelection.Selected) result;
        assertEquals("agent-2", selected.agent().agentId());
    }

    @Test
    void capabilityToGlobalFallback() {
        var match = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), any(), any()))
            .thenReturn(new CapabilityStatus.Ready());
        when(trustSourceMock.capabilityScore("agent-1", "cap-1"))
            .thenReturn(OptionalDouble.empty());
        when(trustSourceMock.globalScore("agent-1"))
            .thenReturn(OptionalDouble.of(0.85));
        var result = selector.select(List.of(match), SelectionContext.of("t1", "cap-1"));
        var selected = (AgentSelection.Selected) result;
        assertEquals(0.85, selected.trustScore());
    }

    @Test
    void trueBootstrapUsesDefaultScore() {
        var match = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), any(), any()))
            .thenReturn(new CapabilityStatus.Ready());
        when(trustSourceMock.capabilityScore(any(), any()))
            .thenReturn(OptionalDouble.empty());
        when(trustSourceMock.globalScore(any()))
            .thenReturn(OptionalDouble.empty());
        var result = selector.select(List.of(match), SelectionContext.of("t1", "cap-1"));
        var selected = (AgentSelection.Selected) result;
        assertEquals(0.5, selected.trustScore());
    }

    @SuppressWarnings("unchecked")
    @Test
    void noTrustSourceFallsBackToHealthOnlyMode() {
        var noTrustInstance = (Instance<TrustScoreSource>) mock(Instance.class);
        when(noTrustInstance.isResolvable()).thenReturn(false);
        var selectorNoTrust = new SimpleAgentSelector(healthMock, noTrustInstance,
                noDiversitySource, 0.0, 0.5, 0.03, 4, 0.02);
        var match = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), any(), any()))
            .thenReturn(new CapabilityStatus.Ready());
        var result = selectorNoTrust.select(List.of(match), SelectionContext.of("t1", "cap-1"));
        var selected = (AgentSelection.Selected) result;
        assertEquals(0.0, selected.trustScore());
    }

    @Test
    void thresholdFiltersLowScoreCandidates() {
        var thresholdSelector = new SimpleAgentSelector(healthMock, trustSourceInstance,
                noDiversitySource, 0.7, 0.5, 0.03, 4, 0.02);
        var match = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), any(), any()))
            .thenReturn(new CapabilityStatus.Ready());
        when(trustSourceMock.capabilityScore("agent-1", "cap-1"))
            .thenReturn(OptionalDouble.of(0.3));
        var result = thresholdSelector.select(List.of(match), SelectionContext.of("t1", "cap-1"));
        assertInstanceOf(AgentSelection.NoneQualified.class, result);
    }

    @Test
    void neverReturnsEscalated() {
        var thresholdSelector = new SimpleAgentSelector(healthMock, trustSourceInstance,
                noDiversitySource, 0.99, 0.5, 0.03, 4, 0.02);
        var m1 = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), any(), any()))
            .thenReturn(new CapabilityStatus.Ready());
        when(trustSourceMock.capabilityScore(any(), any()))
            .thenReturn(OptionalDouble.of(0.5));
        var result = thresholdSelector.select(List.of(m1), SelectionContext.of("t1", "cap-1"));
        assertFalse(result instanceof AgentSelection.Escalated);
        assertInstanceOf(AgentSelection.NoneQualified.class, result);
    }

    @Test
    void degradedAgentKeptInPool() {
        var match = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), eq("cap-1"), any()))
            .thenReturn(new CapabilityStatus.Degraded(DegradationReason.OVERLOADED, "slow"));
        when(trustSourceMock.capabilityScore("agent-1", "cap-1"))
            .thenReturn(OptionalDouble.of(0.7));
        var result = selector.select(List.of(match), SelectionContext.of("t1", "cap-1"));
        assertInstanceOf(AgentSelection.Selected.class, result);
    }

    @Test
    void overloadedAgentFilteredOut() {
        var match = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), eq("cap-1"), any()))
            .thenReturn(new CapabilityStatus.Overloaded(0.95, 0.8));
        when(trustSourceMock.capabilityScore("agent-1", "cap-1"))
            .thenReturn(OptionalDouble.of(0.9));
        var result = selector.select(List.of(match), SelectionContext.of("t1", "cap-1"));
        assertInstanceOf(AgentSelection.NoneQualified.class, result);
    }

    @Test
    void mixOfHealthyAndOverloadedSelectsHealthy() {
        var m1 = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        var m2 = matchWith("agent-2", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(eq(m1.descriptor()), eq("cap-1"), any()))
            .thenReturn(new CapabilityStatus.Overloaded(0.9, 0.8));
        when(healthMock.probe(eq(m2.descriptor()), eq("cap-1"), any()))
            .thenReturn(new CapabilityStatus.Ready());
        when(trustSourceMock.capabilityScore("agent-2", "cap-1"))
            .thenReturn(OptionalDouble.of(0.7));
        var result = selector.select(List.of(m1, m2), SelectionContext.of("t1", "cap-1"));
        assertInstanceOf(AgentSelection.Selected.class, result);
        assertEquals("agent-2", ((AgentSelection.Selected) result).agent().agentId());
    }


    @SuppressWarnings("unchecked")
    @Test
    void diversityBonusFlipsRanking() {
        var diversitySource   = mock(DiversityAssessmentSource.class);
        var diversityInstance = (Instance<DiversityAssessmentSource>) mock(Instance.class);
        when(diversityInstance.isResolvable()).thenReturn(true);
        when(diversityInstance.get()).thenReturn(diversitySource);

        var selectorWithDiversity = new SimpleAgentSelector(
                healthMock, trustSourceInstance, diversityInstance,
                0.0, 0.5, 0.03, 4, 0.02);

        var m1 = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        var m2 = matchWith("agent-2", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), any(), any()))
                .thenReturn(new CapabilityStatus.Ready());
        when(trustSourceMock.capabilityScore("agent-1", "cap-1"))
                .thenReturn(OptionalDouble.of(0.72));
        when(trustSourceMock.capabilityScore("agent-2", "cap-1"))
                .thenReturn(OptionalDouble.of(0.70));

        when(diversitySource.latestAssessment("t1", "agent-1"))
                .thenReturn(EvidenceDiversityAssessment.UNKNOWN);
        when(diversitySource.latestAssessment("t1", "agent-2"))
                .thenReturn(new EvidenceDiversityAssessment(2, 3, 0, 4, 3.0, 4,
                                                            Map.of(), EvidenceDiversityLevel.DIVERSE, List.of()));
        when(diversitySource.maxObservedDistance("t1")).thenReturn(4);

        var result = selectorWithDiversity.select(List.of(m1, m2),
                                                  SelectionContext.of("t1", "cap-1"));
        var selected = (AgentSelection.Selected) result;
        assertEquals("agent-2", selected.agent().agentId());
        assertEquals(0.70, selected.trustScore());
        assertTrue(selected.diversityBonus() > 0.0);
    }

    @Test
    void noDiversitySourceGivesZeroBonus() {
        var match = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), any(), any()))
                .thenReturn(new CapabilityStatus.Ready());
        when(trustSourceMock.capabilityScore("agent-1", "cap-1"))
                .thenReturn(OptionalDouble.of(0.8));

        var result   = selector.select(List.of(match), SelectionContext.of("t1", "cap-1"));
        var selected = (AgentSelection.Selected) result;
        assertEquals(0.0, selected.diversityBonus());
    }

    @SuppressWarnings("unchecked")
    @Test
    void unknownAssessmentGivesZeroBonus() {
        var diversitySource   = mock(DiversityAssessmentSource.class);
        var diversityInstance = (Instance<DiversityAssessmentSource>) mock(Instance.class);
        when(diversityInstance.isResolvable()).thenReturn(true);
        when(diversityInstance.get()).thenReturn(diversitySource);
        when(diversitySource.latestAssessment(any(), any()))
                .thenReturn(EvidenceDiversityAssessment.UNKNOWN);

        var selectorWithDiversity = new SimpleAgentSelector(
                healthMock, trustSourceInstance, diversityInstance,
                0.0, 0.5, 0.03, 4, 0.02);

        var match = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), any(), any()))
                .thenReturn(new CapabilityStatus.Ready());
        when(trustSourceMock.capabilityScore("agent-1", "cap-1"))
                .thenReturn(OptionalDouble.of(0.8));

        var result = selectorWithDiversity.select(List.of(match),
                                                  SelectionContext.of("t1", "cap-1"));
        var selected = (AgentSelection.Selected) result;
        assertEquals(0.0, selected.diversityBonus());
    }

    @SuppressWarnings("unchecked")
    @Test
    void graduatedBonusScalesWithUnitsAndDistance() {
        var diversitySource   = mock(DiversityAssessmentSource.class);
        var diversityInstance = (Instance<DiversityAssessmentSource>) mock(Instance.class);
        when(diversityInstance.isResolvable()).thenReturn(true);
        when(diversityInstance.get()).thenReturn(diversitySource);
        when(diversitySource.maxObservedDistance("t1")).thenReturn(4);

        when(diversitySource.latestAssessment("t1", "agent-1"))
                .thenReturn(new EvidenceDiversityAssessment(1, 1, 0, 2, 2.0, 2,
                                                            Map.of(), EvidenceDiversityLevel.DIVERSE, List.of()));

        var selectorWithDiversity = new SimpleAgentSelector(
                healthMock, trustSourceInstance, diversityInstance,
                0.0, 0.5, 0.03, 4, 0.02);

        var match = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), any(), any()))
                .thenReturn(new CapabilityStatus.Ready());
        when(trustSourceMock.capabilityScore("agent-1", "cap-1"))
                .thenReturn(OptionalDouble.of(0.7));

        var result = selectorWithDiversity.select(List.of(match),
                                                  SelectionContext.of("t1", "cap-1"));
        var    selected      = (AgentSelection.Selected) result;
        double expectedBonus = 0.03 * (2.0 / 4) * (2.0 / 4);
        assertEquals(expectedBonus, selected.diversityBonus(), 0.0001);
    }

    @SuppressWarnings("unchecked")
    @Test
    void reasonIncludesBonusWhenApplied() {
        var diversitySource   = mock(DiversityAssessmentSource.class);
        var diversityInstance = (Instance<DiversityAssessmentSource>) mock(Instance.class);
        when(diversityInstance.isResolvable()).thenReturn(true);
        when(diversityInstance.get()).thenReturn(diversitySource);
        when(diversitySource.maxObservedDistance("t1")).thenReturn(4);
        when(diversitySource.latestAssessment("t1", "agent-1"))
                .thenReturn(new EvidenceDiversityAssessment(1, 4, 0, 4, 3.0, 4,
                                                            Map.of(), EvidenceDiversityLevel.DIVERSE, List.of()));

        var selectorWithDiversity = new SimpleAgentSelector(
                healthMock, trustSourceInstance, diversityInstance,
                0.0, 0.5, 0.03, 4, 0.02);

        var match = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), any(), any()))
                .thenReturn(new CapabilityStatus.Ready());
        when(trustSourceMock.capabilityScore("agent-1", "cap-1"))
                .thenReturn(OptionalDouble.of(0.7));

        var result = selectorWithDiversity.select(List.of(match),
                                                  SelectionContext.of("t1", "cap-1"));
        var selected = (AgentSelection.Selected) result;
        assertTrue(selected.reason().contains("diversity bonus"));
    assertTrue(selected.reason().contains("4 units"));
    assertTrue(selected.reason().contains("mean distance"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void actorTypeBonusAddedWhenTwoOrMoreTypes() {
        var diversitySource = mock(DiversityAssessmentSource.class);
        when(diversitySource.latestAssessment("t1", "agent-1"))
                .thenReturn(new EvidenceDiversityAssessment(2, 3, 0, 3, 2.5, 4,
                        Map.of(ActorType.HUMAN, 25, ActorType.AGENT, 25),
                        EvidenceDiversityLevel.DIVERSE, List.of()));
        when(diversitySource.maxObservedDistance("t1")).thenReturn(4);
        var diversityInstance = (Instance<DiversityAssessmentSource>) mock(Instance.class);
        when(diversityInstance.isResolvable()).thenReturn(true);
        when(diversityInstance.get()).thenReturn(diversitySource);

        var sel = new SimpleAgentSelector(healthMock, trustSourceInstance, diversityInstance,
                0.0, 0.5, 0.03, 4, 0.02);
        var match = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), any(), any())).thenReturn(new CapabilityStatus.Ready());
        when(trustSourceMock.capabilityScore("agent-1", "cap-1")).thenReturn(OptionalDouble.of(0.8));

        var result = (AgentSelection.Selected) sel.select(List.of(match), SelectionContext.of("t1", "cap-1"));
        assertTrue(result.diversityBonus() > 0.03);
    }

    @SuppressWarnings("unchecked")
    @Test
    void noActorTypeBonusWithSingleType() {
        var diversitySource = mock(DiversityAssessmentSource.class);
        when(diversitySource.latestAssessment("t1", "agent-1"))
                .thenReturn(new EvidenceDiversityAssessment(2, 3, 0, 3, 2.5, 4,
                        Map.of(ActorType.AGENT, 50),
                        EvidenceDiversityLevel.DIVERSE, List.of()));
        when(diversitySource.maxObservedDistance("t1")).thenReturn(4);
        var diversityInstance = (Instance<DiversityAssessmentSource>) mock(Instance.class);
        when(diversityInstance.isResolvable()).thenReturn(true);
        when(diversityInstance.get()).thenReturn(diversitySource);

        var sel = new SimpleAgentSelector(healthMock, trustSourceInstance, diversityInstance,
                0.0, 0.5, 0.03, 4, 0.02);
        var match = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), any(), any())).thenReturn(new CapabilityStatus.Ready());
        when(trustSourceMock.capabilityScore("agent-1", "cap-1")).thenReturn(OptionalDouble.of(0.8));

        var result = (AgentSelection.Selected) sel.select(List.of(match), SelectionContext.of("t1", "cap-1"));
        assertTrue(result.diversityBonus() <= 0.03);
    }

    @SuppressWarnings("unchecked")
    @Test
    void actorTypeBonusAloneWithoutUnitDiversity() {
        var diversitySource = mock(DiversityAssessmentSource.class);
        when(diversitySource.latestAssessment("t1", "agent-1"))
                .thenReturn(new EvidenceDiversityAssessment(0, 0, 5, 0, 0.0, 0,
                        Map.of(ActorType.HUMAN, 25, ActorType.AGENT, 25),
                        EvidenceDiversityLevel.UNKNOWN, List.of()));
        when(diversitySource.maxObservedDistance("t1")).thenReturn(0);
        var diversityInstance = (Instance<DiversityAssessmentSource>) mock(Instance.class);
        when(diversityInstance.isResolvable()).thenReturn(true);
        when(diversityInstance.get()).thenReturn(diversitySource);

        var sel = new SimpleAgentSelector(healthMock, trustSourceInstance, diversityInstance,
                0.0, 0.5, 0.03, 4, 0.02);
        var match = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), any(), any())).thenReturn(new CapabilityStatus.Ready());
        when(trustSourceMock.capabilityScore("agent-1", "cap-1")).thenReturn(OptionalDouble.of(0.8));

        var result = (AgentSelection.Selected) sel.select(List.of(match), SelectionContext.of("t1", "cap-1"));
        assertEquals(0.02, result.diversityBonus(), 0.001);
    }

    @SuppressWarnings("unchecked")
    @Test
    void actorTypeDeltaZeroDisablesBonus() {
        var diversitySource = mock(DiversityAssessmentSource.class);
        when(diversitySource.latestAssessment("t1", "agent-1"))
                .thenReturn(new EvidenceDiversityAssessment(2, 3, 0, 3, 2.5, 4,
                        Map.of(ActorType.HUMAN, 10, ActorType.AGENT, 10, ActorType.SYSTEM, 10),
                        EvidenceDiversityLevel.DIVERSE, List.of()));
        when(diversitySource.maxObservedDistance("t1")).thenReturn(4);
        var diversityInstance = (Instance<DiversityAssessmentSource>) mock(Instance.class);
        when(diversityInstance.isResolvable()).thenReturn(true);
        when(diversityInstance.get()).thenReturn(diversitySource);

        var sel = new SimpleAgentSelector(healthMock, trustSourceInstance, diversityInstance,
                0.0, 0.5, 0.03, 4, 0.0);
        var match = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), any(), any())).thenReturn(new CapabilityStatus.Ready());
        when(trustSourceMock.capabilityScore("agent-1", "cap-1")).thenReturn(OptionalDouble.of(0.8));

        var result = (AgentSelection.Selected) sel.select(List.of(match), SelectionContext.of("t1", "cap-1"));
        assertTrue(result.diversityBonus() <= 0.03);
    }

    @SuppressWarnings("unchecked")
    @Test
    void humanAndSystemGetsPartialWeight() {
        var diversitySource = mock(DiversityAssessmentSource.class);
        when(diversitySource.latestAssessment("t1", "agent-1"))
                .thenReturn(new EvidenceDiversityAssessment(0, 0, 5, 0, 0.0, 0,
                        Map.of(ActorType.HUMAN, 25, ActorType.SYSTEM, 25),
                        EvidenceDiversityLevel.UNKNOWN, List.of()));
        when(diversitySource.maxObservedDistance("t1")).thenReturn(0);
        var diversityInstance = (Instance<DiversityAssessmentSource>) mock(Instance.class);
        when(diversityInstance.isResolvable()).thenReturn(true);
        when(diversityInstance.get()).thenReturn(diversitySource);

        var sel = new SimpleAgentSelector(healthMock, trustSourceInstance, diversityInstance,
                0.0, 0.5, 0.03, 4, 0.02);
        var match = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), any(), any())).thenReturn(new CapabilityStatus.Ready());
        when(trustSourceMock.capabilityScore("agent-1", "cap-1")).thenReturn(OptionalDouble.of(0.8));

        var result = (AgentSelection.Selected) sel.select(List.of(match), SelectionContext.of("t1", "cap-1"));
        assertEquals(0.014, result.diversityBonus(), 0.001);
    }

    @SuppressWarnings("unchecked")
    @Test
    void agentAndSystemGetsLowWeight() {
        var diversitySource = mock(DiversityAssessmentSource.class);
        when(diversitySource.latestAssessment("t1", "agent-1"))
                .thenReturn(new EvidenceDiversityAssessment(0, 0, 5, 0, 0.0, 0,
                        Map.of(ActorType.AGENT, 25, ActorType.SYSTEM, 25),
                        EvidenceDiversityLevel.UNKNOWN, List.of()));
        when(diversitySource.maxObservedDistance("t1")).thenReturn(0);
        var diversityInstance = (Instance<DiversityAssessmentSource>) mock(Instance.class);
        when(diversityInstance.isResolvable()).thenReturn(true);
        when(diversityInstance.get()).thenReturn(diversitySource);

        var sel = new SimpleAgentSelector(healthMock, trustSourceInstance, diversityInstance,
                0.0, 0.5, 0.03, 4, 0.02);
        var match = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), any(), any())).thenReturn(new CapabilityStatus.Ready());
        when(trustSourceMock.capabilityScore("agent-1", "cap-1")).thenReturn(OptionalDouble.of(0.8));

        var result = (AgentSelection.Selected) sel.select(List.of(match), SelectionContext.of("t1", "cap-1"));
        assertEquals(0.006, result.diversityBonus(), 0.001);
    }

    @SuppressWarnings("unchecked")
    @Test
    void allThreeTypesUsesHumanAgentWeight() {
        var diversitySource = mock(DiversityAssessmentSource.class);
        when(diversitySource.latestAssessment("t1", "agent-1"))
                .thenReturn(new EvidenceDiversityAssessment(0, 0, 5, 0, 0.0, 0,
                        Map.of(ActorType.HUMAN, 10, ActorType.AGENT, 10, ActorType.SYSTEM, 10),
                        EvidenceDiversityLevel.UNKNOWN, List.of()));
        when(diversitySource.maxObservedDistance("t1")).thenReturn(0);
        var diversityInstance = (Instance<DiversityAssessmentSource>) mock(Instance.class);
        when(diversityInstance.isResolvable()).thenReturn(true);
        when(diversityInstance.get()).thenReturn(diversitySource);

        var sel = new SimpleAgentSelector(healthMock, trustSourceInstance, diversityInstance,
                0.0, 0.5, 0.03, 4, 0.02);
        var match = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), any(), any())).thenReturn(new CapabilityStatus.Ready());
        when(trustSourceMock.capabilityScore("agent-1", "cap-1")).thenReturn(OptionalDouble.of(0.8));

        var result = (AgentSelection.Selected) sel.select(List.of(match), SelectionContext.of("t1", "cap-1"));
        assertEquals(0.02, result.diversityBonus(), 0.001);
    }


    @Test
    void actorTypeCardinalityAssumption() {
        assertEquals(3, ActorType.values().length,
                     "Weighted pair lookup assumes exactly 3 actor types — if this fails, "
                     + "review strongestPairWeight and pair-weight constants");
    }

    @SuppressWarnings("unchecked")
    @Test
    void actorTypeBonusScaledByEvenness() {
        var diversitySource = mock(DiversityAssessmentSource.class);
        when(diversitySource.latestAssessment("t1", "agent-1"))
                .thenReturn(new EvidenceDiversityAssessment(0, 0, 51, 0, 0.0, 0,
                                                            Map.of(ActorType.AGENT, 50, ActorType.HUMAN, 1),
                                                            EvidenceDiversityLevel.UNKNOWN, List.of()));
        when(diversitySource.maxObservedDistance("t1")).thenReturn(0);
        var diversityInstance = (Instance<DiversityAssessmentSource>) mock(Instance.class);
        when(diversityInstance.isResolvable()).thenReturn(true);
        when(diversityInstance.get()).thenReturn(diversitySource);

        var sel = new SimpleAgentSelector(healthMock, trustSourceInstance, diversityInstance,
                                          0.0, 0.5, 0.03, 4, 0.02);
        var match = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), any(), any())).thenReturn(new CapabilityStatus.Ready());
        when(trustSourceMock.capabilityScore("agent-1", "cap-1")).thenReturn(OptionalDouble.of(0.8));

        var result = (AgentSelection.Selected) sel.select(List.of(match), SelectionContext.of("t1", "cap-1"));
        assertThat(result.diversityBonus()).isLessThan(0.005);
        assertThat(result.diversityBonus()).isGreaterThan(0.0);
    }

    @SuppressWarnings("unchecked")
    @Test
    void balancedActorTypesGetFullBonus() {
        var diversitySource = mock(DiversityAssessmentSource.class);
        when(diversitySource.latestAssessment("t1", "agent-1"))
                .thenReturn(new EvidenceDiversityAssessment(0, 0, 50, 0, 0.0, 0,
                                                            Map.of(ActorType.AGENT, 25, ActorType.HUMAN, 25),
                                                            EvidenceDiversityLevel.UNKNOWN, List.of()));
        when(diversitySource.maxObservedDistance("t1")).thenReturn(0);
        var diversityInstance = (Instance<DiversityAssessmentSource>) mock(Instance.class);
        when(diversityInstance.isResolvable()).thenReturn(true);
        when(diversityInstance.get()).thenReturn(diversitySource);

        var sel = new SimpleAgentSelector(healthMock, trustSourceInstance, diversityInstance,
                                          0.0, 0.5, 0.03, 4, 0.02);
        var match = matchWith("agent-1", "cap-1", new MatchDegree.Exact());
        when(healthMock.probe(any(), any(), any())).thenReturn(new CapabilityStatus.Ready());
        when(trustSourceMock.capabilityScore("agent-1", "cap-1")).thenReturn(OptionalDouble.of(0.8));

        var result = (AgentSelection.Selected) sel.select(List.of(match), SelectionContext.of("t1", "cap-1"));
        assertEquals(0.02, result.diversityBonus(), 0.001);
    }


    private AgentMatch matchWith(String agentId, String capName, MatchDegree degree) {
        var descriptor = AgentDescriptor.builder()
            .agentId(agentId).name(agentId).slot("worker").tenancyId("t1")
            .capabilities(List.of(AgentCapability.builder().name(capName).build()))
            .build();
        var resolved = new ResolvedCapability(
            AgentCapability.builder().name(capName).build(), degree);
        return new AgentMatch(descriptor, resolved);
    }
}
