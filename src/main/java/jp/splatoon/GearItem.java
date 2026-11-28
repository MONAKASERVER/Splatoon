package jp.splatoon;

import org.bukkit.Color;
import org.bukkit.Material;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Splatoon 3 style purchasable gear catalog across Headgear (アタマ屋), Clothing (フク屋), and Shoes (クツ屋).
 *
 * <p>Each gear piece starts with 1 fixed Main Gear Ability and 1..3 '?' Sub-Gear slots depending on
 * rarity (★0 = max 1 '?' slot for starter/early gear, ★1 = 2 '?' slots, ★2 = max 3 '?' slots).
 * Players earn gear EXP in matches to unlock '?' slots into real sub-abilities, and can also upgrade
 * a gear's rarity in shops with coins.</p>
 */
public enum GearItem {

    // =========================================================================
    // アタマ屋 (HEAD — 12 items: ★0 starter/early -> ★1 mid -> ★2 high)
    // =========================================================================
    WAKABA_KNIT("wakaba_knit", "わかばニット", "バトロイカ", GearSlot.HEAD,
            GearAbility.INK_SAVER_MAIN, GearAbility.INK_RECOVERY, 0, 0, 1, Color.fromRGB(230, 232, 236)),
    RIB_KNIT("rib_knit", "リブニット", "ホッコリー", GearSlot.HEAD,
            GearAbility.INK_RESIST, GearAbility.INK_SAVER_SUB, 0, 300, 1, Color.fromRGB(242, 92, 148)),
    YAKO_MESH("yako_mesh", "ヤコメッシュ", "ヤコ", GearSlot.HEAD,
            GearAbility.RUN_SPEED, GearAbility.SWIM_SPEED, 0, 500, 1, Color.fromRGB(246, 208, 46)),
    BORDER_BEANIE("border_beanie", "ボーダービーニー", "エゾッコ", GearSlot.HEAD,
            GearAbility.OPENING_GAMBIT, GearAbility.SPECIAL_CHARGE, 0, 700, 2, Color.fromRGB(48, 128, 224)),

    PILOT_GOGGLES("pilot_goggles", "パイロットゴーグル", "フォーリマ", GearSlot.HEAD,
            GearAbility.SUB_POWER, GearAbility.SPECIAL_POWER, 1, 1800, 4, Color.fromRGB(168, 118, 66)),
    STUDIO_HEADPHONES("studio_headphones", "スタジオヘッドホン", "フォーリマ", GearSlot.HEAD,
            GearAbility.INK_RECOVERY, GearAbility.INK_SAVER_MAIN, 1, 2200, 5, Color.fromRGB(44, 48, 56)),
    HOTA_HOOD("hota_hood", "ホタパーカーフード", "ホタックス", GearSlot.HEAD,
            GearAbility.SWIM_SPEED, GearAbility.QUICK_RESPAWN, 1, 2500, 6, Color.fromRGB(46, 204, 152)),
    IKA_NORDIC("ika_nordic", "イカノルディック", "アイロニック", GearSlot.HEAD,
            GearAbility.COMEBACK, GearAbility.QUICK_SUPER_JUMP, 1, 2800, 7, Color.fromRGB(224, 62, 74)),

    EMPEROR_CAP("emperor_cap", "エンペラキャップ", "エンペリー", GearSlot.HEAD,
            GearAbility.SPECIAL_CHARGE, GearAbility.SUB_POWER, 2, 5200, 10, Color.fromRGB(245, 228, 110)),
    OCTO_VISOR("octo_visor", "タコゾネスバイザー", "アタリメイド", GearSlot.HEAD,
            GearAbility.LAST_DITCH, GearAbility.INK_SAVER_MAIN, 2, 6000, 12, Color.fromRGB(152, 46, 220)),
    CROWN_GEAR("crown_gear", "クラウンギア", "エンペリー", GearSlot.HEAD,
            GearAbility.TENACITY, GearAbility.SPECIAL_SAVER, 2, 7500, 15, Color.fromRGB(255, 214, 34)),
    HERO_HEADSET("hero_headset", "ヒーローヘッドホン", "アタリメイド", GearSlot.HEAD,
            GearAbility.QUICK_RESPAWN, GearAbility.SWIM_SPEED, 2, 8500, 18, Color.fromRGB(244, 246, 250)),

