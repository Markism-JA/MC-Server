package com.crossplaysmp.core.bedrock;

import com.crossplaysmp.core.CrossplayCorePlugin;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Strictly read-only reflective observer for Geyser's ServerDefineCommandsEvent.
 * Only hooked when bedrock.commands.debug-telemetry is true in config.yml.
 */
final class GeyserCommandTelemetry {
    private static final List<String> WATCHLIST = List.of(
            "emf", "ah", "trade", "qs", "dq", "bp", "bolt", "graves", "recipe",
            "map", "wtp", "nav", "pin", "wp", "market"
    );
    private static final Set<String> DETAIL_CMDS = Set.of(
            "emf", "ah", "trade", "qs", "dq", "bolt", "graves", "recipe"
    );

    private final CrossplayCorePlugin plugin;
    private final ConcurrentHashMap<UUID, AtomicInteger> logCounts = new ConcurrentHashMap<>();

    private volatile Object eventBus;
    private volatile Object eventRegistrar;
    private volatile Method infoNameMethod;
    private volatile Method infoDescriptionMethod;
    private volatile Method infoParamDataMethod;
    private volatile Method overloadGetOverloadsMethod;
    private volatile Method paramGetNameMethod;
    private volatile Method paramIsOptionalMethod;
    private volatile Method paramGetEnumDataMethod;
    private volatile Method paramGetTypeMethod;
    private volatile Method enumGetNameMethod;
    private volatile Method enumGetValuesMethod;
    private volatile Method enumIsSoftMethod;

    GeyserCommandTelemetry(CrossplayCorePlugin plugin) {
        this.plugin = plugin;
    }

