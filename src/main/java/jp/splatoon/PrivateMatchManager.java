package jp.splatoon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Splatoon 3 Private Match room manager (プライベートマッチ):
 * <ul>
 *   <li>Create friend-only or passcode-protected rooms (up to 8 players: 4v4 Alpha vs Bravo)</li>
 *   <li>Freely pick Stage, Ink Color Palette (15 official pairs or random), and Team assignments</li>
 *   <li>1-click friend invites and friend-list direct joining</li>
 *   <li>Launches an isolated Match with explicit teams and custom palette (no Udemae loss)</li>
 * </ul>
 */
public final class PrivateMatchManager {

    public enum MatchMode {
        REGULAR("レギュラーマッチ", "ナワバリバトル", NamedTextColor.GREEN, false),
        ANARCHY("バンカラマッチ", "チャレンジ (ガチ・ウデマエ変動)", NamedTextColor.GOLD, true),
        PRIVATE("プライベートマッチ", "フレンド限定カスタムバトル", NamedTextColor.LIGHT_PURPLE, false);

        private final String displayName;
        private final String ruleName;
        private final NamedTextColor color;
        private final boolean ranked;

        MatchMode(String displayName, String ruleName, NamedTextColor color, boolean ranked) {
            this.displayName = displayName;
            this.ruleName = ruleName;
            this.color = color;
            this.ranked = ranked;
        }

        public String displayName() { return displayName; }
        public String ruleName() { return ruleName; }
        public NamedTextColor color() { return color; }
        public boolean isRanked() { return ranked; }
    }

    public static final class Room {
        public UUID hostUuid;
        public String hostName;
        /** Member -> assigned team (ORANGE=アルファ, BLUE=ブラボー, null=おまかせ). */
        public final LinkedHashMap<UUID, GameTeam> members = new LinkedHashMap<>();
        public final Set<UUID> invited = new LinkedHashSet<>();
        public String stageName; // null = current arena/stage
        public String inkPalette = "random";
        public RuleType rule = RuleType.TURF_WAR;
        public boolean friendsOnly = true;
        public String passcode = "";
        public int maxPlayers = 8;

        Room(Player host, String defaultStage) {
            this.hostUuid = host.getUniqueId();
            this.hostName = host.getName();
            this.stageName = defaultStage;
            this.members.put(host.getUniqueId(), GameTeam.ORANGE);
        }

        public boolean isHost(UUID uuid) {
            return hostUuid.equals(uuid);
        }

        public int countTeam(GameTeam team) {
            int c = 0;
            for (GameTeam t : members.values()) {
                if (t == team) c++;
            }
            return c;
        }
    }

    private final SplatoonPlugin plugin;
    /** Keyed by host UUID. */
    private final Map<UUID, Room> rooms = new LinkedHashMap<>();

    public PrivateMatchManager(SplatoonPlugin plugin) {
        this.plugin = plugin;
    }

    public Collection<Room> rooms() {
        return Collections.unmodifiableCollection(rooms.values());
    }

    public Room roomOf(UUID playerUuid) {
        if (playerUuid == null) return null;
        for (Room r : rooms.values()) {
            if (r.members.containsKey(playerUuid)) return r;
        }
        return null;
    }

    public Room roomByHostName(String hostName) {
        if (hostName == null || hostName.isBlank()) return null;
        for (Room r : rooms.values()) {
            if (r.hostName.equalsIgnoreCase(hostName)) return r;
        }
        return null;
    }

    public Room createRoom(Player host) {
        if (host == null) return null;
        if (plugin.games().isPlaying(host)) {
            host.sendMessage(Text.error("試合中はプライベートマッチの部屋を作成できません。"));
            return null;
        }
        if (plugin.games().isQueued(host)) {
            plugin.games().leave(host);
        }
        Room existing = roomOf(host.getUniqueId());
        if (existing != null) {
            host.sendMessage(Text.info("すでに " + existing.hostName + " のプライベート部屋に参加中です。"));
            return existing;
        }
        String defaultStage = plugin.stages().selectedName();
        Room room = new Room(host, defaultStage);
        rooms.put(host.getUniqueId(), room);
        host.playSound(host.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.4f);
        host.sendMessage(Text.success("プライベートマッチの部屋を作成しました！ フレンドを招待してステージ・チームを決めましょう。"));
        return room;
    }

