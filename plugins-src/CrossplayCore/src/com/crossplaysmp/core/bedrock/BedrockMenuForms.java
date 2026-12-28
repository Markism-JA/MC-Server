package com.crossplaysmp.core.bedrock;

import com.crossplaysmp.core.CrossplayCorePlugin;
import com.crossplaysmp.core.bedrock.menu.BedrockAuctionCommand;
import com.crossplaysmp.core.bedrock.menu.BedrockBaltopCommand;
import com.crossplaysmp.core.bedrock.menu.BedrockClaimsCommand;
import com.crossplaysmp.core.bedrock.menu.BedrockEnchantsCommand;
import com.crossplaysmp.core.bedrock.menu.BedrockFishingCommand;
import com.crossplaysmp.core.bedrock.menu.BedrockGuideCommand;
import com.crossplaysmp.core.bedrock.menu.BedrockHomesCommand;
import com.crossplaysmp.core.bedrock.menu.BedrockLeaderboardCommand;
import com.crossplaysmp.core.bedrock.menu.BedrockProfileCommand;
import com.crossplaysmp.core.bedrock.menu.BedrockQuestsCommand;
import com.crossplaysmp.core.bedrock.menu.BedrockRanksCommand;
import com.crossplaysmp.core.bedrock.menu.BedrockSellGuiCommand;
import com.crossplaysmp.core.bedrock.menu.BedrockShopCommand;
import com.crossplaysmp.core.bedrock.menu.BedrockSkillsCommand;
import com.crossplaysmp.core.bedrock.menu.BedrockWaypointsCommand;
import com.crossplaysmp.core.pins.PublicPinStore;
import com.crossplaysmp.core.ux.LeaderboardService;
import me.jWaypoints.JWaypoints;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.PluginManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Registers all native Bedrock menu form commands (/bguide, /bshop, /bah, etc.)
 * located under com.crossplaysmp.core.bedrock.menu.
 */
public final class BedrockMenuForms {
    private BedrockMenuForms() {
    }

