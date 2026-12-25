package com.crossplaysmp.core.bedrock.menu;

import com.crossplaysmp.core.CrossplayCorePlugin;

import com.lucidaps.odailyquests.configuration.essentials.QuestPeriods;
import com.lucidaps.odailyquests.configuration.essentials.RerollMaximum;
import com.lucidaps.odailyquests.enums.QuestPeriod;
import com.lucidaps.odailyquests.quests.player.PlayerQuests;
import com.lucidaps.odailyquests.quests.player.QuestsManager;
import com.lucidaps.odailyquests.quests.player.progression.Progression;
import com.lucidaps.odailyquests.quests.player.progression.clickable.QuestContext;
import com.lucidaps.odailyquests.quests.player.progression.clickable.commands.GetQuestCommand;
import com.lucidaps.odailyquests.quests.player.progression.clickable.commands.LocationQuestCommand;
import com.lucidaps.odailyquests.quests.player.progression.clickable.commands.PlaceholderQuestCommand;
import com.lucidaps.odailyquests.quests.types.AbstractQuest;
import com.lucidaps.odailyquests.quests.types.inventory.GetQuest;
import com.lucidaps.odailyquests.quests.types.inventory.LocationQuest;
import com.lucidaps.odailyquests.quests.types.inventory.PlaceholderQuest;
import com.lucidaps.odailyquests.rewards.Reward;
import com.lucidaps.odailyquests.rewards.RewardType;
import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.ItemStack;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.geysermc.floodgate.api.FloodgateApi;

