# Player Command Reference

Complete list of all **75 curated crossplay commands** and **8 Java-only authentication commands** (**83 total**), matching `CrossplayCore`'s command tree and Bedrock Cumulus forms.

## Notation

- `<arg>` — required argument
- `[arg]` — optional argument
- `a|b|c` — literal choices (shown as tappable completions on Bedrock)
- Dynamic placeholders:
  - `<pin>` — public map pins
  - `<waypoint>` — your personal JWaypoints waypoints (Bedrock lowercases suggestions and restores original case automatically)
  - `<home>` — your saved Essentials homes
  - `<section>` — EconomyShopGUI shop sections
  - `<topic>` — Server Guide chapters (`claims`, `economy`, `mobile`, `nav`, `qol`, `rpg`, `rules`, `vip`)
  - `<player>` — online players
- **Bedrock Form:** Running a supported command with no arguments (or missing its final argument, such as `/ah sell` or `/wp set`) opens a native Bedrock Cumulus form on Floodgate clients.

---

## 1. Core, Hub & Account (20)

| Command | Usage / Subcommands & Args | Description | Bedrock Form / Notes |
| :--- | :--- | :--- | :--- |
| `/menu` | `/menu` | Open the Server Hub menu | Also accessible as `/hub` |
| `/market` | `/market` | Open the Market & Economy hub | Sub-hub for shop, sell, AH & balance |
| `/travel` | `/travel` | Open the Travel & Waypoints hub | Sub-hub for homes, waypoints, claims & map |
| `/progress` | `/progress` | Open the RPG & Progression hub | Sub-hub for skills, enchants, quests & fishing |
| `/tools` | `/tools` | Open the Tools & QoL hub | Sub-hub for backpack, locks, sorting & VeinMiner |
| `/guides` | `/guides` | Open the Server Guides menu | Also accessible as `/tutorials` |
| `/ranks` | `/ranks` | View VIP rank perks & unlock progress | Also accessible as `/rank`, `/vip` |
| `/handbook` | `/handbook` | Claim the starter guide book | Gives Crossplay SMP written handbook |
| `/menuitem` | `/menuitem` | Toggle the hotbar Server Menu item | Quick-access compass/menu item |
| `/help` | `/help [page]` | List available commands | — |
| `/rules` | `/rules` | Read the server rules | — |
| `/guide` | `/guide [topic]` | Read Server Guide chapters (`claims\|economy\|mobile\|nav\|qol\|rpg\|rules\|vip`) | Redirects to `/bguide` form picker on Bedrock and `/guides` menu on Java |
| `/motd` | `/motd` | Show the server welcome message | — |
| `/list` | `/list` | See all online players | — |
| `/ping` | `/ping` | Check your connection latency | — |
| `/afk` | `/afk` | Toggle away-from-keyboard status | — |
| `/map` | `/map [link\|hide\|show]` | Get 2D live web map link or hide/show yourself | Bare `/map` sends clickable/copyable URL on Java, short host (`csmp.shares.zrok.io`) on Bedrock (works for linked accounts too) |
| `/sb` | `/sb` | Toggle the sidebar stats HUD | — |
| `/linkaccount` | `/linkaccount <player> [code]` | Link Java & Bedrock accounts | Bare `/linkaccount` opens Java username + code form |
| `/unlinkaccount` | `/unlinkaccount` | Unlink your Java/Bedrock account | — |

---

## 2. Economy, Shops & Trading (10)

