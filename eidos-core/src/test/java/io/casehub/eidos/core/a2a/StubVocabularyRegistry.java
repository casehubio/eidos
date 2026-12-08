package io.casehub.eidos.core.a2a;

import io.casehub.eidos.api.DispositionAxis;
import io.casehub.eidos.api.MatchDegree;
import io.casehub.eidos.api.VocabularyInfo;
import io.casehub.eidos.api.VocabularyRegistry;
import io.casehub.eidos.api.VocabularyTerm;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

class StubVocabularyRegistry implements VocabularyRegistry {

    private final Map<String, List<String>> ancestorMap;

    StubVocabularyRegistry(Map<String, List<String>> ancestorMap) {
        this.ancestorMap = ancestorMap;
    }

    @Override public <T extends Enum<T> & VocabularyTerm> void register(Class<T> c) {}
    @Override public void register(String uri, String name, String version, String description, List<? extends VocabularyTerm> terms) {}
    @Override public boolean isRegistered(String uri) { return true; }
    @Override public Set<String> registeredUris() { return Set.of(); }
    @Override public Optional<? extends VocabularyTerm> resolve(String u, String v) { return Optional.empty(); }
    @Override public <T extends Enum<T> & VocabularyTerm> Optional<T> resolve(Class<T> vocab, String value) { return Optional.empty(); }
    @Override public List<? extends VocabularyTerm> allTerms(String u) { return List.of(); }
    @Override public Optional<String> equivalentValues(String fromUri, String val, String toUri) { return Optional.empty(); }
    @Override public Optional<String> equivalentValues(String fromUri, String val, String toUri, DispositionAxis axis) { return Optional.empty(); }
    @Override public <S extends Enum<S> & VocabularyTerm, T extends Enum<T> & VocabularyTerm> Optional<T> equivalentValues(S from, Class<T> targetVocab) { return Optional.empty(); }
    @Override public <S extends Enum<S> & VocabularyTerm, T extends Enum<T> & VocabularyTerm> Optional<T> equivalentValues(S from, Class<T> targetVocab, DispositionAxis axis) { return Optional.empty(); }
    @Override public Optional<VocabularyInfo> vocabularyMetadata(String u) { return Optional.empty(); }
    @Override public boolean subsumes(String vocabUri, String generalValue, String specificValue) { return false; }
    @Override public MatchDegree match(String vocabUri, String declaredValue, String requestedValue) { return new MatchDegree.None(); }

    @Override
    public List<? extends VocabularyTerm> ancestors(String uri, String value) {
        var key = uri + ":" + value;
        return ancestorMap.getOrDefault(key, List.of()).stream()
                .map(v -> (VocabularyTerm) new SimpleVocabTerm(v))
                .toList();
    }

    @Override public List<? extends VocabularyTerm> descendants(String u, String v) { return List.of(); }
    @Override public Map<String, Set<String>> expandForMatchingByVocabulary(String value) { return Map.of(); }

    record SimpleVocabTerm(String value) implements VocabularyTerm {
        @Override public String label() { return value; }
    }
}
