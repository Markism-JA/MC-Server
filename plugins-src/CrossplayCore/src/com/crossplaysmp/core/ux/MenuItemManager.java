package com.crossplaysmp.core.ux;

import com.crossplaysmp.core.CrossplayCorePlugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class MenuItemManager implements CommandExecutor, TabCompleter, Listener {
    private static final int PREFERRED_SLOT = 8;
    private static final long USE_COOLDOWN_MS = 400L;

    private final CrossplayCorePlugin plugin;
    private final NamespacedKey enabledKey;
    private final NamespacedKey itemKey;
    private final NamespacedKey legacyEnabledKey;
    private final NamespacedKey legacyItemKey;
    private final Map<UUID, Long> lastUseMs = new ConcurrentHashMap<>();

    public MenuItemManager(CrossplayCorePlugin plugin) {
        this.plugin = plugin;
        this.enabledKey = new NamespacedKey(plugin, "menu_item_enabled");
        this.itemKey = new NamespacedKey(plugin, "is_menu_item");
        this.legacyEnabledKey = NamespacedKey.fromString("crossplayux:menu_item_enabled");
        this.legacyItemKey = NamespacedKey.fromString("crossplayux:is_menu_item");
    }

    public boolean isEnabled(Player player) {
        var pdc = player.getPersistentDataContainer();
        Byte val = pdc.get(enabledKey, PersistentDataType.BYTE);
        if (val == null && legacyEnabledKey != null) {
            val = pdc.get(legacyEnabledKey, PersistentDataType.BYTE);
            if (val != null) {
                pdc.set(enabledKey, PersistentDataType.BYTE, val);
                pdc.remove(legacyEnabledKey);
            }
        }
        return val != null && val == (byte) 1;
    }

    private void setEnabled(Player player, boolean enabled) {
        var pdc = player.getPersistentDataContainer();
        pdc.set(enabledKey, PersistentDataType.BYTE, (byte) (enabled ? 1 : 0));
        if (legacyEnabledKey != null) {
            pdc.remove(legacyEnabledKey);
        }
    }

    public boolean isMenuItem(ItemStack stack) {
        if (stack == null || stack.getType() != Material.NETHER_STAR || !stack.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return false;
        }
        var pdc = meta.getPersistentDataContainer();
        Byte tag = pdc.get(itemKey, PersistentDataType.BYTE);
        if (tag != null && tag == (byte) 1) {
            return true;
        }
        if (legacyItemKey != null) {
            Byte legacyTag = pdc.get(legacyItemKey, PersistentDataType.BYTE);
            return legacyTag != null && legacyTag == (byte) 1;
        }
        return false;
    }

    private ItemStack createMenuItem(Player player) {
        boolean bedrock = CrossplayExpansion.isBedrockPlayer(player);
        ItemStack star = new ItemStack(Material.NETHER_STAR, 1);
        ItemMeta meta = star.getItemMeta();
        if (meta != null) {
            String title = bedrock
                    ? "<aqua><bold>Server Menu</bold></aqua>"
                    : "<aqua><bold>\u2726 Server Menu \u2726</bold></aqua>";
            String line1 = bedrock
                    ? "<gray>Tap or right-click to open <white>/menu</white></gray>"
                    : "<gray>Right-click to open <white>/menu</white></gray>";
            meta.displayName(CrossplayCorePlugin.MM
                    .deserialize(title)
                    .decoration(TextDecoration.ITALIC, false));
            List<Component> lore = List.of(
                    CrossplayCorePlugin.MM
                            .deserialize(line1)
                            .decoration(TextDecoration.ITALIC, false),
                    CrossplayCorePlugin.MM
                            .deserialize("<dark_gray>Toggle anytime with /menuitem</dark_gray>")
                            .decoration(TextDecoration.ITALIC, false)
            );
            meta.lore(lore);
            meta.getPersistentDataContainer().set(itemKey, PersistentDataType.BYTE, (byte) 1);
            star.setItemMeta(meta);
        }
        return star;
    }

    private void removeAllMenuItems(Player player) {
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            if (isMenuItem(inv.getItem(i))) {
                inv.setItem(i, null);
            }
        }
        ItemStack cursor = player.getItemOnCursor();
        if (isMenuItem(cursor)) {
            player.setItemOnCursor(null);
        }
    }

    private int findMenuItemSlot(Player player) {
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            if (isMenuItem(inv.getItem(i))) {
                return i;
            }
        }
        return -1;
    }

    private void removeDuplicatesKeepingSlot(Player player, int keepSlot) {
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            if (i != keepSlot && isMenuItem(inv.getItem(i))) {
                inv.setItem(i, null);
            }
        }
        if (isMenuItem(player.getItemOnCursor())) {
            player.setItemOnCursor(null);
        }
    }

    private boolean ensureLockedInSlot(Player player, boolean fromCommand) {
        PlayerInventory inv = player.getInventory();
        ItemStack inSlot = inv.getItem(PREFERRED_SLOT);

        // Already locked in hotbar slot 9
        if (isMenuItem(inSlot)) {
            removeDuplicatesKeepingSlot(player, PREFERRED_SLOT);
            inv.setItem(PREFERRED_SLOT, createMenuItem(player));
            return true;
        }

        // If player already has a Menu Item in another slot, swap it straight back to slot 9 (zero loss even if full)
        int existingMenuSlot = findMenuItemSlot(player);
        if (existingMenuSlot != -1) {
            removeDuplicatesKeepingSlot(player, existingMenuSlot);
            inv.setItem(existingMenuSlot, inSlot);
            inv.setItem(PREFERRED_SLOT, createMenuItem(player));
            return true;
        }

        removeAllMenuItems(player);

        // Fresh placement into empty slot 9
        if (inSlot == null || inSlot.getType().isAir()) {
            inv.setItem(PREFERRED_SLOT, createMenuItem(player));
            return true;
        }

        // Move existing slot 9 item to first empty slot
        int empty = inv.firstEmpty();
        if (empty == -1) {
            if (fromCommand) {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                player.sendMessage("\u00A7cYour inventory is full! Clear 1 slot before enabling /menuitem.");
            } else {
                player.sendMessage("\u00A7eSlot 9 is full - clear 1 slot and run /menuitem on to restore your Server Menu item.");
            }
            return false;
        }

        String movedName = titleCase(inSlot.getType().name());
        inv.setItem(empty, inSlot);
        inv.setItem(PREFERRED_SLOT, createMenuItem(player));
        player.sendMessage("\u00A77Moved \u00A7f" + movedName + " \u00A77out of slot 9 to another slot.");
        return true;
    }

    private static String titleCase(String enumName) {
        if (enumName == null || enumName.isBlank()) {
            return "";
        }
        String[] parts = enumName.toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i];
            if (p.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(p.charAt(0)));
            if (p.length() > 1) {
                sb.append(p.substring(1));
            }
        }
        return sb.toString();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }

        boolean targetState;
        if (args.length == 0) {
            targetState = !isEnabled(player);
        } else {
            String arg = args[0].toLowerCase(Locale.ROOT);
            if (arg.equals("on") || arg.equals("enable") || arg.equals("true")) {
                targetState = true;
            } else if (arg.equals("off") || arg.equals("disable") || arg.equals("false")) {
                targetState = false;
            } else {
                player.sendMessage("\u00A7cUsage: /menuitem [on|off]");
                return true;
            }
        }

        if (targetState) {
            if (!ensureLockedInSlot(player, true)) {
                return true;
            }
            setEnabled(player, true);
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
            player.sendMessage("\u00A7aServer Menu item \u00A7lON\u00A7a! Locked in hotbar slot 9. \u00A77(Toggle with /menuitem)");
        } else {
            setEnabled(player, false);
            removeAllMenuItems(player);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 0.9f);
            player.sendMessage("\u00A7eServer Menu item \u00A7cOFF\u00A7e! Removed from your inventory. \u00A77(Toggle with /menuitem)");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return List.of("on", "off").stream()
                    .filter(s -> s.startsWith(prefix))
                    .toList();
        }
        return Collections.emptyList();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerInteract(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        ItemStack item = event.getItem();
        if (!isMenuItem(item)) {
            return;
        }
        event.setCancelled(true);
        Player player = event.getPlayer();
        long now = System.currentTimeMillis();
        Long prev = lastUseMs.get(player.getUniqueId());
        if (prev != null && (now - prev) < USE_COOLDOWN_MS) {
            return;
        }
        lastUseMs.put(player.getUniqueId(), now);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                Bukkit.dispatchCommand(player, "menu");
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerDrop(PlayerDropItemEvent event) {
        if (isMenuItem(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        EquipmentSlot hand = event.getHand();
        ItemStack held = (hand == EquipmentSlot.OFF_HAND)
                ? event.getPlayer().getInventory().getItemInOffHand()
                : event.getPlayer().getInventory().getItemInMainHand();
        if (isMenuItem(held)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteractAtEntity(PlayerInteractAtEntityEvent event) {
        EquipmentSlot hand = event.getHand();
        ItemStack held = (hand == EquipmentSlot.OFF_HAND)
                ? event.getPlayer().getInventory().getItemInOffHand()
                : event.getPlayer().getInventory().getItemInMainHand();
        if (isMenuItem(held)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwapHandItems(PlayerSwapHandItemsEvent event) {
        if (isMenuItem(event.getMainHandItem()) || isMenuItem(event.getOffHandItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        ItemStack current = event.getCurrentItem();
        ItemStack cursor = event.getCursor();
        boolean currentIsMenu = isMenuItem(current);
        boolean cursorIsMenu = isMenuItem(cursor);

        boolean hotbarIsMenu = false;
        if (event.getClick() == ClickType.NUMBER_KEY && event.getHotbarButton() >= 0) {
            hotbarIsMenu = event.getHotbarButton() == PREFERRED_SLOT
                    && isEnabled(player)
                    && isMenuItem(player.getInventory().getItem(PREFERRED_SLOT));
            if (!hotbarIsMenu) {
                hotbarIsMenu = isMenuItem(player.getInventory().getItem(event.getHotbarButton()));
            }
        } else if (event.getClick() == ClickType.SWAP_OFFHAND) {
            hotbarIsMenu = isMenuItem(player.getInventory().getItemInOffHand());
        }

        boolean clickedLockedSlot = event.getClickedInventory() instanceof PlayerInventory
                && event.getSlot() == PREFERRED_SLOT
                && isEnabled(player)
                && isMenuItem(player.getInventory().getItem(PREFERRED_SLOT));

        if (currentIsMenu || cursorIsMenu || hotbarIsMenu || clickedLockedSlot) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (isMenuItem(event.getOldCursor())) {
            event.setCancelled(true);
            return;
        }
        if (!(event.getWhoClicked() instanceof Player player) || !isEnabled(player)) {
            return;
        }
        if (!isMenuItem(player.getInventory().getItem(PREFERRED_SLOT))) {
            return;
        }
        for (int rawSlot : event.getRawSlots()) {
            if (event.getView().getInventory(rawSlot) instanceof PlayerInventory
                    && event.getView().convertSlot(rawSlot) == PREFERRED_SLOT) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareCraft(PrepareItemCraftEvent event) {
        for (ItemStack item : event.getInventory().getMatrix()) {
            if (isMenuItem(item)) {
                event.getInventory().setResult(null);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerDeath(PlayerDeathEvent event) {
        event.getDrops().removeIf(this::isMenuItem);
    }

    @EventHandler
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        if (!isEnabled(player)) {
            return;
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline() && isEnabled(player)) {
                ensureLockedInSlot(player, false);
            }
        }, 2L);
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (isEnabled(player)) {
                ensureLockedInSlot(player, false);
            } else {
                removeAllMenuItems(player);
            }
        }, 10L);
    }
}
