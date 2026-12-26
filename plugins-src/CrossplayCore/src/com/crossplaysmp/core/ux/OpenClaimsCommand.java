package com.crossplaysmp.core.ux;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * Opens the Land Claims GUI (/claimhelp) and injects the bottom-left Back arrow
 * into InvUI's packet-based window for Java players.
 */
public final class OpenClaimsCommand implements CommandExecutor {
    private final GuiBackBridgeListener bridge;

    public OpenClaimsCommand(GuiBackBridgeListener bridge) {
        this.bridge = bridge;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }
        Bukkit.dispatchCommand(player, "claimhelp");
        if (bridge != null && !CrossplayExpansion.isBedrockPlayer(player)) {
            bridge.scheduleClaimsBackInjection(player);
        }
        return true;
    }
}
