package com.crossplaysmp.auth;

import org.bukkit.plugin.java.JavaPlugin;

public final class CrossplayAuthPlugin extends JavaPlugin {
    private AuthMeLoginVisibilityListener visibilityListener;

    @Override
    public void onEnable() {
        if (getServer().getPluginManager().isPluginEnabled("AuthMe")) {
            visibilityListener = new AuthMeLoginVisibilityListener(this);
            getServer().getPluginManager().registerEvents(visibilityListener, this);
            getLogger().info("CrossplayAuth enabled (AuthMe sky login visibility & safe ground landing).");
        } else {
            getLogger().warning("AuthMe not found; CrossplayAuth visibility listener disabled.");
        }
    }

    @Override
    public void onDisable() {
        if (visibilityListener != null) {
            visibilityListener.shutdown();
            visibilityListener = null;
        }
    }
}
