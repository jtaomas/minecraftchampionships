package com.mcm.games.skybattlemcc;

import io.papermc.paper.event.player.PlayerTrackEntityEvent;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Owner 2026-12-07: teammates glow for each other (per viewer; enemies never see the outline). Sends one player an
 * entity-metadata packet with the glowing bit set on a teammate, so only that viewer sees the outline through blocks;
 * the client colours it by the target's scoreboard team colour (the core's coloured name-tag teams). Paper 1.21.1 runs
 * with Mojang names, so this is plain reflection on {@code net.minecraft} (no ProtocolLib, no NMS compile dependency);
 * copied from Survival Games' TeamGlowPackets.
 *
 * <p>The server resends the real flags whenever the target sneaks, sprints, catches fire, is re-tracked after a
 * teleport and so on, which wipes the fake bit, so the outline is reapplied every {@link #PERIOD} ticks and a tick after
 * every teleport, respawn, world change or re-track. {@link #stop()} sends the real flags back. Config
 * {@code team-glow: false} turns it off.
 */
final class TeamGlow implements Listener {
    static final long PERIOD = 10L;

    private final Plugin plugin;
    private final Supplier<? extends Collection<? extends Player>> players;
    private final Function<Player, String> sideOf;
    private final Predicate<Player> glows;
    /** viewer -> targets currently shown glowing to that viewer */
    private final Map<UUID, Set<UUID>> shown = new HashMap<>();
    private BukkitTask task;
    private boolean refreshQueued;

    /**
     * @param players everyone who may see or show an outline (the game's participants)
     * @param sideOf  the player's team key (null or "SOLO:..." = no teammates); viewer and target must share it
     * @param glows   whether this player's outline is shown to teammates now (alive, in the round)
     */
    TeamGlow(Plugin plugin, Supplier<? extends Collection<? extends Player>> players,
             Function<Player, String> sideOf, Predicate<Player> glows) {
        this.plugin = plugin;
        this.players = players;
        this.sideOf = sideOf;
        this.glows = glows;
    }

    /** Starts the outlines (no-op when {@code team-glow: false} or the packets are unavailable). */
    void start() {
        if (task != null) return;
        if (!plugin.getConfig().getBoolean("team-glow", true)) return;
        if (!Packets.init(plugin)) return;
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, PERIOD);
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    /** Stops and sends every outlined player's real flags back to the viewers who saw the outline. */
    void stop() {
        if (task != null) { task.cancel(); task = null; }
        HandlerList.unregisterAll(this);
        clearAll();
    }

    /** Re-sends the outlines right away (after a respawn / teleport the game made itself). */
    void refresh() {
        if (task != null) tick();
    }

    private void tick() {
        Map<UUID, Set<UUID>> want = new HashMap<>();
        List<Player> all = new ArrayList<>();
        try {
            for (Player p : players.get()) if (p != null && p.isOnline()) all.add(p);
        } catch (RuntimeException e) {
            return;
        }
        for (Player t : all) {
            if (t.isDead() || t.getGameMode() == GameMode.SPECTATOR) continue;
            String side = safeSide(t);
            if (side == null || side.startsWith("SOLO:")) continue;
            boolean on;
            try { on = glows.test(t); } catch (RuntimeException e) { on = false; }
            if (!on) continue;
            for (Player v : all) {
                if (v == t || v.getWorld() != t.getWorld()) continue;
                if (!side.equals(safeSide(v))) continue;
                if (Packets.send(v, t, true)) want.computeIfAbsent(v.getUniqueId(), k -> new HashSet<>()).add(t.getUniqueId());
            }
        }
        for (Map.Entry<UUID, Set<UUID>> e : shown.entrySet()) {
            Set<UUID> keep = want.getOrDefault(e.getKey(), Set.of());
            for (UUID tid : e.getValue()) if (!keep.contains(tid)) unglow(e.getKey(), tid);
        }
        shown.clear();
        shown.putAll(want);
    }

    private String safeSide(Player p) {
        try { return sideOf.apply(p); } catch (RuntimeException e) { return null; }
    }

    private void clearAll() {
        for (Map.Entry<UUID, Set<UUID>> e : shown.entrySet()) for (UUID tid : e.getValue()) unglow(e.getKey(), tid);
        shown.clear();
    }

    private static void unglow(UUID viewerId, UUID targetId) {
        Player v = Bukkit.getPlayer(viewerId), t = Bukkit.getPlayer(targetId);
        if (v != null && t != null && v.isOnline() && t.isOnline()) Packets.send(v, t, false);
    }

    private void queueRefresh() {
        if (task == null || refreshQueued) return;
        refreshQueued = true;
        Bukkit.getScheduler().runTaskLater(plugin, () -> { refreshQueued = false; if (task != null) tick(); }, 2L);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) { queueRefresh(); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent e) { queueRefresh(); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) { queueRefresh(); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTrack(PlayerTrackEntityEvent e) {
        if (e.getEntity() instanceof Player) queueRefresh();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        shown.remove(id);
        for (Set<UUID> s : shown.values()) s.remove(id);
    }

    /** The reflection part (Survival Games' TeamGlowPackets). */
    static final class Packets {
        private static Boolean ready;
        private static Object flagsAccessor;          // EntityDataAccessor<Byte> Entity.DATA_SHARED_FLAGS_ID
        private static Method dataValueCreate;        // SynchedEntityData.DataValue.create(accessor, value)
        private static Constructor<?> packetCtor;     // ClientboundSetEntityDataPacket(int, List)
        private static Method getHandle;              // CraftPlayer.getHandle()
        private static Field connectionField;         // ServerPlayer.connection
        private static Method sendMethod;             // ServerCommonPacketListenerImpl.send(Packet)

        private Packets() {}

        static synchronized boolean init(Plugin plugin) {
            if (ready != null) return ready;
            try {
                Class<?> entity = Class.forName("net.minecraft.world.entity.Entity");
                Field f = entity.getDeclaredField("DATA_SHARED_FLAGS_ID");
                f.setAccessible(true);
                flagsAccessor = f.get(null);
                Class<?> accessorCls = Class.forName("net.minecraft.network.syncher.EntityDataAccessor");
                Class<?> dataValue = Class.forName("net.minecraft.network.syncher.SynchedEntityData$DataValue");
                dataValueCreate = dataValue.getMethod("create", accessorCls, Object.class);
                Class<?> pkt = Class.forName("net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket");
                packetCtor = pkt.getConstructor(int.class, List.class);
                Class<?> craftPlayer = Class.forName("org.bukkit.craftbukkit.entity.CraftPlayer");
                getHandle = craftPlayer.getMethod("getHandle");
                Class<?> serverPlayer = Class.forName("net.minecraft.server.level.ServerPlayer");
                connectionField = serverPlayer.getField("connection");
                Class<?> packetCls = Class.forName("net.minecraft.network.protocol.Packet");
                sendMethod = connectionField.getType().getMethod("send", packetCls);
                ready = true;
            } catch (Throwable t) {
                ready = false;
                plugin.getLogger().warning("team glow packets unavailable (" + t + "); teammates will not glow.");
            }
            return ready;
        }

        /** Shows (glow = true) or hides the outline of {@code target} for {@code viewer} only. */
        static boolean send(Player viewer, Player target, boolean glow) {
            if (ready == null || !ready || viewer == null || target == null || !viewer.isOnline()) return false;
            try {
                byte flags = 0;
                if (target.getFireTicks() > 0) flags |= 0x01;
                if (target.isSneaking()) flags |= 0x02;
                if (target.isSprinting()) flags |= 0x08;
                if (target.isSwimming()) flags |= 0x10;
                if (target.isInvisible()) flags |= 0x20;
                // owner 2026-12-15: keep the anti-tunnelling glow (potion effect) when a teammate's outline is taken off
                if (glow || target.isGlowing() || target.hasPotionEffect(org.bukkit.potion.PotionEffectType.GLOWING)) flags |= 0x40;
                if (target.isGliding()) flags |= (byte) 0x80;
                Object value = dataValueCreate.invoke(null, flagsAccessor, Byte.valueOf(flags));
                Object packet = packetCtor.newInstance(target.getEntityId(), List.of(value));
                Object conn = connectionField.get(getHandle.invoke(viewer));
                sendMethod.invoke(conn, packet);
                return true;
            } catch (Throwable t) {
                ready = false;
                return false;
            }
        }
    }
}
