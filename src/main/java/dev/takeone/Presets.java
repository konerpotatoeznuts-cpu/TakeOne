package dev.takeone;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionType;

import java.util.LinkedHashMap;
import java.util.Map;

import static dev.takeone.ItemBuilder.item;
import static dev.takeone.ItemBuilder.of;
import static org.bukkit.Material.*;
import static org.bukkit.enchantments.Enchantment.*;

/** Built-in kits. Read-only; players can /kit save their own. */
final class Presets {

    private Presets() { }

    /** Inventory layout: 0-8 hotbar, 9-35 main, 36 boots, 37 legs, 38 chest, 39 helmet, 40 offhand. */
    static final class Draft {
        final String description;
        final ItemStack[] items = new ItemStack[41];
        private int next = 0;

        Draft(String description) { this.description = description; }

        /** Accepts ItemStacks and ItemBuilders, filling hotbar first, then main inventory. */
        Draft add(Object... things) {
            for (Object o : things) {
                ItemStack st = o instanceof ItemBuilder b ? b.build() : (ItemStack) o;
                while (next < 36 && items[next] != null) next++;
                if (next < 36) items[next++] = st;
            }
            return this;
        }

        Draft armor(ItemBuilder helmet, ItemBuilder chest, ItemBuilder legs, ItemBuilder boots) {
            if (boots != null) items[36] = boots.build();
            if (legs != null) items[37] = legs.build();
            if (chest != null) items[38] = chest.build();
            if (helmet != null) items[39] = helmet.build();
            return this;
        }

        Draft armor(Material helmet, Material chest, Material legs, Material boots) {
            return armor(helmet == null ? null : of(helmet), chest == null ? null : of(chest),
                    legs == null ? null : of(legs), boots == null ? null : of(boots));
        }

        Draft off(ItemBuilder b) { items[40] = b.build(); return this; }
        Draft off(ItemStack s) { items[40] = s; return this; }
    }

    private static ItemBuilder[] leather(int rgb) {
        return new ItemBuilder[]{of(LEATHER_HELMET).dye(rgb), of(LEATHER_CHESTPLATE).dye(rgb),
                of(LEATHER_LEGGINGS).dye(rgb), of(LEATHER_BOOTS).dye(rgb)};
    }

    private static Draft leatherArmor(Draft d, int rgb) {
        ItemBuilder[] l = leather(rgb);
        return d.armor(l[0], l[1], l[2], l[3]);
    }

    private static ItemBuilder pot(Material m, PotionType t) { return of(m).potion(t); }

