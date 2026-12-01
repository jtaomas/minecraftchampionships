package com.mcm.games.gridrunners;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Lightable;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Runtime logic of the five annex rooms (stages 4..8): Target Booths, Hold the Bridge, Beacon Climb, Code Wall and
 * Secret Digits. The geometry is built once by {@link Mcc15Annex}; everything dynamic (lit targets, bridges, lamps,
 * code displays, digit labels) is reset here when a lane's stage is prepared. All state lives on the {@link Mcc15Lane}.
 */
final class Mcc15Rooms {
    private final Mcc15Game g;
    private final Random rnd = new Random();

    Mcc15Rooms(Mcc15Game g) { this.g = g; }

    private World w() { return g.world; }

    private Block b(Mcc15Lane l, int x, int y, int z) { return g.world.getBlockAt(x, y, z + l.dz()); }

    // ------------------------------------------------------------------ reset / cleanup

    void reset(Mcc15Lane l, int kind) {
        switch (kind) {
            case Mcc15Course.ROOM_TARGETS -> {
                java.util.Arrays.fill(l.targetLit, false);
                for (int[] t : Mcc15Annex.TARGETS) b(l, t[0], t[1], t[2]).setType(Material.TARGET, false);
            }
            case Mcc15Course.ROOM_BRIDGE -> {
                l.bridge1 = l.bridge2 = false;
                l.bridge1Until = l.bridge2Until = -1;
                setBridge(l, 1, false, false);
                setBridge(l, 2, false, false);
            }
            case Mcc15Course.ROOM_CLIMB -> {
                java.util.Arrays.fill(l.lampLit, false);
                for (int i = 0; i < Mcc15Annex.CLIMB.length; i++) setLamp(l, i, false);
            }
            case Mcc15Course.ROOM_CODE -> {
                l.codeRound = 0;
                codeStart(l);
            }
            case Mcc15Course.ROOM_DIGITS -> digitsStart(l);
            default -> { }
        }
    }

    void cleanup(Mcc15Lane l, int kind) {
        for (UUID u : l.roomEntities) { var e = org.bukkit.Bukkit.getEntity(u); if (e != null) e.remove(); }
        l.roomEntities.clear();
        if (kind == Mcc15Course.ROOM_BRIDGE) { setBridge(l, 1, false, false); setBridge(l, 2, false, false); }
    }

    /** "x/y" progress for the action bar. */
    String progress(Mcc15Lane l, int kind) {
        return switch (kind) {
            case Mcc15Course.ROOM_TARGETS -> count(l.targetLit) + "/" + l.targetLit.length;
            case Mcc15Course.ROOM_CLIMB -> count(l.lampLit) + "/" + l.lampLit.length;
            case Mcc15Course.ROOM_CODE -> Math.min(l.codeRound + 1, g.codeRounds) + "/" + g.codeRounds + " round";
            case Mcc15Course.ROOM_DIGITS -> l.digitProgress + "/4";
            default -> "";
        };
    }

    private static int count(boolean[] a) { int n = 0; for (boolean x : a) if (x) n++; return n; }

    // ------------------------------------------------------------------ tick

    void tick(Mcc15Lane l, int kind) {
        int t = g.gameTick;
        switch (kind) {
            case Mcc15Course.ROOM_BRIDGE -> { if (t % 5 == 0) bridgeTick(l); }
            case Mcc15Course.ROOM_CLIMB -> { if (t % 5 == 0) climbTick(l); }
            case Mcc15Course.ROOM_DIGITS -> { if (t % 40 == 0) digitsAssign(l); }
            default -> { }
        }
    }

    // ------------------------------------------------------------------ 4: Target Booths

