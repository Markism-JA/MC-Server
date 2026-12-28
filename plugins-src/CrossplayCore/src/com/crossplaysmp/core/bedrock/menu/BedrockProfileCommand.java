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
        String farm = papi(player, "%auraskills_farming%", "0");
        String forage = papi(player, "%auraskills_foraging%", "0");
        String mine = papi(player, "%auraskills_mining%", "0");
        String fish = papi(player, "%auraskills_fishing%", "0");
        String excav = papi(player, "%auraskills_excavation%", "0");
        String fight = papi(player, "%auraskills_fighting%", "0");
        String arch = papi(player, "%auraskills_archery%", "0");
        String def = papi(player, "%auraskills_defense%", "0");
        String agil = papi(player, "%auraskills_agility%", "0");
        String alch = papi(player, "%auraskills_alchemy%", "0");
        String ench = papi(player, "%auraskills_enchanting%", "0");

        String hp = papi(player, "%auraskills_hp_max%", "20");
        String str = papi(player, "%auraskills_strength_int%", "0");
        String res = papi(player, "%crossplay_res%", "0%");
        String tough = papi(player, "%auraskills_toughness_int%", "0");
        String critChance = papi(player, "%auraskills_crit_chance_int%", "0");
        String critDmg = papi(player, "%auraskills_crit_damage_int%", "0");
        String mana = papi(player, "%auraskills_mana_max_int%", "20");
        String regen = papi(player, "%auraskills_regeneration_int%", "0");
        String wisdom = papi(player, "%auraskills_wisdom_int%", "0");
        String luck = papi(player, "%auraskills_luck_int%", "0");
        String speed = papi(player, "%auraskills_speed_int%", "0");

        String qDone = papi(player, "%odailyquests_achieved%", "0");
        String qTotal = papi(player, "%odailyquests_total%", "0");
        String rLeft = papi(player, "%crossplay_rerolls_left%", "0");
        String rMax = papi(player, "%crossplay_rerolls_max%", "3");
        String rReset = papi(player, "%crossplay_rerolls_reset%", "-");

        String fishCaught = papi(player, "%emf_total_fish_caught_player%", "0");
        String fishJournal = papi(player, "%emf_fish_caught_out_of_total_player%", "0/86");
        String fishWins = papi(player, "%emf_total_competitions_won_player%", "0");

        String body = String.join("\n",
                "\u00A7b- Profile",
                "\u00A77  Rank: \u00A7f" + rank,
                "\u00A77  Balance: \u00A7a$" + balance,
                "\u00A77  Claims: \u00A76" + claims + " \u00A77blocks",
                "\u00A77  Auctions: \u00A7e" + auctions + " \u00A77active",
                "",
                "\u00A7d- Skills (Lv. " + skillPower + " | Avg " + skillAvg + ")",
                "\u00A77  Farming: \u00A7aLv. " + farm,
                "\u00A77  Foraging: \u00A72Lv. " + forage,
                "\u00A77  Mining: \u00A7fLv. " + mine,
                "\u00A77  Fishing: \u00A7bLv. " + fish,
                "\u00A77  Excavation: \u00A7eLv. " + excav,
                "\u00A77  Fighting: \u00A7cLv. " + fight,
                "\u00A77  Archery: \u00A76Lv. " + arch,
                "\u00A77  Defense: \u00A79Lv. " + def,
                "\u00A77  Agility: \u00A7fLv. " + agil,
                "\u00A77  Alchemy: \u00A7dLv. " + alch,
                "\u00A77  Enchanting: \u00A75Lv. " + ench,
                "",
                "\u00A76- Stats",
                "\u00A77  Health: \u00A7c" + hp + " HP",
                "\u00A77  Strength: \u00A76" + str,
                "\u00A77  Resistance (RES): \u00A7a" + res,
                "\u00A77  Toughness: \u00A7f" + tough,
                "\u00A77  Crit Chance: \u00A7e" + critChance + "%",
                "\u00A77  Crit Damage: \u00A76" + critDmg + "%",
                "\u00A77  Max Mana: \u00A7b" + mana + " MP",
                "\u00A77  Regeneration: \u00A7d" + regen,
                "\u00A77  Wisdom: \u00A73" + wisdom,
                "\u00A77  Luck: \u00A7a" + luck,
                "\u00A77  Speed: \u00A7f" + speed,
                "",
                "\u00A73- Activities",
                "\u00A77  Quests: \u00A7b" + qDone + "\u00A77/9 today \u00A7f(" + qTotal + " total)",
                "\u00A77  Rerolls: \u00A7e" + rLeft + "\u00A77/" + rMax + " \u00A7f(resets in " + rReset + ")",
                "\u00A77  Fishing: \u00A73" + fishCaught + " caught \u00A7f(" + fishJournal + " journal | " + fishWins + " wins)"
        );

        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.title(BedrockTextUtil.cleanText(player.getName()), "\u00A71"))
                .content(body)
                .button(BedrockTextUtil.btnColor("\u00A75", "Skills", "Levels, XP & abilities"),
                        FormImage.Type.PATH, "textures/items/experience_bottle")
                .button(BedrockTextUtil.btnColor("\u00A76", "Stats", "Stat bonuses & details"),
                        FormImage.Type.PATH, "textures/items/nether_star")
                .button(BedrockTextUtil.btnColor("\u00A72", "Refresh Stats", "Reload latest numbers"),
                        FormImage.Type.PATH, "textures/items/compass_item")
                .button(BedrockTextUtil.backBtn("Hub"),
                        FormImage.Type.PATH, "textures/items/arrow")
                .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    switch (resp.clickedButtonId()) {
                        case 0 -> player.chat("/bskills");
                        case 1 -> player.chat("/bstats");
                        case 2 -> openProfile(player);
                        case 3 -> player.chat("/menu");
                        default -> {
                        }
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
