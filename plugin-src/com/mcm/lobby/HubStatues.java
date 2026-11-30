package com.mcm.lobby;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.logging.Level;

/**
 * Full-body player-skin statues for the hub standings: fake-player NPCs that exist only as packets (no server entity, so
 * nothing to hit, push or save, and nothing in the tab list). Paper 1.21.1 runs with Mojang names, so the packets are built
 * with plain reflection on {@code net.minecraft} classes (same approach as the Parkour Tag glow packets, no compile-time NMS
 * dependency). If any class or method is missing {@link #available()} is false and the caller keeps its armour-stand fallback.
 *
 * <p>Per statue and viewer the sequence is: scoreboard team (name tag hidden, no collision) -> player info (ADD_PLAYER with the
 * skin textures, not listed) -> add entity -> metadata (all skin layers) -> attributes (scale). A tick task (every 10 ticks)
 * shows each statue to every viewer in the hub world within {@link #SHOW_RANGE} blocks (and with the chunk already sent) and hides
 * it again past {@link #HIDE_RANGE}, so joiners, world changers and returning players get it re-sent; the client drops entities
 * when their chunk unloads, which the hide range makes sure is followed by a fresh send. Clients older than 1.19.3 (ViaVersion)
 * have no "unlisted" player info, so their tab entry is removed a moment after the spawn.
 *
 * <p>Skins: an online player's own profile textures; otherwise the on-disk cache ({@code hub_skins.yml}); otherwise one async
 * Mojang lookup ({@code PlayerProfile#update}), cached for the next restart. A statue stays unsent until its skin is known; a
 * failed lookup shows the default skin. Main thread only (the lookup callback hops back to it).
 */
final class HubStatues {
    static final double SCALE = 1.1;   // ~2 blocks tall (anemioa pfb #40, 2026-11-30; was 1.6)
    private static final double SHOW_RANGE = 48, HIDE_RANGE = 64;
    private static final int PROTO_1_19_3 = 761, PROTO_1_20_5 = 766;

    // ---------------------------------------------------------------- reflection
    private static boolean ready, tried;
    private static Class<?> cPacket;
    private static Method getHandle, nextEntityId;
    private static Field connectionField;
    private static Method sendMethod;
    private static Constructor<?> gameProfileCtor, propertyCtor3, entryCtor, infoPacketCtor, infoRemoveCtor, addEntityCtor, removeEntitiesCtor,
            dataPacketCtor, attrPacketCtor, attrInstanceCtor, playerTeamCtor, scoreboardCtor, vec3Ctor;
    private static Method getProperties, mapPut, dataValueCreate, teamAddOrModify, teamRemove, setNameVis, setCollision, teamPlayers;
    private static Object actionAdd, actionListed, gameTypeCreative, entityTypePlayer, vec3Zero, skinLayersAccessor, scaleHolder, visNever, collNever;
    private static Method viaVersion;
    private static Object viaApi;

