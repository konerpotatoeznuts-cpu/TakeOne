package dev.takeone;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerToggleSprintEvent;

import java.util.*;

/**
 * Freezes players in place (they can still look around) with a boss bar indicator.
 * Uses both attribute modifiers (smooth on Java AND Bedrock/Geyser) and a move-event backstop.
 */
public final class FreezeManager implements Listener {

    private final TakeOne plugin;
    private final NamespacedKey key;
    private final Set<UUID> frozen = new HashSet<>();
    private BossBar bar;

    FreezeManager(TakeOne plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "freeze");
        rebuildBar();
    }

    void rebuildBar() {
        if (bar != null) for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(bar);
        bar = BossBar.bossBar(
                plugin.mm(plugin.getConfig().getString("freeze.bossbar-text",
                        "<aqua><bold>❄ FROZEN</bold></aqua> <gray>— hold still, don't move</gray>")),
                1f, BossBar.Color.BLUE, BossBar.Overlay.PROGRESS);
        for (Player p : Bukkit.getOnlinePlayers()) if (isFrozen(p)) p.showBossBar(bar);
    }

    public boolean isFrozen(Player p) {
        return frozen.contains(p.getUniqueId());
    }

    public int freeze(Collection<Player> players) {
        int n = 0;
        for (Player p : players) {
            if (frozen.add(p.getUniqueId())) n++;
            apply(p, true, true);
        }
        return n;
    }

    public int unfreeze(Collection<Player> players) {
        int n = 0;
        for (Player p : players) {
            if (frozen.remove(p.getUniqueId())) n++;
            apply(p, false, true);
        }
        return n;
    }

    public int unfreezeAll() {
        List<Player> online = new ArrayList<>();
        for (UUID id : frozen) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) online.add(p);
        }
        int n = frozen.size();
        unfreeze(online);
        frozen.clear();
        return n;
    }

    void shutdown() {
        unfreezeAll();
    }

    private void apply(Player p, boolean on, boolean feedback) {
        modifier(p, Attribute.MOVEMENT_SPEED, on);
        modifier(p, Attribute.JUMP_STRENGTH, on);
        if (on) {
            p.setSprinting(false);
            p.showBossBar(bar);
            if (feedback) sound(p, plugin.getConfig().getString("freeze.sound", "minecraft:block.glass.place"), 0.6f);
        } else {
            p.hideBossBar(bar);
            if (feedback) sound(p, plugin.getConfig().getString("unfreeze.sound", "minecraft:block.note_block.pling"), 1.6f);
        }
    }

    private void modifier(Player p, Attribute attribute, boolean on) {
        AttributeInstance inst = p.getAttribute(attribute);
        if (inst == null) return;
        inst.removeModifier(key);
        if (on) inst.addModifier(new AttributeModifier(key, -1.0, AttributeModifier.Operation.MULTIPLY_SCALAR_1));
    }

    private void sound(Player p, String k, float pitch) {
        if (k == null || k.isBlank()) return;
        try {
            p.playSound(Sound.sound(Key.key(k), Sound.Source.MASTER, 0.8f, pitch));
        } catch (Exception ignored) { }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (!e.hasChangedPosition() || !isFrozen(e.getPlayer())) return;
        Location to = e.getFrom().clone();
        to.setYaw(e.getTo().getYaw());
        to.setPitch(e.getTo().getPitch());
        e.setTo(to);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSprint(PlayerToggleSprintEvent e) {
        if (e.isSprinting() && isFrozen(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        // Attribute modifiers are saved with the player; clean up after crashes, re-apply if still frozen.
        apply(p, isFrozen(p), false);
    }
}
