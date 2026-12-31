package com.crossplaysmp.core;

import com.crossplaysmp.core.bedrock.BedrockCommandEnhancer;
import com.crossplaysmp.core.bedrock.BedrockCommandTreeBuilder;
import com.crossplaysmp.core.compat.SpawnerLightControlListener;
import com.crossplaysmp.core.compat.TimberSurgeAbility;
import com.crossplaysmp.core.pins.PublicPinStore;
import com.crossplaysmp.core.ux.CrossplayExpansion;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.cloudburstmc.protocol.bedrock.codec.BedrockCodecHelper;
import org.cloudburstmc.protocol.bedrock.codec.v2259.Bedrock_v2259;
import org.cloudburstmc.protocol.bedrock.data.command.CommandData;
import org.cloudburstmc.protocol.bedrock.data.command.CommandEnumConstraint;
import org.cloudburstmc.protocol.bedrock.data.command.CommandEnumData;
import org.cloudburstmc.protocol.bedrock.data.command.CommandOverloadData;
import org.cloudburstmc.protocol.bedrock.data.command.CommandParamData;
import org.cloudburstmc.protocol.bedrock.data.command.CommandPermission;
import org.cloudburstmc.protocol.bedrock.packet.AvailableCommandsPacket;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.translator.protocol.java.JavaCommandsTranslator;
import org.geysermc.mcprotocollib.protocol.data.game.command.CommandNode;
import org.geysermc.mcprotocollib.protocol.data.game.command.CommandParser;
import org.geysermc.mcprotocollib.protocol.data.game.command.CommandType;
import org.geysermc.mcprotocollib.protocol.data.game.command.properties.CommandProperties;
import org.geysermc.mcprotocollib.protocol.data.game.command.properties.StringProperties;

import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Automated offline verification suite for CrossplayCore:
 *  1) Config defaults loaded from resources/config.yml
 *  2) Geyser Bedrock_v2259.CODEC AvailableCommandsPacket round-trip across 3 player scenarios
 *  3) /wp lowercased waypoint case-restoration rewrite rules
 *  4) PublicPinStore reserved-name and portal-hint sanity checks
 */
