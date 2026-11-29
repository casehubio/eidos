package io.casehub.eidos.runtime.health;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

@ConfigMapping(prefix = "casehub.eidos.coordination")
public interface CoordinationConfig {

    @WithDefault("true")
    boolean enabled();

    Optional<List<String>> tenancyIds();

    @WithDefault("PT1H")
    Duration analysisInterval();

    @WithDefault("P30D")
    Duration analysisWindow();

    @WithDefault("2")
    int stalenessFactor();

    RingConfig ring();

    TemporalConfig temporal();

    InsularGroupConfig insularGroup();

    interface RingConfig {
        @WithDefault("3")
        int minRingLength();

        @WithDefault("5")
        int maxDepth();

        @WithDefault("2")
        int minEndorsements();
    }

    interface TemporalConfig {
        @WithDefault("PT60S")
        Duration clusterWindow();

        @WithDefault("3")
        int minClusterSize();
    }

    interface InsularGroupConfig {
        @WithDefault("3")
        int minGroupSize();

        @WithDefault("2")
        int minCoAttestations();

        @WithDefault("0.8")
        double insularityThreshold();
    }
}
