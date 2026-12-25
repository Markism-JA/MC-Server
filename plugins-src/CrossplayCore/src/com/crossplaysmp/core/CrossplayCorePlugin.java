package com.crossplaysmp.core;

import com.crossplaysmp.core.auth.AuthMeLoginVisibilityListener;
import com.crossplaysmp.core.bforms.BedrockAuctionCommand;
import com.crossplaysmp.core.bforms.BedrockBaltopCommand;
import com.crossplaysmp.core.bforms.BedrockClaimsCommand;
import com.crossplaysmp.core.bforms.BedrockEnchantsCommand;
import com.crossplaysmp.core.bforms.BedrockFishingCommand;
import com.crossplaysmp.core.bforms.BedrockGuideCommand;
import com.crossplaysmp.core.bforms.BedrockHomesCommand;
import com.crossplaysmp.core.bforms.BedrockProfileCommand;
import com.crossplaysmp.core.bforms.BedrockQuestsCommand;
import com.crossplaysmp.core.bforms.BedrockRanksCommand;
import com.crossplaysmp.core.bforms.BedrockSellGuiCommand;
import com.crossplaysmp.core.bforms.BedrockShopCommand;
import com.crossplaysmp.core.bforms.BedrockSkillsCommand;
import com.crossplaysmp.core.bforms.BedrockWaypointsCommand;
import com.crossplaysmp.core.compat.BackpackSortListener;
import com.crossplaysmp.core.compat.ShopBedrockCacheListener;
import com.crossplaysmp.core.compat.TeleportFeedbackListener;
import com.crossplaysmp.core.map.SquaremapIntegration;
import com.crossplaysmp.core.nav.BedrockNavRenderer;
import com.crossplaysmp.core.nav.NavCommand;
import com.crossplaysmp.core.nav.WaypointGuiManager;
import com.crossplaysmp.core.nav.WaypointTpManager;
import com.crossplaysmp.core.pins.PublicPinStore;
import com.crossplaysmp.core.ux.CrossplayExpansion;
import com.crossplaysmp.core.ux.GuiBackBridgeListener;
import com.crossplaysmp.core.ux.GuideBookCommand;
import com.crossplaysmp.core.ux.MenuItemManager;
import com.crossplaysmp.core.ux.OpenClaimsCommand;
import com.crossplaysmp.core.ux.OpenEnderChestCommand;
import com.crossplaysmp.core.ux.QuestRerollListener;
import me.jWaypoints.JWaypoints;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class CrossplayCorePlugin extends JavaPlugin {
    public static final MiniMessage MM = MiniMessage.miniMessage();
    private static final ConcurrentHashMap<UUID, Long> PRIORITY_ACTIONBAR_UNTIL = new ConcurrentHashMap<>();

    private WaypointTpManager waypointTpManager;
    private TeleportFeedbackListener teleportFeedbackListener;
    private SquaremapIntegration squaremapIntegration;
    private BedrockNavRenderer bedrockNavRenderer;
    private AuthMeLoginVisibilityListener authVisibilityListener;
    private MenuItemManager menuItemManager;
    private CrossplayExpansion expansion;

    @Override
    public void onEnable() {
        PluginManager pm = getServer().getPluginManager();

        Plugin jwpPlugin = pm.getPlugin("JWaypoints");
        if (!(jwpPlugin instanceof JWaypoints jwp) || !jwpPlugin.isEnabled()) {
            getLogger().severe("JWaypoints plugin not found! Disabling CrossplayCore.");
            pm.disablePlugin(this);
            return;
        }

        RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp == null || rsp.getProvider() == null) {
            getLogger().severe("Vault Economy provider not found! Disabling CrossplayCore.");
            pm.disablePlugin(this);
            return;
        }

        Economy economy = rsp.getProvider();
        List<String> modules = new ArrayList<>();

        // --- Nav / Pins / Map / Compat ---
        PublicPinStore pinStore = new PublicPinStore(this);
        this.waypointTpManager = new WaypointTpManager(this, jwp, economy, pinStore);

        PluginCommand wtpCmd = getCommand("wtp");
        if (wtpCmd != null) {
            wtpCmd.setExecutor(waypointTpManager);
            wtpCmd.setTabCompleter(waypointTpManager);
        }
        pm.registerEvents(waypointTpManager, this);

        WaypointGuiManager waypointGuiManager = new WaypointGuiManager(this, jwp, waypointTpManager);
        PluginCommand wpGuiCmd = getCommand("wpgui");
        if (wpGuiCmd != null) {
            wpGuiCmd.setExecutor(waypointGuiManager);
        }
        pm.registerEvents(waypointGuiManager, this);

        NavCommand navCmdExecutor = new NavCommand(jwp, pinStore);
        PluginCommand navCmd = getCommand("nav");
        if (navCmd != null) {
            navCmd.setExecutor(navCmdExecutor);
            navCmd.setTabCompleter(navCmdExecutor);
        }

        PluginCommand pinCmd = getCommand("pin");
        if (pinCmd != null) {
            pinCmd.setExecutor(pinStore);
            pinCmd.setTabCompleter(pinStore);
        }
        PluginCommand unpinCmd = getCommand("unpin");
        if (unpinCmd != null) {
            unpinCmd.setExecutor(pinStore);
            unpinCmd.setTabCompleter(pinStore);
        }
        modules.add("nav/pins");

        if (pm.isPluginEnabled("Essentials")) {
            this.teleportFeedbackListener = new TeleportFeedbackListener(this);
            pm.registerEvents(teleportFeedbackListener, this);
            modules.add("essentials-countdown");
        }

        if (pm.isPluginEnabled("SimpleBackpack") && pm.isPluginEnabled("NeatSort")) {
            Plugin neatSort = pm.getPlugin("NeatSort");
            if (neatSort != null) {
                BackpackSortListener bpSortListener = new BackpackSortListener(this, neatSort);
                if (bpSortListener.isHooked()) {
                    pm.registerEvents(bpSortListener, this);
                    modules.add("backpack-sort");
                }
            }
        }

        if (pm.isPluginEnabled("squaremap")) {
            try {
                this.squaremapIntegration = new SquaremapIntegration(this, pinStore);
                pinStore.setOnChange(squaremapIntegration::refreshPins);
                modules.add("squaremap");
            } catch (Throwable ex) {
                getLogger().warning("Could not initialize Squaremap integration: " + ex.getMessage());
            }
        }

        if (pm.isPluginEnabled("floodgate")) {
            try {
                this.bedrockNavRenderer = new BedrockNavRenderer(this, jwp);
                modules.add("bedrock-nav-arrow");
            } catch (Throwable ex) {
                getLogger().warning("Could not initialize Bedrock nav arrow renderer: " + ex.getMessage());
            }
        }

        if (pm.isPluginEnabled("EconomyShopGUI") && pm.isPluginEnabled("floodgate")) {
            Plugin esgui = pm.getPlugin("EconomyShopGUI");
            if (esgui != null) {
                ShopBedrockCacheListener shopCacheListener = new ShopBedrockCacheListener(this, esgui);
                if (shopCacheListener.isHooked()) {
                    pm.registerEvents(shopCacheListener, this);
                    modules.add("shop-bedrock-cache");
                }
            }
        }

        // --- Auth ---
        if (pm.isPluginEnabled("AuthMe")) {
            this.authVisibilityListener = new AuthMeLoginVisibilityListener(this);
            pm.registerEvents(authVisibilityListener, this);
            modules.add("auth-sky-spawn");
        } else {
            getLogger().warning("AuthMe not found; sky login visibility listener disabled.");
        }

        // --- UX ---
        this.menuItemManager = new MenuItemManager(this);
        pm.registerEvents(menuItemManager, this);
        PluginCommand menuItemCmd = getCommand("menuitem");
        if (menuItemCmd != null) {
            menuItemCmd.setExecutor(menuItemManager);
            menuItemCmd.setTabCompleter(menuItemManager);
        }

        GuideBookCommand handbookCmd = new GuideBookCommand();
        pm.registerEvents(handbookCmd, this);
        PluginCommand hb = getCommand("handbook");
        if (hb != null) {
            hb.setExecutor(handbookCmd);
        }

        PluginCommand ec = getCommand("openec");
        if (ec != null) {
            ec.setExecutor(new OpenEnderChestCommand());
        }

        if (pm.isPluginEnabled("PlaceholderAPI")) {
            this.expansion = new CrossplayExpansion(this, menuItemManager);
            if (expansion.register()) {
                modules.add("papi");
            } else {
                getLogger().warning("Failed to register %crossplay_*% PlaceholderAPI expansion.");
            }
        }

        if (pm.isPluginEnabled("ODailyQuests")) {
            pm.registerEvents(new QuestRerollListener(this), this);
            modules.add("dq-reroll");
        }

        GuiBackBridgeListener backBridge = new GuiBackBridgeListener(this);
        pm.registerEvents(backBridge, this);

        PluginCommand claimsCmd = getCommand("openclaims");
        if (claimsCmd != null) {
            claimsCmd.setExecutor(new OpenClaimsCommand(backBridge));
        }
        modules.add("ux");

        // --- Bedrock Forms ---
        List<String> bforms = new ArrayList<>();

        PluginCommand bguideCmd = getCommand("bguide");
        if (bguideCmd != null) {
            bguideCmd.setExecutor(new BedrockGuideCommand(this));
            bforms.add("/bguide");
        }

        PluginCommand bprofileCmd = getCommand("bprofile");
        if (bprofileCmd != null) {
            bprofileCmd.setExecutor(new BedrockProfileCommand(this));
            bforms.add("/bprofile");
        }

        if (pm.isPluginEnabled("EconomyShopGUI")) {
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
            bforms.add("/bshop");
            bforms.add("/bsellgui");
        }

        if (pm.isPluginEnabled("ModernAuction")) {
            BedrockAuctionCommand ahCmd = new BedrockAuctionCommand(this, economy);
            pm.registerEvents(ahCmd, this);
            PluginCommand cmd = getCommand("bah");
            if (cmd != null) {
                cmd.setExecutor(ahCmd);
            }
            bforms.add("/bah");
        }

        if (pm.isPluginEnabled("ODailyQuests")) {
            BedrockQuestsCommand questsCmd = new BedrockQuestsCommand(this);
            pm.registerEvents(questsCmd, this);
            PluginCommand cmd = getCommand("bquests");
            if (cmd != null) {
                cmd.setExecutor(questsCmd);
            }
            bforms.add("/bquests");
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
            bforms.add("/bskills");
            bforms.add("/bstats");
        }

        if (pm.isPluginEnabled("EvenMoreFish")) {
            BedrockFishingCommand fishCmd = new BedrockFishingCommand(this);
            pm.registerEvents(fishCmd, this);
            PluginCommand cmd = getCommand("bfish");
            if (cmd != null) {
                cmd.setExecutor(fishCmd);
            }
            bforms.add("/bfish");
        }

        if (pm.isPluginEnabled("CrazyEnchantments")) {
            BedrockEnchantsCommand ceCmd = new BedrockEnchantsCommand(this, economy);
            pm.registerEvents(ceCmd, this);
            PluginCommand cmd = getCommand("bce");
            if (cmd != null) {
                cmd.setExecutor(ceCmd);
            }
            bforms.add("/bce");
        }

        if (pm.isPluginEnabled("Essentials")) {
            BedrockHomesCommand homesCmd = new BedrockHomesCommand(this);
            pm.registerEvents(homesCmd, this);
            PluginCommand cmd = getCommand("bhomes");
            if (cmd != null) {
                cmd.setExecutor(homesCmd);
            }
            bforms.add("/bhomes");

            BedrockBaltopCommand baltopCmd = new BedrockBaltopCommand(this);
            pm.registerEvents(baltopCmd, this);
            PluginCommand btCmd = getCommand("bbaltop");
            if (btCmd != null) {
                btCmd.setExecutor(baltopCmd);
            }
            bforms.add("/bbaltop");
        }

        BedrockWaypointsCommand wpCmd = new BedrockWaypointsCommand(this, jwp, pinStore);
        pm.registerEvents(wpCmd, this);
        PluginCommand bwpCmd = getCommand("bwp");
        if (bwpCmd != null) {
            bwpCmd.setExecutor(wpCmd);
        }
        bforms.add("/bwp");

        if (pm.isPluginEnabled("GriefPrevention")) {
            BedrockClaimsCommand claimsFormCmd = new BedrockClaimsCommand(this, jwp);
            pm.registerEvents(claimsFormCmd, this);
            PluginCommand cmd = getCommand("bclaims");
            if (cmd != null) {
                cmd.setExecutor(claimsFormCmd);
            }
            bforms.add("/bclaims");
        }

        BedrockRanksCommand ranksCmd = new BedrockRanksCommand(this, economy);
        pm.registerEvents(ranksCmd, this);
        PluginCommand branksCmd = getCommand("branks");
        if (branksCmd != null) {
            branksCmd.setExecutor(ranksCmd);
        }
        bforms.add("/branks");

        getLogger().info("CrossplayCore 1.0.0 enabled [modules: " + String.join(", ", modules)
                + "; bforms: " + String.join(", ", bforms) + "].");
    }

    @Override
    public void onDisable() {
        if (waypointTpManager != null) {
            waypointTpManager.shutdown();
            waypointTpManager = null;
        }
        if (teleportFeedbackListener != null) {
            teleportFeedbackListener.shutdown();
            teleportFeedbackListener = null;
        }
        if (squaremapIntegration != null) {
            squaremapIntegration.shutdown();
            squaremapIntegration = null;
        }
        if (bedrockNavRenderer != null) {
            bedrockNavRenderer.shutdown();
            bedrockNavRenderer = null;
        }
        if (authVisibilityListener != null) {
            authVisibilityListener.shutdown();
            authVisibilityListener = null;
        }
        if (expansion != null) {
            try {
                expansion.unregister();
            } catch (Throwable ignored) {
            }
            expansion = null;
        }
    }

    public static void markPriorityActionBar(Player player, long durationMs) {
        PRIORITY_ACTIONBAR_UNTIL.put(player.getUniqueId(), System.currentTimeMillis() + durationMs);
    }

    public static boolean hasPriorityActionBar(UUID uuid) {
        Long until = PRIORITY_ACTIONBAR_UNTIL.get(uuid);
        if (until == null) {
            return false;
        }
        if (System.currentTimeMillis() >= until) {
            PRIORITY_ACTIONBAR_UNTIL.remove(uuid, until);
            return false;
        }
        return true;
    }

    public static void sendCountdownTick(Player player, String label, int seconds) {
        markPriorityActionBar(player, 1500L);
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
        markPriorityActionBar(player, 1500L);
        player.sendActionBar(MM.deserialize("<white>Teleport complete.</white>"));
        player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.0f);
    }

    public static void sendCancelled(Player player, String reason) {
        markPriorityActionBar(player, 1500L);
        String text = (reason != null && !reason.isEmpty()) ? reason : "Teleport cancelled.";
        player.sendActionBar(MM.deserialize("<#FF6B6B>" + escapeMiniMessage(text) + "</#FF6B6B>"));
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
    }

    public static String escapeMiniMessage(String input) {
        if (input == null) {
            return "";
        }
        return input.replace("\\", "\\\\").replace("<", "\\<");
    }
}
