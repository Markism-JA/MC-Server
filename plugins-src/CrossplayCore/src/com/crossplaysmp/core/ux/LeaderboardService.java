package com.crossplaysmp.core.ux;

import com.crossplaysmp.core.CrossplayCorePlugin;
import com.crossplaysmp.core.bedrock.menu.BedrockTextUtil;
import com.earth2me.essentials.Essentials;
import dev.aurelium.auraskills.api.AuraSkillsApi;
import dev.aurelium.auraskills.api.AuraSkillsProvider;
import dev.aurelium.auraskills.api.user.SkillsUser;
import me.clip.placeholderapi.PlaceholderAPI;
import net.essentialsx.api.v2.services.BalanceTop;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Statistic;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Properties;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Shared Top-10 leaderboard data service for both the Java Leaderboards GUI
 * (/lb, /baltop) and the Bedrock-native Leaderboards form (/blb).
 */
public final class LeaderboardService {
    private static final long CACHE_TTL_MS = 30_000L;
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("MM/dd/yy h:mm a", Locale.US);

    public enum Category {
        RICHEST(
                "richest",
                "Richest",
                "Highest cash balance",
                Material.SUNFLOWER,
                "textures/items/gold_ingot",
                "\u00A76"
        ),
        SKILLS(
                "skills",
                "Skills",
                "Highest total skill level",
                Material.EXPERIENCE_BOTTLE,
                "textures/items/experience_bottle",
                "\u00A7d"
        ),
        QUESTS(
                "quests",
                "Daily Quests",
                "Most quests completed",
                Material.WRITABLE_BOOK,
                "textures/items/book_writable",
                "\u00A7b"
        ),
        FISHING(
                "fishing",
                "Fishing",
                "Most custom fish caught",
                Material.FISHING_ROD,
                "textures/items/fish_raw",
                "\u00A73"
        ),
        PLAYTIME(
                "playtime",
                "Playtime",
                "Most time spent online",
                Material.CLOCK,
                "textures/items/clock_item",
                "\u00A7e"
        ),
        MOB_KILLS(
                "mobs",
                "Mob Kills",
                "Most hostile & passive kills",
                Material.DIAMOND_SWORD,
                "textures/items/diamond_sword",
                "\u00A7c"
        );

        private final String key;
        private final String displayName;
        private final String subtitle;
        private final Material icon;
        private final String bedrockTexture;
        private final String colorCode;

        Category(String key, String displayName, String subtitle, Material icon, String bedrockTexture, String colorCode) {
            this.key = key;
            this.displayName = displayName;
            this.subtitle = subtitle;
            this.icon = icon;
            this.bedrockTexture = bedrockTexture;
            this.colorCode = colorCode;
        }

        public String getKey() {
            return key;
        }

        public String getDisplayName() {
            return displayName;
        }

        public String getSubtitle() {
            return subtitle;
        }

        public Material getIcon() {
            return icon;
        }

        public String getBedrockTexture() {
            return bedrockTexture;
        }

        public String getColorCode() {
            return colorCode;
        }

