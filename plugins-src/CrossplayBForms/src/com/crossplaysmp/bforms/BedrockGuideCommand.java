package com.crossplaysmp.bforms;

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
                    "\u00A73\u00A7lCrossplay SMP \u00A7r\u00A78| \u00A72\u00A7lMarket Guide",
                    String.join("\n",
                            "\u00A7fBuy, sell, and trade with other players.",
                            "\u00A7f- Server Shop: Buy & sell across all categories",
                            "\u00A7f- Quick Sell GUI: Drop items in to sell safely",
                            "\u00A7f- Auction House: Player listings & buy orders",
                            "\u00A7f- Chest Shops: Punch a chest with an item & price",
                            "\u00A7f- Player Trades: Safe item/money swaps",
                            "\u00A7f- Balance Top: View the richest players",
                            "",
                            "\u00A7eCommands:",
                            "\u00A7b/shop | /sellgui | /sell hand",
                            "\u00A7b/ah | /trade <player> | /baltop"
                    )
            ),
            "nav", new GuideEntry(
                    "\u00A73\u00A7lCrossplay SMP \u00A7r\u00A78| \u00A79\u00A7lTravel Guide",
                    String.join("\n",
                            "\u00A7fGet around easily with homes, GPS & maps.",
                            "\u00A7f- Homes: 8 homes (15 VIP), $100 / TP (Free VIP)",
                            "\u00A7f- Waypoints: Saved spots + 3D GPS arrow",
                            "\u00A7f- /wtp: Teleport to waypoints or Public Pins",
                            "  \u00A7f($200, 30s CD | Free for [VIP])",
                            "\u00A7f- /pin <name>: Share public map landmarks",
                            "\u00A7f- 2D Web Map: csmp.shares.zrok.io",
                            "\u00A7f- Sidebar HUD: Toggle live coords anytime",
                            "",
                            "\u00A7eCommands:",
                            "\u00A7b/home | /wp | /wtp | /nav <x> [y] <z>",
                            "\u00A7b/pin <name> | /unpin | /map | /sidebar"
                    )
            ),
            "claims", new GuideEntry(
                    "\u00A73\u00A7lCrossplay SMP \u00A7r\u00A78| \u00A76\u00A7lClaims Guide",
                    String.join("\n",
                            "\u00A7fProtect your builds, chests & doors from grief.",
                            "\u00A7f- Hold a Golden Shovel & tap 2 opposite corners",
                            "\u00A7f- Start with 150 blocks (+120/hr played)",
                            "\u00A7f- Buy more claim blocks: $5 each",
                            "\u00A7f- /claims toggles glowing borders & resizes",
                            "\u00A7f- /lock protects single chests or doors",
                            "",
                            "\u00A7eCommands:",
                            "\u00A7b/claims | /buyclaimblocks <amount>",
                            "\u00A7b/trust <player> | /untrust | /lock"
                    )
            ),
            "rpg", new GuideEntry(
                    "\u00A73\u00A7lCrossplay SMP \u00A7r\u00A78| \u00A75\u00A7lProgress Guide",
                    String.join("\n",
                            "\u00A7fLevel up stats, gear & explore new worlds.",
                            "\u00A7f- RPG Skills: Permanent stats & passive perks",
                            "\u00A7f- Daily Quests: 9/day, 3 rerolls (midnight reset)",
                            "\u00A7f- Custom Enchants: 80+ gear enchants",
                            "  \u00A7f(/tinker salvages | /blacksmith merges)",
                            "\u00A7f- Custom Fishing: Rare fish & cash contests",
                            "\u00A7f- AuraMobs: Scaled mobs with bonus loot",
                            "\u00A7f- Expanded Overworld, Nether & End worlds",
                            "",
                            "\u00A7eCommands:",
                            "\u00A7b/skills | /dq | /ce | /emf | /tinker"
                    )
            ),
            "qol", new GuideEntry(
                    "\u00A73\u00A7lCrossplay SMP \u00A7r\u00A78| \u00A73\u00A7lTools Guide",
                    String.join("\n",
                            "\u00A7fQuality-of-life tools and survival extras.",
                            "\u00A7f- Backpack: 18 slots (36 VIP), kept on death",
                            "  \u00A7fAuto-sorts on close (/sort toggle)",
                            "\u00A7f- Death Graves: Holds items & XP for 30 min",
                            "\u00A7f- Menu Item: Toggle hotbar /menu star (OFF default)",
                            "\u00A7f- Crouch-mine ores & chop base log to fell",
                            "\u00A7f- Right-click Shulkers in hand to open",
                            "\u00A7f- 2-Iron Elevators (Jump Up, Crouch Down)",
                            "\u00A7f- Grindstone + Book extracts enchants",
                            "\u00A7f- Pet Totem saves pets | Invisible frames",
                            "",
                            "\u00A7eCommands:",
                            "\u00A7b/bp | /axgraves list | /menuitem | /sort",
                            "\u00A7b/veinminer toggle | /sit | /lay | /crawl"
                    )
            ),
            "vip", new GuideEntry(
                    "\u00A73\u00A7lCrossplay SMP \u00A7r\u00A78| \u00A76\u00A7lVIP Rank Guide",
                    String.join("\n",
                            "\u00A7fUnlock permanent \u00A7a[VIP]\u00A7f for \u00A7a$25,000\u00A7f",
                            "\u00A7fusing in-game cash via \u00A7e/ranks\u00A7f!",
                            "\u00A7a+ \u00A7f15 Homes (vs 8)",
                            "\u00A7a+ \u00A7f36-slot Backpack (vs 18, kept on death)",
                            "\u00A7a+ \u00A7f6-row Ender Chest (54 slots)",
                            "\u00A7a+ \u00A7fFree /home, /tpa & /wtp",
                            "\u00A7a+ \u00A7f/workbench & /hat anywhere",
                            "\u00A7a+ \u00A7f10 /ah listings & 2% tax",
                            "\u00A7a+ \u00A7fGreen \u00A7a[VIP] \u00A7ftag in chat & tab",
                            "",
                            "\u00A7eCommands:",
                            "\u00A7b/ranks \u00A7f| \u00A7b/workbench \u00A7f| \u00A7b/hat"
                    )
            ),
            "mobile", new GuideEntry(
                    "\u00A73\u00A7lCrossplay SMP \u00A7r\u00A78| \u00A79\u00A7lMobile Guide",
                    String.join("\n",
                            "\u00A7fTips for phones & consoles (Bedrock Edition).",
                            "\u00A7b- \u00A7fCore menus open as native touch Forms",
                            "\u00A7b- \u00A7f/tpa & /trade show Accept/Deny popups",
                            "\u00A7b- \u00A7f3D GPS particle arrow follows /wp designs",
                            "\u00A7b- \u00A7f2D Web Map: csmp.shares.zrok.io (/map)",
                            "\u00A7eBest Setting: \u00A7fSettings > Video >",
                            "\u00A7fUI Profile > Classic (for chest GUIs)",
                            "\u00A7eAccount Linking (Optional):",
                            "\u00A7f1) Java: /linkaccount <BedrockName>",
                            "\u00A7f2) Bedrock: /linkaccount <JavaName> <code>",
                            "\u00A7f(Use /unlinkaccount to undo anytime)",
                            "",
                            "\u00A7eQuick Commands:",
                            "\u00A7b/menu | /ranks | /sell hand | /sellgui | /ah"
                    )
            )
    );

    private final CrossplayBFormsPlugin plugin;

    public BedrockGuideCommand(CrossplayBFormsPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }
        if (args.length < 1) {
            player.sendMessage(CrossplayBFormsPlugin.MM.deserialize("<red>Usage: /bguide <topic> [returnMenu]"));
            return true;
        }

        String topic = args[0].toLowerCase(Locale.ROOT);
        GuideEntry entry = GUIDES.get(topic);
        if (entry == null) {
            player.sendMessage(CrossplayBFormsPlugin.MM.deserialize("<red>Unknown guide topic: <white>"
                    + CrossplayBFormsPlugin.escapeMiniMessage(topic)));
            return true;
        }

        String requestedReturn = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "tutorials";
        String returnCmd = ALLOWED_RETURNS.contains(requestedReturn) ? requestedReturn : "tutorials";

        if (plugin.getServer().getPluginManager().isPluginEnabled("floodgate")) {
            FloodgateApi api = FloodgateApi.getInstance();
            if (api != null && api.isFloodgatePlayer(player.getUniqueId())) {
                SimpleForm.Builder form = SimpleForm.builder()
                        .title(entry.title())
                        .content(entry.body())
                        .button("\u00A71\u00A7l< Back")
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
