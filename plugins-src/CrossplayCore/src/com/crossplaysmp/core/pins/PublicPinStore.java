package com.crossplaysmp.core.pins;

import com.crossplaysmp.core.CrossplayCoreConfig;
import com.crossplaysmp.core.CrossplayCorePlugin;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;

public final class PublicPinStore implements CommandExecutor, TabCompleter {
    public static final String ADMIN_PERM = "crossplaycore.pin.admin";
    public static final Set<String> RESERVED_NAMES = Set.of(
            "list", "off", "stop", "clear", "help",
            "remove", "delete", "del", "set", "add", "create"
    );
    private static final Pattern NAME_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,24}$");

    private final CrossplayCorePlugin plugin;
    private final int maxPinsPerPlayer;
    private final File file;
    private final Map<String, PublicPin> pins = new ConcurrentHashMap<>();
    private final Object saveLock = new Object();
    private final AtomicBoolean dirty = new AtomicBoolean(false);
    private final AtomicLong saveVersion = new AtomicLong(0L);
    private volatile String pendingYaml;
    private volatile Runnable onChange;

    public PublicPinStore(CrossplayCorePlugin plugin, CrossplayCoreConfig config) {
        this.plugin = plugin;
        this.maxPinsPerPlayer = config.getMaxPinsPerPlayer();
        if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
            plugin.getLogger().warning("Could not create plugin data folder: " + plugin.getDataFolder());
        }
        this.file = new File(plugin.getDataFolder(), "pins.yml");
        if (!this.file.exists()) {
            File legacyFile = new File(plugin.getServer().getPluginsFolder(), "CrossplayNav/pins.yml");
            if (legacyFile.isFile()) {
                try {
                    Files.copy(legacyFile.toPath(), this.file.toPath());
                    plugin.getLogger().info("Migrated legacy pins.yml from CrossplayNav to CrossplayCore.");
                } catch (IOException ex) {
                    plugin.getLogger().warning("Failed to migrate legacy pins.yml from CrossplayNav: " + ex.getMessage());
                }
            }
        }
        load();
    }

    public void setOnChange(Runnable onChange) {
        this.onChange = onChange;
    }

    public Collection<PublicPin> getAllPins() {
        return Collections.unmodifiableCollection(pins.values());
    }

    public int getMaxPinsPerPlayer() {
        return maxPinsPerPlayer;
    }

    public PublicPin getPin(String name) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        return pins.get(name.toLowerCase(Locale.ROOT));
    }

    private void load() {
        pins.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section = cfg.getConfigurationSection("pins");
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            ConfigurationSection node = section.getConfigurationSection(key);
            if (node == null) {
                continue;
            }
            String name = node.getString("name", key);
            String ownerRaw = node.getString("ownerId");
            String ownerName = node.getString("ownerName", "Unknown");
            String worldName = node.getString("world", "world");
            int x = node.getInt("x");
            int y = node.getInt("y");
            int z = node.getInt("z");
            long createdAt = node.getLong("createdAt", System.currentTimeMillis());
            if (ownerRaw == null) {
                continue;
            }
            try {
                UUID ownerId = UUID.fromString(ownerRaw);
                pins.put(key.toLowerCase(Locale.ROOT),
                        new PublicPin(name, ownerId, ownerName, worldName, x, y, z, createdAt));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    private void saveAsync() {
        YamlConfiguration cfg = new YamlConfiguration();
        for (Map.Entry<String, PublicPin> entry : pins.entrySet()) {
            PublicPin pin = entry.getValue();
            String path = "pins." + entry.getKey() + ".";
            cfg.set(path + "name", pin.name());
            cfg.set(path + "ownerId", pin.ownerId().toString());
            cfg.set(path + "ownerName", pin.ownerName());
            cfg.set(path + "world", pin.worldName());
            cfg.set(path + "x", pin.x());
            cfg.set(path + "y", pin.y());
            cfg.set(path + "z", pin.z());
            cfg.set(path + "createdAt", pin.createdAt());
        }
        pendingYaml = cfg.saveToString();
        saveVersion.incrementAndGet();
        dirty.set(true);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, this::flushPendingYaml);
    }

    private void flushPendingYaml() {
        synchronized (saveLock) {
            if (!dirty.get()) {
                return;
            }
            long versionSnapshot = saveVersion.get();
            String data = pendingYaml;
            if (data == null) {
                return;
            }
            Path target = file.toPath();
            Path tmp = file.toPath().resolveSibling("pins.yml.tmp");
            try {
                Files.writeString(tmp, data, StandardCharsets.UTF_8);
                try {
                    Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException ex) {
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                }
                if (saveVersion.get() == versionSnapshot) {
                    dirty.set(false);
                }
            } catch (IOException ex) {
                plugin.getLogger().warning("Failed to save pins.yml: " + ex.getMessage());
            }
        }
    }

    public void shutdown() {
        if (dirty.get()) {
            flushPendingYaml();
        }
    }

    private void notifyChange() {
        Runnable cb = this.onChange;
        if (cb != null) {
            cb.run();
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmdName = command.getName().toLowerCase(Locale.ROOT);
        if (cmdName.equals("unpin")) {
            handleUnpin(sender, args);
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
            handleList(sender);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("help")) {
            sender.sendMessage(CrossplayCorePlugin.MM.deserialize(
                    "<aqua><bold>Public Map Pins</bold></aqua>\n"
                            + " <dark_gray>•</dark_gray> <white>/pin <name></white> <gray>— pin your current spot on the map</gray>\n"
                            + " <dark_gray>•</dark_gray> <white>/pin list</white> <gray>— list all public pins</gray>\n"
                            + " <dark_gray>•</dark_gray> <white>/pin remove <name></white> <gray>or</gray> <white>/unpin <name></white> <gray>— delete a pin</gray>"
            ));
            return true;
        }
        if (sub.equals("remove") || sub.equals("delete") || sub.equals("del")) {
            handleUnpin(sender, Arrays.copyOfRange(args, 1, args.length));
            return true;
        }
        if (sub.equals("set") || sub.equals("add") || sub.equals("create")) {
            if (args.length < 2) {
                sender.sendMessage(CrossplayCorePlugin.MM.deserialize("<gray>Usage: <white>/pin <name></white>"));
                return true;
            }
            handlePin(sender, args[1]);
            return true;
        }
        handlePin(sender, args[0]);
        return true;
    }

    private void handleList(CommandSender sender) {
        if (pins.isEmpty()) {
            sender.sendMessage(CrossplayCorePlugin.MM.deserialize(
                    "<gray>No public map pins yet. Create one with <white>/pin <name></white>."
            ));
            return;
        }
        List<PublicPin> sorted = new ArrayList<>(pins.values());
        sorted.sort(Comparator.comparing(PublicPin::name, String.CASE_INSENSITIVE_ORDER));
        sender.sendMessage(CrossplayCorePlugin.MM.deserialize(
                "<aqua><bold>Public Map Pins</bold></aqua> <dark_gray>(" + sorted.size() + ")</dark_gray>"
        ));
        for (PublicPin pin : sorted) {
            String dim = formatWorldName(pin.worldName());
            sender.sendMessage(CrossplayCorePlugin.MM.deserialize(
                    " <dark_gray>•</dark_gray> <white>" + CrossplayCorePlugin.escapeMiniMessage(pin.name())
                            + "</white> <gray>— " + CrossplayCorePlugin.escapeMiniMessage(dim)
                            + " (" + pin.x() + ", " + pin.y() + ", " + pin.z() + ")"
                            + " <dark_gray>by " + CrossplayCorePlugin.escapeMiniMessage(pin.ownerName()) + "</dark_gray>"
            ));
        }
        sender.sendMessage(CrossplayCorePlugin.MM.deserialize(
                "<gray>Use <white>/wtp <name></white> to teleport or <white>/nav <name></white> for 3D GPS.</gray>"
        ));
    }

    private void handlePin(CommandSender sender, String rawName) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players.");
            return;
        }
        if (!NAME_PATTERN.matcher(rawName).matches()) {
            player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                    "<red>Pin name must be 1–24 characters (letters, numbers, _ or -)."
            ));
            return;
        }

        String key = rawName.toLowerCase(Locale.ROOT);
        if (RESERVED_NAMES.contains(key)) {
            player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                    "<red>That pin name is reserved. Please pick a different name."
            ));
            return;
        }
        PublicPin existing = pins.get(key);
        boolean isAdmin = player.hasPermission(ADMIN_PERM);

        if (existing != null && !existing.ownerId().equals(player.getUniqueId()) && !isAdmin) {
            player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                    "<red>Pin '<white>" + CrossplayCorePlugin.escapeMiniMessage(existing.name())
                            + "</white>' is already owned by <white>"
                            + CrossplayCorePlugin.escapeMiniMessage(existing.ownerName()) + "</white>."
            ));
            return;
        }

        if (existing == null && !isAdmin) {
            long count = pins.values().stream()
                    .filter(p -> p.ownerId().equals(player.getUniqueId()))
                    .count();
            if (count >= maxPinsPerPlayer) {
                player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                        "<red>You reached the limit of <white>" + maxPinsPerPlayer
                                + "</white> public pins. Remove one with <white>/unpin <name></white>."
                ));
                return;
            }
        }

        Location loc = player.getLocation();
        World world = loc.getWorld();
        if (world == null) {
            return;
        }

        PublicPin pin = new PublicPin(
                rawName,
                player.getUniqueId(),
                player.getName(),
                world.getName(),
                loc.getBlockX(),
                loc.getBlockY(),
                loc.getBlockZ(),
                System.currentTimeMillis()
        );
        pins.put(key, pin);
        saveAsync();
        notifyChange();

        String portalHint = linkedPortalHint(world, pin.x(), pin.z());
        player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                "<green>Pinned <white>" + CrossplayCorePlugin.escapeMiniMessage(pin.name())
                        + "</white> on the map at <gray>" + formatWorldName(world.getName())
                        + " (" + pin.x() + ", " + pin.y() + ", " + pin.z() + ")</gray>"
                        + (portalHint.isEmpty() ? "" : " <dark_gray>• " + portalHint + "</dark_gray>")
                        + " <gray>• Use <white>/wtp " + CrossplayCorePlugin.escapeMiniMessage(pin.name())
                        + "</white> or <white>/nav " + CrossplayCorePlugin.escapeMiniMessage(pin.name()) + "</white></gray>"
        ));
    }

    private void handleUnpin(CommandSender sender, String[] args) {
        if (args.length < 1) {
            sender.sendMessage(CrossplayCorePlugin.MM.deserialize(
                    "<gray>Usage: <white>/pin remove <name></white> <gray>or</gray> <white>/unpin <name></white>"
            ));
            return;
        }
        String key = args[0].toLowerCase(Locale.ROOT);
        PublicPin existing = pins.get(key);
        if (existing == null) {
            sender.sendMessage(CrossplayCorePlugin.MM.deserialize(
                    "<red>Public pin '<white>" + CrossplayCorePlugin.escapeMiniMessage(args[0])
                            + "</white>' not found. Run <white>/pin list</white>."
            ));
            return;
        }

        if (sender instanceof Player player) {
            boolean isAdmin = player.hasPermission(ADMIN_PERM);
            if (!existing.ownerId().equals(player.getUniqueId()) && !isAdmin) {
                player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                        "<red>Only <white>" + CrossplayCorePlugin.escapeMiniMessage(existing.ownerName())
                                + "</white> (or an admin) can remove this pin."
                ));
                return;
            }
        }

        pins.remove(key);
        saveAsync();
        notifyChange();
        sender.sendMessage(CrossplayCorePlugin.MM.deserialize(
                "<gray>Removed public pin <white>" + CrossplayCorePlugin.escapeMiniMessage(existing.name())
                        + "</white> from the map."
        ));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String cmdName = command.getName().toLowerCase(Locale.ROOT);
        if (cmdName.equals("pin")) {
            if (args.length == 1) {
                String prefix = args[0].toLowerCase(Locale.ROOT);
                List<String> out = new ArrayList<>();
                for (String sub : List.of("list", "remove", "set", "help")) {
                    if (sub.startsWith(prefix)) {
                        out.add(sub);
                    }
                }
                return out;
            }
            if (args.length == 2) {
                String sub = args[0].toLowerCase(Locale.ROOT);
                if (sub.equals("remove") || sub.equals("delete") || sub.equals("del")) {
                    return removablePinNames(sender, args[1]);
                }
            }
            return Collections.emptyList();
        }
        // /unpin
        if (args.length != 1) {
            return Collections.emptyList();
        }
        return removablePinNames(sender, args[0]);
    }

    private List<String> removablePinNames(CommandSender sender, String rawPrefix) {
        String prefix = rawPrefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        boolean isConsoleOrAdmin = !(sender instanceof Player p) || p.hasPermission(ADMIN_PERM);
        UUID playerId = (sender instanceof Player p) ? p.getUniqueId() : null;
        for (PublicPin pin : pins.values()) {
            if ((isConsoleOrAdmin || pin.ownerId().equals(playerId))
                    && pin.name().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                out.add(pin.name());
            }
        }
        out.sort(String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    public static String linkedPortalHint(World world, int x, int z) {
        if (world == null) {
            return "";
        }
        return switch (world.getEnvironment()) {
            case NORMAL -> "Nether portal: " + Math.floorDiv(x, 8) + ", " + Math.floorDiv(z, 8);
            case NETHER -> "Overworld portal: " + (x * 8) + ", " + (z * 8);
            default -> "";
        };
    }

    public static String formatWorldName(String worldName) {
        World w = Bukkit.getWorld(worldName);
        if (w != null) {
            return switch (w.getEnvironment()) {
                case NORMAL -> "Overworld";
                case NETHER -> "The Nether";
                case THE_END -> "The End";
                default -> worldName;
            };
        }
        if (worldName.equalsIgnoreCase("world")) {
            return "Overworld";
        }
        if (worldName.equalsIgnoreCase("world_nether")) {
            return "The Nether";
        }
        if (worldName.equalsIgnoreCase("world_the_end")) {
            return "The End";
        }
        return worldName;
    }

    public record PublicPin(
            String name,
            UUID ownerId,
            String ownerName,
            String worldName,
            int x,
            int y,
            int z,
            long createdAt
    ) {
        public Location toLocation() {
            World world = Bukkit.getWorld(worldName);
            if (world == null) {
                return null;
            }
            return new Location(world, x + 0.5, y, z + 0.5);
        }
    }
}
