package dev.takeone;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * /recording start|stop|mark — countdown, "● RECORDING" boss bar for everyone who isn't a
 * protagonist, take counter, and a timestamped take log (plugins/TakeOne/takes.log).
 */
public final class RecordingManager {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final TakeOne plugin;
    private final File logFile;
    private final Deque<String> recentLog = new ArrayDeque<>();
    private final BossBar bar = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);

    private boolean recording;
    private boolean countingDown;
    private long startMillis;
    private int take;
    private BukkitTask countdownTask;
    private BukkitTask tickTask;

    RecordingManager(TakeOne plugin) {
        this.plugin = plugin;
        this.logFile = new File(plugin.getDataFolder(), "takes.log");
    }

    public boolean isRecording() { return recording; }
    public boolean isBusy() { return recording || countingDown; }
    public int currentTake() { return take; }

    public long elapsedMillis() {
        return recording ? System.currentTimeMillis() - startMillis : 0;
    }

    public void start(CommandSender who, int countdown) {
        if (isBusy()) {
            plugin.msg(who, "<red>Already recording (take " + take + "). Use /recording stop first.");
            return;
        }
        take = plugin.data().nextTake();
        countingDown = true;
        if (plugin.getConfig().getBoolean("kits.snapshot-on-record", true)) {
            plugin.kits().snapshotAll("take " + take);
        }
        plugin.rewind().begin("start of take " + take);
        String by = who.getName();

        if (countdown <= 0) {
            begin(by);
            return;
        }
        final int[] left = {countdown};
        countdownTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (left[0] <= 0) {
                countdownTask.cancel();
                countdownTask = null;
                for (Player p : audience()) {
                    p.showTitle(Title.title(plugin.mm(plugin.getConfig().getString("recording.action-text", "<red><bold>ACTION!")),
                            Component.empty(), Title.Times.times(Duration.ZERO, Duration.ofMillis(800), Duration.ofMillis(300))));
                    sound(p, "minecraft:block.note_block.bell", 1.4f);
                }
                begin(by);
                return;
            }
            for (Player p : audience()) {
                p.showTitle(Title.title(plugin.mm("<white><bold>" + left[0]),
                        plugin.mm("<gray>Take " + take + " — get ready"),
                        Title.Times.times(Duration.ZERO, Duration.ofMillis(900), Duration.ofMillis(100))));
                sound(p, "minecraft:block.note_block.hat", 1.0f);
            }
            left[0]--;
        }, 0L, 20L);
    }

    private void begin(String by) {
        countingDown = false;
        recording = true;
        startMillis = System.currentTimeMillis();
        updateBar();
        refreshViewers();
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::updateBar, 20L, 20L);
        log("TAKE " + take + " START (by " + by + ")");
        plugin.scenes().fire("record-start");
    }

    public void stop(CommandSender who) {
        if (countingDown) {
            if (countdownTask != null) countdownTask.cancel();
            countdownTask = null;
            countingDown = false;
            log("TAKE " + take + " CANCELLED during countdown (by " + who.getName() + ")");
            plugin.msg(who, "<yellow>Countdown cancelled.");
            return;
        }
        if (!recording) {
            plugin.msg(who, "<red>Not recording.");
            return;
        }
        long dur = elapsedMillis();
        end();
        log("TAKE " + take + " STOP at " + clock(dur) + " (by " + who.getName() + ")");
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (plugin.data().isProtagonist(p.getUniqueId())) continue;
            p.sendActionBar(plugin.mm("<gray>■ Cut! Take " + take + " — " + clock(dur)));
        }
        plugin.scenes().fire("record-stop");
    }

    private void end() {
        recording = false;
        if (tickTask != null) tickTask.cancel();
        tickTask = null;
        for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(bar);
    }

    public void mark(CommandSender who, String note) {
        if (!recording) {
            plugin.msg(who, "<red>Not recording.");
            return;
        }
        String line = "TAKE " + take + " MARK " + clock(elapsedMillis()) + " — " + note + " (by " + who.getName() + ")";
        log(line);
        plugin.msg(who, "<green>Marked at <white>" + clock(elapsedMillis()) + "</white>.");
    }

    /** Dialogue lines etc. get logged against the timeline while recording. */
    public void logEvent(String what) {
        if (recording) log("TAKE " + take + " @" + clock(elapsedMillis()) + " " + what);
    }

    public List<String> recent(int n) {
        List<String> all = new ArrayList<>(recentLog);
        return all.subList(Math.max(0, all.size() - n), all.size());
    }

    void shutdown() {
        if (countdownTask != null) countdownTask.cancel();
        if (recording) {
            log("TAKE " + take + " STOP at " + clock(elapsedMillis()) + " (server shutdown)");
            end();
        }
    }

    /** Who sees the recording bar/countdown: everyone except protagonists. */
    private List<Player> audience() {
        List<Player> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) if (!plugin.data().isProtagonist(p.getUniqueId())) out.add(p);
        return out;
    }

    /** Call after roles change or a player joins. */
    public void refreshViewers() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (recording && !plugin.data().isProtagonist(p.getUniqueId())) p.showBossBar(bar);
            else p.hideBossBar(bar);
        }
    }

    private void updateBar() {
        String text = plugin.getConfig().getString("recording.bossbar-text",
                "<red><bold>● RECORDING</bold></red> <gray>| Take <white><take></white> | <white><time></white>");
        bar.name(plugin.mm(text.replace("<take>", String.valueOf(take)).replace("<time>", clock(elapsedMillis()))));
        // gentle pulse so it's noticeable
        bar.progress((System.currentTimeMillis() / 1000L) % 2 == 0 ? 1f : 0.98f);
    }

    public static String clock(long millis) {
        long s = millis / 1000;
        return String.format("%02d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60);
    }

    private void sound(Player p, String k, float pitch) {
        try {
            p.playSound(Sound.sound(Key.key(k), Sound.Source.MASTER, 0.8f, pitch));
        } catch (Exception ignored) { }
    }

    private void log(String line) {
        String full = "[" + LocalDateTime.now().format(TS) + "] " + line;
        recentLog.addLast(full);
        while (recentLog.size() > 100) recentLog.removeFirst();
        plugin.getLogger().info(line);
        try (PrintWriter w = new PrintWriter(new FileWriter(logFile, true))) {
            w.println(full);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not write takes.log: " + e.getMessage());
        }
    }
}
