package com.mcm.games.hungergames;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntBinaryOperator;

/**
 * MCC-style team spawn pads, built by the game itself so they work on any map (procedural or imported).
 *
 * <p>One coloured pad per team on a ring around the map centre. A pad is a square of team-coloured concrete with the
 * team's players on distinct blocks: slots are a grid with 2 blocks between players (a team of up to 4 = 2x2 grid on a
 * 5x5 pad; up to 9 = 3x3 on a 7x7 pad). 10 teams x 4 players = 10 pads x 4 slots = 40 distinct spawn blocks, no
 * stacking and no mixing of teams. Pad sites are scored (blocks that would have to be cleared, height differences,
 * liquid, containers) so a pad avoids chests and buildings where it can; whatever is changed is journalled and
 * restored at the end of the game (and from the journal file after a crash).
 */
public final class TeamPads {
    public record Pad(int cx, int y, int cz, int half, Material concrete, List<Location> slots) {}

    private static final int SEARCH_DEPTH = 8;
    private static final int CLEAR_HEIGHT = 3;

    private final List<Pad> pads = new ArrayList<>();
    /** Original block data of every changed block, in the order they were changed. */
    private final List<int[]> journalPos = new ArrayList<>();
    private final List<BlockData> journalData = new ArrayList<>();

    public List<Pad> pads() {
        return pads;
    }

    public static Material concreteFor(String teamName) {
        if (teamName == null) return Material.WHITE_CONCRETE;
        return switch (teamName.toLowerCase(Locale.ROOT)) {
            case "red" -> Material.RED_CONCRETE;
            case "orange" -> Material.ORANGE_CONCRETE;
            case "yellow" -> Material.YELLOW_CONCRETE;
            case "lime" -> Material.LIME_CONCRETE;
            case "green" -> Material.GREEN_CONCRETE;
            case "cyan" -> Material.CYAN_CONCRETE;
            case "aqua" -> Material.LIGHT_BLUE_CONCRETE;
            case "blue" -> Material.BLUE_CONCRETE;
            case "purple" -> Material.PURPLE_CONCRETE;
            case "pink" -> Material.PINK_CONCRETE;
            default -> Material.WHITE_CONCRETE;
        };
    }

    /**
     * Plans and builds one pad per group.
     *
     * @param concretes   pad colour per group (index = group)
     * @param groupSizes  players per group
     * @param topY        highest solid (non-liquid, non-leaf) block at x,z
     * @param minRadius   smallest allowed pad-centre distance from the map centre (keeps pads off the central monument)
     * @param maxRadius   largest allowed pad-centre distance (keeps pads inside the map footprint)
     */
    public void build(World world, int centerX, int centerZ, List<Material> concretes, List<Integer> groupSizes,
                      IntBinaryOperator topY, int minRadius, int maxRadius) {
        pads.clear();
        int n = concretes.size();
        if (n == 0) return;
        int maxTeam = 1;
        for (int s : groupSizes) maxTeam = Math.max(maxTeam, s);
        int cols = (int) Math.ceil(Math.sqrt(maxTeam));
        int half = Math.max(2, cols);          // 2 -> 5x5, 3 -> 7x7
        int minSeparation = 2 * half + 3;      // at least a 2-block gap between neighbouring pads

        // ring radius: pads at least minSeparation apart along the ring
        double needed = n * (double) minSeparation / (2.0 * Math.PI);
        int base = (int) Math.min(maxRadius, Math.max(minRadius, Math.ceil(needed) + 2));
        int[] radii = {0, 4, -4, 8, -8, 12, 16, 20};
        int[] angleSteps = {0, 1, -1, 2, -2, 3, -3};
        double angleStep = Math.toRadians(Math.min(8.0, 180.0 / n));

        for (int i = 0; i < n; i++) {
            double baseAngle = (2.0 * Math.PI * i) / n;
            int bestScore = Integer.MAX_VALUE;
            int bestX = 0, bestZ = 0, bestY = 0;
            boolean found = false;
            search:
            for (int dr : radii) {
                int r = base + dr;
                if (r < minRadius || r > maxRadius) continue;
                for (int as : angleSteps) {
                    double a = baseAngle + as * angleStep;
                    int px = centerX + (int) Math.round(Math.cos(a) * r);
                    int pz = centerZ + (int) Math.round(Math.sin(a) * r);
                    if (tooClose(px, pz, minSeparation)) continue;
                    int[] res = score(world, px, pz, half, topY);
                    if (res == null) continue;
                    if (res[0] < bestScore) {
                        bestScore = res[0];
                        bestX = px; bestZ = pz; bestY = res[1];
                        found = true;
                        if (bestScore <= 2) break search;
                    }
                }
            }
            if (!found) {
                // last resort: ignore scoring, take the nominal ring position
                bestX = centerX + (int) Math.round(Math.cos(baseAngle) * base);
                bestZ = centerZ + (int) Math.round(Math.sin(baseAngle) * base);
                bestY = topY.applyAsInt(bestX, bestZ);
            }
            pads.add(construct(world, bestX, bestY, bestZ, half, cols, concretes.get(i), groupSizes.get(i), centerX, centerZ));
        }
    }

