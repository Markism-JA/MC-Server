package com.crossplaysmp.core;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Immutable typed view of CrossplayCore's config.yml with safe defaults and clamping.
 */
public final class CrossplayCoreConfig {
    private static final String DEFAULT_MAP_HOST = "csmp.shares.zrok.io";
    private static final double DEFAULT_WTP_COST = 200.0;
    private static final int DEFAULT_WTP_WARMUP_SECONDS = 5;
    private static final int DEFAULT_WTP_COOLDOWN_SECONDS = 30;
    private static final int DEFAULT_MAX_PINS_PER_PLAYER = 10;
    private static final int DEFAULT_SQUAREMAP_DEBOUNCE_TICKS = 40;
    private static final int DEFAULT_SQUAREMAP_FALLBACK_SECONDS = 120;
    private static final int DEFAULT_BEDROCK_NAV_INTERVAL_TICKS = 4;

    private final String mapHost;
    private final String mapUrl;
    private final double wtpCost;
    private final int wtpWarmupSeconds;
    private final int wtpCooldownSeconds;
    private final int maxPinsPerPlayer;
    private final long squaremapDebounceTicks;
    private final int squaremapFallbackRefreshSeconds;
    private final long bedrockNavIntervalTicks;
    private final boolean bedrockCommandDebugTelemetry;
    private final Set<String> curatedCommands;
    private final Set<String> javaOnlyCuratedCommands;
    private final Map<String, String> commandDescriptions;

    private CrossplayCoreConfig(
            String mapHost,
            double wtpCost,
            int wtpWarmupSeconds,
            int wtpCooldownSeconds,
            int maxPinsPerPlayer,
            long squaremapDebounceTicks,
            int squaremapFallbackRefreshSeconds,
            long bedrockNavIntervalTicks,
            boolean bedrockCommandDebugTelemetry,
            Set<String> curatedCommands,
            Set<String> javaOnlyCuratedCommands,
            Map<String, String> commandDescriptions
    ) {
        this.mapHost = mapHost;
        this.mapUrl = mapHost.startsWith("http://") || mapHost.startsWith("https://")
                ? mapHost
                : "https://" + mapHost;
        this.wtpCost = wtpCost;
        this.wtpWarmupSeconds = wtpWarmupSeconds;
        this.wtpCooldownSeconds = wtpCooldownSeconds;
        this.maxPinsPerPlayer = maxPinsPerPlayer;
        this.squaremapDebounceTicks = squaremapDebounceTicks;
        this.squaremapFallbackRefreshSeconds = squaremapFallbackRefreshSeconds;
        this.bedrockNavIntervalTicks = bedrockNavIntervalTicks;
        this.bedrockCommandDebugTelemetry = bedrockCommandDebugTelemetry;
        this.curatedCommands = Collections.unmodifiableSet(curatedCommands);
        this.javaOnlyCuratedCommands = Collections.unmodifiableSet(javaOnlyCuratedCommands);
        this.commandDescriptions = Collections.unmodifiableMap(commandDescriptions);
    }

    public static CrossplayCoreConfig fromYaml(FileConfiguration cfg) {
        String rawHost = cfg.getString("map.host", DEFAULT_MAP_HOST);
        String mapHost = (rawHost == null || rawHost.isBlank()) ? DEFAULT_MAP_HOST : rawHost.trim();
        if (mapHost.endsWith("/")) {
            mapHost = mapHost.substring(0, mapHost.length() - 1);
        }

        double rawCost = cfg.getDouble("wtp.cost", DEFAULT_WTP_COST);
        double wtpCost = (Double.isFinite(rawCost) && rawCost >= 0.0) ? rawCost : DEFAULT_WTP_COST;

        int wtpWarmup = Math.max(0, cfg.getInt("wtp.warmup-seconds", DEFAULT_WTP_WARMUP_SECONDS));
        int wtpCooldown = Math.max(0, cfg.getInt("wtp.cooldown-seconds", DEFAULT_WTP_COOLDOWN_SECONDS));
        int maxPins = Math.max(1, cfg.getInt("pins.max-per-player", DEFAULT_MAX_PINS_PER_PLAYER));

        long debounceTicks = Math.max(1L, cfg.getLong("squaremap.debounce-ticks", DEFAULT_SQUAREMAP_DEBOUNCE_TICKS));
        int fallbackSeconds = Math.max(15, cfg.getInt("squaremap.fallback-refresh-seconds", DEFAULT_SQUAREMAP_FALLBACK_SECONDS));
        long navIntervalTicks = Math.max(1L, cfg.getLong("bedrock.nav-arrow.interval-ticks", DEFAULT_BEDROCK_NAV_INTERVAL_TICKS));
        boolean debugTelemetry = cfg.getBoolean("bedrock.commands.debug-telemetry", false);

        Set<String> curated = readLowerSet(cfg.getStringList("bedrock.commands.curated"));
        Set<String> javaOnly = readLowerSet(cfg.getStringList("bedrock.commands.java-only"));

        Map<String, String> descriptions = new LinkedHashMap<>();
        ConfigurationSection descSec = cfg.getConfigurationSection("bedrock.commands.descriptions");
        if (descSec != null) {
            for (String key : descSec.getKeys(false)) {
                String val = descSec.getString(key);
                if (val != null && !val.isBlank()) {
                    descriptions.put(key.toLowerCase(Locale.ROOT), val);
                }
            }
        }

        return new CrossplayCoreConfig(
                mapHost,
                wtpCost,
                wtpWarmup,
                wtpCooldown,
                maxPins,
                debounceTicks,
                fallbackSeconds,
                navIntervalTicks,
                debugTelemetry,
                curated,
                javaOnly,
                descriptions
        );
    }

    private static Set<String> readLowerSet(List<String> raw) {
        Set<String> out = new LinkedHashSet<>();
        if (raw == null) {
            return out;
        }
        for (String item : raw) {
            if (item != null && !item.isBlank()) {
                out.add(item.trim().toLowerCase(Locale.ROOT));
            }
        }
        return out;
    }

    public String getMapHost() {
        return mapHost;
    }

    public String getMapUrl() {
        return mapUrl;
    }

    public double getWtpCost() {
        return wtpCost;
    }

    public int getWtpWarmupSeconds() {
        return wtpWarmupSeconds;
    }

    public int getWtpCooldownSeconds() {
        return wtpCooldownSeconds;
    }

    public int getMaxPinsPerPlayer() {
        return maxPinsPerPlayer;
    }

    public long getSquaremapDebounceTicks() {
        return squaremapDebounceTicks;
    }

    public int getSquaremapFallbackRefreshSeconds() {
        return squaremapFallbackRefreshSeconds;
    }

    public long getBedrockNavIntervalTicks() {
        return bedrockNavIntervalTicks;
    }

    public boolean isBedrockCommandDebugTelemetry() {
        return bedrockCommandDebugTelemetry;
    }

    public Set<String> getCuratedCommands() {
        return curatedCommands;
    }

    public Set<String> getJavaOnlyCuratedCommands() {
        return javaOnlyCuratedCommands;
    }

    public Map<String, String> getCommandDescriptions() {
        return commandDescriptions;
    }
}