    // =========================================================================
    // フク屋 (CLOTHING — 12 items: ★0 starter/early -> ★1 mid -> ★2 high)
    // =========================================================================
    WAKABA_TEE("wakaba_tee", "わかばT", "バトロイカ", GearSlot.CLOTHING,
            GearAbility.INK_RECOVERY, GearAbility.INK_SAVER_MAIN, 0, 0, 1, Color.fromRGB(240, 242, 246)),
    IKA_WHITE("ika_white", "イカホワイト", "バトロイカ", GearSlot.CLOTHING,
            GearAbility.INK_SAVER_SUB, GearAbility.INK_RESIST, 0, 300, 1, Color.fromRGB(250, 250, 252)),
    ALOHA_SHIRT("aloha_shirt", "アロハシャツ", "アロメ", GearSlot.CLOTHING,
            GearAbility.QUICK_SUPER_JUMP, GearAbility.INK_RECOVERY, 0, 600, 1, Color.fromRGB(246, 124, 36)),
    BORDER_LONG_T("border_long_t", "ボーダーロングT", "ジモン", GearSlot.CLOTHING,
            GearAbility.SUB_RESIST, GearAbility.INK_SAVER_MAIN, 0, 880, 2, Color.fromRGB(52, 168, 232)),

    MOUNTAIN_PARKA("mountain_parka", "マウンテンパーカ", "シグレニ", GearSlot.CLOTHING,
            GearAbility.NINJA_SQUID, GearAbility.SWIM_SPEED, 1, 1400, 4, Color.fromRGB(48, 168, 92)),
    EZOKKO_PARKA("ezokko_parka", "エゾッコパーカー", "エゾッコ", GearSlot.CLOTHING,
            GearAbility.SPECIAL_SAVER, GearAbility.SPECIAL_CHARGE, 1, 2400, 5, Color.fromRGB(142, 56, 224)),
    ANAAKI_LONGT("anaaki_longt", "アナアキロンT", "アナアキ", GearSlot.CLOTHING,
            GearAbility.HAUNT, GearAbility.INK_SAVER_SUB, 1, 2800, 6, Color.fromRGB(58, 52, 64)),
    HOKKORI_VEST("hokkori_vest", "ホッコリーベスト", "ホッコリー", GearSlot.CLOTHING,
            GearAbility.THERMAL_INK, GearAbility.INK_RESIST, 1, 3200, 8, Color.fromRGB(196, 134, 62)),

    OCTO_JERSEY("octo_jersey", "タコジャージ", "タタキケンサキ", GearSlot.CLOTHING,
            GearAbility.SPECIAL_POWER, GearAbility.INK_SAVER_MAIN, 2, 5400, 10, Color.fromRGB(32, 34, 40)),
    ROYAL_COAT("royal_coat", "ロイヤルコート", "タタキケンサキ", GearSlot.CLOTHING,
            GearAbility.RESPAWN_PUNISHER, GearAbility.RUN_SPEED, 2, 6800, 13, Color.fromRGB(186, 28, 52)),
    SPLATFEST_REPLICA("splatfest_replica", "フェスT レプリカ", "バトロイカ", GearSlot.CLOTHING,
            GearAbility.ABILITY_DOUBLER, GearAbility.SWIM_SPEED, 2, 7800, 15, Color.fromRGB(246, 208, 32)),
    HERO_JACKET("hero_jacket", "ヒーローウェア", "アタリメイド", GearSlot.CLOTHING,
            GearAbility.INTENSIFY_ACTION, GearAbility.SPECIAL_CHARGE, 2, 8800, 18, Color.fromRGB(244, 156, 28)),

    // =========================================================================
    // クツ屋 (SHOES — 12 items: ★0 starter/early -> ★1 mid -> ★2 high)
    // =========================================================================
    CANVAS_HI("canvas_hi", "キャンバスHi", "クラーゲス", GearSlot.SHOES,
            GearAbility.RUN_SPEED, GearAbility.SWIM_SPEED, 0, 0, 1, Color.fromRGB(234, 236, 240)),
    SEAHORSE_HI("seahorse_hi", "シーホースHi", "アイロニック", GearSlot.SHOES,
            GearAbility.SWIM_SPEED, GearAbility.QUICK_SUPER_JUMP, 0, 400, 1, Color.fromRGB(56, 184, 242)),
    ORANGE_ARROWS("orange_arrows", "オレンジアローズ", "ヤコ", GearSlot.SHOES,
            GearAbility.INK_SAVER_MAIN, GearAbility.RUN_SPEED, 0, 700, 1, Color.fromRGB(244, 118, 24)),
    SLIP_ON("slip_on", "スリッポン", "クラーゲス", GearSlot.SHOES,
            GearAbility.QUICK_RESPAWN, GearAbility.INK_RECOVERY, 0, 900, 2, Color.fromRGB(238, 66, 122)),

