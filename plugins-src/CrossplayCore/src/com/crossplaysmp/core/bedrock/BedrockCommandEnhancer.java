package com.crossplaysmp.core.bedrock;

import com.crossplaysmp.core.CrossplayCoreConfig;
import com.crossplaysmp.core.CrossplayCorePlugin;
import com.crossplaysmp.core.compat.BackpackSortListener;
import com.crossplaysmp.core.pins.PublicPinStore;
import com.destroystokyo.paper.event.brigadier.AsyncPlayerSendCommandsEvent;
import com.earth2me.essentials.Essentials;
import com.earth2me.essentials.User;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import me.jWaypoints.JWaypoints;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.DoubleChest;
import org.bukkit.command.CommandMap;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.BlockInventoryHolder;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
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
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Improves command discovery, explanations, and autocomplete on Android/mobile Bedrock
 * and Java clients:
 *  1) Patches short, clear English descriptions onto Bukkit's CommandMap (read from config.yml).
 *  2) Declutters command suggestions via PlayerCommandSendEvent.
 *  3) Enriches Bedrock's Brigadier command tree natively via AsyncPlayerSendCommandsEvent
 *     using BedrockCommandTreeBuilder.
 */
public final class BedrockCommandEnhancer implements Listener {
    private final CrossplayCorePlugin plugin;
    private final CrossplayCoreConfig config;
    private final JWaypoints jwp;
    private final PublicPinStore pinStore;
    private final Essentials essentials;
    private final boolean floodgatePresent;
    private final Set<String> curatedCommands;
    private final Set<String> javaOnlyCurated;
    private final Map<String, String> commandDescriptions;
    private final BedrockCommandTreeBuilder treeBuilder;
    private final GeyserCommandTelemetry telemetry;

    private final ConcurrentHashMap<UUID, List<String>> playerHomes = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, List<String>> playerWaypoints = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, AtomicInteger> enrichLogCounts = new ConcurrentHashMap<>();
    private volatile List<String> serverWarps = Collections.emptyList();
    private volatile List<String> serverShopSections = Collections.emptyList();
    private volatile List<String> guideChapters = Collections.emptyList();

    private volatile boolean argTypesInitialized;
    private ArgumentType<?> playerProfileArgType;
    private ArgumentType<?> messageArgType;
    private boolean removeMethodResolved;
    private Method removeCommandMethod;

