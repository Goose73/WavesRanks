package dev.goose73.wavesranks.gui;

import dev.goose73.wavesranks.WavesRanksPlugin;
import dev.goose73.wavesranks.logic.Paginator;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;

/** Cancels every interaction with WavesRanks GUIs and handles the page buttons. */
public final class GuiListener implements Listener {

    private static final int PREV_SLOT = 45;
    private static final int NEXT_SLOT = 53;

    private final WavesRanksPlugin plugin;

    public GuiListener(WavesRanksPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof TierGuiHolder holder)) {
            return;
        }
        // Players can never take or move items in our GUI (including shift-click,
        // hotbar keys and double-click collect), so cancel everything.
        event.setCancelled(true);

        int slot = event.getRawSlot();
        if (slot != PREV_SLOT && slot != NEXT_SLOT) {
            return; // clicks in the player's own inventory are just cancelled
        }
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        int pages = Paginator.pageCount(plugin.store().tierList().rows().size());
        int target = holder.page() + (slot == PREV_SLOT ? -1 : 1);
        if (target < 1 || target > pages) {
            return;
        }
        // Swap views on the next tick so the event finishes cleanly.
        Bukkit.getScheduler().runTask(plugin, () -> plugin.gui().open(player, target));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof TierGuiHolder) {
            event.setCancelled(true);
        }
    }
}
