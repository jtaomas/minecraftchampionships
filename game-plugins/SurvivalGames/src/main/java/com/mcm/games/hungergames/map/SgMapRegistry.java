package com.mcm.games.hungergames.map;

import java.util.List;
import java.util.Locale;

/**
 * Registry of procedural Survival Games maps.
 */
public final class SgMapRegistry {
    private static final List<SgMap> ALL = List.of();  // procedural maps (City District, Woodland Basin, Harbour Citadel) removed from the pool

    private SgMapRegistry() {}

    public static List<String> ids() {
        return ALL.stream().map(SgMap::id).toList();
    }

    public static SgMap byId(String id) {
        if (id != null) {
            String lower = id.toLowerCase(Locale.ROOT);
            for (SgMap m : ALL) {
                if (m.id().equals(lower)) return m;
            }
        }
        return null;
    }

    public static List<SgMap> all() {
        return ALL;
    }
}
