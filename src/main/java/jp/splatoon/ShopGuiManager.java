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
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Authentic Splatoon 3 Shop HUD/UI for all 4 shops:
 * <ul>
 *   <li>ブキ屋 (カンブリアームズ / 店主ブキチ) — purchased with ブキチケット (1 normal / 3 early)</li>
 *   <li>アタマ屋 (オカシラ堂 / 店主パル子) — purchased &amp; upgraded with コイン</li>
 *   <li>フク屋 (ワンス・ア・ポン / 店主ハナガサ) — purchased &amp; upgraded with コイン</li>
 *   <li>クツ屋 (エビスシューズ / 店主ヤシガニ) — purchased &amp; upgraded with コイン</li>
 * </ul>
 *
 * <p>54-slot layout matches the reference Splatoon 3 shop screens:
 * top L/R shop switcher + currency HUD, center showcase card + keeper speech bubble + stats/gear slots,
 * red selection highlight bar, and a 6-item bottom carousel shelf.</p>
 */
public final class ShopGuiManager {

    public enum ShopKind {
        WEAPON("ブキ屋", "カンブリアームズ", "ブキチ", NamedTextColor.YELLOW, Material.GOLD_BLOCK, null),
        HEAD("アタマ屋", "オカシラ堂", "パル子", NamedTextColor.LIGHT_PURPLE, Material.LEATHER_HELMET, GearSlot.HEAD),
        CLOTHING("フク屋", "ワンス・ア・ポン", "ハナガサ", NamedTextColor.AQUA, Material.LEATHER_CHESTPLATE, GearSlot.CLOTHING),
        SHOES("クツ屋", "エビスシューズ", "ヤシガニ店主", NamedTextColor.GREEN, Material.LEATHER_BOOTS, GearSlot.SHOES);

        private final String shopType;
        private final String shopBrand;
        private final String keeper;
        private final NamedTextColor accent;
        private final Material icon;
        private final GearSlot gearSlot;

        ShopKind(String shopType, String shopBrand, String keeper, NamedTextColor accent,
                 Material icon, GearSlot gearSlot) {
            this.shopType = shopType;
            this.shopBrand = shopBrand;
            this.keeper = keeper;
            this.accent = accent;
            this.icon = icon;
            this.gearSlot = gearSlot;
        }

        public String shopType() { return shopType; }
        public String shopBrand() { return shopBrand; }
        public String keeper() { return keeper; }
        public NamedTextColor accent() { return accent; }
        public Material icon() { return icon; }
        public GearSlot gearSlot() { return gearSlot; }

        public ShopKind next() {
            ShopKind[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public ShopKind prev() {
            ShopKind[] vals = values();
            return vals[(ordinal() + vals.length - 1) % vals.length];
        }

        public static ShopKind byName(String raw) {
            if (raw == null || raw.isBlank()) {
                return WEAPON;
            }
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "weapon", "weapons", "buki", "ブキ", "ブキ屋", "武器" -> WEAPON;
                case "head", "hat", "atama", "アタマ", "アタマ屋", "頭" -> HEAD;
                case "clothing", "cloth", "shirt", "fuku", "フク", "フク屋", "服" -> CLOTHING;
                case "shoes", "shoe", "boots", "kutsu", "クツ", "クツ屋", "靴" -> SHOES;
                default -> null;
            };
        }
    }

    public enum GearFilter {
        ALL("すべて表示"),
        BUYABLE_NOW("今買えるギアのみ"),
        UNOWNED("未所持のみ"),
        CATALOG_ONLY("カタログ限定ギア"),
        OWNED("所持済みのみ");

