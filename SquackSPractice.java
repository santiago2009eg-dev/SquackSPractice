package com.squacks.practice;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;

public final class SquackSPractice extends JavaPlugin {

    private LogService logs;
    private Messages messages;
    private ModeManager modes;
    private ArenaManager arenas;
    private RankService ranking;
    private Rewards rewards;
    private DataManager data;
    private Progression progression;
    private LeaderboardService leaderboard;
    private MatchManager matches;
    private QueueManager queue;
    private PartyManager parties;
    private BotManager bots;
    private TrainingService training;
    private HudService hud;
    private DimensionManager dimensions;
    private GateManager gates;
    private MapManager maps;
    private BowService bow;
    private EndMenu endMenu;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        for (String f : new String[]{"modes.yml", "bots.yml", "rewards.yml", "messages.yml"}) {
            if (!new File(getDataFolder(), f).exists()) saveResource(f, false);
        }
        logs = new LogService(this);
        messages = new Messages(this);
        messages.load();
        modes = new ModeManager(this);
        modes.load();
        dimensions = new DimensionManager(this);
        dimensions.loadAll();
        arenas = new ArenaManager(this);
        arenas.load();
        gates = new GateManager(this);
        gates.load();
        maps = new MapManager(this);
        maps.load();
        bow = new BowService(this);
        ranking = new RankService(this);
        ranking.load();
        rewards = new Rewards(this);
        rewards.load();
        data = new DataManager(this);
        progression = new Progression(this);
        leaderboard = new LeaderboardService(this);
        matches = new MatchManager(this);
        queue = new QueueManager(this);
        parties = new PartyManager(this);
        bots = new BotManager(this);
        training = new TrainingService(this);
        hud = new HudService(this);

        getServer().getPluginManager().registerEvents(new MatchListener(this), this);
        getServer().getPluginManager().registerEvents(new MenuListener(), this);
        getServer().getPluginManager().registerEvents(dimensions, this);
        getServer().getPluginManager().registerEvents(bow, this);
        LobbyItems lobbyItems = new LobbyItems(this);
        getServer().getPluginManager().registerEvents(lobbyItems, this);
        lobbyItems.start();
        bow.start();
        AimBlocksService aimBlocks = new AimBlocksService(this);
        getServer().getPluginManager().registerEvents(aimBlocks, this);
        aimBlocks.start();
        endMenu = new EndMenu(this);
        getServer().getPluginManager().registerEvents(endMenu, this);
        PracticeCommand cmd = new PracticeCommand(this);
        getCommand("practice").setExecutor(cmd);
        getCommand("practice").setTabCompleter(cmd);

        queue.start();
        parties.start();
        bots.start();
        training.start();
        hud.start();
        leaderboard.start();
        ranking.startTask();

        for (Player p : Bukkit.getOnlinePlayers()) {
            data.get(p);
            matches.recover(p);
            matches.refreshVisibility(p);
        }
        logs.log("SquackSPractice habilitado");
        getLogger().info("SquackSPractice habilitado: " + modes.all().size() + " modalidades, " + arenas.all().size()
                + " arenas, bots " + (bots.available() ? "ACTIVOS (" + bots.providerName() + ")" : "DESACTIVADOS (necesita Paper 1.21.9+ o Citizens)"));
    }

    @Override
    public void onDisable() {
        if (queue != null) queue.stop();
        if (matches != null) matches.shutdown();
        if (bots != null) bots.stop();
        if (arenas != null) arenas.save();
        if (data != null) data.shutdown();
        if (logs != null) logs.close();
    }

    public void reload() {
        reloadConfig();
        messages.load();
        modes.load();
        dimensions.loadAll();
        arenas.load();
        maps.load();
        ranking.load();
        rewards.load();
        bots.load();
    }

    private File lobbyFile() { return new File(getDataFolder(), "lobby.yml"); }

    public Location lobby() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(lobbyFile());
        return LocUtil.read(y.getConfigurationSection("lobby"));
    }

    public void setLobby(Location l) {
        YamlConfiguration y = new YamlConfiguration();
        LocUtil.write(y.createSection("lobby"), l);
        try {
            getDataFolder().mkdirs();
            y.save(lobbyFile());
        } catch (IOException e) {
            getLogger().severe("No se pudo guardar lobby.yml: " + e.getMessage());
        }
    }

    public LogService logs() { return logs; }
    public Messages messages() { return messages; }
    public ModeManager modes() { return modes; }
    public ArenaManager arenas() { return arenas; }
    public RankService ranking() { return ranking; }
    public Rewards rewards() { return rewards; }
    public DataManager data() { return data; }
    public Progression progression() { return progression; }
    public LeaderboardService leaderboard() { return leaderboard; }
    public MatchManager matches() { return matches; }
    public QueueManager queue() { return queue; }
    public PartyManager parties() { return parties; }
    public BotManager bots() { return bots; }
    public TrainingService training() { return training; }
    public HudService hud() { return hud; }
    public DimensionManager dimensions() { return dimensions; }
    public GateManager gates() { return gates; }
    public MapManager maps() { return maps; }
    public BowService bow() { return bow; }
    public EndMenu endMenu() { return endMenu; }
}
