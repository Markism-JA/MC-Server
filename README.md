# Crossplay SMP — Enhanced Vanilla+ Minecraft Server

A production-ready **Purpur `26.3`** Minecraft server running in Docker Compose with **Java + Bedrock crossplay** (Geyser + Floodgate + playit.gg NetherNet), **offline-mode authentication** with automatic Bedrock login (AuthMeReloaded + FloodPass), **automated world backups**, a cohesive **economy & RPG skills loop**, **navigation suite**, **new dungeons & ruins**, **QoL**, and **protection/rollback**.

---

## Feature & Plugin Stack (49 Plugins + 6 Datapacks)

| Category | Plugins / Datapacks | Purpose |
| :--- | :--- | :--- |
| **Core & Ops** | Purpur `26.3`, `itzg/mc-backup`, `playit-agent` | High-performance server with Aikar's GC flags, scheduled backups, and NAT traversal |
| **Crossplay** | Geyser-Spigot (`nethernet`), Floodgate, ViaVersion | Java + Bedrock crossplay (`26.40`–`26.71` Bedrock, `26.1`–`26.4.1` Java) |
| **Authentication** | AuthMeReloaded, FloodPass | Secure `/register` & `/login` for offline Java; automatic Xbox Live login for Bedrock |
| **Core & Polish** | LuckPerms, VaultUnlocked, PlaceholderAPI, PacketEvents, EssentialsX (Core/Chat/Spawn), DeluxeMenus, ConditionalEvents, BedrockMenus, TAB, MiniMOTD | Ranks, economy bridge, clickable `/menu` hub, `/guide` & starter book, custom command fee rules, native Bedrock Forms, live `/sb` HUD, styled chat/tab list, gradient MOTD |
| **Economy & Market** | EconomyShopGUI, QuickShop-Hikari, Modern Auction, AxTrade | `/shop`, `/sellgui`, `/sell`, chest shops (`/qs`), global `/ah`, safe `/trade`, `$500` starter balance, `/buyclaimblocks` sink |
| **RPG, Enchants & Quests** | AuraSkills, AuraMobs, CrazyEnchantments, EvenMoreFish, ODailyQuests | Leveling skills with `$` rewards, scaled leveled mobs, 80+ custom enchants (`/ce`), custom fishing & competitions (`/emf`), & daily quests (`/dq`) |
| **Navigation** | Squaremap (`:8080`), JWaypoints (`/wp`), CrossplayCore (`/wtp`, `/nav`, `/pin`), HomeGUI (`/home`), TAB `/sb` HUD, Purpur `/compass` | Multi-dimension 2D map (Overworld/Nether/End) with live Claims, Shops & Public Pins (`/pin`), 3D GPS arrow + waypoint sharing (`/wp gui`), direct waypoint TP (`/wtp`, `$200`, Free VIP), temp coordinate GPS (`/nav`), unified 5s countdown UX across all teleports, NeatSort bridge for `/bp` backpack auto-sort on close, visual Homes GUI (8 default / 15 VIP), on-screen coords/biome/balance HUD, RPG bossbar compass |
| **Protection & Rollback** | GriefPrevention, Bolt, CoreProtect, WorldEdit, WorldGuard | Land claims, individual `/lock` chest/door locking, block logging & rollback |
| **Gathering & QoL** | VeinMiner, BetterTimber, FastLeafDecay, AxShulkers, NeatSort, SimpleBackpack, BlockElevator, GrindEnchantments, InvisibleItemFrames, UndyingPets, GSit, AxGraves | Sneak-mine veins, tree felling, fast leaf decay, handheld shulkers, auto-sort chests on close (`/neatsort`, Android/Bedrock & Java), `/bp` backpacks (18/36 VIP), Iron Block elevators, grindstone enchant extraction, invisible frames, pet totems, `/sit`, 30-min death graves |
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
make up          # start mc-server, mc-backup, playit-agent, mc-map-tunnel
make status      # check container health and ports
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

- **Onboarding & Hub:** `/menu` (clickable server hub — also `/hub`), `/guide [topic]` (command reference), `/kit guide` (written handbook, auto-given to new players)
- **Authentication:** Java `/register <pw> <pw>` then `/login <pw>` • Bedrock auto-signs in via FloodPass (`.` prefix) • Optional cross-platform linking: `/linkaccount <BedrockName>` on Java (after `/login`), then `/linkaccount <JavaName> <code>` on Bedrock (`/unlinkaccount` to undo)
- **Economy & Market:** `/bal`, `/pay`, `/shop`, `/sellgui`, `/sell hand`, `/sell all`, `/worth`, `/ah`, `/ah sell <price>`, `/ce` (80+ custom enchants), `/emf` & `/emf shop` (rare fish & `$` cash competitions; `/emf toggle fishing` for vanilla fish), hit a chest with an item for QuickShop (`/qs remove` to delete), `/trade <player>`
- **Quests & Skills:** `/dq` (daily quests, pure `$` cash rewards), `/skills` (AuraSkills RPG progression)
- **Navigation:** `/map` (clickable live 2D web map link; `/map hide` / `/map show`), `/sb` (toggle coords/biome/balance HUD), `/compass` (or hold a compass), `/wp gui` / `/wp set <name> [x y z]` / `/wp activate <name>` / `/wp share` (unified 3D GPS waypoints, 20 free spots + friend sharing), `/wtp [name]` (direct waypoint TP GUI/command, `$200`, free for VIP), `/nav <x> [y] <z>` / `/nav off` (temporary 3D GPS), `/home` (clickable Homes GUI, `$100`, free for VIP; `/sethome <name>`, 8 default / 15 VIP), `/tpa <player>` (`$150`, free for VIP), `/back` (`$300`), `/spawn` (free) — unified 5s countdown warmup & 30s cooldown
- **VIP Rank (`$25,000` in `/menu`):** Unlocks 36-slot Backpack (`/bp`), free `/home`, `/tpa` & `/wtp`, 15 homes, 6-row Ender Chest, `/workbench`, `/hat`, 10 `/ah` listings & 2% `/ah` tax
- **Protection:** `/claim` (`/claimhelp`) for toggleable particle borders, claim info/resize/trust & Golden Shovel, plus right-click two corners directly, `/claimlist`, `/trust <player>`, `/buyclaimblocks`, `/lock` / `/unlock` (individual chests/doors)
- **QoL:** `/bp` (18-slot Backpack, 36 for VIP), Auto-Sort chests on close (`/neatsort toggle`, works on Android/Bedrock & Java), Iron Block Elevators (Jump = Up, Crouch = Down), Grindstone + blank Book (extract enchants), Invisible Item Frames (8 frames + Phantom Membrane), Totem of Undying on pets, `/sit` / `/lay` / `/crawl`, sneak-mine ores (`VeinMiner`), chop bottom log (`BetterTimber`), right-click shulkers in hand (`AxShulkers`), `/rules`

---

## Backups & Troubleshooting

- **Automatic backups:** `mc-backup` snapshots `./data` every `BACKUP_INTERVAL` (default `6h`) into `./backups/`, pruning after `BACKUP_RETENTION_DAYS` (default `7`).
- **Restore:** `make down`, extract archive from `./backups/` into `./data/` (preserving `.env`), then `make up`.
- **Connectivity check:**
  ```bash
  python3 test_server.py --java-only --host appearances-crm.tun.ply.gg --java-port 25565
  curl -sSI https://stalling-jabber.tun.ply.gg:19132
  ```
