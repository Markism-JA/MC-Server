package com.crossplaysmp.core.bedrock.menu;

import com.crossplaysmp.core.CrossplayCorePlugin;

import com.earth2me.essentials.Essentials;
import com.earth2me.essentials.User;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.plugin.Plugin;
import org.geysermc.cumulus.form.CustomForm;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class BedrockHomesCommand implements CommandExecutor, Listener {
    private static final Pattern HOME_NAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_]{1,16}$");
    private static final Set<String> INTERCEPTED_CMDS = Set.of(
            "home", "homes", "ehome", "ehomes", "delhome", "edelhome", "remhome", "eremhome", "rmhome", "ermhome"
    );
    private static final Set<String> SETHOME_CMDS = Set.of(
            "sethome", "esethome", "createhome", "ecreatehome"
    );

    private final CrossplayCorePlugin plugin;

    public BedrockHomesCommand(CrossplayCorePlugin plugin) {
        this.plugin = plugin;
    }

    private boolean isBedrockPlayer(Player player) {
        return plugin.getServer().getPluginManager().isPluginEnabled("floodgate")
                && FloodgateApi.getInstance().isFloodgatePlayer(player.getUniqueId());
    }

    private Essentials getEssentials() {
        Plugin p = plugin.getServer().getPluginManager().getPlugin("Essentials");
        return (p instanceof Essentials ess && ess.isEnabled()) ? ess : null;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!isBedrockPlayer(player) || getEssentials() == null) {
            return;
        }
        String[] parts = event.getMessage().trim().split("\\s+");
        if (parts.length != 1) {
            return;
        }
        String root = BedrockTextUtil.normalizeCommandRoot(parts[0]);
        if (INTERCEPTED_CMDS.contains(root)) {
            event.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    openHomesMenu(player);
                }
            });
        } else if (SETHOME_CMDS.contains(root)) {
            event.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    openCreateHomeForm(player);
                }
            });
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }
        if (!isBedrockPlayer(player) || getEssentials() == null) {
            player.chat("/homegui:home");
            return true;
        }
        openHomesMenu(player);
        return true;
    }

    private void openHomesMenu(Player player) {
        Essentials ess = getEssentials();
        if (ess == null) {
            return;
        }
        User user = ess.getUser(player);
        if (user == null) {
            return;
        }

        List<String> homes = new ArrayList<>(user.getHomes());
        Collections.sort(homes, String.CASE_INSENSITIVE_ORDER);
        int limit = ess.getSettings().getHomeLimit(user);
        boolean isFree = player.hasPermission("essentials.nocommandcost.home")
                || player.hasPermission("essentials.nocommandcost.all");

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A73\u00A7lCrossplay SMP \u00A7r\u00A78| \u00A76\u00A7lHomes")
                .content("\u00A7fSaved Homes: \u00A7e" + homes.size() + "/" + limit
                        + "\n\u00A7fTP Cost: \u00A7f" + (isFree ? "Free (VIP)" : "$100 (5s warmup)"));

        List<Runnable> actions = new ArrayList<>();

        form.button("\u00A72\u00A7l+ Set New Home Here\n\u00A7r\u00A78Save your current location",
                FormImage.Type.PATH, "textures/items/bed_red");
        actions.add(() -> openCreateHomeForm(player));

        for (String homeName : homes) {
            Location loc = null;
            try {
                loc = user.getHome(homeName);
            } catch (Exception ignored) {
                loc = null;
            }
            final Location finalLoc = loc;
            String sub;
            if (loc != null && loc.getWorld() != null) {
                sub = "\u00A78" + formatWorld(loc.getWorld().getName())
                        + " (" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ() + ")";
            } else {
                sub = "\u00A7fTap for options";
            }

            form.button("\u00A70\u00A7l" + BedrockTextUtil.cleanText(homeName) + "\n" + "\u00A7r" + sub,
                    FormImage.Type.PATH, "textures/items/bed_red");
            actions.add(() -> openHomeActionForm(player, homeName, finalLoc, isFree));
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

    private void openCreateHomeForm(Player player) {
        CustomForm.Builder form = CustomForm.builder()
                .title("\u00A72\u00A7lSet New Home")
                .input("Home Name", "Letters, numbers, _ (max 16)", "")
                .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    String raw = resp.asInput();
                    String name = (raw == null) ? "" : raw.trim();
                    if (!HOME_NAME_PATTERN.matcher(name).matches()) {
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                        player.sendMessage("\u00A7cHome names can only use letters, numbers, and _ (1-16 chars).");
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            if (player.isOnline()) {
                                openCreateHomeForm(player);
                            }
                        }, 2L);
                        return;
                    }
                    player.chat("/essentials:sethome " + name);
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (player.isOnline()) {
                            openHomesMenu(player);
                        }
                    }, 3L);
                }))
                .closedOrInvalidResultHandler(() -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        openHomesMenu(player);
                    }
                }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openHomeActionForm(Player player, String homeName, Location loc, boolean isFree) {
        List<String> lines = new ArrayList<>();
        if (loc != null && loc.getWorld() != null) {
            lines.add("\u00A7fWorld: \u00A7f" + formatWorld(loc.getWorld().getName()));
            lines.add("\u00A7fCoords: \u00A7f" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ());
        }
        lines.add("\u00A7fTP Cost: \u00A7f" + (isFree ? "Free (VIP)" : "$100 (5s warmup)"));

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A76\u00A7lHome: " + BedrockTextUtil.cleanText(homeName))
                .content(String.join("\n", lines))
                .button("\u00A72\u00A7lTeleport Here\n\u00A7r\u00A78" + (isFree ? "Free | 5s warmup" : "$100 | 5s warmup"),
                        FormImage.Type.PATH, "textures/items/ender_pearl")
                .button("\u00A76\u00A7lMove Home Here\n\u00A7r\u00A78Update to current spot",
                        FormImage.Type.PATH, "textures/items/bed_red")
                .button("\u00A74\u00A7lDelete Home\n\u00A7r\u00A78Remove this saved home",
                        FormImage.Type.PATH, "textures/blocks/barrier")
                .button("\u00A71\u00A7l< Back to Homes",
                        FormImage.Type.PATH, "textures/items/arrow")
                .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    switch (resp.clickedButtonId()) {
                        case 0 -> player.chat("/essentials:home " + homeName);
                        case 1 -> {
                            player.chat("/essentials:sethome " + homeName);
                            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                                if (player.isOnline()) {
                                    openHomesMenu(player);
                                }
                            }, 3L);
                        }
                        case 2 -> openConfirmDeleteForm(player, homeName);
                        default -> openHomesMenu(player);
                    }
                }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openConfirmDeleteForm(Player player, String homeName) {
        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A7c\u00A7lDelete Home?")
                .content("\u00A7fAre you sure you want to delete home \u00A7f'"
                        + BedrockTextUtil.cleanText(homeName) + "'\u00A7f?\n\u00A7fThis cannot be undone.")
                .button("\u00A74\u00A7lYes, Delete '" + BedrockTextUtil.cleanText(homeName) + "'",
                        FormImage.Type.PATH, "textures/blocks/barrier")
                .button("\u00A76\u00A7l< Cancel", FormImage.Type.PATH, "textures/items/arrow")
                .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    if (resp.clickedButtonId() == 0) {
                        player.chat("/essentials:delhome " + homeName);
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            if (player.isOnline()) {
                                openHomesMenu(player);
                            }
                        }, 3L);
                    } else {
                        openHomesMenu(player);
                    }
                }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private String formatWorld(String raw) {
        if (raw == null || raw.isBlank()) {
            return "Unknown";
        }
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "world" -> "Overworld";
            case "world_nether" -> "Nether";
            case "world_the_end" -> "The End";
            default -> BedrockTextUtil.titleCase(raw);
        };
    }
}
