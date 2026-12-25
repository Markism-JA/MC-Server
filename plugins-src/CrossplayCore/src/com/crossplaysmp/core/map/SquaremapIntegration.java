package com.crossplaysmp.core.map;

import com.crossplaysmp.core.CrossplayCoreConfig;
import com.crossplaysmp.core.CrossplayCorePlugin;
import com.crossplaysmp.core.pins.PublicPinStore;
import com.ghostchu.quickshop.api.QuickShopAPI;
import com.ghostchu.quickshop.api.obj.QUser;
import com.ghostchu.quickshop.api.shop.Shop;
import me.ryanhamshire.GriefPrevention.Claim;
import me.ryanhamshire.GriefPrevention.GriefPrevention;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;
import xyz.jpenilla.squaremap.api.BukkitAdapter;
import xyz.jpenilla.squaremap.api.Key;
import xyz.jpenilla.squaremap.api.MapWorld;
import xyz.jpenilla.squaremap.api.Point;
import xyz.jpenilla.squaremap.api.Registry;
import xyz.jpenilla.squaremap.api.SimpleLayerProvider;
import xyz.jpenilla.squaremap.api.Squaremap;
import xyz.jpenilla.squaremap.api.SquaremapProvider;
import xyz.jpenilla.squaremap.api.WorldIdentifier;
import xyz.jpenilla.squaremap.api.marker.Marker;
import xyz.jpenilla.squaremap.api.marker.MarkerOptions;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Publishes GriefPrevention claims, QuickShop-Hikari shops, and Public Pins as
 * Squaremap layers using event-driven dirty flags, debounced refreshes, cached
 * UUID->name lookups, and a low-frequency fallback safety sweep.
 */
public final class SquaremapIntegration implements Listener {
    private static final Key CLAIMS_LAYER_KEY = Key.of("crossplaycore_claims");
    private static final Key SHOPS_LAYER_KEY = Key.of("crossplaycore_shops");
    private static final Key PINS_LAYER_KEY = Key.of("crossplaycore_pins");
    private static final Key SHOP_ICON_KEY = Key.of("crossplaycore_shop_icon");
    private static final Key PIN_ICON_KEY = Key.of("crossplaycore_pin_icon");

    private static final Color ADMIN_CLAIM_COLOR = new Color(0xEF4444);
    private static final Color[] CLAIM_PALETTE = {
            new Color(0x3B82F6),
            new Color(0x10B981),
            new Color(0xF59E0B),
            new Color(0x8B5CF6),
            new Color(0xEC4899),
            new Color(0x06B6D4),
            new Color(0x84CC16),
            new Color(0xF97316)
    };

    private final CrossplayCorePlugin plugin;
    private final PublicPinStore pinStore;
    private final Squaremap squaremap;
    private final boolean gpEnabled;
    private final boolean qsEnabled;
    private final long debounceTicks;

    private final Map<WorldIdentifier, SimpleLayerProvider> claimLayers = new HashMap<>();
    private final Map<WorldIdentifier, SimpleLayerProvider> shopLayers = new HashMap<>();
    private final Map<WorldIdentifier, SimpleLayerProvider> pinLayers = new HashMap<>();
    private final ConcurrentHashMap<UUID, String> playerNameCache = new ConcurrentHashMap<>();

    private final AtomicBoolean claimsDirty = new AtomicBoolean(true);
    private final AtomicBoolean shopsDirty = new AtomicBoolean(true);
    private final AtomicBoolean pinsDirty = new AtomicBoolean(true);
    private final AtomicBoolean flushScheduled = new AtomicBoolean(false);
    private volatile BukkitTask pendingDebounceTask;
    private BukkitTask fallbackTask;

