package com.crossplaysmp.core.nav;

import com.crossplaysmp.core.CrossplayCorePlugin;
import me.jWaypoints.JWaypoints;
import me.jWaypoints.handlers.ArrowRenderer;
import me.jWaypoints.managers.GUIManager;
import me.jWaypoints.managers.NavigationManager;
import me.jWaypoints.managers.PreferencesManager;
import me.jWaypoints.managers.WaypointManager;
import me.jWaypoints.models.ArrowDesign;
import me.jWaypoints.models.PlayerPreferences;
import me.jWaypoints.models.Waypoint;
import me.jWaypoints.storage.Database;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Centralized adapter over JWaypoints 1.8.1's internal managers, which are private fields
 * on {@link JWaypoints} rather than public getters.
 */
public final class JWaypointsBridge {
    private static final String SESSION_CLASS_NAME = "me.jWaypoints.managers.NavigationManager$Session";

    private final JWaypoints jwp;
    private final WaypointManager waypointManager;
    private final NavigationManager navigationManager;
    private final PreferencesManager preferencesManager;
    private final GUIManager guiManager;
    private final ArrowRenderer arrowRenderer;

    private final Field sessionsField;
    private final Field sessionArrowField;
    private final Field defaultsField;
    private final Map<String, Material> soundIcons;
    private final Map<String, Material> particleIcons;

    @SuppressWarnings("unchecked")
    public JWaypointsBridge(CrossplayCorePlugin plugin, JWaypoints jwp) {
        this.jwp = jwp;

        this.waypointManager = reflectField(JWaypoints.class, jwp, "waypointManager", WaypointManager.class, plugin, true);
        this.navigationManager = reflectField(JWaypoints.class, jwp, "navigationManager", NavigationManager.class, plugin, true);
        this.preferencesManager = reflectField(JWaypoints.class, jwp, "preferencesManager", PreferencesManager.class, plugin, true);
        this.guiManager = reflectField(JWaypoints.class, jwp, "guiManager", GUIManager.class, plugin, true);
        this.arrowRenderer = reflectField(JWaypoints.class, jwp, "arrowRenderer", ArrowRenderer.class, plugin, true);

        this.sessionsField = findField(NavigationManager.class, "sessions", plugin, false);
        this.sessionArrowField = findSessionArrowField(plugin);
        this.defaultsField = findField(PreferencesManager.class, "defaults", plugin, false);

        Map<String, Material> sIcons = (guiManager != null)
                ? reflectField(GUIManager.class, guiManager, "soundIcons", Map.class, plugin, false)
                : null;
        Map<String, Material> pIcons = (guiManager != null)
                ? reflectField(GUIManager.class, guiManager, "particleIcons", Map.class, plugin, false)
                : null;
        this.soundIcons = sIcons != null ? sIcons : Collections.emptyMap();
        this.particleIcons = pIcons != null ? pIcons : Collections.emptyMap();
    }

    public boolean isHooked() {
        return waypointManager != null
                && navigationManager != null
                && preferencesManager != null
                && guiManager != null
                && arrowRenderer != null;
    }

    /**
     * Checks that all required and optional JWaypoints 1.8.1 internal fields exist.
     * Returns an empty list when the runtime layout matches expectations.
     */
    public static List<String> verifyFieldLayout() {
        List<String> missing = new ArrayList<>();
        checkField(JWaypoints.class, "waypointManager", missing);
        checkField(JWaypoints.class, "navigationManager", missing);
        checkField(JWaypoints.class, "preferencesManager", missing);
        checkField(JWaypoints.class, "guiManager", missing);
        checkField(JWaypoints.class, "arrowRenderer", missing);
        checkField(NavigationManager.class, "sessions", missing);
        checkField(GUIManager.class, "soundIcons", missing);
        checkField(GUIManager.class, "particleIcons", missing);
        checkField(PreferencesManager.class, "defaults", missing);
        try {
            Class<?> sessionClass = Class.forName(SESSION_CLASS_NAME);
            checkField(sessionClass, "arrow", missing);
        } catch (ClassNotFoundException ex) {
            missing.add(SESSION_CLASS_NAME);
        }
        return missing;
    }

    public FileConfiguration getConfig() {
        return jwp.getConfig();
    }

