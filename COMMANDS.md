# Player Command Reference

Complete list of all **79 curated crossplay commands** and **8 Java-only authentication commands** (**87 total**), using straightforward **long-form** commands in all menus, tooltips, guides, and autocomplete—while keeping short aliases working everywhere.

## Notation

- `<arg>` — required argument
- `[arg]` — optional argument
- `a|b|c` — literal choices (shown as tappable completions on Bedrock and Java)
- Dynamic placeholders:
  - `<pin>` — public map pins
  - `<waypoint>` — your personal JWaypoints waypoints (Bedrock lowercases suggestions and restores original case automatically)
  - `<home>` — your saved Essentials homes
  - `<section>` — EconomyShopGUI shop sections
  - `<topic>` — Server Guide chapters (`claims`, `economy`, `mobile`, `nav`, `qol`, `rules`, `skills`, `vip`)
  - `<player>` — online players
- **Bedrock Form:** Running a supported command with no arguments (or missing its final argument, such as `/auction sell` or `/waypoints set`) opens a native Bedrock Cumulus form on Floodgate clients.
- **Java Tab-Complete:** Live completions are provided for both long-form commands and short aliases (including `commands.yml` aliases like `/fish`, `/enchants`, `/sort`, `/waypoints`, `/message`, and `/graves`).

---

## 1. Core, Hub & Account (21)

| Command | Short Alias(es) | Usage / Subcommands & Args | Description | Bedrock Form / Notes |
| :--- | :--- | :--- | :--- | :--- |
| `/menu` | `/hub`, `/helpmenu` | `/menu` | Open the Server Hub menu | — |
| `/market` | — | `/market` | Open the Market & Economy hub | Sub-hub for shop, sell, auction & richest |
| `/travel` | — | `/travel` | Open the Travel & Waypoints hub | Sub-hub for homes, waypoints, claims & map |
| `/progress` | — | `/progress` | Open the Skills & Progress hub | Sub-hub for skills, enchants, quests & fishing |
| `/tools` | — | `/tools` | Open the Tools & QoL hub | Sub-hub for graves, menu star & HUD |
| `/guides` | `/tutorials` | `/guides` | Open the Server Guides menu | — |
| `/ranks` | `/rank`, `/vip` | `/ranks` | View VIP rank perks & unlock progress | Native form on Bedrock |
| `/leaderboards` | `/lb`, `/leaderboard` | `/leaderboards [richest\|skills\|quests\|fishing\|playtime\|mobs]` | View Top 10 server leaderboards | `9×5` tooltip GUI on Java; native form on Bedrock |
| `/handbook` | `/hb` | `/handbook` | Claim the starter guide book | Gives platform-matched 29-page handbook |
| `/menuitem` | `/mi` | `/menuitem [on\|off\|toggle\|give]` | Toggle the hotbar Server Menu item | Off by default |
| `/help` | `/guide`, `/bguide` | `/help [topic]` | Read Server Guide chapters (alias of `/guide`) | Opens `/guides` on Java; native chapter picker/form on Bedrock |
| `/rules` | — | `/rules` | Read the server rules | — |
| `/guide` | `/bguide` | `/guide [topic]` | Read Server Guide chapters (`claims\|economy\|mobile\|nav\|qol\|rules\|skills\|vip`) | Chapter picker form on Bedrock; `/guides` on Java |
| `/motd` | — | `/motd` | Show the server welcome message | — |
| `/list` | — | `/list` | See all online players | — |
| `/ping` | — | `/ping` | Check your connection latency | — |
| `/afk` | — | `/afk` | Toggle away-from-keyboard status | — |
| `/map` | — | `/map [link\|hide\|show]` | Get 2D live web map link or hide/show yourself | Clickable link on Java; short host on Bedrock |
| `/sidebar` | `/sb`, `/hud` | `/sidebar` | Toggle the sidebar stats HUD | — |
| `/linkaccount` | — | `/linkaccount <player> [code]` | Link Java & Bedrock accounts | Bare `/linkaccount` opens Java username + code form |
| `/unlinkaccount` | — | `/unlinkaccount` | Unlink your Java/Bedrock account | — |

---

## 2. Economy, Shops & Trading (10)

