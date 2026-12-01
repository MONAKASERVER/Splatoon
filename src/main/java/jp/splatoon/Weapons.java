package jp.splatoon;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Consumable;
import io.papermc.paper.datacomponent.item.consumable.ItemUseAnimation;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

/** Creates and identifies 3D-modeled main, sub, special weapon items and 32x32 gear textures. */
public final class Weapons {

    public static final String MODEL_PREFIX = "splatoon_weapons/";
    public static final String GEAR_MODEL_PREFIX = "splatoon_gear/";
    public static final String ABILITY_MODEL_PREFIX = "splatoon_ability/";
    public static final String MENU_MODEL_PREFIX = "splatoon_menu/";

    /**
     * Silent, particle-free, non-finishing Consumable component attached to in-match weapons so
     * holding Right-Click in AIR or on BLOCKS activates Minecraft 26.1.2's {@code minecraft:using_item},
     * {@code use_duration}, and {@code use_cycle} 3D weapon animations!
     */
    private static final Consumable WEAPON_USE_ANIM = Consumable.consumable()
            .consumeSeconds(3600.0f)
            .animation(ItemUseAnimation.NONE)
            .hasConsumeParticles(false)
            .sound(Key.key("minecraft", "intentionally_empty"))
            .build();

    private final SplatoonPlugin plugin;
    private final NamespacedKey key;
    private final NamespacedKey subItemKey;
    private final NamespacedKey specialItemKey;

