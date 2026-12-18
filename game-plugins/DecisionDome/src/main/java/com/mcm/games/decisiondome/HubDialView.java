package com.mcm.games.decisiondome;

import com.mcm.api.McmApi;
import com.mcm.api.McmLobby;
import org.bukkit.Color;
import org.bukkit.DyeColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.TextDisplay;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import static com.mcm.games.decisiondome.DomeArena.c;

/**
 * {@link DomeVenue} over the core's Decision Dome venue in the MCC hub. Uses the v2 geometry when
 * the venue exposes it (dial, wedges, pods, gates, dividers); the v1 pad methods remain as a
 * compatibility layer so an older venue still renders a usable board.
 */
final class HubDialView implements DomeVenue {
    static final DyeColor[] DYES = {
            DyeColor.RED, DyeColor.ORANGE, DyeColor.YELLOW, DyeColor.LIME, DyeColor.GREEN, DyeColor.CYAN,
            DyeColor.LIGHT_BLUE, DyeColor.BLUE, DyeColor.PURPLE, DyeColor.MAGENTA, DyeColor.PINK, DyeColor.WHITE};

    private final Plugin plugin;
    private final McmLobby.Venue venue;
    private final String sessionId;
    private DomeCubes cubes;
    private CeilingFixtures hiddenBoxes;
    private TextDisplay timer;
    private TextDisplay revealText;
    private int capacity;
    private DialGeometry geometry;
    private int lastSeconds = Integer.MIN_VALUE;

    HubDialView(Plugin plugin, McmLobby.Venue venue, String sessionId) {
        this.plugin = plugin;
        this.venue = venue;
        this.sessionId = sessionId;
        this.geometry = computeGeometry();
    }

    @Override public String id() { return "hub"; }
    @Override public int apiVersion() { return venue == null ? 0 : venue.apiVersion(); }
    @Override public World world() { return venue == null ? null : venue.world(); }
    @Override public boolean available() { return venue != null && venue.world() != null; }

    @Override public void configure(int n) {
        if (venue == null) return;
        try { venue.setDial(n); } catch (Throwable ignored) { }
        geometry = computeGeometry();
    }

    @Override public DialGeometry geometry() {
        if (geometry == null) geometry = computeGeometry();
        return geometry;
    }

    @Override public Location center() {
        if (venue == null) return null;
        Location c = venue.domeCenter();
        DialGeometry g = geometry();
        return new Location(c.getWorld(), c.getX(), g.floorY(), c.getZ());
    }

    @Override public int capacity() { return capacity; }

    @Override public int podCount() { return venue == null ? 10 : Math.max(1, venue.podCount()); }

    @Override
    public boolean prepare(Dial dial) { return prepare(dial, java.util.Set.of()); }

