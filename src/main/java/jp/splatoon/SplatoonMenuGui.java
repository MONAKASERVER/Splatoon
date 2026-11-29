package jp.splatoon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Authentic Splatoon 3 Menu & Lobby HUD/UI suite modeled directly after the official screens:
 * <ul>
 *   <li>X Menu (マップ / ステージ情報 / プレイヤー情報 / オプション)</li>
 *   <li>Customize Screen (dark charcoal 4x3 grid + yellow selection highlight + ブキ/アタマ/フク/クツ/マイコーデ)</li>
 *   <li>Lobby Match Selector (レギュラーマッチ / バンカラマッチ / プライベートマッチ + top-right Rank/Udemae/Coin bar)</li>
 *   <li>Private Match Room (Alpha vs Bravo team board, stage/color picker, 1-click friend invites)</li>
 *   <li>Friends Screen (incoming requests, online friends with 1-click room join, add online players)</li>
 * </ul>
 */
public final class SplatoonMenuGui {

    public enum Screen {
        XMENU, CUSTOMIZE, LOBBY_MATCH, PRIVATE_ROOM, FRIENDS, FRIEND_ADD, INVITE_PICKER, SPECIES_PICKER
    }

    public enum XTab {
        MAP("マップ"), STAGE("ステージ情報"), PLAYER("プレイヤー情報"), OPTION("オプション");
        final String label;
        XTab(String label) { this.label = label; }
        XTab next() { return values()[(ordinal() + 1) % values().length]; }
        XTab prev() { return values()[(ordinal() + values().length - 1) % values().length]; }
    }

    public enum CustomizeTab {
        WEAPON("ブキ"), HEAD("アタマ"), CLOTHING("フク"), SHOES("クツ");
        final String label;
        CustomizeTab(String label) { this.label = label; }
    }

    public static final class MenuHolder implements InventoryHolder {
        final Screen screen;
        final XTab xTab;
        final CustomizeTab custTab;
        final WeaponCategory weaponCategory;
        final PrivateMatchManager.MatchMode selectedMode;
        final int page;
        final List<WeaponType> weapons;
        final List<GearItem> gears;
        final List<UUID> playerTargets;
        final boolean firstJoin;
        Inventory inventory;

        MenuHolder(Screen screen, XTab xTab, CustomizeTab custTab, WeaponCategory weaponCategory,
                   PrivateMatchManager.MatchMode selectedMode, int page,
                   List<WeaponType> weapons, List<GearItem> gears, List<UUID> playerTargets) {
            this(screen, xTab, custTab, weaponCategory, selectedMode, page, weapons, gears, playerTargets, false);
        }

        MenuHolder(Screen screen, XTab xTab, CustomizeTab custTab, WeaponCategory weaponCategory,
                   PrivateMatchManager.MatchMode selectedMode, int page,
                   List<WeaponType> weapons, List<GearItem> gears, List<UUID> playerTargets, boolean firstJoin) {
            this.screen = screen;
            this.xTab = xTab;
            this.custTab = custTab;
            this.weaponCategory = weaponCategory;
            this.selectedMode = selectedMode;
            this.page = page;
            this.weapons = weapons;
            this.gears = gears;
            this.playerTargets = playerTargets;
            this.firstJoin = firstJoin;
        }

        @Override
        public Inventory getInventory() { return inventory; }
    }

    private static final int[] CUSTOMIZE_GRID = {
            10, 11, 12, 13,
            19, 20, 21, 22,
            28, 29, 30, 31
    };

