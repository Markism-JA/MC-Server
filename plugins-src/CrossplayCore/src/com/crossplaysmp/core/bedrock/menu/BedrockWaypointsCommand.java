package com.crossplaysmp.core.bedrock.menu;

import com.crossplaysmp.core.CrossplayCorePlugin;
import com.crossplaysmp.core.nav.JWaypointsBridge;
import com.crossplaysmp.core.pins.PublicPinStore;

import me.jWaypoints.managers.WaypointManager;
import me.jWaypoints.models.ArrowDesign;
import me.jWaypoints.models.PlayerPreferences;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.geysermc.cumulus.form.CustomForm;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Bedrock-native Cumulus form for JWaypoints and Public Pins.
 * Reads live Public Pins directly from PublicPinStore and dispatches /wtp and /nav commands.
 */
public final class BedrockWaypointsCommand implements CommandExecutor, Listener {
    private static final int WTP_COST = 200;
    private static final int WTP_COOLDOWN_SEC = 30;
    private static final String WTP_FREE_PERM = "essentials.nocommandcost.wtp";
    private static final Set<String> INTERCEPTED_ROOTS = Set.of(
            "wp", "waypoint", "waypoints", "wpgui"
    );
    private static final Set<String> PIN_ROOTS = Set.of(
            "pin", "mappin", "landmark", "unpin", "delpin", "removepin"
    );
    private static final Set<String> NAV_ROOTS = Set.of(
            "nav", "navigate", "gps"
    );

    private record PinEntry(String name, String ownerName, String worldName, int x, int y, int z) {}

    private final CrossplayCorePlugin plugin;
    private final JWaypointsBridge jwp;
    private final PublicPinStore pinStore;

