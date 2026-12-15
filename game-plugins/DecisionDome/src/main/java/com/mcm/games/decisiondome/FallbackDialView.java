package com.mcm.games.decisiondome;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.TextDisplay;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import static com.mcm.games.decisiondome.DomeArena.c;

/** {@link DomeVenue} over the plugin-owned {@code mcc_dome} world. */
final class FallbackDialView implements DomeVenue {
    private final Plugin plugin;
    private final DomeArena arena;
    private final String sessionId;
    private DomeCubes cubes;
    private TextDisplay revealText;
    private int capacity;
    private double baseAngle = Math.PI / 2.0;

    FallbackDialView(Plugin plugin, DomeArena arena, String sessionId) {
        this.plugin = plugin;
        this.arena = arena;
        this.sessionId = sessionId;
    }

    @Override public String id() { return "mcc_dome"; }
    @Override public int apiVersion() { return 1; }
    @Override public World world() { return arena.world(); }
    @Override public boolean available() { return arena.ensureWorld() != null; }

    @Override public DialGeometry geometry() {
        return new DialGeometry(arena.floorY(), DomeArena.HUB_R, DomeArena.WEDGE_R, baseAngle);
    }

    @Override public Location center() { return arena.center(); }

    @Override public int capacity() { return capacity; }

    @Override public int podCount() { return DomeArena.POD_ANGLES_DEG.length; }

    @Override
    public boolean prepare(Dial dial) { return prepare(dial, java.util.Set.of()); }

    @Override
    public boolean prepare(Dial dial, java.util.Set<Integer> shown) {
        if (arena.ensureWorld() == null) return false;
        clearLabels();
        capacity = Math.max(1, dial.size());
        arena.buildDial(capacity, baseAngle);
        // owner 2026-12-15: game cubes on a white cross gantry + Coin Modifier boards (REPORT 7.2), replacing the
        // per-wedge TextDisplay + vanilla item. The dial blocks sit around world (0, 0), like wedgeCenter().
        cubes = new DomeCubes(plugin, uiTag(), arena.world(), 0.0, 0.0, arena.floorY() + 1.0,
                GantryLayout.of(capacity, baseAngle, DomeArena.HUB_R, DomeArena.WEDGE_R));
        cubes.build(dial, shown);
        for (int i = 0; i < capacity; i++) {
            Wedge wedge = dial.wedge(i);
            if (wedge != null) setWedge(i, wedge.state(), wedge.gameId(), i);
        }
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

    @Override public Location podSpawn(int pod) { return arena.podSpawn(pod); }

    @Override public java.util.List<int[]> podFloor(int pod) { return arena.podFloor(pod); }

    @Override public Location wedgeCenter(int slot) { return arena.wedgeCenter(slot); }

    @Override public Location at(double x, double z, double dy) { return arena.at(x, z, dy); }

    @Override
    public void setWedge(int slot, Wedge.State state, String gameId, int colorIndex) {
        // owner 2026-12-15: red while the game is still "?", white once revealed (also the winner), as in MCC
        switch (state) {
            case ACTIVE -> arena.setWedge(slot, Wedge.State.ACTIVE, cubes != null && !cubes.revealed(slot) ? 0 : 11);
            case HIGHLIGHT, WINNER -> arena.setWedge(slot, Wedge.State.ACTIVE, 11);
            default -> arena.setWedge(slot, state, colorIndex);
        }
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
            // owner 2026-12-15: reveal labels in yellow for everyone, breakdown kept ("5 votes (6 chickens, 1 frog)")
            cubes.label(slot, DomeArena.revealLabel(gameId, count, detail));
            cubes.labelsPublic(true);
        } else {
            cubes.label(slot, cubes.nameText(slot));
        }
    }

    @Override public void setDividers(double progress) { arena.setDividers(progress); }

    @Override public void setPodGate(int pod, boolean open) { }

    @Override public void setPodState(int pod, String state) { }

    @Override public void setPodColor(int pod, int colorIndex) { arena.setPodColor(pod, colorIndex); }

    @Override
    public void clearRuntime() {
        clearLabels();
        arena.clearRuntime();
        if (arena.world() != null) {
            for (org.bukkit.entity.Entity e : arena.world().getEntities()) {
                if (e.getScoreboardTags().contains(uiTag())) e.remove();
            }
        }
    }

    private void clearLabels() {
        if (cubes != null) cubes.clear();
        cubes = null;
        if (revealText != null && revealText.isValid()) revealText.remove();
        revealText = null;
    }

    @Override
    public void reveal(int slot, String gameId, VoteTally tally) {
        if (gameId == null) return;
        setWedge(slot, Wedge.State.WINNER, gameId, slot);
        VoteTally.Line line = tally == null ? null : tally.line(slot);
        updateLabel(slot, gameId, line == null ? 0 : line.score(), true, line == null ? null : line.breakdown());
        World w = arena.world();
        if (w == null) return;
        Location reveal = arena.revealLocation();
        // owner 2026-12-15: MCC reveal style: white game name, yellow "Teleporting soon..."
        revealText = w.spawn(reveal.clone().add(0, 9.5, 0), TextDisplay.class, d -> {
            d.setPersistent(false);
            d.addScoreboardTag(DomeArena.TAG);
            d.addScoreboardTag(uiTag());
            d.setBillboard(Display.Billboard.CENTER);
            d.setAlignment(TextDisplay.TextAlignment.CENTER);
            d.setShadowed(true);
            d.setBackgroundColor(Color.fromARGB(140, 0, 0, 0));
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(3f, 3f, 3f), new AxisAngle4f()));
            d.text(c("§f§l" + com.mcm.api.McmApi.displayName(gameId) + "\n§eTeleporting soon..."));
        });
    }

    @Override public Location revealLocation() { return arena.revealLocation(); }

    @Override public void showCountdown(int seconds) { }

    @Override
    public void tick(int totalTick) {
        if (cubes != null) cubes.tick(totalTick);
    }

    @Override public boolean isVenueWorld(World w) { return arena.isDomeWorld(w); }

    private String uiTag() { return DomeArena.TAG + ":" + sessionId + ":ui"; }
}
