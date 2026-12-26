package com.crossplaysmp.core.bedrock.menu;

import com.crossplaysmp.core.CrossplayCorePlugin;
import com.crossplaysmp.core.ux.LeaderboardService;
import com.crossplaysmp.core.ux.LeaderboardService.Category;
import com.crossplaysmp.core.ux.LeaderboardService.Entry;
import com.crossplaysmp.core.ux.LeaderboardService.Snapshot;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Bedrock-native Top 10 Leaderboards form (/blb), matching the Java /lb GUI
 * with 100% pure ASCII and high-contrast buttons.
 */
public final class BedrockLeaderboardCommand implements CommandExecutor {
    private static final Set<String> ALLOWED_RETURNS = Set.of("menu", "market", "progress");

    private final CrossplayCorePlugin plugin;
    private final LeaderboardService service;

    public BedrockLeaderboardCommand(CrossplayCorePlugin plugin, LeaderboardService service) {
        this.plugin = plugin;
        this.service = service;
    }

    private boolean isBedrockPlayer(Player player) {
        return plugin.getServer().getPluginManager().isPluginEnabled("floodgate")
                && FloodgateApi.getInstance().isFloodgatePlayer(player.getUniqueId());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }
        String ret = (args.length >= 2 && ALLOWED_RETURNS.contains(args[1].toLowerCase(Locale.ROOT)))
                ? args[1].toLowerCase(Locale.ROOT)
                : "menu";
        if (!isBedrockPlayer(player)) {
            player.performCommand(args.length >= 1 ? "lb " + args[0] + " " + ret : "lb");
            return true;
        }
        if (args.length >= 1) {
            Category cat = Category.fromString(args[0]);
            if (cat != null) {
                openCategory(player, cat, ret, false);
                return true;
            }
        }
        openHub(player);
        return true;
    }

    private void openHub(Player player) {
        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.title("Leaderboards", "\u00A76"))
                .content("\u00A77Pick a category to view the Top 10 players:");

        List<Runnable> actions = new ArrayList<>();
        for (Category c : Category.values()) {
            String darkColor = switch (c) {
                case RICHEST -> "\u00A72";
                case SKILLS -> "\u00A75";
                case QUESTS -> "\u00A71";
                case FISHING -> "\u00A73";
                case PLAYTIME -> "\u00A76";
                case MOB_KILLS -> "\u00A74";
            };
            form.button(BedrockTextUtil.btnColor(darkColor, c.getDisplayName(), c.getSubtitle()),
                    FormImage.Type.PATH, c.getBedrockTexture());
            actions.add(() -> openCategory(player, c, "menu", false));
        }

        form.button(BedrockTextUtil.backBtn("Hub"), FormImage.Type.PATH, "textures/items/arrow");
        actions.add(() -> player.chat("/menu"));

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

    private void openCategory(Player player, Category category, String returnMenu, boolean forceRefresh) {
        service.fetch(player, category, forceRefresh, snap -> {
            if (player.isOnline()) {
                renderCategory(player, snap, returnMenu);
            }
        });
    }

    private void renderCategory(Player player, Snapshot snap, String returnMenu) {
        Category cat = snap.category();
        List<String> lines = new ArrayList<>();
        lines.add(cat.getColorCode() + "- " + cat.getDisplayName() + " Summary");
        if (!snap.summaryLine().isEmpty()) {
            lines.add("\u00A77  " + BedrockTextUtil.cleanText(snap.summaryLine()));
        }
        if (snap.viewerRank() > 0) {
            lines.add("\u00A77  Your Rank: \u00A7e#" + snap.viewerRank() + " \u00A77(\u00A7b" + BedrockTextUtil.cleanText(snap.viewerScore()) + "\u00A77)");
        } else {
            lines.add("\u00A77  Your Rank: \u00A7fUnranked");
        }
        lines.add("\u00A77  Updated: \u00A7f" + LeaderboardService.formatSafeTimestamp(snap.updatedAtMs()));
        lines.add("");
        lines.add("\u00A7e- Top 10 Players");

        List<Entry> top10 = snap.top10();
        if (top10.isEmpty()) {
            lines.add("\u00A77  No entries recorded yet.");
        } else {
            for (int i = 0; i < top10.size(); i++) {
                Entry e = top10.get(i);
                String rankColor = (i == 0) ? "\u00A76" : (i == 1 ? "\u00A7f" : (i == 2 ? "\u00A7e" : "\u00A77"));
                String cleanName = BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(e.name()));
                String cleanScore = BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(e.formattedValue()));
                lines.add("  " + rankColor + "#" + (i + 1) + " \u00A7f" + cleanName + " \u00A77- \u00A7b" + cleanScore);
            }
        }

        String backLabel = returnMenu.equals("market") ? "Market" : (returnMenu.equals("progress") ? "Progress" : "Leaderboards");

        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.title("Top 10 " + cat.getDisplayName(), "\u00A76"))
                .content(String.join("\n", lines))
                .button(BedrockTextUtil.btnColor("\u00A72", "Refresh", "Reload latest rankings"),
                        FormImage.Type.PATH, "textures/items/compass_item")
                .button(BedrockTextUtil.backBtn(backLabel),
                        FormImage.Type.PATH, "textures/items/arrow")
                .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    int idx = resp.clickedButtonId();
                    if (idx == 0) {
                        openCategory(player, cat, returnMenu, true);
                    } else if (idx == 1) {
                        if (returnMenu.equals("market")) {
                            player.chat("/market");
                        } else if (returnMenu.equals("progress")) {
                            player.chat("/progress");
                        } else {
                            openHub(player);
                        }
                    }
                }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }
}