| Command | Usage / Subcommands & Args | Description | Bedrock Form / Notes |
| :--- | :--- | :--- | :--- |
| `/shop` | `/shop [section]` | Open the Server Shop (`<section>`) | Dynamic shop section completions |
| `/sellgui` | `/sellgui` | Drop items in a box to sell safely | — |
| `/sell` | `/sell <inventory\|hand>` | Sell held item or inventory to shop | — |
| `/worth` | `/worth <hand\|item>` | Check item sell value | — |
| `/bal` | `/bal` | Check your cash balance | — |
| `/baltop` | `/baltop [page]` | View richest players leaderboard | — |
| `/pay` | `/pay <player> <amount>` | Send money to another player | Bare `/pay` opens recipient + amount form |
| `/ah` | `/ah`<br>`/ah <orders\|top\|watch\|history\|claimall\|help>`<br>`/ah <sell\|bin> [price] [amount]`<br>`/ah quicksell [amount]`<br>`/ah order <item> <amount> <priceeach>`<br>`/ah value [item]` | Open Auction House or list/order items | `/ah sell` with no price opens held-item price + quantity slider form |
| `/trade` | `/trade <player>`<br>`/trade <accept\|deny> <player>`<br>`/trade <toggle\|help>` | Safely trade items with a player | Bare `/trade` opens player picker form |
| `/qs` | `/qs <buy\|sell\|remove\|info\|staff\|toggledisplay\|help>`<br>`/qs <create\|price> <price>`<br>`/qs amount <qty>`<br>`/qs find <item>`<br>`/qs transfer <player>` | Manage QuickShop chest shops | Bare `/qs` opens action menu form (create, price, find, buy/sell, info, remove) |

---

## 3. Travel, Homes & Navigation (13)

| Command | Usage / Subcommands & Args | Description | Bedrock Form / Notes |
| :--- | :--- | :--- | :--- |
| `/spawn` | `/spawn` | Teleport to world spawn | Free; 5s warmup & 30s cooldown |
| `/home` | `/home [home]` | Open Homes GUI or teleport home | `$100` (free for VIP); dynamic home completions; 8 default / 15 VIP |
| `/sethome` | `/sethome <name>` | Save a home at your location | Bare `/sethome` opens home name form |
| `/delhome` | `/delhome <home>` | Delete one of your saved homes | Bare `/delhome` opens home picker form |
| `/back` | `/back` | Return to your previous location | `$300` |
| `/tpa` | `/tpa <player>` | Request to teleport to a player | `$150` (free for VIP); bare `/tpa` opens player picker form |
| `/tpaccept` | `/tpaccept [player]` | Accept a teleport request | — |
| `/tpdeny` | `/tpdeny [player]` | Decline a teleport request | — |
| `/wp` | `/wp <deactivate\|gui\|list\|current\|design\|sound\|distance\|silent>`<br>`/wp set [name]`<br>`/wp <activate\|remove> <waypoint>`<br>`/wp share <waypoint> <player>` | Manage personal 3D GPS waypoints | `/wp set` with no name opens waypoint name form; Bedrock auto-restores waypoint casing |
| `/wtp` | `/wtp [waypoint\|pin]` | Teleport to a waypoint or public pin | `$200` (free for VIP); dynamic pin + waypoint completions; bare `/wtp` opens GUI |
| `/nav` | `/nav <off\|pin>`<br>`/nav <x> <z>`<br>`/nav <x> <y> <z>` | 3D GPS navigation to pins or coords | Bare `/nav` opens pin / stop / coordinate picker form |
| `/pin` | `/pin <list\|help>`<br>`/pin set <name>`<br>`/pin remove [pin]` | Create, list, or remove public map pins | Bare `/pin` opens menu form; `/pin set` opens name form; `/pin remove` opens removable pin picker |
| `/unpin` | `/unpin <pin>` | Remove one of your public map pins | Bare `/unpin` opens removable pin picker form |

---

## 4. Progression, Quests & QoL (15)

| Command | Usage / Subcommands & Args | Description | Bedrock Form / Notes |
| :--- | :--- | :--- | :--- |
| `/dq` | `/dq`<br>`/dq me`<br>`/dq show <easy\|medium\|hard>`<br>`/dq reroll <slot>` | View or reroll Daily Quests | — |
| `/skills` | `/skills [rank\|top\|sources\|toggle\|claimitems\|help]` | View RPG Skills & level progress | — |
| `/ce` | `/ce [limit\|help]` | Open Custom Enchants menu | — |
| `/tinker` | `/tinker` | Recycle enchanted gear for XP dust | — |
| `/blacksmith` | `/blacksmith` | Combine & upgrade custom enchants | — |
| `/emf` | `/emf <journal\|gui\|shop\|sellall\|top\|next\|applybaits\|help>`<br>`/emf toggle [fishing]` | Fishing shop, journal & contests | `/emf toggle fishing` switches to vanilla fish |
| `/bp` | `/bp [args]` | Open your portable Backpack | 18 slots (36 for VIP) |
| `/kit` | `/kit [guide]` | Claim starter guide book or kits | — |
| `/sit` | `/sit` | Sit down on the block below you | — |
| `/lay` | `/lay` | Lie down on the ground | — |
| `/crawl` | `/crawl` | Crawl on the ground | — |
| `/hat` | `/hat` | `[VIP]` Wear held item on your head | Requires VIP |
| `/workbench` | `/workbench` | `[VIP]` Open portable crafting table | Requires VIP |
| `/recipe` | `/recipe <hand\|item> [number]` | Show crafting recipe for an item | Bare `/recipe` opens held-item / item search form |
| `/graves` | `/graves [list\|help]` | List your active death graves | — |

