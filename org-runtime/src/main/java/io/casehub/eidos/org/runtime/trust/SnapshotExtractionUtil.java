package io.casehub.eidos.org.runtime.trust;

import io.casehub.platform.api.identity.ActorType;

import java.util.List;
import java.util.Map;

public final class SnapshotExtractionUtil {

    public static final String SNAPSHOT_KEY = "org-distance";
    public static final String ATTESTOR_UNIT_IDS_KEY = "attestor-unit-ids";


    public static int extractDistance(Map<String, Object> snapshot) {
        if (snapshot == null || !snapshot.containsKey(SNAPSHOT_KEY)) {
            return -1;
        }
        Object raw = snapshot.get(SNAPSHOT_KEY);
        if (!(raw instanceof Number)) {
            return -1;
        }
        return ((Number) raw).intValue();
    }

    public static List<String> extractUnitIds(Map<String, Object> snapshot) {
        if (snapshot == null || !snapshot.containsKey(ATTESTOR_UNIT_IDS_KEY)) {
            return List.of();
        }
        Object raw = snapshot.get(ATTESTOR_UNIT_IDS_KEY);
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        return list.stream()
                   .filter(String.class::isInstance)
                   .map(String.class::cast)
                   .toList();
    }


    public static final String ATTESTOR_TYPE_KEY = "attestor-type";

    public static ActorType extractActorType(Map<String, Object> snapshot) {
        if (snapshot == null || !snapshot.containsKey(ATTESTOR_TYPE_KEY)) {
            return null;
        }
        Object raw = snapshot.get(ATTESTOR_TYPE_KEY);
        if (!(raw instanceof String s)) {
            return null;
        }
        try {
            return ActorType.valueOf(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private SnapshotExtractionUtil() {}
}
