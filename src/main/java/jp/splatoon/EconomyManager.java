package jp.splatoon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Manages Splatoon 3 Coins (ギア購入・レア度アップ), Weapon Tickets (ブキチケット),
 * owned weapons, owned gear items with '?' sub-slot leveling (1 Main + 1..3 '?' Sub slots),
 * and the persistent hub currency HUD ({@code economy.yml}).
 */
public final class EconomyManager {

    /** Sub-abilities that can randomly unlock into '?' sub-slots (excludes main-only abilities). */
    private static final GearAbility[] SUB_ROLL_POOL = {
            GearAbility.INK_SAVER_MAIN,
            GearAbility.INK_SAVER_SUB,
            GearAbility.INK_RECOVERY,
            GearAbility.RUN_SPEED,
            GearAbility.SWIM_SPEED,
            GearAbility.INTENSIFY_ACTION,
            GearAbility.SUB_RESIST,
            GearAbility.INK_RESIST,
            GearAbility.QUICK_RESPAWN,
            GearAbility.QUICK_SUPER_JUMP,
            GearAbility.SPECIAL_CHARGE,
            GearAbility.SPECIAL_SAVER,
            GearAbility.SPECIAL_POWER,
            GearAbility.SUB_POWER,
    };

    private static final int[] SLOT_EXP_THRESHOLDS = {400, 800, 1400};
    private static final int[] UPGRADE_COSTS = {3000, 10000}; // ★0->★1, ★1->★2
    public static final int SCRUB_COST = 2000;
    public static final int OVERFLOW_CHUNK_EXP = 1400;
    /** Official Splatoon 3 Catalog progression: 9,500 pt per level, +7,500 pt First Win of the Day (JST 09:00 reset). */
    public static final int CATALOG_EXP_PER_LEVEL = 9500;
    public static final int CATALOG_DAILY_WIN_BONUS = 7500;
    public static final int MAX_CATALOG_LEVEL = 100;

    public static final class OwnedGear {
        public final String gearId;
        /** 0 = ★0 (1 '?' slot), 1 = ★1 (2 '?' slots), 2 = ★2 (3 '?' slots max). */
        public int rarity;
        public int exp;
        public final List<GearAbility> subAbilities = new ArrayList<>(3);

        public OwnedGear(String gearId, int rarity, int exp) {
            this.gearId = gearId;
            this.rarity = Math.max(0, Math.min(2, rarity));
            this.exp = Math.max(0, exp);
        }

        public int maxSubSlots() {
            return rarity + 1; // 1..3
        }

        public int unlockedSubCount() {
            return subAbilities.size();
        }

        public int remainingQuestionSlots() {
            return Math.max(0, maxSubSlots() - subAbilities.size());
        }

        public boolean isFullyUnlocked() {
            return subAbilities.size() >= maxSubSlots();
        }

        public int expNeededForNextSlot() {
            if (isFullyUnlocked()) {
                return 0;
            }
            int idx = Math.min(SLOT_EXP_THRESHOLDS.length - 1, subAbilities.size());
            return SLOT_EXP_THRESHOLDS[idx];
        }

        public boolean canUpgradeRarity() {
            return rarity < 2;
        }

        public int nextUpgradeCost() {
            return rarity < 2 ? UPGRADE_COSTS[rarity] : 0;
        }

        /** Adds gear EXP and rolls any newly unlocked '?' sub-abilities. */
        public List<GearAbility> addExp(int gained, GearItem def) {
            if (gained <= 0 || isFullyUnlocked()) {
                return List.of();
            }
            List<GearAbility> unlocked = new ArrayList<>();
            exp += gained;
            while (!isFullyUnlocked()) {
                int need = expNeededForNextSlot();
                if (exp < need) {
                    break;
                }
                exp -= need;
                GearAbility rolled = rollSubAbility(def);
                subAbilities.add(rolled);
                unlocked.add(rolled);
            }
            if (isFullyUnlocked()) {
                exp = 0;
            }
            return unlocked;
        }

        private static GearAbility rollSubAbility(GearItem def) {
            ThreadLocalRandom rnd = ThreadLocalRandom.current();
            // Brand favored sub-ability has 35% chance (authentic Splatoon brand tendency!)
            if (def != null && def.favoredSub() != null && rnd.nextInt(100) < 35) {
                for (GearAbility allowed : SUB_ROLL_POOL) {
                    if (allowed == def.favoredSub()) {
                        return allowed;
                    }
                }
            }
            return SUB_ROLL_POOL[rnd.nextInt(SUB_ROLL_POOL.length)];
        }
    }

