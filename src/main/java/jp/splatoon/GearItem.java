package jp.splatoon;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Color;
import org.bukkit.Material;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Complete Splatoon 3 gear catalog (870 official items across Headgear, Clothing, and Shoes),
 * loaded from {@code /gear_catalog.json} bundled in the plugin JAR.
 *
 * <p>Includes official Japanese names, brands, brand-favored sub-abilities, main abilities,
 * rarities (★0 = 1 '?' slot, ★1 = 2 '?' slots, ★2 = 3 '?' slots), official Coin prices,
 * official Catalog Level requirements (Lv.1..100), Hero Mode non-purchasable flags,
 * and dominant armor colors extracted from the official 32x32 textures.</p>
 */
public final class GearItem {

    private final String id;
    private final String displayName;
    private final String brand;
    private final GearSlot slot;
    private final GearAbility mainAbility;
    private final GearAbility favoredSub;
    private final int baseRarity; // 0 = 1 '?' slot, 1 = 2 '?' slots, 2 = 3 '?' slots
    private final int price;
    private final int requiredCatalogLevel; // 0 = no catalog level requirement; 1..100 = catalog gated
    private final String source; // SHOP, CATALOG, SALMON, AMIIBO, EVENT, SIDE_ORDER, HERO
    private final boolean purchasable;
    private final boolean hero;
    private final boolean starter;
    private final Color armorColor;

    private static final GearItem[] ALL;
    private static final List<GearItem> PURCHASABLE_ALL;
    private static final Map<String, GearItem> BY_ID = new HashMap<>();
    private static final EnumMap<GearSlot, List<GearItem>> BY_SLOT = new EnumMap<>(GearSlot.class);
    private static final EnumMap<GearSlot, List<GearItem>> PURCHASABLE_BY_SLOT = new EnumMap<>(GearSlot.class);
    private static final EnumMap<GearSlot, GearItem> STARTERS = new EnumMap<>(GearSlot.class);

    static {
        for (GearSlot gs : GearSlot.values()) {
            BY_SLOT.put(gs, new ArrayList<>());
            PURCHASABLE_BY_SLOT.put(gs, new ArrayList<>());
        }
        List<GearItem> loaded = new ArrayList<>(900);
        List<GearItem> purchasable = new ArrayList<>(900);

        try (InputStream in = GearItem.class.getResourceAsStream("/gear_catalog.json")) {
            if (in == null) {
                throw new IllegalStateException("Missing bundled resource /gear_catalog.json");
            }
            JsonArray arr = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonArray();
            for (JsonElement el : arr) {
                JsonObject obj = el.getAsJsonObject();
                String id = obj.get("id").getAsString().toLowerCase(Locale.ROOT);
                String name = obj.get("name").getAsString();
                String brand = obj.get("brand").getAsString();
                GearSlot slot = GearSlot.valueOf(obj.get("slot").getAsString());
                GearAbility main = GearAbility.byName(obj.get("main").getAsString());
                if (main == null) main = GearAbility.INK_SAVER_MAIN;
                GearAbility favored = GearAbility.byName(obj.get("favored").getAsString());
                if (favored == null) favored = GearAbility.INK_RECOVERY;
                int rarity = Math.max(0, Math.min(2, obj.get("rarity").getAsInt()));
                int price = Math.max(0, obj.get("price").getAsInt());
                int catalogLevel = Math.max(0, obj.get("catalogLevel").getAsInt());
                String source = obj.get("source").getAsString();
                boolean isPurchasable = obj.get("purchasable").getAsBoolean();
                boolean isHero = obj.get("hero").getAsBoolean();
                boolean isStarter = obj.get("starter").getAsBoolean();
                JsonArray rgb = obj.getAsJsonArray("rgb");
                Color color = Color.fromRGB(
                        Math.max(0, Math.min(255, rgb.get(0).getAsInt())),
                        Math.max(0, Math.min(255, rgb.get(1).getAsInt())),
                        Math.max(0, Math.min(255, rgb.get(2).getAsInt())));

                GearItem item = new GearItem(id, name, brand, slot, main, favored,
                        rarity, price, catalogLevel, source, isPurchasable, isHero, isStarter, color);
                loaded.add(item);
                BY_ID.put(id, item);
                BY_SLOT.get(slot).add(item);
                if (isPurchasable) {
                    purchasable.add(item);
                    PURCHASABLE_BY_SLOT.get(slot).add(item);
                }
                if (isStarter) {
                    STARTERS.put(slot, item);
                }
            }
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to load /gear_catalog.json", ex);
        }

        for (GearSlot gs : GearSlot.values()) {
            BY_SLOT.put(gs, Collections.unmodifiableList(BY_SLOT.get(gs)));
            PURCHASABLE_BY_SLOT.put(gs, Collections.unmodifiableList(PURCHASABLE_BY_SLOT.get(gs)));
            if (!STARTERS.containsKey(gs) && !BY_SLOT.get(gs).isEmpty()) {
                STARTERS.put(gs, BY_SLOT.get(gs).getFirst());
            }
        }
        ALL = loaded.toArray(new GearItem[0]);
        PURCHASABLE_ALL = Collections.unmodifiableList(purchasable);

        // Seamless migration aliases for legacy 36 synthetic IDs -> authentic Splatoon 3 gear IDs
        alias("wakaba_knit", "hed_fst000");
        alias("rib_knit", "hed_knt002");
        alias("yako_mesh", "hed_cap000");
        alias("border_beanie", "hed_knt001");
        alias("pilot_goggles", "hed_eye000");
        alias("studio_headphones", "hed_hdp000");
        alias("hota_hood", "hed_hat000");
        alias("ika_nordic", "hed_knt006");
        alias("emperor_cap", "hed_cap005");
        alias("octo_visor", "hed_eye004");
        alias("crown_gear", "hed_acc003");
        alias("hero_headset", "hed_msn000");

        alias("wakaba_tee", "clt_fst001");
        alias("ika_white", "clt_tes000");
        alias("aloha_shirt", "clt_sht004");
        alias("border_long_t", "clt_tel000");
        alias("mountain_parka", "clt_jkt000");
        alias("ezokko_parka", "clt_prk000");
        alias("anaaki_longt", "clt_tel003");
        alias("hokkori_vest", "clt_vst000");
        alias("octo_jersey", "clt_jkt005");
        alias("royal_coat", "clt_jkt010");
        alias("splatfest_replica", "clt_hap001");
        alias("hero_jacket", "clt_msn000");

        alias("canvas_hi", "shs_fst000");
        alias("seahorse_hi", "shs_shi003");
        alias("orange_arrows", "shs_shi000");
        alias("slip_on", "shs_slo000");
        alias("crazy_arrows", "shs_shi002");
        alias("motocross_boots", "shs_bot000");
        alias("nubuck_boots", "shs_bot001");
        alias("rockin_cherry", "shs_bot002");
        alias("emperor_boots", "shs_bot005");
        alias("octo_boots", "shs_bot004");
        alias("gold_hi_cut", "shs_shi006");
        alias("hero_boots", "shs_msn000");
    }

