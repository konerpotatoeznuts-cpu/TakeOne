package dev.takeone;

import io.papermc.paper.entity.EntitySerializationFlag;
import io.papermc.paper.event.block.BlockBreakBlockEvent;
import io.papermc.paper.event.player.PlayerOpenSignEvent;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.vehicle.VehicleCreateEvent;
import org.bukkit.event.vehicle.VehicleDamageEvent;
import org.bukkit.event.world.StructureGrowEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

/**
 * /retake world — rewinds blocks and entities near the actors back to how they were when the take
 * started. Every block's ORIGINAL state is journaled the first time it changes (break, place, explosion,
 * fire, fluids, pistons, mobs, containers opened...). Entities near actors are snapshotted at take start
 * (full NBT) or the first time something happens to them; entities that appear during the take are removed.
 */
public final class WorldRewind implements Listener {

    private record BlockKey(UUID world, int x, int y, int z) {
        static BlockKey of(Block b) { return new BlockKey(b.getWorld().getUID(), b.getX(), b.getY(), b.getZ()); }
    }

    private record EntitySnap(byte[] data, Location loc) { }

    private static final class Journal {
        final String label;
        final Map<BlockKey, BlockState> blocks = new LinkedHashMap<>();
        final Map<UUID, EntitySnap> entities = new LinkedHashMap<>();
        final Set<UUID> spawned = new HashSet<>();
        boolean overflow;
        Journal(String label) { this.label = label; }
    }