    static synchronized boolean available() {
        if (tried) return ready;
        tried = true;
        try {
            cPacket = Class.forName("net.minecraft.network.protocol.Packet");
            getHandle = Class.forName("org.bukkit.craftbukkit.entity.CraftPlayer").getMethod("getHandle");
            connectionField = Class.forName("net.minecraft.server.level.ServerPlayer").getField("connection");
            sendMethod = connectionField.getType().getMethod("send", cPacket);
            nextEntityId = Class.forName("net.minecraft.world.entity.Entity").getMethod("nextEntityId");

            Class<?> gp = Class.forName("com.mojang.authlib.GameProfile");
            gameProfileCtor = gp.getConstructor(UUID.class, String.class);
            getProperties = gp.getMethod("getProperties");
            Class<?> prop = Class.forName("com.mojang.authlib.properties.Property");
            propertyCtor3 = prop.getConstructor(String.class, String.class, String.class);
            mapPut = Class.forName("com.google.common.collect.Multimap").getMethod("put", Object.class, Object.class);

            Class<?> info = Class.forName("net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket");
            Class<?> action = Class.forName("net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket$Action");
            actionAdd = Enum.valueOf(action.asSubclass(Enum.class), "ADD_PLAYER");
            actionListed = Enum.valueOf(action.asSubclass(Enum.class), "UPDATE_LISTED");
            Class<?> entry = Class.forName("net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket$Entry");
            Class<?> gameType = Class.forName("net.minecraft.world.level.GameType");
            entryCtor = entry.getConstructor(UUID.class, gp, boolean.class, int.class, gameType,
                    Class.forName("net.minecraft.network.chat.Component"), Class.forName("net.minecraft.network.chat.RemoteChatSession$Data"));
            gameTypeCreative = gameType.getField("CREATIVE").get(null);
            infoPacketCtor = info.getConstructor(EnumSet.class, entry);
            infoRemoveCtor = Class.forName("net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket").getConstructor(List.class);

            Class<?> entityType = Class.forName("net.minecraft.world.entity.EntityType");
            Class<?> vec3 = Class.forName("net.minecraft.world.phys.Vec3");
            entityTypePlayer = entityType.getField("PLAYER").get(null);
            vec3Zero = vec3.getField("ZERO").get(null);
            addEntityCtor = Class.forName("net.minecraft.network.protocol.game.ClientboundAddEntityPacket").getConstructor(
                    int.class, UUID.class, double.class, double.class, double.class, float.class, float.class, entityType, int.class, vec3, double.class);
            removeEntitiesCtor = Class.forName("net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket").getConstructor(int[].class);

            Class<?> accessor = Class.forName("net.minecraft.network.syncher.EntityDataAccessor");
            skinLayersAccessor = Class.forName("net.minecraft.world.entity.player.Player").getField("DATA_PLAYER_MODE_CUSTOMISATION").get(null);
            dataValueCreate = Class.forName("net.minecraft.network.syncher.SynchedEntityData$DataValue").getMethod("create", accessor, Object.class);
            dataPacketCtor = Class.forName("net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket").getConstructor(int.class, List.class);

            Class<?> holder = Class.forName("net.minecraft.core.Holder");
            scaleHolder = Class.forName("net.minecraft.world.entity.ai.attributes.Attributes").getField("SCALE").get(null);
            Class<?> attrInst = Class.forName("net.minecraft.world.entity.ai.attributes.AttributeInstance");
            attrInstanceCtor = attrInst.getConstructor(holder, java.util.function.Consumer.class);
            attrPacketCtor = Class.forName("net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket").getConstructor(int.class, Collection.class);

            Class<?> scoreboard = Class.forName("net.minecraft.world.scores.Scoreboard");
            scoreboardCtor = scoreboard.getConstructor();
            Class<?> team = Class.forName("net.minecraft.world.scores.PlayerTeam");
            playerTeamCtor = team.getConstructor(scoreboard, String.class);
            Class<?> vis = Class.forName("net.minecraft.world.scores.Team$Visibility");
            Class<?> coll = Class.forName("net.minecraft.world.scores.Team$CollisionRule");
            visNever = Enum.valueOf(vis.asSubclass(Enum.class), "NEVER");
            collNever = Enum.valueOf(coll.asSubclass(Enum.class), "NEVER");
            setNameVis = team.getMethod("setNameTagVisibility", vis);
            setCollision = team.getMethod("setCollisionRule", coll);
            teamPlayers = team.getMethod("getPlayers");
            Class<?> teamPkt = Class.forName("net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket");
            teamAddOrModify = teamPkt.getMethod("createAddOrModifyPacket", team, boolean.class);
            teamRemove = teamPkt.getMethod("createRemovePacket", team);
            ready = true;
        } catch (Throwable t) {
            ready = false;
            Bukkit.getLogger().log(Level.WARNING, "[hub] player-skin statues unavailable, using armour stands", t);
        }
        try {   // optional: client protocol version
            Class<?> via = Class.forName("com.viaversion.viaversion.api.Via");
            viaApi = via.getMethod("getAPI").invoke(null);
            viaVersion = viaApi.getClass().getMethod("getPlayerVersion", UUID.class);
            viaVersion.setAccessible(true);
        } catch (Throwable ignored) { viaApi = null; viaVersion = null; }
        return ready;
    }

    // ---------------------------------------------------------------- skin cache
    record Skin(String value, String signature) {}

    private final Map<UUID, Skin> skins = new HashMap<>();
    private final Set<UUID> noSkin = new HashSet<>();        // lookup failed this session: default skin
    private final Set<UUID> looking = new HashSet<>();
    private final File cacheFile;
    private boolean cacheDirty;