    public SquaremapIntegration(CrossplayCorePlugin plugin, CrossplayCoreConfig config, PublicPinStore pinStore) {
        this.plugin = plugin;
        this.pinStore = pinStore;
        this.squaremap = SquaremapProvider.get();
        this.gpEnabled = Bukkit.getPluginManager().isPluginEnabled("GriefPrevention");
        this.qsEnabled = Bukkit.getPluginManager().isPluginEnabled("QuickShop-Hikari");
        this.debounceTicks = config.getSquaremapDebounceTicks();

        for (Player p : Bukkit.getOnlinePlayers()) {
            playerNameCache.put(p.getUniqueId(), p.getName());
        }

        registerIcons();
        registerLayers();

        Bukkit.getPluginManager().registerEvents(this, plugin);
        if (gpEnabled) {
            Bukkit.getPluginManager().registerEvents(new GpClaimListener(this::markClaimsDirty), plugin);
        }
        if (qsEnabled) {
            Bukkit.getPluginManager().registerEvents(new QsShopListener(this::markShopsDirty), plugin);
        }

        // Initial debounced load shortly after startup
        scheduleDebouncedFlush();

        long fallbackTicks = config.getSquaremapFallbackRefreshSeconds() * 20L;
        this.fallbackTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (gpEnabled) {
                claimsDirty.set(true);
            }
            if (qsEnabled) {
                shopsDirty.set(true);
            }
            flushDirty();
        }, fallbackTicks, fallbackTicks);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        playerNameCache.put(p.getUniqueId(), p.getName());
    }

    private void markClaimsDirty() {
        if (!gpEnabled) {
            return;
        }
        claimsDirty.set(true);
        scheduleDebouncedFlush();
    }

    private void markShopsDirty() {
        if (!qsEnabled) {
            return;
        }
        shopsDirty.set(true);
        scheduleDebouncedFlush();
    }

    public void refreshPins() {
        pinsDirty.set(true);
        scheduleDebouncedFlush();
    }

    private void scheduleDebouncedFlush() {
        if (!flushScheduled.compareAndSet(false, true)) {
            return;
        }
        if (!plugin.isEnabled()) {
            flushScheduled.set(false);
            return;
        }
        try {
            pendingDebounceTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
                pendingDebounceTask = null;
                flushScheduled.set(false);
                flushDirty();
            }, debounceTicks);
        } catch (IllegalStateException ex) {
            flushScheduled.set(false);
        }
    }

    private void flushDirty() {
        if (gpEnabled && claimsDirty.compareAndSet(true, false)) {
            refreshClaims();
        }
        if (qsEnabled && shopsDirty.compareAndSet(true, false)) {
            refreshShops();
        }
        if (pinsDirty.compareAndSet(true, false)) {
            refreshPinsNow();
        }
    }

    private void registerIcons() {
        Registry<BufferedImage> icons = squaremap.iconRegistry();
        if (icons.hasEntry(SHOP_ICON_KEY)) {
            icons.unregister(SHOP_ICON_KEY);
        }
        icons.register(SHOP_ICON_KEY, createShopIcon());

        if (icons.hasEntry(PIN_ICON_KEY)) {
            icons.unregister(PIN_ICON_KEY);
        }
        icons.register(PIN_ICON_KEY, createPinIcon());
    }

    private void registerLayers() {
        for (MapWorld mapWorld : squaremap.mapWorlds()) {
            WorldIdentifier id = mapWorld.identifier();
            if (gpEnabled) {
                SimpleLayerProvider claims = SimpleLayerProvider.builder("Land Claims")
                        .showControls(true)
                        .defaultHidden(false)
                        .layerPriority(10)
                        .zIndex(10)
                        .build();
                registerOrReplace(mapWorld, CLAIMS_LAYER_KEY, claims);
                claimLayers.put(id, claims);
            }
            if (qsEnabled) {
                SimpleLayerProvider shops = SimpleLayerProvider.builder("Player Shops")
                        .showControls(true)
                        .defaultHidden(false)
                        .layerPriority(20)
                        .zIndex(20)
                        .build();
                registerOrReplace(mapWorld, SHOPS_LAYER_KEY, shops);
                shopLayers.put(id, shops);
            }
            SimpleLayerProvider pins = SimpleLayerProvider.builder("Public Pins")
                    .showControls(true)
                    .defaultHidden(false)
                    .layerPriority(30)
                    .zIndex(30)
                    .build();
            registerOrReplace(mapWorld, PINS_LAYER_KEY, pins);
            pinLayers.put(id, pins);
        }
    }

    private static void registerOrReplace(MapWorld mapWorld, Key key, SimpleLayerProvider provider) {
        if (mapWorld.layerRegistry().hasEntry(key)) {
            mapWorld.layerRegistry().unregister(key);
        }
        mapWorld.layerRegistry().register(key, provider);
    }

    public void refreshAll() {
        if (gpEnabled) {
            refreshClaims();
        }
        if (qsEnabled) {
            refreshShops();
        }
        refreshPinsNow();
    }

    public void refreshClaims() {
        for (SimpleLayerProvider layer : claimLayers.values()) {
            layer.clearMarkers();
        }
        try {
            GriefPrevention gp = GriefPrevention.instance;
            if (gp == null || gp.dataStore == null) {
                return;
            }
            Collection<Claim> claims = gp.dataStore.getClaims();
            for (Claim claim : claims) {
                if (claim == null || claim.parent != null) {
                    continue;
                }
                Location lesser = claim.getLesserBoundaryCorner();
                Location greater = claim.getGreaterBoundaryCorner();
                if (lesser == null || greater == null || lesser.getWorld() == null) {
                    continue;
                }
                WorldIdentifier worldId = BukkitAdapter.worldIdentifier(lesser.getWorld());
                SimpleLayerProvider layer = claimLayers.get(worldId);
                if (layer == null) {
                    continue;
                }

                int minX = Math.min(lesser.getBlockX(), greater.getBlockX());
                int maxX = Math.max(lesser.getBlockX(), greater.getBlockX());
                int minZ = Math.min(lesser.getBlockZ(), greater.getBlockZ());
                int maxZ = Math.max(lesser.getBlockZ(), greater.getBlockZ());

                boolean admin = claim.isAdminClaim();
                String ownerName = admin ? "Admin" : safeString(claim.getOwnerName(), "Unknown");
                Color color = admin ? ADMIN_CLAIM_COLOR : colorForOwner(claim.getOwnerID());

                ArrayList<String> builders = new ArrayList<>();
                ArrayList<String> containers = new ArrayList<>();
                ArrayList<String> accessors = new ArrayList<>();
                ArrayList<String> managers = new ArrayList<>();
                claim.getPermissions(builders, containers, accessors, managers);

                String trusted = formatTrustList(builders);
                String hover = "<b>" + escapeHtml(ownerName) + "'s Claim</b>";
                StringBuilder click = new StringBuilder();
                click.append("<div style='line-height:1.4'>");
                click.append("<b>").append(escapeHtml(ownerName)).append("'s Claim</b><br/>");
                click.append("Size: ").append(claim.getWidth()).append(" × ").append(claim.getHeight())
                        .append(" (").append(claim.getArea()).append(" blocks)<br/>");
                click.append("Corners: (").append(minX).append(", ").append(minZ).append(") → (")
                        .append(maxX).append(", ").append(maxZ).append(")");
                if (!trusted.isEmpty()) {
                    click.append("<br/>Trusted: ").append(escapeHtml(trusted));
                }
                click.append("</div>");

                Marker marker = Marker.rectangle(
                        Point.of(minX, minZ),
                        Point.of(maxX + 1, maxZ + 1)
                ).markerOptions(MarkerOptions.builder()
                        .stroke(true)
                        .strokeColor(color)
                        .strokeWeight(2)
                        .strokeOpacity(0.9)
                        .fill(true)
                        .fillColor(color)
                        .fillOpacity(0.22)
                        .hoverTooltip(hover)
                        .clickTooltip(click.toString())
                        .build());

                String keyId = claim.getID() != null
                        ? "claim_" + claim.getID()
                        : "claim_" + minX + "_" + minZ;
                layer.addMarker(Key.of(keyId), marker);
            }
        } catch (Throwable ex) {
            plugin.getLogger().warning("Failed to refresh Squaremap claims layer: " + ex.getMessage());
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public void refreshShops() {
        for (SimpleLayerProvider layer : shopLayers.values()) {
            layer.clearMarkers();
        }
        try {
            QuickShopAPI api = QuickShopAPI.getInstance();
            if (api == null || api.getShopManager() == null) {
                return;
            }
            List<Shop> shops = api.getShopManager().getAllShops();
            int index = 0;
            for (Shop shop : shops) {
                if (shop == null || !shop.isValid()) {
                    continue;
                }
                Location loc = shop.bukkitLocation();
                if (loc == null || loc.getWorld() == null) {
                    continue;
                }
                WorldIdentifier worldId = BukkitAdapter.worldIdentifier(loc.getWorld());
                SimpleLayerProvider layer = shopLayers.get(worldId);
                if (layer == null) {
                    continue;
                }

                ItemStack item = shop.getItem();
                String itemName = formatItemName(item);
                String mode = shop.isBuying() ? "Buying" : "Selling";
                String price = formatPrice(shop.getPrice());
                QUser owner = shop.getOwner();
                String ownerName = (owner != null) ? safeString(owner.getDisplay(), "Unknown") : "Unknown";
                String stockLabel;
                if (shop.isUnlimited()) {
                    stockLabel = "Unlimited";
                } else if (shop.isBuying()) {
                    stockLabel = "Space: " + shop.getRemainingSpace();
                } else {
                    stockLabel = "Stock: " + shop.getRemainingStock();
                }

                String hover = "<b>" + escapeHtml(itemName) + "</b> ($" + escapeHtml(price) + ")";
                String click = "<div style='line-height:1.4'>"
                        + "<b>" + escapeHtml(mode) + ": " + escapeHtml(itemName) + "</b><br/>"
                        + "Price: $" + escapeHtml(price) + "<br/>"
                        + "Owner: " + escapeHtml(ownerName) + "<br/>"
                        + escapeHtml(stockLabel) + "<br/>"
                        + "Coords: " + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ()
                        + "</div>";

                Marker marker = Marker.icon(
                        Point.of(loc.getBlockX() + 0.5, loc.getBlockZ() + 0.5),
                        SHOP_ICON_KEY,
                        16
                ).markerOptions(MarkerOptions.builder()
                        .hoverTooltip(hover)
                        .clickTooltip(click)
                        .build());

                layer.addMarker(Key.of("shop_" + (++index)), marker);
            }
        } catch (Throwable ex) {
            plugin.getLogger().warning("Failed to refresh Squaremap shops layer: " + ex.getMessage());
        }
    }

    private void refreshPinsNow() {
        for (SimpleLayerProvider layer : pinLayers.values()) {
            layer.clearMarkers();
        }
        int idx = 0;
        for (PublicPinStore.PublicPin pin : pinStore.getAllPins()) {
            World world = Bukkit.getWorld(pin.worldName());
            if (world == null) {
                continue;
            }
            WorldIdentifier worldId = BukkitAdapter.worldIdentifier(world);
            SimpleLayerProvider layer = pinLayers.get(worldId);
            if (layer == null) {
                continue;
            }

            String portal = PublicPinStore.linkedPortalHint(world, pin.x(), pin.z());
            String hover = "<b>" + escapeHtml(pin.name()) + "</b>";
            StringBuilder click = new StringBuilder();
            click.append("<div style='line-height:1.4'>");
            click.append("<b>").append(escapeHtml(pin.name())).append("</b><br/>");
            click.append("Owner: ").append(escapeHtml(pin.ownerName())).append("<br/>");
            click.append("Coords: ").append(pin.x()).append(", ").append(pin.y()).append(", ").append(pin.z());
            if (!portal.isEmpty()) {
                click.append("<br/>").append(escapeHtml(portal));
            }
            click.append("</div>");

            Marker marker = Marker.icon(
                    Point.of(pin.x() + 0.5, pin.z() + 0.5),
                    PIN_ICON_KEY,
                    18
            ).markerOptions(MarkerOptions.builder()
                    .hoverTooltip(hover)
                    .clickTooltip(click.toString())
                    .build());

            layer.addMarker(Key.of("pin_" + (++idx)), marker);
        }
    }

    public void shutdown() {
        BukkitTask debounce = pendingDebounceTask;
        if (debounce != null) {
            debounce.cancel();
            pendingDebounceTask = null;
        }
        flushScheduled.set(false);
        if (fallbackTask != null) {
            fallbackTask.cancel();
            fallbackTask = null;
        }
        playerNameCache.clear();
        for (MapWorld mapWorld : squaremap.mapWorlds()) {
            if (mapWorld.layerRegistry().hasEntry(CLAIMS_LAYER_KEY)) {
                mapWorld.layerRegistry().unregister(CLAIMS_LAYER_KEY);
            }
            if (mapWorld.layerRegistry().hasEntry(SHOPS_LAYER_KEY)) {
                mapWorld.layerRegistry().unregister(SHOPS_LAYER_KEY);
            }
            if (mapWorld.layerRegistry().hasEntry(PINS_LAYER_KEY)) {
                mapWorld.layerRegistry().unregister(PINS_LAYER_KEY);
            }
        }
    }

    private static Color colorForOwner(UUID ownerId) {
        if (ownerId == null) {
            return CLAIM_PALETTE[0];
        }
        int idx = Math.floorMod(ownerId.hashCode(), CLAIM_PALETTE.length);
        return CLAIM_PALETTE[idx];
    }

    private String formatTrustList(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        List<String> names = new ArrayList<>();
        for (String entry : raw) {
            if (entry == null || entry.isBlank()) {
                continue;
            }
            if (entry.equalsIgnoreCase("public")) {
                names.add("Public");
                continue;
            }
            try {
                UUID uuid = UUID.fromString(entry);
                String cached = playerNameCache.computeIfAbsent(uuid, u -> {
                    OfflinePlayer op = Bukkit.getOfflinePlayer(u);
                    return (op.getName() != null && !op.getName().isBlank())
                            ? op.getName()
                            : u.toString().substring(0, 8);
                });
                names.add(cached);
            } catch (IllegalArgumentException ex) {
                names.add(entry);
            }
        }
        return String.join(", ", names);
    }

    private static String formatItemName(ItemStack item) {
        if (item == null) {
            return "Unknown Item";
        }
        ItemMeta meta = item.getItemMeta();
        String base;
        if (meta != null && meta.hasDisplayName() && meta.displayName() != null) {
            base = PlainTextComponentSerializer.plainText().serialize(meta.displayName());
        } else {
            String[] parts = item.getType().name().toLowerCase(Locale.ROOT).split("_");
            StringBuilder sb = new StringBuilder();
            for (String p : parts) {
                if (p.isEmpty()) {
                    continue;
                }
                if (sb.length() > 0) {
                    sb.append(' ');
                }
                sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
            }
            base = sb.toString();
        }
        if (item.getAmount() > 1) {
            base += " x" + item.getAmount();
        }
        if (meta != null && meta.hasEnchants()) {
            List<String> ench = new ArrayList<>();
            for (Map.Entry<Enchantment, Integer> e : meta.getEnchants().entrySet()) {
                String k = e.getKey().getKey().getKey().replace('_', ' ');
                ench.add(k + " " + e.getValue());
            }
            if (!ench.isEmpty()) {
                base += " (" + String.join(", ", ench) + ")";
            }
        }
        return base;
    }

    private static String formatPrice(double price) {
        if (Math.abs(price - Math.rint(price)) < 0.005) {
            return String.format(Locale.US, "%,.0f", price);
        }
        return String.format(Locale.US, "%,.2f", price);
    }

    private static String safeString(String value, String fallback) {
        return (value == null || value.isBlank()) ? fallback : value;
    }

    private static String escapeHtml(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private static BufferedImage createShopIcon() {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(0x0F172A));
        g.fillRoundRect(0, 0, 16, 16, 5, 5);
        g.setColor(new Color(0xF59E0B));
        g.setStroke(new BasicStroke(1.5f));
        g.drawRoundRect(1, 1, 13, 13, 4, 4);
        int[] xs = {8, 12, 8, 4};
        int[] ys = {3, 8, 13, 8};
        g.setColor(new Color(0x10B981));
        g.fillPolygon(xs, ys, 4);
        g.dispose();
        return img;
    }

    private static BufferedImage createPinIcon() {
        BufferedImage img = new BufferedImage(18, 18, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int[] ox = {9, 16, 9, 2};
        int[] oy = {1, 9, 17, 9};
        g.setColor(new Color(0x0F172A));
        g.fillPolygon(ox, oy, 4);
        int[] mx = {9, 14, 9, 4};
        int[] my = {3, 9, 15, 9};
        g.setColor(new Color(0x06B6D4));
        g.fillPolygon(mx, my, 4);
        g.setColor(new Color(0xFEF08A));
        g.fillOval(7, 7, 4, 4);
        g.dispose();
        return img;
    }
}
