package com.crossplaysmp.core.bedrock.menu;

import com.crossplaysmp.core.CrossplayCorePlugin;

import com.oheers.fish.EvenMoreFish;
import com.oheers.fish.FishUtils;
import com.oheers.fish.Toggle;
import com.oheers.fish.api.economy.selling.SellHelper;
import com.oheers.fish.api.fishing.items.IFish;
import com.oheers.fish.api.fishing.items.IRarity;
import com.oheers.fish.baits.BaitHandler;
import com.oheers.fish.baits.manager.BaitManager;
import com.oheers.fish.baits.manager.BaitNBTManager;
import com.oheers.fish.baits.model.ApplicationResult;
import com.oheers.fish.competition.Competition;
import com.oheers.fish.competition.CompetitionEntry;
import com.oheers.fish.competition.CompetitionManager;
import com.oheers.fish.database.data.FishRarityKey;
import com.oheers.fish.database.data.UserFishRarityKey;
import com.oheers.fish.database.model.fish.FishStats;
import com.oheers.fish.database.model.user.UserFishStats;
import com.oheers.fish.database.model.user.UserReport;
import com.oheers.fish.exceptions.MaxBaitReachedException;
import com.oheers.fish.exceptions.MaxBaitsReachedException;
import com.oheers.fish.fishing.items.FishManager;
import com.oheers.fish.plugin.PluginDataManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.ItemStack;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class BedrockFishingCommand implements CommandExecutor, Listener {
    private static final Set<String> INTERCEPTED_ROOTS = Set.of(
            "emf", "fish", "evenmorefish"
    );

    private final CrossplayCorePlugin plugin;

    public BedrockFishingCommand(CrossplayCorePlugin plugin) {
        this.plugin = plugin;
    }

    private boolean isBedrockPlayer(Player player) {
        return plugin.getServer().getPluginManager().isPluginEnabled("floodgate")
                && FloodgateApi.getInstance().isFloodgatePlayer(player.getUniqueId());
    }

    private boolean isFishingEnabled() {
        return plugin.getServer().getPluginManager().isPluginEnabled("EvenMoreFish")
                && EvenMoreFish.getInstance() != null;
    }

    public void logFishingAudit() {
        if (!isFishingEnabled()) {
            plugin.getLogger().warning("Bedrock /emf audit skipped: EvenMoreFish not enabled.");
            return;
        }
        int rarities = FishManager.getInstance().getRarityMap().size();
        int saleBaits = 0;
        for (BaitHandler bh : BaitManager.getInstance().getItemMap().values()) {
            if (bh != null && bh.isForSale()) {
                saleBaits++;
            }
        }
        plugin.getLogger().info("Bedrock /emf audit: " + rarities + " rarities, " + saleBaits + " purchasable baits.");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!isBedrockPlayer(player) || !isFishingEnabled()) {
            return;
        }

        String raw = event.getMessage().trim();
        String[] parts = raw.split("\\s+");
        if (parts.length == 0) {
            return;
        }

        String cmd = BedrockTextUtil.normalizeCommandRoot(parts[0]);
        if (!INTERCEPTED_ROOTS.contains(cmd)) {
            return;
        }

        if (parts.length == 1 || (parts.length == 2 && parts[1].equalsIgnoreCase("gui"))) {
            event.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    openFishingHub(player);
                }
            });
            return;
        }

        if (parts.length == 2) {
            String sub = parts[1].toLowerCase(Locale.ROOT);
            if (sub.equals("baits") || sub.equals("bait")) {
                event.setCancelled(true);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        openBaitShopForm(player);
                    }
                });
            } else if (sub.equals("journal") || sub.equals("rarities")) {
                event.setCancelled(true);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        openRaritiesForm(player);
                    }
                });
            } else if (sub.equals("shop")) {
                event.setCancelled(true);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        openFishingHub(player);
                    }
                });
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }
        if (!isBedrockPlayer(player) || !isFishingEnabled()) {
            player.chat("/evenmorefish:fish gui");
            return true;
        }
        openFishingHub(player);
        return true;
    }

    private void openFishingHub(Player player) {
        if (!isFishingEnabled()) {
            return;
        }

        CompetitionManager cm = CompetitionManager.getInstance();
        boolean compActive = cm != null && cm.isCompetitionActive() && cm.getActiveCompetition() != null;
        String contestLine;
        if (compActive) {
            Competition comp = cm.getActiveCompetition();
            contestLine = "\u00A7aContest LIVE: \u00A7f" + BedrockTextUtil.cleanText(comp.getCompetitionName())
                    + " \u00A7f(" + BedrockTextUtil.stripColors(FishUtils.timeRaw(comp.getTimeLeft())) + " left)";
        } else {
            contestLine = "\u00A7fContest: \u00A7fNone active";
        }

        int fishCount = countCustomFish(player);
        double worth = 0.0;
        if (fishCount > 0) {
            try {
                worth = FishUtils.calculateInventoryWorth(player.getInventory());
            } catch (RuntimeException ignored) {
                worth = 0.0;
            }
        }

        Toggle toggle = EvenMoreFish.getInstance().getToggle();
        boolean fishOn = toggle == null || !toggle.isCustomFishingDisabled(player);
        boolean barOn = toggle == null || !toggle.isBossBarDisabled(player);

        String content = contestLine
                + "\n\u00A7fCustom Fish in Inv: \u00A7f" + fishCount
                + (fishCount > 0 && worth > 0 ? " \u00A7a($" + BedrockTextUtil.formatMoney(worth) + ")" : "")
                + "\n\u00A7eCustom Fish: " + (fishOn ? "\u00A7aON" : "\u00A7cOFF")
                + " \u00A7f| \u00A7eBossbar: " + (barOn ? "\u00A7aON" : "\u00A7cOFF");

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A73\u00A7lCrossplay SMP \u00A7r\u00A78| \u00A73\u00A7lFishing")
                .content(content);

        List<Runnable> actions = new ArrayList<>();

        String sellSub = fishCount > 0
                ? "\u00A78" + fishCount + " fish" + (worth > 0 ? " ($" + BedrockTextUtil.formatMoney(worth) + ")" : "")
                : "\u00A78No custom fish in inv";
        form.button("\u00A72\u00A7lSell All Custom Fish\n" + "\u00A7r" + sellSub,
                FormImage.Type.PATH, "textures/items/gold_ingot");
        actions.add(() -> {
            int liveCount = countCustomFish(player);
            if (liveCount <= 0) {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                player.sendMessage("\u00A7cYou have no custom fish to sell.");
            } else {
                try {
                    SellHelper.get().sell(player.getInventory(), player);
                    player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
                } catch (RuntimeException ex) {
                    plugin.getLogger().warning("Bedrock sell fish error: " + ex.getMessage());
                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                    player.sendMessage("\u00A7cCould not sell custom fish right now.");
                }
            }
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    openFishingHub(player);
                }
            }, 2L);
        });

        form.button("\u00A71\u00A7lContest Leaderboard\n\u00A7r\u00A78View live standings",
                FormImage.Type.PATH, "textures/items/fishing_rod_uncast");
        actions.add(() -> openContestForm(player));

        form.button("\u00A76\u00A7lBait Shop\n\u00A7r\u00A78Buy fishing baits",
                FormImage.Type.PATH, "textures/items/nautilus");
        actions.add(() -> openBaitShopForm(player));

        form.button("\u00A75\u00A7lApply Bait to Rod\n\u00A7r\u00A78Attach bait on mobile",
                FormImage.Type.PATH, "textures/items/fishing_rod_uncast");
        actions.add(() -> openApplyBaitForm(player));

        form.button("\u00A70\u00A7lCustom Fishing: " + (fishOn ? "\u00A72\u00A7lON" : "\u00A74\u00A7lOFF") + "\n\u00A7r\u00A78Tap to toggle",
                FormImage.Type.PATH, "textures/items/fish_clownfish_raw");
        actions.add(() -> {
            if (toggle != null) {
                toggle.performFishToggle(player);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.1f);
            }
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    openFishingHub(player);
                }
            }, 2L);
        });

        form.button("\u00A70\u00A7lContest Bossbar: " + (barOn ? "\u00A72\u00A7lON" : "\u00A74\u00A7lOFF") + "\n\u00A7r\u00A78Tap to toggle",
                FormImage.Type.PATH, "textures/items/compass_item");
        actions.add(() -> {
            if (toggle != null) {
                toggle.performBossBarToggle(player);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.1f);
            }
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    openFishingHub(player);
                }
            }, 2L);
        });

        form.button(BedrockTextUtil.btn("Fish Journal", "Track caught fish & records"),
                FormImage.Type.PATH, "textures/items/book_writable");
        actions.add(() -> openRaritiesForm(player));

        form.button("\u00A71\u00A7l< Back to Progress", FormImage.Type.PATH, "textures/items/arrow");
        actions.add(() -> player.chat("/progress"));

        form.validResultHandler(resp -> {
            int idx = resp.clickedButtonId();
            if (idx >= 0 && idx < actions.size()) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        actions.get(idx).run();
                    }
                });
            }
        });

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openContestForm(Player player) {
        CompetitionManager cm = CompetitionManager.getInstance();
        List<String> lines = new ArrayList<>();

        if (cm != null && cm.isCompetitionActive() && cm.getActiveCompetition() != null) {
            Competition comp = cm.getActiveCompetition();
            lines.add("\u00A7aLIVE: \u00A7f" + BedrockTextUtil.cleanText(comp.getCompetitionName()));
            if (comp.getCompetitionType() != null) {
                lines.add("\u00A7fMode: \u00A7e" + BedrockTextUtil.stripColors(
                        cleanComponent(comp.getCompetitionType().getTypeVariable(comp), "Competition")));
            }
            lines.add("\u00A7fTime Left: \u00A7f" + BedrockTextUtil.stripColors(FishUtils.timeRaw(comp.getTimeLeft())));
            lines.add("");
            lines.add("\u00A7bTop Standings:");

            List<CompetitionEntry> entries = (comp.getLeaderboard() != null)
                    ? comp.getLeaderboard().getEntries() : List.of();
            if (entries == null || entries.isEmpty()) {
                lines.add("\u00A7fNo entries yet. Cast your rod!");
            } else {
                int rank = 1;
                for (CompetitionEntry entry : entries) {
                    if (rank > 10) {
                        break;
                    }
                    String pName = FishUtils.getPlayerNameOrDefault(
                            Bukkit.getOfflinePlayer(entry.getPlayer()), "Player");
                    lines.add(" \u00A7e#" + rank + " \u00A7f" + BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(pName))
                            + " \u00A78- \u00A7a" + BedrockTextUtil.formatNumber(entry.getValue()));
                    rank++;
                }
            }
        } else {
            lines.add("\u00A7fNo fishing contest is running right now.");
            if (cm != null && cm.getNextCompetition() != null) {
                lines.add("\u00A7fCheck back later for the next scheduled contest!");
            }
        }

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A71\u00A7lContest Leaderboard")
                .content(String.join("\n", lines))
                .button("\u00A71\u00A7l< Back to Fishing", FormImage.Type.PATH, "textures/items/arrow")
                .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        openFishingHub(player);
                    }
                }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openBaitShopForm(Player player) {
        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A76\u00A7lFishing Bait Shop")
                .content("\u00A7fTap a bait to purchase it.");

        List<Runnable> actions = new ArrayList<>();
        int count = 0;

        for (BaitHandler bait : BaitManager.getInstance().getItemMap().values()) {
            if (bait == null || !bait.isForSale()) {
                continue;
            }
            String name = BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(bait.getDisplayName()));
            if (name.isEmpty()) {
                name = BedrockTextUtil.titleCase(bait.getId());
            }
            String sub = "\u00A72$" + BedrockTextUtil.formatMoney(bait.getPurchasePrice())
                    + " \u00A78(x" + bait.getPurchaseQuantity() + ")";
            form.button("\u00A70\u00A7l" + name + "\n" + "\u00A7r" + sub,
                    FormImage.Type.PATH, "textures/items/nautilus");
            actions.add(() -> {
                try {
                    boolean ok = bait.attemptPurchase(player);
                    player.playSound(player.getLocation(),
                            ok ? Sound.ENTITY_EXPERIENCE_ORB_PICKUP : Sound.ENTITY_VILLAGER_NO, 0.7f, 1.1f);
                } catch (RuntimeException ex) {
                    plugin.getLogger().warning("Bedrock bait buy error: " + ex.getMessage());
                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                }
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()) {
                        openBaitShopForm(player);
                    }
                }, 2L);
            });
            count++;
        }

        if (count == 0) {
            form.content("\u00A7fNo baits are currently listed for sale.");
        }

        form.button("\u00A71\u00A7l< Back to Fishing", FormImage.Type.PATH, "textures/items/arrow");
        actions.add(() -> openFishingHub(player));

        form.validResultHandler(resp -> {
            int idx = resp.clickedButtonId();
            if (idx >= 0 && idx < actions.size()) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        actions.get(idx).run();
                    }
                });
            }
        });

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openApplyBaitForm(Player player) {
        int rodSlot = findFishingRodSlot(player);
        if (rodSlot == -1) {
            SimpleForm.Builder noRod = SimpleForm.builder()
                    .title("\u00A75\u00A7lApply Bait to Rod")
                    .content("\u00A7cNo Fishing Rod found!\n\u00A7fHold or carry a Fishing Rod to apply bait.")
                    .button("\u00A71\u00A7l< Back to Fishing", FormImage.Type.PATH, "textures/items/arrow")
                    .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                        if (player.isOnline()) {
                            openFishingHub(player);
                        }
                    }));
            FloodgateApi.getInstance().sendForm(player.getUniqueId(), noRod);
            return;
        }

        Map<String, Integer> baitCounts = new LinkedHashMap<>();
        Map<String, BaitHandler> baitHandlers = new LinkedHashMap<>();
        for (ItemStack stack : player.getInventory().getStorageContents()) {
            if (stack == null || stack.getType().isAir() || !BaitNBTManager.isBaitObject(stack)) {
                continue;
            }
            BaitHandler handler = BaitManager.getInstance().getBait(stack);
            if (handler == null) {
                continue;
            }
            String id = handler.getId();
            baitCounts.put(id, baitCounts.getOrDefault(id, 0) + stack.getAmount());
            baitHandlers.putIfAbsent(id, handler);
        }

        if (baitCounts.isEmpty()) {
            SimpleForm.Builder noBait = SimpleForm.builder()
                    .title("\u00A75\u00A7lApply Bait to Rod")
                    .content("\u00A7fYou don't have any fishing baits in your inventory.\n\u00A7fBuy some in the Bait Shop!")
                    .button("\u00A76\u00A7lOpen Bait Shop", FormImage.Type.PATH, "textures/items/nautilus")
                    .button("\u00A71\u00A7l< Back to Fishing", FormImage.Type.PATH, "textures/items/arrow")
                    .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline()) {
                            return;
                        }
                        if (resp.clickedButtonId() == 0) {
                            openBaitShopForm(player);
                        } else {
                            openFishingHub(player);
                        }
                    }));
            FloodgateApi.getInstance().sendForm(player.getUniqueId(), noBait);
            return;
        }

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A75\u00A7lApply Bait to Rod")
                .content("\u00A7fTap a bait below to attach 1 to your Fishing Rod.");

        List<Runnable> actions = new ArrayList<>();
        for (Map.Entry<String, Integer> e : baitCounts.entrySet()) {
            String baitId = e.getKey();
            int owned = e.getValue();
            BaitHandler bh = baitHandlers.get(baitId);
            String baitName = BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(bh.getDisplayName()));
            if (baitName.isEmpty()) {
                baitName = BedrockTextUtil.titleCase(baitId);
            }
            final String displayBaitName = baitName;

            form.button("\u00A70\u00A7l" + baitName + "\n\u00A7r\u00A78Owned: " + owned + " | Tap to apply 1",
                    FormImage.Type.PATH, "textures/items/nautilus");
            actions.add(() -> applyOneBait(player, baitId, displayBaitName));
        }

        form.button("\u00A71\u00A7l< Back to Fishing", FormImage.Type.PATH, "textures/items/arrow");
        actions.add(() -> openFishingHub(player));

        form.validResultHandler(resp -> {
            int idx = resp.clickedButtonId();
            if (idx >= 0 && idx < actions.size()) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        actions.get(idx).run();
                    }
                });
            }
        });

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void applyOneBait(Player player, String baitId, String displayBaitName) {
        int rodSlot = findFishingRodSlot(player);
        if (rodSlot == -1) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cYou no longer have a Fishing Rod in your inventory.");
            return;
        }

        ItemStack[] contents = player.getInventory().getStorageContents();
        int baitSlot = -1;
        BaitHandler handler = null;
        for (int i = 0; i < contents.length; i++) {
            ItemStack s = contents[i];
            if (s == null || s.getType().isAir() || !BaitNBTManager.isBaitObject(s)) {
                continue;
            }
            BaitHandler bh = BaitManager.getInstance().getBait(s);
            if (bh != null && bh.getId().equals(baitId)) {
                baitSlot = i;
                handler = bh;
                break;
            }
        }

        if (baitSlot == -1 || handler == null) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cYou ran out of " + displayBaitName + ".");
        } else {
            ItemStack rod = contents[rodSlot];
            try {
                ApplicationResult res = BaitNBTManager.applyBaitedRodNBT(rod, handler, 1);
                contents[rodSlot] = res.fishingRod();

                ItemStack baitStack = contents[baitSlot];
                if (baitStack.getAmount() <= 1) {
                    contents[baitSlot] = null;
                } else {
                    baitStack.setAmount(baitStack.getAmount() - 1);
                }

                player.getInventory().setStorageContents(contents);
                player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
                player.sendMessage("\u00A7aApplied 1x \u00A7f" + displayBaitName + " \u00A7ato your Fishing Rod!");
            } catch (MaxBaitsReachedException ex) {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                player.sendMessage("\u00A7cYour Fishing Rod already has the maximum number of bait types.");
            } catch (MaxBaitReachedException ex) {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                player.sendMessage("\u00A7cYour Fishing Rod cannot hold any more " + displayBaitName + ".");
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("Bedrock apply bait error: " + ex.getMessage());
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                player.sendMessage("\u00A7cCould not apply bait right now.");
            }
        }

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                openApplyBaitForm(player);
            }
        }, 2L);
    }

    private void openRaritiesForm(Player player) {
        PluginDataManager pdm = null;
        UserReport report = null;
        int userId = -1;
        try {
            pdm = EvenMoreFish.getInstance().getPluginDataManager();
            if (pdm != null) {
                report = pdm.getUserReportDataManager().peek(player.getUniqueId().toString());
                userId = pdm.getUserManager().getCachedUserId(player.getUniqueId());
                if (userId < 0) {
                    pdm.preloadUserDataAsync(player.getUniqueId());
                }
            }
        } catch (Throwable ignored) {
        }

        int totalSpecies = 0;
        int totalDiscovered = 0;
        List<Runnable> actions = new ArrayList<>();
        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.title("Fish Journal", "\u00A73"));

        for (IRarity rarity : FishManager.getInstance().getRarityMap().values()) {
            if (rarity == null || rarity.isDisabled()) {
                continue;
            }
            String rName = BedrockTextUtil.stripColors(cleanComponent(rarity.getDisplayName(), BedrockTextUtil.titleCase(rarity.getId())));
            List<? extends IFish> list = rarity.getFishList();
            int fishCount = (list != null) ? list.size() : 0;
            int discovered = 0;
            if (userId >= 0 && pdm != null && list != null) {
                for (IFish fish : list) {
                    if (fish == null) continue;
                    try {
                        UserFishStats ufs = pdm.getUserFishStatsDataManager().peek(UserFishRarityKey.of(userId, fish).toString());
                        if (ufs != null && ufs.getQuantity() > 0) {
                            discovered++;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
            totalSpecies += fishCount;
            totalDiscovered += discovered;

            String sub = (userId >= 0)
                    ? "Discovered " + discovered + "/" + fishCount
                    : fishCount + " fish species";
            form.button(BedrockTextUtil.btn(rName, sub),
                    FormImage.Type.PATH, "textures/items/fish_raw");
            actions.add(() -> openRarityDetail(player, rarity));
        }

        int caughtTotal = report != null ? report.getNumFishCaught() : 0;
        int compWins = report != null ? report.getCompetitionsWon() : 0;
        String header = "\u00A7b- Your Progress\n"
                + "\u00A77  Caught: \u00A7f" + caughtTotal + " fish"
                + " \u00A77| Discovered: \u00A7a" + totalDiscovered + "/" + totalSpecies
                + "\n\u00A77  Contests Won: \u00A76" + compWins
                + "\n\n\u00A7fTap a rarity to view your catches.";
        form.content(header);

        form.button(BedrockTextUtil.backBtn("Fishing"), FormImage.Type.PATH, "textures/items/arrow");
        actions.add(() -> openFishingHub(player));

        form.validResultHandler(resp -> {
            int idx = resp.clickedButtonId();
            if (idx >= 0 && idx < actions.size()) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        actions.get(idx).run();
                    }
                });
            }
        });

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openRarityDetail(Player player, IRarity rarity) {
        String rName = BedrockTextUtil.stripColors(cleanComponent(rarity.getDisplayName(), BedrockTextUtil.titleCase(rarity.getId())));
        PluginDataManager pdm = null;
        int userId = -1;
        try {
            pdm = EvenMoreFish.getInstance().getPluginDataManager();
            if (pdm != null) {
                userId = pdm.getUserManager().getCachedUserId(player.getUniqueId());
            }
        } catch (Throwable ignored) {
        }

        List<String> lines = new ArrayList<>();
        List<? extends IFish> list = rarity.getFishList();
        int discovered = 0;
        if (list == null || list.isEmpty()) {
            lines.add("\u00A77No fish found in this rarity.");
        } else {
            for (IFish fish : list) {
                if (fish == null) {
                    continue;
                }
                String fName = BedrockTextUtil.stripColors(cleanComponent(fish.getDisplayName(), BedrockTextUtil.titleCase(fish.getId())));
                UserFishStats ufs = null;
                FishStats fs = null;
                if (pdm != null) {
                    try {
                        if (userId >= 0) {
                            ufs = pdm.getUserFishStatsDataManager().peek(UserFishRarityKey.of(userId, fish).toString());
                        }
                        fs = pdm.getFishStatsDataManager().peek(FishRarityKey.of(fish).toString());
                    } catch (Throwable ignored) {
                    }
                }
                if (ufs != null && ufs.getQuantity() > 0) {
                    discovered++;
                    lines.add("\u00A7a+ " + fName);
                    lines.add("\u00A77  Caught: \u00A7f" + ufs.getQuantity() + "x \u00A77| Best: \u00A7b"
                            + BedrockTextUtil.formatNumber(ufs.getLongestLength()) + "cm \u00A77(Min "
                            + BedrockTextUtil.formatNumber(ufs.getShortestLength()) + "cm)");
                    if (fs != null && fs.getLongestLength() > 0f) {
                        String topFisher = fs.getLongestFisherName() != null ? BedrockTextUtil.cleanText(fs.getLongestFisherName()) : "Unknown";
                        lines.add("\u00A78  Server best: " + BedrockTextUtil.formatNumber(fs.getLongestLength()) + "cm by " + topFisher);
                    }
                    lines.add("");
                } else {
                    lines.add("\u00A78- " + fName + " (Undiscovered)");
                }
            }
        }

        int total = list != null ? list.size() : 0;
        String body = "\u00A7b- Discovered: \u00A7a" + discovered + "/" + total + "\n\n" + String.join("\n", lines).trim();

        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.subTitle("\u00A73", rName + " Journal"))
                .content(body)
                .button(BedrockTextUtil.backBtn("Journal"), FormImage.Type.PATH, "textures/items/arrow")
                .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        openRaritiesForm(player);
                    }
                }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private int findFishingRodSlot(Player player) {
        ItemStack[] contents = player.getInventory().getStorageContents();
        int held = player.getInventory().getHeldItemSlot();
        if (held >= 0 && held < contents.length && contents[held] != null
                && contents[held].getType() == Material.FISHING_ROD) {
            return held;
        }
        for (int i = 0; i < contents.length; i++) {
            if (contents[i] != null && contents[i].getType() == Material.FISHING_ROD) {
                return i;
            }
        }
        return -1;
    }

    private int countCustomFish(Player player) {
        int total = 0;
        for (ItemStack stack : player.getInventory().getStorageContents()) {
            if (stack != null && !stack.getType().isAir() && FishManager.getInstance().isFish(stack)) {
                total += stack.getAmount();
            }
        }
        return total;
    }

    private String cleanComponent(Component comp, String fallback) {
        if (comp == null) {
            return "\u00A7f" + fallback;
        }
        String legacy = LegacyComponentSerializer.legacySection().serialize(comp);
        String cleaned = BedrockTextUtil.cleanText(legacy);
        return BedrockTextUtil.stripColors(cleaned).isEmpty() ? "\u00A7f" + fallback : cleaned;
    }
}