| Command | Short Alias(es) | Usage / Subcommands & Args | Description | Bedrock Form / Notes |
| :--- | :--- | :--- | :--- | :--- |
| `/shop` | — | `/shop [section]` | Open the Server Shop (`<section>`) | Native form on Bedrock |
| `/sellgui` | `/sg` | `/sellgui` | Drop items in a box to sell safely | Native form on Bedrock |
| `/sell` | — | `/sell <inventory\|hand>` | Sell held item or inventory to shop | — |
| `/worth` | — | `/worth <hand\|item>` | Check item sell value | — |
| `/balance` | `/bal` | `/balance` | Check your cash balance | — |
| `/balancetop` | `/baltop`, `/richest` | `/balancetop [page]` | View richest players leaderboard | Original chat output on Java; native form on Bedrock |
| `/pay` | — | `/pay <player> <amount>` | Send money to another player | Bare `/pay` opens recipient + amount form |
| `/auction` | `/ah` | `/auction`<br>`/auction <orders\|top\|watch\|history\|claimall\|help>`<br>`/auction <sell\|bin> [price] [amount]`<br>`/auction quicksell [amount]`<br>`/auction order <item> <amount> <priceeach>`<br>`/auction value [item]` | Open Auction House or list/order items | Native form on Bedrock; `/auction sell` opens held-item form |
| `/trade` | — | `/trade <player>`<br>`/trade <accept\|deny> <player>`<br>`/trade <toggle\|help>` | Safely trade items with a player | Bare `/trade` opens player picker form |
| `/chestshop` | `/qs` | `/chestshop <buy\|sell\|remove\|info\|staff\|toggledisplay\|help>`<br>`/chestshop <create\|price> <price>`<br>`/chestshop amount <qty>`<br>`/chestshop find <item>`<br>`/chestshop transfer <player>` | Manage QuickShop chest shops | Bare `/chestshop` opens action menu form |

---

## 3. Travel, Homes & Navigation (13)

| Command | Short Alias(es) | Usage / Subcommands & Args | Description | Bedrock Form / Notes |
| :--- | :--- | :--- | :--- | :--- |
| `/spawn` | — | `/spawn` | Teleport to world spawn | Free; 5s warmup & 30s cooldown |
| `/home` | `/homes` | `/home [home]` | Open Homes GUI or teleport home | `$100` (free for VIP); 8 default / 15 VIP |
| `/sethome` | — | `/sethome <name>` | Save a home at your location | Bare `/sethome` opens home name form |
| `/delhome` | — | `/delhome <home>` | Delete one of your saved homes | Bare `/delhome` opens Homes form |
| `/back` | — | `/back` | Return to your previous location | `$300` |
| `/tpa` | — | `/tpa <player>` | Request to teleport to a player | `$150` (free for VIP); bare `/tpa` opens player picker form |
| `/tpaccept` | — | `/tpaccept [player]` | Accept a teleport request | — |
| `/tpdeny` | — | `/tpdeny [player]` | Decline a teleport request | — |
| `/waypoints` | `/wp`, `/waypoint` | `/waypoints`<br>`/waypoints <deactivate\|gui\|list\|current\|design\|sound\|distance\|silent>`<br>`/waypoints set [name]`<br>`/waypoints <activate\|remove> <waypoint>`<br>`/waypoints share <waypoint> <player>` | Manage personal 3D GPS waypoints | Bare `/waypoints` / `/wp` opens GUI on Java & form on Bedrock |
| `/waypointtp` | `/wtp` | `/waypointtp [waypoint\|pin]` | Teleport to a waypoint or public pin | `$200` (free for VIP); paginated GUI |
| `/navigate` | `/nav`, `/gps` | `/navigate <off\|pin>`<br>`/navigate <x> <z>`<br>`/navigate <x> <y> <z>` | 3D GPS navigation to pins or coords | Bare `/navigate` opens coordinate form |
| `/pin` | — | `/pin <list\|help>`<br>`/pin set <name>`<br>`/pin remove [pin]` | Create, list, or remove public map pins | Bare `/pin` opens Public Pins form (with Create Pin Here) |
| `/unpin` | — | `/unpin <pin>` | Remove one of your public map pins | Bare `/unpin` opens Public Pins form |

---

## 4. Progression, Quests & QoL (19)

