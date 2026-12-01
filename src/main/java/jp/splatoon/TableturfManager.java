package jp.splatoon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Tableturf Battle (陣取大戦ナワバトラー) — 1v1 turn-based card territory minigame
 * playable directly inside a 54-slot Chest GUI on both Java Edition and Bedrock Edition!
 *
 * <p>5x9 board (slots 0..44), 12 turns, 15-card deck, 4-card hand, 90° rotation,
 * Special Attack overwrite, simultaneous NPC AI placement, and persistent Tableturf Rank.</p>
 */
public final class TableturfManager {

    private static final int ROWS = 5;
    private static final int COLS = 9;
    private static final int MAX_TURNS = 12;

    // Cell states: 0=empty, 1=player ink, 2=player SP, 3=AI ink, 4=AI SP, 5=wall (tie collision)
    private static final int EMPTY = 0;
    private static final int P_INK = 1;
    private static final int P_SP = 2;
    private static final int A_INK = 3;
    private static final int A_SP = 4;
    private static final int WALL = 5;

    public record Card(String id, String name, Material icon, int spCost, int[][] cells, int spIdx) {
        public int size() { return cells.length; }

        /** Rotates card offsets clockwise by {@code rot * 90} degrees. */
        public int[][] rotated(int rot) {
            int r = ((rot % 4) + 4) % 4;
            int[][] out = new int[cells.length][2];
            for (int i = 0; i < cells.length; i++) {
                int dr = cells[i][0];
                int dc = cells[i][1];
                for (int k = 0; k < r; k++) {
                    int nr = dc;
                    int nc = -dr;
                    dr = nr;
                    dc = nc;
                }
                out[i][0] = dr;
                out[i][1] = dc;
            }
            return out;
        }
    }

    private static final List<Card> CARD_POOL = List.of(
            new Card("splattershot", "スプラシューター", Material.ORANGE_DYE, 2, new int[][]{{0,0},{0,1},{0,2},{1,1}}, 1),
            new Card("roller", "スプラローラー", Material.MAGENTA_DYE, 2, new int[][]{{0,0},{0,1},{1,0},{1,1},{1,2}}, 2),
            new Card("charger", "スプラチャージャー", Material.LIGHT_BLUE_DYE, 2, new int[][]{{0,0},{0,1},{0,2},{0,3}}, 3),
            new Card("blaster", "ホットブラスター", Material.RED_DYE, 2, new int[][]{{0,0},{0,1},{-1,1},{1,1},{0,2}}, 1),
            new Card("slosher", "バケットスロッシャー", Material.CYAN_DYE, 2, new int[][]{{0,0},{0,1},{1,0},{1,1}}, 0),
            new Card("splatling", "バレルスピナー", Material.LIME_DYE, 3, new int[][]{{0,0},{0,1},{0,2},{1,0},{1,1},{1,2}}, 4),
            new Card("dualies", "スプラマニューバー", Material.YELLOW_DYE, 2, new int[][]{{0,0},{0,1},{1,1},{1,2}}, 2),
            new Card("brella", "パラシェルター", Material.GREEN_DYE, 2, new int[][]{{0,0},{-1,0},{1,0},{0,1}}, 0),
            new Card("brush", "パブロ", Material.PINK_DYE, 1, new int[][]{{0,0},{0,1},{1,1}}, 1),
            new Card("stringer", "トライストリンガー", Material.PURPLE_DYE, 2, new int[][]{{0,0},{-1,1},{0,1},{1,1}}, 2),
            new Card("splatana", "ドライブワイパー", Material.WHITE_DYE, 2, new int[][]{{0,0},{0,1},{0,2}}, 1),
            new Card("splat_bomb", "スプラッシュボム", Material.TNT, 1, new int[][]{{0,0},{0,1}}, 0),
            new Card("suction_bomb", "キューバンボム", Material.SLIME_BALL, 1, new int[][]{{0,0},{1,0},{0,1}}, 0),
            new Card("trizooka", "ウルトラショット", Material.FIRE_CHARGE, 3, new int[][]{{0,0},{0,1},{0,2},{0,3},{1,2}}, 2),
            new Card("booyah", "ナイスダマ", Material.SUNFLOWER, 4, new int[][]{{0,0},{-1,0},{1,0},{0,-1},{0,1},{-1,-1},{1,1}}, 0),
            new Card("stamp", "ウルトラハンコ", Material.ANVIL, 3, new int[][]{{0,0},{0,1},{0,2},{1,0},{1,2}}, 1),
            new Card("reefslider", "サメライド", Material.PRISMARINE_SHARD, 3, new int[][]{{0,0},{0,1},{0,2},{0,3},{-1,3},{1,3}}, 3),
            new Card("kraken", "テイオウイカ", Material.AMETHYST_SHARD, 3, new int[][]{{0,0},{0,1},{1,0},{1,1},{-1,0}}, 0)
    );

