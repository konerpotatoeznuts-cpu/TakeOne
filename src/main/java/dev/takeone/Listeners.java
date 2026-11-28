package dev.takeone;

import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

final class Listeners implements Listener {

    private final TakeOne plugin;

    Listeners(TakeOne plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        plugin.data().remember(p.getUniqueId(), p.getName());
        // one tick later so other plugins setting scoreboards on join don't override us
        TakeOne.sync(() -> {
            if (!p.isOnline()) return;
            plugin.display().refreshAll();
            plugin.recording().refreshViewers();
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.display().forget(e.getPlayer());
    }

    /** Crew friendly-fire toggle (backs up the vanilla team rule, incl. projectiles). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        Player attacker = null;
        Entity d = e.getDamager();
        if (d instanceof Player p) attacker = p;
        else if (d instanceof Projectile proj && proj.getShooter() instanceof Player p) attacker = p;
        if (attacker == null || attacker == victim) return;

        DataStore.Crew a = plugin.data().crewOf(attacker.getUniqueId());
        DataStore.Crew v = plugin.data().crewOf(victim.getUniqueId());
        if (a != null && a == v && !a.friendlyFire) e.setCancelled(true);
    }

    /** While recording, keep chat off the protagonist's screen so takes stay clean. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        if (!plugin.recording().isRecording()) return;
        if (!plugin.getConfig().getBoolean("recording.hide-chat-from-protagonist", false)) return;
        e.viewers().removeIf(a -> a instanceof Player p
                && p != e.getPlayer()
                && plugin.data().isProtagonist(p.getUniqueId()));
    }
}
