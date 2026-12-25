package com.crossplaysmp.ux;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

/**
 * Adds/tags consistent Back arrows in Java feature GUIs so players can return
 * directly to their parent Hub category (/market, /progress, /travel) without
 * retyping /menu. Strictly Java-only (Bedrock players are skipped).
 */
public final class GuiBackBridgeListener implements Listener {
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private final CrossplayUxPlugin plugin;
    private final NamespacedKey backTargetKey;
    private final NamespacedKey backDelayKey;

    public GuiBackBridgeListener(CrossplayUxPlugin plugin) {
        this.plugin = plugin;
        this.backTargetKey = new NamespacedKey(plugin, "gui_back_target");
        this.backDelayKey = new NamespacedKey(plugin, "gui_back_delay");
    }

    private record Route(String parentCmd, String parentLabel, long delayTicks, int preferredSlot, boolean injectIfNeeded, boolean tagExistingArrow, boolean recheckAfterClick) {}

    private Route matchRoute(String plainTitle) {
        if (plainTitle == null || plainTitle.isEmpty()) {
            return null;
        }
        if (plainTitle.equals("Crossplay SMP \u2022 Shop")) {
            return new Route("market", "Market", 1L, 53, false, true, false);
        }
        if (plainTitle.equals("Crossplay SMP \u2022 Sell Items")) {
            // Safe close: let EconomyShopGUI process/return items first, then open /market 2 ticks later.
            return new Route("market", "Market", 2L, 45, false, true, false);
        }
        if (plainTitle.startsWith("Crossplay SMP \u2022 Auctions")) {
            // Top-left slot 0 is free in AuctionMainGUI (buttons sit on 2, 4, 6, 8 and 45..53).
            return new Route("market", "Market", 1L, 0, true, false, true);
        }
        if (plainTitle.equals("Crossplay SMP \u2022 Skills")) {
            return new Route("progress", "Progress", 1L, 36, true, true, false);
        }
        if (plainTitle.equals("Crossplay SMP \u2022 Enchants")) {
            return new Route("progress", "Progress", 1L, 48, true, true, false);
        }
        if (plainTitle.equals("Crossplay SMP \u2022 Fishing")) {
            return new Route("progress", "Progress", 1L, 48, false, true, false);
        }
        if (plainTitle.equals("Crossplay SMP \u2022 Homes")) {
            return new Route("travel", "Travel", 1L, 48, true, false, true);
        }
        if (plainTitle.equals("Crossplay SMP \u2022 Waypoints")) {
            return new Route("travel", "Travel", 1L, 48, true, false, true);
        }
        if (plainTitle.equals("Crossplay SMP \u2022 Claims")) {
            return new Route("travel", "Travel", 1L, -1, true, false, false);
        }
        return null;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }
        if (CrossplayExpansion.isBedrockPlayer(player)) {
            return;
        }
        String title = PLAIN.serialize(event.getView().title());
        Route route = matchRoute(title);
        if (route == null) {
            return;
        }
        Inventory top = event.getView().getTopInventory();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline() || !player.getOpenInventory().getTopInventory().equals(top)) {
                return;
            }
            applyBackButton(top, route);
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (CrossplayExpansion.isBedrockPlayer(player)) {
            return;
        }
        Inventory top = event.getView().getTopInventory();
        if (event.getClickedInventory() == null || !event.getClickedInventory().equals(top)) {
            return;
        }

        ItemStack clicked = event.getCurrentItem();
        if (clicked != null && clicked.hasItemMeta()) {
            ItemMeta meta = clicked.getItemMeta();
            String target = meta.getPersistentDataContainer().get(backTargetKey, PersistentDataType.STRING);
            if (target != null && !target.isEmpty()) {
                event.setCancelled(true);
                Long delay = meta.getPersistentDataContainer().get(backDelayKey, PersistentDataType.LONG);
                long delayTicks = (delay != null && delay >= 1L) ? delay : 1L;
                player.closeInventory();
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()) {
                        Bukkit.dispatchCommand(player, target);
                    }
                }, delayTicks);
                return;
            }
        }

        String title = PLAIN.serialize(event.getView().title());
        Route route = matchRoute(title);
        if (route != null && route.recheckAfterClick()) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) {
                    return;
                }
                Inventory openTop = player.getOpenInventory().getTopInventory();
                String openTitle = PLAIN.serialize(player.getOpenInventory().title());
                Route openRoute = matchRoute(openTitle);
                if (openRoute != null) {
                    applyBackButton(openTop, openRoute);
                }
            });
        }
    }

    private void applyBackButton(Inventory top, Route route) {
        int size = top.getSize();
        if (size < 9) {
            return;
        }

        if (route.tagExistingArrow() && route.preferredSlot() >= 0 && route.preferredSlot() < size) {
            ItemStack existing = top.getItem(route.preferredSlot());
            if (existing != null && existing.getType() == Material.ARROW) {
                tagItem(existing, route);
                top.setItem(route.preferredSlot(), existing);
                return;
            }
        }

        if (!route.injectIfNeeded()) {
            // Fallback: scan bottom row for an ARROW if slot shifted
            int bottomStart = size - 9;
            for (int slot = bottomStart; slot < size; slot++) {
                ItemStack item = top.getItem(slot);
                if (item != null && item.getType() == Material.ARROW) {
                    tagItem(item, route);
                    top.setItem(slot, item);
                    return;
                }
            }
            return;
        }

        int slot = findSafeSlot(top, route.preferredSlot());
        if (slot < 0) {
            return;
        }
        top.setItem(slot, createBackArrow(route));
    }

    private int findSafeSlot(Inventory top, int preferredSlot) {
        int size = top.getSize();
        if (preferredSlot >= 0 && preferredSlot < size) {
            ItemStack existing = top.getItem(preferredSlot);
            if (isSafeToReplace(existing)) {
                return preferredSlot;
            }
        }
        int bottomStart = size - 9;
        // Prefer centered-left (col 3), left edge (col 0), then right edge (col 8), then any bottom-row pane/air.
        int[] candidates = new int[]{
                bottomStart + 3,
                bottomStart,
                bottomStart + 8,
                bottomStart + 1,
                bottomStart + 2,
                bottomStart + 4,
                bottomStart + 5,
                bottomStart + 6,
                bottomStart + 7
        };
        for (int c : candidates) {
            if (c >= 0 && c < size && isSafeToReplace(top.getItem(c))) {
                return c;
            }
        }
        return -1;
    }

    private boolean isSafeToReplace(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return true;
        }
        Material mat = item.getType();
        if (mat.name().endsWith("_STAINED_GLASS_PANE") || mat == Material.GLASS_PANE) {
            // Replace only blank filler panes (or our own already-tagged arrow).
            if (!item.hasItemMeta()) {
                return true;
            }
            ItemMeta meta = item.getItemMeta();
            Component name = meta.displayName();
            return name == null || PLAIN.serialize(name).trim().isEmpty();
        }
        if (mat == Material.ARROW && item.hasItemMeta()) {
            return item.getItemMeta().getPersistentDataContainer().has(backTargetKey, PersistentDataType.STRING);
        }
        return false;
    }

    private ItemStack createBackArrow(Route route) {
        ItemStack arrow = new ItemStack(Material.ARROW);
        tagItem(arrow, route);
        return arrow;
    }

    private void tagItem(ItemStack item, Route route) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        meta.displayName(CrossplayUxPlugin.MM
                .deserialize("<yellow><bold>\u2190 Back</bold></yellow>")
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                CrossplayUxPlugin.MM
                        .deserialize("<gray>Return to " + route.parentLabel() + "</gray>")
                        .decoration(TextDecoration.ITALIC, false)
        ));
        meta.getPersistentDataContainer().set(backTargetKey, PersistentDataType.STRING, route.parentCmd());
        meta.getPersistentDataContainer().set(backDelayKey, PersistentDataType.LONG, route.delayTicks());
        item.setItemMeta(meta);
    }
}
