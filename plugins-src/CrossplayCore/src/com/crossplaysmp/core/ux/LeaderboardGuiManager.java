package com.crossplaysmp.core.ux;

import com.crossplaysmp.core.CrossplayCorePlugin;
import com.crossplaysmp.core.bedrock.menu.BedrockTextUtil;
import com.crossplaysmp.core.ux.LeaderboardService.Category;
import com.crossplaysmp.core.ux.LeaderboardService.Entry;
import com.crossplaysmp.core.ux.LeaderboardService.Snapshot;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Styled 9x6 Java Leaderboards GUI (/lb) showing Top 10 players across 6 categories,
 * and handling Java's bare /baltop & /balancetop so Richest always opens a clean GUI.
 */
public final class LeaderboardGuiManager implements CommandExecutor, TabCompleter, Listener {
    private static final int SIZE = 54;
    private static final int[] BORDER_ACCENT = {3, 4, 5, 47, 51};
    private static final int[] TAB_SLOTS = {10, 11, 12, 14, 15, 16};
    private static final int SUMMARY_SLOT = 13;
    private static final int[] RANK_SLOTS = {20, 21, 22, 23, 24, 29, 30, 31, 32, 33};
    private static final int BACK_SLOT = 45;
    private static final int CLOSE_SLOT = 49;
    private static final int REFRESH_SLOT = 53;

    private static final Set<String> BALTOP_ROOTS = Set.of("baltop", "balancetop");
    private static final Set<String> ALLOWED_RETURNS = Set.of("menu", "market", "progress");

    private final CrossplayCorePlugin plugin;
    private final LeaderboardService service;

    private static final class LbHolder implements InventoryHolder {
        final Category category;
        final String returnCmd;
        Inventory inv;

        LbHolder(Category category, String returnCmd) {
            this.category = category;
            this.returnCmd = returnCmd;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    public LeaderboardGuiManager(CrossplayCorePlugin plugin, LeaderboardService service) {
        this.plugin = plugin;
        this.service = service;
    }

    private boolean isBedrockPlayer(Player player) {
        return plugin.getServer().getPluginManager().isPluginEnabled("floodgate")
                && FloodgateApi.getInstance().isFloodgatePlayer(player.getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onJavaBaltop(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (isBedrockPlayer(player)) {
            return;
        }
        String[] parts = event.getMessage().trim().split("\\s+");
        if (parts.length != 1) {
            return;
        }
        String root = BedrockTextUtil.normalizeCommandRoot(parts[0]);
        if (!BALTOP_ROOTS.contains(root)) {
            return;
        }
        event.setCancelled(true);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                open(player, Category.RICHEST, "menu", false);
            }
        });
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }
        Category cat = args.length >= 1 ? Category.fromString(args[0]) : Category.RICHEST;
        if (cat == null) {
            cat = Category.RICHEST;
        }
        String ret = (args.length >= 2 && ALLOWED_RETURNS.contains(args[1].toLowerCase(Locale.ROOT)))
                ? args[1].toLowerCase(Locale.ROOT)
                : "menu";

        if (isBedrockPlayer(player)) {
            String target = args.length >= 1 ? "blb " + cat.getKey() + " " + ret : "blb";
            player.performCommand(target);
            return true;
        }

