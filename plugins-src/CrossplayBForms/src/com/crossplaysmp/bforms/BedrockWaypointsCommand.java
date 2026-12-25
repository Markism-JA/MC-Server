package com.crossplaysmp.bforms;

import me.jWaypoints.JWaypoints;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.geysermc.cumulus.form.CustomForm;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.geysermc.floodgate.api.FloodgateApi;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Bedrock-native Cumulus form for JWaypoints and CrossplayNav Public Pins.
 * Decoupled from CrossplayNav: reads plugins/CrossplayNav/pins.yml directly
 * and dispatches /wtp and /nav commands.
 */
public final class BedrockWaypointsCommand implements CommandExecutor, Listener {
    private static final int WTP_COST = 200;
    private static final int WTP_COOLDOWN_SEC = 30;
    private static final String WTP_FREE_PERM = "essentials.nocommandcost.wtp";
    private static final Set<String> INTERCEPTED_ROOTS = Set.of(
            "/wp", "/waypoints", "/jwaypoints:wp", "/jwaypoints:waypoints"
    );

    private record PinEntry(String name, String ownerName, String worldName, int x, int y, int z) {}

    private final CrossplayBFormsPlugin plugin;
    private final JWaypoints jwp;

    public BedrockWaypointsCommand(CrossplayBFormsPlugin plugin, JWaypoints jwp) {
        this.plugin = plugin;
        this.jwp = jwp;
    }

    private boolean isBedrockPlayer(Player player) {
        return plugin.getServer().getPluginManager().isPluginEnabled("floodgate")
                && FloodgateApi.getInstance().isFloodgatePlayer(player.getUniqueId());
    }

