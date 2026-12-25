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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Improves command discovery and autocomplete on Android/mobile Bedrock clients:
 *  1) Declutters command suggestions via PlayerCommandSendEvent (removes namespaced
 *     duplicates, Essentials e* aliases, and non-player aliases; staff keep full list).
 *  2) Enriches Bedrock's Brigadier command tree (DECLARE_COMMANDS) via PacketEvents
 *     so Geyser translates key commands into native tappable player pickers,
 *     subcommand chips, and typed parameter hints.
 */
public final class BedrockCommandEnhancer implements Listener {
    private static final int MAX_DYNAMIC_PINS = 30;
    private static final Pattern SAFE_LITERAL = Pattern.compile("[a-zA-Z0-9_.-]{1,32}");

    private static final Set<String> CURATED_COMMANDS = Set.of(
            // Core / Hub / Info
            "menu", "help", "rules", "info", "guide", "motd", "list", "ping",
            "afk", "map", "sb", "compass", "linkaccount", "unlinkaccount",
            // Economy / Shops / Trading
            "shop", "sellgui", "sell", "sellall", "worth", "bal", "baltop",
            "pay", "ah", "trade", "qs",
            // Travel / Homes / Nav
            "spawn", "home", "sethome", "delhome", "back", "warp", "warps",
            "tpa", "tpaccept", "tpdeny", "wp", "wtp", "nav", "pin", "unpin",
            // Progression / QoL
            "dq", "skills", "ce", "tinker", "blacksmith", "emf", "bp",
            "kit", "kits", "sit", "lay", "crawl", "hat", "workbench",
            "recipe", "graves", "axgraves",
            // Claims / Locks / Tools
            "claim", "claims", "trust", "untrust", "accesstrust", "containertrust",
            "abandonclaim", "trapped", "buyclaimblocks", "sellclaimblocks",
            "lock", "unlock", "bolt", "neatsort", "veinminer",
            // Chat
            "msg", "r"
    );