    CRAZY_ARROWS("crazy_arrows", "クレイジーアローズ", "ヤコ", GearSlot.SHOES,
            GearAbility.STEALTH_JUMP, GearAbility.QUICK_SUPER_JUMP, 1, 1800, 4, Color.fromRGB(154, 226, 36)),
    MOTOCROSS_BOOTS("motocross_boots", "モトクロスブーツ", "ロッケンベルグ", GearSlot.SHOES,
            GearAbility.DROP_ROLLER, GearAbility.RUN_SPEED, 1, 2400, 5, Color.fromRGB(64, 70, 82)),
    NUBUCK_BOOTS("nubuck_boots", "ヌバックブーツ", "ロッケンベルグ", GearSlot.SHOES,
            GearAbility.INK_RESIST, GearAbility.SUB_RESIST, 1, 2900, 7, Color.fromRGB(186, 134, 72)),
    ROCKIN_CHERRY("rockin_cherry", "ロッキンチェリー", "アナアキ", GearSlot.SHOES,
            GearAbility.OBJECT_SHREDDER, GearAbility.SUB_POWER, 1, 3400, 8, Color.fromRGB(198, 28, 62)),

    EMPEROR_BOOTS("emperor_boots", "エンペラブーツ", "エンペリー", GearSlot.SHOES,
            GearAbility.SPECIAL_CHARGE, GearAbility.SWIM_SPEED, 2, 5500, 10, Color.fromRGB(248, 246, 236)),
    OCTO_BOOTS("octo_boots", "タコゾネスブーツ", "アタリメイド", GearSlot.SHOES,
            GearAbility.INK_SAVER_SUB, GearAbility.INTENSIFY_ACTION, 2, 6400, 12, Color.fromRGB(48, 34, 62)),
    GOLD_HI_CUT("gold_hi_cut", "ゴールドハイカット", "エンペリー", GearSlot.SHOES,
            GearAbility.SPECIAL_POWER, GearAbility.SPECIAL_SAVER, 2, 7600, 15, Color.fromRGB(255, 206, 28)),
    HERO_BOOTS("hero_boots", "ヒーローブーツ", "アタリメイド", GearSlot.SHOES,
            GearAbility.QUICK_SUPER_JUMP, GearAbility.INK_RECOVERY, 2, 8600, 18, Color.fromRGB(42, 168, 244));

    private final String id;
    private final String displayName;
    private final String brand;
    private final GearSlot slot;
    private final GearAbility mainAbility;
    private final GearAbility favoredSub;
    private final int baseRarity; // 0 = 1 '?' slot, 1 = 2 '?' slots, 2 = 3 '?' slots
    private final int price;
    private final int requiredRank;
    private final Color armorColor;

    GearItem(String id, String displayName, String brand, GearSlot slot,
             GearAbility mainAbility, GearAbility favoredSub,
             int baseRarity, int price, int requiredRank, Color armorColor) {
        this.id = id;
        this.displayName = displayName;
        this.brand = brand;
        this.slot = slot;
        this.mainAbility = mainAbility;
        this.favoredSub = favoredSub;
        this.baseRarity = baseRarity;
        this.price = price;
        this.requiredRank = requiredRank;
        this.armorColor = armorColor;
    }

    public String id() { return id; }
    public String displayName() { return displayName; }
    public String brand() { return brand; }
    public GearSlot slot() { return slot; }
    public GearAbility mainAbility() { return mainAbility; }
    public GearAbility favoredSub() { return favoredSub; }
    public int baseRarity() { return baseRarity; }
    public int price() { return price; }
    public int requiredRank() { return requiredRank; }
    public Color armorColor() { return armorColor; }

    public Material iconMaterial() {
        return switch (slot) {
            case HEAD -> Material.LEATHER_HELMET;
            case CLOTHING -> Material.LEATHER_CHESTPLATE;
            case SHOES -> Material.LEATHER_BOOTS;
        };
    }

    public static GearItem starterFor(GearSlot slot) {
        return switch (slot) {
            case HEAD -> WAKABA_KNIT;
            case CLOTHING -> WAKABA_TEE;
            case SHOES -> CANVAS_HI;
        };
    }

    public static List<GearItem> inSlot(GearSlot slot) {
        List<GearItem> list = new ArrayList<>();
        for (GearItem item : values()) {
            if (item.slot == slot) {
                list.add(item);
            }
        }
        return list;
    }

    public static GearItem byId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (GearItem item : values()) {
            if (item.id.equalsIgnoreCase(norm) || item.name().equalsIgnoreCase(norm)) {
                return item;
            }
        }
        return null;
    }
}
