package com.crossplaysmp.core.bedrock;

import com.crossplaysmp.core.CrossplayCoreConfig;
import com.crossplaysmp.core.CrossplayCorePlugin;
import com.crossplaysmp.core.pins.PublicPinStore;
import com.earth2me.essentials.Essentials;
import com.earth2me.essentials.User;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.ItemStack;
import org.geysermc.cumulus.form.CustomForm;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Provides:
 *  1) Floodgate-aware bare /map output (works properly for linked Bedrock accounts
 *     whose usernames do not start with a dot prefix).
 *  2) No-arg native Bedrock Cumulus forms for multi-arg commands so mobile players
 *     don't have to thumb-type player names, amounts, coordinates, or home/pin names.
 */
public final class BedrockCommandForms implements Listener {
    private static final Pattern SAFE_NAME = Pattern.compile("[a-zA-Z0-9_-]{1,32}");

    private final CrossplayCorePlugin plugin;
    private final String mapHost;
    private final String mapUrl;
    private final PublicPinStore pinStore;
    private final Essentials essentials;
    private final BedrockCommandEnhancer enhancer;
    private final boolean floodgatePresent;

    public BedrockCommandForms(
            CrossplayCorePlugin plugin,
            CrossplayCoreConfig config,
            PublicPinStore pinStore,
            Essentials essentials,
            BedrockCommandEnhancer enhancer
    ) {
        this.plugin = plugin;
        this.mapHost = config.getMapHost();
        this.mapUrl = config.getMapUrl();
        this.pinStore = pinStore;
        this.essentials = essentials;
        this.enhancer = enhancer;
        this.floodgatePresent = plugin.getServer().getPluginManager().isPluginEnabled("floodgate");
    }

    public boolean isActive() {
        return floodgatePresent;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        String raw = event.getMessage().trim();
        if (!raw.startsWith("/")) {
            return;
        }
        String withoutSlash = raw.substring(1).trim();
        if (withoutSlash.isEmpty()) {
            return;
        }
        String[] parts = withoutSlash.split("\\s+");
        String cmd = parts[0].toLowerCase(Locale.ROOT);
        int colon = cmd.indexOf(':');
        if (colon >= 0) {
            cmd = cmd.substring(colon + 1);
        }
        int argCount = parts.length - 1;
        Player player = event.getPlayer();
        boolean isBedrock = isFloodgatePlayer(player.getUniqueId());

        // Unified /map (0 args) for ALL players — fixes linked Bedrock accounts.
        if (cmd.equals("map") && argCount == 0) {
            event.setCancelled(true);
            sendMapShortcut(player, isBedrock);
            return;
        }

        // Everything below is Bedrock-only.
        if (!isBedrock) {
            return;
        }

        // /ah sell (no price) -> price + optional quantity form for held item
        if (cmd.equals("ah") && argCount == 1 && parts[1].equalsIgnoreCase("sell")) {
            event.setCancelled(true);
            openAhSellForm(player);
            return;
        }

        // /pin remove|delete|del (no pin name) -> removable pin picker form
        if (cmd.equals("pin") && argCount == 1) {
            String sub = parts[1].toLowerCase(Locale.ROOT);
            if (sub.equals("remove") || sub.equals("delete") || sub.equals("del")) {
                event.setCancelled(true);
                openUnpinForm(player);
                return;
            }
            if (sub.equals("set") || sub.equals("add") || sub.equals("create")) {
                event.setCancelled(true);
                openCreatePinForm(player);
                return;
            }
        }

        // /wp set (no name) -> waypoint name input form
        if (cmd.equals("wp") && argCount == 1 && parts[1].equalsIgnoreCase("set")) {
            event.setCancelled(true);
            openWpSetForm(player);
            return;
        }

        if (argCount != 0) {
            return;
        }

        switch (cmd) {
            case "tpa", "trade", "trust", "untrust", "accesstrust", "containertrust" -> {
                event.setCancelled(true);
                openPlayerSelectForm(player, cmd);
            }
            case "pay" -> {
                event.setCancelled(true);
                openPayForm(player);
            }
            case "msg" -> {
                event.setCancelled(true);
                openMsgForm(player);
            }
            case "r" -> {
                event.setCancelled(true);
                openReplyForm(player);
            }
            case "sethome" -> {
                event.setCancelled(true);
                openSetHomeForm(player);
            }
            case "delhome" -> {
                event.setCancelled(true);
                openDelHomeForm(player);
            }
            case "nav" -> {
                event.setCancelled(true);
                openNavForm(player);
            }
            case "pin" -> {
                event.setCancelled(true);
                openPinForm(player);
            }
            case "unpin" -> {
                event.setCancelled(true);
                openUnpinForm(player);
            }
            case "qs" -> {
                event.setCancelled(true);
                openQuickShopForm(player);
            }
            case "buyclaimblocks", "sellclaimblocks" -> {
                event.setCancelled(true);
                openClaimBlocksForm(player, cmd);
            }
            case "linkaccount" -> {
                event.setCancelled(true);
                openLinkAccountForm(player);
            }
            case "guide" -> {
                event.setCancelled(true);
                openGuideForm(player);
            }
            case "recipe" -> {
                event.setCancelled(true);
                openRecipeForm(player);
            }
            default -> {
            }
        }
    }

