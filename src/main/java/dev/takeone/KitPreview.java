package dev.takeone;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * Read-only chest view of a kit.
 * Row 1: helmet, chest, legs, boots, offhand ... [give me] at the right.
 * Rows 3-5: main inventory, row 6: hotbar.
 */
final class KitPreview implements Listener {

    private static final int GIVE_SLOT = 8;

    static final class Holder implements InventoryHolder {
        final String kitName;
        Inventory inv;
        Holder(String kitName) { this.kitName = kitName; }
        @Override public Inventory getInventory() { return inv; }
    }

    private final TakeOne plugin;

    KitPreview(TakeOne plugin) {
        this.plugin = plugin;
    }

    void open(Player viewer, KitManager.Kit kit) {
        Holder h = new Holder(kit.name);
        Inventory inv = Bukkit.createInventory(h, 54, plugin.mm("<dark_gray>Kit: <black>" + TakeOne.esc(kit.name)));
        h.inv = inv;
        ItemStack[] it = kit.items;
        int[] armor = {39, 38, 37, 36, 40}; // helmet, chest, legs, boots, offhand
        for (int i = 0; i < armor.length; i++) if (it[armor[i]] != null) inv.setItem(i, it[armor[i]].clone());

        ItemStack pane = ItemBuilder.of(Material.GRAY_STAINED_GLASS_PANE).name("<gray> ").build();
        for (int i = 9; i < 18; i++) inv.setItem(i, pane);
        for (int i = 9; i < 36; i++) if (it[i] != null) inv.setItem(i + 9, it[i].clone());   // main -> rows 3-5
        for (int i = 0; i < 9; i++) if (it[i] != null) inv.setItem(45 + i, it[i].clone());   // hotbar -> row 6

        inv.setItem(GIVE_SLOT, ItemBuilder.of(Material.LIME_CONCRETE).name("<green><bold>Give me this kit")
                .lore("Replaces your inventory", kit.description == null ? "" : kit.description).build());
        viewer.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (e.getRawSlot() == GIVE_SLOT && e.getWhoClicked() instanceof Player p) {
            KitManager.Kit kit = plugin.kits().get(h.kitName);
            if (kit == null || !plugin.isDirector(p)) return;
            p.closeInventory();
            plugin.kits().apply(p, kit, false, false);
            plugin.msg(p, "<green>Equipped kit <white>" + TakeOne.esc(kit.name) + "</white>.");
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }
}
