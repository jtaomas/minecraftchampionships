package com.mcm.games.bingo;

import org.bukkit.block.Biome;

import java.util.*;

/**
 * What one game area provides: the biomes that really exist inside its border (from the plugin's own layout) and the
 * structures that are there for sure. Items on the card are drawn only from what this set satisfies.
 * Tags: {@code b:<biome key>} for a biome, {@code s:<structure>} for a structure, and runtime facts the game checks in the
 * world at card-draw time (see {@link Guarantee}): {@code m:<mob>} a mob a challenge needs is there or can be put at its home,
 * {@code r:<thing>} a block was found (a village bell, an Ancient City shrieker, a cave spider spawner), {@code a:<fact>} a
 * fact about the game ({@link #MANY_BIOMES} is added here from the biome count; hostile spawning, teammates, ...).
 */
public final class Env {
    public final Set<String> tags;
    /** Biomes within about 220 blocks of the start (tag form {@code b:<name>}); structures are never "near". */
    public final Set<String> near;

    public Env(Collection<Biome> biomes, Collection<String> structures) { this(biomes, structures, Set.of()); }

    public Env(Collection<Biome> biomes, Collection<String> structures, Collection<Biome> nearBiomes) {
        this(biomes, structures, nearBiomes, Set.of());
    }

    /** {@code extra}: runtime tags ({@code m:}, {@code r:}, {@code a:}) the game found true in this world. */
    public Env(Collection<Biome> biomes, Collection<String> structures, Collection<Biome> nearBiomes, Collection<String> extra) {
        Set<String> t = new HashSet<>();
        for (Biome b : biomes) t.add(biomeTag(b));
        for (String s : structures) t.add("s:" + s);
        if (new HashSet<>(biomes).size() >= BingoItem.BIOMES) t.add(MANY_BIOMES);
        t.addAll(extra);
        this.tags = Collections.unmodifiableSet(t);
        Set<String> n = new HashSet<>();
        for (Biome b : nearBiomes) n.add(biomeTag(b));
        this.near = Collections.unmodifiableSet(n);
    }

    /** True if at least one tag of {@code anyOf} is a biome near the start. */
    public boolean nearHas(Set<String> anyOf) {
        for (String s : anyOf) if (near.contains(s)) return true;
        return false;
    }

    public static String biomeTag(Biome b) { return "b:" + b.name().toLowerCase(Locale.ROOT); }

    /** True if at least one tag of {@code anyOf} is present. */
    public boolean has(Set<String> anyOf) {
        for (String s : anyOf) if (tags.contains(s)) return true;
        return false;
    }

    public boolean satisfies(BingoItem item) {
        for (Set<String> need : item.needs) if (!has(need)) return false;
        return true;
    }

    /** The requirements of {@code item} this area does not meet, as their player-facing names (empty: it can be drawn). */
    public List<String> missing(BingoItem item) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < item.needs.size(); i++) if (!has(item.needs.get(i))) out.add(item.needName(i));
        return out;
    }

    /** Area has at least {@link BingoItem#BIOMES} biomes (cave biomes count): "visit 5 biomes" is possible. */
    public static final String MANY_BIOMES = "a:many_biomes";

    /**
     * An Env for offline estimates (CardCheck) that assumes every runtime check passes: the challenges' own biome and
     * structure requirements still apply.
     */
    public static Env assumingRuntime(Collection<Biome> biomes, Collection<String> structures, Collection<Biome> nearBiomes) {
        return new Env(biomes, structures, nearBiomes, BingoItem.RUNTIME_TAGS);
    }

    /** Structures this plugin guarantees in every area without placing them (vanilla, per-chunk chance). */
    public static final List<String> ALWAYS_STRUCTURES = List.of("mineshaft");

    @Override public String toString() { return new TreeSet<>(tags).toString(); }
}
