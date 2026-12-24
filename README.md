# Crossplay SMP — Enhanced Vanilla+ Minecraft Server

A production-ready **Purpur `26.3`** Minecraft server running in Docker Compose with **Java + Bedrock crossplay** (Geyser + Floodgate + playit.gg NetherNet), **offline-mode authentication** with automatic Bedrock login (AuthMeReloaded + FloodPass), **automated world backups**, a cohesive **economy & RPG skills loop**, **navigation suite**, **native Bedrock Forms**, **new dungeons & ruins**, **QoL**, and **protection/rollback**.

---

## Feature & Plugin Stack (48 Plugins + 6 Datapacks)

| Category | Plugins / Datapacks | Purpose |
| :--- | :--- | :--- |
| **Core & Ops** | Purpur `26.3`, `itzg/mc-backup`, `playit-agent` | High-performance server with Aikar's GC flags, scheduled backups, and NAT traversal |
| **Crossplay** | Geyser-Spigot (`nethernet`), Floodgate, ViaVersion, `CrossplayFlatPanes.mcpack` | Java + Bedrock crossplay (`26.40`–`26.71` Bedrock, `26.1`–`26.4.1` Java), default flat 2D glass pane icons for Bedrock |
| **Authentication** | AuthMeReloaded, FloodPass | Sky login barrier platform (`Y=260`) with player invisibility while authenticating; `/register` & `/login` for offline Java, auto Xbox Live login for Bedrock |
| **Core & Polish** | LuckPerms, VaultUnlocked, PlaceholderAPI, PacketEvents, EssentialsX (Core/Chat/Spawn), DeluxeMenus, ConditionalEvents, BedrockMenus, TAB, MiniMOTD | 3-tier sequential ranks, economy bridge, categorized `/menu` hub, `/guide` & multi-page handbook, native Bedrock Forms across all core menus, live `/sb` HUD (with in-game Day counter & quest summary), styled chat/tab list, gradient MOTD |
| **Economy & Market** | EconomyShopGUI, QuickShop-Hikari, AxTrade | `/shop`, `/sellbox` (`/sellgui`), `/sell`, chest shops (`/qs`), safe `/trade`, `$500` starter balance, `/buyclaimblocks` sink |
| **RPG, Enchants & Quests** | AuraSkills, LevelledMobs, CrazyEnchantments, EvenMoreFish, ODailyQuests | Passive skill abilities & stats with `$` rewards (mana & action bar disabled), location/rarity-based Lv. 1–10 mobs with combat traits/abilities on Lv. 7–10 & 6 named relics, 103 active custom enchants (`/ce`, QoL duplicates trimmed), custom fishing & competitions (`/emf`), & daily quests (`/dq`) |
| **Navigation** | Squaremap (`:8080`), JWaypoints (`/wp`), CrossplayNav (`/wtp`, `/nav`, `/pin`), HomeGUI (`/home`), TAB `/sb` HUD, Purpur `/compass` | Multi-dimension 2D map (Overworld/Nether/End) with live Claims, Shops & Public Pins (`/pin`), 3D GPS arrow + waypoint sharing, direct waypoint TP (`/wtp`, `$200`, free VIP+), temp coordinate GPS (`/nav`), unified 5s countdown UX, NeatSort bridge for `/bp` auto-sort, Homes GUI, on-screen HUD, RPG bossbar compass |
| **Protection & Rollback** | GriefPrevention, Bolt, CoreProtect, WorldEdit, WorldGuard | Land claims, individual `/lock` chest/door locking, block logging & rollback |
| **Gathering & QoL** | VeinMiner, BetterTimber, FastLeafDecay, AxShulkers, NeatSort, SimpleBackpack, BlockElevator, GrindEnchantments, InvisibleItemFrames, UndyingPets, GSit, AxGraves, CrossplayNav Anvil QoL | Sneak-mine veins, tree felling, fast leaf decay, handheld shulkers, auto-sort chests/backpacks on close, `/bp` backpacks (18/27/36/54 slots), Iron Block elevators, grindstone enchant extraction, 0 XP anvil repairs & renames (combines capped at 39 levels — no "Too Expensive!"), invisible frames, pet totems, `/sit`, 30-min death graves |
| **World Generation** | Dungeons and Taverns v6.2.0, Structory v1.3.18+26.3, Explorify v1.6.6, Incendium v5.5.4+26.3, Nullscape v2.0.1+26.3, True Ending v1.1.4d *(Datapacks)* | Overworld dungeons/ruins, Nether overhaul with custom bosses/weapons, End terrain overhaul, and multi-phase Ender Dragon fight |
| **Performance** | Chunky, Anti-Xray Mode 1, `ALTERNATE_CURRENT` redstone, `VIEW_DISTANCE=8` | Low-lag chunk streaming over playit.gg UDP and pre-generation |

---

## Join Addresses

- **Java Edition (`26.1`–`26.4.1`):** `appearances-crm.tun.ply.gg` *(PROXY protocol enabled)*
- **Bedrock / Pocket Edition (`26.40`–`26.71`, official client):** `stalling-jabber.tun.ply.gg` | Port **`19132`** *(playit.gg NetherNet tunnel + NXS signaling)*
- **Live 2D Web Map (Squaremap):** `http://127.0.0.1:8080` *(or `http://<LAN-IP>:8080`)*

---

## Quick Start & Operations

