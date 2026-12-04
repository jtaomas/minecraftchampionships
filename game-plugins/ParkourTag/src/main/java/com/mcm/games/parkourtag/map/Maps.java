package com.mcm.games.parkourtag.map;

import java.util.List;

/** Every MCC Parkour Tag map recreated so far, in build order. A game picks one finished map at random. */
public final class Maps {
    private Maps() {}

    public static List<PtMap> all() {
        // owner 2026-12-04: Factory taken out (3 maps x 3 rounds); FactoryMap.java stays for later
        return List.of(new DustbowlMap(), new UrbanJungleMap(), new StadiumMap());
    }
}