import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class BedrockQuestsCommand implements CommandExecutor, Listener {
    private static final Set<String> INTERCEPTED_CMDS = Set.of(
            "/dq", "/dailyquests", "/dquests", "/quests", "/quest",
            "/odailyquests:dquests", "/odailyquests:dq",
            "/odailyquests:dailyquests", "/odailyquests:quests"
    );

    private final CrossplayCorePlugin plugin;

    public BedrockQuestsCommand(CrossplayCorePlugin plugin) {
        this.plugin = plugin;
    }

    private boolean isBedrockPlayer(Player player) {
        return plugin.getServer().getPluginManager().isPluginEnabled("floodgate")
                && FloodgateApi.getInstance().isFloodgatePlayer(player.getUniqueId());
    }

    private boolean isQuestsEnabled() {
        return plugin.getServer().getPluginManager().isPluginEnabled("ODailyQuests");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!isBedrockPlayer(player) || !isQuestsEnabled()) {
            return;
        }

        String raw = event.getMessage().trim();
        String[] parts = raw.split("\\s+");
        if (parts.length != 1) {
            return;
        }

        if (INTERCEPTED_CMDS.contains(parts[0].toLowerCase(Locale.ROOT))) {
            event.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    openQuestsMenu(player);
                }
            });
        }
    }

    private int getMaxRerolls() {
        try {
            return RerollMaximum.getMaxRerolls();
        } catch (Throwable ignored) {
            return 3;
        }
    }

    private int getRerollsLeft(PlayerQuests pq) {
        int max = getMaxRerolls();
        if (max < 0) {
            return -1;
        }
        int used = 0;
        if (pq != null) {
            try {
                used = Math.max(0, pq.getRecentlyRolled());
            } catch (Throwable ignored) {
            }
        }
        return Math.max(0, max - used);
    }

    private String formatRerollReset() {
        long ms = 0L;
        try {
            ms = QuestPeriods.millisUntilRenewal(QuestPeriod.DAILY, System.currentTimeMillis());
        } catch (Throwable ignored) {
        }
        if (ms <= 0L) {
            ZoneId zone = ZoneId.systemDefault();
            ZonedDateTime now = ZonedDateTime.now(zone);
            ZonedDateTime nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay(zone);
            ms = Math.max(0L, Duration.between(now, nextMidnight).toMillis());
        }
        long totalMinutes = ms / 60000L;
        if (totalMinutes < 1L) {
            return "<1m";
        }
        long hours = totalMinutes / 60L;
        long minutes = totalMinutes % 60L;
        if (hours > 0L) {
            return hours + "h " + minutes + "m";
        }
        return minutes + "m";
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }
        if (!isBedrockPlayer(player) || !isQuestsEnabled()) {
            player.chat("/odailyquests:dquests" + (args.length > 0 ? " " + String.join(" ", args) : ""));
            return true;
        }
        openQuestsMenu(player);
        return true;
    }

    private void openQuestsMenu(Player player) {
        if (!isQuestsEnabled()) {
            return;
        }

        PlayerQuests pq = QuestsManager.getPlayerQuests(player.getName(), QuestPeriod.DAILY);
        if (pq == null && QuestsManager.getActiveQuests() != null) {
            pq = QuestsManager.getActiveQuests().get(player.getName());
        }

        if (pq == null || pq.getQuests() == null || pq.getQuests().isEmpty()) {
            SimpleForm.Builder emptyForm = SimpleForm.builder()
                    .title("\u00A73\u00A7lCrossplay SMP \u00A7r\u00A78| \u00A76\u00A7lDaily Quests")
                    .content("\u00A7fYour daily quests are still loading.\n\u00A7fPlease try again in a moment!")
                    .button("\u00A71\u00A7l< Back to Progress", FormImage.Type.PATH, "textures/items/arrow")
                    .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                        if (player.isOnline()) {
                            player.chat("/progress");
                        }
                    }));
            FloodgateApi.getInstance().sendForm(player.getUniqueId(), emptyForm);
            return;
        }

        final PlayerQuests activePq = pq;
        String countdown = resolveCountdown(player);
        int maxRerolls = getMaxRerolls();
        int leftRerolls = getRerollsLeft(activePq);
        String resetLabel = formatRerollReset();
        StringBuilder header = new StringBuilder();
        header.append("\u00A7fCompleted: \u00A7a")
                .append(activePq.getAchievedQuests()).append("/").append(activePq.getQuests().size())
                .append(" \u00A7f| \u00A7eAll-Time: \u00A7f").append(activePq.getTotalAchievedQuests());
        if (!countdown.isEmpty()) {
            header.append("\n\u00A7fResets in: \u00A7e").append(countdown);
        }
        if (maxRerolls < 0) {
            header.append("\n\u00A7fRerolls left: \u00A7aUnlimited");
        } else {
            header.append("\n\u00A7fRerolls left: \u00A7e").append(leftRerolls).append("/").append(maxRerolls)
                    .append(" \u00A7f| Refreshes in: \u00A7b").append(resetLabel).append(" (midnight)");
        }

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A73\u00A7lCrossplay SMP \u00A7r\u00A78| \u00A76\u00A7lDaily Quests")
                .content(header.toString());

        List<Runnable> actions = new ArrayList<>();
        int slotIdx = 0;

        for (Map.Entry<AbstractQuest, Progression> entry : activePq.getQuests().entrySet()) {
            AbstractQuest quest = entry.getKey();
            Progression prog = entry.getValue();
            if (quest == null || prog == null) {
                slotIdx++;
                continue;
            }

            final int idxCopy = slotIdx;
            String catTag = formatCategoryTag(quest.getCategoryName());
            String name = cleanQuestName(quest, prog);
            boolean done = prog.isAchieved();
            boolean clickable = isTurnInQuest(quest);

            String statusLine;
            if (done) {
                statusLine = "\u00A72DONE";
            } else if (clickable) {
                statusLine = "\u00A76" + prog.getAdvancement() + "/" + prog.getRequiredAmount()
                        + " \u00A78| \u00A7bTap to Check/Turn In";
            } else {
                statusLine = "\u00A76" + prog.getAdvancement() + "/" + prog.getRequiredAmount();
            }

            String texture = done ? "textures/items/emerald" : iconForQuestItem(quest.getMenuItem());
            form.button(catTag + " \u00A70\u00A7l" + BedrockTextUtil.stripColors(name) + "\n" + "\u00A7r" + statusLine,
                    FormImage.Type.PATH, texture);
            actions.add(() -> openQuestDetail(player, activePq, quest, prog, idxCopy));
            slotIdx++;
        }

        form.button("\u00A71\u00A7l< Back to Progress", FormImage.Type.PATH, "textures/items/arrow");
        actions.add(() -> player.chat("/progress"));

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

    private void openQuestDetail(Player player, PlayerQuests pq, AbstractQuest quest, Progression prog, int slotIdx) {
        String name = cleanQuestName(quest, prog);
        String catTag = formatCategoryTag(quest.getCategoryName());
        boolean done = prog.isAchieved();
        int adv = prog.getAdvancement();
        int req = prog.getRequiredAmount();

        List<String> lines = new ArrayList<>();
        lines.add(catTag + " " + (done
                ? "\u00A7aCOMPLETED"
                : "\u00A7e" + adv + "/" + req + " " + BedrockTextUtil.progressBar(adv, req, 12)));

        String rewardLine = formatRewardLine(quest, prog);
        if (quest.getQuestDesc() != null) {
            String displayName = resolveDisplayName(quest, prog);
            for (String rawLine : quest.getQuestDesc()) {
                if (rawLine == null) {
                    continue;
                }
                String sub = rawLine
                        .replace("%progress%", String.valueOf(adv))
                        .replace("%required%", String.valueOf(req))
                        .replace("%reward%", rewardLine)
                        .replace("%displayName%", displayName);
                String cleaned = BedrockTextUtil.cleanText(sub);
                String plain = BedrockTextUtil.stripColors(cleaned).replaceAll("[-=|\\s]+", "");
                if (!plain.isEmpty()) {
                    lines.add(cleaned);
                }
            }
        }

        String explicitReward = buildRewardSummary(quest.getReward(), prog);
        if (!explicitReward.isEmpty()) {
            lines.add("");
            lines.add(explicitReward);
        }

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A71\u00A7l" + BedrockTextUtil.stripColors(name))
                .content(String.join("\n", lines));

        List<Runnable> actions = new ArrayList<>();

        if (!done && isTurnInQuest(quest)) {
            form.button("\u00A72\u00A7lTurn In / Check Quest", FormImage.Type.PATH, "textures/items/emerald");
            actions.add(() -> {
                boolean wasDone = prog.isAchieved();
                try {
                    QuestContext ctx = new QuestContext.Builder(player)
                            .period(QuestPeriod.DAILY)
                            .build();
                    if (quest instanceof GetQuest gq) {
                        new GetQuestCommand(ctx, prog, gq).execute();
                    } else if (quest instanceof LocationQuest lq) {
                        new LocationQuestCommand(ctx, prog, lq).execute();
                    } else if (quest instanceof PlaceholderQuest plq) {
                        new PlaceholderQuestCommand(ctx, prog, plq).execute();
                    }
                    if (!wasDone && prog.isAchieved()) {
                        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.3f);
                    } else if (!prog.isAchieved()) {
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                    }
                } catch (RuntimeException ex) {
                    plugin.getLogger().warning("Bedrock quest turn-in error: " + ex.getMessage());
                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                    player.sendMessage("\u00A7cCould not check this quest right now.");
                }
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()) {
                        openQuestsMenu(player);
                    }
                }, 2L);
            });
        }

        if (!done && player.hasPermission("odailyquests.reroll")) {
            int maxRerolls = getMaxRerolls();
            int leftRerolls = getRerollsLeft(pq);
            String resetLabel = formatRerollReset();
            if (maxRerolls >= 0 && leftRerolls <= 0) {
                form.button("\u00A78\u00A7lNo Rerolls Left\n\u00A7r\u00A78Refreshes in " + resetLabel + " (midnight)",
                        FormImage.Type.PATH, "textures/items/ender_pearl");
                actions.add(() -> {
                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                    player.sendMessage("\u00A7cNo quest rerolls left (0/" + maxRerolls
                            + ")! Refreshes in " + resetLabel + " (midnight).");
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (player.isOnline()) {
                            openQuestsMenu(player);
                        }
                    }, 2L);
                });
            } else {
                String sub = maxRerolls < 0 ? "Unlimited today" : leftRerolls + "/" + maxRerolls + " left today";
                form.button("\u00A76\u00A7lReroll Quest\n\u00A7r\u00A78" + sub,
                        FormImage.Type.PATH, "textures/items/ender_pearl");
                actions.add(() -> {
                    boolean ok = pq.rerollQuest(slotIdx, player, false);
                    player.playSound(player.getLocation(),
                            ok ? Sound.ENTITY_ENDERMAN_TELEPORT : Sound.ENTITY_VILLAGER_NO, 0.7f, 1.1f);
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (player.isOnline()) {
                            openQuestsMenu(player);
                        }
                    }, 2L);
                });
            }
        }

        form.button("\u00A71\u00A7l< Back to Quests", FormImage.Type.PATH, "textures/items/arrow");
        actions.add(() -> openQuestsMenu(player));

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

    private boolean isTurnInQuest(AbstractQuest quest) {
        return quest instanceof GetQuest
                || quest instanceof LocationQuest
                || quest instanceof PlaceholderQuest;
    }

    private String cleanQuestName(AbstractQuest quest, Progression prog) {
        String raw = quest.getQuestName();
        if (raw == null || raw.isBlank()) {
            return "Daily Quest";
        }
        String sub = raw
                .replace("%displayName%", resolveDisplayName(quest, prog))
                .replace("%required%", String.valueOf(prog.getRequiredAmount()));
        String cleaned = BedrockTextUtil.cleanText(sub);
        return cleaned.isEmpty() ? "Daily Quest" : cleaned;
    }

    private String resolveDisplayName(AbstractQuest quest, Progression prog) {
        try {
            String dn = quest.getSelectedDisplayName(prog.getSelectedRequiredIndex());
            if (dn != null && !dn.isBlank()) {
                return BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(dn));
            }
        } catch (RuntimeException ignored) {
            // Ignore missing display name index.
        }
        return "item";
    }

    private String formatRewardLine(AbstractQuest quest, Progression prog) {
        Reward r = quest.getReward();
        if (r == null) {
            return "";
        }
        double amt = prog.hasRewardAmount() ? prog.getRewardAmount() : r.getRewardAmount();
        return BedrockTextUtil.formatMoney(amt);
    }

    private String buildRewardSummary(Reward reward, Progression prog) {
        if (reward == null) {
            return "";
        }
        if (reward.getRewardType() == RewardType.MONEY) {
            double amt = prog.hasRewardAmount() ? prog.getRewardAmount() : reward.getRewardAmount();
            return "\u00A7aReward: \u00A7f$" + BedrockTextUtil.formatMoney(amt);
        }
        String msg = reward.getMessage();
        if (msg != null && !msg.isBlank()) {
            return "\u00A7aReward: \u00A7f" + BedrockTextUtil.cleanText(msg);
        }
        if (reward.getRewardAmount() > 0) {
            double amt = prog.hasRewardAmount() ? prog.getRewardAmount() : reward.getRewardAmount();
            return "\u00A7aReward: \u00A7f" + BedrockTextUtil.formatNumber(amt);
        }
        return "";
    }

    private String formatCategoryTag(String category) {
        if (category == null || category.isBlank()) {
            return "\u00A7f[Quest]";
        }
        return switch (category.toLowerCase(Locale.ROOT)) {
            case "easy" -> "\u00A7a[Easy]";
            case "medium" -> "\u00A76[Med]";
            case "hard" -> "\u00A7c[Hard]";
            default -> "\u00A7f[" + BedrockTextUtil.titleCase(category) + "]";
        };
    }

    private String resolveCountdown(Player player) {
        if (!plugin.getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            return "";
        }
        String raw = PlaceholderAPI.setPlaceholders(player, "%odailyquests_drawin%");
        if (raw == null || raw.isBlank() || raw.startsWith("%")) {
            return "";
        }
        return BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(raw));
    }

    private String iconForQuestItem(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return "textures/items/book_writable";
        }
        String mat = item.getType().name();
        if (mat.contains("PICKAXE")) return "textures/items/diamond_pickaxe";
        if (mat.contains("SWORD")) return "textures/items/diamond_sword";
        if (mat.contains("AXE")) return "textures/items/iron_axe";
        if (mat.contains("SHOVEL")) return "textures/items/iron_shovel";
        if (mat.contains("HOE")) return "textures/items/iron_hoe";
        if (mat.contains("FISHING_ROD") || mat.contains("COD") || mat.contains("SALMON")) return "textures/items/fish_raw";
        if (mat.contains("BOW")) return "textures/items/bow_standby";
        if (mat.contains("WHEAT") || mat.contains("CARROT") || mat.contains("POTATO")) return "textures/items/wheat";
        if (mat.contains("DIAMOND")) return "textures/items/diamond";
        if (mat.contains("EMERALD")) return "textures/items/emerald";
        if (mat.contains("GOLD")) return "textures/items/gold_ingot";
        if (mat.contains("IRON")) return "textures/items/iron_ingot";
        if (mat.contains("SHEARS")) return "textures/items/shears";
        if (mat.contains("BREAD") || mat.contains("STEAK") || mat.contains("COOKED")) return "textures/items/bread";
        if (mat.contains("POTION")) return "textures/items/potion_bottle_drinkable";
        if (mat.contains("EXPERIENCE")) return "textures/items/experience_bottle";
        if (mat.contains("COMPASS") || mat.contains("MAP")) return "textures/items/compass_item";
        return "textures/items/book_writable";
    }
}