| Command | Short Alias(es) | Usage / Subcommands & Args | Description | Bedrock Form / Notes |
| :--- | :--- | :--- | :--- | :--- |
| `/quests` | `/dq` | `/quests`<br>`/quests me`<br>`/quests show <easy\|medium\|hard>`<br>`/quests reroll <slot>` | View or reroll Daily Quests | Native form on Bedrock; 3 midnight rerolls |
| `/skills` | `/sk` | `/skills [rank\|top\|sources\|toggle\|claimitems\|help]` | View Skills & level progress | Native form on Bedrock (plus all 11 direct skill commands) |
| `/stats` | `/st` | `/stats` | View your character stats & bonuses | Native form on Bedrock |
| `/enchants` | `/ce` | `/enchants [limit\|help]` | Open Custom Enchants menu | Native form on Bedrock |
| `/tinkerer` | `/tinker` | `/tinkerer` | Recycle enchanted gear for XP dust | Chest GUI |
| `/blacksmith` | `/bs` | `/blacksmith` | Combine & upgrade custom enchants | Chest GUI |
| `/fish` | `/emf` | `/fish <journal\|gui\|shop\|sellall\|top\|next\|applybaits\|help>`<br>`/fish toggle [fishing]` | Fishing shop, journal & contests | Native form on Bedrock |
| `/backpack` | `/bp` | `/backpack [args]` | Open your portable Backpack | 18 slots (36 for VIP), kept on death |
| `/enderchest` | `/ec` | `/enderchest` | Open your personal Ender Chest | 27 slots (54 for VIP) |
| `/kit` | — | `/kit [guide]` | Claim starter guide book or kits | `/kit guide` gives platform-matched handbook |
| `/sit` | — | `/sit` | Sit down on the block below you | — |
| `/lay` | — | `/lay` | Lie down on the ground | — |
| `/crawl` | — | `/crawl` | Crawl on the ground | — |
| `/hat` | — | `/hat` | `[VIP]` Wear held item on your head | Requires VIP |
| `/workbench` | `/wb`, `/craft` | `/workbench` | `[VIP]` Open portable crafting table | Requires VIP |
| `/recipe` | — | `/recipe <hand\|item> [number]` | Show crafting recipe for an item | Bare `/recipe` opens held-item / search form |
| `/graves` | `/gr` | `/graves [list\|help]` | List your active death graves | — |
| `/skin` | `/skins` | `/skin [name\|url\|clear\|menu]`<br>`/skins` | Change or restore your player skin | GUI menu via `/skins` |
| `/imageframe` | `/if`, `/iframe`, `/frame` | `/imageframe create <name> <url> <w> <h>`<br>`/imageframe <select\|list\|get\|delete\|info>` | Put custom images & GIFs on maps and walls | 10 maps default / 15 VIP / 20 Mod |

---

## 5. Claims, Locks & Tools (14)

| Command | Short Alias(es) | Usage / Subcommands & Args | Description | Bedrock Form / Notes |
| :--- | :--- | :--- | :--- | :--- |
| `/claims` | `/cl`, `/claim` | `/claims` | Open Land Claims & borders menu | Native form on Bedrock |
| `/trust` | — | `/trust <player>` | Give a player full claim access | Bare `/trust` opens claim trust form |
| `/untrust` | — | `/untrust <player>` | Revoke a player's claim access | Bare `/untrust` opens claim untrust form |
| `/accesstrust` | — | `/accesstrust <player>` | Allow player to use claim buttons/doors | Bare `/accesstrust` opens claim trust form |
| `/containertrust` | — | `/containertrust <player>` | Allow player to use claim chests/crops | Bare `/containertrust` opens claim trust form |
| `/abandonclaim` | — | `/abandonclaim` | Delete the claim you're standing in | — |
| `/trapped` | — | `/trapped` | Escape if stuck inside a claim | — |
| `/buyclaimblocks` | — | `/buyclaimblocks <amount>` | Buy extra claim blocks with cash | Bare `/buyclaimblocks` opens amount form |
| `/sellclaimblocks` | — | `/sellclaimblocks <amount>` | Sell unused claim blocks for cash | Bare `/sellclaimblocks` opens amount form |
| `/lock` | — | `/lock` | Lock a chest, door, or block | — |
| `/unlock` | — | `/unlock` | Unlock one of your locked blocks | — |
| `/bolt` | — | `/bolt <lock\|unlock\|info\|edit\|group\|mode\|help>`<br>`/bolt <trust\|transfer> <player>` | Manage chest/door locks & trust | — |
| `/sort` | `/nsort`, `/neatsort` | `/sort <status\|toggle\|on\|off>`<br>`/sort inv [on\|off]` | Toggle automatic chest/backpack sort | Works on both Bedrock & Java |
| `/veinminer` | `/vm` | `/veinminer [toggle\|help]` | Toggle VeinMiner ore mining | — |

---

## 6. Chat (2)

| Command | Short Alias(es) | Usage / Subcommands & Args | Description | Bedrock Form / Notes |
| :--- | :--- | :--- | :--- | :--- |
| `/message` | `/msg` | `/message <player> <message>` | Send a private message to a player | Bare `/message` opens recipient + message form |
| `/reply` | `/r` | `/reply <message>` | Reply to your last private message | Bare `/reply` opens quick reply form |

---

## 7. Java-Only Authentication (8)

Hidden from Bedrock clients (Bedrock signs in automatically via Xbox Live / FloodPass).

| Command | Short Alias(es) | Usage / Subcommands & Args | Description |
| :--- | :--- | :--- | :--- |
| `/login` | `/l` | `/login <password>` | Log in to your server account |
| `/register` | `/reg` | `/register <password> <confirm>` | Register your server account |
| `/logout` | — | `/logout` | Log out of your server account |
| `/changepassword` | `/changepass` | `/changepassword <old> <new>` | Change your login password |
| `/unregister` | — | `/unregister <password>` | Unregister your server account |
