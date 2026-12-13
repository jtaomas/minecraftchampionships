package net.mcnetwork.core;

import com.google.inject.Inject;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.event.EventTask;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.LoginEvent;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.event.player.PlayerChooseInitialServerEvent;
import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.ConsoleCommandSource;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.slf4j.Logger;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Network glue for the hub network (Velocity):
 *  - every player starts on the hub; the login waits while the hub boots
 *  - on-demand servers (hub, smp, practice) are started when someone wants them and the player is sent once it is up
 *  - the MCC server is closed to non-admins until an admin runs /mcc open
 *  - the proxy shuts itself down after N minutes with nobody online (SleepingServerStarter wakes it again)
 */
@Plugin(id = "netcore", name = "NetCore", version = "1.0.0", authors = {"mcnetwork"})
public final class NetCore {
    public static final MinecraftChannelIdentifier CHANNEL = MinecraftChannelIdentifier.create("netcore", "main");

    private final ProxyServer proxy;
    private final Logger log;
    private final Path dataDir;
    private final Properties cfg = new Properties();
    private final Set<String> starting = ConcurrentHashMap.newKeySet();
    private final Map<UUID, String> waiting = new ConcurrentHashMap<>();
    private volatile long emptySince = System.currentTimeMillis();

    @Inject
    public NetCore(ProxyServer proxy, Logger log, @DataDirectory Path dataDir) {
        this.proxy = proxy;
        this.log = log;
        this.dataDir = dataDir;
    }

    // ---------------------------------------------------------------- config

    private void loadConfig() throws IOException {
        Files.createDirectories(dataDir);
        Path f = dataDir.resolve("netcore.properties");
        if (!Files.exists(f)) {
            try (InputStream in = getClass().getResourceAsStream("/netcore.properties")) {
                Files.copy(Objects.requireNonNull(in, "default netcore.properties missing"), f);
            }
        }
        try (InputStream in = Files.newInputStream(f)) { cfg.load(in); }
    }

    private String s(String k, String def) { return cfg.getProperty(k, def).trim(); }
    private int i(String k, int def) { try { return Integer.parseInt(s(k, "" + def)); } catch (NumberFormatException e) { return def; } }
    private String hub() { return s("hub", "hub"); }
    private String mcc() { return s("mcc-server", "mcc"); }
    private boolean onDemand(String server) { return !s("start." + server, "").isEmpty(); }
    private String label(String server) { return s("label." + server, server); }

    private Set<String> admins() {
        Set<String> a = new HashSet<>();
        for (String n : s("admins", "").split(",")) if (!n.isBlank()) a.add(n.trim().toLowerCase(Locale.ROOT));
        return a;
    }

    private boolean isAdmin(CommandSource src) {
        if (src instanceof ConsoleCommandSource) return true;
        return src instanceof Player p && admins().contains(p.getUsername().toLowerCase(Locale.ROOT));
    }

    // ---------------------------------------------------------------- MCC open/closed (shared with the hub through a file)

    private Path stateFile() { return Path.of(s("state-dir", dataDir.toString())).resolve("mcc-open"); }
    private boolean mccOpen() { return Files.exists(stateFile()); }

    private void setMccOpen(boolean open) throws IOException {
        Files.createDirectories(stateFile().getParent());
        if (open) Files.writeString(stateFile(), "open\n"); else Files.deleteIfExists(stateFile());
    }

    // ---------------------------------------------------------------- lifecycle

    @Subscribe
    public void onInit(ProxyInitializeEvent e) {
        try { loadConfig(); } catch (IOException ex) { log.error("Could not load netcore.properties", ex); }
        proxy.getChannelRegistrar().register(CHANNEL);

        proxy.getCommandManager().register(proxy.getCommandManager().metaBuilder("mcc").plugin(this).build(), new MccCommand());
        proxy.getCommandManager().register(proxy.getCommandManager().metaBuilder("hub").aliases("lobby").plugin(this).build(), new HubCommand());

        // boot the hub right away: the player who woke the proxy is about to rejoin
        ping(hub()).thenAccept(up -> { if (!up) startServer(hub()); });

        int idle = i("idle-minutes", 15);
        proxy.getScheduler().buildTask(this, () -> {
            if (proxy.getPlayerCount() > 0) { emptySince = System.currentTimeMillis(); return; }
            if (idle > 0 && System.currentTimeMillis() - emptySince >= idle * 60_000L) {
                log.info("Nobody online for {} minutes: shutting the proxy down (SleepingServerStarter will wake it).", idle);
                proxy.shutdown(Component.text("Network going to sleep."));
            }
        }).repeat(Duration.ofSeconds(30)).schedule();

        // send players whose server was starting once it is up
        proxy.getScheduler().buildTask(this, this::deliverWaiting).repeat(Duration.ofSeconds(3)).schedule();
        log.info("NetCore ready: hub={}, mcc={} ({}), idle={} min", hub(), mcc(), mccOpen() ? "open" : "closed", idle);
    }

