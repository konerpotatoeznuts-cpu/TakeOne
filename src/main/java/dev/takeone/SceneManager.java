package dev.takeone;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.sound.SoundStop;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.*;

/**
 * Scenes = a timeline of actions at given seconds. Built in-game with /scene commands,
 * saved to scenes.yml. Triggers: command, record-start, record-stop, every:&lt;sec&gt;,
 * mark:&lt;mark&gt;:&lt;radius&gt; (when an actor walks onto a mark).
 */
public final class SceneManager {

    public record Step(double at, String action) { }

    public static final class Scene {
        public final String name;
        public final List<Step> steps = new ArrayList<>();
        public final List<String> triggers = new ArrayList<>();

        Scene(String name) { this.name = name; }

        void sort() { steps.sort(Comparator.comparingDouble(Step::at)); }

        public double length() { return steps.isEmpty() ? 0 : steps.get(steps.size() - 1).at(); }
    }

    public static final List<String> ACTIONS = List.of(
            "say", "subtitle", "title", "sound", "stopsound", "cue", "freeze", "unfreeze",
            "places", "command", "record", "chat", "kit", "retake", "restock", "rewind");

    private final TakeOne plugin;
    private final File file;
    private final Map<String, Scene> scenes = new LinkedHashMap<>();
    private final Map<String, List<BukkitTask>> running = new HashMap<>();
    private final List<BukkitTask> triggerTasks = new ArrayList<>();
    /** mark-trigger edge detection: "scene|trigger" -> someone was inside last check */
    private final Map<String, Boolean> inside = new HashMap<>();
    /** /scene capture clocks: sender name + scene -> start millis */
    private final Map<String, Long> captures = new HashMap<>();

