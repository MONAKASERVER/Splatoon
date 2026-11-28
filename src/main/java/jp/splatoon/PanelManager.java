package jp.splatoon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/** General and administrator chest-GUI panels. */
public final class PanelManager {

    public enum Kind {
        MAIN, ADMIN, STAGES, NPCS, CONFIRM_DELETE, RANKING, SUPER_JUMP
    }

    private final SplatoonPlugin plugin;

    public PanelManager(SplatoonPlugin plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------
    // General player panel
    // ------------------------------------------------------------------

    public void openMain(Player player) {
        Holder holder = new Holder(Kind.MAIN, null);
        Inventory inventory = Bukkit.createInventory(holder, 36,
                Component.text("スプラトゥーン メニュー", NamedTextColor.AQUA, TextDecoration.BOLD));
        holder.inventory = inventory;
        fill(inventory, 36);

        Match match = plugin.games().active();
        boolean queued = plugin.games().isQueued(player);
        boolean playing = plugin.games().isPlaying(player);
        String joinLine;
        if (playing) {
            joinLine = "試合中です";
        } else if (queued) {
            joinLine = "参加待機中 (" + plugin.games().queueSize()
                    + "/" + plugin.settings().maxPlayers + ")";
        } else {
            joinLine = "クリックでターフウォーに参加";
        }
        RankManager.Record rec = plugin.ranks().record(player);
        List<String> rankLore = new ArrayList<>();
        rankLore.add("ランク: " + rec.rankLabel() + " (" + rec.exp + "/" + rec.expNeededForNextLevel() + " EXP)");
        rankLore.add("ガチウデマエ: " + rec.udemae.displayName()
                + (rec.inPromotion
                ? " 【昇格戦 " + rec.promoWins + "勝" + rec.promoLosses + "敗】"
                : " (" + rec.udemaePoints + "/" + rec.udemae.pointsToNext() + "p)"));
        rankLore.add("戦績: " + rec.wins + "勝 " + rec.losses + "敗 (勝率 "
                + String.format(java.util.Locale.ROOT, "%.1f%%", rec.winRate()) + ")");
        rankLore.add("総塗り: " + rec.totalPainted + " / 金表彰 " + rec.goldMedals + " 銀表彰 " + rec.silverMedals);
        rankLore.add("クリックで詳細をチャット表示");
        inventory.setItem(4, item(Material.GOLD_INGOT, "あなたのランク・戦績", rec.udemae.color(), rankLore));

        inventory.setItem(11, item(Material.COMPASS, "ターフウォーに参加", NamedTextColor.AQUA,
                List.of(joinLine, "インクで床を塗りつぶそう！")));
        inventory.setItem(13, item(Material.BARRIER, "退出", NamedTextColor.RED,
                List.of(playing ? "試合から退出します" : "参加待機をキャンセルします")));
        inventory.setItem(15, item(Material.NETHER_STAR, "装備メニュー", NamedTextColor.LIGHT_PURPLE,
                List.of("武器・ギア・3つのセットを変更", playing ? "試合中は変更できません" : "クリックで開く")));

        // Row 2: Shop NPC Fast-Travel (or direct shop open if NPC not yet placed)
        inventory.setItem(19, shopWarpButton(ShopGuiManager.ShopKind.WEAPON));
        inventory.setItem(21, shopWarpButton(ShopGuiManager.ShopKind.HEAD));
        inventory.setItem(23, shopWarpButton(ShopGuiManager.ShopKind.CLOTHING));
        inventory.setItem(25, shopWarpButton(ShopGuiManager.ShopKind.SHOES));

        inventory.setItem(27, item(Material.GOLDEN_HELMET, "ランキング (TOP 10)", NamedTextColor.GOLD,
                List.of("ランク・勝利数・塗り数・ガチウデマエ", "クリックでランキングを表示")));
        inventory.setItem(29, item(Material.BOOK, "ステータス", NamedTextColor.WHITE,
                statusLore(match, queued)));
        inventory.setItem(31, item(Material.KNOWLEDGE_BOOK, "遊び方", NamedTextColor.GREEN,
                List.of("右クリック長押し: メイン武器 (専用モーション)",
                        "スニーク+クリック / 2番: サブウェポン",
                        "F / 3番: スペシャル",
                        "2分間で塗った面積を競います")));
        inventory.setItem(33, item(Material.CHEST, "参加アイテムを取得", NamedTextColor.YELLOW,
                List.of("コンパスと装備メニューを配ります")));
        inventory.setItem(35, item(Material.ARROW, "閉じる", NamedTextColor.WHITE, List.of()));
        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.5f, 1.3f);
    }