    public Weapons(SplatoonPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "weapon");
        this.subItemKey = new NamespacedKey(plugin, "sub_item");
        this.specialItemKey = new NamespacedKey(plugin, "special_item");
    }

    public NamespacedKey key() {
        return key;
    }

    /** Applies the Java 26.1.2 item_model component (also matched by Geyser v2 mappings). */
    public static void applyModel(ItemMeta meta, String modelId) {
        if (meta == null || modelId == null || modelId.isBlank()) {
            return;
        }
        meta.setItemModel(NamespacedKey.minecraft(MODEL_PREFIX + modelId));
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ENCHANTS);
    }

    /** Applies the 32x32 pixel-art gear item texture model. */
    public static void applyGearModel(ItemMeta meta, GearItem gear) {
        if (meta == null || gear == null) {
            return;
        }
        meta.setItemModel(NamespacedKey.minecraft(GEAR_MODEL_PREFIX + gear.id()));
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_DYE);
    }

    /** Applies the 32x32 pixel-art gear ability badge texture model. */
    public static void applyAbilityModel(ItemMeta meta, GearAbility ability) {
        if (meta == null || ability == null) {
            return;
        }
        meta.setItemModel(NamespacedKey.minecraft(ABILITY_MODEL_PREFIX + ability.name().toLowerCase(java.util.Locale.ROOT)));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ENCHANTS);
    }

    /** Applies a 32x32 custom Splatoon 3 menu icon texture model. */
    public static void applyMenuIcon(ItemMeta meta, String menuIconId) {
        if (meta == null || menuIconId == null || menuIconId.isBlank()) {
            return;
        }
        meta.setItemModel(NamespacedKey.minecraft(MENU_MODEL_PREFIX + menuIconId));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ENCHANTS);
    }

    /** Toggles custom_model_data flag[0] on Roller items so the 3D pack plays vflick_0..5 (タテ振り) vs flick_0..5 (ヨコ振り). */
    public static void setRollerVerticalFlag(ItemStack item, boolean vertical) {
        if (item == null || item.getType().isAir()) {
            return;
        }
        item.setData(DataComponentTypes.CUSTOM_MODEL_DATA,
                io.papermc.paper.datacomponent.item.CustomModelData.customModelData()
                        .addFlag(vertical)
                        .build());
    }

    /** In-match main weapon item (hotbar slot 0) with native 3D hold-to-animate component. */
    public ItemStack create(WeaponType weapon, GameTeam team) {
        ItemStack item = new ItemStack(weapon.material());
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(weapon.displayName(), team.textColor(), TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.text(weapon.category() + " / " + weapon.specialHint(), NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("ダメージ " + trim(damage(weapon))
                        + "  射程 " + (range(weapon) > 0 ? trim(range(weapon)) : "-"),
                NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("サブ: " + weapon.subWeapon().displayName()
                        + " / スペシャル: " + weapon.specialWeapon().displayName(),
                NamedTextColor.LIGHT_PURPLE).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("右クリック長押し: 専用モーション発射/チャージ/コロコロ/傘  2番: サブ  F/3番: SP",
                NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        applyModel(meta, weapon.modelId());
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, weapon.id());
        item.setItemMeta(meta);
        item.setData(DataComponentTypes.CONSUMABLE, WEAPON_USE_ANIM);
        return item;
    }

    /** In-match sub weapon item (hotbar slot 1) so Bedrock and Java players can trigger & charge subs directly. */
    public ItemStack createSubItem(SubWeapon sub, GameTeam team) {
        ItemStack item = new ItemStack(sub.icon());
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("サブ: " + sub.displayName(), NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        boolean chargeable = (sub == SubWeapon.CURLING_BOMB || sub == SubWeapon.FIZZY_BOMB);
        meta.lore(List.of(
                Component.text(sub.description(), NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text(chargeable
                                ? "右クリック長押しで「ため」→ 離して発射！（クリック即投げも可）"
                                : "Qキー または 2番スロットで発動", NamedTextColor.DARK_GRAY)
                        .decoration(TextDecoration.ITALIC, false)));
        applyModel(meta, sub.modelId());
        meta.getPersistentDataContainer().set(subItemKey, PersistentDataType.STRING, sub.id());
        item.setItemMeta(meta);
        if (chargeable) {
            item.setData(DataComponentTypes.CONSUMABLE, WEAPON_USE_ANIM);
        }
        return item;
    }

    /** In-match special weapon item (hotbar slot 2) for Bedrock-friendly activation without offhand swap. */
    public ItemStack createSpecialItem(SpecialType special, GameTeam team, boolean ready) {
        ItemStack item = new ItemStack(special.icon());
        ItemMeta meta = item.getItemMeta();
        String suffix = ready ? " [発動可能!]" : " [チャージ中]";
        meta.displayName(Component.text("SP: " + special.displayName() + suffix,
                        ready ? special.color() : NamedTextColor.GRAY, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text(special.description(), NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text("満タン時にクリック または F キーで発動", NamedTextColor.DARK_GRAY)
                        .decoration(TextDecoration.ITALIC, false)));
        applyModel(meta, special.modelId());
        meta.getPersistentDataContainer().set(specialItemKey, PersistentDataType.STRING, special.id());
        item.setItemMeta(meta);
        return item;
    }

    /** Custom 3D Splatoon 3 Squid model item (all 12 ink colors, Java + Geyser/Bedrock). */
    public ItemStack createSquidModel(InkColor color) {
        return createSwimModel(color, PlayerSpecies.SQUID);
    }

    /** Custom 3D Splatoon 3 Squid or Octoling swim model item (all 12 ink colors, Java + Geyser/Bedrock). */
    public ItemStack createSwimModel(InkColor color, PlayerSpecies species) {
        InkColor c = color == null ? InkColor.ORANGE : color;
        PlayerSpecies sp = species == null ? PlayerSpecies.SQUID : species;
        ItemStack item = new ItemStack(Material.STICK);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(c.colored(c.displayName() + " " + sp.displayName()).decoration(TextDecoration.ITALIC, false));
        applyModel(meta, sp.modelPrefix() + c.id());
        item.setItemMeta(meta);
        return item;
    }

    /** Menu icon with full stats (unlocked view); not usable as an in-match weapon. */
    public ItemStack icon(WeaponType weapon, boolean selected) {
        return icon(weapon, selected, Integer.MAX_VALUE, false);
    }

    /** Menu icon with required-rank display and lock state for a specific player rank. */
    public ItemStack icon(WeaponType weapon, boolean selected, int playerEffectiveRank, boolean lockEnabled) {
        boolean locked = lockEnabled && playerEffectiveRank < weapon.requiredRank();
        ItemStack item = new ItemStack(weapon.material());
        ItemMeta meta = item.getItemMeta();
        NamedTextColor color = locked ? NamedTextColor.DARK_GRAY : (selected ? NamedTextColor.GREEN : weapon.color());
        String prefix = locked ? "🔒 " : (selected ? "▶ " : "");
        String rankSuffix = " [Lv." + weapon.requiredRank() + "]";
        meta.displayName(Component.text(prefix + weapon.displayName() + rankSuffix, color,
                        TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.text(weapon.category(), NamedTextColor.AQUA)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text(weapon.description(), NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("必要ランク: Lv." + weapon.requiredRank()
                        + (locked ? " (未解放・あと " + (weapon.requiredRank() - playerEffectiveRank) + " ランク)" : " (解放済み)"),
                        locked ? NamedTextColor.RED : NamedTextColor.GREEN)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.empty());
        lore.add(stat("ダメージ", trim(damage(weapon))));
        lore.add(stat("射程", range(weapon) > 0 ? trim(range(weapon)) : "-"));
        lore.add(stat("塗り半径", trim(paint(weapon))));
        lore.add(stat("インク消費", trim(ink(weapon))));
        lore.add(stat(weapon.isCharged() ? "チャージ" : "連射間隔",
                weapon.isCharged()
                        ? String.format(java.util.Locale.ROOT, "%.1fs", weapon.chargeMs() / 1000.0)
                        : String.format(java.util.Locale.ROOT, "%.2fs", cooldown(weapon) / 1000.0)));
        lore.add(Component.text("特性: " + weapon.specialHint(), NamedTextColor.YELLOW)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.empty());
        lore.add(Component.text("サブ: " + weapon.subWeapon().displayName(), NamedTextColor.LIGHT_PURPLE)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("  " + weapon.subWeapon().description(), NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("スペシャル: " + weapon.specialWeapon().displayName(),
                        weapon.specialWeapon().color())
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("  " + weapon.specialWeapon().description(), NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false));
        if (locked) {
            lore.add(Component.text("ランク Lv." + weapon.requiredRank() + " 到達で解放されます",
                            NamedTextColor.RED, TextDecoration.BOLD)
                    .decoration(TextDecoration.ITALIC, false));
        } else if (selected) {
            lore.add(Component.text("現在装備中", NamedTextColor.GREEN, TextDecoration.BOLD)
                    .decoration(TextDecoration.ITALIC, false));
        } else {
            lore.add(Component.text("クリックで装備", NamedTextColor.WHITE)
                    .decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lore);
        applyModel(meta, weapon.modelId());
        item.setItemMeta(meta);
        return item;
    }

    /** Category icon using the representative weapon's 3D model. */
    public ItemStack categoryIcon(WeaponCategory category, int count, boolean selectedCategory) {
        return categoryIcon(category, count, count, selectedCategory);
    }

    public ItemStack categoryIcon(WeaponCategory category, int unlocked, int total, boolean selectedCategory) {
        ItemStack item = new ItemStack(Material.STICK);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text((selectedCategory ? "▶ " : "") + category.displayName(),
                        selectedCategory ? NamedTextColor.GREEN : category.color(), TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("解放済み: " + unlocked + " / " + total + " 種",
                                unlocked > 0 ? NamedTextColor.GREEN : NamedTextColor.RED)
                        .decoration(TextDecoration.ITALIC, false),
                Component.empty(),
                Component.text("クリックで一覧を表示", NamedTextColor.WHITE)
                        .decoration(TextDecoration.ITALIC, false)));
        applyModel(meta, category.iconModelId());
        item.setItemMeta(meta);
        return item;
    }

    /** Sub weapon menu display item with its 3D model. */
    public ItemStack subIcon(SubWeapon sub) {
        ItemStack item = new ItemStack(sub.icon());
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("サブ: " + sub.displayName(), NamedTextColor.LIGHT_PURPLE,
                        TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text(sub.description(), NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.empty(),
                Component.text("Qキー / 2番スロットで発動", NamedTextColor.WHITE)
                        .decoration(TextDecoration.ITALIC, false)));
        applyModel(meta, sub.modelId());
        item.setItemMeta(meta);
        return item;
    }

    /** Special weapon menu display item with its 3D model. */
    public ItemStack specialIcon(SpecialType special) {
        ItemStack item = new ItemStack(special.icon());
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("スペシャル: " + special.displayName(), special.color(),
                        TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text(special.description(), NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.empty(),
                Component.text("ゲージ満タンで F キー / 3番スロットで発動", NamedTextColor.WHITE)
                        .decoration(TextDecoration.ITALIC, false)));
        applyModel(meta, special.modelId());
        item.setItemMeta(meta);
        return item;
    }

    public ItemStack filler(Material material) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(" ").decoration(TextDecoration.ITALIC, false));
        item.setItemMeta(meta);
        return item;
    }

    public WeaponType of(ItemStack item) {
        if (item == null || item.getType() == Material.AIR || item.getItemMeta() == null) {
            return null;
        }
        String id = item.getItemMeta().getPersistentDataContainer()
                .get(key, PersistentDataType.STRING);
        return WeaponType.byId(id);
    }

    public SubWeapon subOf(ItemStack item) {
        if (item == null || item.getType() == Material.AIR || item.getItemMeta() == null) {
            return null;
        }
        String id = item.getItemMeta().getPersistentDataContainer()
                .get(subItemKey, PersistentDataType.STRING);
        return SubWeapon.byId(id);
    }

    public SpecialType specialOf(ItemStack item) {
        if (item == null || item.getType() == Material.AIR || item.getItemMeta() == null) {
            return null;
        }
        String id = item.getItemMeta().getPersistentDataContainer()
                .get(specialItemKey, PersistentDataType.STRING);
        return SpecialType.byId(id);
    }

    /** SPLATTERSHOT uses config.yml values so existing servers keep their shooter tuning. */
    private double damage(WeaponType weapon) {
        return weapon == WeaponType.SPLATTERSHOT ? plugin.settings().shotDamage : weapon.damage();
    }

    private double range(WeaponType weapon) {
        return weapon == WeaponType.SPLATTERSHOT ? plugin.settings().shotRange : weapon.range();
    }

    private double paint(WeaponType weapon) {
        return weapon == WeaponType.SPLATTERSHOT ? plugin.settings().shotPaintRadius : weapon.paintRadius();
    }

    private double ink(WeaponType weapon) {
        return weapon == WeaponType.SPLATTERSHOT ? plugin.settings().shotCost : weapon.inkCost();
    }

    private long cooldown(WeaponType weapon) {
        return weapon == WeaponType.SPLATTERSHOT ? plugin.settings().shotCooldownMs : weapon.cooldownMs();
    }

    private static Component stat(String label, String value) {
        return Component.text(label + ": ", NamedTextColor.DARK_GRAY)
                .append(Component.text(value, NamedTextColor.WHITE))
                .decoration(TextDecoration.ITALIC, false);
    }

    /** Creates an in-match Splatoon 3 team signal item ("カモン！" or "ナイス！"). */
    public ItemStack createSignalItem(boolean nice) {
        ItemStack item = new ItemStack(nice ? Material.SUNFLOWER : Material.LIME_DYE);
        ItemMeta meta = item.getItemMeta();
        if (nice) {
            meta.displayName(Component.text("ナイス！", NamedTextColor.GOLD, TextDecoration.BOLD)
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(
                    Component.text("クリックで味方に「ナイス！」を送信", NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("ナイスダマ発動中の味方を応援できます", NamedTextColor.YELLOW)
                            .decoration(TextDecoration.ITALIC, false)));
        } else {
            meta.displayName(Component.text("カモン！ / やられた！", NamedTextColor.AQUA, TextDecoration.BOLD)
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(
                    Component.text("生存中: 味方に「カモン！」＋位置ビーコン", NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("やられ中: 味方に「やられた！」を通知", NamedTextColor.RED)
                            .decoration(TextDecoration.ITALIC, false)));
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        meta.getPersistentDataContainer().set(plugin.signalKey(), PersistentDataType.STRING,
                nice ? "nice" : "comeon");
        item.setItemMeta(meta);
        return item;
    }

    /** Returns "nice", "comeon", or null if the item is not a match signal item. */
    public String signalOf(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return null;
        }
        return item.getItemMeta().getPersistentDataContainer()
                .get(plugin.signalKey(), PersistentDataType.STRING);
    }

    private static String trim(double value) {
        return String.format(java.util.Locale.ROOT, "%.1f", value);
    }
}
