package com.crossplaysmp.nav;

import com.destroystokyo.paper.event.brigadier.AsyncPlayerSendCommandsEvent;
import com.earth2me.essentials.Essentials;
import com.earth2me.essentials.User;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import me.jWaypoints.JWaypoints;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.CommandMap;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.geysermc.floodgate.api.FloodgateApi;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Improves command discovery, explanations, and autocomplete on Android/mobile Bedrock
 * and Java clients:
 *  1) Patches short, clear English descriptions onto Bukkit's CommandMap (used live by
 *     Geyser-Spigot's SpigotCommandRegistry for Bedrock's / command list).
 *  2) Declutters command suggestions via PlayerCommandSendEvent (removes namespaced,
 *     Essentials e* aliases, and redundant duplicates; staff keep full list; Java keeps
 *     AuthMe player auth commands).
 *  3) Enriches Bedrock's Brigadier command tree natively via Paper's
 *     AsyncPlayerSendCommandsEvent (no PacketEvents required) while strictly enforcing
 *     two Bedrock AvailableCommandsPacket invariants:
 *       a) Monotonic parameter optionality (required* then optional* only — every
 *          enriched root node has isExecutable=false so param[0] is always required).
 *       b) Globally unique CommandEnumData names across sibling literal groups
 *          (reordering compatible literals so Geyser emits collision-free enum names).
 */
public final class BedrockCommandEnhancer implements Listener {
    private static final int MAX_DYNAMIC_ITEMS = 30;
    private static final Pattern SAFE_LITERAL = Pattern.compile("[a-zA-Z0-9_.-]{1,32}");
    private static final Command<Object> DUMMY_EXEC = ctx -> 1;

    private static final Set<String> CURATED_COMMANDS = Set.of(
            // Core / Hub / Info
            "menu", "help", "rules", "guide", "motd", "list", "ping",
            "afk", "map", "sb", "linkaccount", "unlinkaccount",
            // Economy / Shops / Trading
            "shop", "market", "sellgui", "sell", "worth", "bal", "baltop",
            "pay", "ah", "trade", "qs",
            // Travel / Homes / Nav
            "spawn", "home", "sethome", "delhome", "back", "warp",
            "tpa", "tpaccept", "tpdeny", "wp", "wtp", "nav", "pin", "unpin",
            // Progression / QoL
            "dq", "skills", "ce", "tinker", "blacksmith", "emf", "bp",
            "kit", "sit", "lay", "crawl", "hat", "workbench",
            "recipe", "graves",
            // Claims / Locks / Tools
            "claim", "trust", "untrust", "accesstrust", "containertrust",
            "abandonclaim", "trapped", "buyclaimblocks", "sellclaimblocks",
            "lock", "unlock", "bolt", "neatsort", "veinminer",
            // Chat
            "msg", "r"
    );

    private static final Set<String> JAVA_ONLY_CURATED = Set.of(
            "login", "l", "register", "reg", "logout",
            "changepassword", "changepass", "unregister"
    );

    private static final Map<String, String> COMMAND_DESCRIPTIONS;
    static {
        Map<String, String> d = new LinkedHashMap<>();
        d.put("menu", "Open the Server Hub menu");
        d.put("shop", "Open the Server Shop");
        d.put("market", "Open the Server Shop (alias for /shop)");
        d.put("sellgui", "Drop items in a box to sell safely");
        d.put("sell", "Sell held item or inventory to shop");
        d.put("worth", "Check item sell value");
        d.put("bal", "Check your cash balance");
        d.put("baltop", "View richest players leaderboard");
        d.put("pay", "Send money to another player");
        d.put("ah", "Open Auction House or list items");
        d.put("trade", "Safely trade items with a player");
        d.put("qs", "Manage QuickShop chest shops");
        d.put("dq", "View or reroll Daily Quests");
        d.put("skills", "View RPG Skills & level progress");
        d.put("ce", "Open Custom Enchants menu");
        d.put("tinker", "Recycle enchanted gear for XP dust");
        d.put("blacksmith", "Combine & upgrade custom enchants");
        d.put("emf", "Fishing shop, journal & contests");
        d.put("bp", "Open your portable Backpack");
        d.put("spawn", "Teleport to world spawn");
        d.put("home", "Open Homes GUI or teleport home");
        d.put("sethome", "Save a home at your location");
        d.put("delhome", "Delete one of your saved homes");
        d.put("back", "Return to your previous location");
        d.put("warp", "Teleport to a server warp");
        d.put("tpa", "Request to teleport to a player");
        d.put("tpaccept", "Accept a teleport request");
        d.put("tpdeny", "Decline a teleport request");
        d.put("wp", "Manage personal 3D GPS waypoints");
        d.put("wtp", "Teleport to a waypoint or public pin");
        d.put("nav", "3D GPS navigation to pins or coords");
        d.put("pin", "Create, list, or remove public map pins");
        d.put("unpin", "Remove one of your public map pins");
        d.put("map", "Get 2D live web map link or hide");
        d.put("sb", "Toggle the sidebar stats HUD");
        d.put("claim", "Open Land Claims & borders menu");
        d.put("trust", "Give a player full claim access");
        d.put("untrust", "Revoke a player's claim access");
        d.put("accesstrust", "Allow player to use claim buttons/doors");
        d.put("containertrust", "Allow player to use claim chests/crops");
        d.put("abandonclaim", "Delete the claim you're standing in");
        d.put("trapped", "Escape if stuck inside a claim");
        d.put("buyclaimblocks", "Buy extra claim blocks with cash");
        d.put("sellclaimblocks", "Sell unused claim blocks for cash");
        d.put("lock", "Lock a chest, door, or block");
        d.put("unlock", "Unlock one of your locked blocks");
        d.put("bolt", "Manage chest/door locks & trust");
        d.put("neatsort", "Toggle automatic chest/backpack sort");
        d.put("veinminer", "Toggle VeinMiner ore mining");
        d.put("graves", "List your active death graves");
        d.put("kit", "Claim starter guide book or kits");
        d.put("recipe", "Show crafting recipe for an item");
        d.put("workbench", "[VIP] Open portable crafting table");
        d.put("hat", "[VIP] Wear held item on your head");
        d.put("sit", "Sit down on the block below you");
        d.put("lay", "Lie down on the ground");
        d.put("crawl", "Crawl on the ground");
        d.put("msg", "Send a private message to a player");
        d.put("r", "Reply to your last private message");
        d.put("guide", "Read Server Guide chapters");
        d.put("rules", "Read the server rules");
        d.put("help", "List available commands");
        d.put("list", "See all online players");
        d.put("ping", "Check your connection latency");
        d.put("afk", "Toggle away-from-keyboard status");
        d.put("motd", "Show the server welcome message");
        d.put("linkaccount", "Link Java & Bedrock accounts");
        d.put("unlinkaccount", "Unlink your Java/Bedrock account");
        d.put("login", "Log in to your server account");
        d.put("l", "Log in to your server account");
        d.put("register", "Register your server account");
        d.put("reg", "Register your server account");
        d.put("logout", "Log out of your server account");
        d.put("changepassword", "Change your login password");
        d.put("changepass", "Change your login password");
        d.put("unregister", "Unregister your server account");
        COMMAND_DESCRIPTIONS = Collections.unmodifiableMap(d);
    }

