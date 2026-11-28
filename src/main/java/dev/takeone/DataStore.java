package dev.takeone;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Persistent state: roles, crews, marks, take counter. Saved to data.yml. */
public final class DataStore {

    public enum Role { PROTAGONIST, BG }

    public static final class Crew {
        public final String name;
        public NamedTextColor color;
        public boolean friendlyFire;
        public boolean glow = true;

        Crew(String name, NamedTextColor color) {
            this.name = name;
            this.color = color;
        }
    }

    /** A saved spot. World is stored by name so marks survive unloaded worlds. */
    public record Mark(String world, double x, double y, double z, float yaw, float pitch) {
        public Location toLocation() {
            World w = Bukkit.getWorld(world);
            return w == null ? null : new Location(w, x, y, z, yaw, pitch);
        }

        public static Mark of(Location l) {
            return new Mark(l.getWorld().getName(), l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch());
        }
    }

    private final TakeOne plugin;
    private final File file;

    // Concurrent: the glow hider reads roles from the netty thread.
    private final Map<UUID, Role> roles = new ConcurrentHashMap<>();
    private final Map<String, Crew> crews = new LinkedHashMap<>();
    private final Map<UUID, String> crewOf = new HashMap<>();
    private final Map<UUID, String> names = new HashMap<>();
    private final Map<String, Mark> marks = new LinkedHashMap<>();
    private final Map<UUID, String> markOf = new HashMap<>();
    private int takeCounter;

