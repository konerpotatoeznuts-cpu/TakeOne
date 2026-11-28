package dev.takeone;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Crew visuals.
 * <ul>
 *   <li>Java viewers: team-coloured glow (vanilla glowing + scoreboard team colour).</li>
 *   <li>Bedrock viewers: coloured nametag + coloured particles (Bedrock can't render glow).</li>
 *   <li>Protagonists: a separate scoreboard where crew nametags are hidden, and (with PacketEvents)
 *       the glow flag stripped from packets, so their view looks natural on camera.</li>
 * </ul>
 */
public final class TeamDisplay {

    private static final String PREFIX = "takeone_";

    private final TakeOne plugin;
    private final Scoreboard main;
    private final Scoreboard protagonistBoard;
    /** Entity ids of players currently glowing because of a crew. Read by GlowHider on netty threads. */
    private final Set<Integer> glowingIds = ConcurrentHashMap.newKeySet();
    private BukkitTask particleTask;

    TeamDisplay(TakeOne plugin) {
        this.plugin = plugin;
        this.main = Bukkit.getScoreboardManager().getMainScoreboard();
        this.protagonistBoard = Bukkit.getScoreboardManager().getNewScoreboard();
    }

    void start() {
        refreshAll();
        int interval = Math.max(2, plugin.getConfig().getInt("bedrock.particle-interval-ticks", 10));
        particleTask = Bukkit.getScheduler().runTaskTimer(plugin, this::bedrockParticles, interval, interval);
    }

    void shutdown() {
        if (particleTask != null) particleTask.cancel();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (glowingIds.contains(p.getEntityId())) p.setGlowing(false);
            if (p.getScoreboard() == protagonistBoard) p.setScoreboard(main);
        }
        glowingIds.clear();
    }

    public boolean isCrewGlowing(int entityId) {
        return glowingIds.contains(entityId);
    }

    /** Rebuild teams, scoreboards and glow for everyone. Call after any role/crew change. */
    public void refreshAll() {
        syncTeams(main, false);
        syncTeams(protagonistBoard, true);
        for (Player p : Bukkit.getOnlinePlayers()) refresh(p);
    }

    /** Re-apply board + glow for a single player (e.g. on join). */
    public void refresh(Player p) {
        DataStore data = plugin.data();
        boolean prot = data.isProtagonist(p.getUniqueId());
        if (prot && p.getScoreboard() != protagonistBoard) {
            p.setScoreboard(protagonistBoard);
        } else if (!prot && p.getScoreboard() == protagonistBoard) {
            p.setScoreboard(main);
        }

        DataStore.Crew crew = data.crewOf(p.getUniqueId());
        boolean shouldGlow = crew != null && crew.glow;
        boolean was = glowingIds.contains(p.getEntityId());
        if (shouldGlow) {
            glowingIds.add(p.getEntityId());
            p.setGlowing(true);
        } else if (was) {
            glowingIds.remove(p.getEntityId());
            p.setGlowing(false);
        }
    }

    /** Forget a player's entity id (it changes on rejoin/respawn across worlds). */
    void forget(Player p) {
        glowingIds.remove(p.getEntityId());
    }

    /**
     * Force every glowing player's metadata to be re-sent, so a new protagonist stops
     * seeing glow immediately (and an ex-protagonist starts seeing it again).
     */
    public void resendGlow() {
        List<Player> glowing = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (glowingIds.contains(p.getEntityId())) {
                p.setGlowing(false);
                glowing.add(p);
            }
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            for (Player p : glowing) if (p.isOnline() && glowingIds.contains(p.getEntityId())) p.setGlowing(true);
        }, 2L);
    }

    private void syncTeams(Scoreboard board, boolean forProtagonist) {
        DataStore data = plugin.data();
        Set<String> wanted = new HashSet<>();
        boolean showPrefix = plugin.getConfig().getBoolean("crews.nametag-prefix", true);

        for (DataStore.Crew crew : data.crews()) {
            String teamName = PREFIX + crew.name.toLowerCase(Locale.ROOT);
            wanted.add(teamName);
            Team team = board.getTeam(teamName);
            if (team == null) team = board.registerNewTeam(teamName);

            team.color(crew.color);
            team.setAllowFriendlyFire(crew.friendlyFire);
            team.setCanSeeFriendlyInvisibles(false);
            team.prefix(showPrefix && !forProtagonist
                    ? Component.text("[" + crew.name + "] ", crew.color)
                    : Component.empty());
            team.setOption(Team.Option.NAME_TAG_VISIBILITY,
                    forProtagonist ? Team.OptionStatus.NEVER : Team.OptionStatus.ALWAYS);
            team.setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.ALWAYS);

            Set<String> members = new HashSet<>();
            for (UUID id : data.members(crew)) members.add(data.name(id));
            for (String entry : new HashSet<>(team.getEntries())) {
                if (!members.contains(entry)) team.removeEntry(entry);
            }
            for (String m : members) if (!team.hasEntry(m)) team.addEntry(m);
        }

        for (Team t : new HashSet<>(board.getTeams())) {
            if (t.getName().startsWith(PREFIX) && !wanted.contains(t.getName())) t.unregister();
        }
    }

    /** Bedrock viewers (not protagonists) see coloured dust rings around crew members. */
    private void bedrockParticles() {
        if (!plugin.getConfig().getBoolean("bedrock.particles", true)) return;
        double range = plugin.getConfig().getDouble("bedrock.particle-range", 48);
        double rangeSq = range * range;
        DataStore data = plugin.data();

        List<Player> sources = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (glowingIds.contains(p.getEntityId()) && p.getGameMode() != GameMode.SPECTATOR) sources.add(p);
        }
        if (sources.isEmpty()) return;

        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (data.isProtagonist(viewer.getUniqueId())) continue;
            if (!plugin.bedrock().isBedrock(viewer)) continue;
            for (Player src : sources) {
                if (src == viewer || src.getWorld() != viewer.getWorld()) continue;
                if (src.getLocation().distanceSquared(viewer.getLocation()) > rangeSq) continue;
                if (!viewer.canSee(src)) continue;
                DataStore.Crew crew = data.crewOf(src.getUniqueId());
                if (crew == null) continue;
                ring(viewer, src.getLocation(), crew.color);
            }
        }
    }

    private void ring(Player viewer, Location base, NamedTextColor color) {
        Particle.DustOptions dust = new Particle.DustOptions(Color.fromRGB(color.value()), 1.0f);
        double t = (System.currentTimeMillis() % 2000L) / 2000.0 * Math.PI * 2;
        for (int i = 0; i < 6; i++) {
            double a = t + i * Math.PI / 3;
            Location l = base.clone().add(Math.cos(a) * 0.6, 1.0 + 0.15 * Math.sin(a * 2), Math.sin(a) * 0.6);
            viewer.spawnParticle(Particle.DUST, l, 1, 0, 0, 0, 0, dust);
        }
        viewer.spawnParticle(Particle.DUST, base.clone().add(0, 2.3, 0), 1, 0, 0, 0, 0, dust);
    }
}
