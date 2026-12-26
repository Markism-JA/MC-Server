package com.crossplaysmp.core.ux;

import com.crossplaysmp.core.bedrock.menu.BedrockTextUtil;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

import java.util.List;
import java.util.Set;

/**
 * Opens the player's own Ender Chest safely on /enderchest or /ec
 * (automatically respects Purpur's 6-row VIP Ender Chest).
 * Calls with arguments (e.g. staff /enderchest <player>) pass through to Essentials.
 */
public final class OpenEnderChestCommand implements CommandExecutor, TabCompleter, Listener {
    private static final Set<String> ROOTS = Set.of("enderchest", "ec", "echest");

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        String[] parts = event.getMessage().trim().split("\\s+");
        if (parts.length != 1) {
            return;
        }
        String root = BedrockTextUtil.normalizeCommandRoot(parts[0]);
        if (!ROOTS.contains(root)) {
            return;
        }
        event.setCancelled(true);
        openOwnEnderChest(event.getPlayer());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }
        if (args.length > 0 && player.hasPermission("essentials.enderchest.others")) {
            player.performCommand("essentials:enderchest " + String.join(" ", args));
            return true;
        }
        openOwnEnderChest(player);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return List.of();
    }

    private static void openOwnEnderChest(Player player) {
        player.playSound(player.getLocation(), Sound.BLOCK_ENDER_CHEST_OPEN, 0.7f, 1.0f);
        player.openInventory(player.getEnderChest());
    }
}
