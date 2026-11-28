package dev.takeone;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.*;

final class Commands implements TabExecutor {

    private final TakeOne plugin;

    Commands(TakeOne plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        String name = cmd.getName().toLowerCase(Locale.ROOT);
        if (!plugin.isDirector(s)) {
            plugin.msg(s, "<red>Only directors and protagonists can use this.");
            return true;
        }
        switch (name) {
            case "role" -> role(s, a);
            case "crew" -> crew(s, a);
            case "freeze" -> freeze(s, a, true);
            case "unfreeze" -> freeze(s, a, false);
            case "recording" -> recording(s, a);
            case "cue" -> cue(s, a);
            case "mark" -> mark(s, a);
            case "places" -> places(plugin, s, a.length > 0 ? a[0] : "all");
            case "scene" -> scene(s, a);
            case "kit" -> kit(s, a);
            case "retake" -> retakeCmd(s, a);
            case "takeone" -> takeone(s, a);
            default -> { return false; }
        }
        return true;
    }

    // ======================= /role =======================
    private void role(CommandSender s, String[] a) {
        DataStore data = plugin.data();
        if (a.length == 0 || a[0].equalsIgnoreCase("help")) {
            plugin.msg(s, "<gray>/role <white>protagonist|bg</white> <white>add|remove</white> <player>  <dark_gray>•</dark_gray> /role list  <dark_gray>•</dark_gray> /role clear <player>");
            return;
        }
        if (a[0].equalsIgnoreCase("list")) {
            List<String> prot = new ArrayList<>(), bg = new ArrayList<>();
            data.roles().forEach((id, r) -> (r == DataStore.Role.PROTAGONIST ? prot : bg).add(data.name(id)));
            plugin.msg(s, "<gold>Protagonists:</gold> <white>" + (prot.isEmpty() ? "<gray>none" : TakeOne.esc(String.join(", ", prot))));
            plugin.msg(s, "<aqua>Background:</aqua> <white>" + (bg.isEmpty() ? "<gray>none" : TakeOne.esc(String.join(", ", bg))));
            return;
        }
        if (a[0].equalsIgnoreCase("clear") && a.length >= 2) {
            OfflinePlayer op = findPlayer(s, a[1]);
            if (op == null) return;
            data.setRole(op.getUniqueId(), op.getName(), null);
            afterRoleChange();
            plugin.msg(s, "<green>Cleared role of <white>" + TakeOne.esc(a[1]) + "</white>.");
            return;
        }
        DataStore.Role role = switch (a[0].toLowerCase(Locale.ROOT)) {
            case "protagonist", "prot", "main" -> DataStore.Role.PROTAGONIST;
            case "bg", "background", "background_character" -> DataStore.Role.BG;
            default -> null;
        };
        if (role == null || a.length < 3) {
            plugin.msg(s, "<red>Usage: /role protagonist|bg add|remove <player>");
            return;
        }
        OfflinePlayer op = findPlayer(s, a[2]);
        if (op == null) return;
        boolean add = a[1].equalsIgnoreCase("add");
        if (!add && !a[1].equalsIgnoreCase("remove")) {
            plugin.msg(s, "<red>Use add or remove.");
            return;
        }
        if (add) {
            data.setRole(op.getUniqueId(), op.getName(), role);
        } else if (data.role(op.getUniqueId()) == role) {
            data.setRole(op.getUniqueId(), op.getName(), null);
        }
        afterRoleChange();
        String roleName = role == DataStore.Role.PROTAGONIST ? "<gold>protagonist</gold>" : "<aqua>background</aqua>";
        plugin.msg(s, (add ? "<green>Added " : "<yellow>Removed ") + "<white>" + TakeOne.esc(op.getName() == null ? a[2] : op.getName())
                + "</white> " + (add ? "as " : "from ") + roleName + ".");
        if (add && role == DataStore.Role.PROTAGONIST && !plugin.glowHiderActive()) {
            plugin.msg(s, "<gold>Heads up:</gold> <gray>PacketEvents isn't installed, so this protagonist will still see crew glow.");
        }
    }

    private void afterRoleChange() {
        plugin.display().refreshAll();
        plugin.display().resendGlow();
        plugin.recording().refreshViewers();
    }

