package com.crossplaysmp.nav;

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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class WaypointTpManager implements CommandExecutor, TabCompleter, Listener {
    public enum WtpTier { LOCKED, VIP, VIP_PLUS, VIP_PLUSPLUS }

    public static final double BASE_COST = 150.0;
    public static final double COST_PER_BLOCK = 0.25;
    public static final double VIP_PLUS_CAP = 500.0;
    public static final int WARMUP_SECONDS = 5;
    public static final int COOLDOWN_VIP_SECONDS = 600;       // 10m
    public static final int COOLDOWN_VIP_PLUS_SECONDS = 300;  // 5m
    public static final int COOLDOWN_VIP_PLUSPLUS_SECONDS = 150; // 2m 30s

    public static final String PERM_VIP = "crossplaynav.wtp.vip";
    public static final String PERM_VIP_PLUS = "crossplaynav.wtp.vip_plus";
    public static final String PERM_VIP_PLUSPLUS = "crossplaynav.wtp.vip_plusplus";
    public static final String BYPASS_TIMER_PERM = "essentials.teleport.timer.bypass";
    public static final String BYPASS_COOLDOWN_PERM = "crossplaynav.wtp.bypasscooldown";

    private static final double MOVE_THRESHOLD_SQ = 0.35 * 0.35;
    private static final Set<String> OTHER_TP_COMMANDS = Set.of(
            "/spawn", "/home", "/back", "/tpa", "/tpaccept", "/tpyes", "/trapped"
    );

    private final CrossplayNavPlugin plugin;
    private final JWaypoints jwp;
    private final Economy economy;
    private final NamespacedKey wtpKey;

    private final Map<UUID, PendingTp> activeWarmups = new ConcurrentHashMap<>();
    private final Map<UUID, Long> cooldownUntil = new ConcurrentHashMap<>();
    private final Set<UUID> executingOwnTeleport = ConcurrentHashMap.newKeySet();

    public WaypointTpManager(CrossplayNavPlugin plugin, JWaypoints jwp, Economy economy) {
        this.plugin = plugin;
        this.jwp = jwp;
        this.economy = economy;
        this.wtpKey = new NamespacedKey(plugin, "wtp_name");
    }

    public static WtpTier getTier(Player player) {
        if (player.isOp() || player.hasPermission(PERM_VIP_PLUSPLUS)) {
            return WtpTier.VIP_PLUSPLUS;
        }
        if (player.hasPermission(PERM_VIP_PLUS)) {
            return WtpTier.VIP_PLUS;
        }
        if (player.hasPermission(PERM_VIP)) {
            return WtpTier.VIP;
        }
        return WtpTier.LOCKED;
    }

    public static int getCooldownSeconds(WtpTier tier) {
        return switch (tier) {
            case VIP_PLUSPLUS -> COOLDOWN_VIP_PLUSPLUS_SECONDS;
            case VIP_PLUS -> COOLDOWN_VIP_PLUS_SECONDS;
            case VIP -> COOLDOWN_VIP_SECONDS;
            case LOCKED -> 0;
        };
    }

    public static boolean isSameDimension(Player player, Location target) {
        return player.getWorld() != null && target != null && target.getWorld() != null
                && player.getWorld().equals(target.getWorld());
    }

    /**
     * Returns -1.0 if target is in another dimension, 0.0 for VIP++,
     * rounded ($150 + $0.25/block) for VIP, and capped at $500 for VIP+.
     */
    public static double calculateCost(Player player, Location target) {
        WtpTier tier = getTier(player);
        if (tier == WtpTier.VIP_PLUSPLUS) {
            return 0.0;
        }
        if (!isSameDimension(player, target)) {
            return -1.0;
        }
        double dist = player.getLocation().distance(target);
        double raw = Math.round(BASE_COST + COST_PER_BLOCK * dist);
        if (tier == WtpTier.VIP_PLUS) {
            return Math.min(VIP_PLUS_CAP, raw);
        }
        return raw;
    }

    public static String formatDuration(long totalSeconds) {
        if (totalSeconds <= 0) {
            return "0s";
        }
        long mins = totalSeconds / 60;
        long secs = totalSeconds % 60;
        if (mins == 0) {
            return secs + "s";
        }
        if (secs == 0) {
            return mins + "m";
        }
        return mins + "m " + secs + "s";
    }

    public static void sendLockedMessage(Player player) {
        player.sendMessage(CrossplayNavPlugin.MM.deserialize(
                "<red>/wtp is a rank perk! <gray>Use <aqua>/wp</aqua> to follow the glowing 3D GPS arrow for free, "
                        + "use <white>/home</white> for base teleports, or unlock <green>[VIP]</green> in <yellow>/ranks</yellow>."
        ));
    }

    private boolean bypassesCooldown(Player player) {
        return player.isOp() || player.hasPermission(BYPASS_COOLDOWN_PERM);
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
        Map<String, Location> wps = jwp.getWaypointManager().getPlayerWaypoints(player);
        if (wps == null || wps.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> matches = new ArrayList<>();
        for (String name : wps.keySet()) {
            if (name.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                matches.add(name);
            }
        }
        matches.sort(String.CASE_INSENSITIVE_ORDER);
        return matches;
    }

    public void openGui(Player player) {
        WtpTier tier = getTier(player);
        if (tier == WtpTier.LOCKED) {
            sendLockedMessage(player);
            return;
        }

        Map<String, Location> wps = jwp.getWaypointManager().getPlayerWaypoints(player);
        if (wps == null || wps.isEmpty()) {
            player.sendMessage(CrossplayNavPlugin.MM.deserialize(
                    "<#E8D72D>You have no waypoints yet! <gray>Save one with <white>/wp set <name></white>."
            ));
            return;
        }

        List<String> names = new ArrayList<>(wps.keySet());
        names.sort(String.CASE_INSENSITIVE_ORDER);

        int count = Math.min(names.size(), 54);
        int size = Math.min(54, Math.max(9, ((count + 8) / 9) * 9));
        WtpMenuHolder holder = new WtpMenuHolder();
        Inventory inv = Bukkit.createInventory(holder, size, Component.text("Waypoint TP"));
        holder.inventory = inv;

        String cooldownLabel = formatDuration(getCooldownSeconds(tier));
        for (int i = 0; i < count; i++) {
            String name = names.get(i);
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
                meta.displayName(CrossplayNavPlugin.MM
                        .deserialize("<aqua>" + CrossplayNavPlugin.escapeMiniMessage(name))
                        .decoration(TextDecoration.ITALIC, false));

                List<Component> lore = new ArrayList<>();
                lore.add(CrossplayNavPlugin.MM
                        .deserialize("<gray>World: <white>" + formatWorld(loc.getWorld()))
                        .decoration(TextDecoration.ITALIC, false));
                lore.add(CrossplayNavPlugin.MM
                        .deserialize("<gray>Coords: <white>" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ())
                        .decoration(TextDecoration.ITALIC, false));

                if (!isSameDimension(player, loc)) {
                    lore.add(CrossplayNavPlugin.MM
                            .deserialize("<red>Same-dimension only")
                            .decoration(TextDecoration.ITALIC, false));
                    lore.add(CrossplayNavPlugin.MM
                            .deserialize("<gray>Use a portal, /wp GPS, or /home")
                            .decoration(TextDecoration.ITALIC, false));
                } else {
                    int dist = (int) Math.round(player.getLocation().distance(loc));
                    double cost = calculateCost(player, loc);
                    lore.add(CrossplayNavPlugin.MM
                            .deserialize("<gray>Distance: <white>" + dist + "m")
                            .decoration(TextDecoration.ITALIC, false));
                    if (tier == WtpTier.VIP_PLUSPLUS) {
                        lore.add(CrossplayNavPlugin.MM
                                .deserialize("<gray>Cost: <green>FREE")
                                .decoration(TextDecoration.ITALIC, false));
                    } else if (tier == WtpTier.VIP_PLUS) {
                        lore.add(CrossplayNavPlugin.MM
                                .deserialize("<gray>Cost: <yellow>$" + (int) cost + " <dark_gray>(max $500)")
                                .decoration(TextDecoration.ITALIC, false));
                    } else {
                        lore.add(CrossplayNavPlugin.MM
                                .deserialize("<gray>Cost: <yellow>$" + (int) cost)
                                .decoration(TextDecoration.ITALIC, false));
                    }
                    lore.add(CrossplayNavPlugin.MM
                            .deserialize("<gray>Cooldown: <white>" + cooldownLabel)
                            .decoration(TextDecoration.ITALIC, false));
                    lore.add(CrossplayNavPlugin.MM
                            .deserialize("<green>> Click to teleport")
                            .decoration(TextDecoration.ITALIC, false));
                }

                meta.lore(lore);
                meta.getPersistentDataContainer().set(wtpKey, PersistentDataType.STRING, name);
                item.setItemMeta(meta);
            }
            inv.setItem(i, item);
        }

        player.openInventory(inv);
    }

    public void startTeleport(Player player, String inputName) {
        WtpTier tier = getTier(player);
        if (tier == WtpTier.LOCKED) {
            sendLockedMessage(player);
            return;
        }

        Map<String, Location> wps = jwp.getWaypointManager().getPlayerWaypoints(player);
        String matchedName = null;
        Location targetLoc = null;
        if (wps != null) {
            if (wps.containsKey(inputName)) {
                matchedName = inputName;
                targetLoc = wps.get(inputName);
            } else {
                for (Map.Entry<String, Location> entry : wps.entrySet()) {
                    if (entry.getKey().equalsIgnoreCase(inputName)) {
                        matchedName = entry.getKey();
                        targetLoc = entry.getValue();
                        break;
                    }
                }
            }
        }

        if (matchedName == null || targetLoc == null || targetLoc.getWorld() == null) {
            player.sendMessage(CrossplayNavPlugin.MM.deserialize(
                    "<red>Waypoint '<white>" + CrossplayNavPlugin.escapeMiniMessage(inputName)
                            + "</white>' not found. Run <white>/wtp</white> or <white>/wp list</white>."
            ));
            return;
        }

        if (!isSameDimension(player, targetLoc)) {
            player.sendMessage(CrossplayNavPlugin.MM.deserialize(
                    "<red>Waypoint '<white>" + CrossplayNavPlugin.escapeMiniMessage(matchedName)
                            + "</white>' is in <yellow>" + formatWorld(targetLoc.getWorld())
                            + "</yellow>. <gray>/wtp only works in the same dimension — use a portal, /wp GPS, or /home!"
            ));
            return;
        }

        if (!bypassesCooldown(player)) {
            long until = cooldownUntil.getOrDefault(player.getUniqueId(), 0L);
            long remainingMs = until - System.currentTimeMillis();
            if (remainingMs > 0) {
                long secs = (remainingMs + 999L) / 1000L;
                player.sendMessage(CrossplayNavPlugin.MM.deserialize(
                        "<white>Wait <#E8D72D>" + formatDuration(secs) + "</#E8D72D> before using <white>/wtp</white> again."
                ));
                return;
            }
        }

        final double cost = calculateCost(player, targetLoc);
        if (cost > 0 && !economy.has(player, cost)) {
            player.sendMessage(CrossplayNavPlugin.MM.deserialize(
                    "<red>You need <yellow>$" + (int) cost + "</yellow> to teleport to <aqua>"
                            + CrossplayNavPlugin.escapeMiniMessage(matchedName) + "</aqua>!"
            ));
            return;
        }

        cancelWarmup(player.getUniqueId(), null, false);

        if (player.hasPermission(BYPASS_TIMER_PERM)
                || (player.hasPermission("crossplaynav.tp.instant") && !CrossplayNavPlugin.isInCombat(player.getUniqueId()))) {
            executeTeleport(player, matchedName, targetLoc, cost);
            return;
        }

        final UUID uuid = player.getUniqueId();
        final String wpName = matchedName;
        final Location wpLoc = targetLoc.clone();
        final Location startLoc = player.getLocation().clone();

        PendingTp pending = new PendingTp(startLoc);
        BukkitTask task = new BukkitRunnable() {
            int remaining = WARMUP_SECONDS;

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
                    executeTeleport(player, wpName, wpLoc, cost);
                    return;
                }
                CrossplayNavPlugin.sendCountdownTick(player, wpName, remaining);
                remaining--;
            }
        }.runTaskTimer(plugin, 0L, 20L);

        pending.task = task;
        activeWarmups.put(uuid, pending);
    }

    private void executeTeleport(Player player, String wpName, Location rawLoc, double cost) {
        if (!player.isOnline() || rawLoc.getWorld() == null) {
            return;
        }
        if (!isSameDimension(player, rawLoc)) {
            CrossplayNavPlugin.sendCancelled(player, "Teleport cancelled: different dimension.");
            player.sendMessage(CrossplayNavPlugin.MM.deserialize(
                    "<red>Teleport cancelled: <white>/wtp</white> only works in the same dimension."
            ));
            return;
        }
        if (cost > 0 && !economy.has(player, cost)) {
            CrossplayNavPlugin.sendCancelled(player, "Teleport cancelled: you need $" + (int) cost + "!");
            player.sendMessage(CrossplayNavPlugin.MM.deserialize(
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
        WtpTier tier = getTier(player);
        int cdSeconds = getCooldownSeconds(tier);
        executingOwnTeleport.add(uuid);
        player.teleportAsync(dest, PlayerTeleportEvent.TeleportCause.COMMAND).thenAccept(success ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    executingOwnTeleport.remove(uuid);
                    if (!player.isOnline()) {
                        return;
                    }
                    if (!Boolean.TRUE.equals(success)) {
                        CrossplayNavPlugin.sendCancelled(player, "Teleport failed.");
                        player.sendMessage(CrossplayNavPlugin.MM.deserialize(
                                "<red>Teleport failed. No money was charged."
                        ));
                        return;
                    }

                    if (cost > 0) {
                        EconomyResponse resp = economy.withdrawPlayer(player, cost);
                        if (resp.transactionSuccess()) {
                            player.sendMessage(CrossplayNavPlugin.MM.deserialize(
                                    "<gray>Paid <yellow>$" + (int) cost + "</yellow> to teleport to <aqua>"
                                            + CrossplayNavPlugin.escapeMiniMessage(wpName)
                                            + "</aqua>. <dark_gray>(Cooldown: " + formatDuration(cdSeconds) + ")"
                            ));
                        } else {
                            player.sendMessage(CrossplayNavPlugin.MM.deserialize(
                                    "<gray>Teleported to <aqua>" + CrossplayNavPlugin.escapeMiniMessage(wpName) + "</aqua>!"
                            ));
                        }
                    } else {
                        player.sendMessage(CrossplayNavPlugin.MM.deserialize(
                                "<gray>Teleported to <aqua>" + CrossplayNavPlugin.escapeMiniMessage(wpName)
                                        + "</aqua>! <dark_gray>(Cooldown: " + formatDuration(cdSeconds) + ")"
                        ));
                    }

                    if (!bypassesCooldown(player) && cdSeconds > 0) {
                        cooldownUntil.put(uuid, System.currentTimeMillis() + cdSeconds * 1000L);
                    }
                    CrossplayNavPlugin.sendComplete(player);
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
                CrossplayNavPlugin.sendCancelled(player, message);
                if (message != null && !message.isEmpty()) {
                    player.sendMessage(CrossplayNavPlugin.MM.deserialize(
                            "<#FF6B6B>" + CrossplayNavPlugin.escapeMiniMessage(message) + "</#FF6B6B>"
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
        player.closeInventory();
        startTeleport(player, name);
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
        cancelWarmup(event.getPlayer().getUniqueId(), null, false);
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
