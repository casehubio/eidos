package io.casehub.eidos.core.trust;

import io.casehub.eidos.api.CoordinationEvidence;
import io.casehub.eidos.api.CoordinationFinding;
import io.casehub.eidos.api.CoordinationPattern;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

public class InsularGroupDetector {

    private final int minGroupSize;
    private final int minCoAttestations;
    private final double insularityThreshold;

    public InsularGroupDetector(int minGroupSize, int minCoAttestations,
                                double insularityThreshold) {
        if (minGroupSize < 2) throw new IllegalArgumentException("minGroupSize must be >= 2");
        if (minCoAttestations < 1) throw new IllegalArgumentException("minCoAttestations must be >= 1");
        if (Double.isNaN(insularityThreshold) || insularityThreshold <= 0.0 || insularityThreshold > 1.0) {
            throw new IllegalArgumentException("insularityThreshold must be in (0.0, 1.0]");
        }
        this.minGroupSize = minGroupSize;
        this.minCoAttestations = minCoAttestations;
        this.insularityThreshold = insularityThreshold;
    }

    public List<CoordinationFinding> detect(
            Map<String, Map<String, Long>> endorsementGraph,
            Map<String, Long> totalAttestationsByAttestor) {

        Map<String, Set<String>> undirected = buildSymmetricGraph(endorsementGraph);
        Map<String, Set<String>> pruned = kCoreDecomposition(undirected, minCoAttestations);
        List<Set<String>> components = findConnectedComponents(pruned);

        List<CoordinationFinding> findings = new ArrayList<>();
        for (Set<String> component : components) {
            if (component.size() < minGroupSize) continue;

            long internalAttestations = 0;
            long totalAttestations = 0;
            for (String member : component) {
                Map<String, Long> edges = endorsementGraph.getOrDefault(member, Map.of());
                for (var edge : edges.entrySet()) {
                    if (component.contains(edge.getKey())) {
                        internalAttestations += edge.getValue();
                    }
                }
                totalAttestations += totalAttestationsByAttestor.getOrDefault(member, 0L);
            }

            if (totalAttestations == 0) continue;
            double insularity = (double) internalAttestations / totalAttestations;

            if (insularity >= insularityThreshold) {
                findings.add(new CoordinationFinding(
                        CoordinationPattern.INSULAR_GROUP,
                        new LinkedHashSet<>(component),
                        new CoordinationEvidence.InsularGroupEvidence(
                                insularity, component.size(),
                                internalAttestations, totalAttestations)));
            }
        }
        return findings;
    }

    private Map<String, Set<String>> buildSymmetricGraph(
            Map<String, Map<String, Long>> directed) {
        Map<String, Set<String>> undirected = new HashMap<>();
        for (var entry : directed.entrySet()) {
            String a = entry.getKey();
            for (var edge : entry.getValue().entrySet()) {
                String b = edge.getKey();
                long countAB = edge.getValue();
                long countBA = directed.getOrDefault(b, Map.of()).getOrDefault(a, 0L);
                if (countAB >= minCoAttestations && countBA >= minCoAttestations) {
                    undirected.computeIfAbsent(a, k -> new HashSet<>()).add(b);
                    undirected.computeIfAbsent(b, k -> new HashSet<>()).add(a);
                }
            }
        }
        return undirected;
    }

    private Map<String, Set<String>> kCoreDecomposition(
            Map<String, Set<String>> graph, int k) {
        Map<String, Set<String>> result = new HashMap<>();
        for (var entry : graph.entrySet()) {
            result.put(entry.getKey(), new HashSet<>(entry.getValue()));
        }

        boolean changed = true;
        while (changed) {
            changed = false;
            List<String> toRemove = new ArrayList<>();
            for (var entry : result.entrySet()) {
                if (entry.getValue().size() < k) {
                    toRemove.add(entry.getKey());
                }
            }
            for (String node : toRemove) {
                Set<String> neighbors = result.remove(node);
                if (neighbors != null) {
                    changed = true;
                    for (String neighbor : neighbors) {
                        Set<String> nEdges = result.get(neighbor);
                        if (nEdges != null) {
                            nEdges.remove(node);
                        }
                    }
                }
            }
        }
        return result;
    }

    private List<Set<String>> findConnectedComponents(Map<String, Set<String>> graph) {
        Set<String> visited = new HashSet<>();
        List<Set<String>> components = new ArrayList<>();

        for (String node : graph.keySet()) {
            if (visited.contains(node)) continue;
            Set<String> component = new LinkedHashSet<>();
            Queue<String> queue = new LinkedList<>();
            queue.add(node);
            visited.add(node);
            while (!queue.isEmpty()) {
                String current = queue.poll();
                component.add(current);
                for (String neighbor : graph.getOrDefault(current, Set.of())) {
                    if (visited.add(neighbor)) {
                        queue.add(neighbor);
                    }
                }
            }
            components.add(component);
        }
        return components;
    }
}
