package com.crossplaysmp.ux;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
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
import org.bukkit.inventory.meta.BookMeta;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Builds a crisp, native Paper Adventure written-book handbook with explicit per-page
 * Components, a clean clickable Table of Contents (no page numbers shown), and tasteful
 * color highlights on parchment-readable ink colors.
 * Accessible via /handbook and intercepts /kit guide.
 */
public final class GuideBookCommand implements CommandExecutor, Listener {
    private static final long COOLDOWN_MS = 30_000L;
    private final Map<UUID, Long> lastClaimMs = new ConcurrentHashMap<>();

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }
        giveBook(player);
        return true;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        String raw = event.getMessage().trim().toLowerCase(Locale.ROOT);
        if (raw.equals("/kit guide") || raw.equals("/essentials:kit guide")) {
            event.setCancelled(true);
            giveBook(event.getPlayer());
        }
    }

    private void giveBook(Player player) {
        long now = System.currentTimeMillis();
        Long prev = lastClaimMs.get(player.getUniqueId());
        if (prev != null && (now - prev) < COOLDOWN_MS && !player.hasPermission("crossplayux.handbook.bypass")) {
            long secs = ((COOLDOWN_MS - (now - prev)) + 999L) / 1000L;
            player.sendMessage("\u00A7ePlease wait \u00A7f" + secs + "s\u00A7e before claiming another handbook.");
            return;
        }
        lastClaimMs.put(player.getUniqueId(), now);

        ItemStack book = createHandbook();
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(book);
        if (!overflow.isEmpty()) {
            player.getWorld().dropItemNaturally(player.getLocation(), book);
            player.sendMessage("\u00A7aCrossplay SMP Guide \u00A77dropped at your feet (inventory full).");
        } else {
            player.sendMessage("\u00A7aYou received the \u00A7bCrossplay SMP Guide\u00A7a!");
        }
        player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1.1f);
    }

    private static Component heading(String title, NamedTextColor color) {
        return Component.text(title + "\n", color, TextDecoration.BOLD)
                .append(Component.text("----------------\n", NamedTextColor.DARK_GRAY));
    }

    private static Component tocEntry(String label, int page, NamedTextColor color) {
        return Component.text("\u25B8 ", NamedTextColor.DARK_GRAY)
                .append(Component.text(label, color))
                .clickEvent(ClickEvent.changePage(page))
                .hoverEvent(HoverEvent.showText(Component.text("Click to open chapter", NamedTextColor.GRAY)))
                .append(Component.text("\n"));
    }

    private static Component page(Component... parts) {
        Component out = Component.empty();
        for (Component c : parts) {
            out = out.append(c);
        }
        return out;
    }

    private static Component t(String s) {
        return Component.text(s, NamedTextColor.BLACK);
    }

    private static Component cmd(String s) {
        return Component.text(s, NamedTextColor.DARK_GREEN);
    }

    private static Component note(String s) {
        return Component.text(s, NamedTextColor.DARK_GRAY);
    }

    private static Component em(String s, NamedTextColor color) {
        return Component.text(s, color, TextDecoration.BOLD);
    }

    private static Component hi(String s, NamedTextColor color) {
        return Component.text(s, color);
    }

    public static ItemStack createHandbook() {
        ItemStack book = new ItemStack(Material.WRITTEN_BOOK);
        BookMeta meta = (BookMeta) book.getItemMeta();
        if (meta == null) {
            return book;
        }

        meta.setTitle("Crossplay SMP Guide");
        meta.setAuthor("Crossplay SMP");
        meta.setGeneration(BookMeta.Generation.ORIGINAL);
        meta.lore(List.of(
                CrossplayUxPlugin.MM.deserialize("<gray>Server Handbook</gray>").decoration(TextDecoration.ITALIC, false),
                CrossplayUxPlugin.MM.deserialize("<gray>Open /menu or /tutorials anytime</gray>").decoration(TextDecoration.ITALIC, false)
        ));

        meta.addPages(
                // Page 1: Cover
                page(
                        Component.text("\n"),
                        Component.text("  Crossplay SMP\n", NamedTextColor.DARK_AQUA, TextDecoration.BOLD),
                        Component.text("  Server Handbook\n", NamedTextColor.DARK_GRAY),
                        Component.text("----------------\n\n", NamedTextColor.DARK_GRAY),
                        t("Welcome! This book\nwalks you through\nevery feature on\nthe server.\n\n"),
                        t("Run "), cmd("/menu"), t(" for the\nclickable hub or\n"), cmd("/tutorials"), t(" anytime.\n\n"),
                        note("Turn to Contents ->")
                ),

                // Page 2: Clickable Table of Contents (no page numbers shown)
                page(
                        heading("Contents", NamedTextColor.DARK_BLUE),
                        tocEntry("Start & Rules", 3, NamedTextColor.DARK_BLUE),
                        tocEntry("Market & Shops", 5, NamedTextColor.DARK_GREEN),
                        tocEntry("Travel & Map", 9, NamedTextColor.DARK_AQUA),
                        tocEntry("Claims & Locks", 14, NamedTextColor.GOLD),
                        tocEntry("Progress & RPG", 17, NamedTextColor.DARK_PURPLE),
                        tocEntry("Tools & Extras", 23, NamedTextColor.GOLD),
                        tocEntry("[VIP] Rank", 26, NamedTextColor.DARK_GREEN),
                        tocEntry("Bedrock & Link", 28, NamedTextColor.BLUE),
                        t("\n"),
                        note("Click any chapter\nto jump straight\nthere!")
                ),

                // Page 3: Getting Started
                page(
                        heading("Getting Started", NamedTextColor.DARK_BLUE),
                        t("Open the "), hi("hub menu", NamedTextColor.DARK_AQUA), t("\nanytime with:\n"),
                        cmd("/menu"), t(" (/hub)\n\n"),
                        t("Toggle your live\n"), hi("sidebar HUD", NamedTextColor.DARK_AQUA), t(":\n"),
                        cmd("/sidebar"), t(" (/sb)\n\n"),
                        t("Optional hotbar\n"), hi("Menu Star", NamedTextColor.GOLD), t(" (OFF by\ndefault):\n"),
                        cmd("/menuitem")
                ),

                // Page 4: Server Rules
                page(
                        heading("Server Rules", NamedTextColor.DARK_RED),
                        em("1. ", NamedTextColor.GOLD), t("Be respectful.\n"),
                        em("2. ", NamedTextColor.GOLD), t("No "), hi("griefing", NamedTextColor.DARK_RED), t(",\n   stealing, or\n   raiding claims.\n"),
                        em("3. ", NamedTextColor.GOLD), t("No "), hi("cheating", NamedTextColor.DARK_RED), t(",\n   x-ray, duping,\n   or exploits.\n"),
                        em("4. ", NamedTextColor.GOLD), t("Mutual PvP only.\n"),
                        em("5. ", NamedTextColor.GOLD), t("Lag-free farms.\n"),
                        em("6. ", NamedTextColor.GOLD), t("Guard "), cmd("/login"), t(".")
                ),

                // Page 5: Market - Server Shop
                page(
                        heading("Server Shop", NamedTextColor.DARK_GREEN),
                        t("Buy and sell items\ndirectly with the\nserver by category.\n\n"),
                        cmd("/shop\n"),
                        t("Select any item to\nbuy or sell using\nthe options shown\nin its tooltip.\n\n"),
                        hi("Tip: ", NamedTextColor.GOLD), t("Use "), cmd("/sellgui"), t("\nto sell extra loot\nfast & safely.")
                ),

                // Page 6: Market - Selling
                page(
                        heading("Selling Items", NamedTextColor.DARK_GREEN),
                        t("Safest way to sell:\n"),
                        cmd("/sellgui\n"),
                        t("Drop items in and\nclose to sell at\nshop prices. Any\n"), hi("unsellable", NamedTextColor.DARK_AQUA), t(" items\nreturn safely.\n\n"),
                        t("Quick sell:\n"),
                        cmd("/sell hand\n"),
                        cmd("/sellall "), hi("(careful!)", NamedTextColor.DARK_RED)
                ),

                // Page 7: Market - Auctions & Trade
                page(
                        heading("Auctions & Trade", NamedTextColor.DARK_GREEN),
                        t("Player marketplace:\n"),
                        cmd("/ah\n"),
                        cmd("/ah sell <price>\n"),
                        t("List held item.\n"),
                        note("(VIP: 10 slots &\n2% lower tax.)\n\n"),
                        t("Safe "), hi("player trade", NamedTextColor.DARK_AQUA), t(":\n"),
                        cmd("/trade <player>\n"),
                        note("Or sneak + interact\nwith a nearby player!")
                ),

                // Page 8: Market - Chest Shops
                page(
                        heading("Chest Shops", NamedTextColor.DARK_GREEN),
                        t("Sell items from a\nchest even while\nyou are "), hi("offline", NamedTextColor.DARK_AQUA), t("!\n\n"),
                        em("1. ", NamedTextColor.GOLD), t("Hold an item\n"),
                        em("2. ", NamedTextColor.GOLD), t("Sneak + hit a\n   chest\n"),
                        em("3. ", NamedTextColor.GOLD), t("Type a price\n\n"),
                        cmd("/qs "), t("manage shops\n"),
                        cmd("/balance  /pay\n"),
                        cmd("/baltop")
                ),

                // Page 9: Travel - Homes
                page(
                        heading("Homes", NamedTextColor.DARK_AQUA),
                        t("Save personal home\nlocations and warp\nback anytime.\n\n"),
                        t("Default: "), em("8 homes\n", NamedTextColor.DARK_BLUE),
                        t("[VIP]:   "), em("15 homes\n", NamedTextColor.DARK_GREEN),
                        t("Cost: "), hi("$100 / TP\n", NamedTextColor.GOLD),
                        note("(Free for [VIP])\n\n"),
                        cmd("/sethome <name>\n"),
                        cmd("/home "), note("(GUI menu)")
                ),

                // Page 10: Travel - Basics
                page(
                        heading("Basic Travel", NamedTextColor.DARK_AQUA),
                        t("Quick ways to move\naround the world:\n\n"),
                        cmd("/spawn\n"),
                        t("World spawn "), hi("(free)", NamedTextColor.DARK_GREEN), t(".\n\n"),
                        cmd("/tpa <player>\n"),
                        t("Request to warp\nto a friend.\n\n"),
                        cmd("/back\n"),
                        t("Previous location.")
                ),

                // Page 11: Travel - 3D Waypoints
                page(
                        heading("Waypoints & GPS", NamedTextColor.DARK_AQUA),
                        t("Save favorite spots\nand follow a live\n"), hi("3D GPS arrow", NamedTextColor.DARK_AQUA), t("!\n\n"),
                        cmd("/wp gui\n"),
                        t("Manage waypoints\nand pick from "), hi("15\narrow designs", NamedTextColor.DARK_PURPLE), t(".\n\n"),
                        cmd("/wp set <name>\n"),
                        cmd("/wp designs")
                ),

                // Page 12: Travel - Waypoint TP & Pins
                page(
                        heading("Waypoint TP", NamedTextColor.DARK_AQUA),
                        t("Fast-travel to your\nwaypoints or shared\n"), hi("public map pins", NamedTextColor.GOLD), t("!\n\n"),
                        cmd("/wtp [name]\n"),
                        t("Cost: "), em("$200\n", NamedTextColor.GOLD),
                        t("[VIP]: "), em("FREE\n", NamedTextColor.DARK_GREEN),
                        note("5s warmup, 30s CD\n\n"),
                        t("Public pins:\n"),
                        cmd("/pin  /unpin")
                ),

                // Page 13: Travel - Coords & Web Map
                page(
                        heading("Coords & 2D Map", NamedTextColor.DARK_AQUA),
                        t("Temp GPS arrow:\n"),
                        cmd("/nav <pin|x z>\n\n"),
                        t("Live 2D Web Map:\n"),
                        cmd("/map\n"),
                        Component.text("csmp.shares.\nzrok.io\n", NamedTextColor.BLUE)
                                .clickEvent(ClickEvent.openUrl("https://csmp.shares.zrok.io"))
                                .hoverEvent(HoverEvent.showText(Component.text("Open 2D Map in browser", NamedTextColor.AQUA))),
                        cmd("/map link "), note("(you)\n"),
                        cmd("/map hide / show")
                ),

                // Page 14: Claims - Intro
                page(
                        heading("Land Claims", NamedTextColor.GOLD),
                        t("Protect builds and\nchests from grief,\ntheft, or raiders!\n\n"),
                        t("Hold a "), hi("Golden\nShovel", NamedTextColor.GOLD), t(" and use it\non two opposite\ncorners of land.\n\n"),
                        t("Start: "), em("150 blocks\n", NamedTextColor.DARK_BLUE),
                        t("Earn:  "), em("+120 / hr", NamedTextColor.DARK_GREEN)
                ),

                // Page 15: Claims - Controls
                page(
                        heading("Claim Controls", NamedTextColor.GOLD),
                        cmd("/claims\n"),
                        t("Open claims menu\nto resize, toggle\nborders & inspect.\n\n"),
                        cmd("/buyclaimblocks\n"),
                        note("$5 per block\n\n"),
                        cmd("/trust <name>\n"),
                        cmd("/untrust <name>\n"),
                        cmd("/claimslist\n"),
                        cmd("/abandonclaim")
                ),

                // Page 16: Claims - Container Locks
                page(
                        heading("Chest Locks", NamedTextColor.GOLD),
                        t("Lock individual\nchests, barrels,\nhoppers, or doors\neven outside claims!\n\n"),
                        cmd("/lock\n"),
                        t("Then interact with\nthe block to\nsecure it.\n\n"),
                        cmd("/unlock\n"),
                        t("Remove a lock.")
                ),

                // Page 17: Progress - Skills
                page(
                        heading("RPG Skills", NamedTextColor.DARK_PURPLE),
                        t("Level "), hi("Mining, Farm,\nCombat, Fishing,\nAgility", NamedTextColor.DARK_AQUA), t(" & more just\nby playing survival!\n\n"),
                        t("Earn permanent\n"), hi("health, strength,\nluck", NamedTextColor.DARK_GREEN), t(" & passive\nabilities.\n\n"),
                        cmd("/skills  /stats")
                ),

                // Page 18: Progress - Daily Quests
                page(
                        heading("Daily Quests", NamedTextColor.DARK_PURPLE),
                        t("9 fresh tasks every\nday across "), hi("Easy,\nMedium & Hard", NamedTextColor.GOLD), t(" tiers\nfor cash & bonuses!\n\n"),
                        em("3 rerolls ", NamedTextColor.DARK_GREEN), t("per day\n"),
                        note("(resets midnight)\n\n"),
                        cmd("/dq\n"),
                        t("Use "), cmd("/dq reroll"), t("\nto swap any quest\nfrom the menu!")
                ),

                // Page 19: Progress - Custom Enchants
                page(
                        heading("Custom Enchants", NamedTextColor.DARK_PURPLE),
                        em("80+ ", NamedTextColor.DARK_PURPLE), t("custom book\nenchantments for\ntools, armor, bows\nand weapons!\n\n"),
                        hi("Common", NamedTextColor.DARK_GREEN), t(", "), hi("Rare", NamedTextColor.BLUE), t(",\n"),
                        hi("Legendary", NamedTextColor.DARK_RED), t(", and\n"), hi("Mythical", NamedTextColor.DARK_PURPLE), t(" tiers.\n\n"),
                        cmd("/ce "), note("(/enchants)\n"),
                        t("Browse & buy books.")
                ),

                // Page 20: Progress - Enchant Tools (color-emphasized!)
                page(
                        heading("Enchant Tools", NamedTextColor.DARK_PURPLE),
                        t("Books show "), hi("Success", NamedTextColor.DARK_GREEN), t("\n& "), hi("Destroy", NamedTextColor.DARK_RED), t(" odds.\n\n"),
                        hi("Angel Dust", NamedTextColor.DARK_GREEN), t(": +odds\n"),
                        hi("Fixing Dust", NamedTextColor.GOLD), t(": -risk\n"),
                        hi("White Scroll", NamedTextColor.DARK_AQUA), t(": safe\n"),
                        hi("Black Scroll", NamedTextColor.DARK_PURPLE), t(": pull\n\n"),
                        cmd("/tinker\n"),
                        note("Salvage for XP\n"),
                        cmd("/blacksmith\n"),
                        note("Merge books/gear")
                ),

                // Page 21: Progress - Custom Fishing
                page(
                        heading("Custom Fishing", NamedTextColor.DARK_AQUA),
                        t("Catch "), hi("rare fish", NamedTextColor.DARK_AQUA), t(",\napply special baits,\nand join "), hi("fishing\ncontests", NamedTextColor.GOLD), t("!\n\n"),
                        cmd("/emf "), note("(/fish)\n"),
                        cmd("/emf shop\n"),
                        t("Sell caught fish.\n\n"),
                        t("Need vanilla fish?\n"),
                        cmd("/emf toggle")
                ),

                // Page 22: Progress - Mobs & Worlds
                page(
                        heading("Mobs & Worlds", NamedTextColor.DARK_PURPLE),
                        t("Mobs "), hi("scale in level", NamedTextColor.DARK_RED), t("\nwith more HP and\n"), hi("better loot", NamedTextColor.GOLD), t(" drops!\n\n"),
                        t("Explore upgraded\nstructures:\n\n"),
                        hi("\u25AA ", NamedTextColor.DARK_GREEN), t("Overworld ruins\n"),
                        hi("\u25AA ", NamedTextColor.DARK_RED), t("Nether castles\n"),
                        hi("\u25AA ", NamedTextColor.DARK_PURPLE), t("Expanded End\n  with rare loot")
                ),

                // Page 23: Tools - Backpack & Graves
                page(
                        heading("Bag & Graves", NamedTextColor.GOLD),
                        cmd("/bp "), note("(Backpack)\n"),
                        t("Portable storage\n"), hi("kept on death", NamedTextColor.DARK_GREEN), t("!\n"),
                        hi("18 slots", NamedTextColor.DARK_BLUE), t(" ("), hi("36 VIP", NamedTextColor.DARK_GREEN), t(").\n\n"),
                        cmd("/axgraves list\n"),
                        hi("30-min ", NamedTextColor.GOLD), t("death graves\nsave your items &\nXP with exact\ncoordinates.")
                ),

                // Page 24: Tools - Mining & Sorting
                page(
                        heading("Mining & Chop", NamedTextColor.GOLD),
                        em("Ore Vein Mining\n", NamedTextColor.DARK_AQUA),
                        t("Hold crouch while\nmining ores to break\nthe whole vein!\n\n"),
                        em("Tree Felling\n", NamedTextColor.DARK_GREEN),
                        t("Chop the bottom log\nto drop the tree.\n\n"),
                        cmd("/sort "), note("(auto-sort)")
                ),

                // Page 25: Tools - Handy Extras (color-emphasized!)
                page(
                        heading("Handy Extras", NamedTextColor.GOLD),
                        hi("\u25AA Shulkers", NamedTextColor.DARK_PURPLE), t(" open\n  right in hand\n"),
                        hi("\u25AA 2 Iron Blocks", NamedTextColor.GOLD), t("\n  = Elevator\n  (jump / crouch)\n"),
                        hi("\u25AA Grindstone + Book", NamedTextColor.DARK_AQUA), t("\n  extracts enchants\n"),
                        hi("\u25AA Pet Totems", NamedTextColor.DARK_GREEN), t(" save\n  your pets\n"),
                        cmd("/sit /lay /crawl")
                ),

                // Page 26: [VIP] Rank
                page(
                        heading("[VIP] Rank", NamedTextColor.DARK_GREEN),
                        t("A "), hi("permanent rank", NamedTextColor.DARK_GREEN), t("\nbought once with\nin-game cash only!\n\n"),
                        t("Price: "), em("$25,000\n\n", NamedTextColor.DARK_GREEN),
                        cmd("/ranks\n"),
                        t("Open the rank menu\nto view & unlock.\n\n"),
                        note("No real-money\npay-to-win needed.")
                ),

                // Page 27: [VIP] Perks
                page(
                        heading("[VIP] Perks", NamedTextColor.DARK_GREEN),
                        hi("\u25AA ", NamedTextColor.DARK_GREEN), t("15 Homes (vs 8)\n"),
                        hi("\u25AA ", NamedTextColor.DARK_GREEN), t("36-slot Backpack\n  (kept on death)\n"),
                        hi("\u25AA ", NamedTextColor.DARK_GREEN), t("6-row Ender Chest\n  (54 slots)\n"),
                        hi("\u25AA ", NamedTextColor.DARK_GREEN), t("Free "), cmd("/home /tpa\n  /wtp"), t(" warps\n"),
                        hi("\u25AA ", NamedTextColor.DARK_GREEN), cmd("/workbench"), t(" & "), cmd("/hat\n"),
                        hi("\u25AA ", NamedTextColor.DARK_GREEN), t("10 /ah & 2% tax")
                ),

                // Page 28: Bedrock Players
                page(
                        heading("Bedrock Players", NamedTextColor.BLUE),
                        t("Core server menus\nopen as "), hi("native\ntouch screens", NamedTextColor.DARK_AQUA), t("!\n\n"),
                        t("Best mobile look:\n"),
                        em("Settings > Video\n> UI Profile\n> Classic UI\n\n", NamedTextColor.DARK_BLUE),
                        t("Hotbar Menu Star:\n"),
                        cmd("/menuitem")
                ),

                // Page 29: Account Linking
                page(
                        heading("Account Linking", NamedTextColor.BLUE),
                        t("Play your "), hi("Java\naccount", NamedTextColor.DARK_AQUA), t(" from phone\nor console!\n\n"),
                        em("1. ", NamedTextColor.GOLD), t("On Java:\n"),
                        cmd("/linkaccount <BE>\n\n"),
                        em("2. ", NamedTextColor.GOLD), t("On Bedrock:\n"),
                        cmd("/linkaccount <JE>\n<code>\n\n"),
                        note("Undo: /unlinkaccount")
                )
        );

        book.setItemMeta(meta);
        return book;
    }
}
