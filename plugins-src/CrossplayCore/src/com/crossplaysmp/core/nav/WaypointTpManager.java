package com.crossplaysmp.core.nav;

import com.crossplaysmp.core.CrossplayCoreConfig;
import com.crossplaysmp.core.CrossplayCorePlugin;
import com.crossplaysmp.core.pins.PublicPinStore;

import me.jWaypoints.JWaypoints;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class WaypointTpManager implements CommandExecutor, TabCompleter, Listener {
    public static final String FREE_PERM = "essentials.nocommandcost.wtp";
    public static final String BYPASS_TIMER_PERM = "essentials.teleport.timer.bypass";
    public static final String BYPASS_COOLDOWN_PERM = "essentials.teleport.cooldown.bypass";
    public static final String BYPASS_COOLDOWN_ALT_PERM = "crossplaycore.wtp.bypasscooldown";

    private static final double MOVE_THRESHOLD_SQ = 0.35 * 0.35;
    private static final Set<String> OTHER_TP_COMMANDS = Set.of(
            "/spawn", "/home", "/back", "/tpa", "/tpaccept", "/tpyes", "/trapped"
    );

    private final CrossplayCorePlugin plugin;
    private final JWaypoints jwp;
    private final Economy economy;
    private final PublicPinStore pinStore;
    private final double cost;
    private final int warmupSeconds;
    private final int cooldownSeconds;
    private final NamespacedKey wtpKey;
    private final NamespacedKey wtpKindKey;
    private final NamespacedKey wtpPageKey;

    private final Map<UUID, PendingTp> activeWarmups = new ConcurrentHashMap<>();
    private final Map<UUID, Long> cooldownUntil = new ConcurrentHashMap<>();
    private final Set<UUID> executingOwnTeleport = ConcurrentHashMap.newKeySet();

    public WaypointTpManager(
            CrossplayCorePlugin plugin,
            CrossplayCoreConfig config,
            JWaypoints jwp,
            Economy economy,
            PublicPinStore pinStore
    ) {
        this.plugin = plugin;
        this.jwp = jwp;
        this.economy = economy;
        this.pinStore = pinStore;
        this.cost = config.getWtpCost();
        this.warmupSeconds = config.getWtpWarmupSeconds();
        this.cooldownSeconds = config.getWtpCooldownSeconds();
        this.wtpKey = new NamespacedKey(plugin, "wtp_name");
        this.wtpKindKey = new NamespacedKey(plugin, "wtp_kind");
        this.wtpPageKey = new NamespacedKey(plugin, "wtp_page");
    }

    public double getCost() {
        return cost;
    }

    private boolean isFree(Player player) {
        return player.hasPermission(FREE_PERM);
    }

    private boolean bypassesCooldown(Player player) {
        return player.hasPermission(BYPASS_COOLDOWN_PERM) || player.hasPermission(BYPASS_COOLDOWN_ALT_PERM);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }
        if (args.length == 0) {
            openGui(player);
            return true;
        }
        startTeleport(player, args[0]);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player player) || args.length != 1) {
            return Collections.emptyList();
        }
        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> matches = new ArrayList<>();
        Set<String> wpLower = new HashSet<>();
        Map<String, Location> wps = jwp.getWaypointManager().getPlayerWaypoints(player);
        if (wps != null) {
            for (String name : wps.keySet()) {
                wpLower.add(name.toLowerCase(Locale.ROOT));
                if (name.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    matches.add(name);
                }
            }
        }
        for (PublicPinStore.PublicPin pin : pinStore.getAllPins()) {
            String pName = pin.name();
            if (pName.toLowerCase(Locale.ROOT).startsWith(prefix) && !wpLower.contains(pName.toLowerCase(Locale.ROOT))) {
                matches.add(pName);
            }
            if (wpLower.contains(pName.toLowerCase(Locale.ROOT))) {
                String qualified = "pin:" + pName;
                if (qualified.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    matches.add(qualified);
                }
            }
        }
        matches.sort(String.CASE_INSENSITIVE_ORDER);
        return matches;
    }

    public void openGui(Player player) {
        openGui(player, 0);
    }

    public void openGui(Player player, int requestedPage) {
        Map<String, Location> wps = jwp.getWaypointManager().getPlayerWaypoints(player);
        List<String> wpNames = new ArrayList<>();
        if (wps != null) {
            wpNames.addAll(wps.keySet());
            wpNames.sort(String.CASE_INSENSITIVE_ORDER);
        }

        List<PublicPinStore.PublicPin> pins = new ArrayList<>(pinStore.getAllPins());
        pins.sort(Comparator.comparing(PublicPinStore.PublicPin::name, String.CASE_INSENSITIVE_ORDER));

        final int perSection = 14; // 2 rows of 7 slots each
        int wpPages = Math.max(1, (wpNames.size() + perSection - 1) / perSection);
        int pinPages = Math.max(1, (pins.size() + perSection - 1) / perSection);
        int maxPages = Math.max(wpPages, pinPages);
        int page = Math.max(0, Math.min(requestedPage, maxPages - 1));

        boolean bedrock = isBedrockPlayer(player);
        String pageSuffix = maxPages > 1 ? " <dark_gray>(" + (page + 1) + "/" + maxPages + ")" : "";
        Component title = bedrock
                ? Component.text(maxPages > 1
                        ? "Teleport (" + (page + 1) + "/" + maxPages + ")"
                        : "Teleport")
                : CrossplayCorePlugin.MM.deserialize("<dark_aqua><bold>\u2726 Teleport</bold></dark_aqua>" + pageSuffix);

        WtpMenuHolder holder = new WtpMenuHolder(page);
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.inventory = inv;

        // Distinct Astral Portal Frame (blue top/bottom rails, cyan side pillars, open interior)
        ItemStack blueRail = createFiller(Material.BLUE_STAINED_GLASS_PANE);
        ItemStack cyanPillar = createFiller(Material.CYAN_STAINED_GLASS_PANE);
        int[] blueSlots = {0, 1, 2, 3, 4, 5, 6, 7, 8, 46, 47, 48, 50, 51, 52, 53};
        int[] cyanSlots = {9, 17, 18, 26, 27, 35, 36, 44};
        for (int s : blueSlots) inv.setItem(s, blueRail);
        for (int s : cyanSlots) inv.setItem(s, cyanPillar);

        int[] wpSlots = {
                10, 11, 12, 13, 14, 15, 16,
                19, 20, 21, 22, 23, 24, 25
        };
        int[] pinSlots = {
                28, 29, 30, 31, 32, 33, 34,
                37, 38, 39, 40, 41, 42, 43
        };

        // Native Back (bottom-left slot 45) & Close (center slot 49) buttons
        ItemStack back = new ItemStack(Material.ARROW);
        ItemMeta backMeta = back.getItemMeta();
        if (backMeta != null) {
            backMeta.displayName(CrossplayCorePlugin.MM
                    .deserialize(bedrock ? "<yellow><bold>< Back</bold></yellow>" : "<yellow><bold>\u2190 Back</bold></yellow>")
                    .decoration(TextDecoration.ITALIC, false));
            backMeta.lore(List.of(CrossplayCorePlugin.MM
                    .deserialize("<gray>Return to Travel</gray>")
                    .decoration(TextDecoration.ITALIC, false)));
            backMeta.getPersistentDataContainer().set(wtpKindKey, PersistentDataType.STRING, "back");
            back.setItemMeta(backMeta);
        }
        inv.setItem(45, back);

        if (!bedrock) {
            ItemStack close = new ItemStack(Material.BARRIER);
            ItemMeta closeMeta = close.getItemMeta();
            if (closeMeta != null) {
                closeMeta.displayName(CrossplayCorePlugin.MM
                        .deserialize("<red><bold>Close</bold></red>")
                        .decoration(TextDecoration.ITALIC, false));
                closeMeta.lore(List.of(CrossplayCorePlugin.MM
                        .deserialize("<gray>Close this menu.</gray>")
                        .decoration(TextDecoration.ITALIC, false)));
                closeMeta.getPersistentDataContainer().set(wtpKindKey, PersistentDataType.STRING, "close");
                close.setItemMeta(closeMeta);
            }
            inv.setItem(49, close);
        } else {
            inv.setItem(49, blueRail);
        }

        // Conditional Pagination (only shown when out of slots and more than 1 page exists)
        if (maxPages > 1) {
            if (page > 0) {
                inv.setItem(47, createPageButton(bedrock, false, page - 1, page + 1, maxPages));
            }
            if (page < maxPages - 1) {
                inv.setItem(51, createPageButton(bedrock, true, page + 1, page + 1, maxPages));
            }
        }

        if (wpNames.isEmpty() && pins.isEmpty()) {
            ItemStack empty = new ItemStack(Material.COMPASS);
            ItemMeta emptyMeta = empty.getItemMeta();
            if (emptyMeta != null) {
                emptyMeta.displayName(CrossplayCorePlugin.MM
                        .deserialize("<yellow><bold>No Waypoints Yet</bold></yellow>")
                        .decoration(TextDecoration.ITALIC, false));
                emptyMeta.lore(List.of(
                        CrossplayCorePlugin.MM.deserialize("<gray>Save one with <white>/wp set <name></white></gray>").decoration(TextDecoration.ITALIC, false),
                        CrossplayCorePlugin.MM.deserialize("<gray>or add a public pin with <white>/pin <name></white>.</gray>").decoration(TextDecoration.ITALIC, false)
                ));
                empty.setItemMeta(emptyMeta);
            }
            inv.setItem(22, empty);
            player.openInventory(inv);
            return;
        }

        boolean free = isFree(player);
        int wpStart = page * perSection;
        for (int i = 0; i < wpSlots.length && (wpStart + i) < wpNames.size(); i++) {
            String name = wpNames.get(wpStart + i);
            Location loc = wps.get(name);
            if (loc == null || loc.getWorld() == null) {
                continue;
            }
            Material mat = jwp.getWaypointManager().getWaypointIcon(player, name);
            if (mat == null || !mat.isItem() || mat == Material.AIR) {
                mat = Material.COMPASS;
            }

            ItemStack item = new ItemStack(mat);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.displayName(CrossplayCorePlugin.MM
                        .deserialize("<aqua><bold>" + CrossplayCorePlugin.escapeMiniMessage(name) + "</bold></aqua>")
                        .decoration(TextDecoration.ITALIC, false));

                List<Component> lore = new ArrayList<>();
                lore.add(CrossplayCorePlugin.MM
                        .deserialize("<gray>Personal Waypoint</gray>")
                        .decoration(TextDecoration.ITALIC, false));
                lore.add(CrossplayCorePlugin.MM
                        .deserialize("<gray>World: <white>" + formatWorld(loc.getWorld()))
                        .decoration(TextDecoration.ITALIC, false));
                lore.add(CrossplayCorePlugin.MM
                        .deserialize("<gray>Coords: <white>" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ())
                        .decoration(TextDecoration.ITALIC, false));
                if (free) {
                    lore.add(CrossplayCorePlugin.MM
                            .deserialize("<gray>Cost: <green>FREE [VIP]")
                            .decoration(TextDecoration.ITALIC, false));
                } else {
                    lore.add(CrossplayCorePlugin.MM
                            .deserialize("<gray>Cost: <yellow>$" + (int) cost + " <dark_gray>(Free for [VIP])")
                            .decoration(TextDecoration.ITALIC, false));
                }
                lore.add(Component.empty());
                lore.add(CrossplayCorePlugin.MM
                        .deserialize(bedrock ? "<yellow>> Click to teleport" : "<yellow>\u25B8 Click to teleport")
                        .decoration(TextDecoration.ITALIC, false));

                meta.lore(lore);
                meta.getPersistentDataContainer().set(wtpKey, PersistentDataType.STRING, name);
                meta.getPersistentDataContainer().set(wtpKindKey, PersistentDataType.STRING, "wp");
                item.setItemMeta(meta);
            }
            inv.setItem(wpSlots[i], item);
        }

        int pinStart = page * perSection;
        for (int i = 0; i < pinSlots.length && (pinStart + i) < pins.size(); i++) {
            PublicPinStore.PublicPin pin = pins.get(pinStart + i);
            ItemStack item = new ItemStack(Material.LODESTONE);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.displayName(CrossplayCorePlugin.MM
                        .deserialize((bedrock ? "<gold><bold>* " : "<gold><bold>\u2605 ") + CrossplayCorePlugin.escapeMiniMessage(pin.name()) + "</bold></gold>")
                        .decoration(TextDecoration.ITALIC, false));

                List<Component> lore = new ArrayList<>();
                lore.add(CrossplayCorePlugin.MM
                        .deserialize("<gray>Public Pin by <white>" + CrossplayCorePlugin.escapeMiniMessage(pin.ownerName()))
                        .decoration(TextDecoration.ITALIC, false));
                lore.add(CrossplayCorePlugin.MM
                        .deserialize("<gray>World: <white>" + PublicPinStore.formatWorldName(pin.worldName()))
                        .decoration(TextDecoration.ITALIC, false));
                lore.add(CrossplayCorePlugin.MM
                        .deserialize("<gray>Coords: <white>" + pin.x() + ", " + pin.y() + ", " + pin.z())
                        .decoration(TextDecoration.ITALIC, false));
                if (free) {
                    lore.add(CrossplayCorePlugin.MM
                            .deserialize("<gray>Cost: <green>FREE [VIP]")
                            .decoration(TextDecoration.ITALIC, false));
                } else {
                    lore.add(CrossplayCorePlugin.MM
                            .deserialize("<gray>Cost: <yellow>$" + (int) cost + " <dark_gray>(Free for [VIP])")
                            .decoration(TextDecoration.ITALIC, false));
                }
                lore.add(Component.empty());
                lore.add(CrossplayCorePlugin.MM
                        .deserialize(bedrock ? "<yellow>> Click to teleport" : "<yellow>\u25B8 Click to teleport")
                        .decoration(TextDecoration.ITALIC, false));

                meta.lore(lore);
                meta.getPersistentDataContainer().set(wtpKey, PersistentDataType.STRING, pin.name());
                meta.getPersistentDataContainer().set(wtpKindKey, PersistentDataType.STRING, "pin");
                item.setItemMeta(meta);
            }
            inv.setItem(pinSlots[i], item);
        }

        player.openInventory(inv);
    }

    private ItemStack createPageButton(boolean bedrock, boolean next, int targetPage, int currentPage, int maxPages) {
        ItemStack item = new ItemStack(Material.ARROW);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            String label = next
                    ? (bedrock ? "<aqua><bold>Next Page ></bold></aqua>" : "<aqua><bold>Next Page \u2192</bold></aqua>")
                    : (bedrock ? "<aqua><bold>< Previous Page</bold></aqua>" : "<aqua><bold>\u2190 Previous Page</bold></aqua>");
            meta.displayName(CrossplayCorePlugin.MM.deserialize(label).decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(
                    CrossplayCorePlugin.MM.deserialize("<gray>Page <white>" + currentPage + "<dark_gray>/<white>" + maxPages).decoration(TextDecoration.ITALIC, false),
                    Component.empty(),
                    CrossplayCorePlugin.MM.deserialize(bedrock
                            ? (next ? "<yellow>> Click for next page" : "<yellow>> Click for previous page")
                            : (next ? "<yellow>\u25B8 Click for next page" : "<yellow>\u25B8 Click for previous page"))
                            .decoration(TextDecoration.ITALIC, false)
            ));
            meta.getPersistentDataContainer().set(wtpKindKey, PersistentDataType.STRING, "page");
            meta.getPersistentDataContainer().set(wtpPageKey, PersistentDataType.INTEGER, targetPage);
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
            org.geysermc.floodgate.api.FloodgateApi api = org.geysermc.floodgate.api.FloodgateApi.getInstance();
            if (api != null && api.isFloodgatePlayer(player.getUniqueId())) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        return player.getName().startsWith(".");
    }

    public void startTeleport(Player player, String inputName) {
        startTeleport(player, inputName, null);
    }

    public void startTeleport(Player player, String inputName, String forcedKind) {
        String kind = forcedKind;
        String lookupName = inputName;
        if (kind == null && inputName.toLowerCase(Locale.ROOT).startsWith("pin:")) {
            kind = "pin";
            lookupName = inputName.substring(4);
        }

        String matchedName = null;
        Location targetLoc = null;
        if (kind == null || kind.equals("wp")) {
            Map<String, Location> wps = jwp.getWaypointManager().getPlayerWaypoints(player);
            if (wps != null) {
                if (wps.containsKey(lookupName)) {
                    matchedName = lookupName;
                    targetLoc = wps.get(lookupName);
                } else {
                    for (Map.Entry<String, Location> entry : wps.entrySet()) {
                        if (entry.getKey().equalsIgnoreCase(lookupName)) {
                            matchedName = entry.getKey();
                            targetLoc = entry.getValue();
                            break;
                        }
                    }
                }
            }
        }

        if ((matchedName == null || targetLoc == null || targetLoc.getWorld() == null)
                && (kind == null || kind.equals("pin"))) {
            PublicPinStore.PublicPin pin = pinStore.getPin(lookupName);
            if (pin != null) {
                Location pinLoc = pin.toLocation();
                if (pinLoc == null || pinLoc.getWorld() == null) {
                    player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                            "<red>The world for pin '<white>" + CrossplayCorePlugin.escapeMiniMessage(pin.name())
                                    + "</white>' is not loaded."
                    ));
                    return;
                }
                matchedName = pin.name();
                targetLoc = pinLoc;
            }
        }

        if (matchedName == null || targetLoc == null || targetLoc.getWorld() == null) {
            player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                    "<red>Waypoint or public pin '<white>" + CrossplayCorePlugin.escapeMiniMessage(inputName)
                            + "</white>' not found. Run <white>/wtp</white>, <white>/wp list</white>, or <white>/pin list</white>."
            ));
            return;
        }

        if (!bypassesCooldown(player)) {
            long until = cooldownUntil.getOrDefault(player.getUniqueId(), 0L);
            long remainingMs = until - System.currentTimeMillis();
            if (remainingMs > 0) {
                long secs = (remainingMs + 999L) / 1000L;
                player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                        "<white>Wait <#E8D72D>" + secs + "s</#E8D72D> before using <white>/wtp</white> again."
                ));
                return;
            }
        }

        if (!isFree(player) && !economy.has(player, cost)) {
            player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                    "<red>You need <yellow>$" + (int) cost + "</yellow> to teleport to a waypoint! <gray>(Free for <green>[VIP]</green>)"
            ));
            return;
        }

        cancelWarmup(player.getUniqueId(), null, false);

        if (player.hasPermission(BYPASS_TIMER_PERM)) {
            executeTeleport(player, matchedName, targetLoc);
            return;
        }

        final UUID uuid = player.getUniqueId();
        final String wpName = matchedName;
        final Location wpLoc = targetLoc.clone();
        final Location startLoc = player.getLocation().clone();

        PendingTp pending = new PendingTp(startLoc);
        BukkitTask task = new BukkitRunnable() {
            int remaining = warmupSeconds;

            @Override
            public void run() {
                if (!player.isOnline()) {
                    cancelWarmup(uuid, null, false);
                    return;
                }
                if (hasMoved(startLoc, player.getLocation())) {
                    cancelWarmup(uuid, "Teleport cancelled because you moved.", true);
                    return;
                }
                if (remaining <= 0) {
                    PendingTp removed = activeWarmups.remove(uuid);
                    if (removed != null) {
                        removed.task.cancel();
                    }
                    executeTeleport(player, wpName, wpLoc);
                    return;
                }
                CrossplayCorePlugin.sendCountdownTick(player, wpName, remaining);
                remaining--;
            }
        }.runTaskTimer(plugin, 0L, 20L);

        pending.task = task;
        activeWarmups.put(uuid, pending);
    }

    private void executeTeleport(Player player, String wpName, Location rawLoc) {
        if (!player.isOnline() || rawLoc.getWorld() == null) {
            return;
        }
        boolean free = isFree(player);
        if (!free && !economy.has(player, cost)) {
            CrossplayCorePlugin.sendCancelled(player, "Teleport cancelled: you need $" + (int) cost + "!");
            player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                    "<red>Teleport cancelled: you need <yellow>$" + (int) cost + "</yellow>!"
            ));
            return;
        }

        Location cur = player.getLocation();
        Location dest = new Location(
                rawLoc.getWorld(),
                rawLoc.getBlockX() + 0.5,
                rawLoc.getY(),
                rawLoc.getBlockZ() + 0.5,
                cur.getYaw(),
                cur.getPitch()
        );

        UUID uuid = player.getUniqueId();
        executingOwnTeleport.add(uuid);
        player.teleportAsync(dest, PlayerTeleportEvent.TeleportCause.COMMAND).thenAccept(success ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    executingOwnTeleport.remove(uuid);
                    if (!player.isOnline()) {
                        return;
                    }
                    if (!Boolean.TRUE.equals(success)) {
                        CrossplayCorePlugin.sendCancelled(player, "Teleport failed.");
                        player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                                "<red>Teleport failed. No money was charged."
                        ));
                        return;
                    }

                    if (!isFree(player)) {
                        EconomyResponse resp = economy.withdrawPlayer(player, cost);
                        if (resp.transactionSuccess()) {
                            player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                                    "<gray>Paid <yellow>$" + (int) cost + "</yellow> to teleport to <aqua>"
                                            + CrossplayCorePlugin.escapeMiniMessage(wpName)
                                            + "</aqua>. <dark_gray>(Free for <green>[VIP]</green>)"
                            ));
                        } else {
                            player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                                    "<gray>Teleported to <aqua>" + CrossplayCorePlugin.escapeMiniMessage(wpName) + "</aqua>!"
                            ));
                        }
                    } else {
                        player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                                "<gray>Teleported to <aqua>" + CrossplayCorePlugin.escapeMiniMessage(wpName) + "</aqua>!"
                        ));
                    }

                    if (!bypassesCooldown(player)) {
                        cooldownUntil.put(uuid, System.currentTimeMillis() + cooldownSeconds * 1000L);
                    }
                    CrossplayCorePlugin.sendComplete(player);
                })
        );
    }

    private void cancelWarmup(UUID uuid, String message, boolean notifyPlayer) {
        PendingTp pending = activeWarmups.remove(uuid);
        if (pending == null) {
            return;
        }
        if (pending.task != null) {
            pending.task.cancel();
        }
        if (notifyPlayer) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) {
                CrossplayCorePlugin.sendCancelled(player, message);
                if (message != null && !message.isEmpty()) {
                    player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                            "<#FF6B6B>" + CrossplayCorePlugin.escapeMiniMessage(message) + "</#FF6B6B>"
                    ));
                }
            }
        }
    }

    private static boolean hasMoved(Location start, Location current) {
        if (start.getWorld() == null || !start.getWorld().equals(current.getWorld())) {
            return true;
        }
        double dx = start.getX() - current.getX();
        double dy = start.getY() - current.getY();
        double dz = start.getZ() - current.getZ();
        return (dx * dx + dy * dy + dz * dz) > MOVE_THRESHOLD_SQ;
    }

    private static String formatWorld(World world) {
        return switch (world.getEnvironment()) {
            case NORMAL -> "Overworld";
            case NETHER -> "The Nether";
            case THE_END -> "The End";
            default -> world.getName();
        };
    }

    public void shutdown() {
        for (UUID uuid : new ArrayList<>(activeWarmups.keySet())) {
            cancelWarmup(uuid, null, false);
        }
        executingOwnTeleport.clear();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof WtpMenuHolder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) {
            return;
        }
        String kind = clicked.getItemMeta().getPersistentDataContainer().get(wtpKindKey, PersistentDataType.STRING);
        if ("back".equals(kind)) {
            player.closeInventory();
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    Bukkit.dispatchCommand(player, "travel");
                }
            });
            return;
        }
        if ("close".equals(kind)) {
            player.closeInventory();
            return;
        }
        if ("page".equals(kind)) {
            Integer targetPage = clicked.getItemMeta().getPersistentDataContainer().get(wtpPageKey, PersistentDataType.INTEGER);
            if (targetPage != null) {
                openGui(player, targetPage);
            }
            return;
        }
        String name = clicked.getItemMeta().getPersistentDataContainer().get(wtpKey, PersistentDataType.STRING);
        if (name == null || name.isEmpty()) {
            return;
        }
        player.closeInventory();
        startTeleport(player, name, kind);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof WtpMenuHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        PendingTp pending = activeWarmups.get(uuid);
        if (pending == null || event.getTo() == null) {
            return;
        }
        if (hasMoved(pending.startLocation, event.getTo())) {
            cancelWarmup(uuid, "Teleport cancelled because you moved.", true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (event.getFinalDamage() <= 0) {
            return;
        }
        if (activeWarmups.containsKey(player.getUniqueId())) {
            cancelWarmup(player.getUniqueId(), "Teleport cancelled because you took damage.", true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        cancelWarmup(uuid, null, false);
        long now = System.currentTimeMillis();
        // Only evict expired cooldowns so players cannot relog to bypass an active cooldown.
        cooldownUntil.computeIfPresent(uuid, (k, until) -> until <= now ? null : until);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        cancelWarmup(event.getEntity().getUniqueId(), null, false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        if (!executingOwnTeleport.contains(uuid) && activeWarmups.containsKey(uuid)) {
            cancelWarmup(uuid, null, false);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        if (!activeWarmups.containsKey(uuid)) {
            return;
        }
        String msg = event.getMessage();
        int space = msg.indexOf(' ');
        String main = (space >= 0 ? msg.substring(0, space) : msg).toLowerCase(Locale.ROOT);
        if (OTHER_TP_COMMANDS.contains(main)) {
            cancelWarmup(uuid, null, false);
        }
    }

    private static final class WtpMenuHolder implements InventoryHolder {
        Inventory inventory;
        final int page;

        WtpMenuHolder(int page) {
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class PendingTp {
        final Location startLocation;
        BukkitTask task;

        PendingTp(Location startLocation) {
            this.startLocation = startLocation;
        }
    }
}
