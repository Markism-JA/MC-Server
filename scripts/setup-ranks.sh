#!/usr/bin/env bash
set -euo pipefail

# Idempotently configures LuckPerms ranks, prefixes, inheritance, permissions,
# and recommended SMP gamerules via RCON inside the running mc-server container.

rcon() {
  local cmd="$1"
  echo "> $cmd"
  docker compose exec -T mc-server rcon-cli "$cmd"
}

echo "Configuring LuckPerms groups..."
for group in default vip vip_plus vip_plusplus mod admin; do
  rcon "lp creategroup ${group}"
done

# Inheritance chain: default -> vip -> vip_plus -> vip_plusplus -> mod -> admin
rcon "lp group vip parent add default"
rcon "lp group vip_plus parent add vip"
rcon "lp group vip_plusplus parent add vip_plus"
rcon "lp group mod parent add vip_plusplus"
rcon "lp group mod parent remove vip" || true
rcon "lp group admin parent add mod"

# Prefixes & weights
rcon "lp group default setweight 10"
rcon "lp group vip setweight 20"
rcon "lp group vip_plus setweight 30"
rcon "lp group vip_plusplus setweight 40"
rcon "lp group mod setweight 50"
rcon "lp group admin setweight 100"

rcon 'lp group default meta setprefix 10 "&7[Member] &f"'
rcon 'lp group vip meta setprefix 20 "&a[VIP] &f"'
rcon 'lp group vip_plus meta setprefix 30 "&d[VIP+] &f"'
rcon 'lp group vip_plusplus meta setprefix 40 "&6[VIP++] &f"'
rcon 'lp group mod meta setprefix 50 "&9[Mod] &f"'
rcon 'lp group admin meta setprefix 100 "&c[Admin] &f"'

# Default (Member) permissions
DEFAULT_PERMS=(
  # EssentialsX core & economy
  essentials.spawn
  essentials.home
  essentials.sethome
  essentials.sethome.multiple
  essentials.sethome.multiple.default
  essentials.delhome
  essentials.tpa
  essentials.tpaccept
  essentials.tpdeny
  essentials.back
  essentials.warp
  essentials.warp.list
  essentials.rules
  essentials.motd
  essentials.info
  essentials.kit
  essentials.kits.guide
  essentials.balance
  essentials.balancetop
  essentials.pay
  essentials.sell
  essentials.sell.hand
  essentials.sell.bulk
  essentials.worth
  essentials.recipe
  essentials.ping
  essentials.msg
  essentials.r
  essentials.list
  essentials.help
  essentials.afk
  # EconomyShopGUI
  EconomyShopGUI.shop.*
  EconomyShopGUI.sellall
  EconomyShopGUI.sellall.hand
  EconomyShopGUI.sellgui
  # AuraSkills (/skills)
  auraskills.command.user
  auraskills.skill.*
  # Purpur Silk-Touch spawners
  purpur.drop.spawners
  purpur.place.spawners
  # ODailyQuests (/dq)
  odailyquests.use
  odailyquests.show
  odailyquests.reroll
  odailyquests.progress
  # CrazyEnchantments (/ce, /tinker, /blacksmith)
  crazyenchantments.player.*
  crazyenchantments.help
  crazyenchantments.gkitz.use
  # EvenMoreFish (/emf, /emf shop, competitions)
  emf.use_rod
  emf.shop
  emf.sellall
  emf.gui
  emf.journal
  emf.top
  emf.next
  emf.help
  emf.applybaits
  emf.toggle
  # SimpleBackpack (/bp, /backpack, team sharing)
  simplebackpack.use
  simplebackpack.team
  simplebackpack.team.invite
  simplebackpack.team.leave
  # BlockElevator (Iron Block vertical elevators only — omit teleporter perms)
  elevator.use
  # GrindEnchantments (Grindstone enchant extraction)
  grindenchantments.use
  # TAB HUD toggle (/sb)
  tab.scoreboard.toggle
  # Purpur compass bar
  purpur.command.compass
  bukkit.command.compass
  # Squaremap web map commands
  squaremap.command.link
  squaremap.command.hide
  squaremap.command.show
  # Gathering & Inventory QoL
  veinminer.use
  veinminer.toggle
  bettertimber.use
  neatsort.use
  neatsort.inventory
  neatsort.hotkey
  axshulkers.use
  axshulkers.modify
  # Bolt individual chest/door locking (/lock, /unlock)
  bolt.command
  bolt.command.lock
  bolt.command.unlock
  bolt.command.modify
  bolt.command.trust
  bolt.command.info
  bolt.command.edit
  bolt.command.group
  bolt.command.transfer
  bolt.command.mode
  bolt.command.help
  # GriefPrevention land claims & claim block economy
  griefprevention.claims
  griefprevention.abandonclaim
  griefprevention.trust
  griefprevention.trapped
  griefprevention.buyclaimblocks
  griefprevention.sellclaimblocks
  # QuickShop-Hikari chest shops (bundle includes use, create.*, double, cmd, find, preview, etc.)
  quickshop.player
  # AxTrade safe trading
  axtrade.use
  axtrade.trade
  # GSit & AxGraves QoL
  gsit.sit
  gsit.sitclick
  gsit.lay
  gsit.crawl
  axgraves.use
  axgraves.list
)

