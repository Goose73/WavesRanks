package dev.goose73.wavesranks.gui;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/**
 * Marks an inventory as a WavesRanks GUI (so clicks can be identified and
 * cancelled) and remembers which page it is showing.
 */
public final class TierGuiHolder implements InventoryHolder {

    private int page;
    private Inventory inventory;

    public TierGuiHolder(int page) {
        this.page = page;
    }

    /** 1-based page number shown in this inventory. */
    public int page() {
        return page;
    }

    /** Updates the page shown (used when a refresh clamps a stale page). */
    void setPage(int page) {
        this.page = page;
    }

    void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
