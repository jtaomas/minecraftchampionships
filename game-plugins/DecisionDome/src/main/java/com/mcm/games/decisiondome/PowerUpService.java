package com.mcm.games.decisiondome;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Per-team power-ups for one vote. MVP: Glacia, Mitosis, Waxing/Waning, Swapping, Sticking,
 * Coin of Fate, Spellcheck, Swinging Watch, Frog/Mega eggs. Phase 2 (config): Levitas, Infernus,
 * Petrification, Transmutation, Cage, Freezing, Dunking.
 */
final class PowerUpService {
    interface Hooks {
        boolean throwExtraEgg(Player player, Egg.Kind kind);
        void grantEggItem(Player player, Egg.Kind kind);
        void announce(String message);
        void tell(Player player, String message);
        /** owner 2026-12-16: the dunk show (collapse, pool, title, chat, sounds). {@code by} == pod for a self-dunk. */
        void dunked(TeamPod pod, TeamPod by, Player byPlayer);
    }

    private final Plugin plugin;
    private final String sessionId;
    private final DomeSettings settings;
    private final EggService eggs;
    private final VoteEngine engine;
    private final DomeVenue venue;
    private final DomeRng rng;
    private final Hooks hooks;
    private final Map<String, List<PowerUp>> byTeam = new HashMap<>();
    private final Map<UUID, TeamPod> podOf;
    private long spellLockUntil;
    /** owner 2026-12-16: effects that stay visible while they last (sticky / burning / floating wedge, hypnosis). */
    private final List<long[]> wedgeFx = new ArrayList<>();     // {kind, slot, untilTick}
    private long hypnosisUntil;
    private static final int FX_STICKY = 0, FX_FIRE = 1, FX_FLOAT = 2;

    PowerUpService(Plugin plugin, String sessionId, DomeSettings settings, EggService eggs,
                   VoteEngine engine, DomeVenue venue, DomeRng rng, Hooks hooks, Map<UUID, TeamPod> podOf) {
        this.plugin = plugin;
        this.sessionId = sessionId;
        this.settings = settings;
        this.eggs = eggs;
        this.engine = engine;
        this.venue = venue;
        this.rng = rng;
        this.hooks = hooks;
        this.podOf = podOf;
    }

    /** owner 2026-12-04: weighted pick (powerups.weights.<id>, MCC-like rarity); weight 0 never drops. */
    private int weightedIndex(List<PowerUpRegistry.Def> pool) {
        double total = 0;
        for (PowerUpRegistry.Def d : pool) total += Math.max(0, settings.weight(d.id()));
        if (total <= 0) return rng.nextInt(pool.size());
        double r = rng.nextDouble() * total;
        for (int i = 0; i < pool.size(); i++) {
            r -= Math.max(0, settings.weight(pool.get(i).id()));
            if (r < 0) return i;
        }
        return pool.size() - 1;
    }