    private void loadCache() {
        try {
            if (!cacheFile.exists()) return;
            YamlConfiguration y = YamlConfiguration.loadConfiguration(cacheFile);
            for (String k : y.getKeys(false)) {
                String v = y.getString(k + ".value"), s = y.getString(k + ".signature");
                if (v != null && !v.isEmpty()) skins.put(UUID.fromString(k), new Skin(v, s));
            }
        } catch (Throwable t) { plugin.getLogger().log(Level.WARNING, "[hub] skin cache unreadable", t); }
    }

    private void saveCache() {
        if (!cacheDirty) return;
        cacheDirty = false;
        try {
            YamlConfiguration y = new YamlConfiguration();
            for (Map.Entry<UUID, Skin> e : skins.entrySet()) {
                y.set(e.getKey() + ".value", e.getValue().value());
                y.set(e.getKey() + ".signature", e.getValue().signature());
            }
            plugin.getDataFolder().mkdirs();
            y.save(cacheFile);
        } catch (Throwable t) { plugin.getLogger().log(Level.WARNING, "[hub] skin cache not saved", t); }
    }

    private static Skin skinOf(com.destroystokyo.paper.profile.PlayerProfile pp) {
        for (com.destroystokyo.paper.profile.ProfileProperty p : pp.getProperties()) {
            if (p.getName().equals("textures")) return new Skin(p.getValue(), p.getSignature());
        }
        return null;
    }

