package com.crossplaysmp.core.bedrock;

import com.crossplaysmp.core.pins.PublicPinStore;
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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Pure Brigadier command-tree builder and invariant auditor for Bedrock clients.
 * Decoupled from Bukkit runtime so offline tests can construct and verify trees directly.
 *
 * Enforces two Bedrock AvailableCommandsPacket invariants:
 *  1) Monotonic parameter optionality (required* then optional* only — every enriched
 *     root node has isExecutable=false so param[0] is always required).
 *  2) Globally unique CommandEnumData names across sibling literal groups, preferring
 *     names that do not collide with any root command name.
 */
public final class BedrockCommandTreeBuilder {
    public static final int MAX_DYNAMIC_ITEMS = 30;
    public static final Pattern SAFE_LITERAL = Pattern.compile("[a-zA-Z0-9_.-]{1,32}");
    private static final Command<Object> DUMMY_EXEC = ctx -> 1;

    private final Set<String> curatedCommands;
    private final Supplier<ArgumentType<?>> playerProfilesSupplier;
    private final Supplier<ArgumentType<?>> messageSupplier;

    public BedrockCommandTreeBuilder(
            Set<String> curatedCommands,
            Supplier<ArgumentType<?>> playerProfilesSupplier,
            Supplier<ArgumentType<?>> messageSupplier
    ) {
        this.curatedCommands = curatedCommands != null ? curatedCommands : Collections.emptySet();
        this.playerProfilesSupplier = playerProfilesSupplier;
        this.messageSupplier = messageSupplier;
    }

    public Set<String> getCuratedCommands() {
        return curatedCommands;
    }

    private ArgumentType<?> playerProfilesType() {
        ArgumentType<?> t = playerProfilesSupplier != null ? playerProfilesSupplier.get() : null;
        return t != null ? t : StringArgumentType.word();
    }

    private ArgumentType<?> itemStackType() {
        // Avoid Geyser expanding ArgumentTypes.itemStack() into a ~1,400-entry hard enum
        // with minecraft: colons in Bedrock's AvailableCommandsPacket.
        return StringArgumentType.word();
    }

    private ArgumentType<?> messageType() {
        ArgumentType<?> t = messageSupplier != null ? messageSupplier.get() : null;
        return t != null ? t : StringArgumentType.word();
    }

    public EnumNameTracker newEnumTracker(Set<String> reservedNames) {
        return new EnumNameTracker(reservedNames);
    }

    public int buildPriority(String name) {
        return switch (name.toLowerCase(Locale.ROOT)) {
            // Single-literal roots first so their exact name is reserved cleanly
            case "fish", "emf", "backpack", "bp", "map", "kit", "sethome" -> 1;
            // Fixed subcommand trees next
            case "pin", "waypoints", "wp", "auction", "ah", "chestshop", "qs", "bolt", "trade",
                 "quests", "dq", "sort", "neatsort", "nsort", "veinminer", "vm", "graves", "gr",
                 "skills", "sk", "enchants", "ce", "sell", "worth", "tpa", "tpaccept", "tpdeny",
                 "trust", "untrust", "accesstrust", "containertrust", "pay", "message", "msg",
                 "reply", "r", "linkaccount", "recipe", "balancetop", "baltop", "richest",
                 "buyclaimblocks", "sellclaimblocks", "leaderboards", "lb", "menuitem", "mi" -> 2;
            // Dynamic list commands last so they can freely reorder literals to avoid collisions
            case "unpin", "home", "delhome", "warp", "shop", "guide", "help", "navigate", "nav", "waypointtp", "wtp" -> 3;
            default -> 4;
        };
    }

