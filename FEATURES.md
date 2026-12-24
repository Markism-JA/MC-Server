# Crossplay SMP — Complete Server Features Guide

Welcome to **Crossplay SMP**! This guide lists every feature, system, reward, and shortcut currently available on the server, explained in plain language.

---

## Table of Contents

1. [Crossplay & Logging In](#1-crossplay--logging-in)
2. [Menus, Guides & On-Screen Info (HUD)](#2-menus-guides--on-screen-info-hud)
3. [Money, Shops & Trading](#3-money-shops--trading)
4. [RPG Skills, Daily Quests, Custom Enchants & Fishing](#4-rpg-skills-daily-quests-custom-enchants--fishing)
5. [Levelled Mobs, Special Abilities & Rare Relics](#5-levelled-mobs-special-abilities--rare-relics)
6. [Expanded World & Custom Structures](#6-expanded-world--custom-structures)
7. [Travel, Teleports, Waypoints & Live Web Map](#7-travel-teleports-waypoints--live-web-map)
8. [Land Claims, Locks & Protection](#8-land-claims-locks--protection)
9. [Quality-of-Life (QoL) Features](#9-quality-of-life-qol-features)
10. [In-Game Ranks (Bought with Cash)](#10-in-game-ranks-bought-with-cash)
11. [Server Reliability & Safety](#11-server-reliability--safety)
12. [Quick Command Cheat Sheet](#12-quick-command-cheat-sheet)

---

## 1. Crossplay & Logging In

- **Java + Bedrock Together:** Players on **Java Edition** (`26.1`–`26.4.1`) and **Bedrock Edition** (phone, tablet, console, Windows — `26.40`–`26.71`) play in the same world. Bedrock usernames automatically have a `.` in front so names never clash.
- **Touch-Friendly Bedrock Menus:** On Bedrock, the core menus open as clean native touch screens (**Forms**) instead of cramped chest grids. This covers `/menu`, `/shop`, `/sellbox`, `/dq`, `/skills`, `/emf`, `/ce`, `/ranks`, `/homes`, `/wp`, and `/claim`.
- **Easy Bedrock Pop-Ups:** Teleport requests (`/tpa`) and player trades (`/trade`) pop up with simple **Accept / Decline** buttons on Bedrock.
- **Flat 2D Glass Panes on Bedrock:** A lightweight server resource pack (`CrossplayFlatPanes.mcpack`) automatically downloads when Bedrock players join, turning bulky 3D glass panes into flat Java-style 2D squares inside menus that still use chest grids.
- **Mobile UI Tip:** For the cleanest chest screens on phones, set `Settings > Video > UI Profile > Classic`.
- **Safe Account Login:**
  - **Java players** register once with `/register <password> <password>` and sign in later with `/login <password>`.
  - **Bedrock players** sign in automatically through their Xbox Live account — no password typing needed.
  - While waiting to log in, players stand on an invisible sky platform (`Y=260`) and are hidden from everyone else until they finish signing in. Returning players go straight back to where they logged out, and brand-new players land at normal world spawn after registering.

---

## 2. Menus, Guides & On-Screen Info (HUD)

- **Main Server Hub (`/menu` or `/hub`):** A clean, categorized menu organizing everything into **Market**, **Progress**, **Travel**, **Tools**, **Guides**, and **Ranks**.
- **In-Game Tutorials:**
  - `/guide` (and `/guide <topic>`) prints short, easy-to-read chat tutorials for every server feature.
  - `/kit guide` gives you the multi-page written **Crossplay SMP Handbook** (also given automatically to new players).
  - `/rules` shows the server rules.
- **Side Info Panel (`/sidebar`, `/sb`, or `/hud`):** Toggleable right-side panel showing:
  - Current **World**, in-game **Day** counter, and **Time**
  - Your **Rank**, **Balance**, available **Claim Blocks**, and **Skill Total** (all skills added together)
  - Your **XYZ coordinates** and **Biome**
  - Your **Daily Quest** status (Bedrock shows up to 3 unfinished quests right on the panel; Java shows the player list and full detailed quest tracker when you hold **Tab**)
- **Styled Tab List & Chat:** Clean server header, online player count footer, and color-coded rank tags next to player names.

---

## 3. Money, Shops & Trading

- **Starter Cash:** Every new player starts with **`$500`**.
- **Money Commands:** Check your cash with `/bal`, see the richest players with `/baltop`, send cash with `/pay <player> <amount>`, and check an item's sell value with `/worth`.
- **Server Shop (`/shop`):** Buy and sell items directly with the server across **10 main categories** and **16 sub-categories** (Building, Resources, Farming, Combat, Magic, Mobs, Decoration, Music, Storage, Misc, and more).
- **Selling Items:**
  - `/sellbox` (`/sellgui`) opens a safe drop-in box — close it or confirm to sell eligible items for **25% of their shop price**.
  - `/sellall` (`/sell hand` or `/sell all`) quickly sells matching items straight from your inventory.
- **Player Chest Shops (`/qs`):**
  - Turn any chest into your own shop that sells items **even while you're offline**.
  - Hold the item you want to sell, **Shift + Left-click** a chest, and type the price in chat.
  - Live chest shops also appear on the 2D web map.
- **Safe Player Trading (`/trade <player>`):** Trade items and money safely with a two-sided confirmation screen so nobody gets scammed. You can also **Shift + Right-click** a player to request a trade.

---

## 4. RPG Skills, Daily Quests, Custom Enchants & Fishing

### RPG Skills (`/skills`)
- **11 Skills** that level up automatically as you play normally (mining, farming, fighting, fishing, woodcutting, and more).
- Every level grants **permanent stat boosts**, unlocks **71 passive abilities**, and rewards **cash**.
- Your **Skill Total** on the scoreboard is the sum of all your skill levels.
- Mana spells and the busy action bar are **turned off** to keep combat and gathering feeling clean and closer to vanilla Minecraft.

### Daily Quests (`/dq` or `/quest`)
- Get **9 fresh quests every day**, split into **3 Easy**, **3 Medium**, and **3 Hard**.
- Earn **cash** for every quest you finish, **bonus cash** for clearing all 3 quests in a tier, and a **big payout** for completing all 9.
- **1 free daily reroll** lets you swap out a quest you don't want (right-click a quest on Java or tap reroll inside the Bedrock menu).

### Custom Enchantments (`/ce`, `/enchants`, or `/enchantments`)
- **103 active custom enchantments** across **Common**, **Rare**, **Legendary**, and **Mythical** tiers for weapons, tools, bows, and armor.
- Duplicate enchants that overlap with server QoL features (like VeinMiner and TreeFeller) are turned off so every book feels useful.
- Includes **White Scrolls** (protect gear from breaking), **Black Scrolls** (pull an enchant off an item), **Angel Dust**, and **Fixing Dust**.
- **Extra Stations:**
  - `/tinkerer` (`/tinker`) salvages unwanted gear or books into rewards.
  - `/blacksmith` combines and upgrades enchantment books.
- Fully usable on Bedrock through native touch forms.

### Custom Fishing (`/fish` or `/emf`)
- Catch custom fish across **7 rarities** with special **custom baits**.
- Sell your catches anytime in `/emf shop`.
- **Timed Fishing Contests** with cash prizes:
  - **Daily** 10-minute *Largest Fish* contests
  - **Weekend** 60-minute *Random* contests
  - **Sunday** 45-minute *Most Fish* contest
- Need plain vanilla fish for crafting or trading? Toggle custom fishing off anytime with `/emf toggle fishing`.

---

## 5. Levelled Mobs, Special Abilities & Rare Relics

Hostile mobs spawn from **Lv. 1 to Lv. 10** based on **where you are** and **rarity** — they do **not** scale to your gear or level, so progression actually feels meaningful.

### Danger Zones & Level Ranges
| Area | Level Range | Notes |
| :--- | :--- | :--- |
| **Safe Surface** (Plains, Meadow, Forest, Birch, Flower Forest, Cherry Grove, Beach, River) | **Lv. 1–3** | Beginner-friendly |
| **Standard Surface** | **Lv. 2–5** | Moderate danger |
| **Harsh Surface** | **Lv. 3–6** | Tougher biomes |
| **Upper Caves** (`Y=0` to `Y=50`) | **Lv. 2–6** | Early mining risk |
| **Deepslate Caves** (`Y=-64` to `Y=-1`) | **Lv. 4–8** | Tough underground mobs |
| **The Nether** | **Lv. 4–10** | Navigable mid-game; high levels are rare |
| **Deep Dark & The End** | **Lv. 6–10** | Endgame danger & rewards |

- Mob level badges shift from **Gray (`Lv. 1`)** up to **Bold Red (`Lv. 9`)** and **Bold Gold (`Lv. 10`)**, with live HP displayed in the nametag.
- **Spawner mobs** are capped at **Lv. 1–4**. Passive mobs, villagers, tamed pets, iron golems, and major bosses (Dragon, Wither, Warden, Elder Guardian) are excluded.

### Stronger Mobs, Better Rewards
- Higher levels scale up to **3.2× HP**, **2.2× damage**, and **1.15× speed** — and Lv. 5–10 humanoid mobs can spawn wearing **visible armor**.
- Normal loot scales up to **2.5×** and XP scales up to **4×**.
- **Bonus Tiered Drops:**
  - **Lv. 4–6:** Iron, Gold, Emeralds, XP Bottles, and **`$20` cash bounties**
  - **Lv. 7–8:** Diamonds, Emeralds, Golden Apples, XP Bottles, **`$55` bounties**, Rare Enchant Books & Mystery Dust
  - **Lv. 9:** Diamonds, Golden Apples, XP Bottles, **`$125` bounties**, and Rare Enchant Books
  - **Lv. 10 (Gold):** Diamonds, Emeralds, XP Bottles, Enchanted Golden Apples, Netherite Scrap, **`$250` bounties**, and Legendary Enchant Books

### Special Combat Abilities (Lv. 7–10)
- **Lv. 7–8** mobs get **1 combat trait**: *Vampiric*, *Frostbite*, *Venomous*, *Scorching*, *Pounce*, *Shadowstep*, or *Volley*.
- **Lv. 9–10** mobs keep a trait **plus** gain a telegraphed special move: *Shockwave*, *Storm Strike*, *Enrage*, *Gravity Pull*, and (on **Lv. 10**) *Reinforcements* plus a **gold particle halo**.

### 6 Named Treasure Relics (Lv. 9–10 Only)
Rarely dropped by Lv. 9–10 monsters (at most 1 relic per kill):
- **Solaris Edge** *(Diamond Sword — Sharpness IV, Fire Aspect II, Looting II, Unbreaking III)*
- **Reaper's Cleaver** *(Diamond Axe — Sharpness IV, Efficiency IV, Unbreaking III)*
- **Stormcaller Bow** *(Bow — Power IV, Flame, Punch II, Infinity, Unbreaking III)*
- **Aegis Plate** *(Diamond Chestplate — Protection IV, Unbreaking III, Thorns II)*
- **Windrunner Boots** *(Diamond Boots — Protection III, Feather Falling IV, Depth Strider III, Unbreaking III)*
- **Deepslate Breaker** *(Diamond Pickaxe — Efficiency V, Fortune III, Unbreaking III)*

---

## 6. Expanded World & Custom Structures

Six world-generation packs expand exploration across every dimension while keeping Minecraft's core feel:

- **Overworld:** Brand-new dungeons, ruined towers, campsites, cabins, and upgraded villages (*Dungeons and Taverns*, *Structory*, *Explorify*).
- **The Nether:** Overhauled Nether biomes, massive castles, custom mini-bosses, and unique weapons (*Incendium*).
- **The End:** Dramatic new End terrain and islands (*Nullscape*) plus a tougher, **multi-phase Ender Dragon fight** (*True Ending*).

---

## 7. Travel, Teleports, Waypoints & Live Web Map

- **Consistent Teleport Feel:** All teleports share a **5-second warmup** (don't move or take damage) and a **30-second cooldown**, with a live countdown bar, sound, particles, and 4 seconds of arrival protection.
- **Core Teleports:**
  - `/spawn` — **Free** return to spawn
  - `/homes` (`/home`) — Visual homes menu (**`$100`** per teleport, **1 home** for Members, **3/5/10** with ranks; `/sethome <name>`, `/delhome <name>`)
  - `/tpa <player>` — Request to teleport to a friend (**`$150`**)
  - `/back` — Return to your previous location or death spot (**`$300`**)
- **Waypoints & 3D GPS (`/waypoints` or `/wp`):**
  - Save up to **20 personal waypoints**, share them with friends, and follow a **glowing 3D pulsing chevron arrow** straight to them.
  - `/wtp [name]` is a **same-dimension expedition jump** unlocked with ranks:
    - **Member:** Locked — use `/wp` to follow the 3D GPS arrow for free!
    - **`[VIP]`:** **`$150 + $0.25/block`**, **10-minute** cooldown
    - **`[VIP+]`:** **`$150 + $0.25/block` (capped at `$500`)**, **5-minute** cooldown
    - **`[VIP++]`:** **Free**, **2m 30s** cooldown
  - `/nav <x> [y] <z>` starts a temporary 3D GPS arrow to any coordinates (stop with `/nav off`).
- **Live 2D Web Map (Squaremap, port `8080`):**
  - Browse the **Overworld**, **Nether**, and **End** from your browser.
  - Shows live **land claims**, **player chest shops**, and **public landmark pins**.
  - Add or remove public pins with `/pin <name>`, `/pin list`, and `/unpin <name>`.
- **Compass Bar:** Run `/compass` or hold a Compass in your hand for an on-screen direction bar.

---

## 8. Land Claims, Locks & Protection

- **Land Claims (`/claim` or `/claims`):**
  - Protect your base from griefing, explosions, and theft inside the Overworld — **plus unlock Homestead Buffs** that make claiming worth it even on a friendly server:
    - **No natural monster spawns** inside claims *(mob spawners, spawn eggs, and raids still work normally)*
    - **No crop trampling** on farmland
    - **Cozy builder comfort** for owners & trusted players: no hunger drain while walking/building *(sprinting/combat still drains hunger)* and **50% less fall damage** *(0% in `VIP++` claims)*
    - **+40% faster crop & sapling growth** *(+60% in `VIP++` claims)*
    - **+25% faster mob spawners** *(+40% in `VIP++` claims)*
    - **+30% faster furnaces, smokers & blast furnaces** *(+50% in `VIP++` claims)*
    - Clean ActionBar welcome notice when entering/leaving claims
    - **Claim Builder Flight (`/claimfly`):** Unlocked for all VIP ranks (`VIP`, `VIP+`, `VIP++`) inside own/trusted claims, with safe Slow Falling if you leave the border or enter combat
  - Open the Claims menu for borders, settings, and a free **Golden Shovel** — or just right-click two opposite corners with a Golden Shovel to claim an area.
  - Start with **150 claim blocks**, automatically earn **+120 per hour played**, or buy extra blocks at **`$5` each** (`/buyclaimblocks`).
  - Manage friends with `/trust <player>`, `/untrust <player>`, `/claimslist`, and `/abandonclaim`.
- **Chest & Door Locks (`/lock` & `/unlock`):**
  - Lock individual chests, barrels, furnaces, doors, and more — works even **outside** a land claim.
  - Share locked blocks with friends using `/bolt trust <player>`.
- **Behind-the-Scenes Safety:**
  - Block-change logging and rollback (`CoreProtect`) so staff can undo griefing.
  - Protected spawn/regions (`WorldGuard`) and **Anti-Xray** protection for fair mining.

---

## 9. Quality-of-Life (QoL) Features

- **Free Anvil Repairs & Renames:** Repairing gear or renaming items costs **0 XP**. Combining enchantments still costs XP, but it is **capped at 39 levels** so you will never see `"Too Expensive!"`.
- **Portable Backpack (`/bp` or `/backpack`) vs. Ender Chest:**
  - **`/bp` (Portable Field Bag):** Opens anywhere, auto-sorts on close, supports team sharing (`/bp team`), and holds **18 to 54 slots**. **Shulker Boxes cannot be stored inside**, and personal backpack items **drop into your 30-minute Death Grave** on death.
  - **Ender Chest (Safe Home Vault):** Must be opened from a **physical Ender Chest block** (no remote command). Always **100% safe on death**, holds Shulker Boxes, and expands from **3 to 6 rows** with ranks.
- **Death Graves (`/graves list`):** When you die, a grave protects your items and **75% of your XP** for **30 minutes**. Walk up and interact to get everything back.
- **Auto-Sorting Chests (`/sort`):** Chests and backpacks automatically tidy themselves when you close them (works on mobile/Bedrock and Java). Toggle on/off anytime with `/sort`.
- **Handheld Shulker Boxes:** Right-click a Shulker Box in your hand to open it without placing it down.
- **Silk-Touch Spawners:** Mine and pick up mob spawners using a Silk Touch pickaxe.
- **Ore Vein Mining:** Crouch (sneak) while mining an ore block to break the entire connected vein at once (`/veinminer toggle`).
- **Tree Felling & Fast Leaf Decay:** Chop the bottom log of a tree with an axe to fell the whole tree at once; leftover leaves vanish quickly afterward.
- **Iron Block Elevators:** Stack 2 Iron Blocks vertically above each other — **Jump** to go up a floor, **Crouch** to go down.
- **Grindstone Enchant Extraction:** Put an enchanted item and a plain **Book** into a Grindstone to pull the enchantments cleanly onto the book.
- **Invisible Item Frames:** Craft invisible frames using **8 Item Frames + 1 Phantom Membrane**.
- **Undying Pets:** Hand a **Totem of Undying** to a tamed pet to save it from fatal damage.
- **Player Poses:** Use `/sit`, `/lay`, and `/crawl` anywhere (ranks unlock `/spin`, `/bellyflop`, and sitting on players).
- **Faster Night Skip:** Only **30%** of online players need to sleep to skip the night.

---

## 10. In-Game Ranks (Bought with Cash)

Ranks are permanent, bought with **in-game money** via **`/ranks`**, and must be unlocked **in order** (`VIP` → `VIP+` → `VIP++`). Each rank keeps all perks from the ranks below it.

| Perk | Member (Free) | `[VIP]` (`$25,000`) | `[VIP+]` (`$50,000`) | `[VIP++]` (`$100,000`) |
| :--- | :---: | :---: | :---: | :---: |
| **Chat Prefix Color** | Gray | Green | Purple | Gold |
| **Homes (`/sethome`)** | 1 | 3 | 5 | 10 |
| **Backpack Slots (`/bp`, drops to grave)** | 18 | 27 | 36 | 54 |
| **Ender Chest Rows (physical safe vault)** | 3 | 4 | 5 | 6 |
| **Claim Builder Flight (`/claimfly`)** | — | Yes | Yes | Yes |
| **Free Teleports** | `/spawn` | + `/home`, `/tpa` | + `/back` | + `/wtp` |
| **Waypoint TP (`/wtp`, same dim)** | Locked *(use 3D GPS)* | `$150+$0.25/m` *(10m CD)* | Max `$500` *(5m CD)* | Free *(2m 30s CD)* |
| **Instant TPs (outside combat)** | — | — | — | Yes *(+ zero `/home`/`/tpa`/`/back` CD)* |
| **Portable Workstations (7)** | — | — | **All 7** *(see below)* | All 7 |
| **Bonus Claim Blocks** | — | `+250` | `+500` | `+1,000` |
| **Claim Homestead Buffs** | Standard | Standard | Standard | **Upgraded** *(+60% crops, +40% spawners, +50% smelting, 0% fall)* |
| **Waypoints Limit (`/wp`)** | 20 | 20 | 20 | **40** |
| **Custom Enchant Limit** | 3 | 4 | 5 | 6 |
| **Extra Commands & Perks** | Core commands | `/hat`, `/disposal`, `/spin`, `/bellyflop`, sit on players | `/condense`, `/nick`, colored chat & signs | **Colored `&` anvil item renaming** |

**`VIP+` Portable Workstations (open anywhere):** `/workbench`, `/anvil`, `/grindstone`, `/stonecutter`, `/loom`, `/smithingtable`, and `/cartographytable`. *(Ender Chests stay physical blocks only.)*

---

## 11. Server Reliability & Safety

- **Automatic Backups:** Full world snapshots are saved automatically every **6 hours** and kept for **7 days**.
- **Pre-Generated World:** Overworld chunks can be pre-generated ahead of time (`Chunky`) to keep exploration smooth on both Java and Bedrock.

---

## 12. Quick Command Cheat Sheet

| Main Command | Short Alias(es) | What It Does |
| :--- | :--- | :--- |
| `/menu` | `/hub` | Open the main server hub |
| `/guide` | — | Show chat tutorials (or `/kit guide` for the book) |
| `/rules` | — | Show server rules |
| `/sidebar` | `/sb`, `/hud` | Toggle the side info panel |
| `/ranks` | `/rank`, `/vip` | View and buy ranks with in-game cash |
| `/shop` | — | Open the server shop |
| `/sellbox` | `/sellgui` | Drop-in box to sell items safely |
| `/sellall` | `/sell` | Quick-sell items from your inventory |
| `/quickshop` | `/qs` | Manage your chest shops |
| `/trade <player>` | — | Start a safe trade |
| `/skills` | — | Open RPG skills & stats |
| `/dailyquests` | `/dq`, `/quest` | Open daily quests |
| `/enchantments` | `/ce`, `/enchants`, `/enchanter` | Open custom enchantments |
| `/tinkerer` | `/tinker` | Salvage gear/books for rewards |
| `/blacksmith` | — | Combine & upgrade enchant books |
| `/fish` | `/emf` | Custom fishing menu & `/emf shop` |
| `/homes` | `/home` | Open your homes menu |
| `/sethome <name>` | — | Save your current spot as a home |
| `/waypoints` | `/wp` | Save, share & follow 3D GPS waypoints |
| `/waypointtp` | `/wtp` | Teleport to a saved waypoint |
| `/navigate <x> [y] <z>` | `/nav`, `/gps` | Start a temporary 3D GPS arrow (`/nav off` to stop) |
| `/pin <name>` | `/mappin`, `/landmark` | Add a public pin on the web map (`/pin list`, `/unpin`) |
| `/tpa <player>` | — | Request to teleport to a player |
| `/back` | — | Return to your last spot or death point |
| `/spawn` | — | Return to spawn (free) |
| `/claim` | `/claims` | Open the land claims menu |
| `/lock` / `/unlock` | — | Lock or unlock a chest, door, or furnace |
| `/backpack` | `/bp` | Open your portable backpack |
| `/graves list` | — | Check your active death graves |
| `/sort` | — | Toggle auto-sorting for chests & backpacks |
| `/veinminer toggle` | — | Toggle crouch ore vein mining |
| `/sit` / `/lay` / `/crawl` | — | Strike a pose anywhere |
