package com.crossplaysmp.core.bedrock.menu;

import com.crossplaysmp.core.CrossplayCorePlugin;

import com.badbones69.crazyenchantments.paper.CrazyEnchantments;
import com.badbones69.crazyenchantments.paper.api.CrazyManager;
import com.badbones69.crazyenchantments.paper.api.economy.Currency;
import com.badbones69.crazyenchantments.paper.api.economy.CurrencyAPI;
import com.badbones69.crazyenchantments.paper.api.enums.Dust;
import com.badbones69.crazyenchantments.paper.api.enums.Scrolls;
import com.badbones69.crazyenchantments.paper.api.enums.ShopOption;
import com.badbones69.crazyenchantments.paper.api.enums.pdc.DataKeys;
import com.badbones69.crazyenchantments.paper.api.objects.CEBook;
import com.badbones69.crazyenchantments.paper.api.objects.CEnchantment;
import com.badbones69.crazyenchantments.paper.api.objects.Category;
import com.badbones69.crazyenchantments.paper.controllers.settings.EnchantmentBookSettings;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.milkbowl.vault.economy.Economy;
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
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bedrock-native Cumulus forms for CrazyEnchantments (/ce, /crazyenchantments, /enchantments).
 * Java players stay completely untouched on CrazyEnchantments' native chest GUI.
 */
public final class BedrockEnchantsCommand implements CommandExecutor, Listener {
    private static final Set<String> CE_CMDS = Set.of(
            "/ce", "/crazyenchantments", "/enchants", "/enchantments", "/enchanter",
            "/crazyenchantments:ce", "/crazyenchantments:crazyenchantments"
    );
    private static final Pattern CHANCE_PATTERN = Pattern.compile("\"chance\"\\s*:\\s*(\\d+)");

    private final CrossplayCorePlugin plugin;
    private final Economy economy;

    public BedrockEnchantsCommand(CrossplayCorePlugin plugin, Economy economy) {
        this.plugin = plugin;
        this.economy = economy;
    }

    private boolean isBedrockPlayer(Player player) {
        return plugin.getServer().getPluginManager().isPluginEnabled("floodgate")
                && FloodgateApi.getInstance().isFloodgatePlayer(player.getUniqueId());
    }

    private boolean isCeEnabled() {
        return plugin.getServer().getPluginManager().isPluginEnabled("CrazyEnchantments");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!isBedrockPlayer(player) || !isCeEnabled()) {
            return;
        }
        String[] parts = event.getMessage().trim().split("\\s+");
        if (parts.length != 1) {
            return;
        }
        if (CE_CMDS.contains(parts[0].toLowerCase(Locale.ROOT))) {
            event.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    openMainMenu(player);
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
        if (!isBedrockPlayer(player) || !isCeEnabled()) {
            player.chat("/crazyenchantments:ce");
            return true;
        }
        openMainMenu(player);
        return true;
    }

