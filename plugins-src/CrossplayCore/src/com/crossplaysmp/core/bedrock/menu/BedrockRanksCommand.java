package com.crossplaysmp.core.bedrock.menu;

import com.crossplaysmp.core.CrossplayCorePlugin;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Bedrock-native Cumulus form for the permanent [VIP] rank ($25,000).
 * Java players remain on DeluxeMenus ranks_menu.yml.
 */
public final class BedrockRanksCommand implements CommandExecutor, Listener {
    private static final double VIP_PRICE = 25000.0;
    private static final Set<String> RANKS_CMDS = Set.of("ranks", "rank", "vip");

    private final CrossplayCorePlugin plugin;
    private final Economy economy;

    public BedrockRanksCommand(CrossplayCorePlugin plugin, Economy economy) {
        this.plugin = plugin;
        this.economy = economy;
    }

    private boolean isBedrockPlayer(Player player) {
        return plugin.getServer().getPluginManager().isPluginEnabled("floodgate")
                && FloodgateApi.getInstance().isFloodgatePlayer(player.getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!isBedrockPlayer(player)) {
            return;
        }
        String[] parts = event.getMessage().trim().split("\\s+");
        if (parts.length != 1) {
            return;
        }
        if (RANKS_CMDS.contains(BedrockTextUtil.normalizeCommandRoot(parts[0]))) {
            event.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    openMainMenu(player);
                }
            });
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }
        if (!isBedrockPlayer(player)) {
            player.chat("/ranks");
            return true;
        }
        openMainMenu(player);
        return true;
    }

    private static String currentRankLabel(Player player) {
        if (player.hasPermission("group.admin")) return "\u00A7c[Admin]";
        if (player.hasPermission("group.mod")) return "\u00A79[Mod]";
        if (player.hasPermission("group.vip")) return "\u00A7a[VIP]";
        return "\u00A7f[Member]";
    }

    private void openMainMenu(Player player) {
        boolean hasVip = player.hasPermission("group.vip");
        double bal = economy.getBalance(player);

        StringBuilder content = new StringBuilder();
        content.append("\u00A7eCurrent Rank: ").append(currentRankLabel(player))
                .append(" \u00A7f| \u00A7eBalance: \u00A7a$").append(BedrockTextUtil.formatMoney(bal))
                .append("\n\u00A7eStatus: ").append(hasVip ? "\u00A7aUnlocked" : "\u00A7f$25,000 (Permanent)")
                .append("\n\n\u00A7a[VIP] Perks:")
                .append("\n\u00A7a+ \u00A7f15 Homes (vs 8)")
                .append("\n\u00A7a+ \u00A7f36-slot Backpack (vs 18)")
                .append("\n\u00A7a+ \u00A7f6-row Ender Chest (54 slots)")
                .append("\n\u00A7a+ \u00A7fFree /home, /tpa & /waypointtp")
                .append("\n\u00A7a+ \u00A7f/workbench & /hat anywhere")
                .append("\n\u00A7a+ \u00A7f10 /auction listings & 2% tax")
                .append("\n\u00A7a+ \u00A7fGreen \u00A7a[VIP] \u00A7ftag in chat & tab");

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A73\u00A7lCrossplay SMP \u00A7r\u00A78| \u00A72\u00A7l[VIP] Rank")
                .content(content.toString());

        List<Runnable> actions = new ArrayList<>();

        if (hasVip) {
            form.button("\u00A72\u00A7lOpen Workbench\n\u00A7r\u00A78Portable /workbench",
                    FormImage.Type.PATH, "textures/blocks/crafting_table_front");
            actions.add(() -> player.chat("/workbench"));

            form.button("\u00A76\u00A7lWear Hat\n\u00A7r\u00A78Equip held item (/hat)",
                    FormImage.Type.PATH, "textures/items/iron_helmet");
            actions.add(() -> player.chat("/hat"));
        } else {
            String sub = bal >= VIP_PRICE ? "Tap to unlock permanently" : "Need $" + BedrockTextUtil.formatMoney(VIP_PRICE - bal) + " more";
            form.button("\u00A72\u00A7lBuy [VIP] Rank ($25,000)\n\u00A7r\u00A78" + sub,
                    FormImage.Type.PATH, "textures/items/emerald");
            actions.add(() -> purchaseVip(player));
        }

        form.button("\u00A71\u00A7l< Back to Hub",
                FormImage.Type.PATH, "textures/items/arrow");
        actions.add(() -> player.chat("/menu"));

        form.validResultHandler(resp -> {
            int idx = resp.clickedButtonId();
            if (idx >= 0 && idx < actions.size()) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        actions.get(idx).run();
                    }
                });
            }
        });

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void purchaseVip(Player player) {
        if (player.hasPermission("group.vip")) {
            player.sendMessage("\u00A7aYou already own [VIP]!");
            openMainMenu(player);
            return;
        }
        double bal = economy.getBalance(player);
        if (bal < VIP_PRICE) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cYou need \u00A7e$" + BedrockTextUtil.formatMoney(VIP_PRICE)
                    + " \u00A7cto unlock \u00A7a[VIP]\u00A7c! (Balance: \u00A7e$"
                    + BedrockTextUtil.formatMoney(bal) + "\u00A7c)");
            openMainMenu(player);
            return;
        }
        EconomyResponse res = economy.withdrawPlayer(player, VIP_PRICE);
        if (!res.transactionSuccess()) {
            player.sendMessage("\u00A7cPurchase failed: " + res.errorMessage);
            return;
        }
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "lp user " + player.getUniqueId() + " parent add vip");
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.1f);
        player.sendMessage("\u00A7aCongrats! You unlocked \u00A7a[VIP]\u00A7a permanently!");
        Bukkit.broadcast(CrossplayCorePlugin.MM.deserialize(
                "<aqua><bold>Crossplay SMP</bold></aqua> <dark_gray>></dark_gray> <white>"
                        + CrossplayCorePlugin.escapeMiniMessage(player.getName())
                        + " unlocked <green><bold>[VIP]</bold></green> rank!</white>"
        ));
    }
}
