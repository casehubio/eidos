package io.casehub.eidos.vocab;

import io.casehub.eidos.api.spi.VocabularyRegistrar;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class InteractionTypeVocabRegistrar implements VocabularyRegistrar {
    @Override
    public Class<InteractionTypeTerm> vocabulary() {
        return InteractionTypeTerm.class;
    }
}
