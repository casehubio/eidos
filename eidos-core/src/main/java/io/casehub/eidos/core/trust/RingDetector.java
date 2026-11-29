package io.casehub.eidos.core.trust;

import io.casehub.eidos.api.CoordinationEvidence;
import io.casehub.eidos.api.CoordinationFinding;
import io.casehub.eidos.api.CoordinationPattern;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class RingDetector {

    private final int minRingLength;
    private final int maxDepth;
    private final int minEndorsements;

    public RingDetector(int minRingLength, int maxDepth, int minEndorsements) {
        if (minRingLength < 2) throw new IllegalArgumentException("minRingLength must be >= 2");
        if (maxDepth < minRingLength) throw new IllegalArgumentException("maxDepth must be >= minRingLength");
        if (minEndorsements < 1) throw new IllegalArgumentException("minEndorsements must be >= 1");
        this.minRingLength = minRingLength;
        this.maxDepth = maxDepth;
        this.minEndorsements = minEndorsements;
    }

    public List<CoordinationFinding> detect(Map<String, Map<String, Long>> endorsementGraph) {
        Map<String, Map<String, Long>> filtered = filterEdges(endorsementGraph);
        Set<List<String>> foundRings = new LinkedHashSet<>();
        Set<String> allNodes = new HashSet<>(filtered.keySet());
        filtered.values().forEach(m -> allNodes.addAll(m.keySet()));

        for (String start : allNodes) {
            List<String> path = new ArrayList<>();
            path.add(start);
            dfs(start, path, filtered, foundRings);
        }

        List<CoordinationFinding> findings = new ArrayList<>();
        for (List<String> ring : foundRings) {
            long minEdge = computeMinEdgeCount(ring, filtered);
            findings.add(new CoordinationFinding(
                    CoordinationPattern.RING_ENDORSEMENT,
                    new LinkedHashSet<>(ring),
                    new CoordinationEvidence.RingEvidence(ring, minEdge)));
        }
        return findings;
    }

    private void dfs(String start, List<String> path,
                     Map<String, Map<String, Long>> graph,
                     Set<List<String>> foundRings) {
        if (path.size() > maxDepth) return;

        String current = path.getLast();
        Map<String, Long> neighbors = graph.getOrDefault(current, Map.of());

        for (String next : neighbors.keySet()) {
            if (next.equals(start) && path.size() >= minRingLength) {
                List<String> ring = canonicalize(new ArrayList<>(path));
                foundRings.add(ring);
                continue;
            }
            if (path.contains(next)) continue;
            path.add(next);
            dfs(start, path, graph, foundRings);
            path.removeLast();
        }
    }

    private List<String> canonicalize(List<String> ring) {
        int minIdx = 0;
        for (int i = 1; i < ring.size(); i++) {
            if (ring.get(i).compareTo(ring.get(minIdx)) < 0) {
                minIdx = i;
            }
        }
        List<String> canonical = new ArrayList<>();
        for (int i = 0; i < ring.size(); i++) {
            canonical.add(ring.get((minIdx + i) % ring.size()));
        }
        return canonical;
    }

    private Map<String, Map<String, Long>> filterEdges(
            Map<String, Map<String, Long>> graph) {
        Map<String, Map<String, Long>> filtered = new LinkedHashMap<>();
        for (var entry : graph.entrySet()) {
            Map<String, Long> edges = new LinkedHashMap<>();
            for (var edge : entry.getValue().entrySet()) {
                if (edge.getValue() >= minEndorsements) {
                    edges.put(edge.getKey(), edge.getValue());
                }
            }
            if (!edges.isEmpty()) {
                filtered.put(entry.getKey(), edges);
            }
        }
        return filtered;
    }

    private long computeMinEdgeCount(List<String> ring,
                                     Map<String, Map<String, Long>> graph) {
        long min = Long.MAX_VALUE;
        for (int i = 0; i < ring.size(); i++) {
            String from = ring.get(i);
            String to = ring.get((i + 1) % ring.size());
            long count = graph.getOrDefault(from, Map.of()).getOrDefault(to, 0L);
            min = Math.min(min, count);
        }
        return min;
    }
}
