package jp.splatoon;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * High-level Splatoon UI screens rendered natively for both Java (Paper Dialog API)
 * and Bedrock (Floodgate Cumulus Forms), plus user-editable common JSON menus
 * in {@code plugins/Splatoon/ui/custom_menus.json}.
 */
public final class SplatoonUiManager {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final SplatoonPlugin plugin;
    private final CrossPlatformUi ui;
    private final File customMenusFile;
    private final Map<String, JsonMenuDef> customMenus = new LinkedHashMap<>();
    private final Map<java.util.UUID, Long> lastJumpMenuOpenedAt = new java.util.HashMap<>();

    public record JsonButtonDef(String text, String tooltip, String icon, String command,
                                String open, String permission) {
    }

    public record JsonMenuDef(String id, String title, String description, int columns,
                              List<JsonButtonDef> buttons) {
    }

    public SplatoonUiManager(SplatoonPlugin plugin) {
        this.plugin = plugin;
        this.ui = new CrossPlatformUi(plugin);
        this.customMenusFile = new File(new File(plugin.getDataFolder(), "ui"), "custom_menus.json");
        loadCustomMenus();
    }

    public CrossPlatformUi engine() {
        return ui;
    }

    public void reload() {
        ui.refreshCumulus();
        loadCustomMenus();
    }

    // ------------------------------------------------------------------
    // Common JSON Custom Menus (MonaUI-style editable JSON)
    // ------------------------------------------------------------------

    public void loadCustomMenus() {
        customMenus.clear();
        if (!customMenusFile.exists()) {
            writeDefaultCustomMenus();
        }
        try {
            String raw = Files.readString(customMenusFile.toPath(), StandardCharsets.UTF_8);
            JsonObject root = JsonParser.parseString(raw).getAsJsonObject();
            JsonObject menusObj = root.getAsJsonObject("menus");
            if (menusObj == null) {
                return;
            }
            for (Map.Entry<String, JsonElement> entry : menusObj.entrySet()) {
                if (!entry.getValue().isJsonObject()) continue;
                JsonObject m = entry.getValue().getAsJsonObject();
                String id = entry.getKey();
                String title = str(m, "title", id);
                String desc = str(m, "description", "");
                int cols = m.has("columns") ? Math.max(1, Math.min(3, m.get("columns").getAsInt())) : 2;
                List<JsonButtonDef> btns = new ArrayList<>();
                JsonArray arr = m.getAsJsonArray("buttons");
                if (arr != null) {
                    for (JsonElement el : arr) {
                        if (!el.isJsonObject()) continue;
                        JsonObject b = el.getAsJsonObject();
                        btns.add(new JsonButtonDef(
                                str(b, "text", "ボタン"),
                                str(b, "tooltip", ""),
                                str(b, "icon", ""),
                                str(b, "command", ""),
                                str(b, "open", ""),
                                str(b, "permission", "")));
                    }
                }
                customMenus.put(id.toLowerCase(Locale.ROOT), new JsonMenuDef(id, title, desc, cols, btns));
            }
        } catch (Exception ex) {
            plugin.getLogger().warning("ui/custom_menus.json の読み込みに失敗しました: " + ex.getMessage());
        }
    }