    private void openMainMenu(Player player) {
        if (!isCeEnabled()) {
            return;
        }
        int xpLvl = player.getLevel();
        String bal = BedrockTextUtil.formatNumber(economy.getBalance(player));

        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.title("Enchants"))
                .content("\u00A7eXP Level: \u00A7a" + xpLvl + " \u00A7f| \u00A7eBalance: \u00A7a$" + bal
                        + "\n\u00A7fBuy books, apply enchants, and browse tiers.")
                .button(BedrockTextUtil.btnColor("\u00A75", "Buy Enchant Books", "Spend XP for random books"),
                        FormImage.Type.PATH, "textures/items/book_enchanted")
                .button(BedrockTextUtil.btnColor("\u00A72", "Apply Book or Scroll", "Tap to enchant your gear"),
                        FormImage.Type.PATH, "textures/blocks/anvil_base")
                .button(BedrockTextUtil.btnColor("\u00A76", "Buy Scrolls & Dust", "White, Black & rate dust"),
                        FormImage.Type.PATH, "textures/items/paper")
                .button(BedrockTextUtil.btnColor("\u00A71", "Browse Enchantments", "See all active enchants"),
                        FormImage.Type.PATH, "textures/items/book_writable")
                .button(BedrockTextUtil.btn("Tinkerer & Blacksmith", "Salvage or merge gear"),
                        FormImage.Type.PATH, "textures/items/nether_star")
                .button(BedrockTextUtil.backBtn("Progress"),
                        FormImage.Type.PATH, "textures/items/arrow")
                .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) return;
                    switch (resp.clickedButtonId()) {
                        case 0 -> openBuyBooksMenu(player);
                        case 1 -> openApplyMenu(player);
                        case 2 -> openBuyExtrasMenu(player);
                        case 3 -> openBrowseTypesMenu(player);
                        case 4 -> openStationsMenu(player);
                        case 5 -> player.chat("/progress");
                        default -> { }
                    }
                }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openBuyBooksMenu(Player player) {
        CrazyEnchantments ce = CrazyEnchantments.getPlugin();
        CrazyManager cm = ce.getCrazyManager();
        EnchantmentBookSettings bs = ce.getPlatform().getBookSettings();
        CurrencyAPI api = cm.getCurrencyAPI();

        List<Category> cats = new ArrayList<>();
        for (Category c : bs.getCategories()) {
            if (c != null && c.isInGUI() && !c.getEnabledEnchantments().isEmpty()) {
                cats.add(c);
            }
        }
        cats.sort(Comparator.comparingInt(Category::getRarity));

        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.subTitle("Buy Enchant Books"))
                .content("\u00A7eYour XP: \u00A7a" + player.getLevel() + " Levels\n\u00A7fTap a tier to buy a random book.");

        for (Category cat : cats) {
            String name = BedrockTextUtil.stripColors(cat.getName());
            String cost = formatCost(cat.getCost(), cat.getCurrency());
            String tex = switch (name.toLowerCase(Locale.ROOT)) {
                case "common" -> "textures/items/emerald";
                case "rare" -> "textures/items/diamond";
                case "legendary" -> "textures/items/gold_ingot";
                case "mythical" -> "textures/items/nether_star";
                default -> "textures/items/book_enchanted";
            };
            String accent = switch (name.toLowerCase(Locale.ROOT)) {
                case "common" -> "\u00A72";
                case "rare" -> "\u00A71";
                case "legendary" -> "\u00A74";
                case "mythical" -> "\u00A75";
                default -> "\u00A70";
            };
            form.button(BedrockTextUtil.btnColor(accent,
                    name + " (" + cost + ")",
                    "OK " + cat.getMinSuccessRate() + "-" + cat.getMaxSuccessRate()
                            + "% | Break " + cat.getMinDestroyRate() + "-" + cat.getMaxDestroyRate() + "%"),
                    FormImage.Type.PATH, tex);
        }
        form.button(BedrockTextUtil.backBtn("Enchants"), FormImage.Type.PATH, "textures/items/arrow");

        form.validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;
            int idx = resp.clickedButtonId();
            if (idx == cats.size()) {
                openMainMenu(player);
                return;
            }
            if (idx < 0 || idx >= cats.size()) return;

            Category cat = cats.get(idx);
            if (player.getInventory().firstEmpty() == -1) {
                player.sendMessage("\u00A7cYour inventory is full! Make room first.");
                openBuyBooksMenu(player);
                return;
            }
            if (!api.canBuy(player, cat)) {
                player.sendMessage("\u00A7cYou cannot afford a " + BedrockTextUtil.stripColors(cat.getName())
                        + " book (" + formatCost(cat.getCost(), cat.getCurrency()) + ").");
                openBuyBooksMenu(player);
                return;
            }
            CEBook book = cm.getRandomEnchantmentBook(cat);
            if (book == null) {
                player.sendMessage("\u00A7cNo enchantments are available in that tier.");
                openBuyBooksMenu(player);
                return;
            }
            api.takeCurrency(player, cat);
            player.getInventory().addItem(book.buildBook(player));
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.15f);
            String eName = BedrockTextUtil.stripColors(book.getEnchantment().getCustomName());
            player.sendMessage("\u00A7aPurchased \u00A7d" + eName + " " + toRoman(book.getLevel())
                    + " \u00A7a(" + book.getSuccessRate() + "% OK, " + book.getDestroyRate() + "% break)!");
            openBuyBooksMenu(player);
        }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openBuyExtrasMenu(Player player) {
        CrazyEnchantments ce = CrazyEnchantments.getPlugin();
        CurrencyAPI api = ce.getCrazyManager().getCurrencyAPI();

        record ShopEntry(ShopOption option, String title, String sub, String tex, java.util.function.Supplier<ItemStack> builder) {}
        List<ShopEntry> entries = List.of(
                new ShopEntry(ShopOption.WHITE_SCROLL, "White Scroll", "Protects gear from break", "textures/items/paper",
                        () -> Scrolls.WHITE_SCROLL.getScroll(player)),
                new ShopEntry(ShopOption.BLACK_SCROLL, "Black Scroll", "Removes random CE enchant", "textures/items/dye_powder_black",
                        () -> Scrolls.BLACK_SCROLL.getScroll(player)),
                new ShopEntry(ShopOption.SUCCESS_DUST, "Angel Dust", "+Success rate on books", "textures/items/sugar",
                        () -> Dust.SUCCESS_DUST.getDust(player)),
                new ShopEntry(ShopOption.DESTROY_DUST, "Fixing Dust", "-Break rate on books", "textures/items/redstone_dust",
                        () -> Dust.DESTROY_DUST.getDust(player))
        );

        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.subTitle("Buy Scrolls & Dust"))
                .content("\u00A7eBalance: \u00A7a$" + BedrockTextUtil.formatNumber(economy.getBalance(player)));

        for (ShopEntry e : entries) {
            int price = ce.getPlatform().getOption(e.option.getPath())
                    .map(opt -> opt.cost())
                    .orElse(0);
            String priceText = price > 0 ? "$" + price : "Buy";
            form.button(BedrockTextUtil.btn(e.title + " (" + priceText + ")", e.sub),
                    FormImage.Type.PATH, e.tex);
        }
        form.button(BedrockTextUtil.backBtn("Enchants"), FormImage.Type.PATH, "textures/items/arrow");

        form.validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;
            int idx = resp.clickedButtonId();
            if (idx == entries.size()) {
                openMainMenu(player);
                return;
            }
            if (idx < 0 || idx >= entries.size()) return;

            ShopEntry e = entries.get(idx);
            if (player.getInventory().firstEmpty() == -1) {
                player.sendMessage("\u00A7cYour inventory is full! Make room first.");
                openBuyExtrasMenu(player);
                return;
            }
            if (!api.canBuy(player, e.option)) {
                player.sendMessage("\u00A7cYou cannot afford " + e.title + ".");
                openBuyExtrasMenu(player);
                return;
            }
            api.takeCurrency(player, e.option);
            player.getInventory().addItem(e.builder.get());
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.15f);
            player.sendMessage("\u00A7aPurchased \u00A7e" + e.title + "\u00A7a! Use Apply Book or Scroll to use it.");
            openBuyExtrasMenu(player);
        }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openApplyMenu(Player player) {
        CrazyEnchantments ce = CrazyEnchantments.getPlugin();
        EnchantmentBookSettings bs = ce.getPlatform().getBookSettings();
        PlayerInventory inv = player.getInventory();

        record ActionSlot(int slot, String label, String sub, String tex, Runnable action) {}
        List<ActionSlot> items = new ArrayList<>();

        for (int slot = 0; slot < 36; slot++) {
            ItemStack item = inv.getItem(slot);
            if (item == null || item.getType().isAir()) continue;

            if (bs.isEnchantmentBook(item)) {
                CEBook book = bs.getCEBook(item);
                if (book != null && book.getEnchantment() != null) {
                    String name = BedrockTextUtil.stripColors(book.getEnchantment().getCustomName()) + " " + toRoman(book.getLevel());
                    int fSlot = slot;
                    items.add(new ActionSlot(slot, "Book: " + name,
                            "OK " + book.getSuccessRate() + "% | Break " + book.getDestroyRate() + "%",
                            "textures/items/book_enchanted",
                            () -> openPickGearForBook(player, fSlot)));
                }
                continue;
            }

            Scrolls scroll = Scrolls.getFromPDC(item);
            if (scroll == Scrolls.WHITE_SCROLL) {
                int fSlot = slot;
                items.add(new ActionSlot(slot, "White Scroll",
                        "Protect gear from breaking", "textures/items/paper",
                        () -> openPickGearForWhiteScroll(player, fSlot)));
                continue;
            }
            if (scroll == Scrolls.BLACK_SCROLL) {
                int fSlot = slot;
                items.add(new ActionSlot(slot, "Black Scroll",
                        "Extract a random CE enchant", "textures/items/dye_powder_black",
                        () -> openPickGearForBlackScroll(player, fSlot)));
                continue;
            }

            String dustRaw = readDustPdc(item);
            if (dustRaw != null) {
                int pct = parseDustChance(dustRaw);
                if (dustRaw.contains("Success-Dust") || dustRaw.toLowerCase(Locale.ROOT).contains("success")) {
                    int fSlot = slot;
                    items.add(new ActionSlot(slot, "Angel Dust (+" + pct + "%)",
                            "Raise book success rate", "textures/items/sugar",
                            () -> openPickBookForDust(player, fSlot, true, pct)));
                } else if (dustRaw.contains("Destroy-Dust") || dustRaw.toLowerCase(Locale.ROOT).contains("destroy")) {
                    int fSlot = slot;
                    items.add(new ActionSlot(slot, "Fixing Dust (-" + pct + "%)",
                            "Lower book break rate", "textures/items/redstone_dust",
                            () -> openPickBookForDust(player, fSlot, false, pct)));
                }
            }
        }

        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.subTitle("Apply Book or Scroll"))
                .content(items.isEmpty()
                        ? "\u00A7fYou have no CE books, scrolls, or dust in your inventory.\n\u00A7eBuy some from the main Enchants menu first."
                        : "\u00A7fTap a book, scroll, or dust to choose an item to apply it to.");

        for (ActionSlot a : items) {
            form.button(BedrockTextUtil.btn(a.label, a.sub), FormImage.Type.PATH, a.tex);
        }
        form.button(BedrockTextUtil.backBtn("Enchants"), FormImage.Type.PATH, "textures/items/arrow");

        form.validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;
            int idx = resp.clickedButtonId();
            if (idx == items.size()) {
                openMainMenu(player);
                return;
            }
            if (idx >= 0 && idx < items.size()) {
                items.get(idx).action.run();
            }
        }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openPickGearForBook(Player player, int bookSlot) {
        CrazyEnchantments ce = CrazyEnchantments.getPlugin();
        CrazyManager cm = ce.getCrazyManager();
        EnchantmentBookSettings bs = ce.getPlatform().getBookSettings();
        ItemStack bookItem = player.getInventory().getItem(bookSlot);
        if (bookItem == null || !bs.isEnchantmentBook(bookItem)) {
            openApplyMenu(player);
            return;
        }
        CEBook book = bs.getCEBook(bookItem);
        CEnchantment ench = book.getEnchantment();
        String enchName = BedrockTextUtil.stripColors(ench.getCustomName()) + " " + toRoman(book.getLevel());

        List<Integer> gearSlots = new ArrayList<>();
        PlayerInventory inv = player.getInventory();
        for (int s = 0; s < 36; s++) {
            if (s == bookSlot) continue;
            ItemStack item = inv.getItem(s);
            if (item == null || item.getType().isAir() || bs.isEnchantmentBook(item)) continue;
            if (ench.canEnchantItem(item)) {
                gearSlots.add(s);
            }
        }

        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.subTitle("Apply " + enchName))
                .content(gearSlots.isEmpty()
                        ? "\u00A7fNo compatible gear found in your inventory."
                        : "\u00A7eSuccess: \u00A7a" + book.getSuccessRate() + "% \u00A7f| \u00A7eBreak: \u00A7c" + book.getDestroyRate()
                        + "%\n\u00A7fTap the item to enchant:");

        for (int s : gearSlots) {
            ItemStack g = inv.getItem(s);
            boolean prot = Scrolls.hasWhiteScrollProtection(g);
            int curLvl = bs.getLevel(g, ench);
            String sub = prot ? "Protected" : "Unprotected";
            if (curLvl > 0) sub += " | Has Lv. " + curLvl;
            form.button(BedrockTextUtil.btn(itemLabel(g), sub), FormImage.Type.PATH, iconForMaterial(g.getType()));
        }
        form.button(BedrockTextUtil.backBtn(null), FormImage.Type.PATH, "textures/items/arrow");

        form.validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;
            int idx = resp.clickedButtonId();
            if (idx == gearSlots.size()) {
                openApplyMenu(player);
                return;
            }
            if (idx < 0 || idx >= gearSlots.size()) return;

            int targetSlot = gearSlots.get(idx);
            ItemStack liveBook = inv.getItem(bookSlot);
            ItemStack gear = inv.getItem(targetSlot);
            if (liveBook == null || !bs.isEnchantmentBook(liveBook) || gear == null || gear.getType().isAir()) {
                openApplyMenu(player);
                return;
            }
            CEBook live = bs.getCEBook(liveBook);
            CEnchantment liveEnch = live.getEnchantment();
            int curLvl = bs.getLevel(gear, liveEnch);

            if (curLvl == 0 && !cm.canAddEnchantment(player, gear)) {
                player.sendMessage("\u00A7cThis item already reached its custom enchantment limit!");
                openMainMenu(player);
                return;
            }
            if (curLvl >= live.getLevel()) {
                player.sendMessage("\u00A7cThis item already has " + BedrockTextUtil.stripColors(liveEnch.getCustomName())
                        + " at that level or higher.");
                openPickGearForBook(player, bookSlot);
                return;
            }
            for (CEnchantment existing : bs.getEnchantmentsOnItem(gear)) {
                if (existing.conflictsWith(liveEnch) || liveEnch.conflictsWith(existing)) {
                    player.sendMessage("\u00A7cConflicts with " + BedrockTextUtil.stripColors(existing.getCustomName()) + " on that item!");
                    openPickGearForBook(player, bookSlot);
                    return;
                }
            }

            consumeOne(inv, bookSlot, liveBook);
            if (live.roleSuccess()) {
                bs.addEnchantment(gear, liveEnch, live.getLevel());
                inv.setItem(targetSlot, gear);
                player.playSound(player.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1f, 1.15f);
                player.sendMessage("\u00A7aSuccess! Added \u00A7d" + BedrockTextUtil.stripColors(liveEnch.getCustomName())
                        + " " + toRoman(live.getLevel()) + " \u00A7ato your " + itemLabel(gear) + "!");
            } else if (live.roleDestroy()) {
                if (Scrolls.hasWhiteScrollProtection(gear)) {
                    ItemStack cleaned = Scrolls.removeWhiteScrollProtection(gear);
                    inv.setItem(targetSlot, cleaned);
                    player.playSound(player.getLocation(), Sound.ITEM_SHIELD_BREAK, 1f, 1f);
                    player.sendMessage("\u00A7eBook failed, but your White Scroll saved your " + itemLabel(gear) + "!");
                } else {
                    inv.setItem(targetSlot, null);
                    player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 1f, 0.9f);
                    player.sendMessage("\u00A7cThe enchantment failed and destroyed your " + itemLabel(gear) + "!");
                }
            } else {
                player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.7f, 0.8f);
                player.sendMessage("\u00A7eThe enchantment failed, but your item is safe.");
            }
            openMainMenu(player);
        }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openPickGearForWhiteScroll(Player player, int scrollSlot) {
        PlayerInventory inv = player.getInventory();
        List<Integer> slots = new ArrayList<>();
        for (int s = 0; s < 36; s++) {
            if (s == scrollSlot) continue;
            ItemStack item = inv.getItem(s);
            if (item == null || item.getType().isAir()) continue;
            if (item.getType().getMaxDurability() > 0 && !Scrolls.hasWhiteScrollProtection(item)) {
                slots.add(s);
            }
        }

        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.subTitle("Apply White Scroll"))
                .content(slots.isEmpty() ? "\u00A7fNo unprotected gear found." : "\u00A7fTap an item to protect it:");

        for (int s : slots) {
            ItemStack g = inv.getItem(s);
            form.button(BedrockTextUtil.btn(itemLabel(g), "Add break protection"), FormImage.Type.PATH, iconForMaterial(g.getType()));
        }
        form.button(BedrockTextUtil.backBtn(null), FormImage.Type.PATH, "textures/items/arrow");

        form.validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;
            int idx = resp.clickedButtonId();
            if (idx == slots.size()) {
                openApplyMenu(player);
                return;
            }
            if (idx < 0 || idx >= slots.size()) return;
            int targetSlot = slots.get(idx);
            ItemStack sc = inv.getItem(scrollSlot);
            ItemStack gear = inv.getItem(targetSlot);
            if (sc == null || Scrolls.getFromPDC(sc) != Scrolls.WHITE_SCROLL || gear == null) {
                openApplyMenu(player);
                return;
            }
            consumeOne(inv, scrollSlot, sc);
            inv.setItem(targetSlot, Scrolls.addWhiteScrollProtection(gear));
            player.playSound(player.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1f, 1.3f);
            player.sendMessage("\u00A7aYour " + itemLabel(gear) + " is now protected by a White Scroll!");
            openMainMenu(player);
        }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openPickGearForBlackScroll(Player player, int scrollSlot) {
        CrazyEnchantments ce = CrazyEnchantments.getPlugin();
        EnchantmentBookSettings bs = ce.getPlatform().getBookSettings();
        PlayerInventory inv = player.getInventory();
        List<Integer> slots = new ArrayList<>();
        for (int s = 0; s < 36; s++) {
            if (s == scrollSlot) continue;
            ItemStack item = inv.getItem(s);
            if (item == null || item.getType().isAir() || bs.isEnchantmentBook(item)) continue;
            if (!bs.getEnchantmentsOnItem(item).isEmpty()) {
                slots.add(s);
            }
        }

        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.subTitle("Apply Black Scroll"))
                .content(slots.isEmpty()
                        ? "\u00A7fNo items with custom enchants found."
                        : "\u00A7fExtracts 1 random custom enchant into a book:");

        for (int s : slots) {
            ItemStack g = inv.getItem(s);
            int count = bs.getEnchantmentsOnItem(g).size();
            form.button(BedrockTextUtil.btn(itemLabel(g), count + " custom enchant(s)"),
                    FormImage.Type.PATH, iconForMaterial(g.getType()));
        }
        form.button(BedrockTextUtil.backBtn(null), FormImage.Type.PATH, "textures/items/arrow");

        form.validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;
            int idx = resp.clickedButtonId();
            if (idx == slots.size()) {
                openApplyMenu(player);
                return;
            }
            if (idx < 0 || idx >= slots.size()) return;
            if (inv.firstEmpty() == -1) {
                player.sendMessage("\u00A7cMake 1 free inventory slot for the extracted book.");
                return;
            }
            int targetSlot = slots.get(idx);
            ItemStack sc = inv.getItem(scrollSlot);
            ItemStack gear = inv.getItem(targetSlot);
            if (sc == null || Scrolls.getFromPDC(sc) != Scrolls.BLACK_SCROLL || gear == null) {
                openApplyMenu(player);
                return;
            }
            List<CEnchantment> onItem = new ArrayList<>(bs.getEnchantmentsOnItem(gear));
            if (onItem.isEmpty()) {
                openApplyMenu(player);
                return;
            }
            CEnchantment picked = onItem.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(onItem.size()));
            int lvl = bs.getLevel(gear, picked);
            int ok = 35 + java.util.concurrent.ThreadLocalRandom.current().nextInt(41);
            int brk = 5 + java.util.concurrent.ThreadLocalRandom.current().nextInt(21);
            consumeOne(inv, scrollSlot, sc);
            inv.setItem(targetSlot, bs.removeEnchantment(gear, picked));
            inv.addItem(new CEBook(picked, lvl, 1, ok, brk).buildBook(player));
            player.playSound(player.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 1f, 1.0f);
            player.sendMessage("\u00A7aExtracted \u00A7d" + BedrockTextUtil.stripColors(picked.getCustomName()) + " " + toRoman(lvl) + "\u00A7a!");
            openMainMenu(player);
        }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openPickBookForDust(Player player, int dustSlot, boolean isSuccessDust, int pct) {
        CrazyEnchantments ce = CrazyEnchantments.getPlugin();
        EnchantmentBookSettings bs = ce.getPlatform().getBookSettings();
        PlayerInventory inv = player.getInventory();
        List<Integer> bookSlots = new ArrayList<>();
        for (int s = 0; s < 36; s++) {
            ItemStack item = inv.getItem(s);
            if (item != null && bs.isEnchantmentBook(item)) {
                bookSlots.add(s);
            }
        }

        String title = isSuccessDust ? "Apply Angel Dust (+" + pct + "%)" : "Apply Fixing Dust (-" + pct + "%)";
        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.subTitle(title))
                .content(bookSlots.isEmpty() ? "\u00A7fNo CE books in your inventory." : "\u00A7fTap a book to upgrade its rates:");

        for (int s : bookSlots) {
            CEBook b = bs.getCEBook(inv.getItem(s));
            String name = BedrockTextUtil.stripColors(b.getEnchantment().getCustomName()) + " " + toRoman(b.getLevel());
            form.button(BedrockTextUtil.btn(name, "OK " + b.getSuccessRate() + "% | Break " + b.getDestroyRate() + "%"),
                    FormImage.Type.PATH, "textures/items/book_enchanted");
        }
        form.button(BedrockTextUtil.backBtn(null), FormImage.Type.PATH, "textures/items/arrow");

        form.validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;
            int idx = resp.clickedButtonId();
            if (idx == bookSlots.size()) {
                openApplyMenu(player);
                return;
            }
            if (idx < 0 || idx >= bookSlots.size()) return;
            int targetSlot = bookSlots.get(idx);
            ItemStack dustItem = inv.getItem(dustSlot);
            ItemStack bItem = inv.getItem(targetSlot);
            if (dustItem == null || bItem == null || !bs.isEnchantmentBook(bItem)) {
                openApplyMenu(player);
                return;
            }
            CEBook b = bs.getCEBook(bItem);
            int newOk = isSuccessDust ? Math.min(100, b.getSuccessRate() + pct) : b.getSuccessRate();
            int newBrk = isSuccessDust ? b.getDestroyRate() : Math.max(0, b.getDestroyRate() - pct);
            if (isSuccessDust && newOk == b.getSuccessRate()) {
                player.sendMessage("\u00A7eThat book is already at 100% success rate.");
                return;
            }
            if (!isSuccessDust && newBrk == b.getDestroyRate()) {
                player.sendMessage("\u00A7eThat book is already at 0% break rate.");
                return;
            }
            consumeOne(inv, dustSlot, dustItem);
            ItemStack updated = new CEBook(b.getEnchantment(), b.getLevel(), b.getAmount(), newOk, newBrk).buildBook(player);
            inv.setItem(targetSlot, updated);
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.3f);
            player.sendMessage("\u00A7aUpdated book rates: " + newOk + "% OK | " + newBrk + "% Break");
            openMainMenu(player);
        }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openBrowseTypesMenu(Player player) {
        CrazyEnchantments ce = CrazyEnchantments.getPlugin();
        EnchantmentBookSettings bs = ce.getPlatform().getBookSettings();

        Map<String, List<CEnchantment>> byType = new LinkedHashMap<>();
        for (CEnchantment e : bs.getRegisteredEnchantments()) {
            if (e == null || !e.isActivated() || e.getEnchantmentType() == null) continue;
            String typeName = BedrockTextUtil.stripColors(e.getEnchantmentType().getName());
            byType.computeIfAbsent(typeName, k -> new ArrayList<>()).add(e);
        }

        List<Map.Entry<String, List<CEnchantment>>> groups = new ArrayList<>(byType.entrySet());
        groups.sort(Map.Entry.comparingByKey());

        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.subTitle("Browse Enchantments"))
                .content("\u00A7fPick a gear type to see its custom enchants.");

        for (Map.Entry<String, List<CEnchantment>> g : groups) {
            form.button(BedrockTextUtil.btnColor("\u00A75", g.getKey(), g.getValue().size() + " enchant(s)"),
                    FormImage.Type.PATH, iconForType(g.getKey()));
        }
        form.button(BedrockTextUtil.backBtn("Enchants"), FormImage.Type.PATH, "textures/items/arrow");

        form.validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;
            int idx = resp.clickedButtonId();
            if (idx == groups.size()) {
                openMainMenu(player);
                return;
            }
            if (idx >= 0 && idx < groups.size()) {
                openBrowseList(player, groups.get(idx).getKey(), groups.get(idx).getValue());
            }
        }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openBrowseList(Player player, String typeName, List<CEnchantment> enchants) {
        enchants.sort(Comparator.comparing(e -> BedrockTextUtil.stripColors(e.getCustomName())));
        List<String> blocks = new ArrayList<>();
        for (CEnchantment e : enchants) {
            String name = BedrockTextUtil.stripColors(e.getCustomName());
            StringBuilder tiers = new StringBuilder();
            for (Category c : e.getCategories()) {
                String tierName = BedrockTextUtil.stripColors(c.getName());
                if (tierName.isEmpty()) continue;
                if (!tiers.isEmpty()) tiers.append(", ");
                tiers.append(tierName);
            }

            // Join all description lines before the metadata section so sentences aren't cut off.
            List<String> descParts = new ArrayList<>();
            if (e.getInfoDescription() != null) {
                for (String rawLine : e.getInfoDescription()) {
                    String clean = BedrockTextUtil.stripColors(rawLine);
                    if (clean.isEmpty()) {
                        if (!descParts.isEmpty()) break;
                        continue;
                    }
                    if (clean.startsWith("Found in:") || clean.startsWith("Enchantable Items:") || clean.startsWith("- ")) {
                        break;
                    }
                    descParts.add(clean);
                }
            }

            StringBuilder entry = new StringBuilder();
            entry.append("\u00A7e").append(name).append(" \u00A7f(Max ").append(toRoman(e.getMaxLevel())).append(")");
            if (!descParts.isEmpty()) {
                entry.append("\n\u00A7f ").append(String.join(" ", descParts));
            }
            if (!tiers.isEmpty()) {
                entry.append("\n\u00A7b Tiers: \u00A7f").append(tiers);
            }
            blocks.add(entry.toString());
        }

        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.subTitle(typeName + " Enchants"))
                .content(String.join("\n\n", blocks))
                .button(BedrockTextUtil.backBtn("Types"), FormImage.Type.PATH, "textures/items/arrow")
                .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) openBrowseTypesMenu(player);
                }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openStationsMenu(Player player) {
        SimpleForm.Builder form = SimpleForm.builder()
                .title(BedrockTextUtil.subTitle("Tinkerer & Blacksmith"))
                .content("\u00A7fThese stations use a chest GUI.\n\u00A7ePick one to open:")
                .button(BedrockTextUtil.btnColor("\u00A75", "Tinkerer", "Salvage gear & books for XP"),
                        FormImage.Type.PATH, "textures/items/nether_star")
                .button(BedrockTextUtil.btnColor("\u00A76", "Blacksmith", "Merge matching books or gear"),
                        FormImage.Type.PATH, "textures/blocks/anvil_base")
                .button(BedrockTextUtil.backBtn("Enchants"),
                        FormImage.Type.PATH, "textures/items/arrow")
                .validResultHandler(resp -> Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (!player.isOnline()) return;
                    switch (resp.clickedButtonId()) {
                        case 0 -> Bukkit.dispatchCommand(player, "tinkerer");
                        case 1 -> Bukkit.dispatchCommand(player, "blacksmith");
                        case 2 -> openMainMenu(player);
                        default -> { }
                    }
                }, 2L));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private String readDustPdc(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        var pdc = item.getItemMeta().getPersistentDataContainer();
        if (!pdc.has(DataKeys.dust.getNamespacedKey(), PersistentDataType.STRING)) return null;
        return pdc.get(DataKeys.dust.getNamespacedKey(), PersistentDataType.STRING);
    }

    private int parseDustChance(String raw) {
        Matcher m = CHANCE_PATTERN.matcher(raw);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1));
            } catch (NumberFormatException ignored) { }
        }
        return 10;
    }

    private void consumeOne(PlayerInventory inv, int slot, ItemStack stack) {
        if (stack.getAmount() <= 1) {
            inv.setItem(slot, null);
        } else {
            stack.setAmount(stack.getAmount() - 1);
            inv.setItem(slot, stack);
        }
    }

    private String formatCost(int cost, Currency currency) {
        if (currency == Currency.XP_LEVEL) return cost + " XP Lv";
        if (currency == Currency.XP_TOTAL) return cost + " XP";
        return "$" + cost;
    }

    private String itemLabel(ItemStack item) {
        if (item.hasItemMeta() && item.getItemMeta().hasDisplayName()) {
            Component c = item.getItemMeta().displayName();
            if (c != null) {
                String plain = PlainTextComponentSerializer.plainText().serialize(c);
                if (!plain.isBlank()) return BedrockTextUtil.stripColors(plain);
            }
        }
        return BedrockTextUtil.titleCase(item.getType().name());
    }

    private String iconForType(String typeName) {
        return switch (typeName.toLowerCase(Locale.ROOT)) {
            case "sword" -> "textures/items/diamond_sword";
            case "axe" -> "textures/items/diamond_axe";
            case "bow" -> "textures/items/bow_standby";
            case "pickaxe" -> "textures/items/diamond_pickaxe";
            case "tool" -> "textures/items/diamond_shovel";
            case "hoe" -> "textures/items/diamond_hoe";
            case "armor" -> "textures/items/diamond_chestplate";
            case "helmet" -> "textures/items/diamond_helmet";
            case "boots" -> "textures/items/diamond_boots";
            default -> "textures/items/book_enchanted";
        };
    }

    private String iconForMaterial(Material mat) {
        String n = mat.name();
        if (n.endsWith("_SWORD")) return "textures/items/diamond_sword";
        if (n.endsWith("_AXE")) return "textures/items/diamond_axe";
        if (n.endsWith("_PICKAXE")) return "textures/items/diamond_pickaxe";
        if (n.endsWith("_SHOVEL")) return "textures/items/diamond_shovel";
        if (n.endsWith("_HOE")) return "textures/items/diamond_hoe";
        if (n.endsWith("_HELMET")) return "textures/items/diamond_helmet";
        if (n.endsWith("_CHESTPLATE")) return "textures/items/diamond_chestplate";
        if (n.endsWith("_LEGGINGS")) return "textures/items/diamond_leggings";
        if (n.endsWith("_BOOTS")) return "textures/items/diamond_boots";
        if (n.equals("BOW") || n.equals("CROSSBOW")) return "textures/items/bow_standby";
        return "textures/items/book_normal";
    }

    private String toRoman(int n) {
        return switch (n) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            case 6 -> "VI";
            case 7 -> "VII";
            case 8 -> "VIII";
            case 9 -> "IX";
            case 10 -> "X";
            default -> String.valueOf(n);
        };
    }
}