    void arrowHit(Mcc15Lane l, Block hit) {
        int lx = hit.getX(), ly = hit.getY(), lz = hit.getZ() - l.dz();
        for (int i = 0; i < Mcc15Annex.TARGETS.length; i++) {
            int[] t = Mcc15Annex.TARGETS[i];
            if (t[0] != lx || t[1] != ly || t[2] != lz) continue;
            if (l.targetLit[i]) return;
            l.targetLit[i] = true;
            hit.setType(Material.GLOWSTONE, false);
            Location at = hit.getLocation().add(0.5, 0.5, 0.5);
            w().spawnParticle(Particle.HAPPY_VILLAGER, at, 10, 0.4, 0.4, 0.4);
            w().playSound(at, Sound.BLOCK_NOTE_BLOCK_CHIME, 1f, 0.8f + 0.04f * count(l.targetLit));
            g.log("lane " + l.index + " targets " + count(l.targetLit) + "/" + l.targetLit.length);
            if (count(l.targetLit) >= l.targetLit.length) g.clearStage(l);
            return;
        }
    }

    // ------------------------------------------------------------------ 5: Hold the Bridge

    private boolean occupied(List<Player> ps, int ldz, int x, int z) {
        for (Player p : ps) {
            Location pl = p.getLocation();
            if (pl.getBlockX() == x && pl.getBlockZ() - ldz == z && Math.abs(pl.getY() - 64) < 1.3) return true;
        }
        return false;
    }

    private int occupiedCount(Mcc15Lane l, List<Player> ps, int[][] plates) {
        int n = 0;
        for (int[] p : plates) if (occupied(ps, l.dz(), p[0], p[1])) n++;
        return n;
    }

    private void bridgeTick(Mcc15Lane l) {
        List<Player> ps = g.activePlayers(l);
        int need = ps.size() >= g.assistBelow ? 2 : 1;
        int now = g.gameTick;
        boolean held1 = occupiedCount(l, ps, Mcc15Annex.W_PLATES) >= need || occupiedCount(l, ps, Mcc15Annex.IW_PLATES) >= need;
        boolean held2 = occupiedCount(l, ps, Mcc15Annex.IE_PLATES) >= need || occupiedCount(l, ps, Mcc15Annex.E_PLATES) >= need;
        boolean assist = ps.size() < g.assistBelow;
        if (held1) l.bridge1Until = now + (assist ? g.bridgeAssistSeconds * 20 : 0);
        if (held2) l.bridge2Until = now + (assist ? g.bridgeAssistSeconds * 20 : 0);
        boolean on1 = held1 || now < l.bridge1Until, on2 = held2 || now < l.bridge2Until;
        if (on1 != l.bridge1) { l.bridge1 = on1; setBridge(l, 1, on1, true); g.log("lane " + l.index + " bridge1=" + (on1 ? "on" : "off") + " bridge2=" + (l.bridge2 ? "on" : "off")); }
        if (on2 != l.bridge2) { l.bridge2 = on2; setBridge(l, 2, on2, true); g.log("lane " + l.index + " bridge1=" + (l.bridge1 ? "on" : "off") + " bridge2=" + (on2 ? "on" : "off")); }
        // exit pad: every online member of the team on it
        if (ps.isEmpty()) return;
        for (Player p : ps) {
            Location pl = p.getLocation();
            double lz = pl.getZ() - l.dz();
            if (pl.getX() < Mcc15Annex.PAD_X0 || pl.getX() >= Mcc15Annex.PAD_X1 + 1 || lz < Mcc15Annex.PAD_Z0 || lz >= Mcc15Annex.PAD_Z1 + 1
                    || Math.abs(pl.getY() - 64) > 1.5) return;
        }
        g.clearStage(l);
    }

    private void setBridge(Mcc15Lane l, int which, boolean on, boolean sound) {
        int x0 = which == 1 ? Mcc15Annex.BRIDGE1_X0 : Mcc15Annex.BRIDGE2_X0, x1 = which == 1 ? Mcc15Annex.BRIDGE1_X1 : Mcc15Annex.BRIDGE2_X1;
        for (int x = x0; x <= x1; x++)
            for (int z = Mcc15Course.ANNEX_DOOR_Z0; z <= Mcc15Course.ANNEX_DOOR_Z1; z++)
                b(l, x, 63, z).setType(on ? Material.LIGHT_BLUE_STAINED_GLASS : Material.AIR, false);
        if (sound) w().playSound(new Location(w(), (x0 + x1) / 2.0, 64, Mcc15Course.ANNEX_DOOR_Z0 + l.dz()),
                on ? Sound.BLOCK_BEACON_ACTIVATE : Sound.BLOCK_BEACON_DEACTIVATE, 0.8f, 1.4f);
    }

