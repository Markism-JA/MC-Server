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
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Adds/tags bottom-left Back arrows inside Java feature GUIs (including InvUI's packet-based
 * Land Claims window) and polishes the Homes border.
 * Strictly Java-only (Bedrock players are skipped).
 */
public final class GuiBackBridgeListener implements Listener {
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    private static final Set<String> CLAIM_CMDS = Set.of(
            "/claim", "/claims", "/claimhelp", "/griefpreventioneasygui:claimhelp"
    );

    private final CrossplayUxPlugin plugin;
    private final NamespacedKey backTargetKey;
    private final NamespacedKey backDelayKey;

    public GuiBackBridgeListener(CrossplayUxPlugin plugin) {
        this.plugin = plugin;
        this.backTargetKey = new NamespacedKey(plugin, "gui_back_target");
        this.backDelayKey = new NamespacedKey(plugin, "gui_back_delay");
    }

    private record Route(
            String id,
            String parentCmd,
            String parentLabel,
            long delayTicks,
            int preferredSlot,
            boolean injectIfNeeded,
            boolean tagExistingArrow,
            boolean recheckAfterClick
    ) {}

    private Route matchRoute(String rawTitle) {
        if (rawTitle == null || rawTitle.isEmpty()) {
            return null;
        }
        String t = rawTitle.trim();
        String low = t.toLowerCase(Locale.ROOT);
        if (t.equals("Server Shop")) {
            return new Route("shop", "market", "Market", 1L, 45, false, true, false);
        }
        if (t.equals("Sell Items")) {
            return new Route("sellgui", "market", "Market", 2L, 45, false, true, false);
        }
        if (low.contains("auction house")) {
            return new Route("auctions", "market", "Market", 1L, 0, true, false, true);
        }
        if (t.equals("Your Skills")) {
            return new Route("skills", "progress", "Progress", 1L, 36, true, true, false);
        }
        if (low.contains("custom enchants")) {
            return new Route("enchants", "progress", "Progress", 1L, 45, true, true, false);
        }
        if (t.equals("Fishing Hub")) {
            return new Route("fishing", "progress", "Progress", 1L, 45, false, true, false);
        }
        if (low.startsWith("my homes")) {
            return new Route("homes", "travel", "Travel", 1L, 45, true, false, true);
        }
        if (t.equals("Land Claims")) {
            return new Route("claims", "travel", "Travel", 1L, -1, true, false, false);
        }
        return null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (CrossplayExpansion.isBedrockPlayer(player)) {
            return;
        }
        String msg = event.getMessage().trim();
        int space = msg.indexOf(' ');
        String main = (space >= 0 ? msg.substring(0, space) : msg).toLowerCase(Locale.ROOT);
        if (CLAIM_CMDS.contains(main)) {
            scheduleClaimsBackInjection(player);
        }
    }

