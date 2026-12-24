package com.crossplaysmp.nav;

import me.jWaypoints.JWaypoints;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

public final class CrossplayNavPlugin extends JavaPlugin {
    public static final MiniMessage MM = MiniMessage.miniMessage();

    private WaypointTpManager waypointTpManager;
    private TeleportFeedbackListener teleportFeedbackListener;
    private QuestSummaryExpansion questSummaryExpansion;

    @Override
    public void onEnable() {
        JWaypoints jwp = (JWaypoints) getServer().getPluginManager().getPlugin("JWaypoints");
        if (jwp == null) {
            getLogger().severe("JWaypoints plugin not found! Disabling CrossplayNav.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp == null || rsp.getProvider() == null) {
            getLogger().severe("Vault Economy provider not found! Disabling CrossplayNav.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        Economy economy = rsp.getProvider();
        this.waypointTpManager = new WaypointTpManager(this, jwp, economy);

        PluginCommand wtpCmd = getCommand("wtp");
        if (wtpCmd != null) {
            wtpCmd.setExecutor(waypointTpManager);
            wtpCmd.setTabCompleter(waypointTpManager);
        }
        getServer().getPluginManager().registerEvents(waypointTpManager, this);

        NavCommand navCmdExecutor = new NavCommand(jwp);
        PluginCommand navCmd = getCommand("nav");
        if (navCmd != null) {
            navCmd.setExecutor(navCmdExecutor);
            navCmd.setTabCompleter(navCmdExecutor);
        }

        PluginCommand bguideCmd = getCommand("bguide");
        if (bguideCmd != null) {
            bguideCmd.setExecutor(new BedrockGuideCommand(this));
        }

        boolean shopHooked = false;
        if (getServer().getPluginManager().isPluginEnabled("EconomyShopGUI")
                && getServer().getPluginManager().isPluginEnabled("floodgate")) {
            BedrockShopCommand bedrockShop = new BedrockShopCommand(this, economy);
            PluginCommand bshopCmd = getCommand("bshop");
            if (bshopCmd != null) {
                bshopCmd.setExecutor(bedrockShop);
            }
            getServer().getPluginManager().registerEvents(bedrockShop, this);
            getServer().getScheduler().runTask(this, bedrockShop::logShopAudit);
            shopHooked = true;
        }

        boolean questsHooked = false;
        if (getServer().getPluginManager().isPluginEnabled("ODailyQuests")
                && getServer().getPluginManager().isPluginEnabled("floodgate")) {
            BedrockQuestsCommand bedrockQuests = new BedrockQuestsCommand(this);
            PluginCommand bquestsCmd = getCommand("bquests");
            if (bquestsCmd != null) {
                bquestsCmd.setExecutor(bedrockQuests);
            }
            getServer().getPluginManager().registerEvents(bedrockQuests, this);
            questsHooked = true;
        }

        boolean skillsHooked = false;
        if (getServer().getPluginManager().isPluginEnabled("AuraSkills")
                && getServer().getPluginManager().isPluginEnabled("floodgate")) {
            BedrockSkillsCommand bedrockSkills = new BedrockSkillsCommand(this);
            PluginCommand bskillsCmd = getCommand("bskills");
            if (bskillsCmd != null) {
                bskillsCmd.setExecutor(bedrockSkills);
            }
            PluginCommand bstatsCmd = getCommand("bstats");
            if (bstatsCmd != null) {
                bstatsCmd.setExecutor(bedrockSkills);
            }
            getServer().getPluginManager().registerEvents(bedrockSkills, this);
            getServer().getScheduler().runTaskLater(this, bedrockSkills::logSkillsAudit, 40L);
            skillsHooked = true;
        }

        boolean fishingHooked = false;
        if (getServer().getPluginManager().isPluginEnabled("EvenMoreFish")
                && getServer().getPluginManager().isPluginEnabled("floodgate")) {
            BedrockFishingCommand bedrockFishing = new BedrockFishingCommand(this);
            PluginCommand bfishCmd = getCommand("bfish");
            if (bfishCmd != null) {
                bfishCmd.setExecutor(bedrockFishing);
            }
            getServer().getPluginManager().registerEvents(bedrockFishing, this);
            getServer().getScheduler().runTask(this, bedrockFishing::logFishingAudit);
            fishingHooked = true;
        }

        boolean sellboxHooked = false;
        if (getServer().getPluginManager().isPluginEnabled("EconomyShopGUI")
                && getServer().getPluginManager().isPluginEnabled("floodgate")) {
            BedrockSellBoxCommand bedrockSellBox = new BedrockSellBoxCommand(this, economy);
            PluginCommand bsellboxCmd = getCommand("bsellbox");
            if (bsellboxCmd != null) {
                bsellboxCmd.setExecutor(bedrockSellBox);
            }
            getServer().getPluginManager().registerEvents(bedrockSellBox, this);
            sellboxHooked = true;
        }

        boolean ahHooked = false;
        if (getServer().getPluginManager().isPluginEnabled("ModernAuction")
                && getServer().getPluginManager().isPluginEnabled("floodgate")) {
            BedrockAuctionCommand bedrockAh = new BedrockAuctionCommand(this, economy);
            PluginCommand bahCmd = getCommand("bah");
            if (bahCmd != null) {
                bahCmd.setExecutor(bedrockAh);
            }
            getServer().getPluginManager().registerEvents(bedrockAh, this);
            getServer().getScheduler().runTaskLater(this, bedrockAh::logAuctionAudit, 20L);
            ahHooked = true;
        }

        boolean homesHooked = false;
        if (getServer().getPluginManager().isPluginEnabled("Essentials")
                && getServer().getPluginManager().isPluginEnabled("floodgate")) {
            BedrockHomesCommand bedrockHomes = new BedrockHomesCommand(this);
            PluginCommand bhomesCmd = getCommand("bhomes");
            if (bhomesCmd != null) {
                bhomesCmd.setExecutor(bedrockHomes);
            }
            getServer().getPluginManager().registerEvents(bedrockHomes, this);
            homesHooked = true;
        }

        boolean essHooked = false;
        if (getServer().getPluginManager().isPluginEnabled("Essentials")) {
            this.teleportFeedbackListener = new TeleportFeedbackListener(this);
            getServer().getPluginManager().registerEvents(teleportFeedbackListener, this);
            essHooked = true;
        }

        boolean papiHooked = false;
        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            this.questSummaryExpansion = new QuestSummaryExpansion();
            papiHooked = this.questSummaryExpansion.register();
        }

        getLogger().info("CrossplayNav 1.0.0 enabled (JWaypoints + Vault"
                + (essHooked ? " + Essentials countdown sync" : "")
                + (papiHooked ? " + PAPI quest summary" : "")
                + (shopHooked ? " + Bedrock /shop forms" : "")
                + (questsHooked ? " + Bedrock /dq forms" : "")
                + (skillsHooked ? " + Bedrock /skills forms" : "")
                + (fishingHooked ? " + Bedrock /emf forms" : "")
                + (sellboxHooked ? " + Bedrock /sellbox forms" : "")
                + (ahHooked ? " + Bedrock /ah forms" : "")
                + (homesHooked ? " + Bedrock /homes forms" : "") + ")");
    }

    @Override
    public void onDisable() {
        if (questSummaryExpansion != null) {
            questSummaryExpansion.unregister();
            questSummaryExpansion = null;
        }
        if (waypointTpManager != null) {
            waypointTpManager.shutdown();
        }
        if (teleportFeedbackListener != null) {
            teleportFeedbackListener.shutdown();
        }
    }

    public static void sendCountdownTick(Player player, String label, int seconds) {
        Component msg;
        if (label != null && !label.isEmpty()) {
            msg = MM.deserialize("<white>Teleporting to <aqua>" + escapeMiniMessage(label)
                    + "</aqua> in <#E8D72D>" + seconds + "s</#E8D72D>...</white>");
        } else {
            msg = MM.deserialize("<white>Teleporting in <#E8D72D>" + seconds + "s</#E8D72D>...</white>");
        }
        player.sendActionBar(msg);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
        player.spawnParticle(
                Particle.HAPPY_VILLAGER,
                player.getLocation().add(0.0, 1.0, 0.0),
                12, 0.5, 0.5, 0.5, 0.0
        );
    }

    public static void sendComplete(Player player) {
        player.sendActionBar(MM.deserialize("<white>Teleport complete.</white>"));
        player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.0f);
    }

    public static void sendCancelled(Player player, String reason) {
        String text = (reason != null && !reason.isEmpty()) ? reason : "Teleport cancelled.";
        player.sendActionBar(MM.deserialize("<#FF6B6B>" + escapeMiniMessage(text) + "</#FF6B6B>"));
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
    }

    public static String escapeMiniMessage(String input) {
        return input.replace("\\", "\\\\").replace("<", "\\<");
    }
}
