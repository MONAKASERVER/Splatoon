package jp.splatoon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Splatoon 3 Event Challenges (イベントマッチ):
 * <ul>
 *   <li>Temporary special-modifier events: High Jump, Foggy Battle, Infinite Ink,
 *       Sheldon's Sampler (Random Weapons), Roller & Brush Bash, Trizooka Festival, All Chargers.</li>
 *   <li>Tracks per-event Event Power & Top 10 Leaderboard persisted in {@code events.yml}.</li>
 * </ul>
 */
public final class EventMatchManager {

    public enum EventMode {
        NONE("none", "通常対戦", NamedTextColor.GRAY, "特殊ルールなし"),
        HIGH_JUMP("high_jump", "ハイジャンプバトル", NamedTextColor.AQUA, "全員のジャンプ力が大幅強化＆低重力！"),
        FOG("fog", "霧の中の戦い", NamedTextColor.DARK_GRAY, "濃霧で視界が制限されるスリル満点バトル！"),
        INFINITE_INK("infinite_ink", "インク無限バトル", NamedTextColor.GREEN, "インクタンクが減らない撃ち放題ルール！"),
        RANDOM_WEAPONS("random", "ブキチ杯（ランダムブキ）", NamedTextColor.GOLD, "毎試合全181種から完全ランダムなブキを支給！"),
        ROLLER_BRUSH("roller_brush", "最強ローラー＆フデ決定戦", NamedTextColor.LIGHT_PURPLE, "ローラー＆フデ限定で近接ガチンコ対決！"),
        CHARGER_ONLY("charger", "スナイパー杯（全員チャージャー）", NamedTextColor.BLUE, "チャージャー系ブキ限定の狙撃バトル！"),
        TRIZOOKA_FEST("trizooka", "ウルトラショット祭り", NamedTextColor.RED, "スペシャルゲージ超高速チャージ（×2.5）！");

        private final String id;
        private final String displayName;
        private final NamedTextColor color;
        private final String description;

        EventMode(String id, String displayName, NamedTextColor color, String description) {
            this.id = id;
            this.displayName = displayName;
            this.color = color;
            this.description = description;
        }

        public String id() { return id; }
        public String displayName() { return displayName; }
        public NamedTextColor color() { return color; }
        public String description() { return description; }

        public static EventMode byId(String raw) {
            if (raw == null || raw.isBlank()) return null;
            String k = raw.trim().toLowerCase(Locale.ROOT);
            for (EventMode m : values()) {
                if (m.id.equalsIgnoreCase(k) || m.name().equalsIgnoreCase(k)) return m;
            }
            return null;
        }
    }

    public static final class EventScore {
        public final UUID uuid;
        public String lastName;
        public double power = 1500.0;
        public double bestPower = 1500.0;
        public int wins;
        public int losses;

        EventScore(UUID uuid, String lastName) {
            this.uuid = uuid;
            this.lastName = lastName == null ? uuid.toString().substring(0, 8) : lastName;
        }
    }

    private final SplatoonPlugin plugin;
    private final File file;
    private final YamlConfiguration data = new YamlConfiguration();
    private EventMode activeMode = EventMode.NONE;
    private final Map<UUID, EventScore> scores = new HashMap<>();

