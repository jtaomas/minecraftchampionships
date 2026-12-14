package com.mcm;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Team chat (owner 2026-12-15). {@code /tc <message>} sends one message to your team only; {@code /tc} on its own
 * toggles team chat mode, where everything you type goes to your team. In team chat mode, start a message with
 * {@code !} to send it to everyone. Players without a team (spectators, staff) have no team chat.
 */
final class TeamChat implements Listener, CommandExecutor {
    private final TeamScoring scoring;
    private final McmHud hud;
    private final Set<UUID> toggled = ConcurrentHashMap.newKeySet();
    /** Chat events that are team messages, so the HUD renderer adds the [TEAM] prefix. */
    private final Map<AsyncChatEvent, Boolean> teamEvents = Collections.synchronizedMap(new WeakHashMap<>());

    TeamChat(TeamScoring scoring, McmHud hud) {
        this.scoring = scoring;
        this.hud = hud;
    }

    boolean isTeamMessage(AsyncChatEvent e) { return teamEvents.containsKey(e); }

    /** "[TEAM] " in the sender's team colour, put in front of the normal chat line. */
    Component prefix(Player source) {
        String t = scoring.getTeam(source.getUniqueId());
        return Component.text("[TEAM] ", McmHud.color(scoring.teamColor(t))).decorate(TextDecoration.BOLD)
                .append(Component.empty().decoration(TextDecoration.BOLD, false));
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        Player p = e.getPlayer();
        if (!toggled.contains(p.getUniqueId())) return;
        String plain = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(e.message());
        if (plain.startsWith("!")) {   // "!hello" in team chat mode goes to everyone
            e.message(Component.text(plain.substring(1).stripLeading()));
            return;
        }
        String team = scoring.getTeam(p.getUniqueId());
        if (team == null) { toggled.remove(p.getUniqueId()); return; }
        e.viewers().removeIf(a -> a instanceof Player v && !Objects.equals(team, scoring.getTeam(v.getUniqueId())));
        teamEvents.put(e, Boolean.TRUE);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) { toggled.remove(e.getPlayer().getUniqueId()); }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) { sender.sendMessage("Team chat is for players."); return true; }
        String team = scoring.getTeam(p.getUniqueId());
        if (team == null) { p.sendMessage(ChatColor.RED + "You're not on a team, so there is no team chat."); return true; }
        if (args.length == 0) {
            boolean on = toggled.add(p.getUniqueId());
            if (!on) toggled.remove(p.getUniqueId());
            p.sendMessage(on ? ChatColor.GREEN + "Team chat ON: only your team sees your messages. Start a message with ! to talk to everyone. /tc to turn it off."
                             : ChatColor.YELLOW + "Team chat OFF: everyone sees your messages again.");
            return true;
        }
        Component msg = Component.text(String.join(" ", args));
        for (Player v : Bukkit.getOnlinePlayers()) {
            if (!Objects.equals(team, scoring.getTeam(v.getUniqueId()))) continue;
            v.sendMessage(prefix(p).append(hud.chat(p, msg, com.mcm.api.McmFx.hasPack(v))));
        }
        Bukkit.getConsoleSender().sendMessage("[TEAM " + team + "] " + p.getName() + ": " + String.join(" ", args));
        return true;
    }
}
