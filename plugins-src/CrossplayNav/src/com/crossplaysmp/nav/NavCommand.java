package com.crossplaysmp.nav;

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

    public NavCommand(JWaypoints jwp) {
        this.jwp = jwp;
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
                player.sendMessage(CrossplayNavPlugin.MM.deserialize("<gray>Navigation stopped.</gray>"));
                return true;
            }
            sendUsage(player);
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
            player.sendMessage(CrossplayNavPlugin.MM.deserialize(
                    "<red>Coordinates must be valid numbers (or <white>~</white> / <white>~offset</white>)."
            ));
            return true;
        }

        if (!jwp.getWaypointManager().isValidCoordinate(x, y, z)
                || y < world.getMinHeight()
                || y > world.getMaxHeight()) {
            player.sendMessage(CrossplayNavPlugin.MM.deserialize(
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
        player.sendMessage(CrossplayNavPlugin.MM.deserialize(
                "<gray>Usage: <white>/nav <x> <y> <z></white> <dark_gray>|</dark_gray> "
                        + "<white>/nav <x> <z></white> <dark_gray>|</dark_gray> "
                        + "<white>/nav off</white>"
        ));
    }
}