    private ItemStack shopWarpButton(ShopGuiManager.ShopKind kind) {
        boolean hasNpc = plugin.hasShopNpc(kind);
        String label = kind.shopType() + (hasNpc ? " へワープ" : " を開く");
        List<String> lore = List.of(
                kind.shopBrand() + " (" + kind.keeper() + ")",
                hasNpc ? "クリックで設置済み店舗NPC前へワープ！" : "NPC未設置のためショップUIを直接開きます");
        return item(kind.icon(), label, kind.accent(), lore);
    }

    private List<String> statusLore(Match match, boolean queued) {
        List<String> lore = new ArrayList<>();
        if (match != null) {
            lore.add("試合中: " + match.state());
            lore.add("残り " + Text.time(match.remainingSeconds()));
            lore.add("参加者 " + match.sessions().size() + " 人");
        } else if (queued) {
            lore.add("参加待機中");
            int countdown = plugin.games().queueCountdown();
            lore.add(countdown >= 0 ? "開始まで " + countdown + " 秒" : "参加者を待っています");
        } else {
            lore.add("現在試合はありません");
        }
        Stage stage = plugin.arena().stage();
        lore.add(stage == null ? "アリーナ: 組み込み" : "ステージ: " + stage.name());
        return lore;
    }

    // ------------------------------------------------------------------
    // Administrator panel
    // ------------------------------------------------------------------

