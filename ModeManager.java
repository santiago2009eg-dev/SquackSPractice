package com.squacks.practice;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.*;

public final class ModeManager {
    private final SquackSPractice plugin;
    private final Map<String, Mode> modes = new LinkedHashMap<>();

    public ModeManager(SquackSPractice plugin) { this.plugin = plugin; }

    public void load() {
        modes.clear();
        File f = new File(plugin.getDataFolder(), "modes.yml");
        if (!f.exists()) plugin.saveResource("modes.yml", false);
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        ConfigurationSection root = y.getConfigurationSection("modes");
        if (root == null) return;
        for (String extra : List.of("arco", "punteria")) if (!root.contains(extra)) {
            // modes.yml de una versión anterior: se toma la modalidad nueva del jar
            java.io.InputStream in = plugin.getResource("modes.yml");
            if (in != null) {
                ConfigurationSection bundled = YamlConfiguration.loadConfiguration(
                        new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8))
                        .getConfigurationSection("modes." + extra);
                if (bundled != null) {
                    y.set("modes." + extra, bundled);
                    try {
                        y.save(f);
                    } catch (java.io.IOException e) {
                        plugin.getLogger().warning("No se pudo agregar la modalidad " + extra + ": " + e.getMessage());
                    }
                    y = YamlConfiguration.loadConfiguration(f);
                    root = y.getConfigurationSection("modes");
                }
            }
        }
        ConfigurationSection defaults = plugin.getConfig().getConfigurationSection("match");
        if (defaults == null) defaults = new YamlConfiguration();
        for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            if (s == null) continue;
            try {
                modes.put(id.toLowerCase(), new Mode(id.toLowerCase(), s, defaults));
            } catch (Exception ex) {
                plugin.getLogger().warning("Modalidad inválida '" + id + "': " + ex.getMessage());
            }
        }
    }

    public Mode get(String id) {
        Mode m = id == null ? null : modes.get(id.toLowerCase());
        return (m != null && m.enabled) ? m : null;
    }

    public Collection<Mode> all() { return modes.values(); }

    /** Activa/desactiva una modalidad y lo guarda en modes.yml (los comentarios del archivo se pierden). */
    public boolean setEnabled(String id, boolean enabled) {
        if (!modes.containsKey(id.toLowerCase())) return false;
        File f = new File(plugin.getDataFolder(), "modes.yml");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        y.set("modes." + id.toLowerCase() + ".enabled", enabled);
        try {
            y.save(f);
        } catch (java.io.IOException e) {
            plugin.getLogger().warning("No se pudo guardar modes.yml: " + e.getMessage());
            return false;
        }
        load();
        return true;
    }

    public List<Mode> enabled() {
        List<Mode> l = new ArrayList<>();
        for (Mode m : modes.values()) if (m.enabled) l.add(m);
        return l;
    }
}
