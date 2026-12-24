package com.crossplaysmp.nav;

import net.milkbowl.vault.economy.Economy;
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

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Bedrock-native Cumulus forms for the 3-tier rank ladder:
 * VIP ($25,000) -> VIP+ ($50,000) -> VIP++ ($100,000).
 * Strictly sequential purchase; Java stays on DeluxeMenus ranks_menu.yml.
 */
public final class BedrockRanksCommand implements CommandExecutor, Listener {
    private static final Set<String> RANKS_CMDS = Set.of("/ranks", "/rank", "/vip");

    private final CrossplayNavPlugin plugin;
    private final Economy economy;

    public BedrockRanksCommand(CrossplayNavPlugin plugin, Economy economy) {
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
        if (RANKS_CMDS.contains(parts[0].toLowerCase(Locale.ROOT))) {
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

    private String currentRankLabel(Player player) {
        if (player.hasPermission("group.vip_plusplus")) return "\u00A76[VIP++]";
        if (player.hasPermission("group.vip_plus")) return "\u00A7d[VIP+]";
        if (player.hasPermission("group.vip")) return "\u00A7a[VIP]";
        return "\u00A7f[Member]";
    }

    private void openMainMenu(Player player) {
        boolean hasVip = player.hasPermission("group.vip");
        boolean hasPlus = player.hasPermission("group.vip_plus");
        boolean hasPP = player.hasPermission("group.vip_plusplus");
        String bal = BedrockTextUtil.formatMoney(economy.getBalance(player));

        String vipSub = hasVip ? "Unlocked" : "$25,000 | Tap to unlock";
        String plusSub = hasPlus ? "Unlocked" : (hasVip ? "$50,000 | Tap to unlock" : "$50,000 | Requires VIP first");
        String ppSub = hasPP ? "Unlocked" : (hasPlus ? "$100,000 | Tap to unlock" : "$100,000 | Requires VIP+ first");

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A73\u00A7lCrossplay SMP \u00A7r\u00A78| \u00A76\u00A7lRanks")
                .content("\u00A7eCurrent Rank: " + currentRankLabel(player)
                        + " \u00A7f| \u00A7eBalance: \u00A7a$" + bal
                        + "\n\u00A7fUnlock permanent ranks in order: \u00A7aVIP \u00A7f-> \u00A7dVIP+ \u00A7f-> \u00A76VIP++")
                .button("\u00A72\u00A7l[VIP] Rank\n\u00A7r\u00A78" + vipSub,
                        FormImage.Type.PATH, "textures/items/emerald")
                .button("\u00A75\u00A7l[VIP+] Rank\n\u00A7r\u00A78" + plusSub,
                        FormImage.Type.PATH, "textures/items/amethyst_shard")
                .button("\u00A76\u00A7l[VIP++] Rank\n\u00A7r\u00A78" + ppSub,
                        FormImage.Type.PATH, "textures/items/gold_ingot")
                .button("\u00A73\u00A7lRank Perks & Stations\n\u00A7r\u00A781-tap access to unlocked tools",
                        FormImage.Type.PATH, "textures/blocks/crafting_table_front")
                .button("\u00A71\u00A7l< Back to Hub",
                        FormImage.Type.PATH, "textures/items/arrow")
                .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) return;
                    switch (resp.clickedButtonId()) {
                        case 0 -> openRankDetail(player, "vip");
                        case 1 -> openRankDetail(player, "vip_plus");
                        case 2 -> openRankDetail(player, "vip_plusplus");
                        case 3 -> openStationsMenu(player);
                        case 4 -> player.chat("/menu");
                        default -> { }
                    }
                }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openRankDetail(Player player, String rankKey) {
        String title;
        String displayTag;
        double price;
        int claimBonus;
        String requiredPerm;
        String requiredLabel;
        String accentBtn;
        List<String> perks;

        switch (rankKey) {
            case "vip" -> {
                title = "\u00A72\u00A7l[VIP] Rank";
                displayTag = "\u00A7a[VIP]";
                price = 25000;
                claimBonus = 250;
                requiredPerm = null;
                requiredLabel = null;
                accentBtn = "\u00A72";
                perks = List.of(
                        "\u00A7a+ \u00A7f3 Homes & 27-slot Backpack",
                        "\u00A7a+ \u00A7f4-row Ender Chest (36 slots)",
                        "\u00A7a+ \u00A7fFree /home & /tpa teleports",
                        "\u00A7a+ \u00A7fClaim Flight (/claimfly)",
                        "\u00A7a+ \u00A7f/wtp ($150+$0.25/m, 10m CD)",
                        "\u00A7a+ \u00A7f/hat & /disposal trash bin",
                        "\u00A7a+ \u00A7fExtra poses (/spin, /bellyflop, sit)",
                        "\u00A7a+ \u00A7f+250 Claim Blocks on unlock",
                        "\u00A7a+ \u00A7fCustom Enchant limit: 4 per item",
                        "\u00A7a+ \u00A7fGreen \u00A7a[VIP] \u00A7ftag in chat & tab"
                );
            }
            case "vip_plus" -> {
                title = "\u00A75\u00A7l[VIP+] Rank";
                displayTag = "\u00A7d[VIP+]";
                price = 50000;
                claimBonus = 500;
                requiredPerm = "group.vip";
                requiredLabel = "[VIP]";
                accentBtn = "\u00A75";
                perks = List.of(
                        "\u00A7d+ \u00A7fEverything in [VIP], plus:",
                        "\u00A7d+ \u00A7f5 Homes & 36-slot Backpack",
                        "\u00A7d+ \u00A7f5-row Ender Chest (45 slots)",
                        "\u00A7d+ \u00A7fFree /back | /wtp (max $500, 5m CD)",
                        "\u00A7d+ \u00A7f7 portable workstations anywhere:",
                        "  \u00A7b/workbench, /anvil, /grindstone,",
                        "  \u00A7b/stonecutter, /loom, /smithingtable,",
                        "  \u00A7b/cartographytable",
                        "\u00A7d+ \u00A7f/condense ingots & gems to blocks",
                        "\u00A7d+ \u00A7f/nick, colored chat & colored signs",
                        "\u00A7d+ \u00A7f+500 Claim Blocks on unlock",
                        "\u00A7d+ \u00A7fCustom Enchant limit: 5 per item",
                        "\u00A7d+ \u00A7fPurple \u00A7d[VIP+] \u00A7ftag in chat & tab"
                );
            }
            default -> {
                title = "\u00A76\u00A7l[VIP++] Rank";
                displayTag = "\u00A76[VIP++]";
                price = 100000;
                claimBonus = 1000;
                requiredPerm = "group.vip_plus";
                requiredLabel = "[VIP+]";
                accentBtn = "\u00A76";
                perks = List.of(
                        "\u00A76+ \u00A7fEverything in [VIP+], plus:",
                        "\u00A76+ \u00A7f10 Homes & 54-slot Backpack",
                        "\u00A76+ \u00A7f6-row Ender Chest (54 slots)",
                        "\u00A76+ \u00A7fFree /wtp (2m 30s CD, same dim)",
                        "\u00A76+ \u00A7fUpgraded Homestead in your claims:",
                        "  \u00A7e+60% crops, +40% spawners,",
                        "  \u00A7e+50% smelting, 0% fall damage",
                        "\u00A76+ \u00A7fInstant TPs (outside combat)",
                        "\u00A76+ \u00A7f40 Waypoints (2x normal limit)",
                        "\u00A76+ \u00A7fColored anvil item renaming (& codes)",
                        "\u00A76+ \u00A7f+1,000 Claim Blocks on unlock",
                        "\u00A76+ \u00A7fCustom Enchant limit: 6 per item",
                        "\u00A76+ \u00A7fGold \u00A76[VIP++] \u00A7ftag in chat & tab"
                );
            }
        }

        boolean owned = player.hasPermission("group." + rankKey);
        boolean meetsPrereq = (requiredPerm == null) || player.hasPermission(requiredPerm);

        StringBuilder content = new StringBuilder();
        content.append("\u00A7ePrice: \u00A7a$").append(BedrockTextUtil.formatMoney(price))
                .append(" \u00A7f| \u00A7eBalance: \u00A7a$").append(BedrockTextUtil.formatMoney(economy.getBalance(player)));
        if (owned) {
            content.append("\n\u00A7aStatus: Unlocked");
        } else if (!meetsPrereq) {
            content.append("\n\u00A7cStatus: Requires ").append(requiredLabel).append(" first");
        }
        content.append("\n\n").append(String.join("\n", perks));

        SimpleForm.Builder form = SimpleForm.builder()
                .title(title)
                .content(content.toString());

        boolean canBuyBtn = !owned && meetsPrereq;
        if (canBuyBtn) {
            form.button(accentBtn + "\u00A7lUnlock " + BedrockTextUtil.stripColors(displayTag)
                    + "\n\u00A7r\u00A78Pay $" + BedrockTextUtil.formatMoney(price),
                    FormImage.Type.PATH, "textures/items/experience_bottle");
        }
        form.button("\u00A71\u00A7l< Back to Ranks", FormImage.Type.PATH, "textures/items/arrow");

        form.validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;
            int idx = resp.clickedButtonId();
            if (canBuyBtn && idx == 0) {
                attemptPurchase(player, rankKey, displayTag, price, claimBonus, requiredPerm, requiredLabel);
            } else {
                openMainMenu(player);
            }
        }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void attemptPurchase(Player player, String rankKey, String displayTag, double price, int claimBonus, String requiredPerm, String requiredLabel) {
        if (player.hasPermission("group." + rankKey)) {
            openMainMenu(player);
            return;
        }
        if (requiredPerm != null && !player.hasPermission(requiredPerm)) {
            player.sendMessage("\u00A7cYou must unlock " + requiredLabel + " first!");
            openMainMenu(player);
            return;
        }
        if (economy.getBalance(player) < price) {
            player.sendMessage("\u00A7cYou need \u00A7e$" + BedrockTextUtil.formatMoney(price)
                    + " \u00A7cto unlock " + displayTag + "\u00A7c! (Balance: \u00A7e$"
                    + BedrockTextUtil.formatMoney(economy.getBalance(player)) + "\u00A7c)");
            openRankDetail(player, rankKey);
            return;
        }
        var r = economy.withdrawPlayer(player, price);
        if (!r.transactionSuccess()) {
            player.sendMessage("\u00A7cPurchase failed: " + r.errorMessage);
            return;
        }
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "lp user " + player.getUniqueId() + " parent add " + rankKey);
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "adjustbonusclaimblocks " + player.getName() + " " + claimBonus);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.1f);
        player.sendMessage("\u00A7aCongrats! You unlocked " + displayTag + " \u00A7a(+" + claimBonus + " Claim Blocks)!");
        Bukkit.broadcast(CrossplayNavPlugin.MM.deserialize(
                "<gold>RANKS</gold> <dark_gray>>></dark_gray> <white>" + player.getName()
                        + "</white> <gray>unlocked</gray> " + BedrockTextUtil.stripColors(displayTag) + "<gray>!</gray>"));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) openMainMenu(player);
        }, 5L);
    }

    private void openStationsMenu(Player player) {
        record Station(String label, String sub, String cmd, String reqPerm, String reqLabel, String tex) {}
        List<Station> stations = List.of(
                new Station("Claim Flight", "VIP | Fly inside your claims", "claimfly", "group.vip", "VIP", "textures/items/feather"),
                new Station("Wear Hat", "VIP | Hold item & tap", "hat", "group.vip", "VIP", "textures/items/iron_helmet"),
                new Station("Disposal Bin", "VIP | Trash unwanted items", "disposal", "group.vip", "VIP", "textures/items/bucket_lava"),
                new Station("Condense Items", "VIP+ | Ingots to blocks", "condense", "group.vip_plus", "VIP+", "textures/items/sugar"),
                new Station("Workbench", "VIP+ | Crafting Table", "workbench", "group.vip_plus", "VIP+", "textures/blocks/crafting_table_front"),
                new Station("Portable Anvil", "VIP+ | Free repair/rename", "anvil", "group.vip_plus", "VIP+", "textures/blocks/anvil_base"),
                new Station("Grindstone", "VIP+ | Extract/disenchant", "grindstone", "group.vip_plus", "VIP+", "textures/blocks/grindstone_side"),
                new Station("Stonecutter", "VIP+ | Cut stone blocks", "stonecutter", "group.vip_plus", "VIP+", "textures/blocks/stonecutter2_side"),
                new Station("Loom", "VIP+ | Banner patterns", "loom", "group.vip_plus", "VIP+", "textures/blocks/loom_side"),
                new Station("Smithing Table", "VIP+ | Trim & Netherite", "smithingtable", "group.vip_plus", "VIP+", "textures/blocks/smithing_table_front"),
                new Station("Cartography Table", "VIP+ | Clone & lock maps", "cartographytable", "group.vip_plus", "VIP+", "textures/blocks/cartography_table_side1")
        );

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A73\u00A7lRank Perks & Stations")
                .content("\u00A7fTap any unlocked station or perk to use it right away.");

        for (Station s : stations) {
            boolean unlocked = player.hasPermission(s.reqPerm);
            String titleColor = unlocked ? "\u00A72" : "\u00A78";
            String sub = unlocked ? s.sub : ("Locked - Requires " + s.reqLabel);
            form.button(titleColor + "\u00A7l" + s.label + "\n\u00A7r\u00A78" + sub,
                    FormImage.Type.PATH, s.tex);
        }
        form.button("\u00A71\u00A7l< Back to Ranks", FormImage.Type.PATH, "textures/items/arrow");

        form.validResultHandler(resp -> Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            int idx = resp.clickedButtonId();
            if (idx == stations.size()) {
                openMainMenu(player);
                return;
            }
            if (idx < 0 || idx >= stations.size()) return;
            Station s = stations.get(idx);
            if (!player.hasPermission(s.reqPerm)) {
                player.sendMessage("\u00A7cThis station requires " + s.reqLabel + "! Check /ranks to unlock it.");
                openStationsMenu(player);
                return;
            }
            Bukkit.dispatchCommand(player, s.cmd);
        }, 2L));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }
}
