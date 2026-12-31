package com.crossplaysmp.core;

import com.crossplaysmp.core.auth.AuthMeLoginVisibilityListener;
import com.crossplaysmp.core.bedrock.BedrockCommandEnhancer;
import com.crossplaysmp.core.bedrock.BedrockCommandForms;
import com.crossplaysmp.core.bedrock.BedrockMenuForms;
import com.crossplaysmp.core.compat.BackpackSortListener;
import com.crossplaysmp.core.compat.ShopBedrockCacheListener;
import com.crossplaysmp.core.compat.SpawnerLightControlListener;
import com.crossplaysmp.core.compat.TeleportFeedbackListener;
import com.crossplaysmp.core.compat.TimberSurgeAbility;
import com.crossplaysmp.core.map.SquaremapIntegration;
import com.crossplaysmp.core.nav.BedrockNavRenderer;
import com.crossplaysmp.core.nav.NavCommand;
import com.crossplaysmp.core.nav.WaypointGuiManager;
import com.crossplaysmp.core.nav.WaypointTpManager;
import com.crossplaysmp.core.pins.PublicPinStore;
import com.crossplaysmp.core.pins.PublicPinsGuiManager;
import com.crossplaysmp.core.ux.CrossplayExpansion;
import com.crossplaysmp.core.ux.GuiBackBridgeListener;
import com.crossplaysmp.core.ux.GuideBookCommand;
import com.crossplaysmp.core.ux.LeaderboardGuiManager;
import com.crossplaysmp.core.ux.LeaderboardService;
import com.crossplaysmp.core.ux.MenuItemManager;
import com.crossplaysmp.core.ux.OpenClaimsCommand;
import com.crossplaysmp.core.ux.OpenEnderChestCommand;
import com.crossplaysmp.core.ux.QuestRerollListener;
import com.earth2me.essentials.Essentials;
import me.jWaypoints.JWaypoints;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class CrossplayCorePlugin extends JavaPlugin implements Listener {
    public static final MiniMessage MM = MiniMessage.miniMessage();
    private static final ConcurrentHashMap<UUID, Long> PRIORITY_ACTIONBAR_UNTIL = new ConcurrentHashMap<>();

    private PublicPinStore pinStore;
    private WaypointTpManager waypointTpManager;
    private TeleportFeedbackListener teleportFeedbackListener;
    private SquaremapIntegration squaremapIntegration;
    private BedrockNavRenderer bedrockNavRenderer;
    private BedrockCommandEnhancer bedrockCommandEnhancer;
    private AuthMeLoginVisibilityListener authVisibilityListener;
    private TimberSurgeAbility timberSurgeAbility;
    private MenuItemManager menuItemManager;
    private CrossplayExpansion expansion;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        CrossplayCoreConfig config = CrossplayCoreConfig.fromYaml(getConfig());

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

        pm.registerEvents(this, this);

        Economy economy = rsp.getProvider();
        List<String> modules = new ArrayList<>();

        // --- Nav / Pins / Map / Compat ---
        this.pinStore = new PublicPinStore(this, config);
        this.waypointTpManager = new WaypointTpManager(this, config, jwp, economy, pinStore);

        PluginCommand wtpCmd = getCommand("waypointtp");
        if (wtpCmd != null) {
            wtpCmd.setExecutor(waypointTpManager);
            wtpCmd.setTabCompleter(waypointTpManager);
        }
        pm.registerEvents(waypointTpManager, this);

        WaypointGuiManager waypointGuiManager = new WaypointGuiManager(this, jwp, waypointTpManager);
        PluginCommand wpGuiCmd = getCommand("wpgui");
        if (wpGuiCmd != null) {
            wpGuiCmd.setExecutor(waypointGuiManager);
            wpGuiCmd.setTabCompleter((s, c, a, args) -> java.util.Collections.emptyList());
        }
        pm.registerEvents(waypointGuiManager, this);

        PublicPinsGuiManager publicPinsGuiManager = new PublicPinsGuiManager(this, pinStore, waypointTpManager);
        PluginCommand pinGuiCmd = getCommand("pingui");
        if (pinGuiCmd != null) {
            pinGuiCmd.setExecutor(publicPinsGuiManager);
            pinGuiCmd.setTabCompleter(publicPinsGuiManager);
        }
        pm.registerEvents(publicPinsGuiManager, this);

        NavCommand navCmdExecutor = new NavCommand(jwp, pinStore);
        PluginCommand navCmd = getCommand("navigate");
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
        modules.add("nav");

        Essentials essentials = (pm.isPluginEnabled("Essentials")
                && pm.getPlugin("Essentials") instanceof Essentials ess)
                ? ess : null;

        if (essentials != null) {
            this.teleportFeedbackListener = new TeleportFeedbackListener(this);
            pm.registerEvents(teleportFeedbackListener, this);
            modules.add("essentials-tp-sync");
        }

        if (config.isSpawnerLightDeactivateEnabled()) {
            pm.registerEvents(new SpawnerLightControlListener(config), this);
            modules.add("spawner-light-control");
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
                this.squaremapIntegration = new SquaremapIntegration(this, config, pinStore);
                modules.add("squaremap");
            } catch (Throwable ex) {
                getLogger().warning("Could not initialize Squaremap integration: " + ex.getMessage());
            }
        }

        // --- Bedrock Command UX & Command Forms ---
        this.bedrockCommandEnhancer = new BedrockCommandEnhancer(this, config, jwp, pinStore, essentials);
        pm.registerEvents(bedrockCommandEnhancer, this);
        pinStore.setOnChange(() -> {
            if (squaremapIntegration != null) {
                squaremapIntegration.refreshPins();
            }
            if (bedrockCommandEnhancer != null) {
                bedrockCommandEnhancer.refreshBedrockPlayers();
            }
        });
        modules.add(bedrockCommandEnhancer.isBrigadierHookActive() ? "bedrock-commands" : "command-declutter");

        BedrockCommandForms bedrockCommandForms = new BedrockCommandForms(this, config);
        pm.registerEvents(bedrockCommandForms, this);
        if (bedrockCommandForms.isActive()) {
            modules.add("bedrock-cmd-forms");
        }

        if (pm.isPluginEnabled("floodgate")) {
            try {
                this.bedrockNavRenderer = new BedrockNavRenderer(this, config, jwp);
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
            hb.setTabCompleter(handbookCmd);
        }

        OpenEnderChestCommand ecCmd = new OpenEnderChestCommand();
        pm.registerEvents(ecCmd, this);
        PluginCommand ec = getCommand("enderchest");
        if (ec != null) {
            ec.setExecutor(ecCmd);
            ec.setTabCompleter(ecCmd);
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

        if (pm.isPluginEnabled("AuraSkills")) {
            try {
                TimberSurgeAbility ts = new TimberSurgeAbility(this);
                if (ts.register()) {
                    this.timberSurgeAbility = ts;
                    pm.registerEvents(ts, this);
                    modules.add("timber-surge");
                }
            } catch (Throwable ex) {
                getLogger().warning("Could not initialize Timber Surge mana ability: " + ex.getMessage());
            }
        }

        GuiBackBridgeListener backBridge = new GuiBackBridgeListener(this);
        pm.registerEvents(backBridge, this);

        PluginCommand claimsCmd = getCommand("openclaims");
        if (claimsCmd != null) {
            claimsCmd.setExecutor(new OpenClaimsCommand(backBridge));
            claimsCmd.setTabCompleter((s, c, a, args) -> java.util.Collections.emptyList());
        }

        LeaderboardService leaderboardService = new LeaderboardService(this);
        LeaderboardGuiManager leaderboardGui = new LeaderboardGuiManager(this, leaderboardService);
        pm.registerEvents(leaderboardGui, this);
        PluginCommand lbCmd = getCommand("leaderboards");
        if (lbCmd != null) {
            lbCmd.setExecutor(leaderboardGui);
            lbCmd.setTabCompleter(leaderboardGui);
        }
        modules.add("ux");

        // --- Bedrock Menu Forms ---
        List<String> menuForms = BedrockMenuForms.registerAll(this, jwp, economy, pinStore, leaderboardService);

        getLogger().info("CrossplayCore 1.0.0 enabled [modules: " + String.join(", ", modules)
                + "; menu-forms: " + String.join(", ", menuForms) + "].");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        PRIORITY_ACTIONBAR_UNTIL.remove(event.getPlayer().getUniqueId());
    }

    @Override
    public void onDisable() {
        if (bedrockCommandEnhancer != null) {
            bedrockCommandEnhancer.shutdown();
            bedrockCommandEnhancer = null;
        }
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
        if (timberSurgeAbility != null) {
            timberSurgeAbility.shutdown();
            timberSurgeAbility = null;
        }
        if (expansion != null) {
            try {
                expansion.unregister();
            } catch (Throwable ignored) {
            }
            expansion = null;
        }
        if (pinStore != null) {
            pinStore.shutdown();
            pinStore = null;
        }
        PRIORITY_ACTIONBAR_UNTIL.clear();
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
