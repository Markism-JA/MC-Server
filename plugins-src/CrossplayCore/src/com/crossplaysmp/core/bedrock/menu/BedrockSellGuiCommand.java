package com.crossplaysmp.core.bedrock.menu;

import com.crossplaysmp.core.CrossplayCorePlugin;

import me.gypopo.economyshopgui.EconomyShopGUI;
import me.gypopo.economyshopgui.api.EconomyShopGUIHook;
import me.gypopo.economyshopgui.objects.ShopItem;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class BedrockSellGuiCommand implements CommandExecutor, Listener {
    private static final Set<String> INTERCEPTED_CMDS = Set.of(
            "/sellgui", "/economyshopgui:sellgui"
    );

    private record ItemSummary(int count, double worth) {}
    private record RemovedSlot(int slot, ItemStack item) {}

    private final CrossplayCorePlugin plugin;
    private final Economy economy;

    public BedrockSellGuiCommand(CrossplayCorePlugin plugin, Economy economy) {
        this.plugin = plugin;
        this.economy = economy;
    }

    private boolean isBedrockPlayer(Player player) {
        return plugin.getServer().getPluginManager().isPluginEnabled("floodgate")
                && FloodgateApi.getInstance().isFloodgatePlayer(player.getUniqueId());
    }

    private boolean isShopEnabled() {
        return plugin.getServer().getPluginManager().isPluginEnabled("EconomyShopGUI")
                && EconomyShopGUI.getInstance() != null;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!isBedrockPlayer(player) || !isShopEnabled()) {
            return;
        }
        String[] parts = event.getMessage().trim().split("\\s+");
        if (parts.length == 1 && INTERCEPTED_CMDS.contains(parts[0].toLowerCase(Locale.ROOT))) {
            event.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    openSellGuiHub(player);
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
        if (!isBedrockPlayer(player) || !isShopEnabled()) {
            Bukkit.dispatchCommand(player, "economyshopgui:sellgui");
            return true;
        }
        openSellGuiHub(player);
        return true;
    }

    private void openSellGuiHub(Player player) {
        if (!isShopEnabled()) {
            return;
        }

        ItemStack held = player.getInventory().getItemInMainHand();
        ShopItem heldShop = findSellableShopItem(player, held);
        String heldName = (heldShop != null) ? displayName(heldShop, held) : "";
        double heldWorth = (heldShop != null) ? roundMoney(heldShop.getSellPrice(player) * held.getAmount()) : 0.0;

        int matchingCount = 0;
        double matchingWorth = 0.0;
        int totalItems = 0;
        double totalWorth = 0.0;

        ItemStack[] contents = player.getInventory().getStorageContents();
        for (ItemStack stack : contents) {
            if (stack == null || stack.getType().isAir()) {
                continue;
            }
            ShopItem si = findSellableShopItem(player, stack);
            if (si == null) {
                continue;
            }
            double unit = si.getSellPrice(player);
            int amt = stack.getAmount();
            totalItems += amt;
            totalWorth += unit * amt;

            if (heldShop != null && heldShop.match(stack)
                    && si.getItemPath() != null && si.getItemPath().equals(heldShop.getItemPath())) {
                matchingCount += amt;
                matchingWorth += unit * amt;
            }
        }
        totalWorth = roundMoney(totalWorth);
        matchingWorth = roundMoney(matchingWorth);

        final int fTotalItems = totalItems;
        final double fTotalWorth = totalWorth;

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A73\u00A7lCrossplay SMP \u00A7r\u00A78| \u00A76\u00A7lSell GUI")
                .content("\u00A7fBalance: \u00A7a$" + BedrockTextUtil.formatMoney(economy.getBalance(player))
                        + "\n\u00A7eSellable in Inv: \u00A7f" + totalItems + " items "
                        + "(\u00A7a$" + BedrockTextUtil.formatMoney(totalWorth) + "\u00A7f)");

        List<Runnable> actions = new ArrayList<>();

        if (heldShop != null) {
            form.button("\u00A72\u00A7lSell Held Item\n\u00A7r\u00A78" + held.getAmount() + "x " + heldName
                    + " ($" + BedrockTextUtil.formatMoney(heldWorth) + ")",
                    FormImage.Type.PATH, "textures/items/gold_ingot");
        } else {
            form.button("\u00A78\u00A7lSell Held Item\n\u00A7r\u00A78Hold a sellable item",
                    FormImage.Type.PATH, "textures/items/gold_ingot");
        }
        actions.add(() -> {
            sellHeldSlot(player);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    openSellGuiHub(player);
                }
            }, 2L);
        });

        if (heldShop != null && matchingCount > held.getAmount()) {
            final ShopItem targetItem = heldShop;
            final String targetName = heldName;
            form.button("\u00A72\u00A7lSell All " + heldName + "\n\u00A7r\u00A78" + matchingCount
                    + "x ($" + BedrockTextUtil.formatMoney(matchingWorth) + ")",
                    FormImage.Type.PATH, "textures/items/emerald");
            actions.add(() -> {
                sellAllMatching(player, targetItem, targetName);
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()) {
                        openSellGuiHub(player);
                    }
                }, 2L);
            });
        }

        if (totalItems > 0) {
            form.button("\u00A76\u00A7lSell All Sellable\n\u00A7r\u00A78" + totalItems
                    + " items ($" + BedrockTextUtil.formatMoney(totalWorth) + ")",
                    FormImage.Type.PATH, "textures/blocks/chest_front");
        } else {
            form.button("\u00A78\u00A7lSell All Sellable\n\u00A7r\u00A78No sellable items",
                    FormImage.Type.PATH, "textures/blocks/chest_front");
        }
        actions.add(() -> {
            if (fTotalItems <= 0) {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                player.sendMessage("\u00A7cYou have no sellable items in your inventory.");
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()) {
                        openSellGuiHub(player);
                    }
                }, 2L);
            } else {
                openConfirmSellAll(player, fTotalWorth);
            }
        });

        form.button("\u00A70\u00A7lOpen Chest Sell GUI\n\u00A7r\u00A78Manually drop items",
                FormImage.Type.PATH, "textures/items/hopper");
        actions.add(() -> Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                Bukkit.dispatchCommand(player, "economyshopgui:sellgui");
            }
        }, 2L));

        form.button("\u00A71\u00A7l< Back to Market", FormImage.Type.PATH, "textures/items/arrow");
        actions.add(() -> player.chat("/market"));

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

    private void openConfirmSellAll(Player player, double fallbackTotal) {
        Map<String, ItemSummary> grouped = new LinkedHashMap<>();
        int totalItems = 0;
        double totalWorth = 0.0;

        for (ItemStack stack : player.getInventory().getStorageContents()) {
            ShopItem si = findSellableShopItem(player, stack);
            if (si == null) {
                continue;
            }
            String name = displayName(si, stack);
            double worth = si.getSellPrice(player) * stack.getAmount();
            totalItems += stack.getAmount();
            totalWorth += worth;
            ItemSummary prev = grouped.get(name);
            if (prev == null) {
                grouped.put(name, new ItemSummary(stack.getAmount(), worth));
            } else {
                grouped.put(name, new ItemSummary(prev.count() + stack.getAmount(), prev.worth() + worth));
            }
        }
        totalWorth = roundMoney(totalWorth > 0 ? totalWorth : fallbackTotal);

        List<String> lines = new ArrayList<>();
        lines.add("\u00A7fSell \u00A7f" + totalItems + " items \u00A7ffor \u00A7a$"
                + BedrockTextUtil.formatMoney(totalWorth) + "\u00A7f?");
        lines.add("");
        int shown = 0;
        for (Map.Entry<String, ItemSummary> e : grouped.entrySet()) {
            if (shown >= 10) {
                lines.add("\u00A7f...and " + (grouped.size() - shown) + " more item type(s)");
                break;
            }
            lines.add(" \u00A7f- \u00A7f" + e.getValue().count() + "x " + e.getKey()
                    + " \u00A7f(\u00A7a$" + BedrockTextUtil.formatMoney(roundMoney(e.getValue().worth())) + "\u00A7f)");
            shown++;
        }

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A76\u00A7lConfirm Sell All")
                .content(String.join("\n", lines))
                .button("\u00A72\u00A7lConfirm Sell All ($" + BedrockTextUtil.formatMoney(totalWorth) + ")",
                        FormImage.Type.PATH, "textures/items/emerald")
                .button("\u00A76\u00A7l< Cancel", FormImage.Type.PATH, "textures/items/arrow")
                .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    if (resp.clickedButtonId() == 0) {
                        executeSellAll(player);
                    }
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (player.isOnline()) {
                            openSellGuiHub(player);
                        }
                    }, 2L);
                }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private boolean isGamemodeAllowed(Player player) {
        EconomyShopGUI esg = EconomyShopGUI.getInstance();
        if (esg.bannedGamemodes != null
                && esg.bannedGamemodes.contains(player.getGameMode())
                && !player.hasPermission("EconomyShopGUI.bypassgamemode")) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cYou cannot sell items in this gamemode.");
            return false;
        }
        return true;
    }

    private void sellHeldSlot(Player player) {
        if (!isGamemodeAllowed(player)) {
            return;
        }
        int slot = player.getInventory().getHeldItemSlot();
        ItemStack[] contents = player.getInventory().getStorageContents();
        if (slot < 0 || slot >= contents.length) {
            return;
        }
        ItemStack held = contents[slot];
        ShopItem si = findSellableShopItem(player, held);
        if (si == null) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cYour held item cannot be sold in the server shop.");
            return;
        }

        ItemStack snapshot = held.clone();
        int qty = snapshot.getAmount();
        double unit = si.getSellPrice(player);
        double payout = roundMoney(unit * qty);
        String name = displayName(si, snapshot);

        // Atomic: clear slot FIRST, then deposit.
        contents[slot] = null;
        player.getInventory().setStorageContents(contents);

        if (payout > 0) {
            EconomyResponse r = economy.depositPlayer(player, payout);
            if (r == null || !r.transactionSuccess()) {
                ItemStack[] restore = player.getInventory().getStorageContents();
                restore[slot] = snapshot;
                player.getInventory().setStorageContents(restore);
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                player.sendMessage("\u00A7cDeposit failed. Item returned.");
                return;
            }
        }

        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
        player.sendMessage("\u00A7aSold \u00A7f" + qty + "x " + name
                + " \u00A7afor \u00A7f$" + BedrockTextUtil.formatMoney(payout)
                + " \u00A78| \u00A77Balance: \u00A7a$" + BedrockTextUtil.formatMoney(economy.getBalance(player)));
    }

    private void sellAllMatching(Player player, ShopItem target, String targetName) {
        if (!isGamemodeAllowed(player)) {
            return;
        }
        double unit = target.getSellPrice(player);
        if (!EconomyShopGUIHook.isSellAble(target) || !Double.isFinite(unit) || unit < 0) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cThis item cannot be sold.");
            return;
        }

        ItemStack[] contents = player.getInventory().getStorageContents();
        List<RemovedSlot> removed = new ArrayList<>();
        int count = 0;

        for (int i = 0; i < contents.length; i++) {
            ItemStack s = contents[i];
            if (s == null || s.getType().isAir() || isNonEmptyContainer(s)) {
                continue;
            }
            if (target.match(s)) {
                removed.add(new RemovedSlot(i, s.clone()));
                count += s.getAmount();
                contents[i] = null;
            }
        }

        if (count <= 0) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cNo matching items found to sell.");
            return;
        }

        player.getInventory().setStorageContents(contents);
        double payout = roundMoney(unit * count);

        if (payout > 0) {
            EconomyResponse r = economy.depositPlayer(player, payout);
            if (r == null || !r.transactionSuccess()) {
                rollbackRemoved(player, removed);
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                player.sendMessage("\u00A7cDeposit failed. Items returned.");
                return;
            }
        }

        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
        player.sendMessage("\u00A7aSold \u00A7f" + count + "x " + targetName
                + " \u00A7afor \u00A7f$" + BedrockTextUtil.formatMoney(payout)
                + " \u00A78| \u00A77Balance: \u00A7a$" + BedrockTextUtil.formatMoney(economy.getBalance(player)));
    }

    private void executeSellAll(Player player) {
        if (!isGamemodeAllowed(player)) {
            return;
        }

        ItemStack[] contents = player.getInventory().getStorageContents();
        List<RemovedSlot> removed = new ArrayList<>();
        int count = 0;
        double totalWorth = 0.0;

        for (int i = 0; i < contents.length; i++) {
            ItemStack s = contents[i];
            ShopItem si = findSellableShopItem(player, s);
            if (si == null) {
                continue;
            }
            removed.add(new RemovedSlot(i, s.clone()));
            count += s.getAmount();
            totalWorth += si.getSellPrice(player) * s.getAmount();
            contents[i] = null;
        }

        if (count <= 0) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cNo sellable items found in your inventory.");
            return;
        }

        player.getInventory().setStorageContents(contents);
        double payout = roundMoney(totalWorth);

        if (payout > 0) {
            EconomyResponse r = economy.depositPlayer(player, payout);
            if (r == null || !r.transactionSuccess()) {
                rollbackRemoved(player, removed);
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                player.sendMessage("\u00A7cDeposit failed. Items returned.");
                return;
            }
        }

        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
        player.sendMessage("\u00A7aSold \u00A7f" + count + " items \u00A7afor \u00A7f$"
                + BedrockTextUtil.formatMoney(payout)
                + " \u00A78| \u00A77Balance: \u00A7a$" + BedrockTextUtil.formatMoney(economy.getBalance(player)));
    }

    private void rollbackRemoved(Player player, List<RemovedSlot> removed) {
        ItemStack[] restore = player.getInventory().getStorageContents();
        for (RemovedSlot rs : removed) {
            if (rs.slot() >= 0 && rs.slot() < restore.length && restore[rs.slot()] == null) {
                restore[rs.slot()] = rs.item();
            } else {
                player.getInventory().addItem(rs.item());
            }
        }
        player.getInventory().setStorageContents(restore);
    }

    private ShopItem findSellableShopItem(Player player, ItemStack stack) {
        if (stack == null || stack.getType().isAir() || isNonEmptyContainer(stack)) {
            return null;
        }
        ShopItem si = EconomyShopGUIHook.getShopItem(player, stack);
        if (si == null || si.hasItemError() || si.isHidden() || si.isDisplayItem()) {
            return null;
        }
        if (!EconomyShopGUIHook.isSellAble(si)) {
            return null;
        }
        double unit = si.getSellPrice(player);
        if (!Double.isFinite(unit) || unit < 0) {
            return null;
        }
        if (!si.match(stack)) {
            return null;
        }
        return si;
    }

    private boolean isNonEmptyContainer(ItemStack stack) {
        if (stack.hasItemMeta() && stack.getItemMeta() instanceof BlockStateMeta bsm) {
            BlockState state = bsm.getBlockState();
            if (state instanceof Container container) {
                for (ItemStack inside : container.getInventory().getContents()) {
                    if (inside != null && !inside.getType().isAir()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private String displayName(ShopItem si, ItemStack stack) {
        if (si.hasCustomName() && si.getDisplayname() != null && !si.getDisplayname().isBlank()) {
            String cleaned = BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(si.getDisplayname()));
            if (!cleaned.isEmpty()) {
                return cleaned;
            }
        }
        return BedrockTextUtil.titleCase(stack.getType().name());
    }

    private double roundMoney(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
