package com.crossplaysmp.bforms;

import me.jWaypoints.JWaypoints;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;

public final class CrossplayBFormsPlugin extends JavaPlugin {
    public static final MiniMessage MM = MiniMessage.miniMessage();

    @Override
    public void onEnable() {
        PluginManager pm = getServer().getPluginManager();

        Economy economy = null;
        if (pm.isPluginEnabled("Vault")) {
            RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
            if (rsp != null) {
                economy = rsp.getProvider();
            }
        }
        if (economy == null) {
            getLogger().warning("Vault economy provider not found; economy-backed Bedrock forms will be skipped.");
        }

        List<String> hooked = new ArrayList<>();

        PluginCommand bguideCmd = getCommand("bguide");
        if (bguideCmd != null) {
            bguideCmd.setExecutor(new BedrockGuideCommand(this));
            hooked.add("/bguide");
        }

        PluginCommand bprofileCmd = getCommand("bprofile");
        if (bprofileCmd != null) {
            bprofileCmd.setExecutor(new BedrockProfileCommand(this));
            hooked.add("/bprofile");
        }

        if (pm.isPluginEnabled("EconomyShopGUI") && economy != null) {
            BedrockShopCommand shopCmd = new BedrockShopCommand(this, economy);
            pm.registerEvents(shopCmd, this);
            PluginCommand cmd = getCommand("bshop");
            if (cmd != null) {
                cmd.setExecutor(shopCmd);
            }

            BedrockSellGuiCommand sellGuiCmd = new BedrockSellGuiCommand(this, economy);
            pm.registerEvents(sellGuiCmd, this);
            PluginCommand sellCmd = getCommand("bsellgui");
            if (sellCmd != null) {
                sellCmd.setExecutor(sellGuiCmd);
            }
            hooked.add("/bshop");
            hooked.add("/bsellgui");
        }

        if (pm.isPluginEnabled("ModernAuction") && economy != null) {
            BedrockAuctionCommand ahCmd = new BedrockAuctionCommand(this, economy);
            pm.registerEvents(ahCmd, this);
            PluginCommand cmd = getCommand("bah");
            if (cmd != null) {
                cmd.setExecutor(ahCmd);
            }
            hooked.add("/bah");
        }

        if (pm.isPluginEnabled("ODailyQuests")) {
            BedrockQuestsCommand questsCmd = new BedrockQuestsCommand(this);
            pm.registerEvents(questsCmd, this);
            PluginCommand cmd = getCommand("bquests");
            if (cmd != null) {
                cmd.setExecutor(questsCmd);
            }
            hooked.add("/bquests");
        }

        if (pm.isPluginEnabled("AuraSkills")) {
            BedrockSkillsCommand skillsCmd = new BedrockSkillsCommand(this);
            pm.registerEvents(skillsCmd, this);
            PluginCommand sCmd = getCommand("bskills");
            if (sCmd != null) {
                sCmd.setExecutor(skillsCmd);
            }
            PluginCommand stCmd = getCommand("bstats");
            if (stCmd != null) {
                stCmd.setExecutor(skillsCmd);
            }
            hooked.add("/bskills");
            hooked.add("/bstats");
        }

        if (pm.isPluginEnabled("EvenMoreFish")) {
            BedrockFishingCommand fishCmd = new BedrockFishingCommand(this);
            pm.registerEvents(fishCmd, this);
            PluginCommand cmd = getCommand("bfish");
            if (cmd != null) {
                cmd.setExecutor(fishCmd);
            }
            hooked.add("/bfish");
        }

        if (pm.isPluginEnabled("CrazyEnchantments") && economy != null) {
            BedrockEnchantsCommand ceCmd = new BedrockEnchantsCommand(this, economy);
            pm.registerEvents(ceCmd, this);
            PluginCommand cmd = getCommand("bce");
            if (cmd != null) {
                cmd.setExecutor(ceCmd);
            }
            hooked.add("/bce");
        }

        if (pm.isPluginEnabled("Essentials")) {
            BedrockHomesCommand homesCmd = new BedrockHomesCommand(this);
            pm.registerEvents(homesCmd, this);
            PluginCommand cmd = getCommand("bhomes");
            if (cmd != null) {
                cmd.setExecutor(homesCmd);
            }
            hooked.add("/bhomes");

            BedrockBaltopCommand baltopCmd = new BedrockBaltopCommand(this);
            pm.registerEvents(baltopCmd, this);
            PluginCommand btCmd = getCommand("bbaltop");
            if (btCmd != null) {
                btCmd.setExecutor(baltopCmd);
            }
            hooked.add("/bbaltop");
        }

        JWaypoints jwp = null;
        Plugin jwpPlugin = pm.getPlugin("JWaypoints");
        if (jwpPlugin instanceof JWaypoints instance && jwpPlugin.isEnabled()) {
            jwp = instance;
        }
        if (jwp != null) {
            BedrockWaypointsCommand wpCmd = new BedrockWaypointsCommand(this, jwp);
            pm.registerEvents(wpCmd, this);
            PluginCommand cmd = getCommand("bwp");
            if (cmd != null) {
                cmd.setExecutor(wpCmd);
            }
            hooked.add("/bwp");
        }

        if (pm.isPluginEnabled("GriefPrevention")) {
            BedrockClaimsCommand claimsCmd = new BedrockClaimsCommand(this, jwp);
            pm.registerEvents(claimsCmd, this);
            PluginCommand cmd = getCommand("bclaims");
            if (cmd != null) {
                cmd.setExecutor(claimsCmd);
            }
            hooked.add("/bclaims");
        }

        if (economy != null) {
            BedrockRanksCommand ranksCmd = new BedrockRanksCommand(this, economy);
            pm.registerEvents(ranksCmd, this);
            PluginCommand cmd = getCommand("branks");
            if (cmd != null) {
                cmd.setExecutor(ranksCmd);
            }
            hooked.add("/branks");
        }

        getLogger().info("CrossplayBForms enabled (" + String.join(", ", hooked) + ").");
    }

    public static String escapeMiniMessage(String input) {
        if (input == null) {
            return "";
        }
        return input.replace("\\", "\\\\").replace("<", "\\<");
    }
}