    public void scheduleClaimsBackInjection(Player player) {
        for (long delay : new long[]{2L, 5L}) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    injectClaimsBackButton(player);
                }
            }, delay);
        }
    }

    private void injectClaimsBackButton(Player player) {
        try {
            Plugin gpe = Bukkit.getPluginManager().getPlugin("GriefPreventionEasyGUI");
            if (gpe == null || !gpe.isEnabled()) {
                return;
            }
            ClassLoader cl = gpe.getClass().getClassLoader();
            Class<?> wmClass = Class.forName("org.hope.griefPreventionEasyGUI.libs.invui.window.WindowManager", true, cl);
            Class<?> windowClass = Class.forName("org.hope.griefPreventionEasyGUI.libs.invui.window.Window", true, cl);
            Class<?> guiClass = Class.forName("org.hope.griefPreventionEasyGUI.libs.invui.gui.Gui", true, cl);
            Class<?> itemClass = Class.forName("org.hope.griefPreventionEasyGUI.libs.invui.item.Item", true, cl);
            Class<?> builderClass = Class.forName("org.hope.griefPreventionEasyGUI.libs.invui.item.Item$Builder", true, cl);

            Object wm = wmClass.getMethod("getInstance").invoke(null);
            Object window = wmClass.getMethod("getOpenWindow", Player.class).invoke(wm, player);
            if (window == null) {
                return;
            }
            @SuppressWarnings("unchecked")
            List<Object> guis = (List<Object>) windowClass.getMethod("getGuis").invoke(window);
            if (guis == null || guis.isEmpty()) {
                return;
            }
            Object gui = guis.get(0);
            int height = (int) guiClass.getMethod("getHeight").invoke(gui);
            if (height < 3) {
                return;
            }
            int targetSlot = (height - 1) * 9;

            ItemStack arrow = createBackArrow(new Route("claims", "travel", "Travel", 2L, targetSlot, true, false, false));
            Object builder = itemClass.getMethod("builder").invoke(null);
            builder = builderClass.getMethod("setItemProvider", ItemStack.class).invoke(builder, arrow);

            Consumer<Object> clickHandler = click -> {
                try {
                    windowClass.getMethod("close").invoke(window);
                } catch (Throwable ignored) {
                    player.closeInventory();
                }
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()) {
                        Bukkit.dispatchCommand(player, "travel");
                    }
                }, 2L);
            };
            builder = builderClass.getMethod("addClickHandler", Consumer.class).invoke(builder, clickHandler);
            Object invUiItem = builderClass.getMethod("build").invoke(builder);

            Method setItem = guiClass.getMethod("setItem", int.class, itemClass);
            setItem.invoke(gui, targetSlot, invUiItem);
            windowClass.getMethod("sendAllDataToViewer").invoke(window);
        } catch (Throwable t) {
            plugin.getLogger().warning("Could not inject Back button into Land Claims GUI: " + t.getMessage());
        }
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
        decorateAndApply(top, route);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (player.getOpenInventory().getTopInventory().equals(top)) {
                decorateAndApply(top, route);
            }
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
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

        String title = PLAIN.serialize(event.getView().title());
        Route route = matchRoute(title);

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

        // Fallback: catch Back arrows even if a plugin cloned/replaced the ItemMeta (e.g. Custom Enchants)
        if (route != null && clicked != null && clicked.getType() == Material.ARROW) {
            String arrowName = (clicked.hasItemMeta() && clicked.getItemMeta().displayName() != null)
                    ? PLAIN.serialize(clicked.getItemMeta().displayName()).toLowerCase(Locale.ROOT)
                    : "";
            if (arrowName.contains("back") || event.getSlot() == route.preferredSlot()) {
                event.setCancelled(true);
                player.closeInventory();
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()) {
                        Bukkit.dispatchCommand(player, route.parentCmd());
                    }
                }, route.delayTicks());
                return;
            }
        }

        if (route != null && route.recheckAfterClick()) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) {
                    return;
                }
                Inventory openTop = player.getOpenInventory().getTopInventory();
                String openTitle = PLAIN.serialize(player.getOpenInventory().title());
                Route openRoute = matchRoute(openTitle);
                if (openRoute != null) {
                    decorateAndApply(openTop, openRoute);
                }
            });
        }
    }

    private void decorateAndApply(Inventory top, Route route) {
        if ("homes".equals(route.id())) {
            polishHomesBorder(top);
        }
        applyBackButton(top, route);
    }

    private void polishHomesBorder(Inventory top) {
        if (top.getSize() < 54) {
            return;
        }
        ItemStack green = makePane(Material.GREEN_STAINED_GLASS_PANE);
        ItemStack lime = makePane(Material.LIME_STAINED_GLASS_PANE);
        int[] greenSlots = {0, 1, 2, 6, 7, 8, 9, 17, 18, 26, 27, 35, 36, 44};
        int[] limeSlots = {3, 5};
        for (int s : greenSlots) {
            if (isAirOrBlankPane(top.getItem(s))) {
                top.setItem(s, green);
            }
        }
        for (int s : limeSlots) {
            if (isAirOrBlankPane(top.getItem(s))) {
                top.setItem(s, lime);
            }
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
        if (preferredSlot >= 0 && preferredSlot < size && isSafeToReplace(top.getItem(preferredSlot))) {
            return preferredSlot;
        }
        int bottomStart = size - 9;
        for (int offset = 0; offset < 9; offset++) {
            int c = bottomStart + offset;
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
        if (isBlankPane(item)) {
            return true;
        }
        if (item.getType() == Material.ARROW && item.hasItemMeta()) {
            return item.getItemMeta().getPersistentDataContainer().has(backTargetKey, PersistentDataType.STRING);
        }
        return false;
    }

    private static boolean isAirOrBlankPane(ItemStack item) {
        return item == null || item.getType().isAir() || isBlankPane(item);
    }

    private static boolean isBlankPane(ItemStack item) {
        if (item == null) {
            return false;
        }
        Material mat = item.getType();
        if (!mat.name().endsWith("_STAINED_GLASS_PANE") && mat != Material.GLASS_PANE) {
            return false;
        }
        if (!item.hasItemMeta()) {
            return true;
        }
        Component name = item.getItemMeta().displayName();
        return name == null || PLAIN.serialize(name).trim().isEmpty();
    }

    private static ItemStack makePane(Material mat) {
        ItemStack pane = new ItemStack(mat);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(" "));
            pane.setItemMeta(meta);
        }
        return pane;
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
