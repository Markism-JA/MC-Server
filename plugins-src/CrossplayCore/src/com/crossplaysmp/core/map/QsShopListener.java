package com.crossplaysmp.core.map;

import com.ghostchu.quickshop.api.event.economy.ShopSuccessPurchaseEvent;
import com.ghostchu.quickshop.api.event.inventory.ShopInventoryChangedEvent;
import com.ghostchu.quickshop.api.event.management.ShopCreateEvent;
import com.ghostchu.quickshop.api.event.management.ShopDeleteEvent;
import com.ghostchu.quickshop.api.event.settings.type.ShopPriceEvent;
import com.ghostchu.quickshop.api.event.settings.type.ShopUnlimitedEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

/**
 * Separated from SquaremapIntegration so QuickShop-Hikari classes are only loaded
 * when QuickShop-Hikari is enabled.
 */
final class QsShopListener implements Listener {
    private final Runnable onChange;

    QsShopListener(Runnable onChange) {
        this.onChange = onChange;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onShopCreate(ShopCreateEvent event) {
        if (!event.isCancelled()) {
            onChange.run();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onShopDelete(ShopDeleteEvent event) {
        if (!event.isCancelled()) {
            onChange.run();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onShopPurchase(ShopSuccessPurchaseEvent event) {
        onChange.run();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onShopPrice(ShopPriceEvent event) {
        if (!event.isCancelled()) {
            onChange.run();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onShopInventoryChanged(ShopInventoryChangedEvent event) {
        onChange.run();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onShopUnlimited(ShopUnlimitedEvent event) {
        if (!event.isCancelled()) {
            onChange.run();
        }
    }
}
