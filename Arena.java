package com.squacks.practice;

import org.bukkit.Location;

public final class Arena {
    public final String name;
    public Location spawn1;
    public Location spawn2;
    public volatile boolean busy;

    public Arena(String name) { this.name = name; }

    public boolean ready() {
        return spawn1 != null && spawn2 != null && spawn1.getWorld() != null
                && spawn1.getWorld().equals(spawn2.getWorld());
    }

    public Location spectatorSpawn() {
        Location mid = spawn1.clone().add(spawn2).multiply(0.5);
        mid.setWorld(spawn1.getWorld());
        mid.setY(Math.max(spawn1.getY(), spawn2.getY()) + 6);
        return mid;
    }
}