    public static List<String> registerAll(
            CrossplayCorePlugin plugin,
            JWaypoints jwp,
            Economy economy,
            PublicPinStore pinStore,
            LeaderboardService leaderboardService
    ) {
        PluginManager pm = plugin.getServer().getPluginManager();
        List<String> registered = new ArrayList<>();

        PluginCommand bguideCmd = plugin.getCommand("bguide");
        if (bguideCmd != null) {
            BedrockGuideCommand guideExecutor = new BedrockGuideCommand(plugin);
            bguideCmd.setExecutor(guideExecutor);
            bguideCmd.setTabCompleter(guideExecutor);
            registered.add("/bguide");
        }

        PluginCommand bprofileCmd = plugin.getCommand("bprofile");
        if (bprofileCmd != null) {
            bprofileCmd.setExecutor(new BedrockProfileCommand(plugin));
            registered.add("/bprofile");
        }

        PluginCommand blbCmd = plugin.getCommand("blb");
        if (blbCmd != null) {
            blbCmd.setExecutor(new BedrockLeaderboardCommand(plugin, leaderboardService));
            registered.add("/blb");
        }

        if (pm.isPluginEnabled("EconomyShopGUI")) {
            BedrockShopCommand shopCmd = new BedrockShopCommand(plugin, economy);
            pm.registerEvents(shopCmd, plugin);
            PluginCommand cmd = plugin.getCommand("bshop");
            if (cmd != null) {
                cmd.setExecutor(shopCmd);
            }

            BedrockSellGuiCommand sellGuiCmd = new BedrockSellGuiCommand(plugin, economy);
            pm.registerEvents(sellGuiCmd, plugin);
            PluginCommand sellCmd = plugin.getCommand("bsellgui");
            if (sellCmd != null) {
                sellCmd.setExecutor(sellGuiCmd);
            }
            registered.add("/bshop");
            registered.add("/bsellgui");
        }

        if (pm.isPluginEnabled("ModernAuction")) {
            BedrockAuctionCommand ahCmd = new BedrockAuctionCommand(plugin, economy);
            pm.registerEvents(ahCmd, plugin);
            PluginCommand cmd = plugin.getCommand("bah");
            if (cmd != null) {
                cmd.setExecutor(ahCmd);
            }
            registered.add("/bah");
        }

        if (pm.isPluginEnabled("ODailyQuests")) {
            BedrockQuestsCommand questsCmd = new BedrockQuestsCommand(plugin);
            pm.registerEvents(questsCmd, plugin);
            PluginCommand cmd = plugin.getCommand("bquests");
            if (cmd != null) {
                cmd.setExecutor(questsCmd);
            }
            registered.add("/bquests");
        }

        if (pm.isPluginEnabled("AuraSkills")) {
            BedrockSkillsCommand skillsCmd = new BedrockSkillsCommand(plugin);
            pm.registerEvents(skillsCmd, plugin);
            PluginCommand sCmd = plugin.getCommand("bskills");
            if (sCmd != null) {
                sCmd.setExecutor(skillsCmd);
            }
            PluginCommand stCmd = plugin.getCommand("bstats");
            if (stCmd != null) {
                stCmd.setExecutor(skillsCmd);
            }
            registered.add("/bskills");
            registered.add("/bstats");
        }

        if (pm.isPluginEnabled("EvenMoreFish")) {
            BedrockFishingCommand fishCmd = new BedrockFishingCommand(plugin);
            pm.registerEvents(fishCmd, plugin);
            PluginCommand cmd = plugin.getCommand("bfish");
            if (cmd != null) {
                cmd.setExecutor(fishCmd);
            }
            registered.add("/bfish");
        }

        if (pm.isPluginEnabled("CrazyEnchantments")) {
            BedrockEnchantsCommand ceCmd = new BedrockEnchantsCommand(plugin, economy);
            pm.registerEvents(ceCmd, plugin);
            PluginCommand cmd = plugin.getCommand("bce");
            if (cmd != null) {
                cmd.setExecutor(ceCmd);
            }
            registered.add("/bce");
        }

        if (pm.isPluginEnabled("Essentials")) {
            BedrockHomesCommand homesCmd = new BedrockHomesCommand(plugin);
            pm.registerEvents(homesCmd, plugin);
            PluginCommand cmd = plugin.getCommand("bhomes");
            if (cmd != null) {
                cmd.setExecutor(homesCmd);
            }
            registered.add("/bhomes");

            BedrockBaltopCommand baltopCmd = new BedrockBaltopCommand(plugin);
            pm.registerEvents(baltopCmd, plugin);
            PluginCommand btCmd = plugin.getCommand("bbaltop");
            if (btCmd != null) {
                btCmd.setExecutor(baltopCmd);
            }
            registered.add("/bbaltop");
        }

        BedrockWaypointsCommand wpCmd = new BedrockWaypointsCommand(plugin, jwp, pinStore);
        pm.registerEvents(wpCmd, plugin);
        PluginCommand bwpCmd = plugin.getCommand("bwp");
        if (bwpCmd != null) {
            bwpCmd.setExecutor(wpCmd);
        }
        registered.add("/bwp");

        PluginCommand bpinsCmd = plugin.getCommand("bpins");
        if (bpinsCmd != null) {
            bpinsCmd.setExecutor(wpCmd);
        }
        registered.add("/bpins");

        if (pm.isPluginEnabled("GriefPrevention")) {
            BedrockClaimsCommand claimsFormCmd = new BedrockClaimsCommand(plugin, jwp);
            pm.registerEvents(claimsFormCmd, plugin);
            PluginCommand cmd = plugin.getCommand("bclaims");
            if (cmd != null) {
                cmd.setExecutor(claimsFormCmd);
            }
            registered.add("/bclaims");
        }

        BedrockRanksCommand ranksCmd = new BedrockRanksCommand(plugin, economy);
        pm.registerEvents(ranksCmd, plugin);
        PluginCommand branksCmd = plugin.getCommand("branks");
        if (branksCmd != null) {
            branksCmd.setExecutor(ranksCmd);
        }
        registered.add("/branks");

        return registered;
    }
}
