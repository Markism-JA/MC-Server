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
                    "§3§lCrossplay SMP §r§8| §2§lMarket Guide",
                    String.join("\n",
                            "§fBuy & sell items in the server shop,",
                            "§fdrop items in the sell box, or trade",
                            "§fwith players via chest shops & trading.",
                            "§f- Server shop pays 25% of buy price",
                            "§f- Chest shop: Crouch + hit a chest",
                            "§f- Player trade: Crouch + tap player",
                            "",
                            "§eCommands:",
                            "§b/shop | /sellbox | /sellall",
                            "§b/quickshop | /trade | /balance | /pay"
                    )
            ),
            "nav", new GuideEntry(
                    "§3§lCrossplay SMP §r§8| §9§lTravel Guide",
                    String.join("\n",
                            "§fSave homes, mark up to 20 waypoints",
                            "§fwith a 3D GPS arrow, or teleport to",
                            "§fspawn, waypoints, and friends.",
                            "§f- 1 home (3/5/10 ranks) | $100 / TP",
                            "§f- /wtp: Rank perk (same dim, dist fee)",
                            "§f- TPA: $150 | Back: $300 | 5s warmup",
                            "",
                            "§eCommands:",
                            "§b/homes (/sethome, /delhome)",
                            "§b/waypoints | /waypointtp | /navigate <x> <z>",
                            "§b/spawn | /tpa | /back | /sidebar"
                    )
            ),
            "claims", new GuideEntry(
                    "§3§lCrossplay SMP §r§8| §6§lClaims Guide",
                    String.join("\n",
                            "§fProtect your base from griefing and",
                            "§flock individual chests, doors & furnaces.",
                            "§f- Tap 2 opposite corners with a Golden Shovel",
                            "§f- Buffs: No natural mobs, faster crops/",
                            "§f  spawners/smelting, no trample & comfort",
                            "§f- Start with 150 blocks (+120/hr played)",
                            "§f- Buy extra blocks ($5) or sell ($2.50)",
                            "",
                            "§eCommands:",
                            "§b/claims (GUI, borders & free shovel)",
                            "§b/trust | /untrust | /claimslist | /abandonclaim",
                            "§b/buyclaimblocks | /lock | /unlock"
                    )
            ),
            "rpg", new GuideEntry(
                    "§3§lCrossplay SMP §r§8| §5§lProgress Guide",
                    String.join("\n",
                            "§fLevel RPG skills for permanent buffs,",
                            "§ffinish 9 daily quests for cash, unlock",
                            "§f55+ curated enchants & join fish contests.",
                            "§f- Mobs Lv. 1-10 by area & rarity (+loot)",
                            "§f- Overworld dungeons, Nether castles,",
                            "§f  and a tougher End dimension",
                            "",
                            "§eCommands:",
                            "§b/skills | /dailyquests (/dq)",
                            "§b/enchantments (/ce) | /tinkerer | /blacksmith",
                            "§b/fish (/emf shop, /emf toggle fishing)"
                    )
            ),
            "qol", new GuideEntry(
                    "§3§lCrossplay SMP §r§8| §3§lTools Guide",
                    String.join("\n",
                            "§fQuality-of-life tools and survival extras.",
                            "§f- 18-slot Backpack (no Shulkers; drops to grave)",
                            "§f- Physical Ender Chests are safe vaults",
                            "§f- 30-min graves (items + 75% XP)",
                            "§f- Crouch-mine ores & chop base log",
                            "§f- Auto-sort chests & 2-Iron elevators",
                            "§f- Grindstone + Book salvages enchants",
                            "§f- Pet Totem saves a pet from death",
                            "",
                            "§eCommands:",
                            "§b/backpack | /graves list | /sort",
                            "§b/veinminer toggle | /sit | /lay | /crawl"
                    )
            ),
            "vip", new GuideEntry(
                    "§3§lCrossplay SMP §r§8| §6§lRanks Guide",
                    String.join("\n",
                            "§fUnlock 3 permanent ranks in order",
                            "§fwith in-game cash via §e/ranks§f:",
                            "§a+ [VIP] §f($25,000) §a- 3 homes, 27-slot",
                            "  bag, 4-row EC, /claimfly, free /home & /tpa,",
                            "  /wtp ($150+$0.25/m, 10m CD), +250 claims",
                            "§d+ [VIP+] §f($50,000) §d- 5 homes, 36-slot",
                            "  bag, 5-row EC, 7 portable stations, /nick,",
                            "  free /back, /wtp max $500 (5m), +500 claims",
                            "§6+ [VIP++] §f($100,000) §6- 10 homes, 54-slot",
                            "  bag, 6-row EC, free /wtp (2m 30s CD),",
                            "  instant TPs, 40 waypoints, color renames,",
                            "  upgraded claim buffs, +1,000 claims",
                            "",
                            "§eCommands:",
                            "§b/ranks §f| §b/menu"
                    )
            ),
            "mobile", new GuideEntry(
                    "§3§lCrossplay SMP §r§8| §9§lMobile Guide",
                    String.join("\n",
                            "§fTips for the best experience on phones",
                            "§fand consoles (Bedrock Edition).",
                            "§b- §fCore menus open as native touch Forms",
                            "§b- §f/tpa & /trade show Accept/Deny popups",
                            "§eBest Setting: §fSettings > Video >",
                            "§fUI Profile > Classic (fixes chest GUIs)",
                            "",
                            "§eQuick Commands:",
                            "§b/menu §f| §b/ranks §f| §b/sell hand §f| §b/sellbox"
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
                        .button("§1§l< Back")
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