    private final CrossplayNavPlugin plugin;
    private final JWaypoints jwp;
    private final PublicPinStore pinStore;
    private final Essentials essentials;
    private final boolean floodgatePresent;
    private final ConcurrentHashMap<UUID, List<String>> playerHomes = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, List<String>> playerWaypoints = new ConcurrentHashMap<>();
    private final Set<UUID> loggedJoinEnrich = ConcurrentHashMap.newKeySet();
    private volatile List<String> serverWarps = Collections.emptyList();
    private volatile List<String> serverShopSections = Collections.emptyList();
    private volatile List<String> guideChapters = Collections.emptyList();

    private volatile boolean argTypesInitialized;
    private ArgumentType<?> playerProfileArgType;
    private ArgumentType<?> itemStackArgType;
    private ArgumentType<?> messageArgType;
    private boolean removeMethodResolved;
    private Method removeCommandMethod;

    public BedrockCommandEnhancer(
            CrossplayNavPlugin plugin,
            JWaypoints jwp,
            PublicPinStore pinStore,
            Essentials essentials
    ) {
        this.plugin = plugin;
        this.jwp = jwp;
        this.pinStore = pinStore;
        this.essentials = essentials;
        this.floodgatePresent = plugin.getServer().getPluginManager().isPluginEnabled("floodgate");
        refreshStaticLists();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            patchCommandDescriptions();
            initNativeArgTypes();
        }, 1L);
    }

    public boolean isBrigadierHookActive() {
        return floodgatePresent;
    }

    public List<String> getGuideChapters() {
        return guideChapters;
    }

    public void shutdown() {
        playerHomes.clear();
        playerWaypoints.clear();
        loggedJoinEnrich.clear();
    }

    private void patchCommandDescriptions() {
        try {
            CommandMap commandMap = Bukkit.getServer().getCommandMap();
            int patched = 0;
            for (Map.Entry<String, String> entry : COMMAND_DESCRIPTIONS.entrySet()) {
                org.bukkit.command.Command cmd = commandMap.getCommand(entry.getKey());
                if (cmd != null) {
                    cmd.setDescription(entry.getValue());
                    patched++;
                }
            }
            plugin.getLogger().info("Patched " + patched + " command descriptions");
        } catch (Throwable ex) {
            plugin.getLogger().warning("Could not patch command descriptions: " + ex.getMessage());
        }
    }

    private synchronized void initNativeArgTypes() {
        if (argTypesInitialized) {
            return;
        }
        this.playerProfileArgType = unwrapNativeArgType(safeCreate(() -> ArgumentTypes.playerProfiles(), "playerProfiles"), "playerProfiles");
        this.itemStackArgType = unwrapNativeArgType(safeCreate(() -> ArgumentTypes.itemStack(), "itemStack"), "itemStack");
        this.messageArgType = unwrapNativeArgType(safeCreate(() -> ArgumentTypes.signedMessage(), "signedMessage"), "signedMessage");
        this.argTypesInitialized = true;
    }

    private ArgumentType<?> safeCreate(java.util.function.Supplier<ArgumentType<?>> supplier, String label) {
        try {
            return supplier.get();
        } catch (Throwable ex) {
            plugin.getLogger().warning("Could not create Paper argument type '" + label + "', falling back to word: " + ex.getMessage());
            return null;
        }
    }

    private ArgumentType<?> unwrapNativeArgType(ArgumentType<?> paperType, String label) {
        if (paperType == null) {
            return StringArgumentType.word();
        }
        try {
            Method m = paperType.getClass().getMethod("nativeNmsArgumentType");
            Object nms = m.invoke(paperType);
            if (nms instanceof ArgumentType<?> unwrapped) {
                return unwrapped;
            }
            plugin.getLogger().warning("Paper argument type '" + label + "' unwrapped to unexpected class "
                    + (nms != null ? nms.getClass().getName() : "null") + ", falling back to word");
        } catch (Throwable ex) {
            plugin.getLogger().warning("Could not unwrap Paper argument type '" + label + "', falling back to word: " + ex.getMessage());
        }
        return StringArgumentType.word();
    }

    private ArgumentType<?> playerProfilesType() {
        if (!argTypesInitialized) {
            initNativeArgTypes();
        }
        return playerProfileArgType != null ? playerProfileArgType : StringArgumentType.word();
    }

    private ArgumentType<?> itemStackType() {
        if (!argTypesInitialized) {
            initNativeArgTypes();
        }
        return itemStackArgType != null ? itemStackArgType : StringArgumentType.word();
    }

    private ArgumentType<?> messageType() {
        if (!argTypesInitialized) {
            initNativeArgTypes();
        }
        return messageArgType != null ? messageArgType : StringArgumentType.word();
    }

    public void refreshStaticLists() {
        refreshServerWarps();
        refreshShopSections();
        refreshGuideChapters();
    }

    public void refreshBedrockPlayers() {
        if (!floodgatePresent) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            refreshStaticLists();
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (isFloodgatePlayer(player.getUniqueId())) {
                    updatePlayerCaches(player);
                    player.updateCommands();
                }
            }
        });
    }

    public void refreshServerWarps() {
        if (essentials == null) {
            return;
        }
        try {
            Collection<String> raw = essentials.getWarps().getList();
            serverWarps = sanitizeNames(raw, MAX_DYNAMIC_ITEMS, false);
        } catch (Throwable ignored) {
        }
    }

    private void refreshShopSections() {
        File pluginsDir = plugin.getDataFolder().getParentFile();
        if (pluginsDir == null) {
            return;
        }
        File sectionsDir = new File(pluginsDir, "EconomyShopGUI/sections");
        if (!sectionsDir.isDirectory()) {
            return;
        }
        File[] files = sectionsDir.listFiles((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".yml"));
        if (files == null) {
            return;
        }
        List<String> enabled = new ArrayList<>();
        for (File file : files) {
            String base = file.getName();
            String stem = base.substring(0, base.length() - 4);
            if (stem.equalsIgnoreCase("Z_EverythingElse")) {
                continue;
            }
            try {
                YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
                if (yml.getBoolean("enable", true)) {
                    enabled.add(stem.toLowerCase(Locale.ROOT));
                }
            } catch (Throwable ignored) {
            }
        }
        serverShopSections = sanitizeNames(enabled, MAX_DYNAMIC_ITEMS, false);
    }

    private void refreshGuideChapters() {
        File pluginsDir = plugin.getDataFolder().getParentFile();
        if (pluginsDir == null) {
            return;
        }
        File infoFile = new File(pluginsDir, "Essentials/info.txt");
        if (!infoFile.isFile()) {
            return;
        }
        List<String> chapters = new ArrayList<>();
        try {
            for (String line : Files.readAllLines(infoFile.toPath(), StandardCharsets.UTF_8)) {
                String trimmed = line.trim();
                if (trimmed.startsWith("#") && trimmed.length() > 1) {
                    String chapter = trimmed.substring(1).trim().toLowerCase(Locale.ROOT);
                    if (SAFE_LITERAL.matcher(chapter).matches()) {
                        chapters.add(chapter);
                    }
                }
            }
        } catch (IOException ignored) {
        }
        guideChapters = sanitizeNames(chapters, MAX_DYNAMIC_ITEMS, false);
    }

    private boolean updatePlayerCaches(Player player) {
        UUID uuid = player.getUniqueId();
        boolean changed = false;

        if (essentials != null) {
            try {
                User user = essentials.getUser(player);
                List<String> newHomes = (user != null)
                        ? sanitizeNames(user.getHomes(), MAX_DYNAMIC_ITEMS, false)
                        : Collections.emptyList();
                List<String> prevHomes = playerHomes.put(uuid, newHomes);
                if (!newHomes.equals(prevHomes)) {
                    changed = true;
                }
            } catch (Throwable ignored) {
            }
        }

        if (jwp != null) {
            try {
                Map<String, Location> wps = jwp.getWaypointManager().getPlayerWaypoints(player);
                List<String> newWps = (wps != null)
                        ? sanitizeNames(wps.keySet(), MAX_DYNAMIC_ITEMS, false)
                        : Collections.emptyList();
                List<String> prevWps = playerWaypoints.put(uuid, newWps);
                if (!newWps.equals(prevWps)) {
                    changed = true;
                }
            } catch (Throwable ignored) {
            }
        }

        return changed;
    }

    private void scheduleCacheRefreshIfChanged(Player player, long delayTicks) {
        if (!isFloodgatePlayer(player.getUniqueId())) {
            return;
        }
        UUID uuid = player.getUniqueId();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Player online = Bukkit.getPlayer(uuid);
            if (online != null && online.isOnline() && isFloodgatePlayer(uuid)) {
                if (updatePlayerCaches(online)) {
                    online.updateCommands();
                }
            }
        }, delayTicks);
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!isFloodgatePlayer(player.getUniqueId())) {
            return;
        }
        UUID uuid = player.getUniqueId();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Player online = Bukkit.getPlayer(uuid);
            if (online != null && online.isOnline() && isFloodgatePlayer(uuid)) {
                refreshServerWarps();
                boolean changed = updatePlayerCaches(online);
                List<String> homes = playerHomes.getOrDefault(uuid, Collections.emptyList());
                List<String> wps = playerWaypoints.getOrDefault(uuid, Collections.emptyList());
                if (changed || !homes.isEmpty() || !wps.isEmpty() || !serverWarps.isEmpty()) {
                    online.updateCommands();
                }
            }
        }, 2L);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        playerHomes.remove(uuid);
        playerWaypoints.remove(uuid);
        loggedJoinEnrich.remove(uuid);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!isFloodgatePlayer(player.getUniqueId())) {
            return;
        }
        String raw = event.getMessage().trim();
        if (!raw.startsWith("/")) {
            return;
        }
        String[] parts = raw.substring(1).trim().split("\\s+");
        if (parts.length == 0 || parts[0].isEmpty()) {
            return;
        }
        String cmd = parts[0].toLowerCase(Locale.ROOT);
        int colon = cmd.indexOf(':');
        if (colon >= 0) {
            cmd = cmd.substring(colon + 1);
        }
        if (cmd.equals("sethome") || cmd.equals("delhome")
                || (cmd.equals("wp") && parts.length > 1)) {
            scheduleCacheRefreshIfChanged(player, 10L);
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player player) {
            scheduleCacheRefreshIfChanged(player, 5L);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onCommandSend(PlayerCommandSendEvent event) {
        Collection<String> commands = event.getCommands();
        // Defense-in-depth: strip namespaced duplicates (e.g. essentials:tpa)
        commands.removeIf(cmd -> cmd.indexOf(':') >= 0);

        // Strip Essentials e* duplicate aliases for everyone (e.g. ehome when home exists)
        Set<String> snapshot = Set.copyOf(commands);
        commands.removeIf(cmd -> cmd.startsWith("e") && cmd.length() > 2 && snapshot.contains(cmd.substring(1)));

        Player player = event.getPlayer();
        if (player.hasPermission("crossplaynav.commands.unfiltered")) {
            return;
        }

        boolean isBedrock = isFloodgatePlayer(player.getUniqueId());
        boolean isStaff = player.isOp()
                || player.hasPermission("group.mod")
                || player.hasPermission("group.admin");

        if (isBedrock || !isStaff) {
            commands.removeIf(cmd -> {
                String lower = cmd.toLowerCase(Locale.ROOT);
                if (CURATED_COMMANDS.contains(lower)) {
                    return false;
                }
                return isBedrock || !JAVA_ONLY_CURATED.contains(lower);
            });
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void onAsyncSendCommands(AsyncPlayerSendCommandsEvent<?> event) {
        if (event.isAsynchronous() || !event.hasFiredAsync()) {
            return;
        }
        Player player = event.getPlayer();
        if (!isFloodgatePlayer(player.getUniqueId())) {
            return;
        }

        RootCommandNode root = event.getCommandNode();
        UUID uuid = player.getUniqueId();
        List<String> pinNames = getSafePinNames();
        List<String> homeNames = playerHomes.getOrDefault(uuid, Collections.emptyList());
        List<String> wpNames = playerWaypoints.getOrDefault(uuid, Collections.emptyList());
        List<String> warpNames = serverWarps;
        List<String> shopSections = serverShopSections;
        List<String> guides = guideChapters;

        // Snapshot existing root command names so we only enrich commands this player can actually see
        List<String> presentNames = new ArrayList<>();
        boolean sawMap = false;
        boolean sawBp = false;
        for (Object obj : root.getChildren()) {
            CommandNode<?> child = (CommandNode<?>) obj;
            String name = child.getName();
            String lower = name.toLowerCase(Locale.ROOT);
            if (lower.equals("map")) {
                sawMap = true;
            } else if (lower.equals("bp")) {
                sawBp = true;
            }
            if (isEnrichedCommand(lower)) {
                presentNames.add(name);
            }
        }

        EnumNameTracker enumTracker = new EnumNameTracker();
        Set<String> enrichedRoots = new LinkedHashSet<>();

        // Process static-heavy commands first so their clean single-literal names are claimed consistently,
        // then dynamic enum commands which can reorder their first literal to avoid any collision.
        List<String> toBuild = new ArrayList<>();
        for (String name : presentNames) {
            toBuild.add(name);
        }
        if (!sawMap) {
            toBuild.add("map");
        }
        if (!sawBp) {
            toBuild.add("bp");
        }
        toBuild.sort((a, b) -> Integer.compare(buildPriority(a), buildPriority(b)));

        for (String originalName : toBuild) {
            String lower = originalName.toLowerCase(Locale.ROOT);
            LiteralCommandNode built = buildCommandNode(
                    lower, enumTracker, pinNames, homeNames, wpNames, warpNames, shopSections, guides
            );
            if (built == null) {
                continue;
            }
            // Remove existing node (if present) before adding our clean Bedrock node
            removeRootCommand(root, originalName);
            if (!originalName.equals(lower)) {
                removeRootCommand(root, lower);
            }
            root.addChild(built);
            enrichedRoots.add(lower);
        }

        if (loggedJoinEnrich.add(uuid)) {
            AuditResult audit = auditTree(root, enrichedRoots);
            int totalRoot = root.getChildren().size();
            String summary = "Bedrock command tree for " + player.getName()
                    + ": " + totalRoot + " commands (" + enrichedRoots.size() + " enriched"
                    + ", /map=" + (sawMap ? "native" : "injected")
                    + ", /bp=" + (sawBp ? "native" : "injected")
                    + ", monotonicViolations=" + audit.monotonicViolations
                    + ", enumCollisions=" + audit.enumCollisions
                    + ", wtp=" + childCount(root, "wtp")
                    + ", ah=" + childCount(root, "ah")
                    + ", pin=" + childCount(root, "pin")
                    + ", nav=" + childCount(root, "nav")
                    + ", wp=" + childCount(root, "wp")
                    + ", market=" + childCount(root, "market")
                    + ")";
            if (audit.monotonicViolations > 0 || audit.enumCollisions > 0) {
                plugin.getLogger().warning(summary + " details=" + audit.details);
            } else {
                plugin.getLogger().info(summary);
            }
        }
    }

    private int buildPriority(String name) {
        return switch (name.toLowerCase(Locale.ROOT)) {
            // Single-literal roots first so their exact name is reserved cleanly
            case "emf", "bp", "map", "kit", "sethome" -> 1;
            // Fixed subcommand trees next
            case "pin", "wp", "ah", "qs", "bolt", "trade", "dq", "neatsort",
                 "veinminer", "graves", "skills", "ce", "sell", "worth",
                 "tpa", "tpaccept", "tpdeny", "trust", "untrust", "accesstrust",
                 "containertrust", "pay", "msg", "r", "linkaccount", "recipe",
                 "baltop", "help", "buyclaimblocks", "sellclaimblocks" -> 2;
            // Dynamic list commands last so they can freely reorder literals to avoid collisions
            case "unpin", "home", "delhome", "warp", "shop", "market", "guide", "nav", "wtp" -> 3;
            default -> 4;
        };
    }

    private boolean isEnrichedCommand(String lower) {
        return switch (lower) {
            case "tpa", "trust", "untrust", "accesstrust", "containertrust",
                 "tpaccept", "tpdeny", "trade", "pay", "msg", "r", "linkaccount",
                 "nav", "wtp", "pin", "unpin", "home", "delhome", "sethome",
                 "kit", "warp", "wp", "ah", "emf", "bp", "map", "bolt", "qs",
                 "skills", "shop", "market", "guide", "ce", "sell", "dq",
                 "neatsort", "veinminer", "graves", "recipe", "worth",
                 "baltop", "help", "buyclaimblocks", "sellclaimblocks" -> true;
            default -> false;
        };
    }

    /**
     * Builds a fresh Brigadier LiteralCommandNode with command==null (isExecutable=false)
     * so Geyser emits param[0].optional=false and every overload stays strictly monotonic.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private LiteralCommandNode buildCommandNode(
            String cmd,
            EnumNameTracker enums,
            List<String> pinNames,
            List<String> homeNames,
            List<String> wpNames,
            List<String> warpNames,
            List<String> shopSections,
            List<String> guides
    ) {
        // Root command ALWAYS has command == null (isExecutable=false)
        LiteralArgumentBuilder root = LiteralArgumentBuilder.literal(cmd);

        switch (cmd) {
            case "tpa", "trust", "untrust", "accesstrust", "containertrust",
                 "tpaccept", "tpdeny" ->
                    root.then(arg("player", playerProfilesType(), true));

            case "trade" -> {
                root.then(arg("player", playerProfilesType(), true));
                addLiteralGroup(enums, root, List.of("accept", "deny"), false,
                        node -> node.then(arg("player", playerProfilesType(), true)));
                addLiteralGroup(enums, root, List.of("toggle", "help"), true, null);
            }

            case "pay" ->
                    root.then(arg("player", playerProfilesType(), false)
                            .then(arg("amount", DoubleArgumentType.doubleArg(), true)));

            case "msg" ->
                    root.then(arg("player", playerProfilesType(), false)
                            .then(arg("message", messageType(), true)));

            case "r" ->
                    root.then(arg("message", messageType(), true));

            case "linkaccount" ->
                    root.then(arg("player", playerProfilesType(), true)
                            .then(arg("code", IntegerArgumentType.integer(), true)));

            case "nav" -> {
                List<String> targets = new ArrayList<>();
                targets.add("off");
                targets.addAll(pinNames);
                addEnumLiterals(enums, root, targets, true, null);
                root.then(arg("x", IntegerArgumentType.integer(), false)
                        .then(arg("z_or_y", IntegerArgumentType.integer(), true)
                                .then(arg("z", IntegerArgumentType.integer(), true))));
            }

            case "wtp" -> {
                Set<String> merged = new LinkedHashSet<>();
                merged.addAll(pinNames);
                merged.addAll(wpNames);
                addEnumOrFallback(enums, root, new ArrayList<>(merged), "waypoint", true, null);
            }

            case "pin" -> {
                addLiteralGroup(enums, root, List.of("list", "help"), true, null);
                if (pinNames.isEmpty()) {
                    // Put 'remove' before 'set' when pinNames is empty so Geyser names the merged
                    // {remove, set} <word> group 'remove' and never collides with /wp's 'set' enum.
                    addLiteralGroup(enums, root, List.of("remove"), false,
                            node -> node.then(arg("name", StringArgumentType.word(), true)));
                    addLiteralGroup(enums, root, List.of("set"), false,
                            node -> node.then(arg("name", StringArgumentType.word(), true)));
                } else {
                    addLiteralGroup(enums, root, List.of("set"), false,
                            node -> node.then(arg("name", StringArgumentType.word(), true)));
                    addLiteralGroup(enums, root, List.of("remove"), true,
                            node -> addEnumOrFallback(enums, node, pinNames, "name", true, null));
                }
            }

            case "unpin" -> addEnumOrFallback(enums, root, pinNames, "name", true, null);

            case "home", "delhome" -> addEnumOrFallback(enums, root, homeNames, "name", true, null);

            case "sethome" -> root.then(arg("name", StringArgumentType.word(), true));

            case "kit" -> addLiteralGroup(enums, root, List.of("guide"), true, null);

            case "warp" -> addEnumOrFallback(enums, root, warpNames, "name", true, null);

            case "wp" -> {
                addLiteralGroup(enums, root,
                        List.of("deactivate", "gui", "list", "current", "design", "sound", "distance", "silent"),
                        true, null);
                if (wpNames.isEmpty()) {
                    // Put 'activate, remove' before 'set' when wpNames is empty so Geyser names the
                    // merged {activate, remove, set} <word> group 'activate' instead of 'set'.
                    addLiteralGroup(enums, root, List.of("activate", "remove"), false,
                            node -> node.then(arg("name", StringArgumentType.word(), true)));
                    addLiteralGroup(enums, root, List.of("set"), true,
                            node -> node.then(arg("name", StringArgumentType.word(), true)));
                } else {
                    addLiteralGroup(enums, root, List.of("set"), true,
                            node -> node.then(arg("name", StringArgumentType.word(), true)));
                    addLiteralGroup(enums, root, List.of("activate", "remove"), false,
                            node -> addEnumOrFallback(enums, node, wpNames, "name", true, null));
                }
                addLiteralGroup(enums, root, List.of("share"), false, node -> {
                    if (wpNames.isEmpty()) {
                        node.then(arg("waypoint", StringArgumentType.word(), false)
                                .then(arg("player", playerProfilesType(), true)));
                    } else {
                        addEnumLiterals(enums, node, wpNames, false,
                                wpNode -> wpNode.then(arg("player", playerProfilesType(), true)));
                    }
                });
            }

            case "ah" -> {
                addLiteralGroup(enums, root,
                        List.of("orders", "top", "watch", "history", "claimall", "help"),
                        true, null);
                addLiteralGroup(enums, root, List.of("sell", "bin"), true,
                        node -> node.then(arg("price", DoubleArgumentType.doubleArg(), true)
                                .then(arg("amount", IntegerArgumentType.integer(), true))));
                addLiteralGroup(enums, root, List.of("quicksell"), true,
                        node -> node.then(arg("amount", IntegerArgumentType.integer(), true)));
                addLiteralGroup(enums, root, List.of("order"), false,
                        node -> node.then(arg("item", itemStackType(), false)
                                .then(arg("amount", IntegerArgumentType.integer(), false)
                                        .then(arg("priceEach", DoubleArgumentType.doubleArg(), true)))));
                addLiteralGroup(enums, root, List.of("value"), true,
                        node -> node.then(arg("item", itemStackType(), true)));
            }

            case "emf" -> {
                addLiteralGroup(enums, root,
                        List.of("journal", "gui", "shop", "sellall", "top", "next", "applybaits", "help"),
                        true, null);
                addLiteralGroup(enums, root, List.of("toggle"), true,
                        node -> addLiteralGroup(enums, node, List.of("fishing"), true, null));
            }

            case "bp" ->
                    // team MUST be exec=false because invite requires player (avoids [false, true, false])
                    addLiteralGroup(enums, root, List.of("team"), false, team -> {
                        addLiteralGroup(enums, team, List.of("accept", "leave"), true, null);
                        addLiteralGroup(enums, team, List.of("invite"), false,
                                inv -> inv.then(arg("player", playerProfilesType(), true)));
                    });

            case "map" -> addLiteralGroup(enums, root, List.of("link", "hide", "show"), true, null);

            case "bolt" -> {
                addLiteralGroup(enums, root,
                        List.of("lock", "unlock", "info", "edit", "group", "mode", "help"),
                        true, null);
                addLiteralGroup(enums, root, List.of("trust", "transfer"), false,
                        node -> node.then(arg("player", playerProfilesType(), true)));
            }

            case "qs" -> {
                addLiteralGroup(enums, root,
                        List.of("buy", "sell", "remove", "info", "staff", "toggledisplay", "help"),
                        true, null);
                addLiteralGroup(enums, root, List.of("create", "price"), false,
                        node -> node.then(arg("price", DoubleArgumentType.doubleArg(), true)));
                addLiteralGroup(enums, root, List.of("amount"), false,
                        node -> node.then(arg("qty", IntegerArgumentType.integer(), true)));
                addLiteralGroup(enums, root, List.of("find"), false,
                        node -> node.then(arg("item", itemStackType(), true)));
                addLiteralGroup(enums, root, List.of("transfer"), false,
                        node -> node.then(arg("player", playerProfilesType(), true)));
            }

            case "skills" -> addLiteralGroup(enums, root,
                    List.of("rank", "top", "sources", "actionbar", "claimitems", "multiplier", "help"),
                    true, null);

            case "shop", "market" -> addEnumOrFallback(enums, root, shopSections, "section", true, null);

            case "guide" -> addEnumOrFallback(enums, root, guides, "topic", true, null);

            case "ce" -> addLiteralGroup(enums, root, List.of("limit", "help"), true, null);

            case "sell" -> addLiteralGroup(enums, root, List.of("inventory", "hand"), true, null);

            case "dq" -> {
                addLiteralGroup(enums, root, List.of("me"), true, null);
                addLiteralGroup(enums, root, List.of("show"), false,
                        node -> addLiteralGroup(enums, node, List.of("easy", "medium", "hard"), true, null));
                addLiteralGroup(enums, root, List.of("reroll"), false,
                        node -> node.then(arg("slot", IntegerArgumentType.integer(), true)));
            }

            case "neatsort" -> {
                addLiteralGroup(enums, root, List.of("status", "toggle", "on", "off"), true, null);
                addLiteralGroup(enums, root, List.of("inv"), true,
                        node -> addLiteralGroup(enums, node, List.of("on", "off"), true, null));
            }

            case "veinminer" -> addLiteralGroup(enums, root, List.of("toggle", "help"), true, null);

            case "graves" -> addLiteralGroup(enums, root, List.of("list", "help"), true, null);

            case "recipe" -> root.then(arg("item", itemStackType(), true));

            case "worth" -> {
                addLiteralGroup(enums, root, List.of("hand"), true, null);
                root.then(arg("item", itemStackType(), true));
            }

            case "baltop", "help" -> root.then(arg("page", IntegerArgumentType.integer(), true));

            case "buyclaimblocks", "sellclaimblocks" ->
                    root.then(arg("amount", IntegerArgumentType.integer(), true));

            default -> {
                return null;
            }
        }

        return root.build();
    }

    @FunctionalInterface
    private interface NodeCustomizer {
        @SuppressWarnings("rawtypes")
        void customize(LiteralArgumentBuilder node);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private RequiredArgumentBuilder arg(String name, ArgumentType<?> type, boolean executable) {
        RequiredArgumentBuilder b = RequiredArgumentBuilder.argument(name, type);
        if (executable) {
            b.executes(DUMMY_EXEC);
        }
        return b;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void addLiteralGroup(
            EnumNameTracker enums,
            LiteralArgumentBuilder parent,
            List<String> literals,
            boolean executable,
            NodeCustomizer customizer
    ) {
        List<String> ordered = enums.claimAndOrder(literals);
        if (ordered == null) {
            // Fallback to plain insertion (audit will warn if ever reached)
            ordered = literals;
        }
        for (String lit : ordered) {
            LiteralArgumentBuilder node = LiteralArgumentBuilder.literal(lit);
            if (executable) {
                node.executes(DUMMY_EXEC);
            }
            if (customizer != null) {
                customizer.customize(node);
            }
            parent.then(node);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void addEnumLiterals(
            EnumNameTracker enums,
            LiteralArgumentBuilder parent,
            List<String> items,
            boolean executable,
            NodeCustomizer customizer
    ) {
        List<String> ordered = enums.claimAndOrder(items);
        if (ordered == null) {
            // Dynamic list cannot avoid enum-name collision; emit generic word argument instead
            parent.then(arg("value", StringArgumentType.word(), executable));
            return;
        }
        for (String item : ordered) {
            LiteralArgumentBuilder node = LiteralArgumentBuilder.literal(item);
            if (executable) {
                node.executes(DUMMY_EXEC);
            }
            if (customizer != null) {
                customizer.customize(node);
            }
            parent.then(node);
        }
    }

    @SuppressWarnings("rawtypes")
    private void addEnumOrFallback(
            EnumNameTracker enums,
            LiteralArgumentBuilder parent,
            List<String> items,
            String fallbackArgName,
            boolean executable,
            NodeCustomizer customizer
    ) {
        if (items == null || items.isEmpty()) {
            parent.then(arg(fallbackArgName, StringArgumentType.word(), executable));
            return;
        }
        List<String> capped = items.size() > MAX_DYNAMIC_ITEMS * 2
                ? items.subList(0, MAX_DYNAMIC_ITEMS * 2)
                : items;
        List<String> ordered = enums.claimAndOrder(capped);
        if (ordered == null) {
            parent.then(arg(fallbackArgName, StringArgumentType.word(), executable));
            return;
        }
        for (String item : ordered) {
            LiteralArgumentBuilder node = LiteralArgumentBuilder.literal(item);
            if (executable) {
                node.executes(DUMMY_EXEC);
            }
            if (customizer != null) {
                customizer.customize(node);
            }
            parent.then(node);
        }
    }

    /**
     * Tracks Geyser CommandEnumData names across the entire command tree.
     * Geyser merges compatible sibling literal nodes into a single CommandEnumData
     * whose name is the FIRST literal child inserted into parent's LinkedHashMap.
     */
    private static final class EnumNameTracker {
        private final Map<String, Set<String>> claimed = new HashMap<>();

        List<String> claimAndOrder(List<String> literals) {
            if (literals == null || literals.isEmpty()) {
                return Collections.emptyList();
            }
            Set<String> valueSet = new LinkedHashSet<>(literals);
            String chosen = null;
            for (String candidate : literals) {
                String key = candidate.toLowerCase(Locale.ROOT);
                Set<String> existing = claimed.get(key);
                if (existing == null || existing.equals(valueSet)) {
                    chosen = candidate;
                    break;
                }
            }
            if (chosen == null) {
                return null;
            }
            claimed.put(chosen.toLowerCase(Locale.ROOT), valueSet);
            if (chosen.equals(literals.get(0))) {
                return literals;
            }
            List<String> reordered = new ArrayList<>(literals.size());
            reordered.add(chosen);
            for (String lit : literals) {
                if (!lit.equals(chosen)) {
                    reordered.add(lit);
                }
            }
            return reordered;
        }
    }

    private static final class AuditResult {
        int monotonicViolations;
        int enumCollisions;
        final List<String> details = new ArrayList<>();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private AuditResult auditTree(RootCommandNode root, Set<String> enrichedRoots) {
        AuditResult res = new AuditResult();
        Map<String, Set<String>> enumMap = new HashMap<>();
        for (String cmdName : enrichedRoots) {
            CommandNode node = root.getChild(cmdName);
            if (node != null) {
                auditNode(cmdName, node, new ArrayList<>(), enumMap, res);
            }
        }
        return res;
    }

    @SuppressWarnings("rawtypes")
    private void auditNode(
            String path,
            CommandNode parent,
            List<Boolean> optionals,
            Map<String, Set<String>> enumMap,
            AuditResult res
    ) {
        boolean parentExec = parent.getCommand() != null;
        Collection<CommandNode> children = parent.getChildren();
        if (children.isEmpty()) {
            boolean seenOptional = false;
            for (boolean opt : optionals) {
                if (opt) {
                    seenOptional = true;
                } else if (seenOptional) {
                    res.monotonicViolations++;
                    if (res.details.size() < 8) {
                        res.details.add("monotonic@" + path + optionals);
                    }
                    break;
                }
            }
            return;
        }

        // Simulate Geyser's grouping of compatible literal children under parent
        List<List<CommandNode>> literalGroups = new ArrayList<>();
        for (CommandNode child : children) {
            if (child instanceof LiteralCommandNode) {
                boolean merged = false;
                for (List<CommandNode> group : literalGroups) {
                    if (isGeyserCompatible(group.get(0), child)) {
                        group.add(child);
                        merged = true;
                        break;
                    }
                }
                if (!merged) {
                    List<CommandNode> g = new ArrayList<>();
                    g.add(child);
                    literalGroups.add(g);
                }
            } else if (child instanceof ArgumentCommandNode) {
                List<Boolean> next = new ArrayList<>(optionals);
                next.add(parentExec);
                auditNode(path + " <" + child.getName() + ">", child, next, enumMap, res);
            }
        }

        for (List<CommandNode> group : literalGroups) {
            String enumName = group.get(0).getName();
            Set<String> values = new LinkedHashSet<>();
            for (CommandNode n : group) {
                values.add(n.getName());
            }
            String key = enumName.toLowerCase(Locale.ROOT);
            Set<String> existing = enumMap.putIfAbsent(key, values);
            if (existing != null && !existing.equals(values)) {
                res.enumCollisions++;
                if (res.details.size() < 8) {
                    res.details.add("enumCollision@" + path + ":" + enumName + " " + existing + " vs " + values);
                }
            }
            CommandNode rep = group.get(0);
            List<Boolean> next = new ArrayList<>(optionals);
            next.add(parentExec);
            auditNode(path + " " + enumName, rep, next, enumMap, res);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private boolean isGeyserCompatible(CommandNode a, CommandNode b) {
        if (a == b) {
            return true;
        }
        Class<?> typeA = (a instanceof ArgumentCommandNode argA) ? argA.getType().getClass() : null;
        Class<?> typeB = (b instanceof ArgumentCommandNode argB) ? argB.getType().getClass() : null;
        if (typeA != typeB) {
            return false;
        }
        Collection<CommandNode> ca = a.getChildren();
        Collection<CommandNode> cb = b.getChildren();
        if (ca.size() != cb.size()) {
            return false;
        }
        for (CommandNode childA : ca) {
            boolean matched = false;
            for (CommandNode childB : cb) {
                if (isGeyserCompatible(childA, childB)) {
                    matched = true;
                    break;
                }
            }
            if (!matched) {
                return false;
            }
        }
        return true;
    }

    @SuppressWarnings("rawtypes")
    private int childCount(RootCommandNode root, String cmd) {
        CommandNode n = root.getChild(cmd);
        return n != null ? n.getChildren().size() : -1;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void removeRootCommand(RootCommandNode root, String name) {
        if (!removeMethodResolved) {
            removeMethodResolved = true;
            try {
                removeCommandMethod = CommandNode.class.getMethod("removeCommand", String.class);
            } catch (NoSuchMethodException ignored) {
                removeCommandMethod = null;
            }
        }
        if (removeCommandMethod != null) {
            try {
                removeCommandMethod.invoke(root, name);
                return;
            } catch (Throwable ignored) {
            }
        }
        try {
            for (String fieldName : new String[]{"children", "literals", "arguments"}) {
                Field f = CommandNode.class.getDeclaredField(fieldName);
                f.setAccessible(true);
                Object map = f.get(root);
                if (map instanceof Map m) {
                    m.remove(name);
                }
            }
        } catch (Throwable ex) {
            plugin.getLogger().warning("Could not remove root command '" + name + "': " + ex.getMessage());
        }
    }

    private List<String> getSafePinNames() {
        List<String> raw = new ArrayList<>();
        for (PublicPinStore.PublicPin pin : pinStore.getAllPins()) {
            raw.add(pin.name());
        }
        return sanitizeNames(raw, MAX_DYNAMIC_ITEMS, true);
    }

    private static List<String> sanitizeNames(Collection<String> raw, int limit, boolean excludeReserved) {
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> names = new LinkedHashSet<>();
        for (String name : raw) {
            if (name == null || !SAFE_LITERAL.matcher(name).matches()) {
                continue;
            }
            if (excludeReserved && PublicPinStore.RESERVED_NAMES.contains(name.toLowerCase(Locale.ROOT))) {
                continue;
            }
            names.add(name);
            if (names.size() >= limit) {
                break;
            }
        }
        List<String> sorted = new ArrayList<>(names);
        sorted.sort(String.CASE_INSENSITIVE_ORDER);
        return Collections.unmodifiableList(sorted);
    }

    private boolean isFloodgatePlayer(UUID uuid) {
        if (!floodgatePresent || uuid == null) {
            return false;
        }
        try {
            FloodgateApi api = FloodgateApi.getInstance();
            return api != null && api.isFloodgatePlayer(uuid);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