    private void sendMapShortcut(Player player, boolean isBedrock) {
        if (isBedrock) {
            player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                    "<aqua><bold>2D Map</bold></aqua> <dark_gray>»</dark_gray> <white>" + mapHost + "</white>"
            ));
            player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                    "<gray>Type in your browser & bookmark it!</gray> <dark_gray>(<white>/map hide</white> / <white>/map show</white>)</dark_gray>"
            ));
        } else {
            Component msg = CrossplayCorePlugin.MM.deserialize(
                    "<aqua><bold>2D Map » </bold></aqua>"
                            + "<click:open_url:'" + mapUrl + "'><white><underlined>" + mapHost + "</underlined></white></click>"
                            + "  <click:copy_to_clipboard:'" + mapUrl + "'><green>[Copy]</green></click>"
            );
            player.sendMessage(msg);
            player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                    "<dark_gray>(<white>/map link</white> <gray>for your exact spot</gray> | <white>/map hide</white> / <white>/map show</white>)</dark_gray>"
            ));
        }
    }

    private void openPlayerSelectForm(Player player, String cmd) {
        List<String> targets = getVisibleOtherPlayers(player);
        if (targets.isEmpty()) {
            player.sendMessage(CrossplayCorePlugin.MM.deserialize("<gray>No other players are online right now.</gray>"));
            return;
        }
        CustomForm form = CustomForm.builder()
                .title("/" + cmd)
                .dropdown("Select Player", targets)
                .validResultHandler(response -> {
                    int idx = response.asDropdown();
                    if (idx < 0 || idx >= targets.size()) {
                        return;
                    }
                    runCommandSync(player, cmd + " " + targets.get(idx));
                })
                .build();
        sendForm(player, form);
    }

    private void openPayForm(Player player) {
        List<String> targets = getVisibleOtherPlayers(player);
        if (targets.isEmpty()) {
            player.sendMessage(CrossplayCorePlugin.MM.deserialize("<gray>No other players are online right now.</gray>"));
            return;
        }
        CustomForm form = CustomForm.builder()
                .title("Pay Player (/pay)")
                .dropdown("Recipient", targets)
                .input("Amount ($)", "e.g. 500")
                .validResultHandler(response -> {
                    int idx = response.asDropdown();
                    String amountRaw = response.asInput().trim();
                    if (idx < 0 || idx >= targets.size()) {
                        return;
                    }
                    if (parsePositiveDouble(amountRaw) <= 0) {
                        sendMessageSync(player, "<red>Please enter a valid positive amount.</red>");
                        return;
                    }
                    runCommandSync(player, "pay " + targets.get(idx) + " " + amountRaw);
                })
                .build();
        sendForm(player, form);
    }

    private void openMsgForm(Player player) {
        List<String> targets = getVisibleOtherPlayers(player);
        if (targets.isEmpty()) {
            player.sendMessage(CrossplayCorePlugin.MM.deserialize("<gray>No other players are online right now.</gray>"));
            return;
        }
        CustomForm form = CustomForm.builder()
                .title("Message Player (/msg)")
                .dropdown("Recipient", targets)
                .input("Message", "Type your message...")
                .validResultHandler(response -> {
                    int idx = response.asDropdown();
                    String message = response.asInput().trim();
                    if (idx < 0 || idx >= targets.size() || message.isEmpty()) {
                        return;
                    }
                    runCommandSync(player, "msg " + targets.get(idx) + " " + message);
                })
                .build();
        sendForm(player, form);
    }

    private void openReplyForm(Player player) {
        CustomForm form = CustomForm.builder()
                .title("Quick Reply (/r)")
                .input("Reply Message", "Type your reply...")
                .validResultHandler(response -> {
                    String message = response.asInput().trim();
                    if (!message.isEmpty()) {
                        runCommandSync(player, "r " + message);
                    }
                })
                .build();
        sendForm(player, form);
    }

    private void openSetHomeForm(Player player) {
        CustomForm form = CustomForm.builder()
                .title("Set Home (/sethome)")
                .input("Home Name", "e.g. base")
                .validResultHandler(response -> {
                    String name = response.asInput().trim();
                    if (!SAFE_NAME.matcher(name).matches()) {
                        sendMessageSync(player, "<red>Use letters, numbers, '-' or '_' only (no spaces).</red>");
                        return;
                    }
                    runCommandSync(player, "sethome " + name);
                })
                .build();
        sendForm(player, form);
    }

    private void openDelHomeForm(Player player) {
        List<String> homes = getPlayerHomes(player);
        if (homes.isEmpty()) {
            player.sendMessage(CrossplayCorePlugin.MM.deserialize("<gray>You don't have any saved homes to delete.</gray>"));
            return;
        }
        SimpleForm.Builder builder = SimpleForm.builder()
                .title("Delete Home")
                .content("Tap a home to permanently delete it:");
        for (String home : homes) {
            builder.button(home);
        }
        builder.validResultHandler(response -> {
            int idx = response.clickedButtonId();
            if (idx >= 0 && idx < homes.size()) {
                runCommandSync(player, "delhome " + homes.get(idx));
            }
        });
        sendForm(player, builder.build());
    }

    private void openNavForm(Player player) {
        List<PublicPinStore.PublicPin> pins = new ArrayList<>(pinStore.getAllPins());
        SimpleForm.Builder builder = SimpleForm.builder()
                .title("3D Navigation (/nav)")
                .content("Choose a destination or stop active navigation:")
                .button("Stop Active Navigation")
                .button("Navigate to Coordinates (X Z)");
        for (PublicPinStore.PublicPin pin : pins) {
            builder.button(pin.name() + "\n" + PublicPinStore.formatWorldName(pin.worldName())
                    + " (" + pin.x() + ", " + pin.z() + ")");
        }
        builder.validResultHandler(response -> {
            int idx = response.clickedButtonId();
            if (idx == 0) {
                runCommandSync(player, "nav off");
            } else if (idx == 1) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        openNavCoordsForm(player);
                    }
                });
            } else {
                int pinIdx = idx - 2;
                if (pinIdx >= 0 && pinIdx < pins.size()) {
                    runCommandSync(player, "nav " + pins.get(pinIdx).name());
                }
            }
        });
        sendForm(player, builder.build());
    }

    private void openNavCoordsForm(Player player) {
        CustomForm form = CustomForm.builder()
                .title("Navigate to Coordinates")
                .input("X Coordinate", "e.g. 120")
                .input("Z Coordinate", "e.g. -350")
                .input("Y Coordinate (optional)", "Leave blank for surface")
                .validResultHandler(response -> {
                    String xRaw = response.asInput().trim();
                    String zRaw = response.asInput().trim();
                    String yRaw = response.asInput().trim();
                    try {
                        int x = Integer.parseInt(xRaw);
                        int z = Integer.parseInt(zRaw);
                        if (yRaw.isEmpty()) {
                            runCommandSync(player, "nav " + x + " " + z);
                        } else {
                            int y = Integer.parseInt(yRaw);
                            runCommandSync(player, "nav " + x + " " + y + " " + z);
                        }
                    } catch (NumberFormatException ex) {
                        sendMessageSync(player, "<red>Please enter valid whole-number coordinates.</red>");
                    }
                })
                .build();
        sendForm(player, form);
    }

    private void openPinForm(Player player) {
        SimpleForm form = SimpleForm.builder()
                .title("Public Map Pins (/pin)")
                .content("Manage public landmarks on the 2D Squaremap:")
                .button("Create Pin Here")
                .button("List All Public Pins")
                .button("Remove a Public Pin")
                .validResultHandler(response -> {
                    int idx = response.clickedButtonId();
                    if (idx == 0) {
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            if (player.isOnline()) {
                                openCreatePinForm(player);
                            }
                        });
                    } else if (idx == 1) {
                        runCommandSync(player, "pin list");
                    } else if (idx == 2) {
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            if (player.isOnline()) {
                                openUnpinForm(player);
                            }
                        });
                    }
                })
                .build();
        sendForm(player, form);
    }

    private void openCreatePinForm(Player player) {
        CustomForm form = CustomForm.builder()
                .title("Create Public Pin")
                .input("Pin Name", "e.g. spawn_farm")
                .validResultHandler(response -> {
                    String name = response.asInput().trim();
                    if (!SAFE_NAME.matcher(name).matches()) {
                        sendMessageSync(player, "<red>Use letters, numbers, '-' or '_' only (no spaces).</red>");
                        return;
                    }
                    runCommandSync(player, "pin " + name);
                })
                .build();
        sendForm(player, form);
    }

    private void openUnpinForm(Player player) {
        boolean isAdmin = player.hasPermission(PublicPinStore.ADMIN_PERM);
        UUID uuid = player.getUniqueId();
        List<PublicPinStore.PublicPin> removable = new ArrayList<>();
        for (PublicPinStore.PublicPin pin : pinStore.getAllPins()) {
            if (isAdmin || uuid.equals(pin.ownerId())) {
                removable.add(pin);
            }
        }
        if (removable.isEmpty()) {
            player.sendMessage(CrossplayCorePlugin.MM.deserialize("<gray>You don't have any public pins to remove.</gray>"));
            return;
        }
        SimpleForm.Builder builder = SimpleForm.builder()
                .title("Remove Public Pin")
                .content("Tap a pin to remove it from the map:");
        for (PublicPinStore.PublicPin pin : removable) {
            builder.button(pin.name() + "\n" + PublicPinStore.formatWorldName(pin.worldName())
                    + " (" + pin.x() + ", " + pin.z() + ")");
        }
        builder.validResultHandler(response -> {
            int idx = response.clickedButtonId();
            if (idx >= 0 && idx < removable.size()) {
                runCommandSync(player, "unpin " + removable.get(idx).name());
            }
        });
        sendForm(player, builder.build());
    }

    private void openAhSellForm(Player player) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand == null || hand.getType() == Material.AIR || hand.getAmount() <= 0) {
            player.sendMessage(CrossplayCorePlugin.MM.deserialize(
                    "<red>Hold the item you want to sell in your main hand first.</red>"
            ));
            return;
        }
        int handAmount = hand.getAmount();
        String itemName = formatMaterialName(hand.getType());

        CustomForm.Builder builder = CustomForm.builder()
                .title("Sell Held Item (/ah sell)")
                .label("Item: " + itemName + " (x" + handAmount + ")")
                .input("Price ($)", "e.g. 1000");
        if (handAmount > 1) {
            builder.slider("Quantity", 1, handAmount, 1, handAmount);
        }
        builder.validResultHandler(response -> {
            response.includeLabels(false);
            String priceRaw = response.asInput().trim();
            if (parsePositiveDouble(priceRaw) <= 0) {
                sendMessageSync(player, "<red>Please enter a valid positive price.</red>");
                return;
            }
            if (handAmount > 1) {
                int qty = Math.max(1, Math.min(handAmount, Math.round(response.asSlider())));
                runCommandSync(player, "ah sell " + priceRaw + " " + qty);
            } else {
                runCommandSync(player, "ah sell " + priceRaw);
            }
        });
        sendForm(player, builder.build());
    }

    private void openWpSetForm(Player player) {
        CustomForm form = CustomForm.builder()
                .title("Create Waypoint (/wp set)")
                .input("Waypoint Name", "e.g. home_cave")
                .validResultHandler(response -> {
                    String name = response.asInput().trim();
                    if (!SAFE_NAME.matcher(name).matches()) {
                        sendMessageSync(player, "<red>Use letters, numbers, '-' or '_' only (no spaces).</red>");
                        return;
                    }
                    runCommandSync(player, "wp set " + name);
                })
                .build();
        sendForm(player, form);
    }

    private void openClaimBlocksForm(Player player, String cmd) {
        boolean buying = cmd.equals("buyclaimblocks");
        CustomForm form = CustomForm.builder()
                .title(buying ? "Buy Claim Blocks" : "Sell Claim Blocks")
                .input("Amount of Claim Blocks", "e.g. 500")
                .validResultHandler(response -> {
                    String raw = response.asInput().trim();
                    try {
                        int amt = Integer.parseInt(raw);
                        if (amt <= 0) {
                            throw new NumberFormatException();
                        }
                        runCommandSync(player, cmd + " " + amt);
                    } catch (NumberFormatException ex) {
                        sendMessageSync(player, "<red>Please enter a positive whole number.</red>");
                    }
                })
                .build();
        sendForm(player, form);
    }

    private void openLinkAccountForm(Player player) {
        CustomForm form = CustomForm.builder()
                .title("Link Java Account")
                .input("Java Username", "e.g. markyy")
                .input("4-Digit Code (from Java /linkaccount)", "Optional")
                .validResultHandler(response -> {
                    String user = response.asInput().trim();
                    String code = response.asInput().trim();
                    if (!SAFE_NAME.matcher(user).matches()) {
                        sendMessageSync(player, "<red>Enter a valid Java username.</red>");
                        return;
                    }
                    if (code.isEmpty()) {
                        runCommandSync(player, "linkaccount " + user);
                    } else if (code.matches("\\d{1,8}")) {
                        runCommandSync(player, "linkaccount " + user + " " + code);
                    } else {
                        sendMessageSync(player, "<red>Verification code must be digits only.</red>");
                    }
                })
                .build();
        sendForm(player, form);
    }

    private void openGuideForm(Player player) {
        List<String> chapters = (enhancer != null) ? enhancer.getGuideChapters() : Collections.emptyList();
        SimpleForm.Builder builder = SimpleForm.builder()
                .title("Crossplay SMP Guide")
                .content("Pick a topic to read in chat:")
                .button("Main Overview");
        for (String ch : chapters) {
            String label = Character.toUpperCase(ch.charAt(0)) + ch.substring(1);
            builder.button(label);
        }
        builder.validResultHandler(response -> {
            int idx = response.clickedButtonId();
            if (idx == 0) {
                runCommandSync(player, "essentials:info");
            } else {
                int chIdx = idx - 1;
                if (chIdx >= 0 && chIdx < chapters.size()) {
                    runCommandSync(player, "guide " + chapters.get(chIdx));
                }
            }
        });
        sendForm(player, builder.build());
    }

    private void openRecipeForm(Player player) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand != null && hand.getType() != Material.AIR && hand.getAmount() > 0) {
            String itemName = formatMaterialName(hand.getType());
            SimpleForm form = SimpleForm.builder()
                    .title("Crafting Recipe (/recipe)")
                    .content("Choose how to look up a crafting recipe:")
                    .button("Held Item: " + itemName)
                    .button("Search by Item Name...")
                    .validResultHandler(response -> {
                        int idx = response.clickedButtonId();
                        if (idx == 0) {
                            runCommandSync(player, "recipe hand");
                        } else if (idx == 1) {
                            Bukkit.getScheduler().runTask(plugin, () -> {
                                if (player.isOnline()) {
                                    openRecipeSearchForm(player);
                                }
                            });
                        }
                    })
                    .build();
            sendForm(player, form);
        } else {
            openRecipeSearchForm(player);
        }
    }

    private void openRecipeSearchForm(Player player) {
        CustomForm form = CustomForm.builder()
                .title("Crafting Recipe (/recipe)")
                .input("Item Name", "e.g. piston, hopper, oak_planks")
                .validResultHandler(response -> {
                    String raw = response.asInput().trim();
                    String normalized = raw.replaceAll("\\s+", "_").toLowerCase(Locale.ROOT);
                    if (!normalized.matches("[a-z0-9_:-]{1,64}")) {
                        sendMessageSync(player, "<red>Enter a valid item name (e.g. piston or diamond_pickaxe).</red>");
                        return;
                    }
                    runCommandSync(player, "recipe " + normalized);
                })
                .build();
        sendForm(player, form);
    }

    private void openQuickShopForm(Player player) {
        SimpleForm form = SimpleForm.builder()
                .title("QuickShop Chest Shops (/qs)")
                .content("Look at a chest shop first for edit actions:")
                .button("Create Shop (look at chest)")
                .button("Change Shop Price")
                .button("Find Item in Shops")
                .button("Switch to Buy Shop")
                .button("Switch to Sell Shop")
                .button("Shop Info")
                .button("Remove Shop")
                .validResultHandler(response -> {
                    switch (response.clickedButtonId()) {
                        case 0 -> openQuickShopPriceForm(player, "Create Chest Shop", "qs create");
                        case 1 -> openQuickShopPriceForm(player, "Change Shop Price", "qs price");
                        case 2 -> openQuickShopFindForm(player);
                        case 3 -> runCommandSync(player, "qs buy");
                        case 4 -> runCommandSync(player, "qs sell");
                        case 5 -> runCommandSync(player, "qs info");
                        case 6 -> runCommandSync(player, "qs remove");
                        default -> {
                        }
                    }
                })
                .build();
        sendForm(player, form);
    }

    private void openQuickShopPriceForm(Player player, String title, String commandPrefix) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            CustomForm form = CustomForm.builder()
                    .title(title)
                    .input("Price ($)", "e.g. 100")
                    .validResultHandler(response -> {
                        String raw = response.asInput().trim();
                        if (parsePositiveDouble(raw) <= 0) {
                            sendMessageSync(player, "<red>Please enter a valid positive price.</red>");
                            return;
                        }
                        runCommandSync(player, commandPrefix + " " + raw);
                    })
                    .build();
            sendForm(player, form);
        });
    }

    private void openQuickShopFindForm(Player player) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            CustomForm form = CustomForm.builder()
                    .title("Find Item in Shops")
                    .input("Item Name", "e.g. diamond")
                    .validResultHandler(response -> {
                        String item = response.asInput().trim();
                        if (!item.isEmpty()) {
                            runCommandSync(player, "qs find " + item);
                        }
                    })
                    .build();
            sendForm(player, form);
        });
    }

    private List<String> getVisibleOtherPlayers(Player viewer) {
        List<String> names = new ArrayList<>();
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (!other.getUniqueId().equals(viewer.getUniqueId()) && viewer.canSee(other)) {
                names.add(other.getName());
            }
        }
        Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    private List<String> getPlayerHomes(Player player) {
        if (essentials == null) {
            return Collections.emptyList();
        }
        try {
            User user = essentials.getUser(player);
            if (user == null) {
                return Collections.emptyList();
            }
            List<String> homes = new ArrayList<>(user.getHomes());
            Collections.sort(homes, String.CASE_INSENSITIVE_ORDER);
            return homes;
        } catch (Throwable ex) {
            plugin.getLogger().warning("Could not read homes for " + player.getName() + ": " + ex.getMessage());
            return Collections.emptyList();
        }
    }

    private void runCommandSync(Player player, String commandLine) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                player.performCommand(commandLine);
            }
        });
    }

    private void sendMessageSync(Player player, String miniMessage) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                player.sendMessage(CrossplayCorePlugin.MM.deserialize(miniMessage));
            }
        });
    }

    private void sendForm(Player player, org.geysermc.cumulus.form.Form form) {
        try {
            FloodgateApi.getInstance().sendForm(player.getUniqueId(), form);
        } catch (Throwable ex) {
            plugin.getLogger().warning("Could not send Bedrock form to " + player.getName() + ": " + ex.getMessage());
        }
    }

    private boolean isFloodgatePlayer(UUID uuid) {
        if (!floodgatePresent || uuid == null) {
            return false;
        }
        try {
            FloodgateApi api = FloodgateApi.getInstance();
            return api != null && api.isFloodgatePlayer(uuid);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static double parsePositiveDouble(String raw) {
        try {
            double val = Double.parseDouble(raw);
            return (Double.isFinite(val) && val > 0.0) ? val : -1.0;
        } catch (NumberFormatException ex) {
            return -1.0;
        }
    }

    private static String formatMaterialName(Material material) {
        String[] words = material.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String w : words) {
            if (w.isEmpty()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return sb.toString();
    }
}