    /** Skin if known right now; starts the async lookup otherwise (the statue shows as soon as it resolves). */
    private Skin resolve(UUID id, String name, Runnable whenDone) {
        Player online = Bukkit.getPlayer(id);
        if (online != null) {
            Skin s = skinOf(online.getPlayerProfile());
            if (s != null) {
                if (!s.equals(skins.get(id))) { skins.put(id, s); cacheDirty = true; saveCache(); }
                return s;
            }
        }
        Skin c = skins.get(id);
        if (c != null) return c;
        if (noSkin.contains(id)) return NONE;
        if (looking.add(id)) {
            try {
                com.destroystokyo.paper.profile.PlayerProfile pp = Bukkit.createProfile(id, name);
                pp.update().handle((res, err) -> res == null ? null : skinOf(res))
                        .thenApplyAsync(first -> first != null ? first : fetchSession(id))   // Paper skips the lookup on offline-mode servers
                        .orTimeout(20, java.util.concurrent.TimeUnit.SECONDS).whenComplete((s0, err) ->
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            looking.remove(id);
                            Skin s = s0;
                            if (s != null) { skins.put(id, s); cacheDirty = true; saveCache(); }
                            else {
                                noSkin.add(id);
                                plugin.getLogger().info("[hub] no skin for " + name + " (" + id + "): " + (err != null ? err.toString() : "profile has no textures"));
                            }
                            whenDone.run();
                        }));
            } catch (Throwable t) { looking.remove(id); noSkin.add(id); return NONE; }
        }
        return null;
    }

    private static final Skin NONE = new Skin(null, null);

    /** Blocking GET of the signed textures from Mojang's session server (called off the main thread); null if none. */
    private static Skin fetchSession(UUID id) {
        try {
            java.net.http.HttpClient c = java.net.http.HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(8)).build();
            java.net.http.HttpRequest rq = java.net.http.HttpRequest.newBuilder(java.net.URI.create(
                    "https://sessionserver.mojang.com/session/minecraft/profile/" + id.toString().replace("-", "") + "?unsigned=false"))
                    .timeout(java.time.Duration.ofSeconds(10)).GET().build();
            java.net.http.HttpResponse<String> r = c.send(rq, java.net.http.HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() != 200) return null;
            com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(r.body()).getAsJsonObject();
            for (com.google.gson.JsonElement e : o.getAsJsonArray("properties")) {
                com.google.gson.JsonObject po = e.getAsJsonObject();
                if ("textures".equals(po.get("name").getAsString()))
                    return new Skin(po.get("value").getAsString(), po.has("signature") ? po.get("signature").getAsString() : null);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    // ---------------------------------------------------------------- statues
    private static final class Statue {
        final String key;
        final UUID skinOwner;
        final String skinName;
        final Location at;
        final UUID audience;                 // null = everyone in the hub world
        double scale = SCALE;
        final int id = nextId();
        final UUID uuid = UUID.randomUUID();
        final String entryName = "mcc" + Integer.toHexString(id & 0xFFFFFF);
        Skin skin;                           // null until resolved; NONE = default skin
        final Set<UUID> shown = new HashSet<>();
        final Map<UUID, Boolean> infoGone = new HashMap<>();   // viewers whose tab entry was already removed

        Statue(String key, UUID owner, String name, Location at, UUID audience) {
            this.key = key; this.skinOwner = owner; this.skinName = name; this.at = at; this.audience = audience;
        }

        private static int nextId() {
            try { return (Integer) nextEntityId.invoke(null); } catch (Throwable t) { throw new IllegalStateException(t); }
        }

        boolean same(UUID owner, Location l, UUID aud) {
            return skinOwner.equals(owner) && Objects.equals(audience, aud) && at.getWorld() == l.getWorld()
                    && at.getX() == l.getX() && at.getY() == l.getY() && at.getZ() == l.getZ() && at.getYaw() == l.getYaw();
        }
    }

    private final JavaPlugin plugin;
    private World world;
    private final Map<String, Statue> statues = new LinkedHashMap<>();
    private BukkitTask task;

    HubStatues(JavaPlugin plugin, World world) {
        this.plugin = plugin;
        this.world = world;
        this.cacheFile = new File(plugin.getDataFolder(), "hub_skins.yml");
        loadCache();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::sync, 10L, 10L);
    }

    /** Create or keep the statue under {@code key}; a different player/position replaces it. {@code audience} restricts it to one viewer. */
    void place(String key, UUID skinOwner, String skinName, Location at, UUID audience) {
        place(key, skinOwner, skinName, at, audience, SCALE);
    }

    /** As {@link #place(String, UUID, String, Location, UUID)} with its own size (1.20.5+ clients; older ones see 1.0). */
    void place(String key, UUID skinOwner, String skinName, Location at, UUID audience, double scale) {
        Statue old = statues.get(key);
        if (old != null && old.same(skinOwner, at, audience) && old.scale == scale) return;
        if (old != null) discard(old);
        Statue s = new Statue(key, skinOwner, skinName, at.clone(), audience);
        s.scale = scale;
        statues.put(key, s);
        Skin k = resolve(skinOwner, skinName, () -> {
            if (statues.get(key) == s) { s.skin = resolve(skinOwner, skinName, () -> {}); sync(); }
        });
        if (k != null) { s.skin = k; sync(); }
    }

    void remove(String key) {
        Statue s = statues.remove(key);
        if (s != null) discard(s);
    }

    /** Removes every statue whose key starts with {@code prefix}. */
    void removePrefix(String prefix) {
        for (String k : new ArrayList<>(statues.keySet())) if (k.startsWith(prefix)) remove(k);
    }

    void removeAll() {
        for (Statue s : statues.values()) discard(s);
        statues.clear();
    }

    void shutdown() {
        if (task != null) { task.cancel(); task = null; }
        removeAll();
        saveCache();
    }

    private void discard(Statue s) {
        for (UUID v : new ArrayList<>(s.shown)) {
            Player p = Bukkit.getPlayer(v);
            if (p != null && p.getWorld() == world) hide(s, p);
        }
        s.shown.clear();
    }

    /** Show/hide every statue for every viewer by distance; cheap enough to run twice a second. */
    void sync() {
        if (!ready || world == null) return;
        List<Player> players = world.getPlayers();
        for (Statue s : statues.values()) {
            // viewers that left the hub world or the server: the client already dropped the entity
            s.shown.removeIf(u -> {
                Player p = Bukkit.getPlayer(u);
                return p == null || !p.isOnline() || p.getWorld() != world;
            });
            s.infoGone.keySet().removeIf(u -> !s.shown.contains(u));
            if (s.skin == null) continue;
            for (Player p : players) {
                if (s.audience != null && !s.audience.equals(p.getUniqueId())) continue;
                Location pl = p.getLocation();
                double dx = pl.getX() - s.at.getX(), dz = pl.getZ() - s.at.getZ(), dy = pl.getY() - s.at.getY();
                double d2 = dx * dx + dz * dz + dy * dy;
                boolean has = s.shown.contains(p.getUniqueId());
                if (!has && d2 <= SHOW_RANGE * SHOW_RANGE && p.isChunkSent(org.bukkit.Chunk.getChunkKey(s.at.getBlockX() >> 4, s.at.getBlockZ() >> 4))) {
                    try { show(s, p); s.shown.add(p.getUniqueId()); }
                    catch (Throwable t) { plugin.getLogger().log(Level.WARNING, "[hub] statue send failed", t); }
                } else if (has && d2 > HIDE_RANGE * HIDE_RANGE) {
                    hide(s, p);
                    s.shown.remove(p.getUniqueId());
                }
            }
        }
    }

    /** Re-send everything to one player (join / respawn); the tick would also get there within half a second. */
    void resend(Player p) {
        for (Statue s : statues.values()) s.shown.remove(p.getUniqueId());
        sync();
    }

    int protocol(Player p) {
        if (viaVersion == null) return -1;
        try { return (Integer) viaVersion.invoke(viaApi, p.getUniqueId()); } catch (Throwable t) { return -1; }
    }

    // ---------------------------------------------------------------- packets
    private static void send(Player p, Object packet) throws Exception {
        Object conn = connectionField.get(getHandle.invoke(p));
        sendMethod.invoke(conn, packet);
    }

    private static void sendQuiet(Player p, Object packet) {
        try { send(p, packet); } catch (Throwable ignored) {}
    }

    private Object teamFor(Statue s) throws Exception {
        Object t = playerTeamCtor.newInstance(scoreboardCtor.newInstance(), "mccst" + s.id);
        setNameVis.invoke(t, visNever);
        setCollision.invoke(t, collNever);
        @SuppressWarnings("unchecked") Collection<String> pl = (Collection<String>) teamPlayers.invoke(t);
        pl.add(s.entryName);
        return t;
    }

    private void show(Statue s, Player p) throws Exception {
        Object team = teamFor(s);
        send(p, teamAddOrModify.invoke(null, team, true));

        Object gp = gameProfileCtor.newInstance(s.uuid, s.entryName);
        if (s.skin != null && s.skin != NONE && s.skin.value() != null) {
            Object map = getProperties.invoke(gp);
            mapPut.invoke(map, "textures", propertyCtor3.newInstance("textures", s.skin.value(), s.skin.signature()));
        }
        Object entry = entryCtor.newInstance(s.uuid, gp, false, 0, gameTypeCreative, null, null);
        EnumSet<?> acts = raw(actionAdd, actionListed);
        send(p, infoPacketCtor.newInstance(acts, entry));

        send(p, addEntityCtor.newInstance(s.id, s.uuid, s.at.getX(), s.at.getY(), s.at.getZ(), 0f, s.at.getYaw(),
                entityTypePlayer, 0, vec3Zero, (double) s.at.getYaw()));
        Object skinLayers = dataValueCreate.invoke(null, skinLayersAccessor, (byte) 0x7F);
        send(p, dataPacketCtor.newInstance(s.id, List.of(skinLayers)));

        int proto = protocol(p);
        if (proto < 0 || proto >= PROTO_1_20_5) {
            Object inst = attrInstanceCtor.newInstance(scaleHolder, (java.util.function.Consumer<Object>) o -> {});
            inst.getClass().getMethod("setBaseValue", double.class).invoke(inst, s.scale);
            send(p, attrPacketCtor.newInstance(s.id, List.of(inst)));
        }
        if (proto >= 0 && proto < PROTO_1_19_3) {
            // no unlisted entries before 1.19.3: drop the tab entry once the client has the entity (it keeps the skin it looked up)
            UUID viewer = p.getUniqueId(), sid = s.uuid;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!s.shown.contains(viewer)) return;
                Player pp = Bukkit.getPlayer(viewer);
                if (pp == null) return;
                try { send(pp, infoRemoveCtor.newInstance(List.of(sid))); s.infoGone.put(viewer, true); } catch (Throwable ignored) {}
            }, 30L);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static EnumSet<?> raw(Object a, Object b) {
        EnumSet set = EnumSet.of((Enum) a);
        set.add((Enum) b);
        return set;
    }

    private void hide(Statue s, Player p) {
        try {
            sendQuiet(p, removeEntitiesCtor.newInstance((Object) new int[]{s.id}));
            if (!Boolean.TRUE.equals(s.infoGone.get(p.getUniqueId()))) sendQuiet(p, infoRemoveCtor.newInstance(List.of(s.uuid)));
            sendQuiet(p, teamRemove.invoke(null, teamFor(s)));
        } catch (Throwable ignored) {}
    }
}
