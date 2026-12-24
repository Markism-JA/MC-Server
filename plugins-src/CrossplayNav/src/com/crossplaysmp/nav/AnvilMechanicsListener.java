package com.crossplaysmp.nav;

import com.badbones69.crazyenchantments.paper.CrazyEnchantments;
import com.badbones69.crazyenchantments.paper.api.objects.CEnchantment;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.inventory.AnvilInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.view.AnvilView;

import java.util.HashMap;
import java.util.Map;

/**
 * Anvil quality-of-life rules:
 * - Pure repairs (material or same-item durability merge) and pure renames cost 0 XP.
 * - Combining enchantments keeps normal XP cost (respecting AuraSkills Wisdom discount),
 *   but caps at 39 levels so neither Java nor Bedrock shows "Too Expensive!".
 */
public final class AnvilMechanicsListener implements Listener {
    private static final int MAX_ANVIL_LEVEL_COST = 39;
    private final CrossplayNavPlugin plugin;

    public AnvilMechanicsListener(CrossplayNavPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepareAnvil(PrepareAnvilEvent event) {
        ItemStack result = event.getResult();
        if (result == null || result.getType().isAir()) {
            return;
        }

        AnvilInventory inv = event.getInventory();
        ItemStack first = inv.getItem(0);
        if (first == null || first.getType().isAir()) {
            return;
        }

        AnvilView view = event.getView();
        // VIP++ colored item renaming using & codes
        if (view.getPlayer() instanceof Player player && player.hasPermission("crossplaynav.anvil.color")) {
            String rename = view.getRenameText();
            if (rename != null && !rename.isEmpty() && rename.indexOf('&') >= 0) {
                ItemMeta meta = result.getItemMeta();
                if (meta != null) {
                    meta.displayName(LegacyComponentSerializer.legacyAmpersand()
                            .deserialize(rename)
                            .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE));
                    result.setItemMeta(meta);
                    event.setResult(result);
                }
            }
        }
        // Prevent server-side "Too Expensive!" cutoff on high-cost combinations.
        view.setMaximumRepairCost(Integer.MAX_VALUE);

        boolean enchantsChanged = hasNewOrUpgradedEnchant(first, result);
        if (!enchantsChanged) {
            // Pure repair, pure rename, or repair + rename -> completely free!
            view.setRepairCost(0);
            view.setBypassCost(true);
        } else {
            view.setBypassCost(false);
            if (view.getRepairCost() > MAX_ANVIL_LEVEL_COST) {
                view.setRepairCost(MAX_ANVIL_LEVEL_COST);
            }
        }
    }

    private boolean hasNewOrUpgradedEnchant(ItemStack first, ItemStack result) {
        Map<Enchantment, Integer> before = collectVanillaEnchants(first);
        Map<Enchantment, Integer> after = collectVanillaEnchants(result);

        for (Map.Entry<Enchantment, Integer> entry : after.entrySet()) {
            int oldLvl = before.getOrDefault(entry.getKey(), 0);
            if (entry.getValue() > oldLvl) {
                return true;
            }
        }

        if (Bukkit.getPluginManager().isPluginEnabled("CrazyEnchantments")) {
            try {
                var bookSettings = CrazyEnchantments.getPlugin().getPlatform().getBookSettings();
                Map<CEnchantment, Integer> ceBefore = bookSettings.getEnchantments(first);
                Map<CEnchantment, Integer> ceAfter = bookSettings.getEnchantments(result);
                if (ceAfter != null) {
                    for (Map.Entry<CEnchantment, Integer> entry : ceAfter.entrySet()) {
                        int oldLvl = (ceBefore != null) ? ceBefore.getOrDefault(entry.getKey(), 0) : 0;
                        if (entry.getValue() > oldLvl) {
                            return true;
                        }
                    }
                }
            } catch (Throwable ignored) {
                // Keep vanilla check working even if CE API changes.
            }
        }

        return false;
    }

    private Map<Enchantment, Integer> collectVanillaEnchants(ItemStack item) {
        Map<Enchantment, Integer> map = new HashMap<>(item.getEnchantments());
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof EnchantmentStorageMeta storageMeta) {
            for (Map.Entry<Enchantment, Integer> e : storageMeta.getStoredEnchants().entrySet()) {
                map.merge(e.getKey(), e.getValue(), Math::max);
            }
        }
        return map;
    }
}
