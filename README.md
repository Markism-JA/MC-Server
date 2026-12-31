# Crossplay SMP — Enhanced Vanilla+ Minecraft Server

A production-ready **Purpur `26.3`** Minecraft server running in Docker Compose with **Java + Bedrock crossplay** (Geyser + Floodgate + playit.gg NetherNet), **offline-mode authentication** with automatic Bedrock login (AuthMeReloaded + FloodPass), **automated world backups**, a cohesive **economy & skills progression loop**, **navigation suite**, **new dungeons & ruins**, **QoL**, and **protection/rollback**.

---

## Feature & Plugin Stack (51 Plugins + 6 Datapacks)

| Category | Plugins / Datapacks | Purpose |
| :--- | :--- | :--- |
| **Core & Ops** | Purpur `26.3`, `itzg/mc-backup`, `playit-agent` | High-performance server with Aikar's GC flags, scheduled backups, and NAT traversal |
| **Crossplay** | Geyser-Spigot (`nethernet`), Floodgate, ViaVersion | Java + Bedrock crossplay (`26.40`–`26.71` Bedrock, `26.1`–`26.4.1` Java) |
| **Authentication** | AuthMeReloaded, FloodPass | Secure `/register` & `/login` for offline Java; automatic Xbox Live login for Bedrock |
| **Core & Polish** | LuckPerms, VaultUnlocked, PlaceholderAPI, PacketEvents, EssentialsX (Core/Chat/Spawn), DeluxeMenus, ConditionalEvents, BedrockMenus, TAB, MiniMOTD, SkinsRestorer | Ranks, economy bridge, clickable `/menu` hub, `/guide` (`/help`) & `/handbook`, custom command fee rules, native Bedrock Forms, live `/sidebar` HUD, styled chat/tab list, gradient MOTD, custom skins (`/skin`, `/skins`) |
| **Economy & Market** | EconomyShopGUI, QuickShop-Hikari, Modern Auction, AxTrade | `/shop`, `/sellgui`, `/sell`, chest shops (`/chestshop`), global `/auction`, safe `/trade`, `$500` starter balance, `/buyclaimblocks` sink |
| **Skills, Enchants & Quests** | AuraSkills, AuraMobs, CrazyEnchantments, EvenMoreFish, ODailyQuests | Leveling skills with `$` rewards + `ARM` stat, scaled leveled mobs, 80+ custom enchants (`/enchants`), custom fishing & competitions (`/fish`), & daily quests with 3 rerolls (`/quests`) |
| **Navigation & CrossplayCore** | Squaremap (`:8080`), JWaypoints (`/waypoints`), CrossplayCore (`/waypointtp`, `/navigate`, `/pin`, `/leaderboards`, `/enderchest`, `/menuitem`, `/handbook`), HomeGUI (`/home`), TAB `/sidebar` HUD, Purpur `/compass` | Multi-dimension 2D map (Overworld/Nether/End) with live Claims, Shops & Public Pins (`/pin`), 3D GPS arrow + Bedrock particle arrow & sharing (`/waypoints`), direct waypoint TP (`/waypointtp`, `$200`, Free VIP), temp coordinate GPS (`/navigate`), Top-10 `/leaderboards` (Java 9×5 tooltip GUI + Bedrock `/blb`), 16 native Bedrock menu forms, AuthMe sky-spawn login, daily quest rerolls, `%crossplay_arm%` placeholder, unified 5s countdown UX, NeatSort bridge for `/backpack` auto-sort, visual Homes GUI (8 default / 15 VIP), on-screen coords/biome/balance HUD |
| **Protection & Rollback** | GriefPrevention, Bolt, CoreProtect, WorldEdit, WorldGuard | Land claims (`/claims`), individual `/lock` chest/door locking, block logging & rollback |
| **Gathering & QoL** | VeinMiner, BetterTimber, FastLeafDecay, AxShulkers, NeatSort, SimpleBackpack, BlockElevator, GrindEnchantments, InvisibleItemFrames, ImageFrame, UndyingPets, GSit, AxGraves | Sneak-mine veins (`/veinminer`), tree felling, fast leaf decay, handheld shulkers, auto-sort chests on close (`/sort`, Android/Bedrock & Java), `/backpack` (18/36 VIP), `/enderchest` (54 VIP), Iron Block elevators, grindstone enchant extraction, invisible frames, custom image maps & walls (`/imageframe`), pet totems, `/sit`, 30-min death graves (`/graves`) |
| **World Generation** | Dungeons and Taverns v6.2.0, Structory v1.3.18+26.3, Explorify v1.6.6, Incendium v5.5.4+26.3, Nullscape v2.0.1+26.3, True Ending v1.1.4d *(Datapacks)* | Overworld dungeons/ruins, Nether overhaul with custom bosses/weapons, End terrain overhaul, and multi-phase Ender Dragon fight |
| **Performance** | Chunky, Anti-Xray Mode 1, `ALTERNATE_CURRENT` redstone, `VIEW_DISTANCE=8` | Low-lag chunk streaming over playit.gg UDP and pre-generation |

---

## Join Addresses

- **Java Edition (`26.1`–`26.4.1`):** `appearances-crm.tun.ply.gg` *(PROXY protocol enabled)*
- **Bedrock / Pocket Edition (`26.40`–`26.71`, official client):** `stalling-jabber.tun.ply.gg` | Port **`19132`** *(playit.gg NetherNet tunnel + NXS signaling)*
- **Live 2D Web Map (Squaremap):** `https://csmp.shares.zrok.io` *(tunneled via `zrok2`; local fallback: `http://127.0.0.1:8080`)*

---

## Quick Start & Operations