        public static Category fromString(String raw) {
            if (raw == null || raw.isBlank()) {
                return null;
            }
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "richest", "baltop", "bal", "money", "balance", "eco" -> RICHEST;
                case "skills", "skill", "power", "levels" -> SKILLS;
                case "quests", "quest", "dq", "dailyquests" -> QUESTS;
                case "fishing", "fish", "emf" -> FISHING;
                case "playtime", "time", "hours" -> PLAYTIME;
                case "mobs", "mobkills", "mob_kills", "kills", "combat" -> MOB_KILLS;
                default -> null;
            };
        }
    }

    public record Entry(UUID uuid, String name, double value, String formattedValue) {}

    public record CachedBoard(List<Entry> entries, String summaryLine, long updatedAtMs) {}

    public record Snapshot(
            Category category,
            List<Entry> top10,
            int viewerRank,
            String viewerScore,
            String summaryLine,
            long updatedAtMs
    ) {}

    private final CrossplayCorePlugin plugin;
    private final Map<Category, CachedBoard> cache = new EnumMap<>(Category.class);

    public LeaderboardService(CrossplayCorePlugin plugin) {
        this.plugin = plugin;
    }

    public void fetch(Player viewer, Category category, boolean forceRefresh, Consumer<Snapshot> callback) {
        CachedBoard existing;
        synchronized (cache) {
            existing = cache.get(category);
        }
        long now = System.currentTimeMillis();
        if (!forceRefresh && existing != null && (now - existing.updatedAtMs()) < CACHE_TTL_MS) {
            callback.accept(buildSnapshot(viewer.getUniqueId(), category, existing));
            return;
        }

        if (category == Category.RICHEST) {
            fetchRichest(viewer, forceRefresh, callback);
            return;
        }

        // Snapshot live online player values on the main thread first for thread safety
        Map<UUID, Double> onlineOverrides = snapshotOnlineValues(category);
        Map<UUID, String> onlineNames = new HashMap<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            onlineNames.put(p.getUniqueId(), p.getName());
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            CachedBoard board = switch (category) {
                case SKILLS -> loadSkillsBoard(onlineOverrides, onlineNames);
                case QUESTS -> loadQuestsBoard(onlineOverrides, onlineNames);
                case FISHING -> loadFishingBoard(onlineOverrides, onlineNames);
                case PLAYTIME -> loadStatisticBoard(Statistic.PLAY_ONE_MINUTE, category, onlineOverrides, onlineNames);
                case MOB_KILLS -> loadStatisticBoard(Statistic.MOB_KILLS, category, onlineOverrides, onlineNames);
                default -> new CachedBoard(List.of(), "", System.currentTimeMillis());
            };
            synchronized (cache) {
                cache.put(category, board);
            }
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (viewer.isOnline()) {
                    callback.accept(buildSnapshot(viewer.getUniqueId(), category, board));
                }
            });
        });
    }

    private void fetchRichest(Player viewer, boolean forceRefresh, Consumer<Snapshot> callback) {
        Essentials ess = getEssentials();
        if (ess == null) {
            CachedBoard empty = new CachedBoard(List.of(), "Economy unavailable", System.currentTimeMillis());
            callback.accept(buildSnapshot(viewer.getUniqueId(), Category.RICHEST, empty));
            return;
        }
        BalanceTop bt = ess.getBalanceTop();
        Map<UUID, BalanceTop.Entry> btCache = bt.getBalanceTopCache();
        if (forceRefresh || btCache == null || btCache.isEmpty()) {
            bt.calculateBalanceTopMapAsync().whenComplete((v, err) ->
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        CachedBoard board = buildRichestBoard(bt);
                        synchronized (cache) {
                            cache.put(Category.RICHEST, board);
                        }
                        if (viewer.isOnline()) {
                            callback.accept(buildSnapshot(viewer.getUniqueId(), Category.RICHEST, board));
                        }
                    }));
            return;
        }
        CachedBoard board = buildRichestBoard(bt);
        synchronized (cache) {
            cache.put(Category.RICHEST, board);
        }
        callback.accept(buildSnapshot(viewer.getUniqueId(), Category.RICHEST, board));
    }

    private CachedBoard buildRichestBoard(BalanceTop bt) {
        Map<UUID, BalanceTop.Entry> map = bt.getBalanceTopCache();
        List<Entry> entries = new ArrayList<>();
        if (map != null) {
            for (BalanceTop.Entry e : map.values()) {
                double val = e.getBalance() != null ? e.getBalance().doubleValue() : 0.0;
                String name = cleanPlayerName(e.getDisplayName(), e.getUuid());
                entries.add(new Entry(e.getUuid(), name, val, "$" + BedrockTextUtil.formatMoney(val)));
            }
        }
        entries.sort(Comparator.comparingDouble(Entry::value).reversed());
        BigDecimal total = bt.getBalanceTopTotal();
        String totalStr = total != null ? BedrockTextUtil.formatMoney(total.doubleValue()) : "0";
        long updated = bt.getCacheAge() > 0L ? bt.getCacheAge() : System.currentTimeMillis();
        return new CachedBoard(entries, "Server Total: $" + totalStr, updated);
    }

    private Map<UUID, Double> snapshotOnlineValues(Category category) {
        Map<UUID, Double> map = new HashMap<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID uuid = p.getUniqueId();
            switch (category) {
                case SKILLS -> {
                    if (plugin.getServer().getPluginManager().isPluginEnabled("AuraSkills")) {
                        try {
                            AuraSkillsApi api = AuraSkillsProvider.getInstance();
                            SkillsUser user = api != null ? api.getUser(uuid) : null;
                            if (user != null && user.isLoaded()) {
                                map.put(uuid, (double) user.getPowerLevel());
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                }
                case QUESTS -> {
                    double v = parsePapiDouble(p, "%odailyquests_total%");
                    if (v >= 0) {
                        map.put(uuid, v);
                    }
                }
                case FISHING -> {
                    double v = parsePapiDouble(p, "%emf_total_fish_caught_player%");
                    if (v >= 0) {
                        map.put(uuid, v);
                    }
                }
                case PLAYTIME -> map.put(uuid, (double) p.getStatistic(Statistic.PLAY_ONE_MINUTE));
                case MOB_KILLS -> map.put(uuid, (double) p.getStatistic(Statistic.MOB_KILLS));
                default -> {
                }
            }
        }
        return map;
    }

    private CachedBoard loadSkillsBoard(Map<UUID, Double> onlineOverrides, Map<UUID, String> onlineNames) {
        Map<UUID, Double> values = new HashMap<>(onlineOverrides);
        File userdataDir = new File(plugin.getDataFolder().getParentFile(), "AuraSkills/userdata");
        if (userdataDir.isDirectory()) {
            File[] files = userdataDir.listFiles((dir, name) -> name.endsWith(".yml"));
            if (files != null) {
                for (File f : files) {
                    String base = f.getName().substring(0, f.getName().length() - 4);
                    UUID uuid = parseUuid(base);
                    if (uuid == null || values.containsKey(uuid)) {
                        continue;
                    }
                    try {
                        YamlConfiguration yml = YamlConfiguration.loadConfiguration(f);
                        ConfigurationSection sec = yml.getConfigurationSection("skills");
                        if (sec != null) {
                            int total = 0;
                            for (String key : sec.getKeys(false)) {
                                total += sec.getInt(key + ".level", 0);
                            }
                            values.put(uuid, (double) total);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        }

        List<Entry> entries = buildSortedEntries(values, onlineNames, v -> "Lv. " + (long) Math.round(v));
        return new CachedBoard(entries, "Ranked by total skill level", System.currentTimeMillis());
    }

    private CachedBoard loadQuestsBoard(Map<UUID, Double> onlineOverrides, Map<UUID, String> onlineNames) {
        Map<UUID, Double> values = new HashMap<>();
        File dbFile = new File(plugin.getDataFolder().getParentFile(), "ODailyQuests/database.db");
        if (dbFile.isFile()) {
            String url = "jdbc:sqlite:" + dbFile.getAbsolutePath();
            Properties props = new Properties();
            props.setProperty("open_mode", "1"); // SQLITE_OPEN_READONLY
            try (Connection con = DriverManager.getConnection(url, props);
                 Statement st = con.createStatement();
                 ResultSet rs = st.executeQuery("SELECT player_uuid, total_achieved_quests FROM odq_player")) {
                while (rs.next()) {
                    UUID uuid = parseUuid(rs.getString(1));
                    if (uuid != null) {
                        values.put(uuid, (double) rs.getInt(2));
                    }
                }
            } catch (Throwable ex) {
                plugin.getLogger().warning("LeaderboardService quests query failed: " + ex.getMessage());
            }
        }
        values.putAll(onlineOverrides);

        List<Entry> entries = buildSortedEntries(values, onlineNames, v -> ((long) Math.round(v)) + " quests");
        return new CachedBoard(entries, "Ranked by total quests completed", System.currentTimeMillis());
    }

    private CachedBoard loadFishingBoard(Map<UUID, Double> onlineOverrides, Map<UUID, String> onlineNames) {
        Map<UUID, Double> values = new HashMap<>();
        Map<UUID, Integer> wins = new HashMap<>();
        File dbFile = new File(plugin.getDataFolder().getParentFile(), "EvenMoreFish/evenmorefish.db");
        if (dbFile.isFile()) {
            String url = "jdbc:sqlite:" + dbFile.getAbsolutePath();
            Properties props = new Properties();
            props.setProperty("open_mode", "1"); // SQLITE_OPEN_READONLY
            try (Connection con = DriverManager.getConnection(url, props);
                 Statement st = con.createStatement();
                 ResultSet rs = st.executeQuery("SELECT uuid, num_fish_caught, competitions_won FROM emf_users")) {
                while (rs.next()) {
                    UUID uuid = parseUuid(rs.getString(1));
                    if (uuid != null) {
                        values.put(uuid, (double) rs.getInt(2));
                        wins.put(uuid, rs.getInt(3));
                    }
                }
            } catch (Throwable ex) {
                plugin.getLogger().warning("LeaderboardService fishing query failed: " + ex.getMessage());
            }
        }
        for (Map.Entry<UUID, Double> e : onlineOverrides.entrySet()) {
            values.merge(e.getKey(), e.getValue(), Math::max);
        }

        List<Entry> entries = new ArrayList<>();
        for (Map.Entry<UUID, Double> e : values.entrySet()) {
            UUID uuid = e.getKey();
            long caught = Math.round(e.getValue());
            int compWins = wins.getOrDefault(uuid, 0);
            String label = compWins > 0
                    ? caught + " fish (" + compWins + "W)"
                    : caught + " fish";
            entries.add(new Entry(uuid, resolveName(uuid, onlineNames), caught, label));
        }
        entries.sort(Comparator.comparingDouble(Entry::value).reversed());
        return new CachedBoard(entries, "Ranked by custom fish caught", System.currentTimeMillis());
    }

    private CachedBoard loadStatisticBoard(
            Statistic stat,
            Category category,
            Map<UUID, Double> onlineOverrides,
            Map<UUID, String> onlineNames
    ) {
        Map<UUID, Double> values = new HashMap<>(onlineOverrides);
        try {
            for (OfflinePlayer op : Bukkit.getOfflinePlayers()) {
                UUID uuid = op.getUniqueId();
                if (values.containsKey(uuid)) {
                    continue;
                }
                if (op.hasPlayedBefore() || op.isOnline()) {
                    try {
                        int val = op.getStatistic(stat);
                        if (val >= 0) {
                            values.put(uuid, (double) val);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (Throwable ex) {
            plugin.getLogger().warning("LeaderboardService statistic scan failed (" + stat.name() + "): " + ex.getMessage());
        }

        List<Entry> entries;
        String summary;
        if (category == Category.PLAYTIME) {
            entries = buildSortedEntries(values, onlineNames, LeaderboardService::formatPlaytimeTicks);
            summary = "Ranked by total time played";
        } else {
            entries = buildSortedEntries(values, onlineNames, v -> BedrockTextUtil.formatNumber(Math.round(v)) + " kills");
            summary = "Ranked by total mob kills";
        }
        return new CachedBoard(entries, summary, System.currentTimeMillis());
    }

    private List<Entry> buildSortedEntries(
            Map<UUID, Double> values,
            Map<UUID, String> onlineNames,
            java.util.function.DoubleFunction<String> formatter
    ) {
        List<Entry> entries = new ArrayList<>(values.size());
        for (Map.Entry<UUID, Double> e : values.entrySet()) {
            UUID uuid = e.getKey();
            double v = e.getValue() != null ? e.getValue() : 0.0;
            entries.add(new Entry(uuid, resolveName(uuid, onlineNames), v, formatter.apply(v)));
        }
        entries.sort(Comparator.comparingDouble(Entry::value).reversed());
        return entries;
    }

    private Snapshot buildSnapshot(UUID viewerId, Category category, CachedBoard board) {
        List<Entry> all = board.entries();
        List<Entry> top10 = all.size() > 10 ? new ArrayList<>(all.subList(0, 10)) : new ArrayList<>(all);
        int viewerRank = -1;
        String viewerScore = formatDefaultZero(category);
        for (int i = 0; i < all.size(); i++) {
            Entry e = all.get(i);
            if (e.uuid().equals(viewerId)) {
                viewerRank = i + 1;
                viewerScore = e.formattedValue();
                break;
            }
        }
        return new Snapshot(category, top10, viewerRank, viewerScore, board.summaryLine(), board.updatedAtMs());
    }

    public static String formatSafeTimestamp(long epochMs) {
        long ts = epochMs > 0L ? epochMs : System.currentTimeMillis();
        String raw = TIME_FMT.format(Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()));
        return raw.replace('\u202F', ' ').replace('\u00A0', ' ');
    }

    private static String formatPlaytimeTicks(double ticks) {
        long totalSeconds = Math.max(0L, Math.round(ticks / 20.0));
        long days = totalSeconds / 86_400L;
        long hours = (totalSeconds % 86_400L) / 3_600L;
        long mins = (totalSeconds % 3_600L) / 60L;
        if (days > 0) {
            return days + "d " + hours + "h";
        }
        if (hours > 0) {
            return hours + "h " + mins + "m";
        }
        return mins + "m";
    }

    private static String formatDefaultZero(Category category) {
        return switch (category) {
            case RICHEST -> "$0";
            case SKILLS -> "Lv. 0";
            case QUESTS -> "0 quests";
            case FISHING -> "0 fish";
            case PLAYTIME -> "0m";
            case MOB_KILLS -> "0 kills";
        };
    }

    private Essentials getEssentials() {
        Plugin p = plugin.getServer().getPluginManager().getPlugin("Essentials");
        return (p instanceof Essentials ess && ess.isEnabled()) ? ess : null;
    }

    private double parsePapiDouble(Player p, String token) {
        if (!plugin.getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            return -1.0;
        }
        try {
            String raw = PlaceholderAPI.setPlaceholders(p, token);
            if (raw == null || raw.isBlank() || raw.startsWith("%")) {
                return -1.0;
            }
            return Double.parseDouble(raw.replace(",", "").trim());
        } catch (Throwable ignored) {
            return -1.0;
        }
    }

    private static String resolveName(UUID uuid, Map<UUID, String> onlineNames) {
        String online = onlineNames.get(uuid);
        if (online != null && !online.isBlank()) {
            return BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(online));
        }
        try {
            String name = Bukkit.getOfflinePlayer(uuid).getName();
            if (name != null && !name.isBlank()) {
                return BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(name));
            }
        } catch (Throwable ignored) {
        }
        return "Player";
    }

    private static String cleanPlayerName(String raw, UUID uuid) {
        String clean = BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(raw));
        if (!clean.isEmpty()) {
            return clean;
        }
        try {
            String name = Bukkit.getOfflinePlayer(uuid).getName();
            if (name != null && !name.isBlank()) {
                return BedrockTextUtil.stripColors(BedrockTextUtil.cleanText(name));
            }
        } catch (Throwable ignored) {
        }
        return "Player";
    }

    private static UUID parseUuid(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