    public boolean joinRoom(Player player, Room room, String pass) {
        if (player == null || room == null) return false;
        if (plugin.games().isPlaying(player)) {
            player.sendMessage(Text.error("試合中は他の部屋へ参加できません。"));
            return false;
        }
        if (room.members.containsKey(player.getUniqueId())) {
            return true;
        }
        Room current = roomOf(player.getUniqueId());
        if (current != null) {
            leaveRoom(player);
        }
        if (plugin.games().isQueued(player)) {
            plugin.games().leave(player);
        }
        if (room.members.size() >= room.maxPlayers) {
            player.sendMessage(Text.error("このプライベート部屋は満員です（最大 " + room.maxPlayers + " 人）。"));
            return false;
        }
        boolean allowed = room.isHost(player.getUniqueId())
                || room.invited.contains(player.getUniqueId())
                || !room.friendsOnly
                || plugin.friends().areFriends(room.hostUuid, player.getUniqueId());
        if (!allowed) {
            player.sendMessage(Text.error("この部屋はフレンド限定です。ホスト（" + room.hostName
                    + "）とフレンド登録するか招待を受けてください。"));
            return false;
        }
        if (!room.passcode.isEmpty() && !room.passcode.equals(pass == null ? "" : pass)) {
            player.sendMessage(Text.error("パスワードが一致しません。/splatoon private join " + room.hostName + " <パスワード> で参加してください。"));
            return false;
        }
        // Auto-assign to smaller team
        GameTeam auto = room.countTeam(GameTeam.ORANGE) <= room.countTeam(GameTeam.BLUE)
                ? GameTeam.ORANGE : GameTeam.BLUE;
        room.members.put(player.getUniqueId(), auto);
        room.invited.remove(player.getUniqueId());
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.5f);
        broadcastRoom(room, Text.success(player.getName() + " がプライベート部屋に参加しました！ ("
                + room.members.size() + "/" + room.maxPlayers + "人)"));
        return true;
    }

    public boolean invite(Player host, Player target) {
        Room room = roomOf(host.getUniqueId());
        if (room == null) {
            room = createRoom(host);
            if (room == null) return false;
        }
        if (target == null || !target.isOnline()) {
            host.sendMessage(Text.error("そのプレイヤーはオンラインではありません。"));
            return false;
        }
        if (room.members.containsKey(target.getUniqueId())) {
            host.sendMessage(Text.info(target.getName() + " はすでにこの部屋にいます。"));
            return false;
        }
        room.invited.add(target.getUniqueId());
        host.playSound(host.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.4f);
        host.sendMessage(Text.success(target.getName() + " をプライベートマッチへ招待しました！"));

        String joinCmd = "/splatoon private join " + room.hostName
                + (room.passcode.isEmpty() ? "" : " " + room.passcode);
        target.playSound(target.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.9f, 1.7f);
        target.sendMessage(Component.text("★ ", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD)
                .append(Component.text(host.getName() + " からプライベートマッチの招待が届きました！ ", NamedTextColor.WHITE))
                .append(Component.text("[部屋に参加する]", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD)
                        .clickEvent(ClickEvent.runCommand(joinCmd))
                        .hoverEvent(HoverEvent.showText(Component.text("クリックでプライベート部屋へ合流")))));
        return true;
    }

    public boolean leaveRoom(Player player) {
        if (player == null) return false;
        Room room = roomOf(player.getUniqueId());
        if (room == null) return false;
        boolean wasHost = room.isHost(player.getUniqueId());
        room.members.remove(player.getUniqueId());
        if (room.members.isEmpty()) {
            rooms.remove(room.hostUuid);
            player.sendMessage(Text.info("プライベート部屋を解散しました。"));
            return true;
        }
        if (wasHost) {
            rooms.remove(room.hostUuid);
            UUID nextHost = room.members.keySet().iterator().next();
            room.hostUuid = nextHost;
            room.hostName = plugin.friends().knownName(nextHost);
            rooms.put(nextHost, room);
            broadcastRoom(room, Text.info(player.getName() + " が退出したため、ホストが " + room.hostName + " へ引き継がれました。"));
        } else {
            broadcastRoom(room, Text.info(player.getName() + " がプライベート部屋から退出しました。"));
        }
        player.sendMessage(Text.info("プライベート部屋から退出しました。"));
        return true;
    }

    public boolean setTeam(Player player, GameTeam team) {
        Room room = roomOf(player.getUniqueId());
        if (room == null) return false;
        if (team != null && room.members.get(player.getUniqueId()) != team && room.countTeam(team) >= 4) {
            player.sendMessage(Text.error("そのチームは満員です（最大4人）。"));
            return false;
        }
        room.members.put(player.getUniqueId(), team);
        String label = team == null ? "おまかせ" : (team == GameTeam.ORANGE ? "アルファ (先攻)" : "ブラボー (後攻)");
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.3f);
        broadcastRoom(room, Text.info(player.getName() + " → " + label));
        return true;
    }

    public void cycleStage(Player host) {
        Room room = roomOf(host.getUniqueId());
        if (room == null || !room.isHost(host.getUniqueId())) return;
        List<String> names = new ArrayList<>(plugin.stages().stages().keySet());
        if (names.isEmpty()) {
            room.stageName = null;
            host.sendMessage(Text.info("登録ステージが無いため組み込みアリーナを使用します。"));
            return;
        }
        int idx = room.stageName == null ? -1 : names.indexOf(room.stageName);
        room.stageName = names.get((idx + 1) % names.size());
        host.playSound(host.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.4f);
        broadcastRoom(room, Text.info("ステージ変更: " + room.stageName));
    }

    public void cyclePalette(Player host) {
        Room room = roomOf(host.getUniqueId());
        if (room == null || !room.isHost(host.getUniqueId())) return;
        InkPalette[] all = InkPalette.values();
        if ("random".equalsIgnoreCase(room.inkPalette)) {
            room.inkPalette = all[0].id();
        } else {
            int idx = -1;
            for (int i = 0; i < all.length; i++) {
                if (all[i].id().equalsIgnoreCase(room.inkPalette)) {
                    idx = i;
                    break;
                }
            }
            room.inkPalette = (idx < 0 || idx + 1 >= all.length) ? "random" : all[idx + 1].id();
        }
        host.playSound(host.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.4f);
        InkPalette p = InkPalette.byId(room.inkPalette);
        broadcastRoom(room, Text.info("インクカラー変更: " + (p == null ? "ランダム" : p.displayName())));
    }

    public void toggleFriendsOnly(Player host) {
        Room room = roomOf(host.getUniqueId());
        if (room == null || !room.isHost(host.getUniqueId())) return;
        room.friendsOnly = !room.friendsOnly;
        host.playSound(host.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
        broadcastRoom(room, Text.info("参加範囲: " + (room.friendsOnly ? "フレンド＆招待限定" : "サーバー全員参加OK")));
    }

    public boolean startRoomMatch(Player host) {
        Room room = roomOf(host.getUniqueId());
        if (room == null) {
            host.sendMessage(Text.error("プライベート部屋に参加していません。"));
            return false;
        }
        if (!room.isHost(host.getUniqueId())) {
            host.sendMessage(Text.error("試合開始は部屋ホスト（" + room.hostName + "）のみ実行できます。"));
            return false;
        }
        if (room.stageName != null && !room.stageName.isBlank() && plugin.games().isStageInUse(room.stageName)) {
            host.sendMessage(Text.error("ステージ '" + room.stageName + "' は現在別の試合で使用中です。別のステージを選択してください。"));
            return false;
        }
        if (!plugin.games().hasAvailableStage()) {
            host.sendMessage(Text.error("現在すべてのステージで試合が進行中です。空きができ次第開始できます。"));
            return false;
        }
        // Build balanced participants map (honour explicit Alpha/Bravo picks, auto-fill nulls)
        Map<UUID, GameTeam> participants = new LinkedHashMap<>();
        List<UUID> autoList = new ArrayList<>();
        int orange = 0, blue = 0;
        for (Map.Entry<UUID, GameTeam> e : room.members.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p == null || !p.isOnline()) continue;
            if (e.getValue() == GameTeam.ORANGE) {
                participants.put(e.getKey(), GameTeam.ORANGE);
                orange++;
            } else if (e.getValue() == GameTeam.BLUE) {
                participants.put(e.getKey(), GameTeam.BLUE);
                blue++;
            } else {
                autoList.add(e.getKey());
            }
        }
        Collections.shuffle(autoList);
        for (UUID u : autoList) {
            if (orange <= blue) {
                participants.put(u, GameTeam.ORANGE);
                orange++;
            } else {
                participants.put(u, GameTeam.BLUE);
                blue++;
            }
        }
        if (participants.isEmpty()) {
            host.sendMessage(Text.error("オンラインの参加者がいません。"));
            return false;
        }
        for (UUID u : participants.keySet()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.closeInventory();
        }
        return plugin.games().startPrivateMatch(host, participants, room.stageName, room.inkPalette, room.rule);
    }

    public void handleQuit(Player player) {
        leaveRoom(player);
    }

    public void broadcastRoom(Room room, Component message) {
        for (UUID u : room.members.keySet()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && p.isOnline()) {
                p.sendMessage(message);
            }
        }
    }
}