    public static final class Wallet {
        public final UUID uuid;
        public String lastName;
        public long coins;
        public int weaponTickets;
        public int seaSnails;
        public int catalogLevel = 1;
        public int catalogExp = 0;
        public String lastDailyWinDay = "";
        public boolean hubHud = true;
        public PlayerSpecies species = PlayerSpecies.SQUID;
        public boolean speciesChosen = false;
        public final Set<String> ownedWeapons = new LinkedHashSet<>();
        public final Map<String, OwnedGear> ownedGears = new LinkedHashMap<>();
        public final EnumMap<GearSlot, String> equippedGear = new EnumMap<>(GearSlot.class);
        public final EnumMap<GearAbility, Integer> abilityChunks = new EnumMap<>(GearAbility.class);

        Wallet(UUID uuid, String lastName, long starterCoins, int starterTickets) {
            this.uuid = uuid;
            this.lastName = lastName == null ? uuid.toString().substring(0, 8) : lastName;
            this.coins = starterCoins;
            this.weaponTickets = starterTickets;
            ensureStarters();
        }

        public void ensureStarters() {
            ownedWeapons.add(WeaponType.DEFAULT.id());
            for (GearSlot slot : GearSlot.values()) {
                GearItem starter = GearItem.starterFor(slot);
                ownedGears.computeIfAbsent(starter.id(),
                        id -> new OwnedGear(id, starter.baseRarity(), 0));
                String eq = equippedGear.get(slot);
                if (eq == null || !ownedGears.containsKey(eq)) {
                    equippedGear.put(slot, starter.id());
                }
            }
        }
    }

    private final SplatoonPlugin plugin;
    private Settings settings;
    private final File file;
    private final YamlConfiguration data = new YamlConfiguration();
    private final Map<UUID, Wallet> wallets = new HashMap<>();

    public EconomyManager(SplatoonPlugin plugin, Settings settings) {
        this.plugin = plugin;
        this.settings = settings;
        this.file = new File(plugin.getDataFolder(), "economy.yml");
        load();
    }

    public void updateSettings(Settings settings) {
        this.settings = settings;
    }

    public Wallet wallet(Player player) {
        Wallet w = wallets.computeIfAbsent(player.getUniqueId(),
                id -> new Wallet(id, player.getName(), settings.economyStarterCoins, settings.economyStarterTickets));
        w.lastName = player.getName();
        w.ensureStarters();
        return w;
    }

    public Wallet wallet(UUID uuid) {
        Wallet w = wallets.computeIfAbsent(uuid,
                id -> new Wallet(id, null, settings.economyStarterCoins, settings.economyStarterTickets));
        w.ensureStarters();
        return w;
    }