    /**
     * Fixed pads built into the map (map.yml {@code pads:}). Nothing is cleared or searched: the 5x5 base of each used
     * pad is recoloured to its team's concrete (journalled, so {@link #restore} puts the base back); unused pads stay
     * as built. Pads are handed out in random order every game so no team keeps a position.
     */
    public void useFixed(World world, List<ImportedSgWorld.PadSpec> specs, List<Material> concretes, List<Integer> groupSizes) {
        pads.clear();
        List<ImportedSgWorld.PadSpec> order = new ArrayList<>(specs);
        java.util.Collections.shuffle(order);
        for (int i = 0; i < concretes.size() && i < order.size(); i++) {
            ImportedSgWorld.PadSpec sp = order.get(i);
            Material concrete = concretes.get(i);
            for (int dx = -sp.half(); sp.blocks() && dx <= sp.half(); dx++) {
                for (int dz = -sp.half(); dz <= sp.half(); dz++) {
                    set(world.getBlockAt(sp.cx() + dx, sp.y(), sp.cz() + dz), concrete);
                }
            }
            int teamSize = Math.max(1, groupSizes.get(i));
            int cols = (int) Math.ceil(Math.sqrt(teamSize));
            List<Location> slots = new ArrayList<>();
            int placed = 0;
            for (int row = 0; row < cols && placed < teamSize; row++) {
                for (int col = 0; col < cols && placed < teamSize; col++) {
                    double ox = (col - (cols - 1) / 2.0) * 2.0;
                    double oz = (row - (cols - 1) / 2.0) * 2.0;
                    slots.add(new Location(world, sp.cx() + 0.5 + ox, sp.y() + 1.0, sp.cz() + 0.5 + oz, sp.yaw(), 0f));
                    placed++;
                }
            }
            pads.add(new Pad(sp.cx(), sp.y(), sp.cz(), sp.half(), concrete, slots));
        }
    }

    private boolean tooClose(int px, int pz, int minSeparation) {
        long minSq = (long) minSeparation * minSeparation;
        for (Pad p : pads) {
            long dx = p.cx() - px, dz = p.cz() - pz;
            if (dx * dx + dz * dz < minSq) return true;
        }
        return false;
    }

    /** Returns {score, padY} or null if the site is unusable (liquid/container/out of range). Lower is better. */
    private static int[] score(World world, int px, int pz, int half, IntBinaryOperator topY) {
        int centerY = topY.applyAsInt(px, pz);
        int score = 0;
        int minY = world.getMinHeight() + 2;
        int maxY = world.getMaxHeight() - CLEAR_HEIGHT - 2;
        if (centerY < minY || centerY > maxY) return null;
        for (int dx = -half; dx <= half; dx++) {
            for (int dz = -half; dz <= half; dz++) {
                int x = px + dx, z = pz + dz;
                int ty = topY.applyAsInt(x, z);
                score += Math.min(6, Math.abs(ty - centerY) * 2);
                for (int dy = 1; dy <= CLEAR_HEIGHT; dy++) {
                    Block b = world.getBlockAt(x, centerY + dy, z);
                    Material m = b.getType();
                    if (m.isAir()) continue;
                    if (b.isLiquid()) return null;
                    if (m == Material.CHEST || m == Material.TRAPPED_CHEST || m == Material.BARREL
                            || m == Material.ENDER_CHEST || m == Material.ENCHANTING_TABLE) {
                        return null;
                    }
                    score += m.name().endsWith("_LEAVES") || !m.isSolid() ? 0 : 1;
                }
                Block top = world.getBlockAt(x, centerY, z);
                if (top.isLiquid()) return null;
            }
        }
        return new int[]{score, centerY};
    }