    private static final int[] LIST_GRID = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };

    private final SplatoonPlugin plugin;

    public SplatoonMenuGui(SplatoonPlugin plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------
    // Public Openers
    // ------------------------------------------------------------------

    public void openXMenu(Player player) {
        if (canUseBedrockForm(player)) {
            openBedrockXMenuForm(player);
            return;
        }
        openXMenu(player, XTab.MAP);
    }

    private boolean canUseBedrockForm(Player player) {
        return player != null
                && plugin.bedrock().isBedrock(player)
                && plugin.ui() != null
                && plugin.ui().engine() != null
                && plugin.ui().engine().cumulusAvailable();
    }

    private static String beIcon(String menuIconId) {
        return "textures/items/splatoon_menu_" + menuIconId + ".png";
    }

    private void openBedrockXMenuForm(Player player) {
        if (checkNotPlaying(player)) return;
        EconomyManager.Wallet w = plugin.economy().wallet(player);
        RankManager.Record rec = plugin.ranks().record(player);
        PlayerSpecies sp = plugin.economy().species(player);
        List<CrossPlatformUi.MenuButton> btns = new ArrayList<>();
        btns.add(new CrossPlatformUi.MenuButton("マッチを選ぶ (レギュラー/バンカラ/プライベート)", NamedTextColor.GREEN,
                "マッチ選択画面へ", beIcon("mode_regular"), p -> openLobbyMatch(p, PrivateMatchManager.MatchMode.REGULAR)));
        btns.add(new CrossPlatformUi.MenuButton("カスタマイズ (ブキ・ギア・マイコーデ)", NamedTextColor.YELLOW,
                "装備変更", beIcon("customize"), p -> openCustomize(p, CustomizeTab.WEAPON, null, 0)));
        btns.add(new CrossPlatformUi.MenuButton("ブキ屋 / ギアショップ", NamedTextColor.GOLD,
                "ショップ一覧", beIcon("shop_weapon"), p -> openXMenu(p, XTab.MAP)));
        btns.add(new CrossPlatformUi.MenuButton("プライベートマッチ", NamedTextColor.LIGHT_PURPLE,
                "フレンドと対戦", beIcon("mode_private"), this::openPrivateRoom));
        btns.add(new CrossPlatformUi.MenuButton("フレンド (" + plugin.friends().onlineFriendCount(player.getUniqueId())
                + "/" + plugin.friends().friendsOf(player.getUniqueId()).size() + ")", NamedTextColor.AQUA,
                "フレンド一覧・合流", beIcon("friends"), p -> openFriends(p, 0)));
        btns.add(new CrossPlatformUi.MenuButton("種族変更 (" + sp.displayName() + " → 切替)", sp.color(),
                "イカ / タコ切替", beIcon(sp.menuIconId()), p -> openSpeciesPicker(p, false)));
        btns.add(new CrossPlatformUi.MenuButton("ロビーへワープ", NamedTextColor.GREEN,
                "ロビー移動", beIcon("loc_lobby"), p -> {
            org.bukkit.Location dst = plugin.settings().lobby();
            if (dst == null) dst = plugin.fallbackHub();
            p.teleport(dst);
            p.sendMessage(Text.success("ロビーへワープしました！"));
        }));
        btns.add(new CrossPlatformUi.MenuButton("広場へワープ", NamedTextColor.AQUA,
                "バンカラ街の広場", beIcon("loc_plaza"), p -> {
            org.bukkit.Location dst = plugin.settings().plaza();
            if (dst == null) {
                p.sendMessage(Text.error("広場のスポーンが未設定です。/spl setplaza で設定してください。"));
                return;
            }
            p.teleport(dst);
            p.sendMessage(Text.success("広場へ移動しました！"));
        }));
        btns.add(new CrossPlatformUi.MenuButton("ランキング TOP 10", NamedTextColor.GOLD,
                "ランキング", beIcon("ranking"), p -> plugin.panels().openRanking(p, RankManager.LeaderboardKind.UDEMAE)));
        btns.add(new CrossPlatformUi.MenuButton("詳細メニュー (チェストUI)", NamedTextColor.GRAY,
                "全タブ一覧", beIcon("tab_map"), p -> openXMenu(p, XTab.MAP)));

        CrossPlatformUi.MenuScreen screen = new CrossPlatformUi.MenuScreen(
                "メニュー  [" + sp.displayName() + "]",
                NamedTextColor.LIGHT_PURPLE,
                List.of(
                        "コイン: " + String.format(Locale.ROOT, "%,dG", w.coins)
                                + "  /  ブキチケット: " + w.weaponTickets + "枚",
                        "ランク " + rec.rankLabel() + "  /  ウデマエ " + rec.udemae.displayName()
                                + "  /  カタログ Lv." + w.catalogLevel,
                        "装備ブキ: " + plugin.loadouts().loadout(player).weapon().displayName()),
                null, null, 2, btns, "とじる", null, p -> openXMenu(p, XTab.MAP));
        plugin.ui().engine().openMenu(player, screen);
    }

    public void openXMenu(Player player, XTab tab) {
        if (checkNotPlaying(player)) return;
        XTab active = tab == null ? XTab.MAP : tab;
        boolean useFont = useCustomFont(player);
        EconomyManager.Wallet w = plugin.economy().wallet(player);
        RankManager.Record rec = plugin.ranks().record(player);

        Component title = Component.empty().font(CustomHud.DEFAULT_FONT)
                .append(Component.text("メニュー  ", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD).font(CustomHud.DEFAULT_FONT))
                .append(Component.text("[" + active.label + "]  ", NamedTextColor.YELLOW, TextDecoration.BOLD).font(CustomHud.DEFAULT_FONT))
                .append(CustomHud.coinIcon(useFont))
                .append(Component.text(" " + String.format(Locale.ROOT, "%,d", w.coins), NamedTextColor.GOLD).font(CustomHud.DEFAULT_FONT));

        MenuHolder holder = new MenuHolder(Screen.XMENU, active, CustomizeTab.WEAPON, null,
                PrivateMatchManager.MatchMode.REGULAR, 0, List.of(), List.of(), List.of());
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.inventory = inv;

        fillDarkBoard(inv);

        // Row 0: 4-tab bar (マップ / ステージ情報 / プレイヤー情報 / オプション)
        inv.setItem(0, iconBtn("arrow_prev", Material.ARROW, "◀ 前のタブ", NamedTextColor.LIGHT_PURPLE, List.of("前のタブへ (" + active.prev().label + ")")));
        String[] tabIcons = {"tab_map", "tab_stage", "tab_player", "tab_option"};
        for (int i = 0; i < XTab.values().length; i++) {
            XTab t = XTab.values()[i];
            boolean sel = (t == active);
            ItemStack tabItem = iconBtn(tabIcons[i],
                    sel ? Material.PURPLE_CONCRETE : Material.GRAY_CONCRETE,
                    (sel ? "▶ " : "") + t.label,
                    sel ? NamedTextColor.LIGHT_PURPLE : NamedTextColor.GRAY,
                    List.of(sel ? "現在表示中" : "クリックで「" + t.label + "」タブへ"));
            if (sel) {
                ItemMeta tm = tabItem.getItemMeta();
                if (tm != null) {
                    tm.setEnchantmentGlintOverride(true);
                    tabItem.setItemMeta(tm);
                }
            }
            inv.setItem(1 + i, tabItem);
        }
        inv.setItem(5, iconBtn("arrow_next", Material.ARROW, "次のタブ ▶", NamedTextColor.LIGHT_PURPLE, List.of("次のタブへ (" + active.next().label + ")")));
        inv.setItem(7, buildStatusHudCard(player, w, rec, useFont));
        inv.setItem(8, iconBtn("close", Material.BARRIER, "とじる", NamedTextColor.RED, List.of("メニューを閉じます")));

        switch (active) {
            case MAP -> renderXMenuMapTab(inv, player, w, rec);
            case STAGE -> renderXMenuStageTab(inv);
            case PLAYER -> renderXMenuPlayerTab(inv, player, w, rec, useFont);
            case OPTION -> renderXMenuOptionTab(inv, player, w);
        }

        // Row 5: Bottom bar
        inv.setItem(45, iconBtn("close", Material.BARRIER, "とじる", NamedTextColor.RED, List.of("メニューを閉じます")));
        inv.setItem(47, iconBtn("friends", Material.PLAYER_HEAD,
                "フレンド (" + plugin.friends().onlineFriendCount(player.getUniqueId())
                        + "/" + plugin.friends().friendsOf(player.getUniqueId()).size() + ")",
                NamedTextColor.AQUA, List.of(
                        "申請受信: " + plugin.friends().incomingOf(player.getUniqueId()).size() + " 件",
                        "クリックでフレンド一覧＆合流画面へ")));
        inv.setItem(49, iconBtn("customize", Material.NETHER_STAR, "カスタマイズ (ブキ・ギア・マイコーデ)",
                NamedTextColor.YELLOW, List.of(
                        "装備中: " + plugin.loadouts().loadout(player).weapon().displayName(),
                        "クリックでカスタマイズ画面を開く")));
        inv.setItem(51, iconBtn("mode_private", Material.MAGENTA_CONCRETE, "プライベートマッチ",
                NamedTextColor.LIGHT_PURPLE, List.of("フレンドとカスタムルールで対戦！")));
        inv.setItem(53, iconBtn("mode_regular", Material.LIME_CONCRETE, "ロビーマッチ選択 ▶",
                NamedTextColor.GREEN, List.of("レギュラー / バンカラ / プライベートを選ぶ")));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.55f, 1.3f);
    }

    private void renderXMenuMapTab(Inventory inv, Player player, EconomyManager.Wallet w, RankManager.Record rec) {
        // Left Column (場所 — ロビー / 広場 / マッチ選択 / プライベートマッチ)
        inv.setItem(10, iconBtn("loc_lobby", Material.LIME_BANNER, "ロビー", NamedTextColor.GREEN,
                List.of("ロビー（試し打ち＆マッチ受付）へワープ！",
                        plugin.lobby().isConfigured()
                                ? "リージョン: " + plugin.lobby().regionId()
                                : "戻り先ロビーへ移動")));
        inv.setItem(19, iconBtn("loc_plaza", Material.CYAN_BANNER, "広場", NamedTextColor.AQUA,
                List.of("バンカラ街の広場（イカ・タコ変身エリア）へ移動")));
        inv.setItem(28, iconBtn("mode_regular", Material.LIME_CONCRETE, "マッチを選ぶ (ロビーメニュー)", NamedTextColor.YELLOW,
                List.of("レギュラーマッチ / バンカラマッチ / プライベートマッチ",
                        "クリックでマッチ選択画面を開く")));
        inv.setItem(37, iconBtn("mode_private", Material.PURPLE_CONCRETE, "プライベートマッチ (フレンドと)", NamedTextColor.LIGHT_PURPLE,
                List.of("ステージ・インクカラー・チームを自由に決めて対戦！",
                        plugin.privateMatches().roomOf(player.getUniqueId()) != null
                                ? "▶ 参加中のプライベート部屋を開く"
                                : "クリックでプライベート部屋を作成／確認")));

        // Middle Column (ショップ — ブキ屋 / アタマ屋 / フク屋 / クツ屋)
        inv.setItem(12, shopMapButton(ShopGuiManager.ShopKind.WEAPON, "shop_weapon", Material.TURTLE_HELMET,
                "ブキチケット: " + w.weaponTickets + "枚"));
        inv.setItem(21, shopMapButton(ShopGuiManager.ShopKind.HEAD, "shop_head", Material.NAUTILUS_SHELL,
                "コイン: " + String.format(Locale.ROOT, "%,dG", w.coins)));
        inv.setItem(30, shopMapButton(ShopGuiManager.ShopKind.CLOTHING, "shop_clothing", Material.HEART_OF_THE_SEA,
                "コイン: " + String.format(Locale.ROOT, "%,dG", w.coins)));
        inv.setItem(39, shopMapButton(ShopGuiManager.ShopKind.SHOES, "shop_shoes", Material.AMETHYST_SHARD,
                "コイン: " + String.format(Locale.ROOT, "%,dG", w.coins)));

        // Right Map & Info Card
        Stage sel = plugin.stages().selected();
        String stageName = sel == null ? "組み込みアリーナ" : sel.name();
        int incoming = plugin.friends().incomingOf(player.getUniqueId()).size();
        inv.setItem(15, iconBtn("tab_stage", Material.FILLED_MAP, "現在のステージ: " + stageName, NamedTextColor.YELLOW,
                List.of(
                        "登録ステージ数: " + plugin.stages().stages().size() + " 件",
                        "待機列: " + plugin.games().queueSize() + "/" + plugin.settings().maxPlayers + " 人",
                        "現在のインクカラー: " + GameTeam.activePalette().displayName(),
                        "クリックでステージ情報タブへ")));
        inv.setItem(24, plugin.weapons().icon(plugin.loadouts().loadout(player).weapon(), true));
        inv.setItem(33, iconBtn("ranking", Material.GOLD_INGOT, "サーバーランキング TOP 10", NamedTextColor.GOLD,
                List.of("ウデマエ・ランク・勝利数・総塗りランキング",
                        "あなた: " + rec.rankLabel() + " / " + rec.udemae.displayName())));
        if (incoming > 0) {
            inv.setItem(16, iconBtn("invite", Material.BELL, "★ フレンド申請が " + incoming + " 件届いています！",
                    NamedTextColor.YELLOW, List.of("クリックしてフレンド画面で承認／拒否")));
        }
    }

    private ItemStack shopMapButton(ShopGuiManager.ShopKind kind, String menuIconId, Material icon, String balanceHint) {
        boolean hasNpc = plugin.hasShopNpc(kind);
        return iconBtn(menuIconId, icon, kind.shopType() + " (" + kind.shopBrand() + ")", kind.accent(), List.of(
                "店主: " + kind.keeper(),
                balanceHint,
                hasNpc ? "クリックでNPC前へワープ！" : "クリックでショップを開く"));
    }

    private void renderXMenuStageTab(Inventory inv) {
        Stage selected = plugin.stages().selected();
        inv.setItem(13, iconBtn("tab_stage", Material.FILLED_MAP,
                "現在のバトルステージ: " + (selected == null ? "組み込みアリーナ" : selected.name()),
                NamedTextColor.GREEN, List.of(
                        "インク設定: " + plugin.settings().inkPalette,
                        "試合時間: " + plugin.settings().durationSeconds + " 秒",
                        "ローテーション: " + (plugin.settings().stageRotate ? "ON" : "OFF"))));
        int idx = 0;
        for (Stage st : plugin.stages().stages().values()) {
            if (idx >= 14) break;
            int slot = (idx < 7 ? 19 : 28) + (idx % 7);
            boolean isSel = selected != null && selected.name().equalsIgnoreCase(st.name());
            inv.setItem(slot, iconBtn(isSel ? "mode_regular" : "tab_stage",
                    isSel ? Material.LIME_CONCRETE : Material.MAP,
                    (isSel ? "★ " : "") + st.name(),
                    isSel ? NamedTextColor.GREEN : NamedTextColor.AQUA,
                    List.of(
                            "ワールド: " + st.worldName(),
                            "リージョン: " + st.regionId(),
                            "スポーン: アルファ " + st.spawns(GameTeam.ORANGE).size()
                                    + " / ブラボー " + st.spawns(GameTeam.BLUE).size())));
            idx++;
        }
        if (idx == 0) {
            inv.setItem(22, iconBtn("tab_stage", Material.GRASS_BLOCK, "組み込みアリーナ使用中", NamedTextColor.GRAY,
                    List.of("/splatoon stage create でカスタムステージを登録できます")));
        }
    }

    private void renderXMenuPlayerTab(Inventory inv, Player player, EconomyManager.Wallet w,
                                      RankManager.Record rec, boolean useFont) {
        PlayerSpecies sp = plugin.economy().species(player);
        String spTag = useFont ? (sp.emoji() + " " + sp.displayName()) : sp.displayName();
        inv.setItem(11, playerHead(player.getUniqueId(), player.getName(), NamedTextColor.YELLOW, List.of(
                "種族: " + spTag + " (" + sp.fullName() + ")",
                "ランク: " + rec.rankLabel() + " (" + rec.exp + "/" + rec.expNeededForNextLevel() + " EXP)",
                "ガチウデマエ: " + rec.udemae.displayName() + " (" + rec.udemaePoints + "/" + rec.udemae.pointsToNext() + "p)",
                "カタログレベル: Lv." + w.catalogLevel + " (" + w.catalogExp + "/" + EconomyManager.CATALOG_EXP_PER_LEVEL + " pt)",
                "戦績: " + rec.wins + "勝 " + rec.losses + "敗 (勝率 " + String.format(Locale.ROOT, "%.1f%%", rec.winRate()) + ")",
                "総塗り: " + String.format(Locale.ROOT, "%,d", rec.totalPainted) + " / K" + rec.totalKills + " D" + rec.totalDeaths)));
        inv.setItem(13, buildStatusHudCard(player, w, rec, useFont));
        inv.setItem(15, iconBtn("catalog", Material.ENCHANTED_BOOK, "カタログ進行状況: Lv." + w.catalogLevel,
                NamedTextColor.LIGHT_PURPLE, List.of(
                        "次のレベルまで: " + w.catalogExp + " / " + EconomyManager.CATALOG_EXP_PER_LEVEL + " pt",
                        "1日1勝ボーナス (+7,500pt): "
                                + (EconomyManager.currentCatalogDayKey().equals(w.lastDailyWinDay) ? "本日獲得済み [OK]" : "未獲得（あと1勝で獲得！）"),
                        "カタログ限定ギア 164 種がレベル到達で購入解放！")));

        // Show currently equipped 4 slots + current species badge
        inv.setItem(28, iconBtn(sp.menuIconId(), Material.STICK,
                "現在の種族: " + spTag, sp.color(),
                List.of("クリックでイカ／タコを切り替え")));
        inv.setItem(30, plugin.weapons().icon(plugin.loadouts().loadout(player).weapon(), true));
        int gsIdx = 0;
        for (GearSlot gs : GearSlot.values()) {
            GearItem gi = plugin.economy().equippedGearItem(player, gs);
            EconomyManager.OwnedGear og = plugin.economy().equippedOwnedGear(player, gs);
            inv.setItem(32 + gsIdx, createCustomizeGearIcon(gi, og, true, useFont));
            gsIdx++;
        }
    }

    private void renderXMenuOptionTab(Inventory inv, Player player, EconomyManager.Wallet w) {
        PlayerSpecies sp = plugin.economy().species(player);
        String spTag = useCustomFont(player) ? (sp.emoji() + " " + sp.displayName()) : sp.displayName();
        inv.setItem(19, iconBtn(sp.menuIconId(), Material.STICK,
                "種族切替: " + spTag + " (" + sp.fullName() + ")",
                sp.color(),
                List.of("試合中・広場での変身モデルを「イカ」または「タコ」に変更！",
                        "クリックで種族選択画面を開く")));
        inv.setItem(21, iconBtn(w.hubHud ? "hud_on" : "hud_off",
                w.hubHud ? Material.LIME_DYE : Material.GRAY_DYE,
                "ロビー通貨HUD: " + (w.hubHud ? "ON" : "OFF"),
                w.hubHud ? NamedTextColor.GREEN : NamedTextColor.GRAY,
                List.of("ロビー・広場でアクションバーにコイン/チケット/ランク/カタログを表示", "クリックで ON/OFF 切替")));
        inv.setItem(23, iconBtn("resource_pack", Material.PAINTING, "3D リソースパックを再適用", NamedTextColor.AQUA,
                List.of("全181ブキ 3Dモデル・全870ギア・3Dイカ/タコ・メニューアイコン", "クリックでパック送信を実行")));
        inv.setItem(25, iconBtn("practice_weapon", Material.COMPASS, "ロビー試し打ち武器を装備/解除", NamedTextColor.YELLOW,
                List.of("ロビーリージョン内で装備中ブキの試し打ちができます")));
        if (player.hasPermission("splatoon.admin")) {
            inv.setItem(31, iconBtn("admin_panel", Material.COMMAND_BLOCK, "管理者パネルを開く", NamedTextColor.RED,
                    List.of("ステージ管理・試合開始/停止・設定パネル")));
        }
    }

    // ------------------------------------------------------------------
    // SCREEN 2: Customize Screen (Screenshot 1 — 4x3 dark grid + bottom dock!)
    // ------------------------------------------------------------------

    public void openCustomize(Player player, CustomizeTab tab, WeaponCategory cat, int page) {
        if (checkNotPlaying(player)) return;
        CustomizeTab active = tab == null ? CustomizeTab.WEAPON : tab;
        boolean useFont = useCustomFont(player);
        EconomyManager eco = plugin.economy();
        WeaponType equippedWeapon = plugin.loadouts().loadout(player).weapon();

        List<WeaponType> ownedWeapons = new ArrayList<>();
        List<GearItem> ownedGears = new ArrayList<>();
        int total;
        if (active == CustomizeTab.WEAPON) {
            for (WeaponType w : WeaponType.inCategory(cat)) {
                if (eco.ownsWeapon(player, w)) ownedWeapons.add(w);
            }
            if (ownedWeapons.isEmpty() && cat == null) ownedWeapons.add(WeaponType.DEFAULT);
            total = ownedWeapons.size();
        } else {
            GearSlot gs = switch (active) {
                case HEAD -> GearSlot.HEAD;
                case CLOTHING -> GearSlot.CLOTHING;
                case SHOES -> GearSlot.SHOES;
                default -> GearSlot.HEAD;
            };
            ownedGears = eco.ownedGearsInSlot(player, gs);
            total = ownedGears.size();
        }

        int perPage = CUSTOMIZE_GRID.length; // 12 items (4x3)
        int totalPages = Math.max(1, (total + perPage - 1) / perPage);
        int safePage = Math.max(0, Math.min(totalPages - 1, page));

        Component title = Component.text("カスタマイズ  [" + active.label + "]  ("
                        + (safePage + 1) + "/" + totalPages + ")",
                NamedTextColor.YELLOW, TextDecoration.BOLD).font(CustomHud.DEFAULT_FONT);

        MenuHolder holder = new MenuHolder(Screen.CUSTOMIZE, XTab.MAP, active, cat,
                PrivateMatchManager.MatchMode.REGULAR, safePage, ownedWeapons, ownedGears, List.of());
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.inventory = inv;

        // Charcoal left board + light-gray right character preview backdrop (matching Screenshot 1!)
        ItemStack blackBg = pane(Material.BLACK_STAINED_GLASS_PANE, " ");
        ItemStack whiteBg = pane(Material.LIGHT_GRAY_STAINED_GLASS_PANE, " ");
        for (int r = 0; r < 6; r++) {
            for (int c = 0; c < 9; c++) {
                int slot = r * 9 + c;
                if (r == 5) inv.setItem(slot, blackBg);
                else inv.setItem(slot, c <= 4 ? blackBg : whiteBg);
            }
        }

        // Row 0 left: Category filter label
        String filterTitle = active == CustomizeTab.WEAPON
                ? "所持ブキ: " + (cat == null ? "すべて" : cat.displayName()) + " (" + total + "種)"
                : "所持" + active.label + "ギア (" + total + "種)";
        inv.setItem(1, btn(Material.YELLOW_STAINED_GLASS_PANE, filterTitle, NamedTextColor.YELLOW,
                List.of("クリックでアイテムを装備！")));

        // Left 4x3 Owned Grid (exact Screenshot 1 grid!)
        int start = safePage * perPage;
        for (int i = 0; i < perPage; i++) {
            int idx = start + i;
            if (idx >= total) {
                inv.setItem(CUSTOMIZE_GRID[i], pane(Material.GRAY_STAINED_GLASS_PANE, " "));
                continue;
            }
            if (active == CustomizeTab.WEAPON) {
                WeaponType wt = ownedWeapons.get(idx);
                inv.setItem(CUSTOMIZE_GRID[i], plugin.weapons().icon(wt, wt == equippedWeapon));
            } else {
                GearItem gi = ownedGears.get(idx);
                EconomyManager.OwnedGear og = eco.ownedGear(player, gi);
                boolean eq = eco.equippedGearItem(player, gi.slot()) == gi;
                inv.setItem(CUSTOMIZE_GRID[i], createCustomizeGearIcon(gi, og, eq, useFont));
            }
        }

        // Row 4 left: Page arrows
        if (safePage > 0) {
            inv.setItem(37, iconBtn("arrow_prev", Material.YELLOW_STAINED_GLASS_PANE, "◀ 前のページ", NamedTextColor.YELLOW,
                    List.of("ページ " + safePage + "/" + totalPages, "Shift+クリックで 5 ページ戻る")));
        }
        if (safePage + 1 < totalPages) {
            inv.setItem(40, iconBtn("arrow_next", Material.YELLOW_STAINED_GLASS_PANE, "次のページ ▶", NamedTextColor.YELLOW,
                    List.of("ページ " + (safePage + 2) + "/" + totalPages, "Shift+クリックで 5 ページ進む")));
        }

        // Right Preview Area
        int activeSet = plugin.loadouts().activeSet(player) + 1;
        inv.setItem(15, iconBtn("customize", Material.BLACK_CONCRETE, "▶ " + equippedWeapon.displayName(),
                NamedTextColor.WHITE, List.of(
                        equippedWeapon.kitSummary(),
                        "現在のマイコーデ: セット " + activeSet)));
        if (active == CustomizeTab.WEAPON) {
            inv.setItem(24, plugin.weapons().icon(equippedWeapon, true));
        } else {
            GearSlot gs = switch (active) {
                case HEAD -> GearSlot.HEAD;
                case CLOTHING -> GearSlot.CLOTHING;
                default -> GearSlot.SHOES;
            };
            GearItem eqGear = eco.equippedGearItem(player, gs);
            inv.setItem(24, createCustomizeGearIcon(eqGear, eco.equippedOwnedGear(player, gs), true, useFont));
        }
        inv.setItem(33, playerHead(player.getUniqueId(), player.getName() + " (マイコーデ " + activeSet + ")",
                NamedTextColor.YELLOW, List.of(
                        "ブキ: " + equippedWeapon.displayName(),
                        "アタマ: " + eco.equippedGearItem(player, GearSlot.HEAD).displayName(),
                        "フク: " + eco.equippedGearItem(player, GearSlot.CLOTHING).displayName(),
                        "クツ: " + eco.equippedGearItem(player, GearSlot.SHOES).displayName())));

        // Row 5: Bottom Card Dock (もどる | ブキ | アタマ | フク | クツ | マイコーデ | カテゴリ/ショップ)
        inv.setItem(45, iconBtn("arrow_prev", Material.ARROW, "もどる", NamedTextColor.WHITE, List.of("メニューへ戻る")));
        inv.setItem(47, dockCard(plugin.weapons().icon(equippedWeapon, active == CustomizeTab.WEAPON),
                "ブキ", active == CustomizeTab.WEAPON));
        inv.setItem(48, dockCard(createCustomizeGearIcon(eco.equippedGearItem(player, GearSlot.HEAD),
                eco.equippedOwnedGear(player, GearSlot.HEAD), active == CustomizeTab.HEAD, useFont),
                "アタマ", active == CustomizeTab.HEAD));
        inv.setItem(49, dockCard(createCustomizeGearIcon(eco.equippedGearItem(player, GearSlot.CLOTHING),
                eco.equippedOwnedGear(player, GearSlot.CLOTHING), active == CustomizeTab.CLOTHING, useFont),
                "フク", active == CustomizeTab.CLOTHING));
        inv.setItem(50, dockCard(createCustomizeGearIcon(eco.equippedGearItem(player, GearSlot.SHOES),
                eco.equippedOwnedGear(player, GearSlot.SHOES), active == CustomizeTab.SHOES, useFont),
                "クツ", active == CustomizeTab.SHOES));
        inv.setItem(51, iconBtn("mycode", Material.BOOK, "マイコーデ (セット " + activeSet + "/3)", NamedTextColor.GOLD,
                List.of("クリックでセット 1 → 2 → 3 を切替！")));
        String shopIcon = switch (active) {
            case HEAD -> "shop_head";
            case CLOTHING -> "shop_clothing";
            default -> "shop_shoes";
        };
        inv.setItem(53, active == CustomizeTab.WEAPON
                ? iconBtn("category_filter", Material.HOPPER, "カテゴリ切替 (" + (cat == null ? "すべて" : cat.displayName()) + ")",
                NamedTextColor.AQUA, List.of("左クリック: ブキ種カテゴリ切替", "右クリック: ブキ屋へ行く"))
                : iconBtn(shopIcon, Material.GOLD_INGOT, active.label + "屋で新しいギアを買う",
                NamedTextColor.GOLD, List.of("コインで購入したギアをここで着替えられます！")));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.55f, 1.3f);
    }

    // ------------------------------------------------------------------
    // SCREEN 3: Lobby Match Selector (Screenshots 3, 4, 5!)
    // ------------------------------------------------------------------

    public void openLobbyMatch(Player player, PrivateMatchManager.MatchMode selected) {
        if (checkNotPlaying(player)) return;
        PrivateMatchManager.MatchMode mode = selected == null ? PrivateMatchManager.MatchMode.REGULAR : selected;
        boolean useFont = useCustomFont(player);
        EconomyManager.Wallet w = plugin.economy().wallet(player);
        RankManager.Record rec = plugin.ranks().record(player);

        Component title = Component.empty().font(CustomHud.DEFAULT_FONT)
                .append(Component.text("ロビーメニュー  ", NamedTextColor.AQUA, TextDecoration.BOLD).font(CustomHud.DEFAULT_FONT))
                .append(Component.text("[" + mode.displayName() + "]", mode.color(), TextDecoration.BOLD).font(CustomHud.DEFAULT_FONT));

        MenuHolder holder = new MenuHolder(Screen.LOBBY_MATCH, XTab.MAP, CustomizeTab.WEAPON, null,
                mode, 0, List.of(), List.of(), List.of());
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.inventory = inv;

        fillDarkBoard(inv);

        // Row 0: Match-Friends tabs on left + Top-Right Status Bar
        inv.setItem(0, iconBtn("mode_regular", Material.PURPLE_CONCRETE, "▶ マッチ", NamedTextColor.LIGHT_PURPLE, List.of("マッチモード選択")));
        inv.setItem(1, iconBtn("friends", Material.PLAYER_HEAD, "フレンド (" + plugin.friends().onlineFriendCount(player.getUniqueId()) + ")",
                NamedTextColor.AQUA, List.of("フレンド一覧・合流・申請")));
        inv.setItem(2, iconBtn("mode_private", Material.MAGENTA_CONCRETE, "プライベート部屋", NamedTextColor.LIGHT_PURPLE,
                List.of(plugin.privateMatches().roomOf(player.getUniqueId()) != null
                        ? "参加中の部屋を開く" : "新しいプライベート部屋を作成")));
        inv.setItem(6, iconBtn("catalog", Material.EXPERIENCE_BOTTLE, "ランク " + rec.rankLabel() + "  /  カタログ Lv." + w.catalogLevel,
                NamedTextColor.GREEN, List.of(
                        "ランクEXP: " + rec.exp + " / " + rec.expNeededForNextLevel(),
                        "カタログ: " + w.catalogExp + " / " + EconomyManager.CATALOG_EXP_PER_LEVEL + " pt")));
        inv.setItem(7, iconBtn("status_hud", Material.SUNFLOWER, "コイン " + String.format(Locale.ROOT, "%07d", w.coins)
                        + "G  /  ウデマエ " + rec.udemae.displayName(),
                NamedTextColor.GOLD, List.of(
                        "ブキチケット: " + w.weaponTickets + " 枚",
                        "ウデマエP: " + rec.udemaePoints + "/" + rec.udemae.pointsToNext() + "p")));
        inv.setItem(8, iconBtn("close", Material.BARRIER, "とじる", NamedTextColor.RED, List.of("メニューを閉じます")));

        // Left Neon Mode Cards
        placeModeCard(inv, 10, PrivateMatchManager.MatchMode.REGULAR, mode == PrivateMatchManager.MatchMode.REGULAR,
                "mode_regular", Material.LIME_CONCRETE, Material.GREEN_STAINED_GLASS_PANE,
                List.of("世界中のプレイヤーとナワバリバトル！", "3分間でステージを多く塗ったチームが勝利",
                        "※ウデマエは変動しません（ランク・コイン・カタログ獲得）"));
        placeModeCard(inv, 19, PrivateMatchManager.MatchMode.ANARCHY, mode == PrivateMatchManager.MatchMode.ANARCHY,
                "mode_anarchy", Material.ORANGE_CONCRETE, Material.ORANGE_STAINED_GLASS_PANE,
                List.of("ガチなやつらとエクストリームバトル！", "★ ウデマエ (C-〜S+50) ＆ 昇格戦が変動！",
                        "現在ウデマエ: " + rec.udemae.displayName()));
        placeModeCard(inv, 28, PrivateMatchManager.MatchMode.PRIVATE, mode == PrivateMatchManager.MatchMode.PRIVATE,
                "mode_private", Material.MAGENTA_CONCRETE, Material.PURPLE_STAINED_GLASS_PANE,
                List.of("フレンドであつまって自由にバトル！", "ルール／ステージ／インクカラー／チームを自由設定",
                        "現在の公開部屋数: " + plugin.privateMatches().rooms().size() + " 部屋"));

        // Center: Equipped 3D Weapon character preview
        inv.setItem(22, plugin.weapons().icon(plugin.loadouts().loadout(player).weapon(), true));

        // Right Black Info Box: Rule + Stage + Big Join Button
        Stage st = plugin.stages().selected();
        String stName = st == null ? "組み込みアリーナ" : st.name();
        RuleType curRule = plugin.games().queueRule();
        inv.setItem(15, iconBtn("tab_stage", Material.BLACK_CONCRETE,
                "ルール: " + curRule.displayName() + " (クリックで切替)", curRule.color(), List.of(
                curRule.description(),
                "ステージ: " + stName,
                "待機中: " + plugin.games().queueSize() + "/" + plugin.settings().maxPlayers + " 人",
                "インクカラー: " + GameTeam.activePalette().displayName())));

        // Row 4 (slots 37..42): Direct 1-click selector for all 6 Splatoon 3 rules!
        RuleType[] allRules = RuleType.values();
        for (int i = 0; i < allRules.length && i < 6; i++) {
            RuleType r = allRules[i];
            boolean sel = r == curRule;
            inv.setItem(37 + i, iconBtn(
                    r.isAnarchyObjective() ? "mode_anarchy" : (r.isTricolor() ? "mode_private" : "mode_regular"),
                    sel ? Material.LIME_CONCRETE : Material.GRAY_CONCRETE,
                    (sel ? "▶ " : "") + r.displayName(),
                    sel ? r.color() : NamedTextColor.GRAY,
                    List.of(r.description(), "制限時間: " + r.durationSeconds() + "秒",
                            sel ? "選択中のルール" : "クリックで選択")));
        }

        String actionLabel = switch (mode) {
            case REGULAR -> "▶ レギュラーマッチに参加！";
            case ANARCHY -> "▶ バンカラマッチに参加！";
            case PRIVATE -> plugin.privateMatches().roomOf(player.getUniqueId()) != null
                    ? "▶ 参加中のプライベート部屋へ！"
                    : "▶ プライベートマッチ部屋を作成！";
        };
        inv.setItem(24, iconBtn("room_start",
                mode == PrivateMatchManager.MatchMode.REGULAR ? Material.LIME_WOOL
                        : (mode == PrivateMatchManager.MatchMode.ANARCHY ? Material.ORANGE_WOOL : Material.MAGENTA_WOOL),
                actionLabel, mode.color(),
                List.of("クリックで即座に実行！")));

        // Row 5: Bottom bar
        inv.setItem(45, iconBtn("arrow_prev", Material.ARROW, "もどる (メニューへ)", NamedTextColor.WHITE, List.of("メニューへ戻る")));
        inv.setItem(47, iconBtn("mode_regular", mode != PrivateMatchManager.MatchMode.PRIVATE ? Material.WHITE_CONCRETE : Material.GRAY_CONCRETE,
                "ひとりで (レギュラー/バンカラ)", NamedTextColor.GREEN, List.of("ソロ・ランダムマッチを選択")));
        inv.setItem(48, iconBtn("mode_private", mode == PrivateMatchManager.MatchMode.PRIVATE ? Material.MAGENTA_CONCRETE : Material.GRAY_CONCRETE,
                "フレンドと (プライベートマッチ)", NamedTextColor.LIGHT_PURPLE, List.of("フレンドと一緒にプライベートマッチ！")));
        inv.setItem(53, iconBtn("customize", Material.NETHER_STAR, "カスタマイズ", NamedTextColor.YELLOW, List.of("ブキ・ギアを変更")));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.55f, 1.3f);
    }

    private void placeModeCard(Inventory inv, int startSlot, PrivateMatchManager.MatchMode mode, boolean selected,
                               String menuIconId, Material activeMat, Material inactiveMat, List<String> lore) {
        String title = (selected ? "▶ " : "") + mode.displayName();
        List<String> fullLore = new ArrayList<>(lore);
        fullLore.add(selected ? "★ もう一度クリックで参加／作成！" : "クリックで選択");
        ItemStack card = iconBtn(menuIconId, selected ? activeMat : inactiveMat, title, mode.color(), fullLore);
        if (selected) {
            ItemMeta m = card.getItemMeta();
            if (m != null) {
                m.setEnchantmentGlintOverride(true);
                card.setItemMeta(m);
            }
        }
        inv.setItem(startSlot, card);
        inv.setItem(startSlot + 1, card);
    }

    // ------------------------------------------------------------------
    // SCREEN 4: Private Match Room (Alpha vs Bravo + Host Settings + Friend Invite)
    // ------------------------------------------------------------------

    public void openPrivateRoom(Player player) {
        if (checkNotPlaying(player)) return;
        PrivateMatchManager pm = plugin.privateMatches();
        PrivateMatchManager.Room room = pm.roomOf(player.getUniqueId());
        if (room == null) {
            room = pm.createRoom(player);
            if (room == null) return;
        }
        boolean isHost = room.isHost(player.getUniqueId());
        Component title = Component.text("プライベートマッチ [" + room.hostName + "の部屋 "
                        + room.members.size() + "/" + room.maxPlayers + "]",
                NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD).font(CustomHud.DEFAULT_FONT);

        MenuHolder holder = new MenuHolder(Screen.PRIVATE_ROOM, XTab.MAP, CustomizeTab.WEAPON, null,
                PrivateMatchManager.MatchMode.PRIVATE, 0, List.of(), List.of(), List.of());
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.inventory = inv;
        fillDarkBoard(inv);

        // Row 0: Host Settings Bar
        String stageDisp = room.stageName == null ? "現在のアリーナ" : room.stageName;
        InkPalette pal = InkPalette.byId(room.inkPalette);
        String palDisp = pal == null ? "ランダム" : pal.displayName();
        inv.setItem(0, iconBtn("arrow_prev", Material.ARROW, "◀ 戻る", NamedTextColor.WHITE, List.of("ロビーメニューへ")));
        inv.setItem(2, iconBtn("tab_stage", Material.FILLED_MAP, "ステージ: " + stageDisp, NamedTextColor.AQUA,
                List.of(isHost ? "クリックで登録ステージを切替！" : "ホストのみ変更可能")));
        inv.setItem(3, iconBtn("ink_palette", Material.MAGENTA_DYE, "インクカラー: " + palDisp, NamedTextColor.LIGHT_PURPLE,
                List.of(isHost ? "クリックで全15ペア/ランダムを切替！" : "ホストのみ変更可能")));
        inv.setItem(4, iconBtn(room.friendsOnly ? "room_privacy_friends" : "room_privacy_open",
                room.friendsOnly ? Material.IRON_DOOR : Material.OAK_DOOR,
                "参加範囲: " + (room.friendsOnly ? "フレンド＆招待限定" : "全員参加OK"),
                room.friendsOnly ? NamedTextColor.YELLOW : NamedTextColor.GREEN,
                List.of(isHost ? "クリックで切替" : "ホストのみ変更可能")));
        inv.setItem(6, iconBtn("invite", Material.BELL, "★ フレンドを招待する", NamedTextColor.YELLOW,
                List.of("オンラインのフレンド／プレイヤーを部屋に招待！")));
        inv.setItem(8, iconBtn("room_leave", Material.RED_CONCRETE, isHost ? "部屋を解散／退出" : "部屋から退出", NamedTextColor.RED,
                List.of("クリックでプライベート部屋から退出")));

        // Team Headers
        inv.setItem(10, iconBtn("team_alpha", Material.ORANGE_CONCRETE, "▶ アルファチーム (" + room.countTeam(GameTeam.ORANGE) + "/4)",
                NamedTextColor.GOLD, List.of("クリックでアルファチームへ移動！")));
        inv.setItem(13, iconBtn("team_auto", Material.GRAY_CONCRETE, "おまかせチーム", NamedTextColor.GRAY,
                List.of("クリックで自動バランス振り分けへ")));
        inv.setItem(16, iconBtn("team_bravo", Material.LIGHT_BLUE_CONCRETE, "▶ ブラボーチーム (" + room.countTeam(GameTeam.BLUE) + "/4)",
                NamedTextColor.AQUA, List.of("クリックでブラボーチームへ移動！")));

        // Place Member Heads in Alpha (slots 19,20,28,29), Auto (22,31), Bravo (24,25,33,34)
        int[] alphaSlots = {19, 20, 28, 29};
        int[] bravoSlots = {24, 25, 33, 34};
        int[] autoSlots = {22, 31};
        int ai = 0, bi = 0, ui = 0;
        for (Map.Entry<UUID, GameTeam> e : room.members.entrySet()) {
            UUID u = e.getKey();
            String name = plugin.friends().knownName(u);
            boolean hostFlag = room.isHost(u);
            ItemStack head = playerHead(u, (hostFlag ? "[ホスト] " : "") + name,
                    e.getValue() == GameTeam.ORANGE ? NamedTextColor.GOLD
                            : (e.getValue() == GameTeam.BLUE ? NamedTextColor.AQUA : NamedTextColor.GRAY),
                    List.of(hostFlag ? "部屋ホスト" : "メンバー"));
            if (e.getValue() == GameTeam.ORANGE && ai < alphaSlots.length) {
                inv.setItem(alphaSlots[ai++], head);
            } else if (e.getValue() == GameTeam.BLUE && bi < bravoSlots.length) {
                inv.setItem(bravoSlots[bi++], head);
            } else if (ui < autoSlots.length) {
                inv.setItem(autoSlots[ui++], head);
            }
        }

        // Row 5: Start Button (Host) & Customize
        inv.setItem(45, iconBtn("customize", Material.NETHER_STAR, "カスタマイズ", NamedTextColor.YELLOW, List.of("ブキ・ギアを変更")));
        inv.setItem(49, isHost
                ? iconBtn("room_start", Material.EMERALD_BLOCK, "▶ プライベートマッチ開始！ (" + room.members.size() + "人)",
                NamedTextColor.GREEN, List.of("クリックで現在のチーム・ステージで試合開始！", "（1人でもテスト開始可能）"))
                : iconBtn("refresh", Material.CLOCK, "ホスト (" + room.hostName + ") の開始待ち...", NamedTextColor.GRAY,
                List.of("チームを選んでお待ちください")));
        inv.setItem(53, iconBtn("refresh", Material.LIME_DYE, "表示を更新", NamedTextColor.AQUA, List.of("メンバー一覧を最新に更新")));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.55f, 1.3f);
    }

    // ------------------------------------------------------------------
    // SCREEN 5: Friends List / Add Friend / Invite Picker
    // ------------------------------------------------------------------

    public void openFriends(Player player, int page) {
        if (checkNotPlaying(player)) return;
        FriendManager fm = plugin.friends();
        List<UUID> ordered = new ArrayList<>();
        Set<UUID> incoming = fm.incomingOf(player.getUniqueId());
        ordered.addAll(incoming); // Incoming requests first!
        List<UUID> onlineFriends = new ArrayList<>();
        List<UUID> offlineFriends = new ArrayList<>();
        for (UUID f : fm.friendsOf(player.getUniqueId())) {
            Player op = Bukkit.getPlayer(f);
            if (op != null && op.isOnline()) onlineFriends.add(f);
            else offlineFriends.add(f);
        }
        ordered.addAll(onlineFriends);
        ordered.addAll(offlineFriends);

        int perPage = LIST_GRID.length;
        int totalPages = Math.max(1, (ordered.size() + perPage - 1) / perPage);
        int safePage = Math.max(0, Math.min(totalPages - 1, page));

        Component title = Component.text("フレンド (" + onlineFriends.size() + "/"
                        + fm.friendsOf(player.getUniqueId()).size() + " オンライン)",
                NamedTextColor.AQUA, TextDecoration.BOLD).font(CustomHud.DEFAULT_FONT);
        MenuHolder holder = new MenuHolder(Screen.FRIENDS, XTab.MAP, CustomizeTab.WEAPON, null,
                PrivateMatchManager.MatchMode.PRIVATE, safePage, List.of(), List.of(), ordered);
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.inventory = inv;
        fillDarkBoard(inv);

        inv.setItem(0, iconBtn("arrow_prev", Material.ARROW, "◀ 戻る", NamedTextColor.WHITE, List.of("メニューへ戻る")));
        inv.setItem(4, iconBtn("friends", Material.PLAYER_HEAD, "フレンド管理", NamedTextColor.AQUA, List.of(
                "フレンド数: " + fm.friendsOf(player.getUniqueId()).size() + " 人",
                "受信中の申請: " + incoming.size() + " 件",
                "プライベート部屋にいるフレンドをクリックで即合流！")));
        inv.setItem(8, iconBtn("friend_add", Material.EMERALD, "+ フレンドを追加する", NamedTextColor.GREEN,
                List.of("オンラインプレイヤーを選んでフレンド申請！")));

        int start = safePage * perPage;
        for (int i = 0; i < perPage && start + i < ordered.size(); i++) {
            UUID target = ordered.get(start + i);
            String name = fm.knownName(target);
            if (incoming.contains(target)) {
                inv.setItem(LIST_GRID[i], playerHead(target, "★ [申請] " + name, NamedTextColor.YELLOW, List.of(
                        "フレンド申請が届いています！",
                        "左クリック: 承認する",
                        "右クリック: 拒否する")));
            } else {
                String act = fm.activityLabel(target);
                boolean online = !act.equals("オフライン");
                PrivateMatchManager.Room fRoom = plugin.privateMatches().roomOf(target);
                List<String> lore = new ArrayList<>();
                lore.add("状態: " + act);
                if (fRoom != null) {
                    lore.add("★ 左クリック: " + fRoom.hostName + " のプライベート部屋に合流！");
                } else if (online) {
                    lore.add("左クリック: プライベートマッチへ招待");
                }
                lore.add("Shift+右クリック: フレンド解除");
                inv.setItem(LIST_GRID[i], playerHead(target, (online ? "● " : "○ ") + name,
                        fRoom != null ? NamedTextColor.LIGHT_PURPLE : (online ? NamedTextColor.GREEN : NamedTextColor.GRAY),
                        lore));
            }
        }
        if (ordered.isEmpty()) {
            inv.setItem(22, btn(Material.PAPER, "まだフレンドがいません", NamedTextColor.GRAY,
                    List.of("右上の「+ フレンドを追加する」または", "/splatoon friend add <名前> で申請しよう！")));
        }

        inv.setItem(45, iconBtn("arrow_prev", Material.ARROW, "もどる", NamedTextColor.WHITE, List.of("メニューへ戻る")));
        if (safePage > 0) inv.setItem(48, iconBtn("arrow_prev", Material.YELLOW_STAINED_GLASS_PANE, "◀ 前のページ", NamedTextColor.YELLOW, List.of()));
        if (safePage + 1 < totalPages) inv.setItem(50, iconBtn("arrow_next", Material.YELLOW_STAINED_GLASS_PANE, "次のページ ▶", NamedTextColor.YELLOW, List.of()));
        inv.setItem(53, iconBtn("mode_private", Material.MAGENTA_CONCRETE, "プライベート部屋を開く", NamedTextColor.LIGHT_PURPLE, List.of("部屋を作成／確認")));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.55f, 1.3f);
    }

    public void openPlayerPicker(Player player, boolean inviteMode) {
        if (checkNotPlaying(player)) return;
        List<UUID> candidates = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getUniqueId().equals(player.getUniqueId())) continue;
            if (!inviteMode && plugin.friends().areFriends(player.getUniqueId(), p.getUniqueId())) continue;
            candidates.add(p.getUniqueId());
        }
        Component title = Component.text(inviteMode ? "プライベートマッチに招待" : "フレンド申請を送る",
                inviteMode ? NamedTextColor.LIGHT_PURPLE : NamedTextColor.GREEN, TextDecoration.BOLD)
                .font(CustomHud.DEFAULT_FONT);
        MenuHolder holder = new MenuHolder(inviteMode ? Screen.INVITE_PICKER : Screen.FRIEND_ADD,
                XTab.MAP, CustomizeTab.WEAPON, null, PrivateMatchManager.MatchMode.PRIVATE,
                0, List.of(), List.of(), candidates);
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.inventory = inv;
        fillDarkBoard(inv);

        inv.setItem(0, iconBtn("arrow_prev", Material.ARROW, "◀ 戻る", NamedTextColor.WHITE, List.of()));
        for (int i = 0; i < LIST_GRID.length && i < candidates.size(); i++) {
            UUID u = candidates.get(i);
            String name = plugin.friends().knownName(u);
            boolean isFriend = plugin.friends().areFriends(player.getUniqueId(), u);
            inv.setItem(LIST_GRID[i], playerHead(u, (isFriend ? "★ " : "") + name,
                    isFriend ? NamedTextColor.AQUA : NamedTextColor.YELLOW,
                    List.of(inviteMode ? "クリックでプライベート部屋へ招待！" : "クリックでフレンド申請を送る！")));
        }
        if (candidates.isEmpty()) {
            inv.setItem(22, iconBtn("close", Material.BARRIER, "対象のオンラインプレイヤーがいません", NamedTextColor.GRAY, List.of()));
        }
        inv.setItem(45, iconBtn("arrow_prev", Material.ARROW, "もどる", NamedTextColor.WHITE, List.of()));
        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.55f, 1.3f);
    }

    // ------------------------------------------------------------------
    // SCREEN 6: First-Join / Options Species Picker (イカ vs タコ)
    // ------------------------------------------------------------------

    public void openSpeciesPicker(Player player, boolean firstJoin) {
        if (checkNotPlaying(player)) return;
        if (canUseBedrockForm(player)) {
            List<CrossPlatformUi.MenuButton> btns = List.of(
                    new CrossPlatformUi.MenuButton("イカ (インクリング) にする！", NamedTextColor.GOLD,
                            "3D イカモデルでプレイ", beIcon("species_squid"),
                            p -> applyChosenSpecies(p, PlayerSpecies.SQUID, firstJoin)),
                    new CrossPlatformUi.MenuButton("タコ (オクタリング) にする！", NamedTextColor.LIGHT_PURPLE,
                            "3D タコモデルでプレイ", beIcon("species_octo"),
                            p -> applyChosenSpecies(p, PlayerSpecies.OCTO, firstJoin)));
            CrossPlatformUi.MenuScreen screen = new CrossPlatformUi.MenuScreen(
                    firstJoin ? "初参加設定：イカ？ タコ？ を選ぼう！" : "種族選択：イカ / タコ",
                    NamedTextColor.YELLOW,
                    List.of("試合や広場で変身する種族を選んでください。",
                            "あとからメニューの「種族変更」でいつでも変更できます！"),
                    null, null, 2, btns, firstJoin ? null : "もどる",
                    firstJoin ? p -> {
                        if (!plugin.economy().hasChosenSpecies(p)) {
                            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                                if (p.isOnline() && !plugin.economy().hasChosenSpecies(p)) {
                                    openSpeciesPicker(p, true);
                                }
                            }, 5L);
                        }
                    } : p -> openXMenu(p),
                    null);
            plugin.ui().engine().openMenu(player, screen);
            return;
        }
        PlayerSpecies current = plugin.economy().species(player);
        Component title = Component.text(
                firstJoin ? "初参加設定：イカ？ タコ？ を選ぼう！" : "種族選択：イカ / タコ",
                NamedTextColor.YELLOW, TextDecoration.BOLD).font(CustomHud.DEFAULT_FONT);

        MenuHolder holder = new MenuHolder(Screen.SPECIES_PICKER, XTab.OPTION, CustomizeTab.WEAPON, null,
                PrivateMatchManager.MatchMode.REGULAR, 0, List.of(), List.of(), List.of(), firstJoin);
        Inventory inv = Bukkit.createInventory(holder, 27, title);
        holder.inventory = inv;

        ItemStack dark = pane(Material.BLACK_STAINED_GLASS_PANE, " ");
        ItemStack orangeGlass = pane(Material.ORANGE_STAINED_GLASS_PANE, " ");
        ItemStack magentaGlass = pane(Material.MAGENTA_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 27; i++) {
            int col = i % 9;
            if (i < 9 || i >= 18) inv.setItem(i, dark);
            else if (col <= 3) inv.setItem(i, orangeGlass);
            else if (col >= 5) inv.setItem(i, magentaGlass);
            else inv.setItem(i, dark);
        }

        // Left: Inkling (イカ) — 3D preview + emblem button
        ItemStack squidPreview = plugin.weapons().createSwimModel(InkColor.ORANGE, PlayerSpecies.SQUID);
        ItemMeta sm = squidPreview.getItemMeta();
        if (sm != null) {
            sm.displayName(Component.text("イカ (インクリング)", NamedTextColor.GOLD, TextDecoration.BOLD)
                    .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
            sm.lore(List.of(
                    Component.text("シャープなフォルムの王道インクリング！", NamedTextColor.GRAY).font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false),
                    Component.text("クリックで「イカ」に決定！", NamedTextColor.YELLOW, TextDecoration.BOLD).font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false)));
            squidPreview.setItemMeta(sm);
        }
        inv.setItem(10, squidPreview);
        ItemStack squidBtn = iconBtn("species_squid", Material.ORANGE_CONCRETE,
                "▶ イカ (インクリング) にする！", NamedTextColor.GOLD,
                List.of("試合・広場で「3D イカ」に変身します！",
                        (!firstJoin && current == PlayerSpecies.SQUID) ? "★ 現在選択中" : "クリックで決定！"));
        if (!firstJoin && current == PlayerSpecies.SQUID) {
            ItemMeta m = squidBtn.getItemMeta();
            if (m != null) { m.setEnchantmentGlintOverride(true); squidBtn.setItemMeta(m); }
        }
        inv.setItem(11, squidBtn);

        // Center info card
        inv.setItem(13, iconBtn("customize", Material.NETHER_STAR,
                firstJoin ? "ようこそスプラトゥーンへ！" : "種族を切り替えよう！", NamedTextColor.YELLOW,
                List.of("左の「イカ」か右の「タコ」を選んでください",
                        "選んだ種族はあとからメニューの",
                        "「オプション」でいつでも変更できます！")));

        // Right: Octoling (タコ) — emblem button + 3D preview
        ItemStack octoBtn = iconBtn("species_octo", Material.MAGENTA_CONCRETE,
                "▶ タコ (オクタリング) にする！", NamedTextColor.LIGHT_PURPLE,
                List.of("試合・広場で「3D タコ」に変身します！",
                        (!firstJoin && current == PlayerSpecies.OCTO) ? "★ 現在選択中" : "クリックで決定！"));
        if (!firstJoin && current == PlayerSpecies.OCTO) {
            ItemMeta m = octoBtn.getItemMeta();
            if (m != null) { m.setEnchantmentGlintOverride(true); octoBtn.setItemMeta(m); }
        }
        inv.setItem(15, octoBtn);
        ItemStack octoPreview = plugin.weapons().createSwimModel(InkColor.MAGENTA, PlayerSpecies.OCTO);
        ItemMeta om = octoPreview.getItemMeta();
        if (om != null) {
            om.displayName(Component.text("タコ (オクタリング)", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD)
                    .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
            om.lore(List.of(
                    Component.text("丸いフォルム＆くるんとした触手のオクタリング！", NamedTextColor.GRAY).font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false),
                    Component.text("クリックで「タコ」に決定！", NamedTextColor.YELLOW, TextDecoration.BOLD).font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false)));
            octoPreview.setItemMeta(om);
        }
        inv.setItem(16, octoPreview);

        if (!firstJoin) {
            inv.setItem(18, iconBtn("arrow_prev", Material.ARROW, "◀ もどる", NamedTextColor.WHITE, List.of("オプションタブへ戻る")));
        }

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.25f);
    }

    // ------------------------------------------------------------------
    // Click Dispatcher
    // ------------------------------------------------------------------

    public void handleClick(Player player, MenuHolder holder, InventoryClickEvent event) {
        int slot = event.getRawSlot();
        int maxSize = holder.inventory == null ? 54 : holder.inventory.getSize();
        if (slot < 0 || slot >= maxSize) return;
        switch (holder.screen) {
            case XMENU -> handleXMenuClick(player, holder, slot);
            case CUSTOMIZE -> handleCustomizeClick(player, holder, slot, event);
            case LOBBY_MATCH -> handleLobbyMatchClick(player, holder, slot);
            case PRIVATE_ROOM -> handlePrivateRoomClick(player, slot);
            case FRIENDS -> handleFriendsClick(player, holder, slot, event);
            case FRIEND_ADD -> handlePickerClick(player, holder, slot, false);
            case INVITE_PICKER -> handlePickerClick(player, holder, slot, true);
            case SPECIES_PICKER -> handleSpeciesPickerClick(player, holder, slot);
        }
    }

    private void handleSpeciesPickerClick(Player player, MenuHolder holder, int slot) {
        if (!holder.firstJoin && slot == 18) {
            openXMenu(player, XTab.OPTION);
            return;
        }
        PlayerSpecies chosen = null;
        if (slot == 10 || slot == 11) chosen = PlayerSpecies.SQUID;
        else if (slot == 15 || slot == 16) chosen = PlayerSpecies.OCTO;
        if (chosen == null) return;
        applyChosenSpecies(player, chosen, holder.firstJoin);
    }

    private void applyChosenSpecies(Player player, PlayerSpecies chosen, boolean firstJoin) {
        plugin.economy().setSpecies(player, chosen);
        player.closeInventory();
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_SPLASH, 0.8f, 1.4f);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.5f);
        org.bukkit.Color pColor = chosen == PlayerSpecies.SQUID
                ? InkColor.ORANGE.bukkitColor() : InkColor.MAGENTA.bukkitColor();
        player.getWorld().spawnParticle(org.bukkit.Particle.DUST,
                player.getLocation().clone().add(0, 1.0, 0), 28, 0.45, 0.45, 0.45, 0,
                new org.bukkit.Particle.DustOptions(pColor, 1.4f));
        String spLabel = useCustomFont(player)
                ? (chosen.emoji() + " " + chosen.displayName())
                : chosen.displayName();
        player.sendMessage(Text.success("種族を「" + spLabel
                + " (" + chosen.fullName() + ")」に決定しました！"));
        if (firstJoin) {
            player.sendMessage(Text.info("※ あとからメニューの「オプション」でいつでも変更できます！"));
        } else if (!canUseBedrockForm(player)) {
            openXMenu(player, XTab.OPTION);
        }
    }

    private void handleXMenuClick(Player player, MenuHolder holder, int slot) {
        if (slot == 8 || slot == 45) { player.closeInventory(); return; }
        if (slot == 0) { openXMenu(player, holder.xTab.prev()); return; }
        if (slot == 5) { openXMenu(player, holder.xTab.next()); return; }
        if (slot >= 1 && slot <= 4) { openXMenu(player, XTab.values()[slot - 1]); return; }
        if (slot == 47 || (holder.xTab == XTab.MAP && slot == 16)) { openFriends(player, 0); return; }
        if (slot == 49) { openCustomize(player, CustomizeTab.WEAPON, null, 0); return; }
        if (slot == 51) { openPrivateRoom(player); return; }
        if (slot == 53) { openLobbyMatch(player, PrivateMatchManager.MatchMode.REGULAR); return; }

        if (holder.xTab == XTab.MAP) {
            if (slot == 10) {
                player.closeInventory();
                org.bukkit.Location dst = plugin.settings().lobby();
                if (dst == null) dst = plugin.fallbackHub();
                player.teleport(dst);
                player.sendMessage(Text.success("ロビーへワープしました！"));
            } else if (slot == 19) {
                player.closeInventory();
                org.bukkit.Location dst = plugin.settings().plaza();
                if (dst == null) {
                    player.sendMessage(Text.error("広場のスポーンが未設定です。/spl setplaza で設定してください。"));
                    return;
                }
                player.teleport(dst);
                player.sendMessage(Text.success("広場へ移動しました！"));
            } else if (slot == 28) {
                openLobbyMatch(player, PrivateMatchManager.MatchMode.REGULAR);
            } else if (slot == 37) {
                openPrivateRoom(player);
            } else if (slot == 12) {
                plugin.warpToShop(player, ShopGuiManager.ShopKind.WEAPON);
            } else if (slot == 21) {
                plugin.warpToShop(player, ShopGuiManager.ShopKind.HEAD);
            } else if (slot == 30) {
                plugin.warpToShop(player, ShopGuiManager.ShopKind.CLOTHING);
            } else if (slot == 39) {
                plugin.warpToShop(player, ShopGuiManager.ShopKind.SHOES);
            } else if (slot == 15) {
                openXMenu(player, XTab.STAGE);
            } else if (slot == 24) {
                openCustomize(player, CustomizeTab.WEAPON, null, 0);
            } else if (slot == 33) {
                plugin.panels().openRanking(player, RankManager.LeaderboardKind.UDEMAE);
            }
        } else if (holder.xTab == XTab.PLAYER) {
            if (slot == 28) {
                openSpeciesPicker(player, false);
            }
        } else if (holder.xTab == XTab.OPTION) {
            if (slot == 19) {
                openSpeciesPicker(player, false);
            } else if (slot == 21) {
                EconomyManager.Wallet w = plugin.economy().wallet(player);
                w.hubHud = !w.hubHud;
                plugin.economy().save();
                openXMenu(player, XTab.OPTION);
            } else if (slot == 23) {
                player.closeInventory();
                plugin.resourcePacks().sendToPlayer(player);
            } else if (slot == 25) {
                player.closeInventory();
                plugin.lobby().togglePracticeWeapon(player);
            } else if (slot == 31 && player.hasPermission("splatoon.admin")) {
                plugin.panels().openAdmin(player);
            }
        }
    }

    private void handleCustomizeClick(Player player, MenuHolder holder, int slot, InventoryClickEvent event) {
        if (slot == 45) { openXMenu(player, XTab.MAP); return; }
        if (slot == 47) { openCustomize(player, CustomizeTab.WEAPON, null, 0); return; }
        if (slot == 48) { openCustomize(player, CustomizeTab.HEAD, null, 0); return; }
        if (slot == 49) { openCustomize(player, CustomizeTab.CLOTHING, null, 0); return; }
        if (slot == 50) { openCustomize(player, CustomizeTab.SHOES, null, 0); return; }
        if (slot == 51) {
            int next = (plugin.loadouts().activeSet(player) + 1) % LoadoutManager.SET_COUNT;
            plugin.loadouts().setActiveSet(player, next);
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.5f);
            openCustomize(player, holder.custTab, holder.weaponCategory, holder.page);
            return;
        }
        if (slot == 53) {
            if (holder.custTab == CustomizeTab.WEAPON) {
                if (event.isRightClick()) {
                    plugin.warpToShop(player, ShopGuiManager.ShopKind.WEAPON);
                    return;
                }
                WeaponCategory[] cats = WeaponCategory.values();
                WeaponCategory nextCat = holder.weaponCategory == null ? cats[0]
                        : (holder.weaponCategory.ordinal() + 1 < cats.length ? cats[holder.weaponCategory.ordinal() + 1] : null);
                openCustomize(player, CustomizeTab.WEAPON, nextCat, 0);
            } else {
                ShopGuiManager.ShopKind sk = switch (holder.custTab) {
                    case HEAD -> ShopGuiManager.ShopKind.HEAD;
                    case CLOTHING -> ShopGuiManager.ShopKind.CLOTHING;
                    default -> ShopGuiManager.ShopKind.SHOES;
                };
                plugin.warpToShop(player, sk);
            }
            return;
        }
        int step = event.isShiftClick() ? 5 : 1;
        if (slot == 37 && holder.page > 0) {
            openCustomize(player, holder.custTab, holder.weaponCategory, Math.max(0, holder.page - step));
            return;
        }
        if (slot == 40) {
            openCustomize(player, holder.custTab, holder.weaponCategory, holder.page + step);
            return;
        }
        for (int i = 0; i < CUSTOMIZE_GRID.length; i++) {
            if (slot == CUSTOMIZE_GRID[i]) {
                int idx = holder.page * CUSTOMIZE_GRID.length + i;
                if (holder.custTab == CustomizeTab.WEAPON) {
                    if (idx < holder.weapons.size()) {
                        WeaponType chosen = holder.weapons.get(idx);
                        if (plugin.loadouts().setWeapon(player, chosen)) {
                            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.6f);
                            player.sendActionBar(Component.text("ブキ装備: " + chosen.displayName(), NamedTextColor.YELLOW));
                        }
                        openCustomize(player, holder.custTab, holder.weaponCategory, holder.page);
                    }
                } else {
                    if (idx < holder.gears.size()) {
                        GearItem chosen = holder.gears.get(idx);
                        plugin.economy().equipGear(player, chosen);
                        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.75f, 1.4f);
                        player.sendActionBar(Component.text("ギア装備: " + chosen.displayName(), NamedTextColor.GREEN));
                        openCustomize(player, holder.custTab, holder.weaponCategory, holder.page);
                    }
                }
                return;
            }
        }
    }

    private void handleLobbyMatchClick(Player player, MenuHolder holder, int slot) {
        if (slot == 8) { player.closeInventory(); return; }
        if (slot == 45) { openXMenu(player, XTab.MAP); return; }
        if (slot == 1) { openFriends(player, 0); return; }
        if (slot == 2) { openPrivateRoom(player); return; }
        if (slot == 53 || slot == 22) { openCustomize(player, CustomizeTab.WEAPON, null, 0); return; }
        if (slot == 47) { openLobbyMatch(player, PrivateMatchManager.MatchMode.REGULAR); return; }
        if (slot == 48) { openLobbyMatch(player, PrivateMatchManager.MatchMode.PRIVATE); return; }

        if (slot == 15) {
            RuleType next = plugin.games().queueRule().next();
            plugin.games().setQueueRule(next);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.4f);
            player.sendActionBar(Component.text("ルール変更: " + next.displayName(), next.color(), TextDecoration.BOLD));
            openLobbyMatch(player, holder.selectedMode);
            return;
        }
        if (slot >= 37 && slot <= 42) {
            int idx = slot - 37;
            RuleType[] allRules = RuleType.values();
            if (idx < allRules.length) {
                RuleType chosen = allRules[idx];
                plugin.games().setQueueRule(chosen);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.5f);
                player.sendActionBar(Component.text("ルール選択: " + chosen.displayName(), chosen.color(), TextDecoration.BOLD));
                openLobbyMatch(player, chosen.isAnarchyObjective()
                        ? PrivateMatchManager.MatchMode.ANARCHY
                        : PrivateMatchManager.MatchMode.REGULAR);
            }
            return;
        }
        if (slot == 10 || slot == 11) {
            if (holder.selectedMode == PrivateMatchManager.MatchMode.REGULAR) {
                player.closeInventory();
                plugin.games().join(player, PrivateMatchManager.MatchMode.REGULAR);
            } else {
                openLobbyMatch(player, PrivateMatchManager.MatchMode.REGULAR);
            }
            return;
        }
        if (slot == 19 || slot == 20) {
            if (holder.selectedMode == PrivateMatchManager.MatchMode.ANARCHY) {
                player.closeInventory();
                plugin.games().join(player, PrivateMatchManager.MatchMode.ANARCHY);
            } else {
                openLobbyMatch(player, PrivateMatchManager.MatchMode.ANARCHY);
            }
            return;
        }
        if (slot == 28 || slot == 29) {
            if (holder.selectedMode == PrivateMatchManager.MatchMode.PRIVATE) {
                openPrivateRoom(player);
            } else {
                openLobbyMatch(player, PrivateMatchManager.MatchMode.PRIVATE);
            }
            return;
        }
        if (slot == 24) {
            if (holder.selectedMode == PrivateMatchManager.MatchMode.PRIVATE) {
                openPrivateRoom(player);
            } else {
                player.closeInventory();
                plugin.games().join(player, holder.selectedMode);
            }
        }
    }

    private void handlePrivateRoomClick(Player player, int slot) {
        PrivateMatchManager pm = plugin.privateMatches();
        if (slot == 0) { openLobbyMatch(player, PrivateMatchManager.MatchMode.PRIVATE); return; }
        if (slot == 2) { pm.cycleStage(player); openPrivateRoom(player); return; }
        if (slot == 3) { pm.cyclePalette(player); openPrivateRoom(player); return; }
        if (slot == 4) { pm.toggleFriendsOnly(player); openPrivateRoom(player); return; }
        if (slot == 6) { openPlayerPicker(player, true); return; }
        if (slot == 8) { pm.leaveRoom(player); openLobbyMatch(player, PrivateMatchManager.MatchMode.PRIVATE); return; }
        if (slot == 10) { pm.setTeam(player, GameTeam.ORANGE); openPrivateRoom(player); return; }
        if (slot == 13) { pm.setTeam(player, null); openPrivateRoom(player); return; }
        if (slot == 16) { pm.setTeam(player, GameTeam.BLUE); openPrivateRoom(player); return; }
        if (slot == 45) { openCustomize(player, CustomizeTab.WEAPON, null, 0); return; }
        if (slot == 49) { pm.startRoomMatch(player); return; }
        if (slot == 53) { openPrivateRoom(player); }
    }

    private void handleFriendsClick(Player player, MenuHolder holder, int slot, InventoryClickEvent event) {
        if (slot == 0 || slot == 45) { openXMenu(player, XTab.MAP); return; }
        if (slot == 8) { openPlayerPicker(player, false); return; }
        if (slot == 53) { openPrivateRoom(player); return; }
        if (slot == 48 && holder.page > 0) { openFriends(player, holder.page - 1); return; }
        if (slot == 50) { openFriends(player, holder.page + 1); return; }

        FriendManager fm = plugin.friends();
        Set<UUID> incoming = fm.incomingOf(player.getUniqueId());
        for (int i = 0; i < LIST_GRID.length; i++) {
            if (slot == LIST_GRID[i]) {
                int idx = holder.page * LIST_GRID.length + i;
                if (idx >= holder.playerTargets.size()) return;
                UUID target = holder.playerTargets.get(idx);
                if (incoming.contains(target)) {
                    if (event.isRightClick()) fm.denyRequest(player, target);
                    else fm.acceptRequest(player, target);
                    openFriends(player, holder.page);
                } else if (event.isShiftClick() && event.isRightClick()) {
                    fm.removeFriend(player, target);
                    openFriends(player, holder.page);
                } else {
                    PrivateMatchManager.Room fRoom = plugin.privateMatches().roomOf(target);
                    if (fRoom != null) {
                        if (plugin.privateMatches().joinRoom(player, fRoom, fRoom.passcode)) {
                            openPrivateRoom(player);
                        }
                    } else {
                        Player online = Bukkit.getPlayer(target);
                        if (online != null && online.isOnline()) {
                            plugin.privateMatches().invite(player, online);
                            openPrivateRoom(player);
                        } else {
                            player.sendMessage(Text.info(fm.knownName(target) + " は現在オフラインです。"));
                        }
                    }
                }
                return;
            }
        }
    }

    private void handlePickerClick(Player player, MenuHolder holder, int slot, boolean inviteMode) {
        if (slot == 0 || slot == 45) {
            if (inviteMode) openPrivateRoom(player);
            else openFriends(player, 0);
            return;
        }
        for (int i = 0; i < LIST_GRID.length; i++) {
            if (slot == LIST_GRID[i]) {
                if (i >= holder.playerTargets.size()) return;
                Player target = Bukkit.getPlayer(holder.playerTargets.get(i));
                if (target == null || !target.isOnline()) {
                    player.sendMessage(Text.error("そのプレイヤーはオフラインになりました。"));
                    return;
                }
                if (inviteMode) {
                    plugin.privateMatches().invite(player, target);
                    openPrivateRoom(player);
                } else {
                    plugin.friends().sendRequest(player, target);
                    openFriends(player, 0);
                }
                return;
            }
        }
    }

    // ------------------------------------------------------------------
    // Item & Visual Builders
    // ------------------------------------------------------------------

    private boolean checkNotPlaying(Player player) {
        if (plugin.games().isPlaying(player)) {
            player.sendMessage(Text.error("試合中はメニューを開けません。"));
            return true;
        }
        return false;
    }

    private boolean useCustomFont(Player player) {
        return plugin.settings().uiCustomHudFont && !plugin.bedrock().isBedrock(player);
    }

    private void fillDarkBoard(Inventory inv) {
        ItemStack dark = pane(Material.BLACK_STAINED_GLASS_PANE, " ");
        ItemStack mid = pane(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 54; i++) {
            inv.setItem(i, (i < 9 || i >= 45) ? dark : mid);
        }
    }

    private ItemStack buildStatusHudCard(Player player, EconomyManager.Wallet w,
                                         RankManager.Record rec, boolean useFont) {
        ItemStack item = new ItemStack(Material.STICK);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("ランク " + rec.rankLabel() + "  /  ウデマエ " + rec.udemae.displayName(),
                        NamedTextColor.YELLOW, TextDecoration.BOLD)
                .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.empty().font(CustomHud.DEFAULT_FONT)
                .append(CustomHud.coinIcon(useFont))
                .append(Component.text(" " + String.format(Locale.ROOT, "%07d", w.coins) + " G  ", NamedTextColor.GOLD).font(CustomHud.DEFAULT_FONT))
                .append(CustomHud.ticketIcon(useFont))
                .append(Component.text(" " + String.format(Locale.ROOT, "%03d", w.weaponTickets) + "枚", NamedTextColor.AQUA).font(CustomHud.DEFAULT_FONT))
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("カタログ: Lv." + w.catalogLevel + " (" + w.catalogExp + "/" + EconomyManager.CATALOG_EXP_PER_LEVEL + " pt)",
                NamedTextColor.LIGHT_PURPLE).font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("所持ブキ: " + w.ownedWeapons.size() + "/" + WeaponType.shopPurchasableCount()
                + "  /  所持ギア: " + w.ownedGears.size() + "/" + GearItem.purchasableCount(), NamedTextColor.GRAY)
                .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        Weapons.applyMenuIcon(meta, "status_hud");
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createCustomizeGearIcon(GearItem g, EconomyManager.OwnedGear og,
                                              boolean equipped, boolean useFont) {
        ItemStack item = new ItemStack(g.iconMaterial());
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof LeatherArmorMeta lam) lam.setColor(g.armorColor());
        Weapons.applyGearModel(meta, g);
        int rarity = og != null ? og.rarity : g.baseRarity();
        int maxSubs = rarity + 1;
        meta.displayName(Component.text((equipped ? "▶ " : "") + g.displayName(),
                        equipped ? NamedTextColor.YELLOW : NamedTextColor.WHITE, TextDecoration.BOLD)
                .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.text("★".repeat(rarity + 1) + "☆".repeat(2 - rarity) + "  " + g.brand(), NamedTextColor.YELLOW)
                .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.empty().font(CustomHud.DEFAULT_FONT)
                .append(Component.text("メイン: ", NamedTextColor.GRAY).font(CustomHud.DEFAULT_FONT))
                .append(CustomHud.abilityBadge(g.mainAbility(), useFont))
                .decoration(TextDecoration.ITALIC, false));
        Component subRow = Component.empty().font(CustomHud.DEFAULT_FONT)
                .append(Component.text("サブ: ", NamedTextColor.GRAY).font(CustomHud.DEFAULT_FONT));
        for (int i = 0; i < 3; i++) {
            if (i > 0) subRow = subRow.append(Component.text(" ").font(CustomHud.DEFAULT_FONT));
            if (og != null && i < og.subAbilities.size()) {
                subRow = subRow.append(CustomHud.abilityIcon(og.subAbilities.get(i), useFont));
            } else if (i < maxSubs) {
                subRow = subRow.append(CustomHud.questionSlotIcon(useFont));
            } else {
                subRow = subRow.append(Component.text("・", NamedTextColor.DARK_GRAY).font(CustomHud.DEFAULT_FONT));
            }
        }
        lore.add(subRow.decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text(equipped ? "★ 装備中" : "クリックで装備！",
                        equipped ? NamedTextColor.GREEN : NamedTextColor.AQUA)
                .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        if (equipped) meta.setEnchantmentGlintOverride(true);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_DYE, ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ENCHANTS);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack dockCard(ItemStack base, String tabLabel, boolean active) {
        ItemStack copy = base.clone();
        ItemMeta meta = copy.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text((active ? "【" : "") + tabLabel + (active ? "】 選択中" : " を選ぶ"),
                            active ? NamedTextColor.YELLOW : NamedTextColor.WHITE, TextDecoration.BOLD)
                    .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
            if (active) meta.setEnchantmentGlintOverride(true);
            copy.setItemMeta(meta);
        }
        return copy;
    }

    private static ItemStack playerHead(UUID uuid, String name, NamedTextColor color, List<String> loreLines) {
        ItemStack item = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof SkullMeta sm) {
            OfflinePlayer off = Bukkit.getOfflinePlayer(uuid);
            sm.setOwningPlayer(off);
        }
        meta.displayName(Component.text(name, color, TextDecoration.BOLD)
                .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        for (String line : loreLines) {
            lore.add(Component.text(line, NamedTextColor.GRAY)
                    .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack pane(Material material, String name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name, NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false));
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack iconBtn(String menuIconId, Material fallback, String title,
                                     NamedTextColor color, List<String> loreLines) {
        boolean hasMenuIcon = menuIconId != null && !menuIconId.isBlank();
        ItemStack item = btn(hasMenuIcon ? Material.STICK : fallback, title, color, loreLines);
        ItemMeta meta = item.getItemMeta();
        if (meta != null && hasMenuIcon) {
            Weapons.applyMenuIcon(meta, menuIconId);
            item.setItemMeta(meta);
        }
        return item;
    }

    private static ItemStack btn(Material material, String title, NamedTextColor color, List<String> loreLines) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(title, color, TextDecoration.BOLD)
                .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
        if (!loreLines.isEmpty()) {
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) {
                lore.add(Component.text(line, NamedTextColor.GRAY)
                        .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
            }
            meta.lore(lore);
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE);
        item.setItemMeta(meta);
        return item;
    }
}
