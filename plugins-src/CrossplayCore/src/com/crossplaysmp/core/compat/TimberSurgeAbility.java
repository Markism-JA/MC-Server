package com.crossplaysmp.core.compat;

import com.crossplaysmp.core.CrossplayCorePlugin;
import dev.aurelium.auraskills.api.AuraSkillsApi;
import dev.aurelium.auraskills.api.AuraSkillsBukkit;
import dev.aurelium.auraskills.api.event.mana.ManaAbilityActivateEvent;
import dev.aurelium.auraskills.api.mana.CustomManaAbility;
import dev.aurelium.auraskills.api.registry.NamespacedId;
import dev.aurelium.auraskills.api.registry.NamespacedRegistry;
import dev.aurelium.auraskills.api.user.SkillsUser;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Custom AuraSkills Foraging mana ability replacing Treecapitator (which duplicates BetterTimber).
 * Right-click an axe and chop a log to trigger a burst of Haste + guaranteed double log drops
 * on natural logs.
 */
public final class TimberSurgeAbility implements Listener {
    public static final NamespacedId ABILITY_ID = NamespacedId.of("crossplaycore", "timber_surge");
    private static final long READY_TIMEOUT_TICKS = 80L; // 4 seconds
    private static final int DEFAULT_HASTE_LEVEL = 3;

    private final CrossplayCorePlugin plugin;
    private CustomManaAbility manaAbility;

    private final Map<UUID, BukkitTask> readyTasks = new ConcurrentHashMap<>();
    private final Map<UUID, Long> activeUntil = new ConcurrentHashMap<>();
    private final Map<UUID, Long> cooldownUntil = new ConcurrentHashMap<>();
    private final Map<UUID, BukkitTask> expireTasks = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastCooldownNotice = new ConcurrentHashMap<>();

    public TimberSurgeAbility(CrossplayCorePlugin plugin) {
        this.plugin = plugin;
    }

