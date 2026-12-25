package com.crossplaysmp.core.nav;

import com.crossplaysmp.core.CrossplayCorePlugin;

import me.jWaypoints.JWaypoints;
import me.jWaypoints.models.ArrowDesign;
import me.jWaypoints.models.PlayerPreferences;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Custom Java-only Waypoints GUI suite matching the server's bold-title + stylized-subtext
 * tooltip standard while preserving JWaypoints' original small-caps title style.
 * Bedrock players are never intercepted (they continue to use /bwp).
 */
public final class WaypointGuiManager implements CommandExecutor, Listener {
    private static final int[] MAIN_CONTENT_SLOTS = {
            2, 3, 4, 5, 6, 7, 8,
            11, 12, 13, 14, 15, 16, 17,
            20, 21, 22, 23, 24, 25, 26,
            29, 30, 31, 32, 33, 34, 35,
            38, 39, 40, 41, 42, 43, 44
    };
    private static final int[] DESIGN_SLOTS = {
            11, 12, 13, 14, 15,
            20, 21, 22, 23, 24,
            29, 30, 31, 32, 33
    };
    private static final int[] SOUND_SLOTS = {
            11, 12, 13, 14, 15,
            20, 21, 22, 23, 24
    };
    private static final int[] PARTICLE_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            29, 30, 31, 32, 33
    };
    private static final int[] SUB_BORDER_BLACK = {
            0, 1, 2, 6, 7, 8,
            9, 17, 18, 26, 27, 35,
            37, 39, 41, 43, 44
    };
    private static final int[] SUB_BORDER_ACCENT = {
            3, 4, 5, 38, 42
    };
    private static final int[] SUB_INNER_GRAY = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };
    private static final Set<String> INTERCEPTED_ROOTS = Set.of(
            "/wp", "/waypoint", "/waypoints", "/jwaypoints:wp", "/jwaypoints:waypoint", "/jwaypoints:waypoints"
    );

    private final CrossplayCorePlugin plugin;
    private final JWaypoints jwp;
    private final WaypointTpManager wtpManager;
    private final NamespacedKey actionKey;
    private final NamespacedKey valueKey;
    private final NamespacedKey pageKey;

    public WaypointGuiManager(CrossplayCorePlugin plugin, JWaypoints jwp, WaypointTpManager wtpManager) {
        this.plugin = plugin;
        this.jwp = jwp;
        this.wtpManager = wtpManager;
        this.actionKey = new NamespacedKey(plugin, "wpgui_action");
        this.valueKey = new NamespacedKey(plugin, "wpgui_value");
        this.pageKey = new NamespacedKey(plugin, "wpgui_page");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }
        if (isBedrockPlayer(player)) {
            Bukkit.dispatchCommand(player, "bwp");
            return true;
        }
        String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "list";
        switch (sub) {
            case "settings", "prefs", "config" -> openSettings(player);
            case "designs", "arrows" -> openDesigns(player);
            case "sounds", "sound" -> openSounds(player);
            case "particles", "particle" -> openParticles(player);
            default -> openMain(player, 0);
        }
        return true;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (isBedrockPlayer(player)) {
            return;
        }
        String raw = event.getMessage().trim();
        String[] parts = raw.split("\\s+");
        if (parts.length == 0) {
            return;
        }
        String root = parts[0].toLowerCase(Locale.ROOT);
        if (!INTERCEPTED_ROOTS.contains(root)) {
            return;
        }
        if (root.endsWith("waypoints") && parts.length == 1) {
            event.setCancelled(true);
            openMain(player, 0);
            return;
        }
        if (parts.length == 2) {
            String sub = parts[1].toLowerCase(Locale.ROOT);
            if (sub.equals("gui") || sub.equals("menu")) {
                event.setCancelled(true);
                openMain(player, 0);
            } else if (sub.equals("settings")) {
                event.setCancelled(true);
                openSettings(player);
            } else if (sub.equals("designs")) {
                event.setCancelled(true);
                openDesigns(player);
            }
        }
    }

    public void openMain(Player player, int requestedPage) {
        Map<String, Location> rawWps = jwp.getWaypointManager().getPlayerWaypoints(player);
        List<Map.Entry<String, Location>> sorted = (rawWps == null || rawWps.isEmpty())
                ? List.of()
                : jwp.getGuiManager().sortedWaypoints(player, rawWps);

        int perPage = MAIN_CONTENT_SLOTS.length;
        int maxPages = Math.max(1, (sorted.size() + perPage - 1) / perPage);
        int page = Math.max(0, Math.min(requestedPage, maxPages - 1));

        String header = maxPages > 1
                ? "<dark_aqua><bold>Waypoints</bold></dark_aqua> <dark_gray>(" + (page + 1) + "/" + maxPages + ")"
                : "<dark_aqua><bold>Waypoints</bold></dark_aqua>";

        WpHolder holder = new WpHolder(Screen.MAIN, null, page);
        Inventory inv = Bukkit.createInventory(holder, 54, CrossplayCorePlugin.MM.deserialize(header));
        holder.inventory = inv;

        ItemStack black = pane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack lightBlue = pane(Material.LIGHT_BLUE_STAINED_GLASS_PANE);

        // Col 0: black top & bottom accent, 3 middle-left controls, bottom-left Back
        inv.setItem(0, black);
        inv.setItem(36, black);

        // Col 1: vertical light-blue divider (rows 0..4), bottom row (slot 46) is black
        for (int row = 0; row < 5; row++) {
            inv.setItem(row * 9 + 1, lightBlue);
        }

        // Bottom row frame (slots 45..53)
        for (int s : new int[]{46, 47, 48, 50, 51, 52, 53}) {
            inv.setItem(s, black);
        }

        // 3 middle-left controls (Col 0, Rows 1..3 -> slots 9, 18, 27)
        inv.setItem(9, item(
                Material.COMPARATOR,
                "<aqua><bold>Settings</bold></aqua>",
                List.of(
                        "<gray>Customize your GPS arrow design,</gray>",
                        "<gray>arrival sound, particles, and alerts.</gray>",
                        "",
                        "<yellow>\u25B8 Click to open settings</yellow>"
                ),
                "open_settings", null, page, false
        ));

        String sortMode = jwp.getGuiManager().getSortMode(player);
        inv.setItem(18, item(
                Material.HOPPER,
                "<yellow><bold>Sort Waypoints</bold></yellow>",
                List.of(
                        "<gray>Change how saved waypoints are ordered.</gray>",
                        "<gray>Current: <white>" + prettify(sortMode) + "</white></gray>",
                        "",
                        "<yellow>\u25B8 Click to cycle sort mode</yellow>"
                ),
                "cycle_sort", null, page, false
        ));

        int used = sorted.size();
        int limit = jwp.getWaypointManager().getWaypointLimit();
        int remaining = jwp.getWaypointManager().getRemainingSlots(player);
        inv.setItem(27, item(
                Material.BOOK,
                "<gold><bold>Waypoint Guide</bold></gold>",
                List.of(
                        "<gray>Saved: <white>" + used + "/" + limit + "</white> <dark_gray>(" + remaining + " left)</dark_gray></gray>",
                        "",
                        "<aqua>\u25AA Save:</aqua> <white>/wp set <name></white>",
                        "<green>\u25AA Follow:</green> <gray>Select any waypoint for GPS.</gray>",
                        "<gold>\u25AA Fast-travel:</gold> <white>/wtp</white> <gray>for instant warps.</gray>",
                        "<light_purple>\u25AA Customize:</light_purple> <gray>Open Settings for arrows,</gray>",
                        "  <gray>arrival sounds, and particles.</gray>"
                ),
                "noop", null, page, false
        ));

        // Bottom row controls
        inv.setItem(45, backButton("Return to Travel", "back_travel", page));
        inv.setItem(49, closeButton());

        if (page > 0) {
            inv.setItem(48, item(
                    Material.ARROW,
                    "<aqua><bold>\u2190 Previous Page</bold></aqua>",
                    List.of(
                            "<gray>Page <white>" + (page + 1) + "<dark_gray>/<white>" + maxPages + "</gray>",
                            "",
                            "<yellow>\u25B8 Click for previous page</yellow>"
                    ),
                    "main_page", null, page - 1, false
            ));
        }
        if (page < maxPages - 1) {
            inv.setItem(50, item(
                    Material.ARROW,
                    "<aqua><bold>Next Page \u2192</bold></aqua>",
                    List.of(
                            "<gray>Page <white>" + (page + 1) + "<dark_gray>/<white>" + maxPages + "</gray>",
                            "",
                            "<yellow>\u25B8 Click for next page</yellow>"
                    ),
                    "main_page", null, page + 1, false
            ));
        }

        if (jwp.getNavigationManager().hasActiveWaypoint(player)) {
            inv.setItem(52, item(
                    Material.REDSTONE_BLOCK,
                    "<red><bold>Stop Navigation</bold></red>",
                    List.of(
                            "<gray>Hide your active 3D GPS arrow</gray>",
                            "<gray>and clear the distance bar.</gray>",
                            "",
                            "<yellow>\u25B8 Click to stop tracking</yellow>"
                    ),
                    "stop_nav", null, page, false
            ));
        }

        if (sorted.isEmpty()) {
            inv.setItem(23, item(
                    Material.COMPASS,
                    "<yellow><bold>No Waypoints Yet</bold></yellow>",
                    List.of(
                            "<gray>Save your first spot with</gray>",
                            "<white>/wp set <name></white><gray>.</gray>"
                    ),
                    "noop", null, page, false
            ));
            player.openInventory(inv);
            return;
        }

        int start = page * perPage;
        for (int i = 0; i < MAIN_CONTENT_SLOTS.length && (start + i) < sorted.size(); i++) {
            Map.Entry<String, Location> entry = sorted.get(start + i);
            String wpName = entry.getKey();
            Location loc = entry.getValue();
            if (loc == null || loc.getWorld() == null) {
                continue;
            }
            Material mat = safeMaterial(jwp.getWaypointManager().getWaypointIcon(player, wpName), Material.COMPASS);
            boolean sameWorld = loc.getWorld().equals(player.getWorld());
            String distText = sameWorld
                    ? ((int) Math.round(loc.distance(player.getLocation())) + "m away")
                    : "Other world";

            inv.setItem(MAIN_CONTENT_SLOTS[i], item(
                    mat,
                    "<aqua><bold>" + CrossplayCorePlugin.escapeMiniMessage(wpName) + "</bold></aqua>",
                    List.of(
                            "<gray>World: <white>" + formatWorld(loc.getWorld()) + "</white></gray>",
                            "<gray>Coords: <white>" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ() + "</white></gray>",
                            "<gray>Distance: <white>" + distText + "</white></gray>",
                            "",
                            "<yellow>\u25B8 Click to manage waypoint</yellow>"
                    ),
                    "open_actions", wpName, page, false
            ));
        }

        player.openInventory(inv);
    }

    public void openActions(Player player, String wpName, int returnPage) {
        Location loc = jwp.getWaypointManager().getWaypoint(player, wpName);
        if (loc == null || loc.getWorld() == null) {
            openMain(player, returnPage);
            return;
        }

        WpHolder holder = new WpHolder(Screen.ACTIONS, wpName, returnPage);
        Inventory inv = Bukkit.createInventory(holder, 45,
                CrossplayCorePlugin.MM.deserialize("<dark_aqua><bold>Waypoints</bold></dark_aqua> <dark_gray>\u2022 <dark_gray>" + CrossplayCorePlugin.escapeMiniMessage(wpName)));
        holder.inventory = inv;
        fillSubmenu(inv);

        Material mat = safeMaterial(jwp.getWaypointManager().getWaypointIcon(player, wpName), Material.COMPASS);
        inv.setItem(13, item(
                mat,
                "<aqua><bold>" + CrossplayCorePlugin.escapeMiniMessage(wpName) + "</bold></aqua>",
                List.of(
                        "<gray>World: <white>" + formatWorld(loc.getWorld()) + "</white></gray>",
                        "<gray>Coords: <white>" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ() + "</white></gray>"
                ),
                "noop", wpName, returnPage, false
        ));

        inv.setItem(20, item(
                Material.COMPASS,
                "<green><bold>Follow GPS Arrow</bold></green>",
                List.of(
                        "<gray>Activate the floating 3D arrow</gray>",
                        "<gray>leading straight to this spot.</gray>",
                        "",
                        "<yellow>\u25B8 Click to start navigating</yellow>"
                ),
                "follow_wp", wpName, returnPage, false
        ));

        boolean free = player.hasPermission(WaypointTpManager.FREE_PERM);
        String costLine = free
                ? "<gray>Cost: <green>FREE [VIP]</green></gray>"
                : "<gray>Cost: <yellow>$" + (int) WaypointTpManager.COST + "</yellow> <dark_gray>(Free for [VIP])</dark_gray></gray>";
        inv.setItem(22, item(
                Material.ENDER_PEARL,
                "<aqua><bold>Teleport Here</bold></aqua>",
                List.of(
                        "<gray>Warp directly to this waypoint</gray>",
                        "<gray>after a 5-second warmup.</gray>",
                        costLine,
                        "",
                        "<yellow>\u25B8 Click to teleport</yellow>"
                ),
                "tp_wp", wpName, returnPage, false
        ));

        inv.setItem(24, item(
                Material.TNT,
                "<red><bold>Delete Waypoint</bold></red>",
                List.of(
                        "<gray>Remove this saved waypoint</gray>",
                        "<gray>from your personal list.</gray>",
                        "",
                        "<red>\u25B8 Click to delete</red>"
                ),
                "confirm_delete", wpName, returnPage, false
        ));

        inv.setItem(36, backButton("Return to Waypoints", "open_main", returnPage));
        inv.setItem(40, closeButton());
        player.openInventory(inv);
    }

    public void openConfirmDelete(Player player, String wpName, int returnPage) {
        Location loc = jwp.getWaypointManager().getWaypoint(player, wpName);
        if (loc == null || loc.getWorld() == null) {
            openMain(player, returnPage);
            return;
        }

        WpHolder holder = new WpHolder(Screen.CONFIRM_DELETE, wpName, returnPage);
        Inventory inv = Bukkit.createInventory(holder, 45,
                CrossplayCorePlugin.MM.deserialize("<dark_aqua><bold>Waypoints</bold></dark_aqua> <dark_gray>\u2022 <red>Delete"));
        holder.inventory = inv;
        fillSubmenu(inv);

        Material mat = safeMaterial(jwp.getWaypointManager().getWaypointIcon(player, wpName), Material.COMPASS);
        inv.setItem(13, item(
                mat,
                "<red><bold>" + CrossplayCorePlugin.escapeMiniMessage(wpName) + "</bold></red>",
                List.of(
                        "<gray>World: <white>" + formatWorld(loc.getWorld()) + "</white></gray>",
                        "<gray>Coords: <white>" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ() + "</white></gray>",
                        "",
                        "<red>This cannot be undone.</red>"
                ),
                "noop", wpName, returnPage, false
        ));

        inv.setItem(21, item(
                Material.LIME_CONCRETE,
                "<green><bold>Keep Waypoint</bold></green>",
                List.of(
                        "<gray>Cancel and keep this waypoint.</gray>",
                        "",
                        "<yellow>\u25B8 Click to go back</yellow>"
                ),
                "open_actions", wpName, returnPage, false
        ));

        inv.setItem(23, item(
                Material.RED_CONCRETE,
                "<red><bold>Confirm Delete</bold></red>",
                List.of(
                        "<gray>Permanently remove <white>" + CrossplayCorePlugin.escapeMiniMessage(wpName) + "</white>.</gray>",
                        "",
                        "<red>\u25B8 Click to delete forever</red>"
                ),
                "do_delete", wpName, returnPage, false
        ));

        inv.setItem(36, backButton("Return to Waypoint", "open_actions", returnPage));
        inv.setItem(40, closeButton());
        player.openInventory(inv);
    }

    public void openSettings(Player player) {
        PlayerPreferences prefs = jwp.getPreferencesManager().getPreferences(player);

        WpHolder holder = new WpHolder(Screen.SETTINGS, null, 0);
        Inventory inv = Bukkit.createInventory(holder, 45,
                CrossplayCorePlugin.MM.deserialize("<dark_aqua><bold>Waypoints</bold></dark_aqua> <dark_gray>\u2022 <dark_gray>Settings"));
        holder.inventory = inv;
        fillSubmenu(inv);

        // Row 1 centered 3 categories (11, 13, 15)
        inv.setItem(11, item(
                Material.SPECTRAL_ARROW,
                "<aqua><bold>Arrow Design</bold></aqua>",
                List.of(
                        "<gray>Choose your 3D floating GPS style.</gray>",
                        "<gray>Current: <white>" + prettify(prefs.getArrowDesign()) + "</white></gray>",
                        "",
                        "<yellow>\u25B8 Click to choose design</yellow>"
                ),
                "open_designs", null, 0, false
        ));

        inv.setItem(13, item(
                Material.JUKEBOX,
                "<gold><bold>Arrival Sound</bold></gold>",
                List.of(
                        "<gray>Pick the sound played when you arrive.</gray>",
                        "<gray>Current: <white>" + prettify(prefs.getArrivalSound()) + "</white></gray>",
                        "",
                        "<yellow>\u25B8 Click to choose sound</yellow>"
                ),
                "open_sounds", null, 0, false
        ));

        inv.setItem(15, item(
                Material.BLAZE_POWDER,
                "<light_purple><bold>Arrival Particle</bold></light_purple>",
                List.of(
                        "<gray>Pick the visual effect on arrival.</gray>",
                        "<gray>Current: <white>" + prettify(prefs.getArrivalParticle()) + "</white></gray>",
                        "",
                        "<yellow>\u25B8 Click to choose particle</yellow>"
                ),
                "open_particles", null, 0, false
        ));

        // Row 2 centered 5 toggles (20..24)
        inv.setItem(20, toggleItem(
                prefs.isDistanceEnabled() ? Material.SPYGLASS : Material.GRAY_DYE,
                "Distance Bar",
                "Show live distance in the top bar.",
                prefs.isDistanceEnabled(),
                "toggle_distance"
        ));
        inv.setItem(21, toggleItem(
                prefs.isGuidanceMessagesEnabled() ? Material.WRITABLE_BOOK : Material.GRAY_DYE,
                "Guidance Messages",
                "Show helpful tips while navigating.",
                prefs.isGuidanceMessagesEnabled(),
                "toggle_guidance"
        ));
        inv.setItem(22, toggleItem(
                prefs.isSilentMode() ? Material.BARRIER : Material.LIME_DYE,
                "Silent Mode",
                "Mute extra waypoint chat notices.",
                prefs.isSilentMode(),
                "toggle_silent"
        ));
        boolean soundOn = !prefs.isSoundDisabled();
        inv.setItem(23, toggleItem(
                soundOn ? Material.NOTE_BLOCK : Material.GRAY_DYE,
                "Arrival Sound FX",
                "Play a sound when reaching a waypoint.",
                soundOn,
                "toggle_sound"
        ));
        boolean particlesOn = !prefs.isParticlesDisabled();
        inv.setItem(24, toggleItem(
                particlesOn ? Material.FIREWORK_STAR : Material.GRAY_DYE,
                "Arrival Particles",
                "Show a particle burst on arrival.",
                particlesOn,
                "toggle_particles"
        ));

        inv.setItem(36, backButton("Return to Waypoints", "open_main", 0));
        inv.setItem(40, closeButton());
        player.openInventory(inv);
    }

    public void openDesigns(Player player) {
        PlayerPreferences prefs = jwp.getPreferencesManager().getPreferences(player);
        String current = prefs.getArrowDesign();
        Map<String, ArrowDesign> designs = jwp.getGuiManager().getArrowRenderer().getArrowDesigns();

        WpHolder holder = new WpHolder(Screen.DESIGNS, null, 0);
        Inventory inv = Bukkit.createInventory(holder, 45,
                CrossplayCorePlugin.MM.deserialize("<dark_aqua><bold>Waypoints</bold></dark_aqua> <dark_gray>\u2022 <dark_gray>Designs"));
        holder.inventory = inv;
        fillSubmenu(inv);

        int i = 0;
        for (Map.Entry<String, ArrowDesign> entry : designs.entrySet()) {
            if (i >= DESIGN_SLOTS.length) {
                break;
            }
            String id = entry.getKey();
            ArrowDesign design = entry.getValue();
            boolean selected = id.equalsIgnoreCase(current);
            Material mat = safeMaterial(design.getMainMaterial(), Material.SPECTRAL_ARROW);

            List<String> lore = new ArrayList<>();
            if (design.getDescription() != null && !design.getDescription().isBlank()) {
                lore.add("<gray>" + CrossplayCorePlugin.escapeMiniMessage(design.getDescription()) + "</gray>");
            }
            lore.add("<gray>Shape: <white>" + prettify(design.getShape()) + "</white></gray>");
            if (design.getAnimation() != null && !design.getAnimation().isBlank() && !design.getAnimation().equalsIgnoreCase("none")) {
                lore.add("<gray>Motion: <white>" + prettify(design.getAnimation()) + "</white></gray>");
            }
            lore.add("");
            lore.add(selected ? "<green><bold>Selected</bold></green>" : "<yellow>\u25B8 Click to select design</yellow>");

            inv.setItem(DESIGN_SLOTS[i++], item(
                    mat,
                    (selected ? "<green><bold>" : "<aqua><bold>") + CrossplayCorePlugin.escapeMiniMessage(prettify(design.getName() != null ? design.getName() : id)) + "</bold>",
                    lore,
                    "set_design", id, 0, selected
            ));
        }

        inv.setItem(36, backButton("Return to Settings", "open_settings", 0));
        inv.setItem(40, closeButton());
        player.openInventory(inv);
    }

    public void openSounds(Player player) {
        PlayerPreferences prefs = jwp.getPreferencesManager().getPreferences(player);
        String current = prefs.getArrivalSound();
        Map<String, String> sounds = loadConfigSection("sounds.available");
        Map<String, Material> icons = jwp.getGuiManager().getSoundIcons();

        WpHolder holder = new WpHolder(Screen.SOUNDS, null, 0);
        Inventory inv = Bukkit.createInventory(holder, 45,
                CrossplayCorePlugin.MM.deserialize("<dark_aqua><bold>Waypoints</bold></dark_aqua> <dark_gray>\u2022 <dark_gray>Sounds"));
        holder.inventory = inv;
        fillSubmenu(inv);

        int i = 0;
        for (Map.Entry<String, String> entry : sounds.entrySet()) {
            if (i >= SOUND_SLOTS.length) {
                break;
            }
            String id = entry.getKey();
            boolean selected = id.equalsIgnoreCase(current);
            Material mat = safeMaterial(icons != null ? icons.get(id) : null, Material.NOTE_BLOCK);

            List<String> lore = List.of(
                    "<gray>Plays a short preview when selected.</gray>",
                    "",
                    selected ? "<green><bold>Selected</bold></green>" : "<yellow>\u25B8 Click to preview & select</yellow>"
            );
            inv.setItem(SOUND_SLOTS[i++], item(
                    mat,
                    (selected ? "<green><bold>" : "<gold><bold>") + prettify(id) + "</bold>",
                    lore,
                    "set_sound", id, 0, selected
            ));
        }

        inv.setItem(36, backButton("Return to Settings", "open_settings", 0));
        inv.setItem(40, closeButton());
        player.openInventory(inv);
    }

    public void openParticles(Player player) {
        PlayerPreferences prefs = jwp.getPreferencesManager().getPreferences(player);
        String current = prefs.getArrivalParticle();
        Map<String, String> particles = loadConfigSection("particles.available");
        Map<String, Material> icons = jwp.getGuiManager().getParticleIcons();

        WpHolder holder = new WpHolder(Screen.PARTICLES, null, 0);
        Inventory inv = Bukkit.createInventory(holder, 45,
                CrossplayCorePlugin.MM.deserialize("<dark_aqua><bold>Waypoints</bold></dark_aqua> <dark_gray>\u2022 <dark_gray>Particles"));
        holder.inventory = inv;
        fillSubmenu(inv);

        int i = 0;
        for (Map.Entry<String, String> entry : particles.entrySet()) {
            if (i >= PARTICLE_SLOTS.length) {
                break;
            }
            String id = entry.getKey();
            String desc = entry.getValue();
            boolean selected = id.equalsIgnoreCase(current);
            Material mat = safeMaterial(icons != null ? icons.get(id) : null, Material.BLAZE_POWDER);

            List<String> lore = List.of(
                    "<gray>" + CrossplayCorePlugin.escapeMiniMessage(desc) + "</gray>",
                    "",
                    selected ? "<green><bold>Selected</bold></green>" : "<yellow>\u25B8 Click to select particle</yellow>"
            );
            inv.setItem(PARTICLE_SLOTS[i++], item(
                    mat,
                    (selected ? "<green><bold>" : "<light_purple><bold>") + prettify(id) + "</bold>",
                    lore,
                    "set_particle", id, 0, selected
            ));
        }

        inv.setItem(36, backButton("Return to Settings", "open_settings", 0));
        inv.setItem(40, closeButton());
        player.openInventory(inv);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof WpHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) {
            return;
        }
        var pdc = clicked.getItemMeta().getPersistentDataContainer();
        String action = pdc.get(actionKey, PersistentDataType.STRING);
        if (action == null || action.isEmpty() || action.equals("noop")) {
            return;
        }
        String value = pdc.get(valueKey, PersistentDataType.STRING);
        Integer pVal = pdc.get(pageKey, PersistentDataType.INTEGER);
        int page = pVal != null ? pVal : holder.page;

        switch (action) {
            case "close" -> player.closeInventory();
            case "back_travel" -> {
                player.closeInventory();
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        Bukkit.dispatchCommand(player, "travel");
                    }
                });
            }
            case "open_main", "main_page" -> openMain(player, page);
            case "cycle_sort" -> {
                jwp.getGuiManager().cycleSortMode(player);
                openMain(player, 0);
            }
            case "stop_nav" -> {
                jwp.getNavigationManager().removeActiveWaypoint(player);
                player.sendMessage(CrossplayCorePlugin.MM.deserialize("<aqua><bold>Waypoints</bold></aqua> <dark_gray>></dark_gray> <gray>Navigation stopped.</gray>"));
                openMain(player, holder.page);
            }
            case "open_actions" -> {
                if (value != null) {
                    openActions(player, value, holder.page);
                }
            }
            case "follow_wp" -> {
                if (value != null) {
                    Location loc = jwp.getWaypointManager().getWaypoint(player, value);
                    if (loc != null) {
                        jwp.getNavigationManager().activateWaypoint(player, value, loc);
                        player.closeInventory();
                    } else {
                        openMain(player, holder.page);
                    }
                }
            }
            case "tp_wp" -> {
                if (value != null) {
                    player.closeInventory();
                    wtpManager.startTeleport(player, value, "wp");
                }
            }
            case "confirm_delete" -> {
                if (value != null) {
                    openConfirmDelete(player, value, holder.page);
                }
            }
            case "do_delete" -> {
                if (value != null) {
                    if (jwp.getWaypointManager().deleteWaypoint(player, value)) {
                        player.sendMessage(CrossplayCorePlugin.MM.deserialize("<aqua><bold>Waypoints</bold></aqua> <dark_gray>></dark_gray> <gray>Deleted waypoint <white>" + CrossplayCorePlugin.escapeMiniMessage(value) + "</white>.</gray>"));
                    }
                    openMain(player, 0);
                }
            }
            case "open_settings" -> openSettings(player);
            case "open_designs" -> openDesigns(player);
            case "open_sounds" -> openSounds(player);
            case "open_particles" -> openParticles(player);
            case "toggle_distance" -> {
                PlayerPreferences prefs = jwp.getPreferencesManager().getPreferences(player);
                prefs.setDistanceEnabled(!prefs.isDistanceEnabled());
                jwp.getPreferencesManager().saveUserPreferences();
                openSettings(player);
            }
            case "toggle_guidance" -> {
                PlayerPreferences prefs = jwp.getPreferencesManager().getPreferences(player);
                prefs.setGuidanceMessagesEnabled(!prefs.isGuidanceMessagesEnabled());
                jwp.getPreferencesManager().saveUserPreferences();
                openSettings(player);
            }
            case "toggle_silent" -> {
                PlayerPreferences prefs = jwp.getPreferencesManager().getPreferences(player);
                prefs.setSilentMode(!prefs.isSilentMode());
                jwp.getPreferencesManager().saveUserPreferences();
                openSettings(player);
            }
            case "toggle_sound" -> {
                PlayerPreferences prefs = jwp.getPreferencesManager().getPreferences(player);
                prefs.setSoundDisabled(!prefs.isSoundDisabled());
                jwp.getPreferencesManager().saveUserPreferences();
                openSettings(player);
            }
            case "toggle_particles" -> {
                PlayerPreferences prefs = jwp.getPreferencesManager().getPreferences(player);
                prefs.setParticlesDisabled(!prefs.isParticlesDisabled());
                jwp.getPreferencesManager().saveUserPreferences();
                openSettings(player);
            }
            case "set_design" -> {
                if (value != null) {
                    PlayerPreferences prefs = jwp.getPreferencesManager().getPreferences(player);
                    prefs.setArrowDesign(value);
                    jwp.getPreferencesManager().saveUserPreferences();
                    openDesigns(player);
                }
            }
            case "set_sound" -> {
                if (value != null) {
                    PlayerPreferences prefs = jwp.getPreferencesManager().getPreferences(player);
                    prefs.setArrivalSound(value);
                    jwp.getPreferencesManager().saveUserPreferences();
                    String soundKey = jwp.getConfig().getString("sounds.available." + value);
                    if (soundKey != null && !soundKey.isBlank()) {
                        try {
                            player.playSound(player.getLocation(), soundKey, SoundCategory.MASTER, 1.0f, 1.0f);
                        } catch (Throwable ignored) {
                        }
                    }
                    openSounds(player);
                }
            }
            case "set_particle" -> {
                if (value != null) {
                    PlayerPreferences prefs = jwp.getPreferencesManager().getPreferences(player);
                    prefs.setArrivalParticle(value);
                    jwp.getPreferencesManager().saveUserPreferences();
                    openParticles(player);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof WpHolder) {
            event.setCancelled(true);
        }
    }

    private void fillSubmenu(Inventory inv) {
        ItemStack black = pane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack gray = pane(Material.GRAY_STAINED_GLASS_PANE);
        ItemStack lightBlue = pane(Material.LIGHT_BLUE_STAINED_GLASS_PANE);
        for (int s : SUB_BORDER_BLACK) {
            inv.setItem(s, black);
        }
        for (int s : SUB_BORDER_ACCENT) {
            inv.setItem(s, lightBlue);
        }
        for (int s : SUB_INNER_GRAY) {
            inv.setItem(s, gray);
        }
    }

    private ItemStack toggleItem(Material mat, String label, String desc, boolean enabled, String action) {
        String state = enabled ? "<green><bold>ON</bold></green>" : "<red><bold>OFF</bold></red>";
        return item(
                mat,
                (enabled ? "<green><bold>" : "<gray><bold>") + label + "</bold>",
                List.of(
                        "<gray>" + desc + "</gray>",
                        "<gray>Status: " + state + "</gray>",
                        "",
                        "<yellow>\u25B8 Click to toggle</yellow>"
                ),
                action, null, 0, enabled
        );
    }

    private ItemStack backButton(String subtitle, String action, int page) {
        return item(
                Material.ARROW,
                "<yellow><bold>\u2190 Back</bold></yellow>",
                List.of("<gray>" + subtitle + "</gray>"),
                action, null, page, false
        );
    }

    private ItemStack closeButton() {
        return item(
                Material.BARRIER,
                "<red><bold>Close</bold></red>",
                List.of("<gray>Close this menu.</gray>"),
                "close", null, 0, false
        );
    }

    private ItemStack item(Material mat, String nameMm, List<String> loreMm, String action, String value, int page, boolean glow) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(CrossplayCorePlugin.MM.deserialize(nameMm).decoration(TextDecoration.ITALIC, false));
            List<Component> lore = new ArrayList<>(loreMm.size());
            for (String line : loreMm) {
                lore.add(line.isEmpty()
                        ? Component.empty()
                        : CrossplayCorePlugin.MM.deserialize(line).decoration(TextDecoration.ITALIC, false));
            }
            meta.lore(lore);
            if (glow) {
                meta.addEnchant(Enchantment.UNBREAKING, 1, true);
                meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
            if (value != null) {
                meta.getPersistentDataContainer().set(valueKey, PersistentDataType.STRING, value);
            }
            meta.getPersistentDataContainer().set(pageKey, PersistentDataType.INTEGER, page);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private Map<String, String> loadConfigSection(String path) {
        Map<String, String> out = new LinkedHashMap<>();
        ConfigurationSection sec = jwp.getConfig().getConfigurationSection(path);
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                out.put(key, sec.getString(key, key));
            }
        }
        return out;
    }

    private static ItemStack pane(Material mat) {
        ItemStack p = new ItemStack(mat);
        ItemMeta meta = p.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(" "));
            p.setItemMeta(meta);
        }
        return p;
    }

    private static Material safeMaterial(Material m, Material fallback) {
        return (m != null && m.isItem() && m != Material.AIR) ? m : fallback;
    }

    private static String formatWorld(World world) {
        return switch (world.getEnvironment()) {
            case NORMAL -> "Overworld";
            case NETHER -> "The Nether";
            case THE_END -> "The End";
            default -> world.getName();
        };
    }

    private static String prettify(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String[] parts = raw.replace('-', ' ').replace('_', ' ').trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            String w = parts[i].toLowerCase(Locale.ROOT);
            if (w.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return sb.toString();
    }

    private static boolean isBedrockPlayer(Player player) {
        try {
            org.geysermc.floodgate.api.FloodgateApi api = org.geysermc.floodgate.api.FloodgateApi.getInstance();
            if (api != null && api.isFloodgatePlayer(player.getUniqueId())) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        return player.getName().startsWith(".");
    }

    private enum Screen {
        MAIN, ACTIONS, CONFIRM_DELETE, SETTINGS, DESIGNS, SOUNDS, PARTICLES
    }

    private static final class WpHolder implements InventoryHolder {
        final Screen screen;
        final String wpName;
        final int page;
        Inventory inventory;

        WpHolder(Screen screen, String wpName, int page) {
            this.screen = screen;
            this.wpName = wpName;
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
