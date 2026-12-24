package com.crossplaysmp.nav;

import me.jWaypoints.JWaypoints;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class BedrockWaypointsCommand implements CommandExecutor, Listener {
    private static final Set<String> INTERCEPTED_ROOTS = Set.of(
            "/wp", "/waypoints", "/jwaypoints:wp", "/jwaypoints:waypoints"
    );

    private final CrossplayNavPlugin plugin;
    private final JWaypoints jwp;
    private final WaypointTpManager waypointTpManager;

    public BedrockWaypointsCommand(CrossplayNavPlugin plugin, JWaypoints jwp, WaypointTpManager waypointTpManager) {
        this.plugin = plugin;
        this.jwp = jwp;
        this.waypointTpManager = waypointTpManager;
    }

    private boolean isBedrockPlayer(Player player) {
        return plugin.getServer().getPluginManager().isPluginEnabled("floodgate")
                && FloodgateApi.getInstance().isFloodgatePlayer(player.getUniqueId());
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
            Bukkit.dispatchCommand(player, "wp gui");
            return true;
        }
        openWaypointsHub(player);
        return true;
    }

    private void openWaypointsHub(Player player) {
        Map<String, Location> wps = jwp.getWaypointManager().getPlayerWaypoints(player);
        int count = wps != null ? wps.size() : 0;
        int limit = jwp.getWaypointManager().getWaypointLimit();
        boolean hasActive = jwp.getNavigationManager().hasActiveWaypoint(player);

        StringBuilder content = new StringBuilder();
        content.append("\u00A7fSaved: \u00A7f").append(count).append("/").append(limit);
        if (hasActive) {
            content.append("\n\u00A7aGPS Active: \u00A7fFollowing arrow");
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

        if (wps != null && !wps.isEmpty()) {
            List<String> names = new ArrayList<>(wps.keySet());
            names.sort(String.CASE_INSENSITIVE_ORDER);
            for (String name : names) {
                Location loc = wps.get(name);
                if (loc == null || loc.getWorld() == null) {
                    continue;
                }
                String cleanName = BedrockTextUtil.cleanText(name);
                String worldLabel = formatWorld(loc.getWorld());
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

    private void openCreateWaypointForm(Player player) {
        if (!jwp.getWaypointManager().canCreateWaypoint(player)) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cYou have reached your waypoint limit (" + jwp.getWaypointManager().getWaypointLimit() + ").");
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    openWaypointsHub(player);
                }
            }, 2L);
            return;
        }

        CustomForm.Builder form = CustomForm.builder()
                .title("\u00A72\u00A7lSave Current Spot")
                .input("Waypoint Name", "e.g. Base, Mine, Village")
                .validResultHandler(resp -> {
                    String rawName = resp.asInput(0);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline()) {
                            return;
                        }
                        String name = rawName == null ? "" : rawName.trim();
                        if (name.isEmpty() || name.contains(" ") || !jwp.getWaypointManager().isValidWaypointName(name)) {
                            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                            player.sendMessage("\u00A7cInvalid waypoint name. Use letters, numbers, or _ (no spaces).");
                        } else if (jwp.getWaypointManager().createWaypoint(player, name, player.getLocation())) {
                            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
                            player.sendMessage("\u00A7aSaved waypoint '\u00A7f" + BedrockTextUtil.cleanText(name) + "\u00A7a'!");
                        } else {
                            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                            player.sendMessage("\u00A7cCould not save waypoint. That name may already exist.");
                        }
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            if (player.isOnline()) {
                                openWaypointsHub(player);
                            }
                        }, 2L);
                    });
                });

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openNavCoordsForm(Player player) {
        CustomForm.Builder form = CustomForm.builder()
                .title("\u00A71\u00A7lNavigate to Coords")
                .input("X Coordinate", "e.g. 250")
                .input("Z Coordinate", "e.g. -120")
                .validResultHandler(resp -> {
                    String xRaw = resp.asInput(0);
                    String zRaw = resp.asInput(1);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline()) {
                            return;
                        }
                        try {
                            int x = Integer.parseInt(xRaw == null ? "" : xRaw.trim());
                            int z = Integer.parseInt(zRaw == null ? "" : zRaw.trim());
                            Bukkit.dispatchCommand(player, "nav " + x + " " + z);
                        } catch (NumberFormatException ex) {
                            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                            player.sendMessage("\u00A7cPlease enter valid whole numbers for X and Z.");
                        }
                    });
                });

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openWaypointDetail(Player player, String name, Location loc) {
        WaypointTpManager.WtpTier tier = WaypointTpManager.getTier(player);
        boolean sameDim = WaypointTpManager.isSameDimension(player, loc);
        String cleanName = BedrockTextUtil.cleanText(name);

        String costLabel;
        String subCost;
        if (tier == WaypointTpManager.WtpTier.LOCKED) {
            costLabel = "\u00A7cUnlocks at \u00A7a[VIP] \u00A77(/ranks)";
            subCost = "Unlocks at [VIP] | Use 3D GPS above!";
        } else if (!sameDim) {
            costLabel = "\u00A7cSame-dimension only";
            subCost = "Same-dimension only";
        } else {
            double cost = WaypointTpManager.calculateCost(player, loc);
            String cdLabel = WaypointTpManager.formatDuration(WaypointTpManager.getCooldownSeconds(tier));
            if (tier == WaypointTpManager.WtpTier.VIP_PLUSPLUS) {
                costLabel = "\u00A7aFree \u00A7f(CD: " + cdLabel + ")";
                subCost = "Free | " + cdLabel + " CD";
            } else if (tier == WaypointTpManager.WtpTier.VIP_PLUS) {
                costLabel = "\u00A7e$" + (int) cost + " \u00A77(max $500, CD: " + cdLabel + ")";
                subCost = "$" + (int) cost + " (max $500) | " + cdLabel + " CD";
            } else {
                costLabel = "\u00A7e$" + (int) cost + " \u00A77(CD: " + cdLabel + ")";
                subCost = "$" + (int) cost + " | " + cdLabel + " CD";
            }
        }

        String content = "\u00A7fWorld: \u00A7f" + formatWorld(loc.getWorld())
                + "\n\u00A7eCoords: \u00A7f" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ()
                + "\n\u00A7eWaypoint TP: " + costLabel;

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A71\u00A7l" + cleanName)
                .content(content)
                .button("\u00A72\u00A7lStart 3D GPS Arrow\n\u00A7r\u00A78Guide me to this spot",
                        FormImage.Type.PATH, "textures/items/compass_item")
                .button("\u00A76\u00A7lTeleport Here\n\u00A7r\u00A78" + subCost,
                        FormImage.Type.PATH, "textures/items/ender_pearl")
                .button("\u00A74\u00A7lDelete Waypoint\n\u00A7r\u00A78Remove this spot",
                        FormImage.Type.PATH, "textures/blocks/barrier")
                .button("\u00A71\u00A7l< Back to Waypoints",
                        FormImage.Type.PATH, "textures/items/arrow")
                .validResultHandler(resp -> {
                    int idx = resp.clickedButtonId();
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline()) {
                            return;
                        }
                        switch (idx) {
                            case 0 -> {
                                jwp.getNavigationManager().activateWaypoint(player, name, loc);
                                player.sendMessage("\u00A7a3D GPS arrow pointing to '\u00A7f" + cleanName + "\u00A7a'.");
                            }
                            case 1 -> {
                                if (tier == WaypointTpManager.WtpTier.LOCKED) {
                                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                                    WaypointTpManager.sendLockedMessage(player);
                                } else if (!sameDim) {
                                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                                    player.sendMessage("\u00A7cWaypoint '\u00A7f" + cleanName
                                            + "\u00A7c' is in \u00A7e" + formatWorld(loc.getWorld())
                                            + "\u00A7c. \u00A77/wtp only works in the same dimension — use a portal, /wp GPS, or /home!");
                                } else {
                                    waypointTpManager.startTeleport(player, name);
                                }
                            }
                            case 2 -> openConfirmDelete(player, name);
                            case 3 -> openWaypointsHub(player);
                            default -> {}
                        }
                    });
                });

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openConfirmDelete(Player player, String name) {
        String cleanName = BedrockTextUtil.cleanText(name);
        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A7c\u00A7lDelete Waypoint")
                .content("\u00A7fDelete waypoint '\u00A7f" + cleanName + "\u00A7f'?\n\u00A7fThis cannot be undone.")
                .button("\u00A74\u00A7lYes, Delete", FormImage.Type.PATH, "textures/blocks/barrier")
                .button("\u00A76\u00A7l< Cancel", FormImage.Type.PATH, "textures/items/arrow")
                .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    if (resp.clickedButtonId() == 0) {
                        if (jwp.getWaypointManager().deleteWaypoint(player, name)) {
                            player.sendMessage("\u00A7eDeleted waypoint '\u00A7f" + cleanName + "\u00A7e'.");
                        } else {
                            player.sendMessage("\u00A7cCould not delete waypoint '\u00A7f" + cleanName + "\u00A7c'.");
                        }
                    }
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (player.isOnline()) {
                            openWaypointsHub(player);
                        }
                    }, 2L);
                }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private static String formatWorld(World world) {
        if (world == null) {
            return "Unknown";
        }
        return switch (world.getEnvironment()) {
            case NORMAL -> "Overworld";
            case NETHER -> "Nether";
            case THE_END -> "The End";
            default -> world.getName();
        };
    }
}