    private boolean isWtpFree(Player player) {
        return player.hasPermission(WTP_FREE_PERM) || player.hasPermission("essentials.nocommandcost.all");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!isBedrockPlayer(player)) {
            return;
        }
        String[] parts = event.getMessage().trim().split("\\s+");
        if (parts.length == 0) {
            return;
        }
        String root = parts[0].toLowerCase(Locale.ROOT);
        if (!INTERCEPTED_ROOTS.contains(root)) {
            return;
        }
        boolean openHub = parts.length == 1
                || (parts.length == 2
                && (parts[1].equalsIgnoreCase("gui") || parts[1].equalsIgnoreCase("list")));
        if (!openHub) {
            return;
        }
        event.setCancelled(true);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                openWaypointsHub(player);
            }
        });
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }
        if (!isBedrockPlayer(player)) {
            player.chat("/jwaypoints:waypoint gui");
            return true;
        }
        openWaypointsHub(player);
        return true;
    }

    private List<PinEntry> loadPublicPins() {
        List<PinEntry> out = new ArrayList<>();
        File file = new File(plugin.getServer().getPluginsFolder(), "CrossplayNav/pins.yml");
        if (!file.exists()) {
            return out;
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section = cfg.getConfigurationSection("pins");
        if (section == null) {
            return out;
        }
        for (String key : section.getKeys(false)) {
            ConfigurationSection node = section.getConfigurationSection(key);
            if (node == null) {
                continue;
            }
            String name = node.getString("name", key);
            String ownerName = node.getString("ownerName", "Unknown");
            String worldName = node.getString("world", "world");
            int x = node.getInt("x");
            int y = node.getInt("y");
            int z = node.getInt("z");
            out.add(new PinEntry(name, ownerName, worldName, x, y, z));
        }
        out.sort(Comparator.comparing(PinEntry::name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    private void openWaypointsHub(Player player) {
        Map<String, Location> wps = jwp.getWaypointManager().getPlayerWaypoints(player);
        int count = wps != null ? wps.size() : 0;
        int limit = jwp.getWaypointManager().getWaypointLimit();
        List<PinEntry> pins = loadPublicPins();
        boolean hasActive = jwp.getNavigationManager().hasActiveWaypoint(player);
        boolean free = isWtpFree(player);

        StringBuilder content = new StringBuilder();
        content.append("\u00A7fSaved: \u00A7e").append(count).append("/").append(limit)
                .append(" \u00A7f| Public Pins: \u00A76").append(pins.size())
                .append("\n\u00A7f/wtp Cost: ").append(free ? "\u00A7aFREE [VIP]" : "\u00A7e$" + WTP_COST + " \u00A77(" + WTP_COOLDOWN_SEC + "s CD)");
        if (hasActive) {
            content.append("\n\u00A7aGPS Active: \u00A7fFollowing 3D arrow");
        }

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A73\u00A7lCrossplay SMP \u00A7r\u00A78| \u00A73\u00A7lWaypoints")
                .content(content.toString());

        List<Runnable> actions = new ArrayList<>();

        if (hasActive) {
            form.button("\u00A74\u00A7lStop Active GPS\n\u00A7r\u00A78Clear current arrow",
                    FormImage.Type.PATH, "textures/blocks/barrier");
            actions.add(() -> {
                jwp.getNavigationManager().removeActiveWaypoint(player);
                player.sendMessage("\u00A7eGPS navigation stopped.");
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()) {
                        openWaypointsHub(player);
                    }
                }, 2L);
            });
        }

        form.button("\u00A72\u00A7l+ Save Current Spot\n\u00A7r\u00A78Create a new waypoint",
                FormImage.Type.PATH, "textures/items/compass_item");
        actions.add(() -> openCreateWaypointForm(player));

        form.button("\u00A71\u00A7lNavigate to Coords\n\u00A7r\u00A78Point 3D GPS to X, Z",
                FormImage.Type.PATH, "textures/items/map_filled");
        actions.add(() -> openNavCoordsForm(player));

        form.button("\u00A76\u00A7lPublic Pins (" + pins.size() + ")\n\u00A7r\u00A78Shared map landmarks",
                FormImage.Type.PATH, "textures/items/name_tag");
        actions.add(() -> openPublicPinsList(player));

        if (wps != null && !wps.isEmpty()) {
            List<String> names = new ArrayList<>(wps.keySet());
            names.sort(String.CASE_INSENSITIVE_ORDER);
            for (String name : names) {
                Location loc = wps.get(name);
                if (loc == null || loc.getWorld() == null) {
                    continue;
                }
                String cleanName = BedrockTextUtil.cleanText(name);
                String worldLabel = formatWorldName(loc.getWorld().getName());
                String coords = worldLabel + " (" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ() + ")";
                final String wpName = name;
                final Location wpLoc = loc.clone();
                form.button("\u00A70\u00A7l" + cleanName + "\n\u00A7r\u00A78" + coords,
                        FormImage.Type.PATH, "textures/items/ender_pearl");
                actions.add(() -> openWaypointDetail(player, wpName, wpLoc));
            }
        }

        form.button("\u00A71\u00A7l< Back to Travel", FormImage.Type.PATH, "textures/items/arrow");
        actions.add(() -> player.chat("/travel"));

        form.validResultHandler(resp -> {
            int idx = resp.clickedButtonId();
            if (idx >= 0 && idx < actions.size()) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        actions.get(idx).run();
                    }
                });
            }
        });

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openPublicPinsList(Player player) {
        List<PinEntry> pins = loadPublicPins();
        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A73\u00A7lWaypoints \u00A7r\u00A78| \u00A76\u00A7lPublic Pins")
                .content(pins.isEmpty()
                        ? "\u00A7fNo public pins yet.\n\u00A77Create one with /pin <name>!"
                        : "\u00A7fTap a landmark to GPS-navigate or teleport.");

        List<Runnable> actions = new ArrayList<>();
        for (PinEntry pin : pins) {
            String sub = formatWorldName(pin.worldName()) + " (" + pin.x() + ", " + pin.y() + ", " + pin.z() + ") by " + pin.ownerName();
            form.button("\u00A76\u00A7l* " + BedrockTextUtil.cleanText(pin.name()) + "\n\u00A7r\u00A78" + sub,
                    FormImage.Type.PATH, "textures/items/ender_eye");
            actions.add(() -> openPinDetail(player, pin));
        }

        form.button("\u00A71\u00A7l< Back to Waypoints", FormImage.Type.PATH, "textures/items/arrow");
        actions.add(() -> openWaypointsHub(player));

        form.validResultHandler(resp -> {
            int idx = resp.clickedButtonId();
            if (idx >= 0 && idx < actions.size()) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        actions.get(idx).run();
                    }
                });
            }
        });

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openPinDetail(Player player, PinEntry pin) {
        boolean free = isWtpFree(player);
        String costLabel = free ? "Free [VIP] | 5s warmup" : "$" + WTP_COST + " | " + WTP_COOLDOWN_SEC + "s CD";
        String body = "\u00A77Owner: \u00A7f" + BedrockTextUtil.cleanText(pin.ownerName())
                + "\n\u00A77World: \u00A7f" + formatWorldName(pin.worldName())
                + "\n\u00A77Coords: \u00A7f" + pin.x() + ", " + pin.y() + ", " + pin.z()
                + "\n\u00A77/wtp Cost: " + (free ? "\u00A7aFREE [VIP]" : "\u00A7e$" + WTP_COST + " \u00A77(" + WTP_COOLDOWN_SEC + "s CD)");

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A73\u00A7lPublic Pin \u00A7r\u00A78| \u00A76\u00A7l" + BedrockTextUtil.cleanText(pin.name()))
                .content(body)
                .button("\u00A72\u00A7lNavigate (3D GPS)\n\u00A7r\u00A78Free | follow arrow",
                        FormImage.Type.PATH, "textures/items/compass_item")
                .button("\u00A73\u00A7lTeleport (/wtp)\n\u00A7r\u00A78" + costLabel,
                        FormImage.Type.PATH, "textures/items/ender_pearl")
                .button("\u00A71\u00A7l< Back to Pins",
                        FormImage.Type.PATH, "textures/items/arrow")
                .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    switch (resp.clickedButtonId()) {
                        case 0 -> player.chat("/nav " + pin.name());
                        case 1 -> player.chat("/wtp pin:" + pin.name());
                        case 2 -> openPublicPinsList(player);
                        default -> {
                        }
                    }
                }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openCreateWaypointForm(Player player) {
        if (!jwp.getWaypointManager().canCreateWaypoint(player)) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cYou have reached your waypoint limit (" + jwp.getWaypointManager().getWaypointLimit() + ").");
            openWaypointsHub(player);
            return;
        }
        Location loc = player.getLocation();
        String here = formatWorldName(loc.getWorld() != null ? loc.getWorld().getName() : "world")
                + " (" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ() + ")";
        CustomForm.Builder form = CustomForm.builder()
                .title("\u00A73\u00A7lSave Waypoint")
                .label("\u00A7fCurrent spot: \u00A7e" + here)
                .input("Waypoint name (no spaces):", "e.g. Base, Portal, Village")
                .validResultHandler(resp -> {
                    String raw = resp.asInput(1);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline()) {
                            return;
                        }
                        String name = raw != null ? raw.trim() : "";
                        if (name.isEmpty() || name.contains(" ") || !jwp.getWaypointManager().isValidWaypointName(name)) {
                            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                            player.sendMessage("\u00A7cInvalid waypoint name. Use letters, numbers, _ or - (no spaces).");
                        } else if (jwp.getWaypointManager().createWaypoint(player, name, player.getLocation())) {
                            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
                            player.sendMessage("\u00A7aSaved waypoint \u00A7f" + name + "\u00A7a!");
                        } else {
                            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                            player.sendMessage("\u00A7cCould not save waypoint '" + name + "' (may already exist or hit limit).");
                        }
                        openWaypointsHub(player);
                    });
                });
        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openNavCoordsForm(Player player) {
        Location loc = player.getLocation();
        CustomForm.Builder form = CustomForm.builder()
                .title("\u00A73\u00A7lNavigate to Coords")
                .label("\u00A7fEnter target X, Z (Y is optional).")
                .input("X:", String.valueOf(loc.getBlockX()))
                .input("Y (optional):", "")
                .input("Z:", String.valueOf(loc.getBlockZ()))
                .validResultHandler(resp -> {
                    String x = resp.asInput(1);
                    String y = resp.asInput(2);
                    String z = resp.asInput(3);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline()) {
                            return;
                        }
                        String tx = x != null ? x.trim() : "";
                        String ty = y != null ? y.trim() : "";
                        String tz = z != null ? z.trim() : "";
                        if (tx.isEmpty() || tz.isEmpty()) {
                            player.sendMessage("\u00A7cPlease enter both X and Z coordinates.");
                            return;
                        }
                        if (ty.isEmpty()) {
                            player.chat("/nav " + tx + " " + tz);
                        } else {
                            player.chat("/nav " + tx + " " + ty + " " + tz);
                        }
                    });
                });
        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openWaypointDetail(Player player, String name, Location loc) {
        boolean free = isWtpFree(player);
        String costLabel = free ? "Free [VIP] | 5s warmup" : "$" + WTP_COST + " | " + WTP_COOLDOWN_SEC + "s CD";
        String worldLabel = loc.getWorld() != null ? formatWorldName(loc.getWorld().getName()) : "Unknown";
        String body = "\u00A77World: \u00A7f" + worldLabel
                + "\n\u00A77Coords: \u00A7f" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ()
                + "\n\u00A77/wtp Cost: " + (free ? "\u00A7aFREE [VIP]" : "\u00A7e$" + WTP_COST + " \u00A77(" + WTP_COOLDOWN_SEC + "s CD)");

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A73\u00A7lWaypoint \u00A7r\u00A78| \u00A7f" + BedrockTextUtil.cleanText(name))
                .content(body)
                .button("\u00A72\u00A7lNavigate (3D GPS)\n\u00A7r\u00A78Free | follow arrow",
                        FormImage.Type.PATH, "textures/items/compass_item")
                .button("\u00A73\u00A7lTeleport (/wtp)\n\u00A7r\u00A78" + costLabel,
                        FormImage.Type.PATH, "textures/items/ender_pearl")
                .button("\u00A74\u00A7lDelete Waypoint\n\u00A7r\u00A78Remove this spot",
                        FormImage.Type.PATH, "textures/blocks/barrier")
                .button("\u00A71\u00A7l< Back to Waypoints",
                        FormImage.Type.PATH, "textures/items/arrow")
                .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    switch (resp.clickedButtonId()) {
                        case 0 -> {
                            jwp.getNavigationManager().activateWaypoint(player, name, loc);
                            player.sendMessage("\u00A7a3D GPS pointing to \u00A7f" + name + "\u00A7a.");
                        }
                        case 1 -> player.chat("/wtp " + name);
                        case 2 -> {
                            if (jwp.getWaypointManager().deleteWaypoint(player, name)) {
                                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 0.9f);
                                player.sendMessage("\u00A7eDeleted waypoint \u00A7f" + name + "\u00A7e.");
                            } else {
                                player.sendMessage("\u00A7cCould not delete waypoint \u00A7f" + name + "\u00A7c.");
                            }
                            openWaypointsHub(player);
                        }
                        case 3 -> openWaypointsHub(player);
                        default -> {
                        }
                    }
                }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private static String formatWorldName(String name) {
        if (name == null) {
            return "Unknown";
        }
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "world" -> "Overworld";
            case "world_nether" -> "Nether";
            case "world_the_end" -> "The End";
            default -> {
                World w = Bukkit.getWorld(name);
                yield w != null ? w.getName() : name;
            }
        };
    }
}