    @Override
    public boolean prepare(Dial dial, java.util.Set<Integer> shown) {
        if (venue == null || venue.world() == null) return false;
        clearLabels();
        capacity = Math.max(1, dial.size());
        try { venue.setDial(capacity); } catch (Throwable ignored) { }
        geometry = computeGeometry();
        // owner 2026-12-15: one game cube per wedge on a white cross gantry, plus two Coin Modifier boards (REPORT 7.2);
        // replaces the per-wedge TextDisplay + vanilla item. Display entities only: no block of the hub changes.
        DialGeometry g = geometry();
        Location c = venue.domeCenter();
        cubes = new DomeCubes(plugin, uiTag(), venue.world(), c.getX(), c.getZ(), g.floorY(), layout(c, g));
        cubes.build(dial, shown);
        for (int i = 0; i < capacity; i++) {
            Wedge wedge = dial.wedge(i);
            if (wedge != null) setWedge(i, wedge.state(), wedge.gameId(), wedge.colorIndex());
        }
        Location clock = venue.interiorClock();
        if (clock != null && clock.getWorld() != null) {
            timer = clock.getWorld().spawn(clock, TextDisplay.class, d -> {
                d.setPersistent(false);
                d.addScoreboardTag(DomeArena.TAG);
                d.addScoreboardTag(uiTag());
                d.setBillboard(Display.Billboard.VERTICAL);
                d.setAlignment(TextDisplay.TextAlignment.CENTER);
                d.setShadowed(true);
                d.setBackgroundColor(Color.fromARGB(150, 0, 0, 0));
                d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(6f, 6f, 6f), new AxisAngle4f()));
                d.text(c("§e§lVOTE!"));
            });
        }
        lastSeconds = Integer.MIN_VALUE;
        return true;
    }

    @Override
    public void flipCube(int slot, String gameId, boolean reveal, boolean animate) {
        if (cubes == null) return;
        cubes.flip(slot, gameId, reveal, animate);
        if (gameId != null) setWedge(slot, Wedge.State.ACTIVE, gameId, slot);
    }

    @Override
    public void setCoinMultiplier(double multiplier) {
        if (cubes != null) cubes.setMultiplier(multiplier);
    }

    /**
     * owner 2026-12-15 (2nd pass): the cubes take the place of the dome's own hanging ceiling boxes (one box per
     * wedge, nearest by angle), and those boxes become barrier blocks while the cubes are up so the cubes are solid.
     * Without enough boxes in the ceiling (older hub build) the cubes hang on the plugin's own gantry as before.
     */
    private GantryLayout layout(Location c, DialGeometry g) {
        GantryLayout gantry = GantryLayout.of(capacity, g.baseAngle(), g.innerRadius(), g.outerRadius());
        World w = venue.world();
        CeilingFixtures.restorePending(plugin);
        java.util.List<CeilingFixtures.Fixture> found = CeilingFixtures.scan(w, c.getX(), c.getZ(), g.floorY());
        double[] angles = new double[found.size()];
        for (int i = 0; i < angles.length; i++) {
            CeilingFixtures.Fixture f = found.get(i);
            angles[i] = Math.atan2(f.centreZ() - c.getZ(), f.centreX() - c.getX());
        }
        // owner 2026-12-18: "the cube on the very right behind Race, you can't see it". In the boxes' tight pairs one cube
        // covers its neighbour from the pods in line with the pair, so the cubes now hang on an even ring over the wedge
        // bisectors, as far out as the room allows (DomeVisualsTest: every cube >= 90% visible from every pod). The ceiling
        // boxes are cleared while the cubes are up and the cubes get barrier blocks, all put back afterwards.
        if (!found.isEmpty()) {
            int width = Integer.MAX_VALUE, top = Integer.MIN_VALUE;
            for (CeilingFixtures.Fixture f : found) {
                width = Math.min(width, f.width());
                top = Math.max(top, f.topFace());
            }
            final int w0 = width;
            GantryLayout.Ring ring = GantryLayout.pickRing(capacity, g.baseAngle(), c.getX(), c.getZ(), width, top,
                    (x, y, z) -> inBox(found, x, y, z) || w.getBlockAt(x, y, z).getType().isAir());
            if (ring != null) {
                java.util.List<int[]> solid = new java.util.ArrayList<>();
                for (int[] k : ring.corners()) {
                    for (int x = 0; x < w0; x++) for (int y = 0; y < w0; y++) for (int z = 0; z < w0; z++) {
                        solid.add(new int[]{k[0] + x, k[1] + y, k[2] + z});
                    }
                }
                hiddenBoxes = CeilingFixtures.swap(plugin, w, found, solid);
                plugin.getLogger().info("Decision Dome: " + capacity + " cubes on a ring r=" + ring.radius()
                        + (ring.lift() > 0 ? " (raised " + ring.lift() + ")" : "") + ", " + found.size() + " ceiling boxes cleared.");
                return GantryLayout.ringed(capacity, g.baseAngle(), GantryLayout.ringSpots(ring, c.getX(), c.getZ(), width),
                        width, top + ring.lift() - g.floorY());
            }
        }
        int[] slotOf = GantryLayout.assign(angles, capacity, g.baseAngle());
        if (slotOf == null) {
            plugin.getLogger().info("Decision Dome: " + found.size() + " ceiling boxes for " + capacity
                    + " games; cubes hang on the plugin gantry instead.");
            return gantry;
        }
        double[][] spots = new double[capacity][];
        java.util.List<CeilingFixtures.Fixture> used = new java.util.ArrayList<>();
        int width = Integer.MAX_VALUE, top = Integer.MIN_VALUE;
        for (int s = 0; s < capacity; s++) {
            CeilingFixtures.Fixture f = found.get(slotOf[s]);
            spots[s] = new double[]{f.centreX() - c.getX(), f.centreZ() - c.getZ()};
            used.add(f);
            width = Math.min(width, f.width());
            top = Math.max(top, f.topFace());
        }
        hiddenBoxes = CeilingFixtures.hide(plugin, w, used);
        return GantryLayout.hanging(capacity, g.baseAngle(), spots, width, top - g.floorY());
    }

    private static boolean inBox(java.util.List<CeilingFixtures.Fixture> boxes, int x, int y, int z) {
        for (CeilingFixtures.Fixture f : boxes) {
            if (x >= f.minX() && x <= f.maxX() && y >= f.minY() && y <= f.maxY() && z >= f.minZ() && z <= f.maxZ()) return true;
        }
        return false;
    }

    private DialGeometry computeGeometry() {
        if (venue == null) return DialGeometry.orrery();
        Location c = venue.domeCenter();
        Location w0 = venue.wedgeCenter(0);
        double outer = Math.max(3.0, venue.wedgeRadius());
        double inner;
        try { inner = venue.wedgeInnerRadius(); } catch (Throwable old) { inner = outer * 0.62; }   // older core
        inner = Math.max(0.5, Math.min(inner, outer - 1.0));
        double base = Math.atan2(w0.getZ() - c.getZ(), w0.getX() - c.getX());
        if (Double.isNaN(base) || (Math.abs(w0.getX() - c.getX()) < 1.0e-6 && Math.abs(w0.getZ() - c.getZ()) < 1.0e-6)) {
            base = Math.PI / 2.0;
        }
        return new DialGeometry(w0.getY(), inner, outer, base);
    }

    @Override public Location podSpawn(int pod) {
        if (venue == null) return null;
        try { return venue.podSpawn(pod); } catch (Throwable t) { return venue.interiorSpawn(); }
    }

    @Override public Location wedgeCenter(int slot) {
        if (venue == null) return null;
        return venue.wedgeCenter(slot);
    }

    @Override public Location at(double x, double z, double dy) {
        Location c = center();
        if (c == null) return null;
        return new Location(c.getWorld(), c.getX() + x, c.getY() + dy, c.getZ() + z);
    }

    @Override
    public void setWedge(int slot, Wedge.State state, String gameId, int colorIndex) {
        if (venue == null) return;
        // owner 2026-12-15: MCC dial colours (frames 23/24/27): red while the game is still "?", white once revealed
        // (also for the winner); removed / blank wedges stay dark
        DyeColor dye = switch (state) {
            case ACTIVE -> cubes != null && !cubes.revealed(slot) ? DyeColor.RED : DyeColor.WHITE;
            case HIGHLIGHT, WINNER -> DyeColor.WHITE;
            case REMOVED, BLANK -> null;
        };
        try { venue.setWedge(slot, dye, dye != null); } catch (Throwable ignored) { }
    }

    @Override
    public void updateLabel(int slot, String gameId, int count, boolean showCount) {
        updateLabel(slot, gameId, count, showCount, null);
    }

    @Override
    public void updateLabel(int slot, String gameId, int count, boolean showCount, String detail) {
        if (cubes == null) return;
        if (gameId == null) {
            cubes.label(slot, "");
            return;
        }
        if (showCount) {
            // owner 2026-12-15: reveal labels in yellow for everyone, with the breakdown kept ("5 votes (6 chickens, 1 frog)")
            cubes.label(slot, DomeArena.revealLabel(gameId, count, detail));
            cubes.labelsPublic(true);
        } else {
            cubes.label(slot, cubes.nameText(slot));
        }
    }

    @Override
    public void setDividers(double progress) {
        if (venue == null) return;
        try { venue.setDividers(progress); } catch (Throwable ignored) { }
    }

    @Override
    public void setPodGate(int pod, boolean open) {
        if (venue == null) return;
        try { venue.setPodGate(pod, open); } catch (Throwable ignored) { }
    }

    @Override
    public void setPodState(int pod, String state) {
        if (venue == null) return;
        try { venue.setPodState(pod, state); } catch (Throwable ignored) { }
    }

    @Override public void setPodColor(int pod, int colorIndex) { }

    @Override
    public void clearRuntime() {
        clearLabels();
        if (venue != null) {
            try { venue.clearRuntime(); } catch (Throwable ignored) { }
            try { venue.showCountdown(-1); } catch (Throwable ignored) { }
            World w = venue.world();
            if (w != null) {
                for (org.bukkit.entity.Entity e : w.getEntities()) {
                    if (e.getScoreboardTags().contains(uiTag())) e.remove();
                }
            }
        }
    }

    private void clearLabels() {
        if (cubes != null) cubes.clear();
        cubes = null;
        if (hiddenBoxes != null) hiddenBoxes.restore();
        hiddenBoxes = null;
        if (timer != null && timer.isValid()) timer.remove();
        if (revealText != null && revealText.isValid()) revealText.remove();
        timer = null;
        revealText = null;
        lastSeconds = Integer.MIN_VALUE;
    }

    @Override
    public void reveal(int slot, String gameId, VoteTally tally) {
        if (venue == null || gameId == null) return;
        setWedge(slot, Wedge.State.WINNER, gameId, slot);
        VoteTally.Line line = tally == null ? null : tally.line(slot);
        updateLabel(slot, gameId, line == null ? 0 : line.score(), true, line == null ? null : line.breakdown());
        try { venue.revealWedge(slot, gameId); } catch (Throwable ignored) { }
        Location surface = venue.revealSurface(0);
        if (surface == null) surface = venue.revealPodium();
        World w = venue.world();
        if (w == null || surface == null) return;
        // owner 2026-12-15: MCC reveal style (frames 06/29): white game name, yellow "Teleporting soon...", no gold star
        revealText = w.spawn(surface.clone().add(0, 5.8, 0), TextDisplay.class, d -> {
            d.setPersistent(false);
            d.addScoreboardTag(DomeArena.TAG);
            d.addScoreboardTag(uiTag());
            d.setBillboard(Display.Billboard.CENTER);
            d.setAlignment(TextDisplay.TextAlignment.CENTER);
            d.setShadowed(true);
            d.setBackgroundColor(Color.fromARGB(140, 0, 0, 0));
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(3f, 3f, 3f), new AxisAngle4f()));
            d.text(c("§f§l" + McmApi.displayName(gameId) + "\n§eTeleporting soon..."));
        });
    }

    @Override
    public Location revealLocation() {
        if (venue == null) return null;
        Location l = venue.revealSurface(0);
        return l == null ? venue.revealPodium() : l;
    }

    @Override
    public void showCountdown(int seconds) {
        if (seconds == lastSeconds) return;
        lastSeconds = seconds;
        if (venue != null) {
            try { venue.showCountdown(seconds); } catch (Throwable ignored) { }
        }
        if (timer != null && timer.isValid()) {
            String text = seconds < 0 ? "§d§lDECIDING..." :
                    (seconds <= 5 ? "§c§l" : seconds <= 10 ? "§6§l" : "§e§l")
                            + String.format("%d:%02d", seconds / 60, seconds % 60);
            timer.text(c(text));
        }
    }

    @Override
    public void tick(int totalTick) {
        if (cubes != null) cubes.tick(totalTick);
    }

    @Override public boolean isVenueWorld(World w) {
        return venue != null && w != null && w.equals(venue.world());
    }

    private String uiTag() { return DomeArena.TAG + ":" + sessionId + ":ui"; }
}
