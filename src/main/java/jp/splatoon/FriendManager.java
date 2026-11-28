package jp.splatoon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Bidirectional Splatoon 3 style Friend system ({@code friends.yml}) with
 * friend requests, clickable accept/deny chat prompts, online activity tracking,
 * and seamless Private Match room joining.
 */
public final class FriendManager {

    private static final class Entry {
        String lastName;
        final Set<UUID> friends = new LinkedHashSet<>();
        final Set<UUID> incoming = new LinkedHashSet<>();
    }

    private final SplatoonPlugin plugin;
    private final File file;
    private final Map<UUID, Entry> entries = new HashMap<>();

    public FriendManager(SplatoonPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "friends.yml");
        load();
    }

    private Entry entry(UUID uuid) {
        Entry e = entries.computeIfAbsent(uuid, k -> new Entry());
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) {
            e.lastName = online.getName();
        } else if (e.lastName == null) {
            e.lastName = uuid.toString().substring(0, 8);
        }
        return e;
    }

    public void updateName(Player player) {
        if (player != null) {
            entry(player.getUniqueId()).lastName = player.getName();
        }
    }

    public String knownName(UUID uuid) {
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) {
            return online.getName();
        }
        Entry e = entries.get(uuid);
        return (e != null && e.lastName != null) ? e.lastName : uuid.toString().substring(0, 8);
    }

    public UUID findKnownUuid(String name) {
        if (name == null || name.isBlank()) return null;
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) return online.getUniqueId();
        for (Map.Entry<UUID, Entry> e : entries.entrySet()) {
            if (e.getValue().lastName != null && e.getValue().lastName.equalsIgnoreCase(name)) {
                return e.getKey();
            }
        }
        return null;
    }

    public boolean areFriends(UUID a, UUID b) {
        if (a == null || b == null) return false;
        Entry e = entries.get(a);
        return e != null && e.friends.contains(b);
    }

    public Set<UUID> friendsOf(UUID uuid) {
        Entry e = entries.get(uuid);
        return e == null ? Set.of() : Collections.unmodifiableSet(e.friends);
    }

    public Set<UUID> incomingOf(UUID uuid) {
        Entry e = entries.get(uuid);
        return e == null ? Set.of() : Collections.unmodifiableSet(e.incoming);
    }

    public int onlineFriendCount(UUID uuid) {
        int count = 0;
        for (UUID f : friendsOf(uuid)) {
            Player p = Bukkit.getPlayer(f);
            if (p != null && p.isOnline()) count++;
        }
        return count;
    }

    public String activityLabel(UUID uuid) {
        Player p = Bukkit.getPlayer(uuid);
        if (p == null || !p.isOnline()) return "オフライン";
        if (plugin.games().isPlaying(p)) return "試合中";
        if (plugin.privateMatches() != null && plugin.privateMatches().roomOf(uuid) != null) {
            return "プライベート部屋待機中";
        }
        if (plugin.games().isQueued(p)) return "マッチ待機中";
        if (plugin.lobby() != null && plugin.lobby().isInLobby(p.getLocation())) return "ロビー";
        if (plugin.plaza() != null && plugin.plaza().isInPlaza(p.getLocation())) return "広場";
        return "オンライン";
    }

    public boolean sendRequest(Player sender, Player target) {
        if (sender == null || target == null) return false;
        if (sender.getUniqueId().equals(target.getUniqueId())) {
            sender.sendMessage(Text.error("自分自身にはフレンド申請できません。"));
            return false;
        }
        Entry sEntry = entry(sender.getUniqueId());
        Entry tEntry = entry(target.getUniqueId());
        if (sEntry.friends.contains(target.getUniqueId())) {
            sender.sendMessage(Text.info(target.getName() + " とはすでにフレンドです！"));
            return false;
        }
        // Mutual request -> instant accept!
        if (sEntry.incoming.contains(target.getUniqueId())) {
            return acceptRequest(sender, target.getUniqueId());
        }
        if (tEntry.incoming.contains(sender.getUniqueId())) {
            sender.sendMessage(Text.info(target.getName() + " にはすでにフレンド申請済みです。"));
            return false;
        }
        tEntry.incoming.add(sender.getUniqueId());
        save();
        sender.playSound(sender.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.4f);
        sender.sendMessage(Text.success(target.getName() + " にフレンド申請を送りました！"));

        target.playSound(target.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.9f, 1.6f);
        target.sendMessage(Component.text("★ ", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD)
                .append(Component.text(sender.getName() + " からフレンド申請が届きました！ ", NamedTextColor.WHITE))
                .append(Component.text("[承認する]", NamedTextColor.GREEN, TextDecoration.BOLD)
                        .clickEvent(ClickEvent.runCommand("/splatoon friend accept " + sender.getName()))
                        .hoverEvent(HoverEvent.showText(Component.text("クリックでフレンド承認"))))
                .append(Component.text(" "))
                .append(Component.text("[拒否]", NamedTextColor.RED)
                        .clickEvent(ClickEvent.runCommand("/splatoon friend deny " + sender.getName()))
                        .hoverEvent(HoverEvent.showText(Component.text("クリックで拒否")))));
        return true;
    }

    public boolean acceptRequest(Player player, UUID fromUuid) {
        if (player == null || fromUuid == null) return false;
        Entry pEntry = entry(player.getUniqueId());
        Entry fEntry = entry(fromUuid);
        if (!pEntry.incoming.remove(fromUuid)) {
            player.sendMessage(Text.error("そのプレイヤーからのフレンド申請はありません。"));
            return false;
        }
        fEntry.incoming.remove(player.getUniqueId());
        pEntry.friends.add(fromUuid);
        fEntry.friends.add(player.getUniqueId());
        save();

        String fname = knownName(fromUuid);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.5f);
        player.sendMessage(Text.success(fname + " とフレンドになりました！プライベートマッチで一緒に遊べます。"));
        Player other = Bukkit.getPlayer(fromUuid);
        if (other != null && other.isOnline()) {
            other.playSound(other.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.5f);
            other.sendMessage(Text.success(player.getName() + " がフレンド申請を承認しました！"));
        }
        return true;
    }

    public boolean denyRequest(Player player, UUID fromUuid) {
        if (player == null || fromUuid == null) return false;
        Entry pEntry = entry(player.getUniqueId());
        if (!pEntry.incoming.remove(fromUuid)) {
            player.sendMessage(Text.error("そのプレイヤーからのフレンド申請はありません。"));
            return false;
        }
        save();
        player.sendMessage(Text.info(knownName(fromUuid) + " からのフレンド申請を拒否しました。"));
        return true;
    }

    public boolean removeFriend(Player player, UUID targetUuid) {
        if (player == null || targetUuid == null) return false;
        Entry pEntry = entry(player.getUniqueId());
        if (!pEntry.friends.remove(targetUuid)) {
            player.sendMessage(Text.error("そのプレイヤーはフレンドではありません。"));
            return false;
        }
        Entry tEntry = entries.get(targetUuid);
        if (tEntry != null) {
            tEntry.friends.remove(player.getUniqueId());
        }
        save();
        player.sendMessage(Text.info(knownName(targetUuid) + " をフレンドから解除しました。"));
        return true;
    }

    public void load() {
        entries.clear();
        if (!file.exists()) return;
        YamlConfiguration cfg = new YamlConfiguration();
        try {
            cfg.load(file);
        } catch (Exception ex) {
            plugin.getLogger().warning("friends.yml を読み込めませんでした: " + ex.getMessage());
            return;
        }
        ConfigurationSection players = cfg.getConfigurationSection("players");
        if (players == null) return;
        for (String key : players.getKeys(false)) {
            UUID uuid;
            try {
                uuid = UUID.fromString(key);
            } catch (IllegalArgumentException ex) {
                continue;
            }
            ConfigurationSection sec = players.getConfigurationSection(key);
            if (sec == null) continue;
            Entry e = new Entry();
            e.lastName = sec.getString("name", key.substring(0, 8));
            for (String f : sec.getStringList("friends")) {
                try { e.friends.add(UUID.fromString(f)); } catch (IllegalArgumentException ignored) {}
            }
            for (String inc : sec.getStringList("incoming")) {
                try { e.incoming.add(UUID.fromString(inc)); } catch (IllegalArgumentException ignored) {}
            }
            entries.put(uuid, e);
        }
    }

    public void save() {
        YamlConfiguration out = new YamlConfiguration();
        for (Map.Entry<UUID, Entry> pair : entries.entrySet()) {
            String base = "players." + pair.getKey() + ".";
            Entry e = pair.getValue();
            out.set(base + "name", e.lastName);
            List<String> fl = new ArrayList<>(e.friends.size());
            for (UUID u : e.friends) fl.add(u.toString());
            out.set(base + "friends", fl);
            List<String> il = new ArrayList<>(e.incoming.size());
            for (UUID u : e.incoming) il.add(u.toString());
            out.set(base + "incoming", il);
        }
        try {
            if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
            out.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("friends.yml を保存できませんでした: " + ex.getMessage());
        }
    }
}