    public Map<String, Location> getPlayerWaypoints(Player player) {
        Collection<Waypoint> all = waypointManager.all(player);
        if (all == null || all.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, Location> result = new LinkedHashMap<>();
        for (Waypoint wp : all) {
            Location loc = waypointManager.locate(wp);
            if (loc != null) {
                result.put(wp.name(), loc);
            }
        }
        return result;
    }

    public Location getWaypoint(Player player, String name) {
        Waypoint wp = waypointManager.get(player, name);
        return wp != null ? waypointManager.locate(wp) : null;
    }

    public Material getWaypointIcon(Player player, String name) {
        Waypoint wp = waypointManager.get(player, name);
        return wp != null ? wp.icon() : null;
    }

    public int getWaypointLimit(Player player) {
        return waypointManager.limitFor(player);
    }

    public int getWaypointLimit() {
        return waypointManager.getWaypointLimit();
    }

    public int getRemainingSlots(Player player) {
        return waypointManager.remainingSlots(player);
    }

    public boolean canCreateWaypoint(Player player) {
        return waypointManager.canCreate(player);
    }

    public boolean isValidWaypointName(String name) {
        return waypointManager.isValidName(name);
    }

    public boolean isValidCoordinate(double x, double y, double z) {
        return waypointManager.isValidCoordinate(x, y, z);
    }

    public void createWaypoint(Player player, String name, Location loc, Consumer<WaypointManager.Result> callback) {
        waypointManager.create(player, name, loc, callback);
    }

    public void deleteWaypoint(Player player, String name, Consumer<WaypointManager.Result> callback) {
        waypointManager.delete(player, name, callback);
    }

    public boolean hasActiveWaypoint(Player player) {
        return navigationManager.getFollowedLocation(player) != null;
    }

    public Location getActiveWaypoint(Player player) {
        return navigationManager.getFollowedLocation(player);
    }

    public String getFollowedName(Player player) {
        return navigationManager.getFollowedName(player);
    }

    public boolean removeActiveWaypoint(Player player) {
        return navigationManager.stop(player);
    }

    public void activateWaypoint(Player player, String name, Location target) {
        if (target == null || target.getWorld() == null) {
            return;
        }
        Waypoint wp = new Waypoint(
                name,
                target.getWorld().getName(),
                null,
                target.getX(),
                target.getY(),
                target.getZ(),
                Waypoint.DEFAULT_ICON,
                0L
        );
        navigationManager.follow(player, wp);
    }

    public void rebuildArrowIfActive(Player player) {
        if (hasActiveWaypoint(player)) {
            navigationManager.rebuildArrow(player);
        }
    }

    public List<Display> getActiveArrowDisplays(Player player) {
        if (sessionsField == null || sessionArrowField == null) {
            return Collections.emptyList();
        }
        try {
            Object rawSessions = sessionsField.get(navigationManager);
            if (!(rawSessions instanceof Map<?, ?> map)) {
                return Collections.emptyList();
            }
            Object session = map.get(player.getUniqueId());
            if (session == null) {
                return Collections.emptyList();
            }
            Object rawArrow = sessionArrowField.get(session);
            if (!(rawArrow instanceof List<?> list) || list.isEmpty()) {
                return Collections.emptyList();
            }
            List<Display> displays = new ArrayList<>(list.size());
            for (Object obj : list) {
                if (obj instanceof Display display) {
                    displays.add(display);
                }
            }
            return displays;
        } catch (IllegalAccessException | RuntimeException ignored) {
            return Collections.emptyList();
        }
    }

    public PlayerPreferences getPreferences(Player player) {
        return preferencesManager.getPreferences(player);
    }

    public void savePreferences(Player player) {
        preferencesManager.save(player);
    }

    public String getDefaultArrowDesign() {
        if (defaultsField != null) {
            try {
                Object raw = defaultsField.get(preferencesManager);
                if (raw instanceof Database.PreferencesRow row && row.design() != null && !row.design().isBlank()) {
                    return row.design();
                }
            } catch (IllegalAccessException | RuntimeException ignored) {
            }
        }
        return jwp.getConfig().getString("designs.default", "standard");
    }

    public String getSortMode(Player player) {
        return guiManager.getSortMode(player);
    }

    public void cycleSortMode(Player player) {
        guiManager.cycleSortMode(player);
    }

    public List<Map.Entry<String, Location>> sortedWaypoints(Player player) {
        Collection<Waypoint> all = waypointManager.all(player);
        if (all == null || all.isEmpty()) {
            return Collections.emptyList();
        }
        record LocatedWaypoint(Waypoint wp, Location loc) {}
        List<LocatedWaypoint> items = new ArrayList<>(all.size());
        for (Waypoint wp : all) {
            Location loc = waypointManager.locate(wp);
            if (loc != null) {
                items.add(new LocatedWaypoint(wp, loc));
            }
        }
        if (items.isEmpty()) {
            return Collections.emptyList();
        }

        String rawMode = guiManager.getSortMode(player);
        String mode = rawMode != null ? rawMode.toLowerCase(Locale.ROOT) : "";
        Comparator<LocatedWaypoint> byName = Comparator.comparing(lw -> lw.wp().name(), String.CASE_INSENSITIVE_ORDER);

        switch (mode) {
            case "nearest" -> {
                Location origin = player.getLocation();
                items.sort(Comparator.comparingDouble((LocatedWaypoint lw) -> {
                    if (lw.loc().getWorld() != null && origin.getWorld() != null
                            && lw.loc().getWorld().equals(origin.getWorld())) {
                        return lw.loc().distanceSquared(origin);
                    }
                    return Double.MAX_VALUE;
                }).thenComparing(byName));
            }
            case "newest" -> items.sort(
                    Comparator.comparingLong((LocatedWaypoint lw) -> lw.wp().createdAt())
                            .reversed()
                            .thenComparing(byName)
            );
            default -> items.sort(byName);
        }

        List<Map.Entry<String, Location>> result = new ArrayList<>(items.size());
        for (LocatedWaypoint lw : items) {
            result.add(Map.entry(lw.wp().name(), lw.loc()));
        }
        return result;
    }

    public Map<String, ArrowDesign> getArrowDesigns() {
        return arrowRenderer.getArrowDesigns();
    }

    public ArrowDesign getDesign(String name) {
        return arrowRenderer.getDesign(name);
    }

    public Map<String, Material> getSoundIcons() {
        return soundIcons;
    }

    public Map<String, Material> getParticleIcons() {
        return particleIcons;
    }

    private static void checkField(Class<?> type, String name, List<String> missing) {
        try {
            type.getDeclaredField(name);
        } catch (NoSuchFieldException ex) {
            missing.add(type.getName() + "." + name);
        }
    }

    private static Field findField(Class<?> type, String name, CrossplayCorePlugin plugin, boolean required) {
        try {
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException ex) {
            if (required) {
                plugin.getLogger().severe("Could not reflect required field " + type.getSimpleName() + "." + name + ": " + ex.getMessage());
            } else {
                plugin.getLogger().warning("Could not reflect optional field " + type.getSimpleName() + "." + name + ": " + ex.getMessage());
            }
            return null;
        }
    }

    private static Field findSessionArrowField(CrossplayCorePlugin plugin) {
        try {
            Class<?> sessionClass = Class.forName(SESSION_CLASS_NAME);
            return findField(sessionClass, "arrow", plugin, false);
        } catch (ClassNotFoundException ex) {
            plugin.getLogger().warning("Could not locate " + SESSION_CLASS_NAME + ": " + ex.getMessage());
            return null;
        }
    }

    private static <T> T reflectField(
            Class<?> owner,
            Object instance,
            String name,
            Class<T> expectedType,
            CrossplayCorePlugin plugin,
            boolean required
    ) {
        Field field = findField(owner, name, plugin, required);
        if (field == null) {
            return null;
        }
        try {
            Object val = field.get(instance);
            if (expectedType.isInstance(val)) {
                return expectedType.cast(val);
            }
            String msg = "Field " + owner.getSimpleName() + "." + name + " was not of type " + expectedType.getSimpleName() + ".";
            if (required) {
                plugin.getLogger().severe(msg);
            } else {
                plugin.getLogger().warning(msg);
            }
        } catch (IllegalAccessException | RuntimeException ex) {
            if (required) {
                plugin.getLogger().severe("Could not read required field " + owner.getSimpleName() + "." + name + ": " + ex.getMessage());
            } else {
                plugin.getLogger().warning("Could not read optional field " + owner.getSimpleName() + "." + name + ": " + ex.getMessage());
            }
        }
        return null;
    }
}
