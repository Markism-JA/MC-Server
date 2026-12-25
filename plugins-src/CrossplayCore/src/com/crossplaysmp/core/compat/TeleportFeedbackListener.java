package com.crossplaysmp.core.compat;

import com.crossplaysmp.core.CrossplayCorePlugin;
import com.earth2me.essentials.AsyncTeleport;
import net.ess3.api.IUser;
import net.ess3.api.events.teleport.TeleportWarmupEvent;
import net.essentialsx.api.v2.events.TeleportWarmupCancelledEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class TeleportFeedbackListener implements Listener {
    private static final String BYPASS_TIMER_PERM = "essentials.teleport.timer.bypass";

    private final CrossplayCorePlugin plugin;
    private final Field timedTeleportField;
    private final Map<UUID, BukkitTask> activeTasks = new ConcurrentHashMap<>();

    public TeleportFeedbackListener(CrossplayCorePlugin plugin) {
        this.plugin = plugin;
        Field field = null;
        try {
            field = AsyncTeleport.class.getDeclaredField("timedTeleport");
            field.setAccessible(true);
        } catch (ReflectiveOperationException ex) {
            plugin.getLogger().warning("Could not reflect AsyncTeleport.timedTeleport: " + ex.getMessage());
        }
        this.timedTeleportField = field;
    }

    private boolean hasActiveTimedTeleport(IUser user) {
        if (timedTeleportField == null || user == null) {
            return false;
        }
        try {
            return timedTeleportField.get(user.getAsyncTeleport()) != null;
        } catch (IllegalAccessException | RuntimeException ex) {
            return false;
        }
    }

    private void cancelTask(UUID uuid) {
        BukkitTask task = activeTasks.remove(uuid);
        if (task != null) {
            task.cancel();
        }
    }

    public void shutdown() {
        for (UUID uuid : new ArrayList<>(activeWarmupsKeys())) {
            cancelTask(uuid);
        }
    }

    private ArrayList<UUID> activeWarmupsKeys() {
        return new ArrayList<>(activeTasks.keySet());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleportWarmup(TeleportWarmupEvent event) {
        if (timedTeleportField == null || event.getDelay() <= 0) {
            return;
        }
        final IUser user = event.getTeleportee() != null ? event.getTeleportee() : event.getTeleporter();
        if (user == null) {
            return;
        }
        final Player player = user.getBase();
        if (player == null || !player.isOnline() || player.hasPermission(BYPASS_TIMER_PERM)) {
            return;
        }

        final int totalSeconds = Math.max(1, (int) Math.round(event.getDelay()));
        final UUID uuid = player.getUniqueId();

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline() || !hasActiveTimedTeleport(user)) {
                return;
            }
            cancelTask(uuid);
            BukkitTask task = new BukkitRunnable() {
                int remaining = totalSeconds;

                @Override
                public void run() {
                    if (!player.isOnline() || !hasActiveTimedTeleport(user) || remaining <= 0) {
                        cancelTask(uuid);
                        return;
                    }
                    CrossplayCorePlugin.sendCountdownTick(player, null, remaining);
                    remaining--;
                }
            }.runTaskTimer(plugin, 0L, 20L);
            activeTasks.put(uuid, task);
        }, 1L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWarmupCancelled(TeleportWarmupCancelledEvent event) {
        Player player = event.getPlayer();
        if (player == null) {
            return;
        }
        BukkitTask removed = activeTasks.remove(player.getUniqueId());
        if (removed != null) {
            removed.cancel();
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    CrossplayCorePlugin.sendCancelled(player, "Teleport cancelled.");
                }
            });
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        BukkitTask removed = activeTasks.remove(player.getUniqueId());
        if (removed != null) {
            removed.cancel();
            CrossplayCorePlugin.sendComplete(player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        cancelTask(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        cancelTask(event.getEntity().getUniqueId());
    }
}
