package com.squacks.practice;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;

public final class Messages {
    private final SquackSPractice plugin;
    private final MiniMessage mm = MiniMessage.miniMessage();
    private FileConfiguration cfg;

    public Messages(SquackSPractice plugin) { this.plugin = plugin; }

    public void load() {
        File f = new File(plugin.getDataFolder(), "messages.yml");
        if (!f.exists()) plugin.saveResource("messages.yml", false);
        cfg = YamlConfiguration.loadConfiguration(f);
        // Los mensajes nuevos se toman del jar si el messages.yml del servidor es antiguo.
        java.io.InputStream in = plugin.getResource("messages.yml");
        if (in != null) cfg.setDefaults(YamlConfiguration.loadConfiguration(
                new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)));
    }

    private String raw(String key, String... kv) {
        String s = cfg.getString(key);
        if (s == null) s = "<red>Mensaje faltante: " + key;
        for (int i = 0; i + 1 < kv.length; i += 2) s = s.replace("{" + kv[i] + "}", kv[i + 1]);
        return s;
    }

    /** Mensaje sin prefijo (títulos, etc.). */
    public Component plain(String key, String... kv) { return mm.deserialize(raw(key, kv)); }

    /** Mensaje con prefijo. */
    public Component get(String key, String... kv) {
        return mm.deserialize(cfg.getString("prefix", "") + raw(key, kv));
    }

    public void send(CommandSender to, String key, String... kv) { to.sendMessage(get(key, kv)); }

    public Component mini(String s) { return mm.deserialize(s); }
}
