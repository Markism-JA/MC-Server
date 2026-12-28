package com.crossplaysmp.core.pins;

import com.crossplaysmp.core.CrossplayCorePlugin;
import com.crossplaysmp.core.nav.WaypointTpManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Styled 9x6 Java Public Pins GUI (/pingui, /pins) allowing players to browse,
 * GPS-navigate, teleport, create, and delete public map pins.
 * Bedrock players are routed to the native Cumulus form (/bpins).
 */
public final class PublicPinsGuiManager implements CommandExecutor, TabCompleter, Listener {
    private static final int[] CONTENT_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };
    private static final int[] BORDER_BLACK = {
            0, 1, 2, 6, 7, 8,
            9, 17, 18, 26, 27, 35, 36, 44,
            46, 48, 50, 52
    };
    private static final int[] BORDER_ACCENT = {
            3, 4, 5, 47, 51
    };

    private final CrossplayCorePlugin plugin;
    private final PublicPinStore pinStore;
    private final WaypointTpManager wtpManager;
    private final NamespacedKey actionKey;
    private final NamespacedKey pinNameKey;
    private final NamespacedKey pageKey;

    public PublicPinsGuiManager(
            CrossplayCorePlugin plugin,
            PublicPinStore pinStore,
            WaypointTpManager wtpManager
    ) {
        this.plugin = plugin;
        this.pinStore = pinStore;
        this.wtpManager = wtpManager;
        this.actionKey = new NamespacedKey(plugin, "pins_action");
        this.pinNameKey = new NamespacedKey(plugin, "pins_name");
        this.pageKey = new NamespacedKey(plugin, "pins_page");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }
        if (isBedrockPlayer(player)) {
            Bukkit.dispatchCommand(player, "bpins");
            return true;
        }
        openGui(player, 0);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return Collections.emptyList();
    }

    public void openGui(Player player, int requestedPage) {
        List<PublicPinStore.PublicPin> pins = new ArrayList<>(pinStore.getAllPins());
        pins.sort(Comparator.comparing(PublicPinStore.PublicPin::name, String.CASE_INSENSITIVE_ORDER));

        int perPage = CONTENT_SLOTS.length;
        int maxPages = Math.max(1, (pins.size() + perPage - 1) / perPage);
        int page = Math.max(0, Math.min(requestedPage, maxPages - 1));

        String titleText = "<gold><bold>\u2726 Public Pins</bold></gold>"
                + (maxPages > 1 ? " <dark_gray>(" + (page + 1) + "/" + maxPages + ")" : "");
        PinsMenuHolder holder = new PinsMenuHolder(page);
        Inventory inv = Bukkit.createInventory(holder, 54, CrossplayCorePlugin.MM.deserialize(titleText));
        holder.inventory = inv;

        ItemStack blackPane = createFiller(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack accentPane = createFiller(Material.YELLOW_STAINED_GLASS_PANE);
        for (int slot : BORDER_BLACK) {
            inv.setItem(slot, blackPane);
        }
        for (int slot : BORDER_ACCENT) {
            inv.setItem(slot, accentPane);
        }

        // Bottom bar controls
        inv.setItem(45, createControlItem(
                Material.ARROW,
                "<yellow><bold>\u2190 Back</bold></yellow>",
                List.of("<gray>Return to Travel</gray>"),
                "back", null
        ));

        if (page > 0) {
            inv.setItem(47, createControlItem(
                    Material.ARROW,
                    "<aqua><bold>\u2190 Previous Page</bold></aqua>",
                    List.of(
                            "<gray>Page <white>" + (page + 1) + "<dark_gray>/<white>" + maxPages + "</gray>",
                            "",
                            "<yellow>\u25B8 Click for previous page</yellow>"
                    ),
                    "page", page - 1
            ));
        }

        inv.setItem(49, createControlItem(
                Material.BARRIER,
                "<red><bold>Close</bold></red>",
                List.of("<gray>Close this menu.</gray>"),
                "close", null
        ));

        if (page < maxPages - 1) {
            inv.setItem(51, createControlItem(
                    Material.ARROW,
                    "<aqua><bold>Next Page \u2192</bold></aqua>",
                    List.of(
                            "<gray>Page <white>" + (page + 1) + "<dark_gray>/<white>" + maxPages + "</gray>",
                            "",
                            "<yellow>\u25B8 Click for next page</yellow>"
                    ),
                    "page", page + 1
            ));
        }

        boolean isAdmin = player.hasPermission(PublicPinStore.ADMIN_PERM);
        long ownedCount = pins.stream()
                .filter(p -> p.ownerId().equals(player.getUniqueId()))
                .count();
        String limitLine = isAdmin
                ? "<gray>Your Pins: <white>" + ownedCount + "</white> <dark_gray>(Unlimited)</dark_gray></gray>"
                : "<gray>Your Pins: <white>" + ownedCount + "/" + pinStore.getMaxPinsPerPlayer() + "</white></gray>";
        inv.setItem(53, createControlItem(
                Material.EMERALD,
                "<green><bold>+ Create Pin Here</bold></green>",
                List.of(
                        limitLine,
                        "<gray>Share your current location</gray>",
                        "<gray>on the map for everyone.</gray>",
                        "",
                        "<yellow>\u25B8 Click to type /pin <name></yellow>"
                ),
                "create", null
        ));

        if (pins.isEmpty()) {
            ItemStack empty = new ItemStack(Material.LODESTONE);
            ItemMeta meta = empty.getItemMeta();
            if (meta != null) {
                meta.displayName(CrossplayCorePlugin.MM
                        .deserialize("<yellow><bold>No Public Pins Yet</bold></yellow>")
                        .decoration(TextDecoration.ITALIC, false));
                meta.lore(List.of(
                        CrossplayCorePlugin.MM
                                .deserialize("<gray>Create one at your location with</gray>")
                                .decoration(TextDecoration.ITALIC, false),
                        CrossplayCorePlugin.MM
                                .deserialize("<white>/pin <name></white> <gray>or click Create Pin Here.</gray>")
                                .decoration(TextDecoration.ITALIC, false)
                ));
                empty.setItemMeta(meta);
            }
            inv.setItem(22, empty);
            player.openInventory(inv);
            return;
        }

        boolean freeTp = player.hasPermission(WaypointTpManager.FREE_PERM);
        int start = page * perPage;
        for (int i = 0; i < CONTENT_SLOTS.length && (start + i) < pins.size(); i++) {
            PublicPinStore.PublicPin pin = pins.get(start + i);
            boolean owned = pin.ownerId().equals(player.getUniqueId());
            boolean canDelete = owned || isAdmin;

            ItemStack item = new ItemStack(Material.LODESTONE);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                String nameDisplay = "<gold><bold>\u2605 " + CrossplayCorePlugin.escapeMiniMessage(pin.name()) + "</bold></gold>"
                        + (owned ? " <green>(Yours)</green>" : "");
                meta.displayName(CrossplayCorePlugin.MM
                        .deserialize(nameDisplay)
                        .decoration(TextDecoration.ITALIC, false));

                if (owned) {
                    meta.addEnchant(Enchantment.UNBREAKING, 1, true);
                    meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
                }

                List<Component> lore = new ArrayList<>();
                lore.add(CrossplayCorePlugin.MM
                        .deserialize("<gray>Owner: <white>" + CrossplayCorePlugin.escapeMiniMessage(pin.ownerName()) + "</white></gray>")
                        .decoration(TextDecoration.ITALIC, false));
                lore.add(CrossplayCorePlugin.MM
                        .deserialize("<gray>World: <white>" + CrossplayCorePlugin.escapeMiniMessage(PublicPinStore.formatWorldName(pin.worldName())) + "</white></gray>")
                        .decoration(TextDecoration.ITALIC, false));
                lore.add(CrossplayCorePlugin.MM
                        .deserialize("<gray>Coords: <white>" + pin.x() + ", " + pin.y() + ", " + pin.z() + "</white></gray>")
                        .decoration(TextDecoration.ITALIC, false));

                World world = Bukkit.getWorld(pin.worldName());
                if (world != null) {
                    String portalHint = PublicPinStore.linkedPortalHint(world, pin.x(), pin.z());
                    if (!portalHint.isEmpty()) {
                        lore.add(CrossplayCorePlugin.MM
                                .deserialize("<dark_gray>" + CrossplayCorePlugin.escapeMiniMessage(portalHint) + "</dark_gray>")
                                .decoration(TextDecoration.ITALIC, false));
                    }
                }

                String costLine = freeTp
                        ? "<gray>Teleport Cost: <green>FREE [VIP]</green></gray>"
                        : "<gray>Teleport Cost: <yellow>$" + (int) wtpManager.getCost() + "</yellow> <dark_gray>(Free for [VIP])</dark_gray></gray>";
                lore.add(CrossplayCorePlugin.MM.deserialize(costLine).decoration(TextDecoration.ITALIC, false));
                lore.add(Component.empty());
                lore.add(CrossplayCorePlugin.MM
                        .deserialize("<green>\u25B8 Left-Click:</green> <gray>Start 3D GPS (Free)</gray>")
                        .decoration(TextDecoration.ITALIC, false));
                lore.add(CrossplayCorePlugin.MM
                        .deserialize("<aqua>\u25B8 Right-Click:</aqua> <gray>Teleport here</gray>")
                        .decoration(TextDecoration.ITALIC, false));
                if (canDelete) {
                    lore.add(CrossplayCorePlugin.MM
                            .deserialize("<red>\u25B8 Shift-Right-Click:</red> <gray>Delete pin</gray>")
                            .decoration(TextDecoration.ITALIC, false));
                }

                meta.lore(lore);
                meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, "pin");
                meta.getPersistentDataContainer().set(pinNameKey, PersistentDataType.STRING, pin.name());
                item.setItemMeta(meta);
            }
            inv.setItem(CONTENT_SLOTS[i], item);
        }

        player.openInventory(inv);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof PinsMenuHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) {
            return;
        }
        ItemMeta meta = clicked.getItemMeta();
        String action = meta.getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
        if (action == null) {
            return;
        }

        switch (action) {
            case "back" -> {
                player.closeInventory();
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        Bukkit.dispatchCommand(player, "travel");
                    }
                });
            }
            case "close" -> player.closeInventory();
            case "page" -> {
                Integer targetPage = meta.getPersistentDataContainer().get(pageKey, PersistentDataType.INTEGER);
                if (targetPage != null) {
                    openGui(player, targetPage);
                }
            }
            case "create" -> {
                player.closeInventory();
                player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                        "<gold><bold>Public Pins</bold></gold> <dark_gray>\u2022</dark_gray> "
                                + "<click:suggest_command:'/pin '>"
                                + "<hover:show_text:'<gray>Click to pre-fill /pin in chat</gray>'>"
                                + "<green><underlined>[Click here to create a pin: /pin <name>]</underlined></green>"
                                + "</hover></click>"
                ));
            }
            case "pin" -> {
                String pinName = meta.getPersistentDataContainer().get(pinNameKey, PersistentDataType.STRING);
                if (pinName == null || pinName.isEmpty()) {
                    return;
                }
                if (event.isShiftClick() && event.isRightClick()) {
                    PublicPinStore.PublicPin existing = pinStore.getPin(pinName);
                    if (existing == null) {
                        openGui(player, holder.page);
                        return;
                    }
                    boolean canDelete = existing.ownerId().equals(player.getUniqueId())
                            || player.hasPermission(PublicPinStore.ADMIN_PERM);
                    if (canDelete) {
                        player.performCommand("unpin " + pinName);
                        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            if (player.isOnline()) {
                                openGui(player, holder.page);
                            }
                        }, 2L);
                    }
                } else if (event.isRightClick()) {
                    player.closeInventory();
                    wtpManager.startTeleport(player, pinName, "pin");
                } else {
                    player.closeInventory();
                    player.performCommand("nav " + pinName);
                }
            }
            default -> {
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof PinsMenuHolder) {
            event.setCancelled(true);
        }
    }

    private ItemStack createControlItem(
            Material mat,
            String displayName,
            List<String> loreLines,
            String action,
            Integer targetPage
    ) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(CrossplayCorePlugin.MM
                    .deserialize(displayName)
                    .decoration(TextDecoration.ITALIC, false));
            if (loreLines != null && !loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String line : loreLines) {
                    lore.add(line.isEmpty()
                            ? Component.empty()
                            : CrossplayCorePlugin.MM.deserialize(line).decoration(TextDecoration.ITALIC, false));
                }
                meta.lore(lore);
            }
            meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
            if (targetPage != null) {
                meta.getPersistentDataContainer().set(pageKey, PersistentDataType.INTEGER, targetPage);
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private static ItemStack createFiller(Material mat) {
        ItemStack pane = new ItemStack(mat);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(" "));
            pane.setItemMeta(meta);
        }
        return pane;
    }

    private static boolean isBedrockPlayer(Player player) {
        try {
            FloodgateApi api = FloodgateApi.getInstance();
            if (api != null && api.isFloodgatePlayer(player.getUniqueId())) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        return player.getName().startsWith(".");
    }

    private static final class PinsMenuHolder implements InventoryHolder {
        Inventory inventory;
        final int page;

        PinsMenuHolder(int page) {
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