    // ------------------------------------------------------------------ 6: Beacon Climb

    private void setLamp(Mcc15Lane l, int i, boolean lit) {
        int[] c = Mcc15Annex.CLIMB[i];
        Block bl = b(l, c[0] + 1, c[2], c[1] + 1);
        bl.setType(Material.REDSTONE_LAMP, false);
        if (bl.getBlockData() instanceof Lightable lt) { lt.setLit(lit); bl.setBlockData(lt, false); }
    }

    private void climbTick(Mcc15Lane l) {
        for (Player p : g.activePlayers(l)) {
            Location pl = p.getLocation();
            double lz = pl.getZ() - l.dz();
            for (int i = 0; i < Mcc15Annex.CLIMB.length; i++) {
                if (l.lampLit[i]) continue;
                int[] c = Mcc15Annex.CLIMB[i];
                if (pl.getX() >= c[0] && pl.getX() < c[0] + 3 && lz >= c[1] && lz < c[1] + 3
                        && pl.getY() >= c[2] + 0.95 && pl.getY() < c[2] + 2.6) {
                    l.lampLit[i] = true;
                    setLamp(l, i, true);
                    w().playSound(pl, Sound.BLOCK_NOTE_BLOCK_BELL, 1f, 0.7f + 0.1f * count(l.lampLit));
                    w().spawnParticle(Particle.END_ROD, pl.clone().add(0, 1, 0), 12, 0.3, 0.4, 0.3, 0.02);
                    g.log("lane " + l.index + " lamp " + count(l.lampLit) + "/" + l.lampLit.length);
                }
            }
        }
        if (count(l.lampLit) >= l.lampLit.length) g.clearStage(l);
    }

    // ------------------------------------------------------------------ 7: Code Wall

    private void codeShow(Mcc15Lane l, int wallZ, boolean show) {
        for (int i = 0; i < 5; i++)
            for (int x = 0; x < 2; x++)
                for (int y = 0; y < 2; y++)
                    b(l, Mcc15Annex.CODE_DISPLAY_X0 + i * Mcc15Annex.CODE_DISPLAY_STEP + x, Mcc15Annex.CODE_DISPLAY_Y + y, wallZ)
                            .setType(show && i < l.codeSeq.length ? Mcc15Annex.CODE_COLOURS[l.codeSeq[i]] : Material.BLACK_CONCRETE, false);
    }

    private void codeStart(Mcc15Lane l) {
        int len = Math.min(5, 3 + l.codeRound);
        l.codeSeq = new int[len];
        for (int i = 0; i < len; i++) l.codeSeq[i] = rnd.nextInt(4);
        l.codeProgress = 0;
        codeShow(l, Mcc15Course.ANNEX_Z0, true);
        codeShow(l, Mcc15Course.ANNEX_Z1, g.activePlayers(l).size() < g.assistBelow);   // a short team sees the code on both walls
    }