public final class CrossplayCoreTestRunner {
    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) throws Exception {
        File configFile = args.length > 0
                ? new File(args[0])
                : new File("resources/config.yml");
        if (!configFile.isFile()) {
            throw new IllegalArgumentException("Config file not found: " + configFile.getAbsolutePath());
        }

        CrossplayCoreConfig config = testConfigDefaults(configFile);
        testGeyserRoundTrips(config);
        testWpCaseRewrite();
        testPinStoreSanity();
        testArmorRating();
        testSpawnerLightControl();
        testTimberSurge();

        System.out.println("\n=== Test Summary: " + passed + " passed, " + failed + " failed ===");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void assertTrue(String name, boolean condition, String detail) {
        if (condition) {
            passed++;
            System.out.println("[PASS] " + name);
        } else {
            failed++;
            System.err.println("[FAIL] " + name + (detail != null ? " — " + detail : ""));
        }
    }

    private static void assertEquals(String name, Object expected, Object actual) {
        assertTrue(name, Objects.equals(expected, actual), "expected=" + expected + " actual=" + actual);
    }

    private static CrossplayCoreConfig testConfigDefaults(File configFile) {
        System.out.println("=== 1. Config Defaults ===");
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(configFile);
        CrossplayCoreConfig cfg = CrossplayCoreConfig.fromYaml(yml);

        assertEquals("map.host default", "csmp.shares.zrok.io", cfg.getMapHost());
        assertEquals("map.url derived", "https://csmp.shares.zrok.io", cfg.getMapUrl());
        assertEquals("wtp.cost default", 200.0, cfg.getWtpCost());
        assertEquals("wtp.warmup-seconds default", 5, cfg.getWtpWarmupSeconds());
        assertEquals("wtp.cooldown-seconds default", 30, cfg.getWtpCooldownSeconds());
        assertEquals("pins.max-per-player default", 10, cfg.getMaxPinsPerPlayer());
        assertEquals("spawners.light-deactivate.enabled default", true, cfg.isSpawnerLightDeactivateEnabled());
        assertEquals("spawners.light-deactivate.min-block-light default", 8, cfg.getSpawnerDeactivateMinBlockLight());
        assertEquals("spawners.light-deactivate.skip-light-requiring-animals default", true, cfg.isSpawnerSkipLightRequiringAnimals());
        assertEquals("squaremap.debounce-ticks default", 40L, cfg.getSquaremapDebounceTicks());
        assertEquals("squaremap.fallback-refresh-seconds default", 120, cfg.getSquaremapFallbackRefreshSeconds());
        assertEquals("bedrock.nav-arrow.interval-ticks default", 4L, cfg.getBedrockNavIntervalTicks());
        assertEquals("bedrock.commands.debug-telemetry default", false, cfg.isBedrockCommandDebugTelemetry());
        assertTrue("curated commands >= 66", cfg.getCuratedCommands().size() >= 66,
                "actual=" + cfg.getCuratedCommands().size());
        assertTrue("java-only contains login", cfg.getJavaOnlyCuratedCommands().contains("login"),
                "actual=" + cfg.getJavaOnlyCuratedCommands());
        assertTrue("descriptions >= 75", cfg.getCommandDescriptions().size() >= 75,
                "actual=" + cfg.getCommandDescriptions().size());
        return cfg;
    }

    private static void testGeyserRoundTrips(CrossplayCoreConfig cfg) throws Exception {
        System.out.println("\n=== 2. Geyser Bedrock_v2259.CODEC Round-Trip ===");
        BedrockCommandTreeBuilder builder = new BedrockCommandTreeBuilder(
                cfg.getCuratedCommands(),
                StringArgumentType::word,
                StringArgumentType::word
        );

        List<String> rawPins = List.of("nether_first_portal", "sandything");
        List<String> rawWps = List.of(
                "blaze_spawn0", "blaze_spawn1", "CaveSpider_Spawner0", "desert0",
                "far_away", "Hallway_Base", "nether_fortress0", "nether_fortress1",
                "nether_portal0", "nether_warts", "Zombie_Spawner1"
        );
        List<String> shops = List.of(
                "building", "combat", "decoration", "farming", "magic",
                "misc", "mobs", "music", "resources", "storage"
        );
        List<String> guides = List.of("claims", "economy", "mobile", "nav", "qol", "skills", "vip");

        List<String> pins = BedrockCommandTreeBuilder.sanitizeNames(rawPins, BedrockCommandTreeBuilder.MAX_DYNAMIC_ITEMS, true);
        List<String> wps = BedrockCommandTreeBuilder.sanitizeNames(rawWps, BedrockCommandTreeBuilder.MAX_DYNAMIC_ITEMS, false);

        runGeyserScenario("Scenario A (markyy Packet #1)", builder, pins, List.of(), List.of(), List.of(), shops, guides);
        runGeyserScenario("Scenario B (markyy Packet #2)", builder, pins, List.of(), wps, List.of(), shops, guides);
        runGeyserScenario("Scenario C (empty player)", builder, List.of(), List.of(), List.of(), List.of(), shops, guides);
    }

    private static void runGeyserScenario(
            String label,
            BedrockCommandTreeBuilder builder,
            List<String> pins,
            List<String> homes,
            List<String> wps,
            List<String> warps,
            List<String> shops,
            List<String> guides
    ) throws Exception {
        Set<String> curated = builder.getCuratedCommands();
        Set<String> reserved = new HashSet<>(curated);
        BedrockCommandTreeBuilder.EnumNameTracker tracker = builder.newEnumTracker(reserved);

        List<String> toBuild = new ArrayList<>();
        for (String c : curated) {
            if (builder.isEnrichedCommand(c)) {
                toBuild.add(c);
            }
        }
        toBuild.sort((a, b) -> Integer.compare(builder.buildPriority(a), builder.buildPriority(b)));

        List<CommandNode> mcNodes = new ArrayList<>();
        List<Integer> rootChildren = new ArrayList<>();
        mcNodes.add(null);

        Map<String, Integer> cmdToIdx = new LinkedHashMap<>();
        for (String cmd : toBuild) {
            LiteralCommandNode<?> built = builder.buildCommandNode(cmd, tracker, pins, homes, wps, warps, shops, guides);
            int idx = addMcNode(mcNodes, built);
            rootChildren.add(idx);
            cmdToIdx.put(cmd, idx);
        }
        mcNodes.set(0, new CommandNode(
                CommandType.ROOT, false, false,
                rootChildren.stream().mapToInt(i -> i).toArray(),
                OptionalInt.empty(), null, null, null, null
        ));

        CommandNode[] nodeArr = mcNodes.toArray(new CommandNode[0]);
        Method getParams = JavaCommandsTranslator.class.getDeclaredMethod(
                "getParams", GeyserSession.class, CommandNode.class, CommandNode[].class
        );
        getParams.setAccessible(true);

        AvailableCommandsPacket pkt = new AvailableCommandsPacket();
        int monotonicViolations = 0;
        int uppercaseEnumValues = 0;
        int enumCollisions = 0;
        Map<String, Set<String>> enumMap = new HashMap<>();
        Set<String> distinctEnumValues = new LinkedHashSet<>();

        for (Map.Entry<String, Integer> e : cmdToIdx.entrySet()) {
            String cmd = e.getKey();
            CommandOverloadData[] ovs = (CommandOverloadData[]) getParams.invoke(null, null, nodeArr[e.getValue()], nodeArr);
            Map<String, Set<CommandEnumConstraint>> aliases = new LinkedHashMap<>();
            aliases.put(cmd, EnumSet.of(CommandEnumConstraint.ALLOW_ALIASES));
            CommandEnumData aliasEnum = new CommandEnumData(cmd + "Aliases", aliases, false);
            pkt.getCommands().add(new CommandData(
                    cmd, "desc", Set.of(CommandData.Flag.NOT_CHEAT), CommandPermission.ANY, aliasEnum, List.of(), ovs
            ));

            for (CommandOverloadData ov : ovs) {
                boolean seenOpt = false;
                for (CommandParamData p : ov.getOverloads()) {
                    if (p.isOptional()) {
                        seenOpt = true;
                    } else if (seenOpt) {
                        monotonicViolations++;
                    }
                    if (p.getEnumData() != null) {
                        CommandEnumData ed = p.getEnumData();
                        String enKey = ed.getName().toLowerCase(Locale.ROOT);
                        Set<String> vals = new LinkedHashSet<>(ed.getValues().keySet());
                        Set<String> prev = enumMap.putIfAbsent(enKey, vals);
                        if (prev != null && !prev.equals(vals)) {
                            enumCollisions++;
                        }
                        for (String v : vals) {
                            distinctEnumValues.add(v);
                            if (BedrockCommandTreeBuilder.hasUppercase(v)) {
                                uppercaseEnumValues++;
                            }
                        }
                    }
                }
            }
        }
        distinctEnumValues.addAll(curated);

        ByteBuf buf = Unpooled.buffer();
        BedrockCodecHelper helper = Bedrock_v2259.CODEC.createHelper();
        Bedrock_v2259.CODEC.tryEncode(helper, buf, pkt);
        int encodedBytes = buf.readableBytes();
        int pktId = Bedrock_v2259.CODEC.getPacketDefinition(AvailableCommandsPacket.class).getId();
        AvailableCommandsPacket decoded = (AvailableCommandsPacket) Bedrock_v2259.CODEC.tryDecode(helper, buf, pktId);
        int roundTripCmds = decoded.getCommands().size();
        buf.release();

        boolean ok = monotonicViolations == 0
                && enumCollisions == 0
                && uppercaseEnumValues == 0
                && distinctEnumValues.size() < 256
                && roundTripCmds == pkt.getCommands().size();

        assertTrue(label, ok,
                "cmds=" + pkt.getCommands().size()
                        + " roundTrip=" + roundTripCmds
                        + " encodedBytes=" + encodedBytes
                        + " enumVals=" + distinctEnumValues.size()
                        + " monotonic=" + monotonicViolations
                        + " enumCollisions=" + enumCollisions
                        + " upperVals=" + uppercaseEnumValues);
    }

    private static void testWpCaseRewrite() {
        System.out.println("\n=== 3. /wp Case Normalization ===");
        Set<String> keys = new LinkedHashSet<>(List.of("CaveSpider_Spawner0", "Hallway_Base", "Zombie_Spawner1"));

        assertEquals("wp activate lowercase",
                "/wp activate CaveSpider_Spawner0",
                BedrockCommandEnhancer.rewriteWpWaypointCase("/wp activate cavespider_spawner0", keys));
        assertEquals("wp share lowercase with trailing arg",
                "/wp share Hallway_Base friend",
                BedrockCommandEnhancer.rewriteWpWaypointCase("/wp share hallway_base friend", keys));
        assertEquals("wp remove lowercase",
                "/wp remove Zombie_Spawner1",
                BedrockCommandEnhancer.rewriteWpWaypointCase("/wp remove zombie_spawner1", keys));
        assertEquals("namespaced wp activate",
                "/crossplaycore:wp activate CaveSpider_Spawner0",
                BedrockCommandEnhancer.rewriteWpWaypointCase("/crossplaycore:wp activate cavespider_spawner0", keys));
        assertEquals("exact case no-op",
                null,
                BedrockCommandEnhancer.rewriteWpWaypointCase("/wp activate CaveSpider_Spawner0", keys));
        assertEquals("wp set no-op",
                null,
                BedrockCommandEnhancer.rewriteWpWaypointCase("/wp set MyNewBase", keys));
        assertEquals("waypoints activate lowercase",
                "/waypoints activate CaveSpider_Spawner0",
                BedrockCommandEnhancer.rewriteWpWaypointCase("/waypoints activate cavespider_spawner0", keys));
        assertEquals("wtp no-op",
                null,
                BedrockCommandEnhancer.rewriteWpWaypointCase("/wtp cavespider_spawner0", keys));
    }

    private static void testPinStoreSanity() {
        System.out.println("\n=== 4. PublicPinStore Sanity ===");
        assertTrue("RESERVED_NAMES includes list/off/remove/set",
                PublicPinStore.RESERVED_NAMES.containsAll(List.of("list", "off", "remove", "set")),
                "actual=" + PublicPinStore.RESERVED_NAMES);
        assertEquals("linkedPortalHint null world", "", PublicPinStore.linkedPortalHint(null, 0, 0));
    }

    private static void testArmorRating() {
        System.out.println("\n=== 5. Armor Rating (ARM) ===");
        assertEquals("unarmored", 0, CrossplayExpansion.computeArmorRating(0, 0, 0, -1, 0));
        assertEquals("full iron", 15, CrossplayExpansion.computeArmorRating(15, 0, 0, -1, 0));
        assertEquals("full diamond", 24, CrossplayExpansion.computeArmorRating(20, 8, 0, -1, 0));
        assertEquals("full netherite", 26, CrossplayExpansion.computeArmorRating(20, 12, 0, -1, 0));
        assertEquals("full netherite + prot IV", 42, CrossplayExpansion.computeArmorRating(20, 12, 16, -1, 0));
        assertEquals("full netherite + prot IV + 50 toughness", 92, CrossplayExpansion.computeArmorRating(20, 12, 16, -1, 50));
        assertEquals("full netherite + prot IV + resistance I", 47, CrossplayExpansion.computeArmorRating(20, 12, 16, 0, 0));
        assertEquals("unarmored + resistance I", 5, CrossplayExpansion.computeArmorRating(0, 0, 0, 0, 0));
        assertEquals("unarmored + resistance II", 10, CrossplayExpansion.computeArmorRating(0, 0, 0, 1, 0));
        assertEquals("unarmored + resistance V", 25, CrossplayExpansion.computeArmorRating(0, 0, 0, 4, 0));
        assertEquals("negative inputs clamped to 0", 0, CrossplayExpansion.computeArmorRating(-5, -2, -3, -1, -10));
    }

    private static void testSpawnerLightControl() {
        System.out.println("\n=== 6. Spawner Light Control ===");
        assertEquals("block light 0 stays active", false, SpawnerLightControlListener.shouldDeactivate(0, 8));
        assertEquals("block light 6 (redstone torch) stays active", false, SpawnerLightControlListener.shouldDeactivate(6, 8));
        assertEquals("block light 7 stays active", false, SpawnerLightControlListener.shouldDeactivate(7, 8));
        assertEquals("block light 8 deactivates", true, SpawnerLightControlListener.shouldDeactivate(8, 8));
        assertEquals("block light 13 (torch) deactivates", true, SpawnerLightControlListener.shouldDeactivate(13, 8));
        assertEquals("block light 14 (redstone lamp) deactivates", true, SpawnerLightControlListener.shouldDeactivate(14, 8));

        assertEquals("ZOMBIE not skipped", false, SpawnerLightControlListener.isLightRequiringAnimal(EntityType.ZOMBIE));
        assertEquals("BLAZE not skipped", false, SpawnerLightControlListener.isLightRequiringAnimal(EntityType.BLAZE));
        assertEquals("IRON_GOLEM not skipped", false, SpawnerLightControlListener.isLightRequiringAnimal(EntityType.IRON_GOLEM));
        assertEquals("MAGMA_CUBE not skipped", false, SpawnerLightControlListener.isLightRequiringAnimal(EntityType.MAGMA_CUBE));
        assertEquals("AXOLOTL not skipped", false, SpawnerLightControlListener.isLightRequiringAnimal(EntityType.AXOLOTL));
        assertEquals("STRIDER not skipped", false, SpawnerLightControlListener.isLightRequiringAnimal(EntityType.STRIDER));
        assertEquals("COW skipped", true, SpawnerLightControlListener.isLightRequiringAnimal(EntityType.COW));
        assertEquals("SHEEP skipped", true, SpawnerLightControlListener.isLightRequiringAnimal(EntityType.SHEEP));
        assertEquals("CHICKEN skipped", true, SpawnerLightControlListener.isLightRequiringAnimal(EntityType.CHICKEN));
    }

    private static void testTimberSurge() {
        System.out.println("\n=== 7. Timber Surge Mana Ability ===");
        assertEquals("WOODEN_AXE is axe", true, TimberSurgeAbility.isAxe(Material.WOODEN_AXE));
        assertEquals("DIAMOND_AXE is axe", true, TimberSurgeAbility.isAxe(Material.DIAMOND_AXE));
        assertEquals("NETHERITE_AXE is axe", true, TimberSurgeAbility.isAxe(Material.NETHERITE_AXE));
        assertEquals("DIAMOND_PICKAXE not axe", false, TimberSurgeAbility.isAxe(Material.DIAMOND_PICKAXE));
        assertEquals("DIAMOND_SWORD not axe", false, TimberSurgeAbility.isAxe(Material.DIAMOND_SWORD));
        assertEquals("AIR not axe", false, TimberSurgeAbility.isAxe(Material.AIR));
        assertEquals("null not axe", false, TimberSurgeAbility.isAxe(null));
        assertEquals("duration 5.0 -> 5", 5, TimberSurgeAbility.computeDurationSeconds(5.0));
        assertEquals("duration 0.0 -> 1", 1, TimberSurgeAbility.computeDurationSeconds(0.0));
        assertEquals("cooldown 180.0 -> 180", 180, TimberSurgeAbility.computeCooldownSeconds(180.0));
        assertEquals("cooldown 10.0 -> 30", 30, TimberSurgeAbility.computeCooldownSeconds(10.0));
    }

    private static int addMcNode(List<CommandNode> list, com.mojang.brigadier.tree.CommandNode<?> n) {
        int myIdx = list.size();
        list.add(null);
        List<Integer> cIdxs = new ArrayList<>();
        for (com.mojang.brigadier.tree.CommandNode<?> c : n.getChildren()) {
            cIdxs.add(addMcNode(list, c));
        }
        boolean exec = n.getCommand() != null;
        int[] arr = cIdxs.stream().mapToInt(i -> i).toArray();
        if (n instanceof LiteralCommandNode<?> lit) {
            list.set(myIdx, new CommandNode(CommandType.LITERAL, exec, false, arr, OptionalInt.empty(), lit.getLiteral(), null, null, null));
        } else if (n instanceof ArgumentCommandNode<?, ?> arg) {
            CommandParser parser = CommandParser.STRING;
            CommandProperties props = StringProperties.SINGLE_WORD;
            if (arg.getType() instanceof IntegerArgumentType) {
                parser = CommandParser.INTEGER;
                props = null;
            } else if (arg.getType() instanceof DoubleArgumentType) {
                parser = CommandParser.DOUBLE;
                props = null;
            } else if (arg.getName().equals("player")) {
                parser = CommandParser.GAME_PROFILE;
                props = null;
            } else if (arg.getName().equals("message")) {
                parser = CommandParser.MESSAGE;
                props = null;
            }
            list.set(myIdx, new CommandNode(CommandType.ARGUMENT, exec, false, arr, OptionalInt.empty(), arg.getName(), parser, props, null));
        }
        return myIdx;
    }
}
