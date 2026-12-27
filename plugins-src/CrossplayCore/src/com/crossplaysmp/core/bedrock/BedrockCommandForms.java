package com.crossplaysmp.core.bedrock;

import com.crossplaysmp.core.CrossplayCoreConfig;
import com.crossplaysmp.core.CrossplayCorePlugin;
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
 *  2) No-arg native Bedrock Cumulus forms for CLI commands that do not have a
 *     dedicated menu form in com.crossplaysmp.core.bedrock.menu.
 */
public final class BedrockCommandForms implements Listener {
    private static final Pattern SAFE_NAME = Pattern.compile("[a-zA-Z0-9_-]{1,32}");

    private final CrossplayCorePlugin plugin;
    private final String mapHost;
    private final String mapUrl;
    private final boolean floodgatePresent;

    public BedrockCommandForms(CrossplayCorePlugin plugin, CrossplayCoreConfig config) {
        this.plugin = plugin;
        this.mapHost = config.getMapHost();
        this.mapUrl = config.getMapUrl();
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
        if (!isBedrock || argCount != 0) {
            return;
        }

        switch (cmd) {
            case "tpa", "trade" -> {
                event.setCancelled(true);
                openPlayerSelectForm(player, cmd);
            }
            case "pay" -> {
                event.setCancelled(true);
                openPayForm(player);
            }
            case "msg", "message" -> {
                event.setCancelled(true);
                openMsgForm(player);
            }
            case "r", "reply" -> {
                event.setCancelled(true);
                openReplyForm(player);
            }
            case "qs", "chestshop" -> {
                event.setCancelled(true);
                openQuickShopForm(player);
            }
            case "sellclaimblocks" -> {
                event.setCancelled(true);
                openSellClaimBlocksForm(player);
            }
            case "linkaccount" -> {
                event.setCancelled(true);
                openLinkAccountForm(player);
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
                    "<aqua><bold>2D Map</bold></aqua> <dark_gray>></dark_gray> <white>" + mapHost + "</white>"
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
                    "<dark_gray>(<white>/map link</white> <gray>for your exact spot</gray> • <white>/map hide</white> / <white>/map show</white>)</dark_gray>"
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
                .title("Message Player (/message)")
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
                .title("Quick Reply (/reply)")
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

    private void openSellClaimBlocksForm(Player player) {
        CustomForm form = CustomForm.builder()
                .title("Sell Claim Blocks")
                .input("Amount of Claim Blocks", "e.g. 500")
                .validResultHandler(response -> {
                    String raw = response.asInput().trim();
                    try {
                        int amt = Integer.parseInt(raw);
                        if (amt <= 0) {
                            throw new NumberFormatException();
                        }
                        runCommandSync(player, "sellclaimblocks " + amt);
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
                .title("Chest Shops (/chestshop)")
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
