package com.crossplaysmp.core.ux;

import com.lucidaps.odailyquests.configuration.essentials.QuestPeriods;
import com.lucidaps.odailyquests.configuration.essentials.RerollMaximum;
import com.lucidaps.odailyquests.enums.QuestPeriod;
import com.lucidaps.odailyquests.quests.player.PlayerQuests;
import com.lucidaps.odailyquests.quests.player.QuestsManager;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;

final class QuestRerollHelper {
    private QuestRerollHelper() {
    }

    static PlayerQuests getPlayerDailyQuests(Player player) {
        if (player == null) {
            return null;
        }
        try {
            PlayerQuests pq = QuestsManager.getPlayerQuests(player.getName(), QuestPeriod.DAILY);
            if (pq == null && QuestsManager.getActiveQuests() != null) {
                pq = QuestsManager.getActiveQuests().get(player.getName());
            }
            return pq;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static int getMaxRerolls() {
        try {
            return RerollMaximum.getMaxRerolls();
        } catch (Throwable ignored) {
            return 3;
        }
    }

    static int getRerollsUsed(Player player) {
        PlayerQuests pq = getPlayerDailyQuests(player);
        if (pq == null) {
            return 0;
        }
        try {
            return Math.max(0, pq.getRecentlyRolled());
        } catch (Throwable ignored) {
            return 0;
        }
    }

    static int getRerollsLeft(Player player) {
        int max = getMaxRerolls();
        if (max < 0) {
            return -1;
        }
        int used = getRerollsUsed(player);
        return Math.max(0, max - used);
    }

    static long getMillisUntilReset() {
        long nowMs = System.currentTimeMillis();
        try {
            long ms = QuestPeriods.millisUntilRenewal(QuestPeriod.DAILY, nowMs);
            if (ms > 0L) {
                return ms;
            }
        } catch (Throwable ignored) {
        }
        ZoneId zone = ZoneId.systemDefault();
        ZonedDateTime now = ZonedDateTime.now(zone);
        ZonedDateTime nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay(zone);
        return Math.max(0L, Duration.between(now, nextMidnight).toMillis());
    }

    static String formatResetCountdown() {
        long totalMinutes = getMillisUntilReset() / 60000L;
        if (totalMinutes < 1L) {
            return "<1m";
        }
        long hours = totalMinutes / 60L;
        long minutes = totalMinutes % 60L;
        if (hours > 0L) {
            return hours + "h " + minutes + "m";
        }
        return minutes + "m";
    }
}