    private Pad construct(World world, int px, int py, int pz, int half, int cols, Material concrete, int teamSize,
                          int centerX, int centerZ) {
        for (int dx = -half; dx <= half; dx++) {
            for (int dz = -half; dz <= half; dz++) {
                int x = px + dx, z = pz + dz;
                // support column under the pad so it never floats on sloped ground
                for (int y = py - 1; y >= Math.max(world.getMinHeight(), py - SEARCH_DEPTH); y--) {
                    Block b = world.getBlockAt(x, y, z);
                    if (b.getType().isSolid() && !b.isLiquid()) break;
                    set(b, Material.SMOOTH_STONE);
                }
                set(world.getBlockAt(x, py, z), concrete);
                for (int dy = 1; dy <= CLEAR_HEIGHT; dy++) {
                    Block b = world.getBlockAt(x, py + dy, z);
                    if (!b.getType().isAir()) set(b, Material.AIR);
                }
            }
        }
        // slots: grid with 2 blocks between players, centred on the pad
        List<Location> slots = new ArrayList<>();
        float yaw = (float) Math.toDegrees(Math.atan2(-(centerX - px), centerZ - pz));
        int placed = 0;
        for (int row = 0; row < cols && placed < Math.max(teamSize, 1); row++) {
            for (int col = 0; col < cols && placed < Math.max(teamSize, 1); col++) {
                double ox = (col - (cols - 1) / 2.0) * 2.0;
                double oz = (row - (cols - 1) / 2.0) * 2.0;
                slots.add(new Location(world, px + 0.5 + ox, py + 1.0, pz + 0.5 + oz, yaw, 0f));
                placed++;
            }
        }
        return new Pad(px, py, pz, half, concrete, slots);
    }

    private void set(Block b, Material m) {
        if (b.getType() == m) return;
        journalPos.add(new int[]{b.getX(), b.getY(), b.getZ()});
        journalData.add(b.getBlockData());
        b.setType(m, false);
    }

    /** Restores every block changed by {@link #build}. Safe to call twice. */
    public void restore(World world) {
        if (world != null) {
            for (int i = journalPos.size() - 1; i >= 0; i--) {
                int[] p = journalPos.get(i);
                world.getBlockAt(p[0], p[1], p[2]).setBlockData(journalData.get(i), false);
            }
        }
        journalPos.clear();
        journalData.clear();
        pads.clear();
    }

    /** Writes the restore journal so a crash mid-game can still be repaired on the next start. */
    public void saveJournal(Path file) {
        try {
            List<String> lines = new ArrayList<>(journalPos.size());
            for (int i = 0; i < journalPos.size(); i++) {
                int[] p = journalPos.get(i);
                lines.add(p[0] + " " + p[1] + " " + p[2] + " " + journalData.get(i).getAsString());
            }
            Files.createDirectories(file.getParent());
            Files.write(file, lines, StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // journal is best effort
        }
    }

    public static void deleteJournal(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
        }
    }

    /** Applies and deletes a journal left behind by a crash. Returns the number of blocks restored. */
    public static int restoreFromJournal(World world, Path file) {
        if (world == null || !Files.exists(file)) return 0;
        int n = 0;
        try {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            for (int i = lines.size() - 1; i >= 0; i--) {
                String[] parts = lines.get(i).split(" ", 4);
                if (parts.length < 4) continue;
                try {
                    BlockData data = org.bukkit.Bukkit.createBlockData(parts[3]);
                    world.getBlockAt(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]))
                            .setBlockData(data, false);
                    n++;
                } catch (IllegalArgumentException ignored) {
                    // skip bad line
                }
            }
        } catch (IOException ignored) {
        }
        deleteJournal(file);
        return n;
    }
}