        open(player, cat, ret, false);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            List<String> out = new ArrayList<>();
            for (Category c : Category.values()) {
                if (c.getKey().startsWith(prefix)) {
                    out.add(c.getKey());
                }
            }
            return out;
        }
        return List.of();
    }

    public void open(Player player, Category category, String returnCmd, boolean forceRefresh) {
        service.fetch(player, category, forceRefresh, snap -> {
            if (player.isOnline()) {
                render(player, snap, returnCmd);
            }
        });
    }

    private void render(Player player, Snapshot snap, String returnCmd) {
        Category active = snap.category();
        LbHolder holder = new LbHolder(active, returnCmd);
        Component title = CrossplayCorePlugin.MM.deserialize(
                "<aqua><bold>Crossplay SMP</bold></aqua> <dark_gray>•</dark_gray> <gold><bold>Leaderboards</bold></gold>"
        );
        Inventory inv = Bukkit.createInventory(holder, SIZE, title);
        holder.inv = inv;

        // Fill background and borders
        ItemStack darkPane = pane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack goldPane = pane(Material.YELLOW_STAINED_GLASS_PANE);
        ItemStack grayPane = pane(Material.GRAY_STAINED_GLASS_PANE);

        for (int i = 0; i < SIZE; i++) {
            int row = i / 9;
            int col = i % 9;
            if (row == 0 || row == 5 || col == 0 || col == 8) {
                inv.setItem(i, darkPane);
            } else {
                inv.setItem(i, grayPane);
            }
        }
        for (int slot : BORDER_ACCENT) {
            inv.setItem(slot, goldPane);
        }

        // Row 2: 6 category tabs + Your Standing summary at center
        Category[] categories = Category.values();
        for (int i = 0; i < categories.length && i < TAB_SLOTS.length; i++) {
            Category c = categories[i];
            boolean selected = (c == active);
            inv.setItem(TAB_SLOTS[i], buildTabItem(c, selected));
        }
        inv.setItem(SUMMARY_SLOT, buildSummaryItem(snap));

        // Rows 3 & 4: Centered Top 10 player heads
        List<Entry> top10 = snap.top10();
        for (int i = 0; i < RANK_SLOTS.length; i++) {
            int rank = i + 1;
            if (i < top10.size()) {
                inv.setItem(RANK_SLOTS[i], buildEntryHead(rank, top10.get(i), active));
            } else {
                inv.setItem(RANK_SLOTS[i], buildEmptySlot(rank));
            }
        }

        // Bottom row: Back, Close, Refresh
        String backLabel = returnCmd.equals("market") ? "Market" : (returnCmd.equals("progress") ? "Progress" : "Hub");
        inv.setItem(BACK_SLOT, item(
                Material.ARROW,
                "<yellow><bold>← Back</bold></yellow>",
                List.of("<gray>Return to " + backLabel + ".</gray>"),
                false
        ));
        inv.setItem(CLOSE_SLOT, item(
                Material.BARRIER,
                "<red><bold>Close</bold></red>",
                List.of("<gray>Close this menu.</gray>"),
                false
        ));
        inv.setItem(REFRESH_SLOT, item(
                Material.COMPASS,
                "<green><bold>Refresh</bold></green>",
                List.of(
                        "<gray>Reload latest Top 10 rankings.</gray>",
                        "",
                        "<yellow>▸ Click to refresh</yellow>"
                ),
                false
        ));

        player.openInventory(inv);
    }

    private ItemStack buildTabItem(Category c, boolean selected) {
        String tag = selected ? "<green><bold>▸ Viewing</bold></green>" : "<yellow>▸ Click to view</yellow>";
        String name = selected
                ? "<white><bold>" + c.getDisplayName() + "</bold></white>"
                : "<gray><bold>" + c.getDisplayName() + "</bold></gray>";
        return item(
                c.getIcon(),
                name,
                List.of(
                        "<gray>" + c.getSubtitle() + ".</gray>",
                        "",
                        tag
                ),
                selected
        );
    }

    private ItemStack buildSummaryItem(Snapshot snap) {
        String rankLine = snap.viewerRank() > 0
                ? "<white>Your Rank: <yellow><bold>#" + snap.viewerRank() + "</bold></yellow></white>"
                : "<white>Your Rank: <gray>Unranked</gray></white>";
        List<String> lore = new ArrayList<>();
        lore.add("<gold><bold>" + snap.category().getDisplayName() + "</bold></gold>");
        lore.add("<gray>" + CrossplayCorePlugin.escapeMiniMessage(snap.summaryLine()) + "</gray>");
        lore.add("");
        lore.add(rankLine);
        lore.add("<white>Your Score: <aqua>" + CrossplayCorePlugin.escapeMiniMessage(snap.viewerScore()) + "</aqua></white>");
        lore.add("");
        lore.add("<dark_gray>Updated: " + LeaderboardService.formatSafeTimestamp(snap.updatedAtMs()) + "</dark_gray>");
        return item(Material.NETHER_STAR, "<aqua><bold>Your Standing</bold></aqua>", lore, false);
    }

    private ItemStack buildEntryHead(int rank, Entry entry, Category category) {
        String rankColor = switch (rank) {
            case 1 -> "<gold>";
            case 2 -> "<white>";
            case 3 -> "<yellow>";
            default -> "<gray>";
        };
        String safeName = CrossplayCorePlugin.escapeMiniMessage(entry.name());
        String safeScore = CrossplayCorePlugin.escapeMiniMessage(entry.formattedValue());

        ItemStack stack = new ItemStack(Material.PLAYER_HEAD);
        if (stack.getItemMeta() instanceof SkullMeta meta) {
            try {
                OfflinePlayer op = Bukkit.getOfflinePlayer(entry.uuid());
                meta.setOwningPlayer(op);
            } catch (Throwable ignored) {
            }
            meta.displayName(mm(rankColor + "<bold>#" + rank + "</bold></" + rankColor.substring(1) + " <white>" + safeName + "</white>"));
            meta.lore(List.of(
                    mm("<gray>" + category.getDisplayName() + ": <aqua>" + safeScore + "</aqua></gray>")
            ));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private ItemStack buildEmptySlot(int rank) {
        return item(
                Material.LIGHT_GRAY_STAINED_GLASS_PANE,
                "<dark_gray>#" + rank + " — Unclaimed</dark_gray>",
                List.of("<gray>Play more to claim this spot!</gray>"),
                false
        );
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof LbHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }
        int slot = event.getRawSlot();
        if (slot == CLOSE_SLOT) {
            player.closeInventory();
            return;
        }
        if (slot == BACK_SLOT) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            player.performCommand(holder.returnCmd);
            return;
        }
        if (slot == REFRESH_SLOT) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
            open(player, holder.category, holder.returnCmd, true);
            return;
        }
        Category[] categories = Category.values();
        for (int i = 0; i < TAB_SLOTS.length && i < categories.length; i++) {
            if (slot == TAB_SLOTS[i]) {
                Category target = categories[i];
                if (target != holder.category) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.1f);
                    open(player, target, holder.returnCmd, false);
                }
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof LbHolder) {
            event.setCancelled(true);
        }
    }

    private static ItemStack pane(Material mat) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(" "));
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static ItemStack item(Material mat, String displayName, List<String> loreLines, boolean glint) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(mm(displayName));
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) {
                lore.add(mm(line));
            }
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            if (glint) {
                meta.addEnchant(Enchantment.UNBREAKING, 1, true);
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static Component mm(String text) {
        return CrossplayCorePlugin.MM.deserialize(text).decoration(TextDecoration.ITALIC, false);
    }
}
