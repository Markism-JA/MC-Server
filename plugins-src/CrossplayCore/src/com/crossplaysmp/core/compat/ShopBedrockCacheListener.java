package com.crossplaysmp.core.compat;

import com.crossplaysmp.core.CrossplayCorePlugin;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;

/**
 * Refreshes EconomyShopGUI's cached User entry on every login so linked Floodgate
 * accounts immediately switch between Bedrock Forms and Java chest GUIs when
 * changing devices (EconomyShopGUI does not evict USER_CACHE on quit).
 */
public final class ShopBedrockCacheListener implements Listener {
    private final CrossplayCorePlugin plugin;
    private final Method loadUserMethod;

    public ShopBedrockCacheListener(CrossplayCorePlugin plugin, Plugin esguiPlugin) {
        this.plugin = plugin;
        Method resolved = null;
        try {
            Class<?> userManager = esguiPlugin.getClass()
                    .getClassLoader()
                    .loadClass("me.gypopo.economyshopgui.providers.UserManager");
            resolved = userManager.getMethod("loadUser", Player.class);
        } catch (ReflectiveOperationException ex) {
            plugin.getLogger().warning(
                    "Could not hook EconomyShopGUI UserManager.loadUser(Player): " + ex.getMessage()
            );
        }
        this.loadUserMethod = resolved;
    }

    public boolean isHooked() {
        return loadUserMethod != null;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (loadUserMethod == null) {
            return;
        }
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            try {
                loadUserMethod.invoke(null, player);
            } catch (Throwable ex) {
                plugin.getLogger().warning(
                        "Failed to refresh EconomyShopGUI user cache for " + player.getName() + ": " + ex.getMessage()
                );
            }
        }, 1L);
    }
}
