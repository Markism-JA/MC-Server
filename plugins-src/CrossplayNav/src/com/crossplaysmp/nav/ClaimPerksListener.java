package com.crossplaysmp.nav;

import me.ryanhamshire.GriefPrevention.Claim;
import me.ryanhamshire.GriefPrevention.GriefPrevention;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Phantom;
import org.bukkit.entity.Player;
import org.bukkit.entity.Slime;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityInteractEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.SpawnerSpawnEvent;
import org.bukkit.event.inventory.FurnaceStartSmeltEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Homestead buffs inside GriefPrevention land claims + /claimfly builder flight:
 * 1. No natural hostile mob spawns inside claims (spawners/eggs/raids still work)
 * 2. No crop trampling inside claims
 * 3. No hunger drain while walking/building (outside sprint/combat) for claim members
 * 4. Reduced fall damage for claim members (50% standard, 0% in VIP++ claims)
 * 5. Faster crop & sapling growth (+40% standard, +60% VIP++)
 * 6. Faster mob spawners (+25% standard, +40% VIP++)
 * 7. Faster smelting (+30% standard, +50% VIP++)
 * 8. Subtle ActionBar enter/exit claim toast + /claimfly for all VIP ranks
 */
public final class ClaimPerksListener implements Listener, CommandExecutor {
    public static final String PERM_CLAIMFLY = "crossplaynav.claimfly";
    public static final String PERM_TIER2 = "crossplaynav.claim.tier2";

    private static final Set<SpawnReason> BLOCKED_NATURAL_REASONS = EnumSet.of(
            SpawnReason.NATURAL,
            SpawnReason.PATROL,
            SpawnReason.VILLAGE_INVASION,
            SpawnReason.SILVERFISH_BLOCK,
            SpawnReason.REINFORCEMENTS
    );

    private final CrossplayNavPlugin plugin;
    private final Set<UUID> claimFlyEnabled = ConcurrentHashMap.newKeySet();
    private final Set<UUID> flightGrantedByPlugin = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<UUID, Long> lastClaimId = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Boolean> tier2OwnerCache = new ConcurrentHashMap<>();
    private BukkitTask tickTask;

