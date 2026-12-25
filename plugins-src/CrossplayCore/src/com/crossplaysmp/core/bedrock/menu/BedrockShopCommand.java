package com.crossplaysmp.core.bedrock.menu;

import com.crossplaysmp.core.CrossplayCorePlugin;

import me.gypopo.economyshopgui.EconomyShopGUI;
import me.gypopo.economyshopgui.api.EconomyShopGUIHook;
import me.gypopo.economyshopgui.files.Translatable;
import me.gypopo.economyshopgui.objects.SectionItem;
import me.gypopo.economyshopgui.objects.ShopItem;
import me.gypopo.economyshopgui.objects.shops.ShopSection;
import me.gypopo.economyshopgui.util.PlayerItems;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.CreatureSpawner;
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
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;
import org.geysermc.cumulus.form.CustomForm;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.geysermc.floodgate.api.FloodgateApi;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class BedrockShopCommand implements CommandExecutor, Listener {
    private static final DecimalFormat MONEY_INT_FMT = new DecimalFormat("#,##0");
    private static final DecimalFormat MONEY_DEC_FMT = new DecimalFormat("#,##0.00");
    private static final long MAX_AMOUNT_INPUT = 100_000L;
    private static final Set<String> INTERCEPTED_CMDS = Set.of(
            "/shop", "/economyshopgui:shop"
    );
    private static final Pattern MINI_HEX_PATTERN = Pattern.compile("<#([0-9a-fA-F]{6})>");
    private static final Pattern AMP_HEX_PATTERN = Pattern.compile("&#([0-9a-fA-F]{6})");
    private static final Pattern SEC_HEX_PATTERN = Pattern.compile("\u00A7x(?:\u00A7[0-9a-fA-F]){6}");
    private static final Pattern MINI_TAG_PATTERN = Pattern.compile("<[!/]?[a-zA-Z_#][^>]*>");
    private static final Pattern DECOR_ARROW_PATTERN = Pattern.compile("<-+|-+>");

    private static final Map<String, String> MINI_TO_LEGACY = Map.ofEntries(
            Map.entry("<black>", "\u00A70"),
            Map.entry("<dark_blue>", "\u00A71"),
            Map.entry("<dark_green>", "\u00A72"),
            Map.entry("<dark_aqua>", "\u00A73"),
            Map.entry("<dark_red>", "\u00A74"),
            Map.entry("<dark_purple>", "\u00A75"),
            Map.entry("<gold>", "\u00A76"),
            Map.entry("<gray>", "\u00A7f"),
            Map.entry("<dark_gray>", "\u00A7f"),
            Map.entry("<blue>", "\u00A79"),
            Map.entry("<green>", "\u00A7a"),
            Map.entry("<aqua>", "\u00A7b"),
            Map.entry("<red>", "\u00A7c"),
            Map.entry("<light_purple>", "\u00A7d"),
            Map.entry("<yellow>", "\u00A7e"),
            Map.entry("<white>", "\u00A7f"),
            Map.entry("<bold>", "\u00A7l"),
            Map.entry("<b>", "\u00A7l"),
            Map.entry("<italic>", "\u00A7o"),
            Map.entry("<i>", "\u00A7o"),
            Map.entry("<underlined>", "\u00A7n"),
            Map.entry("<u>", "\u00A7n"),
            Map.entry("<strikethrough>", "\u00A7m"),
            Map.entry("<st>", "\u00A7m"),
            Map.entry("<obfuscated>", "\u00A7k"),
            Map.entry("<reset>", "\u00A7r"),
            Map.entry("</bold>", "\u00A7r"),
            Map.entry("</b>", "\u00A7r"),
            Map.entry("</italic>", "\u00A7r"),
            Map.entry("</i>", "\u00A7r")
    );

    private static final int[][] LEGACY_PALETTE = {
            {0x00, 0x00, 0x00}, // 0 black
            {0x00, 0x00, 0xAA}, // 1 dark_blue
            {0x00, 0xAA, 0x00}, // 2 dark_green
            {0x00, 0xAA, 0xAA}, // 3 dark_aqua
            {0xAA, 0x00, 0x00}, // 4 dark_red
            {0xAA, 0x00, 0xAA}, // 5 dark_purple
            {0xFF, 0xAA, 0x00}, // 6 gold
            {0xAA, 0xAA, 0xAA}, // 7 gray
            {0x55, 0x55, 0x55}, // 8 dark_gray
            {0x55, 0x55, 0xFF}, // 9 blue
            {0x55, 0xFF, 0x55}, // a green
            {0x55, 0xFF, 0xFF}, // b aqua
            {0xFF, 0x55, 0x55}, // c red
            {0xFF, 0x55, 0xFF}, // d light_purple
            {0xFF, 0xFF, 0x55}, // e yellow
            {0xFF, 0xFF, 0xFF}  // f white
    };
    private static final char[] LEGACY_CODES = "0123456789abcdef".toCharArray();

    private final CrossplayCorePlugin plugin;
    private final Economy economy;

    public BedrockShopCommand(CrossplayCorePlugin plugin, Economy economy) {
        this.plugin = plugin;
        this.economy = economy;
    }

    private boolean isBedrockPlayer(Player player) {
        return plugin.getServer().getPluginManager().isPluginEnabled("floodgate")
                && FloodgateApi.getInstance().isFloodgatePlayer(player.getUniqueId());
    }

    private boolean isShopEnabled() {
        return plugin.getServer().getPluginManager().isPluginEnabled("EconomyShopGUI")
                && EconomyShopGUI.getInstance() != null;
    }

    public void logShopAudit() {
        if (!isShopEnabled()) {
            plugin.getLogger().warning("Bedrock /shop audit skipped: EconomyShopGUI not enabled.");
            return;
        }
        EconomyShopGUI esg = EconomyShopGUI.getInstance();
        int mainCount = 0;
        int subCount = 0;
        int emptyCount = 0;
        int[] leakedTags = {0};
        int[] auditedItems = {0};
        List<String> sampleSpawners = new ArrayList<>();
        Set<String> checkedSubs = new HashSet<>();

        List<Map.Entry<Integer, String>> slots = new ArrayList<>(esg.getMainMenuItemSlots().entrySet());
        slots.sort(Comparator.comparingInt(Map.Entry::getKey));

        for (Map.Entry<Integer, String> entry : slots) {
            String secName = entry.getValue();
            if (secName == null || secName.isEmpty()) {
                continue;
            }
            ShopSection section = esg.getSection(secName);
            if (section == null) {
                plugin.getLogger().warning("Bedrock /shop audit: main section '" + secName + "' not found!");
                emptyCount++;
                continue;
            }
            mainCount++;
            int visible = countVisibleEntries(esg, section, checkedSubs, leakedTags, auditedItems, null);
            if (visible <= 0) {
                plugin.getLogger().warning("Bedrock /shop audit: EMPTY main section '" + secName + "'!");
                emptyCount++;
            } else {
                plugin.getLogger().info("Bedrock /shop audit: main '" + secName + "' -> " + visible + " entries (" + section.getPages() + "p)");
            }
        }

        for (String sub : checkedSubs) {
            String resolved = resolveSectionName(esg, sub);
            if (resolved == null) {
                plugin.getLogger().warning("Bedrock /shop audit: broken sub-section link '" + sub + "'!");
                emptyCount++;
                continue;
            }
            ShopSection section = esg.getSection(resolved);
            if (section == null) {
                plugin.getLogger().warning("Bedrock /shop audit: missing sub-section '" + resolved + "'!");
                emptyCount++;
                continue;
            }
            subCount++;
            List<String> samples = resolved.toLowerCase(Locale.ROOT).endsWith("spawners") ? sampleSpawners : null;
            int visible = countVisibleEntries(esg, section, null, leakedTags, auditedItems, samples);
            if (visible <= 0) {
                plugin.getLogger().warning("Bedrock /shop audit: EMPTY sub-section '" + resolved + "'!");
                emptyCount++;
            } else {
                plugin.getLogger().info("Bedrock /shop audit: sub '" + resolved + "' -> " + visible + " entries (" + section.getPages() + "p)");
            }
        }

        if (!sampleSpawners.isEmpty()) {
            plugin.getLogger().info("Bedrock /shop audit: sample spawners -> " + String.join(", ", sampleSpawners));
        }
        plugin.getLogger().info("Bedrock /shop audit complete: " + mainCount + " main sections, "
                + subCount + " sub-sections, " + emptyCount + " empty/broken, "
                + auditedItems[0] + " items checked, " + leakedTags[0] + " leaked tags.");
    }

    private int countVisibleEntries(EconomyShopGUI esg, ShopSection section, Set<String> collectSubs,
                                    int[] leakedTags, int[] auditedItems, List<String> sampleNames) {
        int total = 0;
        int pages = Math.max(1, section.getPages());
        for (int p = 1; p <= pages; p++) {
            for (ShopItem item : collectPageItems(section, p)) {
                if (item == null || item.hasItemError() || item.isHidden()) {
                    continue;
                }
                if (item.isLinked()) {
                    String sub = item.getSubSection();
                    if (sub != null && !sub.isEmpty()) {
                        if (collectSubs != null) {
                            collectSubs.add(sub);
                        }
                        if (resolveSectionName(esg, sub) != null) {
                            total++;
                            String cleaned = stripColors(cleanItemName(item));
                            auditedItems[0]++;
                            if (cleaned.indexOf('<') >= 0 || cleaned.indexOf('>') >= 0) {
                                leakedTags[0]++;
                                plugin.getLogger().warning("Bedrock /shop audit: leaked tag in link '" + cleaned + "'");
                            }
                        }
                    }
                    continue;
                }
                if (item.isDisplayItem()) {
                    continue;
                }
                boolean canBuy = EconomyShopGUIHook.isBuyAble(item) && Double.isFinite(item.getBuyPrice()) && item.getBuyPrice() >= 0;
                boolean canSell = EconomyShopGUIHook.isSellAble(item) && Double.isFinite(item.getSellPrice()) && item.getSellPrice() >= 0;
                if (canBuy || canSell) {
                    total++;
                    String cleaned = stripColors(cleanItemName(item));
                    auditedItems[0]++;
                    if (cleaned.indexOf('<') >= 0 || cleaned.indexOf('>') >= 0) {
                        leakedTags[0]++;
                        plugin.getLogger().warning("Bedrock /shop audit: leaked tag in item '" + cleaned + "' (" + section.getSection() + ")");
                    }
                    if (sampleNames != null && sampleNames.size() < 3) {
                        sampleNames.add(cleaned);
                    }
                }
            }
        }
        return total;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!isBedrockPlayer(player) || !isShopEnabled()) {
            return;
        }

        String raw = event.getMessage().trim();
        String[] parts = raw.split("\\s+");
        if (parts.length == 0) {
            return;
        }

        String cmd = parts[0].toLowerCase(Locale.ROOT);
        if (!INTERCEPTED_CMDS.contains(cmd)) {
            return;
        }

        EconomyShopGUI esg = EconomyShopGUI.getInstance();
        if (parts.length == 1) {
            event.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    openMainMenu(player);
                }
            });
            return;
        }

        if (parts.length == 2) {
            String resolved = resolveSectionName(esg, parts[1]);
            if (resolved != null) {
                event.setCancelled(true);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        openSectionPage(player, resolved, 1, null);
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

        if (!isBedrockPlayer(player) || !isShopEnabled()) {
            player.chat("/economyshopgui:shop" + (args.length > 0 ? " " + String.join(" ", args) : ""));
            return true;
        }

        if (args.length == 0) {
            openMainMenu(player);
            return true;
        }

        EconomyShopGUI esg = EconomyShopGUI.getInstance();
        String resolved = resolveSectionName(esg, args[0]);
        if (resolved == null) {
            openMainMenu(player);
            return true;
        }

        int page = 1;
        if (args.length >= 2) {
            try {
                page = Math.max(1, Integer.parseInt(args[1]));
            } catch (NumberFormatException ignored) {
                page = 1;
            }
        }

        openSectionPage(player, resolved, page, null);
        return true;
    }

    private void openMainMenu(Player player) {
        if (!isShopEnabled()) {
            return;
        }

        EconomyShopGUI esg = EconomyShopGUI.getInstance();
        List<Runnable> actions = new ArrayList<>();

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A73\u00A7lCrossplay SMP \u00A7r\u00A78| \u00A72\u00A7lShop")
                .content("\u00A7fBalance: \u00A7a$" + formatMoney(economy.getBalance(player)));

        List<Map.Entry<Integer, String>> slots = new ArrayList<>(esg.getMainMenuItemSlots().entrySet());
        slots.sort(Comparator.comparingInt(Map.Entry::getKey));

        for (Map.Entry<Integer, String> entry : slots) {
            String secName = entry.getValue();
            if (secName == null || secName.isEmpty()) {
                continue;
            }
            SectionItem si = esg.getSectionItem(secName);
            if (si == null || si.isHiddenFor(player)) {
                continue;
            }
            if (esg.getSection(secName) == null) {
                continue;
            }

            String label = getSectionButtonLabel(esg, secName, si);
            String texture = cleanTexture(si.getBedrockTexture());
            addButton(form, label, texture);
            actions.add(() -> openSectionPage(player, secName, 1, null));
        }

        addButton(form, "\u00A71\u00A7l< Back to Market", "textures/items/arrow");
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

    private void openSectionPage(Player player, String sectionName, int requestedPage, String parentSection) {
        if (!isShopEnabled()) {
            return;
        }

        EconomyShopGUI esg = EconomyShopGUI.getInstance();
        String resolved = resolveSectionName(esg, sectionName);
        if (resolved == null) {
            openMainMenu(player);
            return;
        }

        ShopSection section = esg.getSection(resolved);
        if (section == null) {
            openMainMenu(player);
            return;
        }

        int totalPages = Math.max(1, section.getPages());
        int page = Math.max(1, Math.min(requestedPage, totalPages));

        String titleBase = cleanSectionTitle(esg, resolved);
        String title = "\u00A70\u00A7l" + stripColors(titleBase)
                + (totalPages > 1 ? " \u00A78(" + page + "/" + totalPages + ")" : "");

        SimpleForm.Builder form = SimpleForm.builder()
                .title(title)
                .content("\u00A7fBalance: \u00A7a$" + formatMoney(economy.getBalance(player)));

        List<Runnable> actions = new ArrayList<>();
        List<ShopItem> pageShopItems = collectPageItems(section, page);

        for (ShopItem item : pageShopItems) {
            if (item == null || item.hasItemError() || item.isHidden()) {
                continue;
            }

            String itemName = cleanItemName(item);
            String texture = cleanTexture(item.getBedrockTexture());

            // Check isLinked() BEFORE isDisplayItem(): EconomyShopGUI sets displayItem=true on all sub-section links.
            if (item.isLinked()) {
                String subSec = item.getSubSection();
                if (subSec == null || subSec.isEmpty()) {
                    continue;
                }
                String resolvedSub = resolveSectionName(esg, subSec);
                if (resolvedSub == null) {
                    continue;
                }
                addButton(form, "\u00A70\u00A7l" + stripColors(itemName) + "\n\u00A7r\u00A78Open category", texture);
                actions.add(() -> openSectionPage(player, resolvedSub, 1, resolved));
                continue;
            }

            if (item.isDisplayItem()) {
                continue;
            }

            double buyPrice = item.getBuyPrice(player);
            double sellPrice = item.getSellPrice(player);
            boolean canBuy = EconomyShopGUIHook.isBuyAble(item) && Double.isFinite(buyPrice) && buyPrice >= 0;
            boolean canSell = EconomyShopGUIHook.isSellAble(item) && Double.isFinite(sellPrice) && sellPrice >= 0;
            if (!canBuy && !canSell) {
                continue;
            }

            String priceLine;
            if (canBuy && canSell) {
                priceLine = "\u00A72Buy $" + formatMoney(buyPrice) + " \u00A78| \u00A76Sell $" + formatMoney(sellPrice);
            } else if (canBuy) {
                priceLine = "\u00A72Buy $" + formatMoney(buyPrice);
            } else {
                priceLine = "\u00A76Sell $" + formatMoney(sellPrice);
            }

            addButton(form, "\u00A70\u00A7l" + stripColors(itemName) + "\n\u00A7r" + priceLine, texture);
            actions.add(() -> openItemForm(player, resolved, page, parentSection, item));
        }

        if (page > 1) {
            int prevPage = page - 1;
            addButton(form, "\u00A71\u00A7l< Previous Page", "textures/items/arrow");
            actions.add(() -> openSectionPage(player, resolved, prevPage, parentSection));
        }

        if (page < totalPages) {
            int nextPage = page + 1;
            addButton(form, "\u00A71\u00A7lNext Page >", "textures/items/arrow");
            actions.add(() -> openSectionPage(player, resolved, nextPage, parentSection));
        }

        addButton(form, "\u00A71\u00A7l< Back", "textures/items/arrow");
        actions.add(() -> {
            if (parentSection != null) {
                openSectionPage(player, parentSection, 1, null);
            } else {
                openMainMenu(player);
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

    private void openItemForm(Player player, String sectionName, int page, String parentSection, ShopItem item) {
        if (!isShopEnabled()) {
            return;
        }

        EconomyShopGUI esg = EconomyShopGUI.getInstance();
        double unitBuy = item.getBuyPrice(player);
        double unitSell = item.getSellPrice(player);
        boolean canBuy = EconomyShopGUIHook.isBuyAble(item) && Double.isFinite(unitBuy) && unitBuy >= 0;
        boolean canSell = EconomyShopGUIHook.isSellAble(item) && Double.isFinite(unitSell) && unitSell >= 0;
        if (!canBuy && !canSell) {
            openSectionPage(player, sectionName, page, parentSection);
            return;
        }

        double balance = economy.getBalance(player);
        int owned = countSellableItems(player, item);
        int freeSpace = canBuy ? calculateFreeSpace(player, item) : 0;

        String displayName = cleanItemName(item);
        List<String> summaryLines = new ArrayList<>();
        summaryLines.add(displayName);
        if (canBuy) {
            summaryLines.add("\u00A7aBuy Price: \u00A7f$" + formatMoney(unitBuy) + " each");
        }
        if (canSell) {
            summaryLines.add("\u00A7eSell Price: \u00A7f$" + formatMoney(unitSell) + " each");
        }
        summaryLines.add("\u00A7fBalance: \u00A7a$" + formatMoney(balance) + " \u00A7f| \u00A7fIn Inv: \u00A7f" + owned);
        if (canBuy) {
            summaryLines.add("\u00A7fFree Space: \u00A7f" + freeSpace + " items");
        }

        List<String> actionOptions = new ArrayList<>();
        if (canBuy) {
            actionOptions.add("Buy");
        }
        if (canSell) {
            actionOptions.add("Sell");
            if (owned > 0) {
                actionOptions.add("Sell All (" + owned + ")");
            }
        }
        actionOptions.add("Cancel / Back");

        CustomForm.Builder form = CustomForm.builder()
                .title("\u00A71\u00A7l" + stripColors(displayName))
                .label(String.join("\n", summaryLines))
                .dropdown("Action", actionOptions, 0)
                .input("Amount (Buy fills space, Sell caps to inv)", "Enter a whole number (e.g. 1, 16, 64)", "1");

        form.validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            resp.includeLabels(false);
            int actionIdx = resp.asDropdown();
            String rawAmount = resp.asInput();

            if (actionIdx < 0 || actionIdx >= actionOptions.size()) {
                openSectionPage(player, sectionName, page, parentSection);
                return;
            }

            String chosen = actionOptions.get(actionIdx);
            if ("Cancel / Back".equals(chosen)) {
                openSectionPage(player, sectionName, page, parentSection);
                return;
            }

            if (chosen.startsWith("Sell All")) {
                executeSell(player, esg, item, Integer.MAX_VALUE);
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()) {
                        openSectionPage(player, sectionName, page, parentSection);
                    }
                }, 2L);
                return;
            }

            long parsed;
            try {
                String cleaned = (rawAmount == null) ? "" : rawAmount.trim().replace(",", "");
                parsed = Long.parseLong(cleaned);
            } catch (NumberFormatException ignored) {
                parsed = -1L;
            }

            if (parsed <= 0L) {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                player.sendMessage("\u00A7cPlease enter a whole number greater than 0.");
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()) {
                        openItemForm(player, sectionName, page, parentSection, item);
                    }
                }, 2L);
                return;
            }

            int amount = (int) Math.min(parsed, MAX_AMOUNT_INPUT);
            if ("Buy".equals(chosen)) {
                executeBuy(player, esg, item, amount);
            } else if ("Sell".equals(chosen)) {
                executeSell(player, esg, item, amount);
            }

            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    openSectionPage(player, sectionName, page, parentSection);
                }
            }, 2L);
        }));

        form.closedOrInvalidResultHandler(() -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                openSectionPage(player, sectionName, page, parentSection);
            }
        }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private boolean passesSharedChecks(Player player, EconomyShopGUI esg, ShopItem item) {
        if (esg.bannedGamemodes != null
                && esg.bannedGamemodes.contains(player.getGameMode())
                && !player.hasPermission("EconomyShopGUI.bypassgamemode")) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cYou cannot use the shop in this gamemode.");
            return false;
        }
        if (!item.meetsRequirements(player, false)) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cYou don't meet the requirements for this item.");
            return false;
        }
        return true;
    }

    private void executeBuy(Player player, EconomyShopGUI esg, ShopItem item, int requested) {
        if (!passesSharedChecks(player, esg, item)) {
            return;
        }

        double unitBuy = item.getBuyPrice(player);
        if (!EconomyShopGUIHook.isBuyAble(item) || !Double.isFinite(unitBuy) || unitBuy < 0) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cThis item cannot be bought.");
            return;
        }

        String plainName = stripColors(cleanItemName(item));
        int freeSpace = calculateFreeSpace(player, item);
        if (freeSpace <= 0) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cYour inventory is full!");
            return;
        }

        boolean cappedBySpace = requested > freeSpace;
        int buyAmount = Math.min(requested, freeSpace);

        if (item.getMaxBuy() > 0 && buyAmount > item.getMaxBuy()) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cMax buy limit for this item is " + item.getMaxBuy() + ".");
            return;
        }
        if (item.getMinBuy() > 0 && buyAmount < item.getMinBuy()) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cMinimum buy amount for this item is " + item.getMinBuy() + ".");
            return;
        }

        double totalCost = roundMoney(unitBuy * buyAmount);
        if (!Double.isFinite(totalCost) || totalCost < 0) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cInvalid item price. Please contact an admin.");
            return;
        }

        double balance = economy.getBalance(player);
        if (balance < totalCost) {
            int maxAffordable = (unitBuy > 0) ? (int) Math.floor(balance / unitBuy) : buyAmount;
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cNot enough money! Need \u00A7f$" + formatMoney(totalCost)
                    + " \u00A7cfor \u00A7f" + buyAmount + "x " + plainName
                    + " \u00A7c(Balance: \u00A7f$" + formatMoney(balance)
                    + (maxAffordable > 0 ? ", can afford " + maxAffordable : "") + "\u00A7c).");
            return;
        }

        // Atomic: withdraw money FIRST, only give items if payment succeeds.
        if (totalCost > 0) {
            EconomyResponse r = economy.withdrawPlayer(player, totalCost);
            if (r == null || !r.transactionSuccess()) {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                String err = (r != null && r.errorMessage != null) ? r.errorMessage : "unknown error";
                player.sendMessage("\u00A7cPayment failed: " + err);
                return;
            }
        }

        PlayerItems.giveItems(player, item, buyAmount);
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
        player.sendMessage("\u00A7aBought \u00A7f" + buyAmount + "x " + plainName
                + " \u00A7afor \u00A7f$" + formatMoney(totalCost)
                + (cappedBySpace ? " \u00A77(filled inventory)" : "")
                + " \u00A78| \u00A77Balance: \u00A7a$" + formatMoney(economy.getBalance(player)));
    }

    private void executeSell(Player player, EconomyShopGUI esg, ShopItem item, int requested) {
        if (!passesSharedChecks(player, esg, item)) {
            return;
        }

        double unitSell = item.getSellPrice(player);
        if (!EconomyShopGUIHook.isSellAble(item) || !Double.isFinite(unitSell) || unitSell < 0) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cThis item cannot be sold.");
            return;
        }

        String plainName = stripColors(cleanItemName(item));
        int owned = countSellableItems(player, item);
        if (owned <= 0) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cYou don't have any " + plainName + " to sell.");
            return;
        }

        boolean cappedToOwned = requested != Integer.MAX_VALUE && requested > owned;
        int targetSell = Math.min(requested, owned);
        if (item.getMaxSell() > 0) {
            targetSell = Math.min(targetSell, item.getMaxSell());
        }
        if (item.getMinSell() > 0 && targetSell < item.getMinSell()) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cMinimum sell amount for this item is " + item.getMinSell() + ".");
            return;
        }

        // Atomic: remove matching items FIRST, only deposit payout after items are removed.
        ItemStack[] contents = player.getInventory().getStorageContents();
        int remaining = targetSell;
        int actuallyRemoved = 0;

        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack stack = contents[i];
            if (!isSafeSellMatch(item, stack)) {
                continue;
            }
            int take = Math.min(remaining, stack.getAmount());
            if (take >= stack.getAmount()) {
                contents[i] = null;
            } else {
                stack.setAmount(stack.getAmount() - take);
            }
            actuallyRemoved += take;
            remaining -= take;
        }

        player.getInventory().setStorageContents(contents);

        if (actuallyRemoved <= 0) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cNo matching items could be removed.");
            return;
        }

        double totalEarned = roundMoney(unitSell * actuallyRemoved);
        if (!Double.isFinite(totalEarned) || totalEarned < 0) {
            PlayerItems.giveItems(player, item, actuallyRemoved);
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cInvalid sell price. Items returned.");
            return;
        }

        if (totalEarned > 0) {
            EconomyResponse r = economy.depositPlayer(player, totalEarned);
            if (r == null || !r.transactionSuccess()) {
                PlayerItems.giveItems(player, item, actuallyRemoved);
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                String err = (r != null && r.errorMessage != null) ? r.errorMessage : "unknown error";
                player.sendMessage("\u00A7cDeposit failed (" + err + "). Items returned.");
                return;
            }
        }

        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
        player.sendMessage("\u00A7aSold \u00A7f" + actuallyRemoved + "x " + plainName
                + " \u00A7afor \u00A7f$" + formatMoney(totalEarned)
                + (cappedToOwned ? " \u00A77(sold all in inventory)" : "")
                + " \u00A78| \u00A77Balance: \u00A7a$" + formatMoney(economy.getBalance(player)));
    }

    private int calculateFreeSpace(Player player, ShopItem item) {
        ItemStack template = item.getItemToGive();
        if (template == null || template.getType().isAir()) {
            return 0;
        }
        int maxStack = Math.max(1, template.getMaxStackSize());
        int space = 0;
        for (ItemStack slot : player.getInventory().getStorageContents()) {
            if (slot == null || slot.getType().isAir()) {
                space += maxStack;
            } else if (slot.isSimilar(template) && slot.getAmount() < maxStack) {
                space += (maxStack - slot.getAmount());
            }
        }
        return space;
    }

    private int countSellableItems(Player player, ShopItem shopItem) {
        int total = 0;
        for (ItemStack stack : player.getInventory().getStorageContents()) {
            if (isSafeSellMatch(shopItem, stack)) {
                total += stack.getAmount();
            }
        }
        return total;
    }

    private boolean isSafeSellMatch(ShopItem shopItem, ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return false;
        }
        if (!shopItem.match(stack)) {
            return false;
        }
        // Prevent players from accidentally selling shulker boxes or containers that still hold items.
        if (stack.hasItemMeta() && stack.getItemMeta() instanceof BlockStateMeta bsm) {
            BlockState state = bsm.getBlockState();
            if (state instanceof Container container) {
                for (ItemStack inside : container.getInventory().getContents()) {
                    if (inside != null && !inside.getType().isAir()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private double roundMoney(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private List<ShopItem> collectPageItems(ShopSection section, int page) {
        List<ShopItem> result = new ArrayList<>();
        String prefix = section.getSection() + ".";
        List<String> locs = section.getItemLocs();
        if (locs != null && !locs.isEmpty()) {
            for (String loc : locs) {
                if (loc == null) {
                    continue;
                }
                if (section.getPageForShopItem(loc) != page) {
                    continue;
                }
                ShopItem item = section.getShopItem(prefix + loc);
                if (item == null) {
                    item = section.getShopItem(loc);
                }
                if (item != null) {
                    result.add(item);
                }
            }
        }
        return result;
    }

    private String resolveSectionName(EconomyShopGUI esg, String input) {
        if (input == null || input.isEmpty()) {
            return null;
        }
        if (esg.getSection(input) != null) {
            return input;
        }
        String lower = input.toLowerCase(Locale.ROOT);
        for (String key : esg.getSections().keySet()) {
            if (key.equalsIgnoreCase(input)) {
                return key;
            }
        }
        for (String key : esg.getSections().keySet()) {
            if (key.toLowerCase(Locale.ROOT).endsWith("/" + lower)) {
                return key;
            }
        }
        return null;
    }

    private void addButton(SimpleForm.Builder form, String text, String texture) {
        if (texture != null && !texture.isEmpty()) {
            form.button(text, FormImage.Type.PATH, texture);
        } else {
            form.button(text);
        }
    }

    private String cleanTexture(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String getSectionButtonLabel(EconomyShopGUI esg, String secName, SectionItem si) {
        ItemStack iconItem = si.getItem();
        if (iconItem != null && iconItem.hasItemMeta()) {
            ItemMeta meta = iconItem.getItemMeta();
            Component comp = meta.displayName();
            if (comp != null) {
                String legacy = LegacyComponentSerializer.legacySection().serialize(comp);
                String cleaned = cleanText(legacy, true);
                if (!cleaned.isEmpty()) {
                    return cleaned;
                }
            }
        }
        String fallback = cleanSectionTitle(esg, secName);
        return fallback.isEmpty() ? titleCase(secName) : fallback;
    }

    private String cleanSectionTitle(EconomyShopGUI esg, String secName) {
        Translatable title = esg.getSectionTitle(secName);
        if (title != null) {
            String legacy = title.getLegacy();
            if (legacy != null && !legacy.isEmpty()) {
                String cleaned = cleanText(legacy, true);
                if (!cleaned.isEmpty()) {
                    return cleaned;
                }
            }
        }
        return titleCase(secName);
    }

    private String cleanItemName(ShopItem item) {
        if (item.hasCustomName()) {
            String dn = item.getDisplayname();
            if (dn != null && !dn.isEmpty()) {
                String cleaned = cleanText(dn, false);
                if (!stripColors(cleaned).isEmpty()) {
                    return cleaned;
                }
            }
        }

        ItemStack give = item.getItemToGive();
        if (give != null) {
            ItemMeta meta = give.getItemMeta();
            if (meta != null && meta.hasDisplayName()) {
                Component comp = meta.displayName();
                if (comp != null) {
                    String legacy = LegacyComponentSerializer.legacySection().serialize(comp);
                    String cleaned = cleanText(legacy, false);
                    if (!stripColors(cleaned).isEmpty()) {
                        return cleaned;
                    }
                }
            }

            if (give.getType() == Material.ENCHANTED_BOOK && meta instanceof EnchantmentStorageMeta em) {
                Map<Enchantment, Integer> stored = em.getStoredEnchants();
                if (!stored.isEmpty()) {
                    List<String> parts = new ArrayList<>();
                    for (Map.Entry<Enchantment, Integer> e : stored.entrySet()) {
                        String enchName = titleCase(e.getKey().getKey().getKey());
                        int lvl = e.getValue();
                        parts.add(lvl > 1 || e.getKey().getMaxLevel() > 1 ? enchName + " " + roman(lvl) : enchName);
                    }
                    return "\u00A7d" + String.join(", ", parts);
                }
            }

            if (meta instanceof PotionMeta pm) {
                PotionType pType = pm.getBasePotionType();
                if (pType != null && pType != PotionType.WATER && pType != PotionType.MUNDANE
                        && pType != PotionType.THICK && pType != PotionType.AWKWARD) {
                    String pName = formatPotionName(pType.name());
                    String suffix = switch (give.getType()) {
                        case SPLASH_POTION -> " Splash";
                        case LINGERING_POTION -> " Lingering";
                        case TIPPED_ARROW -> " Arrow";
                        default -> " Potion";
                    };
                    return "\u00A7b" + pName + suffix;
                }
            }

            if (give.getType() == Material.SPAWNER) {
                if (meta instanceof BlockStateMeta bsm && bsm.getBlockState() instanceof CreatureSpawner cs
                        && cs.getSpawnedType() != null) {
                    return "\u00A7f" + titleCase(cs.getSpawnedType().name()) + " Spawner";
                }
                ItemStack shopDisplay = item.getShopItem();
                if (shopDisplay != null && shopDisplay.hasItemMeta()) {
                    Component sComp = shopDisplay.getItemMeta().displayName();
                    if (sComp != null) {
                        String sClean = stripColors(cleanText(LegacyComponentSerializer.legacySection().serialize(sComp), false));
                        if (!sClean.isEmpty() && !sClean.equalsIgnoreCase("Monster Spawner") && !sClean.equalsIgnoreCase("Spawner")) {
                            return "\u00A7f" + sClean;
                        }
                    }
                }
                String path = item.getItemPath();
                if (path != null && !path.isBlank()) {
                    String key = path.contains(".") ? path.substring(path.lastIndexOf('.') + 1) : path;
                    if (!key.isBlank()) {
                        return "\u00A7f" + titleCase(key);
                    }
                }
                return "\u00A7fSpawner";
            }

            return "\u00A7f" + titleCase(give.getType().name());
        }

        String rawName = item.getName();
        if (rawName != null && !rawName.isEmpty()) {
            String cleaned = cleanText(rawName, false);
            if (!stripColors(cleaned).isEmpty()) {
                return cleaned;
            }
        }
        return "\u00A7fItem";
    }

    private String cleanText(String raw, boolean stripDecorArrows) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }

        String s = raw;
        if (stripDecorArrows) {
            s = DECOR_ARROW_PATTERN.matcher(s).replaceAll("");
        }

        if (MINI_TAG_PATTERN.matcher(s).find() && s.indexOf('\u00A7') == -1) {
            try {
                Component parsed = CrossplayCorePlugin.MM.deserialize(s);
                s = LegacyComponentSerializer.legacySection().serialize(parsed);
            } catch (RuntimeException ignored) {
                // Fall back to regex stripping below.
            }
        }

        Matcher secHex = SEC_HEX_PATTERN.matcher(s);
        StringBuffer sb1 = new StringBuffer();
        while (secHex.find()) {
            String hex = secHex.group().replace("\u00A7x", "").replace("\u00A7", "");
            secHex.appendReplacement(sb1, nearestLegacyCode(hex));
        }
        secHex.appendTail(sb1);
        s = sb1.toString();

        s = replaceHexPattern(s, MINI_HEX_PATTERN);
        s = replaceHexPattern(s, AMP_HEX_PATTERN);

        for (Map.Entry<String, String> e : MINI_TO_LEGACY.entrySet()) {
            s = s.replace(e.getKey(), e.getValue());
        }

        s = s.replaceAll("&([0-9a-fA-Fk-oK-OrR])", "\u00A7$1");
        s = MINI_TAG_PATTERN.matcher(s).replaceAll("");

        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 0x20 && c <= 0x7E) || c == '\u00A7' || c == '\n') {
                out.append(c);
            }
        }
        return out.toString().replaceAll(" {2,}", " ").trim();
    }

    private String replaceHexPattern(String input, Pattern pattern) {
        Matcher m = pattern.matcher(input);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            m.appendReplacement(sb, nearestLegacyCode(m.group(1)));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private String nearestLegacyCode(String hex) {
        try {
            int r = Integer.parseInt(hex.substring(0, 2), 16);
            int g = Integer.parseInt(hex.substring(2, 4), 16);
            int b = Integer.parseInt(hex.substring(4, 6), 16);
            int bestIdx = 15;
            int bestDist = Integer.MAX_VALUE;
            for (int i = 0; i < LEGACY_PALETTE.length; i++) {
                int dr = r - LEGACY_PALETTE[i][0];
                int dg = g - LEGACY_PALETTE[i][1];
                int db = b - LEGACY_PALETTE[i][2];
                int dist = dr * dr + dg * dg + db * db;
                if (dist < bestDist) {
                    bestDist = dist;
                    bestIdx = i;
                }
            }
            return "\u00A7" + LEGACY_CODES[bestIdx];
        } catch (RuntimeException ignored) {
            return "\u00A7f";
        }
    }

    private String stripColors(String s) {
        return s == null ? "" : s.replaceAll("\u00A7[0-9a-fA-Fk-oK-OrR]", "").trim();
    }

    private String formatMoney(double amount) {
        if (Math.abs(amount - Math.rint(amount)) < 0.005) {
            return MONEY_INT_FMT.format(amount);
        }
        return MONEY_DEC_FMT.format(amount);
    }

    private String formatPotionName(String enumName) {
        String name = enumName.toLowerCase(Locale.ROOT);
        String prefix = "";
        if (name.startsWith("long_")) {
            prefix = "Ext. ";
            name = name.substring(5);
        } else if (name.startsWith("strong_")) {
            prefix = "Strong ";
            name = name.substring(7);
        }
        return prefix + titleCase(name);
    }

    private String titleCase(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String[] words = raw.toLowerCase(Locale.ROOT).split("[_\\s]+");
        StringBuilder sb = new StringBuilder();
        for (String w : words) {
            if (w.isEmpty()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return sb.toString();
    }

    private String roman(int n) {
        return switch (n) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            default -> String.valueOf(n);
        };
    }
}
