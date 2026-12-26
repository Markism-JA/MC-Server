package com.crossplaysmp.core.auth;

import com.crossplaysmp.core.CrossplayCorePlugin;

import fr.xephi.authme.api.v3.AuthMeApi;
import fr.xephi.authme.events.LoginEvent;
import fr.xephi.authme.events.LogoutEvent;
import fr.xephi.authme.events.RegisterEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.File;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hides unauthenticated players while they wait on the AuthMe sky login platform:
 * - Invisible to other players (via hidePlayer)
 * - Invisible to themselves (clean Invisibility potion effect without particles/icon)
 * - Keeps brand-new (unregistered) players on the same sky platform during registration
 * - Safely lands newly registered players on Overworld ground spawn after registration/login
 * Revealed cleanly on LoginEvent (covers /login, /register auto-login, and Bedrock FloodPass).
 */
public final class AuthMeLoginVisibilityListener implements Listener {
    private final CrossplayCorePlugin plugin;
    private final Set<UUID> hiddenPlayers = ConcurrentHashMap.newKeySet();
    private final Set<UUID> registeringPlayers = ConcurrentHashMap.newKeySet();

    public AuthMeLoginVisibilityListener(CrossplayCorePlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player joining = event.getPlayer();
        // Ensure the joining player cannot see anyone currently unauthenticated in the sky.
        for (UUID hiddenId : hiddenPlayers) {
            Player hidden = Bukkit.getPlayer(hiddenId);
            if (hidden != null && hidden.isOnline() && !hidden.getUniqueId().equals(joining.getUniqueId())) {
                joining.hidePlayer(plugin, hidden);
            }
        }

        if (!isAuthenticatedSafe(joining)) {
            if (!isRegisteredSafe(joining)) {
                registeringPlayers.add(joining.getUniqueId());
            }
            hideUnauthed(joining);
            ensureOnSkyPlatform(joining);
        }

        // Re-check 1 tick and 3 ticks later to handle async AuthMe / EssentialsSpawn ordering cleanly.
        for (long delay : new long[]{1L, 3L}) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!joining.isOnline()) {
                    return;
                }
                if (!isAuthenticatedSafe(joining)) {
                    if (!isRegisteredSafe(joining)) {
                        registeringPlayers.add(joining.getUniqueId());
                    }
                    hideUnauthed(joining);
                    ensureOnSkyPlatform(joining);
                } else {
                    reveal(joining);
                }
            }, delay);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAuthMeRegister(RegisterEvent event) {
        registeringPlayers.add(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAuthMeLogin(LoginEvent event) {
        Player player = event.getPlayer();
        if (Bukkit.isPrimaryThread()) {
            reveal(player);
        } else {
            Bukkit.getScheduler().runTask(plugin, () -> reveal(player));
        }

        // After AuthMe finishes its own teleportOnLogin, land brand-new players (or anyone still
        // standing on the sky barrier platform) safely on Overworld ground spawn.
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            boolean wasRegistering = registeringPlayers.remove(player.getUniqueId());
            if (!player.isOnline()) {
                return;
            }
            Location skySpawn = getAuthMeSkySpawn();
            if (wasRegistering || isOnSkyPlatform(player, skySpawn)) {
                World targetWorld = (skySpawn != null && skySpawn.getWorld() != null)
                        ? skySpawn.getWorld()
                        : player.getWorld();
                Location ground = getSafeGroundSpawn(targetWorld);
                player.setFallDistance(0f);
                player.teleport(ground);
            }
        }, 2L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAuthMeLogout(LogoutEvent event) {
        Player player = event.getPlayer();
        if (Bukkit.isPrimaryThread()) {
            hideUnauthed(player);
        } else {
            Bukkit.getScheduler().runTask(plugin, () -> hideUnauthed(player));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        registeringPlayers.remove(event.getPlayer().getUniqueId());
        reveal(event.getPlayer());
    }

    private void ensureOnSkyPlatform(Player player) {
        Location skySpawn = getAuthMeSkySpawn();
        if (skySpawn != null && !isOnSkyPlatform(player, skySpawn)) {
            player.setFallDistance(0f);
            player.teleport(skySpawn);
        }
    }

    private Location getAuthMeSkySpawn() {
        File pluginsDir = plugin.getDataFolder().getParentFile();
        if (pluginsDir == null) {
            return null;
        }
        File spawnFile = new File(pluginsDir, "AuthMe/spawn.yml");
        if (!spawnFile.isFile()) {
            return null;
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(spawnFile);
        String worldName = cfg.getString("spawn.world", "");
        if (worldName == null || worldName.isEmpty()) {
            return null;
        }
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            return null;
        }
        double y = cfg.getDouble("spawn.y", 0.0);
        if (y < 200.0) {
            return null;
        }
        double x = cfg.getDouble("spawn.x", 0.0);
        double z = cfg.getDouble("spawn.z", 0.0);
        float yaw = (float) cfg.getDouble("spawn.yaw", 0.0);
        float pitch = (float) cfg.getDouble("spawn.pitch", 0.0);
        return new Location(world, x, y, z, yaw, pitch);
    }

    private boolean isOnSkyPlatform(Player player, Location skySpawn) {
        if (skySpawn == null || skySpawn.getWorld() == null) {
            return false;
        }
        Location loc = player.getLocation();
        if (loc.getWorld() == null || !loc.getWorld().equals(skySpawn.getWorld())) {
            return false;
        }
        double dx = loc.getX() - skySpawn.getX();
        double dz = loc.getZ() - skySpawn.getZ();
        double horizDistSq = dx * dx + dz * dz;
        return Math.abs(loc.getY() - skySpawn.getY()) <= 5.0 && horizDistSq <= 36.0;
    }

    private Location getSafeGroundSpawn(World world) {
        Location worldSpawn = world.getSpawnLocation();
        int bx = worldSpawn.getBlockX();
        int bz = worldSpawn.getBlockZ();
        int topY = Math.min(250, world.getMaxHeight() - 2);
        int minY = world.getMinHeight();
        for (int y = topY; y >= minY; y--) {
            Block block = world.getBlockAt(bx, y, bz);
            Material type = block.getType();
            if (type.isSolid() && type != Material.BARRIER && !block.isPassable()) {
                return new Location(world, bx + 0.5, y + 1.0, bz + 0.5, worldSpawn.getYaw(), 0f);
            }
        }
        return worldSpawn;
    }

    private void hideUnauthed(Player player) {
        if (!player.isOnline() || isAuthenticatedSafe(player)) {
            return;
        }
        hiddenPlayers.add(player.getUniqueId());
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (!other.getUniqueId().equals(player.getUniqueId())) {
                other.hidePlayer(plugin, player);
            }
        }
        player.addPotionEffect(new PotionEffect(
                PotionEffectType.INVISIBILITY,
                PotionEffect.INFINITE_DURATION,
                0,
                false,
                false,
                false
        ));
    }

    private void reveal(Player player) {
        boolean wasHidden = hiddenPlayers.remove(player.getUniqueId());
        if (wasHidden) {
            player.removePotionEffect(PotionEffectType.INVISIBILITY);
        }
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (!other.getUniqueId().equals(player.getUniqueId())) {
                other.showPlayer(plugin, player);
            }
        }
    }

    private boolean isAuthenticatedSafe(Player player) {
        try {
            return AuthMeApi.getInstance().isAuthenticated(player);
        } catch (Throwable ignored) {
            return true;
        }
    }

    private boolean isRegisteredSafe(Player player) {
        try {
            return AuthMeApi.getInstance().isRegistered(player.getName());
        } catch (Throwable ignored) {
            return true;
        }
    }

    public void shutdown() {
        for (UUID id : Set.copyOf(hiddenPlayers)) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) {
                reveal(p);
            }
        }
        hiddenPlayers.clear();
        registeringPlayers.clear();
    }
}