for perm in "${DEFAULT_PERMS[@]}"; do
  rcon "lp group default permission set ${perm} true"
done

# Remove moved/legacy perks so existing ranks stay clean on re-run
VIP_UNSET_PERMS=(
  essentials.workbench
  essentials.nocommandcost.wtp
  purpur.enderchest.rows.six
  simplebackpack.size.36
)
for perm in "${VIP_UNSET_PERMS[@]}"; do
  rcon "lp group vip permission unset ${perm}" || true
done
rcon "lp group vip_plus permission unset essentials.nocommandcost.wtp" || true
for perm in \
  crossplaynav.wtp.bypasscooldown \
  essentials.enderchest \
  essentials.ptime \
  essentials.pweather \
  essentials.workbench \
  essentials.anvil \
  essentials.grindstone \
  essentials.stonecutter \
  essentials.loom \
  essentials.smithingtable \
  essentials.cartographytable; do
  rcon "lp group vip_plusplus permission unset ${perm}" || true
done

# VIP permissions ($25,000 — Green)
VIP_PERMS=(
  essentials.sethome.multiple.vip
  essentials.hat
  essentials.disposal
  essentials.nocommandcost.home
  essentials.nocommandcost.tpa
  crossplaynav.wtp.vip
  crossplaynav.claimfly
  purpur.enderchest.rows.four
  simplebackpack.size.27
  gsit.spin
  gsit.bellyflop
  gsit.playersit
  crazyenchantments.limit.4
)
for perm in "${VIP_PERMS[@]}"; do
  rcon "lp group vip permission set ${perm} true"
done

# VIP+ permissions ($50,000 — Purple, inherits VIP — 7 portable workstations, NO /enderchest!)
VIP_PLUS_PERMS=(
  essentials.sethome.multiple.vip_plus
  essentials.nocommandcost.back
  crossplaynav.wtp.vip_plus
  essentials.condense
  essentials.nick
  essentials.nick.color
  essentials.chat.color
  essentials.signs.color
  essentials.workbench
  essentials.anvil
  essentials.grindstone
  essentials.stonecutter
  essentials.loom
  essentials.smithingtable
  essentials.cartographytable
  purpur.enderchest.rows.five
  simplebackpack.size.36
  crazyenchantments.limit.5
)
for perm in "${VIP_PLUS_PERMS[@]}"; do
  rcon "lp group vip_plus permission set ${perm} true"
done

# VIP++ permissions ($100,000 — Gold, inherits VIP+)
VIP_PLUSPLUS_PERMS=(
  essentials.sethome.multiple.vip_plusplus
  essentials.teleport.cooldown.bypass
  crossplaynav.wtp.vip_plusplus
  crossplaynav.claim.tier2
  crossplaynav.tp.instant
  crossplaynav.anvil.color
  jwaypoints.bypass.limit
  purpur.enderchest.rows.six
  simplebackpack.size.54
  crazyenchantments.limit.6
)
for perm in "${VIP_PLUSPLUS_PERMS[@]}"; do
  rcon "lp group vip_plusplus permission set ${perm} true"
done

# Moderator permissions (CoreProtect inspection & moderation)
MOD_PERMS=(
  coreprotect.inspect
  coreprotect.lookup
  coreprotect.rollback
  coreprotect.restore
  quickshop.moderator
  bolt.mod
  essentials.kick
  essentials.mute
  essentials.tempban
  essentials.tp
  essentials.vanish
  essentials.invsee
  griefprevention.adminclaims
)

for perm in "${MOD_PERMS[@]}"; do
  rcon "lp group mod permission set ${perm} true"
done

# Admin permissions
rcon "lp group admin permission set * true"

# Recommended SMP gamerules
rcon "gamerule players_sleeping_percentage 30"

echo "Done! Ranks and gamerules configured."