    SceneManager(TakeOne plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "scenes.yml");
    }

    // ---------------- data ----------------
    public Scene get(String name) { return name == null ? null : scenes.get(name.toLowerCase(Locale.ROOT)); }
    public Collection<Scene> all() { return Collections.unmodifiableCollection(scenes.values()); }

    public Scene create(String name) {
        Scene s = new Scene(name);
        scenes.put(name.toLowerCase(Locale.ROOT), s);
        save();
        return s;
    }

    public void delete(Scene s) {
        stop(s);
        scenes.remove(s.name.toLowerCase(Locale.ROOT));
        save();
        restartTriggers();
    }

    public void addStep(Scene s, double at, String action) {
        s.steps.add(new Step(at, action));
        s.sort();
        save();
    }

    public void startCapture(CommandSender who, Scene s) {
        captures.put(who.getName() + "|" + s.name.toLowerCase(Locale.ROOT), System.currentTimeMillis());
    }

    /** Seconds since /scene capture, or -1 if not capturing. */
    public double captureTime(CommandSender who, Scene s) {
        Long t = captures.get(who.getName() + "|" + s.name.toLowerCase(Locale.ROOT));
        return t == null ? -1 : Math.round((System.currentTimeMillis() - t) / 100.0) / 10.0;
    }

    public void load() {
        scenes.clear();
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = y.getConfigurationSection("scenes");
        if (root == null) return;
        for (String k : root.getKeys(false)) {
            ConfigurationSection sec = root.getConfigurationSection(k);
            if (sec == null) continue;
            Scene s = new Scene(sec.getString("name", k));
            for (String line : sec.getStringList("steps")) {
                int bar = line.indexOf('|');
                if (bar < 0) continue;
                try {
                    s.steps.add(new Step(Double.parseDouble(line.substring(0, bar).trim()), line.substring(bar + 1).trim()));
                } catch (NumberFormatException ignored) { }
            }
            s.triggers.addAll(sec.getStringList("triggers"));
            s.sort();
            scenes.put(s.name.toLowerCase(Locale.ROOT), s);
        }
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.options().setHeader(List.of(
                "TakeOne scenes. Each step is \"<seconds>|<action>\". Edit in-game with /scene, or here then /takeone reload."));
        for (Scene s : scenes.values()) {
            String p = "scenes." + s.name.toLowerCase(Locale.ROOT) + ".";
            y.set(p + "name", s.name);
            y.set(p + "steps", s.steps.stream().map(st -> trim(st.at()) + "|" + st.action()).toList());
            y.set(p + "triggers", s.triggers);
        }
        try {
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save scenes.yml: " + e.getMessage());
        }
    }

    static String trim(double d) {
        return d == Math.floor(d) ? String.valueOf((long) d) : String.valueOf(d);
    }

    // ---------------- playback ----------------
    public boolean isRunning(Scene s) {
        List<BukkitTask> l = running.get(s.name.toLowerCase(Locale.ROOT));
        return l != null && l.stream().anyMatch(t -> !t.isCancelled() && Bukkit.getScheduler().isQueued(t.getTaskId()));
    }

    public void play(Scene s) {
        stop(s);
        List<BukkitTask> tasks = new ArrayList<>();
        for (Step step : s.steps) {
            long ticks = Math.max(0, Math.round(step.at() * 20));
            tasks.add(Bukkit.getScheduler().runTaskLater(plugin, () -> run(s, step.action()), ticks));
        }
        running.put(s.name.toLowerCase(Locale.ROOT), tasks);
        plugin.recording().logEvent("SCENE " + s.name + " started");
    }

    public void stop(Scene s) {
        List<BukkitTask> l = running.remove(s.name.toLowerCase(Locale.ROOT));
        if (l != null) l.forEach(BukkitTask::cancel);
    }

    public void stopAll() {
        running.values().forEach(l -> l.forEach(BukkitTask::cancel));
        running.clear();
        triggerTasks.forEach(BukkitTask::cancel);
        triggerTasks.clear();
    }

    /** Fire scenes with a matching simple trigger ("record-start", "record-stop"). */
    public void fire(String trigger) {
        for (Scene s : scenes.values()) {
            if (s.triggers.stream().anyMatch(t -> t.equalsIgnoreCase(trigger))) play(s);
        }
    }

    /** Validate an action string; returns an error message or null if OK. */
    public String validate(String action) {
        String[] a = action.trim().split("\\s+", 2);
        String verb = a[0].toLowerCase(Locale.ROOT);
        String rest = a.length > 1 ? a[1] : "";
        if (!ACTIONS.contains(verb)) return "Unknown action '" + a[0] + "'. Try: " + String.join(", ", ACTIONS);
        switch (verb) {
            case "say", "cue" -> { if (rest.split("\\s+", 2).length < 2) return verb + " needs: <" + (verb.equals("say") ? "speaker" : "target") + "> <text>"; }
            case "sound" -> {
                if (rest.isBlank()) return "sound needs: <sound key> [volume] [pitch]";
                try { Key.key(rest.split("\\s+")[0]); } catch (Exception e) { return "Bad sound key: " + rest.split("\\s+")[0]; }
            }
            case "record" -> { if (!rest.matches("(?i)(start|stop|mark.*)")) return "record needs: start | stop | mark <note>"; }
            case "freeze", "unfreeze" -> { if (rest.isBlank()) return verb + " needs a target (all, bg, a crew, a player)"; }
            case "subtitle", "title", "command", "chat" -> { if (rest.isBlank()) return verb + " needs text"; }
            case "kit" -> {
                String[] p = rest.split("\\s+");
                if (rest.isBlank() || p.length < 2) return "kit needs: <kit> <target>";
                if (plugin.kits().get(p[0]) == null) return "Unknown kit: " + p[0];
            }
            default -> { }
        }
        return null;
    }

    private void run(Scene scene, String action) {
        String[] a = action.trim().split("\\s+", 2);
        String verb = a[0].toLowerCase(Locale.ROOT);
        String rest = a.length > 1 ? a[1] : "";
        CommandSender console = Bukkit.getConsoleSender();
        try {
            switch (verb) {
                case "say" -> {
                    String[] p = rest.split("\\s+", 2);
                    String speaker = p[0].replace('_', ' ');
                    String text = p.length > 1 ? p[1] : "";
                    String chatFmt = plugin.getConfig().getString("scenes.dialogue-chat-format",
                            "<gold><speaker></gold><dark_gray>:</dark_gray> <white><text>");
                    String subFmt = plugin.getConfig().getString("scenes.dialogue-subtitle-format",
                            "<yellow><speaker>:</yellow> <white><text>");
                    Component chat = plugin.mm(chatFmt.replace("<speaker>", speaker).replace("<text>", text));
                    Component sub = plugin.mm(subFmt.replace("<speaker>", speaker).replace("<text>", text));
                    for (Player pl : Bukkit.getOnlinePlayers()) {
                        if (plugin.getConfig().getBoolean("scenes.dialogue-in-chat", true)) pl.sendMessage(chat);
                        if (plugin.getConfig().getBoolean("scenes.dialogue-as-subtitle", true)) pl.sendActionBar(sub);
                    }
                    plugin.recording().logEvent("SAY " + speaker + ": " + text);
                }
                case "subtitle" -> Bukkit.getOnlinePlayers().forEach(pl -> pl.sendActionBar(plugin.mm(rest)));
                case "chat" -> Bukkit.getOnlinePlayers().forEach(pl -> pl.sendMessage(plugin.mm(rest)));
                case "title" -> {
                    String[] p = rest.split("\\|", 2);
                    Title t = Title.title(plugin.mm(p[0].trim()), p.length > 1 ? plugin.mm(p[1].trim()) : Component.empty(),
                            Title.Times.times(Duration.ofMillis(400), Duration.ofSeconds(3), Duration.ofMillis(600)));
                    Bukkit.getOnlinePlayers().forEach(pl -> pl.showTitle(t));
                }
                case "sound" -> {
                    String[] p = rest.split("\\s+");
                    float vol = p.length > 1 ? Float.parseFloat(p[1]) : 1f;
                    float pitch = p.length > 2 ? Float.parseFloat(p[2]) : 1f;
                    Sound snd = Sound.sound(Key.key(p[0]), Sound.Source.MASTER, vol, pitch);
                    Bukkit.getOnlinePlayers().forEach(pl -> pl.playSound(snd));
                    plugin.recording().logEvent("SOUND " + p[0]);
                }
                case "stopsound" -> {
                    SoundStop stop = rest.isBlank() ? SoundStop.all() : SoundStop.named(Key.key(rest.trim()));
                    Bukkit.getOnlinePlayers().forEach(pl -> pl.stopSound(stop));
                }
                case "cue" -> {
                    String[] p = rest.split("\\s+", 2);
                    List<Player> targets = plugin.targets().resolve(p[0]);
                    if (targets != null) Commands.sendCue(plugin, targets, p.length > 1 ? p[1] : "");
                }
                case "freeze" -> {
                    List<Player> t = plugin.targets().resolve(rest.trim());
                    if (t != null) plugin.freeze().freeze(t);
                }
                case "unfreeze" -> {
                    if (rest.trim().equalsIgnoreCase("all")) plugin.freeze().unfreezeAll();
                    else {
                        List<Player> t = plugin.targets().resolve(rest.trim());
                        if (t != null) plugin.freeze().unfreeze(t);
                    }
                }
                case "kit" -> {
                    String[] p = rest.trim().split("\\s+");
                    KitManager.Kit kit = plugin.kits().get(p[0]);
                    List<Player> t = p.length > 1 ? plugin.targets().resolve(p[1]) : null;
                    if (kit != null && t != null) for (Player pl : t) plugin.kits().apply(pl, kit, false, false);
                }
                case "retake" -> Commands.retake(plugin, console, rest.isBlank() ? "everyone" : rest.trim(), 1);
                case "rewind" -> plugin.rewind().rewind(console, 1);
                case "restock" -> Commands.restock(plugin, console, rest.isBlank() ? "all" : rest.trim());
                case "places" -> Commands.places(plugin, console, rest.isBlank() ? "all" : rest.trim());
                case "command" -> Bukkit.dispatchCommand(console, rest.startsWith("/") ? rest.substring(1) : rest);
                case "record" -> {
                    String r = rest.trim().toLowerCase(Locale.ROOT);
                    if (r.equals("start")) plugin.recording().start(console, plugin.getConfig().getInt("recording.countdown", 3));
                    else if (r.equals("stop")) plugin.recording().stop(console);
                    else if (r.startsWith("mark")) plugin.recording().mark(console, rest.trim().substring(4).trim());
                }
                default -> plugin.getLogger().warning("Scene " + scene.name + ": unknown action '" + action + "'");
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Scene " + scene.name + ": action '" + action + "' failed: " + e.getMessage());
        }
    }

    // ---------------- triggers ----------------
    public String validateTrigger(String t) {
        String l = t.toLowerCase(Locale.ROOT);
        if (l.equals("record-start") || l.equals("record-stop")) return null;
        if (l.startsWith("every:")) {
            try {
                if (Double.parseDouble(l.substring(6)) < 1) return "every: needs at least 1 second";
                return null;
            } catch (NumberFormatException e) { return "Use every:<seconds>, e.g. every:300"; }
        }
        if (l.startsWith("mark:")) {
            String[] p = t.split(":");
            if (p.length < 2 || plugin.data().mark(p[1]) == null) return "Unknown mark. Use mark:<mark>[:radius]";
            if (p.length > 2) try { Double.parseDouble(p[2]); } catch (NumberFormatException e) { return "Bad radius"; }
            return null;
        }
        return "Triggers: record-start, record-stop, every:<seconds>, mark:<mark>[:radius]";
    }

    public void startTriggers() {
        // repeating timers
        for (Scene s : scenes.values()) {
            for (String t : s.triggers) {
                if (!t.toLowerCase(Locale.ROOT).startsWith("every:")) continue;
                try {
                    long ticks = Math.max(20, Math.round(Double.parseDouble(t.substring(6)) * 20));
                    triggerTasks.add(Bukkit.getScheduler().runTaskTimer(plugin, () -> play(s), ticks, ticks));
                } catch (NumberFormatException ignored) { }
            }
        }
        // mark proximity checker (player event trigger)
        triggerTasks.add(Bukkit.getScheduler().runTaskTimer(plugin, this::checkMarks, 10L, 5L));
    }

    public void restartTriggers() {
        triggerTasks.forEach(BukkitTask::cancel);
        triggerTasks.clear();
        inside.clear();
        startTriggers();
    }

    private void checkMarks() {
        DataStore data = plugin.data();
        for (Scene s : scenes.values()) {
            for (String t : s.triggers) {
                if (!t.toLowerCase(Locale.ROOT).startsWith("mark:")) continue;
                String[] p = t.split(":");
                DataStore.Mark mark = data.mark(p.length > 1 ? p[1] : null);
                if (mark == null) continue;
                Location loc = mark.toLocation();
                if (loc == null) continue;
                double r = 2.0;
                if (p.length > 2) try { r = Double.parseDouble(p[2]); } catch (NumberFormatException ignored) { }
                double rSq = r * r;
                boolean any = false;
                for (Player pl : loc.getWorld().getPlayers()) {
                    if (pl.getGameMode() == GameMode.SPECTATOR) continue;
                    if (data.role(pl.getUniqueId()) == null && data.crewOf(pl.getUniqueId()) == null) continue;
                    if (pl.getLocation().distanceSquared(loc) <= rSq) { any = true; break; }
                }
                String key = s.name + "|" + t;
                boolean was = inside.getOrDefault(key, false);
                inside.put(key, any);
                if (any && !was && !isRunning(s)) play(s);
            }
        }
    }
}