    public boolean isEnrichedCommand(String lower) {
        return switch (lower) {
            case "tpa", "trust", "untrust", "accesstrust", "containertrust",
                 "tpaccept", "tpdeny", "trade", "pay", "message", "msg", "reply", "r", "linkaccount",
                 "navigate", "nav", "waypointtp", "wtp", "pin", "unpin", "home", "delhome", "sethome",
                 "kit", "warp", "waypoints", "wp", "auction", "ah", "fish", "emf", "backpack", "bp",
                 "map", "bolt", "chestshop", "qs", "shop", "guide", "enchants", "ce", "sell",
                 "quests", "dq", "sort", "neatsort", "nsort", "veinminer", "vm", "graves", "gr",
                 "skills", "sk", "recipe", "worth",
                 "balancetop", "baltop", "richest", "help", "buyclaimblocks", "sellclaimblocks",
                 "leaderboards", "lb", "menuitem", "mi" -> true;
            default -> false;
        };
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public LiteralCommandNode buildCommandNode(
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

            case "message", "msg" ->
                    root.then(arg("player", playerProfilesType(), false)
                            .then(arg("message", messageType(), true)));

            case "reply", "r" ->
                    root.then(arg("message", messageType(), true));

            case "linkaccount" ->
                    root.then(arg("player", playerProfilesType(), true)
                            .then(arg("code", IntegerArgumentType.integer(), true)));

            case "navigate", "nav" -> {
                List<String> targets = new ArrayList<>();
                targets.add("off");
                targets.addAll(pinNames);
                addEnumLiterals(enums, root, targets, true, null);
                root.then(arg("x", IntegerArgumentType.integer(), false)
                        .then(arg("z_or_y", IntegerArgumentType.integer(), true)
                                .then(arg("z", IntegerArgumentType.integer(), true))));
            }

            case "waypointtp", "wtp" -> {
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

            case "waypoints", "wp" -> {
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

            case "auction", "ah" -> {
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
                                        .then(arg("priceEach".toLowerCase(Locale.ROOT), DoubleArgumentType.doubleArg(), true)))));
                addLiteralGroup(enums, root, List.of("value"), true,
                        node -> node.then(arg("item", itemStackType(), true)));
            }

            case "fish", "emf" -> {
                addLiteralGroup(enums, root,
                        List.of("journal", "gui", "shop", "sellall", "top", "next", "applybaits", "help"),
                        true, null);
                addLiteralGroup(enums, root, List.of("toggle"), true,
                        node -> addLiteralGroup(enums, node, List.of("fishing"), true, null));
            }

            case "backpack", "bp" -> root.executes(DUMMY_EXEC).then(arg("args", messageType(), true));

            case "map" -> addLiteralGroup(enums, root, List.of("link", "hide", "show"), true, null);

            case "bolt" -> {
                addLiteralGroup(enums, root,
                        List.of("lock", "unlock", "info", "edit", "group", "mode", "help"),
                        true, null);
                addLiteralGroup(enums, root, List.of("trust", "transfer"), false,
                        node -> node.then(arg("player", playerProfilesType(), true)));
            }

            case "chestshop", "qs" -> {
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

            case "skills", "sk" -> addLiteralGroup(enums, root,
                    List.of("rank", "top", "sources", "toggle", "claimitems", "help"),
                    true, null);

            case "shop" -> addEnumOrFallback(enums, root, shopSections, "section", true, null);

            case "guide", "help" -> addEnumOrFallback(enums, root, guides, "topic", true, null);

            case "enchants", "ce" -> addLiteralGroup(enums, root, List.of("limit", "help"), true, null);

            case "sell" -> addLiteralGroup(enums, root, List.of("inventory", "hand"), true, null);

            case "quests", "dq" -> {
                addLiteralGroup(enums, root, List.of("me"), true, null);
                addLiteralGroup(enums, root, List.of("show"), false,
                        node -> addLiteralGroup(enums, node, List.of("easy", "medium", "hard"), true, null));
                addLiteralGroup(enums, root, List.of("reroll"), false,
                        node -> node.then(arg("slot", IntegerArgumentType.integer(), true)));
            }

            case "sort", "neatsort", "nsort" -> {
                addLiteralGroup(enums, root, List.of("status", "toggle", "on", "off"), true, null);
                addLiteralGroup(enums, root, List.of("inv"), true,
                        node -> addLiteralGroup(enums, node, List.of("on", "off"), true, null));
            }

            case "veinminer", "vm" -> addLiteralGroup(enums, root, List.of("toggle", "help"), true, null);

            case "graves", "gr" -> addLiteralGroup(enums, root, List.of("list", "help"), true, null);

            case "menuitem", "mi" -> addLiteralGroup(enums, root, List.of("on", "off"), true, null);

            // Keep single-overload STRING arg (matches proven-working 75e3974); dual hand/item
            // overloads with optional trailing INT broke Android Bedrock 26.71 completions globally.
            // Bare /recipe still opens a native Bedrock Cumulus form (Held Item / Search).
            case "recipe" -> root.then(arg("item", itemStackType(), true));

            case "worth" -> {
                addLiteralGroup(enums, root, List.of("hand"), true, null);
                root.then(arg("item", itemStackType(), true));
            }

            case "leaderboards", "lb" -> addLiteralGroup(enums, root,
                    List.of("richest", "skills", "quests", "fishing", "playtime", "mobs"), true, null);

            case "balancetop", "baltop", "richest" -> root.then(arg("page", IntegerArgumentType.integer(), true));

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
    public static final class EnumNameTracker {
        private final Map<String, Set<String>> claimed = new HashMap<>();
        private final Set<String> reserved = new HashSet<>();

        public EnumNameTracker(Set<String> reservedNames) {
            if (reservedNames != null) {
                for (String name : reservedNames) {
                    if (name != null) {
                        this.reserved.add(name.toLowerCase(Locale.ROOT));
                    }
                }
            }
        }

        public List<String> claimAndOrder(List<String> literals) {
            if (literals == null || literals.isEmpty()) {
                return Collections.emptyList();
            }
            Set<String> valueSet = new LinkedHashSet<>(literals);
            String chosen = null;
            // Pass 1: prefer a candidate that does not match any root command name
            for (String candidate : literals) {
                String key = candidate.toLowerCase(Locale.ROOT);
                if (reserved.contains(key)) {
                    continue;
                }
                Set<String> existing = claimed.get(key);
                if (existing == null || existing.equals(valueSet)) {
                    chosen = candidate;
                    break;
                }
            }
            // Pass 2: fall back to any non-colliding candidate (e.g. single-literal /kit guide)
            if (chosen == null) {
                for (String candidate : literals) {
                    String key = candidate.toLowerCase(Locale.ROOT);
                    Set<String> existing = claimed.get(key);
                    if (existing == null || existing.equals(valueSet)) {
                        chosen = candidate;
                        break;
                    }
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

    public static final class AuditResult {
        public int monotonicViolations;
        public int enumCollisions;
        public int uppercaseLiterals;
        public final List<String> details = new ArrayList<>();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public AuditResult auditTree(RootCommandNode root, Set<String> enrichedRoots) {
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

        List<List<CommandNode>> literalGroups = new ArrayList<>();
        for (CommandNode child : children) {
            if (child instanceof LiteralCommandNode) {
                if (hasUppercase(child.getName())) {
                    res.uppercaseLiterals++;
                    if (res.details.size() < 8) {
                        res.details.add("upper@" + path + " " + child.getName());
                    }
                }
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

    public static boolean hasUppercase(String s) {
        if (s == null) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            if (Character.isUpperCase(s.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    public static List<String> sanitizeNames(Collection<String> raw, int limit, boolean excludeReserved) {
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> names = new LinkedHashSet<>();
        for (String name : raw) {
            if (name == null || !SAFE_LITERAL.matcher(name).matches()) {
                continue;
            }
            String lower = name.toLowerCase(Locale.ROOT);
            if (excludeReserved && PublicPinStore.RESERVED_NAMES.contains(lower)) {
                continue;
            }
            names.add(lower);
            if (names.size() >= limit) {
                break;
            }
        }
        List<String> sorted = new ArrayList<>(names);
        sorted.sort(String.CASE_INSENSITIVE_ORDER);
        return Collections.unmodifiableList(sorted);
    }
}
