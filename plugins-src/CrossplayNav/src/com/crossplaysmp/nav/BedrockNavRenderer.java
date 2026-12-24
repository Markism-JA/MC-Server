package com.crossplaysmp.nav;

import me.jWaypoints.JWaypoints;
import me.jWaypoints.managers.NavigationManager;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.geysermc.floodgate.api.FloodgateApi;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class BedrockNavRenderer {
    private static final double MAX_PITCH_TAN = Math.tan(Math.toRadians(35.0));

    // Three sleek stacked chevrons (rear -> middle -> front tip)
    private static final double[] CHEVRON_OFFSETS = {-0.26, 0.0, 0.26};
    private static final double WING_MID_SPREAD = 0.11;
    private static final double WING_MID_BACK = 0.075;
    private static final double WING_OUT_SPREAD = 0.22;
    private static final double WING_OUT_BACK = 0.15;

    // Cohesive holographic cyan/aqua/white palette + mint-emerald target lock
    private static final Particle.DustOptions CHEVRON_REAR = new Particle.DustOptions(Color.fromRGB(0x0284C7), 0.55f);
    private static final Particle.DustOptions CHEVRON_MID = new Particle.DustOptions(Color.fromRGB(0x38BDF8), 0.60f);
    private static final Particle.DustOptions CHEVRON_PULSE = new Particle.DustOptions(Color.fromRGB(0xF0F9FF), 0.72f);
    private static final Particle.DustOptions CHEVRON_LOCK = new Particle.DustOptions(Color.fromRGB(0x34D399), 0.68f);
    private static final Particle.DustOptions CHEVRON_LOCK_PULSE = new Particle.DustOptions(Color.fromRGB(0xD1FAE5), 0.72f);

    private final CrossplayNavPlugin plugin;
    private final JWaypoints jwp;
    private final Field activeNamesField;
    private final Field arrowPartsField;
    private BukkitTask task;
    private int tickCounter;

    public BedrockNavRenderer(CrossplayNavPlugin plugin, JWaypoints jwp) {
        this.plugin = plugin;
        this.jwp = jwp;

        Field namesField = null;
        try {
            namesField = NavigationManager.class.getDeclaredField("activeWaypointNames");
            namesField.setAccessible(true);
        } catch (ReflectiveOperationException ex) {
            plugin.getLogger().warning("Could not reflect NavigationManager.activeWaypointNames: " + ex.getMessage());
        }
        this.activeNamesField = namesField;

        Field partsField = null;
        try {
            partsField = NavigationManager.class.getDeclaredField("playerArrowParts");
            partsField.setAccessible(true);
        } catch (ReflectiveOperationException ex) {
            plugin.getLogger().warning("Could not reflect NavigationManager.playerArrowParts: " + ex.getMessage());
        }
        this.arrowPartsField = partsField;

        this.task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 10L, 2L);
    }

    private void tick() {
        FloodgateApi floodgate = FloodgateApi.getInstance();
        if (floodgate == null) {
            return;
        }
        tickCounter++;
        boolean updateActionBar = (tickCounter % 2 == 0);
        int pulseIdx = (tickCounter / 3) % CHEVRON_OFFSETS.length;

        NavigationManager nav = jwp.getNavigationManager();
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID uuid = player.getUniqueId();
            if (!floodgate.isFloodgatePlayer(uuid)) {
                continue;
            }
            if (!nav.hasActiveWaypoint(player)) {
                continue;
            }
            hideJwpDisplays(player);
            Location target = nav.getActiveWaypoint(player);
            if (target == null || target.getWorld() == null || !target.getWorld().equals(player.getWorld())) {
                continue;
            }
            renderForPlayer(player, target, pulseIdx, updateActionBar);
        }
    }

    @SuppressWarnings("unchecked")
    private void hideJwpDisplays(Player player) {
        if (arrowPartsField == null) {
            return;
        }
        try {
            Object raw = arrowPartsField.get(jwp.getNavigationManager());
            if (raw instanceof Map<?, ?> map) {
                Object entry = map.get(player.getUniqueId());
                if (entry instanceof List<?> displays) {
                    for (Object obj : displays) {
                        if (obj instanceof Display display && player.canSee(display)) {
                            player.hideEntity(plugin, display);
                        }
                    }
                }
            }
        } catch (IllegalAccessException | RuntimeException ignored) {
        }
    }

    private void renderForPlayer(Player player, Location target, int pulseIdx, boolean updateActionBar) {
        Location eye = player.getEyeLocation();
        double dx = target.getX() - eye.getX();
        double dy = (target.getY() + 0.5) - eye.getY();
        double dz = target.getZ() - eye.getZ();

        double horiz = Math.hypot(dx, dz);
        double clampedDy = horiz > 1e-4
                ? Math.max(-horiz * MAX_PITCH_TAN, Math.min(horiz * MAX_PITCH_TAN, dy))
                : (dy >= 0 ? 1.0 : -1.0);

        Vector dir = new Vector(dx, clampedDy, dz);
        if (dir.lengthSquared() < 1e-6) {
            return;
        }
        dir.normalize();

        Vector right = new Vector(-dir.getZ(), 0.0, dir.getX());
        if (right.lengthSquared() < 1e-6) {
            right = new Vector(1.0, 0.0, 0.0);
        } else {
            right.normalize();
        }

        double targetYaw = Math.toDegrees(Math.atan2(-dx, dz));
        double delta = wrapDegrees(targetYaw - eye.getYaw());
        boolean locked = Math.abs(delta) <= 18.0;

        double yawRad = Math.toRadians(eye.getYaw());
        double fwdX = -Math.sin(yawRad);
        double fwdZ = Math.cos(yawRad);
        Vector origin = new Vector(
                eye.getX() + fwdX * 2.35,
                eye.getY() + 0.38,
                eye.getZ() + fwdZ * 2.35
        );

        // 1. Sleek 3D pulsing chevron (>>>) visible only to this Bedrock player
        for (int i = 0; i < CHEVRON_OFFSETS.length; i++) {
            double along = CHEVRON_OFFSETS[i];
            boolean isPulse = (i == pulseIdx);
            boolean isTip = (i == CHEVRON_OFFSETS.length - 1);

            Particle.DustOptions dust;
            if (isTip && locked) {
                dust = isPulse ? CHEVRON_LOCK_PULSE : CHEVRON_LOCK;
            } else if (isPulse) {
                dust = CHEVRON_PULSE;
            } else if (i == 0) {
                dust = CHEVRON_REAR;
            } else {
                dust = CHEVRON_MID;
            }
            spawnChevron(player, origin, dir, right, along, dust);
        }

        // 2. Live turning ActionBar directional arrow (updates every 4 ticks; yields to priority messages)
        if (!updateActionBar || CrossplayNavPlugin.hasPriorityActionBar(player.getUniqueId())) {
            return;
        }

        String arrow;
        String color;
        if (delta >= -22.5 && delta < 22.5) {
            arrow = "⬆";
            color = "#34D399";
        } else if (delta >= 22.5 && delta < 67.5) {
            arrow = "↗";
            color = "#38BDF8";
        } else if (delta >= 67.5 && delta < 112.5) {
            arrow = "➡";
            color = "#FACC15";
        } else if (delta >= 112.5 && delta < 157.5) {
            arrow = "↘";
            color = "#FB923C";
        } else if (delta >= 157.5 || delta < -157.5) {
            arrow = "⬇";
            color = "#F87171";
        } else if (delta >= -157.5 && delta < -112.5) {
            arrow = "↙";
            color = "#FB923C";
        } else if (delta >= -112.5 && delta < -67.5) {
            arrow = "⬅";
            color = "#FACC15";
        } else {
            arrow = "↖";
            color = "#38BDF8";
        }

        int dist = (int) Math.round(player.getLocation().distance(target));
        int dyBlocks = target.getBlockY() - player.getLocation().getBlockY();
        String elev = "";
        if (dyBlocks >= 3) {
            elev = " <dark_gray>•</dark_gray> <yellow>▲ +" + dyBlocks + "y</yellow>";
        } else if (dyBlocks <= -3) {
            elev = " <dark_gray>•</dark_gray> <aqua>▼ " + dyBlocks + "y</aqua>";
        }

        String name = getActiveName(player.getUniqueId());
        player.sendActionBar(CrossplayNavPlugin.MM.deserialize(
                "<" + color + "><bold>" + arrow + "</bold></" + color + "> "
                        + "<aqua>" + CrossplayNavPlugin.escapeMiniMessage(name) + "</aqua> "
                        + "<dark_gray>•</dark_gray> <white>" + dist + "m</white>" + elev
        ));
    }

    private static void spawnChevron(Player player, Vector origin, Vector dir, Vector right,
                                     double apexAlong, Particle.DustOptions dust) {
        double ax = origin.getX() + dir.getX() * apexAlong;
        double ay = origin.getY() + dir.getY() * apexAlong;
        double az = origin.getZ() + dir.getZ() * apexAlong;
        spawnDot(player, ax, ay, az, dust);

        spawnWingPair(player, origin, dir, right, apexAlong - WING_MID_BACK, WING_MID_SPREAD, dust);
        spawnWingPair(player, origin, dir, right, apexAlong - WING_OUT_BACK, WING_OUT_SPREAD, dust);
    }

    private static void spawnWingPair(Player player, Vector origin, Vector dir, Vector right,
                                      double along, double spread, Particle.DustOptions dust) {
        double cx = origin.getX() + dir.getX() * along;
        double cy = origin.getY() + dir.getY() * along;
        double cz = origin.getZ() + dir.getZ() * along;
        spawnDot(player, cx + right.getX() * spread, cy + right.getY() * spread, cz + right.getZ() * spread, dust);
        spawnDot(player, cx - right.getX() * spread, cy - right.getY() * spread, cz - right.getZ() * spread, dust);
    }

    private static void spawnDot(Player player, double x, double y, double z, Particle.DustOptions dust) {
        player.spawnParticle(Particle.DUST, x, y, z, 1, 0.0, 0.0, 0.0, 0.0, dust);
    }

    @SuppressWarnings("unchecked")
    private String getActiveName(UUID uuid) {
        if (activeNamesField == null) {
            return "Waypoint";
        }
        try {
            Object raw = activeNamesField.get(jwp.getNavigationManager());
            if (raw instanceof Map<?, ?> map) {
                Object val = map.get(uuid);
                if (val instanceof String s && !s.isBlank()) {
                    return s;
                }
            }
        } catch (IllegalAccessException | RuntimeException ignored) {
        }
        return "Waypoint";
    }

    private static double wrapDegrees(double deg) {
        double d = deg % 360.0;
        if (d > 180.0) {
            d -= 360.0;
        } else if (d <= -180.0) {
            d += 360.0;
        }
        return d;
    }

    public void shutdown() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }
}
