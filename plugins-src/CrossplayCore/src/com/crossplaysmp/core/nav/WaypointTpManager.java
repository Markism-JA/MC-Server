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
    }

    private boolean isFree(Player player) {
        return cost <= 0.0 || player.hasPermission(FREE_PERM);
    }

    private boolean bypassesCooldown(Player player) {
        return cooldownSeconds <= 0
                || player.hasPermission(BYPASS_COOLDOWN_PERM)
                || player.hasPermission(BYPASS_COOLDOWN_ALT_PERM);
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
        Map<String, Location> wps = jwp.getWaypointManager().getPlayerWaypoints(player);
        List<String> wpNames = new ArrayList<>();
        if (wps != null) {
            wpNames.addAll(wps.keySet());
            wpNames.sort(String.CASE_INSENSITIVE_ORDER);
        }

        List<PublicPinStore.PublicPin> pins = new ArrayList<>(pinStore.getAllPins());
        pins.sort(Comparator.comparing(PublicPinStore.PublicPin::name, String.CASE_INSENSITIVE_ORDER));

        if (wpNames.isEmpty() && pins.isEmpty()) {
            player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                    "<#E8D72D>You have no waypoints or public pins yet! <gray>Save one with <white>/wp set <name></white> or <white>/pin <name></white>."
            ));
            return;
        }

        int wpCount = Math.min(wpNames.size(), 54);
        int pinStart = wpCount;
        if (wpCount > 0 && !pins.isEmpty()) {
            int wpRows = (wpCount + 8) / 9;
            if (wpRows * 9 + pins.size() <= 54) {
                pinStart = wpRows * 9;
            }
        }
        int pinCount = Math.max(0, Math.min(pins.size(), 54 - pinStart));
        int totalSlotsUsed = pinCount > 0 ? pinStart + pinCount : wpCount;
        int size = Math.min(54, Math.max(9, ((totalSlotsUsed + 8) / 9) * 9));

        WtpMenuHolder holder = new WtpMenuHolder();
        Inventory inv = Bukkit.createInventory(holder, size, Component.text("Waypoints & Public Pins"));
        holder.inventory = inv;

        boolean free = isFree(player);
        for (int i = 0; i < wpCount; i++) {
            String name = wpNames.get(i);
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
                        .deserialize("<aqua>" + CrossplayCorePlugin.escapeMiniMessage(name))
                        .decoration(TextDecoration.ITALIC, false));

                List<Component> lore = new ArrayList<>();
                lore.add(CrossplayCorePlugin.MM
                        .deserialize("<gray>World: <white>" + formatWorld(loc.getWorld()))
                        .decoration(TextDecoration.ITALIC, false));
                lore.add(CrossplayCorePlugin.MM
                        .deserialize("<gray>Coords: <white>" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ())
                        .decoration(TextDecoration.ITALIC, false));
                lore.add(costLore(free));
                lore.add(CrossplayCorePlugin.MM
                        .deserialize("<green>▸ Click to teleport")
                        .decoration(TextDecoration.ITALIC, false));

                meta.lore(lore);
                meta.getPersistentDataContainer().set(wtpKey, PersistentDataType.STRING, name);
                meta.getPersistentDataContainer().set(wtpKindKey, PersistentDataType.STRING, "wp");
                item.setItemMeta(meta);
            }
            inv.setItem(i, item);
        }

        for (int i = 0; i < pinCount; i++) {
            PublicPinStore.PublicPin pin = pins.get(i);
            ItemStack item = new ItemStack(Material.LODESTONE);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.displayName(CrossplayCorePlugin.MM
                        .deserialize("<gold>★ " + CrossplayCorePlugin.escapeMiniMessage(pin.name()))
                        .decoration(TextDecoration.ITALIC, false));

                List<Component> lore = new ArrayList<>();
                lore.add(CrossplayCorePlugin.MM
                        .deserialize("<dark_gray>Public Pin by <white>" + CrossplayCorePlugin.escapeMiniMessage(pin.ownerName()))
                        .decoration(TextDecoration.ITALIC, false));
                lore.add(CrossplayCorePlugin.MM
                        .deserialize("<gray>World: <white>" + PublicPinStore.formatWorldName(pin.worldName()))
                        .decoration(TextDecoration.ITALIC, false));
                lore.add(CrossplayCorePlugin.MM
                        .deserialize("<gray>Coords: <white>" + pin.x() + ", " + pin.y() + ", " + pin.z())
                        .decoration(TextDecoration.ITALIC, false));
                lore.add(costLore(free));
                lore.add(CrossplayCorePlugin.MM
                        .deserialize("<green>▸ Click to teleport")
                        .decoration(TextDecoration.ITALIC, false));

                meta.lore(lore);
                meta.getPersistentDataContainer().set(wtpKey, PersistentDataType.STRING, pin.name());
                meta.getPersistentDataContainer().set(wtpKindKey, PersistentDataType.STRING, "pin");
                item.setItemMeta(meta);
            }
            inv.setItem(pinStart + i, item);
        }

        player.openInventory(inv);
    }

    private Component costLore(boolean free) {
        if (free) {
            String label = cost <= 0.0 ? "<green>FREE" : "<green>FREE [VIP]";
            return CrossplayCorePlugin.MM
                    .deserialize("<gray>Cost: " + label)
                    .decoration(TextDecoration.ITALIC, false);
        }
        return CrossplayCorePlugin.MM
                .deserialize("<gray>Cost: <yellow>$" + (int) cost + " <dark_gray>(Free for [VIP])")
                .decoration(TextDecoration.ITALIC, false);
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

        if (warmupSeconds <= 0 || player.hasPermission(BYPASS_TIMER_PERM)) {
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
        String name = clicked.getItemMeta().getPersistentDataContainer().get(wtpKey, PersistentDataType.STRING);
        if (name == null || name.isEmpty()) {
            return;
        }
        String kind = clicked.getItemMeta().getPersistentDataContainer().get(wtpKindKey, PersistentDataType.STRING);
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