    // ======================= /crew =======================
    private void crew(CommandSender s, String[] a) {
        DataStore data = plugin.data();
        if (a.length == 0 || a[0].equalsIgnoreCase("help")) {
            plugin.msg(s, "<gray>/crew create <name> [color] • delete <crew> • set <player> <crew> • remove <player>\n"
                    + "  color <crew> <color> • friendlyfire <crew> on|off • glow <crew> on|off • list • info <crew>");
            return;
        }
        String sub = a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "create" -> {
                if (a.length < 2) { plugin.msg(s, "<red>Usage: /crew create <name> [color]"); return; }
                if (!a[1].matches("[A-Za-z0-9_-]{1,16}")) { plugin.msg(s, "<red>Crew names: letters, numbers, _ or -, max 16."); return; }
                if (data.crew(a[1]) != null) { plugin.msg(s, "<red>That crew already exists."); return; }
                NamedTextColor color = a.length > 2 ? Colors.parse(a[2]) : nextColor();
                if (color == null) { plugin.msg(s, "<red>Unknown color. Try: " + String.join(", ", Colors.names())); return; }
                DataStore.Crew c = data.createCrew(a[1], color);
                plugin.display().refreshAll();
                plugin.msg(s, "<green>Created crew <" + NamedTextColor.NAMES.key(color) + ">" + c.name + "</" + NamedTextColor.NAMES.key(color) + ">. Add players with /crew set <player> " + c.name);
            }
            case "delete" -> {
                DataStore.Crew c = needCrew(s, a, 1);
                if (c == null) return;
                data.deleteCrew(c);
                plugin.display().refreshAll();
                plugin.msg(s, "<yellow>Deleted crew " + c.name + ".");
            }
            case "set", "add" -> {
                if (a.length < 3) { plugin.msg(s, "<red>Usage: /crew set <player> <crew>"); return; }
                OfflinePlayer op = findPlayer(s, a[1]);
                if (op == null) return;
                DataStore.Crew c = needCrew(s, a, 2);
                if (c == null) return;
                data.setCrew(op.getUniqueId(), op.getName(), c);
                plugin.display().refreshAll();
                plugin.msg(s, "<green><white>" + TakeOne.esc(a[1]) + "</white> is now in <" + NamedTextColor.NAMES.key(c.color) + ">" + c.name + "</" + NamedTextColor.NAMES.key(c.color) + ">.");
            }
            case "remove" -> {
                if (a.length < 2) { plugin.msg(s, "<red>Usage: /crew remove <player>"); return; }
                OfflinePlayer op = findPlayer(s, a[1]);
                if (op == null) return;
                data.setCrew(op.getUniqueId(), op.getName(), null);
                plugin.display().refreshAll();
                plugin.msg(s, "<yellow>Removed <white>" + TakeOne.esc(a[1]) + "</white> from their crew.");
            }
            case "color", "colour" -> {
                DataStore.Crew c = needCrew(s, a, 1);
                if (c == null) return;
                NamedTextColor color = a.length > 2 ? Colors.parse(a[2]) : null;
                if (color == null) { plugin.msg(s, "<red>Colors: " + String.join(", ", Colors.names())); return; }
                c.color = color;
                data.save();
                plugin.display().refreshAll();
                plugin.msg(s, "<green>Crew " + c.name + " is now <" + NamedTextColor.NAMES.key(color) + ">" + NamedTextColor.NAMES.key(color) + "</" + NamedTextColor.NAMES.key(color) + ">.");
            }
            case "friendlyfire", "ff" -> {
                DataStore.Crew c = needCrew(s, a, 1);
                if (c == null) return;
                Boolean on = a.length > 2 ? onOff(a[2]) : Boolean.valueOf(!c.friendlyFire);
                if (on == null) { plugin.msg(s, "<red>Use on or off."); return; }
                c.friendlyFire = on;
                data.save();
                plugin.display().refreshAll();
                plugin.msg(s, "<green>Friendly fire in " + c.name + ": " + (on ? "<red>ON" : "<green>OFF"));
            }
            case "glow" -> {
                DataStore.Crew c = needCrew(s, a, 1);
                if (c == null) return;
                Boolean on = a.length > 2 ? onOff(a[2]) : Boolean.valueOf(!c.glow);
                if (on == null) { plugin.msg(s, "<red>Use on or off."); return; }
                c.glow = on;
                data.save();
                plugin.display().refreshAll();
                plugin.msg(s, "<green>Glow for " + c.name + ": " + (on ? "ON" : "<gray>OFF"));
            }
            case "list" -> {
                if (data.crews().isEmpty()) { plugin.msg(s, "<gray>No crews yet. /crew create <name> [color]"); return; }
                for (DataStore.Crew c : data.crews()) {
                    String col = NamedTextColor.NAMES.key(c.color);
                    plugin.msg(s, "<" + col + ">■ " + c.name + "</" + col + "> <gray>(" + data.members(c).size() + " members"
                            + (c.friendlyFire ? ", FF on" : "") + (c.glow ? "" : ", glow off") + ")");
                }
            }
            case "info" -> {
                DataStore.Crew c = needCrew(s, a, 1);
                if (c == null) return;
                List<String> names = data.members(c).stream().map(data::name).toList();
                String col = NamedTextColor.NAMES.key(c.color);
                plugin.msg(s, "<" + col + "><bold>" + c.name + "</bold></" + col + "> <gray>color " + col + ", FF "
                        + (c.friendlyFire ? "on" : "off") + ", glow " + (c.glow ? "on" : "off"));
                plugin.msg(s, "<gray>Members: <white>" + (names.isEmpty() ? "none" : TakeOne.esc(String.join(", ", names))));
            }
            default -> plugin.msg(s, "<red>Unknown subcommand. /crew help");
        }
    }

    private NamedTextColor nextColor() {
        List<NamedTextColor> palette = List.of(NamedTextColor.RED, NamedTextColor.BLUE, NamedTextColor.GREEN,
                NamedTextColor.YELLOW, NamedTextColor.LIGHT_PURPLE, NamedTextColor.AQUA, NamedTextColor.GOLD,
                NamedTextColor.DARK_PURPLE, NamedTextColor.WHITE);
        Set<NamedTextColor> used = new HashSet<>();
        plugin.data().crews().forEach(c -> used.add(c.color));
        for (NamedTextColor c : palette) if (!used.contains(c)) return c;
        return NamedTextColor.WHITE;
    }

    private DataStore.Crew needCrew(CommandSender s, String[] a, int idx) {
        if (a.length <= idx) { plugin.msg(s, "<red>Which crew?"); return null; }
        DataStore.Crew c = plugin.data().crew(a[idx]);
        if (c == null) plugin.msg(s, "<red>No crew called '" + TakeOne.esc(a[idx]) + "'. /crew list");
        return c;
    }

    // ======================= /freeze /unfreeze =======================
    private void freeze(CommandSender s, String[] a, boolean on) {
        if (a.length == 0) {
            plugin.msg(s, "<red>Usage: /" + (on ? "freeze" : "unfreeze") + " <all|bg|crew|player>  <gray>(all = everyone except protagonists)");
            return;
        }
        if (!on && a[0].equalsIgnoreCase("all")) {
            int n = plugin.freeze().unfreezeAll();
            plugin.msg(s, "<green>Unfroze " + n + " player(s).");
            return;
        }
        List<Player> targets = plugin.targets().resolve(a[0]);
        if (targets == null) { plugin.msg(s, "<red>No player, crew or group called '" + TakeOne.esc(a[0]) + "'."); return; }
        if (targets.isEmpty()) { plugin.msg(s, "<red>Nobody online matches '" + TakeOne.esc(a[0]) + "'."); return; }
        int n = on ? plugin.freeze().freeze(targets) : plugin.freeze().unfreeze(targets);
        plugin.msg(s, on ? "<aqua>❄ Froze " + n + " player(s)." : "<green>Unfroze " + n + " player(s).");
    }

    // ======================= /recording =======================
    private void recording(CommandSender s, String[] a) {
        RecordingManager rec = plugin.recording();
        String sub = a.length > 0 ? a[0].toLowerCase(Locale.ROOT) : "status";
        switch (sub) {
            case "start" -> {
                int cd = plugin.getConfig().getInt("recording.countdown", 3);
                if (a.length > 1) try { cd = Math.max(0, Math.min(10, Integer.parseInt(a[1]))); } catch (NumberFormatException ignored) { }
                if (rec.isBusy()) { plugin.msg(s, "<red>Already recording take " + rec.currentTake() + ". /recording stop first."); return; }
                rec.start(s, cd);
                plugin.msg(s, "<red>● Take " + rec.currentTake() + (cd > 0 ? " starting in " + cd + "s…" : " rolling."));
            }
            case "stop", "cut" -> rec.stop(s);
            case "mark", "note" -> rec.mark(s, a.length > 1 ? String.join(" ", Arrays.copyOfRange(a, 1, a.length)) : "(mark)");
            case "log", "takes" -> {
                List<String> lines = rec.recent(10);
                if (lines.isEmpty()) plugin.msg(s, "<gray>No takes logged yet.");
                lines.forEach(l -> s.sendMessage(Component.text(l, NamedTextColor.GRAY)));
                plugin.msg(s, "<dark_gray>Full log: plugins/TakeOne/takes.log");
            }
            case "resettakes" -> {
                plugin.data().resetTakes();
                plugin.msg(s, "<yellow>Take counter reset. Next take is 1.");
            }
            case "status" -> plugin.msg(s, rec.isRecording()
                    ? "<red>● Recording take " + rec.currentTake() + " — " + RecordingManager.clock(rec.elapsedMillis())
                    : "<gray>Not recording. Last take: " + plugin.data().takeCounter() + ". /recording start [countdown]");
            default -> plugin.msg(s, "<gray>/recording start [seconds] • stop • mark <note> • log • status • resettakes");
        }
    }

    // ======================= /cue =======================
    private void cue(CommandSender s, String[] a) {
        if (a.length < 2) {
            plugin.msg(s, "<red>Usage: /cue <all|bg|crew|player> <message>");
            return;
        }
        List<Player> targets = plugin.targets().resolve(a[0]);
        if (targets == null) { plugin.msg(s, "<red>No player, crew or group called '" + TakeOne.esc(a[0]) + "'."); return; }
        String text = String.join(" ", Arrays.copyOfRange(a, 1, a.length));
        sendCue(plugin, targets, text);
        plugin.msg(s, "<green>Cue sent to " + targets.size() + " player(s).");
    }

    static void sendCue(TakeOne plugin, List<Player> targets, String text) {
        Component body = plugin.mm(plugin.getConfig().getString("cue.format", "<yellow>🎬 <text>").replace("<text>", text));
        boolean title = plugin.getConfig().getBoolean("cue.show-title", true);
        for (Player p : targets) {
            p.sendMessage(plugin.mm("<dark_gray>[<yellow>CUE</yellow>]</dark_gray> ").append(body));
            p.sendActionBar(body);
            if (title) p.showTitle(Title.title(Component.empty(), body,
                    Title.Times.times(Duration.ofMillis(150), Duration.ofSeconds(3), Duration.ofMillis(400))));
            try {
                p.playSound(Sound.sound(Key.key(plugin.getConfig().getString("cue.sound", "minecraft:block.note_block.chime")),
                        Sound.Source.MASTER, 0.7f, 1.2f));
            } catch (Exception ignored) { }
        }
    }

    // ======================= /mark =======================
    private void mark(CommandSender s, String[] a) {
        DataStore data = plugin.data();
        String sub = a.length > 0 ? a[0].toLowerCase(Locale.ROOT) : "help";
        switch (sub) {
            case "set" -> {
                if (!(s instanceof Player p)) { plugin.msg(s, "<red>Stand somewhere in-game to set a mark."); return; }
                if (a.length < 2 || !a[1].matches("[A-Za-z0-9_-]{1,24}")) { plugin.msg(s, "<red>Usage: /mark set <name>"); return; }
                data.setMark(a[1], DataStore.Mark.of(p.getLocation()));
                plugin.msg(s, "<green>Mark <white>" + a[1] + "</white> saved here (facing included).");
            }
            case "remove", "delete" -> {
                if (a.length < 2) { plugin.msg(s, "<red>Usage: /mark remove <name>"); return; }
                plugin.msg(s, data.removeMark(a[1]) ? "<yellow>Removed mark " + TakeOne.esc(a[1]) + "." : "<red>No such mark.");
            }
            case "tp" -> {
                if (!(s instanceof Player p) || a.length < 2) { plugin.msg(s, "<red>Usage: /mark tp <name>"); return; }
                DataStore.Mark m = data.mark(a[1]);
                Location l = m == null ? null : m.toLocation();
                if (l == null) { plugin.msg(s, "<red>No such mark (or its world isn't loaded)."); return; }
                p.teleportAsync(l);
            }
            case "assign" -> {
                if (a.length < 3) { plugin.msg(s, "<red>Usage: /mark assign <player> <mark>"); return; }
                OfflinePlayer op = findPlayer(s, a[1]);
                if (op == null) return;
                if (data.mark(a[2]) == null) { plugin.msg(s, "<red>No mark called " + TakeOne.esc(a[2]) + "."); return; }
                data.assignMark(op.getUniqueId(), op.getName(), a[2]);
                plugin.msg(s, "<green><white>" + TakeOne.esc(a[1]) + "</white>'s spot is now <white>" + a[2] + "</white>. Use /places to send everyone to their marks.");
            }
            case "unassign" -> {
                if (a.length < 2) { plugin.msg(s, "<red>Usage: /mark unassign <player>"); return; }
                OfflinePlayer op = findPlayer(s, a[1]);
                if (op == null) return;
                data.assignMark(op.getUniqueId(), op.getName(), null);
                plugin.msg(s, "<yellow>Unassigned " + TakeOne.esc(a[1]) + ".");
            }
            case "list" -> {
                if (data.marks().isEmpty()) { plugin.msg(s, "<gray>No marks. Stand somewhere and /mark set <name>."); return; }
                Map<String, List<String>> who = new HashMap<>();
                data.markAssignments().forEach((id, m) -> who.computeIfAbsent(m, k -> new ArrayList<>()).add(data.name(id)));
                data.marks().forEach((k, m) -> plugin.msg(s, "<white>" + k + " <gray>" + m.world() + " "
                        + Math.round(m.x()) + " " + Math.round(m.y()) + " " + Math.round(m.z())
                        + (who.containsKey(k) ? " <dark_gray>← <aqua>" + TakeOne.esc(String.join(", ", who.get(k))) : "")));
            }
            default -> plugin.msg(s, "<gray>/mark set <name> • remove <name> • tp <name> • assign <player> <mark> • unassign <player> • list\n  then /places [all|bg|crew|player]");
        }
    }

    /** Teleport targets to their assigned marks. */
    static void places(TakeOne plugin, CommandSender s, String targetWord) {
        List<Player> targets = plugin.targets().resolve(targetWord);
        if (targets == null) { plugin.msg(s, "<red>No player, crew or group called '" + TakeOne.esc(targetWord) + "'."); return; }
        int moved = 0, missing = 0;
        for (Player p : targets) {
            String m = plugin.data().markOf(p.getUniqueId());
            DataStore.Mark mark = plugin.data().mark(m);
            Location l = mark == null ? null : mark.toLocation();
            if (l == null) { missing++; continue; }
            p.teleportAsync(l);
            plugin.notify(p, plugin.mm("<aqua>📍 Places! <gray>You're on mark <white>" + m));
            try {
                p.playSound(Sound.sound(Key.key("minecraft:entity.enderman.teleport"), Sound.Source.MASTER, 0.4f, 1.6f));
            } catch (Exception ignored) { }
            moved++;
        }
        plugin.msg(s, "<green>Sent " + moved + " player(s) to their marks." + (missing > 0 ? " <gray>(" + missing + " had no mark)" : ""));
    }

    // ======================= /scene =======================
    private void scene(CommandSender s, String[] a) {
        SceneManager sm = plugin.scenes();
        String sub = a.length > 0 ? a[0].toLowerCase(Locale.ROOT) : "help";
        switch (sub) {
            case "create" -> {
                if (a.length < 2 || !a[1].matches("[A-Za-z0-9_-]{1,24}")) { plugin.msg(s, "<red>Usage: /scene create <name>"); return; }
                if (sm.get(a[1]) != null) { plugin.msg(s, "<red>Scene exists."); return; }
                sm.create(a[1]);
                plugin.msg(s, "<green>Scene <white>" + a[1] + "</white> created. Add steps: /scene add " + a[1] + " <seconds|now> <action…>");
            }
            case "delete" -> {
                SceneManager.Scene sc = needScene(s, a);
                if (sc == null) return;
                sm.delete(sc);
                plugin.msg(s, "<yellow>Deleted scene " + sc.name + ".");
            }
            case "add" -> {
                SceneManager.Scene sc = needScene(s, a);
                if (sc == null) return;
                if (a.length < 4) { plugin.msg(s, "<red>Usage: /scene add <scene> <seconds|now|+seconds> <action…>"); actionHelp(s); return; }
                double at;
                String t = a[2].toLowerCase(Locale.ROOT);
                if (t.equals("now")) {
                    at = sm.captureTime(s, sc);
                    if (at < 0) { plugin.msg(s, "<red>Start the clock first: /scene capture " + sc.name); return; }
                } else if (t.startsWith("+")) {
                    try { at = sc.length() + Double.parseDouble(t.substring(1)); } catch (NumberFormatException e) { plugin.msg(s, "<red>Bad time."); return; }
                } else {
                    try { at = Double.parseDouble(t); } catch (NumberFormatException e) { plugin.msg(s, "<red>Time must be seconds (e.g. 2.5), now, or +seconds."); return; }
                }
                String action = String.join(" ", Arrays.copyOfRange(a, 3, a.length));
                String err = sm.validate(action);
                if (err != null) { plugin.msg(s, "<red>" + TakeOne.esc(err)); return; }
                sm.addStep(sc, Math.max(0, at), action);
                plugin.msg(s, "<green>+ <white>" + SceneManager.trim(at) + "s</white> <gray>" + TakeOne.esc(action));
            }
            case "capture" -> {
                SceneManager.Scene sc = needScene(s, a);
                if (sc == null) return;
                sm.startCapture(s, sc);
                plugin.msg(s, "<green>⏱ Clock started for " + sc.name + ". Use <white>/scene add " + sc.name + " now <action></white> to drop steps live.");
            }
            case "remove" -> {
                SceneManager.Scene sc = needScene(s, a);
                if (sc == null) return;
                try {
                    int idx = Integer.parseInt(a[2]) - 1;
                    SceneManager.Step st = sc.steps.remove(idx);
                    sm.save();
                    plugin.msg(s, "<yellow>Removed step " + (idx + 1) + ": " + TakeOne.esc(st.action()));
                } catch (Exception e) { plugin.msg(s, "<red>Usage: /scene remove <scene> <step#>  (see /scene show)"); }
            }
            case "shift" -> {
                SceneManager.Scene sc = needScene(s, a);
                if (sc == null) return;
                try {
                    int idx = Integer.parseInt(a[2]) - 1;
                    double newAt = Double.parseDouble(a[3]);
                    SceneManager.Step old = sc.steps.remove(idx);
                    sm.addStep(sc, Math.max(0, newAt), old.action());
                    plugin.msg(s, "<green>Moved step to " + SceneManager.trim(newAt) + "s.");
                } catch (Exception e) { plugin.msg(s, "<red>Usage: /scene shift <scene> <step#> <newSeconds>"); }
            }
            case "show", "info" -> {
                SceneManager.Scene sc = needScene(s, a);
                if (sc == null) return;
                plugin.msg(s, "<gold><bold>" + sc.name + "</bold></gold> <gray>(" + sc.steps.size() + " steps, "
                        + SceneManager.trim(sc.length()) + "s)" + (sc.triggers.isEmpty() ? "" : " triggers: " + TakeOne.esc(String.join(", ", sc.triggers))));
                for (int i = 0; i < sc.steps.size(); i++) {
                    SceneManager.Step st = sc.steps.get(i);
                    s.sendMessage(plugin.mm("<dark_gray>" + (i + 1) + ".</dark_gray> <white>" + SceneManager.trim(st.at()) + "s</white> <gray>" + TakeOne.esc(st.action())));
                }
            }
            case "list" -> {
                if (sm.all().isEmpty()) { plugin.msg(s, "<gray>No scenes. /scene create <name>"); return; }
                for (SceneManager.Scene sc : sm.all()) {
                    plugin.msg(s, "<gray>" + (sm.isRunning(sc) ? "<green>▶</green> " : "■ ") + "<white>" + sc.name + "</white> <gray>"
                            + sc.steps.size() + " steps, " + SceneManager.trim(sc.length()) + "s");
                }
            }
            case "play" -> {
                SceneManager.Scene sc = needScene(s, a);
                if (sc == null) return;
                sm.play(sc);
                plugin.msg(s, "<green>▶ Playing " + sc.name + ".");
            }
            case "stop" -> {
                if (a.length > 1 && a[1].equalsIgnoreCase("all")) { sm.stopAll(); sm.startTriggers(); plugin.msg(s, "<yellow>Stopped all scenes."); return; }
                SceneManager.Scene sc = needScene(s, a);
                if (sc == null) return;
                sm.stop(sc);
                plugin.msg(s, "<yellow>■ Stopped " + sc.name + ".");
            }
            case "trigger" -> {
                SceneManager.Scene sc = needScene(s, a);
                if (sc == null) return;
                if (a.length < 3) { plugin.msg(s, "<red>Usage: /scene trigger <scene> <record-start|record-stop|every:<sec>|mark:<mark>[:radius]>"); return; }
                String err = sm.validateTrigger(a[2]);
                if (err != null) { plugin.msg(s, "<red>" + TakeOne.esc(err)); return; }
                sc.triggers.add(a[2]);
                sm.save();
                sm.restartTriggers();
                plugin.msg(s, "<green>Trigger added: " + TakeOne.esc(a[2]));
            }
            case "untrigger" -> {
                SceneManager.Scene sc = needScene(s, a);
                if (sc == null) return;
                if (a.length < 3) { sc.triggers.clear(); } else { sc.triggers.removeIf(t -> t.equalsIgnoreCase(a[2])); }
                sm.save();
                sm.restartTriggers();
                plugin.msg(s, "<yellow>Triggers updated.");
            }
            case "actions" -> actionHelp(s);
            default -> {
                plugin.msg(s, "<gray>/scene create|delete|show|list|play|stop <scene>\n"
                        + "  /scene add <scene> <seconds|now|+sec> <action…> • capture <scene> • remove <scene> <#> • shift <scene> <#> <sec>\n"
                        + "  /scene trigger|untrigger <scene> <trigger> • /scene actions");
            }
        }
    }

    private void actionHelp(CommandSender s) {
        plugin.msg(s, "<gold>Scene actions:</gold><gray>\n"
                + "  say <speaker> <text>   <dark_gray>(dialogue in chat + subtitle; use _ for spaces in names)</dark_gray>\n"
                + "  subtitle <text> • chat <text> • title <text> | <subtitle>\n"
                + "  sound <key> [vol] [pitch] • stopsound [key]\n"
                + "  cue <target> <text> • freeze <target> • unfreeze <target> • places [target]\n"
                + "  record start|stop|mark <note> • command <console command>\n"
                + "  kit <kit> <target> • retake [target] • restock [target] • rewind <dark_gray>(world)</dark_gray>");
    }

    private SceneManager.Scene needScene(CommandSender s, String[] a) {
        if (a.length < 2) { plugin.msg(s, "<red>Which scene?"); return null; }
        SceneManager.Scene sc = plugin.scenes().get(a[1]);
        if (sc == null) plugin.msg(s, "<red>No scene called '" + TakeOne.esc(a[1]) + "'. /scene list");
        return sc;
    }


    // ======================= /kit =======================
    private void kit(CommandSender s, String[] a) {
        KitManager km = plugin.kits();
        String sub = a.length > 0 ? a[0].toLowerCase(Locale.ROOT) : "help";
        switch (sub) {
            case "list" -> {
                List<String> mine = km.custom().stream().map(k -> k.name).toList();
                plugin.msg(s, "<gold>Your kits:</gold> <white>" + (mine.isEmpty() ? "<gray>none yet — /kit save <name>" : TakeOne.esc(String.join(", ", mine))));
                plugin.msg(s, "<aqua>Presets (" + km.presets().size() + "):</aqua> <gray>"
                        + String.join(", ", km.presets().stream().map(k -> k.name).toList()));
                plugin.msg(s, "<dark_gray>/kit preview <kit> to look inside.");
            }
            case "preview", "view", "info" -> {
                KitManager.Kit k = needKit(s, a, 1);
                if (k == null) return;
                if (s instanceof Player p) plugin.kitPreview().open(p, k);
                else plugin.msg(s, "<white>" + k.name + "</white> <gray>" + TakeOne.esc(k.description == null ? "" : k.description));
            }
            case "give", "load" -> {
                KitManager.Kit k = needKit(s, a, 1);
                if (k == null) return;
                String target = a.length > 2 ? a[2] : (s instanceof Player p ? p.getName() : null);
                if (target == null) { plugin.msg(s, "<red>Usage: /kit give <kit> <target> [add]"); return; }
                List<Player> t = plugin.targets().resolve(target);
                if (t == null) { plugin.msg(s, "<red>No player, crew or group called '" + TakeOne.esc(target) + "'."); return; }
                boolean add = a.length > 3 && a[3].equalsIgnoreCase("add");
                for (Player p : t) {
                    km.apply(p, k, add, false);
                    if (p != s) plugin.notify(p, plugin.mm("<green>🎒 Kit <white>" + TakeOne.esc(k.name) + "</white> equipped"));
                }
                plugin.msg(s, "<green>Gave <white>" + TakeOne.esc(k.name) + "</white> to " + t.size() + " player(s)" + (add ? " (added on top)." : "."));
            }
            case "save", "create" -> {
                if (a.length < 2 || !a[1].matches("[A-Za-z0-9_-]{1,24}")) { plugin.msg(s, "<red>Usage: /kit save <name> [player] [description…]"); return; }
                if (km.isPresetName(a[1])) { plugin.msg(s, "<red>'" + a[1] + "' is a preset name — pick another."); return; }
                Player from = null;
                int descStart = 2;
                if (a.length > 2) {
                    Player maybe = Bukkit.getPlayerExact(a[2]);
                    if (maybe != null) { from = maybe; descStart = 3; }
                }
                if (from == null && s instanceof Player p) from = p;
                if (from == null) { plugin.msg(s, "<red>Say whose inventory to copy: /kit save <name> <player>"); return; }
                String desc = a.length > descStart ? String.join(" ", Arrays.copyOfRange(a, descStart, a.length)) : "Saved from " + from.getName();
                boolean existed = km.get(a[1]) != null;
                km.saveCustom(km.capture(from, a[1], desc));
                plugin.msg(s, "<green>" + (existed ? "Updated" : "Saved") + " kit <white>" + a[1] + "</white> from " + TakeOne.esc(from.getName())
                        + "'s inventory <gray>(armor, offhand, durability, enchants, XP — all of it).");
            }
            case "delete", "remove" -> {
                if (a.length < 2) { plugin.msg(s, "<red>Usage: /kit delete <name>"); return; }
                if (km.isPresetName(a[1]) && km.custom().stream().noneMatch(k -> k.name.equalsIgnoreCase(a[1]))) {
                    plugin.msg(s, "<red>Presets can't be deleted."); return;
                }
                plugin.msg(s, km.deleteCustom(a[1]) ? "<yellow>Deleted kit " + TakeOne.esc(a[1]) + "." : "<red>No custom kit called that.");
            }
            case "assign" -> {
                if (a.length < 3) { plugin.msg(s, "<red>Usage: /kit assign <player> <kit>"); return; }
                OfflinePlayer op = findPlayer(s, a[1]);
                if (op == null) return;
                if (km.get(a[2]) == null) { plugin.msg(s, "<red>No kit called '" + TakeOne.esc(a[2]) + "'."); return; }
                km.assign(op.getUniqueId(), a[2]);
                plugin.data().remember(op.getUniqueId(), op.getName());
                plugin.msg(s, "<green>" + TakeOne.esc(a[1]) + "'s kit is now <white>" + a[2] + "</white>. /kit restock gives everyone their kit.");
            }
            case "unassign" -> {
                if (a.length < 2) { plugin.msg(s, "<red>Usage: /kit unassign <player>"); return; }
                OfflinePlayer op = findPlayer(s, a[1]);
                if (op == null) return;
                km.assign(op.getUniqueId(), null);
                plugin.msg(s, "<yellow>Unassigned " + TakeOne.esc(a[1]) + "'s kit.");
            }
            case "assignments" -> {
                if (km.assignments().isEmpty()) { plugin.msg(s, "<gray>No kit assignments."); return; }
                km.assignments().forEach((id, k) -> plugin.msg(s, "<white>" + TakeOne.esc(plugin.data().name(id)) + "</white> <gray>→ " + k));
            }
            case "restock" -> restock(plugin, s, a.length > 1 ? a[1] : "all");
            case "snapshot", "snap" -> {
                String target = a.length > 1 ? a[1] : "everyone";
                List<Player> t = plugin.targets().resolve(target);
                if (t == null) { plugin.msg(s, "<red>No player, crew or group called '" + TakeOne.esc(target) + "'."); return; }
                t.forEach(p -> km.snapshot(p, "manual"));
                plugin.msg(s, "<green>📸 Snapshot saved for " + t.size() + " player(s). /kit retake brings it back.");
            }
            case "retake", "reset" -> {
                String target = a.length > 1 ? a[1] : "everyone";
                int idx = 1;
                if (a.length > 2) try { idx = Integer.parseInt(a[2]); } catch (NumberFormatException e) { plugin.msg(s, "<red>Snapshot # must be a number (see /kit snapshots <player>)."); return; }
                retake(plugin, s, target, idx);
            }
            case "snapshots", "history" -> {
                if (a.length < 2) { plugin.msg(s, "<red>Usage: /kit snapshots <player>"); return; }
                Player p = Bukkit.getPlayerExact(a[1]);
                if (p == null) { plugin.msg(s, "<red>Player must be online."); return; }
                List<KitManager.Kit> list = km.snapshotsOf(p.getUniqueId());
                if (list.isEmpty()) { plugin.msg(s, "<gray>No snapshots for " + TakeOne.esc(p.getName()) + " yet."); return; }
                for (int i = 0; i < list.size(); i++) plugin.msg(s, "<white>" + (i + 1) + ".</white> <gray>" + list.get(i).label);
                plugin.msg(s, "<dark_gray>/kit retake " + p.getName() + " <#>");
            }
            default -> plugin.msg(s, "<gold>/kit</gold><gray>\n"
                    + "  list • preview <kit> • give <kit> [target] [add]\n"
                    + "  save <name> [player] [description] • delete <name>\n"
                    + "  assign <player> <kit> • unassign <player> • assignments • restock [target]\n"
                    + "  snapshot [target] • retake [target] [#] • snapshots <player>\n"
                    + "  <dark_gray>Everyone is auto-snapshotted on /recording start → /kit retake after a bad take.");
        }
    }

    private KitManager.Kit needKit(CommandSender s, String[] a, int idx) {
        if (a.length <= idx) { plugin.msg(s, "<red>Which kit? /kit list"); return null; }
        KitManager.Kit k = plugin.kits().get(a[idx]);
        if (k == null) plugin.msg(s, "<red>No kit called '" + TakeOne.esc(a[idx]) + "'. /kit list");
        return k;
    }

    /** Give each target the kit assigned to them. */
    static void restock(TakeOne plugin, CommandSender s, String targetWord) {
        List<Player> targets = plugin.targets().resolve(targetWord);
        if (targets == null) { plugin.msg(s, "<red>No player, crew or group called '" + TakeOne.esc(targetWord) + "'."); return; }
        int done = 0, none = 0;
        for (Player p : targets) {
            KitManager.Kit k = plugin.kits().get(plugin.kits().assigned(p.getUniqueId()));
            if (k == null) { none++; continue; }
            plugin.kits().apply(p, k, false, false);
            plugin.notify(p, plugin.mm("<green>🎒 Restocked: <white>" + TakeOne.esc(k.name)));
            done++;
        }
        plugin.msg(s, "<green>Restocked " + done + " player(s)." + (none > 0 ? " <gray>(" + none + " had no assigned kit)" : ""));
    }

    /** Restore targets to a snapshot (1 = latest, usually the start of the last take). */
    static void retake(TakeOne plugin, CommandSender s, String targetWord, int index) {
        List<Player> targets = plugin.targets().resolve(targetWord);
        if (targets == null) { plugin.msg(s, "<red>No player, crew or group called '" + TakeOne.esc(targetWord) + "'."); return; }
        int done = 0, none = 0;
        for (Player p : targets) {
            KitManager.Kit snap = plugin.kits().snapshotOf(p.getUniqueId(), index);
            if (snap == null) { none++; continue; }
            plugin.kits().apply(p, snap, false, true);
            plugin.notify(p, plugin.mm("<aqua>↺ Inventory reset to <white>" + TakeOne.esc(snap.label)));
            done++;
        }
        plugin.msg(s, "<green>↺ Reset " + done + " player(s)." + (none > 0 ? " <gray>(" + none + " had no snapshot)" : ""));
    }

    // ======================= /retake =======================
    private void retakeCmd(CommandSender s, String[] a) {
        String sub = a.length > 0 ? a[0].toLowerCase(Locale.ROOT) : "help";
        switch (sub) {
            case "world", "w" -> {
                int n = 1;
                if (a.length > 1) try { n = Integer.parseInt(a[1]); } catch (NumberFormatException e) { plugin.msg(s, "<red>Use a number: /retake world [#]"); return; }
                plugin.rewind().rewind(s, n);
            }
            case "inventory", "inv", "i" -> {
                String target = a.length > 1 ? a[1] : "everyone";
                int n = 1;
                if (a.length > 2) try { n = Integer.parseInt(a[2]); } catch (NumberFormatException e) { plugin.msg(s, "<red>Use a number."); return; }
                retake(plugin, s, target, n);
            }
            case "all", "both" -> {
                int n = 1;
                if (a.length > 1) try { n = Integer.parseInt(a[1]); } catch (NumberFormatException e) { plugin.msg(s, "<red>Use a number: /retake all [#]"); return; }
                plugin.rewind().rewind(s, n);
                retake(plugin, s, "everyone", n);
            }
            default -> plugin.msg(s, "<gold>/retake</gold><gray>\n"
                    + "  world [#] <dark_gray>— blocks + entities near the actors back to the start of the take</dark_gray>\n"
                    + "  inventory [target] [#] <dark_gray>— same as /kit retake</dark_gray>\n"
                    + "  all [#] <dark_gray>— both at once</dark_gray>\n"
                    + "  <dark_gray>Tracked takes: " + plugin.rewind().journalCount() + "</dark_gray>");
        }
    }

    // ======================= /takeone =======================
    private void takeone(CommandSender s, String[] a) {
        if (a.length > 0 && a[0].equalsIgnoreCase("reload")) {
            if (s instanceof Player p && !p.hasPermission("takeone.admin")) { plugin.msg(s, "<red>Needs takeone.admin."); return; }
            plugin.reload();
            plugin.freeze().rebuildBar();
            plugin.msg(s, "<green>Reloaded config and scenes.");
            return;
        }
        plugin.msg(s, "<white>TakeOne " + plugin.getPluginMeta().getVersion() + "</white> <gray>— scripted video tools\n"
                + "  /role • /crew • /freeze • /unfreeze • /recording • /cue • /mark • /places • /scene • /kit • /retake • /takeone reload\n"
                + "  Glow hider: " + (plugin.glowHiderActive() ? "<green>active" : "<red>off (install PacketEvents)"));
    }

    // ======================= helpers =======================
    private OfflinePlayer findPlayer(CommandSender s, String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) return online;
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(name);
        if (cached != null) return cached;
        plugin.msg(s, "<red>Never seen a player called '" + TakeOne.esc(name) + "'.");
        return null;
    }

    private static Boolean onOff(String s) {
        return switch (s.toLowerCase(Locale.ROOT)) {
            case "on", "true", "yes", "enable" -> Boolean.TRUE;
            case "off", "false", "no", "disable" -> Boolean.FALSE;
            default -> null;
        };
    }

    // ======================= tab completion =======================
    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        if (!plugin.isDirector(s)) return List.of();
        List<String> players = Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
        List<String> crews = plugin.data().crews().stream().map(c -> c.name).toList();
        List<String> marks = new ArrayList<>(plugin.data().marks().keySet());
        List<String> scenes = plugin.scenes().all().stream().map(sc -> sc.name).toList();
        List<String> out = switch (cmd.getName().toLowerCase(Locale.ROOT)) {
            case "role" -> switch (a.length) {
                case 1 -> List.of("protagonist", "bg", "list", "clear");
                case 2 -> a[0].equalsIgnoreCase("clear") ? players : List.of("add", "remove");
                case 3 -> players;
                default -> List.of();
            };
            case "crew" -> {
                if (a.length == 1) yield List.of("create", "delete", "set", "remove", "color", "friendlyfire", "glow", "list", "info");
                String sub = a[0].toLowerCase(Locale.ROOT);
                if (a.length == 2) yield switch (sub) {
                    case "set", "add", "remove" -> players;
                    case "create" -> List.of("<name>");
                    default -> crews;
                };
                if (a.length == 3) yield switch (sub) {
                    case "set", "add" -> crews;
                    case "create", "color", "colour" -> Colors.names();
                    case "friendlyfire", "ff", "glow" -> List.of("on", "off");
                    default -> List.of();
                };
                yield List.of();
            }
            case "freeze", "unfreeze", "places" -> a.length == 1 ? plugin.targets().suggestions() : List.of();
            case "cue" -> a.length == 1 ? plugin.targets().suggestions() : List.of();
            case "recording" -> a.length == 1 ? List.of("start", "stop", "mark", "log", "status", "resettakes")
                    : (a.length == 2 && a[0].equalsIgnoreCase("start") ? List.of("0", "3", "5") : List.of());
            case "mark" -> {
                if (a.length == 1) yield List.of("set", "remove", "tp", "assign", "unassign", "list");
                String sub = a[0].toLowerCase(Locale.ROOT);
                if (a.length == 2) yield switch (sub) {
                    case "assign", "unassign" -> players;
                    case "set" -> List.of("<name>");
                    default -> marks;
                };
                if (a.length == 3 && sub.equals("assign")) yield marks;
                yield List.of();
            }
            case "scene" -> {
                if (a.length == 1) yield List.of("create", "delete", "add", "capture", "remove", "shift", "show",
                        "list", "play", "stop", "trigger", "untrigger", "actions");
                if (a.length == 2) yield a[0].equalsIgnoreCase("create") ? List.of("<name>") : scenes;
                String sub = a[0].toLowerCase(Locale.ROOT);
                if (sub.equals("add")) {
                    if (a.length == 3) yield List.of("0", "now", "+1", "+2");
                    if (a.length == 4) yield SceneManager.ACTIONS;
                    if (a.length == 5) {
                        String act = a[3].toLowerCase(Locale.ROOT);
                        if (act.equals("cue") || act.equals("freeze") || act.equals("unfreeze") || act.equals("places")
                                || act.equals("retake") || act.equals("restock")) yield plugin.targets().suggestions();
                        if (act.equals("kit")) yield plugin.kits().names();
                        if (act.equals("record")) yield List.of("start", "stop", "mark");
                        if (act.equals("say")) yield players;
                        if (act.equals("sound")) yield List.of("minecraft:music_disc.cat", "minecraft:entity.player.levelup", "minecraft:block.bell.use");
                    }
                    yield List.of();
                }
                if ((sub.equals("trigger") || sub.equals("untrigger")) && a.length == 3) {
                    List<String> t = new ArrayList<>(List.of("record-start", "record-stop", "every:300"));
                    marks.forEach(m -> t.add("mark:" + m + ":2"));
                    yield t;
                }
                yield List.of();
            }
            case "kit" -> {
                List<String> kits = plugin.kits().names();
                if (a.length == 1) yield List.of("list", "preview", "give", "save", "delete", "assign", "unassign",
                        "assignments", "restock", "snapshot", "retake", "snapshots");
                String sub = a[0].toLowerCase(Locale.ROOT);
                if (a.length == 2) yield switch (sub) {
                    case "preview", "view", "info", "give", "load" -> kits;
                    case "delete", "remove" -> plugin.kits().custom().stream().map(k -> k.name).toList();
                    case "assign", "unassign", "snapshots", "history" -> players;
                    case "restock", "snapshot", "snap", "retake", "reset" -> plugin.targets().suggestions();
                    case "save", "create" -> List.of("<name>");
                    default -> List.of();
                };
                if (a.length == 3) yield switch (sub) {
                    case "give", "load" -> plugin.targets().suggestions();
                    case "assign" -> kits;
                    case "save", "create" -> players;
                    case "retake", "reset" -> List.of("1", "2", "3");
                    default -> List.of();
                };
                if (a.length == 4 && (sub.equals("give") || sub.equals("load"))) yield List.of("add");
                yield List.of();
            }
            case "retake" -> switch (a.length) {
                case 1 -> List.of("world", "inventory", "all");
                case 2 -> a[0].toLowerCase(Locale.ROOT).startsWith("inv") ? plugin.targets().suggestions() : List.of("1", "2", "3");
                case 3 -> a[0].toLowerCase(Locale.ROOT).startsWith("inv") ? List.of("1", "2", "3") : List.of();
                default -> List.of();
            };
            case "takeone" -> a.length == 1 ? List.of("reload") : List.of();
            default -> List.of();
        };
        String last = a.length == 0 ? "" : a[a.length - 1].toLowerCase(Locale.ROOT);
        return out.stream().filter(x -> x.toLowerCase(Locale.ROOT).startsWith(last)).toList();
    }
}
