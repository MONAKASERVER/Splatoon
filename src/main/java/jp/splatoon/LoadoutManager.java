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
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Loadout persistence (three saved sets per player) and category/paginated selection menus. */
public final class LoadoutManager {

    public static final int SET_COUNT = 3;

    private static final int[] CATEGORY_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23
    };
    private static final int[] WEAPON_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };
    private static final int[] ABILITY_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41
    };
    private static final int[] SET_SLOTS = {19, 21, 23};

    private final SplatoonPlugin plugin;
    private final Weapons weapons;
    private final File file;
    private final YamlConfiguration data = new YamlConfiguration();
    private final Map<UUID, Profile> cache = new HashMap<>();

    private static final class Profile {
        private final Loadout[] sets = new Loadout[SET_COUNT];
        private int active;

        private Profile() {
            for (int i = 0; i < SET_COUNT; i++) {
                sets[i] = new Loadout();
            }
        }

        private Loadout active() {
            return sets[active];
        }
    }

    /** Immutable, side-effect-free projection used by read-only integrations. */
    public record LoadoutView(WeaponType weapon, int activeSet) {
    }

    public LoadoutManager(SplatoonPlugin plugin, Weapons weapons) {
        this.plugin = plugin;
        this.weapons = weapons;
        this.file = new File(plugin.getDataFolder(), "loadouts.yml");
        load();
    }

    private void load() {
        if (!file.exists()) {
            return;
        }
        try {
            data.load(file);
        } catch (IOException | org.bukkit.configuration.InvalidConfigurationException ex) {
            plugin.getLogger().warning("loadouts.yml を読み込めませんでした: " + ex.getMessage());
        }
    }

    // ---------------------------------------------------------------------
    // Persistence
    // ---------------------------------------------------------------------

    public Loadout loadout(Player player) {
        return profile(player).active();
    }

    public int activeSet(Player player) {
        return profile(player).active;
    }

    public Loadout set(Player player, int index) {
        Profile profile = profile(player);
        return profile.sets[clampSet(index)];
    }

    private Profile profile(Player player) {
        return cache.computeIfAbsent(player.getUniqueId(), this::read);
    }

    private Profile read(UUID uuid) {
        Profile profile = new Profile();
        String base = "players." + uuid + ".";
        boolean migrated = false;
        for (int i = 0; i < SET_COUNT; i++) {
            String setBase = base + "sets." + i + ".";
            if (data.contains(setBase + "weapon") || data.contains(setBase + "head")
                    || data.contains(setBase + "clothing") || data.contains(setBase + "shoes")) {
                apply(profile.sets[i], setBase);
                migrated = true;
            }
        }
        if (!migrated) {
            apply(profile.sets[0], base);
        }
        profile.active = clampSet(data.getInt(base + "active-set", 0));
        return profile;
    }

    /**
     * Returns immutable views of loadouts that already exist in memory or loadouts.yml.
     * It does not populate the runtime cache and never writes player data.
     */
    public Map<UUID, LoadoutView> readOnlyViews() {
        Map<UUID, LoadoutView> result = new HashMap<>();
        ConfigurationSection players = data.getConfigurationSection("players");
        if (players != null) {
            for (String key : players.getKeys(false)) {
                try {
                    UUID uuid = UUID.fromString(key);
                    Profile profile = cache.get(uuid);
                    if (profile == null) {
                        profile = read(uuid);
                    }
                    result.put(uuid, new LoadoutView(profile.active().weapon(), profile.active));
                } catch (IllegalArgumentException ignored) {
                    // Preserve existing invalid sections without surfacing them through the API.
                }
            }
        }
        for (Map.Entry<UUID, Profile> entry : cache.entrySet()) {
            Profile profile = entry.getValue();
            result.put(entry.getKey(), new LoadoutView(profile.active().weapon(), profile.active));
        }
        return Collections.unmodifiableMap(result);
    }

    private void apply(Loadout loadout, String base) {
        WeaponType weapon = WeaponType.byId(data.getString(base + "weapon"));
        if (weapon != null) {
            loadout.weapon(weapon);
        }
        for (GearSlot slot : GearSlot.values()) {
            GearAbility ability = GearAbility.byName(
                    data.getString(base + slot.name().toLowerCase(Locale.ROOT)));
            if (ability != null) {
                loadout.gear(slot, ability);
            }
        }
    }

    /** Equips {@code weapon} if owned (or unlocked when purchase is disabled); returns false when locked. */
    public boolean setWeapon(Player player, WeaponType weapon) {
        if (weapon == null) {
            return false;
        }
        if (plugin.economy() != null && !plugin.economy().ownsWeapon(player, weapon)) {
            int cost = plugin.economy().ticketCost(player, weapon);
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage(Text.error("「" + weapon.displayName() + "」は未購入です。ブキ屋（/splatoon shop weapon）でブキチケット ×"
                    + cost + " と交換してください！"));
            return false;
        }
        if (plugin.ranks() != null && !plugin.settings().economyRequireWeaponPurchase
                && !plugin.ranks().canUseWeapon(player, weapon)) {
            RankManager.Record rec = plugin.ranks().record(player);
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage(Text.error("「" + weapon.displayName() + "」はランク Lv."
                    + weapon.requiredRank() + " で解放されます（現在: " + rec.rankLabel() + "）。"));
            return false;
        }
        forceFallbackWeapon(player, weapon);
        return true;
    }

    /** Updates the active set's weapon without rank check (used for match fallback to starter weapon). */
    public void forceFallbackWeapon(Player player, WeaponType weapon) {
        if (weapon == null) {
            return;
        }
        Profile profile = profile(player);
        profile.active().weapon(weapon);
        data.set(setPath(player, profile.active) + "weapon", weapon.id());
        save();
    }

    public void setGear(Player player, GearSlot slot, GearAbility ability) {
        if (slot == null || ability == null) {
            return;
        }
        Profile profile = profile(player);
        profile.active().gear(slot, ability);
        data.set(setPath(player, profile.active) + slot.name().toLowerCase(Locale.ROOT), ability.name());
        save();
    }

    public void setActiveSet(Player player, int index) {
        Profile profile = profile(player);
        profile.active = clampSet(index);
        data.set("players." + player.getUniqueId() + ".active-set", profile.active);
        save();
    }

    private String setPath(Player player, int index) {
        return "players." + player.getUniqueId() + ".sets." + index + ".";
    }

    private static int clampSet(int index) {
        return Math.max(0, Math.min(SET_COUNT - 1, index));
    }

    private void save() {
        try {
            if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
                plugin.getLogger().warning("データフォルダを作成できませんでした。");
            }
            data.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("loadouts.yml を保存できませんでした: " + ex.getMessage());
        }
    }

    // ---------------------------------------------------------------------
    // Menus
    // ---------------------------------------------------------------------

    public void openMain(Player player) {
        Profile profile = profile(player);
        Loadout loadout = profile.active();
        MenuHolder holder = new MenuHolder(MenuKind.MAIN, null, null, 0);
        Inventory inventory = Bukkit.createInventory(holder, 36,
                Component.text("装備メニュー", NamedTextColor.AQUA, TextDecoration.BOLD));
        holder.inventory = inventory;
        fill(inventory, 36);

        inventory.setItem(4, weapons.subIcon(loadout.weapon().subWeapon()));
        inventory.setItem(6, weapons.specialIcon(loadout.weapon().specialWeapon()));

        ItemStack weaponItem = weapons.icon(loadout.weapon(), true);
        ItemMeta weaponMeta = weaponItem.getItemMeta();
        List<Component> weaponLore = new ArrayList<>(weaponMeta.lore() == null
                ? List.of() : weaponMeta.lore());
        weaponLore.add(Component.empty());
        weaponLore.add(Component.text("クリックで武器を変更（全 " + WeaponType.values().length + " 種）",
                        NamedTextColor.WHITE)
                .decoration(TextDecoration.ITALIC, false));
        weaponMeta.lore(weaponLore);
        weaponItem.setItemMeta(weaponMeta);
        inventory.setItem(10, weaponItem);

        boolean useFont = plugin.settings().uiCustomHudFont && !plugin.bedrock().isBedrock(player);
        for (GearSlot slot : GearSlot.values()) {
            GearItem equipped = plugin.economy().equippedGearItem(player, slot);
            EconomyManager.OwnedGear og = plugin.economy().equippedOwnedGear(player, slot);
            inventory.setItem(slot.menuSlot(), ownedGearIcon(equipped, og, true, useFont, true));
        }
        for (int i = 0; i < SET_SLOTS.length; i++) {
            inventory.setItem(SET_SLOTS[i], setIcon(i, profile));
        }
        inventory.setItem(31, button(Material.BARRIER, "閉じる", NamedTextColor.RED, List.of()));
        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.5f, 1.4f);
    }

    /** Opens the 12-category weapon browser (plus an "all 181 weapons" option). */
    public void openWeaponMenu(Player player) {
        openWeaponCategoryMenu(player);
    }

    public void openWeaponCategoryMenu(Player player) {
        Loadout loadout = loadout(player);
        MenuHolder holder = new MenuHolder(MenuKind.WEAPON_CATEGORY, null, null, 0);
        Inventory inventory = Bukkit.createInventory(holder, 36,
                Component.text("ブキ種を選ぶ（全 " + WeaponType.values().length + " 種）",
                        NamedTextColor.AQUA, TextDecoration.BOLD));
        holder.inventory = inventory;
        fill(inventory, 36);

        WeaponCategory[] categories = WeaponCategory.values();
        WeaponCategory currentCat = loadout.weapon().weaponCategory();
        for (int i = 0; i < categories.length && i < CATEGORY_SLOTS.length; i++) {
            WeaponCategory cat = categories[i];
            int total = WeaponType.inCategory(cat).size();
            int unlocked = plugin.ranks() != null
                    ? plugin.ranks().unlockedWeaponCount(player, cat) : total;
            inventory.setItem(CATEGORY_SLOTS[i],
                    weapons.categoryIcon(cat, unlocked, total, cat == currentCat));
        }
        int totalUnlocked = plugin.ranks() != null
                ? plugin.ranks().unlockedWeaponCount(player, null) : WeaponType.values().length;
        inventory.setItem(25, button(Material.BOOK,
                "全ブキ一覧 (" + totalUnlocked + "/" + WeaponType.values().length + "種解放)",
                NamedTextColor.YELLOW, List.of("すべてのブキを必要ランク順に表示")));
        inventory.setItem(31, button(Material.ARROW, "戻る", NamedTextColor.WHITE, List.of()));
        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.5f, 1.4f);
    }

    /** Opens a paginated weapon list for a category (or null for all 181 weapons). */
    public void openWeaponList(Player player, WeaponCategory category, int page) {
        Loadout loadout = loadout(player);
        List<WeaponType> list = WeaponType.inCategory(category);
        int perPage = WEAPON_SLOTS.length;
        int totalPages = Math.max(1, (list.size() + perPage - 1) / perPage);
        int safePage = Math.max(0, Math.min(totalPages - 1, page));

        MenuHolder holder = new MenuHolder(MenuKind.WEAPON, null, category, safePage);
        String titleText = (category == null ? "全ブキ一覧" : category.displayName())
                + " (" + (safePage + 1) + "/" + totalPages + ")";
        Inventory inventory = Bukkit.createInventory(holder, 54,
                Component.text(titleText, category == null ? NamedTextColor.AQUA : category.color(),
                        TextDecoration.BOLD));
        holder.inventory = inventory;
        fill(inventory, 54);

        int effRank = plugin.ranks() != null ? plugin.ranks().effectiveRank(player) : Integer.MAX_VALUE;
        boolean lockActive = plugin.ranks() != null && plugin.ranks().isWeaponLockActive(player);
        int start = safePage * perPage;
        for (int i = 0; i < perPage && start + i < list.size(); i++) {
            WeaponType weapon = list.get(start + i);
            inventory.setItem(WEAPON_SLOTS[i],
                    weapons.icon(weapon, weapon == loadout.weapon(), effRank, lockActive));
        }

        if (safePage > 0) {
            inventory.setItem(45, button(Material.ARROW, "前のページ", NamedTextColor.YELLOW,
                    List.of("ページ " + safePage + " / " + totalPages)));
        }
        inventory.setItem(49, button(Material.CHEST, "ブキ種へ戻る", NamedTextColor.WHITE,
                List.of("カテゴリ選択画面に戻ります")));
        inventory.setItem(48, button(Material.PAPER, "ページ " + (safePage + 1) + " / " + totalPages,
                NamedTextColor.GRAY, List.of("表示中: " + list.size() + " 種")));
        if (safePage + 1 < totalPages) {
            inventory.setItem(53, button(Material.ARROW, "次のページ", NamedTextColor.YELLOW,
                    List.of("ページ " + (safePage + 2) + " / " + totalPages)));
        }

        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.5f, 1.4f);
    }

    /** Shows ONLY the gear items the player actually owns in {@code slot} (no free ability picking!). */
    public void openGearMenu(Player player, GearSlot slot) {
        openGearMenu(player, slot, 0);
    }

    public void openGearMenu(Player player, GearSlot slot, int page) {
        List<GearItem> ownedList = plugin.economy().ownedGearsInSlot(player, slot);
        int perPage = ABILITY_SLOTS.length;
        int totalPages = Math.max(1, (ownedList.size() + perPage - 1) / perPage);
        int safePage = Math.max(0, Math.min(totalPages - 1, page));

        MenuHolder holder = new MenuHolder(MenuKind.GEAR, slot, null, safePage);
        Inventory inventory = Bukkit.createInventory(holder, 54,
                Component.text("所持" + slot.displayName() + "ギア（着替え " + (safePage + 1) + "/" + totalPages + "）",
                        NamedTextColor.AQUA, TextDecoration.BOLD));
        holder.inventory = inventory;
        fill(inventory, 54);

        boolean useFont = plugin.settings().uiCustomHudFont && !plugin.bedrock().isBedrock(player);
        GearItem equipped = plugin.economy().equippedGearItem(player, slot);
        int start = safePage * perPage;
        for (int i = 0; i < perPage && start + i < ownedList.size(); i++) {
            GearItem g = ownedList.get(start + i);
            EconomyManager.OwnedGear og = plugin.economy().ownedGear(player, g);
            inventory.setItem(ABILITY_SLOTS[i], ownedGearIcon(g, og, g == equipped, useFont, false));
        }
        ShopGuiManager.ShopKind shopKind = switch (slot) {
            case HEAD -> ShopGuiManager.ShopKind.HEAD;
            case CLOTHING -> ShopGuiManager.ShopKind.CLOTHING;
            case SHOES -> ShopGuiManager.ShopKind.SHOES;
        };
        if (safePage > 0) {
            inventory.setItem(45, button(Material.ARROW, "前のページ", NamedTextColor.YELLOW,
                    List.of("ページ " + safePage + "/" + totalPages)));
        }
        inventory.setItem(48, button(Material.ARROW, "戻る", NamedTextColor.WHITE, List.of()));
        inventory.setItem(50, button(Material.GOLD_INGOT,
                shopKind.shopType() + "で新しいギアを買う", NamedTextColor.GOLD,
                List.of("所持数: " + ownedList.size() + "/" + GearItem.purchasableInSlot(slot).size() + " 種",
                        "コインで購入したギアだけがここで装備できます！",
                        "クリックで " + shopKind.shopBrand() + " へ移動")));
        if (safePage + 1 < totalPages) {
            inventory.setItem(53, button(Material.ARROW, "次のページ", NamedTextColor.YELLOW,
                    List.of("ページ " + (safePage + 2) + "/" + totalPages)));
        }
        player.openInventory(inventory);
        player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.5f, 1.4f);
    }

    public boolean handleClick(Player player, MenuHolder holder, int slot) {
        switch (holder.kind) {
            case MAIN -> {
                if (slot == 10) {
                    openWeaponCategoryMenu(player);
                } else {
                    for (GearSlot gearSlot : GearSlot.values()) {
                        if (gearSlot.menuSlot() == slot) {
                            openGearMenu(player, gearSlot);
                            return true;
                        }
                    }
                    for (int i = 0; i < SET_SLOTS.length; i++) {
                        if (SET_SLOTS[i] == slot) {
                            setActiveSet(player, i);
                            player.playSound(player.getLocation(),
                                    Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.4f);
                            player.sendActionBar(Component.text("セット " + (i + 1)
                                    + " に切り替えました", NamedTextColor.AQUA));
                            openMain(player);
                            return true;
                        }
                    }
                    if (slot == 31) {
                        player.closeInventory();
                    }
                }
            }
            case WEAPON_CATEGORY -> {
                if (slot == 31) {
                    openMain(player);
                    return true;
                }
                if (slot == 25) {
                    openWeaponList(player, null, 0);
                    return true;
                }
                WeaponCategory category = categoryAt(slot);
                if (category != null) {
                    openWeaponList(player, category, 0);
                }
            }
            case WEAPON -> {
                if (slot == 49) {
                    openWeaponCategoryMenu(player);
                    return true;
                }
                if (slot == 45 && holder.page > 0) {
                    openWeaponList(player, holder.category, holder.page - 1);
                    return true;
                }
                if (slot == 53) {
                    List<WeaponType> list = WeaponType.inCategory(holder.category);
                    int totalPages = Math.max(1, (list.size() + WEAPON_SLOTS.length - 1) / WEAPON_SLOTS.length);
                    if (holder.page + 1 < totalPages) {
                        openWeaponList(player, holder.category, holder.page + 1);
                    }
                    return true;
                }
                WeaponType weapon = weaponAt(holder.category, holder.page, slot);
                if (weapon != null) {
                    if (setWeapon(player, weapon)) {
                        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.6f);
                        player.sendActionBar(Component.text("装備変更: " + weapon.displayName(), NamedTextColor.GREEN));
                        openMain(player);
                    }
                }
            }
            case GEAR -> {
                if (slot == 45 && holder.slot != null && holder.page > 0) {
                    openGearMenu(player, holder.slot, holder.page - 1);
                    return true;
                }
                if (slot == 53 && holder.slot != null) {
                    List<GearItem> ownedList = plugin.economy().ownedGearsInSlot(player, holder.slot);
                    int totalPages = Math.max(1, (ownedList.size() + ABILITY_SLOTS.length - 1) / ABILITY_SLOTS.length);
                    if (holder.page + 1 < totalPages) {
                        openGearMenu(player, holder.slot, holder.page + 1);
                    }
                    return true;
                }
                if (slot == 48 || slot == 49) {
                    openMain(player);
                    return true;
                }
                if (slot == 50 && holder.slot != null) {
                    ShopGuiManager.ShopKind shopKind = switch (holder.slot) {
                        case HEAD -> ShopGuiManager.ShopKind.HEAD;
                        case CLOTHING -> ShopGuiManager.ShopKind.CLOTHING;
                        case SHOES -> ShopGuiManager.ShopKind.SHOES;
                    };
                    plugin.warpToShop(player, shopKind);
                    return true;
                }
                if (holder.slot != null) {
                    GearItem chosen = ownedGearAt(player, holder.slot, holder.page, slot);
                    if (chosen != null) {
                        plugin.economy().equipGear(player, chosen);
                        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.6f);
                        player.sendActionBar(Component.text("ギア装備: " + chosen.displayName(), NamedTextColor.GREEN));
                        openGearMenu(player, holder.slot, holder.page);
                    }
                }
            }
        }
        return true;
    }

    private WeaponCategory categoryAt(int slot) {
        WeaponCategory[] categories = WeaponCategory.values();
        for (int i = 0; i < CATEGORY_SLOTS.length && i < categories.length; i++) {
            if (CATEGORY_SLOTS[i] == slot) {
                return categories[i];
            }
        }
        return null;
    }

    private WeaponType weaponAt(WeaponCategory category, int page, int slot) {
        List<WeaponType> list = WeaponType.inCategory(category);
        int start = page * WEAPON_SLOTS.length;
        for (int i = 0; i < WEAPON_SLOTS.length && start + i < list.size(); i++) {
            if (WEAPON_SLOTS[i] == slot) {
                return list.get(start + i);
            }
        }
        return null;
    }

    private GearItem ownedGearAt(Player player, GearSlot gearSlot, int page, int invSlot) {
        List<GearItem> ownedList = plugin.economy().ownedGearsInSlot(player, gearSlot);
        int start = Math.max(0, page) * ABILITY_SLOTS.length;
        for (int i = 0; i < ABILITY_SLOTS.length && start + i < ownedList.size(); i++) {
            if (ABILITY_SLOTS[i] == invSlot) {
                return ownedList.get(start + i);
            }
        }
        return null;
    }

    private ItemStack ownedGearIcon(GearItem gear, EconomyManager.OwnedGear og,
                                    boolean equipped, boolean useFont, boolean isMainMenuSlot) {
        ItemStack item = new ItemStack(gear.iconMaterial());
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof org.bukkit.inventory.meta.LeatherArmorMeta lam) {
            lam.setColor(gear.armorColor());
        }
        Weapons.applyGearModel(meta, gear);
        int rarity = og != null ? og.rarity : gear.baseRarity();
        int maxSubs = rarity + 1;
        String stars = "★".repeat(rarity) + "☆".repeat(Math.max(0, 2 - rarity));

        String titlePrefix = isMainMenuSlot
                ? gear.slot().displayName() + ": "
                : (equipped ? "▶ " : "");
        meta.displayName(Component.text(titlePrefix + gear.displayName(),
                        equipped ? NamedTextColor.GREEN : NamedTextColor.AQUA, TextDecoration.BOLD)
                .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));

        List<Component> lore = new ArrayList<>();
        lore.add(Component.text(stars + "  " + gear.brand(), NamedTextColor.YELLOW)
                .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.empty().font(CustomHud.DEFAULT_FONT)
                .append(Component.text("メイン: ", NamedTextColor.GRAY).font(CustomHud.DEFAULT_FONT))
                .append(CustomHud.abilityBadge(gear.mainAbility(), useFont))
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("  " + gear.mainAbility().description(), NamedTextColor.DARK_GRAY)
                .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));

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
        if (og != null) {
            for (GearAbility sub : og.subAbilities) {
                lore.add(Component.empty().font(CustomHud.DEFAULT_FONT)
                        .append(Component.text("  ", NamedTextColor.GRAY).font(CustomHud.DEFAULT_FONT))
                        .append(CustomHud.abilityBadge(sub, useFont))
                        .decoration(TextDecoration.ITALIC, false));
            }
            if (!og.isFullyUnlocked()) {
                lore.add(Component.text("次の ? 解放まで: " + og.exp + "/" + og.expNeededForNextSlot() + " EXP",
                        NamedTextColor.AQUA).font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
            }
        }
        lore.add(Component.empty());
        if (isMainMenuSlot) {
            lore.add(Component.text("クリックで所持ギアを着替える", NamedTextColor.WHITE)
                    .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
        } else {
            lore.add(Component.text(equipped ? "★ 現在装備中" : "クリックでこのギアを装備",
                            equipped ? NamedTextColor.GREEN : NamedTextColor.WHITE)
                    .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack setIcon(int index, Profile profile) {
        Loadout set = profile.sets[index];
        boolean active = index == profile.active;
        ItemStack item = new ItemStack(active ? Material.LIME_DYE : Material.GRAY_DYE);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("セット " + (index + 1) + (active ? " (使用中)" : ""),
                        active ? NamedTextColor.GREEN : NamedTextColor.WHITE, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.text("武器: " + set.weapon().displayName(), NamedTextColor.AQUA)
                .decoration(TextDecoration.ITALIC, false));
        for (GearSlot slot : GearSlot.values()) {
            GearAbility ability = set.gear(slot);
            lore.add(Component.text(slot.displayName() + ": " + ability.displayName(),
                            ability.color())
                    .decoration(TextDecoration.ITALIC, false));
        }
        lore.add(Component.empty());
        lore.add(Component.text(active ? "現在使用中" : "クリックでこのセットに切り替え",
                        active ? NamedTextColor.GREEN : NamedTextColor.WHITE)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack gearIcon(GearSlot slot, GearAbility ability) {
        ItemStack item = new ItemStack(slot.icon());
        ItemMeta meta = item.getItemMeta();
        Weapons.applyAbilityModel(meta, ability);
        meta.displayName(Component.empty().font(CustomHud.DEFAULT_FONT)
                .append(CustomHud.abilityIcon(ability, plugin.settings().uiCustomHudFont))
                .append(Component.text(" " + slot.displayName() + ": " + ability.displayName(),
                        ability.color(), TextDecoration.BOLD).font(CustomHud.DEFAULT_FONT))
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.empty().font(CustomHud.DEFAULT_FONT)
                        .append(CustomHud.abilityBadge(ability, plugin.settings().uiCustomHudFont))
                        .decoration(TextDecoration.ITALIC, false),
                Component.text(ability.description(), NamedTextColor.GRAY)
                        .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false),
                Component.empty(),
                Component.text("クリックで変更", NamedTextColor.WHITE)
                        .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false)));
        meta.setUnbreakable(true);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack gearIcon(GearAbility ability, boolean selected, boolean useFont) {
        ItemStack item = new ItemStack(ability.icon());
        ItemMeta meta = item.getItemMeta();
        Weapons.applyAbilityModel(meta, ability);
        meta.displayName(Component.empty().font(CustomHud.DEFAULT_FONT)
                .append(CustomHud.abilityIcon(ability, useFont))
                .append(Component.text(" " + (selected ? "▶ " : "") + ability.displayName(),
                        selected ? NamedTextColor.GREEN : ability.color(), TextDecoration.BOLD)
                        .font(CustomHud.DEFAULT_FONT))
                .decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.empty().font(CustomHud.DEFAULT_FONT)
                .append(CustomHud.abilityBadge(ability, useFont))
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text(ability.description(), NamedTextColor.GRAY)
                .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text(selected ? "現在装備中" : "クリックで装備",
                        selected ? NamedTextColor.GREEN : NamedTextColor.WHITE)
                .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack button(Material material, String name, NamedTextColor color, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name, color).decoration(TextDecoration.ITALIC, false));
        if (!lore.isEmpty()) {
            List<Component> lines = new ArrayList<>();
            for (String line : lore) {
                lines.add(Component.text(line, NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false));
            }
            meta.lore(lines);
        }
        item.setItemMeta(meta);
        return item;
    }

    private void fill(Inventory inventory, int size) {
        ItemStack filler = weapons.filler(Material.GRAY_STAINED_GLASS_PANE);
        for (int i = 0; i < size; i++) {
            inventory.setItem(i, filler);
        }
    }

    public enum MenuKind {
        MAIN, WEAPON_CATEGORY, WEAPON, GEAR
    }

    public static final class MenuHolder implements InventoryHolder {

        private final MenuKind kind;
        private final GearSlot slot;
        private final WeaponCategory category;
        private final int page;
        private Inventory inventory;

        private MenuHolder(MenuKind kind, GearSlot slot, WeaponCategory category, int page) {
            this.kind = kind;
            this.slot = slot;
            this.category = category;
            this.page = page;
        }

        public MenuKind kind() {
            return kind;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