    @Subscribe
    public EventTask onLogin(LoginEvent e) {
        emptySince = System.currentTimeMillis();
        // hold the login (up to ~25 s) while the hub boots, so the first join after a wake-up works
        return EventTask.resumeWhenComplete(waitUntilUp(hub(), 25).thenAccept(up -> {
            if (!up) e.setResult(LoginEvent.ComponentResult.denied(Component.text(
                    "The hub is still starting up. Please rejoin in a few seconds.", NamedTextColor.YELLOW)));
        }));
    }

    @Subscribe
    public void onChooseInitial(PlayerChooseInitialServerEvent e) {
        proxy.getServer(hub()).ifPresent(e::setInitialServer);
    }

    @Subscribe
    public void onPreConnect(ServerPreConnectEvent e) {
        RegisteredServer target = e.getResult().getServer().orElse(null);
        if (target == null) return;
        String name = target.getServerInfo().getName();
        Player p = e.getPlayer();
        if (!versionOk(p, name)) {
            e.setResult(ServerPreConnectEvent.ServerResult.denied());
            p.sendMessage(versionDenied(name));
            return;
        }
        if (name.equalsIgnoreCase(mcc()) && !mccOpen() && !isAdmin(p)) {
            e.setResult(ServerPreConnectEvent.ServerResult.denied());
            p.sendMessage(Component.text(label(name) + " is closed. It opens when an event is running.", NamedTextColor.RED));
        }
    }

    /** The hub's selector menu sends "connect <server>" on netcore:main. */
    @Subscribe
    public void onPluginMessage(PluginMessageEvent e) {
        if (!e.getIdentifier().equals(CHANNEL)) return;
        e.setResult(PluginMessageEvent.ForwardResult.handled());
        if (!(e.getSource() instanceof ServerConnection conn)) return;   // never trust a client sending this
        String msg = new String(e.getData(), StandardCharsets.UTF_8).trim();
        if (msg.startsWith("connect ")) send(conn.getPlayer(), msg.substring(8).trim());
    }

    // ---------------------------------------------------------------- sending players

    /** only-version.<server>=MINECRAFT_26_3 : that server only takes clients on exactly this version (no ViaVersion there). */
    private boolean versionOk(Player p, String server) {
        String need = s("only-version." + server, "");
        return need.isEmpty() || p.getProtocolVersion().name().equalsIgnoreCase(need);
    }

    private Component versionDenied(String server) {
        String need = s("only-version." + server, "").replace("MINECRAFT_", "").replace('_', '.');
        return Component.text(label(server) + " only accepts Minecraft " + need + ". Switch your game version to " + need + " to join it.", NamedTextColor.RED);
    }

    private void send(Player p, String name) {
        Optional<RegisteredServer> rs = proxy.getServer(name);
        if (rs.isEmpty()) { p.sendMessage(Component.text("Unknown server: " + name, NamedTextColor.RED)); return; }
        if (!versionOk(p, name)) { p.sendMessage(versionDenied(name)); return; }
        if (name.equalsIgnoreCase(mcc()) && !mccOpen() && !isAdmin(p)) {
            p.sendMessage(Component.text(label(name) + " is closed. It opens when an event is running.", NamedTextColor.RED));
            return;
        }
        if (p.getCurrentServer().map(c -> c.getServerInfo().getName().equalsIgnoreCase(name)).orElse(false)) {
            p.sendMessage(Component.text("You are already on " + label(name) + ".", NamedTextColor.GRAY));
            return;
        }
        ping(name).thenAccept(up -> {
            if (up) { p.createConnectionRequest(rs.get()).fireAndForget(); return; }
            if (!onDemand(name)) {
                p.sendMessage(Component.text(label(name) + " is offline right now.", NamedTextColor.RED));
                return;
            }
            waiting.put(p.getUniqueId(), name);
            p.sendMessage(Component.text(label(name) + " is waking up. You will be sent there automatically (about 30 seconds).", NamedTextColor.YELLOW));
            startServer(name);
        });
    }