    public EventMatchManager(SplatoonPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "events.yml");
        load();
    }

    public EventMode activeMode() { return activeMode; }
    public boolean isEventActive() { return activeMode != EventMode.NONE; }

    public void startEvent(EventMode mode) {
        if (mode == null || mode == EventMode.NONE) {
            stopEvent();
            return;
        }
        this.activeMode = mode;
        this.scores.clear();
        save();
        Bukkit.broadcast(Component.text("━━━━━━━━ イベントマッチ開催！ ━━━━━━━━", mode.color(), TextDecoration.BOLD));
        Bukkit.broadcast(Component.text(" イベント: " + mode.displayName(), NamedTextColor.YELLOW, TextDecoration.BOLD));
        Bukkit.broadcast(Component.text(" ルール: " + mode.description(), NamedTextColor.WHITE));
        Bukkit.broadcast(Text.info("/spl join で参加してイベントパワーを競おう！（ランキング: /spl event top）"));
    }

    public void stopEvent() {
        if (activeMode == EventMode.NONE) return;
        String prev = activeMode.displayName();
        activeMode = EventMode.NONE;
        save();
        Bukkit.broadcast(Text.info("イベントマッチ「" + prev + "」は終了しました。ご参加ありがとうございました！"));
    }

    /** Overrides the player's weapon if the active event restricts or randomizes weapon pools. */
    public WeaponType resolveEventWeapon(WeaponType chosen) {
        if (activeMode == EventMode.NONE) return chosen;
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        WeaponType[] all = WeaponType.values();
        return switch (activeMode) {
            case RANDOM_WEAPONS -> all[rnd.nextInt(all.length)];
            case ROLLER_BRUSH -> {
                if (chosen.weaponCategory() == WeaponCategory.ROLLER || chosen.weaponCategory() == WeaponCategory.BRUSH) {
                    yield chosen;
                }
                List<WeaponType> pool = new ArrayList<>();
                for (WeaponType w : all) {
                    if (w.weaponCategory() == WeaponCategory.ROLLER || w.weaponCategory() == WeaponCategory.BRUSH) {
                        pool.add(w);
                    }
                }
                yield pool.isEmpty() ? chosen : pool.get(rnd.nextInt(pool.size()));
            }
            case CHARGER_ONLY -> {
                if (chosen.weaponCategory() == WeaponCategory.CHARGER) yield chosen;
                List<WeaponType> pool = new ArrayList<>();
                for (WeaponType w : all) {
                    if (w.weaponCategory() == WeaponCategory.CHARGER) pool.add(w);
                }
                yield pool.isEmpty() ? chosen : pool.get(rnd.nextInt(pool.size()));
            }
            default -> chosen;
        };
    }

    /** Applies live per-tick modifiers for the active event during a match. */
    public void tickPlayer(PlayerSession session, int elapsedTicks, double maxInk) {
        if (activeMode == EventMode.NONE || session == null || !session.alive || !session.player.isOnline()) {
            return;
        }
        Player p = session.player;
        switch (activeMode) {
            case HIGH_JUMP -> {
                if (elapsedTicks % 15 == 0) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 45, 3, true, false, false), true);
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 45, 0, true, false, false), true);
                }
            }
            case FOG -> {
                if (elapsedTicks % 15 == 0) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 60, 0, true, false, false), true);
                }
            }
            case INFINITE_INK -> session.ink = maxInk;
            case TRIZOOKA_FEST -> {
                if (elapsedTicks % 10 == 0 && !session.specialFull()) {
                    session.addSpecial(3.2);
                }
            }
            default -> {}
        }
    }

    /** Updates Event Power when a match ends during an active event. */
    public void recordEventMatch(PlayerSession session, boolean won, boolean draw) {
        if (activeMode == EventMode.NONE || session == null || session.player == null || draw) return;
        EventScore sc = scores.computeIfAbsent(session.uuid,
                id -> new EventScore(id, session.player.getName()));
        sc.lastName = session.player.getName();
        double delta = won ? (28.0 + Math.min(12.0, session.kills * 1.5)) : -22.0;
        if (won) sc.wins++;
        else sc.losses++;
        sc.power = Math.max(1000.0, Math.round((sc.power + delta) * 10.0) / 10.0);
        sc.bestPower = Math.max(sc.bestPower, sc.power);
        save();
        if (session.player.isOnline()) {
            session.player.sendMessage(Component.text("★ イベントパワー [" + activeMode.displayName() + "]: ",
                    activeMode.color(), TextDecoration.BOLD)
                    .append(Component.text(String.format(Locale.ROOT, "%.1f (%+.1f) [最高 %.1f]",
                            sc.power, delta, sc.bestPower), won ? NamedTextColor.GREEN : NamedTextColor.RED)));
        }
    }

    public void sendStatus(CommandSender sender) {
        if (activeMode == EventMode.NONE) {
            sender.sendMessage(Text.info("現在イベントマッチは開催されていません。"));
            StringBuilder ids = new StringBuilder();
            for (EventMode m : EventMode.values()) {
                if (m == EventMode.NONE) continue;
                if (!ids.isEmpty()) ids.append(", ");
                ids.append(m.id());
            }
            sender.sendMessage(Component.text(" 開催可能イベント: " + ids, NamedTextColor.GRAY));
            return;
        }
        sender.sendMessage(Component.text("━━━━ イベントマッチ開催中 ━━━━", activeMode.color(), TextDecoration.BOLD));
        sender.sendMessage(Component.text(" " + activeMode.displayName() + " — " + activeMode.description(), NamedTextColor.WHITE));
        if (sender instanceof Player p) {
            EventScore sc = scores.get(p.getUniqueId());
            if (sc != null) {
                p.sendMessage(Component.text(String.format(Locale.ROOT, " あなたのイベントパワー: %.1f (最高 %.1f / %d勝-%d敗)",
                        sc.power, sc.bestPower, sc.wins, sc.losses), NamedTextColor.AQUA));
            }
        }
        sender.sendMessage(Component.text(" ランキング: /spl event top", NamedTextColor.GRAY));
    }

    public void sendLeaderboard(CommandSender sender) {
        sender.sendMessage(Component.text("━━━ イベントパワーランキング [" + activeMode.displayName() + "] ━━━",
                activeMode.color(), TextDecoration.BOLD));
        List<EventScore> list = new ArrayList<>(scores.values());
        list.sort(Comparator.comparingDouble((EventScore s) -> s.bestPower).reversed());
        if (list.isEmpty()) {
            sender.sendMessage(Component.text(" まだ記録がありません。", NamedTextColor.GRAY));
            return;
        }
        for (int i = 0; i < Math.min(10, list.size()); i++) {
            EventScore s = list.get(i);
            sender.sendMessage(Component.text(" #" + (i + 1) + " ", i < 3 ? NamedTextColor.GOLD : NamedTextColor.GRAY, TextDecoration.BOLD)
                    .append(Component.text(s.lastName, NamedTextColor.WHITE))
                    .append(Component.text(String.format(Locale.ROOT, "  最高 %.1f (現在 %.1f / %d勝-%d敗)",
                            s.bestPower, s.power, s.wins, s.losses), NamedTextColor.AQUA)));
        }
    }

    public void load() {
        scores.clear();
        activeMode = EventMode.NONE;
        if (!file.exists()) return;
        try {
            data.load(file);
        } catch (IOException | org.bukkit.configuration.InvalidConfigurationException ex) {
            plugin.getLogger().warning("events.yml を読み込めませんでした: " + ex.getMessage());
            return;
        }
        EventMode loaded = EventMode.byId(data.getString("active-mode", "none"));
        activeMode = loaded == null ? EventMode.NONE : loaded;
        ConfigurationSection sec = data.getConfigurationSection("scores");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                UUID uuid;
                try {
                    uuid = UUID.fromString(key);
                } catch (IllegalArgumentException ex) {
                    continue;
                }
                ConfigurationSection s = sec.getConfigurationSection(key);
                if (s == null) continue;
                EventScore es = new EventScore(uuid, s.getString("name", null));
                es.power = s.getDouble("power", 1500.0);
                es.bestPower = s.getDouble("best-power", 1500.0);
                es.wins = s.getInt("wins", 0);
                es.losses = s.getInt("losses", 0);
                scores.put(uuid, es);
            }
        }
    }

    public void save() {
        YamlConfiguration out = new YamlConfiguration();
        out.set("active-mode", activeMode.id());
        for (EventScore es : scores.values()) {
            String b = "scores." + es.uuid + ".";
            out.set(b + "name", es.lastName);
            out.set(b + "power", es.power);
            out.set(b + "best-power", es.bestPower);
            out.set(b + "wins", es.wins);
            out.set(b + "losses", es.losses);
        }
        try {
            if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
                plugin.getLogger().warning("データフォルダを作成できませんでした。");
            }
            out.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("events.yml を保存できませんでした: " + ex.getMessage());
        }
    }
}
