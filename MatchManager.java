package com.squacks.practice;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;

import java.io.File;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Ciclo de vida completo de las partidas: creación, jaulas, cuenta atrás, combate, fin y limpieza. */
public final class MatchManager {
    private static final Material[] CAGE_COLORS = {
            Material.RED_STAINED_GLASS, Material.BLUE_STAINED_GLASS,
            Material.LIME_STAINED_GLASS, Material.YELLOW_STAINED_GLASS};
    private static final Title.Times TIMES =
            Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(800), Duration.ofMillis(200));

    private final SquackSPractice plugin;
    private final Map<UUID, Match> byPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, Match> aimTargets = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> crystalOwners = new ConcurrentHashMap<>();
    private final Set<Match> matches = ConcurrentHashMap.newKeySet();
    private final MiniMessage mm = MiniMessage.miniMessage();

    public MatchManager(SquackSPractice plugin) { this.plugin = plugin; }

    public Match get(Player p) { return byPlayer.get(p.getUniqueId()); }
    public Match get(UUID id) { return byPlayer.get(id); }
    public Collection<Match> all() { return matches; }
    public int activeMatches() { return matches.size(); }

    public void registerAim(UUID entity, Match m) { aimTargets.put(entity, m); }
    public void unregisterAim(UUID entity) { aimTargets.remove(entity); }
    public Match aimMatch(UUID entity) { return aimTargets.get(entity); }

    // ------------------------------------------------------------------ creación

    /** La arena debe haberse reservado antes con ArenaManager#claimFree. */
    public Match create(Mode mode, Arena arena, List<TeamSpec> teams, boolean ranked) {
        int radius = Math.max(1, Math.min(2, plugin.getConfig().getInt("match.cage.radius", 1)));
        int height = Math.max(2, Math.min(5, plugin.getConfig().getInt("match.cage.height", 3)));
        Match m = new Match(mode, arena, ranked, height);
        m.countdown = plugin.getConfig().getInt("match.countdown", 5);
        matches.add(m);
        try {
            KitGenerator.Kit kit = KitGenerator.generate(mode); // mismo kit para todos: azar justo
            plugin.gates().close(arena); // por si quedaron arriba tras una caída
            for (int t = 0; t < teams.size(); t++) {
                boolean gated = plugin.gates().has(arena, t);
                double spacing = gated ? 1 : 2 * radius + 2;
                TeamSpec ts = teams.get(t);
                Set<UUID> ids = new HashSet<>();
                m.teams.add(ids);
                Location base = (t == 0) ? arena.spawn1 : arena.spawn2;
                int i = 0;
                for (Player p : ts.players()) {
                    UUID id = p.getUniqueId();
                    ids.add(id);
                    m.alive.add(id);
                    m.names.put(id, p.getName());
                    PlayerState st = PlayerState.capture(p);
                    m.saved.put(id, st);
                    persistState(id, st);
                    byPlayer.put(id, m);
                    Location spawn = spawnPoint(base, i++, spacing);
                    if (!gated) buildCage(m, spawn, t, radius);
                    prepare(p, kit, mode);
                    p.teleport(spawn);
                }
                for (BotSpec bs : ts.bots()) {
                    BotManager bm = plugin.bots();
                    if (bm == null || !bm.available()) throw new IllegalStateException("bots-unavailable");
                    Location spawn = spawnPoint(base, i++, spacing);
                    if (!gated) buildCage(m, spawn, t, radius);
                    LivingEntity be = bm.spawn(bs, spawn);
                    if (be == null) throw new IllegalStateException("bot-spawn-failed");
                    UUID id = be.getUniqueId();
                    ids.add(id);
                    m.alive.add(id);
                    m.names.put(id, bs.name());
                    byPlayer.put(id, m);
                    BotController c = new BotController(plugin, m, be, bs, bm.profile(bs.level()), mode.botPassive);
                    c.loadKit(kit);
                    m.bots.put(id, c);
                    m.maxBotLevel = Math.max(m.maxBotLevel, bs.level());
                    m.botMatch = true;
                    m.botName = bs.name();
                    bm.equip(be, kit.armor().clone(), c.weapon());
                    be.setMaximumNoDamageTicks(mode.noHitDelay ? 0 : 20);
                    be.setHealth(maxHealth(be));
                }
            }
            if (mode.technique != null) m.tracker = new TechniqueTracker(mode.technique);
            for (UUID id : m.saved.keySet()) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) refreshVisibility(p);
            }
            m.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> tick(m), 10L, 20L);
            plugin.logs().log("Partida " + m.id.toString().substring(0, 8) + " iniciada: " + mode.id + " en " + arena.name
                    + " " + m.names.values());
        } catch (RuntimeException ex) {
            plugin.logs().log("ERROR creando partida: " + ex);
            cleanup(m);
            throw ex;
        }
        return m;
    }

    private Location spawnPoint(Location base, int index, double spacing) {
        Location spawn = base.clone().add(index * spacing, 0, 0);
        spawn.setX(spawn.getBlockX() + 0.5);
        spawn.setZ(spawn.getBlockZ() + 0.5);
        return spawn;
    }

    private void persistState(UUID id, PlayerState st) {
        try {
            st.save(stateFile(id));
        } catch (Exception e) {
            plugin.getLogger().warning("No se pudo guardar el estado de " + id + ": " + e.getMessage());
        }
    }

    public File stateFile(UUID id) { return new File(plugin.getDataFolder(), "state/" + id + ".yml"); }

    /** Recupera inventarios de jugadores cuyo estado quedó en disco (caída del servidor). */
    public void recover(Player p) {
        File f = stateFile(p.getUniqueId());
        if (!f.exists() || get(p) != null) return;
        try {
            PlayerState.load(f).restore(p, plugin.lobby());
            plugin.logs().log("Inventario restaurado tras caída: " + p.getName());
        } catch (Exception e) {
            plugin.getLogger().severe("No se pudo restaurar el estado de " + p.getName() + ": " + e);
            return;
        }
        f.delete();
    }

    private void buildCage(Match m, Location center, int team, int radius) {
        Material glass = CAGE_COLORS[team % CAGE_COLORS.length];
        Block origin = center.getBlock();
        for (int y = 0; y < m.cageLayers.size(); y++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                    Block b = origin.getRelative(dx, y, dz);
                    m.cageBackup.putIfAbsent(b, b.getBlockData());
                    b.setType(glass, false);
                    m.cageLayers.get(y).add(b);
                }
            }
        }
    }

    private void prepare(Player p, KitGenerator.Kit kit, Mode mode) {
        p.leaveVehicle();
        p.setGameMode(GameMode.SURVIVAL);
        for (PotionEffect e : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(e.getType());
        p.getInventory().clear();
        p.getInventory().setArmorContents(kit.armor().clone());
        if (kit.offhand() != null) p.getInventory().setItemInOffHand(kit.offhand().clone());
        for (int i = 0; i < 36; i++) {
            if (kit.inventory()[i] != null) p.getInventory().setItem(i, kit.inventory()[i].clone());
        }
        p.setHealth(maxHealth(p));
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setLevel(0);
        p.setExp(0f);
        p.setFireTicks(0);
        p.setFallDistance(0f);
        p.setAllowFlight(false);
        p.setMaximumNoDamageTicks(mode.noHitDelay ? 0 : 20);
        p.setNoDamageTicks(0);
        p.updateInventory();
    }

    private double maxHealth(LivingEntity p) {
        return p.getAttribute(Attribute.MAX_HEALTH) != null ? p.getAttribute(Attribute.MAX_HEALTH).getValue() : 20.0;
    }

    /** Práctica contra un bot (o aim training en solitario). level 0 = aleatorio. */
    public boolean startBotMatch(Player p, Mode mode, int level, boolean squack) {
        return startBotMatch(p, mode, level, squack, null);
    }

    /** map = nombre de la arena elegida, o null para una al azar de la modalidad. */
    public boolean startBotMatch(Player p, Mode mode, int level, boolean squack, String map) {
        Messages msg = plugin.messages();
        if (get(p) != null) { msg.send(p, "already-in-match"); return false; }
        BotManager bm = plugin.bots();
        boolean aim = "aim".equals(mode.technique) || "bow".equals(mode.technique)
                || "punteria".equals(mode.technique); // modalidades sin bot
        if (!aim && (bm == null || !bm.available())) { msg.send(p, "bots-unavailable"); return false; }
        Arena a = plugin.maps().claim(mode.id, map);
        if (a == null) { msg.send(p, "no-arena"); return false; }
        plugin.queue().remove(p.getUniqueId());
        List<TeamSpec> teams = new ArrayList<>();
        teams.add(TeamSpec.of(p));
        if (!aim) {
            int lvl = level <= 0 ? bm.randomLevel() : level;
            BotSpec spec = squack ? bm.squackSpec() : bm.randomSpec(lvl, new HashSet<>());
            teams.add(TeamSpec.bots(new ArrayList<>(List.of(spec))));
        }
        try {
            create(mode, a, teams, false);
        } catch (RuntimeException ex) {
            msg.send(p, "match-error");
            return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ ciclo

    private void tick(Match m) {
        try {
            switch (m.state) {
                case COUNTDOWN -> {
                    if (m.countdown > 0) {
                        countdownTitle(m, m.countdown);
                        m.countdown--;
                    } else {
                        open(m);
                    }
                }
                case RUNNING -> {
                    int max = m.mode.maxSeconds;
                    if (max > 0 && (System.currentTimeMillis() - m.startMillis) / 1000 >= max) end(m, -1);
                }
                default -> { }
            }
        } catch (Exception ex) {
            plugin.getLogger().severe("Error en la partida " + m.id + ": " + ex);
            plugin.logs().log("ERROR partida " + m.id + ": " + ex);
            end(m, -1);
        }
    }

    public void title(Player p, Component main, Component sub) {
        PlayerData d = plugin.data().cached(p.getUniqueId());
        if (d != null && !d.titlesOn) {
            p.sendMessage(main);
            return;
        }
        p.showTitle(Title.title(main, sub, TIMES));
    }

    private void countdownTitle(Match m, int n) {
        String color = n <= 1 ? "red" : n == 2 ? "gold" : "green";
        for (Player p : players(m)) {
            title(p, mm.deserialize("<" + color + "><bold>" + n), plugin.messages().plain("title-countdown-sub"));
            Sfx.play(plugin, p, "countdown", n <= 1 ? 1.6f : 1.0f);
        }
    }

    /** Abre todas las jaulas de forma sincronizada: capa a capa, de abajo hacia arriba. */
    private void open(Match m) {
        m.state = Match.State.RUNNING;
        plugin.gates().open(m.arena);
        m.startMillis = System.currentTimeMillis();
        for (Player p : players(m)) {
            title(p, plugin.messages().plain(m.mode.training ? "title-start" : "title-fight"), Component.empty());
            Sfx.play(plugin, p, "fight", 1.2f);
        }
        for (int y = 0; y < m.cageLayers.size(); y++) {
            final int layer = y;
            Bukkit.getScheduler().runTaskLater(plugin, () -> openLayer(m, layer), y * 3L);
        }
        if (m.mode.maxSeconds > 0) {
            m.bar = BossBar.bossBar(Component.text(" "), 1f, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
            for (Player p : players(m)) p.showBossBar(m.bar);
        }
        plugin.training().onStart(m);
    }

    private void openLayer(Match m, int layer) {
        for (Block b : m.cageLayers.get(layer)) {
            BlockData original = m.cageBackup.remove(b);
            if (original != null) {
                b.setBlockData(original, false);
                b.getWorld().spawnParticle(Particle.CLOUD, b.getLocation().add(0.5, 0.5, 0.5), 2, 0.2, 0.2, 0.2, 0.01);
            }
        }
    }

    // ------------------------------------------------------------------ eliminación y fin

    public void eliminate(Match m, LivingEntity victim, LivingEntity killer) {
        if (m.state != Match.State.RUNNING) return;
        UUID id = victim.getUniqueId();
        if (!m.alive.remove(id)) return;
        String vname = m.names.getOrDefault(id, victim.getName());

        if (killer != null && !killer.equals(victim)) {
            UUID kid = killer.getUniqueId();
            m.kills.merge(kid, 1, Integer::sum);
            if (m.bots.containsKey(id) && !m.bots.containsKey(kid)) m.botKills.merge(kid, 1, Integer::sum);
            broadcast(m, plugin.messages().get("kill", "victim", vname, "killer", m.names.getOrDefault(kid, killer.getName())));
        } else {
            broadcast(m, plugin.messages().get("death", "victim", vname));
        }
        victim.getWorld().spawnParticle(Particle.SMOKE, victim.getLocation().add(0, 1, 0), 30, 0.3, 0.5, 0.3, 0.02);
        victim.getWorld().playSound(victim.getLocation(), "entity.player.death", 1f, 1f);

        if (m.bots.containsKey(id)) {
            m.bots.remove(id);
            byPlayer.remove(id);
            plugin.bots().destroy(id);
        } else if (victim instanceof Player pv) {
            m.spectators.add(id);
            pv.setFireTicks(0);
            pv.setHealth(maxHealth(pv));
            pv.getInventory().clear();
            pv.setGameMode(GameMode.SPECTATOR);
            pv.teleport(m.arena.spectatorSpawn());
            title(pv, plugin.messages().plain("title-defeat"), botSub(m, false));
            pv.sendMessage(plugin.messages().get("eliminated-options"));
        }
        checkEnd(m);
    }

    private String levelName(Match m) {
        return plugin.bots() != null ? plugin.bots().profile(m.maxBotLevel).display : String.valueOf(m.maxBotLevel);
    }

    private Component botSub(Match m, boolean win) {
        if (!m.botMatch) return Component.empty();
        return plugin.messages().plain(win ? "bot-victory-sub" : "bot-defeat-sub",
                "mode", m.mode.display, "level", levelName(m));
    }

    /** Resumen en el chat al terminar contra un bot: resultado, vida que le quedó al bot y botones. */
    private void sendBotSummary(Match m, int winnerTeam) {
        double hp = 0;
        for (UUID id : m.bots.keySet()) {
            Entity be = Bukkit.getEntity(id);
            if (be instanceof LivingEntity le && le.isValid()) hp = Math.max(hp, le.getHealth());
        }
        String hearts = String.format("%.1f", hp / 2.0).replace('.', ',');
        for (UUID u : m.involved()) {
            Player p = Bukkit.getPlayer(u);
            int team = m.teamOf(u);
            if (p == null || team < 0) continue;
            String result = winnerTeam < 0 ? "<yellow><bold>EMPATE" : team == winnerTeam ? "<green><bold>VICTORIA" : "<red><bold>DERROTA";
            p.sendMessage(plugin.messages().plain("bot-summary", "mode", m.mode.display, "modeid", m.mode.id,
                    "level", levelName(m), "levelnum", String.valueOf(m.maxBotLevel), "result", result, "hp", hearts));
        }
    }

    private void checkEnd(Match m) {
        if (m.state == Match.State.ENDING) return;
        if (m.training) {
            boolean humanAlive = false;
            for (UUID u : m.alive) if (!m.bots.containsKey(u)) { humanAlive = true; break; }
            if (!humanAlive) end(m, -1);
            return;
        }
        Set<Integer> aliveTeams = new HashSet<>();
        for (UUID u : m.alive) aliveTeams.add(m.teamOf(u));
        if (aliveTeams.size() <= 1) end(m, aliveTeams.isEmpty() ? -1 : aliveTeams.iterator().next());
    }

    public void forceEnd(Match m) { end(m, -1); }

    private void end(Match m, int winnerTeam) {
        if (m.state == Match.State.ENDING) return;
        boolean wasRunning = m.state == Match.State.RUNNING;
        m.state = Match.State.ENDING;
        int secs = wasRunning ? (int) ((System.currentTimeMillis() - m.startMillis) / 1000) : 0;
        if (wasRunning && !m.training) plugin.progression().finish(m, winnerTeam, secs);

        for (UUID u : m.involved()) {
            Player p = Bukkit.getPlayer(u);
            int team = m.teamOf(u);
            if (p == null || team < 0) continue;
            if (m.training) {
                title(p, plugin.messages().plain("title-draw"), Component.empty());
                if (m.tracker != null && wasRunning) for (String line : m.tracker.summary()) p.sendMessage(mm.deserialize(line));
            } else if (winnerTeam < 0) {
                title(p, plugin.messages().plain("title-draw"), Component.empty());
            } else if (team == winnerTeam) {
                title(p, plugin.messages().plain("title-victory"), botSub(m, true));
                Sfx.play(plugin, p, "victory", 1f);
                PlayerData d = plugin.data().cached(u);
                plugin.rewards().playEffect(p, d == null ? "" : d.effect);
            }
        }
        if (wasRunning && m.botMatch && !m.training) sendBotSummary(m, winnerTeam);
        plugin.logs().log("Partida " + m.id.toString().substring(0, 8) + " terminada (" + m.mode.id + ") ganador equipo "
                + winnerTeam + ", " + secs + "s");
        long delay = Math.max(1, plugin.getConfig().getInt("match.end-delay", 5)) * 20L;
        if (wasRunning && EndMenu.applies(m.mode)) {
            plugin.endMenu().show(m);
            delay = 600L; // 30 s para elegir Repetir o Salir; después sale solo
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> cleanup(m), delay);
    }

    /** Cierra ya una partida terminada (botones Repetir / Salir). */
    public void finishNow(Match m) {
        if (m.state == Match.State.ENDING) cleanup(m);
    }

    private void cleanup(Match m) {
        if (!matches.remove(m)) return;
        if (m.task != null) m.task.cancel();
        for (Map.Entry<Block, BlockData> e : new ArrayList<>(m.cageBackup.entrySet())) {
            e.getKey().setBlockData(e.getValue(), false);
        }
        m.cageBackup.clear();
        // Limpieza de arena: bloques colocados/destruidos y entidades creadas durante la partida.
        for (Map.Entry<Block, BlockData> e : new ArrayList<>(m.changes.entrySet())) {
            e.getKey().setBlockData(e.getValue(), false);
        }
        m.changes.clear();
        plugin.gates().close(m.arena);
        for (Entity e : m.entities) {
            crystalOwners.remove(e.getUniqueId());
            if (e.isValid()) e.remove();
        }
        m.entities.clear();
        purgeLeftovers(m);
        if (m.tracker != null && m.tracker.aimTarget != null) {
            unregisterAim(m.tracker.aimTarget.getUniqueId());
            m.tracker.aimTarget.remove();
        }
        for (UUID b : new ArrayList<>(m.bots.keySet())) {
            byPlayer.remove(b);
            plugin.bots().destroy(b);
        }
        m.bots.clear();
        for (UUID id : new ArrayList<>(m.saved.keySet())) restorePlayer(m, id);
        m.arena.busy = false;
    }

    private void restorePlayer(Match m, UUID id) {
        PlayerState s = m.saved.remove(id);
        byPlayer.remove(id, m);
        m.alive.remove(id);
        m.spectators.remove(id);
        Player p = Bukkit.getPlayer(id);
        if (p != null) {
            if (m.bar != null) p.hideBossBar(m.bar);
            if (s != null) {
                s.restore(p, plugin.lobby());
                refreshVisibility(p);
            }
        }
        if (s != null) stateFile(id).delete();
    }

    /** Salir (voluntario o por desconexión). Devuelve true si estaba en una partida. */
    public boolean leave(Player p) {
        UUID id = p.getUniqueId();
        Match m = byPlayer.get(id);
        if (m == null) return false;
        boolean wasAlive = m.alive.contains(id);
        if (wasAlive && m.state == Match.State.RUNNING && !m.training) {
            plugin.progression().forfeit(m, id, (int) ((System.currentTimeMillis() - m.startMillis) / 1000));
        }
        restorePlayer(m, id);
        if (wasAlive && m.state != Match.State.ENDING) {
            broadcast(m, plugin.messages().get("player-left", "player", p.getName()));
            checkEnd(m);
        }
        // si se fue con /practice leave o se desconectó en la pantalla final, se libera la arena
        if (m.state == Match.State.ENDING && EndMenu.applies(m.mode) && m.saved.isEmpty()) cleanup(m);
        return true;
    }

    public void addSpectator(Player p, Match m) {
        UUID id = p.getUniqueId();
        PlayerState st = PlayerState.capture(p);
        m.saved.put(id, st);
        persistState(id, st);
        byPlayer.put(id, m);
        m.spectators.add(id);
        p.getInventory().clear();
        p.setGameMode(GameMode.SPECTATOR);
        p.teleport(m.arena.spectatorSpawn());
        if (m.bar != null) p.showBossBar(m.bar);
        refreshVisibility(p);
    }

    public void shutdown() {
        for (Match m : new ArrayList<>(matches)) cleanup(m);
    }

    // ------------------------------------------------------------------ utilidades

    /** Registra el bloque original para revertirlo al terminar la partida. */
    public void recordChange(Match m, Block b, BlockData original) {
        m.changes.putIfAbsent(b, original);
    }

    /** Cristales del End: quién los puso (para atribuir las bajas). */
    public void registerCrystal(UUID crystal, UUID owner) { crystalOwners.put(crystal, owner); }

    public UUID crystalOwner(UUID crystal) { return crystalOwners.get(crystal); }

    /** Las telarañas colocadas desaparecen solas pasados unos segundos (y siempre al terminar la partida). */
    public void scheduleWebRemoval(Match m, Block b) {
        long ticks = Math.max(20L, plugin.getConfig().getInt("match.web-seconds", 10) * 20L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (b.getType() == Material.COBWEB && m.changes.containsKey(b)) {
                b.setBlockData(m.changes.remove(b), false);
            }
        }, ticks);
    }

    /** Elimina objetos sueltos, bloques cayendo, cristales y proyectiles que hayan quedado en la arena. */
    private void purgeLeftovers(Match m) {
        Location a = m.arena.spawn1, b = m.arena.spawn2;
        if (a.getWorld() == null) return;
        Location c = new Location(a.getWorld(), (a.getX() + b.getX()) / 2, (a.getY() + b.getY()) / 2, (a.getZ() + b.getZ()) / 2);
        double r = plugin.getConfig().getDouble("match.cleanup-radius", 40);
        for (Entity en : a.getWorld().getNearbyEntities(c, r, r, r)) {
            if (en instanceof org.bukkit.entity.Item || en instanceof org.bukkit.entity.ExperienceOrb
                    || en instanceof org.bukkit.entity.FallingBlock || en instanceof org.bukkit.entity.TNTPrimed
                    || en instanceof org.bukkit.entity.EnderCrystal || en instanceof org.bukkit.entity.Projectile
                    || en instanceof org.bukkit.entity.AreaEffectCloud) {
                crystalOwners.remove(en.getUniqueId());
                en.remove();
            }
        }
    }

    /** Partida cuya arena está cerca de esta ubicación (para registrar cambios y entidades). */
    public Match matchNear(Location l) {
        double r = plugin.getConfig().getDouble("match.arena-radius", 60);
        Match best = null;
        double bd = Double.MAX_VALUE;
        for (Match m : matches) {
            Location a = m.arena.spawn1;
            if (a.getWorld() == null || !a.getWorld().equals(l.getWorld())) continue;
            double d = Math.min(a.distanceSquared(l), m.arena.spawn2.distanceSquared(l));
            if (d <= r * r && d < bd) { bd = d; best = m; }
        }
        return best;
    }

    /** Cada jugador solo ve a los de su mismo contexto (misma partida, o todos en el lobby). */
    public void refreshVisibility(Player p) {
        Match pm = byPlayer.get(p.getUniqueId());
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (o.equals(p)) continue;
            Match om = byPlayer.get(o.getUniqueId());
            if (pm == om && (pm != null || java.util.Objects.equals(DimensionManager.of(p), DimensionManager.of(o)))) {
                p.showPlayer(plugin, o);
                o.showPlayer(plugin, p);
            } else {
                p.hidePlayer(plugin, o);
                o.hidePlayer(plugin, p);
            }
        }
    }

    public List<Player> players(Match m) {
        List<Player> l = new ArrayList<>();
        for (UUID u : m.involved()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) l.add(p);
        }
        return l;
    }

    private void broadcast(Match m, Component c) {
        for (Player p : players(m)) p.sendMessage(c);
    }
}