```bash
make init          # create .env from .env.example with random RCON_PASSWORD
# set PLAYIT_SECRET_KEY in .env (and create data/plugins/Geyser-Spigot/nxs.token, chmod 600, for Bedrock NetherNet)
make flat-panes    # generate/refresh Bedrock flat 2D glass panes pack & Geyser mappings (tracked in git)
make datapacks     # download missing 26.3 structure datapacks (idempotent)
make up            # start mc-server, mc-backup, playit-agent (first boot downloads Purpur + 47 plugins)
make build-plugin  # compile CrossplayNav-1.0.0.jar via eclipse-temurin:25-jdk Docker image
make restart       # restart mc-server to load CrossplayNav-1.0.0.jar
make status        # check container health and ports
make papi          # download required PlaceholderAPI expansions (Player, Server, Essentials, Vault, GriefPrevention)
make sky-spawn     # place 3x3 invisible barrier platform at Y=259 above spawn & configure AuthMe/spawn.yml
make ranks         # configure LuckPerms ranks (default -> vip -> vip_plus -> vip_plusplus -> mod -> admin) & gamerules
make pregen        # pre-generate overworld chunks via Chunky (default radius 3000)
make backup        # trigger an immediate backup to ./backups/
make test          # verify Java, Bedrock NXS signaling, and Squaremap endpoints
make validate      # validate Compose, YAML, and shell/Python syntax
```

Grant Admin in-game:
```bash
docker compose exec mc-server rcon-cli "lp user <YourUsername> parent set admin"
```

---

## Player Quick Reference

- **Onboarding & Hub:** `/menu` (categorized hub with native Bedrock Forms — also `/hub`), `/guide [topic]`, `/kit guide` (multi-page written handbook, auto-given to new players)
- **Authentication:** Java `/register <pw> <pw>` then `/login <pw>` (on invisible sky platform) • Bedrock auto-signs in via FloodPass (`.` prefix)
- **Economy & Market:** `/bal`, `/pay`, `/shop`, `/sellbox` (`/sellgui`), `/sell hand`, `/sell all`, `/worth`, `/ce` (103 custom enchants, native Bedrock forms), `/emf` & `/emf shop` (rare fish & `$` competitions), hit a chest with an item for QuickShop (`/qs remove` to delete), `/trade <player>`
- **Quests, Skills & Mobs:** `/dq` (daily quests with rerolls & `$` cash rewards), `/skills` (AuraSkills passive RPG progression), LevelledMobs Lv. 1–10 (higher zones & rarities yield better loot, XP, cash bounties & rare relics)
- **Navigation:** `/sb` (toggle HUD with Day counter, location & quest summary), `/compass`, `/wp gui` / `/wp set <name> [x y z]` / `/wp activate <name>` / `/wp share` (glowing 3D chevron GPS), `/wtp [name]` (same-dimension expedition TP, rank perk: `VIP` `$150+$0.25/m` & `10m` CD, `VIP+` max `$500` & `5m` CD, `VIP++` free & `2m 30s` CD), `/nav <x> [y] <z>` / `/nav off`, `/home` (`$100`, free `VIP`; `1/3/5/10` homes), `/tpa <player>` (`$150`, free `VIP`), `/back` (`$300`, free `VIP+`), `/spawn` (free)
- **Sequential Ranks (`/ranks` — must buy in order):**
  - **`[VIP]` (`$25,000`, Green):** 3 homes, 27-slot bag, 4-row EC, **`/claimfly`** (fly in claims), free `/home` & `/tpa`, `/wtp` (`$150+$0.25/m`, `10m` CD), `/hat`, `/disposal`, GSit extras, `+250` claim blocks, CE limit `4`
  - **`[VIP+]` (`$50,000`, Purple):** 5 homes, 36-slot bag, 5-row EC, **7 portable workstations** (`/workbench`, `/anvil`, `/grindstone`, `/stonecutter`, `/loom`, `/smithingtable`, `/cartographytable`), free `/back`, `/wtp` (max `$500`, `5m` CD), `/condense`, `/nick`, colored chat & signs, `+500` claim blocks, CE limit `5`
  - **`[VIP++]` (`$100,000`, Gold):** 10 homes, 54-slot bag, 6-row EC, free `/wtp` (`2m 30s` CD), **upgraded claim buffs** (`+60%` crops, `+40%` spawners, `+50%` smelting, `0%` fall damage), **instant TPs** (outside combat), **40 waypoints**, **colored anvil renaming**, `+1,000` claim blocks, CE limit `6`
- **Protection & Claim Buffs:** `/claim` (`/claimhelp`) with native Bedrock form & Golden Shovel, homestead perks inside claims (no natural monsters, no trampling, `+40%` crop growth, `+25%` spawner speed, `+30%` smelting, no walk hunger drain, `50%` less fall damage, `/claimfly` for VIP+), `/claimlist`, `/trust <player>`, `/buyclaimblocks`, `/lock` / `/unlock`
- **QoL:** `/bp` (18/27/36/54-slot portable field bag — no Shulkers, drops to Death Grave on death; physical **Ender Chests** are the 100% safe vault), Auto-Sort on close (`/neatsort toggle`), Iron Block Elevators, Grindstone enchant extraction, 0 XP anvil repairs & renames (max 39-level combines), Invisible Item Frames, Totem of Undying on pets, `/sit` / `/lay` / `/crawl`, sneak-mine ores (`VeinMiner`), chop bottom log (`BetterTimber`), handheld shulkers (`AxShulkers`), `/rules`

---

## Backups & Troubleshooting

- **Automatic backups:** `mc-backup` snapshots `./data` every `BACKUP_INTERVAL` (default `6h`) into `./backups/`, pruning after `BACKUP_RETENTION_DAYS` (default `7`).
- **Restore:** `make down`, extract archive from `./backups/` into `./data/` (preserving `.env`), then `make up`.
- **Connectivity check:**
  ```bash
  python3 test_server.py --java-only --host appearances-crm.tun.ply.gg --java-port 25565
  curl -sSI https://stalling-jabber.tun.ply.gg:19132
  ```