    public ClaimPerksListener(CrossplayNavPlugin plugin) {
        this.plugin = plugin;
        this.tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 10L);
    }

    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        for (UUID uuid : flightGrantedByPlugin) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline() && isSurvivalLike(player.getGameMode())) {
                player.setFlying(false);
                player.setAllowFlight(false);
            }
        }
        flightGrantedByPlugin.clear();
        claimFlyEnabled.clear();
        lastClaimId.clear();
    }

    private Claim getClaimAt(Location loc) {
        if (loc == null || loc.getWorld() == null || GriefPrevention.instance == null) {
            return null;
        }
        return GriefPrevention.instance.dataStore.getClaimAt(loc, true, null);
    }

    private static boolean isClaimMember(Claim claim, Player player) {
        if (claim == null) {
            return false;
        }
        return player.getUniqueId().equals(claim.getOwnerID())
                || claim.allowAccess(player) == null
                || claim.allowBuild(player, Material.AIR) == null;
    }

    private boolean isTier2Claim(Claim claim) {
        if (claim == null || claim.getOwnerID() == null) {
            return false;
        }
        UUID ownerId = claim.getOwnerID();
        Player onlineOwner = Bukkit.getPlayer(ownerId);
        if (onlineOwner != null && onlineOwner.isOnline()) {
            boolean has = onlineOwner.hasPermission(PERM_TIER2);
            tier2OwnerCache.put(ownerId, has);
            return has;
        }
        return tier2OwnerCache.getOrDefault(ownerId, false);
    }

    private static boolean isSurvivalLike(GameMode mode) {
        return mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE;
    }

    private static String claimOwnerLabel(Claim claim) {
        String name = claim.getOwnerName();
        return (name == null || name.isBlank()) ? "Server" : name;
    }

    private void tick() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID uuid = player.getUniqueId();
            if (player.hasPermission(PERM_TIER2)) {
                tier2OwnerCache.put(uuid, true);
            } else {
                tier2OwnerCache.remove(uuid);
            }

            Claim claim = getClaimAt(player.getLocation());
            Long prevId = lastClaimId.get(uuid);
            Long curId = (claim != null) ? claim.getID() : -1L;

            if (prevId == null) {
                lastClaimId.put(uuid, curId);
            } else if (!prevId.equals(curId)) {
                lastClaimId.put(uuid, curId);
                if (!CrossplayNavPlugin.hasPriorityActionBar(uuid)) {
                    if (claim != null) {
                        String owner = CrossplayNavPlugin.escapeMiniMessage(claimOwnerLabel(claim));
                        if (isClaimMember(claim, player)) {
                            String badge = isTier2Claim(claim)
                                    ? "<gold>VIP++ Homestead Buffs</gold>"
                                    : "<green>Homestead Buffs Active</green>";
                            player.sendActionBar(CrossplayNavPlugin.MM.deserialize(
                                    "<aqua>" + owner + "'s Claim</aqua> <dark_gray>•</dark_gray> " + badge
                            ));
                        } else {
                            player.sendActionBar(CrossplayNavPlugin.MM.deserialize(
                                    "<gray>Entering <white>" + owner + "'s Claim</white>"
                            ));
                        }
                    } else if (prevId >= 0L) {
                        player.sendActionBar(CrossplayNavPlugin.MM.deserialize(
                                "<gray>Left claim <dark_gray>•</dark_gray> Wilderness</gray>"
                        ));
                    }
                }
            }

            reconcileFlight(player, claim);
        }
    }

    private void reconcileFlight(Player player, Claim claim) {
        UUID uuid = player.getUniqueId();
        if (!isSurvivalLike(player.getGameMode())) {
            flightGrantedByPlugin.remove(uuid);
            return;
        }
        boolean wantsFly = claimFlyEnabled.contains(uuid) && player.hasPermission(PERM_CLAIMFLY);
        boolean eligible = wantsFly
                && isClaimMember(claim, player)
                && !CrossplayNavPlugin.isInCombat(uuid);

        if (eligible) {
            if (!player.getAllowFlight()) {
                player.setAllowFlight(true);
            }
            flightGrantedByPlugin.add(uuid);
        } else if (flightGrantedByPlugin.remove(uuid)) {
            boolean wasFlying = player.isFlying();
            player.setFlying(false);
            player.setAllowFlight(false);
            if (wasFlying && !player.isOnGround()) {
                player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 100, 0, false, false, true));
            }
            if (wantsFly && CrossplayNavPlugin.isInCombat(uuid)) {
                player.sendMessage(CrossplayNavPlugin.MM.deserialize(
                        "<#FF6B6B>Claim flight paused during combat!"
                ));
            } else if (wantsFly && !isClaimMember(claim, player)) {
                player.sendMessage(CrossplayNavPlugin.MM.deserialize(
                        "<#E8D72D>Left your claim — flight paused with safe landing."
                ));
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }
        if (!player.hasPermission(PERM_CLAIMFLY)) {
            player.sendMessage(CrossplayNavPlugin.MM.deserialize(
                    "<red>Claim flight is a rank perk! <gray>Unlock <green>[VIP]</green> in <yellow>/ranks</yellow>."
            ));
            return true;
        }
        UUID uuid = player.getUniqueId();
        if (claimFlyEnabled.contains(uuid)) {
            claimFlyEnabled.remove(uuid);
            reconcileFlight(player, getClaimAt(player.getLocation()));
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 0.85f);
            player.sendMessage(CrossplayNavPlugin.MM.deserialize("<gray>Claim flight <red>disabled</red>."));
        } else {
            claimFlyEnabled.add(uuid);
            Claim claim = getClaimAt(player.getLocation());
            reconcileFlight(player, claim);
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
            if (isClaimMember(claim, player) && !CrossplayNavPlugin.isInCombat(uuid)) {
                player.sendMessage(CrossplayNavPlugin.MM.deserialize(
                        "<gray>Claim flight <green>enabled</green>! <dark_gray>(Active inside your & trusted claims.)"
                ));
            } else {
                player.sendMessage(CrossplayNavPlugin.MM.deserialize(
                        "<gray>Claim flight <green>armed</green> — step into your claim (out of combat) to fly!"
                ));
            }
        }
        return true;
    }

    // 1. No natural hostile mob spawns inside claims (spawners, eggs, raids still work)
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        if (!BLOCKED_NATURAL_REASONS.contains(event.getSpawnReason())) {
            return;
        }
        Entity entity = event.getEntity();
        if (!(entity instanceof Monster || entity instanceof Phantom || entity instanceof Slime)) {
            return;
        }
        if (getClaimAt(event.getLocation()) != null) {
            event.setCancelled(true);
        }
    }

    // 2. No crop trampling inside claims
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerTrample(PlayerInteractEvent event) {
        if (event.getAction() != Action.PHYSICAL) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block != null && block.getType() == Material.FARMLAND && getClaimAt(block.getLocation()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityTrample(EntityInteractEvent event) {
        Block block = event.getBlock();
        if (block.getType() == Material.FARMLAND && getClaimAt(block.getLocation()) != null) {
            event.setCancelled(true);
        }
    }

    // 3a. No hunger drain while walking/building inside own or trusted claim
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFoodLevelChange(FoodLevelChangeEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (event.getFoodLevel() >= player.getFoodLevel()) {
            return;
        }
        if (player.isSprinting() || CrossplayNavPlugin.isInCombat(player.getUniqueId())) {
            return;
        }
        Claim claim = getClaimAt(player.getLocation());
        if (isClaimMember(claim, player)) {
            event.setCancelled(true);
        }
    }

    // 3b. Reduced fall damage for claim members (50% standard, 0% in VIP++ claims)
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFallDamage(EntityDamageEvent event) {
        if (event.getCause() != DamageCause.FALL || !(event.getEntity() instanceof Player player)) {
            return;
        }
        Claim claim = getClaimAt(player.getLocation());
        if (!isClaimMember(claim, player)) {
            return;
        }
        if (isTier2Claim(claim)) {
            event.setCancelled(true);
        } else {
            event.setDamage(event.getDamage() * 0.5);
        }
    }

    // 4. Faster crop & sapling growth (+40% standard, +60% VIP++)
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockGrow(BlockGrowEvent event) {
        BlockData newState = event.getNewState().getBlockData();
        if (!(newState instanceof Ageable ageable)) {
            return;
        }
        Claim claim = getClaimAt(event.getBlock().getLocation());
        if (claim == null) {
            return;
        }
        double chance = isTier2Claim(claim) ? 0.60 : 0.40;
        if (ageable.getAge() < ageable.getMaximumAge() && ThreadLocalRandom.current().nextDouble() < chance) {
            ageable.setAge(Math.min(ageable.getMaximumAge(), ageable.getAge() + 1));
            event.getNewState().setBlockData(ageable);
        }
    }

    // 5. Faster mob spawners (+25% standard, +40% VIP++)
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawnerSpawn(SpawnerSpawnEvent event) {
        CreatureSpawner spawner = event.getSpawner();
        if (spawner == null) {
            return;
        }
        Claim claim = getClaimAt(spawner.getLocation());
        if (claim == null) {
            return;
        }
        final double mult = isTier2Claim(claim) ? 0.60 : 0.75;
        final Block block = spawner.getBlock();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (block.getState() instanceof CreatureSpawner cs) {
                int newDelay = Math.max(20, (int) Math.round(cs.getDelay() * mult));
                cs.setDelay(newDelay);
                cs.update(true, false);
            }
        }, 1L);
    }

    // 6. Faster smelting (+30% standard, +50% VIP++)
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFurnaceStartSmelt(FurnaceStartSmeltEvent event) {
        Claim claim = getClaimAt(event.getBlock().getLocation());
        if (claim == null) {
            return;
        }
        double mult = isTier2Claim(claim) ? 0.667 : 0.77;
        int cook = Math.max(10, (int) Math.round(event.getTotalCookTime() * mult));
        event.setTotalCookTime(cook);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null || (from.getBlockX() == to.getBlockX() && from.getBlockZ() == to.getBlockZ())) {
            return;
        }
        Player player = event.getPlayer();
        if (claimFlyEnabled.contains(player.getUniqueId()) || flightGrantedByPlugin.contains(player.getUniqueId())) {
            reconcileFlight(player, getClaimAt(to));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (player.hasPermission(PERM_TIER2)) {
            tier2OwnerCache.put(player.getUniqueId(), true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        if (flightGrantedByPlugin.remove(uuid) && isSurvivalLike(event.getPlayer().getGameMode())) {
            event.getPlayer().setFlying(false);
            event.getPlayer().setAllowFlight(false);
        }
        claimFlyEnabled.remove(uuid);
        lastClaimId.remove(uuid);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        reconcileFlight(player, getClaimAt(player.getLocation()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGameModeChange(PlayerGameModeChangeEvent event) {
        if (!isSurvivalLike(event.getNewGameMode())) {
            flightGrantedByPlugin.remove(event.getPlayer().getUniqueId());
        }
    }
}
