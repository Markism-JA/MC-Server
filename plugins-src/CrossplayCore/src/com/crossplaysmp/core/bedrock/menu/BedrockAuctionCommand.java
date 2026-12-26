package com.crossplaysmp.core.bedrock.menu;

import com.crossplaysmp.core.CrossplayCorePlugin;

import com.hydrazz.modernauction.ModernAuctionPlugin;
import com.hydrazz.modernauction.auction.AuctionEntry;
import com.hydrazz.modernauction.auction.AuctionManager;
import com.hydrazz.modernauction.auction.AuctionModule;
import com.hydrazz.modernauction.auction.CollectionBin;
import com.hydrazz.modernauction.core.Module;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.geysermc.cumulus.form.CustomForm;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class BedrockAuctionCommand implements CommandExecutor, Listener {
    private static final int PAGE_SIZE = 15;
    private static final Set<String> INTERCEPTED_CMDS = Set.of(
            "ah", "auction", "auctions"
    );

    private final CrossplayCorePlugin plugin;
    private final Economy economy;

    public BedrockAuctionCommand(CrossplayCorePlugin plugin, Economy economy) {
        this.plugin = plugin;
        this.economy = economy;
    }

    private boolean isBedrockPlayer(Player player) {
        return plugin.getServer().getPluginManager().isPluginEnabled("floodgate")
                && FloodgateApi.getInstance().isFloodgatePlayer(player.getUniqueId());
    }

    private AuctionModule getAuctionModule() {
        Plugin p = plugin.getServer().getPluginManager().getPlugin("ModernAuction");
        if (!(p instanceof ModernAuctionPlugin ma) || !ma.isEnabled()) {
            return null;
        }
        if (ma.getModuleManager() == null || ma.getModuleManager().getModules() == null) {
            return null;
        }
        for (Module m : ma.getModuleManager().getModules()) {
            if (m instanceof AuctionModule am) {
                return am;
            }
        }
        return null;
    }

    private AuctionManager getAuctionManager() {
        AuctionModule mod = getAuctionModule();
        return mod != null ? mod.getAuctionManager() : null;
    }

    public void logAuctionAudit() {
        AuctionManager am = getAuctionManager();
        if (am == null) {
            plugin.getLogger().warning("Bedrock /ah audit skipped: ModernAuction manager not ready.");
            return;
        }
        int active = am.getActiveCount();
        long expireHrs = am.getConfig().getLong("auction-expire-hours", 24L);
        plugin.getLogger().info("Bedrock /ah audit: " + active + " active listings, expire=" + expireHrs + "h.");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!isBedrockPlayer(player) || getAuctionManager() == null) {
            return;
        }
        String[] parts = event.getMessage().trim().split("\\s+");
        if (parts.length == 0) {
            return;
        }
        String root = BedrockTextUtil.normalizeCommandRoot(parts[0]);
        if (!INTERCEPTED_CMDS.contains(root)) {
            return;
        }
        if (parts.length == 1) {
            event.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    openAuctionHub(player);
                }
            });
        } else if (parts.length == 2 && parts[1].equalsIgnoreCase("sell")) {
            event.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    openSellForm(player);
                }
            });
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }
        if (!isBedrockPlayer(player) || getAuctionManager() == null) {
            player.chat("/modernauction:ah" + (args.length > 0 ? " " + String.join(" ", args) : ""));
            return true;
        }
        openAuctionHub(player);
        return true;
    }

    private void openAuctionHub(Player player) {
        AuctionModule mod = getAuctionModule();
        AuctionManager am = (mod != null) ? mod.getAuctionManager() : null;
        if (am == null) {
            return;
        }

        CollectionBin bin = mod.getCollectionBin();
        int activeCount = am.getActiveCount();
        int myActive = am.getActiveListingCount(player.getUniqueId());
        int maxListings = am.maxListingsFor(player);
        int expiredCount = am.getExpiredListings(player.getUniqueId()).size();
        int binCount = (bin != null) ? bin.getBinCount(player) : 0;
        int claimTotal = expiredCount + binCount;

        ItemStack held = player.getInventory().getItemInMainHand();
        String heldSub = (held != null && !held.getType().isAir())
                ? BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(am.itemName(held))) + " x" + held.getAmount()
                : "Hold an item to sell";

        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.title("Auctions", "\u00A76"))
                .content("\u00A77Balance: \u00A7a$" + BedrockTextUtil.formatMoney(economy.getBalance(player))
                        + " \u00A78| \u00A77Active: \u00A7f" + activeCount
                        + "\n\u00A77Your Listings: \u00A7e" + myActive + "/" + maxListings
                        + " \u00A78| \u00A77To Claim: \u00A76" + claimTotal);

        List<Runnable> actions = new ArrayList<>();

        form.button(BedrockTextUtil.btnColor("\u00A72", "Browse Auctions", activeCount + " active listings"),
                FormImage.Type.PATH, "textures/items/gold_ingot");
        actions.add(() -> openBrowseForm(player, AuctionManager.FilterMode.NEWEST_TO_OLDEST, null, 1));

        form.button(BedrockTextUtil.btnColor("\u00A71", "Search Auctions", "Filter by item name"),
                FormImage.Type.PATH, "textures/items/compass_item");
        actions.add(() -> openSearchForm(player));

        form.button(BedrockTextUtil.btnColor("\u00A76", "Sell Held Item", heldSub),
                FormImage.Type.PATH, "textures/items/emerald");
        actions.add(() -> openSellForm(player));

        form.button(BedrockTextUtil.btn("My Listings", myActive + "/" + maxListings + " active"),
                FormImage.Type.PATH, "textures/blocks/chest_front");
        actions.add(() -> openMyListingsForm(player));

        form.button(BedrockTextUtil.btnColor("\u00A76", "Claim Expired & Bin", expiredCount + " expired | " + binCount + " in bin"),
                FormImage.Type.PATH, "textures/items/hopper");
        actions.add(() -> {
            if (claimTotal <= 0) {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                player.sendMessage("\u00A77You have no expired listings or items in your collection bin.");
            } else {
                int claimed = am.claimAll(player);
                if (claimed > 0) {
                    player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
                    player.sendMessage("\u00A7aClaimed \u00A7f" + claimed + " \u00A7aitem(s)!");
                } else {
                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                    player.sendMessage("\u00A7cCould not claim items (check your inventory space).");
                }
            }
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    openAuctionHub(player);
                }
            }, 2L);
        });

        form.button(BedrockTextUtil.backBtn("Market"), FormImage.Type.PATH, "textures/items/arrow");
        actions.add(() -> player.chat("/market"));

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

    private void openBrowseForm(Player player, AuctionManager.FilterMode filter, String query, int requestedPage) {
        AuctionManager am = getAuctionManager();
        if (am == null) {
            return;
        }

        String normalizedQuery = (query == null || query.isBlank()) ? null : query.trim();
        List<AuctionEntry> all = am.getSortedListings(filter, normalizedQuery, null);
        if (all == null) {
            all = List.of();
        }

        int totalPages = Math.max(1, (int) Math.ceil(all.size() / (double) PAGE_SIZE));
        int page = Math.max(1, Math.min(requestedPage, totalPages));
        int start = (page - 1) * PAGE_SIZE;
        int end = Math.min(all.size(), start + PAGE_SIZE);

        String title = BedrockTextUtil.subTitle("\u00A76", "Auctions"
                + (normalizedQuery != null ? ": " + normalizedQuery : "")
                + (totalPages > 1 ? " (" + page + "/" + totalPages + ")" : ""));

        String content = "\u00A77Sort: \u00A7f" + formatFilter(filter)
                + " \u00A78| \u00A77Showing: \u00A7f" + all.size()
                + (all.isEmpty() ? "\n\u00A78No active listings match." : "");

        SimpleForm.Builder form = SimpleForm.builder()
                .title(title)
                .content(content);

        List<Runnable> actions = new ArrayList<>();

        form.button(BedrockTextUtil.btnColor("\u00A71", "Sort: " + formatFilter(filter), "Tap to switch sort"),
                FormImage.Type.PATH, "textures/items/compass_item");
        actions.add(() -> openBrowseForm(player, filter.next(), normalizedQuery, 1));

        if (normalizedQuery != null) {
            form.button(BedrockTextUtil.btnColor("\u00A74", "Clear Search", normalizedQuery),
                    FormImage.Type.PATH, "textures/blocks/barrier");
            actions.add(() -> openBrowseForm(player, filter, null, 1));
        }

        for (int i = start; i < end; i++) {
            AuctionEntry entry = all.get(i);
            ItemStack item = entry.getItem();
            String name = BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(am.itemName(item)))
                    + " x" + item.getAmount();
            double bin = entry.getBinPrice();
            double curBid = Math.max(entry.getHighestBid(), entry.getStartingBid());
            String priceLine;
            if (bin > 0 && entry.isHybrid()) {
                priceLine = "\u00A72$" + BedrockTextUtil.formatMoney(bin)
                        + " \u00A78| Bid $" + BedrockTextUtil.formatMoney(curBid);
            } else if (bin > 0) {
                priceLine = "\u00A72$" + BedrockTextUtil.formatMoney(bin);
            } else {
                priceLine = "\u00A76Bid $" + BedrockTextUtil.formatMoney(curBid);
            }
            UUID entryId = entry.getId();
            form.button("\u00A70\u00A7l" + name + "\n\u00A7r" + priceLine,
                    FormImage.Type.PATH, iconForItem(item));
            actions.add(() -> openEntryDetail(player, entryId, filter, normalizedQuery, page));
        }

        if (page > 1) {
            int prev = page - 1;
            form.button(BedrockTextUtil.btnColor("\u00A71", "< Previous Page", "Page " + prev + " of " + totalPages),
                    FormImage.Type.PATH, "textures/items/arrow");
            actions.add(() -> openBrowseForm(player, filter, normalizedQuery, prev));
        }
        if (page < totalPages) {
            int next = page + 1;
            form.button(BedrockTextUtil.btnColor("\u00A71", "Next Page >", "Page " + next + " of " + totalPages),
                    FormImage.Type.PATH, "textures/items/arrow");
            actions.add(() -> openBrowseForm(player, filter, normalizedQuery, next));
        }

        form.button(BedrockTextUtil.backBtn("Auctions"), FormImage.Type.PATH, "textures/items/arrow");
        actions.add(() -> openAuctionHub(player));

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

    private void openEntryDetail(Player player, UUID entryId, AuctionManager.FilterMode filter, String query, int page) {
        AuctionManager am = getAuctionManager();
        if (am == null) {
            return;
        }
        AuctionEntry entry = am.getListing(entryId);
        if (entry == null || entry.isSold()) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cThat listing is no longer available.");
            if (filter != null) {
                openBrowseForm(player, filter, query, page);
            } else {
                openMyListingsForm(player);
            }
            return;
        }

        ItemStack item = entry.getItem();
        String name = BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(am.itemName(item)));
        String sellerName = Bukkit.getOfflinePlayer(entry.getSeller()).getName();
        if (sellerName == null || sellerName.isBlank()) {
            sellerName = "Unknown";
        }
        long leftMs = Math.max(0L, entry.getExpiresAt() - System.currentTimeMillis());
        boolean isOwner = entry.getSeller().equals(player.getUniqueId());
        double curBid = Math.max(entry.getHighestBid(), entry.getStartingBid());

        List<String> lines = new ArrayList<>();
        lines.add("\u00A7f" + name + " \u00A77x" + item.getAmount());
        if (item.hasItemMeta() && item.getItemMeta().hasEnchants()) {
            List<String> enchs = new ArrayList<>();
            for (Map.Entry<Enchantment, Integer> e : item.getItemMeta().getEnchants().entrySet()) {
                enchs.add(BedrockTextUtil.titleCase(e.getKey().getKey().getKey()) + " " + e.getValue());
            }
            lines.add("\u00A7dEnchants: " + String.join(", ", enchs));
        }
        lines.add("\u00A77Seller: \u00A7f" + BedrockTextUtil.cleanText(sellerName));
        lines.add("\u00A77Time Left: \u00A7e" + BedrockTextUtil.stripColors(am.formatRemaining(leftMs)));
        if (entry.getBinPrice() > 0) {
            lines.add("\u00A7aBuy Now: \u00A7f$" + BedrockTextUtil.formatMoney(entry.getBinPrice()));
        }
        if (entry.isBidOnly() || entry.isHybrid()) {
            lines.add("\u00A7eCurrent Bid: \u00A7f$" + BedrockTextUtil.formatMoney(curBid));
        }
        lines.add("\u00A77Your Balance: \u00A7a$" + BedrockTextUtil.formatMoney(economy.getBalance(player)));

        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.subTitle("\u00A76", name))
                .content(String.join("\n", lines));

        List<Runnable> actions = new ArrayList<>();

        if (!isOwner && entry.getBinPrice() > 0) {
            form.button(BedrockTextUtil.btnColor("\u00A72", "Buy Now", "$" + BedrockTextUtil.formatMoney(entry.getBinPrice())),
                    FormImage.Type.PATH, "textures/items/emerald");
            actions.add(() -> {
                AuctionManager.PurchaseResult res = am.purchaseBin(player, entryId);
                sendPurchaseFeedback(player, res, "Purchased " + item.getAmount() + "x " + name + "!");
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()) {
                        openBrowseForm(player, filter != null ? filter : AuctionManager.FilterMode.NEWEST_TO_OLDEST, query, page);
                    }
                }, 2L);
            });
        }

        if (!isOwner && (entry.isBidOnly() || entry.isHybrid())) {
            form.button(BedrockTextUtil.btnColor("\u00A76", "Place Bid", "Current: $" + BedrockTextUtil.formatMoney(curBid)),
                    FormImage.Type.PATH, "textures/items/gold_ingot");
            actions.add(() -> openBidForm(player, entryId, name, curBid, filter, query, page));
        }

        if (isOwner) {
            form.button(BedrockTextUtil.btnColor("\u00A74", "Cancel & Reclaim", "Return item to inventory"),
                    FormImage.Type.PATH, "textures/blocks/barrier");
            actions.add(() -> {
                AuctionManager.ReclaimResult res = am.reclaimOwnListing(player, entryId);
                sendReclaimFeedback(player, res);
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()) {
                        openMyListingsForm(player);
                    }
                }, 2L);
            });
        }

        form.button(BedrockTextUtil.backBtn(null), FormImage.Type.PATH, "textures/items/arrow");
        actions.add(() -> {
            if (filter != null) {
                openBrowseForm(player, filter, query, page);
            } else {
                openMyListingsForm(player);
            }
        });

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

    private void openBidForm(Player player, UUID entryId, String itemName, double currentBid,
                             AuctionManager.FilterMode filter, String query, int page) {
        AuctionManager am = getAuctionManager();
        if (am == null) {
            return;
        }
        double suggested = Math.ceil(currentBid + 1);

        CustomForm.Builder form = CustomForm.builder()
                .title(BedrockTextUtil.subTitle("\u00A76", "Bid: " + itemName))
                .label("\u00A77Current Bid: \u00A7e$" + BedrockTextUtil.formatMoney(currentBid)
                        + "\n\u00A77Your Balance: \u00A7a$" + BedrockTextUtil.formatMoney(economy.getBalance(player)))
                .input("Bid Amount ($)", "Must exceed $" + BedrockTextUtil.formatMoney(currentBid),
                        BedrockTextUtil.formatMoney(suggested).replace(",", ""))
                .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    resp.includeLabels(false);
                    double bid = parseDouble(resp.asInput());
                    if (!Double.isFinite(bid) || bid <= 0) {
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                        player.sendMessage("\u00A7cPlease enter a valid positive bid amount.");
                    } else {
                        AuctionManager.PurchaseResult res = am.placeBid(player, entryId, bid);
                        sendPurchaseFeedback(player, res, "Placed bid of $" + BedrockTextUtil.formatMoney(bid) + "!");
                    }
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (player.isOnline()) {
                            openEntryDetail(player, entryId, filter, query, page);
                        }
                    }, 2L);
                }))
                .closedOrInvalidResultHandler(() -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        openEntryDetail(player, entryId, filter, query, page);
                    }
                }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openSearchForm(Player player) {
        CustomForm.Builder form = CustomForm.builder()
                .title(BedrockTextUtil.subTitle("\u00A71", "Search Auctions"))
                .input("Search Keyword", "e.g. diamond, pickaxe, book", "")
                .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    String q = resp.asInput();
                    String cleaned = (q == null) ? "" : q.trim();
                    openBrowseForm(player, AuctionManager.FilterMode.NEWEST_TO_OLDEST,
                            cleaned.isEmpty() ? null : cleaned, 1);
                }))
                .closedOrInvalidResultHandler(() -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        openAuctionHub(player);
                    }
                }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openSellForm(Player player) {
        AuctionManager am = getAuctionManager();
        if (am == null) {
            return;
        }
        ItemStack held = player.getInventory().getItemInMainHand();
        if (held == null || held.getType().isAir()) {
            SimpleForm.Builder notice = SimpleForm.builder()
                    .title(BedrockTextUtil.subTitle("\u00A76", "Sell Held Item"))
                    .content("\u00A7cHold the item you want to auction in your hand first!")
                    .button(BedrockTextUtil.backBtn("Auctions"), FormImage.Type.PATH, "textures/items/arrow")
                    .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                        if (player.isOnline()) {
                            openAuctionHub(player);
                        }
                    }));
            FloodgateApi.getInstance().sendForm(player.getUniqueId(), notice);
            return;
        }

        String name = BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(am.itemName(held)));
        int heldAmt = held.getAmount();
        int myActive = am.getActiveListingCount(player.getUniqueId());
        int maxListings = am.maxListingsFor(player);
        double feePct = am.getListingFeePercent();
        double minPrice = am.getMinListingPrice();
        double maxPrice = am.getMaxListingPrice();

        String info = "\u00A7fItem: " + name + " x" + heldAmt
                + "\n\u00A77Listings: \u00A7e" + myActive + "/" + maxListings
                + " \u00A78| \u00A77Fee: \u00A7f" + BedrockTextUtil.formatNumber(feePct) + "%"
                + "\n\u00A77Price Range: \u00A7a$" + BedrockTextUtil.formatMoney(minPrice)
                + " - $" + BedrockTextUtil.formatMoney(maxPrice);

        CustomForm.Builder form = CustomForm.builder()
                .title(BedrockTextUtil.subTitle("\u00A76", "Sell: " + name))
                .label(info)
                .input("Buy Now Price ($)", "Enter price (e.g. 500)", "")
                .input("Amount to Sell", "1 - " + heldAmt, String.valueOf(heldAmt))
                .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    resp.includeLabels(false);
                    double price = parseDouble(resp.asInput());
                    String rawAmt = resp.asInput();
                    int qty = parsePositiveInt(rawAmt);

                    if (!Double.isFinite(price) || price <= 0) {
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                        player.sendMessage("\u00A7cPlease enter a valid positive price.");
                    } else if (qty <= 0 || qty > heldAmt) {
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                        player.sendMessage("\u00A7cAmount must be between 1 and " + heldAmt + ".");
                    } else {
                        long durationMs = am.getConfig().getLong("auction-expire-hours", 24L) * 3_600_000L;
                        AuctionManager.ListingResult res = am.createListing(player, 0.0, price, durationMs, qty);
                        sendListingFeedback(player, res, qty, name, price);
                    }

                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (player.isOnline()) {
                            openAuctionHub(player);
                        }
                    }, 2L);
                }))
                .closedOrInvalidResultHandler(() -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        openAuctionHub(player);
                    }
                }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openMyListingsForm(Player player) {
        AuctionManager am = getAuctionManager();
        if (am == null) {
            return;
        }
        List<AuctionEntry> mine = am.getActiveListings(player.getUniqueId());
        if (mine == null) {
            mine = List.of();
        }

        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.subTitle("\u00A76", "My Listings"))
                .content(mine.isEmpty()
                        ? "\u00A77You have no active listings."
                        : "\u00A77Tap any listing to view or cancel it.");

        List<Runnable> actions = new ArrayList<>();
        for (AuctionEntry entry : mine) {
            ItemStack item = entry.getItem();
            String name = BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(am.itemName(item)))
                    + " x" + item.getAmount();
            double price = entry.getBinPrice() > 0 ? entry.getBinPrice()
                    : Math.max(entry.getHighestBid(), entry.getStartingBid());
            UUID id = entry.getId();
            form.button("\u00A70\u00A7l" + name + "\n\u00A7r\u00A72$" + BedrockTextUtil.formatMoney(price),
                    FormImage.Type.PATH, iconForItem(item));
            actions.add(() -> openEntryDetail(player, id, null, null, 1));
        }

        form.button(BedrockTextUtil.backBtn("Auctions"), FormImage.Type.PATH, "textures/items/arrow");
        actions.add(() -> openAuctionHub(player));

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

    private void sendPurchaseFeedback(Player player, AuctionManager.PurchaseResult res, String okMsg) {
        if (res == AuctionManager.PurchaseResult.OK) {
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
            player.sendMessage("\u00A7a" + okMsg);
            return;
        }
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
        String msg = switch (res) {
            case NOT_FOUND -> "That listing is no longer available.";
            case OWN_LISTING -> "You cannot buy or bid on your own listing.";
            case INSUFFICIENT_FUNDS -> "You don't have enough money.";
            case INVENTORY_FULL -> "Your inventory is full!";
            case NO_ECONOMY -> "Economy system is unavailable.";
            case BUSY -> "Listing is busy. Try again in a moment.";
            default -> "Transaction could not be completed.";
        };
        player.sendMessage("\u00A7c" + msg);
    }

    private void sendReclaimFeedback(Player player, AuctionManager.ReclaimResult res) {
        if (res == AuctionManager.ReclaimResult.OK) {
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
            player.sendMessage("\u00A7aListing cancelled and returned!");
            return;
        }
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
        String msg = switch (res) {
            case NOT_FOUND -> "Listing not found.";
            case NOT_OWNER -> "You do not own this listing.";
            case INVENTORY_FULL -> "Your inventory is full!";
            case BUSY -> "Listing is busy. Try again in a moment.";
            default -> "Could not reclaim listing.";
        };
        player.sendMessage("\u00A7c" + msg);
    }

    private void sendListingFeedback(Player player, AuctionManager.ListingResult res,
                                     int qty, String name, double price) {
        if (res == AuctionManager.ListingResult.OK) {
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
            player.sendMessage("\u00A7aListed \u00A7f" + qty + "x " + name
                    + " \u00A7afor \u00A7f$" + BedrockTextUtil.formatMoney(price) + "\u00A7a!");
            return;
        }
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
        String msg = switch (res) {
            case NO_ITEM -> "Hold an item in your hand to sell.";
            case INVALID_PRICE -> "Invalid price.";
            case PRICE_TOO_HIGH -> "Price is above the server maximum.";
            case PRICE_TOO_LOW -> "Price is below the server minimum.";
            case BLACKLISTED, BLACKLISTED_NAME, BLACKLISTED_LORE -> "This item is not allowed on the Auction House.";
            case DAMAGED_ITEM_BLOCKED -> "Damaged items cannot be listed.";
            case SHULKER_BLOCKED -> "Shulker boxes cannot be listed.";
            case MAX_LISTINGS_REACHED -> "You reached your maximum active listings limit.";
            case INSUFFICIENT_FUNDS_FOR_FEE -> "You don't have enough money for the listing fee.";
            case ITEM_CHANGED -> "Your held item changed. Please try again.";
            case BUSY -> "Auction house is busy. Please try again.";
            case NO_ECONOMY -> "Economy system is unavailable.";
            default -> "Could not create listing.";
        };
        player.sendMessage("\u00A7c" + msg);
    }

    private String formatFilter(AuctionManager.FilterMode mode) {
        return switch (mode) {
            case NEWEST_TO_OLDEST -> "Newest";
            case OLDEST_TO_NEWEST -> "Oldest";
            case CHEAPEST_TO_PRICIEST -> "Lowest Price";
            case CHEAPEST_PER_UNIT -> "Lowest Unit";
            case PRICIEST_TO_CHEAPEST -> "Highest Price";
            case ENDING_SOONEST -> "Ending Soon";
        };
    }

    private double parseDouble(String raw) {
        try {
            return Double.parseDouble((raw == null ? "" : raw).trim().replace(",", "").replace("$", ""));
        } catch (NumberFormatException ignored) {
            return -1.0;
        }
    }

    private int parsePositiveInt(String raw) {
        try {
            long val = Long.parseLong((raw == null ? "" : raw).trim().replace(",", ""));
            if (val <= 0 || val > Integer.MAX_VALUE) {
                return -1;
            }
            return (int) val;
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private String iconForItem(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return "textures/items/gold_ingot";
        }
        String mat = item.getType().name();
        if (mat.contains("SWORD")) return "textures/items/diamond_sword";
        if (mat.contains("PICKAXE")) return "textures/items/diamond_pickaxe";
        if (mat.contains("AXE")) return "textures/items/diamond_axe";
        if (mat.contains("SHOVEL")) return "textures/items/diamond_shovel";
        if (mat.contains("HOE")) return "textures/items/diamond_hoe";
        if (mat.contains("BOW")) return "textures/items/bow_standby";
        if (mat.contains("CHESTPLATE")) return "textures/items/diamond_chestplate";
        if (mat.contains("HELMET")) return "textures/items/diamond_helmet";
        if (mat.contains("LEGGINGS")) return "textures/items/diamond_leggings";
        if (mat.contains("BOOTS")) return "textures/items/diamond_boots";
        if (mat.contains("BOOK")) return "textures/items/book_enchanted";
        if (mat.contains("POTION")) return "textures/items/potion_bottle_drinkable";
        if (mat.contains("DIAMOND")) return "textures/items/diamond";
        if (mat.contains("EMERALD")) return "textures/items/emerald";
        if (mat.contains("NETHERITE")) return "textures/items/netherite_ingot";
        if (mat.contains("GOLD")) return "textures/items/gold_ingot";
        if (mat.contains("IRON")) return "textures/items/iron_ingot";
        if (mat.contains("SHULKER")) return "textures/blocks/shulker_top_purple";
        if (mat.contains("TOTEM")) return "textures/items/totem";
        if (mat.contains("ELYTRA")) return "textures/items/elytra";
        return "textures/blocks/chest_front";
    }
}
