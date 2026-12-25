package com.crossplaysmp.core.bedrock.menu;

import com.crossplaysmp.core.CrossplayCorePlugin;

import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.geysermc.floodgate.api.FloodgateApi;

/**
 * Bedrock-native Character Profile form (/bprofile), matching the Java main menu
 * Character Info Card with pure ASCII, bold title, and spaced readable sections.
 */
public final class BedrockProfileCommand implements CommandExecutor {
    private final CrossplayCorePlugin plugin;

    public BedrockProfileCommand(CrossplayCorePlugin plugin) {
        this.plugin = plugin;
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
        if (!isBedrockPlayer(player)) {
            player.chat("/menu");
            return true;
        }
        openProfile(player);
        return true;
    }

    private void openProfile(Player player) {
        String rank = papi(player, "%vault_prefix%", "Member");
        String balance = papi(player, "%vault_eco_balance_formatted%", "0");
        String claims = papi(player, "%griefprevention_remainingclaims%", "0");
        String auctions = papi(player, "%ah_active_listings%", "0");

        String skillPower = papi(player, "%auraskills_power%", "0");
        String skillAvg = papi(player, "%auraskills_average_int%", "0");
        String skillRank = papi(player, "%auraskills_rank%", "-");
        String hp = papi(player, "%auraskills_hp_max%", "20");
        String str = papi(player, "%auraskills_strength_int%", "0");
        String mana = papi(player, "%auraskills_mana_max_int%", "0");
        String luck = papi(player, "%auraskills_luck_int%", "0");
        String wisdom = papi(player, "%auraskills_wisdom_int%", "0");
        String tough = papi(player, "%auraskills_toughness_int%", "0");

        String qDone = papi(player, "%odailyquests_achieved%", "0");
        String qTotal = papi(player, "%odailyquests_total%", "0");
        String rLeft = papi(player, "%crossplay_rerolls_left%", "0");
        String rMax = papi(player, "%crossplay_rerolls_max%", "3");
        String rReset = papi(player, "%crossplay_rerolls_reset%", "-");

        String fishCaught = papi(player, "%emf_total_fish_caught_player%", "0");
        String fishJournal = papi(player, "%emf_fish_caught_out_of_total_player%", "0/86");
        String fishWins = papi(player, "%emf_total_competitions_won_player%", "0");

        String topName = papi(player, "%auraskills_lb_power_1_name%", "-");
        String topVal = papi(player, "%auraskills_lb_power_1_value%", "0");

        String body = String.join("\n",
                "\u00A7b- Profile",
                "\u00A77  Rank: \u00A7f" + rank,
                "\u00A77  Balance: \u00A7a$" + balance,
                "\u00A77  Claims: \u00A76" + claims + " \u00A77blocks",
                "\u00A77  Auctions: \u00A7e" + auctions + " \u00A77active",
                "",
                "\u00A7d- Skills & Stats",
                "\u00A77  Power: \u00A7dLv. " + skillPower + " \u00A7f(Avg " + skillAvg + " | #" + skillRank + ")",
                "\u00A77  Combat: \u00A7c" + hp + " HP \u00A77| \u00A76" + str + " STR \u00A77| \u00A7b" + mana + " Mana",
                "\u00A77  Bonus: \u00A7a" + luck + " Luck \u00A77| \u00A73" + wisdom + " Wis \u00A77| \u00A7f" + tough + " Tough",
                "",
                "\u00A73- Activities",
                "\u00A77  Quests: \u00A7b" + qDone + "\u00A77/9 today \u00A7f(" + qTotal + " total)",
                "\u00A77  Rerolls: \u00A7e" + rLeft + "\u00A77/" + rMax + " \u00A7f(resets in " + rReset + ")",
                "\u00A77  Fishing: \u00A73" + fishCaught + " caught \u00A7f(" + fishJournal + " journal | " + fishWins + " wins)",
                "",
                "\u00A76- Server Top",
                "\u00A77  #1 Skills: \u00A7f" + topName + " \u00A7d(Lv. " + topVal + ")"
        );

        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.title(BedrockTextUtil.cleanText(player.getName()), "\u00A71"))
                .content(body)
                .button(BedrockTextUtil.btnColor("\u00A72", "Refresh Stats", "Reload latest numbers"),
                        FormImage.Type.PATH, "textures/items/compass_item")
                .button(BedrockTextUtil.backBtn("Hub"),
                        FormImage.Type.PATH, "textures/items/arrow")
                .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    if (resp.clickedButtonId() == 0) {
                        openProfile(player);
                    } else if (resp.clickedButtonId() == 1) {
                        player.chat("/menu");
                    }
                }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private String papi(Player player, String token, String fallback) {
        if (!plugin.getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            return fallback;
        }
        try {
            String raw = PlaceholderAPI.setPlaceholders(player, token);
            if (raw == null || raw.isBlank() || raw.equalsIgnoreCase(token) || raw.startsWith("%")) {
                return fallback;
            }
            String clean = BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(raw));
            return clean.isEmpty() ? fallback : clean;
        } catch (Throwable ignored) {
            return fallback;
        }
    }
}
