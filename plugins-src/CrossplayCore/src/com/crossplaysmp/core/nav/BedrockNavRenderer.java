package com.crossplaysmp.core.nav;

import com.crossplaysmp.core.CrossplayCoreConfig;
import com.crossplaysmp.core.CrossplayCorePlugin;

import me.jWaypoints.JWaypoints;
import me.jWaypoints.handlers.ArrowRenderer;
import me.jWaypoints.managers.NavigationManager;
import me.jWaypoints.managers.PreferencesManager;
import me.jWaypoints.models.ArrowDesign;
import me.jWaypoints.models.PlayerPreferences;
import net.kyori.adventure.bossbar.BossBar;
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
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class BedrockNavRenderer {
    private static final double MAX_PITCH_TAN = Math.tan(Math.toRadians(35.0));
    private static final double FORWARD_DIST = 3.4;
    private static final double HEIGHT_OFFSET = 0.85;
    private static final double BOB_AMPLITUDE = 0.08;
    private static final float TINY_DUST_SIZE = 0.28f;

    private record BedrockStyle(
            String shape,
            Particle tip,
            Object tipData,
            Particle body,
            Object bodyData,
            Particle accent,
            Object accentData,
            boolean bob,
            boolean spin,
            boolean pulse
    ) {}

    private static final Particle.DustOptions REDSTONE_DUST = new Particle.DustOptions(Color.fromRGB(0xFF3030), TINY_DUST_SIZE);
    private static final Particle.DustOptions AMETHYST_DUST = new Particle.DustOptions(Color.fromRGB(0xC17BFF), TINY_DUST_SIZE);
    private static final Particle.DustOptions ENDER_DUST = new Particle.DustOptions(Color.fromRGB(0xD27BFF), TINY_DUST_SIZE);
    private static final Particle.DustOptions CHERRY_DUST = new Particle.DustOptions(Color.fromRGB(0xF48FB1), TINY_DUST_SIZE);

    private static final Map<String, BedrockStyle> STYLES = Map.ofEntries(
            Map.entry("standard", new BedrockStyle("chevron", Particle.END_ROD, null, Particle.SOUL_FIRE_FLAME, null, Particle.ELECTRIC_SPARK, null, false, false, true)),
            Map.entry("chevron", new BedrockStyle("chevron", Particle.END_ROD, null, Particle.ENCHANTED_HIT, null, Particle.SOUL_FIRE_FLAME, null, false, false, true)),
            Map.entry("compass", new BedrockStyle("needle", Particle.FLAME, null, Particle.WAX_OFF, null, Particle.WAX_ON, null, true, false, false)),
            Map.entry("diamond", new BedrockStyle("gem", Particle.END_ROD, null, Particle.SOUL_FIRE_FLAME, null, Particle.ELECTRIC_SPARK, null, false, true, false)),
            Map.entry("emerald", new BedrockStyle("gem", Particle.HAPPY_VILLAGER, null, Particle.SCRAPE, null, Particle.GLOW, null, true, false, false)),
            Map.entry("gold", new BedrockStyle("drill", Particle.FLAME, null, Particle.WAX_ON, null, Particle.SMALL_FLAME, null, false, true, false)),
            Map.entry("redstone", new BedrockStyle("chevron", Particle.SMALL_FLAME, null, Particle.DUST, REDSTONE_DUST, Particle.CRIT, null, false, false, true)),
            Map.entry("comet", new BedrockStyle("comet", Particle.END_ROD, null, Particle.WAX_OFF, null, Particle.GLOW, null, false, false, false)),
            Map.entry("frost", new BedrockStyle("classic", Particle.END_ROD, null, Particle.SNOWFLAKE, null, Particle.WAX_OFF, null, true, false, false)),
            Map.entry("inferno", new BedrockStyle("wave", Particle.FLAME, null, Particle.SMALL_FLAME, null, Particle.FLAME, null, false, false, false)),
            Map.entry("amethyst", new BedrockStyle("gem", Particle.ELECTRIC_SPARK, null, Particle.DUST, AMETHYST_DUST, Particle.WAX_OFF, null, true, true, false)),
            Map.entry("ender", new BedrockStyle("chevron", Particle.END_ROD, null, Particle.DUST, ENDER_DUST, Particle.PORTAL, null, true, false, true)),
            Map.entry("cherry", new BedrockStyle("classic", Particle.WAX_OFF, null, Particle.CHERRY_LEAVES, null, Particle.DUST, CHERRY_DUST, true, false, false)),
            Map.entry("sculk", new BedrockStyle("wave", Particle.SOUL_FIRE_FLAME, null, Particle.GLOW, null, Particle.SCULK_SOUL, null, false, false, false)),
            Map.entry("classic", new BedrockStyle("classic", Particle.END_ROD, null, Particle.SOUL_FIRE_FLAME, null, Particle.WAX_OFF, null, true, false, false))
    );

    private static final BedrockStyle DEFAULT_STYLE = STYLES.get("standard");

    private final CrossplayCorePlugin plugin;
    private final JWaypoints jwp;
    private final Field activeNamesField;
    private final Field arrowPartsField;
    private final Field distanceBarsField;
    private final ArrowRenderer arrowRenderer;
    private BukkitTask task;
    private int tickCounter;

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

        Field partsField = null;
        try {
            partsField = NavigationManager.class.getDeclaredField("playerArrowParts");
            partsField.setAccessible(true);
        } catch (ReflectiveOperationException ex) {
            plugin.getLogger().warning("Could not reflect NavigationManager.playerArrowParts: " + ex.getMessage());
        }
        this.arrowPartsField = partsField;

        Field barsField = null;
        try {
            barsField = NavigationManager.class.getDeclaredField("distanceBars");
            barsField.setAccessible(true);
        } catch (ReflectiveOperationException ex) {
            plugin.getLogger().warning("Could not reflect NavigationManager.distanceBars: " + ex.getMessage());
        }
        this.distanceBarsField = barsField;

        this.arrowRenderer = reflectArrowRenderer(jwp);

        long intervalTicks = config.getBedrockNavIntervalTicks();
        this.task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 10L, intervalTicks);
    }

    private ArrowRenderer reflectArrowRenderer(JWaypoints jwp) {
        try {
            Field f = NavigationManager.class.getDeclaredField("arrowRenderer");
            f.setAccessible(true);
            Object val = f.get(jwp.getNavigationManager());
            if (val instanceof ArrowRenderer renderer) {
                return renderer;
            }
        } catch (ReflectiveOperationException ignored) {
        }
        try {
            Field f = JWaypoints.class.getDeclaredField("arrowRenderer");
            f.setAccessible(true);
            Object val = f.get(jwp);
            if (val instanceof ArrowRenderer renderer) {
                return renderer;
            }
        } catch (ReflectiveOperationException ex) {
            plugin.getLogger().warning("Could not reflect JWaypoints ArrowRenderer: " + ex.getMessage());
        }
        return null;
    }

    private void tick() {
        FloodgateApi floodgate = FloodgateApi.getInstance();
        if (floodgate == null) {
            return;
        }
        tickCounter++;
        boolean updateActionBar = (tickCounter % 2 == 0);
        boolean renderArrow = (tickCounter % 5 == 0);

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
            renderForPlayer(player, target, renderArrow, updateActionBar);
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

    private BedrockStyle resolveStyle(Player player) {
        String designName = null;
        try {
            PreferencesManager pm = jwp.getPreferencesManager();
            if (pm != null) {
                PlayerPreferences prefs = pm.getPreferences(player);
                if (prefs != null && prefs.getArrowDesign() != null && !prefs.getArrowDesign().isBlank()) {
                    designName = prefs.getArrowDesign();
                } else {
                    designName = pm.getDefaultArrowDesign();
                }
            }
        } catch (Throwable ignored) {
        }
        if (designName == null || designName.isBlank()) {
            return DEFAULT_STYLE;
        }

        String key = designName.trim().toLowerCase(Locale.ROOT);
        BedrockStyle mapped = STYLES.get(key);
        if (mapped != null) {
            return mapped;
        }

        // Smart fallback for custom designs added to designs.yml
        if (arrowRenderer != null) {
            try {
                ArrowDesign design = arrowRenderer.getDesign(designName);
                if (design != null) {
                    String shape = design.getShape() != null ? design.getShape().toLowerCase(Locale.ROOT) : "classic";
                    String anim = design.getAnimation() != null ? design.getAnimation().toLowerCase(Locale.ROOT) : "";
                    boolean bob = anim.contains("bob");
                    boolean spin = anim.contains("spin");
                    boolean pulse = anim.contains("pulse");

                    Particle.DustOptions dust = null;
                    if (design.getGlowColor() != null) {
                        dust = new Particle.DustOptions(design.getGlowColor(), TINY_DUST_SIZE);
                    }
                    Particle accent = resolveSafeParticle(design.getParticleEffect(), Particle.ELECTRIC_SPARK);
                    Particle body = dust != null ? Particle.DUST : Particle.SOUL_FIRE_FLAME;
                    return new BedrockStyle(shape, Particle.END_ROD, null, body, dust, accent, null, bob, spin, pulse);
                }
            } catch (Throwable ignored) {
            }
        }
        return DEFAULT_STYLE;
    }

    private static Particle resolveSafeParticle(String name, Particle fallback) {
        if (name == null || name.isBlank() || name.equalsIgnoreCase("none") || name.equalsIgnoreCase("dust")) {
            return fallback;
        }
        try {
            Particle p = Particle.valueOf(name.trim().toUpperCase(Locale.ROOT));
            if (p.getDataType() == Void.class) {
                return p;
            }
        } catch (IllegalArgumentException ignored) {
        }
        return fallback;
    }

    private void renderForPlayer(Player player, Location target, boolean renderArrow, boolean updateActionBar) {
        Location eye = player.getEyeLocation();
        double dx = target.getX() - eye.getX();
        double dy = (target.getY() + 0.5) - eye.getY();
        double dz = target.getZ() - eye.getZ();

        double targetYaw = Math.toDegrees(Math.atan2(-dx, dz));
        double delta = wrapDegrees(targetYaw - eye.getYaw());

        if (renderArrow) {
            double horiz = Math.hypot(dx, dz);
            double clampedDy = horiz > 1e-4
                    ? Math.max(-horiz * MAX_PITCH_TAN, Math.min(horiz * MAX_PITCH_TAN, dy))
                    : (dy >= 0 ? 1.0 : -1.0);

            Vector dir = new Vector(dx, clampedDy, dz);
            if (dir.lengthSquared() >= 1e-6) {
                dir.normalize();
                Vector right = new Vector(-dir.getZ(), 0.0, dir.getX());
                if (right.lengthSquared() < 1e-6) {
                    right = new Vector(1.0, 0.0, 0.0);
                } else {
                    right.normalize();
                }
                Vector up = right.clone().crossProduct(dir);
                if (up.lengthSquared() < 1e-6) {
                    up = new Vector(0.0, 1.0, 0.0);
                } else {
                    up.normalize();
                }

                BedrockStyle style = resolveStyle(player);
                double phase = tickCounter * 0.25;
                double bobOffset = style.bob() ? Math.sin(phase) * BOB_AMPLITUDE : 0.0;

                double yawRad = Math.toRadians(eye.getYaw());
                double fwdX = -Math.sin(yawRad);
                double fwdZ = Math.cos(yawRad);
                Vector origin = new Vector(
                        eye.getX() + fwdX * FORWARD_DIST,
                        eye.getY() + HEIGHT_OFFSET + bobOffset,
                        eye.getZ() + fwdZ * FORWARD_DIST
                );

                spawnShape(player, origin, dir, right, up, style, phase);

                // Crisp single target-lock sparkle when facing the waypoint
                if (Math.abs(delta) <= 18.0) {
                    spawnPoint(player, origin, dir, right, up, 0.65, 0.0, 0.0, Particle.HAPPY_VILLAGER, null);
                }
            }
        }

        // 2. Keep JWaypoints BossBar pure ASCII on Bedrock so it never forces thin Unicode font,
        //    and send the styled turning ActionBar arrow (updates every 4 ticks).
        if (!updateActionBar) {
            return;
        }

        int dist = (int) Math.round(player.getLocation().distance(target));
        String name = getActiveName(player.getUniqueId());
        updateBedrockBossBar(player, name, dist);

        if (CrossplayCorePlugin.hasPriorityActionBar(player.getUniqueId())) {
            return;
        }

        String arrow;
        String color;
        if (Math.abs(delta) <= 18.0) {
            arrow = "⬆";
            color = "#34D399";
        } else if (delta >= -22.5 && delta < 22.5) {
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

        int dyBlocks = target.getBlockY() - player.getLocation().getBlockY();
        String elev = "";
        if (dyBlocks >= 3) {
            elev = "   <yellow>▲ " + dyBlocks + "m</yellow>";
        } else if (dyBlocks <= -3) {
            elev = "   <aqua>▼ " + Math.abs(dyBlocks) + "m</aqua>";
        }

        player.sendActionBar(CrossplayCorePlugin.MM.deserialize(
                "<" + color + "><bold>" + arrow + "</bold></" + color + ">  "
                        + "<white><bold>" + CrossplayCorePlugin.escapeMiniMessage(name) + "</bold></white>"
                        + "   <aqua>" + dist + "m</aqua>" + elev
        ));
    }

    @SuppressWarnings("unchecked")
    private void updateBedrockBossBar(Player player, String name, int dist) {
        if (distanceBarsField == null) {
            return;
        }
        try {
            Object raw = distanceBarsField.get(jwp.getNavigationManager());
            if (raw instanceof Map<?, ?> map) {
                Object entry = map.get(player.getUniqueId());
                if (entry instanceof BossBar bar) {
                    String safeName = sanitizeAscii(name);
                    bar.name(CrossplayCorePlugin.MM.deserialize(
                            "<aqua><bold>WAYPOINT</bold></aqua>  <dark_gray>|</dark_gray>  <white><bold>"
                                    + CrossplayCorePlugin.escapeMiniMessage(safeName)
                                    + "</bold></white>  <dark_gray>|</dark_gray>  <yellow>" + dist + "m</yellow>"
                    ));
                }
            }
        } catch (IllegalAccessException | RuntimeException ignored) {
        }
    }

    private static String sanitizeAscii(String raw) {
        if (raw == null || raw.isBlank()) {
            return "Waypoint";
        }
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c >= 0x20 && c <= 0x7E) {
                sb.append(c);
            }
        }
        String out = sb.toString().trim();
        return out.isEmpty() ? "Waypoint" : out;
    }

    private void spawnShape(Player player, Vector origin, Vector dir, Vector right, Vector up,
                            BedrockStyle style, double phase) {
        switch (style.shape()) {
            case "chevron" -> {
                boolean frontActive = !style.pulse() || ((tickCounter / 5) % 2 == 1);
                Particle rearP = frontActive ? style.accent() : style.tip();
                Object rearD = frontActive ? style.accentData() : style.tipData();
                Particle frontP = frontActive ? style.tip() : style.body();
                Object frontD = frontActive ? style.tipData() : style.bodyData();
                Particle frontWingP = frontActive ? style.body() : style.accent();
                Object frontWingD = frontActive ? style.bodyData() : style.accentData();

                // Rear V-chevron (apex at -0.30)
                spawnPoint(player, origin, dir, right, up, -0.30, 0.0, 0.0, rearP, rearD);
                spawnWing(player, origin, dir, right, up, -0.50, 0.24, style.accent(), style.accentData());
                spawnWing(player, origin, dir, right, up, -0.70, 0.48, style.accent(), style.accentData());

                // Front V-chevron (apex at +0.35)
                spawnPoint(player, origin, dir, right, up, 0.35, 0.0, 0.0, frontP, frontD);
                spawnWing(player, origin, dir, right, up, 0.15, 0.24, frontWingP, frontWingD);
                spawnWing(player, origin, dir, right, up, -0.05, 0.48, frontWingP, frontWingD);
            }
            case "needle" -> {
                spawnPoint(player, origin, dir, right, up, 0.68, 0.0, 0.0, style.tip(), style.tipData());
                spawnWing(player, origin, dir, right, up, 0.32, 0.16, style.tip(), style.tipData());
                spawnPoint(player, origin, dir, right, up, 0.0, 0.0, 0.0, style.accent(), style.accentData());
                spawnWing(player, origin, dir, right, up, 0.0, 0.26, style.body(), style.bodyData());
                spawnWing(player, origin, dir, right, up, -0.32, 0.16, style.body(), style.bodyData());
                spawnPoint(player, origin, dir, right, up, -0.68, 0.0, 0.0, style.body(), style.bodyData());
            }
            case "gem" -> {
                // Shaft + sharp tip
                spawnPoint(player, origin, dir, right, up, -0.65, 0.0, 0.0, style.accent(), style.accentData());
                spawnPoint(player, origin, dir, right, up, -0.35, 0.0, 0.0, style.accent(), style.accentData());
                spawnPoint(player, origin, dir, right, up, -0.05, 0.0, 0.0, style.accent(), style.accentData());
                spawnPoint(player, origin, dir, right, up, 0.65, 0.0, 0.0, style.tip(), style.tipData());

                // 4-point rotating diamond ring around the shaft
                double angle = style.spin() ? phase : 0.0;
                double radius = 0.26;
                for (int i = 0; i < 4; i++) {
                    double a = angle + i * (Math.PI / 2.0);
                    spawnPoint(player, origin, dir, right, up, 0.28,
                            Math.cos(a) * radius, Math.sin(a) * radius,
                            style.body(), style.bodyData());
                }
            }
            case "comet" -> {
                spawnPoint(player, origin, dir, right, up, 0.55, 0.0, 0.0, style.tip(), style.tipData());
                spawnWing(player, origin, dir, right, up, 0.38, 0.14, style.tip(), style.tipData());
                spawnPoint(player, origin, dir, right, up, 0.12, 0.0, 0.0, style.body(), style.bodyData());
                spawnPoint(player, origin, dir, right, up, -0.18, 0.0, 0.0, style.body(), style.bodyData());
                spawnPoint(player, origin, dir, right, up, -0.48, 0.0, 0.0, style.accent(), style.accentData());
                spawnPoint(player, origin, dir, right, up, -0.78, 0.0, 0.0, style.accent(), style.accentData());
            }
            case "drill" -> {
                // Shaft + tip + collar
                spawnPoint(player, origin, dir, right, up, -0.55, 0.0, 0.0, style.body(), style.bodyData());
                spawnPoint(player, origin, dir, right, up, -0.20, 0.0, 0.0, style.body(), style.bodyData());
                spawnPoint(player, origin, dir, right, up, 0.15, 0.0, 0.0, style.body(), style.bodyData());
                spawnPoint(player, origin, dir, right, up, 0.60, 0.0, 0.0, style.tip(), style.tipData());
                spawnWing(player, origin, dir, right, up, 0.35, 0.22, style.tip(), style.tipData());

                // 2 orbiting sparks spiraling around the shaft
                double radius = 0.28;
                double a1 = phase * 1.4;
                double a2 = a1 + Math.PI;
                spawnPoint(player, origin, dir, right, up, 0.05,
                        Math.cos(a1) * radius, Math.sin(a1) * radius,
                        style.accent(), style.accentData());
                spawnPoint(player, origin, dir, right, up, -0.35,
                        Math.cos(a2) * radius, Math.sin(a2) * radius,
                        style.accent(), style.accentData());
            }
            case "wave" -> {
                double[] xs = {-0.70, -0.42, -0.14, 0.14};
                for (int i = 0; i < xs.length; i++) {
                    double sway = Math.sin(phase - i * 1.1) * 0.22;
                    Particle p = (i == 0) ? style.accent() : style.body();
                    Object d = (i == 0) ? style.accentData() : style.bodyData();
                    spawnPoint(player, origin, dir, right, up, xs[i], sway, 0.0, p, d);
                }
                spawnPoint(player, origin, dir, right, up, 0.58, 0.0, 0.0, style.tip(), style.tipData());
                spawnWing(player, origin, dir, right, up, 0.34, 0.28, style.tip(), style.tipData());
            }
            default -> { // "classic"
                spawnPoint(player, origin, dir, right, up, -0.65, 0.0, 0.0, style.body(), style.bodyData());
                spawnPoint(player, origin, dir, right, up, -0.30, 0.0, 0.0, style.body(), style.bodyData());
                spawnPoint(player, origin, dir, right, up, 0.05, 0.0, 0.0, style.body(), style.bodyData());
                spawnPoint(player, origin, dir, right, up, 0.60, 0.0, 0.0, style.tip(), style.tipData());
                spawnWing(player, origin, dir, right, up, 0.34, 0.26, style.body(), style.bodyData());
                spawnWing(player, origin, dir, right, up, 0.10, 0.50, style.body(), style.bodyData());
                spawnWing(player, origin, dir, right, up, -0.78, 0.16, style.accent(), style.accentData());
            }
        }
    }

    private static void spawnWing(Player player, Vector origin, Vector dir, Vector right, Vector up,
                                  double along, double spread, Particle particle, Object data) {
        spawnPoint(player, origin, dir, right, up, along, spread, 0.0, particle, data);
        spawnPoint(player, origin, dir, right, up, along, -spread, 0.0, particle, data);
    }

    private static void spawnPoint(Player player, Vector origin, Vector dir, Vector right, Vector up,
                                   double along, double side, double lift, Particle particle, Object data) {
        double x = origin.getX() + dir.getX() * along + right.getX() * side + up.getX() * lift;
        double y = origin.getY() + dir.getY() * along + right.getY() * side + up.getY() * lift;
        double z = origin.getZ() + dir.getZ() * along + right.getZ() * side + up.getZ() * lift;
        if (particle.getDataType() == Particle.DustOptions.class) {
            if (data instanceof Particle.DustOptions dust) {
                player.spawnParticle(particle, x, y, z, 1, 0.0, 0.0, 0.0, 0.0, dust);
            }
        } else {
            player.spawnParticle(particle, x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
        }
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
