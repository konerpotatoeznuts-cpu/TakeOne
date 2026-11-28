package dev.takeone;

import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;

import java.io.File;
import java.io.IOException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Kits and inventory snapshots. Items are stored with full NBT (durability, enchants, names,
 * trims, everything) using Paper's byte serialization.
 */
public final class KitManager {

    /** A full copy of a player's inventory (+ optional player state). */
    public static final class Kit {
        public final String name;
        public final String description;
        public final boolean preset;
        public final ItemStack[] items; // 41 slots
        // Optional state (null = don't touch / use defaults)
        public Double health;
        public Integer food;
        public Float saturation;
        public Integer level;
        public Float exp;
        public List<PotionEffect> effects;
        public String label; // for snapshots: "take 7", "manual", ...

        Kit(String name, String description, boolean preset, ItemStack[] items) {
            this.name = name;
            this.description = description;
            this.preset = preset;
            this.items = items;
        }
    }

    private static final int SNAPSHOT_HISTORY = 10;
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final TakeOne plugin;
    private final File file;
    private final Map<String, Kit> presets = new LinkedHashMap<>();
    private final Map<String, Kit> custom = new LinkedHashMap<>();
    private final Map<UUID, String> assigned = new HashMap<>();
    private final Map<UUID, Deque<Kit>> snapshots = new HashMap<>();