    private final CrossplayNavPlugin plugin;
    private final JWaypoints jwp;
    private final PublicPinStore pinStore;
    private final Essentials essentials;
    private final boolean floodgatePresent;
    private final ConcurrentHashMap<UUID, List<String>> playerHomes = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, List<String>> playerWaypoints = new ConcurrentHashMap<>();
    private final Set<UUID> loggedJoinEnrich = ConcurrentHashMap.newKeySet();
    private volatile List<String> serverWarps = Collections.emptyList();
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
        refreshServerWarps();
        registerPacketListener();
    }

    public boolean isPacketHookActive() {
        return packetListener != null;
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

    public void refreshBedrockPlayers() {
        if (!floodgatePresent) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            refreshServerWarps();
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
            serverWarps = sanitizeNames(raw, MAX_DYNAMIC_PINS);
        } catch (Throwable ignored) {
        }
    }

    private boolean updatePlayerCaches(Player player) {
        UUID uuid = player.getUniqueId();
        boolean changed = false;

        if (essentials != null) {
            try {
                User user = essentials.getUser(player);
                List<String> newHomes = (user != null)
                        ? sanitizeNames(user.getHomes(), MAX_DYNAMIC_PINS)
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
                        ? sanitizeNames(wps.keySet(), MAX_DYNAMIC_PINS)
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
            commands.removeIf(cmd -> !CURATED_COMMANDS.contains(cmd.toLowerCase(Locale.ROOT)));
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
        boolean changed = false;
        boolean sawMap = false;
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
            }
            List<Integer> newChildren = buildCommandChildren(nodes, lower, pinNames, homeNames, wpNames, warpNames);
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

        if (!sawMap) {
            List<Integer> mapChildren = buildCommandChildren(nodes, "map", pinNames, homeNames, wpNames, warpNames);
            if (mapChildren != null) {
                int mapIndex = addLiteral(nodes, "map", true, mapChildren);
                List<Integer> updatedRootChildren = new ArrayList<>(rootChildren);
                updatedRootChildren.add(mapIndex);
                root.setChildren(updatedRootChildren);
                changed = true;
                enrichedCount++;
            }
        }

        if (changed) {
            wrapper.setNodes(nodes);
            event.markForReEncode(true);
        }

        if (loggedJoinEnrich.add(uuid)) {
            int totalRoot = root.getChildren() != null ? root.getChildren().size() : 0;
            plugin.getLogger().info("Bedrock command tree for " + event.getUser().getName()
                    + ": " + totalRoot + " commands (" + enrichedCount + " enriched, /map="
                    + (sawMap ? "native" : "injected") + ")");
        }
    }

    private boolean shouldBeExecutable(String cmd) {
        return switch (cmd) {
            case "wtp", "home", "ah", "emf", "bp", "map", "sellall", "dq",
                 "neatsort", "veinminer", "axgraves", "graves", "wp", "kit", "warp" -> true;
            default -> false;
        };
    }

    private List<Integer> buildCommandChildren(
            List<Node> nodes,
            String cmd,
            List<String> pinNames,
            List<String> homeNames,
            List<String> wpNames,
            List<String> warpNames
    ) {
        return switch (cmd) {
            case "tpa", "trade", "trust", "untrust", "accesstrust", "containertrust" ->
                    List.of(addArg(nodes, "player", Parsers.GAME_PROFILE, null, true, Collections.emptyList()));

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
                // Supports both /nav <x> <z> and /nav <x> <y> <z>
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
                List<Integer> children = new ArrayList<>();
                for (String dest : merged) {
                    children.add(addLiteral(nodes, dest, true, Collections.emptyList()));
                    if (children.size() >= MAX_DYNAMIC_PINS * 2) {
                        break;
                    }
                }
                children.add(addArg(nodes, "waypoint", Parsers.BRIGADIER_STRING, List.of(0), true, Collections.emptyList()));
                yield children;
            }

            case "pin" -> List.of(
                    addLiteral(nodes, "list", true, Collections.emptyList()),
                    addArg(nodes, "name", Parsers.BRIGADIER_STRING, List.of(0), true, Collections.emptyList())
            );

            case "unpin" -> {
                List<Integer> children = new ArrayList<>();
                for (String pin : pinNames) {
                    children.add(addLiteral(nodes, pin, true, Collections.emptyList()));
                }
                children.add(addArg(nodes, "name", Parsers.BRIGADIER_STRING, List.of(0), true, Collections.emptyList()));
                yield children;
            }

            case "home", "delhome" -> {
                List<Integer> children = new ArrayList<>();
                for (String home : homeNames) {
                    children.add(addLiteral(nodes, home, true, Collections.emptyList()));
                }
                children.add(addArg(nodes, "name", Parsers.BRIGADIER_STRING, List.of(0), true, Collections.emptyList()));
                yield children;
            }

            case "sethome" ->
                    List.of(addArg(nodes, "name", Parsers.BRIGADIER_STRING, List.of(0), true, Collections.emptyList()));

            case "kit" -> List.of(
                    addLiteral(nodes, "guide", true, Collections.emptyList()),
                    addArg(nodes, "name", Parsers.BRIGADIER_STRING, List.of(0), true, Collections.emptyList())
            );

            case "warp" -> {
                List<Integer> children = new ArrayList<>();
                for (String warp : warpNames) {
                    children.add(addLiteral(nodes, warp, true, Collections.emptyList()));
                }
                children.add(addArg(nodes, "name", Parsers.BRIGADIER_STRING, List.of(0), true, Collections.emptyList()));
                yield children;
            }

            case "ah" -> {
                int amount = addArg(nodes, "amount", Parsers.BRIGADIER_INTEGER, List.of((byte) 0), true, Collections.emptyList());
                int price = addArg(nodes, "price", Parsers.BRIGADIER_DOUBLE, List.of((byte) 0), true, List.of(amount));
                yield List.of(
                        addLiteral(nodes, "sell", false, List.of(price)),
                        addLiteral(nodes, "orders", true, Collections.emptyList())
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
                        addLiteral(nodes, "toggle", true, List.of(fishing))
                );
            }

            case "bp" -> {
                int invitePlayer = addArg(nodes, "player", Parsers.GAME_PROFILE, null, true, Collections.emptyList());
                int invite = addLiteral(nodes, "invite", false, List.of(invitePlayer));
                int leave = addLiteral(nodes, "leave", true, Collections.emptyList());
                yield List.of(addLiteral(nodes, "team", true, List.of(invite, leave)));
            }

            case "map" -> List.of(
                    addLiteral(nodes, "link", true, Collections.emptyList()),
                    addLiteral(nodes, "hide", true, Collections.emptyList()),
                    addLiteral(nodes, "show", true, Collections.emptyList())
            );

            case "bolt" -> {
                int trustPlayer = addArg(nodes, "player", Parsers.GAME_PROFILE, null, true, Collections.emptyList());
                yield List.of(
                        addLiteral(nodes, "lock", true, Collections.emptyList()),
                        addLiteral(nodes, "unlock", true, Collections.emptyList()),
                        addLiteral(nodes, "info", true, Collections.emptyList()),
                        addLiteral(nodes, "mode", true, Collections.emptyList()),
                        addLiteral(nodes, "trust", false, List.of(trustPlayer))
                );
            }

            case "sell" -> List.of(
                    addLiteral(nodes, "hand", true, Collections.emptyList()),
                    addLiteral(nodes, "all", true, Collections.emptyList())
            );

            case "sellall" -> List.of(
                    addLiteral(nodes, "hand", true, Collections.emptyList())
            );

            case "dq" -> List.of(
                    addLiteral(nodes, "reroll", true, Collections.emptyList()),
                    addLiteral(nodes, "progress", true, Collections.emptyList())
            );

            case "neatsort", "veinminer" -> List.of(
                    addLiteral(nodes, "toggle", true, Collections.emptyList())
            );

            case "axgraves", "graves" -> List.of(
                    addLiteral(nodes, "list", true, Collections.emptyList())
            );

            case "wp" -> {
                int addName = addArg(nodes, "name", Parsers.BRIGADIER_STRING, List.of(0), true, Collections.emptyList());
                List<Integer> removeChildren = new ArrayList<>();
                for (String wp : wpNames) {
                    removeChildren.add(addLiteral(nodes, wp, true, Collections.emptyList()));
                }
                removeChildren.add(addArg(nodes, "name", Parsers.BRIGADIER_STRING, List.of(0), true, Collections.emptyList()));
                yield List.of(
                        addLiteral(nodes, "list", true, Collections.emptyList()),
                        addLiteral(nodes, "add", false, List.of(addName)),
                        addLiteral(nodes, "remove", false, removeChildren)
                );
            }

            case "buyclaimblocks", "sellclaimblocks" ->
                    List.of(addArg(nodes, "amount", Parsers.BRIGADIER_INTEGER, List.of((byte) 0), true, Collections.emptyList()));

            default -> null;
        };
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
        return sanitizeNames(raw, MAX_DYNAMIC_PINS);
    }

    private static List<String> sanitizeNames(Collection<String> raw, int limit) {
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> names = new LinkedHashSet<>();
        for (String name : raw) {
            if (name != null && SAFE_LITERAL.matcher(name).matches()) {
                names.add(name);
                if (names.size() >= limit) {
                    break;
                }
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
