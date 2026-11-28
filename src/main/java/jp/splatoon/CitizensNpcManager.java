package jp.splatoon;

import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.event.NPCRightClickEvent;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.npc.NPCRegistry;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Citizens-backed hub NPCs. This class is only loaded when Citizens is
 * installed, so the rest of the plugin has no hard Citizens dependency.
 */
public final class CitizensNpcManager implements NpcManager, Listener {

    private record Entry(NpcAction action, String name) {
    }

    private final SplatoonPlugin plugin;
    private final File file;
    private final Map<Integer, Entry> entries = new LinkedHashMap<>();

    public CitizensNpcManager(SplatoonPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "npcs.yml");
        load();
    }

    @Override
    public boolean available() {
        return Bukkit.getPluginManager().isPluginEnabled("Citizens") && CitizensAPI.hasImplementation();
    }

    @Override
    public void enable() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        // Citizens loads its NPC storage slightly after plugin enable, so the
        // registry is still empty here. Prune later or valid entries would be
        // removed before the NPCs are restored.
        Bukkit.getScheduler().runTaskLater(plugin, this::pruneAndReport, 100L);
    }

    private void pruneAndReport() {
        if (!available()) {
            return;
        }
        pruneMissing();
        if (!entries.isEmpty()) {
            plugin.getLogger().info("Citizens NPC を " + entries.size() + " 体読み込みました。");
        }
    }

    @Override
    public void disable() {
        save();
    }

    @Override
    public boolean create(Player player, NpcAction action, String requestedName) {
        NPCRegistry registry = CitizensAPI.getNPCRegistry();
        if (registry == null) {
            return false;
        }
        String name = requestedName == null || requestedName.isBlank()
                ? action.defaultName()
                : requestedName;
        name = ChatColor.translateAlternateColorCodes('&', name);

        NPC npc = registry.createNPC(EntityType.PLAYER, name);
        npc.setProtected(true);
        npc.data().setPersistent(NPC.Metadata.NAMEPLATE_VISIBLE, true);

        Location location = player.getLocation().clone();
        location.setX(location.getBlockX() + 0.5);
        location.setZ(location.getBlockZ() + 0.5);
        location.setPitch(0f);

        if (!npc.spawn(location)) {
            npc.destroy();
            return false;
        }
        entries.put(npc.getId(), new Entry(action, name));
        save();
        return true;
    }

    @Override
    public int removeNear(Player player, double radius) {
        NPCRegistry registry = CitizensAPI.getNPCRegistry();
        if (registry == null) {
            return 0;
        }
        NPC nearest = null;
        double bestDistance = radius * radius;
        for (NPC npc : registry) {
            if (!entries.containsKey(npc.getId())) {
                continue;
            }
            Location location = npc.isSpawned() && npc.getEntity() != null
                    ? npc.getEntity().getLocation()
                    : npc.getStoredLocation();
            if (location == null || location.getWorld() == null
                    || !location.getWorld().equals(player.getWorld())) {
                continue;
            }
            double distance = location.distanceSquared(player.getLocation());
            if (distance <= bestDistance) {
                bestDistance = distance;
                nearest = npc;
            }
        }
        if (nearest == null) {
            return 0;
        }
        entries.remove(nearest.getId());
        nearest.destroy();
        save();
        return 1;
    }

    @Override
    public List<String> list() {
        NPCRegistry registry = CitizensAPI.getNPCRegistry();
        List<String> lines = new ArrayList<>();
        for (Map.Entry<Integer, Entry> entry : entries.entrySet()) {
            NPC npc = registry == null ? null : registry.getById(entry.getKey());
            String state = npc == null ? "消失" : (npc.isSpawned() ? "配置済み" : "未配置");
            lines.add("#" + entry.getKey() + " " + entry.getValue().action().description()
                    + " / " + ChatColor.stripColor(entry.getValue().name()) + " (" + state + ")");
        }
        return lines;
    }

    @Override
    public Location locationOf(NpcAction action) {
        if (action == null || !available()) {
            return null;
        }
        NPCRegistry registry = CitizensAPI.getNPCRegistry();
        if (registry == null) {
            return null;
        }
        for (Map.Entry<Integer, Entry> entry : entries.entrySet()) {
            if (entry.getValue().action() != action) {
                continue;
            }
            NPC npc = registry.getById(entry.getKey());
            if (npc == null) {
                continue;
            }
            Location loc = npc.isSpawned() && npc.getEntity() != null
                    ? npc.getEntity().getLocation()
                    : npc.getStoredLocation();
            if (loc != null && loc.getWorld() != null) {
                return loc.clone();
            }
        }
        return null;
    }

    @EventHandler
    public void onNpcRightClick(NPCRightClickEvent event) {
        Entry entry = entries.get(event.getNPC().getId());
        if (entry == null) {
            return;
        }
        event.setCancelled(true);
        Player player = event.getClicker();
        if (plugin.games().isPlaying(player)) {
            player.sendMessage(Text.error("試合中は NPC を利用できません。"));
            return;
        }
        switch (entry.action()) {
            case JOIN -> plugin.games().join(player);
            case LOADOUT -> plugin.loadouts().openMain(player);
            case LEAVE -> plugin.games().leave(player);
            case WEAPON_SHOP -> plugin.shops().open(player, ShopGuiManager.ShopKind.WEAPON);
            case HEAD_SHOP -> plugin.shops().open(player, ShopGuiManager.ShopKind.HEAD);
            case CLOTHING_SHOP -> plugin.shops().open(player, ShopGuiManager.ShopKind.CLOTHING);
            case SHOES_SHOP -> plugin.shops().open(player, ShopGuiManager.ShopKind.SHOES);
        }
    }

    private void pruneMissing() {
        NPCRegistry registry = CitizensAPI.getNPCRegistry();
        if (registry == null) {
            return;
        }
        boolean changed = entries.keySet().removeIf(id -> registry.getById(id) == null);
        if (changed) {
            save();
        }
    }

    private void load() {
        entries.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = config.getConfigurationSection("npcs");
        if (root == null) {
            return;
        }
        for (String key : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(key);
            if (section == null) {
                continue;
            }
            NpcAction action = NpcAction.byName(section.getString("action", ""));
            if (action == null) {
                continue;
            }
            try {
                int id = Integer.parseInt(key);
                entries.put(id, new Entry(action, section.getString("name", action.defaultName())));
            } catch (NumberFormatException ignored) {
                // Ignore malformed ids instead of failing plugin startup.
            }
        }
    }

    private void save() {
        YamlConfiguration config = new YamlConfiguration();
        for (Map.Entry<Integer, Entry> entry : entries.entrySet()) {
            String path = "npcs." + entry.getKey();
            config.set(path + ".action", entry.getValue().action().name());
            config.set(path + ".name", entry.getValue().name());
        }
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                plugin.getLogger().warning("プラグインフォルダを作成できませんでした: " + parent);
            }
            config.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("npcs.yml の保存に失敗しました: " + ex.getMessage());
        }
    }
}