        private final String label;
        GearFilter(String label) { this.label = label; }
        public String label() { return label; }
        public GearFilter next() {
            GearFilter[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public static final class ShopHolder implements InventoryHolder {
        final ShopKind kind;
        final int page;
        final int selectedIndex; // index in filtered item list
        final boolean onlyUnowned;
        final GearFilter gearFilter;
        final WeaponCategory weaponCategory; // null = ALL
        final List<WeaponType> weapons;
        final List<GearItem> gears;
        Inventory inventory;

        ShopHolder(ShopKind kind, int page, int selectedIndex, boolean onlyUnowned,
                   GearFilter gearFilter, WeaponCategory weaponCategory,
                   List<WeaponType> weapons, List<GearItem> gears) {
            this.kind = kind;
            this.page = page;
            this.selectedIndex = selectedIndex;
            this.onlyUnowned = onlyUnowned;
            this.gearFilter = gearFilter == null ? GearFilter.ALL : gearFilter;
            this.weaponCategory = weaponCategory;
            this.weapons = weapons;
            this.gears = gears;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final int SHELF_SIZE = 6;
    private static final int[] SHELF_SLOTS = {46, 47, 48, 49, 50, 51};
    private static final int[] HIGHLIGHT_SLOTS = {37, 38, 39, 40, 41, 42};

    private final SplatoonPlugin plugin;

    public ShopGuiManager(SplatoonPlugin plugin) {
        this.plugin = plugin;
    }

    public void open(Player player, ShopKind kind) {
        open(player, kind == null ? ShopKind.WEAPON : kind, 0, 0, false, GearFilter.ALL, null);
    }

    public void open(Player player, ShopKind kind, int page, int selectedIndex,
                     boolean onlyUnowned, WeaponCategory weaponCat) {
        open(player, kind, page, selectedIndex, onlyUnowned,
                onlyUnowned ? GearFilter.UNOWNED : GearFilter.ALL, weaponCat);
    }

    public void open(Player player, ShopKind kind, int page, int selectedIndex,
                     boolean onlyUnowned, GearFilter gearFilter, WeaponCategory weaponCat) {
        if (plugin.games().isPlaying(player)) {
            player.sendMessage(Text.error("試合中はショップを利用できません。"));
            return;
        }
        GearFilter filter = gearFilter == null ? GearFilter.ALL : gearFilter;
        boolean useFont = plugin.settings().uiCustomHudFont && !plugin.bedrock().isBedrock(player);
        EconomyManager eco = plugin.economy();
        EconomyManager.Wallet wallet = eco.wallet(player);
        boolean unlockAll = player.hasPermission("splatoon.unlockall");
        RankManager.Record rec = plugin.ranks() != null ? plugin.ranks().record(player) : null;
        int playerRank = rec != null ? rec.effectiveRank() : 1;

        List<WeaponType> weaponList = List.of();
        List<GearItem> gearList = List.of();
        int totalItems;

        if (kind == ShopKind.WEAPON) {
            // Grizzco (クマサン印) and Hero Shooter Replica are excluded from the Weapon Shop!
            WeaponCategory safeCat = weaponCat == WeaponCategory.GRIZZCO ? null : weaponCat;
            List<WeaponType> raw = WeaponType.shopInCategory(safeCat);
            List<WeaponType> filtered = new ArrayList<>();
            for (WeaponType w : raw) {
                if (onlyUnowned && eco.ownsWeapon(player, w)) continue;
                filtered.add(w);
            }
            weaponList = filtered;
            weaponCat = safeCat;
            totalItems = weaponList.size();
        } else {
            // Hero gear (ヒーロー装備) is excluded from Gear Shops!
            List<GearItem> raw = GearItem.purchasableInSlot(kind.gearSlot());
            List<GearItem> filtered = new ArrayList<>();
            for (GearItem g : raw) {
                boolean isOwned = eco.ownsGear(player, g);
                boolean catalogLocked = g.isCatalogGear() && wallet.catalogLevel < g.requiredCatalogLevel() && !unlockAll;
                switch (filter) {
                    case ALL -> filtered.add(g);
                    case BUYABLE_NOW -> {
                        if (!isOwned && !catalogLocked) filtered.add(g);
                    }
                    case UNOWNED -> {
                        if (!isOwned) filtered.add(g);
                    }
                    case CATALOG_ONLY -> {
                        if (g.isCatalogGear()) filtered.add(g);
                    }
                    case OWNED -> {
                        if (isOwned) filtered.add(g);
                    }
                }
            }
            gearList = filtered;
            totalItems = gearList.size();
        }

        int totalPages = Math.max(1, (totalItems + SHELF_SIZE - 1) / SHELF_SIZE);
        int safePage = Math.max(0, Math.min(totalPages - 1, page));
        int safeSelected = totalItems == 0 ? -1 : Math.max(0, Math.min(totalItems - 1, selectedIndex));
        if (safeSelected >= 0 && (safeSelected < safePage * SHELF_SIZE
                || safeSelected >= (safePage + 1) * SHELF_SIZE)) {
            safeSelected = safePage * SHELF_SIZE;
        }

        // Title matches Splatoon 3 top HUD: Shop Name + live Ticket/Coin Counter!
        Component title = Component.empty().font(CustomHud.DEFAULT_FONT)
                .append(Component.text(kind.shopBrand() + " [" + kind.shopType() + "]  ", kind.accent(), TextDecoration.BOLD)
                        .font(CustomHud.DEFAULT_FONT));
        if (kind == ShopKind.WEAPON) {
            title = title.append(CustomHud.ticketIcon(useFont))
                    .append(Component.text(" " + String.format(Locale.ROOT, "%03d", wallet.weaponTickets),
                            NamedTextColor.AQUA, TextDecoration.BOLD).font(CustomHud.DEFAULT_FONT));
        } else {
            title = title.append(CustomHud.coinIcon(useFont))
                    .append(Component.text(" " + String.format(Locale.ROOT, "%07d", wallet.coins),
                            NamedTextColor.GOLD, TextDecoration.BOLD).font(CustomHud.DEFAULT_FONT));
        }

        ShopHolder holder = new ShopHolder(kind, safePage, safeSelected, onlyUnowned, filter, weaponCat, weaponList, gearList);
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.inventory = inv;

        // Background framing (Splatoon 3 dark charcoal board)
        ItemStack darkBg = pane(Material.BLACK_STAINED_GLASS_PANE, " ");
        ItemStack midBg = pane(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 54; i++) {
            inv.setItem(i, (i < 9 || i >= 36) ? darkBg : midBg);
        }

        // Row 0: Prev Shop / Shop Banner / Currency HUD / Next Shop
        inv.setItem(0, iconButton("arrow_prev", "◀ " + kind.prev().shopType() + " へ",
                kind.prev().accent(), List.of(kind.prev().shopBrand() + " へ移動")));
        String shopBannerIcon = switch (kind) {
            case WEAPON -> "shop_weapon";
            case HEAD -> "shop_head";
            case CLOTHING -> "shop_clothing";
            case SHOES -> "shop_shoes";
        };
        inv.setItem(4, iconButton(shopBannerIcon, kind.shopBrand() + " (" + kind.shopType() + ")",
                kind.accent(), List.of(
                        "店主: " + kind.keeper(),
                        kind == ShopKind.WEAPON
                                ? "ブキチケットで全 " + WeaponType.shopPurchasableCount() + " 種のブキを交換！（クマサン印・ヒーロー非売品）"
                                : "全 " + GearItem.purchasableInSlot(kind.gearSlot()).size() + " 種 / カタログ Lv." + wallet.catalogLevel,
                        "ページ: " + (safePage + 1) + " / " + totalPages + " (" + totalItems + " 件)")));
        inv.setItem(7, buildWalletCard(wallet, rec, kind, useFont));
        inv.setItem(8, iconButton("arrow_next", kind.next().shopType() + " へ ▶",
                kind.next().accent(), List.of(kind.next().shopBrand() + " へ移動")));

        // Rows 1-3: Center Showcase Card + Keeper Speech + Action Button
        if (kind == ShopKind.WEAPON) {
            WeaponType sel = safeSelected >= 0 ? weaponList.get(safeSelected) : null;
            renderWeaponShowcase(inv, player, sel, wallet, playerRank, useFont);
            String catLabel = weaponCat == null ? "全カテゴリ" : weaponCat.displayName();
            inv.setItem(24, iconButton("shop_filter", "カテゴリ切替 (" + catLabel + ")",
                    NamedTextColor.AQUA, List.of(
                            "左クリック: 次のブキ種カテゴリへ",
                            "右クリック: " + (onlyUnowned ? "すべて表示へ" : "未所持のみ表示へ"))));
        } else {
            GearItem sel = safeSelected >= 0 ? gearList.get(safeSelected) : null;
            renderGearShowcase(inv, player, kind, sel, wallet, useFont);
            inv.setItem(24, iconButton("shop_filter", "絞り込み (" + filter.label() + ")",
                    NamedTextColor.AQUA, List.of(
                            "クリックで切替: すべて → 今買える → 未所持 → カタログ限定 → 所持済み",
                            "現在表示中: " + totalItems + " 件")));
        }

        // Row 4: Red selection highlight bar directly above selected shelf item
        int relSelected = safeSelected - safePage * SHELF_SIZE;
        for (int i = 0; i < SHELF_SIZE; i++) {
            boolean isSel = (i == relSelected && safeSelected >= 0);
            inv.setItem(HIGHLIGHT_SLOTS[i], isSel
                    ? iconButton("shop_select_arrow", "▼ 選択中 ▼", NamedTextColor.RED, List.of("下の商品を選択しています"))
                    : pane(Material.BLACK_STAINED_GLASS_PANE, " "));
        }

        // Row 5: 6-Item Showcase Carousel Shelf + Prev / Next (Shift = ±10 pages) / Back to Plaza
        inv.setItem(45, safePage > 0
                ? iconButton("arrow_prev", "◀ 前の 6 件", NamedTextColor.YELLOW,
                List.of("ページ " + safePage + " / " + totalPages, "Shift+クリックで 10 ページ戻る"))
                : pane(Material.BLACK_STAINED_GLASS_PANE, " "));

        for (int i = 0; i < SHELF_SIZE; i++) {
            int idx = safePage * SHELF_SIZE + i;
            if (idx >= totalItems) {
                inv.setItem(SHELF_SLOTS[i], pane(Material.GRAY_STAINED_GLASS_PANE, " "));
                continue;
            }
            boolean isSel = (idx == safeSelected);
            if (kind == ShopKind.WEAPON) {
                inv.setItem(SHELF_SLOTS[i], buildWeaponShelfItem(player, weaponList.get(idx), isSel, playerRank));
            } else {
                inv.setItem(SHELF_SLOTS[i], buildGearShelfItem(player, gearList.get(idx), isSel));
            }
        }

        inv.setItem(52, safePage + 1 < totalPages
                ? iconButton("arrow_next", "次の 6 件 ▶", NamedTextColor.YELLOW,
                List.of("ページ " + (safePage + 2) + " / " + totalPages, "Shift+クリックで 10 ページ進む"))
                : pane(Material.BLACK_STAINED_GLASS_PANE, " "));
        inv.setItem(53, iconButton("close", "広場へ戻る", NamedTextColor.RED, List.of("ショップを閉じます")));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.55f, 1.25f);
    }

    // ------------------------------------------------------------------
    // Weapon Shop Showcase (Screenshot 1: カンブリアームズ / ブキ屋)
    // ------------------------------------------------------------------

    private void renderWeaponShowcase(Inventory inv, Player player, WeaponType weapon,
                                      EconomyManager.Wallet wallet, int playerRank, boolean useFont) {
        if (weapon == null) {
            inv.setItem(13, button(Material.BARRIER, "該当するブキがありません", NamedTextColor.GRAY,
                    List.of("フィルターを切り替えてください")));
            return;
        }
        EconomyManager eco = plugin.economy();
        boolean owned = eco.ownsWeapon(player, weapon);
        boolean equipped = plugin.loadouts().loadout(player).weapon() == weapon;
        int cost = eco.ticketCost(player, weapon);
        boolean rankMet = playerRank >= weapon.requiredRank();

        // Slot 10: Keeper ブキチ Speech Bubble (exact style of Screenshot 1!)
        List<String> speech = new ArrayList<>();
        if (equipped) {
            speech.add("「現在装備中のブキでし！");
            speech.add("　バトルで大活躍させるでし！」");
        } else if (owned) {
            speech.add("「すでに持っているブキでし！");
            speech.add("　クリックですぐ装備できるでし！」");
        } else if (rankMet) {
            speech.add("「ランク条件クリアでし！");
            speech.add("　ブキチケット ×1 で交換できるでし！」");
        } else {
            speech.add("「ランク " + weapon.requiredRank() + " になったら");
            speech.add("　ブキチケット ×1 で交換できるでし！");
            speech.add("　今すぐ欲しいなら ×3 で先行交換でし！」");
        }
        inv.setItem(10, iconButton("shop_keeper_bukichi", "ブキチ のアドバイス", NamedTextColor.YELLOW, speech));

        // Slot 13: Real 3D Weapon Model Preview!
        ItemStack preview = plugin.weapons().icon(weapon, equipped);
        inv.setItem(13, preview);

        // Slot 15: Splatoon 3 Stat Bars Card (射程 / 攻撃力 / 機動性 + サブ + SP + 必要ポイント)
        int rangeBar = barLevel(weapon.range(), 6.0, 42.0);
        int powerBar = barLevel(weapon.damage() * Math.max(1, weapon.pellets() / 2.0), 3.0, 18.0);
        int mobBar = barLevel(1.0 / Math.max(120.0, weapon.cooldownMs()), 1.0 / 900.0, 1.0 / 120.0);
        int spPts = 180 + (weapon.requiredRank() % 4) * 10;
        inv.setItem(15, iconButton("shop_stats", weapon.displayName() + " 性能データ", NamedTextColor.YELLOW,
                List.of(
                        "射程　: " + gauge(rangeBar),
                        "攻撃力: " + gauge(powerBar),
                        "機動性: " + gauge(mobBar),
                        "",
                        "サブ　　　: " + weapon.subWeapon().displayName(),
                        "スペシャル: " + weapon.specialWeapon().displayName(),
                        "スペシャル必要ポイント: " + spPts + "p",
                        "解放ランク: Lv." + weapon.requiredRank()
                                + (rankMet ? " (到達済み)" : " (現在 Lv." + playerRank + ")")))) ;

        // Slot 22: Action Button (Equip / Exchange with ブキチケット)
        if (equipped) {
            inv.setItem(22, iconButton("shop_equipped", "▶ 現在装備中", NamedTextColor.GREEN,
                    List.of("このブキを装備しています")));
        } else if (owned) {
            inv.setItem(22, iconButton("shop_equip", "このブキを装備する", NamedTextColor.GREEN,
                    List.of("クリックで現在のセットに装備します")));
        } else {
            boolean canAfford = wallet.weaponTickets >= cost;
            inv.setItem(22, iconButton(
                    canAfford ? "shop_buy_ticket" : "shop_locked",
                    "ブキチケット ×" + cost + " で交換する",
                    canAfford ? NamedTextColor.AQUA : NamedTextColor.RED,
                    List.of(
                            rankMet ? "通常交換（必要ランク到達済み）" : "先行交換（ランク Lv." + weapon.requiredRank() + " 未達のため ×3）",
                            "所持ブキチケット: " + wallet.weaponTickets + " 枚",
                            canAfford ? "クリックで購入＆装備！" : "ブキチケットが不足しています（ランクアップで獲得）")));
        }
    }

    private ItemStack buildWeaponShelfItem(Player player, WeaponType w, boolean selected, int playerRank) {
        EconomyManager eco = plugin.economy();
        boolean owned = eco.ownsWeapon(player, w);
        boolean equipped = plugin.loadouts().loadout(player).weapon() == w;
        int cost = eco.ticketCost(player, w);

        ItemStack item = new ItemStack(w.material());
        ItemMeta meta = item.getItemMeta();
        Weapons.applyModel(meta, w.modelId());
        String prefix = selected ? "▶ " : "";
        NamedTextColor col = equipped ? NamedTextColor.GREEN : (owned ? NamedTextColor.AQUA : NamedTextColor.YELLOW);
        meta.displayName(Component.text(prefix + w.displayName(), col, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        if (equipped) {
            lore.add(Component.text("★ 装備中", NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false));
        } else if (owned) {
            lore.add(Component.text("✔ 所持済み（クリックで装備）", NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false));
        } else {
            lore.add(Component.text("ランク " + w.requiredRank()
                    + (playerRank >= w.requiredRank() ? " (解放済み)" : " (先行交換)"), NamedTextColor.GRAY)
                    .decoration(TextDecoration.ITALIC, false));
            lore.add(Component.text("ブキチケット ×" + cost, NamedTextColor.AQUA, TextDecoration.BOLD)
                    .decoration(TextDecoration.ITALIC, false));
        }
        lore.add(Component.text(w.kitSummary(), NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text(selected ? "もう一度クリックで決定！" : "クリックで詳細を見る", NamedTextColor.GOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    // ------------------------------------------------------------------
    // Gear Shop Showcase (Screenshots 2 & 3: アタマ屋 / フク屋 / クツ屋)
    // ------------------------------------------------------------------

    private void renderGearShowcase(Inventory inv, Player player, ShopKind kind, GearItem gear,
                                    EconomyManager.Wallet wallet, boolean useFont) {
        if (gear == null) {
            inv.setItem(13, button(Material.BARRIER, "該当するギアがありません", NamedTextColor.GRAY,
                    List.of("フィルターを切り替えてください")));
            return;
        }
        EconomyManager eco = plugin.economy();
        EconomyManager.OwnedGear owned = eco.ownedGear(player, gear);
        boolean isOwned = owned != null;
        boolean equipped = eco.equippedGearItem(player, gear.slot()) == gear;
        boolean catalogLocked = !isOwned && gear.isCatalogGear()
                && wallet.catalogLevel < gear.requiredCatalogLevel()
                && !player.hasPermission("splatoon.unlockall");
        int rarity = isOwned ? owned.rarity : gear.baseRarity();
        int maxSubs = rarity + 1;

        // Slot 10: Shopkeeper Speech Bubble
        List<String> speech = switch (kind) {
            case HEAD -> isOwned
                    ? List.of("「そのアタマ、もう持ってるっしょ！", "　コインで ★ レア度アップすると ? ギアが増えるよ！」")
                    : catalogLocked
                    ? List.of("「『" + gear.displayName() + "』はカタログ限定だよ！",
                            "　カタログ Lv." + gear.requiredCatalogLevel() + " になったら買えるっしょ！（現在 Lv." + wallet.catalogLevel + "）」")
                    : List.of("「『" + gear.displayName() + "』ちょーイケてるっしょ！", "　" + gear.price() + " コインでどう？」");
            case CLOTHING -> isOwned
                    ? List.of("「…ソノ フク、モウ モッテルネ。", "　★ アップ デ ? ギア 増ヤセルヨ…」")
                    : catalogLocked
                    ? List.of("「…ソノ フク ハ カタログ Lv." + gear.requiredCatalogLevel() + " 限定ダヨ。",
                            "　セメテ カタログ Lv." + gear.requiredCatalogLevel() + " メザセナイ？（現在 Lv." + wallet.catalogLevel + "）」")
                    : List.of("「…『" + gear.displayName() + "』、イカシテルネ。", "　" + gear.price() + " コイン ダヨ…」");
            case SHOES -> isOwned
                    ? List.of("「そいつはもう相棒だな！", "　試合で経験値を貯めて ? ギアを解放するんだぜ！」")
                    : catalogLocked
                    ? List.of("「『" + gear.displayName() + "』はカタログ Lv." + gear.requiredCatalogLevel() + " の品だ！",
                            "　試合でカタログを上げてからまた来な！（現在 Lv." + wallet.catalogLevel + "）」")
                    : List.of("「『" + gear.displayName() + "』で足元キメてこーぜ！", "　" + gear.price() + " コインだ！」");
            default -> List.of("");
        };
        String keeperIconId = switch (kind) {
            case HEAD -> "shop_keeper_head";
            case CLOTHING -> "shop_keeper_clothing";
            case SHOES -> "shop_keeper_shoes";
            default -> "shop_keeper_bukichi";
        };
        inv.setItem(10, iconButton(keeperIconId, kind.keeper(), kind.accent(), speech));

        // Slot 13: 32x32 Custom Pixel-Art Gear Item Preview
        inv.setItem(13, createGearDisplayIcon(gear, owned, equipped, true, useFont, wallet.catalogLevel, catalogLocked));

        // Slot 15: Main Gear + '?' Sub-Gear Slots & EXP Progress Card with 32x32 Ability Icons!
        ItemStack detailCard = new ItemStack(gear.mainAbility().icon());
        ItemMeta detailMeta = detailCard.getItemMeta();
        Weapons.applyAbilityModel(detailMeta, gear.mainAbility());
        detailMeta.displayName(Component.empty().font(CustomHud.DEFAULT_FONT)
                .append(CustomHud.abilityIcon(gear.mainAbility(), useFont))
                .append(Component.text(" " + gear.displayName() + " ギア構成", gear.mainAbility().color(), TextDecoration.BOLD)
                        .font(CustomHud.DEFAULT_FONT))
                .decoration(TextDecoration.ITALIC, false));
        List<Component> statLore = new ArrayList<>();
        statLore.add(Component.empty().font(CustomHud.DEFAULT_FONT)
                .append(Component.text("ブランド: " + gear.brand() + "（付きやすい: ", NamedTextColor.GRAY).font(CustomHud.DEFAULT_FONT))
                .append(CustomHud.abilityBadge(gear.favoredSub(), useFont))
                .append(Component.text("）", NamedTextColor.GRAY).font(CustomHud.DEFAULT_FONT))
                .decoration(TextDecoration.ITALIC, false));
        statLore.add(Component.text("レア度: " + stars(rarity) + "  (? ギア最大 " + maxSubs + " 枠)  /  入手: " + gear.sourceLabel(),
                NamedTextColor.YELLOW).font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
        if (gear.isCatalogGear()) {
            statLore.add(Component.text(catalogLocked
                            ? "🔒 カタログ Lv." + gear.requiredCatalogLevel() + " で購入解放（現在 Lv." + wallet.catalogLevel + "）"
                            : "✔ カタログ Lv." + gear.requiredCatalogLevel() + " 条件クリア！",
                    catalogLocked ? NamedTextColor.RED : NamedTextColor.GREEN)
                    .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
        }
        statLore.add(Component.empty());
        statLore.add(Component.text("【メインギア (1枠)】", NamedTextColor.GOLD, TextDecoration.BOLD)
                .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
        statLore.add(Component.empty().font(CustomHud.DEFAULT_FONT)
                .append(Component.text("  ", NamedTextColor.WHITE).font(CustomHud.DEFAULT_FONT))
                .append(CustomHud.abilityBadge(gear.mainAbility(), useFont))
                .decoration(TextDecoration.ITALIC, false));
        statLore.add(Component.text("    " + gear.mainAbility().description(), NamedTextColor.GRAY)
                .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
        statLore.add(Component.empty());
        statLore.add(Component.text("【サブギア (最大3枠 / レベルアップで ? 解放)】", NamedTextColor.AQUA, TextDecoration.BOLD)
                .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
        for (int i = 0; i < 3; i++) {
            if (isOwned && i < owned.subAbilities.size()) {
                GearAbility subAb = owned.subAbilities.get(i);
                statLore.add(Component.empty().font(CustomHud.DEFAULT_FONT)
                        .append(Component.text("  枠" + (i + 1) + ": ", NamedTextColor.GRAY).font(CustomHud.DEFAULT_FONT))
                        .append(CustomHud.abilityBadge(subAb, useFont))
                        .decoration(TextDecoration.ITALIC, false));
            } else if (i < maxSubs) {
                statLore.add(Component.empty().font(CustomHud.DEFAULT_FONT)
                        .append(Component.text("  枠" + (i + 1) + ": ", NamedTextColor.GRAY).font(CustomHud.DEFAULT_FONT))
                        .append(CustomHud.questionSlotIcon(useFont))
                        .append(Component.text(" 試合でギアEXPを貯めて解放！", NamedTextColor.YELLOW).font(CustomHud.DEFAULT_FONT))
                        .decoration(TextDecoration.ITALIC, false));
            } else {
                statLore.add(Component.text("  枠" + (i + 1) + ": [未拡張] (レア度アップで解放)", NamedTextColor.DARK_GRAY)
                        .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
            }
        }
        if (isOwned) {
            statLore.add(Component.empty());
            if (owned.isFullyUnlocked()) {
                statLore.add(Component.text("ギアEXP: MAX (全 ? スロット解放済み！)", NamedTextColor.GREEN)
                        .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
            } else {
                int need = owned.expNeededForNextSlot();
                int filled = Math.min(8, (int) Math.round(owned.exp * 8.0 / Math.max(1, need)));
                statLore.add(Component.text("次の ? 解放まで: [" + "■".repeat(filled) + "□".repeat(8 - filled)
                        + "] " + owned.exp + "/" + need + " EXP", NamedTextColor.AQUA)
                        .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
            }
        }
        detailMeta.lore(statLore);
        detailCard.setItemMeta(detailMeta);
        inv.setItem(15, detailCard);

        // Slot 22: Buy / Catalog Locked / Equip / Upgrade Rarity Button
        if (!isOwned && catalogLocked) {
            inv.setItem(22, iconButton(
                    "shop_locked",
                    "カタログ Lv." + gear.requiredCatalogLevel() + " で解放（購入不可）",
                    NamedTextColor.RED,
                    List.of(
                            "現在のカタログレベル: Lv." + wallet.catalogLevel
                                    + " (" + wallet.catalogExp + "/" + EconomyManager.CATALOG_EXP_PER_LEVEL + " pt)",
                            "必要カタログレベル: Lv." + gear.requiredCatalogLevel(),
                            "試合に勝利・参加してカタログレベルを上げよう！（1日1勝 +7,500pt）",
                            "解放後の価格: " + String.format(Locale.ROOT, "%,d", gear.price()) + " G")));
        } else if (!isOwned) {
            boolean canAfford = wallet.coins >= gear.price();
            inv.setItem(22, iconButton(
                    canAfford ? "shop_buy_coin" : "shop_locked",
                    "コイン " + String.format(Locale.ROOT, "%,d", gear.price()) + " G で購入する",
                    canAfford ? NamedTextColor.GOLD : NamedTextColor.RED,
                    List.of(
                            "購入すると即座に装備されます！",
                            "所持コイン: " + String.format(Locale.ROOT, "%,d", wallet.coins) + " G",
                            canAfford ? "クリックで購入！" : "コインが不足しています（試合で獲得）")));
        } else if (!equipped) {
            inv.setItem(22, iconButton("shop_equip", "このギアを装備する", NamedTextColor.GREEN,
                    List.of(
                            "左クリック: 装備する",
                            owned.canUpgradeRarity()
                                    ? "右クリック: レア度アップ ★" + (owned.rarity + 1) + " (" + owned.nextUpgradeCost() + " G)"
                                    : "最大レア度 (★2 / ?ギア3枠)")));
        } else if (owned.canUpgradeRarity()) {
            int cost = owned.nextUpgradeCost();
            boolean canAfford = wallet.coins >= cost;
            inv.setItem(22, iconButton(
                    canAfford ? "shop_upgrade" : "shop_locked",
                    "★ レア度アップ (★" + owned.rarity + " → ★" + (owned.rarity + 1) + ")",
                    canAfford ? NamedTextColor.GOLD : NamedTextColor.GRAY,
                    List.of(
                            "現在装備中！",
                            "費用: " + cost + " G / 所持: " + wallet.coins + " G",
                            "? ギアスロットが " + owned.maxSubSlots() + " → " + (owned.maxSubSlots() + 1) + " 枠に増加！")));
        } else {
            inv.setItem(22, iconButton("shop_equipped", "▶ 装備中 (最大レア度 ★2)", NamedTextColor.GREEN,
                    List.of("メイン 1 ギア ＋ 最大 3 つのサブギア枠")));
        }
    }

    private ItemStack buildGearShelfItem(Player player, GearItem g, boolean selected) {
        EconomyManager eco = plugin.economy();
        EconomyManager.Wallet wallet = eco.wallet(player);
        EconomyManager.OwnedGear owned = eco.ownedGear(player, g);
        boolean equipped = eco.equippedGearItem(player, g.slot()) == g;
        boolean useFont = plugin.settings().uiCustomHudFont && !plugin.bedrock().isBedrock(player);
        boolean locked = owned == null && g.isCatalogGear()
                && wallet.catalogLevel < g.requiredCatalogLevel()
                && !player.hasPermission("splatoon.unlockall");
        return createGearDisplayIcon(g, owned, equipped, selected, useFont, wallet.catalogLevel, locked);
    }

    private ItemStack createGearDisplayIcon(GearItem g, EconomyManager.OwnedGear owned,
                                            boolean equipped, boolean selected, boolean useFont,
                                            int catalogLevel, boolean catalogLocked) {
        ItemStack item = new ItemStack(g.iconMaterial());
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof LeatherArmorMeta lam) {
            lam.setColor(g.armorColor());
        }
        Weapons.applyGearModel(meta, g);
        int rarity = owned != null ? owned.rarity : g.baseRarity();
        int maxSubs = rarity + 1;
        NamedTextColor col = equipped ? NamedTextColor.GREEN
                : (owned != null ? NamedTextColor.AQUA
                : (catalogLocked ? NamedTextColor.RED : NamedTextColor.GOLD));
        meta.displayName(Component.text((selected ? "▶ " : "") + (catalogLocked ? "🔒 " : "") + g.displayName(),
                        col, TextDecoration.BOLD)
                .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.text(stars(rarity) + "  " + g.brand(), NamedTextColor.YELLOW)
                .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.empty().font(CustomHud.DEFAULT_FONT)
                .append(Component.text("メイン: ", NamedTextColor.GRAY).font(CustomHud.DEFAULT_FONT))
                .append(CustomHud.abilityBadge(g.mainAbility(), useFont))
                .decoration(TextDecoration.ITALIC, false));

        Component subRow = Component.empty().font(CustomHud.DEFAULT_FONT)
                .append(Component.text("サブ: ", NamedTextColor.GRAY).font(CustomHud.DEFAULT_FONT));
        for (int i = 0; i < 3; i++) {
            if (i > 0) {
                subRow = subRow.append(Component.text(" ").font(CustomHud.DEFAULT_FONT));
            }
            if (owned != null && i < owned.subAbilities.size()) {
                subRow = subRow.append(CustomHud.abilityIcon(owned.subAbilities.get(i), useFont));
            } else if (i < maxSubs) {
                subRow = subRow.append(CustomHud.questionSlotIcon(useFont));
            } else {
                subRow = subRow.append(Component.text("・", NamedTextColor.DARK_GRAY).font(CustomHud.DEFAULT_FONT));
            }
        }
        lore.add(subRow.decoration(TextDecoration.ITALIC, false));

        if (equipped) {
            lore.add(Component.text("売り切れ (★装備中)", NamedTextColor.GREEN)
                    .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
        } else if (owned != null) {
            lore.add(Component.text("売り切れ (所持済み)", NamedTextColor.AQUA)
                    .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
        } else if (catalogLocked) {
            lore.add(Component.text("🔒 カタログ Lv." + g.requiredCatalogLevel() + " で解放 (現在 Lv." + catalogLevel + ")",
                            NamedTextColor.RED, TextDecoration.BOLD)
                    .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
            lore.add(Component.empty().font(CustomHud.DEFAULT_FONT)
                    .append(CustomHud.coinIcon(useFont))
                    .append(Component.text(" " + String.format(Locale.ROOT, "%,d", g.price()) + " G", NamedTextColor.GRAY)
                            .font(CustomHud.DEFAULT_FONT))
                    .decoration(TextDecoration.ITALIC, false));
        } else {
            if (g.isCatalogGear()) {
                lore.add(Component.text("✔ カタログ Lv." + g.requiredCatalogLevel() + " 解放済み", NamedTextColor.LIGHT_PURPLE)
                        .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
            }
            lore.add(Component.empty().font(CustomHud.DEFAULT_FONT)
                    .append(CustomHud.coinIcon(useFont))
                    .append(Component.text(" " + String.format(Locale.ROOT, "%,d", g.price()) + " G", NamedTextColor.GOLD, TextDecoration.BOLD)
                            .font(CustomHud.DEFAULT_FONT))
                    .decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_DYE, ItemFlag.HIDE_UNBREAKABLE);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildWalletCard(EconomyManager.Wallet w, RankManager.Record rec,
                                      ShopKind kind, boolean useFont) {
        ItemStack item = new ItemStack(Material.STICK);
        ItemMeta meta = item.getItemMeta();
        Weapons.applyMenuIcon(meta, "shop_wallet");
        meta.displayName(Component.text("所持通貨・カタログ・ステータス", NamedTextColor.GOLD, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.empty().font(CustomHud.DEFAULT_FONT)
                .append(CustomHud.coinIcon(useFont))
                .append(Component.text(" コイン: " + String.format(Locale.ROOT, "%07d", w.coins) + " G", NamedTextColor.GOLD)
                        .font(CustomHud.DEFAULT_FONT))
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.empty().font(CustomHud.DEFAULT_FONT)
                .append(CustomHud.ticketIcon(useFont))
                .append(Component.text(" ブキチケット: " + String.format(Locale.ROOT, "%03d", w.weaponTickets) + " 枚", NamedTextColor.AQUA)
                        .font(CustomHud.DEFAULT_FONT))
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("カタログ: Lv." + w.catalogLevel
                        + "  (" + w.catalogExp + "/" + EconomyManager.CATALOG_EXP_PER_LEVEL + " pt)",
                NamedTextColor.LIGHT_PURPLE).decoration(TextDecoration.ITALIC, false));
        if (rec != null) {
            lore.add(Component.text("ランク: " + rec.rankLabel() + " / ガチウデマエ: " + rec.udemae.displayName(),
                    NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false));
        }
        lore.add(Component.text("所持ブキ: " + w.ownedWeapons.size() + "/" + WeaponType.shopPurchasableCount()
                + " / 所持ギア: " + w.ownedGears.size() + "/" + GearItem.purchasableCount(), NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    // ------------------------------------------------------------------
    // Click Handler
    // ------------------------------------------------------------------

    public void handleClick(Player player, ShopHolder holder, InventoryClickEvent event) {
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= 54) {
            return;
        }
        if (slot == 0) {
            open(player, holder.kind.prev(), 0, 0, false, GearFilter.ALL, null);
            return;
        }
        if (slot == 8) {
            open(player, holder.kind.next(), 0, 0, false, GearFilter.ALL, null);
            return;
        }
        if (slot == 53) {
            player.closeInventory();
            return;
        }
        if (slot == 45 && holder.page > 0) {
            int step = event.isShiftClick() ? 10 : 1;
            int newPage = Math.max(0, holder.page - step);
            open(player, holder.kind, newPage, newPage * SHELF_SIZE, holder.onlyUnowned, holder.gearFilter, holder.weaponCategory);
            return;
        }
        if (slot == 52) {
            int total = holder.kind == ShopKind.WEAPON ? holder.weapons.size() : holder.gears.size();
            int totalPages = Math.max(1, (total + SHELF_SIZE - 1) / SHELF_SIZE);
            if (holder.page + 1 < totalPages) {
                int step = event.isShiftClick() ? 10 : 1;
                int newPage = Math.min(totalPages - 1, holder.page + step);
                open(player, holder.kind, newPage, newPage * SHELF_SIZE, holder.onlyUnowned, holder.gearFilter, holder.weaponCategory);
            }
            return;
        }
        if (slot == 24) {
            if (holder.kind == ShopKind.WEAPON) {
                if (event.isRightClick()) {
                    open(player, holder.kind, 0, 0, !holder.onlyUnowned, holder.gearFilter, holder.weaponCategory);
                } else {
                    WeaponCategory[] cats = WeaponCategory.values();
                    WeaponCategory nextCat = holder.weaponCategory;
                    for (int tries = 0; tries <= cats.length; tries++) {
                        nextCat = nextCat == null
                                ? cats[0]
                                : (nextCat.ordinal() + 1 < cats.length ? cats[nextCat.ordinal() + 1] : null);
                        if (nextCat != WeaponCategory.GRIZZCO) {
                            break;
                        }
                    }
                    open(player, holder.kind, 0, 0, holder.onlyUnowned, holder.gearFilter, nextCat);
                }
            } else {
                open(player, holder.kind, 0, 0, holder.onlyUnowned, holder.gearFilter.next(), null);
            }
            return;
        }

        // Bottom 6-item shelf click: first click inspects, clicking selected item again executes action!
        for (int i = 0; i < SHELF_SIZE; i++) {
            if (slot == SHELF_SLOTS[i]) {
                int idx = holder.page * SHELF_SIZE + i;
                int total = holder.kind == ShopKind.WEAPON ? holder.weapons.size() : holder.gears.size();
                if (idx >= total) {
                    return;
                }
                if (idx == holder.selectedIndex) {
                    executePrimaryAction(player, holder, event.isRightClick());
                } else {
                    open(player, holder.kind, holder.page, idx, holder.onlyUnowned, holder.gearFilter, holder.weaponCategory);
                }
                return;
            }
        }

        // Center showcase or Action button
        if (slot == 22 || slot == 13) {
            executePrimaryAction(player, holder, event.isRightClick());
        }
    }

    private void executePrimaryAction(Player player, ShopHolder holder, boolean rightClick) {
        if (holder.selectedIndex < 0) {
            return;
        }
        EconomyManager eco = plugin.economy();
        if (holder.kind == ShopKind.WEAPON) {
            if (holder.selectedIndex >= holder.weapons.size()) return;
            WeaponType w = holder.weapons.get(holder.selectedIndex);
            if (eco.ownsWeapon(player, w)) {
                plugin.loadouts().forceFallbackWeapon(player, w);
                player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.5f);
                player.sendMessage(Text.success("武器を「" + w.displayName() + "」に変更しました！"));
            } else {
                eco.buyWeapon(player, w);
            }
            open(player, holder.kind, holder.page, holder.selectedIndex, holder.onlyUnowned, holder.gearFilter, holder.weaponCategory);
            return;
        }

        if (holder.selectedIndex >= holder.gears.size()) return;
        GearItem g = holder.gears.get(holder.selectedIndex);
        EconomyManager.OwnedGear owned = eco.ownedGear(player, g);
        boolean equipped = eco.equippedGearItem(player, g.slot()) == g;
        if (owned == null) {
            eco.buyGear(player, g);
        } else if (!equipped && !rightClick) {
            eco.equipGear(player, g);
            player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.8f, 1.3f);
            player.sendMessage(Text.success("「" + g.displayName() + "」を装備しました！"));
        } else if (owned.canUpgradeRarity()) {
            eco.upgradeGear(player, g);
        } else {
            player.sendMessage(Text.info("「" + g.displayName() + "」は装備中・最大レア度 (★2) です。"));
        }
        open(player, holder.kind, holder.page, holder.selectedIndex, holder.onlyUnowned, holder.gearFilter, holder.weaponCategory);
    }

    // ------------------------------------------------------------------
    // Visual Helpers
    // ------------------------------------------------------------------

    private static int barLevel(double val, double min, double max) {
        double ratio = (val - min) / Math.max(0.0001, max - min);
        return Math.max(1, Math.min(5, (int) Math.round(1.0 + ratio * 4.0)));
    }

    private static String gauge(int level) {
        return "■".repeat(level) + "□".repeat(5 - level);
    }

    private static String stars(int rarity) {
        return "★".repeat(rarity + 1) + "☆".repeat(2 - rarity);
    }

    private static ItemStack pane(Material material, String name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name, NamedTextColor.RED, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack iconButton(String menuIconId, String title, NamedTextColor color, List<String> loreLines) {
        ItemStack item = new ItemStack(Material.STICK);
        ItemMeta meta = item.getItemMeta();
        Weapons.applyMenuIcon(meta, menuIconId);
        meta.displayName(Component.text(title, color, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        if (!loreLines.isEmpty()) {
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) {
                lore.add(Component.text(line, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
            }
            meta.lore(lore);
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack button(Material material, String title, NamedTextColor color, List<String> loreLines) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(title, color, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        if (!loreLines.isEmpty()) {
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) {
                lore.add(Component.text(line, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
            }
            meta.lore(lore);
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE);
        item.setItemMeta(meta);
        return item;
    }
}
