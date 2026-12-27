package com.crossplaysmp.core.ux;

import com.crossplaysmp.core.CrossplayCorePlugin;
import com.crossplaysmp.core.ux.LeaderboardService.Category;
import com.crossplaysmp.core.ux.LeaderboardService.Entry;
import com.crossplaysmp.core.ux.LeaderboardService.Snapshot;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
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
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Clean 9x5 Java Leaderboards GUI (/leaderboards, /lb) showing all 6 categories
 * with each category's Top 10 rankings displayed directly in its tooltip lore.
 */
public final class LeaderboardGuiManager implements CommandExecutor, TabCompleter, Listener {
    private static final int SIZE = 45;
    private static final int[] BORDER_ACCENT = {3, 4, 5, 38, 42};
    private static final int[] CATEGORY_SLOTS = {11, 13, 15, 29, 31, 33};
    private static final int BACK_SLOT = 36;
    private static final int CLOSE_SLOT = 40;
    private static final int REFRESH_SLOT = 44;

    private static final Set<String> ALLOWED_RETURNS = Set.of("menu", "market", "progress");

    private final CrossplayCorePlugin plugin;
    private final LeaderboardService service;

    private static final class LbHolder implements InventoryHolder {
        final Category highlight;
        final String returnCmd;
        Inventory inv;

        LbHolder(Category highlight, String returnCmd) {
            this.highlight = highlight;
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

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }
        Category cat = args.length >= 1 ? Category.fromString(args[0]) : null;
        String ret = (args.length >= 2 && ALLOWED_RETURNS.contains(args[1].toLowerCase(Locale.ROOT)))
                ? args[1].toLowerCase(Locale.ROOT)
                : "menu";

        if (isBedrockPlayer(player)) {
            String target = cat != null ? "blb " + cat.getKey() + " " + ret : "blb";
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

    public void open(Player player, Category highlight, String returnCmd, boolean forceRefresh) {
        Category[] categories = Category.values();
        Map<Category, Snapshot> snapshots = new EnumMap<>(Category.class);
        AtomicInteger remaining = new AtomicInteger(categories.length);

        for (Category cat : categories) {
            service.fetch(player, cat, forceRefresh, snap -> {
                synchronized (snapshots) {
                    snapshots.put(cat, snap);
                }
                if (remaining.decrementAndGet() == 0 && player.isOnline()) {
                    render(player, snapshots, highlight, returnCmd);
                }
            });
        }
    }

    private void render(Player player, Map<Category, Snapshot> snapshots, Category highlight, String returnCmd) {
        LbHolder holder = new LbHolder(highlight, returnCmd);
        Component title = CrossplayCorePlugin.MM.deserialize("<gold><bold>\u2726 Leaderboards</bold></gold>");
        Inventory inv = Bukkit.createInventory(holder, SIZE, title);
        holder.inv = inv;

        ItemStack darkPane = pane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack goldPane = pane(Material.YELLOW_STAINED_GLASS_PANE);
        ItemStack grayPane = pane(Material.GRAY_STAINED_GLASS_PANE);

        for (int i = 0; i < SIZE; i++) {
            int row = i / 9;
            int col = i % 9;
            if (row == 0 || row == 4 || col == 0 || col == 8) {
                inv.setItem(i, darkPane);
            } else {
                inv.setItem(i, grayPane);
            }
        }
        for (int slot : BORDER_ACCENT) {
            inv.setItem(slot, goldPane);
        }

        Category[] categories = Category.values();
        for (int i = 0; i < categories.length && i < CATEGORY_SLOTS.length; i++) {
            Category c = categories[i];
            Snapshot snap = snapshots.get(c);
            if (snap != null) {
                inv.setItem(CATEGORY_SLOTS[i], buildCategoryItem(player, c, snap, c == highlight));
            }
        }

        String backLabel = returnCmd.equals("market") ? "Market" : (returnCmd.equals("progress") ? "Progress" : "Hub");
        inv.setItem(BACK_SLOT, item(
                Material.ARROW,
                "<yellow><bold>\u2190 Back</bold></yellow>",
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
                        "<yellow>\u25B8 Click to refresh</yellow>"
                ),
                false
        ));

        player.openInventory(inv);
    }

    private ItemStack buildCategoryItem(Player viewer, Category c, Snapshot snap, boolean highlight) {
        String accent = categoryAccent(c);
        String name = accent + "<bold>" + c.getDisplayName() + "</bold>" + closingTag(accent);

        List<String> lore = new ArrayList<>();
        lore.add("<gray>" + c.getSubtitle() + "</gray>");
        if (c == Category.RICHEST && snap.summaryLine() != null && !snap.summaryLine().isBlank()) {
            lore.add("<dark_gray>" + CrossplayCorePlugin.escapeMiniMessage(snap.summaryLine()) + "</dark_gray>");
        }
        lore.add("");

        List<Entry> top10 = snap.top10();
        if (top10.isEmpty()) {
            lore.add("<dark_gray>No entries yet.</dark_gray>");
        } else {
            int limit = Math.min(10, top10.size());
            for (int i = 0; i < limit; i++) {
                int rank = i + 1;
                Entry entry = top10.get(i);
                String rankColor = switch (rank) {
                    case 1 -> "<gold>";
                    case 2 -> "<white>";
                    case 3 -> "<yellow>";
                    default -> "<gray>";
                };
                boolean isViewer = viewer.getUniqueId().equals(entry.uuid());
                String safeName = CrossplayCorePlugin.escapeMiniMessage(entry.name());
                String safeScore = CrossplayCorePlugin.escapeMiniMessage(entry.formattedValue());
                String playerPart = isViewer
                        ? "<green>" + safeName + " (You)</green>"
                        : "<white>" + safeName + "</white>";
                lore.add(rankColor + "<bold>#" + rank + "</bold>" + closingTag(rankColor)
                        + " " + playerPart
                        + " <dark_gray>-</dark_gray> <aqua>" + safeScore + "</aqua>");
            }
        }

        lore.add("");
        String safeViewerScore = CrossplayCorePlugin.escapeMiniMessage(snap.viewerScore());
        if (snap.viewerRank() > 0) {
            lore.add("<gray>Your Rank: <yellow><bold>#" + snap.viewerRank() + "</bold></yellow>"
                    + " <dark_gray>(</dark_gray><aqua>" + safeViewerScore + "</aqua><dark_gray>)</dark_gray></gray>");
        } else {
            lore.add("<gray>Your Rank: <dark_gray>Unranked</dark_gray>"
                    + " <dark_gray>(</dark_gray><aqua>" + safeViewerScore + "</aqua><dark_gray>)</dark_gray></gray>");
        }
        lore.add("<dark_gray>Updated: " + LeaderboardService.formatSafeTimestamp(snap.updatedAtMs()) + "</dark_gray>");

        return item(c.getIcon(), name, lore, highlight);
    }

    private static String categoryAccent(Category c) {
        return switch (c) {
            case RICHEST -> "<gold>";
            case SKILLS -> "<light_purple>";
            case QUESTS -> "<aqua>";
            case FISHING -> "<dark_aqua>";
            case PLAYTIME -> "<yellow>";
            case MOB_KILLS -> "<red>";
        };
    }

    private static String closingTag(String openTag) {
        return "</" + openTag.substring(1);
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
            open(player, holder.highlight, holder.returnCmd, true);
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
