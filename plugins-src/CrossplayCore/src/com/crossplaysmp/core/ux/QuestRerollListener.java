package com.crossplaysmp.core.ux;

import com.crossplaysmp.core.CrossplayCorePlugin;

import com.lucidaps.odailyquests.commands.interfaces.playerinterface.PlayerQuestsHolder;
import com.lucidaps.odailyquests.enums.QuestPeriod;
import com.lucidaps.odailyquests.quests.player.PlayerQuests;
import com.lucidaps.odailyquests.quests.player.QuestsManager;
import com.lucidaps.odailyquests.quests.types.AbstractQuest;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;

import java.util.Locale;

public final class QuestRerollListener implements Listener {
    private final CrossplayCorePlugin plugin;

    public QuestRerollListener(CrossplayCorePlugin plugin) {
        this.plugin = plugin;
    }

    private boolean isQuestsEnabled() {
        return plugin.getServer().getPluginManager().isPluginEnabled("ODailyQuests");
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = false)
    public void onJavaQuestsGuiClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (!isQuestsEnabled() || CrossplayExpansion.isBedrockPlayer(player)) {
            return;
        }
        if (!(event.getView().getTopInventory().getHolder() instanceof PlayerQuestsHolder holder)) {
            return;
        }
        if (!event.getClick().isRightClick()) {
            return;
        }
        int rawSlot = event.getRawSlot();
        if (rawSlot < 0 || rawSlot >= event.getView().getTopInventory().getSize()) {
            return;
        }

        QuestPeriod period = holder.getPeriod() != null ? holder.getPeriod() : QuestPeriod.DAILY;
        PlayerQuests pq = QuestsManager.getPlayerQuests(player.getName(), period);
        if (pq == null && QuestsManager.getActiveQuests() != null) {
            pq = QuestsManager.getActiveQuests().get(player.getName());
        }
        if (pq == null || pq.getQuests() == null || pq.getQuests().isEmpty()) {
            return;
        }

        int questIdx = resolveQuestIndexForSlot(pq, rawSlot);
        if (questIdx < 0) {
            return;
        }

        event.setCancelled(true);
        if (!player.hasPermission("odailyquests.reroll")) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cYou do not have permission to reroll quests.");
            return;
        }

        int max = QuestRerollHelper.getMaxRerolls();
        int left = max < 0 ? -1 : Math.max(0, max - pq.getRecentlyRolled());
        if (max >= 0 && left <= 0) {
            String reset = QuestRerollHelper.formatResetCountdown();
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage("\u00A7cNo quest rerolls left (0/" + max + ")! Refreshes in " + reset + " (midnight).");
            return;
        }

        boolean ok = pq.rerollQuest(questIdx, player, false);
        player.playSound(player.getLocation(),
                ok ? Sound.ENTITY_ENDERMAN_TELEPORT : Sound.ENTITY_VILLAGER_NO, 0.7f, 1.1f);
        if (ok) {
            final String periodKey = period.name().toLowerCase(Locale.ROOT);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    Bukkit.dispatchCommand(player, "odailyquests:dquests me " + periodKey);
                }
            });
        }
    }

    private static int resolveQuestIndexForSlot(PlayerQuests pq, int targetSlot) {
        int[] easySlots = {11, 20, 29};
        int[] mediumSlots = {13, 22, 31};
        int[] hardSlots = {15, 24, 33};
        int easyUsed = 0;
        int mediumUsed = 0;
        int hardUsed = 0;
        int idx = 0;

        for (AbstractQuest quest : pq.getQuests().keySet()) {
            if (quest != null && quest.getCategoryName() != null) {
                String cat = quest.getCategoryName().toLowerCase(Locale.ROOT);
                int slot = -1;
                if (cat.equals("easy") && easyUsed < easySlots.length) {
                    slot = easySlots[easyUsed++];
                } else if (cat.equals("medium") && mediumUsed < mediumSlots.length) {
                    slot = mediumSlots[mediumUsed++];
                } else if (cat.equals("hard") && hardUsed < hardSlots.length) {
                    slot = hardSlots[hardUsed++];
                }
                if (slot == targetSlot) {
                    return idx;
                }
            }
            idx++;
        }
        return -1;
    }
}