    static Map<String, Draft> build() {
        Map<String, Draft> k = new LinkedHashMap<>();

        // ---------- basics ----------
        k.put("empty", new Draft("Nothing at all — clears the inventory"));

        k.put("newbie", new Draft("Day one: wooden tools and a few apples")
                .add(of(WOODEN_SWORD), of(WOODEN_PICKAXE), of(WOODEN_AXE), of(WOODEN_SHOVEL))
                .add(item(APPLE, 5), item(CRAFTING_TABLE), item(TORCH, 8), item(OAK_LOG, 12)));

        k.put("survivor", new Draft("Scrappy survivor with beat-up gear")
                .add(of(STONE_SWORD).worn(0.7), of(STONE_PICKAXE).worn(0.55), of(STONE_AXE).worn(0.8))
                .add(item(ROTTEN_FLESH, 9), item(BREAD, 3), item(TORCH, 11), item(COBBLESTONE, 37))
                .armor(of(LEATHER_HELMET).worn(0.6), of(LEATHER_CHESTPLATE).worn(0.75), null, of(LEATHER_BOOTS).worn(0.5)));

        k.put("copper", new Draft("Full copper set and copper tools")
                .add(of(COPPER_SWORD), of(COPPER_PICKAXE), of(COPPER_AXE), of(SHIELD), item(BREAD, 16), item(TORCH, 32))
                .armor(COPPER_HELMET, COPPER_CHESTPLATE, COPPER_LEGGINGS, COPPER_BOOTS));

        k.put("iron", new Draft("Solid mid-game iron kit")
                .add(of(IRON_SWORD), of(BOW), of(IRON_PICKAXE), of(IRON_AXE), item(WATER_BUCKET), item(COOKED_BEEF, 16), item(ARROW, 32))
                .armor(IRON_HELMET, IRON_CHESTPLATE, IRON_LEGGINGS, IRON_BOOTS).off(of(SHIELD)));

        k.put("diamond", new Draft("Enchanted diamond kit")
                .add(of(DIAMOND_SWORD).ench(SHARPNESS, 3), of(BOW).ench(POWER, 3), of(DIAMOND_PICKAXE).ench(EFFICIENCY, 4),
                        of(DIAMOND_AXE).ench(EFFICIENCY, 3))
                .add(item(GOLDEN_APPLE, 4), item(COOKED_BEEF, 32), item(WATER_BUCKET), item(ARROW, 64))
                .armor(of(DIAMOND_HELMET).ench(PROTECTION, 2), of(DIAMOND_CHESTPLATE).ench(PROTECTION, 2),
                        of(DIAMOND_LEGGINGS).ench(PROTECTION, 2), of(DIAMOND_BOOTS).ench(PROTECTION, 2).ench(FEATHER_FALLING, 3))
                .off(of(SHIELD)));

        k.put("netherite", new Draft("Maxed-out endgame netherite")
                .add(of(NETHERITE_SWORD).ench(SHARPNESS, 5).ench(FIRE_ASPECT, 2).ench(LOOTING, 3).ench(UNBREAKING, 3).ench(MENDING, 1),
                        of(NETHERITE_AXE).ench(SHARPNESS, 5).ench(EFFICIENCY, 5).ench(UNBREAKING, 3),
                        of(BOW).ench(POWER, 5).ench(INFINITY, 1).ench(FLAME, 1).ench(UNBREAKING, 3),
                        of(NETHERITE_PICKAXE).ench(EFFICIENCY, 5).ench(FORTUNE, 3).ench(UNBREAKING, 3).ench(MENDING, 1))
                .add(item(ENCHANTED_GOLDEN_APPLE, 2), item(GOLDEN_APPLE, 16), item(ENDER_PEARL, 16), item(COOKED_BEEF, 64),
                        item(WATER_BUCKET), item(ARROW))
                .armor(of(NETHERITE_HELMET).ench(PROTECTION, 4).ench(UNBREAKING, 3).ench(RESPIRATION, 3),
                        of(NETHERITE_CHESTPLATE).ench(PROTECTION, 4).ench(UNBREAKING, 3),
                        of(NETHERITE_LEGGINGS).ench(PROTECTION, 4).ench(UNBREAKING, 3).ench(SWIFT_SNEAK, 3),
                        of(NETHERITE_BOOTS).ench(PROTECTION, 4).ench(UNBREAKING, 3).ench(FEATHER_FALLING, 4).ench(DEPTH_STRIDER, 3))
                .off(of(TOTEM_OF_UNDYING)));

        k.put("battle_worn", new Draft("Diamond gear barely holding together — for after-battle scenes")
                .add(of(DIAMOND_SWORD).ench(SHARPNESS, 2).worn(0.92), of(BOW).worn(0.88), item(ARROW, 3), item(BREAD, 1))
                .armor(of(DIAMOND_HELMET).worn(0.9), of(DIAMOND_CHESTPLATE).worn(0.95), of(DIAMOND_LEGGINGS).worn(0.85), of(DIAMOND_BOOTS).worn(0.93))
                .off(of(SHIELD).worn(0.9)));

        k.put("pvp", new Draft("Classic PvP loadout")
                .add(of(DIAMOND_SWORD).ench(SHARPNESS, 2), of(BOW).ench(POWER, 2), of(FISHING_ROD), item(WATER_BUCKET), item(LAVA_BUCKET),
                        item(GOLDEN_APPLE, 3), item(COOKED_BEEF, 16), item(OAK_PLANKS, 64), item(COBWEB, 4), item(ARROW, 32))
                .armor(of(IRON_HELMET).ench(PROTECTION, 2), of(IRON_CHESTPLATE).ench(PROTECTION, 2),
                        of(IRON_LEGGINGS).ench(PROTECTION, 2), of(IRON_BOOTS).ench(PROTECTION, 2))
                .off(of(SHIELD)));

        // ---------- fighters ----------
        k.put("knight", new Draft("Armored knight with sword and shield")
                .add(of(IRON_SWORD).ench(SHARPNESS, 2).name("<gray>Knight's Blade"), of(SADDLE), item(GOLDEN_CARROT, 16), item(BREAD, 8))
                .armor(of(IRON_HELMET), of(IRON_CHESTPLATE).ench(PROTECTION, 1), of(CHAINMAIL_LEGGINGS), of(IRON_BOOTS))
                .off(of(SHIELD)));

        k.put("archer", new Draft("Green-hooded ranged fighter")
                .add(of(BOW).ench(POWER, 4).ench(PUNCH, 1).name("<green>Longbow"), of(CROSSBOW), of(IRON_SWORD))
                .add(item(ARROW, 64), item(ARROW, 64), item(SPECTRAL_ARROW, 16), item(COOKED_CHICKEN, 16))
                .armor(of(LEATHER_HELMET).dye(0x3B6E2B), of(LEATHER_CHESTPLATE).dye(0x3B6E2B),
                        of(CHAINMAIL_LEGGINGS), of(LEATHER_BOOTS).dye(0x5A3A1E)));

        k.put("assassin", new Draft("All black, pearls and invisibility")
                .add(of(DIAMOND_SWORD).ench(SHARPNESS, 4).name("<dark_gray>Shadow Fang"), item(ENDER_PEARL, 16),
                        pot(POTION, PotionType.LONG_INVISIBILITY), pot(POTION, PotionType.LONG_INVISIBILITY),
                        pot(POTION, PotionType.SWIFTNESS), item(COOKED_MUTTON, 16))
                .armor(of(LEATHER_HELMET).dye(0x111111), of(LEATHER_CHESTPLATE).dye(0x111111),
                        of(LEATHER_LEGGINGS).dye(0x111111), of(LEATHER_BOOTS).dye(0x111111).ench(FEATHER_FALLING, 4)));

        k.put("tank", new Draft("Absorbs everything — thorns and protection")
                .add(of(DIAMOND_AXE).ench(SHARPNESS, 3), item(GOLDEN_APPLE, 8), item(COOKED_BEEF, 32))
                .armor(of(NETHERITE_HELMET).ench(PROTECTION, 4).ench(THORNS, 3), of(NETHERITE_CHESTPLATE).ench(PROTECTION, 4).ench(THORNS, 3),
                        of(NETHERITE_LEGGINGS).ench(PROTECTION, 4).ench(THORNS, 3), of(NETHERITE_BOOTS).ench(PROTECTION, 4).ench(THORNS, 3))
                .off(of(SHIELD).ench(UNBREAKING, 3)));

        k.put("mace", new Draft("Mace smasher with wind charges")
                .add(of(MACE).ench(DENSITY, 5).ench(WIND_BURST, 1).ench(UNBREAKING, 3), of(MACE).ench(BREACH, 4).name("<aqua>Breaker"),
                        item(WIND_CHARGE, 64), item(GOLDEN_APPLE, 4), item(COOKED_BEEF, 16))
                .armor(of(DIAMOND_HELMET), of(DIAMOND_CHESTPLATE), of(DIAMOND_LEGGINGS), of(DIAMOND_BOOTS).ench(FEATHER_FALLING, 4)));

        k.put("spearman", new Draft("Spear-wielding soldier")
                .add(of(IRON_SPEAR).ench(LUNGE, 2), of(DIAMOND_SPEAR).ench(SHARPNESS, 3), item(BREAD, 16))
                .armor(of(IRON_HELMET), of(CHAINMAIL_CHESTPLATE), of(CHAINMAIL_LEGGINGS), of(IRON_BOOTS))
                .off(of(SHIELD)));

        k.put("ocean_warrior", new Draft("Trident fighter for underwater scenes")
                .add(of(TRIDENT).ench(LOYALTY, 3).ench(IMPALING, 5).ench(CHANNELING, 1), of(TRIDENT).ench(RIPTIDE, 3).name("<aqua>Riptide"),
                        pot(POTION, PotionType.LONG_WATER_BREATHING), pot(POTION, PotionType.LONG_NIGHT_VISION), item(COOKED_COD, 16))
                .armor(of(TURTLE_HELMET).ench(RESPIRATION, 3).ench(AQUA_AFFINITY, 1), of(DIAMOND_CHESTPLATE),
                        of(DIAMOND_LEGGINGS), of(DIAMOND_BOOTS).ench(DEPTH_STRIDER, 3)));

        k.put("raider", new Draft("Pillager-style crossbow raider")
                .add(of(CROSSBOW).ench(QUICK_CHARGE, 3).ench(MULTISHOT, 1), of(CROSSBOW).ench(PIERCING, 4), of(IRON_AXE),
                        item(ARROW, 64), item(FIREWORK_ROCKET, 16), item(BREAD, 8))
                .armor(of(LEATHER_HELMET).dye(0x3C3C3C), of(LEATHER_CHESTPLATE).dye(0x3C3C3C),
                        of(LEATHER_LEGGINGS).dye(0x1D1D21), of(LEATHER_BOOTS).dye(0x1D1D21)));

        k.put("guard", new Draft("City guard in chainmail")
                .add(of(IRON_SWORD), of(CROSSBOW), item(ARROW, 32), item(BREAD, 12))
                .armor(CHAINMAIL_HELMET, CHAINMAIL_CHESTPLATE, CHAINMAIL_LEGGINGS, CHAINMAIL_BOOTS).off(of(SHIELD)));

        k.put("bandit", new Draft("Roadside bandit with stolen loot")
                .add(of(IRON_SWORD).worn(0.4).name("<red>Rusty Cutter"), of(BOW).worn(0.5), item(ARROW, 20),
                        item(GOLD_INGOT, 7), item(EMERALD, 5), item(COOKED_PORKCHOP, 6))
                .armor(of(LEATHER_HELMET).dye(0x7A1F1F), of(LEATHER_CHESTPLATE).dye(0x4A3423), of(LEATHER_LEGGINGS).dye(0x4A3423), of(LEATHER_BOOTS).dye(0x2B1D14)));

        k.put("dragon_slayer", new Draft("Ready for the End fight")
                .add(of(NETHERITE_SWORD).ench(SHARPNESS, 5), of(BOW).ench(POWER, 5).ench(INFINITY, 1), item(ARROW),
                        item(WHITE_BED, 6), item(ENDER_PEARL, 16), item(SCAFFOLDING, 64), item(WATER_BUCKET),
                        pot(POTION, PotionType.LONG_SLOW_FALLING), item(ENCHANTED_GOLDEN_APPLE, 2), item(COOKED_BEEF, 32))
                .armor(of(NETHERITE_HELMET).ench(PROTECTION, 4), of(NETHERITE_CHESTPLATE).ench(PROTECTION, 4),
                        of(NETHERITE_LEGGINGS).ench(PROTECTION, 4), of(NETHERITE_BOOTS).ench(PROTECTION, 4).ench(FEATHER_FALLING, 4)));

        // ---------- jobs / roleplay ----------
        k.put("miner", new Draft("Deep miner with fortune and silk touch")
                .add(of(DIAMOND_PICKAXE).ench(EFFICIENCY, 5).ench(FORTUNE, 3).ench(UNBREAKING, 3), of(IRON_PICKAXE).ench(SILK_TOUCH, 1),
                        of(IRON_SHOVEL), item(TORCH, 64), item(TORCH, 64), item(LADDER, 32), item(WATER_BUCKET),
                        item(COOKED_PORKCHOP, 24), item(COBBLESTONE, 64))
                .armor(of(IRON_HELMET), null, null, null));

        k.put("lumberjack", new Draft("Flannel and axes")
                .add(of(DIAMOND_AXE).ench(EFFICIENCY, 4), of(IRON_AXE), item(OAK_SAPLING, 16), item(SPRUCE_SAPLING, 16), item(BREAD, 12))
                .armor(of(LEATHER_HELMET).dye(0x8B1A1A), of(LEATHER_CHESTPLATE).dye(0xB02E26), of(LEATHER_LEGGINGS).dye(0x2E3A87), of(LEATHER_BOOTS).dye(0x4A3423)));

        k.put("farmer", new Draft("Seeds, crops and a hoe")
                .add(of(IRON_HOE), item(WHEAT_SEEDS, 32), item(CARROT, 16), item(POTATO, 16), item(BONE_MEAL, 32),
                        item(WATER_BUCKET), item(HAY_BLOCK, 8), item(BREAD, 16))
                .armor(of(LEATHER_HELMET).dye(0xE3C770), of(LEATHER_CHESTPLATE).dye(0x6D8B3C), of(LEATHER_LEGGINGS).dye(0x3B4A7A), of(LEATHER_BOOTS).dye(0x4A3423)));

        k.put("builder", new Draft("Stacks of blocks and fast tools")
                .add(of(DIAMOND_PICKAXE).ench(EFFICIENCY, 5), of(DIAMOND_AXE).ench(EFFICIENCY, 5), of(DIAMOND_SHOVEL).ench(EFFICIENCY, 5),
                        item(STONE_BRICKS, 64), item(OAK_PLANKS, 64), item(GLASS, 64), item(OAK_LOG, 64), item(SCAFFOLDING, 64),
                        item(LANTERN, 32), item(SPRUCE_STAIRS, 64), item(STONE_BRICK_SLAB, 64), item(COBBLESTONE, 64))
                .armor(of(LEATHER_HELMET).dye(0xF9A825), null, null, null));

        k.put("fisherman", new Draft("Rod, boat and the catch of the day")
                .add(of(FISHING_ROD).ench(LUCK_OF_THE_SEA, 3).ench(LURE, 3), of(OAK_BOAT), item(COD, 12), item(SALMON, 6), item(BUCKET))
                .armor(of(LEATHER_HELMET).dye(0xF4D03F), of(LEATHER_CHESTPLATE).dye(0xF4D03F), of(LEATHER_LEGGINGS).dye(0x2E4053), of(LEATHER_BOOTS).dye(0x2E4053)));

        k.put("chef", new Draft("Whites and a whole bakery")
                .add(item(CAKE), item(COOKIE, 32), item(PUMPKIN_PIE, 8), item(BREAD, 16), item(GOLDEN_CARROT, 8), item(MUSHROOM_STEW), item(SMOKER))
                .armor(of(LEATHER_HELMET).dye(0xFFFFFF), of(LEATHER_CHESTPLATE).dye(0xFFFFFF), of(LEATHER_LEGGINGS).dye(0x222222), of(LEATHER_BOOTS).dye(0x222222)));

        k.put("medic", new Draft("Healing splashes and golden apples")
                .add(pot(SPLASH_POTION, PotionType.STRONG_HEALING), pot(SPLASH_POTION, PotionType.STRONG_HEALING), pot(SPLASH_POTION, PotionType.STRONG_HEALING),
                        pot(SPLASH_POTION, PotionType.STRONG_HEALING), pot(POTION, PotionType.LONG_REGENERATION), pot(POTION, PotionType.LONG_REGENERATION),
                        item(GOLDEN_APPLE, 8), item(MILK_BUCKET), item(GLISTERING_MELON_SLICE, 8))
                .armor(of(LEATHER_HELMET).dye(0xFFFFFF), of(LEATHER_CHESTPLATE).dye(0xFFFFFF), of(LEATHER_LEGGINGS).dye(0xFFFFFF), of(LEATHER_BOOTS).dye(0xC0392B)));

        k.put("wizard", new Draft("Staff, potions and spellbooks")
                .add(of(BLAZE_ROD).ench(KNOCKBACK, 2).name("<light_purple>Arcane Staff").lore("Hums with power"),
                        pot(SPLASH_POTION, PotionType.STRONG_HARMING), pot(LINGERING_POTION, PotionType.SLOWNESS),
                        pot(SPLASH_POTION, PotionType.WEAKNESS), item(EXPERIENCE_BOTTLE, 32), item(ENCHANTED_BOOK, 3), item(DRAGON_BREATH, 4))
                .armor(of(LEATHER_HELMET).dye(0x4B2A7B), of(LEATHER_CHESTPLATE).dye(0x4B2A7B), of(LEATHER_LEGGINGS).dye(0x4B2A7B), of(LEATHER_BOOTS).dye(0x2A1745))
                .off(of(BOOK).name("<light_purple>Spellbook")));

        k.put("king", new Draft("Crown, royal robes and gold")
                .add(of(GOLDEN_SWORD).ench(SHARPNESS, 5).unbreakable().name("<gold>Royal Sword"), item(GOLD_BLOCK, 16), item(EMERALD, 32), item(GOLDEN_CARROT, 16))
                .armor(of(GOLDEN_HELMET).ench(PROTECTION, 4).unbreakable().name("<gold>Crown"), of(LEATHER_CHESTPLATE).dye(0x6A0DAD),
                        of(LEATHER_LEGGINGS).dye(0x6A0DAD), of(GOLDEN_BOOTS).unbreakable())
                .off(of(TOTEM_OF_UNDYING)));

        k.put("peasant", new Draft("Humble villager with a worn hoe")
                .add(of(WOODEN_HOE).worn(0.6), item(WHEAT, 12), item(BREAD, 3), item(EMERALD, 2))
                .armor(null, of(LEATHER_CHESTPLATE).dye(0x7B5B3A), of(LEATHER_LEGGINGS).dye(0x5A4630), of(LEATHER_BOOTS).dye(0x3E2C1C)));

        k.put("merchant", new Draft("Wealthy trader")
                .add(item(EMERALD_BLOCK, 16), item(EMERALD, 64), item(DIAMOND, 16), item(BOOK, 8), item(WRITABLE_BOOK), item(CHEST, 2))
                .armor(of(LEATHER_HELMET).dye(0x1E8449), of(LEATHER_CHESTPLATE).dye(0x1E8449), of(LEATHER_LEGGINGS).dye(0x7D6608), of(LEATHER_BOOTS).dye(0x4A3423)));

        k.put("blacksmith", new Draft("Anvil, ingots and an apron")
                .add(of(IRON_AXE).name("<gray>Smithing Hammer"), item(ANVIL), item(SMITHING_TABLE), item(IRON_INGOT, 64), item(IRON_BLOCK, 8),
                        item(NETHERITE_UPGRADE_SMITHING_TEMPLATE), item(LAVA_BUCKET))
                .armor(null, of(LEATHER_CHESTPLATE).dye(0x5D4037), of(LEATHER_LEGGINGS).dye(0x3E2723), of(LEATHER_BOOTS).dye(0x212121)));

        k.put("pirate", new Draft("Cutlass, rum and treasure")
                .add(of(IRON_SWORD).name("<gold>Cutlass"), of(CROSSBOW), item(ARROW, 16), of(HONEY_BOTTLE).name("<gold>Rum"),
                        of(HONEY_BOTTLE).name("<gold>Rum"), item(COMPASS), item(GOLD_NUGGET, 64), item(OAK_BOAT))
                .armor(of(LEATHER_HELMET).dye(0x1C1C1C), of(LEATHER_CHESTPLATE).dye(0xB03A2E), of(LEATHER_LEGGINGS).dye(0x1C1C1C), of(LEATHER_BOOTS).dye(0x1C1C1C)));

        k.put("hunter", new Draft("Bow, looting sword and leads")
                .add(of(BOW).ench(POWER, 3), of(IRON_SWORD).ench(LOOTING, 3), item(ARROW, 48), item(LEAD, 4), item(BONE, 8), item(COOKED_RABBIT, 12))
                .armor(of(LEATHER_HELMET).dye(0x5D6D3E), of(LEATHER_CHESTPLATE).dye(0x6E4B2A), of(LEATHER_LEGGINGS).dye(0x5D6D3E), of(LEATHER_BOOTS).dye(0x3E2C1C)));

        // ---------- travel / exploration ----------
        k.put("explorer", new Draft("Compass, map, spyglass and supplies")
                .add(of(IRON_SWORD), item(COMPASS), item(MAP), item(SPYGLASS), item(TORCH, 32), item(RED_BED), item(BREAD, 16), item(OAK_BOAT))
                .armor(of(LEATHER_HELMET).dye(0xC8A165), of(LEATHER_CHESTPLATE).dye(0x8D6E63), of(LEATHER_LEGGINGS).dye(0x6D4C41), of(LEATHER_BOOTS).dye(0x4E342E)));

        k.put("scout", new Draft("Light, fast and sharp-eyed")
                .add(of(IRON_SWORD), item(SPYGLASS), pot(POTION, PotionType.LONG_SWIFTNESS), pot(POTION, PotionType.LONG_SWIFTNESS), of(SADDLE), item(BREAD, 8))
                .armor(of(LEATHER_HELMET).dye(0xD7CCC8), of(LEATHER_CHESTPLATE).dye(0xD7CCC8), of(LEATHER_LEGGINGS).dye(0xA1887F), of(LEATHER_BOOTS).dye(0x795548).ench(FEATHER_FALLING, 2)));

        k.put("elytra_pilot", new Draft("Elytra, rockets and a soft landing")
                .add(item(FIREWORK_ROCKET, 64), item(FIREWORK_ROCKET, 64), item(FIREWORK_ROCKET, 64), item(ENDER_PEARL, 8),
                        pot(POTION, PotionType.LONG_SLOW_FALLING), item(COOKED_BEEF, 16))
                .armor(of(DIAMOND_HELMET).ench(PROTECTION, 3), of(ELYTRA).ench(UNBREAKING, 3).ench(MENDING, 1),
                        of(DIAMOND_LEGGINGS), of(DIAMOND_BOOTS).ench(FEATHER_FALLING, 4)));

        k.put("nether_explorer", new Draft("Gold to calm piglins, fire resistance to survive")
                .add(of(DIAMOND_SWORD), pot(POTION, PotionType.LONG_FIRE_RESISTANCE), pot(POTION, PotionType.LONG_FIRE_RESISTANCE),
                        item(FLINT_AND_STEEL), item(OBSIDIAN, 10), item(GOLD_INGOT, 32), item(COOKED_BEEF, 16))
                .armor(of(GOLDEN_HELMET), of(NETHERITE_CHESTPLATE).ench(FIRE_PROTECTION, 4), of(DIAMOND_LEGGINGS), of(DIAMOND_BOOTS).ench(SOUL_SPEED, 3)));

        k.put("speedrunner", new Draft("Speedrun essentials")
                .add(of(IRON_PICKAXE), of(IRON_AXE), item(BUCKET), item(WATER_BUCKET), item(FLINT_AND_STEEL), item(ENDER_EYE, 12),
                        item(ENDER_PEARL, 12), item(BLAZE_ROD, 7), item(WHITE_BED, 4), item(OAK_PLANKS, 32), item(COOKED_SALMON, 20))
                .armor(null, null, null, of(GOLDEN_BOOTS)));

        // ---------- costumes ----------
        k.put("zombie", new Draft("Zombie costume")
                .add(of(IRON_SHOVEL).worn(0.7), item(ROTTEN_FLESH, 16))
                .armor(of(ZOMBIE_HEAD), of(LEATHER_CHESTPLATE).dye(0x00AFAF), of(LEATHER_LEGGINGS).dye(0x463AA5), of(LEATHER_BOOTS).dye(0x444444)));

        k.put("skeleton", new Draft("Skeleton costume")
                .add(of(BOW).worn(0.5), item(ARROW, 32), item(BONE, 12))
                .armor(of(SKELETON_SKULL), of(LEATHER_CHESTPLATE).dye(0xBDBDBD), of(LEATHER_LEGGINGS).dye(0xBDBDBD), of(LEATHER_BOOTS).dye(0x9E9E9E)));

        k.put("creeper", new Draft("Creeper costume (TNT included)")
                .add(item(TNT, 8), item(GUNPOWDER, 16), item(FLINT_AND_STEEL))
                .armor(of(CREEPER_HEAD), of(LEATHER_CHESTPLATE).dye(0x4CAF50), of(LEATHER_LEGGINGS).dye(0x388E3C), of(LEATHER_BOOTS).dye(0x2E7D32)));

        k.put("piglin", new Draft("Piglin costume")
                .add(of(GOLDEN_SWORD), of(CROSSBOW), item(GOLD_INGOT, 16))
                .armor(of(PIGLIN_HEAD), of(GOLDEN_CHESTPLATE), of(LEATHER_LEGGINGS).dye(0x6D4C41), of(GOLDEN_BOOTS)));

        k.put("wither_skeleton", new Draft("Wither skeleton costume")
                .add(of(STONE_SWORD).worn(0.4), item(COAL, 8), item(BONE, 8))
                .armor(of(WITHER_SKELETON_SKULL), of(LEATHER_CHESTPLATE).dye(0x1A1A1A), of(LEATHER_LEGGINGS).dye(0x1A1A1A), of(LEATHER_BOOTS).dye(0x1A1A1A)));

        return k;
    }
}