---

## 5. Claims, Locks & Tools (15)

| Command | Usage / Subcommands & Args | Description | Bedrock Form / Notes |
| :--- | :--- | :--- | :--- |
| `/claim` | `/claim` | Open Land Claims & borders menu | Also accessible as `/claimhelp` |
| `/claims` | `/claims` | Open Land Claims & borders menu | — |
| `/trust` | `/trust <player>` | Give a player full claim access | Bare `/trust` opens player picker form |
| `/untrust` | `/untrust <player>` | Revoke a player's claim access | Bare `/untrust` opens player picker form |
| `/accesstrust` | `/accesstrust <player>` | Allow player to use claim buttons/doors | Bare `/accesstrust` opens player picker form |
| `/containertrust` | `/containertrust <player>` | Allow player to use claim chests/crops | Bare `/containertrust` opens player picker form |
| `/abandonclaim` | `/abandonclaim` | Delete the claim you're standing in | — |
| `/trapped` | `/trapped` | Escape if stuck inside a claim | — |
| `/buyclaimblocks` | `/buyclaimblocks <amount>` | Buy extra claim blocks with cash | Bare `/buyclaimblocks` opens amount input form |
| `/sellclaimblocks` | `/sellclaimblocks <amount>` | Sell unused claim blocks for cash | Bare `/sellclaimblocks` opens amount input form |
| `/lock` | `/lock` | Lock a chest, door, or block | — |
| `/unlock` | `/unlock` | Unlock one of your locked blocks | — |
| `/bolt` | `/bolt <lock\|unlock\|info\|edit\|group\|mode\|help>`<br>`/bolt <trust\|transfer> <player>` | Manage chest/door locks & trust | — |
| `/neatsort` | `/neatsort <status\|toggle\|on\|off>`<br>`/neatsort inv [on\|off]` | Toggle automatic chest/backpack sort | Works on both Bedrock & Java |
| `/veinminer` | `/veinminer [toggle\|help]` | Toggle VeinMiner ore mining | — |

---

## 6. Chat (2)

| Command | Usage / Subcommands & Args | Description | Bedrock Form / Notes |
| :--- | :--- | :--- | :--- |
| `/msg` | `/msg <player> <message>` | Send a private message to a player | Bare `/msg` opens recipient + message form |
| `/r` | `/r <message>` | Reply to your last private message | Bare `/r` opens quick reply form |

---

## 7. Java-Only Authentication (8)

Hidden from Bedrock clients (Bedrock signs in automatically via Xbox Live / FloodPass).

| Command | Usage / Subcommands & Args | Description | Notes |
| :--- | :--- | :--- | :--- |
| `/login` | `/login <password>` | Log in to your server account | Alias for Java auth |
| `/l` | `/l <password>` | Log in to your server account | Short alias for `/login` |
| `/register` | `/register <password> <confirm>` | Register your server account | Alias for Java auth |
| `/reg` | `/reg <password> <confirm>` | Register your server account | Short alias for `/register` |
| `/logout` | `/logout` | Log out of your server account | — |
| `/changepassword` | `/changepassword <old> <new>` | Change your login password | — |
| `/changepass` | `/changepass <old> <new>` | Change your login password | Short alias for `/changepassword` |
| `/unregister` | `/unregister <password>` | Unregister your server account | — |