    void hook() {
        if (!plugin.getServer().getPluginManager().isPluginEnabled("Geyser-Spigot")) {
            return;
        }
        try {
            Class<?> apiClass = Class.forName("org.geysermc.geyser.api.GeyserApi");
            Object api = apiClass.getMethod("api").invoke(null);
            if (api == null) {
                return;
            }
            Object bus = apiClass.getMethod("eventBus").invoke(api);
            Class<?> registrarClass = Class.forName("org.geysermc.geyser.api.event.EventRegistrar");
            Object registrar = registrarClass.getMethod("of", Object.class).invoke(null, plugin);
            Class<?> eventClass = Class.forName("org.geysermc.geyser.api.event.java.ServerDefineCommandsEvent");

            Method subscribeMethod = null;
            for (Method m : bus.getClass().getMethods()) {
                if (m.getName().equals("subscribe") && m.getParameterCount() == 3) {
                    Class<?>[] pt = m.getParameterTypes();
                    if (pt[1] == Class.class && pt[2] == Consumer.class) {
                        subscribeMethod = m;
                        break;
                    }
                }
            }
            if (subscribeMethod == null) {
                plugin.getLogger().warning("Could not locate Geyser EventBus.subscribe method for command telemetry");
                return;
            }
            Consumer<Object> listener = this::onDefineCommands;
            subscribeMethod.invoke(bus, registrar, eventClass, listener);
            this.eventBus = bus;
            this.eventRegistrar = registrar;
            plugin.getLogger().info("Hooked Geyser ServerDefineCommandsEvent for Bedrock command telemetry");
        } catch (Throwable ex) {
            plugin.getLogger().warning("Could not hook Geyser ServerDefineCommandsEvent: "
                    + ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
    }

    void clearPlayer(UUID uuid) {
        if (uuid != null) {
            logCounts.remove(uuid);
        }
    }

    void shutdown() {
        Object bus = this.eventBus;
        Object reg = this.eventRegistrar;
        this.eventBus = null;
        this.eventRegistrar = null;
        logCounts.clear();
        if (bus != null && reg != null) {
            try {
                for (Method m : bus.getClass().getMethods()) {
                    if (m.getName().equals("unregisterAll") && m.getParameterCount() == 1) {
                        m.invoke(bus, reg);
                        break;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private void onDefineCommands(Object event) {
        try {
            Object conn = event.getClass().getMethod("connection").invoke(event);
            String playerName = conn != null ? String.valueOf(conn.getClass().getMethod("name").invoke(conn)) : "unknown";
            UUID key = resolveConnectionKey(conn, playerName);
            int seq = logCounts.computeIfAbsent(key, k -> new AtomicInteger()).incrementAndGet();
            if (seq > 4) {
                return;
            }

            Object commandsObj = event.getClass().getMethod("commands").invoke(event);
            if (!(commandsObj instanceof Collection<?> commands)) {
                return;
            }

            Map<String, String> watched = new LinkedHashMap<>();
            for (String w : WATCHLIST) {
                watched.put(w, w + ":MISSING");
            }
            List<String> detailParts = new ArrayList<>();
            List<String> watchedDescs = new ArrayList<>();
            List<String> blankDescs = new ArrayList<>();
            List<String> zeroOvCmds = new ArrayList<>();
            Set<Object> distinctHardEnums = new HashSet<>();
            Set<Object> distinctSoftEnums = new HashSet<>();
            Set<String> allEnumVals = new HashSet<>();
            Set<String> upperEnumVals = new LinkedHashSet<>();
            Set<String> underscoreEnumVals = new LinkedHashSet<>();

            for (Object info : commands) {
                if (info == null) {
                    continue;
                }
                Method nameM = infoNameMethod;
                Method descM = infoDescriptionMethod;
                Method paramDataM = infoParamDataMethod;
                if (nameM == null || !nameM.getDeclaringClass().isInstance(info)) {
                    nameM = info.getClass().getMethod("name");
                    nameM.setAccessible(true);
                    infoNameMethod = nameM;
                }
                if (descM == null || !descM.getDeclaringClass().isInstance(info)) {
                    descM = info.getClass().getMethod("description");
                    descM.setAccessible(true);
                    infoDescriptionMethod = descM;
                }
                if (paramDataM == null || !paramDataM.getDeclaringClass().isInstance(info)) {
                    paramDataM = info.getClass().getDeclaredMethod("paramData");
                    paramDataM.setAccessible(true);
                    infoParamDataMethod = paramDataM;
                }
                String cmdName = String.valueOf(nameM.invoke(info));
                String cmdDesc = descM.invoke(info) != null ? String.valueOf(descM.invoke(info)) : "";
                if (cmdDesc.isBlank()) {
                    blankDescs.add(cmdName);
                }
                if (watched.containsKey(cmdName)) {
                    watchedDescs.add(cmdName + "=\"" + cmdDesc + "\"");
                }
                Object[] overloads = (Object[]) paramDataM.invoke(info);
                if (overloads == null) {
                    overloads = new Object[0];
                }
                if (overloads.length == 0) {
                    zeroOvCmds.add(cmdName);
                }

                boolean isWatched = watched.containsKey(cmdName);
                boolean isDetail = DETAIL_CMDS.contains(cmdName);
                StringBuilder cmdOvsSb = isWatched ? new StringBuilder() : null;
                List<String> cmdDetails = isDetail ? new ArrayList<>() : null;

                for (int oi = 0; oi < overloads.length; oi++) {
                    Object ov = overloads[oi];
                    if (ov == null) {
                        continue;
                    }
                    Method getOvsM = overloadGetOverloadsMethod;
                    if (getOvsM == null || !getOvsM.getDeclaringClass().isInstance(ov)) {
                        getOvsM = ov.getClass().getMethod("getOverloads");
                        overloadGetOverloadsMethod = getOvsM;
                    }
                    Object[] params = (Object[]) getOvsM.invoke(ov);
                    if (params == null) {
                        continue;
                    }
                    if (cmdOvsSb != null && oi > 0) {
                        cmdOvsSb.append(" / ");
                    }
                    for (int pi = 0; pi < params.length; pi++) {
                        Object p = params[pi];
                        if (p == null) {
                            continue;
                        }
                        if (paramGetNameMethod == null || !paramGetNameMethod.getDeclaringClass().isInstance(p)) {
                            paramGetNameMethod = p.getClass().getMethod("getName");
                            paramIsOptionalMethod = p.getClass().getMethod("isOptional");
                            paramGetEnumDataMethod = p.getClass().getMethod("getEnumData");
                            paramGetTypeMethod = p.getClass().getMethod("getType");
                        }
                        String pName = String.valueOf(paramGetNameMethod.invoke(p));
                        boolean opt = Boolean.TRUE.equals(paramIsOptionalMethod.invoke(p));
                        Object enumData = paramGetEnumDataMethod.invoke(p);
                        Object pType = paramGetTypeMethod.invoke(p);

                        if (enumData != null) {
                            if (enumGetValuesMethod == null || !enumGetValuesMethod.getDeclaringClass().isInstance(enumData)) {
                                enumGetNameMethod = enumData.getClass().getMethod("getName");
                                enumGetValuesMethod = enumData.getClass().getMethod("getValues");
                                enumIsSoftMethod = enumData.getClass().getMethod("isSoft");
                            }
                            String enName = String.valueOf(enumGetNameMethod.invoke(enumData));
                            boolean isSoft = Boolean.TRUE.equals(enumIsSoftMethod.invoke(enumData));
                            @SuppressWarnings("unchecked")
                            Map<String, ?> values = (Map<String, ?>) enumGetValuesMethod.invoke(enumData);
                            int valCount = values != null ? values.size() : 0;
                            if (isSoft) {
                                distinctSoftEnums.add(enumData);
                            } else {
                                distinctHardEnums.add(enumData);
                                if (values != null) {
                                    for (String v : values.keySet()) {
                                        allEnumVals.add(v);
                                        if (BedrockCommandTreeBuilder.hasUppercase(v)) {
                                            upperEnumVals.add(v);
                                        }
                                        if (v.indexOf('_') >= 0) {
                                            underscoreEnumVals.add(v);
                                        }
                                    }
                                }
                            }
                            if (cmdOvsSb != null) {
                                if (pi > 0) cmdOvsSb.append(',');
                                cmdOvsSb.append(pName).append(opt ? '?' : '!').append(isSoft ? 'S' : 'H').append('(').append(valCount).append(')');
                            }
                            if (cmdDetails != null) {
                                List<String> sample = new ArrayList<>();
                                if (values != null) {
                                    for (String v : values.keySet()) {
                                        sample.add(v);
                                        if (sample.size() >= 6) break;
                                    }
                                }
                                cmdDetails.add("ov" + oi + "[" + pi + "]=" + pName + ":"
                                        + (isSoft ? "soft" : "hard") + "(" + enName + ")=" + sample);
                            }
                        } else if (cmdOvsSb != null) {
                            if (pi > 0) cmdOvsSb.append(',');
                            cmdOvsSb.append(pName).append(opt ? '?' : '!').append(':').append(pType);
                        }
                    }
                }
                if (cmdOvsSb != null) {
                    watched.put(cmdName, cmdName + ":" + overloads.length + "[" + cmdOvsSb + "]");
                }
                if (cmdDetails != null) {
                    detailParts.add("/" + cmdName + " " + String.join(" ", cmdDetails));
                }
            }

            StringBuilder tail = new StringBuilder();
            for (String entry : watched.values()) {
                if (tail.length() > 0) tail.append(' ');
                tail.append(entry);
            }
            plugin.getLogger().info("Geyser AvailableCommands #" + seq + " for " + playerName
                    + ": " + commands.size() + " cmds, "
                    + distinctHardEnums.size() + " hardEnums, "
                    + distinctSoftEnums.size() + " softEnums, "
                    + allEnumVals.size() + " hardVals, "
                    + "upperHard=" + upperEnumVals.size()
                    + (upperEnumVals.isEmpty() ? "" : "(" + upperEnumVals.stream().limit(5).toList() + ")")
                    + ", underHard=" + underscoreEnumVals.size()
                    + (underscoreEnumVals.isEmpty() ? "" : "(" + underscoreEnumVals.stream().limit(5).toList() + ")")
                    + ", zeroOvs=" + zeroOvCmds
                    + " | " + tail);
            if (!detailParts.isEmpty()) {
                plugin.getLogger().info("Geyser EnumDetails #" + seq + " for " + playerName
                        + ": " + String.join(" || ", detailParts));
            }
            plugin.getLogger().info("Geyser DescAudit #" + seq + " for " + playerName
                    + ": blank=" + blankDescs
                    + " | " + String.join(", ", watchedDescs));
        } catch (Throwable ex) {
            plugin.getLogger().warning("Geyser command telemetry error: "
                    + ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
    }

    private UUID resolveConnectionKey(Object conn, String playerName) {
        if (conn != null) {
            try {
                Object uuidObj = conn.getClass().getMethod("javaUuid").invoke(conn);
                if (uuidObj instanceof UUID u) {
                    return u;
                }
            } catch (Throwable ignored) {
            }
            try {
                Object xuidObj = conn.getClass().getMethod("xuid").invoke(conn);
                if (xuidObj != null) {
                    return UUID.nameUUIDFromBytes(("xuid:" + xuidObj).getBytes(StandardCharsets.UTF_8));
                }
            } catch (Throwable ignored) {
            }
        }
        return UUID.nameUUIDFromBytes(("name:" + playerName).getBytes(StandardCharsets.UTF_8));
    }
}
