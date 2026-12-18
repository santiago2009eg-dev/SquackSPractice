package com.squacks.practice;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

public final class Match {
    public enum State { COUNTDOWN, RUNNING, ENDING }

    public final UUID id = UUID.randomUUID();
    public final Mode mode;
    public final Arena arena;
    public final boolean ranked;
    public final boolean training;
    public final List<Set<UUID>> teams = new ArrayList<>();
    public final Set<UUID> alive = new HashSet<>();
    public final Set<UUID> spectators = new HashSet<>();
    public final Set<UUID> settled = new HashSet<>();
    public final Map<UUID, PlayerState> saved = new HashMap<>();
    public final Map<UUID, BotController> bots = new HashMap<>();
    public final Map<UUID, String> names = new HashMap<>();
    public final Map<UUID, Integer> hits = new HashMap<>();
    public final Map<UUID, Integer> kills = new HashMap<>();
    public final Map<UUID, Integer> botKills = new HashMap<>();
    public final Map<UUID, UUID> lastDamager = new HashMap<>();
    public final Map<Block, BlockData> cageBackup = new LinkedHashMap<>();
    public final List<List<Block>> cageLayers = new ArrayList<>();
    public final Map<Block, BlockData> changes = new LinkedHashMap<>();
    public final Set<Entity> entities = new HashSet<>();

    public volatile State state = State.COUNTDOWN;
    public int countdown;
    public int maxBotLevel = 1;
    public boolean botMatch;
    public String botName = "";
    public long startMillis;
    public BukkitTask task;
    public TechniqueTracker tracker;
    public BossBar bar;

    public Match(Mode mode, Arena arena, boolean ranked, int cageHeight) {
        this.mode = mode;
        this.arena = arena;
        this.ranked = ranked && mode.ranked;
        this.training = mode.training;
        for (int i = 0; i < Math.max(1, cageHeight); i++) cageLayers.add(new ArrayList<>());
    }

    public int teamOf(UUID id) {
        for (int i = 0; i < teams.size(); i++) if (teams.get(i).contains(id)) return i;
        return -1;
    }

    public boolean isBot(UUID id) { return bots.containsKey(id); }

    /** Humanos presentes en la partida (jugando o espectando). */
    public Set<UUID> involved() {
        Set<UUID> all = new HashSet<>(saved.keySet());
        all.addAll(spectators);
        return all;
    }
}
