package net.mcnetwork.smp;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** Small SMP commands. /top: teleport to the highest solid block above you. */
public final class SmpTools extends JavaPlugin {

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
        World w = p.getWorld();
        Location at = p.getLocation();
        int x = at.getBlockX(), z = at.getBlockZ();
        Block top = w.getHighestBlockAt(x, z);
        if (w.getEnvironment() == World.Environment.NETHER) {
            // the nether roof is bedrock: find the first standing spot above the player below the roof instead
            top = null;
            for (int y = at.getBlockY(); y < w.getMaxHeight() - 1; y++) {
                Block b = w.getBlockAt(x, y, z);
                if (b.getType() == Material.BEDROCK && y >= 120) break;
                if (b.getType().isSolid() && w.getBlockAt(x, y + 1, z).isPassable() && w.getBlockAt(x, y + 2, z).isPassable()
                        && y + 1 > at.getBlockY()) { top = b; break; }
            }
            if (top == null) { p.sendMessage("§cNo open space above you."); return true; }
        }
        if (top.getY() + 1 <= at.getBlockY()) { p.sendMessage("§eYou're already at the top."); return true; }
        Location dest = new Location(w, x + 0.5, top.getY() + 1, z + 0.5, at.getYaw(), at.getPitch());
        p.teleport(dest);
        p.sendMessage("§aTeleported to the top.");
        return true;
    }
}