```bash
make init        # create .env from .env.example with random RCON_PASSWORD
# set PLAYIT_SECRET_KEY and ZROK_ENABLE_TOKEN in .env (and create data/plugins/Geyser-Spigot/nxs.token, chmod 600, for Bedrock NetherNet)
make datapacks   # download missing 26.3 structure datapacks (idempotent)
make floodgate-db # download Floodgate SQLite extension for opt-in account linking (idempotent)
make build       # build all custom plugins in plugins-src/ (or PLUGIN=CrossplayCore)
make test-plugins # build and run offline tests for custom plugins (Geyser codec checks)
make papi        # download required PlaceholderAPI expansions and reload
make flat-panes  # regenerate Bedrock flat 2D glass panes pack and Geyser mappings
make sky-spawn   # build AuthMe sky login barrier platform above spawn
make up          # start mc-server, mc-backup, playit-agent, mc-map-tunnel
make status      # check container health and ports
make check-hooks # verify CrossplayCore startup hooks in data/logs/latest.log
make ranks       # configure LuckPerms ranks, permissions, and gamerules
make pregen      # pre-generate overworld chunks via Chunky (default radius 3000)
make map-render  # render Squaremap tiles for Overworld, Nether & End in the background
make backup      # trigger an immediate backup to ./backups/
make test        # verify Java, Bedrock NXS signaling, and Squaremap endpoints
make validate    # validate Compose, YAML, and shell/Python syntax
```

Grant Admin in-game:
```bash
docker compose exec mc-server rcon-cli "lp user <YourUsername> parent set admin"
```

---

## Player Quick Reference

> See [COMMANDS.md](COMMANDS.md) for the complete command reference (all subcommands, arguments, and Bedrock forms).

- **Onboarding & Hub:** `/menu` (clickable server hub — also `/hub`), `/guides` / `/guide [topic]` / `/help [topic]` (guide menus & Bedrock forms), `/handbook` (29-page survival guide book), `/menuitem` (optional hotbar `/menu` star, OFF by default)
- **Authentication:** Java `/register <pw> <pw>` then `/login <pw>` • Bedrock auto-signs in via FloodPass (`.` prefix) • Optional cross-platform linking: `/linkaccount <BedrockName>` on Java (after `/login`), then `/linkaccount <JavaName> <code>` on Bedrock (`/unlinkaccount` to undo)
- **Economy & Market:** `/balance`, `/balancetop` (`/baltop`), `/pay`, `/shop`, `/sellgui`, `/sell hand`, `/sell inventory`, `/worth`, `/auction`, `/auction sell <price>`, `/enchants` (80+ custom enchants), `/fish` & `/fish shop` (rare fish & `$` cash competitions; `/fish toggle fishing` for vanilla fish), sneak + hit a chest with an item for `/chestshop`, `/trade <player>`
- **Quests, Skills & Rankings:** `/quests` (daily quests with 3 midnight-reset rerolls), `/skills` & `/stats` (AuraSkills progression + `ARM` stat), `/leaderboards` (Top 10 across 6 categories)
- **Navigation:** `/map` (clickable live 2D web map link; `/map hide` / `/map show`), `/sidebar` (toggle coords/biome/balance HUD), `/compass` (or hold a compass), `/waypoints` (GUI + 3D/particle GPS arrows & friend sharing), `/waypointtp [name]` (direct waypoint TP GUI/command, `$200`, free for VIP), `/navigate <x> [y] <z>` / `/navigate off` (temporary 3D GPS), `/pin` / `/unpin` (public landmarks), `/home` (clickable Homes GUI, `$100`, free for VIP; `/sethome <name>`, 8 default / 15 VIP), `/tpa <player>` (`$150`, free for VIP), `/back` (`$300`), `/spawn` (free) — unified 5s countdown warmup & 30s cooldown
- **VIP Rank (`$25,000` in `/menu` or `/ranks`):** Unlocks 36-slot Backpack (`/backpack`), free `/home`, `/tpa` & `/waypointtp`, 15 homes, 6-row Ender Chest (`/enderchest`), `/workbench`, `/hat`, 10 `/auction` listings & 2% `/auction` tax
- **Protection:** `/claims` for toggleable particle borders, claim info/resize/trust & Golden Shovel, plus using a Golden Shovel on two opposite corners directly, `/trust <player>`, `/buyclaimblocks`, `/lock` / `/unlock` (individual chests/doors)
- **QoL:** `/backpack` (18-slot Backpack, 36 for VIP), `/enderchest` (personal Ender Chest), Auto-Sort chests on close (`/sort toggle`, works on Android/Bedrock & Java), Iron Block Elevators (Jump = Up, Crouch = Down), Grindstone + blank Book (extract enchants), Invisible Item Frames (8 frames + Phantom Membrane), `/imageframe` (`/if`, custom image maps & GIF walls), `/skin` (`/skins`, change/restore player skins), Totem of Undying on pets, `/sit` / `/lay` / `/crawl`, sneak-mine ores (`VeinMiner`), chop bottom log (`BetterTimber`), open shulkers in hand (`AxShulkers`), `/graves list`, `/rules`

---

## Backups & Troubleshooting

- **Automatic backups:** `mc-backup` snapshots `./data` every `BACKUP_INTERVAL` (default `6h`) into `./backups/`, pruning after `BACKUP_RETENTION_DAYS` (default `7`).
- **Restore:** `make down`, extract archive from `./backups/` into `./data/` (preserving `.env`), then `make up`.
- **Connectivity check:**
  ```bash
  python3 test_server.py --java-only --host appearances-crm.tun.ply.gg --java-port 25565
  curl -sSI https://stalling-jabber.tun.ply.gg:19132
  ```
