package com.crossplaysmp.nav;

import com.earth2me.essentials.Essentials;
import com.earth2me.essentials.User;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.chat.Node;
import com.github.retrooper.packetevents.protocol.chat.Parsers;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDeclareCommands;
import me.jWaypoints.JWaypoints;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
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
 *     /changepassword).
 *  3) Enriches Bedrock's Brigadier command tree (DECLARE_COMMANDS) via PacketEvents
 *     so Geyser emits native tappable player pickers, item pickers, subcommand chips,
 *     and dynamic per-player home/waypoint/warp/pin/shop/guide chips without competing
 *     generic STRING overloads.
 */
public final class BedrockCommandEnhancer implements Listener {
    private static final int MAX_DYNAMIC_ITEMS = 30;
    private static final Pattern SAFE_LITERAL = Pattern.compile("[a-zA-Z0-9_.-]{1,32}");

    private static final Set<String> CURATED_COMMANDS = Set.of(
            // Core / Hub / Info
            "menu", "help", "rules", "guide", "motd", "list", "ping",
            "afk", "map", "sb", "linkaccount", "unlinkaccount",
            // Economy / Shops / Trading
            "shop", "sellgui", "sell", "worth", "bal", "baltop",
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

    private static final Set<String> JAVA_ONLY_CURATED = Set.of("changepassword");

    private static final Map<String, String> COMMAND_DESCRIPTIONS;
    static {
        Map<String, String> d = new LinkedHashMap<>();
        d.put("menu", "Open the Server Hub menu");
        d.put("shop", "Open the Server Shop");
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
        d.put("changepassword", "Change your login password");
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
    private PacketListenerCommon packetListener;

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
        Bukkit.getScheduler().runTaskLater(plugin, this::patchCommandDescriptions, 1L);
        registerPacketListener();
    }

    public boolean isPacketHookActive() {
        return packetListener != null;
    }

    public List<String> getGuideChapters() {
        return guideChapters;
    }

    private void patchCommandDescriptions() {
        try {
            CommandMap commandMap = Bukkit.getServer().getCommandMap();
            int patched = 0;
            for (Map.Entry<String, String> entry : COMMAND_DESCRIPTIONS.entrySet()) {
                Command cmd = commandMap.getCommand(entry.getKey());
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

    private void registerPacketListener() {
        if (!floodgatePresent || !plugin.getServer().getPluginManager().isPluginEnabled("packetevents")) {
            return;
        }
        try {
            PacketListenerAbstract listener = new PacketListenerAbstract(PacketListenerPriority.HIGH) {
                @Override
                public void onPacketSend(PacketSendEvent event) {
                    if (event.getPacketType() != PacketType.Play.Server.DECLARE_COMMANDS) {
                        return;
                    }
                    if (event.getUser() == null || event.getUser().getUUID() == null) {
                        return;
                    }
                    if (!isFloodgatePlayer(event.getUser().getUUID())) {
                        return;
                    }
                    try {
                        enrichDeclareCommands(event);
                    } catch (Throwable ex) {
                        plugin.getLogger().warning("Failed to enrich Bedrock command tree: " + ex.getMessage());
                    }
                }
            };
            this.packetListener = PacketEvents.getAPI().getEventManager().registerListener(listener);
        } catch (Throwable ex) {
            plugin.getLogger().warning("Could not hook PacketEvents for Bedrock command completions: " + ex.getMessage());
            this.packetListener = null;
        }
    }

    public void shutdown() {
        if (packetListener != null) {
            try {
                PacketEvents.getAPI().getEventManager().unregisterListener(packetListener);
            } catch (Throwable ignored) {
            }
            packetListener = null;
        }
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

    private void enrichDeclareCommands(PacketSendEvent event) {
        WrapperPlayServerDeclareCommands wrapper = new WrapperPlayServerDeclareCommands(event);
        List<Node> nodes = new ArrayList<>(wrapper.getNodes());
        int rootIndex = wrapper.getRootIndex();
        if (rootIndex < 0 || rootIndex >= nodes.size()) {
            return;
        }

        Node root = nodes.get(rootIndex);
        List<Integer> rootChildren = root.getChildren();
        if (rootChildren == null || rootChildren.isEmpty()) {
            return;
        }

        UUID uuid = event.getUser().getUUID();
        List<String> pinNames = getSafePinNames();
        List<String> homeNames = playerHomes.getOrDefault(uuid, Collections.emptyList());
        List<String> wpNames = playerWaypoints.getOrDefault(uuid, Collections.emptyList());
        List<String> warpNames = serverWarps;
        List<String> shopSections = serverShopSections;
        List<String> guides = guideChapters;
        boolean changed = false;
        boolean sawMap = false;
        boolean sawBp = false;
        int enrichedCount = 0;

        for (int childIndex : rootChildren) {
            if (childIndex < 0 || childIndex >= nodes.size()) {
                continue;
            }
            Node cmdNode = nodes.get(childIndex);
            String name = cmdNode.getName().orElse(null);
            if (name == null) {
                continue;
            }
            String lower = name.toLowerCase(Locale.ROOT);
            if (lower.equals("map")) {
                sawMap = true;
            } else if (lower.equals("bp")) {
                sawBp = true;
            }
            List<Integer> newChildren = buildCommandChildren(
                    nodes, lower, pinNames, homeNames, wpNames, warpNames, shopSections, guides
            );
            if (newChildren == null) {
                continue;
            }

            // Preserve executable flag on commands that work with zero args
            byte flags = cmdNode.getFlags();
            if (shouldBeExecutable(lower)) {
                flags = (byte) (flags | Node.FLAG_EXECUTABLE);
            }
            // Clear redirect so Geyser walks our new typed children directly
            flags = (byte) (flags & ~Node.FLAG_REDIRECT);

            cmdNode.setFlags(flags);
            cmdNode.setChildren(newChildren);
            changed = true;
            enrichedCount++;
        }

        // Safeguard Paper Brigadier alias roots that may be pruned when their primary label is hidden
        List<Integer> updatedRootChildren = null;
        if (!sawMap) {
            List<Integer> mapChildren = buildCommandChildren(
                    nodes, "map", pinNames, homeNames, wpNames, warpNames, shopSections, guides
            );
            if (mapChildren != null) {
                updatedRootChildren = new ArrayList<>(rootChildren);
                updatedRootChildren.add(addLiteral(nodes, "map", true, mapChildren));
                changed = true;
                enrichedCount++;
            }
        }
        if (!sawBp) {
            List<Integer> bpChildren = buildCommandChildren(
                    nodes, "bp", pinNames, homeNames, wpNames, warpNames, shopSections, guides
            );
            if (bpChildren != null) {
                if (updatedRootChildren == null) {
                    updatedRootChildren = new ArrayList<>(rootChildren);
                }
                updatedRootChildren.add(addLiteral(nodes, "bp", true, bpChildren));
                changed = true;
                enrichedCount++;
            }
        }
        if (updatedRootChildren != null) {
            root.setChildren(updatedRootChildren);
        }

        if (changed) {
            wrapper.setNodes(nodes);
            event.markForReEncode(true);
        }

        if (loggedJoinEnrich.add(uuid)) {
            int totalRoot = root.getChildren() != null ? root.getChildren().size() : 0;
            plugin.getLogger().info("Bedrock command tree for " + event.getUser().getName()
                    + ": " + totalRoot + " commands (" + enrichedCount + " enriched, /map="
                    + (sawMap ? "native" : "injected") + ", /bp="
                    + (sawBp ? "native" : "injected") + ")");
        }
    }

    private boolean shouldBeExecutable(String cmd) {
        return switch (cmd) {
            case "wtp", "home", "ah", "emf", "bp", "map", "dq", "neatsort",
                 "veinminer", "graves", "wp", "kit", "warp", "shop", "guide",
                 "ce", "skills", "qs", "tpaccept", "tpdeny", "baltop", "worth",
                 "help", "pin" -> true;
            default -> false;
        };
    }

    private List<Integer> buildCommandChildren(
            List<Node> nodes,
            String cmd,
            List<String> pinNames,
            List<String> homeNames,
            List<String> wpNames,
            List<String> warpNames,
            List<String> shopSections,
            List<String> guides
    ) {
        return switch (cmd) {
            case "tpa", "trust", "untrust", "accesstrust", "containertrust",
                 "tpaccept", "tpdeny" ->
                    List.of(addArg(nodes, "player", Parsers.GAME_PROFILE, null, true, Collections.emptyList()));

            case "trade" -> {
                int acceptPlayer = addArg(nodes, "player", Parsers.GAME_PROFILE, null, true, Collections.emptyList());
                int denyPlayer = addArg(nodes, "player", Parsers.GAME_PROFILE, null, true, Collections.emptyList());
                yield List.of(
                        addArg(nodes, "player", Parsers.GAME_PROFILE, null, true, Collections.emptyList()),
                        addLiteral(nodes, "accept", false, List.of(acceptPlayer)),
                        addLiteral(nodes, "deny", false, List.of(denyPlayer)),
                        addLiteral(nodes, "toggle", true, Collections.emptyList()),
                        addLiteral(nodes, "help", true, Collections.emptyList())
                );
            }

            case "pay" -> {
                int amount = addArg(nodes, "amount", Parsers.BRIGADIER_DOUBLE, List.of((byte) 0), true, Collections.emptyList());
                yield List.of(addArg(nodes, "player", Parsers.GAME_PROFILE, null, false, List.of(amount)));
            }

            case "msg" -> {
                int message = addArg(nodes, "message", Parsers.MESSAGE, null, true, Collections.emptyList());
                yield List.of(addArg(nodes, "player", Parsers.GAME_PROFILE, null, false, List.of(message)));
            }

            case "r" ->
                    List.of(addArg(nodes, "message", Parsers.MESSAGE, null, true, Collections.emptyList()));

            case "linkaccount" -> {
                int code = addArg(nodes, "code", Parsers.BRIGADIER_INTEGER, List.of((byte) 0), true, Collections.emptyList());
                yield List.of(addArg(nodes, "player", Parsers.GAME_PROFILE, null, true, List.of(code)));
            }

            case "nav" -> {
                List<Integer> children = new ArrayList<>();
                children.add(addLiteral(nodes, "off", true, Collections.emptyList()));
                for (String pin : pinNames) {
                    children.add(addLiteral(nodes, pin, true, Collections.emptyList()));
                }
                int zNode = addArg(nodes, "z", Parsers.BRIGADIER_INTEGER, List.of((byte) 0), true, Collections.emptyList());
                int zOrYNode = addArg(nodes, "z_or_y", Parsers.BRIGADIER_INTEGER, List.of((byte) 0), true, List.of(zNode));
                int xNode = addArg(nodes, "x", Parsers.BRIGADIER_INTEGER, List.of((byte) 0), false, List.of(zOrYNode));
                children.add(xNode);
                yield children;
            }

            case "wtp" -> {
                Set<String> merged = new LinkedHashSet<>();
                merged.addAll(pinNames);
                merged.addAll(wpNames);
                yield addEnumOrFallback(nodes, new ArrayList<>(merged), "waypoint");
            }

            case "pin" -> {
                int setName = addArg(nodes, "name", Parsers.BRIGADIER_STRING, List.of(0), true, Collections.emptyList());
                List<Integer> removeChildren = addEnumOrFallback(nodes, pinNames, "name");
                yield List.of(
                        addLiteral(nodes, "list", true, Collections.emptyList()),
                        addLiteral(nodes, "help", true, Collections.emptyList()),
                        addLiteral(nodes, "set", false, List.of(setName)),
                        addLiteral(nodes, "remove", true, removeChildren)
                );
            }

            case "unpin" -> addEnumOrFallback(nodes, pinNames, "name");

            case "home", "delhome" -> addEnumOrFallback(nodes, homeNames, "name");

            case "sethome" ->
                    List.of(addArg(nodes, "name", Parsers.BRIGADIER_STRING, List.of(0), true, Collections.emptyList()));

            case "kit" -> List.of(addLiteral(nodes, "guide", true, Collections.emptyList()));

            case "warp" -> addEnumOrFallback(nodes, warpNames, "name");

            case "wp" -> {
                int setName = addArg(nodes, "name", Parsers.BRIGADIER_STRING, List.of(0), true, Collections.emptyList());
                List<Integer> removeChildren = addEnumOrFallback(nodes, wpNames, "name");
                List<Integer> activateChildren = addEnumOrFallback(nodes, wpNames, "name");
                List<Integer> shareChildren;
                if (wpNames.isEmpty()) {
                    int targetPlayer = addArg(nodes, "player", Parsers.GAME_PROFILE, null, true, Collections.emptyList());
                    shareChildren = List.of(addArg(nodes, "waypoint", Parsers.BRIGADIER_STRING, List.of(0), false, List.of(targetPlayer)));
                } else {
                    int targetPlayer = addArg(nodes, "player", Parsers.GAME_PROFILE, null, true, Collections.emptyList());
                    shareChildren = new ArrayList<>();
                    for (String wp : wpNames) {
                        shareChildren.add(addLiteral(nodes, wp, false, List.of(targetPlayer)));
                    }
                }
                yield List.of(
                        addLiteral(nodes, "gui", true, Collections.emptyList()),
                        addLiteral(nodes, "list", true, Collections.emptyList()),
                        addLiteral(nodes, "set", true, List.of(setName)),
                        addLiteral(nodes, "remove", false, removeChildren),
                        addLiteral(nodes, "activate", false, activateChildren),
                        addLiteral(nodes, "deactivate", true, Collections.emptyList()),
                        addLiteral(nodes, "share", false, shareChildren),
                        addLiteral(nodes, "current", true, Collections.emptyList()),
                        addLiteral(nodes, "design", true, Collections.emptyList()),
                        addLiteral(nodes, "sound", true, Collections.emptyList()),
                        addLiteral(nodes, "distance", true, Collections.emptyList()),
                        addLiteral(nodes, "silent", true, Collections.emptyList())
                );
            }

            case "ah" -> {
                int sellAmount = addArg(nodes, "amount", Parsers.BRIGADIER_INTEGER, List.of((byte) 0), true, Collections.emptyList());
                int sellPrice = addArg(nodes, "price", Parsers.BRIGADIER_DOUBLE, List.of((byte) 0), true, List.of(sellAmount));
                int binAmount = addArg(nodes, "amount", Parsers.BRIGADIER_INTEGER, List.of((byte) 0), true, Collections.emptyList());
                int binPrice = addArg(nodes, "price", Parsers.BRIGADIER_DOUBLE, List.of((byte) 0), true, List.of(binAmount));
                int quickAmount = addArg(nodes, "amount", Parsers.BRIGADIER_INTEGER, List.of((byte) 0), true, Collections.emptyList());
                int orderPrice = addArg(nodes, "priceEach", Parsers.BRIGADIER_DOUBLE, List.of((byte) 0), true, Collections.emptyList());
                int orderAmount = addArg(nodes, "amount", Parsers.BRIGADIER_INTEGER, List.of((byte) 0), false, List.of(orderPrice));
                int orderItem = addArg(nodes, "item", Parsers.ITEM_STACK, null, false, List.of(orderAmount));
                int valueItem = addArg(nodes, "item", Parsers.ITEM_STACK, null, true, Collections.emptyList());
                yield List.of(
                        addLiteral(nodes, "sell", true, List.of(sellPrice)),
                        addLiteral(nodes, "bin", false, List.of(binPrice)),
                        addLiteral(nodes, "quicksell", true, List.of(quickAmount)),
                        addLiteral(nodes, "orders", true, Collections.emptyList()),
                        addLiteral(nodes, "order", false, List.of(orderItem)),
                        addLiteral(nodes, "top", true, Collections.emptyList()),
                        addLiteral(nodes, "value", true, List.of(valueItem)),
                        addLiteral(nodes, "watch", true, Collections.emptyList()),
                        addLiteral(nodes, "history", true, Collections.emptyList()),
                        addLiteral(nodes, "claimall", true, Collections.emptyList()),
                        addLiteral(nodes, "help", true, Collections.emptyList())
                );
            }

            case "emf" -> {
                int fishing = addLiteral(nodes, "fishing", true, Collections.emptyList());
                yield List.of(
                        addLiteral(nodes, "gui", true, Collections.emptyList()),
                        addLiteral(nodes, "shop", true, Collections.emptyList()),
                        addLiteral(nodes, "sellall", true, Collections.emptyList()),
                        addLiteral(nodes, "journal", true, Collections.emptyList()),
                        addLiteral(nodes, "top", true, Collections.emptyList()),
                        addLiteral(nodes, "next", true, Collections.emptyList()),
                        addLiteral(nodes, "applybaits", true, Collections.emptyList()),
                        addLiteral(nodes, "toggle", true, List.of(fishing)),
                        addLiteral(nodes, "help", true, Collections.emptyList())
                );
            }

            case "bp" -> {
                int invitePlayer = addArg(nodes, "player", Parsers.GAME_PROFILE, null, true, Collections.emptyList());
                int invite = addLiteral(nodes, "invite", false, List.of(invitePlayer));
                int accept = addLiteral(nodes, "accept", true, Collections.emptyList());
                int leave = addLiteral(nodes, "leave", true, Collections.emptyList());
                yield List.of(addLiteral(nodes, "team", true, List.of(invite, accept, leave)));
            }

            case "map" -> List.of(
                    addLiteral(nodes, "link", true, Collections.emptyList()),
                    addLiteral(nodes, "hide", true, Collections.emptyList()),
                    addLiteral(nodes, "show", true, Collections.emptyList())
            );

            case "bolt" -> {
                int trustPlayer = addArg(nodes, "player", Parsers.GAME_PROFILE, null, true, Collections.emptyList());
                int transferPlayer = addArg(nodes, "player", Parsers.GAME_PROFILE, null, true, Collections.emptyList());
                yield List.of(
                        addLiteral(nodes, "lock", true, Collections.emptyList()),
                        addLiteral(nodes, "unlock", true, Collections.emptyList()),
                        addLiteral(nodes, "info", true, Collections.emptyList()),
                        addLiteral(nodes, "edit", true, Collections.emptyList()),
                        addLiteral(nodes, "group", true, Collections.emptyList()),
                        addLiteral(nodes, "mode", true, Collections.emptyList()),
                        addLiteral(nodes, "trust", false, List.of(trustPlayer)),
                        addLiteral(nodes, "transfer", false, List.of(transferPlayer)),
                        addLiteral(nodes, "help", true, Collections.emptyList())
                );
            }

            case "qs" -> {
                int createPrice = addArg(nodes, "price", Parsers.BRIGADIER_DOUBLE, List.of((byte) 0), true, Collections.emptyList());
                int editPrice = addArg(nodes, "amount", Parsers.BRIGADIER_DOUBLE, List.of((byte) 0), true, Collections.emptyList());
                int qty = addArg(nodes, "qty", Parsers.BRIGADIER_INTEGER, List.of((byte) 0), true, Collections.emptyList());
                int findItem = addArg(nodes, "item", Parsers.ITEM_STACK, null, true, Collections.emptyList());
                int transferPlayer = addArg(nodes, "player", Parsers.GAME_PROFILE, null, true, Collections.emptyList());
                yield List.of(
                        addLiteral(nodes, "create", false, List.of(createPrice)),
                        addLiteral(nodes, "buy", true, Collections.emptyList()),
                        addLiteral(nodes, "sell", true, Collections.emptyList()),
                        addLiteral(nodes, "price", false, List.of(editPrice)),
                        addLiteral(nodes, "amount", false, List.of(qty)),
                        addLiteral(nodes, "remove", true, Collections.emptyList()),
                        addLiteral(nodes, "find", false, List.of(findItem)),
                        addLiteral(nodes, "info", true, Collections.emptyList()),
                        addLiteral(nodes, "staff", true, Collections.emptyList()),
                        addLiteral(nodes, "transfer", false, List.of(transferPlayer)),
                        addLiteral(nodes, "toggledisplay", true, Collections.emptyList()),
                        addLiteral(nodes, "help", true, Collections.emptyList())
                );
            }

            case "skills" -> List.of(
                    addLiteral(nodes, "top", true, Collections.emptyList()),
                    addLiteral(nodes, "rank", true, Collections.emptyList()),
                    addLiteral(nodes, "sources", true, Collections.emptyList()),
                    addLiteral(nodes, "actionbar", true, Collections.emptyList()),
                    addLiteral(nodes, "claimitems", true, Collections.emptyList()),
                    addLiteral(nodes, "multiplier", true, Collections.emptyList()),
                    addLiteral(nodes, "help", true, Collections.emptyList())
            );

            case "shop" -> addEnumOrFallback(nodes, shopSections, "section");

            case "guide" -> addEnumOrFallback(nodes, guides, "topic");

            case "ce" -> List.of(
                    addLiteral(nodes, "help", true, Collections.emptyList()),
                    addLiteral(nodes, "limit", true, Collections.emptyList())
            );

            case "sell" -> List.of(
                    addLiteral(nodes, "hand", true, Collections.emptyList()),
                    addLiteral(nodes, "inventory", true, Collections.emptyList())
            );

            case "dq" -> {
                int easy = addLiteral(nodes, "easy", true, Collections.emptyList());
                int medium = addLiteral(nodes, "medium", true, Collections.emptyList());
                int hard = addLiteral(nodes, "hard", true, Collections.emptyList());
                int slot = addArg(nodes, "slot", Parsers.BRIGADIER_INTEGER, List.of((byte) 0), true, Collections.emptyList());
                yield List.of(
                        addLiteral(nodes, "me", true, Collections.emptyList()),
                        addLiteral(nodes, "show", false, List.of(easy, medium, hard)),
                        addLiteral(nodes, "reroll", false, List.of(slot))
                );
            }

            case "neatsort" -> {
                int invOn = addLiteral(nodes, "on", true, Collections.emptyList());
                int invOff = addLiteral(nodes, "off", true, Collections.emptyList());
                yield List.of(
                        addLiteral(nodes, "toggle", true, Collections.emptyList()),
                        addLiteral(nodes, "on", true, Collections.emptyList()),
                        addLiteral(nodes, "off", true, Collections.emptyList()),
                        addLiteral(nodes, "inv", true, List.of(invOn, invOff)),
                        addLiteral(nodes, "status", true, Collections.emptyList())
                );
            }

            case "veinminer" -> List.of(
                    addLiteral(nodes, "toggle", true, Collections.emptyList()),
                    addLiteral(nodes, "help", true, Collections.emptyList())
            );

            case "graves" -> List.of(
                    addLiteral(nodes, "list", true, Collections.emptyList()),
                    addLiteral(nodes, "help", true, Collections.emptyList())
            );

            case "recipe" -> List.of(
                    addArg(nodes, "item", Parsers.ITEM_STACK, null, true, Collections.emptyList())
            );

            case "worth" -> List.of(
                    addLiteral(nodes, "hand", true, Collections.emptyList()),
                    addArg(nodes, "item", Parsers.ITEM_STACK, null, true, Collections.emptyList())
            );

            case "baltop", "help" -> List.of(
                    addArg(nodes, "page", Parsers.BRIGADIER_INTEGER, List.of((byte) 0), true, Collections.emptyList())
            );

            case "buyclaimblocks", "sellclaimblocks" ->
                    List.of(addArg(nodes, "amount", Parsers.BRIGADIER_INTEGER, List.of((byte) 0), true, Collections.emptyList()));

            default -> null;
        };
    }

    /**
     * When dynamic/enum items exist, emit ONLY literal enum nodes so Bedrock displays
     * tappable suggestion chips instead of hiding them behind a competing STRING overload.
     * Fall back to a STRING argument only when the list is empty.
     */
    private List<Integer> addEnumOrFallback(List<Node> nodes, List<String> items, String fallbackArgName) {
        if (items == null || items.isEmpty()) {
            return List.of(addArg(nodes, fallbackArgName, Parsers.BRIGADIER_STRING, List.of(0), true, Collections.emptyList()));
        }
        List<Integer> out = new ArrayList<>(items.size());
        for (String item : items) {
            out.add(addLiteral(nodes, item, true, Collections.emptyList()));
            if (out.size() >= MAX_DYNAMIC_ITEMS * 2) {
                break;
            }
        }
        return out;
    }

    private int addLiteral(List<Node> nodes, String name, boolean executable, List<Integer> children) {
        byte flags = (byte) (Node.TYPE_LITERAL | (executable ? Node.FLAG_EXECUTABLE : 0));
        Node node = new Node(flags, new ArrayList<>(children), 0, name, (Parsers.Parser) null, null, null);
        nodes.add(node);
        return nodes.size() - 1;
    }

    private int addArg(
            List<Node> nodes,
            String name,
            Parsers.Parser parser,
            List<Object> properties,
            boolean executable,
            List<Integer> children
    ) {
        byte flags = (byte) (Node.TYPE_ARGUMENT | (executable ? Node.FLAG_EXECUTABLE : 0));
        Node node = new Node(flags, new ArrayList<>(children), 0, name, parser, properties, null);
        nodes.add(node);
        return nodes.size() - 1;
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