    /** Grant power-ups per team. Excluded on Game 1 and the audience vote by the caller/settings. */
    void grant(List<TeamPod> pods) {
        if (pods == null || pods.isEmpty()) return;
        List<PowerUpRegistry.Def> defs = new ArrayList<>(PowerUpRegistry.all(settings.phaseTwoPowerUps));
        int count = Math.min(settings.maxPowerUpsPerTeam, 1 + (engine.eventIndex() >= 4 ? 1 : 0));
        if (count <= 0 || defs.isEmpty()) return;
        for (TeamPod pod : pods) {
            if (pod.members().isEmpty()) continue;
            List<PowerUpRegistry.Def> pool = new ArrayList<>(defs);
            for (int i = 0; i < count && !pool.isEmpty(); i++) {
                PowerUpRegistry.Def def = pool.remove(weightedIndex(pool)); // owner 2026-12-04: rarity weights
                if (def.egg()) {
                    pod.addExtraEggs(1);
                    Player p = firstOnline(pod);
                    if (p != null) hooks.grantEggItem(p, def.eggKind());
                    // owner 2026-12-15: say what the egg does; a frog egg takes a vote AWAY from the wedge it lands in
                    // owner 2026-12-16: team icon + name like the other dome lines
                    DomeText.broadcast(v -> DomeText.team(v, pod.teamKey())
                            .append(Component.text(" received a ", NamedTextColor.WHITE))
                            .append(Component.text(def.name(), NamedTextColor.LIGHT_PURPLE))
                            .append(Component.text(" for reaching Game " + engine.eventIndex() + "! ", NamedTextColor.WHITE))
                            .append(Component.text("(" + def.lore() + ")", NamedTextColor.GRAY)));
                } else {
                    // owner 2026-12-16: MCC's Coin of Fate has three flips; everything else is one use
                    PowerUp instance = new PowerUp(def.id(), def.name(), def.category(), pod.teamKey(), null, charges(def));
                    byTeam.computeIfAbsent(pod.teamKey(), k -> new ArrayList<>()).add(instance);
                    for (UUID uuid : pod.members()) {
                        Player p = Bukkit.getPlayer(uuid);
                        if (p != null && p.isOnline()) {
                            p.getInventory().addItem(PowerUpRegistry.item(plugin, def, sessionId));
                        }
                    }
                    DomeText.broadcast(v -> DomeText.team(v, pod.teamKey())
                            .append(Component.text(" received the ", NamedTextColor.WHITE))
                            .append(Component.text(def.name(), NamedTextColor.LIGHT_PURPLE))
                            .append(Component.text(" for reaching Game " + engine.eventIndex() + "!", NamedTextColor.WHITE)));
                }
            }
        }
    }

