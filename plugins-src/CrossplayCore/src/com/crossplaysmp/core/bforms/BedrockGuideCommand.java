package com.crossplaysmp.core.bforms;

import com.crossplaysmp.core.CrossplayCorePlugin;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class BedrockGuideCommand implements CommandExecutor {
    private record GuideEntry(String title, String body) {}

    private static final Set<String> ALLOWED_RETURNS = Set.of(
            "tutorials", "market", "progress", "travel", "tools", "menu", "ranks"
    );

    private static final Map<String, GuideEntry> GUIDES = Map.of(
            "economy", new GuideEntry(
                    BedrockTextUtil.title("Market Guide", "\u00A72"),
                    String.join("\n",
                            "\u00A7e- Server Shop (/shop)",
                            "\u00A77  Browse categories to buy supplies or sell",
                            "\u00A77  extra items directly with the server.",
                            "",
                            "\u00A76- Sell Safely (/sellgui)",
                            "\u00A77  Sell held items, matching stacks, or all",
                            "\u00A77  sellable loot safely at shop prices.",
                            "",
                            "\u00A7a- Player Auctions (/ah)",
                            "\u00A77  Buy gear from other players or list your",
                            "\u00A77  held item. [VIP] gets 10 slots & 2% tax.",
                            "",
                            "\u00A7b- Chest Shops & Trade (/qs, /trade)",
                            "\u00A77  Sneak + hit a chest holding an item to",
                            "\u00A77  sell offline, or use /trade <player>.",
                            "",
                            "\u00A7eCommands:",
                            "\u00A7b/shop | /sellgui | /sell hand | /ah | /baltop"
                    )
            ),
            "nav", new GuideEntry(
                    BedrockTextUtil.title("Travel Guide", "\u00A73"),
                    String.join("\n",
                            "\u00A7a- Personal Homes (/sethome, /home)",
                            "\u00A77  Save up to 8 homes (15 for [VIP]). Warps",
                            "\u00A77  cost $100 each, or free with [VIP].",
                            "",
                            "\u00A7b- 3D Waypoints & GPS (/wp)",
                            "\u00A77  Save spots, follow a 3D GPS arrow, and",
                            "\u00A77  customize styles, sounds & particles.",
                            "",
                            "\u00A73- Waypoint TP & Pins (/wtp, /pin)",
                            "\u00A77  Fast-travel to waypoints or shared public",
                            "\u00A77  landmarks for $200 (free for [VIP]).",
                            "",
                            "\u00A7e- Live 2D Web Map (/map)",
                            "\u00A77  View worlds, claims, shops & pins at",
                            "\u00A7f  csmp.shares.zrok.io",
                            "",
                            "\u00A7eCommands:",
                            "\u00A7b/home | /wp | /wtp | /nav <x> <z> | /map"
                    )
            ),
            "claims", new GuideEntry(
                    BedrockTextUtil.title("Claims Guide", "\u00A76"),
                    String.join("\n",
                            "\u00A76- Protect Your Land",
                            "\u00A77  Hold a Golden Shovel and tap two opposite",
                            "\u00A77  corners to guard builds and chests.",
                            "",
                            "\u00A7a- Claim Blocks (/buyclaimblocks)",
                            "\u00A77  Start with 150 blocks and earn +120 per",
                            "\u00A77  hour played, or buy more for $5 each.",
                            "",
                            "\u00A7b- Manage & Trust (/claims, /trust)",
                            "\u00A77  Auto-claim around you, view your claims,",
                            "\u00A77  or share access safely with friends.",
                            "",
                            "\u00A7e- Single Container Locks (/lock, /unlock)",
                            "\u00A77  Lock single chests, barrels, hoppers, or",
                            "\u00A77  doors anywhere, even outside a claim.",
                            "",
                            "\u00A7eCommands:",
                            "\u00A7b/claims | /buyclaimblocks | /trust | /lock"
                    )
            ),
            "rpg", new GuideEntry(
                    BedrockTextUtil.title("Progress Guide", "\u00A75"),
                    String.join("\n",
                            "\u00A7d- RPG Skills (/skills, /stats)",
                            "\u00A77  Level Mining, Farming, Combat, Fishing &",
                            "\u00A77  more to gain permanent stats and perks.",
                            "",
                            "\u00A7b- Daily Quests (/dq)",
                            "\u00A77  Finish 9 fresh tasks daily for cash and",
                            "\u00A77  bonuses, with 3 rerolls every midnight.",
                            "",
                            "\u00A75- Custom Enchants (/ce)",
                            "\u00A77  Collect 80+ books across 4 tiers. Use",
                            "\u00A7f  /tinker & /blacksmith for gear upgrades.",
                            "",
                            "\u00A73- Fishing & Scaled Mobs (/emf)",
                            "\u00A77  Catch rare fish with baits in contests",
                            "\u00A77  and fight leveled mobs for better loot.",
                            "",
                            "\u00A7eCommands:",
                            "\u00A7b/skills | /dq | /ce | /emf | /tinker"
                    )
            ),
            "qol", new GuideEntry(
                    BedrockTextUtil.title("Tools Guide", "\u00A73"),
                    String.join("\n",
                            "\u00A76- Backpack & Graves (/bp, /axgraves list)",
                            "\u00A77  Portable bag kept on death (18 slots, 36",
                            "\u00A77  for [VIP]) plus 30-min loot graves.",
                            "",
                            "\u00A7b- Menu Star & Sorting (/menuitem, /sort)",
                            "\u00A77  Toggle the optional slot-9 Menu Star",
                            "\u00A77  (OFF by default) and auto-sort chests.",
                            "",
                            "\u00A7e- Vein Mining & Tree Felling",
                            "\u00A77  Hold crouch while mining ores to break",
                            "\u00A77  veins, or chop the base log to fell trees.",
                            "",
                            "\u00A7a- Survival Extras (/sit, /lay, /crawl)",
                            "\u00A77  Use Shulkers in hand to open, build",
                            "\u00A77  Iron Block elevators & use Pet Totems.",
                            "",
                            "\u00A7eCommands:",
                            "\u00A7b/bp | /axgraves list | /menuitem | /sort"
                    )
            ),
            "vip", new GuideEntry(
                    BedrockTextUtil.title("VIP Rank Guide", "\u00A72"),
                    String.join("\n",
                            "\u00A7a- One-Time Unlock ($25,000 cash)",
                            "\u00A77  A permanent rank bought with in-game",
                            "\u00A77  money via /ranks. Zero pay-to-win needed.",
                            "",
                            "\u00A7e- Extra Storage & Homes",
                            "\u00A77  Unlock 15 homes, a 36-slot Backpack, and",
                            "\u00A77  a full 6-row (54-slot) Ender Chest.",
                            "",
                            "\u00A7b- Free Travel & Handy Tools",
                            "\u00A77  Free /home, /tpa, /wtp warps plus",
                            "\u00A77  portable /workbench and /hat anywhere.",
                            "",
                            "\u00A76- Market & Chat Perks",
                            "\u00A77  Post up to 10 /ah listings with 2% tax",
                            "\u00A77  and wear a green [VIP] tag in chat.",
                            "",
                            "\u00A7eCommands:",
                            "\u00A7b/ranks | /workbench | /hat"
                    )
            ),
            "mobile", new GuideEntry(
                    BedrockTextUtil.title("Mobile Guide", "\u00A71"),
                    String.join("\n",
                            "\u00A7b- Native Touch Forms",
                            "\u00A77  Core menus open as clean Bedrock forms",
                            "\u00A77  for shops, claims, homes, quests & more.",
                            "",
                            "\u00A7e- Best Mobile Display Setting",
                            "\u00A77  Open Settings > Video > UI Profile and",
                            "\u00A77  pick Classic UI for clean chest layouts.",
                            "",
                            "\u00A7a- Link Java & Bedrock Accounts",
                            "\u00A77  Java: /linkaccount <BedrockName>",
                            "\u00A77  Bedrock: /linkaccount <JavaName> <code>",
                            "",
                            "\u00A7eQuick Commands:",
                            "\u00A7b/menu | /ranks | /sell hand | /sellgui | /ah"
                    )
            ),
            "rules", new GuideEntry(
                    BedrockTextUtil.title("Server Rules", "\u00A74"),
                    String.join("\n",
                            "\u00A7e1. Be Respectful",
                            "\u00A77   No harassment, hate, or toxicity.",
                            "",
                            "\u00A7e2. No Griefing or Stealing",
                            "\u00A77   Do not raid or break claimed bases.",
                            "",
                            "\u00A7e3. No Cheating or Exploits",
                            "\u00A77   No x-ray, hacks, or item duping.",
                            "",
                            "\u00A7e4. Mutual PvP Only",
                            "\u00A77   No spawn killing or teleport trapping.",
                            "",
                            "\u00A7e5. Keep Farms Reasonable",
                            "\u00A77   Avoid heavy redstone or mob lag farms.",
                            "",
                            "\u00A7e6. Protect Your Account",
                            "\u00A77   Keep your /login password private."
                    )
            )
    );

    private final CrossplayCorePlugin plugin;

    public BedrockGuideCommand(CrossplayCorePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }
        if (args.length < 1) {
            player.sendMessage(CrossplayCorePlugin.MM.deserialize("<red>Usage: /bguide <topic> [returnMenu]"));
            return true;
        }

        String topic = args[0].toLowerCase(Locale.ROOT);
        GuideEntry entry = GUIDES.get(topic);
        if (entry == null) {
            player.sendMessage(CrossplayCorePlugin.MM.deserialize("<red>Unknown guide topic: <white>"
                    + CrossplayCorePlugin.escapeMiniMessage(topic)));
            return true;
        }

        String requestedReturn = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "tutorials";
        String returnCmd = ALLOWED_RETURNS.contains(requestedReturn) ? requestedReturn : "tutorials";

        if (plugin.getServer().getPluginManager().isPluginEnabled("floodgate")) {
            FloodgateApi api = FloodgateApi.getInstance();
            if (api != null && api.isFloodgatePlayer(player.getUniqueId())) {
                boolean isRules = topic.equals("rules");
                SimpleForm.Builder form = SimpleForm.builder()
                        .title(entry.title())
                        .content(entry.body());
                if (isRules) {
                    form.button(BedrockTextUtil.btnColor("\u00A74", "Print Rules in Chat", "Post rules in chat"),
                            FormImage.Type.PATH, "textures/items/paper");
                }
                form.button(BedrockTextUtil.backBtn(null), FormImage.Type.PATH, "textures/items/arrow");
                form.validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    if (isRules && resp.clickedButtonId() == 0) {
                        player.chat("/rules");
                    } else {
                        player.chat("/" + returnCmd);
                    }
                }));
                api.sendForm(player.getUniqueId(), form);
                return true;
            }
        }

        player.chat("/tutorials");
        return true;
    }
}
