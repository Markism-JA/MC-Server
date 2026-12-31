package com.crossplaysmp.core.ux;

import com.crossplaysmp.core.CrossplayCorePlugin;

import dev.aurelium.auraskills.api.AuraSkillsApi;
import dev.aurelium.auraskills.api.AuraSkillsProvider;
import dev.aurelium.auraskills.api.stat.Stats;
import dev.aurelium.auraskills.api.user.SkillsUser;
import me.clip.placeholderapi.PlaceholderAPI;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public final class CrossplayExpansion extends PlaceholderExpansion {
    private static final Pattern LEGACY_COLOR = Pattern.compile("(?i)[\u00A7&][0-9a-fk-or]");
    private static final Pattern HEX_TAG = Pattern.compile("(?i)</?#[0-9a-f]{6}>");
    private static final Pattern LEADING_MARKERS = Pattern.compile("^[|\\-\\s]+");
    private static final Pattern NON_ASCII = Pattern.compile("[^\\x20-\\x7E]");

    private final CrossplayCorePlugin plugin;
    private final MenuItemManager menuItemManager;

    public CrossplayExpansion(CrossplayCorePlugin plugin, MenuItemManager menuItemManager) {
        this.plugin = plugin;
        this.menuItemManager = menuItemManager;
    }

    @Override
    public String getIdentifier() {
        return "crossplay";
    }

    @Override
    public String getAuthor() {
        return "CrossplaySMP";
    }

    @Override
    public String getVersion() {
        return "1.0.0";
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onPlaceholderRequest(Player player, String params) {
        if (player == null) {
            return "";
        }
        if (params == null) {
            return null;
        }

        String key = params.toLowerCase(Locale.ROOT);
        switch (key) {
            case "is_bedrock":
                return isBedrockPlayer(player) ? "yes" : "no";
            case "sym_dot":
                return isBedrockPlayer(player) ? "|" : "\u2022";
            case "sym_bullet":
                return isBedrockPlayer(player) ? "-" : "\u2022";
            case "sym_sq":
                return isBedrockPlayer(player) ? "-" : "\u25AA";
            case "sym_arrow":
                return isBedrockPlayer(player) ? ">" : "\u25B8";
            case "sym_rarrow":
                return isBedrockPlayer(player) ? ">" : "\u00BB";
            case "sym_larrow":
                return isBedrockPlayer(player) ? "<" : "\u2190";
            case "sym_to":
                return isBedrockPlayer(player) ? "->" : "\u2192";
            case "sym_star":
                return isBedrockPlayer(player) ? "*" : "\u2605";
            case "sym_check":
                return isBedrockPlayer(player) ? "+" : "\u2713";
            case "sym_cross":
                return isBedrockPlayer(player) ? "x" : "\u2717";
            case "sym_spark":
                return isBedrockPlayer(player) ? "*" : "\u2726";
            case "day": {
                World mainWorld = Bukkit.getWorlds().isEmpty() ? player.getWorld() : Bukkit.getWorlds().get(0);
                long day = (mainWorld.getFullTime() / 24000L) + 1L;
                return String.valueOf(day);
            }
            case "menuitem":
                return (menuItemManager != null && menuItemManager.isEnabled(player)) ? "&aON" : "&cOFF";
            case "menuitem_plain":
                return (menuItemManager != null && menuItemManager.isEnabled(player)) ? "ON" : "OFF";
            case "arm":
            case "res":
                return String.valueOf(computeArmorRating(player));
            case "rerolls_left": {
                if (!isQuestsEnabled()) {
                    return "0";
                }
                int left = QuestRerollHelper.getRerollsLeft(player);
                return left < 0 ? "Inf" : String.valueOf(left);
            }
            case "rerolls_max": {
                if (!isQuestsEnabled()) {
                    return "0";
                }
                int max = QuestRerollHelper.getMaxRerolls();
                return max < 0 ? "Inf" : String.valueOf(max);
            }
            case "rerolls_used": {
                if (!isQuestsEnabled()) {
                    return "0";
                }
                return String.valueOf(QuestRerollHelper.getRerollsUsed(player));
            }
            case "rerolls_reset": {
                if (!isQuestsEnabled()) {
                    return "0m";
                }
                return QuestRerollHelper.formatResetCountdown();
            }
            default:
                break;
        }

        int slotIndex = switch (key) {
            case "quest_header" -> -1;
            case "quest_1" -> 0;
            case "quest_2" -> 1;
            case "quest_3" -> 2;
            default -> -2;
        };
        if (slotIndex == -2) {
            return null;
        }

        List<String> undone = collectUndoneQuests(player);
        if (slotIndex == -1) {
            if (undone.isEmpty()) {
                return "&a&lQuests &7(9/9 Done!)";
            }
            String achieved = PlaceholderAPI.setPlaceholders(player, "%odailyquests_achieved%");
            if (achieved == null || achieved.isBlank() || achieved.startsWith("%")) {
                achieved = "0";
            }
            return "&b&lQuests &7(" + achieved.trim() + "/9)";
        }

        return undone.size() > slotIndex ? undone.get(slotIndex) : "";
    }

    private boolean isQuestsEnabled() {
        return plugin.getServer().getPluginManager().isPluginEnabled("ODailyQuests");
    }

    private int computeArmorRating(Player player) {
        double baseArmor = 0.0;
        double vanillaToughness = 0.0;
        try {
            AttributeInstance armorAttr = player.getAttribute(Attribute.ARMOR);
            if (armorAttr != null) {
                baseArmor = armorAttr.getValue();
            }
            AttributeInstance toughAttr = player.getAttribute(Attribute.ARMOR_TOUGHNESS);
            if (toughAttr != null) {
                vanillaToughness = toughAttr.getValue();
            }
        } catch (Throwable ignored) {
        }

        int protLevels = 0;
        try {
            for (ItemStack piece : player.getInventory().getArmorContents()) {
                if (piece == null || piece.getType().isAir()) {
                    continue;
                }
                protLevels += piece.getEnchantmentLevel(Enchantment.PROTECTION);
            }
        } catch (Throwable ignored) {
        }

        int resistanceAmplifier = -1;
        try {
            PotionEffect resEffect = player.getPotionEffect(PotionEffectType.RESISTANCE);
            if (resEffect != null) {
                resistanceAmplifier = resEffect.getAmplifier();
            }
        } catch (Throwable ignored) {
        }

        double auraToughness = 0.0;
        if (plugin.getServer().getPluginManager().isPluginEnabled("AuraSkills")) {
            try {
                AuraSkillsApi api = AuraSkillsProvider.getInstance();
                if (api != null) {
                    SkillsUser user = api.getUser(player.getUniqueId());
                    if (user != null && user.isLoaded()) {
                        auraToughness = user.getStatLevel(Stats.TOUGHNESS);
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        return computeArmorRating(baseArmor, vanillaToughness, protLevels, resistanceAmplifier, auraToughness);
    }

    public static int computeArmorRating(
            double baseArmor,
            double vanillaToughness,
            int protLevels,
            int resistanceAmplifier,
            double auraToughness
    ) {
        double safeArmor = Math.max(0.0, baseArmor);
        double safeVanillaToughness = Math.max(0.0, vanillaToughness);
        int safeProt = Math.max(0, protLevels);
        int resistanceBonus = (resistanceAmplifier >= 0) ? (resistanceAmplifier + 1) * 5 : 0;
        double safeAuraToughness = Math.max(0.0, auraToughness);
        return Math.max(0, (int) Math.round(
                safeArmor + (safeVanillaToughness * 0.5) + safeProt + resistanceBonus + safeAuraToughness
        ));
    }

    private static List<String> collectUndoneQuests(Player player) {
        List<String> undone = new ArrayList<>(3);
        for (int i = 1; i <= 9; i++) {
            String done = PlaceholderAPI.setPlaceholders(player, "%odailyquests_iscompleted_" + i + "%");
            if (done == null || done.isBlank() || done.startsWith("%")) {
                continue;
            }
            String doneLow = done.trim().toLowerCase(Locale.ROOT);
            if (doneLow.contains("invalid") || doneLow.equals("true")) {
                continue;
            }

            String rawDesc = PlaceholderAPI.setPlaceholders(player, "%odailyquests_desc_" + i + "_4%");
            if (rawDesc == null || rawDesc.isBlank() || rawDesc.startsWith("%")
                    || rawDesc.toLowerCase(Locale.ROOT).contains("invalid")) {
                continue;
            }

            String task = cleanTask(rawDesc);
            if (task.isEmpty()) {
                continue;
            }
            if (task.length() > 19) {
                task = task.substring(0, 17).trim() + "..";
            }

            String prog = PlaceholderAPI.setPlaceholders(player, "%odailyquests_progress_" + i + "%");
            String req = PlaceholderAPI.setPlaceholders(player, "%odailyquests_requiredamount_" + i + "%");
            if (prog == null || prog.isBlank() || prog.startsWith("%")) {
                prog = "0";
            }
            if (req == null || req.isBlank() || req.startsWith("%")) {
                req = "0";
            }

            undone.add(" &7- &f" + task + " &8(&e" + prog.trim() + "&7/" + req.trim() + "&8)");
            if (undone.size() >= 3) {
                break;
            }
        }
        return undone;
    }

    static boolean isBedrockPlayer(Player player) {
        try {
            FloodgateApi api = FloodgateApi.getInstance();
            if (api != null && api.isFloodgatePlayer(player.getUniqueId())) {
                return true;
            }
        } catch (Throwable ignored) {
            // Fallback to prefix check if Floodgate API is unavailable
        }
        return player.getName().startsWith(".");
    }

    private static String cleanTask(String raw) {
        String s = HEX_TAG.matcher(raw).replaceAll("");
        s = LEGACY_COLOR.matcher(s).replaceAll("");
        s = s.trim();
        s = LEADING_MARKERS.matcher(s).replaceAll("");
        s = NON_ASCII.matcher(s).replaceAll("");
        return s.trim();
    }
}