    public BedrockCommandEnhancer(
            CrossplayCorePlugin plugin,
            CrossplayCoreConfig config,
            JWaypoints jwp,
            PublicPinStore pinStore,
            Essentials essentials
    ) {
        this.plugin = plugin;
        this.config = config;
        this.jwp = jwp;
        this.pinStore = pinStore;
        this.essentials = essentials;
        this.floodgatePresent = plugin.getServer().getPluginManager().isPluginEnabled("floodgate");
        this.curatedCommands = config.getCuratedCommands();
        this.javaOnlyCurated = config.getJavaOnlyCuratedCommands();
        this.commandDescriptions = config.getCommandDescriptions();
        this.treeBuilder = new BedrockCommandTreeBuilder(
                this.curatedCommands,
                this::playerProfilesType,
                this::messageType
        );
        this.telemetry = config.isBedrockCommandDebugTelemetry()
                ? new GeyserCommandTelemetry(plugin)
                : null;

        // Read static shop/guide files off the main thread at startup.
        Bukkit.getScheduler().runTaskAsynchronously(plugin, this::refreshStaticLists);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            refreshServerWarps();
            patchCommandDescriptions();
            initNativeArgTypes();
            if (telemetry != null) {
                telemetry.hook();
            }
        }, 1L);
    }

    public boolean isBrigadierHookActive() {
        return floodgatePresent;
    }

    public List<String> getGuideChapters() {
        return guideChapters;
    }

    public void shutdown() {
        if (telemetry != null) {
            telemetry.shutdown();
        }
        playerHomes.clear();
        playerWaypoints.clear();
        enrichLogCounts.clear();
    }

    private void patchCommandDescriptions() {
        try {
            CommandMap commandMap = Bukkit.getServer().getCommandMap();
            int patched = 0;
            int metaPatched = 0;

            // Paper's BukkitBrigForwardingMap.get(name) wraps non-Bukkit Brigadier nodes into
            // fresh throwaway PluginVanillaCommandWrapper instances on every lookup using
            // CommandNode.apiCommandMeta. Patching apiCommandMeta directly persists descriptions
            // for Geyser's SpigotCommandRegistry.description() and /help.
            RootCommandNode<?> paperRoot = null;
            Field metaField = null;
            Method metaPluginMeta = null;
            Method metaAliases = null;
            Method metaNamespace = null;
            java.lang.reflect.Constructor<?> metaCtor = null;
            try {
                Class<?> pcClass = Class.forName("io.papermc.paper.command.brigadier.PaperCommands");
                Object pc = pcClass.getField("INSTANCE").get(null);
                Object dispatcher = pcClass.getMethod("getDispatcherInternal").invoke(pc);
                if (dispatcher != null) {
                    Object rootObj = dispatcher.getClass().getMethod("getRoot").invoke(dispatcher);
                    if (rootObj instanceof RootCommandNode<?> rn) {
                        paperRoot = rn;
                        metaField = CommandNode.class.getField("apiCommandMeta");
                        Class<?> metaClass = metaField.getType();
                        metaPluginMeta = metaClass.getMethod("pluginMeta");
                        metaAliases = metaClass.getMethod("aliases");
                        metaNamespace = metaClass.getMethod("helpCommandNamespace");
                        metaCtor = metaClass.getConstructor(
                                metaPluginMeta.getReturnType(),
                                String.class,
                                List.class,
                                String.class
                        );
                    }
                }
            } catch (Throwable ignored) {
                paperRoot = null;
            }

            List<String> missing = new ArrayList<>();
            List<String> mismatched = new ArrayList<>();
            for (Map.Entry<String, String> entry : commandDescriptions.entrySet()) {
                String key = entry.getKey();
                String desc = entry.getValue();
                boolean handled = false;

                org.bukkit.command.Command cmd = commandMap.getCommand(key);
                if (cmd != null) {
                    cmd.setDescription(desc);
                    handled = true;
                }

                if (paperRoot != null && metaField != null && metaCtor != null) {
                    CommandNode<?> node = paperRoot.getChild(key);
                    if (node != null) {
                        Object meta = metaField.get(node);
                        if (meta != null) {
                            Object newMeta = metaCtor.newInstance(
                                    metaPluginMeta.invoke(meta),
                                    desc,
                                    metaAliases.invoke(meta),
                                    metaNamespace.invoke(meta)
                            );
                            metaField.set(node, newMeta);
                            metaPatched++;
                            handled = true;
                        }
                    }
                }

                if (handled) {
                    patched++;
                    if (config.isBedrockCommandDebugTelemetry()) {
                        org.bukkit.command.Command fresh = commandMap.getCommand(key);
                        String actual = fresh != null ? fresh.getDescription() : "<null>";
                        if (!desc.equals(actual)) {
                            mismatched.add(key + "=\"" + actual + "\"");
                        }
                    }
                } else if (config.isBedrockCommandDebugTelemetry()) {
                    missing.add(key);
                }
            }
            plugin.getLogger().info("Patched " + patched + " command descriptions"
                    + (metaPatched > 0 ? " (" + metaPatched + " Paper apiCommandMeta)" : ""));
            if (config.isBedrockCommandDebugTelemetry() && (!missing.isEmpty() || !mismatched.isEmpty())) {
                plugin.getLogger().info("DescAudit CommandMap: missing=" + missing + " mismatched=" + mismatched);
            }
        } catch (Throwable ex) {
            plugin.getLogger().warning("Could not patch command descriptions: " + ex.getMessage());
        }
    }

    private synchronized void initNativeArgTypes() {
        if (argTypesInitialized) {
            return;
        }
        this.playerProfileArgType = unwrapNativeArgType(safeCreate(ArgumentTypes::playerProfiles, "playerProfiles"), "playerProfiles");
        this.messageArgType = unwrapNativeArgType(safeCreate(ArgumentTypes::signedMessage, "signedMessage"), "signedMessage");
        this.argTypesInitialized = true;
    }

    private ArgumentType<?> safeCreate(Supplier<ArgumentType<?>> supplier, String label) {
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

    private ArgumentType<?> messageType() {
        if (!argTypesInitialized) {
            initNativeArgTypes();
        }
        return messageArgType != null ? messageArgType : StringArgumentType.word();
    }

    /**
     * Reads EconomyShopGUI section files and Essentials info.txt.
     * Safe to run off the main thread.
     */
    public void refreshStaticLists() {
        refreshShopSections();
        refreshGuideChapters();
    }

    public void refreshBedrockPlayers() {
        if (!floodgatePresent) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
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
            serverWarps = BedrockCommandTreeBuilder.sanitizeNames(raw, BedrockCommandTreeBuilder.MAX_DYNAMIC_ITEMS, false);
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
        serverShopSections = BedrockCommandTreeBuilder.sanitizeNames(enabled, BedrockCommandTreeBuilder.MAX_DYNAMIC_ITEMS, false);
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
                    if (BedrockCommandTreeBuilder.SAFE_LITERAL.matcher(chapter).matches()) {
                        chapters.add(chapter);
                    }
                }
            }
        } catch (IOException ignored) {
        }
        guideChapters = BedrockCommandTreeBuilder.sanitizeNames(chapters, BedrockCommandTreeBuilder.MAX_DYNAMIC_ITEMS, false);
    }

    private boolean updatePlayerCaches(Player player) {
        UUID uuid = player.getUniqueId();
        boolean changed = false;

        if (essentials != null) {
            try {
                User user = essentials.getUser(player);
                List<String> newHomes = (user != null)
                        ? BedrockCommandTreeBuilder.sanitizeNames(user.getHomes(), BedrockCommandTreeBuilder.MAX_DYNAMIC_ITEMS, false)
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
                        ? BedrockCommandTreeBuilder.sanitizeNames(wps.keySet(), BedrockCommandTreeBuilder.MAX_DYNAMIC_ITEMS, false)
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
                updatePlayerCaches(online);
                online.updateCommands();
            }
        }, 40L);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        playerHomes.remove(uuid);
        playerWaypoints.remove(uuid);
        enrichLogCounts.remove(uuid);
        if (telemetry != null) {
            telemetry.clearPlayer(uuid);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onBedrockWpCaseNormalize(PlayerCommandPreprocessEvent event) {
        if (jwp == null) {
            return;
        }
        Player player = event.getPlayer();
        if (!isFloodgatePlayer(player.getUniqueId())) {
            return;
        }
        try {
            Map<String, Location> wps = jwp.getWaypointManager().getPlayerWaypoints(player);
            if (wps == null || wps.isEmpty()) {
                return;
            }
            String rewritten = rewriteWpWaypointCase(event.getMessage(), wps.keySet());
            if (rewritten != null) {
                event.setMessage(rewritten);
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Restores exact stored casing for /wp <activate|remove|share> <name> when a Bedrock
     * client sends a lowercased waypoint literal. Returns null when no rewrite is needed.
     */
    public static String rewriteWpWaypointCase(String message, Set<String> waypointKeys) {
        if (message == null || waypointKeys == null || waypointKeys.isEmpty()) {
            return null;
        }
        int len = message.length();
        int[][] spans = new int[3][2];
        int found = 0;
        int i = 0;
        while (i < len && found < 3) {
            while (i < len && Character.isWhitespace(message.charAt(i))) {
                i++;
            }
            if (i >= len) {
                break;
            }
            int start = i;
            while (i < len && !Character.isWhitespace(message.charAt(i))) {
                i++;
            }
            spans[found][0] = start;
            spans[found][1] = i;
            found++;
        }
        if (found < 3) {
            return null;
        }

        String rawCmd = message.substring(spans[0][0], spans[0][1]);
        if (!rawCmd.startsWith("/")) {
            return null;
        }
        String baseCmd = rawCmd.substring(1).toLowerCase(Locale.ROOT);
        int colon = baseCmd.indexOf(':');
        if (colon >= 0) {
            baseCmd = baseCmd.substring(colon + 1);
        }
        if (!baseCmd.equals("wp") && !baseCmd.equals("waypoint") && !baseCmd.equals("waypoints")) {
            return null;
        }

        String sub = message.substring(spans[1][0], spans[1][1]).toLowerCase(Locale.ROOT);
        if (!sub.equals("activate") && !sub.equals("remove") && !sub.equals("share")) {
            return null;
        }

        String typedName = message.substring(spans[2][0], spans[2][1]);
        if (waypointKeys.contains(typedName)) {
            return null;
        }
        for (String key : waypointKeys) {
            if (key != null && key.equalsIgnoreCase(typedName)) {
                return message.substring(0, spans[2][0]) + key + message.substring(spans[2][1]);
            }
        }
        return null;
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
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }
        Inventory top = event.getView().getTopInventory();
        if (top == null || top.getType() != InventoryType.CHEST) {
            return;
        }
        InventoryHolder holder = top.getHolder();
        if (holder instanceof BlockInventoryHolder || holder instanceof DoubleChest) {
            return;
        }
        if (holder != null && BackpackSortListener.BACKPACK_HOLDER_CLASS.equals(holder.getClass().getName())) {
            return;
        }
        scheduleCacheRefreshIfChanged(player, 5L);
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
        if (player.hasPermission("crossplaycore.commands.unfiltered")) {
            return;
        }

        boolean isBedrock = isFloodgatePlayer(player.getUniqueId());
        boolean isStaff = player.isOp()
                || player.hasPermission("group.mod")
                || player.hasPermission("group.admin");

        if (isBedrock || !isStaff) {
            commands.removeIf(cmd -> {
                String lower = cmd.toLowerCase(Locale.ROOT);
                if (curatedCommands.contains(lower)) {
                    return false;
                }
                return isBedrock || !javaOnlyCurated.contains(lower);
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
        if (!playerWaypoints.containsKey(uuid)) {
            updatePlayerCaches(player);
        }
        List<String> pinNames = getSafePinNames();
        List<String> homeNames = playerHomes.getOrDefault(uuid, Collections.emptyList());
        List<String> wpNames = playerWaypoints.getOrDefault(uuid, Collections.emptyList());
        List<String> warpNames = serverWarps;
        List<String> shopSections = serverShopSections;
        List<String> guides = guideChapters;

        List<String> presentNames = new ArrayList<>();
        Set<String> reservedEnumNames = new HashSet<>(curatedCommands);
        boolean sawMap = false;
        boolean sawBp = false;
        for (Object obj : root.getChildren()) {
            CommandNode<?> child = (CommandNode<?>) obj;
            String name = child.getName();
            String lower = name.toLowerCase(Locale.ROOT);
            reservedEnumNames.add(lower);
            if (lower.equals("map")) {
                sawMap = true;
            } else if (lower.equals("bp")) {
                sawBp = true;
            }
            if (treeBuilder.isEnrichedCommand(lower)) {
                presentNames.add(name);
            }
        }

        BedrockCommandTreeBuilder.EnumNameTracker enumTracker = treeBuilder.newEnumTracker(reservedEnumNames);
        Set<String> enrichedRoots = new LinkedHashSet<>();

        List<String> toBuild = new ArrayList<>(presentNames);
        if (!sawMap) {
            toBuild.add("map");
        }
        if (!sawBp) {
            toBuild.add("bp");
        }
        toBuild.sort((a, b) -> Integer.compare(treeBuilder.buildPriority(a), treeBuilder.buildPriority(b)));

        for (String originalName : toBuild) {
            String lower = originalName.toLowerCase(Locale.ROOT);
            LiteralCommandNode built = treeBuilder.buildCommandNode(
                    lower, enumTracker, pinNames, homeNames, wpNames, warpNames, shopSections, guides
            );
            if (built == null) {
                continue;
            }
            removeRootCommand(root, originalName);
            if (!originalName.equals(lower)) {
                removeRootCommand(root, lower);
            }
            root.addChild(built);
            enrichedRoots.add(lower);
        }

        int sendNum = enrichLogCounts.computeIfAbsent(uuid, k -> new AtomicInteger()).incrementAndGet();
        if (sendNum <= 3) {
            BedrockCommandTreeBuilder.AuditResult audit = treeBuilder.auditTree(root, enrichedRoots);
            boolean hasIssue = audit.monotonicViolations > 0
                    || audit.enumCollisions > 0
                    || audit.uppercaseLiterals > 0;
            if (hasIssue || config.isBedrockCommandDebugTelemetry()) {
                int totalRoot = root.getChildren().size();
                String summary = "Bedrock command tree #" + sendNum + " for " + player.getName()
                        + ": " + totalRoot + " commands (" + enrichedRoots.size() + " enriched"
                        + ", /map=" + (sawMap ? "native" : "injected")
                        + ", /bp=" + (sawBp ? "native" : "injected")
                        + ", wpCount=" + wpNames.size()
                        + ", monotonicViolations=" + audit.monotonicViolations
                        + ", enumCollisions=" + audit.enumCollisions
                        + ", uppercaseLiterals=" + audit.uppercaseLiterals
                        + ", wtp=" + childCount(root, "wtp")
                        + ", ah=" + childCount(root, "ah")
                        + ", pin=" + childCount(root, "pin")
                        + ", nav=" + childCount(root, "nav")
                        + ", wp=" + childCount(root, "wp")
                        + ", market=" + childCount(root, "market")
                        + ")";
                if (hasIssue) {
                    plugin.getLogger().warning(summary + " details=" + audit.details);
                } else {
                    plugin.getLogger().info(summary);
                }
            }
        }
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
        return BedrockCommandTreeBuilder.sanitizeNames(raw, BedrockCommandTreeBuilder.MAX_DYNAMIC_ITEMS, true);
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