    public BedrockWaypointsCommand(CrossplayCorePlugin plugin, JWaypointsBridge jwp, PublicPinStore pinStore) {
        this.plugin = plugin;
        this.jwp = jwp;
        this.pinStore = pinStore;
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
        String root = BedrockTextUtil.normalizeCommandRoot(parts[0]);
        if (NAV_ROOTS.contains(root) && parts.length == 1) {
            event.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    openNavCoordsForm(player);
                }
            });
            return;
        }
        if (PIN_ROOTS.contains(root)) {
            String sub = parts.length == 2 ? parts[1].toLowerCase(Locale.ROOT) : "";
            boolean isPinCreate = (root.equals("pin") || root.equals("mappin") || root.equals("landmark"))
                    && parts.length == 2 && (sub.equals("set") || sub.equals("add") || sub.equals("create"));
            boolean isPinRemove = parts.length == 2 && (sub.equals("remove") || sub.equals("delete") || sub.equals("del"));
            if (parts.length == 1 || isPinCreate || isPinRemove) {
                event.setCancelled(true);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    if (isPinCreate) {
                        openCreatePinForm(player);
                    } else {
                        openPublicPinsList(player);
                    }
                });
            }
            return;
        }
        if (!INTERCEPTED_ROOTS.contains(root)) {
            return;
        }
        String sub = parts.length == 2 ? parts[1].toLowerCase(Locale.ROOT) : "";
        boolean openHub = parts.length == 1 || sub.equals("gui") || sub.equals("list");
        boolean openSettings = parts.length == 2 && sub.equals("settings");
        boolean openDesigns = parts.length == 2 && sub.equals("designs");
        boolean openCreate = parts.length == 2 && sub.equals("set");
        if (!openHub && !openSettings && !openDesigns && !openCreate) {
            return;
        }
        event.setCancelled(true);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (openSettings) {
                openSettingsForm(player);
            } else if (openDesigns) {
                openDesignsForm(player);
            } else if (openCreate) {
                openCreateWaypointForm(player);
            } else {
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
        if (pinStore == null) {
            return out;
        }
        for (PublicPinStore.PublicPin pin : pinStore.getAllPins()) {
            out.add(new PinEntry(pin.name(), pin.ownerName(), pin.worldName(), pin.x(), pin.y(), pin.z()));
        }
        out.sort(Comparator.comparing(PinEntry::name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    private void openWaypointsHub(Player player) {
        Map<String, Location> wps = jwp.getPlayerWaypoints(player);
        int count = wps != null ? wps.size() : 0;
        int limit = jwp.getWaypointLimit(player);
        List<PinEntry> pins = loadPublicPins();
        boolean hasActive = jwp.hasActiveWaypoint(player);
        boolean free = isWtpFree(player);

        StringBuilder content = new StringBuilder();
        content.append("\u00A7fSaved: \u00A7e").append(count).append("/").append(limit)
                .append(" \u00A7f| Public Pins: \u00A76").append(pins.size())
                .append("\n\u00A7f/waypointtp Cost: ").append(free ? "\u00A7aFREE [VIP]" : "\u00A7e$" + WTP_COST + " \u00A77(" + WTP_COOLDOWN_SEC + "s CD)");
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
                jwp.removeActiveWaypoint(player);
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

        form.button(BedrockTextUtil.btnColor("\u00A76", "Public Pins (" + pins.size() + ")", "Shared map landmarks"),
                FormImage.Type.PATH, "textures/items/name_tag");
        actions.add(() -> openPublicPinsList(player));

        form.button(BedrockTextUtil.btnColor("\u00A73", "Settings", "Arrows, sounds & toggles"),
                FormImage.Type.PATH, "textures/items/comparator");
        actions.add(() -> openSettingsForm(player));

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
        if (pinStore != null) {
            form.button(BedrockTextUtil.btnColor("\u00A72", "+ Create Pin Here", "Share this spot publicly"),
                    FormImage.Type.PATH, "textures/items/emerald");
            actions.add(() -> openCreatePinForm(player));
        }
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

    private void openCreatePinForm(Player player) {
        Location loc = player.getLocation();
        String here = formatWorldName(loc.getWorld() != null ? loc.getWorld().getName() : "world")
                + " (" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ() + ")";
        CustomForm.Builder form = CustomForm.builder()
                .title(BedrockTextUtil.title("Create Public Pin", "\u00A72"))
                .label("\u00A7fCurrent spot: \u00A7e" + here)
                .input("Pin name (no spaces):", "e.g. spawn_farm")
                .validResultHandler(resp -> {
                    String raw = resp.asInput(1);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline()) {
                            return;
                        }
                        String name = raw != null ? raw.trim() : "";
                        if (!name.matches("[a-zA-Z0-9_-]{1,32}")) {
                            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                            player.sendMessage("\u00A7cUse letters, numbers, - or _ only (no spaces).");
                        } else {
                            player.performCommand("pin " + name);
                        }
                    });
                });
        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openPinDetail(Player player, PinEntry pin) {
        boolean free = isWtpFree(player);
        String costLabel = free ? "Free [VIP] | 5s warmup" : "$" + WTP_COST + " | " + WTP_COOLDOWN_SEC + "s CD";
        String body = "\u00A77Owner: \u00A7f" + BedrockTextUtil.cleanText(pin.ownerName())
                + "\n\u00A77World: \u00A7f" + formatWorldName(pin.worldName())
                + "\n\u00A77Coords: \u00A7f" + pin.x() + ", " + pin.y() + ", " + pin.z()
                + "\n\u00A77/waypointtp Cost: " + (free ? "\u00A7aFREE [VIP]" : "\u00A7e$" + WTP_COST + " \u00A77(" + WTP_COOLDOWN_SEC + "s CD)");

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A73\u00A7lPublic Pin \u00A7r\u00A78| \u00A76\u00A7l" + BedrockTextUtil.cleanText(pin.name()))
                .content(body)
                .button("\u00A72\u00A7lNavigate (3D GPS)\n\u00A7r\u00A78Free | follow arrow",
                        FormImage.Type.PATH, "textures/items/compass_item")
                .button("\u00A73\u00A7lTeleport (/waypointtp)\n\u00A7r\u00A78" + costLabel,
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
        if (!jwp.canCreateWaypoint(player)) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cYou have reached your waypoint limit (" + jwp.getWaypointLimit(player) + ").");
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
                        if (name.isEmpty() || name.contains(" ") || !jwp.isValidWaypointName(name)) {
                            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                            player.sendMessage("\u00A7cInvalid waypoint name. Use letters, numbers, _ or - (no spaces).");
                            openWaypointsHub(player);
                        } else {
                            jwp.createWaypoint(player, name, player.getLocation(), result -> {
                                if (!player.isOnline()) {
                                    return;
                                }
                                switch (result) {
                                    case OK -> {
                                        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
                                        player.sendMessage("\u00A7aSaved waypoint \u00A7f" + name + "\u00A7a!");
                                    }
                                    case DUPLICATE -> {
                                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                                        player.sendMessage("\u00A7cA waypoint named '" + name + "' already exists.");
                                    }
                                    case LIMIT -> {
                                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                                        player.sendMessage("\u00A7cYou have reached your waypoint limit (" + jwp.getWaypointLimit(player) + ").");
                                    }
                                    case NOT_READY -> {
                                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                                        player.sendMessage("\u00A7cYour waypoints are still loading. Try again in a moment.");
                                    }
                                    case BUSY -> {
                                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                                        player.sendMessage("\u00A7cWaypoints are busy saving. Try again in a moment.");
                                    }
                                    case INVALID -> {
                                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                                        player.sendMessage("\u00A7cInvalid waypoint name or location.");
                                    }
                                    default -> {
                                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                                        player.sendMessage("\u00A7cCould not save waypoint '" + name + "'.");
                                    }
                                }
                                openWaypointsHub(player);
                            });
                        }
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
                + "\n\u00A77/waypointtp Cost: " + (free ? "\u00A7aFREE [VIP]" : "\u00A7e$" + WTP_COST + " \u00A77(" + WTP_COOLDOWN_SEC + "s CD)");

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A73\u00A7lWaypoint \u00A7r\u00A78| \u00A7f" + BedrockTextUtil.cleanText(name))
                .content(body)
                .button("\u00A72\u00A7lNavigate (3D GPS)\n\u00A7r\u00A78Free | follow arrow",
                        FormImage.Type.PATH, "textures/items/compass_item")
                .button("\u00A73\u00A7lTeleport (/waypointtp)\n\u00A7r\u00A78" + costLabel,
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
                            jwp.activateWaypoint(player, name, loc);
                            player.sendMessage("\u00A7a3D GPS pointing to \u00A7f" + name + "\u00A7a.");
                        }
                        case 1 -> player.chat("/wtp " + name);
                        case 2 -> openConfirmDelete(player, name, loc);
                        case 3 -> openWaypointsHub(player);
                        default -> {
                        }
                    }
                }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openConfirmDelete(Player player, String name, Location loc) {
        String cleanName = BedrockTextUtil.cleanText(name);
        String worldLabel = loc.getWorld() != null ? formatWorldName(loc.getWorld().getName()) : "Unknown";
        String body = "\u00A7fDelete waypoint \u00A7e" + cleanName + "\u00A7f?\n"
                + "\u00A77World: \u00A7f" + worldLabel + "\n"
                + "\u00A77Coords: \u00A7f" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ()
                + "\n\n\u00A7cThis cannot be undone.";

        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.subTitle("\u00A74", "Delete Waypoint?"))
                .content(body)
                .button(BedrockTextUtil.btnColor("\u00A74", "Yes, Delete '" + cleanName + "'", "Remove forever"),
                        FormImage.Type.PATH, "textures/blocks/barrier")
                .button(BedrockTextUtil.btnColor("\u00A72", "Keep Waypoint", "Cancel & go back"),
                        FormImage.Type.PATH, "textures/items/arrow")
                .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    if (resp.clickedButtonId() == 0) {
                        jwp.deleteWaypoint(player, name, result -> {
                            if (!player.isOnline()) {
                                return;
                            }
                            if (result == WaypointManager.Result.OK) {
                                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 0.9f);
                                player.sendMessage("\u00A7eDeleted waypoint \u00A7f" + name + "\u00A7e.");
                            } else {
                                player.sendMessage("\u00A7cCould not delete waypoint \u00A7f" + name + "\u00A7c.");
                            }
                            openWaypointsHub(player);
                        });
                    } else {
                        openWaypointDetail(player, name, loc);
                    }
                }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openSettingsForm(Player player) {
        PlayerPreferences prefs = jwp.getPreferences(player);
        String design = prettify(prefs.getArrowDesign());
        String sound = prettify(prefs.getArrivalSound());
        String particle = prettify(prefs.getArrivalParticle());
        String body = String.join("\n",
                "\u00A7b- Current Navigation Settings",
                "\u00A77  Arrow Design: \u00A7f" + design,
                "\u00A77  Arrival Sound: \u00A7f" + sound,
                "\u00A77  Arrival Particle: \u00A7f" + particle,
                "",
                "\u00A7e- Toggles",
                "\u00A77  Distance Bar: " + (prefs.isDistanceEnabled() ? "\u00A7aON" : "\u00A7cOFF")
                        + " \u00A77| Tips: " + (prefs.isGuidanceMessagesEnabled() ? "\u00A7aON" : "\u00A7cOFF"),
                "\u00A77  Silent: " + (prefs.isSilentMode() ? "\u00A7aON" : "\u00A7cOFF")
                        + " \u00A77| Sound: " + (!prefs.isSoundDisabled() ? "\u00A7aON" : "\u00A7cOFF")
                        + " \u00A77| FX: " + (!prefs.isParticlesDisabled() ? "\u00A7aON" : "\u00A7cOFF")
        );

        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.title("Waypoint Settings", "\u00A73"))
                .content(body)
                .button(BedrockTextUtil.btnColor("\u00A71", "Arrow Design", "Current: " + design),
                        FormImage.Type.PATH, "textures/items/arrow")
                .button(BedrockTextUtil.btnColor("\u00A76", "Arrival Sound", "Current: " + sound),
                        FormImage.Type.PATH, "textures/items/record_cat")
                .button(BedrockTextUtil.btnColor("\u00A75", "Arrival Particle", "Current: " + particle),
                        FormImage.Type.PATH, "textures/items/blaze_powder")
                .button(BedrockTextUtil.btnColor("\u00A72", "Navigation Toggles", "Bar, tips, silent & FX"),
                        FormImage.Type.PATH, "textures/items/comparator")
                .button(BedrockTextUtil.backBtn("Waypoints"),
                        FormImage.Type.PATH, "textures/items/arrow")
                .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    switch (resp.clickedButtonId()) {
                        case 0 -> openDesignsForm(player);
                        case 1 -> openSoundsForm(player);
                        case 2 -> openParticlesForm(player);
                        case 3 -> openTogglesForm(player);
                        case 4 -> openWaypointsHub(player);
                        default -> { }
                    }
                }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openDesignsForm(Player player) {
        PlayerPreferences prefs = jwp.getPreferences(player);
        String current = prefs.getArrowDesign();
        Map<String, ArrowDesign> designs = jwp.getArrowDesigns();
        List<String> ids = new ArrayList<>();

        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.subTitle("\u00A71", "Arrow Designs"))
                .content("\u00A7fTap a style for your 3D GPS arrow.");

        for (Map.Entry<String, ArrowDesign> entry : designs.entrySet()) {
            String id = entry.getKey();
            ArrowDesign d = entry.getValue();
            boolean sel = id.equalsIgnoreCase(current);
            String label = prettify(d.getName() != null ? d.getName() : id);
            String shape = prettify(d.getShape());
            String motion = (d.getAnimation() != null && !d.getAnimation().isBlank()
                    && !d.getAnimation().equalsIgnoreCase("none")) ? " | " + prettify(d.getAnimation()) : "";
            String sub = sel ? "[Selected] " + shape : shape + motion;
            form.button(BedrockTextUtil.btnColor(sel ? "\u00A72" : "\u00A70", label, sub),
                    FormImage.Type.PATH, "textures/items/arrow");
            ids.add(id);
        }
        form.button(BedrockTextUtil.backBtn("Settings"), FormImage.Type.PATH, "textures/items/arrow");

        form.validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            int idx = resp.clickedButtonId();
            if (idx == ids.size()) {
                openSettingsForm(player);
                return;
            }
            if (idx >= 0 && idx < ids.size()) {
                String picked = ids.get(idx);
                prefs.setArrowDesign(picked);
                jwp.savePreferences(player);
                jwp.rebuildArrowIfActive(player);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
                openDesignsForm(player);
            }
        }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openSoundsForm(Player player) {
        PlayerPreferences prefs = jwp.getPreferences(player);
        String current = prefs.getArrivalSound();
        Map<String, String> sounds = loadConfigSection("sounds.available");
        List<String> ids = new ArrayList<>();

        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.subTitle("\u00A76", "Arrival Sounds"))
                .content("\u00A7fTap a sound to preview and select it.");

        for (String id : sounds.keySet()) {
            boolean sel = id.equalsIgnoreCase(current);
            String sub = sel ? "[Selected]" : "Tap to preview & select";
            form.button(BedrockTextUtil.btnColor(sel ? "\u00A72" : "\u00A70", prettify(id), sub),
                    FormImage.Type.PATH, "textures/items/record_cat");
            ids.add(id);
        }
        form.button(BedrockTextUtil.backBtn("Settings"), FormImage.Type.PATH, "textures/items/arrow");

        form.validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            int idx = resp.clickedButtonId();
            if (idx == ids.size()) {
                openSettingsForm(player);
                return;
            }
            if (idx >= 0 && idx < ids.size()) {
                String picked = ids.get(idx);
                prefs.setArrivalSound(picked);
                jwp.savePreferences(player);
                String soundKey = sounds.get(picked);
                if (soundKey != null && !soundKey.isBlank()) {
                    try {
                        player.playSound(player.getLocation(), soundKey, SoundCategory.MASTER, 1.0f, 1.0f);
                    } catch (Throwable ignored) {
                    }
                }
                openSoundsForm(player);
            }
        }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openParticlesForm(Player player) {
        PlayerPreferences prefs = jwp.getPreferences(player);
        String current = prefs.getArrivalParticle();
        Map<String, String> particles = loadConfigSection("particles.available");
        List<String> ids = new ArrayList<>();

        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.subTitle("\u00A75", "Arrival Particles"))
                .content("\u00A7fTap an effect to show when you arrive.");

        for (Map.Entry<String, String> entry : particles.entrySet()) {
            String id = entry.getKey();
            boolean sel = id.equalsIgnoreCase(current);
            String desc = BedrockTextUtil.cleanText(entry.getValue());
            String sub = sel ? "[Selected]" : desc;
            form.button(BedrockTextUtil.btnColor(sel ? "\u00A72" : "\u00A70", prettify(id), sub),
                    FormImage.Type.PATH, "textures/items/blaze_powder");
            ids.add(id);
        }
        form.button(BedrockTextUtil.backBtn("Settings"), FormImage.Type.PATH, "textures/items/arrow");

        form.validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            int idx = resp.clickedButtonId();
            if (idx == ids.size()) {
                openSettingsForm(player);
                return;
            }
            if (idx >= 0 && idx < ids.size()) {
                String picked = ids.get(idx);
                prefs.setArrivalParticle(picked);
                jwp.savePreferences(player);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
                openParticlesForm(player);
            }
        }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openTogglesForm(Player player) {
        PlayerPreferences prefs = jwp.getPreferences(player);
        CustomForm.Builder form = CustomForm.builder()
                .title(BedrockTextUtil.subTitle("\u00A72", "Navigation Toggles"))
                .toggle("Distance Bar", prefs.isDistanceEnabled())
                .toggle("Guidance Messages", prefs.isGuidanceMessagesEnabled())
                .toggle("Silent Mode", prefs.isSilentMode())
                .toggle("Arrival Sound FX", !prefs.isSoundDisabled())
                .toggle("Arrival Particles", !prefs.isParticlesDisabled())
                .validResultHandler(resp -> {
                    boolean dist = resp.asToggle(0);
                    boolean tips = resp.asToggle(1);
                    boolean silent = resp.asToggle(2);
                    boolean soundOn = resp.asToggle(3);
                    boolean partOn = resp.asToggle(4);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline()) {
                            return;
                        }
                        prefs.setDistanceEnabled(dist);
                        prefs.setGuidanceMessagesEnabled(tips);
                        prefs.setSilentMode(silent);
                        prefs.setSoundDisabled(!soundOn);
                        prefs.setParticlesDisabled(!partOn);
                        jwp.savePreferences(player);
                        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
                        openSettingsForm(player);
                    });
                });

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private Map<String, String> loadConfigSection(String path) {
        Map<String, String> out = new LinkedHashMap<>();
        ConfigurationSection sec = jwp.getConfig().getConfigurationSection(path);
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                out.put(key, sec.getString(key, key));
            }
        }
        return out;
    }

    private static String prettify(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String clean = BedrockTextUtil.cleanText(raw.replace('-', ' ').replace('_', ' '));
        return BedrockTextUtil.titleCase(clean);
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
