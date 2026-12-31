package com.crossplaysmp.core.compat;

import com.crossplaysmp.core.CrossplayCoreConfig;
import com.destroystokyo.paper.event.entity.PreSpawnerSpawnEvent;
import org.bukkit.Location;
import org.bukkit.entity.Animals;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

/**
 * Deactivates mob spawners when artificial block light (torches, redstone lamps, etc.)
 * reaches the configured threshold at the spawner or spawn location, so farms can be
 * toggled on and off with light. Optionally skips vanilla light-requiring passive animals.
 */
public final class SpawnerLightControlListener implements Listener {
    private final boolean enabled;
    private final int minBlockLight;
    private final boolean skipLightRequiringAnimals;

    public SpawnerLightControlListener(CrossplayCoreConfig config) {
        this.enabled = config.isSpawnerLightDeactivateEnabled();
        this.minBlockLight = config.getSpawnerDeactivateMinBlockLight();
        this.skipLightRequiringAnimals = config.isSpawnerSkipLightRequiringAnimals();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPreSpawnerSpawn(PreSpawnerSpawnEvent event) {
        if (!enabled) {
            return;
        }
        if (skipLightRequiringAnimals && isLightRequiringAnimal(event.getType())) {
            return;
        }

        Location spawnerLoc = event.getSpawnerLocation();
        if (spawnerLoc != null && spawnerLoc.getWorld() != null
                && shouldDeactivate(spawnerLoc.getBlock().getLightFromBlocks(), minBlockLight)) {
            event.setCancelled(true);
            event.setShouldAbortSpawn(true);
            return;
        }

        Location spawnLoc = event.getSpawnLocation();
        if (spawnLoc != null && spawnLoc.getWorld() != null
                && shouldDeactivate(spawnLoc.getBlock().getLightFromBlocks(), minBlockLight)) {
            event.setCancelled(true);
        }
    }

    public static boolean shouldDeactivate(int blockLight, int minBlockLight) {
        return blockLight >= minBlockLight;
    }

    public static boolean isLightRequiringAnimal(EntityType type) {
        if (type == null || type == EntityType.AXOLOTL || type == EntityType.STRIDER) {
            return false;
        }
        Class<? extends Entity> cls = type.getEntityClass();
        return cls != null && Animals.class.isAssignableFrom(cls);
    }
}
