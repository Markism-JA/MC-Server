package com.crossplaysmp.nav;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListener;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemModel;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.resources.ResourceLocation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerOpenWindow;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetSlot;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowItems;
import org.bukkit.block.BlockState;
import org.bukkit.block.DoubleChest;
import org.bukkit.entity.Entity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rewrites decorative stained glass panes inside virtual chest/menu GUIs into
 * flat 2D Bedrock custom items for Floodgate players via Geyser custom mappings
 * (data/plugins/Geyser-Spigot/custom_mappings/flat_glass_panes.json) while
 * leaving Java players and real survival glass panes completely untouched.
 */
public final class BedrockFlatPaneListener implements Listener, PacketListener {
    private static final Map<String, ItemModel> FLAT_PANE_MODELS;

    static {
        String[] panes = {
                "glass_pane",
                "white_stained_glass_pane",
                "orange_stained_glass_pane",
                "magenta_stained_glass_pane",
                "light_blue_stained_glass_pane",
                "yellow_stained_glass_pane",
                "lime_stained_glass_pane",
                "pink_stained_glass_pane",
                "gray_stained_glass_pane",
                "light_gray_stained_glass_pane",
                "cyan_stained_glass_pane",
                "purple_stained_glass_pane",
                "blue_stained_glass_pane",
                "brown_stained_glass_pane",
                "green_stained_glass_pane",
                "red_stained_glass_pane",
                "black_stained_glass_pane"
        };
        Map<String, ItemModel> map = new HashMap<>(panes.length);
        for (String pane : panes) {
            map.put(pane, new ItemModel(new ResourceLocation("crossplay", "flat_" + pane)));
        }
        FLAT_PANE_MODELS = Map.copyOf(map);
    }

    private final ConcurrentHashMap<UUID, Boolean> virtualGuiOpen = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Integer> virtualGuiTopSize = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Integer> windowTopSlots = new ConcurrentHashMap<>();

    private PacketListenerCommon listenerHandle;

    public void register() {
        if (listenerHandle == null) {
            listenerHandle = PacketEvents.getAPI().getEventManager()
                    .registerListener(this, PacketListenerPriority.NORMAL);
        }
    }

    public void shutdown() {
        if (listenerHandle != null) {
            PacketEvents.getAPI().getEventManager().unregisterListener(listenerHandle);
            listenerHandle = null;
        }
        virtualGuiOpen.clear();
        virtualGuiTopSize.clear();
        windowTopSlots.clear();
    }