    public static final class RankRecord {
        public final UUID uuid;
        public String lastName;
        public int rank = 1;
        public int exp = 0;
        public int wins = 0;
        public int losses = 0;

        RankRecord(UUID uuid, String lastName) {
            this.uuid = uuid;
            this.lastName = lastName == null ? uuid.toString().substring(0, 8) : lastName;
        }
    }

    private static final class GameSession implements InventoryHolder {
        final UUID playerUuid;
        final int[][] board = new int[ROWS][COLS];
        final boolean[][] spScored = new boolean[ROWS][COLS];
        final List<Card> playerDeck = new ArrayList<>();
        final List<Card> aiDeck = new ArrayList<>();
        final Card[] hand = new Card[4];
        final Card[] aiHand = new Card[4];
        int selectedHand = 0;
        int rotation = 0;
        boolean specialMode = false;
        int playerSp = 0;
        int aiSp = 0;
        int turn = 1;
        boolean finished = false;
        Inventory inventory;

        GameSession(UUID playerUuid) {
            this.playerUuid = playerUuid;
            board[ROWS - 1][1] = P_SP;
            board[0][COLS - 2] = A_SP;
            fillDeck(playerDeck);
            fillDeck(aiDeck);
            for (int i = 0; i < 4; i++) {
                hand[i] = draw(playerDeck);
                aiHand[i] = draw(aiDeck);
            }
        }

        private static void fillDeck(List<Card> deck) {
            List<Card> copy = new ArrayList<>(CARD_POOL);
            Collections.shuffle(copy, ThreadLocalRandom.current());
            for (int i = 0; i < 15; i++) {
                deck.add(copy.get(i % copy.size()));
            }
        }

        private static Card draw(List<Card> deck) {
            return deck.isEmpty() ? null : deck.remove(0);
        }

        @Override
        public Inventory getInventory() { return inventory; }
    }

    private final SplatoonPlugin plugin;
    private final File file;
    private final YamlConfiguration data = new YamlConfiguration();
    private final Map<UUID, RankRecord> records = new HashMap<>();
    private final Map<UUID, GameSession> activeGames = new HashMap<>();

