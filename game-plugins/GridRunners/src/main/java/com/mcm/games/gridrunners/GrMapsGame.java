package com.mcm.games.gridrunners;

import com.mcm.api.McmGame;
import com.mcm.api.McmGameContext;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Owner 2026-12-01: one "Grid Runners" game in the menus with two maps: the MCC replica course ({@link MrGame}) and the
 * MCC x Minecraft 15th Anniversary course ({@link Mcc15Game}). Each game start runs one of them; everything is forwarded.
 */
final class GrMapsGame implements McmGame {
    static final String ID = "gridrunners";
    static final String REPLICA = "mcc_replica", ANNIVERSARY = "15th_anniversary";

    private final MrGame replica;
    private final Mcc15Game anniversary;
    private String forced;
    private McmGame running;

    GrMapsGame(MrGame replica, Mcc15Game anniversary) {
        this.replica = replica;
        this.anniversary = anniversary;
    }

    private McmGame live() { return running != null ? running : replica; }

    @Override public String id() { return ID; }
    @Override public String displayName() { return "Grid Runners"; }
    @Override public Material icon() { return replica.icon(); }
    @Override public String description() { return "Teams race their own lane of team rooms, then sprint to the finish. Two maps."; }
    @Override public boolean useCoreScoreboard() { return live().useCoreScoreboard(); }

    @Override public List<String> maps() {
        return anniversaryOn() ? List.of(REPLICA, ANNIVERSARY) : List.of(REPLICA);
    }

    /** Owner 2026-12-07: the 15th Anniversary map is out of the rotation unless maps.15th-anniversary is true. */
    private static boolean anniversaryOn() {
        if (!Mcc15Game.installed()) return false;
        org.bukkit.plugin.Plugin pl = org.bukkit.Bukkit.getPluginManager().getPlugin("McmGridRunners");
        if (pl == null) return false;
        pl.reloadConfig();
        return pl.getConfig().getBoolean("maps.15th-anniversary", false);
    }

    @Override public boolean forceNextMap(String id) {
        if (id == null) return false;
        String k = id.trim().toLowerCase();
        if (k.equals("replica") || k.equals("mcc") || k.equals(REPLICA)) { forced = REPLICA; return true; }
        if ((k.equals("15th") || k.equals("anniversary") || k.equals("mcc15") || k.equals(ANNIVERSARY)) && anniversaryOn()) {
            forced = ANNIVERSARY;
            return true;
        }
        return false;
    }

    @Override public void start(McmGameContext ctx) {
        String pick = forced;
        forced = null;
        if (pick == null) pick = maps().get(ThreadLocalRandom.current().nextInt(maps().size()));
        running = ANNIVERSARY.equals(pick) ? anniversary : replica;
        running.start(ctx);
    }

    @Override public void stop() {
        if (running != null) running.stop();
    }

    @Override public boolean onLateJoin(Player player, McmGameContext ctx) { return running != null && running.onLateJoin(player, ctx); }
    // owner 2026-12-15: team moves count at once; the running map moves the player between its lanes
    @Override public boolean onTeamChange(Player player, String oldSideKey, String newSideKey, McmGameContext ctx) {
        return running == null || running.onTeamChange(player, oldSideKey, newSideKey, ctx);
    }
    @Override public boolean skipWait() { return running != null && running.skipWait(); }
    @Override public boolean skipRound() { return running != null && running.skipRound(); }

    @Override public String currentMap() {
        if (running == null) return null;
        return running == anniversary ? ANNIVERSARY : REPLICA;
    }

    @Override public String currentMapTitle() {
        if (running == null) return null;
        return running == anniversary ? "15th Anniversary" : "MCC";
    }
}
