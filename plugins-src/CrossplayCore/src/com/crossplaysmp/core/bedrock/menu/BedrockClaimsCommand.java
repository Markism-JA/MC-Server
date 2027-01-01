package com.crossplaysmp.core.bedrock.menu;

import com.crossplaysmp.core.CrossplayCorePlugin;

import com.crossplaysmp.core.nav.JWaypointsBridge;
import me.ryanhamshire.GriefPrevention.Claim;
import me.ryanhamshire.GriefPrevention.ClaimPermission;
import me.ryanhamshire.GriefPrevention.CreateClaimResult;
import me.ryanhamshire.GriefPrevention.DataStore;
import me.ryanhamshire.GriefPrevention.GriefPrevention;
import me.ryanhamshire.GriefPrevention.PlayerData;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.ItemStack;
import org.geysermc.cumulus.form.CustomForm;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class BedrockClaimsCommand implements CommandExecutor, Listener {
    private static final Set<String> INTERCEPTED_CMDS = Set.of(
            "claim", "claims", "cl", "claimhelp", "openclaims"
    );
    private static final Set<String> TRUST_CMDS = Set.of(
            "trust", "accesstrust", "containertrust"
    );
    private static final long SHOVEL_COOLDOWN_MS = 3600L * 1000L;

    private final CrossplayCorePlugin plugin;
    private final JWaypointsBridge jwp;
    private final Map<UUID, Long> shovelCooldownUntil = new ConcurrentHashMap<>();

    public BedrockClaimsCommand(CrossplayCorePlugin plugin, JWaypointsBridge jwp) {
        this.plugin = plugin;
        this.jwp = jwp;
    }

    private boolean isBedrockPlayer(Player player) {
        return plugin.getServer().getPluginManager().isPluginEnabled("floodgate")
                && FloodgateApi.getInstance().isFloodgatePlayer(player.getUniqueId());
    }

    private boolean isGpReady() {
        return plugin.getServer().getPluginManager().isPluginEnabled("GriefPrevention")
                && GriefPrevention.instance != null
                && GriefPrevention.instance.dataStore != null;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!isBedrockPlayer(player) || !isGpReady()) {
            return;
        }
        String[] parts = event.getMessage().trim().split("\\s+");
        if (parts.length != 1) {
            return;
        }
        String root = BedrockTextUtil.normalizeCommandRoot(parts[0]);
        if (INTERCEPTED_CMDS.contains(root)) {
            event.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    openClaimsHub(player);
                }
            });
        } else if (root.equals("buyclaimblocks")) {
            event.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    openBuyBlocksForm(player);
                }
            });
        } else if (TRUST_CMDS.contains(root) || root.equals("untrust")) {
            boolean isUntrust = root.equals("untrust");
            event.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline() || !isGpReady()) {
                    return;
                }
                DataStore ds = GriefPrevention.instance.dataStore;
                Claim standing = ds.getClaimAt(player.getLocation(), false, null);
                if (standing != null && player.getUniqueId().equals(standing.getOwnerID())) {
                    List<Claim> mine = new ArrayList<>(ds.getPlayerData(player.getUniqueId()).getClaims());
                    int idx = Math.max(1, mine.indexOf(standing) + 1);
                    if (isUntrust) {
                        openUntrustMenu(player, standing, idx);
                    } else {
                        openTrustForm(player, standing, idx);
                    }
                } else {
                    openClaimsHub(player);
                }
            });
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }
        if (!isBedrockPlayer(player) || !isGpReady()) {
            Bukkit.dispatchCommand(player, "claimhelp");
            return true;
        }
        openClaimsHub(player);
        return true;
    }

    private void openClaimsHub(Player player) {
        if (!isGpReady()) {
            return;
        }
        DataStore ds = GriefPrevention.instance.dataStore;
        PlayerData pd = ds.getPlayerData(player.getUniqueId());
        int remaining = pd.getRemainingClaimBlocks();
        List<Claim> myClaims = new ArrayList<>(pd.getClaims());
        Claim standing = ds.getClaimAt(player.getLocation(), false, null);

        String standingText;
        if (standing == null) {
            standingText = "Unclaimed Land";
        } else {
            String owner = standing.isAdminClaim() ? "Admin" : safeName(standing.getOwnerName());
            standingText = owner + "'s Claim (" + standing.getWidth() + "x" + standing.getHeight() + ")";
        }

        String content = "\u00A7fAvailable Blocks: \u00A76" + remaining
                + "\n\u00A7fYour Claims: \u00A7f" + myClaims.size()
                + "\n\u00A7eStanding In: \u00A7f" + standingText;

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A73\u00A7lCrossplay SMP \u00A7r\u00A78| \u00A76\u00A7lClaims")
                .content(content)
                .button("\u00A72\u00A7lAuto Claim Here\n\u00A7r\u00A78Claim around your spot",
                        FormImage.Type.PATH, "textures/items/gold_shovel")
                .button("\u00A76\u00A7lGet Golden Shovel\n\u00A7r\u00A78Free claim tool",
                        FormImage.Type.PATH, "textures/items/gold_shovel")
                .button("\u00A76\u00A7lMy Claims (" + myClaims.size() + ")\n\u00A7r\u00A78Manage & trust friends",
                        FormImage.Type.PATH, "textures/blocks/chest_front")
                .button("\u00A71\u00A7lBuy Claim Blocks\n\u00A7r\u00A78$5 per extra block",
                        FormImage.Type.PATH, "textures/items/emerald")
                .button("\u00A70\u00A7lClaim Guide\n\u00A7r\u00A78How claiming works",
                        FormImage.Type.PATH, "textures/items/book_normal")
                .button("\u00A71\u00A7l< Back to Travel",
                        FormImage.Type.PATH, "textures/items/arrow")
                .validResultHandler(resp -> {
                    int idx = resp.clickedButtonId();
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline()) {
                            return;
                        }
                        switch (idx) {
                            case 0 -> openAutoClaimMenu(player);
                            case 1 -> giveClaimShovel(player);
                            case 2 -> openMyClaimsList(player);
                            case 3 -> openBuyBlocksForm(player);
                            case 4 -> Bukkit.dispatchCommand(player, "bguide claims travel");
                            case 5 -> player.chat("/travel");
                            default -> {}
                        }
                    });
                });

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void giveClaimShovel(Player player) {
        long now = System.currentTimeMillis();
        long until = shovelCooldownUntil.getOrDefault(player.getUniqueId(), 0L);
        if (until > now) {
            long secs = (until - now + 999L) / 1000L;
            long mins = secs / 60L;
            long remSecs = secs % 60L;
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cWait " + mins + "m " + remSecs + "s before getting another free shovel.");
        } else if (player.getInventory().firstEmpty() == -1) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cYour inventory is full!");
        } else {
            player.getInventory().addItem(new ItemStack(Material.GOLDEN_SHOVEL, 1));
            shovelCooldownUntil.put(player.getUniqueId(), now + SHOVEL_COOLDOWN_MS);
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
            player.sendMessage("\u00A7aYou received a Golden Shovel! Tap 2 opposite corners to claim.");
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                openClaimsHub(player);
            }
        }, 2L);
    }

    private void openAutoClaimMenu(Player player) {
        DataStore ds = GriefPrevention.instance.dataStore;
        int remaining = ds.getPlayerData(player.getUniqueId()).getRemainingClaimBlocks();

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A72\u00A7lAuto Claim Here")
                .content("\u00A7fAvailable Blocks: \u00A76" + remaining
                        + "\n\u00A7fPick a size centered on you:")
                .button("\u00A72\u00A7lSmall Claim (10x10)\n\u00A7r\u00A78100 blocks",
                        FormImage.Type.PATH, "textures/items/gold_shovel")
                .button("\u00A76\u00A7lMedium Claim (20x20)\n\u00A7r\u00A78400 blocks",
                        FormImage.Type.PATH, "textures/items/gold_shovel")
                .button("\u00A76\u00A7lLarge Claim (30x30)\n\u00A7r\u00A78900 blocks",
                        FormImage.Type.PATH, "textures/items/gold_shovel")
                .button("\u00A71\u00A7lCustom Size\n\u00A7r\u00A78Enter side length",
                        FormImage.Type.PATH, "textures/items/paper")
                .button("\u00A71\u00A7l< Back to Claims",
                        FormImage.Type.PATH, "textures/items/arrow")
                .validResultHandler(resp -> {
                    int idx = resp.clickedButtonId();
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline()) {
                            return;
                        }
                        switch (idx) {
                            case 0 -> executeAutoClaim(player, 10);
                            case 1 -> executeAutoClaim(player, 20);
                            case 2 -> executeAutoClaim(player, 30);
                            case 3 -> openCustomAutoClaimForm(player);
                            case 4 -> openClaimsHub(player);
                            default -> {}
                        }
                    });
                });

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openCustomAutoClaimForm(Player player) {
        CustomForm.Builder form = CustomForm.builder()
                .title("\u00A71\u00A7lCustom Claim Size")
                .input("Side Length (min 10)", "e.g. 15")
                .validResultHandler(resp -> {
                    String raw = resp.asInput(0);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline()) {
                            return;
                        }
                        try {
                            int side = Integer.parseInt(raw == null ? "" : raw.trim());
                            executeAutoClaim(player, side);
                        } catch (NumberFormatException ex) {
                            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                            player.sendMessage("\u00A7cPlease enter a valid whole number (at least 10).");
                            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                                if (player.isOnline()) {
                                    openAutoClaimMenu(player);
                                }
                            }, 2L);
                        }
                    });
                });

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void executeAutoClaim(Player player, int side) {
        if (!isGpReady()) {
            return;
        }
        DataStore ds = GriefPrevention.instance.dataStore;
        int remaining = ds.getPlayerData(player.getUniqueId()).getRemainingClaimBlocks();
        if (side < 10) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cMinimum claim side length is 10 blocks.");
        } else {
            long needed = (long) side * (long) side;
            if (needed > remaining) {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                player.sendMessage("\u00A7cNot enough claim blocks! Need \u00A7f" + needed
                        + "\u00A7c, have \u00A76" + remaining + "\u00A7c.");
            } else {
                Location loc = player.getLocation();
                World world = loc.getWorld();
                int half = side / 2;
                int x1 = loc.getBlockX() - half;
                int x2 = x1 + side - 1;
                int z1 = loc.getBlockZ() - half;
                int z2 = z1 + side - 1;
                CreateClaimResult res = ds.createClaim(
                        world,
                        x1, x2,
                        world.getMinHeight(), world.getMaxHeight() - 1,
                        z1, z2,
                        player.getUniqueId(),
                        null, null,
                        player
                );
                if (res != null && res.succeeded && res.claim != null) {
                    player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
                    player.sendMessage("\u00A7aCreated a " + side + "x" + side + " claim (" + needed + " blocks)!");
                } else {
                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                    player.sendMessage("\u00A7cCould not create claim here (overlaps another claim or world disabled).");
                }
            }
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                openClaimsHub(player);
            }
        }, 2L);
    }

    private void openMyClaimsList(Player player) {
        DataStore ds = GriefPrevention.instance.dataStore;
        List<Claim> myClaims = new ArrayList<>(ds.getPlayerData(player.getUniqueId()).getClaims());

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A76\u00A7lMy Claims (" + myClaims.size() + ")")
                .content(myClaims.isEmpty()
                        ? "\u00A78You have no claims yet.\n\u00A78Go back and tap Auto Claim Here!"
                        : "\u00A7fTap a claim to manage it.");

        List<Runnable> actions = new ArrayList<>();
        for (int i = 0; i < myClaims.size(); i++) {
            Claim claim = myClaims.get(i);
            int index = i + 1;
            Location less = claim.getLesserBoundaryCorner();
            Location great = claim.getGreaterBoundaryCorner();
            int cx = (less.getBlockX() + great.getBlockX()) / 2;
            int cz = (less.getBlockZ() + great.getBlockZ()) / 2;
            String worldName = formatWorld(less.getWorld());
            String label = "\u00A70\u00A7lClaim #" + index + " (" + claim.getWidth() + "x" + claim.getHeight() + ")"
                    + "\n\u00A7r\u00A78" + worldName + " (" + cx + ", " + cz + ")";
            form.button(label, FormImage.Type.PATH, "textures/blocks/chest_front");
            actions.add(() -> openClaimDetail(player, claim, index));
        }

        form.button("\u00A71\u00A7l< Back to Claims", FormImage.Type.PATH, "textures/items/arrow");
        actions.add(() -> openClaimsHub(player));

        form.validResultHandler(resp -> {
            int idx = resp.clickedButtonId();
            if (idx >= 0 && idx < actions.size()) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        actions.get(idx).run();
                    }
                });
            }
        });

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openClaimDetail(Player player, Claim claim, int index) {
        Location less = claim.getLesserBoundaryCorner();
        Location great = claim.getGreaterBoundaryCorner();
        World world = less.getWorld();
        int cx = (less.getBlockX() + great.getBlockX()) / 2;
        int cz = (less.getBlockZ() + great.getBlockZ()) / 2;
        int cy = player.getWorld().equals(world) ? player.getLocation().getBlockY() : 64;
        Location centerLoc = new Location(world, cx + 0.5, cy, cz + 0.5);

        ArrayList<String> builders = new ArrayList<>();
        ArrayList<String> containers = new ArrayList<>();
        ArrayList<String> accessors = new ArrayList<>();
        ArrayList<String> managers = new ArrayList<>();
        claim.getPermissions(builders, containers, accessors, managers);

        List<String> trustedNames = new ArrayList<>();
        for (String id : builders) trustedNames.add(resolveTrustName(id) + " (Build)");
        for (String id : containers) trustedNames.add(resolveTrustName(id) + " (Container)");
        for (String id : accessors) trustedNames.add(resolveTrustName(id) + " (Access)");
        for (String id : managers) trustedNames.add(resolveTrustName(id) + " (Manager)");

        String trustedLine = trustedNames.isEmpty() ? "None" : String.join(", ", trustedNames);
        String content = "\u00A7fWorld: \u00A7f" + formatWorld(world)
                + "\n\u00A7eCenter: \u00A7f" + cx + ", " + cz
                + "\n\u00A7eSize: \u00A7f" + claim.getWidth() + "x" + claim.getHeight()
                + " (" + claim.getArea() + " blocks)"
                + "\n\u00A7eTrusted: \u00A7f" + trustedLine;

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A76\u00A7lClaim #" + index)
                .content(content)
                .button("\u00A72\u00A7lStart 3D GPS Arrow\n\u00A7r\u00A78Guide me to this claim",
                        FormImage.Type.PATH, "textures/items/compass_item")
                .button("\u00A71\u00A7lTrust a Player\n\u00A7r\u00A78Give friend access",
                        FormImage.Type.PATH, "textures/items/emerald")
                .button("\u00A76\u00A7lUntrust a Player\n\u00A7r\u00A78Remove friend access",
                        FormImage.Type.PATH, "textures/items/paper")
                .button("\u00A74\u00A7lAbandon Claim\n\u00A7r\u00A78Delete & refund blocks",
                        FormImage.Type.PATH, "textures/blocks/barrier")
                .button("\u00A71\u00A7l< Back to My Claims",
                        FormImage.Type.PATH, "textures/items/arrow")
                .validResultHandler(resp -> {
                    int idx = resp.clickedButtonId();
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline()) {
                            return;
                        }
                        switch (idx) {
                            case 0 -> {
                                if (jwp != null && world != null && player.getWorld().equals(world)) {
                                    jwp.activateWaypoint(player, "Claim #" + index, centerLoc);
                                    player.sendMessage("\u00A7a3D GPS arrow pointing to Claim #" + index + ".");
                                } else {
                                    player.sendMessage("\u00A7eThat claim is in " + formatWorld(world) + " at (" + cx + ", " + cz + ").");
                                }
                            }
                            case 1 -> openTrustForm(player, claim, index);
                            case 2 -> openUntrustMenu(player, claim, index);
                            case 3 -> openConfirmAbandon(player, claim, index);
                            case 4 -> openMyClaimsList(player);
                            default -> {}
                        }
                    });
                });

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openTrustForm(Player player, Claim claim, int index) {
        CustomForm.Builder form = CustomForm.builder()
                .title("\u00A71\u00A7lTrust a Player")
                .input("Player Name", "Exact username")
                .dropdown("Access Level", List.of("Build Trust", "Container Trust", "Access Trust"), 0)
                .validResultHandler(resp -> {
                    String rawName = resp.asInput(0);
                    int levelIdx = resp.asDropdown(1);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline() || !isGpReady()) {
                            return;
                        }
                        String name = rawName == null ? "" : rawName.trim();
                        if (name.isEmpty()) {
                            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                            player.sendMessage("\u00A7cPlease enter a player name.");
                        } else {
                            OfflinePlayer target = Bukkit.getPlayerExact(name);
                            if (target == null) {
                                target = Bukkit.getOfflinePlayer(name);
                            }
                            if (!target.isOnline() && !target.hasPlayedBefore()) {
                                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                                player.sendMessage("\u00A7cPlayer '\u00A7f" + name + "\u00A7c' has never joined this server.");
                            } else {
                                ClaimPermission perm = switch (levelIdx) {
                                    case 1 -> ClaimPermission.Inventory;
                                    case 2 -> ClaimPermission.Access;
                                    default -> ClaimPermission.Build;
                                };
                                String permLabel = switch (levelIdx) {
                                    case 1 -> "Container Trust";
                                    case 2 -> "Access Trust";
                                    default -> "Build Trust";
                                };
                                claim.setPermission(target.getUniqueId().toString(), perm);
                                GriefPrevention.instance.dataStore.saveClaim(claim);
                                player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
                                String display = target.getName() != null ? target.getName() : name;
                                player.sendMessage("\u00A7aGranted " + permLabel + " to \u00A7f" + display + "\u00A7a on Claim #" + index + ".");
                            }
                        }
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            if (player.isOnline()) {
                                openClaimDetail(player, claim, index);
                            }
                        }, 2L);
                    });
                });

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openUntrustMenu(Player player, Claim claim, int index) {
        ArrayList<String> builders = new ArrayList<>();
        ArrayList<String> containers = new ArrayList<>();
        ArrayList<String> accessors = new ArrayList<>();
        ArrayList<String> managers = new ArrayList<>();
        claim.getPermissions(builders, containers, accessors, managers);

        Map<String, String> entries = new LinkedHashMap<>();
        for (String id : builders) entries.put(id, resolveTrustName(id) + " (Build)");
        for (String id : containers) entries.put(id, resolveTrustName(id) + " (Container)");
        for (String id : accessors) entries.put(id, resolveTrustName(id) + " (Access)");
        for (String id : managers) entries.put(id, resolveTrustName(id) + " (Manager)");

        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A76\u00A7lUntrust a Player")
                .content(entries.isEmpty()
                        ? "\u00A7fNo players are trusted on Claim #" + index + "."
                        : "\u00A7fTap a player to remove access:");

        List<Runnable> actions = new ArrayList<>();
        for (Map.Entry<String, String> entry : entries.entrySet()) {
            String rawId = entry.getKey();
            String label = entry.getValue();
            form.button("\u00A74\u00A7l" + label + "\n\u00A7r\u00A78Tap to remove",
                    FormImage.Type.PATH, "textures/blocks/barrier");
            actions.add(() -> {
                claim.dropPermission(rawId);
                GriefPrevention.instance.dataStore.saveClaim(claim);
                player.sendMessage("\u00A7eRemoved access for \u00A7f" + label + "\u00A7e.");
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()) {
                        openClaimDetail(player, claim, index);
                    }
                }, 2L);
            });
        }

        form.button("\u00A71\u00A7l< Back to Claim #" + index, FormImage.Type.PATH, "textures/items/arrow");
        actions.add(() -> openClaimDetail(player, claim, index));

        form.validResultHandler(resp -> {
            int idx = resp.clickedButtonId();
            if (idx >= 0 && idx < actions.size()) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        actions.get(idx).run();
                    }
                });
            }
        });

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openConfirmAbandon(Player player, Claim claim, int index) {
        SimpleForm.Builder form = SimpleForm.builder()
                .title("\u00A7c\u00A7lAbandon Claim #" + index)
                .content("\u00A7fDelete Claim #" + index + " (" + claim.getWidth() + "x" + claim.getHeight()
                        + ")?\n\u00A7aYour " + claim.getArea() + " claim blocks will be refunded.")
                .button("\u00A74\u00A7lYes, Abandon Claim", FormImage.Type.PATH, "textures/blocks/barrier")
                .button("\u00A76\u00A7l< Cancel", FormImage.Type.PATH, "textures/items/arrow")
                .validResultHandler(resp -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline() || !isGpReady()) {
                        return;
                    }
                    if (resp.clickedButtonId() == 0) {
                        GriefPrevention.instance.dataStore.deleteClaim(claim, true);
                        player.sendMessage("\u00A7eAbandoned Claim #" + index + ". Claim blocks refunded.");
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            if (player.isOnline()) {
                                openClaimsHub(player);
                            }
                        }, 2L);
                    } else {
                        openClaimDetail(player, claim, index);
                    }
                }));

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private void openBuyBlocksForm(Player player) {
        CustomForm.Builder form = CustomForm.builder()
                .title("\u00A71\u00A7lBuy Claim Blocks")
                .input("Amount of Blocks ($5 each)", "e.g. 100")
                .validResultHandler(resp -> {
                    String raw = resp.asInput(0);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline()) {
                            return;
                        }
                        try {
                            int amt = Integer.parseInt(raw == null ? "" : raw.trim());
                            if (amt <= 0) {
                                player.sendMessage("\u00A7cEnter a positive number of blocks.");
                            } else {
                                Bukkit.dispatchCommand(player, "buyclaimblocks " + amt);
                            }
                        } catch (NumberFormatException ex) {
                            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                            player.sendMessage("\u00A7cPlease enter a valid whole number.");
                        }
                    });
                });

        FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
    }

    private static String resolveTrustName(String id) {
        if (id == null || id.isEmpty()) {
            return "Unknown";
        }
        if (id.equalsIgnoreCase("public") || id.equalsIgnoreCase("all")) {
            return "Public";
        }
        try {
            UUID uuid = UUID.fromString(id);
            OfflinePlayer op = Bukkit.getOfflinePlayer(uuid);
            if (op.getName() != null && !op.getName().isBlank()) {
                return op.getName();
            }
        } catch (IllegalArgumentException ignored) {
            return id;
        }
        return id.substring(0, Math.min(8, id.length()));
    }

    private static String safeName(String name) {
        return (name == null || name.isBlank()) ? "Unknown" : name;
    }

    private static String formatWorld(World world) {
        if (world == null) {
            return "Unknown";
        }
        return switch (world.getEnvironment()) {
            case NORMAL -> "Overworld";
            case NETHER -> "Nether";
            case THE_END -> "The End";
            default -> world.getName();
        };
    }
}