    public TableturfManager(SplatoonPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "tableturf.yml");
        load();
    }

    public RankRecord record(Player player) {
        RankRecord r = records.computeIfAbsent(player.getUniqueId(),
                id -> new RankRecord(id, player.getName()));
        r.lastName = player.getName();
        return r;
    }

    public void openGame(Player player) {
        if (plugin.games().isPlaying(player)) {
            player.sendMessage(Text.error("試合中はナワバトラーを開けません。"));
            return;
        }
        GameSession game = activeGames.computeIfAbsent(player.getUniqueId(), GameSession::new);
        if (game.finished) {
            game = new GameSession(player.getUniqueId());
            activeGames.put(player.getUniqueId(), game);
        }
        if (game.inventory == null) {
            game.inventory = Bukkit.createInventory(game, 54,
                    Component.text("陣取大戦ナワバトラー", NamedTextColor.GOLD, TextDecoration.BOLD));
        }
        render(game);
        player.openInventory(game.inventory);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.3f);
    }

    public boolean isTableturfInventory(Inventory inv) {
        return inv != null && inv.getHolder() instanceof GameSession;
    }

    public void handleClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof GameSession game)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || !player.getUniqueId().equals(game.playerUuid)) {
            return;
        }
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= 54) return;
        if (game.finished) {
            if (slot == 52) {
                activeGames.remove(player.getUniqueId());
                openGame(player);
            } else if (slot == 53) {
                activeGames.remove(player.getUniqueId());
                player.closeInventory();
            }
            return;
        }

        // Hand selection (45..48)
        if (slot >= 45 && slot <= 48) {
            int idx = slot - 45;
            if (game.hand[idx] != null) {
                game.selectedHand = idx;
                game.specialMode = false;
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.35f);
                render(game);
            }
            return;
        }
        // Rotate (49)
        if (slot == 49) {
            game.rotation = (game.rotation + 1) % 4;
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.5f);
            render(game);
            return;
        }
        // Toggle Special Attack (50)
        if (slot == 50) {
            Card sel = game.hand[game.selectedHand];
            if (sel != null && game.playerSp >= sel.spCost()) {
                game.specialMode = !game.specialMode;
                player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.6f, game.specialMode ? 1.6f : 0.9f);
                render(game);
            } else {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.6f, 1.0f);
            }
            return;
        }
        // Pass (51) -> discard selected card & gain +1 SP
        if (slot == 51) {
            game.playerSp++;
            game.hand[game.selectedHand] = GameSession.draw(game.playerDeck);
            game.specialMode = false;
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.7f, 1.1f);
            resolveTurn(player, game, null, 0, 0, false);
            return;
        }
        // Quit (53)
        if (slot == 53) {
            activeGames.remove(player.getUniqueId());
            player.closeInventory();
            player.sendMessage(Text.info("ナワバトラーを終了しました。"));
            return;
        }

        // Board placement (0..44)
        if (slot < 45) {
            Card sel = game.hand[game.selectedHand];
            if (sel == null) return;
            int r = slot / COLS;
            int c = slot % COLS;
            if (!canPlace(game.board, sel, r, c, game.rotation, true, game.specialMode)) {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.65f, 1.0f);
                player.sendActionBar(Component.text("そこには配置できません（自陣に隣接＆盤面内）", NamedTextColor.RED));
                return;
            }
            if (game.specialMode) {
                game.playerSp -= sel.spCost();
            }
            game.hand[game.selectedHand] = GameSession.draw(game.playerDeck);
            boolean usedSp = game.specialMode;
            game.specialMode = false;
            player.playSound(player.getLocation(), Sound.BLOCK_SLIME_BLOCK_PLACE, 0.8f, 1.35f);
            resolveTurn(player, game, sel, r, c, usedSp);
        }
    }

    private void resolveTurn(Player player, GameSession game, Card pCard, int pr, int pc, boolean pSp) {
        // Choose AI move
        int bestAiIdx = -1, bestAr = 0, bestAc = 0, bestArot = 0, bestScore = -1;
        boolean bestAsp = false;
        for (int i = 0; i < 4; i++) {
            Card c = game.aiHand[i];
            if (c == null) continue;
            boolean trySp = game.aiSp >= c.spCost();
            for (int rot = 0; rot < 4; rot++) {
                for (int r = 0; r < ROWS; r++) {
                    for (int col = 0; col < COLS; col++) {
                        if (canPlace(game.board, c, r, col, rot, false, trySp)) {
                            int sc = c.size() * 2 + (trySp ? 4 : 0) + ThreadLocalRandom.current().nextInt(3);
                            if (sc > bestScore) {
                                bestScore = sc;
                                bestAiIdx = i;
                                bestAr = r;
                                bestAc = col;
                                bestArot = rot;
                                bestAsp = trySp;
                            }
                        }
                    }
                }
            }
        }
        Card aCard = null;
        if (bestAiIdx >= 0) {
            aCard = game.aiHand[bestAiIdx];
            if (bestAsp) game.aiSp -= aCard.spCost();
            game.aiHand[bestAiIdx] = GameSession.draw(game.aiDeck);
        } else {
            game.aiSp++;
            for (int i = 0; i < 4; i++) {
                if (game.aiHand[i] != null) {
                    game.aiHand[i] = GameSession.draw(game.aiDeck);
                    break;
                }
            }
        }

        // Apply simultaneous placement
        Map<Integer, Boolean> pCells = collectCells(pCard, pr, pc, game.rotation);
        Map<Integer, Boolean> aCells = collectCells(aCard, bestAr, bestAc, bestArot);

        int pSize = pCard == null ? 99 : pCard.size();
        int aSize = aCard == null ? 99 : aCard.size();

        for (Map.Entry<Integer, Boolean> e : pCells.entrySet()) {
            int key = e.getKey();
            int r = key / COLS, col = key % COLS;
            if (aCells.containsKey(key)) {
                if (pSize < aSize) game.board[r][col] = e.getValue() ? P_SP : P_INK;
                else if (aSize < pSize) game.board[r][col] = aCells.get(key) ? A_SP : A_INK;
                else game.board[r][col] = WALL;
            } else {
                game.board[r][col] = e.getValue() ? P_SP : P_INK;
            }
        }
        for (Map.Entry<Integer, Boolean> e : aCells.entrySet()) {
            int key = e.getKey();
            if (pCells.containsKey(key)) continue;
            int r = key / COLS, col = key % COLS;
            game.board[r][col] = e.getValue() ? A_SP : A_INK;
        }

        // Check newly surrounded SP cells for SP gauge +1
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                if (game.spScored[r][c]) continue;
                int v = game.board[r][c];
                if (v != P_SP && v != A_SP) continue;
                if (isSurrounded(game.board, r, c)) {
                    game.spScored[r][c] = true;
                    if (v == P_SP) {
                        game.playerSp++;
                        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.7f);
                    } else {
                        game.aiSp++;
                    }
                }
            }
        }

        game.turn++;
        if (game.turn > MAX_TURNS) {
            finishGame(player, game);
        }
        render(game);
    }

    private void finishGame(Player player, GameSession game) {
        game.finished = true;
        int pCount = countTerritory(game.board, true);
        int aCount = countTerritory(game.board, false);
        RankRecord rec = record(player);
        boolean won = pCount > aCount;
        if (won) {
            rec.wins++;
            rec.exp += 120;
            if (plugin.economy() != null) {
                plugin.economy().addCoins(plugin.economy().wallet(player), 400L);
            }
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.85f, 1.3f);
            player.sendMessage(Text.success("★ ナワバトラー勝利！ (" + pCount + "マス vs " + aCount + "マス) +400ゲソ！"));
        } else if (pCount == aCount) {
            rec.exp += 60;
            player.sendMessage(Text.info("ナワバトラー引き分け！ (" + pCount + "マス vs " + aCount + "マス)"));
        } else {
            rec.losses++;
            rec.exp += 40;
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.7f);
            player.sendMessage(Text.info("ナワバトラー敗北… (" + pCount + "マス vs " + aCount + "マス)"));
        }
        while (rec.exp >= rec.rank * 200) {
            rec.exp -= rec.rank * 200;
            rec.rank++;
            if (plugin.economy() != null) {
                plugin.economy().addCoins(plugin.economy().wallet(player), 500L);
            }
            player.sendMessage(Text.success("★ ナワバトランクアップ！ Lv." + rec.rank + " (+500ゲソ)"));
        }
        save();
    }

    private static Map<Integer, Boolean> collectCells(Card card, int br, int bc, int rot) {
        Map<Integer, Boolean> map = new HashMap<>();
        if (card == null) return map;
        int[][] cells = card.rotated(rot);
        for (int i = 0; i < cells.length; i++) {
            int r = br + cells[i][0];
            int c = bc + cells[i][1];
            if (r >= 0 && r < ROWS && c >= 0 && c < COLS) {
                map.put(r * COLS + c, i == card.spIdx());
            }
        }
        return map;
    }

    private static boolean canPlace(int[][] board, Card card, int br, int bc, int rot, boolean isPlayer, boolean special) {
        int[][] cells = card.rotated(rot);
        boolean touchesOwn = false;
        for (int[] off : cells) {
            int r = br + off[0];
            int c = bc + off[1];
            if (r < 0 || r >= ROWS || c < 0 || c >= COLS) return false;
            int v = board[r][c];
            if (!special && v != EMPTY) return false;
            if (special && (v == P_SP || v == A_SP || v == WALL)) return false;
            for (int dr = -1; dr <= 1; dr++) {
                for (int dc = -1; dc <= 1; dc++) {
                    if (dr == 0 && dc == 0) continue;
                    int nr = r + dr, nc = c + dc;
                    if (nr < 0 || nr >= ROWS || nc < 0 || nc >= COLS) continue;
                    int nv = board[nr][nc];
                    if (special) {
                        if (isPlayer ? nv == P_SP : nv == A_SP) touchesOwn = true;
                    } else {
                        if (isPlayer ? (nv == P_INK || nv == P_SP) : (nv == A_INK || nv == A_SP)) touchesOwn = true;
                    }
                }
            }
        }
        return touchesOwn;
    }

    private static boolean isSurrounded(int[][] board, int r, int c) {
        for (int dr = -1; dr <= 1; dr++) {
            for (int dc = -1; dc <= 1; dc++) {
                if (dr == 0 && dc == 0) continue;
                int nr = r + dr, nc = c + dc;
                if (nr >= 0 && nr < ROWS && nc >= 0 && nc < COLS && board[nr][nc] == EMPTY) {
                    return false;
                }
            }
        }
        return true;
    }

    private static int countTerritory(int[][] board, boolean isPlayer) {
        int cnt = 0;
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                int v = board[r][c];
                if (isPlayer ? (v == P_INK || v == P_SP) : (v == A_INK || v == A_SP)) cnt++;
            }
        }
        return cnt;
    }

    private void render(GameSession game) {
        Inventory inv = game.inventory;
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                int v = game.board[r][c];
                Material mat = switch (v) {
                    case P_INK -> Material.ORANGE_CONCRETE;
                    case P_SP -> Material.ORANGE_GLAZED_TERRACOTTA;
                    case A_INK -> Material.BLUE_CONCRETE;
                    case A_SP -> Material.BLUE_GLAZED_TERRACOTTA;
                    case WALL -> Material.GRAY_CONCRETE;
                    default -> Material.LIGHT_GRAY_STAINED_GLASS_PANE;
                };
                String label = switch (v) {
                    case P_INK -> "自陣インク";
                    case P_SP -> "自陣スペシャルマス";
                    case A_INK -> "相手インク";
                    case A_SP -> "相手スペシャルマス";
                    case WALL -> "衝突壁";
                    default -> "空きマス（クリックで配置）";
                };
                inv.setItem(r * COLS + c, uiItem(mat, label, v == P_INK || v == P_SP ? NamedTextColor.GOLD
                        : (v == A_INK || v == A_SP ? NamedTextColor.AQUA : NamedTextColor.GRAY), List.of()));
            }
        }
        for (int i = 0; i < 4; i++) {
            Card card = game.hand[i];
            if (card == null) {
                inv.setItem(45 + i, uiItem(Material.BARRIER, "手札なし", NamedTextColor.DARK_GRAY, List.of()));
            } else {
                boolean sel = (i == game.selectedHand);
                inv.setItem(45 + i, uiItem(card.icon(),
                        (sel ? "▶ " : "") + card.name() + " (" + card.size() + "マス)",
                        sel ? NamedTextColor.YELLOW : NamedTextColor.WHITE,
                        List.of("SPコスト: " + card.spCost(), sel ? "選択中（盤面クリックで配置）" : "クリックで選択")));
            }
        }
        inv.setItem(49, uiItem(Material.COMPASS, "回転: " + (game.rotation * 90) + "°", NamedTextColor.AQUA,
                List.of("クリックで時計回りに90°回転")));
        inv.setItem(50, uiItem(game.specialMode ? Material.NETHER_STAR : Material.AMETHYST_SHARD,
                "スペシャル攻撃: " + (game.specialMode ? "ON" : "OFF"),
                game.specialMode ? NamedTextColor.GOLD : NamedTextColor.LIGHT_PURPLE,
                List.of("所持SP: " + game.playerSp, "ONで敵陣を上書き配置可能")));
        inv.setItem(51, uiItem(Material.PAPER, "パス (SP +1)", NamedTextColor.YELLOW,
                List.of("手札1枚を捨ててSPゲージ+1")));
        int pCnt = countTerritory(game.board, true);
        int aCnt = countTerritory(game.board, false);
        inv.setItem(52, uiItem(game.finished ? Material.EMERALD : Material.CLOCK,
                game.finished ? "結果: " + pCnt + " vs " + aCnt + " (クリックで再戦)"
                        : "ターン " + game.turn + "/" + MAX_TURNS + " | " + pCnt + " vs " + aCnt,
                NamedTextColor.GREEN,
                List.of("自陣: " + pCnt + "マス / 相手: " + aCnt + "マス", "自SP: " + game.playerSp + " / 相手SP: " + game.aiSp)));
        inv.setItem(53, uiItem(Material.RED_CONCRETE, "終了する", NamedTextColor.RED, List.of("クリックで閉じる")));
    }

    private static ItemStack uiItem(Material mat, String title, NamedTextColor color, List<String> loreLines) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(title, color, TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false));
        if (!loreLines.isEmpty()) {
            List<Component> lore = new ArrayList<>();
            for (String l : loreLines) {
                lore.add(Component.text(l, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
            }
            meta.lore(lore);
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    public void sendRankInfo(Player player) {
        RankRecord r = record(player);
        player.sendMessage(Text.info("ナワバトラー戦績: ランク Lv." + r.rank + " (" + r.exp + "/" + (r.rank * 200)
                + " EXP) | " + r.wins + "勝 " + r.losses + "敗"));
    }

    public void handleQuit(Player player) {
        activeGames.remove(player.getUniqueId());
    }

    public void load() {
        records.clear();
        if (!file.exists()) return;
        try {
            data.load(file);
        } catch (IOException | org.bukkit.configuration.InvalidConfigurationException ex) {
            plugin.getLogger().warning("tableturf.yml を読み込めませんでした: " + ex.getMessage());
            return;
        }
        ConfigurationSection sec = data.getConfigurationSection("players");
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            UUID uuid;
            try {
                uuid = UUID.fromString(key);
            } catch (IllegalArgumentException ex) {
                continue;
            }
            ConfigurationSection s = sec.getConfigurationSection(key);
            if (s == null) continue;
            RankRecord r = new RankRecord(uuid, s.getString("name", null));
            r.rank = Math.max(1, s.getInt("rank", 1));
            r.exp = Math.max(0, s.getInt("exp", 0));
            r.wins = Math.max(0, s.getInt("wins", 0));
            r.losses = Math.max(0, s.getInt("losses", 0));
            records.put(uuid, r);
        }
    }

    public void save() {
        YamlConfiguration out = new YamlConfiguration();
        for (RankRecord r : records.values()) {
            String b = "players." + r.uuid + ".";
            out.set(b + "name", r.lastName);
            out.set(b + "rank", r.rank);
            out.set(b + "exp", r.exp);
            out.set(b + "wins", r.wins);
            out.set(b + "losses", r.losses);
        }
        try {
            if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
                plugin.getLogger().warning("データフォルダを作成できませんでした。");
            }
            out.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("tableturf.yml を保存できませんでした: " + ex.getMessage());
        }
    }
}