    /** Right-click a power-up item. Returns true when the event was consumed. */
    boolean use(Player player, ItemStack item) {
        if (player == null || item == null) return false;
        if (!PowerUpRegistry.isPowerUp(item, sessionId)) return false;
        String id = PowerUpRegistry.idOf(item);
        PowerUpRegistry.Def def = PowerUpRegistry.byId(id);
        if (def == null) return false;
        TeamPod pod = podOf.get(player.getUniqueId());
        if (pod == null) {
            hooks.tell(player, "§cYou are not in a team pod.");
            return true;
        }
        if (pod.dunked()) {
            hooks.tell(player, "§cYour pod has been dunked; your power-ups are gone.");
            return true;
        }
        if (engine.phase() != Phase.VOTING && engine.phase() != Phase.SETTLE) {
            hooks.tell(player, "§7Power-ups are live only during the vote.");
            return true;
        }

        if (def.egg()) {
            if (hooks.throwExtraEgg(player, def.eggKind())) {
                removeFromTeam(pod, id);
            }
            return true;
        }

        if (def.category() != PowerUp.Category.RELIC && engine.totalTick() < spellLockUntil) {
            hooks.tell(player, "§dSpellcheck §7blocked that spell.");
            return true;
        }

        PowerUp instance = find(pod.teamKey(), id);
        if (instance == null || !instance.available()) {
            hooks.tell(player, "§7This power-up has already been used.");
            return true;
        }
        if (!instance.spend()) return true;

        Outcome outcome = apply(player, pod, def);
        if (outcome != null) {
            if (!instance.available() || pod.dunked()) removeFromTeam(pod, id);
            else {
                int left = instance.charges();
                for (UUID uuid : pod.members()) {
                    Player p = Bukkit.getPlayer(uuid);
                    if (p != null && p.isOnline()) hooks.tell(p, "§d" + def.name() + " §7has " + left + (left == 1 ? " use" : " uses") + " left.");
                }
            }
            // owner 2026-12-16: MCC: a big "<icon> Purple Pandas used Ultra Adhesive" title for everyone, then the item's
            // own chat line ("Watch your step, <player> made a segment all sticky!"). A dunk shows its own title instead.
            if (!outcome.ownTitle()) {
                DomeText.title(v -> DomeText.team(v, pod.teamKey())
                        .append(Component.text(" used ", NamedTextColor.WHITE))
                        .append(Component.text(def.name(), NamedTextColor.RED)), 50);
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (venue.isVenueWorld(p.getWorld())) p.playSound(p.getLocation(), useSound(def), 0.9f, 1.1f);
                }
            }
            if (outcome.chat() != null) DomeText.broadcast(outcome.chat());
        } else {
            // nothing to act on yet (no chicken hatched, no target team): keep the power-up
            instance.refund();
            hooks.tell(player, "§7Nothing for §d" + def.name() + " §7to act on yet. It's still yours.");
        }
        return true;
    }

    static int charges(PowerUpRegistry.Def def) { return PowerUp.chargesFor(def.id()); }

    /**
     * owner 2026-12-16: a player who joins a pod mid-vote (late joiner, team move) gets the team's unused power-up
     * items too; before, only the members online at the grant had them.
     */
    void giveHeld(Player player, TeamPod pod) {
        if (player == null || pod == null || pod.dunked()) return;
        for (PowerUp p : byTeam.getOrDefault(pod.teamKey(), List.of())) {
            if (!p.available()) continue;
            boolean has = false;
            for (ItemStack item : player.getInventory().getContents()) {
                if (PowerUpRegistry.isPowerUp(item, sessionId) && p.id().equals(PowerUpRegistry.idOf(item))) { has = true; break; }
            }
            PowerUpRegistry.Def def = PowerUpRegistry.byId(p.id());
            if (!has && def != null) player.getInventory().addItem(PowerUpRegistry.item(plugin, def, sessionId));
        }
    }

    /** What a used power-up did: its chat line (per viewer, for the team icons) and whether it shows its own title. */
    record Outcome(java.util.function.Function<Player, Component> chat, boolean ownTitle) {
        static Outcome of(java.util.function.Function<Player, Component> chat) { return new Outcome(chat, false); }
    }

    private static Component w(String s) { return Component.text(s, NamedTextColor.WHITE); }

    /** Apply a power-up. Null = nothing to act on (the power-up is kept). */
    private Outcome apply(Player player, TeamPod pod, PowerUpRegistry.Def def) {
        World w = venue.world();
        String team = pod.teamKey();
        String name = player.getName();
        java.util.function.Function<Player, Component> who = v -> DomeText.player(v, team, name);
        switch (def.id()) {
            case "glacia", "petrify" -> {
                Chicken target = engine.randomChicken(rng);
                if (target == null) return null;
                boolean stone = def.id().equals("petrify");
                engine.freezeChicken(target.id(), 20L * 60);
                target.look(stone ? "stone" : "ice");
                fx(w, target, stone ? Particle.CRIT : Particle.SNOWFLAKE);
                sfx(target, stone ? Sound.BLOCK_STONE_PLACE : Sound.BLOCK_GLASS_BREAK, stone ? 0.6f : 1.4f);
                return Outcome.of(v -> who.apply(v).append(w(stone ? " turned a chicken to stone!" : " froze a chicken!")));
            }
            case "mitosis" -> {
                Chicken target = engine.randomChicken(rng);
                if (target == null) return null;
                Chicken copy = engine.duplicateChicken(target.id());
                if (copy == null) return null;
                fx(w, target, Particle.HEART);
                sfx(target, Sound.ENTITY_SLIME_SQUISH, 1.3f);
                String what = target.frog() ? "frog" : "chicken";
                return Outcome.of(v -> who.apply(v).append(w(" made a copy of a " + what + "!")));
            }
            case "waxing", "waning" -> {
                Chicken target = engine.randomChicken(rng);
                if (target == null) return null;
                boolean grow = def.id().equals("waxing");
                target.scale(target.scalePercent() + (grow ? 25 : -20));
                fx(w, target, Particle.ENCHANT);
                sfx(target, grow ? Sound.ENTITY_PUFFER_FISH_BLOW_UP : Sound.ENTITY_PUFFER_FISH_BLOW_OUT, 1.0f);
                return Outcome.of(v -> who.apply(v).append(w(grow ? " made a chicken bigger!" : " made a chicken smaller!")));
            }
            case "swapping" -> {
                // owner 2026-12-16: two different mobs (the old double random pick refunded the spell on a repeat roll)
                List<Chicken> alive = new ArrayList<>();
                for (Chicken c : engine.chickens()) if (c.alive()) alive.add(c);
                if (alive.size() < 2) return null;
                Chicken a = alive.remove(rng.nextInt(alive.size()));
                Chicken b = alive.get(rng.nextInt(alive.size()));
                engine.swapChickens(a.id(), b.id());
                fx(w, a, Particle.PORTAL);
                fx(w, b, Particle.PORTAL);
                sfx(a, Sound.ENTITY_ENDERMAN_TELEPORT, 1.2f);
                return Outcome.of(v -> who.apply(v).append(w(" swapped two chickens!")));
            }
            case "sticking" -> {
                int slot = randomLiveSlot();
                if (slot < 0) return null;
                // owner 2026-12-16: MCC's Sticking lasts the rest of the vote (was 10 s); the segment stays green with slime
                long rest = engine.remainingTicks() + engine.durationOf(Phase.SETTLE) + 20;
                if (engine.phase() == Phase.SETTLE) rest = engine.remainingTicks() + 20;
                engine.stickyWedge(slot, rest);
                wedgeFx.add(new long[]{FX_STICKY, slot, engine.totalTick() + rest});
                Location l = venue.wedgeCenter(slot);
                if (l != null && l.getWorld() != null) l.getWorld().playSound(l, Sound.BLOCK_SLIME_BLOCK_PLACE, 1.5f, 0.7f);
                return Outcome.of(v -> w("Watch your step, ").append(who.apply(v)).append(w(" made a segment all sticky!")));
            }
            case "coin_of_fate" -> {
                // owner 2026-12-15: the "doubled" eggs can only be thrown while voting is open; after that the good side
                // did nothing (and the bad side still dunked), so keep the coin until a throw is possible
                if (engine.phase() != Phase.VOTING) return null;
                boolean good = rng.nextBoolean();
                if (good) {
                    for (UUID uuid : pod.members()) {
                        Player p = Bukkit.getPlayer(uuid);
                        if (p != null && p.isOnline()) hooks.grantEggItem(p, Egg.Kind.CHICKEN);
                    }
                    return Outcome.of(v -> who.apply(v).append(w(" flipped the Coin of Fate: "))
                            .append(DomeText.team(v, team)).append(w("'s eggs were doubled!")));
                }
                dunk(pod, pod, player);
                return new Outcome(null, true);   // the dunk show says it all
            }
            case "spellcheck" -> {
                // owner 2026-12-04: 6 s instead of 10 s; a second cast never shortens an active lock
                spellLockUntil = Math.max(spellLockUntil, engine.totalTick() + 120);
                return Outcome.of(v -> who.apply(v).append(w(" cast Spellcheck: no spells or curses for 6 seconds!")));
            }
            case "swinging_watch" -> {
                engine.freezeAll(100); // owner 2026-12-04: 5 s instead of 10 s
                hypnosisUntil = Math.max(hypnosisUntil, engine.totalTick() + 100);
                for (Chicken c : engine.chickens()) fx(w, c, Particle.NOTE);
                return Outcome.of(v -> who.apply(v).append(w(" hypnotised every chicken!")));
            }
            case "levitas" -> {
                int slot = randomLiveSlot();
                if (slot < 0) return null;
                engine.levitateWedge(slot, 160);
                wedgeFx.add(new long[]{FX_FLOAT, slot, engine.totalTick() + 160});
                Location l = venue.wedgeCenter(slot);
                if (l != null && l.getWorld() != null) l.getWorld().playSound(l, Sound.ENTITY_SHULKER_SHOOT, 1.2f, 0.8f);
                return Outcome.of(v -> who.apply(v).append(w(" made a segment float!")));
            }
            case "infernus" -> {
                int slot = randomLiveSlot();
                if (slot < 0) return null;
                engine.removeChickensInWedge(slot);
                wedgeFx.add(new long[]{FX_FIRE, slot, engine.totalTick() + 60});
                Location l = venue.wedgeCenter(slot);
                if (l != null && l.getWorld() != null) l.getWorld().playSound(l, Sound.ITEM_FIRECHARGE_USE, 1.5f, 0.7f);
                return Outcome.of(v -> who.apply(v).append(w(" set a segment on fire!")));
            }
            case "transmutation" -> {
                Chicken target = engine.randomChicken(rng);
                if (target == null) return null;
                engine.transmute(target.id());   // ChickenService swaps the mob (chicken <-> frog) on the next sync
                fx(w, target, Particle.WITCH);
                sfx(target, Sound.ENTITY_ZOMBIE_VILLAGER_CURE, 1.6f);
                return Outcome.of(v -> who.apply(v).append(w(" transmutated a chicken!")));
            }
            case "cage", "freezing", "dunking" -> {
                // owner 2026-12-16: a cage or a freeze only matters while teams can still throw; after the vote
                // closes the curse is kept instead of wasted
                if (!def.id().equals("dunking") && engine.phase() != Phase.VOTING) return null;
                TeamPod target = randomEnemyPod(pod);
                if (target == null) return null;
                long now = engine.totalTick();
                if (def.id().equals("cage")) {
                    target.cage(now + 200);
                    venue.setPodState(target.index(), "caged");
                    venue.setPodGate(target.index(), false);
                    podSound(target, Sound.BLOCK_CHAIN_PLACE, 0.6f);
                    return Outcome.of(v -> who.apply(v).append(w(" trapped ")).append(DomeText.team(v, target.teamKey()))
                            .append(w(" in a cage!")));
                }
                if (def.id().equals("freezing")) {
                    target.freeze(now + 200);
                    venue.setPodState(target.index(), "frozen");
                    podSound(target, Sound.BLOCK_POWDER_SNOW_PLACE, 0.7f);
                    return Outcome.of(v -> who.apply(v).append(w(" froze ")).append(DomeText.team(v, target.teamKey()))
                            .append(w("!")));
                }
                dunk(target, pod, player);
                return new Outcome(null, true);
            }
            default -> {
                return null;
            }
        }
    }

    private Sound useSound(PowerUpRegistry.Def def) {
        return switch (def.category()) {
            case CURSE -> Sound.ENTITY_EVOKER_PREPARE_ATTACK;
            case RELIC -> Sound.BLOCK_BEACON_POWER_SELECT;
            default -> Sound.ENTITY_EVOKER_CAST_SPELL;
        };
    }

    private void sfx(Chicken c, Sound sound, float pitch) {
        if (c == null) return;
        Location at = venue.at(c.x(), c.z(), 1.0);
        if (at != null && at.getWorld() != null) at.getWorld().playSound(at, sound, 1.2f, pitch);
    }

    private void podSound(TeamPod pod, Sound sound, float pitch) {
        Location l = venue.podSpawn(pod.index());
        if (l != null && l.getWorld() != null) l.getWorld().playSound(l, sound, 1.5f, pitch);
    }

    /** owner 2026-12-16: every dunk goes through here (Coin of Fate's bad side, the Dunking curse). */
    private void dunk(TeamPod pod, TeamPod by, Player byPlayer) {
        if (pod.dunked()) return;           // a pod is only dunked once per vote
        pod.dunk();
        strip(pod);
        hooks.dunked(pod, by, byPlayer);
    }

    /** A dunked team loses every remaining power-up. */
    void strip(TeamPod pod) {
        List<PowerUp> list = byTeam.get(pod.teamKey());
        if (list != null) {
            for (PowerUp p : list) p.cancel();
            list.clear();
        }
        for (UUID uuid : pod.members()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) continue;
            for (ItemStack item : p.getInventory().getContents()) {
                if (PowerUpRegistry.isPowerUp(item, sessionId)) p.getInventory().removeItem(item);
            }
        }
    }

    void tick() {
        long now = engine.totalTick();
        boolean voting = engine.phase() == Phase.VOTING;
        for (TeamPod pod : new java.util.LinkedHashSet<>(podOf.values())) {
            if (pod.dunked()) continue;   // owner 2026-12-16: never repaint a collapsed pod
            if ("caged".equals(pod.state()) && !pod.caged(now)) {
                pod.state("normal");
                venue.setPodState(pod.index(), "normal");
                // owner 2026-12-16: the gate only reopens while voting is open (it used to reopen during the settle)
                pod.gateOpen(voting);
                venue.setPodGate(pod.index(), voting);
            }
            if ("frozen".equals(pod.state()) && !pod.frozen(now)) {
                pod.state("normal");
                venue.setPodState(pod.index(), "normal");
                if (!voting) venue.setPodGate(pod.index(), false);
            }
            if (pod.frozen(now)) {
                Location l = venue.podSpawn(pod.index());
                if (l != null && l.getWorld() != null)
                    l.getWorld().spawnParticle(Particle.SNOWFLAKE, l.clone().add(0, 1.2, 0), 14, 1.4, 1.0, 1.4, 0.01);
            }
        }
        for (List<PowerUp> list : byTeam.values()) {
            for (PowerUp p : list) if (p.expired(now)) p.expire();
        }
        effectsTick(now);
    }

    /** owner 2026-12-16: keep the lasting effects visible (MCC: a sticky segment is covered in green slime). */
    private void effectsTick(long now) {
        World w = venue.world();
        if (w == null) return;
        wedgeFx.removeIf(f -> f[2] <= now);
        for (long[] f : wedgeFx) {
            int slot = (int) f[1];
            switch ((int) f[0]) {
                case FX_STICKY -> {
                    for (int i = 0; i < 26; i++) {
                        Location at = randomInWedge(slot, 0.15);
                        if (at == null) break;
                        w.spawnParticle(Particle.ITEM_SLIME, at, 2, 0.15, 0.02, 0.15, 0);
                        if (i % 3 == 0) w.spawnParticle(Particle.BLOCK, at, 2, 0.2, 0.02, 0.2, 0, Material.SLIME_BLOCK.createBlockData());
                    }
                    if (now % 20 == 0) {
                        Location c = venue.wedgeCenter(slot);
                        if (c != null) w.playSound(c, Sound.BLOCK_SLIME_BLOCK_STEP, 0.8f, 0.8f);
                    }
                }
                case FX_FIRE -> {
                    for (int i = 0; i < 14; i++) {
                        Location at = randomInWedge(slot, 0.2);
                        if (at == null) break;
                        w.spawnParticle(Particle.FLAME, at, 2, 0.15, 0.3, 0.15, 0.02);
                        if (i % 4 == 0) w.spawnParticle(Particle.LARGE_SMOKE, at, 1, 0.1, 0.2, 0.1, 0.01);
                    }
                }
                case FX_FLOAT -> {
                    for (int i = 0; i < 10; i++) {
                        Location at = randomInWedge(slot, 0.3);
                        if (at == null) break;
                        w.spawnParticle(Particle.END_ROD, at, 1, 0.1, 0.6, 0.1, 0.02);
                    }
                }
                default -> { }
            }
        }
        for (Chicken c : engine.chickens()) {
            if (!c.alive()) continue;
            Location at = venue.at(c.x(), c.z(), 0.6);
            if (at == null) continue;
            if (c.frozen(now)) {
                if ("stone".equals(c.look())) {
                    w.spawnParticle(Particle.BLOCK, at, 4, 0.25, 0.3, 0.25, 0, Material.STONE.createBlockData());
                } else {
                    w.spawnParticle(Particle.SNOWFLAKE, at, 3, 0.25, 0.3, 0.25, 0.005);
                    w.spawnParticle(Particle.BLOCK, at, 2, 0.25, 0.3, 0.25, 0, Material.ICE.createBlockData());
                }
            } else if (now < hypnosisUntil) {
                w.spawnParticle(Particle.NOTE, at.clone().add(0, 0.6, 0), 1, 0.2, 0.1, 0.2, 0);
            }
        }
    }

    /** A random point on a wedge's floor (dial band), {@code dy} above it. */
    private Location randomInWedge(int slot, double dy) {
        DialGeometry g = engine.dial().geometry();
        int n = engine.dial().size();
        if (n <= 0) return null;
        double step = g.step(n);
        java.util.concurrent.ThreadLocalRandom r0 = java.util.concurrent.ThreadLocalRandom.current();  // visuals only
        double a = g.boundaryAngle(slot, n) + (0.04 + r0.nextDouble() * 0.92) * step;
        double r = g.innerRadius() + 0.3 + r0.nextDouble() * Math.max(0.1, g.outerRadius() - g.innerRadius() - 0.6);
        return venue.at(Math.cos(a) * r, Math.sin(a) * r, dy);
    }

    private void removeFromTeam(TeamPod pod, String defId) {
        for (UUID uuid : pod.members()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) continue;
            for (ItemStack item : p.getInventory().getContents()) {
                if (defId.equals(PowerUpRegistry.idOf(item)) && sessionId.equals(PowerUpRegistry.sessionOf(item))) {
                    p.getInventory().removeItem(item);
                }
            }
        }
    }

    private PowerUp find(String team, String defId) {
        List<PowerUp> list = byTeam.get(team);
        if (list == null) return null;
        for (PowerUp p : list) if (p.id().equals(defId) && p.available()) return p;
        return null;
    }

    private TeamPod randomEnemyPod(TeamPod own) {
        List<TeamPod> others = new ArrayList<>();
        for (TeamPod p : new java.util.LinkedHashSet<>(podOf.values())) {
            // owner 2026-12-16: a dunked pod is out: no second dunk, no cage/freeze repainting its collapsed blocks
            if (p != own && !p.members().isEmpty() && !p.dunked()) others.add(p);
        }
        return others.isEmpty() ? null : others.get(rng.nextInt(others.size()));
    }

    private int randomLiveSlot() {
        List<Wedge> live = engine.dial().liveWedges();
        if (live.isEmpty()) return -1;
        return live.get(rng.nextInt(live.size())).slot();
    }

    private Player firstOnline(TeamPod pod) {
        for (UUID uuid : pod.members()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null && p.isOnline()) return p;
        }
        return null;
    }

    static String teamName(TeamPod pod) {
        return pod.teamKey() == null || pod.teamKey().isBlank() ? "Solos" : pod.teamKey();
    }

    private void fx(World w, Chicken c, Particle particle) {
        if (w == null || c == null) return;
        Location at = venue.at(c.x(), c.z(), 1.0);
        if (at == null) return;
        w.spawnParticle(particle, at, 12, 0.3, 0.4, 0.3, 0.02);
    }

    List<PowerUp> forTeam(String team) {
        return byTeam.getOrDefault(team, List.of());
    }

    int activeCount() {
        int n = 0;
        for (List<PowerUp> list : byTeam.values()) for (PowerUp p : list) if (p.state() == PowerUp.State.ACTIVE) n++;
        return n;
    }

    int heldCount() {
        int n = 0;
        for (List<PowerUp> list : byTeam.values()) for (PowerUp p : list) if (p.available()) n++;
        return n;
    }

    void clear() {
        for (List<PowerUp> list : byTeam.values()) for (PowerUp p : list) p.cancel();
        byTeam.clear();
    }
}
