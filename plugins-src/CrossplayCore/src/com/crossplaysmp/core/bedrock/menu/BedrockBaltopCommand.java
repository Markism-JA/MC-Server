package com.crossplaysmp.core.bedrock.menu;

import com.crossplaysmp.core.CrossplayCorePlugin;

import com.earth2me.essentials.Essentials;
import net.essentialsx.api.v2.services.BalanceTop;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.plugin.Plugin;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.geysermc.floodgate.api.FloodgateApi;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Bedrock-native balance leaderboard form (/bbaltop), replacing Essentials'
 * chat output which contains a narrow no-break space (NNSP / U+202F) before AM/PM
 * that renders as a tofu box on Bedrock Edition.
 */
public final class BedrockBaltopCommand implements CommandExecutor, Listener {
    private static final int PAGE_SIZE = 15;
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("MM/dd/yy h:mm a", Locale.US);
    private static final Set<String> INTERCEPTED_CMDS = Set.of(
            "/baltop", "/balancetop", "/essentials:baltop", "/essentials:balancetop"
    );

    private final CrossplayCorePlugin plugin;

    public BedrockBaltopCommand(CrossplayCorePlugin plugin) {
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
        if (parts.length == 0 || !INTERCEPTED_CMDS.contains(parts[0].toLowerCase(Locale.ROOT))) {
            return;
        }
        if (parts.length == 1) {
            event.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    openBaltop(player, 1, false);
                }
            });
        } else if (parts.length == 2) {
            try {
                int page = Math.max(1, Integer.parseInt(parts[1]));
                event.setCancelled(true);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        openBaltop(player, page, false);
                    }
                });
            } catch (NumberFormatException ignored) {
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }
        if (!isBedrockPlayer(player) || getEssentials() == null) {
            player.chat("/essentials:baltop" + (args.length > 0 ? " " + args[0] : ""));
            return true;
        }
        int page = 1;
        if (args.length >= 1) {
            try {
                page = Math.max(1, Integer.parseInt(args[0]));
            } catch (NumberFormatException ignored) {
            }
        }
        openBaltop(player, page, false);
        return true;
    }

    private void openBaltop(Player player, int requestedPage, boolean forceRefresh) {
        Essentials ess = getEssentials();
        if (ess == null) {
            return;
        }
        BalanceTop bt = ess.getBalanceTop();
        Map<UUID, BalanceTop.Entry> cache = bt.getBalanceTopCache();
        if (forceRefresh || cache == null || cache.isEmpty()) {
            bt.calculateBalanceTopMapAsync().whenComplete((v, err) ->
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (player.isOnline()) {
                            renderForm(player, bt, requestedPage);
                        }
                    }));
            return;
        }
        renderForm(player, bt, requestedPage);
    }

    private void renderForm(Player player, BalanceTop bt, int requestedPage) {
        Map<UUID, BalanceTop.Entry> cache = bt.getBalanceTopCache();
        List<BalanceTop.Entry> entries = new ArrayList<>();
        if (cache != null) {
            entries.addAll(cache.values());
        }
        entries.sort(Comparator.comparing(BalanceTop.Entry::getBalance, Comparator.reverseOrder()));

        int totalPages = Math.max(1, (entries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int page = Math.max(1, Math.min(requestedPage, totalPages));
        int start = (page - 1) * PAGE_SIZE;
        int end = Math.min(entries.size(), start + PAGE_SIZE);

        BigDecimal total = bt.getBalanceTopTotal();
        String totalStr = total != null ? BedrockTextUtil.formatMoney(total.doubleValue()) : "0";
        String updated = formatSafeTimestamp(bt.getCacheAge());

        int myRank = -1;
        BigDecimal myBal = BigDecimal.ZERO;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).getUuid().equals(player.getUniqueId())) {
                myRank = i + 1;
                myBal = entries.get(i).getBalance();
                break;
            }
        }

        List<String> lines = new ArrayList<>();
        lines.add("\u00A76- Server Summary");
        lines.add("\u00A77  Server Total: \u00A7a$" + totalStr);
        if (myRank > 0) {
            lines.add("\u00A77  Your Rank: \u00A7e#" + myRank + " \u00A77(\u00A7a$" + BedrockTextUtil.formatMoney(myBal.doubleValue()) + "\u00A77)");
        }
        lines.add("\u00A77  Updated: \u00A7f" + updated);
        lines.add("");
        lines.add("\u00A7e- Top Balances (" + page + "/" + totalPages + ")");
        if (entries.isEmpty()) {
            lines.add("\u00A77  No player balances yet.");
        } else {
            for (int i = start; i < end; i++) {
                BalanceTop.Entry e = entries.get(i);
                String name = BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(e.getDisplayName()));
                if (name.isEmpty()) {
                    name = "Player";
                }
                String money = BedrockTextUtil.formatMoney(e.getBalance().doubleValue());
                String rankColor = (i == 0) ? "\u00A76" : (i == 1 ? "\u00A7f" : (i == 2 ? "\u00A7e" : "\u00A77"));
                lines.add("  " + rankColor + "#" + (i + 1) + " \u00A7f" + name + " \u00A77- \u00A7a$" + money);
            }
        }

        String title = totalPages > 1
                ? BedrockTextUtil.title("Richest (" + page + "/" + totalPages + ")", "\u00A76")
                : BedrockTextUtil.title("Richest", "\u00A76");

        SimpleForm.Builder form = SimpleForm.builder()
                .title(title)
                .content(String.join("\n", lines));

        List<Runnable> actions = new ArrayList<>();
        if (page > 1) {
            int prev = page - 1;
            form.button(BedrockTextUtil.btnColor("\u00A71", "< Previous Page", "Page " + prev + " of " + totalPages),
                    FormImage.Type.PATH, "textures/items/arrow");
            actions.add(() -> openBaltop(player, prev, false));
        }
        if (page < totalPages) {
            int next = page + 1;
            form.button(BedrockTextUtil.btnColor("\u00A71", "Next Page >", "Page " + next + " of " + totalPages),
                    FormImage.Type.PATH, "textures/items/arrow");
            actions.add(() -> openBaltop(player, next, false));
        }

        form.button(BedrockTextUtil.btnColor("\u00A72", "Refresh", "Recalculate leaderboard"),
                FormImage.Type.PATH, "textures/items/compass_item");
        actions.add(() -> openBaltop(player, page, true));

        form.button(BedrockTextUtil.backBtn("Market"),
                FormImage.Type.PATH, "textures/items/arrow");
        actions.add(() -> player.chat("/market"));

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

    private static String formatSafeTimestamp(long epochMs) {
        long ts = epochMs > 0L ? epochMs : System.currentTimeMillis();
        String raw = TIME_FMT.format(Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()));
        // Replace any narrow no-break space (U+202F) or non-breaking space (U+00A0) with normal ASCII space
        return raw.replace('\u202F', ' ').replace('\u00A0', ' ');
    }
}
