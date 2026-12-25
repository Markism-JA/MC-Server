package com.crossplaysmp.ux;

import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

public final class CrossplayUxPlugin extends JavaPlugin {
    public static final MiniMessage MM = MiniMessage.miniMessage();

    private MenuItemManager menuItemManager;
    private CrossplayExpansion expansion;

    @Override
    public void onEnable() {
        PluginManager pm = getServer().getPluginManager();

        menuItemManager = new MenuItemManager(this);
        pm.registerEvents(menuItemManager, this);
        PluginCommand menuItemCmd = getCommand("menuitem");
        if (menuItemCmd != null) {
            menuItemCmd.setExecutor(menuItemManager);
            menuItemCmd.setTabCompleter(menuItemManager);
        }

        boolean papiHooked = false;
        if (pm.isPluginEnabled("PlaceholderAPI")) {
            expansion = new CrossplayExpansion(this, menuItemManager);
            papiHooked = expansion.register();
            if (!papiHooked) {
                getLogger().warning("Failed to register %crossplay_*% PlaceholderAPI expansion.");
            }
        }

        boolean rerollHooked = false;
        if (pm.isPluginEnabled("ODailyQuests")) {
            pm.registerEvents(new QuestRerollListener(this), this);
            rerollHooked = true;
        }

        pm.registerEvents(new GuiBackBridgeListener(this), this);

        getLogger().info("CrossplayUX enabled (/menuitem + Java GuiBackBridge"
                + (papiHooked ? " + PAPI %crossplay_*%" : "")
                + (rerollHooked ? " + Java /dq right-click reroll" : "")
                + ").");
    }

    @Override
    public void onDisable() {
        if (expansion != null) {
            try {
                expansion.unregister();
            } catch (Throwable ignored) {
            }
            expansion = null;
        }
    }
}
