package com.crossplaysmp.nav;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class BedrockGuideCommand implements CommandExecutor {
    private record GuideEntry(String title, String body) {}

    private static final Set<String> ALLOWED_RETURNS = Set.of(
            "tutorials", "market", "progress", "travel", "tools", "menu"
    );

    private static final Map<String, GuideEntry> GUIDES = Map.of(
            "economy", new GuideEntry(
                    "§b§lCrossplay SMP §8| §eMarket Guide",
                    String.join("\n",
                            "§7Buy & sell items in the server shop,",
                            "§7drop items in the sell box, or trade",
                            "§7with players via auctions & chest shops.",
                            "§8- Server shop pays 25% of buy price",
                            "§8- Chest shop: Crouch + hit a chest",
                            "§8- Player trade: Crouch + tap player",
                            "",
                            "§eCommands:",
                            "§f/shop | /sellbox | /sellall",
                            "§f/auctions (/ah sell <price>)",
                            "§f/quickshop | /trade | /balance | /pay"
                    )
            ),
            "nav", new GuideEntry(
                    "§b§lCrossplay SMP §8| §aTravel Guide",
                    String.join("\n",
                            "§7Save homes, mark up to 20 waypoints",
                            "§7with a 3D GPS arrow, or teleport to",
                            "§7spawn, waypoints, and friends.",
                            "§8- 8 homes ($100 per TP)",
                            "§8- Waypoint TP: $200 | TPA: $150 | Back: $300",
                            "§8- All teleports have a 5s warmup",
                            "",
                            "§eCommands:",
                            "§f/homes (/sethome, /delhome)",
                            "§f/waypoints | /waypointtp | /navigate <x> <z>",
                            "§f/spawn | /tpa | /back | /sidebar"
                    )
            ),
            "claims", new GuideEntry(
                    "§b§lCrossplay SMP §8| §6Claims Guide",
                    String.join("\n",
                            "§7Protect your base from griefing and",
                            "§7lock individual chests, doors & furnaces.",
                            "§8- Tap 2 opposite corners with a Golden Shovel",
                            "§8- Start with 150 blocks (+120/hr played)",
                            "§8- Buy extra blocks ($5) or sell ($2.50)",
                            "",
                            "§eCommands:",
                            "§f/claims (GUI, borders & free shovel)",
                            "§f/trust | /untrust | /claimslist | /abandonclaim",
                            "§f/buyclaimblocks | /lock | /unlock"
                    )
            ),
            "rpg", new GuideEntry(
                    "§b§lCrossplay SMP §8| §dProgress Guide",
                    String.join("\n",
                            "§7Level RPG skills for permanent buffs,",
                            "§7finish 9 daily quests for cash, unlock",
                            "§780+ custom enchants & join fish contests.",
                            "§8- Enemies scale with your Skill Total (+XP)",
                            "§8- Overworld dungeons, Nether castles,",
                            "§8  and a tougher End dimension",
                            "",
                            "§eCommands:",
                            "§f/skills | /dailyquests (/dq)",
                            "§f/enchantments (/ce) | /tinkerer | /blacksmith",
                            "§f/fish (/emf shop, /emf toggle fishing)"
                    )
            ),
            "qol", new GuideEntry(
                    "§b§lCrossplay SMP §8| §fTools Guide",
                    String.join("\n",
                            "§7Quality-of-life tools and survival extras.",
                            "§8- 18-slot Backpack kept on death",
                            "§8- 30-min graves (items + 75% XP)",
                            "§8- Crouch-mine ores & chop base log",
                            "§8- Auto-sort chests & 2-Iron elevators",
                            "§8- Grindstone + Book salvages enchants",
                            "§8- Pet Totem saves a pet from death",
                            "",
                            "§eCommands:",
                            "§f/backpack | /graves list | /sort",
                            "§f/veinminer toggle | /sit | /lay | /crawl"
                    )
            ),
            "vip", new GuideEntry(
                    "§b§lCrossplay SMP §8| §aVIP Guide",
                    String.join("\n",
                            "§7Permanent rank bought with in-game cash",
                            "§7from the main hub ($25,000).",
                            "§a+ §f36-slot Backpack & 6-row Ender Chest",
                            "§a+ §f15 Homes & Free /homes, /tpa & /wtp",
                            "§a+ §f10 Auction slots & 2% fee (vs. 5%)",
                            "§a+ §fGreen [VIP] tag in chat & tab list",
                            "",
                            "§eCommands:",
                            "§f/menu (unlock) | /workbench | /hat"
                    )
            ),
            "mobile", new GuideEntry(
                    "§b§lCrossplay SMP §8| §bMobile Guide",
                    String.join("\n",
                            "§7Tips for the best experience on phones",
                            "§7and consoles (Bedrock Edition).",
                            "§8- Core menus open as native touch Forms",
                            "§8- /tpa & /trade show Accept/Deny popups",
                            "§eBest Setting: §fSettings > Video >",
                            "§fUI Profile > Classic (fixes chest GUIs)",
                            "",
                            "§eQuick Commands:",
                            "§f/menu | /sell hand | /sellbox"
                    )
            )
    );

    private final CrossplayNavPlugin plugin;

    public BedrockGuideCommand(CrossplayNavPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }
        if (args.length < 1) {
            player.sendMessage(CrossplayNavPlugin.MM.deserialize("<red>Usage: /bguide <topic> [returnMenu]"));
            return true;
        }

        String topic = args[0].toLowerCase(Locale.ROOT);
        GuideEntry entry = GUIDES.get(topic);
        if (entry == null) {
            player.sendMessage(CrossplayNavPlugin.MM.deserialize("<red>Unknown guide topic: <white>" + CrossplayNavPlugin.escapeMiniMessage(topic)));
            return true;
        }

        String requestedReturn = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "tutorials";
        String returnCmd = ALLOWED_RETURNS.contains(requestedReturn) ? requestedReturn : "tutorials";

        if (plugin.getServer().getPluginManager().isPluginEnabled("floodgate")) {
            FloodgateApi api = FloodgateApi.getInstance();
            if (api.isFloodgatePlayer(player.getUniqueId())) {
                SimpleForm.Builder form = SimpleForm.builder()
                        .title(entry.title())
                        .content(entry.body())
                        .button("§e§l< Back")
                        .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                            if (player.isOnline()) {
                                player.chat("/" + returnCmd);
                            }
                        }));
                api.sendForm(player.getUniqueId(), form);
                return true;
            }
        }

        player.chat("/guide " + topic);
        return true;
    }
}