    public DataStore(TakeOne plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "data.yml");
    }

    // ---------- roles ----------
    public Role role(UUID id) { return roles.get(id); }
    public boolean isProtagonist(UUID id) { return roles.get(id) == Role.PROTAGONIST; }
    public boolean isBg(UUID id) { return roles.get(id) == Role.BG; }
    public void setRole(UUID id, String name, Role role) {
        if (role == null) roles.remove(id); else roles.put(id, role);
        remember(id, name);
        save();
    }
    public Map<UUID, Role> roles() { return Collections.unmodifiableMap(roles); }

    // ---------- crews ----------
    public Crew crew(String name) { return name == null ? null : crews.get(name.toLowerCase(Locale.ROOT)); }
    public Collection<Crew> crews() { return Collections.unmodifiableCollection(crews.values()); }
    public Crew createCrew(String name, NamedTextColor color) {
        Crew c = new Crew(name, color);
        crews.put(name.toLowerCase(Locale.ROOT), c);
        save();
        return c;
    }
    public void deleteCrew(Crew crew) {
        crews.remove(crew.name.toLowerCase(Locale.ROOT));
        crewOf.values().removeIf(n -> n.equalsIgnoreCase(crew.name));
        save();
    }
    public Crew crewOf(UUID id) { return crew(crewOf.get(id)); }
    public void setCrew(UUID id, String playerName, Crew crew) {
        if (crew == null) crewOf.remove(id); else crewOf.put(id, crew.name);
        remember(id, playerName);
        save();
    }
    public List<UUID> members(Crew crew) {
        List<UUID> out = new ArrayList<>();
        crewOf.forEach((id, n) -> { if (n.equalsIgnoreCase(crew.name)) out.add(id); });
        return out;
    }

    // ---------- names ----------
    public void remember(UUID id, String name) { if (name != null) names.put(id, name); }
    public String name(UUID id) {
        String n = names.get(id);
        if (n != null) return n;
        String off = Bukkit.getOfflinePlayer(id).getName();
        return off == null ? id.toString().substring(0, 8) : off;
    }

    // ---------- marks ----------
    public Mark mark(String name) { return name == null ? null : marks.get(name.toLowerCase(Locale.ROOT)); }
    public Map<String, Mark> marks() { return Collections.unmodifiableMap(marks); }
    public void setMark(String name, Mark mark) { marks.put(name.toLowerCase(Locale.ROOT), mark); save(); }
    public boolean removeMark(String name) {
        boolean r = marks.remove(name.toLowerCase(Locale.ROOT)) != null;
        markOf.values().removeIf(m -> m.equalsIgnoreCase(name));
        save();
        return r;
    }
    public String markOf(UUID id) { return markOf.get(id); }
    public void assignMark(UUID id, String playerName, String mark) {
        if (mark == null) markOf.remove(id); else markOf.put(id, mark.toLowerCase(Locale.ROOT));
        remember(id, playerName);
        save();
    }
    public Map<UUID, String> markAssignments() { return Collections.unmodifiableMap(markOf); }

    // ---------- takes ----------
    public int takeCounter() { return takeCounter; }
    public int nextTake() { takeCounter++; save(); return takeCounter; }
    public void resetTakes() { takeCounter = 0; save(); }

    // ---------- io ----------
    public void load() {
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        takeCounter = y.getInt("take-counter", 0);

        ConfigurationSection n = y.getConfigurationSection("names");
        if (n != null) for (String k : n.getKeys(false)) uuid(k).ifPresent(id -> names.put(id, n.getString(k)));

        ConfigurationSection r = y.getConfigurationSection("roles");
        if (r != null) for (String k : r.getKeys(false)) {
            try {
                Role role = Role.valueOf(r.getString(k, "").toUpperCase(Locale.ROOT));
                uuid(k).ifPresent(id -> roles.put(id, role));
            } catch (IllegalArgumentException ignored) { }
        }

        ConfigurationSection c = y.getConfigurationSection("crews");
        if (c != null) for (String k : c.getKeys(false)) {
            ConfigurationSection s = c.getConfigurationSection(k);
            if (s == null) continue;
            String name = s.getString("name", k);
            NamedTextColor color = Colors.parse(s.getString("color", "white"));
            Crew crew = new Crew(name, color == null ? NamedTextColor.WHITE : color);
            crew.friendlyFire = s.getBoolean("friendly-fire", false);
            crew.glow = s.getBoolean("glow", true);
            crews.put(name.toLowerCase(Locale.ROOT), crew);
            for (String m : s.getStringList("members")) uuid(m).ifPresent(id -> crewOf.put(id, crew.name));
        }

        ConfigurationSection mk = y.getConfigurationSection("marks");
        if (mk != null) for (String k : mk.getKeys(false)) {
            ConfigurationSection s = mk.getConfigurationSection(k);
            if (s == null) continue;
            marks.put(k.toLowerCase(Locale.ROOT), new Mark(s.getString("world", "world"),
                    s.getDouble("x"), s.getDouble("y"), s.getDouble("z"),
                    (float) s.getDouble("yaw"), (float) s.getDouble("pitch")));
        }

        ConfigurationSection as = y.getConfigurationSection("mark-assignments");
        if (as != null) for (String k : as.getKeys(false)) uuid(k).ifPresent(id -> markOf.put(id, as.getString(k)));
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("take-counter", takeCounter);
        names.forEach((id, n) -> y.set("names." + id, n));
        roles.forEach((id, r) -> y.set("roles." + id, r.name()));
        for (Crew crew : crews.values()) {
            String p = "crews." + crew.name.toLowerCase(Locale.ROOT) + ".";
            y.set(p + "name", crew.name);
            y.set(p + "color", NamedTextColor.NAMES.key(crew.color));
            y.set(p + "friendly-fire", crew.friendlyFire);
            y.set(p + "glow", crew.glow);
            y.set(p + "members", members(crew).stream().map(UUID::toString).toList());
        }
        marks.forEach((k, m) -> {
            String p = "marks." + k + ".";
            y.set(p + "world", m.world());
            y.set(p + "x", m.x());
            y.set(p + "y", m.y());
            y.set(p + "z", m.z());
            y.set(p + "yaw", m.yaw());
            y.set(p + "pitch", m.pitch());
        });
        markOf.forEach((id, m) -> y.set("mark-assignments." + id, m));
        try {
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save data.yml: " + e.getMessage());
        }
    }

    private static Optional<UUID> uuid(String s) {
        try { return Optional.of(UUID.fromString(s)); } catch (IllegalArgumentException e) { return Optional.empty(); }
    }
}
