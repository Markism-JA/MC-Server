package com.crossplaysmp.nav;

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
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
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

    private final CrossplayNavPlugin plugin;
    private final NamespacedKey enabledKey;
    private final NamespacedKey itemKey;
    private final Map<UUID, Long> lastUseMs = new ConcurrentHashMap<>();

    public MenuItemManager(CrossplayNavPlugin plugin) {
        this.plugin = plugin;
        this.enabledKey = new NamespacedKey(plugin, "menu_item_enabled");
        this.itemKey = new NamespacedKey(plugin, "is_menu_item");
    }

    public boolean isEnabled(Player player) {
        Byte val = player.getPersistentDataContainer().get(enabledKey, PersistentDataType.BYTE);
        return val != null && val == (byte) 1;
    }

    private void setEnabled(Player player, boolean enabled) {
        player.getPersistentDataContainer().set(enabledKey, PersistentDataType.BYTE, (byte) (enabled ? 1 : 0));
    }

    public boolean isMenuItem(ItemStack stack) {
        if (stack == null || stack.getType() != Material.NETHER_STAR || !stack.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return false;
        }
        Byte tag = meta.getPersistentDataContainer().get(itemKey, PersistentDataType.BYTE);
        return tag != null && tag == (byte) 1;
    }

    private ItemStack createMenuItem() {
        ItemStack star = new ItemStack(Material.NETHER_STAR, 1);
        ItemMeta meta = star.getItemMeta();
        if (meta != null) {
            meta.displayName(CrossplayNavPlugin.MM
                    .deserialize("<aqua><bold>Server Menu</bold></aqua>")
                    .decoration(TextDecoration.ITALIC, false));
            List<Component> lore = List.of(
                    CrossplayNavPlugin.MM
                            .deserialize("<gray>Tap or right-click to open <white>/menu</white></gray>")
                            .decoration(TextDecoration.ITALIC, false),
                    CrossplayNavPlugin.MM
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

    private boolean hasMenuItem(Player player) {
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            if (isMenuItem(inv.getItem(i))) {
                return true;
            }
        }
        return isMenuItem(player.getItemOnCursor());
    }

    private boolean giveMenuItem(Player player) {
        removeAllMenuItems(player);
        PlayerInventory inv = player.getInventory();
        ItemStack existing = inv.getItem(PREFERRED_SLOT);
        if (existing == null || existing.getType().isAir()) {
            inv.setItem(PREFERRED_SLOT, createMenuItem());
            return true;
        }
        int empty = inv.firstEmpty();
        if (empty == -1) {
            return false;
        }
        inv.setItem(empty, existing);
        inv.setItem(PREFERRED_SLOT, createMenuItem());
        return true;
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
            if (!giveMenuItem(player)) {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                player.sendMessage("\u00A7cFree up 1 inventory slot before enabling the Server Menu item!");
                return true;
            }
            setEnabled(player, true);
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
            player.sendMessage("\u00A7aServer Menu item \u00A7lON\u00A7a! Added to hotbar slot 9. \u00A77(Toggle with /menuitem)");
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
            hotbarIsMenu = isMenuItem(player.getInventory().getItem(event.getHotbarButton()));
        } else if (event.getClick() == ClickType.SWAP_OFFHAND) {
            hotbarIsMenu = isMenuItem(player.getInventory().getItemInOffHand());
        }

        if (!currentIsMenu && !cursorIsMenu && !hotbarIsMenu) {
            return;
        }

        InventoryType topType = event.getView().getTopInventory().getType();
        boolean hasExternalTop = topType != InventoryType.CRAFTING;
        int topSize = event.getView().getTopInventory().getSize();
        boolean clickedTop = event.getRawSlot() >= 0 && event.getRawSlot() < topSize;
        InventoryType.SlotType slotType = event.getSlotType();

        // Block moving into crafting grid or armor slots
        if (slotType == InventoryType.SlotType.CRAFTING || slotType == InventoryType.SlotType.ARMOR) {
            event.setCancelled(true);
            return;
        }

        // Block moving into any external container/GUI
        if (hasExternalTop) {
            if (clickedTop || event.isShiftClick()) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!isMenuItem(event.getOldCursor())) {
            return;
        }
        int topSize = event.getView().getTopInventory().getSize();
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < topSize) {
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
            if (player.isOnline() && isEnabled(player) && !hasMenuItem(player)) {
                giveMenuItem(player);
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
                if (!hasMenuItem(player)) {
                    giveMenuItem(player);
                }
            } else {
                removeAllMenuItems(player);
            }
        }, 10L);
    }
}
