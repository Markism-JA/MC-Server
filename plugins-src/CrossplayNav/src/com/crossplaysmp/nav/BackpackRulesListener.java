package com.crossplaysmp.nav;

import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.vwtfafa.backpack.Backpack;
import org.vwtfafa.backpack.BackpackManager;

import java.lang.reflect.Field;
import java.util.UUID;

/**
 * Differentiates portable /bp Backpacks from physical Ender Chest vaults:
 * - Blocks Shulker Boxes from being stored inside Backpacks (Ender Chests keep them).
 * - Drops personal Backpack items into event.getDrops() on death so AxGraves
 *   stores them in the 30-minute Death Grave instead of making /bp death-proof.
 *   (Shared team backpacks owned by another player are left intact.)
 */
public final class BackpackRulesListener implements Listener {
    private static final String SHULKER_BLOCK_MSG =
            "<red>Shulker Boxes cannot be stored in Backpacks — use an <light_purple>Ender Chest</light_purple> vault instead!";

    private final CrossplayNavPlugin plugin;
    private final BackpackManager backpackManager;

    public BackpackRulesListener(CrossplayNavPlugin plugin, Plugin simpleBackpackPlugin) {
        this.plugin = plugin;
        BackpackManager resolved = null;
        if (simpleBackpackPlugin instanceof Backpack bp) {
            try {
                Field managerField = Backpack.class.getDeclaredField("manager");
                managerField.setAccessible(true);
                if (managerField.get(bp) instanceof BackpackManager mgr) {
                    resolved = mgr;
                }
            } catch (ReflectiveOperationException ex) {
                plugin.getLogger().warning("Could not reflect SimpleBackpack manager: " + ex.getMessage());
            }
        }
        this.backpackManager = resolved;
    }

    private static boolean isShulkerBox(ItemStack item) {
        return item != null && !item.getType().isAir() && Tag.SHULKER_BOXES.isTagged(item.getType());
    }

    private static boolean isBackpackView(Inventory top) {
        if (top == null || top.getHolder() == null) {
            return false;
        }
        return "org.vwtfafa.backpack.BackpackInventoryHolder".equals(top.getHolder().getClass().getName());
    }

    private static void denyShulker(Player player) {
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
        player.sendMessage(CrossplayNavPlugin.MM.deserialize(SHULKER_BLOCK_MSG));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBackpackClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        Inventory top = event.getView().getTopInventory();
        if (!isBackpackView(top)) {
            return;
        }
        int topSize = top.getSize();
        int rawSlot = event.getRawSlot();
        boolean clickedTop = rawSlot >= 0 && rawSlot < topSize;

        // 1. Placing cursor item into backpack
        if (clickedTop && isShulkerBox(event.getCursor())) {
            event.setCancelled(true);
            denyShulker(player);
            return;
        }

        // 2. Shift-clicking a Shulker Box from player inventory into backpack
        if (!clickedTop && event.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY
                && isShulkerBox(event.getCurrentItem())) {
            event.setCancelled(true);
            denyShulker(player);
            return;
        }

        // 3. Hotbar number-key swap into backpack
        if (clickedTop && event.getAction() == InventoryAction.HOTBAR_SWAP) {
            int btn = event.getHotbarButton();
            if (btn >= 0 && isShulkerBox(player.getInventory().getItem(btn))) {
                event.setCancelled(true);
                denyShulker(player);
                return;
            }
            if (isShulkerBox(player.getInventory().getItemInOffHand()) && btn == -1) {
                event.setCancelled(true);
                denyShulker(player);
                return;
            }
        }

        // 4. Offhand swap key (F) into backpack
        if (clickedTop && event.getClick().name().equals("SWAP_OFFHAND")
                && isShulkerBox(player.getInventory().getItemInOffHand())) {
            event.setCancelled(true);
            denyShulker(player);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBackpackDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        Inventory top = event.getView().getTopInventory();
        if (!isBackpackView(top)) {
            return;
        }
        if (!isShulkerBox(event.getOldCursor())) {
            return;
        }
        int topSize = top.getSize();
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot >= 0 && rawSlot < topSize) {
                event.setCancelled(true);
                denyShulker(player);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onPlayerDeath(PlayerDeathEvent event) {
        if (backpackManager == null || event.getKeepInventory()) {
            return;
        }
        Player player = event.getEntity();
        UUID uuid = player.getUniqueId();
        UUID effectiveOwner = backpackManager.resolveEffectiveOwner(uuid);
        // Only drop personal backpacks — never wipe another player's shared team backpack.
        if (effectiveOwner == null || !effectiveOwner.equals(uuid)) {
            return;
        }

        Inventory bp = backpackManager.getBackpack(player);
        if (bp == null) {
            return;
        }

        int moved = 0;
        for (ItemStack item : bp.getContents()) {
            if (item != null && !item.getType().isAir()) {
                event.getDrops().add(item.clone());
                moved++;
            }
        }

        if (moved > 0) {
            backpackManager.clearBackpack(player);
            player.sendMessage(CrossplayNavPlugin.MM.deserialize(
                    "<#E8D72D>Your backpack items (" + moved + " stack" + (moved == 1 ? "" : "s")
                            + ") dropped into your Death Grave! <gray>(Use an <light_purple>Ender Chest</light_purple> for safe storage.)"
            ));
        }
    }
}
