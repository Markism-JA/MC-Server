package com.crossplaysmp.core;

import com.crossplaysmp.core.bedrock.BedrockCommandEnhancer;
import com.crossplaysmp.core.bedrock.BedrockCommandForms;
import com.crossplaysmp.core.compat.BackpackSortListener;
import com.crossplaysmp.core.compat.ShopBedrockCacheListener;
import com.crossplaysmp.core.compat.TeleportFeedbackListener;
import com.crossplaysmp.core.map.SquaremapIntegration;
import com.crossplaysmp.core.nav.BedrockNavRenderer;
import com.crossplaysmp.core.nav.NavCommand;
import com.crossplaysmp.core.nav.WaypointTpManager;
import com.crossplaysmp.core.pins.PublicPinStore;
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
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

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

    @Override
    public void onEnable() {
        saveDefaultConfig();
        CrossplayCoreConfig config = CrossplayCoreConfig.fromYaml(getConfig());

        JWaypoints jwp = (JWaypoints) getServer().getPluginManager().getPlugin("JWaypoints");
        if (jwp == null) {
            getLogger().severe("JWaypoints plugin not found! Disabling CrossplayCore.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp == null || rsp.getProvider() == null) {
            getLogger().severe("Vault Economy provider not found! Disabling CrossplayCore.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        getServer().getPluginManager().registerEvents(this, this);

        Economy economy = rsp.getProvider();
        this.pinStore = new PublicPinStore(this, config);
        this.waypointTpManager = new WaypointTpManager(this, config, jwp, economy, pinStore);

        PluginCommand wtpCmd = getCommand("wtp");
        if (wtpCmd != null) {
            wtpCmd.setExecutor(waypointTpManager);
            wtpCmd.setTabCompleter(waypointTpManager);
        }
        getServer().getPluginManager().registerEvents(waypointTpManager, this);

        NavCommand navCmdExecutor = new NavCommand(jwp, pinStore);
        PluginCommand navCmd = getCommand("nav");
        if (navCmd != null) {
            navCmd.setExecutor(navCmdExecutor);
            navCmd.setTabCompleter(navCmdExecutor);
        }

        boolean essHooked = false;
        if (getServer().getPluginManager().isPluginEnabled("Essentials")) {
            this.teleportFeedbackListener = new TeleportFeedbackListener(this);
            getServer().getPluginManager().registerEvents(teleportFeedbackListener, this);
            essHooked = true;
        }

        boolean bpSortHooked = false;
        if (getServer().getPluginManager().isPluginEnabled("SimpleBackpack")
                && getServer().getPluginManager().isPluginEnabled("NeatSort")) {
            org.bukkit.plugin.Plugin neatSort = getServer().getPluginManager().getPlugin("NeatSort");
            if (neatSort != null) {
                BackpackSortListener bpSortListener = new BackpackSortListener(this, neatSort);
                if (bpSortListener.isHooked()) {
                    getServer().getPluginManager().registerEvents(bpSortListener, this);
                    bpSortHooked = true;
                }
            }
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

        boolean mapHooked = false;
        if (getServer().getPluginManager().isPluginEnabled("squaremap")) {
            try {
                this.squaremapIntegration = new SquaremapIntegration(this, config, pinStore);
                mapHooked = true;
            } catch (Throwable ex) {
                getLogger().warning("Could not initialize Squaremap integration: " + ex.getMessage());
            }
        }

        Essentials essentials = (getServer().getPluginManager().isPluginEnabled("Essentials")
                && getServer().getPluginManager().getPlugin("Essentials") instanceof Essentials ess)
                ? ess : null;

        this.bedrockCommandEnhancer = new BedrockCommandEnhancer(this, config, jwp, pinStore, essentials);
        getServer().getPluginManager().registerEvents(bedrockCommandEnhancer, this);
        pinStore.setOnChange(() -> {
            if (squaremapIntegration != null) {
                squaremapIntegration.refreshPins();
            }
            if (bedrockCommandEnhancer != null) {
                bedrockCommandEnhancer.refreshBedrockPlayers();
            }
        });

        BedrockCommandForms bedrockCommandForms = new BedrockCommandForms(
                this, config, pinStore, essentials, bedrockCommandEnhancer
        );
        getServer().getPluginManager().registerEvents(bedrockCommandForms, this);

        boolean bedrockArrowHooked = false;
        if (getServer().getPluginManager().isPluginEnabled("floodgate")) {
            try {
                this.bedrockNavRenderer = new BedrockNavRenderer(this, config, jwp);
                bedrockArrowHooked = true;
            } catch (Throwable ex) {
                getLogger().warning("Could not initialize Bedrock nav arrow renderer: " + ex.getMessage());
            }
        }

        boolean shopCacheHooked = false;
        if (getServer().getPluginManager().isPluginEnabled("EconomyShopGUI")
                && getServer().getPluginManager().isPluginEnabled("floodgate")) {
            org.bukkit.plugin.Plugin esgui = getServer().getPluginManager().getPlugin("EconomyShopGUI");
            if (esgui != null) {
                ShopBedrockCacheListener shopCacheListener = new ShopBedrockCacheListener(this, esgui);
                if (shopCacheListener.isHooked()) {
                    getServer().getPluginManager().registerEvents(shopCacheListener, this);
                    shopCacheHooked = true;
                }
            }
        }

        getLogger().info("CrossplayCore 1.0.0 enabled (JWaypoints + Vault"
                + (essHooked ? " + Essentials countdown sync" : "")
                + (bpSortHooked ? " + Backpack sort" : "")
                + (mapHooked ? " + Squaremap layers" : "")
                + (bedrockArrowHooked ? " + Bedrock nav arrow" : "")
                + (shopCacheHooked ? " + Shop Bedrock cache sync" : "")
                + (bedrockCommandEnhancer.isBrigadierHookActive() ? " + Bedrock command completions" : " + Command declutter")
                + (bedrockCommandForms.isActive() ? " + Bedrock command forms" : "") + ")");
    }

    @Override
    public void onDisable() {
        if (bedrockCommandEnhancer != null) {
            bedrockCommandEnhancer.shutdown();
        }
        if (waypointTpManager != null) {
            waypointTpManager.shutdown();
        }
        if (teleportFeedbackListener != null) {
            teleportFeedbackListener.shutdown();
        }
        if (squaremapIntegration != null) {
            squaremapIntegration.shutdown();
        }
        if (bedrockNavRenderer != null) {
            bedrockNavRenderer.shutdown();
        }
        if (pinStore != null) {
            pinStore.shutdown();
        }
        PRIORITY_ACTIONBAR_UNTIL.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        PRIORITY_ACTIONBAR_UNTIL.remove(event.getPlayer().getUniqueId());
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
        return input.replace("\\", "\\\\").replace("<", "\\<");
    }
}