    public boolean register() {
        AuraSkillsApi api = AuraSkillsApi.get();
        if (api == null) {
            return false;
        }
        this.manaAbility = CustomManaAbility.builder(ABILITY_ID)
                .displayName("Timber Surge")
                .description("Grants Haste & double wood drops for {value}s. [Right-click axe and chop a log to activate]")
                .baseValue(5.0)
                .valuePerLevel(2.0)
                .baseCooldown(180.0)
                .cooldownPerLevel(-5.0)
                .baseManaCost(20.0)
                .manaCostPerLevel(8.0)
                .unlock(6)
                .levelUp(6)
                .maxLevel(0)
                .build();

        NamespacedRegistry registry = api.useRegistry("crossplaycore", plugin.getDataFolder());
        registry.registerManaAbility(this.manaAbility);
        return true;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Player player = event.getPlayer();
        GameMode mode = player.getGameMode();
        if (mode != GameMode.SURVIVAL && mode != GameMode.ADVENTURE) {
            return;
        }
        ItemStack mainHand = player.getInventory().getItemInMainHand();
        if (!isAxe(mainHand.getType())) {
            return;
        }
        if (action == Action.RIGHT_CLICK_BLOCK && !player.isSneaking()) {
            Block clicked = event.getClickedBlock();
            if (clicked != null && clicked.getType().isInteractable()) {
                return;
            }
        }
        ItemStack offhand = player.getInventory().getItemInOffHand();
        if (!offhand.getType().isAir() && !player.isSneaking()) {
            return;
        }

        if (manaAbility == null || !manaAbility.isEnabled()) {
            return;
        }
        SkillsUser user = getLoadedUser(player.getUniqueId());
        if (user == null || user.getManaAbilityLevel(manaAbility) < 1) {
            return;
        }

        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        if (isActive(uuid, now) || readyTasks.containsKey(uuid)) {
            return;
        }

        long cdEnd = cooldownUntil.getOrDefault(uuid, 0L);
        if (cdEnd > now) {
            long lastNotice = lastCooldownNotice.getOrDefault(uuid, 0L);
            if (now - lastNotice >= 1000L) {
                lastCooldownNotice.put(uuid, now);
                long secs = (cdEnd - now + 999L) / 1000L;
                player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                        "<red>Timber Surge is on cooldown (<white>" + secs + "s</white>).</red>"
                ));
            }
            return;
        }

        player.sendMessage(CrossplayCorePlugin.MM.deserialize("<gray>You raise your axe</gray>"));
        BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            readyTasks.remove(uuid);
            if (player.isOnline()) {
                player.sendMessage(CrossplayCorePlugin.MM.deserialize("<gray>You lower your axe</gray>"));
            }
        }, READY_TIMEOUT_TICKS);
        readyTasks.put(uuid, task);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (!Tag.LOGS.isTagged(block.getType())) {
            return;
        }
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        if (manaAbility == null || !manaAbility.isEnabled()) {
            return;
        }

        boolean isPlaced = isAuraSkillsPlacedBlock(block);
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();

        if (readyTasks.containsKey(uuid) && !isActive(uuid, now)
                && isAxe(player.getInventory().getItemInMainHand().getType())) {
            BukkitTask readyTask = readyTasks.remove(uuid);
            if (readyTask != null) {
                readyTask.cancel();
            }

            SkillsUser user = getLoadedUser(uuid);
            if (user != null) {
                int level = user.getManaAbilityLevel(manaAbility);
                long cdEnd = cooldownUntil.getOrDefault(uuid, 0L);
                if (level >= 1 && cdEnd <= now) {
                    int durationSeconds = computeDurationSeconds(manaAbility.getValue(level));
                    int cooldownSeconds = computeCooldownSeconds(manaAbility.getCooldown(level));
                    double manaCost = Math.max(0.0, manaAbility.getManaCost(level));

                    if (user.getMana() < manaCost) {
                        player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                                "<red>Not enough mana for Timber Surge (<white>"
                                        + (int) Math.ceil(manaCost) + " MP</white> needed).</red>"
                        ));
                        return;
                    }

                    ManaAbilityActivateEvent activateEvent = new ManaAbilityActivateEvent(
                            player, user, manaAbility, durationSeconds * 20, manaCost
                    );
                    Bukkit.getPluginManager().callEvent(activateEvent);
                    if (activateEvent.isCancelled()) {
                        return;
                    }

                    double finalMana = Math.max(0.0, activateEvent.getManaUsed());
                    if (finalMana > 0.0 && !user.consumeMana(finalMana)) {
                        return;
                    }

                    int finalDurationTicks = Math.max(20, activateEvent.getDuration());
                    int finalSeconds = Math.max(1, finalDurationTicks / 20);
                    long expiresAt = now + finalDurationTicks * 50L;

                    activeUntil.put(uuid, expiresAt);
                    cooldownUntil.put(uuid, expiresAt + cooldownSeconds * 1000L);

                    int hasteAmplifier = Math.max(0, manaAbility.optionInt("haste_level", DEFAULT_HASTE_LEVEL) - 1);
                    player.addPotionEffect(new PotionEffect(
                            PotionEffectType.HASTE, finalDurationTicks, hasteAmplifier, false, true, true
                    ));
                    player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.3f);
                    player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                            "<gold><bold>Timber Surge!</bold></gold> <gray>Haste & 2x wood drops for <white>"
                                    + finalSeconds + "s</white> <dark_gray>(-"
                                    + (int) Math.round(finalMana) + " MP)</dark_gray></gray>"
                    ));

                    BukkitTask oldExpire = expireTasks.remove(uuid);
                    if (oldExpire != null) {
                        oldExpire.cancel();
                    }
                    BukkitTask expireTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        expireTasks.remove(uuid);
                        Long until = activeUntil.get(uuid);
                        if (until != null && System.currentTimeMillis() >= until) {
                            activeUntil.remove(uuid, until);
                            if (player.isOnline()) {
                                player.sendMessage(CrossplayCorePlugin.MM.deserialize("<gray>Timber Surge wore off.</gray>"));
                            }
                        }
                    }, finalDurationTicks);
                    expireTasks.put(uuid, expireTask);
                }
            }
        }

        if (isActive(uuid, now) && event.isDropItems() && !isPlaced) {
            block.getWorld().dropItemNaturally(
                    block.getLocation().add(0.5, 0.5, 0.5),
                    new ItemStack(block.getType(), 1)
            );
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        BukkitTask ready = readyTasks.remove(uuid);
        if (ready != null) {
            ready.cancel();
        }
        BukkitTask expire = expireTasks.remove(uuid);
        if (expire != null) {
            expire.cancel();
        }
        activeUntil.remove(uuid);
        lastCooldownNotice.remove(uuid);

        long now = System.currentTimeMillis();
        cooldownUntil.computeIfPresent(uuid, (k, until) -> until <= now ? null : until);
    }

    public void shutdown() {
        for (BukkitTask task : readyTasks.values()) {
            task.cancel();
        }
        readyTasks.clear();
        for (BukkitTask task : expireTasks.values()) {
            task.cancel();
        }
        expireTasks.clear();
        activeUntil.clear();
        cooldownUntil.clear();
        lastCooldownNotice.clear();
    }

    private boolean isActive(UUID uuid, long now) {
        Long until = activeUntil.get(uuid);
        if (until == null) {
            return false;
        }
        if (now >= until) {
            activeUntil.remove(uuid, until);
            return false;
        }
        return true;
    }

    private SkillsUser getLoadedUser(UUID uuid) {
        try {
            AuraSkillsApi api = AuraSkillsApi.get();
            if (api == null) {
                return null;
            }
            SkillsUser user = api.getUser(uuid);
            return (user != null && user.isLoaded()) ? user : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isAuraSkillsPlacedBlock(Block block) {
        try {
            AuraSkillsBukkit bukkitApi = AuraSkillsBukkit.get();
            if (bukkitApi != null && bukkitApi.getRegions() != null) {
                return bukkitApi.getRegions().isPlacedBlock(block);
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static boolean isAxe(Material material) {
        if (material == null) {
            return false;
        }
        return switch (material) {
            case WOODEN_AXE, STONE_AXE, IRON_AXE, GOLDEN_AXE, DIAMOND_AXE, NETHERITE_AXE -> true;
            default -> false;
        };
    }

    public static int computeDurationSeconds(double rawValue) {
        return Math.max(1, (int) Math.round(rawValue));
    }

    public static int computeCooldownSeconds(double rawCooldown) {
        return Math.max(30, (int) Math.round(rawCooldown));
    }
}
