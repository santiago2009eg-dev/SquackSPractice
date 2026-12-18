package com.squacks.practice;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BlockVector;

import java.io.File;
import java.io.IOException;
import java.util.*;

/** Vallas (rejas) que suben al terminar la cuenta regresiva. Se guardan en gates.yml. */
public final class GateManager {
    private static final int MAX_VOLUME = 4000;

    private record Gate(String world, int lift, Map<BlockVector, String> blocks, Set<BlockVector> free) {}

    private final SquackSPractice plugin;
    private final Map<String, Gate> gates = new LinkedHashMap<>();
    private final Map<String, BukkitTask> running = new HashMap<>();
    private final Map<UUID, Location> pos1 = new HashMap<>();

    public GateManager(SquackSPractice plugin) { this.plugin = plugin; }

    private static String key(String arena, int n) { return arena.toLowerCase(Locale.ROOT) + ":" + n; }

    private File file() { return new File(plugin.getDataFolder(), "gates.yml"); }

    private static boolean isGate(Material m) {
        return Tag.FENCES.isTagged(m) || Tag.FENCE_GATES.isTagged(m) || m == Material.IRON_BARS;
    }

    public boolean has(Arena a, int team) { return gates.containsKey(key(a.name, team + 1)); }

    public void load() {
        gates.clear();
        ConfigurationSection root = YamlConfiguration.loadConfiguration(file()).getConfigurationSection("gates");
        if (root == null) return;
        for (String k : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(k);
            if (s == null) continue;
            Map<BlockVector, String> blocks = new LinkedHashMap<>();
            for (String line : s.getStringList("blocks")) {
                String[] p = line.split(";", 2);
                blocks.put(vec(p[0]), p[1]);
            }
            Set<BlockVector> free = new HashSet<>();
            for (String line : s.getStringList("free")) free.add(vec(line));
            gates.put(k.replace('/', ':'), new Gate(s.getString("world", ""), s.getInt("lift"), blocks, free));
        }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<String, Gate> e : gates.entrySet()) {
            ConfigurationSection s = y.createSection("gates." + e.getKey().replace(':', '/'));
            Gate g = e.getValue();
            s.set("world", g.world);
            s.set("lift", g.lift);
            List<String> b = new ArrayList<>();
            g.blocks.forEach((v, data) -> b.add(str(v) + ";" + data));
            s.set("blocks", b);
            s.set("free", g.free.stream().map(GateManager::str).toList());
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file());
        } catch (IOException e) {
            plugin.getLogger().severe("No se pudo guardar gates.yml: " + e.getMessage());
        }
    }

    private static String str(BlockVector v) { return v.getBlockX() + "," + v.getBlockY() + "," + v.getBlockZ(); }

    private static BlockVector vec(String s) {
        String[] p = s.split(",");
        return new BlockVector(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
    }

    public void command(Player p, String[] a) {
        Messages msg = plugin.messages();
        if (a.length < 5 || !(a[3].equals("1") || a[3].equals("2"))) { msg.send(p, "gate-usage"); return; }
        Arena ar = plugin.arenas().get(a[2]);
        if (ar == null) { msg.send(p, "arena-missing"); return; }
        if (ar.busy) { msg.send(p, "arena-busy"); return; }
        int n = Integer.parseInt(a[3]);
        String k = key(ar.name, n);
        if (running.containsKey(k)) { msg.send(p, "arena-busy"); return; }
        switch (a[4].toLowerCase(Locale.ROOT)) {
            case "pos1", "pos2" -> {
                Block b = p.getTargetBlockExact(10);
                if (b == null) { msg.send(p, "gate-look"); return; }
                if (a[4].equalsIgnoreCase("pos1")) {
                    pos1.put(p.getUniqueId(), b.getLocation());
                    msg.send(p, "gate-pos1");
                    return;
                }
                Location first = pos1.get(p.getUniqueId());
                if (first == null || !b.getWorld().equals(first.getWorld())) { msg.send(p, "gate-need-pos1"); return; }
                Gate g = capture(first.getBlock(), b);
                if (g == null) { msg.send(p, "gate-empty"); return; }
                gates.put(k, g);
                pos1.remove(p.getUniqueId());
                save();
                msg.send(p, "gate-saved", "n", a[3], "count", String.valueOf(g.blocks.size()));
            }
            case "probar" -> {
                if (!gates.containsKey(k)) { msg.send(p, "gate-none"); return; }
                ar.busy = true; // que no empiece una partida aquí durante la prueba
                raise(k);
                Bukkit.getScheduler().runTaskLater(plugin, () -> { reset(k); ar.busy = false; },
                        gates.get(k).lift * 4L + 60L);
            }
            case "borrar" -> {
                if (gates.remove(k) == null) { msg.send(p, "gate-none"); return; }
                save();
                msg.send(p, "gate-deleted");
            }
            default -> msg.send(p, "gate-usage");
        }
    }

    private Gate capture(Block c1, Block c2) {
        int x1 = Math.min(c1.getX(), c2.getX()), x2 = Math.max(c1.getX(), c2.getX());
        int y1 = Math.min(c1.getY(), c2.getY()), y2 = Math.max(c1.getY(), c2.getY());
        int z1 = Math.min(c1.getZ(), c2.getZ()), z2 = Math.max(c1.getZ(), c2.getZ());
        if ((long) (x2 - x1 + 1) * (y2 - y1 + 1) * (z2 - z1 + 1) > MAX_VOLUME) return null;
        World w = c1.getWorld();
        Map<BlockVector, String> blocks = new LinkedHashMap<>();
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) {
            Block b = w.getBlockAt(x, y, z);
            if (!isGate(b.getType())) continue;
            blocks.put(new BlockVector(x, y, z), b.getBlockData().getAsString());
            low = Math.min(low, y);
            high = Math.max(high, y);
        }
        if (blocks.isEmpty()) return null;
        int lift = high - low + 1;
        // Posiciones por donde la valla puede verse al subir; el resto se "mete" en la pared o el techo.
        Set<BlockVector> free = new HashSet<>();
        for (BlockVector v : blocks.keySet()) {
            for (int s = 1; s <= lift; s++) {
                BlockVector t = new BlockVector(v.getBlockX(), v.getBlockY() + s, v.getBlockZ());
                if (blocks.containsKey(t) || w.getBlockAt(t.getBlockX(), t.getBlockY(), t.getBlockZ()).getType().isAir()) free.add(t);
            }
        }
        return new Gate(w.getName(), lift, blocks, free);
    }

    private void frame(Gate g, World w, int step) {
        Set<BlockVector> clear = new HashSet<>(g.free);
        clear.addAll(g.blocks.keySet());
        for (BlockVector v : clear) w.getBlockAt(v.getBlockX(), v.getBlockY(), v.getBlockZ()).setType(Material.AIR, false);
        for (Map.Entry<BlockVector, String> e : g.blocks.entrySet()) {
            BlockVector t = new BlockVector(e.getKey().getBlockX(), e.getKey().getBlockY() + step, e.getKey().getBlockZ());
            if (step > 0 && !g.free.contains(t)) continue;
            BlockData data = Bukkit.createBlockData(e.getValue());
            w.getBlockAt(t.getBlockX(), t.getBlockY(), t.getBlockZ()).setBlockData(data, false);
        }
    }

    private void raise(String k) {
        Gate g = gates.get(k);
        if (g == null || running.containsKey(k)) return;
        World w = Bukkit.getWorld(g.world);
        if (w == null) return;
        running.put(k, new BukkitRunnable() {
            int step = 0;

            @Override
            public void run() {
                frame(g, w, ++step);
                BlockVector v = g.blocks.keySet().iterator().next();
                w.playSound(new Location(w, v.getX(), v.getY(), v.getZ()), "block.piston.extend", 1f, 0.7f);
                if (step >= g.lift) {
                    cancel();
                    running.remove(k);
                }
            }
        }.runTaskTimer(plugin, 0L, 4L));
    }

    private void reset(String k) {
        BukkitTask t = running.remove(k);
        if (t != null) t.cancel();
        Gate g = gates.get(k);
        if (g == null) return;
        World w = Bukkit.getWorld(g.world);
        if (w != null) frame(g, w, 0);
    }

    public void open(Arena a) {
        raise(key(a.name, 1));
        raise(key(a.name, 2));
    }

    public void close(Arena a) {
        reset(key(a.name, 1));
        reset(key(a.name, 2));
    }

    public void remove(String arena) {
        boolean r = gates.remove(key(arena, 1)) != null;
        r |= gates.remove(key(arena, 2)) != null;
        if (r) save();
    }
}
