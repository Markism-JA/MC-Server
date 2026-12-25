package com.crossplaysmp.nav;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.chat.Node;
import com.github.retrooper.packetevents.protocol.chat.Parsers;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDeclareCommands;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandSendEvent;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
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
    private final PublicPinStore pinStore;
    private final boolean floodgatePresent;
    private PacketListenerCommon packetListener;

    public BedrockCommandEnhancer(CrossplayNavPlugin plugin, PublicPinStore pinStore) {
        this.plugin = plugin;
        this.pinStore = pinStore;
        this.floodgatePresent = plugin.getServer().getPluginManager().isPluginEnabled("floodgate");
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
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (isFloodgatePlayer(player.getUniqueId())) {
                    player.updateCommands();
                }
            }
        });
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

        List<String> pinNames = getSafePinNames();
        boolean changed = false;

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
            List<Integer> newChildren = buildCommandChildren(nodes, lower, pinNames);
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
        }

        if (changed) {
            wrapper.setNodes(nodes);
            event.markForReEncode(true);
        }
    }

    private boolean shouldBeExecutable(String cmd) {
        return switch (cmd) {
            case "wtp", "home", "ah", "emf", "bp", "map", "sellall", "dq",
                 "neatsort", "veinminer", "axgraves", "graves", "wp", "kit", "warp" -> true;
            default -> false;
        };
    }

    private List<Integer> buildCommandChildren(List<Node> nodes, String cmd, List<String> pinNames) {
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
                List<Integer> children = new ArrayList<>();
                for (String pin : pinNames) {
                    children.add(addLiteral(nodes, pin, true, Collections.emptyList()));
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

            case "home", "sethome", "delhome", "kit", "warp" ->
                    List.of(addArg(nodes, "name", Parsers.BRIGADIER_STRING, List.of(0), true, Collections.emptyList()));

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
                int removeName = addArg(nodes, "name", Parsers.BRIGADIER_STRING, List.of(0), true, Collections.emptyList());
                yield List.of(
                        addLiteral(nodes, "list", true, Collections.emptyList()),
                        addLiteral(nodes, "add", false, List.of(addName)),
                        addLiteral(nodes, "remove", false, List.of(removeName))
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
        Set<String> names = new LinkedHashSet<>();
        for (PublicPinStore.PublicPin pin : pinStore.getAllPins()) {
            String raw = pin.name();
            if (raw != null && SAFE_LITERAL.matcher(raw).matches()) {
                names.add(raw);
                if (names.size() >= MAX_DYNAMIC_PINS) {
                    break;
                }
            }
        }
        return new ArrayList<>(names);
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