    public void openAdmin(Player player) {
        if (!player.hasPermission("splatoon.admin")) {
            player.sendMessage(Text.error("このパネルには splatoon.admin 権限が必要です。"));
            return;
        }
        Holder holder = new Holder(Kind.ADMIN, null);
        Inventory inventory = Bukkit.createInventory(holder, 54,
                Component.text("スプラトゥーン 管理パネル", NamedTextColor.RED, TextDecoration.BOLD));
        holder.inventory = inventory;
        fill(inventory, 54);

        Stage selected = plugin.stages().selected();
        String stageName = selected == null ? "なし（組み込みアリーナ）" : selected.name();
        inventory.setItem(4, item(Material.GRASS_BLOCK, "選択中ステージ", NamedTextColor.GREEN,
                List.of("ステージ: " + stageName,
                        "登録数: " + plugin.stages().stages().size(),
                        "スナップショット: " + (selected == null ? "なし"
                                : plugin.stages().snapshotInfo(selected)))));
        inventory.setItem(6, item(Material.CLOCK, "ローテーション", NamedTextColor.LIGHT_PURPLE,
                List.of("現在: " + (plugin.settings().stageRotate ? "ON" : "OFF"),
                        "ON なら試合終了ごとに次のステージへ移動")));

        inventory.setItem(10, item(Material.LIME_CONCRETE, "試合開始", NamedTextColor.GREEN,
                List.of("待機中のプレイヤーで試合を開始", "待機者がいなければ実行者が参加")));
        inventory.setItem(12, item(Material.RED_CONCRETE, "試合停止", NamedTextColor.RED,
                List.of("進行中の試合を終了して結果画面へ")));
        inventory.setItem(14, item(Material.BOOK, "試合状況", NamedTextColor.WHITE,
                List.of("チャットに現在の状況を表示")));
        inventory.setItem(16, item(Material.REDSTONE_TORCH, "設定リロード", NamedTextColor.GOLD,
                List.of("config.yml / stages.yml を再読み込み", "アリーナも再構築します")));

        inventory.setItem(19, item(Material.GRASS_BLOCK, "ステージ一覧 / 選択", NamedTextColor.AQUA,
                List.of("登録ステージの選択・リセット・削除")));
        inventory.setItem(21, item(Material.EMERALD_BLOCK, "ステージを保存", NamedTextColor.GREEN,
                List.of("選択中ステージの現在のブロックを", "リセット用スナップショットに保存")));
        inventory.setItem(23, item(Material.WATER_BUCKET, "ステージをリセット", NamedTextColor.BLUE,
                List.of("選択中ステージをスナップショットへ戻す")));
        inventory.setItem(25, item(Material.TNT, "ステージを削除", NamedTextColor.RED,
                List.of("選択中ステージの登録を削除", "スナップショットも削除されます")));

        inventory.setItem(28, item(Material.ARROW, "次のステージへ", NamedTextColor.YELLOW,
                List.of("手動でローテーション", "選択中の次のステージを読み込み")));
        inventory.setItem(30, item(Material.COMPASS, "ローテーション ON/OFF", NamedTextColor.LIGHT_PURPLE,
                List.of("現在: " + (plugin.settings().stageRotate ? "ON" : "OFF"),
                        "クリックで切り替え")));
        inventory.setItem(32, item(Material.ARMOR_STAND, "NPC 管理", NamedTextColor.GOLD,
                List.of("Citizens 連携の NPC を設置・削除",
                        plugin.npcs() == null || !plugin.npcs().available() ? "Citizens: 未導入" : "Citizens: 有効")));
        inventory.setItem(34, item(Material.BRICKS, "アリーナ再構築", NamedTextColor.WHITE,
                List.of("選択中ステージ / 組み込みアリーナを", "読み込み直します")));
        boolean dzWand = plugin.deathZones().isWandEnabled(player);
        boolean dzVis = plugin.deathZones().isParticleVisible(player);
        inventory.setItem(37, item(Material.GOLDEN_AXE, "即死エリア設定ワンド",
                dzWand ? NamedTextColor.GREEN : NamedTextColor.RED,
                List.of("現在: " + (dzWand ? "ON" : "OFF"),
                        "右=Pos1 / 左=Pos2 / スニーク+右=決定 / スニーク+左=解除",
                        "選択中ステージの登録数: " + (selected == null ? 0 : selected.deathZoneCount()) + " 件")));
        inventory.setItem(39, item(dzVis ? Material.REDSTONE_TORCH : Material.REDSTONE,
                "即死エリア パーティクル表示",
                dzVis ? NamedTextColor.GREEN : NamedTextColor.GRAY,
                List.of("現在: " + (dzVis ? "ON（表示中）" : "OFF（非表示）"),
                        "クリックで即死エリア枠のパーティクルを切替")));
        inventory.setItem(49, item(Material.ARROW, "閉じる", NamedTextColor.WHITE, List.of()));
        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.5f, 1.0f);
    }

    public void openStages(Player player) {
        Holder holder = new Holder(Kind.STAGES, null);
        Inventory inventory = Bukkit.createInventory(holder, 54,
                Component.text("ステージ一覧", NamedTextColor.AQUA, TextDecoration.BOLD));
        holder.inventory = inventory;
        fill(inventory, 54);

        List<Stage> stages = plugin.stages().ordered();
        if (stages.isEmpty()) {
            inventory.setItem(22, item(Material.BARRIER, "ステージがありません", NamedTextColor.RED,
                    List.of("/splatoon stage create <名前> で登録")));
        }
        String selectedName = plugin.stages().selectedName();
        for (int i = 0; i < stages.size() && i < 45; i++) {
            Stage stage = stages.get(i);
            boolean selected = stage.name().equals(selectedName);
            List<String> lore = new ArrayList<>();
            lore.add("ワールド: " + stage.worldName());
            lore.add("リージョン: " + stage.regionId());
            lore.add("スポーン: オレンジ " + stage.spawnCount(GameTeam.ORANGE)
                    + " / ブルー " + stage.spawnCount(GameTeam.BLUE));
            lore.add("スナップショット: " + plugin.stages().snapshotInfo(stage));
            lore.add("");
            lore.add(selected ? "現在選択中" : "左クリック: 選択");
            lore.add("右クリック: リセット");
            lore.add("Shift+右クリック: 削除");
            inventory.setItem(i, item(selected ? Material.LIME_CONCRETE : Material.GRASS_BLOCK,
                    (selected ? "▶ " : "") + stage.name(),
                    selected ? NamedTextColor.GREEN : NamedTextColor.AQUA, lore));
        }
        inventory.setItem(49, item(Material.ARROW, "戻る", NamedTextColor.WHITE, List.of()));
        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.5f, 1.2f);
    }

    public void openNpcs(Player player) {
        Holder holder = new Holder(Kind.NPCS, null);
        Inventory inventory = Bukkit.createInventory(holder, 27,
                Component.text("NPC 管理", NamedTextColor.GOLD, TextDecoration.BOLD));
        holder.inventory = inventory;
        fill(inventory, 27);

        boolean available = plugin.npcs() != null && plugin.npcs().available();
        if (!available) {
            inventory.setItem(13, item(Material.BARRIER, "Citizens が必要です", NamedTextColor.RED,
                    List.of("サーバーに Citizens を導入してください")));
        } else {
            inventory.setItem(10, item(Material.COMPASS, "参加 NPC を作成", NamedTextColor.AQUA,
                    List.of("現在地にターフウォー参加 NPC を作成")));
            inventory.setItem(11, item(Material.NETHER_STAR, "装備 NPC を作成", NamedTextColor.LIGHT_PURPLE,
                    List.of("現在地に装備メニュー NPC を作成")));
            inventory.setItem(12, item(Material.BARRIER, "退出 NPC を作成", NamedTextColor.RED,
                    List.of("現在地に退出 NPC を作成")));
            inventory.setItem(13, item(Material.GOLD_BLOCK, "ブキ屋 NPC を作成", NamedTextColor.YELLOW,
                    List.of("カンブリアームズ（ブキチケット交換）NPC を作成")));
            inventory.setItem(14, item(Material.LEATHER_HELMET, "アタマ屋 NPC を作成", NamedTextColor.LIGHT_PURPLE,
                    List.of("オカシラ堂（アタマギア購入）NPC を作成")));
            inventory.setItem(15, item(Material.LEATHER_CHESTPLATE, "フク屋 NPC を作成", NamedTextColor.AQUA,
                    List.of("ワンス・ア・ポン（フクギア購入）NPC を作成")));
            inventory.setItem(16, item(Material.LEATHER_BOOTS, "クツ屋 NPC を作成", NamedTextColor.GREEN,
                    List.of("エビスシューズ（クツギア購入）NPC を作成")));
            inventory.setItem(22, item(Material.LAVA_BUCKET, "近くの NPC を削除", NamedTextColor.GOLD,
                    List.of("5 ブロック以内の管理 NPC を削除")));
            List<String> lines = plugin.npcs().list();
            int shown = Math.min(5, lines.size());
            for (int i = 0; i < shown; i++) {
                inventory.setItem(i, item(Material.NAME_TAG, "NPC " + (i + 1),
                        NamedTextColor.WHITE, List.of(lines.get(i))));
            }
        }
        inventory.setItem(26, item(Material.ARROW, "戻る", NamedTextColor.WHITE, List.of()));
        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.5f, 1.1f);
    }

    public void openConfirmDelete(Player player, Stage stage) {
        Holder holder = new Holder(Kind.CONFIRM_DELETE, stage.name());
        Inventory inventory = Bukkit.createInventory(holder, 27,
                Component.text("ステージ削除の確認", NamedTextColor.RED, TextDecoration.BOLD));
        holder.inventory = inventory;
        fill(inventory, 27);
        inventory.setItem(4, item(Material.GRASS_BLOCK, stage.name(), NamedTextColor.AQUA,
                List.of("ワールド: " + stage.worldName(),
                        "リージョン: " + stage.regionId(),
                        "スナップショット: " + plugin.stages().snapshotInfo(stage))));
        inventory.setItem(11, item(Material.LIME_CONCRETE, "削除する", NamedTextColor.GREEN,
                List.of("登録とスナップショットを削除します")));
        inventory.setItem(15, item(Material.RED_CONCRETE, "やめる", NamedTextColor.RED,
                List.of("管理パネルに戻ります")));
        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
    }

    public void openRanking(Player player, RankManager.LeaderboardKind kind) {
        RankManager.LeaderboardKind safeKind = kind == null ? RankManager.LeaderboardKind.UDEMAE : kind;
        Holder holder = new Holder(Kind.RANKING, null, safeKind);
        Inventory inventory = Bukkit.createInventory(holder, 54,
                Component.text("ランキング TOP 10 (" + safeKind.displayName() + ")",
                        NamedTextColor.GOLD, TextDecoration.BOLD));
        holder.inventory = inventory;
        fill(inventory, 54);

        inventory.setItem(1, tabItem(RankManager.LeaderboardKind.UDEMAE, safeKind, Material.GOLD_INGOT));
        inventory.setItem(3, tabItem(RankManager.LeaderboardKind.RANK, safeKind, Material.EXPERIENCE_BOTTLE));
        inventory.setItem(5, tabItem(RankManager.LeaderboardKind.WINS, safeKind, Material.DIAMOND_SWORD));
        inventory.setItem(7, tabItem(RankManager.LeaderboardKind.PAINT, safeKind, Material.ORANGE_CONCRETE));

        List<RankManager.Record> top = plugin.ranks().leaderboard(safeKind, 10);
        int[] slots = {19, 20, 21, 22, 23, 24, 25, 30, 31, 32};
        if (top.isEmpty()) {
            inventory.setItem(22, item(Material.BARRIER, "まだ戦績データがありません", NamedTextColor.GRAY,
                    List.of("試合をプレイすると記録されます")));
        } else {
            for (int i = 0; i < top.size() && i < slots.length; i++) {
                RankManager.Record rec = top.get(i);
                Material icon = switch (i) {
                    case 0 -> Material.GOLD_BLOCK;
                    case 1 -> Material.IRON_BLOCK;
                    case 2 -> Material.COPPER_BLOCK;
                    default -> Material.PAPER;
                };
                NamedTextColor col = i == 0 ? NamedTextColor.GOLD : (i <= 2 ? NamedTextColor.YELLOW : NamedTextColor.WHITE);
                inventory.setItem(slots[i], item(icon, "#" + (i + 1) + " " + rec.lastName, col,
                        List.of("ウデマエ: " + rec.udemae.displayName()
                                        + (rec.inPromotion ? " [昇格戦 " + rec.promoWins + "勝" + rec.promoLosses + "敗]"
                                        : " (" + rec.udemaePoints + "p)"),
                                "ランク: " + rec.rankLabel(),
                                "戦績: " + rec.wins + "勝 " + rec.losses + "敗 (勝率 "
                                        + String.format(java.util.Locale.ROOT, "%.1f%%", rec.winRate()) + ")",
                                "総塗り: " + rec.totalPainted + " / K" + rec.totalKills + " D" + rec.totalDeaths,
                                "表彰: 金" + rec.goldMedals + " 銀" + rec.silverMedals)));
            }
        }
        inventory.setItem(49, item(Material.ARROW, "メニューへ戻る", NamedTextColor.WHITE, List.of()));
        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.5f, 1.3f);
    }

    private ItemStack tabItem(RankManager.LeaderboardKind tab, RankManager.LeaderboardKind current, Material mat) {
        boolean active = tab == current;
        return item(mat, (active ? "▶ " : "") + tab.displayName() + "順",
                active ? NamedTextColor.GREEN : NamedTextColor.AQUA,
                List.of(active ? "現在表示中" : "クリックで並び替え"));
    }

    /** Chest GUI fallback for Super Jump target selection (when native UI is disabled or Floodgate absent). */
    public void openSuperJump(Player player) {
        Match match = plugin.games().active();
        PlayerSession session = match == null ? null : match.session(player);
        if (match == null || session == null || match.state() != Match.State.PLAYING || !session.alive) {
            player.sendMessage(Text.error("試合中（生存時）のみスーパージャンプできます。"));
            return;
        }
        Holder holder = new Holder(Kind.SUPER_JUMP, null);
        Inventory inventory = Bukkit.createInventory(holder, 27,
                Component.text("戦況マップ / スーパージャンプ", NamedTextColor.AQUA, TextDecoration.BOLD));
        holder.inventory = inventory;
        fill(inventory, 27);

        org.bukkit.Location myLoc = player.getLocation();
        List<java.util.UUID> allySlots = new ArrayList<>();
        List<java.util.UUID> beakonSlots = new ArrayList<>();
        int slot = 10;
        for (PlayerSession ally : match.sessions().values()) {
            if (ally.team != session.team || ally.uuid.equals(session.uuid)
                    || !ally.alive || !ally.player.isOnline() || ally.superJumping) {
                continue;
            }
            if (slot >= 15) break;
            int dist = (int) Math.round(myLoc.distance(ally.player.getLocation()));
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            if (head.getItemMeta() instanceof org.bukkit.inventory.meta.SkullMeta sm) {
                sm.setOwningPlayer(ally.player);
                sm.displayName(Component.text("味方: " + plugin.bedrock().displayName(ally.player),
                                NamedTextColor.GREEN, TextDecoration.BOLD)
                        .decoration(TextDecoration.ITALIC, false));
                sm.lore(List.of(
                        Component.text("ブキ: " + ally.weapon.displayName(), NamedTextColor.GRAY)
                                .decoration(TextDecoration.ITALIC, false),
                        Component.text("距離: " + dist + "m / クリックでスーパージャンプ！", NamedTextColor.YELLOW)
                                .decoration(TextDecoration.ITALIC, false)));
                head.setItemMeta(sm);
            }
            inventory.setItem(slot, head);
            holder.jumpTargetIds.put(slot, ally.uuid);
            holder.jumpIsBeakon.put(slot, false);
            allySlots.add(ally.uuid);
            slot++;
        }

        int bSlot = 19;
        for (Match.Beakon b : match.beakons(session.team)) {
            if (bSlot >= 24) break;
            int dist = (int) Math.round(myLoc.distance(b.location()));
            inventory.setItem(bSlot, item(Material.BEACON, "ビーコン (" + b.ownerName() + ")",
                    NamedTextColor.YELLOW, List.of("距離: " + dist + "m", "クリックでスーパージャンプ")));
            holder.jumpTargetIds.put(bSlot, b.id());
            holder.jumpIsBeakon.put(bSlot, true);
            beakonSlots.add(b.id());
            bSlot++;
        }

        org.bukkit.Location spawn = session.spawnLocation() != null
                ? session.spawnLocation()
                : plugin.arena().spawn(session.team);
        int spawnDist = spawn == null ? 0 : (int) Math.round(myLoc.distance(spawn));
        inventory.setItem(16, item(session.team == GameTeam.ORANGE ? Material.ORANGE_WOOL : Material.LIGHT_BLUE_WOOL,
                "自陣リスポーンへ帰還", session.team.textColor(),
                List.of("距離: " + spawnDist + "m", "安全に自陣へ帰還します")));
        inventory.setItem(26, item(Material.ARROW, "閉じる", NamedTextColor.WHITE, List.of()));
        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.7f, 1.3f);
    }

    // ------------------------------------------------------------------
    // Click handling
    // ------------------------------------------------------------------

    public boolean handleClick(Player player, Holder holder, InventoryClickEvent event) {
        int slot = event.getRawSlot();
        switch (holder.kind) {
            case MAIN -> handleMain(player, slot);
            case ADMIN -> handleAdmin(player, slot);
            case STAGES -> handleStages(player, slot, event.isShiftClick(), event.isRightClick());
            case NPCS -> handleNpcs(player, slot);
            case CONFIRM_DELETE -> handleDelete(player, holder.stageName, slot);
            case RANKING -> handleRanking(player, slot);
            case SUPER_JUMP -> handleSuperJump(player, holder, slot);
        }
        return true;
    }

    private void handleSuperJump(Player player, Holder holder, int slot) {
        if (slot == 26) {
            player.closeInventory();
            return;
        }
        Match match = plugin.games().active();
        if (match == null) {
            player.closeInventory();
            return;
        }
        PlayerSession session = match.session(player);
        if (session == null) {
            player.closeInventory();
            return;
        }
        if (slot == 16) {
            player.closeInventory();
            match.startSuperJumpToSpawn(session);
            return;
        }
        java.util.UUID targetId = holder.jumpTargetIds.get(slot);
        if (targetId != null) {
            player.closeInventory();
            if (Boolean.TRUE.equals(holder.jumpIsBeakon.get(slot))) {
                match.startSuperJumpToBeakon(session, targetId);
            } else {
                match.startSuperJumpToPlayer(session, targetId);
            }
        }
    }

    private void handleRanking(Player player, int slot) {
        switch (slot) {
            case 1 -> openRanking(player, RankManager.LeaderboardKind.UDEMAE);
            case 3 -> openRanking(player, RankManager.LeaderboardKind.RANK);
            case 5 -> openRanking(player, RankManager.LeaderboardKind.WINS);
            case 7 -> openRanking(player, RankManager.LeaderboardKind.PAINT);
            case 49 -> openMain(player);
            default -> {
            }
        }
    }

    private void handleMain(Player player, int slot) {
        switch (slot) {
            case 4 -> {
                player.closeInventory();
                player.performCommand("splatoon rank");
            }
            case 11 -> {
                player.closeInventory();
                plugin.games().join(player);
            }
            case 13 -> {
                player.closeInventory();
                plugin.games().leave(player);
            }
            case 15 -> {
                if (plugin.games().isPlaying(player)) {
                    player.sendMessage(Text.error("試合中は装備を変更できません。"));
                } else {
                    player.closeInventory();
                    plugin.loadouts().openMain(player);
                }
            }
            case 19 -> plugin.warpToShop(player, ShopGuiManager.ShopKind.WEAPON);
            case 21 -> plugin.warpToShop(player, ShopGuiManager.ShopKind.HEAD);
            case 23 -> plugin.warpToShop(player, ShopGuiManager.ShopKind.CLOTHING);
            case 25 -> plugin.warpToShop(player, ShopGuiManager.ShopKind.SHOES);
            case 27 -> openRanking(player, RankManager.LeaderboardKind.RANK);
            case 29 -> {
                player.closeInventory();
                player.performCommand("splatoon status");
            }
            case 31 -> sendRules(player);
            case 33 -> {
                plugin.giveHubItem(player);
                player.sendMessage(Text.success("参加用コンパスと装備メニューを渡しました。"));
            }
            case 35 -> player.closeInventory();
            default -> {
            }
        }
    }

    private void handleAdmin(Player player, int slot) {
        switch (slot) {
            case 10 -> {
                if (plugin.games().active() != null) {
                    player.sendMessage(Text.error("すでに試合が進行中です。"));
                    return;
                }
                player.closeInventory();
                plugin.games().startFromQueue(player);
            }
            case 12 -> {
                player.closeInventory();
                plugin.games().stop(player);
            }
            case 14 -> {
                player.closeInventory();
                player.performCommand("splatoon status");
            }
            case 16 -> {
                if (!ensureNoMatch(player)) {
                    return;
                }
                player.closeInventory();
                plugin.reloadPlugin(player, true);
            }
            case 19 -> openStages(player);
            case 21 -> {
                if (!ensureNoMatch(player)) {
                    return;
                }
                Stage stage = plugin.stages().selected();
                if (stage == null) {
                    player.sendMessage(Text.error("ステージが選択されていません。"));
                    return;
                }
                StageSnapshot.Result result = plugin.stages().saveSnapshot(stage);
                player.sendMessage(result.ok() ? Text.success(result.message()) : Text.error(result.message()));
                openAdmin(player);
            }
            case 23 -> {
                if (!ensureNoMatch(player)) {
                    return;
                }
                StageSnapshot.Result result = plugin.arena().resetStage();
                player.sendMessage(result.ok() ? Text.success(result.message()) : Text.error(result.message()));
                openAdmin(player);
            }
            case 25 -> {
                Stage stage = plugin.stages().selected();
                if (stage == null) {
                    player.sendMessage(Text.error("ステージが選択されていません。"));
                    return;
                }
                openConfirmDelete(player, stage);
            }
            case 28 -> {
                if (!ensureNoMatch(player)) {
                    return;
                }
                Stage next = plugin.stages().rotateToNext();
                if (next == null) {
                    player.sendMessage(Text.error("ローテーションできるステージがありません（2 つ以上必要）。"));
                    return;
                }
                if (plugin.arena().rebuild()) {
                    player.sendMessage(Text.success("ステージ '" + next.name() + "' に切り替えました。"));
                } else {
                    player.sendMessage(Text.error("ステージの読み込みに失敗しました。"));
                }
                openAdmin(player);
            }
            case 30 -> {
                if (!ensureNoMatch(player)) {
                    return;
                }
                boolean value = !plugin.settings().stageRotate;
                plugin.getConfig().set("stages.rotate", value);
                plugin.saveConfig();
                plugin.reloadPlugin(player, false);
                player.sendMessage(Text.info("ステージローテーションを "
                        + (value ? "ON" : "OFF") + " にしました。"));
                openAdmin(player);
            }
            case 32 -> openNpcs(player);
            case 34 -> {
                if (!ensureNoMatch(player)) {
                    return;
                }
                if (plugin.arena().rebuild()) {
                    player.sendMessage(Text.success("アリーナを再構築しました。"));
                } else {
                    player.sendMessage(Text.error("アリーナの準備に失敗しました。"));
                }
                openAdmin(player);
            }
            case 37 -> {
                plugin.deathZones().toggleWand(player);
                openAdmin(player);
            }
            case 39 -> {
                plugin.deathZones().toggleParticles(player);
                openAdmin(player);
            }
            case 49 -> player.closeInventory();
            default -> {
            }
        }
    }

    private void handleStages(Player player, int slot, boolean shift, boolean right) {
        if (slot == 49) {
            openAdmin(player);
            return;
        }
        if (slot < 0 || slot >= 45) {
            return;
        }
        List<Stage> stages = plugin.stages().ordered();
        if (slot >= stages.size()) {
            return;
        }
        Stage stage = stages.get(slot);
        if (shift && right) {
            openConfirmDelete(player, stage);
            return;
        }
        if (right) {
            if (!ensureNoMatch(player)) {
                return;
            }
            StageSnapshot.Result result = stage.name().equals(plugin.stages().selectedName())
                    ? plugin.arena().resetStage()
                    : plugin.stages().restoreSnapshot(stage);
            player.sendMessage(result.ok() ? Text.success(result.message()) : Text.error(result.message()));
            openStages(player);
            return;
        }
        if (!ensureNoMatch(player)) {
            return;
        }
        String previous = plugin.stages().selectedName();
        plugin.stages().select(stage.name());
        if (plugin.arena().rebuild()) {
            player.sendMessage(Text.success("ステージ '" + stage.name() + "' を選択しました ("
                    + plugin.arena().totalPaintable() + " ブロック)。"));
        } else {
            plugin.stages().select(previous);
            plugin.arena().rebuild();
            player.sendMessage(Text.error("ステージの読み込みに失敗しました。"));
        }
        openStages(player);
    }

    private void handleNpcs(Player player, int slot) {
        if (slot == 26) {
            openAdmin(player);
            return;
        }
        NpcManager manager = plugin.npcs();
        if (manager == null || !manager.available()) {
            return;
        }
        if (plugin.games().isPlaying(player)) {
            player.sendMessage(Text.error("試合中は NPC を変更できません。"));
            return;
        }
        NpcAction action = switch (slot) {
            case 10 -> NpcAction.JOIN;
            case 11 -> NpcAction.LOADOUT;
            case 12 -> NpcAction.LEAVE;
            case 13 -> NpcAction.WEAPON_SHOP;
            case 14 -> NpcAction.HEAD_SHOP;
            case 15 -> NpcAction.CLOTHING_SHOP;
            case 16 -> NpcAction.SHOES_SHOP;
            default -> null;
        };
        if (action != null) {
            if (manager.create(player, action, null)) {
                player.sendMessage(Text.success(action.description() + " NPC を作成しました。"));
            } else {
                player.sendMessage(Text.error("NPC の作成に失敗しました。"));
            }
            openNpcs(player);
            return;
        }
        if (slot == 22) {
            int removed = manager.removeNear(player, 5.0);
            player.sendMessage(removed > 0
                    ? Text.success("NPC を削除しました。")
                    : Text.error("5 ブロック以内に管理対象の NPC がありません。"));
            openNpcs(player);
        }
    }

    private void handleDelete(Player player, String stageName, int slot) {
        if (slot == 15 || slot == 22) {
            openAdmin(player);
            return;
        }
        if (slot != 11 || stageName == null) {
            return;
        }
        if (!ensureNoMatch(player)) {
            return;
        }
        boolean wasSelected = stageName.equals(plugin.stages().selectedName());
        if (!plugin.stages().remove(stageName)) {
            player.sendMessage(Text.error("ステージ '" + stageName + "' は登録されていません。"));
            openAdmin(player);
            return;
        }
        player.sendMessage(Text.success("ステージ '" + stageName + "' を削除しました。"));
        if (wasSelected) {
            plugin.arena().rebuild();
        }
        openAdmin(player);
    }

    private boolean ensureNoMatch(Player player) {
        if (plugin.games().active() != null) {
            player.sendMessage(Text.error("試合中は変更できません。先に試合を停止してください。"));
            return false;
        }
        return true;
    }

    private void sendRules(Player player) {
        player.sendMessage(Component.text("===== 遊び方 =====", NamedTextColor.AQUA,
                TextDecoration.BOLD));
        player.sendMessage(Text.info("右/左クリック: メインウェポン（長押し連射対応）"));
        player.sendMessage(Text.info("スニーク+クリック または 2番スロット: サブウェポン"));
        player.sendMessage(Text.info("ゲージ満タンで F キー または 3番スロット: スペシャル"));
        player.sendMessage(Text.info("4番スロット「戦況マップ」をクリック（または /splatoon jump）: 味方・ビーコン・自陣へスーパージャンプ"));
        player.sendMessage(Text.info("自分のインクの上では移動が速く、インクも回復します"));
        player.sendMessage(Text.info("敵インクの上ではダメージを受けます。塗り返しましょう"));
        player.sendMessage(Text.info("2 分間で床を塗った割合が多いチームの勝ちです"));
    }

    // ------------------------------------------------------------------
    // GUI helpers
    // ------------------------------------------------------------------

    private ItemStack item(Material material, String name, NamedTextColor color, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name, color, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        List<Component> lines = new ArrayList<>();
        for (String line : lore) {
            lines.add(Component.text(line, NamedTextColor.GRAY)
                    .decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lines);
        item.setItemMeta(meta);
        return item;
    }

    private void fill(Inventory inventory, int size) {
        ItemStack filler = plugin.weapons().filler(Material.BLACK_STAINED_GLASS_PANE);
        for (int i = 0; i < size; i++) {
            inventory.setItem(i, filler);
        }
    }

    public static final class Holder implements InventoryHolder {

        private final Kind kind;
        private final String stageName;
        private final RankManager.LeaderboardKind rankingKind;
        private final java.util.Map<Integer, java.util.UUID> jumpTargetIds = new java.util.HashMap<>();
        private final java.util.Map<Integer, Boolean> jumpIsBeakon = new java.util.HashMap<>();
        private Inventory inventory;

        private Holder(Kind kind, String stageName) {
            this(kind, stageName, null);
        }

        private Holder(Kind kind, String stageName, RankManager.LeaderboardKind rankingKind) {
            this.kind = kind;
            this.stageName = stageName;
            this.rankingKind = rankingKind;
        }

        public Kind kind() {
            return kind;
        }

        public String stageName() {
            return stageName;
        }

        public RankManager.LeaderboardKind rankingKind() {
            return rankingKind;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
