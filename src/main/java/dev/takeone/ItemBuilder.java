package dev.takeone;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

import java.util.ArrayList;
import java.util.List;

/** Small fluent helper for building preset kit items. */
final class ItemBuilder {

    private final ItemStack item;

    private ItemBuilder(Material m, int amount) {
        this.item = new ItemStack(m, amount);
    }

    static ItemBuilder of(Material m) { return new ItemBuilder(m, 1); }
    static ItemBuilder of(Material m, int amount) { return new ItemBuilder(m, amount); }

    static ItemStack item(Material m) { return new ItemStack(m); }
    static ItemStack item(Material m, int amount) { return new ItemStack(m, amount); }

    ItemBuilder ench(Enchantment e, int level) {
        item.addUnsafeEnchantment(e, level);
        return this;
    }

    /** @param fraction 0 = brand new, 0.9 = almost broken */
    ItemBuilder worn(double fraction) {
        int max = item.getType().getMaxDurability();
        if (max > 0 && item.getItemMeta() instanceof Damageable d) {
            d.setDamage((int) Math.min(max - 1, Math.round(max * fraction)));
            item.setItemMeta(d);
        }
        return this;
    }

    ItemBuilder name(String miniMessage) {
        ItemMeta meta = item.getItemMeta();
        meta.displayName(MiniMessage.miniMessage().deserialize(miniMessage).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE));
        item.setItemMeta(meta);
        return this;
    }

    ItemBuilder lore(String... lines) {
        ItemMeta meta = item.getItemMeta();
        List<Component> lore = new ArrayList<>();
        for (String l : lines) lore.add(MiniMessage.miniMessage().deserialize("<gray>" + l).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE));
        meta.lore(lore);
        item.setItemMeta(meta);
        return this;
    }

    ItemBuilder dye(int rgb) {
        if (item.getItemMeta() instanceof LeatherArmorMeta m) {
            m.setColor(Color.fromRGB(rgb));
            item.setItemMeta(m);
        }
        return this;
    }

    ItemBuilder potion(PotionType type) {
        if (item.getItemMeta() instanceof PotionMeta m) {
            m.setBasePotionType(type);
            item.setItemMeta(m);
        }
        return this;
    }

    ItemBuilder unbreakable() {
        ItemMeta meta = item.getItemMeta();
        meta.setUnbreakable(true);
        item.setItemMeta(meta);
        return this;
    }

    ItemStack build() { return item; }
}