    private void codePress(Player p, Mcc15Lane l, int j) {
        Location at = p.getLocation();
        if (l.codeSeq.length > 0 && l.codeSeq[l.codeProgress] == j) {
            l.codeProgress++;
            w().playSound(at, Sound.BLOCK_NOTE_BLOCK_CHIME, 1f, 0.8f + 0.15f * l.codeProgress);
            if (l.codeProgress >= l.codeSeq.length) {
                l.codeRound++;
                g.log("lane " + l.index + " code round " + l.codeRound + "/" + g.codeRounds);
                if (l.codeRound >= g.codeRounds) { g.clearStage(l); return; }
                for (Player m : g.activePlayers(l)) Msg.bar(m, "§aRound complete! A new code appears.");
                w().playSound(at, Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
                codeStart(l);
            }
        } else {
            l.codeProgress = 0;
            w().playSound(at, Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.6f);
            for (Player m : g.activePlayers(l)) Msg.bar(m, "§cWrong colour! Start the code again.");
        }
    }

    // ------------------------------------------------------------------ 8: Secret Digits

    private void digitsStart(Mcc15Lane l) {
        List<Integer> all = new ArrayList<>();
        for (int d = 1; d <= 9; d++) all.add(d);
        Collections.shuffle(all, rnd);
        List<Integer> pick = new ArrayList<>(all.subList(0, 4));
        Collections.sort(pick);
        for (int i = 0; i < 4; i++) { l.digits[i] = pick.get(i); l.digitOwner[i] = null; }
        l.digitProgress = 0;
        digitsAssign(l);
        if (l.roomEntities.isEmpty()) {
            for (int r = 0; r < 3; r++)
                for (int c = 0; c < 3; c++) {
                    Location at = new Location(w(), 2318.5, Mcc15Annex.KEY_Y[r] + 0.9, Mcc15Annex.KEY_Z[c] + 0.5 + l.dz());
                    final int digit = r * 3 + c + 1;
                    l.roomEntities.add(w().spawn(at, TextDisplay.class, t -> {
                        g.tag(t, l);
                        t.text(Msg.c("§e§l" + digit));
                        t.setBillboard(Display.Billboard.CENTER);
                    }).getUniqueId());
                }
        }
    }

    /** Gives every digit an online owner (a short team owns several digits; an owner who left hands his over). */
    private void digitsAssign(Mcc15Lane l) {
        List<Player> ps = g.activePlayers(l);
        if (ps.isEmpty()) return;
        for (int i = 0; i < 4; i++) {
            UUID o = l.digitOwner[i];
            boolean ok = false;
            if (o != null) for (Player p : ps) if (p.getUniqueId().equals(o)) ok = true;
            if (!ok) {
                // least-loaded online player
                Player best = ps.get(0);
                int bestN = 99;
                for (Player p : ps) {
                    int n = 0;
                    for (UUID u : l.digitOwner) if (p.getUniqueId().equals(u)) n++;
                    if (n < bestN) { bestN = n; best = p; }
                }
                l.digitOwner[i] = best.getUniqueId();
            }
        }
    }

    /** The digits a player owns, e.g. "3, 7" (empty if none). */
    String digitsOf(Mcc15Lane l, UUID u) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 4; i++) if (u.equals(l.digitOwner[i])) sb.append(sb.length() > 0 ? ", " : "").append(l.digits[i]);
        return sb.toString();
    }

    private void digitPress(Player p, Mcc15Lane l, int d) {
        Location at = p.getLocation();
        if (l.digitProgress < 4 && l.digits[l.digitProgress] == d && p.getUniqueId().equals(l.digitOwner[l.digitProgress])) {
            l.digitProgress++;
            w().playSound(at, Sound.BLOCK_NOTE_BLOCK_CHIME, 1f, 0.8f + 0.15f * l.digitProgress);
            g.log("lane " + l.index + " digits " + l.digitProgress + "/4");
            if (l.digitProgress >= 4) g.clearStage(l);
        } else {
            l.digitProgress = 0;
            w().playSound(at, Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.6f);
            for (Player m : g.activePlayers(l)) Msg.bar(m, "§cWrong digit or wrong player! Start again from the smallest digit.");
        }
    }

    // ------------------------------------------------------------------ buttons

    /** A right-click on a button inside the annex of the player's lane. */
    void press(Player p, Mcc15Lane l, Block bl) {
        int kind = g.kindOfLane(l);
        int lx = bl.getX(), ly = bl.getY(), lz = bl.getZ() - l.dz();
        if (kind == Mcc15Course.ROOM_CODE && lz == Mcc15Course.ANNEX_Z1 - 1 && ly == 65) {
            for (int j = 0; j < 4; j++) if (Mcc15Annex.CODE_BUTTON_X[j] == lx) codePress(p, l, j);
        } else if (kind == Mcc15Course.ROOM_DIGITS && lx == 2318) {
            for (int r = 0; r < 3; r++)
                for (int c = 0; c < 3; c++)
                    if (Mcc15Annex.KEY_Y[r] == ly && Mcc15Annex.KEY_Z[c] == lz) digitPress(p, l, r * 3 + c + 1);
        }
    }
}