    private static final BlockFace[] NEIGHBORS = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};

    private final TakeOne plugin;
    private final Deque<Journal> history = new ArrayDeque<>(); // first = current
    private final Map<UUID, List<double[]>> actors = new HashMap<>();
    private BukkitTask actorTask;
    private boolean restoring;

    WorldRewind(TakeOne plugin) {
        this.plugin = plugin;
        actorTask = Bukkit.getScheduler().runTaskTimer(plugin, this::refreshActors, 20L, 20L);
    }

    void shutdown() {
        if (actorTask != null) actorTask.cancel();
    }

    private boolean enabled() { return plugin.getConfig().getBoolean("world-rewind.enabled", true); }
    private double radius() { return plugin.getConfig().getDouble("world-rewind.radius", 100); }
    private Journal current() { return (restoring || history.isEmpty()) ? null : history.peekFirst(); }

    public boolean hasJournal() { return !history.isEmpty(); }
    public int journalCount() { return history.size(); }

    // =============================== start / track ===============================

    /** Called on /recording start. Starts a fresh journal and snapshots entities near the actors. */
    public void begin(String label) {
        if (!enabled() || restoring) return;
        history.addFirst(new Journal(label));
        int max = Math.max(1, plugin.getConfig().getInt("world-rewind.history", 3));
        while (history.size() > max) history.removeLast();
        refreshActors();
        if (plugin.getConfig().getBoolean("world-rewind.rewind-entities", true)) snapshotEntitiesNearActors();
    }

    /** Who counts as an actor: anyone with a role or a crew. If nobody does, everyone online. */
    private List<Player> actorPlayers() {
        List<Player> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (plugin.data().role(p.getUniqueId()) != null || plugin.data().crewOf(p.getUniqueId()) != null) out.add(p);
        }
        if (out.isEmpty()) {
            for (Player p : Bukkit.getOnlinePlayers()) if (p.getGameMode() != GameMode.SPECTATOR) out.add(p);
        }
        return out;
    }

    private void refreshActors() {
        actors.clear();
        for (Player p : actorPlayers()) {
            Location l = p.getLocation();
            actors.computeIfAbsent(l.getWorld().getUID(), k -> new ArrayList<>()).add(new double[]{l.getX(), l.getY(), l.getZ()});
        }
    }

    private boolean near(World w, double x, double y, double z) {
        List<double[]> list = actors.get(w.getUID());
        if (list == null) return false;
        double r = radius(), rSq = r * r;
        for (double[] a : list) {
            double dx = a[0] - x, dy = a[1] - y, dz = a[2] - z;
            if (dx * dx + dy * dy + dz * dz <= rSq) return true;
        }
        return false;
    }

    private boolean near(Block b) { return near(b.getWorld(), b.getX() + 0.5, b.getY() + 0.5, b.getZ() + 0.5); }
    private boolean near(Entity e) { Location l = e.getLocation(); return near(l.getWorld(), l.getX(), l.getY(), l.getZ()); }

    private void record(Block b) {
        Journal j = current();
        if (j == null || !near(b)) return;
        BlockKey k = BlockKey.of(b);
        if (j.blocks.containsKey(k)) return;
        if (j.blocks.size() >= plugin.getConfig().getInt("world-rewind.max-blocks", 250000)) {
            if (!j.overflow) {
                j.overflow = true;
                plugin.getLogger().warning("World rewind journal is full; further changes this take won't be rewound.");
            }
            return;
        }
        j.blocks.put(k, b.getState());
    }

    private void record(BlockState original) {
        Journal j = current();
        if (j == null || !near(original.getBlock())) return;
        j.blocks.putIfAbsent(BlockKey.of(original.getBlock()), original);
    }

    /** Block + its 6 neighbours (catches torches, doors, beds, plants that pop off). */
    private void recordArea(Block b) {
        record(b);
        for (BlockFace f : NEIGHBORS) record(b.getRelative(f));
    }

    private void snapshotEntity(Entity e) {
        Journal j = current();
        if (j == null || e instanceof Player || !plugin.getConfig().getBoolean("world-rewind.rewind-entities", true)) return;
        UUID id = e.getUniqueId();
        if (j.entities.containsKey(id) || j.spawned.contains(id) || !near(e)) return;
        try {
            byte[] data = Bukkit.getUnsafe().serializeEntity(e, EntitySerializationFlag.FORCE);
            j.entities.put(id, new EntitySnap(data, e.getLocation().clone()));
        } catch (Throwable ignored) { }
    }

    private void snapshotEntitiesNearActors() {
        int max = plugin.getConfig().getInt("world-rewind.max-entities", 2000);
        Journal j = current();
        if (j == null) return;
        double r = radius();
        Set<UUID> seen = new HashSet<>();
        for (Player p : actorPlayers()) {
            for (Entity e : p.getWorld().getNearbyEntities(p.getLocation(), r, r, r)) {
                if (j.entities.size() >= max) return;
                if (e instanceof Player || !seen.add(e.getUniqueId())) continue;
                snapshotEntity(e);
            }
        }
    }

    private void trackSpawn(Entity e) {
        Journal j = current();
        if (j == null || e instanceof Player || !near(e)) return;
        if (!j.entities.containsKey(e.getUniqueId())) j.spawned.add(e.getUniqueId());
    }

    // =============================== rewind ===============================

    /** Undo the last {@code count} journals (1 = back to the start of the latest take). */
    public void rewind(CommandSender who, int count) {
        if (restoring) { plugin.msg(who, "<red>Already rewinding — hang on."); return; }
        if (history.isEmpty()) { plugin.msg(who, "<red>Nothing to rewind yet. The world is tracked from /recording start."); return; }
        int n = Math.min(Math.max(1, count), history.size());
        List<Journal> todo = new ArrayList<>();
        for (int i = 0; i < n; i++) todo.add(history.pollFirst()); // newest first
        restoring = true;

        int totalBlocks = todo.stream().mapToInt(j -> j.blocks.size()).sum();
        plugin.msg(who, "<aqua>↺ Rewinding the world: " + totalBlocks + " block change(s) near the actors…");

        Deque<Runnable> steps = new ArrayDeque<>();
        int[] stats = new int[3]; // blocks, entities restored, entities removed
        for (Journal j : todo) {
            // 1) remove what appeared during the take
            steps.add(() -> {
                for (UUID id : j.spawned) {
                    Entity e = Bukkit.getEntity(id);
                    if (e != null && !(e instanceof Player)) { e.remove(); stats[2]++; }
                }
            });
            // 2) blocks, in batches
            List<BlockState> states = new ArrayList<>(j.blocks.values());
            int per = Math.max(100, plugin.getConfig().getInt("world-rewind.blocks-per-tick", 3000));
            for (int i = 0; i < states.size(); i += per) {
                List<BlockState> batch = states.subList(i, Math.min(states.size(), i + per));
                steps.add(() -> {
                    for (BlockState s : batch) {
                        try { s.update(true, false); stats[0]++; } catch (Throwable ignored) { }
                    }
                });
            }
            // 3) entities back (after blocks, so nobody spawns inside a wall)
            steps.add(() -> {
                for (Map.Entry<UUID, EntitySnap> en : j.entities.entrySet()) {
                    Entity existing = Bukkit.getEntity(en.getKey());
                    if (existing instanceof Player) continue;
                    if (existing != null) existing.remove();
                    try {
                        EntitySnap snap = en.getValue();
                        Entity e = Bukkit.getUnsafe().deserializeEntity(snap.data(), snap.loc().getWorld(), false);
                        e.spawnAt(snap.loc());
                        stats[1]++;
                    } catch (Throwable ignored) { }
                }
            });
        }

        String label = todo.get(todo.size() - 1).label;
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            Runnable r = steps.pollFirst();
            if (r != null) {
                r.run();
                return;
            }
            task.cancel();
            restoring = false;
            plugin.msg(who, "<green>↺ World rewound to <white>" + TakeOne.esc(label) + "</white>: " + stats[0] + " blocks, "
                    + stats[1] + " entities restored, " + stats[2] + " removed.");
            plugin.recording().logEvent("WORLD REWIND to " + label);
            // keep tracking until the next take, so fiddling before the next /recording start is undoable too
            begin(label + " (after rewind)");
        }, 1L, 1L);
    }

    // =============================== block events ===============================

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) { recordArea(e.getBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (e instanceof BlockMultiPlaceEvent m) m.getReplacedBlockStates().forEach(this::record);
        else record(e.getBlockReplacedState());
        for (BlockFace f : NEIGHBORS) record(e.getBlock().getRelative(f));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent e) {
        e.blockList().forEach(this::recordArea);
        snapshotEntitiesNear(e.getLocation());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        if (e.getExplodedBlockState() != null) record(e.getExplodedBlockState());
        e.blockList().forEach(this::recordArea);
        snapshotEntitiesNear(e.getBlock().getLocation());
    }

    private void snapshotEntitiesNear(Location l) {
        if (current() == null) return;
        for (Entity en : l.getWorld().getNearbyEntities(l, 10, 10, 10)) snapshotEntity(en);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTntPrime(TNTPrimeEvent e) { record(e.getBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) { recordArea(e.getBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent e) { record(e.getBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent e) { record(e.getBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFade(BlockFadeEvent e) { record(e.getBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onForm(BlockFormEvent e) { record(e.getBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFlow(BlockFromToEvent e) { record(e.getToBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLiquidBreak(BlockBreakBlockEvent e) { record(e.getBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDecay(LeavesDecayEvent e) { record(e.getBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGrow(BlockGrowEvent e) { record(e.getBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onStructureGrow(StructureGrowEvent e) {
        record(e.getLocation().getBlock());
        for (BlockState s : e.getBlocks()) record(s.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFertilize(BlockFertilizeEvent e) {
        record(e.getBlock());
        for (BlockState s : e.getBlocks()) record(s.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSponge(SpongeAbsorbEvent e) {
        record(e.getBlock());
        for (BlockState s : e.getBlocks()) record(s.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent e) {
        recordArea(e.getBlock());
        for (Block b : e.getBlocks()) { record(b); record(b.getRelative(e.getDirection())); }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent e) {
        recordArea(e.getBlock());
        record(e.getBlock().getRelative(e.getDirection(), 1));
        for (Block b : e.getBlocks()) { record(b); record(b.getRelative(e.getDirection())); }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityChangeBlock(EntityChangeBlockEvent e) {
        record(e.getBlock());
        snapshotEntity(e.getEntity()); // e.g. sand turning into a falling block, endermen
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSign(SignChangeEvent e) { record(e.getBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSignOpen(PlayerOpenSignEvent e) { record(e.getSign().getBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent e) { record(e.getBlock()); record(e.getBlockClicked()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) { record(e.getBlockClicked()); record(e.getBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCauldron(CauldronLevelChangeEvent e) { record(e.getBlock()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMoisture(MoistureChangeEvent e) { record(e.getBlock()); }

    /** Opening a chest/barrel/furnace saves its contents first, so looted chests refill on rewind. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent e) {
        InventoryHolder h = e.getInventory().getHolder(false);
        if (h instanceof Container c) record(c.getBlock());
        else if (h instanceof org.bukkit.block.DoubleChest dc) {
            if (dc.getLeftSide(false) instanceof Container l) record(l.getBlock());
            if (dc.getRightSide(false) instanceof Container r) record(r.getBlock());
        } else if (h instanceof Entity en) snapshotEntity(en); // chest minecarts, donkeys...
    }

    // =============================== entity events ===============================

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(EntitySpawnEvent e) { trackSpawn(e.getEntity()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityPlace(EntityPlaceEvent e) { trackSpawn(e.getEntity()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHangingPlace(HangingPlaceEvent e) { trackSpawn(e.getEntity()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onVehicleCreate(VehicleCreateEvent e) { trackSpawn(e.getVehicle()); }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) { snapshotEntity(e.getEntity()); }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakEvent e) { snapshotEntity(e.getEntity()); }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onVehicleDamage(VehicleDamageEvent e) { snapshotEntity(e.getVehicle()); }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent e) { snapshotEntity(e.getRightClicked()); }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onArmorStand(PlayerArmorStandManipulateEvent e) { snapshotEntity(e.getRightClicked()); }
}