    KitManager(TakeOne plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "kits.yml");
        try {
            Presets.build().forEach((n, d) -> presets.put(n, new Kit(n, d.description, true, d.items)));
        } catch (Throwable t) {
            plugin.getLogger().warning("Some preset kits failed to build: " + t);
        }
    }

    // ---------------- lookup ----------------
    public Kit get(String name) {
        if (name == null) return null;
        String k = name.toLowerCase(Locale.ROOT);
        Kit c = custom.get(k);
        return c != null ? c : presets.get(k);
    }

    public Collection<Kit> presets() { return Collections.unmodifiableCollection(presets.values()); }
    public Collection<Kit> custom() { return Collections.unmodifiableCollection(custom.values()); }
    public boolean isPresetName(String name) { return presets.containsKey(name.toLowerCase(Locale.ROOT)); }

    public List<String> names() {
        List<String> n = new ArrayList<>(custom.keySet());
        n.addAll(presets.keySet());
        return n;
    }

    // ---------------- capture / apply ----------------
    /** Copy a player's inventory and state. */
    public Kit capture(Player p, String name, String description) {
        ItemStack[] src = p.getInventory().getContents();
        ItemStack[] copy = new ItemStack[41];
        for (int i = 0; i < Math.min(41, src.length); i++) {
            copy[i] = src[i] == null || src[i].isEmpty() ? null : src[i].clone();
        }
        Kit k = new Kit(name, description, false, copy);
        k.health = p.getHealth();
        k.food = p.getFoodLevel();
        k.saturation = p.getSaturation();
        k.level = p.getLevel();
        k.exp = p.getExp();
        k.effects = new ArrayList<>(p.getActivePotionEffects());
        return k;
    }

    /**
     * @param add      true = add items on top of current inventory instead of replacing
     * @param state    true = also restore health/hunger/xp/effects stored in the kit
     */
    public void apply(Player p, Kit kit, boolean add, boolean state) {
        PlayerInventory inv = p.getInventory();
        if (add) {
            List<ItemStack> leftovers = new ArrayList<>();
            for (int i = 0; i < kit.items.length; i++) {
                ItemStack it = kit.items[i];
                if (it == null) continue;
                ItemStack c = it.clone();
                if (i >= 36 && i <= 40 && isEmpty(inv.getItem(i))) inv.setItem(i, c);
                else leftovers.addAll(inv.addItem(c).values());
            }
            for (ItemStack left : leftovers) p.getWorld().dropItemNaturally(p.getLocation(), left);
        } else {
            ItemStack[] copy = new ItemStack[41];
            for (int i = 0; i < 41; i++) copy[i] = kit.items[i] == null ? null : kit.items[i].clone();
            inv.setContents(copy);
            p.setItemOnCursor(null);
        }

        if (state && kit.health != null) {
            AttributeInstance max = p.getAttribute(Attribute.MAX_HEALTH);
            double cap = max == null ? 20.0 : max.getValue();
            p.setHealth(Math.max(0.5, Math.min(cap, kit.health)));
            if (kit.food != null) p.setFoodLevel(kit.food);
            if (kit.saturation != null) p.setSaturation(kit.saturation);
            if (kit.level != null) p.setLevel(kit.level);
            if (kit.exp != null) p.setExp(Math.max(0f, Math.min(0.9999f, kit.exp)));
            if (kit.effects != null) {
                for (PotionEffect e : p.getActivePotionEffects()) p.removePotionEffect(e.getType());
                p.addPotionEffects(kit.effects);
            }
            p.setFireTicks(0);
        } else if (!add && plugin.getConfig().getBoolean("kits.heal-on-give", true)) {
            AttributeInstance max = p.getAttribute(Attribute.MAX_HEALTH);
            p.setHealth(max == null ? 20.0 : max.getValue());
            p.setFoodLevel(20);
            p.setSaturation(5f);
            p.setFireTicks(0);
        }
        if (!state && !add && kit.level != null) {
            p.setLevel(kit.level);
            if (kit.exp != null) p.setExp(Math.max(0f, Math.min(0.9999f, kit.exp)));
        }
        p.updateInventory();
    }

    private static boolean isEmpty(ItemStack s) { return s == null || s.isEmpty(); }

    // ---------------- custom kits ----------------
    public void saveCustom(Kit kit) {
        custom.put(kit.name.toLowerCase(Locale.ROOT), kit);
        save();
    }

    public boolean deleteCustom(String name) {
        boolean r = custom.remove(name.toLowerCase(Locale.ROOT)) != null;
        if (r) save();
        return r;
    }

    // ---------------- assignments ----------------
    public String assigned(UUID id) { return assigned.get(id); }
    public void assign(UUID id, String kit) {
        if (kit == null) assigned.remove(id); else assigned.put(id, kit.toLowerCase(Locale.ROOT));
        save();
    }
    public Map<UUID, String> assignments() { return Collections.unmodifiableMap(assigned); }

    // ---------------- snapshots ----------------
    public void snapshot(Player p, String label) {
        Kit k = capture(p, "snapshot", "");
        k.label = label + " @ " + LocalTime.now().format(HM);
        Deque<Kit> d = snapshots.computeIfAbsent(p.getUniqueId(), x -> new ArrayDeque<>());
        d.addFirst(k);
        while (d.size() > SNAPSHOT_HISTORY) d.removeLast();
    }

    public int snapshotAll(String label) {
        int n = 0;
        for (Player p : Bukkit.getOnlinePlayers()) {
            snapshot(p, label);
            n++;
        }
        return n;
    }

    /** @param index 1 = most recent */
    public Kit snapshotOf(UUID id, int index) {
        Deque<Kit> d = snapshots.get(id);
        if (d == null || index < 1 || index > d.size()) return null;
        return new ArrayList<>(d).get(index - 1);
    }

    public List<Kit> snapshotsOf(UUID id) {
        Deque<Kit> d = snapshots.get(id);
        return d == null ? List.of() : new ArrayList<>(d);
    }

    // ---------------- io ----------------
    public void load() {
        custom.clear();
        assigned.clear();
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection ks = y.getConfigurationSection("kits");
        if (ks != null) for (String key : ks.getKeys(false)) {
            ConfigurationSection s = ks.getConfigurationSection(key);
            if (s == null) continue;
            try {
                ItemStack[] raw = ItemStack.deserializeItemsFromBytes(Base64.getDecoder().decode(s.getString("items", "")));
                ItemStack[] items = new ItemStack[41];
                for (int i = 0; i < Math.min(41, raw.length); i++) items[i] = raw[i] == null || raw[i].isEmpty() ? null : raw[i];
                Kit k = new Kit(s.getString("name", key), s.getString("description", ""), false, items);
                if (s.contains("level")) k.level = s.getInt("level");
                if (s.contains("exp")) k.exp = (float) s.getDouble("exp");
                custom.put(key.toLowerCase(Locale.ROOT), k);
            } catch (Exception e) {
                plugin.getLogger().warning("Could not load kit '" + key + "': " + e.getMessage());
            }
        }
        ConfigurationSection as = y.getConfigurationSection("assignments");
        if (as != null) for (String key : as.getKeys(false)) {
            try { assigned.put(UUID.fromString(key), as.getString(key)); } catch (IllegalArgumentException ignored) { }
        }
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.options().setHeader(List.of("TakeOne custom kits. Items are stored as binary (keeps durability/enchants exactly). Make kits in-game with /kit save."));
        for (Map.Entry<String, Kit> e : custom.entrySet()) {
            Kit k = e.getValue();
            String p = "kits." + e.getKey() + ".";
            y.set(p + "name", k.name);
            y.set(p + "description", k.description);
            y.set(p + "items", Base64.getEncoder().encodeToString(ItemStack.serializeItemsAsBytes(k.items)));
            if (k.level != null) y.set(p + "level", k.level);
            if (k.exp != null) y.set(p + "exp", (double) k.exp);
        }
        assigned.forEach((id, kit) -> y.set("assignments." + id, kit));
        try {
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("Could not save kits.yml: " + ex.getMessage());
        }
    }
}
