package com.squacks.practice;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;

/** Menú principal dividido en ítems de la barra inferior, solo en el mundo del lobby. */
public final class LobbyItems implements Listener {
    private enum Button {
        QUEUE(0, Material.IRON_SWORD, "<aqua><bold>Buscar partida", "Click derecho para entrar a la cola."),
        BOTS(2, Material.ZOMBIE_HEAD, "<green><bold>Jugar contra bots", "Click derecho para elegir modalidad."),
        PARTY(4, Material.DRAGON_EGG, "<light_purple><bold>Crear una party", "Click derecho para crear o ver tu party."),
        SETTINGS(6, Material.COMPARATOR, "<white><bold>Configuración personal", "Click derecho para abrir."),
        RANKING(8, Material.NETHER_STAR, "<gold><bold>Ranking global", "Click derecho para ver a los mejores.");

        final int slot;
        final Material icon;
        final String name, lore;

        Button(int slot, Material icon, String name, String lore) {
            this.slot = slot; this.icon = icon; this.name = name; this.lore = lore;
        }
    }

    private final SquackSPractice plugin;
    private final NamespacedKey key;
    private final Map<UUID, Long> lastUse = new HashMap<>();

    public LobbyItems(SquackSPractice plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "lobby_item");
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            Location lobby = plugin.lobby();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (eligible(p, lobby)) give(p); else clear(p);
            }
        }, 20L, 10L);
    }

    private boolean eligible(Player p, Location lobby) {
        if (!plugin.getConfig().getBoolean("hotbar.enabled", true) || lobby == null) return false;
        if (!p.getWorld().equals(lobby.getWorld()) || p.isDead()) return false;
        if (plugin.matches().get(p) != null || DimensionManager.of(p) != null) return false;
        if (!p.hasPermission("squackspractice.play")) return false;
        return p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE;
    }

    private Button of(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        String id = it.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
        if (id == null) return null;
        for (Button b : Button.values()) if (b.name().equals(id)) return b;
        return null;
    }

    private void give(Player p) {
        PlayerInventory inv = p.getInventory();
        for (Button b : Button.values()) {
            ItemStack cur = inv.getItem(b.slot);
            if (of(cur) == b) continue;
            if (cur != null && !cur.getType().isAir() && of(cur) == null) {
                // hay un objeto del jugador: se mueve a un hueco libre; si no hay, no se toca
                int free = -1;
                for (int i = 9; i < 36 && free < 0; i++) {
                    ItemStack x = inv.getItem(i);
                    if (x == null || x.getType().isAir()) free = i;
                }
                if (free < 0) continue;
                inv.setItem(free, cur);
            }
            ItemStack it = Items.make(b.icon, b.name, "<gray>" + b.lore);
            ItemMeta meta = it.getItemMeta();
            meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, b.name());
            it.setItemMeta(meta);
            inv.setItem(b.slot, it);
        }
    }

    private void clear(Player p) {
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) if (of(inv.getItem(i)) != null) inv.setItem(i, null);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onUse(PlayerInteractEvent e) {
        Button b = of(e.getItem());
        if (b == null) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        long now = System.currentTimeMillis();
        if (now - lastUse.getOrDefault(p.getUniqueId(), 0L) < 500) return;
        lastUse.put(p.getUniqueId(), now);
        if (plugin.matches().get(p) != null) return;
        switch (b) {
            case QUEUE -> {
                if (plugin.queue().isQueued(p.getUniqueId())) plugin.queue().leave(p.getUniqueId());
                else new Menus.ModeSelect(plugin, p, Menus.Flow.QUEUE).open();
            }
            case BOTS -> new Menus.ModeSelect(plugin, p, Menus.Flow.BOT).open();
            case PARTY -> {
                if (plugin.parties().of(p) == null) plugin.parties().create(p);
                if (plugin.parties().of(p) != null) new Menus.PartyMenu(plugin, p).open();
            }
            case SETTINGS -> new Menus.Settings(plugin, p).open();
            case RANKING -> new Menus.Leaderboard(plugin, p, "points").open();
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (of(e.getItemDrop().getItemStack()) != null) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (of(e.getItemInHand()) != null) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntity(PlayerInteractEntityEvent e) {
        if (of(e.getPlayer().getInventory().getItem(e.getHand())) != null) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (of(e.getMainHandItem()) != null || of(e.getOffHandItem()) != null) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        boolean ours = of(e.getCurrentItem()) != null || of(e.getCursor()) != null;
        if (e.getHotbarButton() >= 0 && of(p.getInventory().getItem(e.getHotbarButton())) != null) ours = true;
        if (e.getClick() == ClickType.SWAP_OFFHAND && of(p.getInventory().getItemInOffHand()) != null) ours = true;
        if (ours) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrag(InventoryDragEvent e) {
        if (of(e.getOldCursor()) != null) e.setCancelled(true);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        e.getDrops().removeIf(it -> of(it) != null);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        lastUse.remove(e.getPlayer().getUniqueId());
    }
}
