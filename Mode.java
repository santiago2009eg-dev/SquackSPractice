package com.squacks.practice;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

import java.util.List;

public final class Mode {
    public final String id;
    public final String display;
    public final Material icon;
    public final boolean enabled;
    public final boolean build;
    public final boolean naturalRegen;
    public final boolean hunger;
    public final boolean noDamage;
    public final boolean noHitDelay;
    public final boolean training;
    public final boolean botPassive;
    public final boolean ranked;
    public final String technique;   // null = PvP normal
    public final String category;    // "pvp" | "technique"
    public final List<String> description;
    public final int teamSize;
    public final int maxSeconds;
    public final int winHits;
    public final int buildHeight;
    public final double voidOffset;
    public final ConfigurationSection kit;

    public Mode(String id, ConfigurationSection s, ConfigurationSection defaults) {
        this.id = id;
        this.display = s.getString("display", id);
        Material m = Material.matchMaterial(s.getString("icon", "IRON_SWORD"));
        this.icon = m != null ? m : Material.IRON_SWORD;
        this.enabled = s.getBoolean("enabled", true);
        this.technique = s.getString("technique", null);
        this.training = technique != null || s.getBoolean("training", false);
        this.category = training ? "technique" : "pvp";
        this.build = s.getBoolean("build", false);
        this.naturalRegen = s.getBoolean("natural-regen", true);
        this.hunger = s.getBoolean("hunger", true);
        this.noDamage = s.getBoolean("no-damage", training);
        this.noHitDelay = s.getBoolean("no-hit-delay", false);
        this.botPassive = s.getBoolean("bot-passive", false);
        this.ranked = s.getBoolean("ranked", !training);
        this.description = s.getStringList("description");
        this.teamSize = Math.max(1, s.getInt("team-size", 1));
        this.maxSeconds = s.getInt("max-seconds", defaults.getInt("default-max-seconds", 600));
        this.winHits = s.getInt("win-hits", 0);
        this.buildHeight = s.getInt("build-height", defaults.getInt("build-height", 12));
        this.voidOffset = s.getDouble("void-offset", defaults.getDouble("void-offset", 30));
        this.kit = s.getConfigurationSection("kit");
    }
}