    private void writeDefaultCustomMenus() {
        try {
            File parent = customMenusFile.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            JsonObject root = new JsonObject();
            JsonObject menus = new JsonObject();

            JsonObject hub = new JsonObject();
            hub.addProperty("title", "スプラトゥーン クイックハブ");
            hub.addProperty("description", "Java版はDialog UI、統合版はBedrockフォームで自動表示されます");
            hub.addProperty("columns", 2);
            JsonArray hubBtns = new JsonArray();
            hubBtns.add(btnJson("ターフウォーに参加", "待機列に参加します", "splattershot", "splatoon join", "", ""));
            hubBtns.add(btnJson("ブキ検索・装備", "全181ブキから検索して装備", "splat_roller", "", "builtin:weapon_search", ""));
            hubBtns.add(btnJson("ギア・3セット設定", "アタマ・フク・クツとセット変更", "sub_splat_bomb", "", "builtin:gear", ""));
            hubBtns.add(btnJson("ランキング TOP 10", "ウデマエ・ランク・勝利数・塗り数", "sp_trizooka", "", "builtin:ranking", ""));
            hubBtns.add(btnJson("3Dパック適用", "Java版3D武器モデルパックを再送信", "splat_charger", "splatoon pack apply", "", ""));
            hubBtns.add(btnJson("管理者メニュー", "試合・ステージ・設定スライダー", "grizzco_blaster", "", "builtin:admin", "splatoon.admin"));
            hub.add("buttons", hubBtns);
            menus.add("hub", hub);

            root.add("menus", menus);
            Files.writeString(customMenusFile.toPath(), GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            plugin.getLogger().warning("ui/custom_menus.json を作成できませんでした: " + ex.getMessage());
        }
    }

    private static JsonObject btnJson(String text, String tooltip, String icon, String cmd, String open, String perm) {
        JsonObject o = new JsonObject();
        o.addProperty("text", text);
        if (!tooltip.isEmpty()) o.addProperty("tooltip", tooltip);
        if (!icon.isEmpty()) o.addProperty("icon", icon);
        if (!cmd.isEmpty()) o.addProperty("command", cmd);
        if (!open.isEmpty()) o.addProperty("open", open);
        if (!perm.isEmpty()) o.addProperty("permission", perm);
        return o;
    }

    public Map<String, JsonMenuDef> customMenus() {
        return Collections.unmodifiableMap(customMenus);
    }

    public boolean openCustomMenu(Player player, String id) {
        if (id == null) return false;
        String lower = id.toLowerCase(Locale.ROOT);
        if (lower.startsWith("builtin:")) {
            return openBuiltin(player, lower.substring("builtin:".length()));
        }
        JsonMenuDef def = customMenus.get(lower);
        if (def == null) {
            return false;
        }
        List<CrossPlatformUi.MenuButton> buttons = new ArrayList<>();
        for (JsonButtonDef b : def.buttons()) {
            if (!b.permission().isEmpty() && !player.hasPermission(b.permission())) {
                continue;
            }
            String iconPath = b.icon().isEmpty() ? null
                    : (b.icon().contains("/") ? b.icon() : CrossPlatformUi.bedrockWeaponIcon(b.icon()));
            buttons.add(new CrossPlatformUi.MenuButton(
                    b.text(), NamedTextColor.AQUA, b.tooltip(), iconPath, p -> {
                if (!b.open().isEmpty()) {
                    if (!openCustomMenu(p, b.open())) {
                        p.sendMessage(Text.error("メニュー '" + b.open() + "' が見つかりません。"));
                    }
                } else if (!b.command().isEmpty()) {
                    p.performCommand(b.command());
                }
            }));
        }
        List<String> lines = def.description().isEmpty() ? List.of() : List.of(def.description());
        CrossPlatformUi.MenuScreen screen = new CrossPlatformUi.MenuScreen(
                def.title(), NamedTextColor.AQUA, lines, null, null, def.columns(),
                buttons, "閉じる", null, p -> plugin.panels().openMain(p));
        ui.openMenu(player, screen);
        return true;
    }

    private boolean openBuiltin(Player player, String name) {
        switch (name) {
            case "main" -> openMainMenu(player);
            case "weapon_search", "weapon" -> openWeaponSearch(player);
            case "gear", "loadout" -> openGearForm(player);
            case "ranking", "top" -> openRanking(player, RankManager.LeaderboardKind.UDEMAE);
            case "admin" -> openAdminMenu(player);
            case "admin_settings" -> openAdminSettingsForm(player);
            case "chest" -> plugin.panels().openMain(player);
            case "weapon_shop", "shop" -> plugin.shops().open(player, ShopGuiManager.ShopKind.WEAPON);
            case "head_shop" -> plugin.shops().open(player, ShopGuiManager.ShopKind.HEAD);
            case "clothing_shop" -> plugin.shops().open(player, ShopGuiManager.ShopKind.CLOTHING);
            case "shoes_shop" -> plugin.shops().open(player, ShopGuiManager.ShopKind.SHOES);
            default -> {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------
    // 1. Main Menu (Java Dialog w/ 3D Weapon Preview / Bedrock SimpleForm)
    // ------------------------------------------------------------------

    public void openMainMenu(Player player) {
        Loadout loadout = plugin.loadouts().loadout(player);
        WeaponType weapon = loadout.weapon();
        RankManager.Record rec = plugin.ranks().record(player);
        boolean playing = plugin.games().isPlaying(player);
        boolean queued = plugin.games().isQueued(player);
        Stage stage = plugin.arena().stage();

        String statusLine = playing ? "状態: 試合中"
                : (queued ? "状態: 参加待機中 (" + plugin.games().queueSize() + "/" + plugin.settings().maxPlayers + ")"
                : "状態: 待機可能 / ステージ: " + (stage == null ? "組み込みアリーナ" : stage.name()));

        int unlockedTotal = plugin.ranks().unlockedWeaponCount(player, null);
        EconomyManager.Wallet wallet = plugin.economy().wallet(player);
        String udemaeLine = "ランク: " + rec.rankLabel()
                + "  /  ガチウデマエ(ガチ専用): " + rec.udemae.displayName()
                + (rec.inPromotion
                ? " 【昇格戦 " + rec.promoWins + "勝" + rec.promoLosses + "敗】"
                : " (" + rec.udemaePoints + "/" + rec.udemae.pointsToNext() + "p)")
                + "  /  解放ブキ: " + unlockedTotal + "/" + WeaponType.values().length;
        String walletLine = "所持コイン: " + String.format("%,dG", wallet.coins)
                + "  /  ブキチケット: " + wallet.weaponTickets + "枚"
                + "  /  カタログ Lv." + wallet.catalogLevel
                + "  /  所持ブキ: " + wallet.ownedWeapons.size() + "/" + WeaponType.shopPurchasableCount()
                + "  /  所持ギア: " + wallet.ownedGears.size() + "/" + GearItem.purchasableCount();

        String previewDesc = "装備中 (セット" + (plugin.loadouts().activeSet(player) + 1) + "): "
                + weapon.displayName() + " [" + weapon.kitSummary() + "]";

        List<CrossPlatformUi.MenuButton> buttons = new ArrayList<>();
        buttons.add(new CrossPlatformUi.MenuButton(
                "ターフウォーに参加", NamedTextColor.AQUA, "試合の待機列に参加します",
                CrossPlatformUi.bedrockWeaponIcon(weapon.modelId()),
                p -> plugin.games().join(p)));
        buttons.add(new CrossPlatformUi.MenuButton(
                "退出する", NamedTextColor.RED, "待機または試合から退出します",
                null, p -> plugin.games().leave(p)));
        buttons.add(new CrossPlatformUi.MenuButton(
                "ブキ屋" + (plugin.hasShopNpc(ShopGuiManager.ShopKind.WEAPON) ? " へワープ" : " (ブキチケット)"),
                NamedTextColor.YELLOW,
                (plugin.hasShopNpc(ShopGuiManager.ShopKind.WEAPON) ? "設置済みブキ屋NPC前へ移動 / " : "")
                        + "所持ブキチケット " + wallet.weaponTickets + "枚",
                CrossPlatformUi.bedrockWeaponIcon("splattershot"),
                p -> plugin.warpToShop(p, ShopGuiManager.ShopKind.WEAPON)));
        buttons.add(new CrossPlatformUi.MenuButton(
                "アタマ屋" + (plugin.hasShopNpc(ShopGuiManager.ShopKind.HEAD) ? " へワープ" : " (コイン)"),
                NamedTextColor.LIGHT_PURPLE,
                (plugin.hasShopNpc(ShopGuiManager.ShopKind.HEAD) ? "設置済みアタマ屋NPC前へ移動 / " : "")
                        + "所持 " + String.format("%,dG", wallet.coins),
                CrossPlatformUi.bedrockWeaponIcon("splat_bomb"),
                p -> plugin.warpToShop(p, ShopGuiManager.ShopKind.HEAD)));
        buttons.add(new CrossPlatformUi.MenuButton(
                "フク屋" + (plugin.hasShopNpc(ShopGuiManager.ShopKind.CLOTHING) ? " へワープ" : " (コイン)"),
                NamedTextColor.AQUA,
                (plugin.hasShopNpc(ShopGuiManager.ShopKind.CLOTHING) ? "設置済みフク屋NPC前へ移動 / " : "")
                        + "所持 " + String.format("%,dG", wallet.coins),
                CrossPlatformUi.bedrockWeaponIcon("suction_bomb"),
                p -> plugin.warpToShop(p, ShopGuiManager.ShopKind.CLOTHING)));
        buttons.add(new CrossPlatformUi.MenuButton(
                "クツ屋" + (plugin.hasShopNpc(ShopGuiManager.ShopKind.SHOES) ? " へワープ" : " (コイン)"),
                NamedTextColor.GREEN,
                (plugin.hasShopNpc(ShopGuiManager.ShopKind.SHOES) ? "設置済みクツ屋NPC前へ移動 / " : "")
                        + "所持 " + String.format("%,dG", wallet.coins),
                CrossPlatformUi.bedrockWeaponIcon("burst_bomb"),
                p -> plugin.warpToShop(p, ShopGuiManager.ShopKind.SHOES)));
        buttons.add(new CrossPlatformUi.MenuButton(
                "ブキ検索・変更 (全181種)", NamedTextColor.GREEN, "名前検索・カテゴリ絞り込み・セット切替",
                CrossPlatformUi.bedrockWeaponIcon("splattershot"),
                p -> {
                    if (plugin.games().isPlaying(p)) {
                        p.sendMessage(Text.error("試合中は武器を変更できません。"));
                    } else {
                        openWeaponSearch(p);
                    }
                }));
        buttons.add(new CrossPlatformUi.MenuButton(
                "所持ギア・3セット着替え", NamedTextColor.LIGHT_PURPLE, "ショップで購入したアタマ・フク・クツの着替え＆セット切替",
                CrossPlatformUi.bedrockWeaponIcon(weapon.subWeapon().modelId()),
                p -> {
                    if (plugin.games().isPlaying(p)) {
                        p.sendMessage(Text.error("試合中は装備を変更できません。"));
                    } else {
                        openGearForm(p);
                    }
                }));
        buttons.add(new CrossPlatformUi.MenuButton(
                "ランキング・戦績 (TOP 10)", NamedTextColor.GOLD, "自分の戦績とサーバーランキング",
                CrossPlatformUi.bedrockWeaponIcon(weapon.specialWeapon().modelId()),
                p -> openRanking(p, RankManager.LeaderboardKind.UDEMAE)));
        buttons.add(new CrossPlatformUi.MenuButton(
                "チェストGUIで開く", NamedTextColor.WHITE, "従来のインベントリメニューを開く",
                null, p -> plugin.panels().openMain(p)));
        if (player.hasPermission("splatoon.admin")) {
            buttons.add(new CrossPlatformUi.MenuButton(
                    "管理者メニュー", NamedTextColor.RED, "試合操作・ステージ管理・設定スライダー",
                    CrossPlatformUi.bedrockWeaponIcon("grizzco_blaster"),
                    this::openAdminMenu));
        }

        CrossPlatformUi.MenuScreen screen = new CrossPlatformUi.MenuScreen(
                "スプラトゥーン メニュー", NamedTextColor.AQUA,
                List.of(udemaeLine, walletLine, statusLine),
                plugin.weapons().icon(weapon, true), previewDesc,
                2, buttons, "閉じる", null, p -> plugin.panels().openMain(p));
        ui.openMenu(player, screen);
    }

    // ------------------------------------------------------------------
    // 2. Weapon Search & Selection Form (Text Search + Category Dropdown)
    // ------------------------------------------------------------------

    public void openWeaponSearch(Player player) {
        Loadout loadout = plugin.loadouts().loadout(player);
        int activeSet = plugin.loadouts().activeSet(player);
        RankManager.Record rec = plugin.ranks().record(player);
        int totalUnlocked = plugin.ranks().unlockedWeaponCount(player, null);

        List<String> catIds = new ArrayList<>();
        List<String> catLabels = new ArrayList<>();
        catIds.add("ALL");
        catLabels.add("すべてのカテゴリ (解放 " + totalUnlocked + "/" + WeaponType.values().length + " 種)");
        int initCat = 0;
        for (WeaponCategory cat : WeaponCategory.values()) {
            catIds.add(cat.name());
            int total = WeaponType.inCategory(cat).size();
            int unl = plugin.ranks().unlockedWeaponCount(player, cat);
            catLabels.add(cat.displayName() + " (解放 " + unl + "/" + total + " 種)");
            if (cat == loadout.weapon().weaponCategory()) {
                initCat = catIds.size() - 1;
            }
        }

        List<String> setIds = List.of("0", "1", "2");
        List<String> setLabels = new ArrayList<>();
        for (int i = 0; i < LoadoutManager.SET_COUNT; i++) {
            setLabels.add("セット " + (i + 1) + " (" + plugin.loadouts().set(player, i).weapon().displayName() + ")");
        }

        CrossPlatformUi.FormScreen form = new CrossPlatformUi.FormScreen(
                "ブキ検索・カテゴリ選択", NamedTextColor.GREEN,
                List.of("現在ランク: " + rec.rankLabel() + " / 解放ブキ " + totalUnlocked + "/" + WeaponType.values().length + " 種",
                        "装備中: " + loadout.weapon().displayName() + " (" + loadout.weapon().kitSummary() + ")"),
                List.of(
                        new CrossPlatformUi.DropdownField("set", "編集する装備セット", setIds, setLabels, activeSet),
                        new CrossPlatformUi.DropdownField("category", "ブキ種（カテゴリ）", catIds, catLabels, initCat),
                        new CrossPlatformUi.TextField("query", "キーワード検索（空欄ならカテゴリ全表示）", "", 32),
                        new CrossPlatformUi.ToggleField("unlockedOnly", "解放済みのブキのみ表示", false)
                ),
                "ブキを検索・表示", "戻る",
                (p, vals) -> {
                    int chosenSet = parseInt(vals.text("set", String.valueOf(activeSet)), activeSet);
                    plugin.loadouts().setActiveSet(p, chosenSet);
                    String catKey = vals.text("category", "ALL");
                    String query = vals.text("query", "").trim();
                    boolean unlockedOnly = vals.bool("unlockedOnly", false);
                    openWeaponResults(p, catKey, query, unlockedOnly);
                },
                this::openMainMenu,
                p -> plugin.loadouts().openWeaponCategoryMenu(p));
        ui.openForm(player, form);
    }

    private void openWeaponResults(Player player, String categoryKey, String query, boolean unlockedOnly) {
        WeaponCategory cat = null;
        if (!"ALL".equalsIgnoreCase(categoryKey)) {
            try {
                cat = WeaponCategory.valueOf(categoryKey);
            } catch (IllegalArgumentException ignored) {
            }
        }
        String qLower = query.toLowerCase(Locale.ROOT);
        List<WeaponType> source = qLower.isEmpty() ? WeaponType.inCategory(cat) : WeaponType.inCategory(null);
        List<WeaponType> matched = new ArrayList<>();
        for (WeaponType w : source) {
            if (cat != null && !qLower.isEmpty() && w.weaponCategory() != cat) {
                continue;
            }
            if (unlockedOnly && !plugin.ranks().canUseWeapon(player, w)) {
                continue;
            }
            if (qLower.isEmpty()
                    || w.displayName().toLowerCase(Locale.ROOT).contains(qLower)
                    || w.id().toLowerCase(Locale.ROOT).contains(qLower)
                    || w.subWeapon().displayName().toLowerCase(Locale.ROOT).contains(qLower)
                    || w.specialWeapon().displayName().toLowerCase(Locale.ROOT).contains(qLower)) {
                matched.add(w);
            }
        }
        // Fallback: if category + keyword had 0 hits, search across all 181 weapons by keyword.
        if (matched.isEmpty() && !qLower.isEmpty()) {
            for (WeaponType w : WeaponType.inCategory(null)) {
                if (unlockedOnly && !plugin.ranks().canUseWeapon(player, w)) {
                    continue;
                }
                if (w.displayName().toLowerCase(Locale.ROOT).contains(qLower)
                        || w.id().toLowerCase(Locale.ROOT).contains(qLower)
                        || w.subWeapon().displayName().toLowerCase(Locale.ROOT).contains(qLower)
                        || w.specialWeapon().displayName().toLowerCase(Locale.ROOT).contains(qLower)) {
                    matched.add(w);
                }
            }
        }

        WeaponType current = plugin.loadouts().loadout(player).weapon();
        int effRank = plugin.ranks().effectiveRank(player);
        boolean lockActive = plugin.ranks().isWeaponLockActive(player);
        List<CrossPlatformUi.MenuButton> buttons = new ArrayList<>();
        int cap = Math.min(48, matched.size());
        for (int i = 0; i < cap; i++) {
            WeaponType w = matched.get(i);
            boolean eq = (w == current);
            boolean locked = lockActive && effRank < w.requiredRank();
            String label = locked
                    ? "🔒 " + w.displayName() + " [Lv." + w.requiredRank() + "]"
                    : (eq ? "▶ " : "") + w.displayName() + " [Lv." + w.requiredRank() + "]";
            NamedTextColor col = locked ? NamedTextColor.DARK_GRAY : (eq ? NamedTextColor.GREEN : w.color());
            String tip = locked
                    ? "未解放（必要 Lv." + w.requiredRank() + " / あと " + (w.requiredRank() - effRank) + " ランク） / " + w.kitSummary()
                    : w.kitSummary();
            buttons.add(new CrossPlatformUi.MenuButton(
                    label, col, tip,
                    CrossPlatformUi.bedrockWeaponIcon(w.modelId()),
                    p -> {
                        if (plugin.games().isPlaying(p)) {
                            p.sendMessage(Text.error("試合中は武器を変更できません。"));
                            return;
                        }
                        if (!plugin.loadouts().setWeapon(p, w)) {
                            openWeaponResults(p, categoryKey, query, unlockedOnly);
                            return;
                        }
                        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.6f);
                        p.sendMessage(Text.success("武器を「" + w.displayName() + "」に変更しました ("
                                + w.kitSummary() + ")。"));
                        openMainMenu(p);
                    }));
        }

        List<String> lines = new ArrayList<>();
        if (matched.isEmpty()) {
            lines.add("条件に一致するブキが見つかりませんでした。");
        } else {
            lines.add("該当ブキ: " + matched.size() + " 種 / 現在ランク: " + plugin.ranks().record(player).rankLabel()
                    + (matched.size() > cap ? "（先頭 " + cap + " 件を表示）" : ""));
        }
        CrossPlatformUi.MenuScreen screen = new CrossPlatformUi.MenuScreen(
                "ブキ一覧" + (qLower.isEmpty() && cat != null ? " - " + cat.displayName() : ""),
                NamedTextColor.AQUA, lines,
                plugin.weapons().icon(current, true), "現在装備中: " + current.displayName(),
                2, buttons, "検索へ戻る", this::openWeaponSearch,
                p -> plugin.loadouts().openWeaponCategoryMenu(p));
        ui.openMenu(player, screen);
    }

    // ------------------------------------------------------------------
    // 3. Gear & 3-Set Editor Form (Dropdowns for Set / Head / Clothing / Shoes)
    // ------------------------------------------------------------------

    public void openGearForm(Player player) {
        int activeSet = plugin.loadouts().activeSet(player);
        EconomyManager eco = plugin.economy();

        List<String> setIds = List.of("0", "1", "2");
        List<String> setLabels = List.of("セット 1", "セット 2", "セット 3");

        List<GearItem> headOwned = eco.ownedGearsInSlot(player, GearSlot.HEAD);
        List<GearItem> clothOwned = eco.ownedGearsInSlot(player, GearSlot.CLOTHING);
        List<GearItem> shoesOwned = eco.ownedGearsInSlot(player, GearSlot.SHOES);

        GearItem curHead = eco.equippedGearItem(player, GearSlot.HEAD);
        GearItem curCloth = eco.equippedGearItem(player, GearSlot.CLOTHING);
        GearItem curShoes = eco.equippedGearItem(player, GearSlot.SHOES);

        List<String> headIds = new ArrayList<>(), headLabels = new ArrayList<>();
        int headIdx = buildOwnedGearOptions(player, headOwned, curHead, headIds, headLabels);
        List<String> clothIds = new ArrayList<>(), clothLabels = new ArrayList<>();
        int clothIdx = buildOwnedGearOptions(player, clothOwned, curCloth, clothIds, clothLabels);
        List<String> shoesIds = new ArrayList<>(), shoesLabels = new ArrayList<>();
        int shoesIdx = buildOwnedGearOptions(player, shoesOwned, curShoes, shoesIds, shoesLabels);

        CrossPlatformUi.FormScreen form = new CrossPlatformUi.FormScreen(
                "所持ギア着替え・セット切替", NamedTextColor.LIGHT_PURPLE,
                List.of("アタマ屋・フク屋・クツ屋で購入した所持ギアから装備を選べます。",
                        "新しいギアパワーが欲しいときは各ショップでコイン購入＆試合で ? ギアを解放しよう！"),
                List.of(
                        new CrossPlatformUi.DropdownField("set", "適用する装備セット", setIds, setLabels, activeSet),
                        new CrossPlatformUi.DropdownField("head", "アタマ（所持 " + headOwned.size() + "種）", headIds, headLabels, headIdx),
                        new CrossPlatformUi.DropdownField("clothing", "フク（所持 " + clothOwned.size() + "種）", clothIds, clothLabels, clothIdx),
                        new CrossPlatformUi.DropdownField("shoes", "クツ（所持 " + shoesOwned.size() + "種）", shoesIds, shoesLabels, shoesIdx)
                ),
                "このギアに着替える", "戻る",
                (p, vals) -> {
                    if (plugin.games().isPlaying(p)) {
                        p.sendMessage(Text.error("試合中は装備を変更できません。"));
                        return;
                    }
                    int chosenSet = parseInt(vals.text("set", String.valueOf(activeSet)), activeSet);
                    plugin.loadouts().setActiveSet(p, chosenSet);
                    GearItem h = GearItem.byId(vals.text("head", ""));
                    GearItem c = GearItem.byId(vals.text("clothing", ""));
                    GearItem s = GearItem.byId(vals.text("shoes", ""));
                    if (h != null) plugin.economy().equipGear(p, h);
                    if (c != null) plugin.economy().equipGear(p, c);
                    if (s != null) plugin.economy().equipGear(p, s);
                    p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.5f);
                    p.sendMessage(Text.success("セット " + (chosenSet + 1) + " の所持ギアに着替えました！"));
                    openMainMenu(p);
                },
                this::openMainMenu,
                p -> plugin.loadouts().openMain(p));
        ui.openForm(player, form);
    }

    private int buildOwnedGearOptions(Player player, List<GearItem> list, GearItem current,
                                      List<String> ids, List<String> labels) {
        int selectedIdx = 0;
        for (int i = 0; i < list.size(); i++) {
            GearItem g = list.get(i);
            if (g == current) selectedIdx = i;
            EconomyManager.OwnedGear og = plugin.economy().ownedGear(player, g);
            int rarity = og != null ? og.rarity : g.baseRarity();
            String subInfo = og != null ? plugin.economy().formatSubSlots(og, false) : "[?]";
            ids.add(g.id());
            labels.add(g.displayName() + " ★" + rarity + " [メイン:" + g.mainAbility().displayName() + " / サブ:" + subInfo + "]");
        }
        return selectedIdx;
    }

    // ------------------------------------------------------------------
    // 4. Rank Profile & Leaderboard TOP 10
    // ------------------------------------------------------------------

    public void openRanking(Player player, RankManager.LeaderboardKind kind) {
        RankManager.Record mine = plugin.ranks().record(player);
        List<RankManager.Record> top = plugin.ranks().leaderboard(kind, 10);

        List<String> lines = new ArrayList<>();
        lines.add("【あなた】" + mine.udemae.displayName()
                + (mine.inPromotion
                ? " 昇格戦 " + mine.promoWins + "勝" + mine.promoLosses + "敗"
                : " " + mine.udemaePoints + "/" + mine.udemae.pointsToNext() + "p")
                + " | " + mine.rankLabel() + " | " + mine.wins + "勝" + mine.losses + "敗"
                + " | 金" + mine.goldMedals + " 銀" + mine.silverMedals);
        lines.add("────────── TOP 10 (" + kind.displayName() + "順) ──────────");
        if (top.isEmpty()) {
            lines.add("まだ戦績データがありません。試合をプレイすると記録されます。");
        } else {
            for (int i = 0; i < top.size(); i++) {
                RankManager.Record r = top.get(i);
                String metric = switch (kind) {
                    case UDEMAE -> r.udemae.displayName() + " (" + r.udemaePoints + "p)";
                    case RANK -> r.rankLabel() + " (" + r.exp + " EXP)";
                    case WINS -> r.wins + "勝 " + r.losses + "敗 ("
                            + String.format(Locale.ROOT, "%.1f%%", r.winRate()) + ")";
                    case PAINT -> r.totalPainted + " ブロック";
                };
                lines.add("#" + (i + 1) + " " + r.lastName + " — " + metric);
            }
        }

        List<CrossPlatformUi.MenuButton> buttons = List.of(
                new CrossPlatformUi.MenuButton("ウデマエ順", kind == RankManager.LeaderboardKind.UDEMAE
                        ? NamedTextColor.GREEN : NamedTextColor.GOLD, "ウデマエ・ポイント順で表示", null,
                        p -> openRanking(p, RankManager.LeaderboardKind.UDEMAE)),
                new CrossPlatformUi.MenuButton("ランク順", kind == RankManager.LeaderboardKind.RANK
                        ? NamedTextColor.GREEN : NamedTextColor.AQUA, "レベル・プレステージ順で表示", null,
                        p -> openRanking(p, RankManager.LeaderboardKind.RANK)),
                new CrossPlatformUi.MenuButton("勝利数順", kind == RankManager.LeaderboardKind.WINS
                        ? NamedTextColor.GREEN : NamedTextColor.YELLOW, "通算勝利数順で表示", null,
                        p -> openRanking(p, RankManager.LeaderboardKind.WINS)),
                new CrossPlatformUi.MenuButton("総塗り数順", kind == RankManager.LeaderboardKind.PAINT
                        ? NamedTextColor.GREEN : NamedTextColor.LIGHT_PURPLE, "通算塗りブロック数順で表示", null,
                        p -> openRanking(p, RankManager.LeaderboardKind.PAINT))
        );

        CrossPlatformUi.MenuScreen screen = new CrossPlatformUi.MenuScreen(
                "ランキング (" + kind.displayName() + ")", NamedTextColor.GOLD,
                lines, null, null, 2, buttons, "メニューへ戻る", this::openMainMenu,
                p -> plugin.panels().openRanking(p, kind));
        ui.openMenu(player, screen);
    }

    // ------------------------------------------------------------------
    // 5. Admin Menu & Interactive Sliders / Checkboxes Settings Form
    // ------------------------------------------------------------------

    public void openAdminMenu(Player player) {
        if (!player.hasPermission("splatoon.admin")) {
            player.sendMessage(Text.error("このパネルには splatoon.admin 権限が必要です。"));
            return;
        }
        Stage selected = plugin.stages().selected();
        List<String> lines = List.of(
                "選択中ステージ: " + (selected == null ? "組み込みアリーナ" : selected.name())
                        + " (登録数: " + plugin.stages().stages().size() + ")",
                "試合時間: " + plugin.settings().durationSeconds + "秒 / 最大 "
                        + plugin.settings().teamSize + "v" + plugin.settings().teamSize
                        + " / ローテーション: " + (plugin.settings().stageRotate ? "ON" : "OFF")
        );

        List<CrossPlatformUi.MenuButton> buttons = List.of(
                new CrossPlatformUi.MenuButton("試合を開始", NamedTextColor.GREEN, "待機者で即座に試合開始", null,
                        p -> plugin.games().startFromQueue(p)),
                new CrossPlatformUi.MenuButton("試合を停止", NamedTextColor.RED, "進行中の試合を終了", null,
                        p -> plugin.games().stop(p)),
                new CrossPlatformUi.MenuButton("試合・ランク設定 (スライダー)", NamedTextColor.GOLD,
                        "試合時間・人数・勝利ポイント・各種トグルをGUI編集", null, this::openAdminSettingsForm),
                new CrossPlatformUi.MenuButton("ステージを保存", NamedTextColor.AQUA, "選択中ステージの基準スナップショット保存", null,
                        p -> {
                            p.performCommand("splatoon stage save");
                            openAdminMenu(p);
                        }),
                new CrossPlatformUi.MenuButton("ステージをリセット", NamedTextColor.BLUE, "保存済みスナップショットへ戻す", null,
                        p -> {
                            p.performCommand("splatoon stage reset");
                            openAdminMenu(p);
                        }),
                new CrossPlatformUi.MenuButton("次のステージへ", NamedTextColor.YELLOW, "手動ローテーションを実行", null,
                        p -> {
                            p.performCommand("splatoon stage next");
                            openAdminMenu(p);
                        }),
                new CrossPlatformUi.MenuButton("塗り設定ワンド (ON/OFF)", NamedTextColor.GREEN,
                        "塗れる/塗れないブロック指定ワンドと可視化の切替", null,
                        p -> plugin.paintWand().toggle(p)),
                new CrossPlatformUi.MenuButton("すり抜け禁止ワンド (ON/OFF)", NamedTextColor.LIGHT_PURPLE,
                        "鉄格子・柵のすり抜け禁止ワンド＆パーティクル切替", null,
                        p -> plugin.grates().toggleWand(p)),
                new CrossPlatformUi.MenuButton("即死エリアワンド (ON/OFF)", NamedTextColor.RED,
                        "右=Pos1 / 左=Pos2 / スニーク+右=決定 / スニーク+左=解除", null,
                        p -> plugin.deathZones().toggleWand(p)),
                new CrossPlatformUi.MenuButton("即死エリア表示 ("
                        + (plugin.deathZones().isParticleVisible(player) ? "ON" : "OFF") + ")",
                        plugin.deathZones().isParticleVisible(player) ? NamedTextColor.GREEN : NamedTextColor.GRAY,
                        "即死エリアのパーティクル枠表示を ON/OFF 切替", null,
                        p -> {
                            plugin.deathZones().toggleParticles(p);
                            openAdminMenu(p);
                        }),
                new CrossPlatformUi.MenuButton("Geyser パック再同期", NamedTextColor.LIGHT_PURPLE,
                        "custom_mappings と Bedrock 3Dパックを同期", null,
                        p -> {
                            p.performCommand("splatoon pack sync");
                            openAdminMenu(p);
                        }),
                new CrossPlatformUi.MenuButton("チェスト管理パネルを開く", NamedTextColor.WHITE,
                        "ステージ一覧・NPC管理を含む従来パネル", null,
                        p -> plugin.panels().openAdmin(p))
        );

        CrossPlatformUi.MenuScreen screen = new CrossPlatformUi.MenuScreen(
                "スプラトゥーン 管理パネル", NamedTextColor.RED, lines, null, null, 2,
                buttons, "閉じる", null, p -> plugin.panels().openAdmin(p));
        ui.openMenu(player, screen);
    }

    public void openAdminSettingsForm(Player player) {
        if (!player.hasPermission("splatoon.admin")) {
            player.sendMessage(Text.error("このパネルには splatoon.admin 権限が必要です。"));
            return;
        }
        Settings s = plugin.settings();
        List<String> paletteIds = new ArrayList<>();
        List<String> paletteLabels = new ArrayList<>();
        paletteIds.add("random");
        paletteLabels.add("ランダム (本家全15ペアから毎試合抽選)");
        int initPalette = 0;
        for (InkPalette p : InkPalette.values()) {
            paletteIds.add(p.id());
            paletteLabels.add(p.displayName() + " (" + p.id() + ")");
            if (p.id().equalsIgnoreCase(s.inkPalette)) {
                initPalette = paletteIds.size() - 1;
            }
        }
        CrossPlatformUi.FormScreen form = new CrossPlatformUi.FormScreen(
                "試合・ランク設定（ライブ編集）", NamedTextColor.GOLD,
                List.of("スライダーとチェックボックスで設定を変更して「保存して反映」を押してください。"),
                List.of(
                        new CrossPlatformUi.DropdownField("inkPalette", "インクカラー（本家全12色・15ペア）",
                                paletteIds, paletteLabels, initPalette),
                        new CrossPlatformUi.SliderField("duration", "試合時間（秒）", 30f, 300f, 10f, s.durationSeconds),
                        new CrossPlatformUi.SliderField("teamSize", "1チームの最大人数 (1v1〜4v4)", 1f, 4f, 1f, s.teamSize),
                        new CrossPlatformUi.SliderField("winPoints", "勝利ウデマエポイント (p)", 20f, 300f, 10f, s.rankWinPoints),
                        new CrossPlatformUi.ToggleField("rotate", "試合ごとのステージ自動ローテーション", s.stageRotate),
                        new CrossPlatformUi.ToggleField("promo", "昇格戦（3勝先取）を有効化", s.rankPromotionSeriesEnabled),
                        new CrossPlatformUi.ToggleField("balance", "ウデマエ基準の自動チームバランス", s.rankBalanceTeams),
                        new CrossPlatformUi.ToggleField("weaponLock", "武器の必要ランク制限 (Lv.1〜50)", s.rankWeaponLock),
                        new CrossPlatformUi.ToggleField("customHud", "Java版カスタムフォントHUDを有効化", s.uiCustomHudFont)
                ),
                "保存して反映", "戻る",
                (p, vals) -> {
                    if (plugin.games().active() != null) {
                        p.sendMessage(Text.error("試合中は設定を変更できません。先に試合を停止してください。"));
                        return;
                    }
                    String inkPal = vals.text("inkPalette", s.inkPalette);
                    int dur = Math.round(vals.number("duration", s.durationSeconds));
                    int teamSize = Math.round(vals.number("teamSize", s.teamSize));
                    int winPts = Math.round(vals.number("winPoints", s.rankWinPoints));
                    plugin.getConfig().set("ink.palette", inkPal);
                    plugin.getConfig().set("game.duration-seconds", dur);
                    plugin.getConfig().set("game.team-size", teamSize);
                    plugin.getConfig().set("game.max-players", teamSize * 2);
                    plugin.getConfig().set("rank.win-points", winPts);
                    plugin.getConfig().set("stages.rotate", vals.bool("rotate", s.stageRotate));
                    plugin.getConfig().set("rank.promotion-series-enabled", vals.bool("promo", s.rankPromotionSeriesEnabled));
                    plugin.getConfig().set("rank.balance-teams", vals.bool("balance", s.rankBalanceTeams));
                    plugin.getConfig().set("rank.weapon-rank-lock", vals.bool("weaponLock", s.rankWeaponLock));
                    plugin.getConfig().set("ui.custom-hud-font", vals.bool("customHud", s.uiCustomHudFont));
                    plugin.saveConfig();
                    plugin.reloadPlugin(p, false);
                    InkPalette chosenPal = InkPalette.byId(inkPal);
                    if (chosenPal != null) {
                        GameTeam.setActivePalette(chosenPal);
                    }
                    p.sendMessage(Text.success("設定を保存して反映しました (インク "
                            + (chosenPal != null ? chosenPal.displayName() : "ランダム")
                            + " / 試合 " + dur + "秒 / " + teamSize + "v" + teamSize + " / 勝利 +" + winPts + "p)。"));
                    openAdminMenu(p);
                },
                this::openAdminMenu,
                p -> plugin.panels().openAdmin(p));
        ui.openForm(player, form);
    }

    // ------------------------------------------------------------------
    // 6. Tactical Map -> Super Jump Target Selector (Java Dialog / Bedrock Form)
    // ------------------------------------------------------------------

    public void openSuperJumpMenu(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        long now = System.currentTimeMillis();
        Long prev = lastJumpMenuOpenedAt.get(player.getUniqueId());
        if (prev != null && now - prev < 400L) {
            return;
        }
        lastJumpMenuOpenedAt.put(player.getUniqueId(), now);

        Match match = plugin.games().matchOf(player);
        PlayerSession session = match == null ? null : match.session(player);
        if (match == null || session == null) {
            player.sendMessage(Text.error("試合中のみスーパージャンプできます。"));
            return;
        }
        if (match.state() != Match.State.PLAYING) {
            player.sendMessage(Text.error("試合開始後にスーパージャンプできます。"));
            return;
        }
        if (!session.alive) {
            player.sendMessage(Text.error("復活後にスーパージャンプできます。"));
            return;
        }
        if (session.superJumping || session.superJumpCharging) {
            player.sendActionBar(net.kyori.adventure.text.Component.text(
                    "すでにスーパージャンプ中です！", NamedTextColor.YELLOW));
            return;
        }
        if (!plugin.settings().uiNativeUiDefault) {
            plugin.panels().openSuperJump(player);
            return;
        }
        CrossPlatformUi.MenuScreen screen = buildSuperJumpScreen(player, match, session);
        ui.openMenu(player, screen);
    }

    public CrossPlatformUi.MenuScreen buildSuperJumpScreen(Player player, Match match, PlayerSession session) {
        org.bukkit.Location myLoc = player.getLocation();
        double orange = match.arena().percent(GameTeam.ORANGE);
        double blue = match.arena().percent(GameTeam.BLUE);

        List<String> lines = new ArrayList<>();
        lines.add("戦況: " + GameTeam.ORANGE.displayName() + " " + Text.percent(orange)
                + " vs " + GameTeam.BLUE.displayName() + " " + Text.percent(blue)
                + "  /  残り " + Text.time(match.remainingSeconds()));

        List<String> activeGears = new ArrayList<>();
        if (session.has(GearAbility.QUICK_SUPER_JUMP)) activeGears.add("スパ短");
        if (session.has(GearAbility.STEALTH_JUMP)) activeGears.add("ステジャン");
        if (session.has(GearAbility.DROP_ROLLER)) activeGears.add("受け身術");
        if (!activeGears.isEmpty()) {
            lines.add("適用中ギア: " + String.join(" / ", activeGears));
        }

        List<CrossPlatformUi.MenuButton> buttons = new ArrayList<>();
        int allyCount = 0;
        for (PlayerSession ally : match.sessions().values()) {
            if (ally.team != session.team || ally.uuid.equals(session.uuid)
                    || !ally.alive || !ally.player.isOnline() || ally.superJumping) {
                continue;
            }
            allyCount++;
            java.util.UUID allyId = ally.uuid;
            String allyName = plugin.bedrock().displayName(ally.player);
            int dist = (int) Math.round(myLoc.distance(ally.player.getLocation()));
            int hpPct = (int) Math.round(ally.player.getHealth() * 100.0
                    / Math.max(1.0, ally.player.getMaxHealth()));
            buttons.add(new CrossPlatformUi.MenuButton(
                    "味方: " + allyName + " (" + dist + "m)",
                    NamedTextColor.GREEN,
                    ally.weapon.displayName() + " / HP " + hpPct + "%",
                    CrossPlatformUi.bedrockWeaponIcon(ally.weapon.modelId()),
                    p -> {
                        Match m = plugin.games().matchOf(p);
                        if (m != null) {
                            m.startSuperJumpToPlayer(m.session(p), allyId);
                        }
                    }));
        }

        for (Match.Beakon beakon : match.beakons(session.team)) {
            java.util.UUID beakonId = beakon.id();
            int dist = (int) Math.round(myLoc.distance(beakon.location()));
            buttons.add(new CrossPlatformUi.MenuButton(
                    "ビーコン: " + beakon.ownerName() + " (" + dist + "m)",
                    NamedTextColor.YELLOW,
                    "ジャンプ後にビーコンは消費されます",
                    CrossPlatformUi.bedrockWeaponIcon(SubWeapon.SQUID_BEAKON.modelId()),
                    p -> {
                        Match m = plugin.games().matchOf(p);
                        if (m != null) {
                            m.startSuperJumpToBeakon(m.session(p), beakonId);
                        }
                    }));
        }

        org.bukkit.Location spawn = session.spawnLocation() != null
                ? session.spawnLocation()
                : match.arena().spawn(session.team);
        int spawnDist = spawn == null ? 0 : (int) Math.round(myLoc.distance(spawn));
        buttons.add(new CrossPlatformUi.MenuButton(
                "自陣リスポーンへ帰還 (" + spawnDist + "m)",
                session.team.textColor(),
                "安全に自陣へ緊急スーパージャンプします",
                null,
                p -> {
                    Match m = plugin.games().matchOf(p);
                    if (m != null) {
                        m.startSuperJumpToSpawn(m.session(p));
                    }
                }));

        if (allyCount == 0) {
            lines.add("現在ジャンプできる味方はいません（ビーコンまたは自陣へジャンプ可能）。");
        } else {
            lines.add("ジャンプ先を選ぶと放物線を描いて味方のもとへ飛びます！");
        }

        return new CrossPlatformUi.MenuScreen(
                "戦況マップ / スーパージャンプ", NamedTextColor.AQUA,
                lines, null, null, 1, buttons, "キャンセル", null,
                p -> plugin.panels().openSuperJump(p));
    }

    private static String str(JsonObject obj, String key, String def) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : def;
    }

    private static int parseInt(String raw, int fallback) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (Exception ex) {
            return fallback;
        }
    }
}
