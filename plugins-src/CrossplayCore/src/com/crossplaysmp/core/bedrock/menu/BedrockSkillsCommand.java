package com.crossplaysmp.core.bedrock.menu;

import com.crossplaysmp.core.CrossplayCorePlugin;

import dev.aurelium.auraskills.api.AuraSkillsApi;
import dev.aurelium.auraskills.api.AuraSkillsProvider;
import dev.aurelium.auraskills.api.ability.Ability;
import dev.aurelium.auraskills.api.mana.ManaAbility;
import dev.aurelium.auraskills.api.skill.Skill;
import dev.aurelium.auraskills.api.skill.Skills;
import dev.aurelium.auraskills.api.stat.Stat;
import dev.aurelium.auraskills.api.stat.Stats;
import dev.aurelium.auraskills.api.trait.Trait;
import dev.aurelium.auraskills.api.user.SkillsUser;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class BedrockSkillsCommand implements CommandExecutor, Listener {
    private static final Set<String> SKILLS_CMDS = Set.of("skills", "skill", "sk");
    private static final Set<String> STATS_CMDS = Set.of("stats", "st");
    private static final java.util.Map<String, Skills> DIRECT_SKILL_CMDS = java.util.Map.ofEntries(
            java.util.Map.entry("farming", Skills.FARMING),
            java.util.Map.entry("foraging", Skills.FORAGING),
            java.util.Map.entry("mining", Skills.MINING),
            java.util.Map.entry("fishing", Skills.FISHING),
            java.util.Map.entry("excavation", Skills.EXCAVATION),
            java.util.Map.entry("archery", Skills.ARCHERY),
            java.util.Map.entry("defense", Skills.DEFENSE),
            java.util.Map.entry("fighting", Skills.FIGHTING),
            java.util.Map.entry("agility", Skills.AGILITY),
            java.util.Map.entry("alchemy", Skills.ALCHEMY),
            java.util.Map.entry("enchanting", Skills.ENCHANTING)
    );
    private static final Pattern BRACE_PLACEHOLDER = Pattern.compile("\\{[^}]+}");

    private final CrossplayCorePlugin plugin;

    public BedrockSkillsCommand(CrossplayCorePlugin plugin) {
        this.plugin = plugin;
    }

    private boolean isBedrockPlayer(Player player) {
        return plugin.getServer().getPluginManager().isPluginEnabled("floodgate")
                && FloodgateApi.getInstance().isFloodgatePlayer(player.getUniqueId());
    }

    private boolean isAuraSkillsEnabled() {
        if (!plugin.getServer().getPluginManager().isPluginEnabled("AuraSkills")) {
            return false;
        }
        try {
            return AuraSkillsProvider.getInstance() != null;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    public void logSkillsAudit() {
        if (!isAuraSkillsEnabled()) {
            plugin.getLogger().warning("Bedrock /skills audit skipped: AuraSkills not enabled.");
            return;
        }
        AuraSkillsApi api = AuraSkillsProvider.getInstance();
        int skills = collectEnabledSkills(api).size();
        int stats = collectEnabledStats(api).size();
        plugin.getLogger().info("Bedrock /skills audit: " + skills + " enabled skills, " + stats + " enabled stats.");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!isBedrockPlayer(player) || !isAuraSkillsEnabled()) {
            return;
        }

        String raw = event.getMessage().trim();
        String[] parts = raw.split("\\s+");
        if (parts.length != 1) {
            return;
        }

        String cmd = BedrockTextUtil.normalizeCommandRoot(parts[0]);
        if (SKILLS_CMDS.contains(cmd)) {
            event.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    openSkillsMenu(player);
                }
            });
        } else if (STATS_CMDS.contains(cmd)) {
            event.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    openStatsMenu(player, false);
                }
            });
        } else if (DIRECT_SKILL_CMDS.containsKey(cmd)) {
            Skills directSkill = DIRECT_SKILL_CMDS.get(cmd);
            event.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline() || !isAuraSkillsEnabled()) {
                    return;
                }
                AuraSkillsApi api = AuraSkillsProvider.getInstance();
                SkillsUser user = api.getUser(player.getUniqueId());
                if (user == null || !user.isLoaded() || !directSkill.isEnabled()) {
                    openSkillsMenu(player);
                } else {
                    openSkillDetail(player, api, user, directSkill);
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
        boolean isStats = command.getName().equalsIgnoreCase("bstats");
        if (!isBedrockPlayer(player) || !isAuraSkillsEnabled()) {
            player.chat(isStats ? "/auraskills:stats" : "/auraskills:skills");
            return true;
        }
        if (isStats) {
            openStatsMenu(player, false);
        } else {
            openSkillsMenu(player);
        }
        return true;
    }

    private void openSkillsMenu(Player player) {
        if (!isAuraSkillsEnabled()) {
            return;
        }
        AuraSkillsApi api = AuraSkillsProvider.getInstance();
        SkillsUser user = api.getUser(player.getUniqueId());
        if (user == null || !user.isLoaded()) {
            SimpleForm.Builder loading = SimpleForm.builder()
                    .title("\u00A73\u00A7lCrossplay SMP \u00A7r\u00A78| \u00A75\u00A7lSkills")
                    .content("\u00A7fYour skill data is still loading.\n\u00A7fPlease try again in a moment!")
                    .button("\u00A71\u00A7l< Back to Progress", FormImage.Type.PATH, "textures/items/arrow")
                    .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                        if (player.isOnline()) {
                            player.chat("/progress");
                        }
                    }));
            FloodgateApi.getInstance().sendForm(player.getUniqueId(), loading);
            return;
        }

        Locale locale = user.getLocale() != null ? user.getLocale() : Locale.ENGLISH;
        String header = "\u00A7fSkill Total: \u00A7d" + user.getPowerLevel()
                + " \u00A7f| \u00A7eAvg: \u00A7f" + BedrockTextUtil.formatNumber(user.getSkillAverage());

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A73\u00A7lCrossplay SMP \u00A7r\u00A78| \u00A75\u00A7lSkills")
                .content(header);

        List<Runnable> actions = new ArrayList<>();

        form.button("\u00A76\u00A7lView All Stats\n\u00A7r\u00A78View all player stats",
                FormImage.Type.PATH, "textures/items/nether_star");
        actions.add(() -> openStatsMenu(player, true));

        for (Skill skill : collectEnabledSkills(api)) {
            int lvl = user.getSkillLevel(skill);
            int maxLvl = skill.getMaxLevel();
            double xp = user.getSkillXp(skill);
            int req = (lvl < maxLvl) ? api.getXpRequirements().getXpRequired(skill, lvl + 1) : 0;
            String subtitle;
            if (lvl >= maxLvl) {
                subtitle = "\u00A72MAX LEVEL";
            } else {
                int pct = req > 0 ? (int) Math.round(Math.min(100.0, (xp / req) * 100.0)) : 0;
                subtitle = "\u00A78XP: " + BedrockTextUtil.formatNumber(xp)
                        + "/" + BedrockTextUtil.formatNumber(req) + " (" + pct + "%)";
            }
            String name = BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(skill.getDisplayName(locale)));
            form.button("\u00A70\u00A7l" + name + " \u00A78| \u00A75Lv. " + lvl + "\n" + "\u00A7r" + subtitle,
                    FormImage.Type.PATH, iconForSkill(skill));
            actions.add(() -> openSkillDetail(player, api, user, skill));
        }

        form.button("\u00A71\u00A7lSkill Leaderboard\n\u00A7r\u00A78View top players",
                FormImage.Type.PATH, "textures/items/gold_ingot");
        actions.add(() -> player.chat("/skilltop"));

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

    private void openSkillDetail(Player player, AuraSkillsApi api, SkillsUser user, Skill skill) {
        Locale locale = user.getLocale() != null ? user.getLocale() : Locale.ENGLISH;
        int lvl = user.getSkillLevel(skill);
        int maxLvl = skill.getMaxLevel();
        double xp = user.getSkillXp(skill);
        int req = (lvl < maxLvl) ? api.getXpRequirements().getXpRequired(skill, lvl + 1) : 0;
        String skillName = BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(skill.getDisplayName(locale)));

        List<String> lines = new ArrayList<>();
        String desc = BedrockTextUtil.cleanText(skill.getDescription(locale));
        if (!desc.isEmpty()) {
            lines.add("\u00A7f" + BedrockTextUtil.stripColors(desc));
            lines.add("");
        }

        if (lvl >= maxLvl) {
            lines.add("\u00A7aMAX LEVEL (" + lvl + "/" + maxLvl + ")");
        } else {
            lines.add("\u00A7fLevel: \u00A7f" + lvl + "/" + maxLvl);
            lines.add(BedrockTextUtil.progressBar(xp, req, 14) + " \u00A7f"
                    + BedrockTextUtil.formatNumber(xp) + "/" + BedrockTextUtil.formatNumber(req) + " XP");
        }

        List<Ability> abilities = skill.getAbilities();
        if (abilities != null && !abilities.isEmpty()) {
            lines.add("");
            lines.add("\u00A7ePassive Abilities:");
            for (Ability ab : abilities) {
                if (ab == null || !ab.isEnabled()) {
                    continue;
                }
                int aLvl = user.getAbilityLevel(ab);
                String abName = BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(ab.getDisplayName(locale)));
                String status = aLvl > 0
                        ? "\u00A7a" + abName + " (Lv. " + aLvl + ")"
                        : "\u00A7f" + abName + " (Unlocks Lv. " + ab.getUnlock() + ")";
                lines.add(status);

                int evalLvl = Math.max(1, aLvl);
                String abDesc = ab.getDescription(locale);
                if (abDesc != null && !abDesc.isBlank()) {
                    String formatted = abDesc
                            .replace("{value}", BedrockTextUtil.formatNumber(ab.getValue(evalLvl)))
                            .replace("{value_2}", BedrockTextUtil.formatNumber(ab.getSecondaryValue(evalLvl)))
                            .replace("{radius}", BedrockTextUtil.formatNumber(ab.optionDouble("radius", 0)));
                    formatted = BRACE_PLACEHOLDER.matcher(formatted).replaceAll("");
                    String cleaned = BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(formatted));
                    if (!cleaned.isEmpty()) {
                        lines.add(" \u00A7f- " + cleaned);
                    }
                }
            }
        }

        ManaAbility ma = skill.getManaAbility();
        if (ma != null && ma.isEnabled()) {
            lines.add("");
            lines.add("\u00A7bMana Ability:");
            int mLvl = user.getManaAbilityLevel(ma);
            int evalLvl = Math.max(1, mLvl);
            String mName = BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(ma.getDisplayName(locale)));
            lines.add(mLvl > 0
                    ? "\u00A7b" + mName + " (Lv. " + mLvl + ")"
                    : "\u00A7f" + mName + " (Unlocks Lv. " + ma.getUnlock() + ")");
            String mDesc = ma.getDescription(locale);
            if (mDesc != null && !mDesc.isBlank()) {
                String valStr = BedrockTextUtil.formatNumber(ma.getDisplayValue(evalLvl));
                String formatted = mDesc
                        .replace("{value}", valStr)
                        .replace("{duration}", valStr);
                formatted = BRACE_PLACEHOLDER.matcher(formatted).replaceAll("");
                String cleaned = BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(formatted));
                if (!cleaned.isEmpty()) {
                    lines.add(" \u00A7f- " + cleaned);
                }
            }
            lines.add(" \u00A7fMana: \u00A7b" + BedrockTextUtil.formatNumber(ma.getManaCost(evalLvl))
                    + " \u00A7f| \u00A7eCooldown: \u00A7f" + BedrockTextUtil.formatNumber(ma.getCooldown(evalLvl)) + "s");
        }

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A75\u00A7l" + skillName + " \u00A78| \u00A70Lv. " + lvl)
                .content(String.join("\n", lines))
                .button("\u00A71\u00A7l< Back to Skills", FormImage.Type.PATH, "textures/items/arrow")
                .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        openSkillsMenu(player);
                    }
                }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openStatsMenu(Player player, boolean fromSkills) {
        if (!isAuraSkillsEnabled()) {
            return;
        }
        AuraSkillsApi api = AuraSkillsProvider.getInstance();
        SkillsUser user = api.getUser(player.getUniqueId());
        if (user == null || !user.isLoaded()) {
            SimpleForm.Builder loading = SimpleForm.builder()
                    .title("\u00A73\u00A7lCrossplay SMP \u00A7r\u00A78| \u00A76\u00A7lStats")
                    .content("\u00A7fYour stat data is still loading.\n\u00A7fPlease try again in a moment!")
                    .button("\u00A71\u00A7l< Back", FormImage.Type.PATH, "textures/items/arrow")
                    .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                        if (player.isOnline()) {
                            if (fromSkills) openSkillsMenu(player); else player.chat("/progress");
                        }
                    }));
            FloodgateApi.getInstance().sendForm(player.getUniqueId(), loading);
            return;
        }

        Locale locale = user.getLocale() != null ? user.getLocale() : Locale.ENGLISH;
        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A73\u00A7lCrossplay SMP \u00A7r\u00A78| \u00A76\u00A7lStats")
                .content("\u00A7fTap any stat to view its active bonuses.");

        List<Runnable> actions = new ArrayList<>();
        for (Stat stat : collectEnabledStats(api)) {
            String sName = BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(stat.getDisplayName(locale)));
            double val = user.getStatLevel(stat);
            form.button("\u00A70\u00A7l" + sName + "\n\u00A7r\u00A76Level: " + BedrockTextUtil.formatNumber(val),
                    FormImage.Type.PATH, iconForStat(stat));
            actions.add(() -> openStatDetail(player, user, stat, fromSkills));
        }

        form.button("\u00A71\u00A7l< Back to Skills", FormImage.Type.PATH, "textures/items/arrow");
        actions.add(() -> openSkillsMenu(player));
        if (!fromSkills) {
            form.button("\u00A71\u00A7l< Back to Progress", FormImage.Type.PATH, "textures/items/arrow");
            actions.add(() -> player.chat("/progress"));
        }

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

    private void openStatDetail(Player player, SkillsUser user, Stat stat, boolean fromSkills) {
        Locale locale = user.getLocale() != null ? user.getLocale() : Locale.ENGLISH;
        String sName = BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(stat.getDisplayName(locale)));
        List<String> lines = new ArrayList<>();
        lines.add("\u00A7eLevel: \u00A7f" + BedrockTextUtil.formatNumber(user.getStatLevel(stat)));
        String desc = BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(stat.getDescription(locale)));
        if (!desc.isEmpty()) {
            lines.add("\u00A7f" + desc);
        }

        if (stat.getTraits() != null && !stat.getTraits().isEmpty()) {
            lines.add("");
            lines.add("\u00A7aActive Bonuses:");
            for (Trait trait : stat.getTraits()) {
                if (trait == null || !trait.isEnabled()) {
                    continue;
                }
                double eff = user.getEffectiveTraitLevel(trait);
                String tName = BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(trait.getDisplayName(locale)));
                String display = BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(trait.getMenuDisplay(eff, locale)));
                lines.add(" \u00A7f- \u00A7f" + tName + ": \u00A7a" + (display.isEmpty() ? BedrockTextUtil.formatNumber(eff) : display));
            }
        }

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A76\u00A7l" + sName)
                .content(String.join("\n", lines))
                .button("\u00A71\u00A7l< Back to Stats", FormImage.Type.PATH, "textures/items/arrow")
                .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        openStatsMenu(player, fromSkills);
                    }
                }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private List<Skill> collectEnabledSkills(AuraSkillsApi api) {
        Set<Skill> ordered = new LinkedHashSet<>();
        for (Skill s : Skills.values()) {
            if (s.isEnabled()) {
                ordered.add(s);
            }
        }
        if (api.getGlobalRegistry().getSkills() != null) {
            for (Skill s : api.getGlobalRegistry().getSkills()) {
                if (s != null && s.isEnabled()) {
                    ordered.add(s);
                }
            }
        }
        return new ArrayList<>(ordered);
    }

    private List<Stat> collectEnabledStats(AuraSkillsApi api) {
        Set<Stat> ordered = new LinkedHashSet<>();
        for (Stat s : Stats.values()) {
            if (s.isEnabled()) {
                ordered.add(s);
            }
        }
        if (api.getGlobalRegistry().getStats() != null) {
            for (Stat s : api.getGlobalRegistry().getStats()) {
                if (s != null && s.isEnabled()) {
                    ordered.add(s);
                }
            }
        }
        return new ArrayList<>(ordered);
    }

    private String iconForSkill(Skill skill) {
        String key = skill.name().toUpperCase(Locale.ROOT);
        return switch (key) {
            case "FARMING" -> "textures/items/diamond_hoe";
            case "FORAGING" -> "textures/items/diamond_axe";
            case "MINING" -> "textures/items/diamond_pickaxe";
            case "FISHING" -> "textures/items/fishing_rod_uncast";
            case "EXCAVATION" -> "textures/items/diamond_shovel";
            case "ARCHERY" -> "textures/items/bow_standby";
            case "FIGHTING" -> "textures/items/diamond_sword";
            case "DEFENSE" -> "textures/items/diamond_chestplate";
            case "AGILITY" -> "textures/items/feather";
            case "ENDURANCE" -> "textures/items/apple_golden";
            case "ALCHEMY" -> "textures/items/potion_bottle_drinkable";
            case "ENCHANTING" -> "textures/blocks/enchanting_table_side";
            case "SORCERY" -> "textures/items/blaze_powder";
            case "HEALING" -> "textures/items/potion_bottle_splash";
            case "FORGING" -> "textures/blocks/anvil_base";
            default -> "textures/items/nether_star";
        };
    }

    private String iconForStat(Stat stat) {
        String key = stat.name().toUpperCase(Locale.ROOT);
        return switch (key) {
            case "STRENGTH" -> "textures/items/diamond_sword";
            case "HEALTH" -> "textures/items/apple_golden";
            case "REGENERATION" -> "textures/items/potion_bottle_drinkable";
            case "LUCK" -> "textures/items/emerald";
            case "WISDOM" -> "textures/items/experience_bottle";
            case "TOUGHNESS" -> "textures/items/diamond_chestplate";
            case "CRIT_CHANCE" -> "textures/items/blaze_powder";
            case "CRIT_DAMAGE" -> "textures/items/gold_sword";
            case "SPEED" -> "textures/items/feather";
            default -> "textures/items/nether_star";
        };
    }
}