    private static boolean isBedrockPlayer(UUID uuid) {
        FloodgateApi api = FloodgateApi.getInstance();
        return api != null && api.isFloodgatePlayer(uuid);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryOpen(InventoryOpenEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        if (!isBedrockPlayer(uuid)) {
            return;
        }
        Inventory top = event.getView().getTopInventory();
        InventoryType type = top.getType();
        boolean supportedType = type == InventoryType.CHEST
                || type == InventoryType.HOPPER
                || type == InventoryType.DISPENSER
                || type == InventoryType.DROPPER;

        boolean isVirtualGui = false;
        if (supportedType) {
            InventoryHolder holder = top.getHolder();
            if (holder == null) {
                isVirtualGui = true;
            } else if (!(holder instanceof BlockState)
                    && !(holder instanceof DoubleChest)
                    && !(holder instanceof Entity)
                    && !holder.getClass().getName().toLowerCase(Locale.ROOT).contains("backpack")) {
                isVirtualGui = true;
            }
        }

        virtualGuiOpen.put(uuid, isVirtualGui);
        virtualGuiTopSize.put(uuid, top.getSize());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(InventoryCloseEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        virtualGuiOpen.remove(uuid);
        virtualGuiTopSize.remove(uuid);
        windowTopSlots.remove(uuid);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        virtualGuiOpen.remove(uuid);
        virtualGuiTopSize.remove(uuid);
        windowTopSlots.remove(uuid);
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.isCancelled() || event.getUser() == null) {
            return;
        }
        UUID uuid = event.getUser().getUUID();
        if (uuid == null || !isBedrockPlayer(uuid)) {
            return;
        }

        if (event.getPacketType() == PacketType.Play.Server.OPEN_WINDOW) {
            WrapperPlayServerOpenWindow wrapper = new WrapperPlayServerOpenWindow(event);
            int topSlots = topSlotsForMenuType(wrapper.getType());
            if (topSlots > 0) {
                windowTopSlots.put(uuid, topSlots);
            }
        } else if (event.getPacketType() == PacketType.Play.Server.CLOSE_WINDOW) {
            windowTopSlots.remove(uuid);
        } else if (event.getPacketType() == PacketType.Play.Server.WINDOW_ITEMS) {
            if (!virtualGuiOpen.getOrDefault(uuid, false)) {
                return;
            }
            WrapperPlayServerWindowItems wrapper = new WrapperPlayServerWindowItems(event);
            if (wrapper.getWindowId() <= 0) {
                return;
            }
            List<ItemStack> items = wrapper.getItems();
            int topSlots = Math.max(0, items.size() - 36);
            windowTopSlots.put(uuid, topSlots);

            boolean changed = false;
            int limit = Math.min(topSlots, items.size());
            for (int i = 0; i < limit; i++) {
                if (tryFlatten(items.get(i))) {
                    changed = true;
                }
            }
            if (changed) {
                event.markForReEncode(true);
            }
        } else if (event.getPacketType() == PacketType.Play.Server.SET_SLOT) {
            if (!virtualGuiOpen.getOrDefault(uuid, false)) {
                return;
            }
            WrapperPlayServerSetSlot wrapper = new WrapperPlayServerSetSlot(event);
            if (wrapper.getWindowId() <= 0) {
                return;
            }
            int topSlots = windowTopSlots.getOrDefault(uuid, virtualGuiTopSize.getOrDefault(uuid, 0));
            if (wrapper.getSlot() < 0 || wrapper.getSlot() >= topSlots) {
                return;
            }
            if (tryFlatten(wrapper.getItem())) {
                event.markForReEncode(true);
            }
        }
    }

    private static int topSlotsForMenuType(int menuType) {
        if (menuType >= 0 && menuType <= 5) {
            return (menuType + 1) * 9; // generic_9x1 .. generic_9x6
        }
        if (menuType == 6) {
            return 9; // generic_3x3 (dispenser / dropper)
        }
        if (menuType == 15) {
            return 5; // hopper
        }
        return -1;
    }

    private static boolean tryFlatten(ItemStack item) {
        if (item == null || item.isEmpty() || item.getType() == null) {
            return false;
        }
        ResourceLocation name = item.getType().getName();
        if (name == null || !"minecraft".equals(name.getNamespace())) {
            return false;
        }
        ItemModel flatModel = FLAT_PANE_MODELS.get(name.getKey());
        if (flatModel == null) {
            return false;
        }
        if (item.hasComponent(ComponentTypes.ITEM_MODEL)) {
            return false;
        }
        // Only flatten GUI decor/button panes so normal survival panes dropped
        // into SellBox / AxTrade / Tinkerer keep their vanilla appearance.
        boolean isGuiDecor = item.hasComponent(ComponentTypes.CUSTOM_NAME)
                || item.hasComponent(ComponentTypes.ITEM_NAME)
                || item.hasComponent(ComponentTypes.LORE)
                || item.hasComponent(ComponentTypes.HIDE_TOOLTIP)
                || item.hasComponent(ComponentTypes.TOOLTIP_DISPLAY)
                || item.hasComponent(ComponentTypes.CUSTOM_DATA);
        if (!isGuiDecor) {
            return false;
        }
        item.setComponent(ComponentTypes.ITEM_MODEL, flatModel);
        return true;
    }
}
