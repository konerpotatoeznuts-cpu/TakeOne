package dev.takeone;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.*;

/**
 * Resolves a target word into online players.
 * <pre>
 *   all          everyone except protagonists
 *   everyone     literally everyone online
 *   bg           players with the background role
 *   protagonist  players with the protagonist role
 *   &lt;crew&gt;       members of that crew
 *   &lt;player&gt;     a single player
 * </pre>
 */
public final class Targets {

    private final TakeOne plugin;

    Targets(TakeOne plugin) {
        this.plugin = plugin;
    }

    /** @return players, or null if the word matched nothing at all. */
    public List<Player> resolve(String word) {
        DataStore data = plugin.data();
        String w = word.toLowerCase(Locale.ROOT);
        List<Player> out = new ArrayList<>();
        switch (w) {
            case "all" -> {
                for (Player p : Bukkit.getOnlinePlayers()) if (!data.isProtagonist(p.getUniqueId())) out.add(p);
                return out;
            }
            case "everyone", "*" -> {
                out.addAll(Bukkit.getOnlinePlayers());
                return out;
            }
            case "bg", "background", "background_character" -> {
                for (Player p : Bukkit.getOnlinePlayers()) if (data.isBg(p.getUniqueId())) out.add(p);
                return out;
            }
            case "protagonist", "protagonists" -> {
                for (Player p : Bukkit.getOnlinePlayers()) if (data.isProtagonist(p.getUniqueId())) out.add(p);
                return out;
            }
            default -> { }
        }
        DataStore.Crew crew = data.crew(word);
        if (crew != null) {
            for (UUID id : data.members(crew)) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) out.add(p);
            }
            return out;
        }
        Player p = Bukkit.getPlayerExact(word);
        if (p != null) return List.of(p);
        return null;
    }

    public List<String> suggestions() {
        List<String> s = new ArrayList<>(List.of("all", "everyone", "bg", "protagonist"));
        for (DataStore.Crew c : plugin.data().crews()) s.add(c.name);
        for (Player p : Bukkit.getOnlinePlayers()) s.add(p.getName());
        return s;
    }
}
