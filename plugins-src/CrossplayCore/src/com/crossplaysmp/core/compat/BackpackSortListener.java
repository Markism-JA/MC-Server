package com.crossplaysmp.core.compat;

import com.crossplaysmp.core.CrossplayCorePlugin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class BackpackSortListener implements Listener {
    public static final String BACKPACK_HOLDER_CLASS = "org.vwtfafa.backpack.BackpackInventoryHolder";
    private static final long HOTKEY_COOLDOWN_MS = 300L;

    private final CrossplayCorePlugin plugin;
    private final Plugin neatSort;
    private final Method sortMethod;
    private final Field prefsField;
    private final Field autoContainerField;
    private final Field autoContainerDefaultField;
    private final Field hotkeysField;
    private final Field hotkeyMiddleField;
    private final Method containerPrefMethod;
    private final boolean hooked;

    private final Map<UUID, Long> lastHotkey = new ConcurrentHashMap<>();

    private volatile Method holderGetTypeMethod;
    private volatile Method holderIsPreviewMethod;

    public BackpackSortListener(CrossplayCorePlugin plugin, Plugin neatSort) {
        this.plugin = plugin;
        this.neatSort = neatSort;

        Method tmpSort = null;
        Field tmpPrefs = null;
        Field tmpAutoContainer = null;
        Field tmpAutoContainerDefault = null;
        Field tmpHotkeys = null;
        Field tmpHotkeyMiddle = null;
        Method tmpContainerPref = null;
        boolean ok = false;

        try {
            ClassLoader cl = neatSort.getClass().getClassLoader();
            Class<?> sorterClass = Class.forName("dev.neatsort.Sorter", true, cl);
            tmpSort = sorterClass.getDeclaredMethod("sort", Inventory.class, int.class, int.class);
            tmpSort.setAccessible(true);

            Class<?> nsClass = neatSort.getClass();
            tmpPrefs = nsClass.getDeclaredField("prefs");
            tmpPrefs.setAccessible(true);

            tmpAutoContainer = nsClass.getDeclaredField("autoContainer");
            tmpAutoContainer.setAccessible(true);

            tmpAutoContainerDefault = nsClass.getDeclaredField("autoContainerVorgabe");
            tmpAutoContainerDefault.setAccessible(true);

            tmpHotkeys = nsClass.getDeclaredField("hotkeys");
            tmpHotkeys.setAccessible(true);

            tmpHotkeyMiddle = nsClass.getDeclaredField("hotkeyMitte");
            tmpHotkeyMiddle.setAccessible(true);

            Object prefs = tmpPrefs.get(neatSort);
            if (prefs != null) {
                tmpContainerPref = prefs.getClass().getDeclaredMethod("container", UUID.class, boolean.class);
                tmpContainerPref.setAccessible(true);
            }

            ok = tmpSort != null && tmpContainerPref != null;
            if (!ok) {
                plugin.getLogger().warning("NeatSort prefs instance was null; Backpack auto-sort disabled.");
            }
        } catch (ReflectiveOperationException | RuntimeException ex) {
            plugin.getLogger().warning("Could not hook NeatSort for Backpack sorting: " + ex.getMessage());
        }

        this.sortMethod = tmpSort;
        this.prefsField = tmpPrefs;
        this.autoContainerField = tmpAutoContainer;
        this.autoContainerDefaultField = tmpAutoContainerDefault;
        this.hotkeysField = tmpHotkeys;
        this.hotkeyMiddleField = tmpHotkeyMiddle;
        this.containerPrefMethod = tmpContainerPref;
        this.hooked = ok;
    }

    public boolean isHooked() {
        return hooked;
    }

    private boolean isRealBackpack(Inventory inv) {
        if (inv == null) {
            return false;
        }
        InventoryHolder holder = inv.getHolder();
        if (holder == null || !BACKPACK_HOLDER_CLASS.equals(holder.getClass().getName())) {
            return false;
        }
        try {
            Method getType = holderGetTypeMethod;
            Method isPreview = holderIsPreviewMethod;
            if (getType == null || isPreview == null) {
                Class<?> hc = holder.getClass();
                getType = hc.getDeclaredMethod("getType");
                getType.setAccessible(true);
                isPreview = hc.getDeclaredMethod("isPreview");
                isPreview.setAccessible(true);
                holderGetTypeMethod = getType;
                holderIsPreviewMethod = isPreview;
            }
            Object type = getType.invoke(holder);
            if (!(type instanceof Enum<?> typeEnum) || !"BACKPACK".equals(typeEnum.name())) {
                return false;
            }
            Object preview = isPreview.invoke(holder);
            return !Boolean.TRUE.equals(preview);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return false;
        }
    }

    private boolean isAutoSortEnabled(Player player) {
        if (!player.hasPermission("neatsort.use")) {
            return false;
        }
        try {
            if (!Boolean.TRUE.equals(autoContainerField.get(neatSort))) {
                return false;
            }
            Object prefs = prefsField.get(neatSort);
            if (prefs == null) {
                return false;
            }
            boolean defaultVal = Boolean.TRUE.equals(autoContainerDefaultField.get(neatSort));
            return Boolean.TRUE.equals(containerPrefMethod.invoke(prefs, player.getUniqueId(), defaultVal));
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return false;
        }
    }

    private boolean isMiddleClickHotkeyEnabled(Player player) {
        if (!player.hasPermission("neatsort.hotkey")) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(hotkeysField.get(neatSort))
                    && Boolean.TRUE.equals(hotkeyMiddleField.get(neatSort));
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return false;
        }
    }

    private void runSort(Player player, Inventory top) {
        try {
            Object raw = sortMethod.invoke(null, top, 0, top.getSize());
            if (!(raw instanceof Integer result)) {
                return;
            }
            if (result == 1) {
                CrossplayCorePlugin.markPriorityActionBar(player, 1500L);
                player.sendActionBar(CrossplayCorePlugin.MM.deserialize("<gray>Backpack sorted.</gray>"));
            } else if (result == 2) {
                CrossplayCorePlugin.markPriorityActionBar(player, 1500L);
                plugin.getLogger().warning("NeatSort aborted backpack sort for " + player.getName() + "; contents unchanged.");
                player.sendActionBar(CrossplayCorePlugin.MM.deserialize("<red>Sort aborted; contents unchanged.</red>"));
            }
        } catch (ReflectiveOperationException | RuntimeException ex) {
            plugin.getLogger().warning("Failed to sort backpack for " + player.getName() + ": " + ex.getMessage());
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!hooked || !(event.getPlayer() instanceof Player player)) {
            return;
        }
        Inventory top = event.getView().getTopInventory();
        if (!isRealBackpack(top)) {
            return;
        }
        // Avoid shifting slots while another player is still viewing a shared/team backpack.
        if (top.getViewers().size() > 1) {
            return;
        }
        if (!isAutoSortEnabled(player)) {
            return;
        }
        runSort(player, top);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!hooked || event.getClick() != ClickType.MIDDLE || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        Inventory top = event.getView().getTopInventory();
        if (event.getClickedInventory() != top || !isRealBackpack(top)) {
            return;
        }
        if (!isMiddleClickHotkeyEnabled(player)) {
            return;
        }
        long now = System.currentTimeMillis();
        UUID uuid = player.getUniqueId();
        long prev = lastHotkey.getOrDefault(uuid, 0L);
        if (now - prev < HOTKEY_COOLDOWN_MS) {
            return;
        }
        lastHotkey.put(uuid, now);
        event.setCancelled(true);
        runSort(player, top);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        lastHotkey.remove(event.getPlayer().getUniqueId());
    }
}
