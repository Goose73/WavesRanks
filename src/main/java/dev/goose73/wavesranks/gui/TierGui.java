package dev.goose73.wavesranks.gui;

import org.bukkit.profile.PlayerProfile;
import dev.goose73.wavesranks.WavesRanksPlugin;
import dev.goose73.wavesranks.logic.Paginator;import dev.goose73.wavesranks.logic.TierList;
import dev.goose73.wavesranks.logic.TierNames;
import dev.goose73.wavesranks.logic.TierRow;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.List;

/**
 * Builds and opens the 54-slot tier list GUI (main thread only).
 *
 * <pre>
 * Rows 0-4:  pane | up to 8 player heads   (5 tier rows per page)
 * Row  5:    filler | prev arrow | page paper | next arrow
 * </pre>
 */
public final class TierGui {

    private static final int PREV_SLOT = 45;
    private static final int PAGE_SLOT = 49;
    private static final int NEXT_SLOT = 53;
    private static final int ROW_WIDTH = 9;
    private static final int MAX_HEADS = 8;

    private final WavesRanksPlugin plugin;
    private final HeadSkins heads;

    public TierGui(WavesRanksPlugin plugin, HeadSkins heads) {
        this.plugin = plugin;
        this.heads = heads;
    }

    /** Opens the GUI for the viewer on the given page (clamped). */
    public void open(Player player, int page) {
        TierList list = plugin.store().tierList();
        int target = Paginator.clamp(page, list.rows().size());
        TierGuiHolder holder = new TierGuiHolder(target);
        Inventory inventory = Bukkit.createInventory(holder, 54, plugin.configManager().guiTitle());
        holder.setInventory(inventory);
        fill(inventory, list, target);
        player.openInventory(inventory);
    }

    /** Re-fills every open WavesRanks GUI in place, keeping each viewer's page (clamped). */
    public void refreshOpen() {
        TierList list = plugin.store().tierList();
        for (Player player : Bukkit.getOnlinePlayers()) {
            Inventory top = player.getOpenInventory().getTopInventory();
            if (top.getHolder() instanceof TierGuiHolder holder) {
                // The tierlist may have shrunk, leaving this viewer past the
                // last page - clamp so they never sit on a blank page.
                int page = Paginator.clamp(holder.page(), list.rows().size());
                holder.setPage(page);
                fill(top, list, page);
            }
        }
    }

    private void fill(Inventory inventory, TierList list, int page) {
        int pages = Paginator.pageCount(list.rows().size());
        inventory.clear();

        List<TierRow> pageRows = Paginator.slice(list.rows(), page);
        for (int r = 0; r < Paginator.PAGE_SIZE && r < pageRows.size(); r++) {
            TierRow row = pageRows.get(r);
            int base = r * ROW_WIDTH;
            inventory.setItem(base, pane(row));
            List<String> players = row.players();
            for (int i = 0; i < MAX_HEADS && i < players.size(); i++) {
                inventory.setItem(base + 1 + i, head(players.get(i), row));
            }
        }

        fillControls(inventory, page, pages);
    }

    private void fillControls(Inventory inventory, int page, int pages) {
        ItemStack filler = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta fillerMeta = filler.getItemMeta();
        if (fillerMeta != null) {
            fillerMeta.displayName(Component.empty());
            filler.setItemMeta(fillerMeta);
        }
        for (int slot = PREV_SLOT; slot <= NEXT_SLOT; slot++) {
            inventory.setItem(slot, filler);
        }

        if (page > 1) {
            ItemStack prev = new ItemStack(Material.ARROW);
            nameItem(prev, "gui.prev-page");
            inventory.setItem(PREV_SLOT, prev);
        }

        ItemStack info = new ItemStack(Material.PAPER);
        nameItem(info, "gui.page", "page", String.valueOf(page), "pages", String.valueOf(pages));
        inventory.setItem(PAGE_SLOT, info);

        if (page < pages) {
            ItemStack next = new ItemStack(Material.ARROW);
            nameItem(next, "gui.next-page");
            inventory.setItem(NEXT_SLOT, next);
        }
    }

    /** Coloured pane showing the tier name and player count. */
    private ItemStack pane(TierRow row) {
        ItemStack item = new ItemStack(glassMaterial(row));
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            MiniMessage mm = MiniMessage.miniMessage();
            meta.displayName(mm.deserialize("<" + row.hexColour() + "><bold>"
                    + TierNames.escape(row.name()) + "</bold>"));
            meta.lore(List.of(mm.deserialize("<gray>Players: <white>" + row.size())));
            item.setItemMeta(meta);
        }
        return item;
    }

    /** Player head with the real skin when it has been cached already. */
    @SuppressWarnings("deprecation") // org.bukkit.profile types are deprecated for removal
    private ItemStack head(String name, TierRow row) {
        heads.ensure(name);
        ItemStack item = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof SkullMeta skull) {
            MiniMessage mm = MiniMessage.miniMessage();
            skull.displayName(mm.deserialize("<white>" + TierNames.escape(name)));
            skull.lore(List.of(mm.deserialize("<gray>Tier: " + row.snippet())));
            PlayerProfile profile = heads.cached(name);
            if (profile != null) {
                skull.setOwnerProfile(profile);
            }
            item.setItemMeta(skull);
        }
        return item;
    }

    private Material glassMaterial(TierRow row) {
        if (row.isKnown()) {
            Material material = Material.matchMaterial(row.tier().glassHint() + "_STAINED_GLASS_PANE");
            if (material != null) {
                return material;
            }
        }
        return Material.GRAY_STAINED_GLASS_PANE;
    }

    private void nameItem(ItemStack item, String messageKey, String... tokens) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(plugin.configManager().component(messageKey, tokens));
            item.setItemMeta(meta);
        }
    }
}
