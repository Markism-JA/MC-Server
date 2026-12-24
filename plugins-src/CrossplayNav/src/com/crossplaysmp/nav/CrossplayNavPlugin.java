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

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class CrossplayNavPlugin extends JavaPlugin {
    public static final MiniMessage MM = MiniMessage.miniMessage();
    private static final ConcurrentHashMap<UUID, Long> PRIORITY_ACTIONBAR_UNTIL = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<UUID, Long> LAST_COMBAT_AT = new ConcurrentHashMap<>();
    private static final long COMBAT_WINDOW_MS = 10_000L;

    private WaypointTpManager waypointTpManager;
    private TeleportFeedbackListener teleportFeedbackListener;
    private QuestSummaryExpansion questSummaryExpansion;
    private SquaremapIntegration squaremapIntegration;
    private BedrockNavRenderer bedrockNavRenderer;
    private AuthMeLoginVisibilityListener authMeLoginVisibilityListener;
    private ClaimPerksListener claimPerksListener;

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

        boolean wpHooked = false;
        if (getServer().getPluginManager().isPluginEnabled("floodgate")) {
            BedrockWaypointsCommand bedrockWp = new BedrockWaypointsCommand(this, jwp, waypointTpManager);
            PluginCommand bwpCmd = getCommand("bwp");
            if (bwpCmd != null) {
                bwpCmd.setExecutor(bedrockWp);
            }
            getServer().getPluginManager().registerEvents(bedrockWp, this);
            wpHooked = true;
        }

        boolean claimsHooked = false;
        if (getServer().getPluginManager().isPluginEnabled("GriefPrevention")
                && getServer().getPluginManager().isPluginEnabled("floodgate")) {
            BedrockClaimsCommand bedrockClaims = new BedrockClaimsCommand(this, jwp);
            PluginCommand bclaimsCmd = getCommand("bclaims");
            if (bclaimsCmd != null) {
                bclaimsCmd.setExecutor(bedrockClaims);
            }
            getServer().getPluginManager().registerEvents(bedrockClaims, this);
            claimsHooked = true;
        }

        boolean enchantsHooked = false;
        if (getServer().getPluginManager().isPluginEnabled("CrazyEnchantments")
                && getServer().getPluginManager().isPluginEnabled("floodgate")) {
            BedrockEnchantsCommand bedrockEnchants = new BedrockEnchantsCommand(this, economy);
            PluginCommand bceCmd = getCommand("bce");
            if (bceCmd != null) {
                bceCmd.setExecutor(bedrockEnchants);
            }
            getServer().getPluginManager().registerEvents(bedrockEnchants, this);
            enchantsHooked = true;
        }

        getServer().getPluginManager().registerEvents(new AnvilMechanicsListener(this), this);

        boolean mobAbilitiesHooked = false;
        if (getServer().getPluginManager().isPluginEnabled("LevelledMobs")) {
            getServer().getPluginManager().registerEvents(new MobAbilitiesListener(this), this);
            mobAbilitiesHooked = true;
        }

        boolean authMeVanishHooked = false;
        if (getServer().getPluginManager().isPluginEnabled("AuthMe")) {
            this.authMeLoginVisibilityListener = new AuthMeLoginVisibilityListener(this);
            getServer().getPluginManager().registerEvents(this.authMeLoginVisibilityListener, this);
            authMeVanishHooked = true;
        }

        boolean essHooked = false;
        if (getServer().getPluginManager().isPluginEnabled("Essentials")) {
            this.teleportFeedbackListener = new TeleportFeedbackListener(this);
            getServer().getPluginManager().registerEvents(teleportFeedbackListener, this);
            essHooked = true;
        }

        boolean ranksHooked = false;
        if (getServer().getPluginManager().isPluginEnabled("floodgate")) {
            BedrockRanksCommand bedrockRanks = new BedrockRanksCommand(this, economy);
            PluginCommand branksCmd = getCommand("branks");
            if (branksCmd != null) {
                branksCmd.setExecutor(bedrockRanks);
            }
            getServer().getPluginManager().registerEvents(bedrockRanks, this);
            ranksHooked = true;
        }

        boolean backpackRulesHooked = false;
        org.bukkit.plugin.Plugin simpleBp = getServer().getPluginManager().getPlugin("SimpleBackpack");
        if (simpleBp != null && simpleBp.isEnabled()) {
            getServer().getPluginManager().registerEvents(new BackpackRulesListener(this, simpleBp), this);
            backpackRulesHooked = true;
        }

        boolean claimPerksHooked = false;
        if (getServer().getPluginManager().isPluginEnabled("GriefPrevention")) {
            this.claimPerksListener = new ClaimPerksListener(this);
            getServer().getPluginManager().registerEvents(this.claimPerksListener, this);
            PluginCommand claimflyCmd = getCommand("claimfly");
            if (claimflyCmd != null) {
                claimflyCmd.setExecutor(this.claimPerksListener);
            }
            claimPerksHooked = true;
        }

        // Combat tag tracker (used by instant TP & /claimfly combat safety)
        getServer().getPluginManager().registerEvents(new org.bukkit.event.Listener() {
            @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.MONITOR, ignoreCancelled = true)
            public void onCombat(org.bukkit.event.entity.EntityDamageByEntityEvent event) {
                if (event.getEntity() instanceof Player victim) {
                    markCombat(victim.getUniqueId());
                }
                org.bukkit.entity.Entity damager = event.getDamager();
                if (damager instanceof Player attacker) {
                    markCombat(attacker.getUniqueId());
                } else if (damager instanceof org.bukkit.entity.Projectile proj
                        && proj.getShooter() instanceof Player shooter) {
                    markCombat(shooter.getUniqueId());
                }
            }

            @org.bukkit.event.EventHandler
            public void onQuitClearCombat(org.bukkit.event.player.PlayerQuitEvent event) {
                LAST_COMBAT_AT.remove(event.getPlayer().getUniqueId());
            }

            @org.bukkit.event.EventHandler
            public void onDeathClearCombat(org.bukkit.event.entity.PlayerDeathEvent event) {
                LAST_COMBAT_AT.remove(event.getEntity().getUniqueId());
            }
        }, this);

        // Remove any leftover legacy /menuitem Nether Star on join.
        org.bukkit.NamespacedKey legacyMenuKey = new org.bukkit.NamespacedKey(this, "menu_item");
        getServer().getPluginManager().registerEvents(new org.bukkit.event.Listener() {
            @org.bukkit.event.EventHandler
            public void onJoinStripLegacyMenuItem(org.bukkit.event.player.PlayerJoinEvent event) {
                var inv = event.getPlayer().getInventory();
                for (int i = 0; i < inv.getSize(); i++) {
                    var stack = inv.getItem(i);
                    if (stack != null && stack.hasItemMeta()
                            && stack.getItemMeta().getPersistentDataContainer().has(legacyMenuKey, org.bukkit.persistence.PersistentDataType.BYTE)) {
                        inv.setItem(i, null);
                    }
                }
            }
        }, this);

        boolean papiHooked = false;
        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            this.questSummaryExpansion = new QuestSummaryExpansion();
            papiHooked = this.questSummaryExpansion.register();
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

        PublicPinStore pinStore = new PublicPinStore(this);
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
                this.squaremapIntegration = new SquaremapIntegration(this, pinStore);
                pinStore.setOnChange(squaremapIntegration::refreshPins);
                mapHooked = true;
            } catch (Throwable ex) {
                getLogger().warning("Could not initialize Squaremap integration: " + ex.getMessage());
            }
        }

        boolean bedrockArrowHooked = false;
        if (getServer().getPluginManager().isPluginEnabled("floodgate")) {
            try {
                this.bedrockNavRenderer = new BedrockNavRenderer(this, jwp);
                bedrockArrowHooked = true;
            } catch (Throwable ex) {
                getLogger().warning("Could not initialize Bedrock nav arrow renderer: " + ex.getMessage());
            }
        }

        getLogger().info("CrossplayNav 1.0.0 enabled (JWaypoints + Vault"
                + (essHooked ? " + Essentials countdown sync" : "")
                + (papiHooked ? " + PAPI quest summary" : "")
                + (bpSortHooked ? " + Backpack sort" : "")
                + (mapHooked ? " + Squaremap layers" : "")
                + (bedrockArrowHooked ? " + Bedrock nav arrow" : "")
                + (shopHooked ? " + Bedrock /shop forms" : "")
                + (questsHooked ? " + Bedrock /dq forms" : "")
                + (skillsHooked ? " + Bedrock /skills forms" : "")
                + (fishingHooked ? " + Bedrock /emf forms" : "")
                + (sellboxHooked ? " + Bedrock /sellbox forms" : "")
                + (homesHooked ? " + Bedrock /homes forms" : "")
                + (wpHooked ? " + Bedrock /wp forms" : "")
                + (claimsHooked ? " + Bedrock /claims forms" : "")
                + (enchantsHooked ? " + Bedrock /ce forms" : "")
                + " + Anvil QoL"
                + (mobAbilitiesHooked ? " + Mob Abilities" : "")
                + (authMeVanishHooked ? " + AuthMe login vanish" : "")
                + (ranksHooked ? " + Bedrock /ranks forms" : "")
                + (backpackRulesHooked ? " + Backpack rules" : "")
                + (claimPerksHooked ? " + Claim perks & /claimfly" : "")
                + ")");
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
        if (squaremapIntegration != null) {
            squaremapIntegration.shutdown();
        }
        if (bedrockNavRenderer != null) {
            bedrockNavRenderer.shutdown();
        }
        if (authMeLoginVisibilityListener != null) {
            authMeLoginVisibilityListener.shutdown();
            authMeLoginVisibilityListener = null;
        }
        if (claimPerksListener != null) {
            claimPerksListener.shutdown();
            claimPerksListener = null;
        }
    }

    public static void markCombat(UUID uuid) {
        if (uuid != null) {
            LAST_COMBAT_AT.put(uuid, System.currentTimeMillis());
        }
    }

    public static boolean isInCombat(UUID uuid) {
        if (uuid == null) {
            return false;
        }
        Long last = LAST_COMBAT_AT.get(uuid);
        if (last == null) {
            return false;
        }
        if (System.currentTimeMillis() - last >= COMBAT_WINDOW_MS) {
            LAST_COMBAT_AT.remove(uuid, last);
            return false;
        }
        return true;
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
