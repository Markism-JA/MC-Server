package com.crossplaysmp.nav;

import fr.xephi.authme.api.v3.AuthMeApi;
import fr.xephi.authme.events.LoginEvent;
import fr.xephi.authme.events.LogoutEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hides unauthenticated players while they wait on the AuthMe sky login platform:
 * - Invisible to other players (via hidePlayer)
 * - Invisible to themselves (clean Invisibility potion effect without particles/icon)
 * Revealed cleanly on LoginEvent (covers /login, /register auto-login, and Bedrock FloodPass).
 */
public final class AuthMeLoginVisibilityListener implements Listener {
    private final CrossplayNavPlugin plugin;
    private final Set<UUID> hiddenPlayers = ConcurrentHashMap.newKeySet();

    public AuthMeLoginVisibilityListener(CrossplayNavPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player joining = event.getPlayer();
        // Ensure the joining player cannot see anyone currently unauthenticated in the sky.
        for (UUID hiddenId : hiddenPlayers) {
            Player hidden = Bukkit.getPlayer(hiddenId);
            if (hidden != null && hidden.isOnline() && !hidden.getUniqueId().equals(joining.getUniqueId())) {
                joining.hidePlayer(plugin, hidden);
            }
        }

        if (!isAuthenticatedSafe(joining)) {
            hideUnauthed(joining);
        }

        // Re-check 1 tick later to handle async/post-join AuthMe state changes cleanly.
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!joining.isOnline()) {
                return;
            }
            if (!isAuthenticatedSafe(joining)) {
                hideUnauthed(joining);
            } else {
                reveal(joining);
            }
        }, 1L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAuthMeLogin(LoginEvent event) {
        Player player = event.getPlayer();
        if (Bukkit.isPrimaryThread()) {
            reveal(player);
        } else {
            Bukkit.getScheduler().runTask(plugin, () -> reveal(player));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAuthMeLogout(LogoutEvent event) {
        Player player = event.getPlayer();
        if (Bukkit.isPrimaryThread()) {
            hideUnauthed(player);
        } else {
            Bukkit.getScheduler().runTask(plugin, () -> hideUnauthed(player));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        reveal(event.getPlayer());
    }

    private void hideUnauthed(Player player) {
        if (!player.isOnline() || isAuthenticatedSafe(player)) {
            return;
        }
        hiddenPlayers.add(player.getUniqueId());
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (!other.getUniqueId().equals(player.getUniqueId())) {
                other.hidePlayer(plugin, player);
            }
        }
        player.addPotionEffect(new PotionEffect(
                PotionEffectType.INVISIBILITY,
                PotionEffect.INFINITE_DURATION,
                0,
                false,
                false,
                false
        ));
    }

    private void reveal(Player player) {
        boolean wasHidden = hiddenPlayers.remove(player.getUniqueId());
        if (wasHidden) {
            player.removePotionEffect(PotionEffectType.INVISIBILITY);
        }
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (!other.getUniqueId().equals(player.getUniqueId())) {
                other.showPlayer(plugin, player);
            }
        }
    }

    private boolean isAuthenticatedSafe(Player player) {
        try {
            return AuthMeApi.getInstance().isAuthenticated(player);
        } catch (Throwable ignored) {
            return true;
        }
    }

    public void shutdown() {
        for (UUID id : Set.copyOf(hiddenPlayers)) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) {
                reveal(p);
            }
        }
        hiddenPlayers.clear();
    }
}