    public Wallet findByName(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return wallet(online);
        }
        for (Wallet w : wallets.values()) {
            if (w.lastName != null && w.lastName.equalsIgnoreCase(name)) {
                return w;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Weapon Tickets & Ownership
    // ------------------------------------------------------------------

    public boolean ownsWeapon(Player player, WeaponType weapon) {
        if (weapon == null) {
            return false;
        }
        if (!settings.economyRequireWeaponPurchase || player.hasPermission("splatoon.unlockall")) {
            return true;
        }
        if (weapon == WeaponType.DEFAULT) {
            return true;
        }
        return wallet(player).ownedWeapons.contains(weapon.id());
    }

    /** 1 ticket when rank requirement is met, 3 tickets for early unlock (Splatoon 3 style). */
    public int ticketCost(Player player, WeaponType weapon) {
        if (weapon == null) {
            return 1;
        }
        int rank = plugin.ranks() != null ? plugin.ranks().effectiveRank(player) : 1;
        return rank >= weapon.requiredRank() ? 1 : 3;
    }

    public boolean buyWeapon(Player player, WeaponType weapon) {
        if (player == null || weapon == null) {
            return false;
        }
        if (!weapon.isShopPurchasable()) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 0.9f);
            player.sendMessage(Text.error("「" + weapon.displayName()
                    + "」は非売品（クマサン印／ヒーローブキ）のためブキ屋では購入できません。"));
            return false;
        }
        Wallet w = wallet(player);
        if (w.ownedWeapons.contains(weapon.id())) {
            player.sendMessage(Text.info("「" + weapon.displayName() + "」はすでに所持しています。"));
            return false;
        }
        int cost = ticketCost(player, weapon);
        if (w.weaponTickets < cost) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage(Text.error("ブキチケットが足りません！（必要: " + cost + " 枚 / 所持: "
                    + w.weaponTickets + " 枚）ランクアップでブキチケットを獲得できます。"));
            return false;
        }
        w.weaponTickets -= cost;
        w.ownedWeapons.add(weapon.id());
        save();
        plugin.loadouts().forceFallbackWeapon(player, weapon);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.4f);
        player.sendMessage(Text.success("「" + weapon.displayName() + "」をブキチケット ×" + cost
                + " で購入し、装備しました！（残りブキチケット: " + w.weaponTickets + " 枚）"));
        return true;
    }

    // ------------------------------------------------------------------
    // Gear Purchase, Rarity Upgrade ('?' slot expansion), Equip & Sub-Abilities
    // ------------------------------------------------------------------

    public boolean ownsGear(Player player, GearItem item) {
        return item != null && wallet(player).ownedGears.containsKey(item.id());
    }

    public OwnedGear ownedGear(Player player, GearItem item) {
        return item == null ? null : wallet(player).ownedGears.get(item.id());
    }

    /** Returns only the gear items {@code player} actually owns in {@code slot} (in catalog order). */
    public List<GearItem> ownedGearsInSlot(Player player, GearSlot slot) {
        Wallet w = wallet(player);
        List<GearItem> list = new ArrayList<>();
        for (GearItem item : GearItem.inSlot(slot)) {
            if (w.ownedGears.containsKey(item.id())) {
                list.add(item);
            }
        }
        if (list.isEmpty()) {
            list.add(GearItem.starterFor(slot));
        }
        return list;
    }

    public GearItem equippedGearItem(Player player, GearSlot slot) {
        Wallet w = wallet(player);
        String id = w.equippedGear.get(slot);
        GearItem item = GearItem.byId(id);
        return item != null && item.slot() == slot ? item : GearItem.starterFor(slot);
    }

    public OwnedGear equippedOwnedGear(Player player, GearSlot slot) {
        GearItem item = equippedGearItem(player, slot);
        Wallet w = wallet(player);
        return w.ownedGears.computeIfAbsent(item.id(),
                k -> new OwnedGear(k, item.baseRarity(), 0));
    }

    public boolean buyGear(Player player, GearItem item) {
        if (player == null || item == null) {
            return false;
        }
        if (!item.isPurchasable() || item.isHeroGear()) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 0.9f);
            player.sendMessage(Text.error("「" + item.displayName()
                    + "」はヒーロー装備（非売品）のためショップでは購入できません。"));
            return false;
        }
        Wallet w = wallet(player);
        if (w.ownedGears.containsKey(item.id())) {
            return upgradeGear(player, item);
        }
        if (item.requiredCatalogLevel() > 0 && w.catalogLevel < item.requiredCatalogLevel()
                && !player.hasPermission("splatoon.unlockall")) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 0.9f);
            player.sendMessage(Text.error("カタログレベルが足りません！（「" + item.displayName()
                    + "」は カタログ Lv." + item.requiredCatalogLevel()
                    + " で解放 / 現在: カタログ Lv." + w.catalogLevel + "）"));
            return false;
        }
        if (w.coins < item.price()) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage(Text.error("コインが足りません！（必要: " + item.price() + " G / 所持: "
                    + w.coins + " G）"));
            return false;
        }
        w.coins -= item.price();
        OwnedGear og = new OwnedGear(item.id(), item.baseRarity(), 0);
        w.ownedGears.put(item.id(), og);
        equipGear(player, item);
        save();
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.5f);
        player.sendMessage(Text.success("「" + item.displayName() + "」を " + item.price()
                + " G で購入し装備しました！（メイン: " + item.mainAbility().displayName()
                + " / ?ギア枠: " + og.maxSubSlots() + " / 残り: " + w.coins + " G）"));
        return true;
    }

    /** Upgrades an owned gear item's rarity (★0 -> ★1 -> ★2), adding 1 new '?' sub-slot (up to 3). */
    public boolean upgradeGear(Player player, GearItem item) {
        if (player == null || item == null) {
            return false;
        }
        Wallet w = wallet(player);
        OwnedGear og = w.ownedGears.get(item.id());
        if (og == null) {
            return false;
        }
        if (!og.canUpgradeRarity()) {
            player.sendMessage(Text.info("「" + item.displayName() + "」はすでに最大レア度（★2 / ?ギア3枠）です。"));
            return false;
        }
        int cost = og.nextUpgradeCost();
        if (w.coins < cost) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage(Text.error("レア度アップのコインが足りません！（必要: " + cost + " G / 所持: "
                    + w.coins + " G）"));
            return false;
        }
        w.coins -= cost;
        og.rarity++;
        save();
        player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.8f, 1.5f);
        player.sendMessage(Text.success("「" + item.displayName() + "」のレア度が ★" + og.rarity
                + " にアップ！ ?ギアスロットが " + og.maxSubSlots() + " 枠になりました！（残り: " + w.coins + " G）"));
        return true;
    }

    public boolean equipGear(Player player, GearItem item) {
        if (player == null || item == null) {
            return false;
        }
        Wallet w = wallet(player);
        if (!w.ownedGears.containsKey(item.id())) {
            player.sendMessage(Text.error("「" + item.displayName() + "」はまだ所持していません。"));
            return false;
        }
        w.equippedGear.put(item.slot(), item.id());
        plugin.loadouts().setGear(player, item.slot(), item.mainAbility());
        save();
        return true;
    }

    /** Returns all unlocked sub-abilities across currently equipped Head, Clothing, and Shoes. */
    public List<GearAbility> equippedSubAbilities(Player player) {
        List<GearAbility> subs = new ArrayList<>(9);
        for (GearSlot slot : GearSlot.values()) {
            OwnedGear og = equippedOwnedGear(player, slot);
            subs.addAll(og.subAbilities);
        }
        return subs;
    }

    /** Formats a gear item's sub-slots as visual symbols (e.g. "●?○○" or "●●?"). */
    public String formatSubSlots(OwnedGear og, boolean useCustomFont) {
        if (og == null) {
            return "?";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 3; i++) {
            if (i > 0) sb.append(" ");
            if (i < og.subAbilities.size()) {
                sb.append("[").append(og.subAbilities.get(i).displayName()).append("]");
            } else if (i < og.maxSubSlots()) {
                sb.append("[?]");
            } else {
                sb.append("[―]");
            }
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------
    // Match Rewards (Coins, Rank-up Weapon Tickets, Gear EXP -> '?' Unlocks)
    // ------------------------------------------------------------------

    public void awardMatchResults(PlayerSession session, RankManager.MatchOutcome outcome,
                                  int goldMedals, int silverMedals, int rankLevelUps) {
        Player player = session.player;
        Wallet w = wallet(player);

        int baseCoins = switch (outcome) {
            case WIN -> settings.economyWinCoins;
            case DRAW -> (settings.economyWinCoins + settings.economyLoseCoins) / 2;
            case LOSS -> settings.economyLoseCoins;
        };
        int paintCoins = Math.min(600, session.paintedBlocks * 2);
        int killCoins = Math.min(400, session.kills * 40);
        int medalCoins = goldMedals * 80 + silverMedals * 30;
        int earnedCoins = baseCoins + paintCoins + killCoins + medalCoins;
        w.coins += earnedCoins;

        int earnedTickets = rankLevelUps * settings.economyTicketsPerRankUp;
        if (earnedTickets > 0) {
            w.weaponTickets += earnedTickets;
        }

        int baseGearExp = switch (outcome) {
            case WIN -> 360;
            case DRAW -> 240;
            case LOSS -> 180;
        };
        int gainedGearExp = baseGearExp + Math.min(300, session.paintedBlocks);

        // Official Splatoon 3 Catalog EXP: Turf War match EXP + First Win of the Day (+7,500 pt, JST 09:00 reset)
        int baseCatalogExp = switch (outcome) {
            case WIN -> 1400;
            case DRAW -> 1100;
            case LOSS -> 800;
        };
        int paintCatalogExp = Math.min(500, session.paintedBlocks);
        boolean dailyBonus = false;
        String todayKey = currentCatalogDayKey();
        if (outcome == RankManager.MatchOutcome.WIN && !todayKey.equals(w.lastDailyWinDay)) {
            w.lastDailyWinDay = todayKey;
            dailyBonus = true;
        }
        int gainedCatalogExp = baseCatalogExp + paintCatalogExp + (dailyBonus ? CATALOG_DAILY_WIN_BONUS : 0);
        int oldCatalogLv = w.catalogLevel;
        int catalogLevelUps = addCatalogExpInternal(w, gainedCatalogExp);

        List<String> unlockLogs = new ArrayList<>();
        for (GearSlot slot : GearSlot.values()) {
            GearItem def = equippedGearItem(player, slot);
            OwnedGear og = equippedOwnedGear(player, slot);
            List<GearAbility> newlyUnlocked = og.addExp(gainedGearExp, def);
            for (GearAbility ab : newlyUnlocked) {
                unlockLogs.add("「" + def.displayName() + "」の ? ギア解放 → 【" + ab.displayName() + "】");
            }
        }
        save();

        if (!player.isOnline()) {
            return;
        }
        player.sendMessage(Text.success("報酬: +" + earnedCoins + " G (所持 " + w.coins + " G)"
                + (earnedTickets > 0 ? " / ブキチケット +" + earnedTickets + " 枚 (所持 " + w.weaponTickets + " 枚)" : "")
                + " / ギアEXP +" + gainedGearExp
                + " / カタログ +" + gainedCatalogExp + "pt"
                + (dailyBonus ? " (★1日1勝ボーナス +" + CATALOG_DAILY_WIN_BONUS + "pt!)" : "")));
        if (catalogLevelUps > 0) {
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.35f);
            List<GearItem> newlyUnlockedGear = GearItem.newlyUnlockedByCatalog(oldCatalogLv, w.catalogLevel);
            StringBuilder gearHint = new StringBuilder();
            if (!newlyUnlockedGear.isEmpty()) {
                gearHint.append(" — 新カタログギア解放: ");
                int show = Math.min(4, newlyUnlockedGear.size());
                for (int i = 0; i < show; i++) {
                    if (i > 0) gearHint.append(" / ");
                    gearHint.append(newlyUnlockedGear.get(i).displayName());
                }
                if (newlyUnlockedGear.size() > show) {
                    gearHint.append(" 他").append(newlyUnlockedGear.size() - show).append("種");
                }
            }
            player.sendMessage(Component.text("★ [カタログレベルアップ!] ", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD)
                    .append(Component.text("カタログ Lv." + oldCatalogLv + " → Lv." + w.catalogLevel + gearHint,
                            NamedTextColor.YELLOW)));
        }
        if (!unlockLogs.isEmpty()) {
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.6f);
            for (String line : unlockLogs) {
                player.sendMessage(Component.text("★ [ギアレベルアップ!] ", NamedTextColor.GOLD, TextDecoration.BOLD)
                        .append(Component.text(line, NamedTextColor.AQUA)));
            }
        }
    }

    /** Returns the official Splatoon 3 daily bonus day key (resets at 09:00 JST). */
    public static String currentCatalogDayKey() {
        return java.time.ZonedDateTime.now(java.time.ZoneId.of("Asia/Tokyo"))
                .minusHours(9)
                .toLocalDate()
                .toString();
    }

    private static int addCatalogExpInternal(Wallet w, int gained) {
        if (gained <= 0) return 0;
        int ups = 0;
        w.catalogExp += gained;
        while (w.catalogExp >= CATALOG_EXP_PER_LEVEL) {
            w.catalogExp -= CATALOG_EXP_PER_LEVEL;
            w.catalogLevel++;
            ups++;
        }
        return ups;
    }

    public int addCatalogExp(Wallet w, int amount) {
        int ups = addCatalogExpInternal(w, Math.max(0, amount));
        save();
        return ups;
    }

    public void setCatalogLevel(Wallet w, int level) {
        w.catalogLevel = Math.max(1, level);
        w.catalogExp = 0;
        save();
    }

    public void addCoins(Wallet w, long delta) {
        w.coins = Math.max(0L, w.coins + delta);
        save();
    }

    public void setCoins(Wallet w, long value) {
        w.coins = Math.max(0L, value);
        save();
    }

    public void addTickets(Wallet w, int delta) {
        w.weaponTickets = Math.max(0, w.weaponTickets + delta);
        save();
    }

    public void setTickets(Wallet w, int value) {
        w.weaponTickets = Math.max(0, value);
        save();
    }

    // ------------------------------------------------------------------
    // Spyke / Murch (スパイキー): Ability Chunks, Scrubbing & Reroll
    // ------------------------------------------------------------------

    public static boolean isSubRollable(GearAbility ability) {
        if (ability == null) return false;
        for (GearAbility a : SUB_ROLL_POOL) {
            if (a == ability) return true;
        }
        return false;
    }

    public int chunkCount(Wallet w, GearAbility ability) {
        return w == null || ability == null ? 0 : w.abilityChunks.getOrDefault(ability, 0);
    }

    public void addChunks(Wallet w, GearAbility ability, int delta) {
        if (w == null || ability == null || delta == 0) return;
        int next = Math.max(0, w.abilityChunks.getOrDefault(ability, 0) + delta);
        if (next == 0) {
            w.abilityChunks.remove(ability);
        } else {
            w.abilityChunks.put(ability, next);
        }
        save();
    }

    public void addSeaSnails(Wallet w, int delta) {
        if (w == null || delta == 0) return;
        w.seaSnails = Math.max(0, w.seaSnails + delta);
        save();
    }

    /** Scrubs all sub-abilities off the equipped gear in {@code slot}, converting them into Ability Chunks. */
    public boolean scrubEquippedGear(Player player, GearSlot slot) {
        Wallet w = wallet(player);
        String gearId = w.equippedGear.get(slot);
        OwnedGear og = gearId == null ? null : w.ownedGears.get(gearId);
        GearItem def = gearId == null ? null : GearItem.byId(gearId);
        if (og == null || def == null) {
            player.sendMessage(Text.error(slot.displayName() + " に装備中のギアが見つかりません。"));
            return false;
        }
        if (og.subAbilities.isEmpty()) {
            player.sendMessage(Text.error("「" + def.displayName() + "」にはクリーニングできる追加ギアパワーがありません。"));
            return false;
        }
        if (w.coins < SCRUB_COST) {
            player.sendMessage(Text.error("ゲソが不足しています（必要: " + SCRUB_COST + " / 所持: " + w.coins + "）。"));
            return false;
        }
        w.coins -= SCRUB_COST;
        List<GearAbility> removed = new ArrayList<>(og.subAbilities);
        og.subAbilities.clear();
        og.exp = 0;
        StringBuilder gained = new StringBuilder();
        for (GearAbility ab : removed) {
            w.abilityChunks.merge(ab, 1, Integer::sum);
            if (!gained.isEmpty()) gained.append(", ");
            gained.append(ab.displayName()).append("x1");
        }
        save();
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_SPLASH, 0.8f, 1.45f);
        player.sendMessage(Text.success("「" + def.displayName() + "」をクリーニングしました！ (-" + SCRUB_COST + " ゲソ)"));
        player.sendMessage(Text.info("獲得したギアパワーのかけら: " + gained));
        return true;
    }

    /** Attaches a chosen sub-ability using Ability Chunks (10 / 20 / 30 chunks depending on duplicates on gear). */
    public boolean addChunkToEquippedGear(Player player, GearSlot slot, GearAbility target) {
        if (!isSubRollable(target)) {
            player.sendMessage(Text.error("「" + (target == null ? "?" : target.displayName())
                    + "」は部位専用ギアパワーのため追加スロットには付与できません。"));
            return false;
        }
        Wallet w = wallet(player);
        String gearId = w.equippedGear.get(slot);
        OwnedGear og = gearId == null ? null : w.ownedGears.get(gearId);
        GearItem def = gearId == null ? null : GearItem.byId(gearId);
        if (og == null || def == null) {
            player.sendMessage(Text.error(slot.displayName() + " に装備中のギアが見つかりません。"));
            return false;
        }
        int existingSame = 0;
        for (GearAbility ab : og.subAbilities) {
            if (ab == target) existingSame++;
        }
        int cost = (existingSame + 1) * 10; // 10 -> 20 -> 30 (Splatoon 3 authentic!)
        int owned = chunkCount(w, target);
        if (owned < cost) {
            player.sendMessage(Text.error("「" + target.displayName() + "」のかけらが不足しています（必要: "
                    + cost + "個 / 所持: " + owned + "個）。"));
            return false;
        }
        w.abilityChunks.put(target, owned - cost);
        if (w.abilityChunks.get(target) <= 0) {
            w.abilityChunks.remove(target);
        }
        GearAbility replaced = null;
        if (og.subAbilities.size() < og.maxSubSlots()) {
            og.subAbilities.add(target);
        } else {
            replaced = og.subAbilities.set(og.subAbilities.size() - 1, target);
            w.abilityChunks.merge(replaced, 1, Integer::sum);
        }
        save();
        player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.7f, 1.5f);
        player.sendMessage(Text.success("「" + def.displayName() + "」に「" + target.displayName()
                + "」を付与しました！ (-" + cost + "個)"
                + (replaced != null ? " ※上書きした「" + replaced.displayName() + "」のかけら+1回収" : "")));
        return true;
    }

    /** Rerolls all sub-abilities on equipped gear using 1 Super Sea Snail, refunding old abilities as chunks. */
    public boolean rerollEquippedGear(Player player, GearSlot slot) {
        Wallet w = wallet(player);
        String gearId = w.equippedGear.get(slot);
        OwnedGear og = gearId == null ? null : w.ownedGears.get(gearId);
        GearItem def = gearId == null ? null : GearItem.byId(gearId);
        if (og == null || def == null) {
            player.sendMessage(Text.error(slot.displayName() + " に装備中のギアが見つかりません。"));
            return false;
        }
        if (w.seaSnails < 1) {
            player.sendMessage(Text.error("スーパーサザエが不足しています（必要: 1個 / 所持: " + w.seaSnails + "個）。"));
            return false;
        }
        w.seaSnails--;
        for (GearAbility old : og.subAbilities) {
            w.abilityChunks.merge(old, 1, Integer::sum);
        }
        og.subAbilities.clear();
        og.exp = 0;
        StringBuilder rolled = new StringBuilder();
        for (int i = 0; i < og.maxSubSlots(); i++) {
            GearAbility next = OwnedGear.rollSubAbility(def);
            og.subAbilities.add(next);
            if (!rolled.isEmpty()) rolled.append(" / ");
            rolled.append(next.displayName());
        }
        save();
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.55f);
        player.sendMessage(Text.success("スーパーサザエで「" + def.displayName() + "」を再抽選しました！"));
        player.sendMessage(Text.info("新しい追加ギアパワー: " + rolled + "（元の能力はかけらとして回収）"));
        return true;
    }

    /** Gives gear EXP directly to all 3 equipped gear pieces (admin test/reward command). */
    public List<String> grantGearExp(Player player, int amount) {
        List<String> unlocked = new ArrayList<>();
        for (GearSlot slot : GearSlot.values()) {
            GearItem def = equippedGearItem(player, slot);
            OwnedGear og = equippedOwnedGear(player, slot);
            for (GearAbility ab : og.addExp(amount, def)) {
                unlocked.add("「" + def.displayName() + "」→ 【" + ab.displayName() + "】");
            }
        }
        save();
        return unlocked;
    }

    // ------------------------------------------------------------------
    // Hub Currency HUD (ActionBar every 20 ticks outside match/squid/wands)
    // ------------------------------------------------------------------

    public void tickHubHud() {
        if (!settings.economyHubHud) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.isOnline() || plugin.games().isPlaying(player)) {
                continue;
            }
            if (plugin.plaza() != null && plugin.plaza().isSquid(player)) {
                continue;
            }
            org.bukkit.inventory.ItemStack hand = player.getInventory().getItemInMainHand();
            if (plugin.paintWand() != null && plugin.paintWand().isWand(hand)) {
                continue;
            }
            if (plugin.lobby() != null && plugin.lobby().isWand(hand)) {
                continue;
            }
            if (plugin.deathZones() != null && plugin.deathZones().isWand(hand)) {
                continue;
            }
            if (plugin.grates() != null && plugin.grates().isNoPhaseWand(hand)) {
                continue;
            }
            Wallet w = wallet(player);
            if (!w.hubHud) {
                continue;
            }
            boolean useFont = settings.uiCustomHudFont && !plugin.bedrock().isBedrock(player);
            RankManager.Record rec = plugin.ranks() != null ? plugin.ranks().record(player) : null;
            player.sendActionBar(CustomHud.hubWalletBar(w, rec, useFont));
        }
    }

    // ------------------------------------------------------------------
    // Persistence (economy.yml)
    // ------------------------------------------------------------------

    public void load() {
        wallets.clear();
        if (!file.exists()) {
            return;
        }
        try {
            data.load(file);
        } catch (IOException | org.bukkit.configuration.InvalidConfigurationException ex) {
            plugin.getLogger().warning("economy.yml を読み込めませんでした: " + ex.getMessage());
            return;
        }
        ConfigurationSection players = data.getConfigurationSection("players");
        if (players == null) {
            return;
        }
        for (String key : players.getKeys(false)) {
            UUID uuid;
            try {
                uuid = UUID.fromString(key);
            } catch (IllegalArgumentException ex) {
                continue;
            }
            ConfigurationSection sec = players.getConfigurationSection(key);
            if (sec == null) {
                continue;
            }
            Wallet w = new Wallet(uuid, sec.getString("name", null),
                    sec.getLong("coins", settings.economyStarterCoins),
                    sec.getInt("weapon-tickets", settings.economyStarterTickets));
            w.catalogLevel = Math.max(1, sec.getInt("catalog-level", 1));
            w.catalogExp = Math.max(0, sec.getInt("catalog-exp", 0));
            w.seaSnails = Math.max(0, sec.getInt("sea-snails", 0));
            w.lastDailyWinDay = sec.getString("last-daily-win-day", "");
            w.hubHud = sec.getBoolean("hub-hud", true);
            w.species = PlayerSpecies.byId(sec.getString("species", "squid"));
            w.speciesChosen = sec.getBoolean("species-chosen", false);
            w.ownedWeapons.addAll(sec.getStringList("owned-weapons"));
            ConfigurationSection chunksSec = sec.getConfigurationSection("ability-chunks");
            if (chunksSec != null) {
                for (String abKey : chunksSec.getKeys(false)) {
                    GearAbility ab = GearAbility.byName(abKey);
                    int amt = chunksSec.getInt(abKey, 0);
                    if (ab != null && amt > 0) {
                        w.abilityChunks.put(ab, amt);
                    }
                }
            }
            ConfigurationSection gearsSec = sec.getConfigurationSection("owned-gears");
            if (gearsSec != null) {
                for (String gid : gearsSec.getKeys(false)) {
                    GearItem def = GearItem.byId(gid);
                    if (def == null) continue;
                    ConfigurationSection gs = gearsSec.getConfigurationSection(gid);
                    if (gs == null) continue;
                    OwnedGear og = new OwnedGear(def.id(),
                            gs.getInt("rarity", def.baseRarity()),
                            gs.getInt("exp", 0));
                    for (String abName : gs.getStringList("subs")) {
                        GearAbility ab = GearAbility.byName(abName);
                        if (ab != null && og.subAbilities.size() < og.maxSubSlots()) {
                            og.subAbilities.add(ab);
                        }
                    }
                    w.ownedGears.put(def.id(), og);
                }
            }
            for (GearSlot slot : GearSlot.values()) {
                String eq = sec.getString("equipped." + slot.name().toLowerCase(Locale.ROOT));
                if (eq != null && w.ownedGears.containsKey(eq)) {
                    w.equippedGear.put(slot, eq);
                }
            }
            w.ensureStarters();
            wallets.put(uuid, w);
        }
    }

    public void save() {
        YamlConfiguration out = new YamlConfiguration();
        for (Wallet w : wallets.values()) {
            String base = "players." + w.uuid + ".";
            out.set(base + "name", w.lastName);
            out.set(base + "coins", w.coins);
            out.set(base + "weapon-tickets", w.weaponTickets);
            out.set(base + "sea-snails", w.seaSnails);
            out.set(base + "catalog-level", w.catalogLevel);
            out.set(base + "catalog-exp", w.catalogExp);
            out.set(base + "last-daily-win-day", w.lastDailyWinDay);
            out.set(base + "hub-hud", w.hubHud);
            out.set(base + "species", w.species == null ? "squid" : w.species.id());
            out.set(base + "species-chosen", w.speciesChosen);
            out.set(base + "owned-weapons", new ArrayList<>(w.ownedWeapons));
            for (Map.Entry<GearAbility, Integer> ce : w.abilityChunks.entrySet()) {
                if (ce.getValue() != null && ce.getValue() > 0) {
                    out.set(base + "ability-chunks." + ce.getKey().name(), ce.getValue());
                }
            }
            for (OwnedGear og : w.ownedGears.values()) {
                String gbase = base + "owned-gears." + og.gearId + ".";
                out.set(gbase + "rarity", og.rarity);
                out.set(gbase + "exp", og.exp);
                List<String> subs = new ArrayList<>(og.subAbilities.size());
                for (GearAbility ab : og.subAbilities) {
                    subs.add(ab.name());
                }
                out.set(gbase + "subs", subs);
            }
            for (GearSlot slot : GearSlot.values()) {
                out.set(base + "equipped." + slot.name().toLowerCase(Locale.ROOT), w.equippedGear.get(slot));
            }
        }
        try {
            if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
                plugin.getLogger().warning("データフォルダを作成できませんでした。");
            }
            out.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("economy.yml を保存できませんでした: " + ex.getMessage());
        }
    }

    public Map<UUID, Wallet> wallets() {
        return Collections.unmodifiableMap(wallets);
    }

    public PlayerSpecies species(Player player) {
        if (player == null) return PlayerSpecies.SQUID;
        PlayerSpecies sp = wallet(player).species;
        return sp == null ? PlayerSpecies.SQUID : sp;
    }

    public boolean hasChosenSpecies(Player player) {
        return player != null && wallet(player).speciesChosen;
    }

    public void setSpecies(Player player, PlayerSpecies species) {
        if (player == null || species == null) return;
        Wallet w = wallet(player);
        w.species = species;
        w.speciesChosen = true;
        save();
    }
}
