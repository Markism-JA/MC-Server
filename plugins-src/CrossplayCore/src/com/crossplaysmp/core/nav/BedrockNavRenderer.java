package com.crossplaysmp.core.nav;

import com.crossplaysmp.core.CrossplayCoreConfig;
import com.crossplaysmp.core.CrossplayCorePlugin;
import me.jWaypoints.JWaypoints;
import me.jWaypoints.managers.NavigationManager;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.geysermc.floodgate.api.FloodgateApi;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.UUID;

public final class BedrockNavRenderer {
    private static final double MAX_PITCH_TAN = Math.tan(Math.toRadians(35.0));
    private static final double[] SHAFT_OFFSETS = {-0.55, -0.35, -0.15, 0.05, 0.25};
    private static final double[] TIP_OFFSETS = {0.45, 0.60};

    private static final Particle.DustOptions SHAFT_DUST = new Particle.DustOptions(Color.fromRGB(0x4ADE80), 1.3f);
    private static final Particle.DustOptions HEAD_DUST = new Particle.DustOptions(Color.fromRGB(0xFACC15), 1.5f);

    private final CrossplayCorePlugin plugin;
    private final JWaypoints jwp;
    private final Field activeNamesField;
    private BukkitTask task;

    public BedrockNavRenderer(CrossplayCorePlugin plugin, CrossplayCoreConfig config, JWaypoints jwp) {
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

        long intervalTicks = config.getBedrockNavIntervalTicks();
        this.task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 10L, intervalTicks);
    }

    private void tick() {
        FloodgateApi floodgate = FloodgateApi.getInstance();
        if (floodgate == null) {
            return;
        }
        NavigationManager nav = jwp.getNavigationManager();
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID uuid = player.getUniqueId();
            if (!floodgate.isFloodgatePlayer(uuid)) {
                continue;
            }
            if (!nav.hasActiveWaypoint(player)) {
                continue;
            }
            Location target = nav.getActiveWaypoint(player);
            if (target == null || target.getWorld() == null || !target.getWorld().equals(player.getWorld())) {
                continue;
            }
            renderForPlayer(player, target);
        }
    }

    private void renderForPlayer(Player player, Location target) {
        Location eye = player.getEyeLocation();
        double dx = (target.getX()) - eye.getX();
        double dy = (target.getY() + 0.5) - eye.getY();
        double dz = (target.getZ()) - eye.getZ();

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

        double yawRad = Math.toRadians(eye.getYaw());
        double fwdX = -Math.sin(yawRad);
        double fwdZ = Math.cos(yawRad);
        Vector origin = new Vector(
                eye.getX() + fwdX * 2.6,
                eye.getY() + 0.5,
                eye.getZ() + fwdZ * 2.6
        );

        // 1. In-world 3D glowing particle arrow (visible only to this Bedrock player)
        for (double off : SHAFT_OFFSETS) {
            spawnDot(player, origin.getX() + dir.getX() * off,
                    origin.getY() + dir.getY() * off,
                    origin.getZ() + dir.getZ() * off, SHAFT_DUST);
        }
        for (double off : TIP_OFFSETS) {
            spawnDot(player, origin.getX() + dir.getX() * off,
                    origin.getY() + dir.getY() * off,
                    origin.getZ() + dir.getZ() * off, HEAD_DUST);
        }
        // Arrowhead wings
        spawnWingPair(player, origin, dir, right, 0.30, 0.22);
        spawnWingPair(player, origin, dir, right, 0.12, 0.40);

        // 2. Live turning ActionBar directional arrow (yields to TP countdown / sort messages)
        if (CrossplayCorePlugin.hasPriorityActionBar(player.getUniqueId())) {
            return;
        }

        double targetYaw = Math.toDegrees(Math.atan2(-dx, dz));
        double delta = wrapDegrees(targetYaw - eye.getYaw());

        String arrow;
        String color;
        if (delta >= -22.5 && delta < 22.5) {
            arrow = "⬆";
            color = "#4ADE80";
        } else if (delta >= 22.5 && delta < 67.5) {
            arrow = "↗";
            color = "#FACC15";
        } else if (delta >= 67.5 && delta < 112.5) {
            arrow = "➡";
            color = "#FBBF24";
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
            color = "#FBBF24";
        } else {
            arrow = "↖";
            color = "#FACC15";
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
        player.sendActionBar(CrossplayCorePlugin.MM.deserialize(
                "<" + color + "><bold>" + arrow + "</bold></" + color + "> "
                        + "<aqua>" + CrossplayCorePlugin.escapeMiniMessage(name) + "</aqua> "
                        + "<dark_gray>•</dark_gray> <white>" + dist + "m</white>" + elev
        ));
    }

    private static void spawnWingPair(Player player, Vector origin, Vector dir, Vector right,
                                      double along, double spread) {
        double cx = origin.getX() + dir.getX() * along;
        double cy = origin.getY() + dir.getY() * along;
        double cz = origin.getZ() + dir.getZ() * along;
        spawnDot(player, cx + right.getX() * spread, cy + right.getY() * spread, cz + right.getZ() * spread, HEAD_DUST);
        spawnDot(player, cx - right.getX() * spread, cy - right.getY() * spread, cz - right.getZ() * spread, HEAD_DUST);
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
