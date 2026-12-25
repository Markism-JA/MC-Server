package com.crossplaysmp.core.nav;

import com.crossplaysmp.core.CrossplayCorePlugin;
import com.crossplaysmp.core.pins.PublicPinStore;

import me.jWaypoints.JWaypoints;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class NavCommand implements CommandExecutor, TabCompleter {
    private final JWaypoints jwp;
    private final PublicPinStore pinStore;

    public NavCommand(JWaypoints jwp, PublicPinStore pinStore) {
        this.jwp = jwp;
        this.pinStore = pinStore;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }

        if (args.length == 1) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("off") || sub.equals("stop") || sub.equals("clear")) {
                jwp.getNavigationManager().removeActiveWaypoint(player);
                player.sendMessage(CrossplayCorePlugin.MM.deserialize("<gray>Navigation stopped.</gray>"));
                return true;
            }
            PublicPinStore.PublicPin pin = pinStore.getPin(args[0]);
            if (pin == null) {
                player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                        "<red>Public pin '<white>" + CrossplayCorePlugin.escapeMiniMessage(args[0])
                                + "</white>' not found. Run <white>/pin list</white> or <white>/nav <x> [y] <z></white>."
                ));
                return true;
            }
            Location target = pin.toLocation();
            if (target == null || target.getWorld() == null) {
                player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                        "<red>The world for pin '<white>" + CrossplayCorePlugin.escapeMiniMessage(pin.name())
                                + "</white>' is not loaded."
                ));
                return true;
            }
            if (!target.getWorld().equals(player.getWorld())) {
                String portalHint = PublicPinStore.linkedPortalHint(target.getWorld(), pin.x(), pin.z());
                player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                        "<#E8D72D>Public pin <white>" + CrossplayCorePlugin.escapeMiniMessage(pin.name())
                                + "</white> is in <white>" + PublicPinStore.formatWorldName(pin.worldName())
                                + "</white> (" + pin.x() + ", " + pin.y() + ", " + pin.z() + ")"
                                + (portalHint.isEmpty() ? "" : " <dark_gray>• " + portalHint + "</dark_gray>")
                                + ". <gray>Use <white>/wtp " + CrossplayCorePlugin.escapeMiniMessage(pin.name())
                                + "</white> to teleport directly.</gray>"
                ));
                return true;
            }
            jwp.getNavigationManager().activateWaypoint(player, "Pin: " + pin.name(), target);
            player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                    "<green>Navigating to public pin <gold>" + CrossplayCorePlugin.escapeMiniMessage(pin.name())
                            + "</gold> <gray>(" + pin.x() + ", " + pin.y() + ", " + pin.z()
                            + ") by " + CrossplayCorePlugin.escapeMiniMessage(pin.ownerName()) + ".</gray>"
            ));
            return true;
        }

        World world = player.getWorld();
        Location playerLoc = player.getLocation();
        double x;
        double y;
        double z;

        try {
            if (args.length == 2) {
                x = parseCoord(args[0], playerLoc.getX());
                z = parseCoord(args[1], playerLoc.getZ());
                int blockX = (int) Math.floor(x);
                int blockZ = (int) Math.floor(z);
                if (world.getEnvironment() == World.Environment.NORMAL
                        && world.isChunkLoaded(blockX >> 4, blockZ >> 4)) {
                    y = world.getHighestBlockYAt(blockX, blockZ) + 1.0;
                } else {
                    y = Math.floor(playerLoc.getY());
                }
            } else if (args.length == 3) {
                x = parseCoord(args[0], playerLoc.getX());
                y = parseCoord(args[1], playerLoc.getY());
                z = parseCoord(args[2], playerLoc.getZ());
            } else {
                sendUsage(player);
                return true;
            }
        } catch (NumberFormatException ex) {
            player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                    "<red>Coordinates must be valid numbers (or <white>~</white> / <white>~offset</white>)."
            ));
            return true;
        }

        if (!jwp.getWaypointManager().isValidCoordinate(x, y, z)
                || y < world.getMinHeight()
                || y > world.getMaxHeight()) {
            player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                    "<red>Those coordinates are outside the valid bounds of this world."
            ));
            return true;
        }

        int bx = (int) Math.floor(x);
        int by = (int) Math.floor(y);
        int bz = (int) Math.floor(z);
        String name = String.format("Coords (%d, %d, %d)", bx, by, bz);
        Location target = new Location(world, bx + 0.5, y, bz + 0.5);

        jwp.getNavigationManager().activateWaypoint(player, name, target);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player player)) {
            return Collections.emptyList();
        }
        Location loc = player.getLocation();
        List<String> suggestions = new ArrayList<>();
        if (args.length == 1) {
            suggestions.add("off");
            List<String> pinNames = new ArrayList<>();
            for (PublicPinStore.PublicPin pin : pinStore.getAllPins()) {
                pinNames.add(pin.name());
            }
            pinNames.sort(String.CASE_INSENSITIVE_ORDER);
            suggestions.addAll(pinNames);
            suggestions.add(String.valueOf(loc.getBlockX()));
        } else if (args.length == 2) {
            suggestions.add(String.valueOf(loc.getBlockY()));
            suggestions.add(String.valueOf(loc.getBlockZ()));
        } else if (args.length == 3) {
            suggestions.add(String.valueOf(loc.getBlockZ()));
        }
        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        suggestions.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(prefix));
        return suggestions;
    }

    private static double parseCoord(String token, double current) {
        if (token.equals("~")) {
            return current;
        }
        if (token.startsWith("~")) {
            return current + Double.parseDouble(token.substring(1));
        }
        return Double.parseDouble(token);
    }

    private static void sendUsage(Player player) {
        player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                "<gray>Usage: <white>/nav <pin></white> <dark_gray>|</dark_gray> "
                        + "<white>/nav <x> <y> <z></white> <dark_gray>|</dark_gray> "
                        + "<white>/nav <x> <z></white> <dark_gray>|</dark_gray> "
                        + "<white>/nav off</white>"
        ));
    }
}