    private void deliverWaiting() {
        for (Map.Entry<UUID, String> w : new ArrayList<>(waiting.entrySet())) {
            Optional<Player> p = proxy.getPlayer(w.getKey());
            if (p.isEmpty()) { waiting.remove(w.getKey()); continue; }
            ping(w.getValue()).thenAccept(up -> {
                if (up && waiting.remove(w.getKey(), w.getValue()))
                    proxy.getServer(w.getValue()).ifPresent(rs -> p.get().createConnectionRequest(rs).fireAndForget());
            });
        }
    }

    // ---------------------------------------------------------------- starting servers

    private CompletableFuture<Boolean> ping(String name) {
        Optional<RegisteredServer> rs = proxy.getServer(name);
        if (rs.isEmpty()) return CompletableFuture.completedFuture(false);
        return rs.get().ping().orTimeout(3, TimeUnit.SECONDS).handle((ok, err) -> err == null);
    }

    private CompletableFuture<Boolean> waitUntilUp(String name, int seconds) {
        CompletableFuture<Boolean> done = new CompletableFuture<>();
        long deadline = System.currentTimeMillis() + seconds * 1000L;
        Runnable[] check = new Runnable[1];
        check[0] = () -> ping(name).thenAccept(up -> {
            if (up) done.complete(true);
            else if (System.currentTimeMillis() > deadline) done.complete(false);
            else {
                if (onDemand(name)) startServer(name);
                proxy.getScheduler().buildTask(this, check[0]).delay(Duration.ofSeconds(2)).schedule();
            }
        });
        check[0].run();
        return done;
    }

    /** Launches the server's start script in its own console window (detached from the proxy). */
    private void startServer(String name) {
        String script = s("start." + name, "");
        if (script.isEmpty() || !starting.add(name)) return;
        File bat = new File(script);
        try {
            new ProcessBuilder("cmd", "/c", "start", "/min", "/D", bat.getParent(), bat.getName())
                    .directory(bat.getParentFile()).start();
            log.info("Starting {} ({})", name, script);
        } catch (IOException ex) {
            log.error("Could not start " + name, ex);
        }
        // allow another start attempt after 3 minutes (if it failed to come up)
        proxy.getScheduler().buildTask(this, () -> starting.remove(name)).delay(Duration.ofMinutes(3)).schedule();
    }

    // ---------------------------------------------------------------- commands

    private final class MccCommand implements SimpleCommand {
        @Override public void execute(Invocation inv) {
            CommandSource src = inv.source();
            String a = inv.arguments().length > 0 ? inv.arguments()[0].toLowerCase(Locale.ROOT) : "status";
            try {
                switch (a) {
                    case "open" -> { setMccOpen(true); broadcast(Component.text(label(mcc()) + " is now OPEN! Use the compass in the hub to join.", NamedTextColor.GREEN)); }
                    case "close" -> { setMccOpen(false); src.sendMessage(Component.text(label(mcc()) + " is now closed to non-admins.", NamedTextColor.YELLOW)); }
                    default -> src.sendMessage(Component.text(label(mcc()) + " is " + (mccOpen() ? "open" : "closed") + ". Usage: /mcc open | close", NamedTextColor.GRAY));
                }
            } catch (IOException ex) {
                src.sendMessage(Component.text("Could not change the MCC state: " + ex.getMessage(), NamedTextColor.RED));
            }
        }
        @Override public boolean hasPermission(Invocation inv) { return isAdmin(inv.source()); }
        @Override public List<String> suggest(Invocation inv) { return List.of("open", "close", "status"); }
    }

    private final class HubCommand implements SimpleCommand {
        @Override public void execute(Invocation inv) {
            if (inv.source() instanceof Player p) send(p, hub());
        }
    }

    private void broadcast(Component c) {
        for (Player p : proxy.getAllPlayers()) p.sendMessage(c);
        log.info(net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(c));
    }
}
