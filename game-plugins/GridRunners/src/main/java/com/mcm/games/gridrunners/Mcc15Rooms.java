package com.mcm.games.gridrunners;

import org.bukkit.Bukkit;
import org.bukkit.Color;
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
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Runtime logic of the five annex rooms (stages 4..8). Every room is a TEAM room (owner 2026-12-01: "it feels made for
 * one person"): the objective scales with the number of online players and gives every member a job.
 * <ul>
 *   <li><b>Target Booths</b> (1-1-1-1): every player is locked in his own booth and shoots the 3 targets of his range.
 *       Booths in use = online players (min 2, max 4); a short team switches booths with the button on the back wall.</li>
 *   <li><b>Hold the Bridge</b> (2-2): orange plates hold the orange bridge, blue plates the blue one. A full team needs 2
 *       players on a colour's plates; then everybody on the green exit pad.</li>
 *   <li><b>Beacon Climb</b>: light every lamp AT THE SAME TIME. A lamp stays lit while somebody stands on it and goes dark
 *       {@code climb.lamp-seconds} after he leaves, so the team spreads over the pillars. Lamps in use = players + 2 (3..6).</li>
 *   <li><b>Code Wall</b> (2-2): READERS (west side) see the numbered colour code, PRESSERS (east side) press the four big
 *       colour buttons in that order. Lamps on both sides show the progress; a wrong press resets the round.</li>
 *   <li><b>Secret Digits</b> (1-1-1-1): each player gets a secret digit (action bar); the team presses all digits on the
 *       keypad from the lowest to the highest, each digit by its owner. Lamps above the keypad show the progress.</li>
 * </ul>
 * The geometry is built once by {@link Mcc15Annex}; everything dynamic (lit targets, booth fronts, bridges, lamps, code
 * display, labels) is reset here when the lane's stage is prepared. All state lives on the {@link Mcc15Lane}.
 */
final class Mcc15Rooms {
    private final Mcc15Game g;
    private final Random rnd = new Random();

    Mcc15Rooms(Mcc15Game g) { this.g = g; }

    private World w() { return g.world; }

    private Block b(Mcc15Lane l, int x, int y, int z) { return g.world.getBlockAt(x, y, z + l.dz()); }

    private Location at(Mcc15Lane l, double x, double y, double z) { return new Location(g.world, x, y, z + l.dz()); }

    // ------------------------------------------------------------------ labels

    private UUID label(Mcc15Lane l, double x, double y, double z, String text, float scale) {
        UUID id = w().spawn(at(l, x, y, z), TextDisplay.class, t -> {
            g.tag(t, l);
            t.text(Msg.c(text));
            t.setBillboard(Display.Billboard.CENTER);
            t.setLineWidth(260);
            t.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(scale, scale, scale), new AxisAngle4f()));
        }).getUniqueId();
        l.roomEntities.add(id);
        return id;
    }

    private void named(Mcc15Lane l, String key, double x, double y, double z, String text, float scale) {
        l.labels.put(key, label(l, x, y, z, text, scale));
    }

    private void setText(Mcc15Lane l, String key, String text) {
        UUID id = l.labels.get(key);
        if (id != null && Bukkit.getEntity(id) instanceof TextDisplay t) t.text(Msg.c(text));
    }

    /** Big "how to play" board at the entrance of a room. */
    private void board(Mcc15Lane l, double x, double z, String title, String... lines) {
        StringBuilder sb = new StringBuilder("§e§l" + title);
        for (String s : lines) sb.append("\n§f").append(s);
        label(l, x, 68.2, z, sb.toString(), 0.9f);
    }

    private void lamp(Mcc15Lane l, int x, int y, int z, boolean lit) {
        Block bl = b(l, x, y, z);
        if (bl.getType() != Material.REDSTONE_LAMP) bl.setType(Material.REDSTONE_LAMP, false);
        if (bl.getBlockData() instanceof Lightable lt && lt.isLit() != lit) { lt.setLit(lit); bl.setBlockData(lt, false); }
    }

    private void dust(Location loc, Color c, int n) {
        w().spawnParticle(Particle.DUST, loc, n, 0.25, 0.1, 0.25, 0, new Particle.DustOptions(c, 1.4f));
    }

    private static int count(boolean[] a) { int n = 0; for (boolean x : a) if (x) n++; return n; }

    // ------------------------------------------------------------------ reset / cleanup

    void reset(Mcc15Lane l, int kind) {
        for (UUID u : l.roomEntities) { var e = Bukkit.getEntity(u); if (e != null) e.remove(); }
        l.roomEntities.clear();
        l.labels.clear();
        List<Player> ps = g.activePlayers(l);
        int n = Math.max(1, ps.size());
        switch (kind) {
            case Mcc15Course.ROOM_TARGETS -> targetsReset(l, n);
            case Mcc15Course.ROOM_BRIDGE -> bridgeReset(l, n);
            case Mcc15Course.ROOM_CLIMB -> climbReset(l, n);
            case Mcc15Course.ROOM_CODE -> codeReset(l, ps);
            case Mcc15Course.ROOM_DIGITS -> digitsReset(l, n);
            default -> { }
        }
    }

    void cleanup(Mcc15Lane l, int kind) {
        for (UUID u : l.roomEntities) { var e = Bukkit.getEntity(u); if (e != null) e.remove(); }
        l.roomEntities.clear();
        l.labels.clear();
        switch (kind) {
            case Mcc15Course.ROOM_TARGETS -> boothFronts(l, false);   // the booths open: walk out to the exit door
            case Mcc15Course.ROOM_BRIDGE -> { setBridge(l, 1, true, false); setBridge(l, 2, true, false); }   // both bridges stay for stragglers
            case Mcc15Course.ROOM_CODE -> codeGap(l, true);
            default -> { }
        }
    }

    /** Called when a player walks into (or is teleported into) the room of his team's current stage. */
    void onEnter(Player p, Mcc15Lane l, int kind) {
        switch (kind) {
            case Mcc15Course.ROOM_TARGETS -> {
                Integer bo = l.booth.get(p.getUniqueId());
                if (bo == null) { bo = leastUsedBooth(l); l.booth.put(p.getUniqueId(), bo); }
                toBooth(p, l, bo);
            }
            case Mcc15Course.ROOM_CODE -> {
                if (!l.pressers.contains(p.getUniqueId()) && !l.readers.contains(p.getUniqueId())) {
                    // late arrival: join the smaller group (pressers first)
                    if (l.pressers.size() <= l.readers.size()) l.pressers.add(p.getUniqueId()); else l.readers.add(p.getUniqueId());
                }
                if (l.pressers.contains(p.getUniqueId())) {
                    Location to = at(l, Mcc15Annex.PRESSER_SPAWN[0], Mcc15Annex.PRESSER_SPAWN[1], Mcc15Annex.PRESSER_SPAWN[2]);
                    to.setYaw(90f);   // facing the code lamps on the partition (west)
                    p.teleport(to);
                    Msg.title(p, "§d§lYou are a PRESSER", "§fListen to your readers, press the colours in order", 5, 60, 10);
                } else {
                    Msg.title(p, "§5§lYou are a READER", "§fCall out the colours 1, 2, 3... to your pressers", 5, 60, 10);
                }
            }
            case Mcc15Course.ROOM_DIGITS -> {
                String mine = digitsOf(l, p.getUniqueId());
                if (!mine.isEmpty()) {
                    Msg.title(p, "§eYour secret digit: §f§l" + mine, "§fTell your team. Lowest digit is pressed first!", 5, 70, 10);
                    Msg.send(p, "§e§l! §fYour secret digit is §e§l" + mine + "§f. Only YOU can press it on the keypad.");
                }
            }
            case Mcc15Course.ROOM_BRIDGE -> Msg.send(p, "§e§l! §fYour job: " + roleBridge(l));
            default -> { }
        }
    }

    /** Short job line for the action bar ("" = none). */
    String role(Mcc15Lane l, Player p, int kind) {
        UUID u = p.getUniqueId();
        return switch (kind) {
            case Mcc15Course.ROOM_TARGETS -> {
                Integer bo = l.booth.get(u);
                if (bo == null) yield "";
                int left = 0;
                for (int i = 0; i < 3; i++) if (!l.targetLit[bo * 3 + i]) left++;
                yield left == 0 ? "§aBooth " + (bo + 1) + " done! §7Press the back button to help another booth"
                        : "§6Booth " + (bo + 1) + ": §fshoot your " + left + " target" + (left == 1 ? "" : "s");
            }
            case Mcc15Course.ROOM_CODE -> l.pressers.contains(u) ? (l.codeBoth ? "§dSolo: §fread the code and press it" : "§dPRESSER: §fpress the colours your readers call")
                    : "§5READER: §fcall out the colours in order";
            case Mcc15Course.ROOM_DIGITS -> { String d = digitsOf(l, u); yield d.isEmpty() ? "" : "§eYour digit: §f§l" + d; }
            case Mcc15Course.ROOM_BRIDGE -> "§6" + roleBridge(l);
            default -> "";
        };
    }

    /** "x/y" progress for the action bar and the sidebar. */
    String progress(Mcc15Lane l, int kind) {
        return switch (kind) {
            case Mcc15Course.ROOM_TARGETS -> litTargets(l) + "/" + 3 * l.boothsActive;
            case Mcc15Course.ROOM_CLIMB -> litLamps(l) + "/" + l.lampsActive;
            case Mcc15Course.ROOM_CODE -> "round " + Math.min(l.codeRound + 1, g.codeRounds) + "/" + g.codeRounds + ", " + l.codeProgress + "/" + l.codeSeq.length;
            case Mcc15Course.ROOM_DIGITS -> l.digitProgress + "/" + l.digitCount;
            case Mcc15Course.ROOM_BRIDGE -> (l.bridge1 ? "§6orange ON§f" : "§7orange off§f") + ", " + (l.bridge2 ? "§bblue ON§f" : "§7blue off§f");
            default -> "";
        };
    }

    // ------------------------------------------------------------------ tick

    void tick(Mcc15Lane l, int kind) {
        int t = g.gameTick;
        switch (kind) {
            case Mcc15Course.ROOM_BRIDGE -> { if (t % 5 == 0) bridgeTick(l); }
            case Mcc15Course.ROOM_CLIMB -> { if (t % 5 == 0) climbTick(l); }
            case Mcc15Course.ROOM_DIGITS -> { if (t % 40 == 0) digitsAssign(l); }
            case Mcc15Course.ROOM_TARGETS -> { if (t % 40 == 0) boothParticles(l); }
            default -> { }
        }
    }

    // ================================================================== 4: Target Booths

    private void targetsReset(Mcc15Lane l, int players) {
        l.boothsActive = Math.max(2, Math.min(Mcc15Annex.BOOTHS, players));
        l.booth.clear();
        java.util.Arrays.fill(l.targetLit, false);
        boothFronts(l, true);
        for (int bo = 0; bo < Mcc15Annex.BOOTHS; bo++) {
            boolean on = bo < l.boothsActive;
            for (int i = 0; i < 3; i++) {
                int[] t = Mcc15Annex.TARGETS[bo * 3 + i];
                b(l, t[0], t[1], t[2]).setType(on ? Material.TARGET : Material.QUARTZ_BLOCK, false);
                if (!on) l.targetLit[bo * 3 + i] = true;   // closed booth: nothing to shoot
            }
            lamp(l, Mcc15Annex.BOOTH_FRONT_X, 67, Mcc15Annex.BOOTH_C[bo], false);
            int c = Mcc15Annex.BOOTH_C[bo];
            named(l, "booth" + bo, Mcc15Annex.BOOTH_FRONT_X - 0.6, 68.4, c + 0.5,
                    on ? "§6§lBOOTH " + (bo + 1) + "\n§fShoot your 3 targets: §e0/3" : "§7Booth " + (bo + 1) + "\n§7closed", 0.8f);
            if (on) label(l, Mcc15Annex.BOOTH_X0 + 0.6, 66.3, c + 0.5, "§7Next booth\n§8(button)", 0.5f);
        }
        // the players are assigned now; the rest are assigned on arrival
        List<Player> ps = g.activePlayers(l);
        ps.sort(Comparator.comparing(Player::getUniqueId));
        for (int i = 0; i < ps.size(); i++) l.booth.put(ps.get(i).getUniqueId(), i % l.boothsActive);
        board(l, 2186.5, 4309.5, "TARGET BOOTHS", "Everyone has their own booth.", "Shoot the 3 targets in YOUR range.", "All booths done = door opens.");
    }

    /** Booth fronts: closed = a 3-high wall with a 3-wide shooting slit at eye height; open = gone (room cleared). */
    private void boothFronts(Mcc15Lane l, boolean closed) {
        for (int bo = 0; bo < Mcc15Annex.BOOTHS; bo++) {
            int c = Mcc15Annex.BOOTH_C[bo];
            for (int z = Mcc15Annex.BOOTH_Z[bo][0]; z <= Mcc15Annex.BOOTH_Z[bo][1]; z++)
                for (int y = 64; y <= 66; y++) {
                    boolean slit = y == 65 && Math.abs(z - c) <= 1;
                    b(l, Mcc15Annex.BOOTH_FRONT_X, y, z).setType(closed && !slit ? Material.QUARTZ_BLOCK : Material.AIR, false);
                }
        }
    }

    private int leastUsedBooth(Mcc15Lane l) {
        int[] used = new int[Mcc15Annex.BOOTHS];
        for (int v : l.booth.values()) if (v >= 0 && v < used.length) used[v]++;
        int best = 0;
        for (int i = 1; i < l.boothsActive; i++) if (used[i] < used[best]) best = i;
        return best;
    }

    private void toBooth(Player p, Mcc15Lane l, int bo) {
        Location to = at(l, Mcc15Annex.BOOTH_X0 + 1.5, 64, Mcc15Annex.BOOTH_C[bo] + 0.5);
        to.setYaw(-90f);
        to.setPitch(0f);
        p.teleport(to);
        p.setVelocity(new Vector());
        Msg.title(p, "§6§lBooth " + (bo + 1), "§fShoot the 3 targets in front of you", 0, 40, 10);
    }

    private int litTargets(Mcc15Lane l) {
        int n = 0;
        for (int i = 0; i < 3 * l.boothsActive; i++) if (l.targetLit[i]) n++;
        return n;
    }

    void arrowHit(Mcc15Lane l, Block hit) {
        int lx = hit.getX(), ly = hit.getY(), lz = hit.getZ() - l.dz();
        for (int i = 0; i < Mcc15Annex.TARGETS.length; i++) {
            int[] t = Mcc15Annex.TARGETS[i];
            if (t[0] != lx || t[1] != ly || t[2] != lz) continue;
            if (l.targetLit[i]) return;
            l.targetLit[i] = true;
            hit.setType(Material.LIME_CONCRETE, false);
            Location loc = hit.getLocation().add(0.5, 0.5, 0.5);
            w().spawnParticle(Particle.HAPPY_VILLAGER, loc, 14, 0.4, 0.4, 0.4);
            int bo = i / 3, done = 0;
            for (int k = 0; k < 3; k++) if (l.targetLit[bo * 3 + k]) done++;
            setText(l, "booth" + bo, (done == 3 ? "§a§lBOOTH " + (bo + 1) + " DONE" : "§6§lBOOTH " + (bo + 1)) + "\n§fShoot your 3 targets: §e" + done + "/3");
            int all = litTargets(l), need = 3 * l.boothsActive;
            List<Player> team = g.online(l);
            if (done == 3) {
                lamp(l, Mcc15Annex.BOOTH_FRONT_X, 67, Mcc15Annex.BOOTH_C[bo], true);
                if (all < need) GrSounds.STEP_DONE.play(team);
                for (Player m : team) Msg.bar(m, "§aBooth " + (bo + 1) + " is done! §f(" + all + "/" + need + " targets)");
            } else {
                GrSounds.ACTION.play(team, 1f, 0.8f + 0.6f * all / need);
            }
            g.log("lane " + l.index + " targets " + all + "/" + need);
            if (all >= need) g.clearStage(l);
            return;
        }
    }

    private void boothParticles(Mcc15Lane l) {
        for (int bo = 0; bo < l.boothsActive; bo++)
            for (int k = 0; k < 3; k++) {
                if (l.targetLit[bo * 3 + k]) continue;
                int[] t = Mcc15Annex.TARGETS[bo * 3 + k];
                dust(at(l, t[0] - 0.3, t[1] + 0.5, t[2] + 0.5), Color.RED, 3);
            }
    }

    /** "Next booth" button on a booth's back wall. */
    private void boothSwitch(Player p, Mcc15Lane l, int fromBooth) {
        int next = (fromBooth + 1) % l.boothsActive;
        for (int i = 0; i < l.boothsActive; i++) {   // skip booths that are done
            int c = (fromBooth + 1 + i) % l.boothsActive;
            boolean open = false;
            for (int k = 0; k < 3; k++) if (!l.targetLit[c * 3 + k]) open = true;
            if (open) { next = c; break; }
        }
        l.booth.put(p.getUniqueId(), next);
        GrSounds.CLICK.play(p);
        toBooth(p, l, next);
    }

    // ================================================================== 5: Hold the Bridge

    private int platesNeeded(Mcc15Lane l) { return g.activePlayers(l).size() >= g.assistBelow ? 2 : 1; }

    private String roleBridge(Mcc15Lane l) {
        return platesNeeded(l) >= 2 ? "2 players hold the plates of a colour, the other 2 cross. Then swap!"
                : "stand on a plate of a colour: its bridge stays up " + g.bridgeAssistSeconds + "s after you leave";
    }

    private void bridgeReset(Mcc15Lane l, int players) {
        l.bridge1 = l.bridge2 = false;
        l.bridge1Until = l.bridge2Until = -1;
        l.held1 = l.held2 = -1;
        setBridge(l, 1, false, false);
        setBridge(l, 2, false, false);
        int need = players >= g.assistBelow ? 2 : 1;
        named(l, "b1", (Mcc15Annex.BRIDGE1_X0 + Mcc15Annex.BRIDGE1_X1) / 2.0 + 0.5, 67.5, 4309.0, bridgeText(1, 0, need, false), 1f);
        named(l, "b2", (Mcc15Annex.BRIDGE2_X0 + Mcc15Annex.BRIDGE2_X1) / 2.0 + 0.5, 67.5, 4309.0, bridgeText(2, 0, need, false), 1f);
        for (int[] p : Mcc15Annex.W_PLATES) label(l, p[0] + 0.5, 65.4, p[1] + 0.5, "§6§lORANGE\n§fplate", 0.6f);
        for (int[] p : Mcc15Annex.IW_PLATES) label(l, p[0] + 0.5, 65.4, p[1] + 0.5, "§6ORANGE", 0.5f);
        for (int[] p : Mcc15Annex.IE_PLATES) label(l, p[0] + 0.5, 66.0, p[1] + 0.5, "§bBLUE", 0.5f);
        for (int[] p : Mcc15Annex.E_PLATES) label(l, p[0] + 0.5, 65.4, p[1] + 0.5, "§b§lBLUE\n§fplate", 0.6f);
        label(l, (Mcc15Annex.PAD_X0 + Mcc15Annex.PAD_X1) / 2.0 + 0.5, 66.0, 4309.0, "§a§lEXIT PAD\n§fEveryone stand here", 0.8f);
        board(l, 2193.5, 4309.0, "HOLD THE BRIDGE",
                need >= 2 ? "2 players on the ORANGE plates = orange bridge." : "Stand on an ORANGE plate = orange bridge.",
                "The BLUE plates hold the blue bridge.", "Get the whole team onto the green EXIT PAD.");
    }

    private static String bridgeText(int which, int on, int need, boolean up) {
        String name = which == 1 ? "§6§lORANGE BRIDGE" : "§b§lBLUE BRIDGE";
        return name + "\n" + (up ? "§a§lUP" : "§c§lDOWN") + " §7- plates " + (on >= need ? "§a" : "§f") + Math.min(on, need) + "/" + need;
    }

    private boolean occupied(List<Player> ps, int ldz, int x, int z) {
        for (Player p : ps) {
            Location pl = p.getLocation();
            if (pl.getBlockX() == x && pl.getBlockZ() - ldz == z && Math.abs(pl.getY() - 64) < 1.3) return true;
        }
        return false;
    }

    private int occupiedCount(Mcc15Lane l, List<Player> ps, int[][] plates) {
        int n = 0;
        for (int[] p : plates) if (occupied(ps, l.dz(), p[0], p[1])) {
            n++;
            dust(at(l, p[0] + 0.5, 64.3, p[1] + 0.5), Color.LIME, 2);
        }
        return n;
    }

    private void bridgeTick(Mcc15Lane l) {
        List<Player> ps = g.activePlayers(l);
        int need = ps.size() >= g.assistBelow ? 2 : 1;
        int now = g.gameTick;
        int c1 = Math.max(occupiedCount(l, ps, Mcc15Annex.W_PLATES), occupiedCount(l, ps, Mcc15Annex.IW_PLATES));
        int c2 = Math.max(occupiedCount(l, ps, Mcc15Annex.IE_PLATES), occupiedCount(l, ps, Mcc15Annex.E_PLATES));
        boolean held1 = c1 >= need, held2 = c2 >= need;
        boolean assist = ps.size() < g.assistBelow;
        if (held1) l.bridge1Until = now + (assist ? g.bridgeAssistSeconds * 20 : 0);
        if (held2) l.bridge2Until = now + (assist ? g.bridgeAssistSeconds * 20 : 0);
        boolean on1 = held1 || now < l.bridge1Until, on2 = held2 || now < l.bridge2Until;
        if (c1 > Math.max(0, l.held1) || c2 > Math.max(0, l.held2)) GrSounds.CLICK.play(ps);
        boolean ch1 = on1 != l.bridge1, ch2 = on2 != l.bridge2;
        if (ch1) { l.bridge1 = on1; setBridge(l, 1, on1, true); }
        if (ch2) { l.bridge2 = on2; setBridge(l, 2, on2, true); }
        if (ch1 || c1 != l.held1) setText(l, "b1", bridgeText(1, c1, need, on1));
        if (ch2 || c2 != l.held2) setText(l, "b2", bridgeText(2, c2, need, on2));
        l.held1 = c1;
        l.held2 = c2;
        if (now % 10 == 0) {   // ghost outline of a bridge that is down
            if (!on1) for (int x = Mcc15Annex.BRIDGE1_X0; x <= Mcc15Annex.BRIDGE1_X1; x += 2) dust(at(l, x + 0.5, 64.0, 4309.0), Color.ORANGE, 1);
            if (!on2) for (int x = Mcc15Annex.BRIDGE2_X0; x <= Mcc15Annex.BRIDGE2_X1; x += 2) dust(at(l, x + 0.5, 64.0, 4309.0), Color.AQUA, 1);
        }
        // exit pad: every online member of the team on it
        if (ps.isEmpty()) return;
        int onPad = 0;
        for (Player p : ps) {
            Location pl = p.getLocation();
            double lz = pl.getZ() - l.dz();
            if (pl.getX() >= Mcc15Annex.PAD_X0 && pl.getX() < Mcc15Annex.PAD_X1 + 1 && lz >= Mcc15Annex.PAD_Z0 && lz < Mcc15Annex.PAD_Z1 + 1
                    && Math.abs(pl.getY() - 64) <= 1.5) onPad++;
        }
        if (onPad > 0 && onPad < ps.size() && now % 20 == 0)
            for (Player p : ps) Msg.bar(p, "§aExit pad: §f" + onPad + "/" + ps.size() + " players - everyone onto the green pad!");
        if (onPad >= ps.size()) g.clearStage(l);
    }

    private void setBridge(Mcc15Lane l, int which, boolean on, boolean sound) {
        int x0 = which == 1 ? Mcc15Annex.BRIDGE1_X0 : Mcc15Annex.BRIDGE2_X0, x1 = which == 1 ? Mcc15Annex.BRIDGE1_X1 : Mcc15Annex.BRIDGE2_X1;
        Material glass = which == 1 ? Mcc15Annex.BRIDGE1_GLASS : Mcc15Annex.BRIDGE2_GLASS;
        for (int x = x0; x <= x1; x++)
            for (int z = Mcc15Course.ANNEX_DOOR_Z0; z <= Mcc15Course.ANNEX_DOOR_Z1; z++)
                b(l, x, 63, z).setType(on ? glass : Material.AIR, false);
        if (sound) w().playSound(at(l, (x0 + x1) / 2.0, 64, Mcc15Course.ANNEX_DOOR_Z0),
                on ? Sound.BLOCK_BEACON_ACTIVATE : Sound.BLOCK_BEACON_DEACTIVATE, 0.9f, 1.4f);
    }

    // ================================================================== 6: Beacon Climb

    private void climbReset(Mcc15Lane l, int players) {
        l.lampsActive = Math.max(3, Math.min(Mcc15Annex.CLIMB.length, players + 2));
        java.util.Arrays.fill(l.lampLit, false);
        java.util.Arrays.fill(l.lampUntil, -1);
        for (int i = 0; i < Mcc15Annex.CLIMB.length; i++) {
            int[] c = Mcc15Annex.CLIMB[i];
            boolean on = i < l.lampsActive;
            if (on) lamp(l, c[0] + 1, c[2], c[1] + 1, false);
            else b(l, c[0] + 1, c[2], c[1] + 1).setType(Material.SMOOTH_QUARTZ, false);
            if (on) named(l, "lamp" + i, c[0] + 1.5, c[2] + 2.3, c[1] + 1.5, lampText(i, false, 0), 0.8f);
        }
        board(l, 2226.5, 4316.0, "BEACON CLIMB", "Light ALL " + l.lampsActive + " lamps at the same time!",
                "Stand on a lamp to light it.", "It goes dark " + g.climbLampSeconds + "s after you leave: spread out!");
    }

    private static String lampText(int i, boolean lit, int secondsLeft) {
        return (lit ? "§e§lLAMP " + (i + 1) + "\n" + (secondsLeft < 0 ? "§aHELD" : "§f" + secondsLeft + "s") : "§7§lLAMP " + (i + 1) + "\n§7dark");
    }

    private int litLamps(Mcc15Lane l) {
        int n = 0;
        for (int i = 0; i < l.lampsActive; i++) if (l.lampLit[i]) n++;
        return n;
    }

    private void climbTick(Mcc15Lane l) {
        int now = g.gameTick, hold = g.climbLampSeconds * 20;
        List<Player> ps = g.activePlayers(l);
        boolean[] standing = new boolean[l.lampsActive];
        for (Player p : ps) {
            Location pl = p.getLocation();
            double lz = pl.getZ() - l.dz();
            for (int i = 0; i < l.lampsActive; i++) {
                int[] c = Mcc15Annex.CLIMB[i];
                if (pl.getX() >= c[0] && pl.getX() < c[0] + 3 && lz >= c[1] && lz < c[1] + 3
                        && pl.getY() >= c[2] + 0.95 && pl.getY() < c[2] + 2.6) standing[i] = true;
            }
        }
        for (int i = 0; i < l.lampsActive; i++) {
            int[] c = Mcc15Annex.CLIMB[i];
            if (standing[i]) {
                l.lampUntil[i] = now + hold;
                if (!l.lampLit[i]) {
                    l.lampLit[i] = true;
                    lamp(l, c[0] + 1, c[2], c[1] + 1, true);
                    GrSounds.ACTION.play(g.online(l), 1f, 0.7f + 0.15f * litLamps(l));
                    w().spawnParticle(Particle.END_ROD, at(l, c[0] + 1.5, c[2] + 1.5, c[1] + 1.5), 16, 0.3, 0.6, 0.3, 0.03);
                    g.log("lane " + l.index + " lamp " + litLamps(l) + "/" + l.lampsActive);
                }
                setText(l, "lamp" + i, lampText(i, true, -1));
            } else if (l.lampLit[i]) {
                int left = (l.lampUntil[i] - now + 19) / 20;
                if (now >= l.lampUntil[i]) {
                    l.lampLit[i] = false;
                    lamp(l, c[0] + 1, c[2], c[1] + 1, false);
                    w().playSound(at(l, c[0] + 1.5, c[2] + 1, c[1] + 1.5), Sound.BLOCK_FIRE_EXTINGUISH, 0.8f, 1f);
                    for (Player m : g.online(l)) Msg.bar(m, "§cLamp " + (i + 1) + " went dark! §7Someone relight it.");
                    setText(l, "lamp" + i, lampText(i, false, 0));
                } else {
                    setText(l, "lamp" + i, lampText(i, true, left));
                }
            }
            if (l.lampLit[i] && now % 10 == 0)
                w().spawnParticle(Particle.END_ROD, at(l, c[0] + 1.5, c[2] + 2.5, c[1] + 1.5), 2, 0.1, 1.5, 0.1, 0.0);
        }
        if (litLamps(l) >= l.lampsActive) g.clearStage(l);
    }

    // ================================================================== 7: Code Wall

    private void codeReset(Mcc15Lane l, List<Player> ps) {
        l.codeRound = 0;
        l.pressers.clear();
        l.readers.clear();
        List<Player> sorted = new ArrayList<>(ps);
        sorted.sort(Comparator.comparing(Player::getUniqueId));
        // half read, half press (3 players: 1 reader, 2 pressers); a solo player does both
        int readers = sorted.size() / 2;
        for (int i = 0; i < sorted.size(); i++) (i < readers ? l.readers : l.pressers).add(sorted.get(i).getUniqueId());
        l.codeBoth = readers == 0;
        codeGap(l, false);
        for (int i = 0; i < Mcc15Annex.SLOT_Z.length; i++) {
            int z = Mcc15Annex.SLOT_Z[i];
            named(l, "rnum" + i, Mcc15Annex.CODE_PART_X0 - 0.4, Mcc15Annex.SLOT_Y0 + 3.4, z + 0.5, "§f§l" + (i + 1), 1.4f);
            named(l, "pnum" + i, Mcc15Annex.CODE_PART_X1 + 1.4, Mcc15Annex.PRESSER_LAMP_Y + 1.0, z + 0.5, "§f§l" + (i + 1), 1.0f);
        }
        for (int j = 0; j < 4; j++)
            label(l, Mcc15Annex.CODE_BUTTON_X[j] + 0.5, 67.3, Mcc15Course.ANNEX_Z1 - 0.6, Mcc15Annex.CODE_NAMES[j], 1.0f);
        board(l, 2262.5, 4300.0, "CODE WALL - READERS", "Tell your PRESSERS the colours", "in order: 1, 2, 3 ...", "(they are behind this wall)");
        board(l, 2279.5, 4300.0, "CODE WALL - PRESSERS", "Press the coloured buttons", "in the order your READERS call.", "Wrong colour = start again.");
        codeStart(l);
    }

    private void codeGap(Mcc15Lane l, boolean open) {
        for (int x = Mcc15Annex.CODE_PART_X0; x <= Mcc15Annex.CODE_PART_X1; x++)
            for (int z = Mcc15Annex.CODE_GAP_Z0; z <= Mcc15Annex.CODE_GAP_Z1; z++)
                for (int y = 64; y <= 66; y++) b(l, x, y, z).setType(open ? Material.AIR : Material.QUARTZ_BLOCK, false);
    }

    /** Draws the code (slots), the progress lamps and the slot numbers on both sides. */
    private void codeShow(Mcc15Lane l) {
        int len = l.codeSeq.length;
        for (int i = 0; i < Mcc15Annex.SLOT_Z.length; i++) {
            int z = Mcc15Annex.SLOT_Z[i];
            boolean used = i < len;
            Material colour = used ? Mcc15Annex.CODE_COLOURS[l.codeSeq[i]] : Material.GRAY_CONCRETE;
            for (int dz = -1; dz <= 1; dz++)
                for (int y = 0; y < 3; y++) {
                    b(l, Mcc15Annex.CODE_PART_X0, Mcc15Annex.SLOT_Y0 + y, z + dz).setType(colour, false);
                    b(l, Mcc15Annex.CODE_PART_X1, Mcc15Annex.PRESSER_MIRROR_Y0 + y, z + dz)
                            .setType(l.codeBoth && used ? colour : Material.QUARTZ_BLOCK, false);
                }
            if (used) {
                lamp(l, Mcc15Annex.CODE_PART_X0, Mcc15Annex.READER_LAMP_Y, z, i < l.codeProgress);
                lamp(l, Mcc15Annex.CODE_PART_X1, Mcc15Annex.PRESSER_LAMP_Y, z, i < l.codeProgress);
            } else {
                b(l, Mcc15Annex.CODE_PART_X0, Mcc15Annex.READER_LAMP_Y, z).setType(Material.QUARTZ_BLOCK, false);
                b(l, Mcc15Annex.CODE_PART_X1, Mcc15Annex.PRESSER_LAMP_Y, z).setType(Material.QUARTZ_BLOCK, false);
            }
            setText(l, "rnum" + i, used ? (i < l.codeProgress ? "§a§l" : "§f§l") + (i + 1) : "");
            setText(l, "pnum" + i, used ? (i < l.codeProgress ? "§a§l" : "§f§l") + (i + 1) : "");
        }
    }

    private void codeStart(Mcc15Lane l) {
        int len = Math.min(Mcc15Annex.SLOT_Z.length, 3 + l.codeRound);
        l.codeSeq = new int[len];
        for (int i = 0; i < len; i++) l.codeSeq[i] = rnd.nextInt(4);
        l.codeProgress = 0;
        codeShow(l);
    }

    private void codePress(Player p, Mcc15Lane l, int j) {
        if (!l.pressers.contains(p.getUniqueId()) && !l.codeBoth) return;   // readers are on the other side anyway
        List<Player> team = g.online(l);
        if (l.codeSeq.length > 0 && l.codeSeq[l.codeProgress] == j) {
            l.codeProgress++;
            codeShow(l);
            if (l.codeProgress >= l.codeSeq.length) {
                l.codeRound++;
                g.log("lane " + l.index + " code round " + l.codeRound + "/" + g.codeRounds);
                if (l.codeRound >= g.codeRounds) { GrSounds.KEY_USED.play(team); g.clearStage(l); return; }
                GrSounds.STEP_DONE.play(team);
                for (Player m : team) Msg.title(m, "§aCode " + l.codeRound + "/" + g.codeRounds + " correct!", "§fA longer code appears...", 0, 30, 10);
                codeStart(l);
            } else {
                GrSounds.ACTION.play(team, 1f, 0.8f + 0.12f * l.codeProgress);
                for (Player m : team) Msg.bar(m, "§aCorrect! §f" + l.codeProgress + "/" + l.codeSeq.length + " - next: colour §e" + (l.codeProgress + 1));
            }
        } else {
            l.codeProgress = 0;
            codeShow(l);
            GrSounds.WRONG.play(team);
            Location wall = at(l, Mcc15Annex.CODE_PART_X1 + 0.5, 66, 4309);
            w().spawnParticle(Particle.DUST, wall, 30, 0.2, 1.0, 6, 0, new Particle.DustOptions(Color.RED, 2f));
            for (Player m : team) Msg.title(m, "§c§lWRONG COLOUR", "§fStart again from colour 1", 0, 25, 8);
        }
    }

    // ================================================================== 8: Secret Digits

    private void digitsReset(Mcc15Lane l, int players) {
        l.digitCount = players >= 4 ? 4 : 3;
        List<Integer> all = new ArrayList<>();
        for (int d = 1; d <= 9; d++) all.add(d);
        Collections.shuffle(all, rnd);
        List<Integer> pick = new ArrayList<>(all.subList(0, l.digitCount));
        Collections.sort(pick);
        for (int i = 0; i < 4; i++) { l.digits[i] = i < l.digitCount ? pick.get(i) : 0; l.digitOwner[i] = null; }
        l.digitProgress = 0;
        digitsAssign(l);
        for (int r = 0; r < 3; r++)
            for (int c = 0; c < 3; c++) {
                final int digit = r * 3 + c + 1;
                label(l, 2318.5, Mcc15Annex.KEY_Y[r] + 0.75, Mcc15Annex.KEY_Z[c] + 0.5, "§e§l" + digit, 1.0f);
            }
        digitLamps(l);
        board(l, 2291.5, 4309.0, "SECRET DIGITS", "Each of you has a secret digit (see your screen).",
                "Say it out loud! Press the digits on the keypad", "from LOWEST to HIGHEST - each player presses their own.");
    }

    private void digitLamps(Mcc15Lane l) {
        for (int i = 0; i < 4; i++) {
            if (i < l.digitCount) lamp(l, 2319, Mcc15Annex.DIGIT_LAMP_Y, Mcc15Annex.DIGIT_LAMP_Z[i], i < l.digitProgress);
            else b(l, 2319, Mcc15Annex.DIGIT_LAMP_Y, Mcc15Annex.DIGIT_LAMP_Z[i]).setType(Material.BLACK_CONCRETE, false);
        }
    }

    /** Gives every digit an online owner (a short team owns several digits; an owner who left hands his over). */
    private void digitsAssign(Mcc15Lane l) {
        List<Player> ps = g.activePlayers(l);
        if (ps.isEmpty()) return;
        ps.sort(Comparator.comparing(Player::getUniqueId));
        for (int i = 0; i < l.digitCount; i++) {
            UUID o = l.digitOwner[i];
            boolean ok = false;
            if (o != null) for (Player p : ps) if (p.getUniqueId().equals(o)) ok = true;
            if (!ok) {
                Player best = ps.get(0);
                int bestN = 99;
                for (Player p : ps) {
                    int n = 0;
                    for (UUID u : l.digitOwner) if (p.getUniqueId().equals(u)) n++;
                    if (n < bestN) { bestN = n; best = p; }
                }
                l.digitOwner[i] = best.getUniqueId();
                if (o != null) Msg.send(best, "§e§l! §fYou now also own the secret digit §e§l" + l.digits[i] + "§f.");
            }
        }
    }

    /** The digits a player owns, e.g. "3, 7" (empty if none). */
    String digitsOf(Mcc15Lane l, UUID u) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < l.digitCount; i++) if (u.equals(l.digitOwner[i])) sb.append(sb.length() > 0 ? ", " : "").append(l.digits[i]);
        return sb.toString();
    }

    private void digitPress(Player p, Mcc15Lane l, int d) {
        List<Player> team = g.online(l);
        int i = l.digitProgress;
        if (i < l.digitCount && l.digits[i] == d && p.getUniqueId().equals(l.digitOwner[i])) {
            l.digitProgress++;
            digitLamps(l);
            g.log("lane " + l.index + " digits " + l.digitProgress + "/" + l.digitCount);
            if (l.digitProgress >= l.digitCount) { GrSounds.KEY_USED.play(team); g.clearStage(l); return; }
            GrSounds.ACTION.play(team, 1f, 0.8f + 0.15f * l.digitProgress);
            for (Player m : team) Msg.bar(m, "§a" + d + " is correct! §f" + l.digitProgress + "/" + l.digitCount + " - next: the next-lowest digit");
        } else {
            boolean ownsIt = false;
            for (int k = 0; k < l.digitCount; k++) if (l.digits[k] == d && p.getUniqueId().equals(l.digitOwner[k])) ownsIt = true;
            l.digitProgress = 0;
            digitLamps(l);
            GrSounds.WRONG.play(team);
            String why = ownsIt ? "a lower digit comes first" : "that is not your digit";
            for (Player m : team) Msg.title(m, "§c§lWRONG: §f" + d, "§f" + p.getName() + ": " + why + ". Start again from the lowest!", 0, 30, 8);
        }
    }

    // ------------------------------------------------------------------ buttons

    /** A right-click on a button inside the annex of the player's lane. */
    void press(Player p, Mcc15Lane l, Block bl) {
        int kind = g.kindOfLane(l);
        int lx = bl.getX(), ly = bl.getY(), lz = bl.getZ() - l.dz();
        if (kind == Mcc15Course.ROOM_TARGETS && lx == Mcc15Annex.BOOTH_X0 && ly == 65) {
            for (int bo = 0; bo < Mcc15Annex.BOOTHS; bo++) if (Mcc15Annex.BOOTH_C[bo] == lz) boothSwitch(p, l, bo);
        } else if (kind == Mcc15Course.ROOM_CODE && lz == Mcc15Course.ANNEX_Z1 - 1 && ly == 65) {
            for (int j = 0; j < 4; j++) if (Mcc15Annex.CODE_BUTTON_X[j] == lx) codePress(p, l, j);
        } else if (kind == Mcc15Course.ROOM_DIGITS && lx == 2318) {
            for (int r = 0; r < 3; r++)
                for (int c = 0; c < 3; c++)
                    if (Mcc15Annex.KEY_Y[r] == ly && Mcc15Annex.KEY_Z[c] == lz) digitPress(p, l, r * 3 + c + 1);
        }
    }
}
