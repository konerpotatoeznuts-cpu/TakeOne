package dev.takeone;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * TakeOne — tools for filming scripted SMP videos.
 */
public final class TakeOne extends JavaPlugin {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private DataStore data;
    private Bedrock bedrock;
    private TeamDisplay display;
    private FreezeManager freeze;
    private RecordingManager recording;
    private SceneManager scenes;
    private Targets targets;
    private KitManager kits;
    private KitPreview kitPreview;
    private WorldRewind rewind;
    private boolean glowHiderActive;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        data = new DataStore(this);
        data.load();
        bedrock = new Bedrock(getLogger());
        targets = new Targets(this);
        display = new TeamDisplay(this);
        freeze = new FreezeManager(this);
        recording = new RecordingManager(this);
        scenes = new SceneManager(this);
        scenes.load();
        kits = new KitManager(this);
        kits.load();
        kitPreview = new KitPreview(this);
        rewind = new WorldRewind(this);

        getServer().getPluginManager().registerEvents(new Listeners(this), this);
        getServer().getPluginManager().registerEvents(freeze, this);
        getServer().getPluginManager().registerEvents(kitPreview, this);
        getServer().getPluginManager().registerEvents(rewind, this);

        Commands commands = new Commands(this);
        for (String name : new String[]{"role", "crew", "freeze", "unfreeze", "recording",
                "cue", "mark", "places", "scene", "kit", "retake", "takeone"}) {
            PluginCommand cmd = getCommand(name);
            if (cmd != null) {
                cmd.setExecutor(commands);
                cmd.setTabCompleter(commands);
            }
        }

        if (getServer().getPluginManager().getPlugin("packetevents") != null) {
            try {
                new GlowHider(this).register();
                new QuietCommands(this).register();
                glowHiderActive = true;
                getLogger().info("PacketEvents found: protagonists won't see crew glow or vanilla command spam.");
            } catch (Throwable t) {
                getLogger().warning("PacketEvents found but the glow hider failed to start: " + t);
            }
        } else {
            getLogger().warning("PacketEvents is not installed. Crew glow will work, but protagonists "
                    + "will ALSO see it. Install PacketEvents to hide glow from protagonists.");
        }

        display.start();
        scenes.startTriggers();
    }

    @Override
    public void onDisable() {
        if (scenes != null) {
            scenes.stopAll();
            scenes.save();
        }
        if (recording != null) recording.shutdown();
        if (freeze != null) freeze.shutdown();
        if (display != null) display.shutdown();
        if (rewind != null) rewind.shutdown();
        if (kits != null) kits.save();
        if (data != null) data.save();
    }

    public void reload() {
        reloadConfig();
        scenes.stopAll();
        scenes.load();
        scenes.startTriggers();
        kits.load();
        display.refreshAll();
    }

    /** Directors: console, takeone.director permission, or any protagonist. */
    public boolean isDirector(CommandSender sender) {
        if (!(sender instanceof Player p)) return true;
        if (p.hasPermission("takeone.director")) return true;
        return getConfig().getBoolean("protagonists-are-directors", true) && data.isProtagonist(p.getUniqueId());
    }

    public Component mm(String miniMessage) {
        return MM.deserialize(miniMessage);
    }

    public void msg(CommandSender to, String miniMessage) {
        // Protagonists don't get "it worked" messages (they'd end up in the recording) — just a soft sound.
        if (to instanceof Player p && quietFor(p) && isSuccess(miniMessage)) {
            successPing(p);
            return;
        }
        to.sendMessage(MM.deserialize(getConfig().getString("messages.prefix",
                "<dark_gray>[<red>●</red> <white>TakeOne</white>]</dark_gray> ") + miniMessage));
    }

    /** Status pop-ups (action bar) that protagonists shouldn't get on screen while quiet mode is on. */
    public void notify(Player p, Component actionBar) {
        if (quietFor(p)) return;
        p.sendActionBar(actionBar);
    }

    public boolean quietFor(Player p) {
        return getConfig().getBoolean("protagonist.quiet-commands", true) && data.isProtagonist(p.getUniqueId());
    }

    /** TakeOne convention: confirmations start green/yellow (or the freeze/take lines); errors start red. */
    private static boolean isSuccess(String mm) {
        return mm.startsWith("<green>") || mm.startsWith("<yellow>") || mm.startsWith("<aqua>❄") || mm.startsWith("<red>● Take");
    }

    private final java.util.Map<java.util.UUID, Long> lastPing = new java.util.concurrent.ConcurrentHashMap<>();

    /** Soft "done" click for a protagonist, at most once every 250ms. */
    public void successPing(Player p) {
        long now = System.currentTimeMillis();
        Long last = lastPing.get(p.getUniqueId());
        if (last != null && now - last < 250) return;
        lastPing.put(p.getUniqueId(), now);
        String key = getConfig().getString("protagonist.success-sound", "minecraft:ui.button.click");
        if (key == null || key.isBlank()) return;
        try {
            p.playSound(net.kyori.adventure.sound.Sound.sound(net.kyori.adventure.key.Key.key(key),
                    net.kyori.adventure.sound.Sound.Source.MASTER,
                    (float) getConfig().getDouble("protagonist.success-sound-volume", 0.25), 1.4f));
        } catch (Exception ignored) { }
    }

    public static String esc(String s) {
        return MM.escapeTags(s);
    }

    public DataStore data() { return data; }
    public Bedrock bedrock() { return bedrock; }
    public TeamDisplay display() { return display; }
    public FreezeManager freeze() { return freeze; }
    public RecordingManager recording() { return recording; }
    public SceneManager scenes() { return scenes; }
    public Targets targets() { return targets; }
    public KitManager kits() { return kits; }
    public KitPreview kitPreview() { return kitPreview; }
    public WorldRewind rewind() { return rewind; }
    public boolean glowHiderActive() { return glowHiderActive; }

    public static void sync(Runnable r) {
        Bukkit.getScheduler().runTask(JavaPlugin.getPlugin(TakeOne.class), r);
    }
}