    private static void alias(String legacyId, String targetId) {
        GearItem target = BY_ID.get(targetId);
        if (target != null) {
            BY_ID.putIfAbsent(legacyId.toLowerCase(Locale.ROOT), target);
        }
    }

    private GearItem(String id, String displayName, String brand, GearSlot slot,
                     GearAbility mainAbility, GearAbility favoredSub,
                     int baseRarity, int price, int requiredCatalogLevel,
                     String source, boolean purchasable, boolean hero, boolean starter, Color armorColor) {
        this.id = id;
        this.displayName = displayName;
        this.brand = brand;
        this.slot = slot;
        this.mainAbility = mainAbility;
        this.favoredSub = favoredSub;
        this.baseRarity = baseRarity;
        this.price = price;
        this.requiredCatalogLevel = requiredCatalogLevel;
        this.source = source;
        this.purchasable = purchasable;
        this.hero = hero;
        this.starter = starter;
        this.armorColor = armorColor;
    }

    public String id() { return id; }
    public String name() { return id; }
    public String displayName() { return displayName; }
    public String brand() { return brand; }
    public GearSlot slot() { return slot; }
    public GearAbility mainAbility() { return mainAbility; }
    public GearAbility favoredSub() { return favoredSub; }
    public int baseRarity() { return baseRarity; }
    public int price() { return price; }
    public int requiredCatalogLevel() { return requiredCatalogLevel; }
    public boolean isCatalogGear() { return requiredCatalogLevel > 0; }
    public String source() { return source; }
    public boolean isPurchasable() { return purchasable; }
    public boolean isHeroGear() { return hero; }
    public boolean isStarter() { return starter; }
    public Color armorColor() { return armorColor; }

    public String sourceLabel() {
        return switch (source) {
            case "CATALOG" -> "カタログ Lv." + requiredCatalogLevel;
            case "HERO" -> "ヒーロー装備 (非売品)";
            case "SALMON" -> "サーモンラン報酬";
            case "AMIIBO" -> "amiibo限定ギア";
            case "SIDE_ORDER" -> "サイド・オーダー";
            case "EVENT" -> "限定イベントギア";
            default -> "ショップ";
        };
    }

    public Material iconMaterial() {
        return switch (slot) {
            case HEAD -> Material.LEATHER_HELMET;
            case CLOTHING -> Material.LEATHER_CHESTPLATE;
            case SHOES -> Material.LEATHER_BOOTS;
        };
    }

    public static GearItem[] values() {
        return ALL;
    }

    public static int purchasableCount() {
        return PURCHASABLE_ALL.size();
    }

    public static GearItem starterFor(GearSlot slot) {
        return STARTERS.get(slot);
    }

    public static List<GearItem> inSlot(GearSlot slot) {
        return BY_SLOT.getOrDefault(slot, List.of());
    }

    /** Returns only shop-purchasable gear in {@code slot} (excludes non-purchasable Hero gear). */
    public static List<GearItem> purchasableInSlot(GearSlot slot) {
        return PURCHASABLE_BY_SLOT.getOrDefault(slot, List.of());
    }

    /** Returns all Catalog gear unlocked when advancing from {@code oldLv} to {@code newLv}. */
    public static List<GearItem> newlyUnlockedByCatalog(int oldLv, int newLv) {
        if (newLv <= oldLv) {
            return List.of();
        }
        List<GearItem> unlocked = new ArrayList<>();
        for (GearItem item : PURCHASABLE_ALL) {
            int req = item.requiredCatalogLevel;
            if (req > oldLv && req <= newLv) {
                unlocked.add(item);
            }
        }
        return unlocked;
    }

    public static GearItem byId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return BY_ID.get(raw.trim().toLowerCase(Locale.ROOT));
    }
}
