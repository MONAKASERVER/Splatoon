package jp.splatoon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scoreboard.Scoreboard;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Per-player match state plus everything needed to restore the hub appearance. */
public final class PlayerSession {

    public final Player player;
    public final UUID uuid;
    public final WeaponType weapon;
    public final Loadout loadout;
    private final List<GearAbility> subAbilities;
    private final Weapons weapons;
    public GameTeam team;
    private Location spawn;

    public double ink;
    public long lastShotAt;
    public long lastBombAt;
    public long lastInkDamageAt;
    public long lastAttackerAt;
    public UUID lastAttacker;
    public int kills;
    public int assists;
    public int deaths;
    public int paintedBlocks;
    public int specialUses;
    public int jumpTargets;
    public int niceCount;
    public int currentKillStreak;
    public int maxKillStreak;
    public long lastSignalAt;
    public final java.util.Map<UUID, Long> recentDamagers = new java.util.HashMap<>();
    /** Temporary damage-reduction armor granted by Squid Roll / Squid Surge. */
    public long squidArmorUntil;
    public long lastSquidRollAt;
    public int wallChargeTicks;
    public boolean wallSurgeReady;
    public double prevSwimDirX;
    public double prevSwimDirZ;
    public long prevSwimAt;
    /** Ink Flow State (Ver.11.0.0) expiry timestamp and recent kill/assist credit. */
    public long flowUntil;
    public int recentFlowCredit;
    public long lastFlowCreditAt;
    public Component actionHint;
    public long actionHintUntil;
    /** AFK detection during active matches. */
    public long lastActivityAt;
    public double lastAfkX;
    public double lastAfkZ;
    public float lastAfkYaw;
    public boolean afkWarned;
    public boolean damageAllowed;
    public boolean restoring;
    public boolean alive = true;
    public long protectedUntil;
    public PlayerSpecies species = PlayerSpecies.SQUID;

    public boolean charging;
    public long chargeStartedAt;
    public boolean chargeFullNotified;
    public boolean subCharging;
    public long subChargeStartedAt;
    public double subChargePoints;
    public int subChargeStage;
    public Location subShakeLastLoc;
    public boolean wasHandRaised;
    public long handRaisedSince;
    public boolean rollingActive;
    public long lastRollTickAt;
    public boolean brellaShieldOpen;
    public long brellaCanopyCooldownUntil;
    public int dualieRollsLeft = 2;
    public long dualieRollResetAt;
    public long dualieTurretUntil;
    public int snipewriterShotsLeft;
    public int burstShotsLeft;
    public long nextBurstAt;
    public long shieldUntil;
    public boolean superJumpCharging;
    public boolean superJumping;
    public boolean spawnLandingChoosing;
    public boolean squidForm;
    public boolean submergedInInk;
    public boolean climbingWall;
    private ItemStack tacticalMapItem;

    /** Splatoon-style special gauge (0-100). Activated with the swap-hands key or after 5s. */
    public double special;
    public long specialReadyAt;
    public long glowImmuneUntil;
    public boolean teamBehind;
    private long matchStartedAt;
    private long matchEndsAt;
    private long respawnedAt;

    private final Location savedLocation;
    private final Location savedRespawnLocation;
    private final GameMode savedGameMode;
    private final ItemStack[] savedStorage;
    private final ItemStack[] savedArmor;
    private final ItemStack savedOffhand;
    private final int savedHeldSlot;
    private final double savedHealth;
    private final int savedFood;
    private final float savedSaturation;
    private final float savedExp;
    private final int savedLevel;
    private final float savedWalkSpeed;
    private final boolean savedAllowFlight;
    private final boolean savedFlying;
    private final boolean savedCanPickup;
    private final int savedFireTicks;
    private final Collection<PotionEffect> savedEffects;
    private final Component savedDisplayName;
    private final Component savedListName;
    private final Scoreboard savedScoreboard;

    public PlayerSession(Player player, GameTeam team, Weapons weapons, Loadout loadout) {
        this(player, team, weapons, loadout, List.of());
    }

    public PlayerSession(Player player, GameTeam team, Weapons weapons, Loadout loadout,
                         List<GearAbility> subAbilities) {
        this.player = player;
        this.uuid = player.getUniqueId();
        this.team = team;
        this.weapons = weapons;
        this.loadout = loadout;
        this.subAbilities = subAbilities == null ? List.of() : List.copyOf(subAbilities);
        this.weapon = loadout.weapon();

        PlayerInventory inventory = player.getInventory();
        this.savedLocation = player.getLocation().clone();
        Location respawnLocation = player.getRespawnLocation();
        this.savedRespawnLocation = respawnLocation == null ? null : respawnLocation.clone();
        this.savedGameMode = player.getGameMode();
        this.savedStorage = copy(inventory.getStorageContents());
        this.savedArmor = copy(inventory.getArmorContents());
        this.savedOffhand = inventory.getItemInOffHand().clone();
        this.savedHeldSlot = inventory.getHeldItemSlot();
        this.savedHealth = player.getHealth();
        this.savedFood = player.getFoodLevel();
        this.savedSaturation = player.getSaturation();
        this.savedExp = player.getExp();
        this.savedLevel = player.getLevel();
        this.savedWalkSpeed = player.getWalkSpeed();
        this.savedAllowFlight = player.getAllowFlight();
        this.savedFlying = player.isFlying();
        this.savedCanPickup = player.getCanPickupItems();
        this.savedFireTicks = player.getFireTicks();
        this.savedEffects = new ArrayList<>(player.getActivePotionEffects());
        this.savedDisplayName = player.displayName();
        Component listName = player.playerListName();
        this.savedListName = listName == null ? player.displayName() : listName;
        this.savedScoreboard = player.getScoreboard();
    }

    // ------------------------------------------------------------------
    // Gear counts and modifiers
    // ------------------------------------------------------------------

    /** Effective count combining Main abilities + unlocked '?' Sub abilities (doubled by Ability Doubler). */
    public int count(GearAbility ability) {
        int mainCount = loadout.count(ability);
        int subCount = 0;
        for (GearAbility sub : subAbilities) {
            if (sub == ability) {
                subCount++;
            }
        }
        int effectiveSub = subCount > 0 ? (subCount + 1) / 2 : 0; // 1-2 subs -> +1, 3 subs -> +2
        int base = mainCount + effectiveSub;
        if (base == 0) {
            return 0;
        }
        if (ability != GearAbility.ABILITY_DOUBLER
                && loadout.count(GearAbility.ABILITY_DOUBLER) > 0) {
            return base * 2;
        }
        return base;
    }

    public boolean has(GearAbility ability) {
        return count(ability) > 0;
    }

    private boolean openingActive() {
        return matchStartedAt > 0 && System.currentTimeMillis() - matchStartedAt < 30_000L;
    }

    private boolean comebackActive() {
        return respawnedAt > 0 && System.currentTimeMillis() - respawnedAt < 20_000L;
    }

    private boolean lastDitchActive() {
        long now = System.currentTimeMillis();
        return (matchEndsAt > 0 && matchEndsAt - now <= 30_000L) || teamBehind;
    }

    /** Splatoon 3 Gear Points (GP): Main = 10 GP, Sub = 3 GP (6 GP with Ability Doubler), max 57 GP. */
    public int gearPoints(GearAbility ability) {
        int mainCount = loadout.count(ability);
        int subCount = 0;
        for (GearAbility sub : subAbilities) {
            if (sub == ability) {
                subCount++;
            }
        }
        int subWeight = (ability != GearAbility.ABILITY_DOUBLER
                && loadout.count(GearAbility.ABILITY_DOUBLER) > 0) ? 6 : 3;
        return Math.min(57, mainCount * 10 + subCount * subWeight);
    }

    /**
     * Splatoon 3 diminishing-returns curve (0.0 .. 1.0 over 0 .. 57 GP).
     * Early investment gives strong value (10 GP ≈ 30%, 20 GP ≈ 52%, 30 GP ≈ 69%, 57 GP = 100%).
     */
    public double diminishedEffect(GearAbility ability) {
        int gp = gearPoints(ability);
        if (gp <= 0) {
            return 0.0;
        }
        double ratio = Math.min(57.0, gp) / 57.0;
        return 1.0 - Math.pow(1.0 - ratio, 1.85);
    }

    public double mainInkCostMultiplier() {
        double multiplier = 1.0 - 0.45 * diminishedEffect(GearAbility.INK_SAVER_MAIN);
        if (comebackActive()) {
            multiplier *= 1.0 - 0.10 * count(GearAbility.COMEBACK);
        }
        if (openingActive()) {
            multiplier *= 1.0 - 0.10 * count(GearAbility.OPENING_GAMBIT);
        }
        if (lastDitchActive()) {
            multiplier *= 1.0 - 0.15 * count(GearAbility.LAST_DITCH);
        }
        return Math.max(0.45, multiplier);
    }

    public double bombInkCostMultiplier() {
        return Math.max(0.50, 1.0 - 0.40 * diminishedEffect(GearAbility.INK_SAVER_SUB));
    }

    public double regenMultiplier() {
        double multiplier = 1.0 + 0.65 * diminishedEffect(GearAbility.INK_RECOVERY);
        if (comebackActive()) {
            multiplier *= 1.0 + 0.15 * count(GearAbility.COMEBACK);
        }
        if (lastDitchActive()) {
            multiplier *= 1.0 + 0.25 * count(GearAbility.LAST_DITCH);
        }
        if (teamBehind) {
            multiplier *= 1.0 + 0.10 * count(GearAbility.TENACITY);
        }
        return multiplier;
    }

    public boolean isInkFlowActive() {
        return System.currentTimeMillis() < flowUntil;
    }

    public double walkSpeedMultiplier() {
        double multiplier = 1.0 + 0.32 * diminishedEffect(GearAbility.RUN_SPEED);
        if (comebackActive()) {
            multiplier *= 1.0 + 0.05 * count(GearAbility.COMEBACK);
        }
        if (openingActive()) {
            multiplier *= 1.0 + 0.15 * count(GearAbility.OPENING_GAMBIT);
        }
        if (isInkFlowActive()) {
            multiplier *= 1.15;
        }
        return Math.min(1.65, multiplier);
    }

    public double bombPowerMultiplier() {
        return 1.0 + 0.45 * diminishedEffect(GearAbility.SUB_POWER)
                + 0.15 * count(GearAbility.OBJECT_SHREDDER);
    }

    public double spreadMultiplier() {
        return Math.max(0.20, 1.0 - 0.70 * diminishedEffect(GearAbility.INTENSIFY_ACTION));
    }

    public double inkResistance() {
        double base = 0.85 * diminishedEffect(GearAbility.INK_RESIST);
        if (isInkFlowActive()) {
            base += 0.45;
        }
        return Math.min(1.0, base);
    }

    public int protectionBonusTicks() {
        return (int) Math.round(70.0 * diminishedEffect(GearAbility.QUICK_RESPAWN));
    }

    /** Super Jump windup ticks (base 24 = 1.2s, reduced by Quick Super Jump with diminishing curve). */
    public int superJumpWindupTicks() {
        return Math.max(7, 24 - (int) Math.round(16.0 * diminishedEffect(GearAbility.QUICK_SUPER_JUMP)));
    }

    /** Super Jump airborne flight ticks (base 26 = 1.3s, reduced by Quick Super Jump with diminishing curve). */
    public int superJumpFlightTicks() {
        return Math.max(11, 26 - (int) Math.round(14.0 * diminishedEffect(GearAbility.QUICK_SUPER_JUMP)));
    }

    public void assignTacticalMap(ItemStack mapItem) {
        this.tacticalMapItem = mapItem == null ? null : mapItem.clone();
    }

    /** Fraction of the special gauge kept on death. */
    public double specialRetention() {
        return Math.min(0.92, 0.50 + 0.42 * diminishedEffect(GearAbility.SPECIAL_SAVER));
    }

    public double specialGainMultiplier() {
        double multiplier = 1.0 + 0.55 * diminishedEffect(GearAbility.SPECIAL_CHARGE);
        if (openingActive()) {
            multiplier *= 1.0 + 0.20 * count(GearAbility.OPENING_GAMBIT);
        }
        if (teamBehind) {
            multiplier *= 1.0 + 0.30 * count(GearAbility.TENACITY);
        }
        return multiplier;
    }

    public void addSpecial(double amount) {
        if (amount <= 0) {
            return;
        }
        special = Math.min(100.0, special + amount * specialGainMultiplier());
    }

    public boolean specialFull() {
        return special >= 100.0;
    }

    /** Applies the death gauge penalty, including the killer's Respawn Punisher. */
    public void applyDeathPenalty(PlayerSession killer) {
        double retention = specialRetention();
        if (killer != null) {
            retention *= Math.max(0.10, 1.0 - 0.25 * killer.count(GearAbility.RESPAWN_PUNISHER));
        }
        special = Math.max(0.0, special * retention);
        specialReadyAt = 0L;
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    public Location savedLocation() {
        return savedLocation.clone();
    }

    public void assignSpawn(Location spawn) {
        this.spawn = spawn == null ? null : spawn.clone();
    }

    public Location spawnLocation() {
        return spawn == null ? null : spawn.clone();
    }

    public void assignTeam(GameTeam team) {
        this.team = team;
    }

    /** Marks the start of the playing phase so timed abilities can measure elapsed time. */
    public void beginPlaying(long durationMs) {
        long now = System.currentTimeMillis();
        matchStartedAt = now;
        matchEndsAt = now + durationMs;
        respawnedAt = 0L;
        special = 0.0;
        specialReadyAt = 0L;
        teamBehind = false;
        glowImmuneUntil = 0L;
    }

    /** Puts the player into the arena with the selected weapon, gear and team colours. */
    public void apply(double maxInk, Location spawn, Scoreboard board, Component displayName) {
        PlayerInventory inventory = player.getInventory();
        player.closeInventory();
        player.setGameMode(GameMode.ADVENTURE);
        player.teleport(spawn);
        player.setFallDistance(0);
        player.setFireTicks(0);
        player.setHealth(player.getMaxHealth());
        player.setFoodLevel(20);
        player.setSaturation(20f);
        player.clearActivePotionEffects();
        player.setCanPickupItems(false);
        player.setWalkSpeed(matchWalkSpeed());
        player.setAllowFlight(false);
        player.setFlying(false);
        player.setNoDamageTicks(0);
        player.displayName(displayName);
        player.playerListName(displayName);
        player.setScoreboard(board);

        inventory.clear();
        inventory.setArmorContents(createArmor(team, loadout));
        giveMatchHotbar(inventory);
        inventory.setItemInOffHand(new ItemStack(Material.AIR));
        inventory.setHeldItemSlot(0);

        ink = maxInk;
        kills = 0;
        assists = 0;
        deaths = 0;
        paintedBlocks = 0;
        specialUses = 0;
        jumpTargets = 0;
        niceCount = 0;
        currentKillStreak = 0;
        maxKillStreak = 0;
        lastSignalAt = 0L;
        recentDamagers.clear();
        squidArmorUntil = 0L;
        lastSquidRollAt = 0L;
        wallChargeTicks = 0;
        wallSurgeReady = false;
        prevSwimDirX = 0.0;
        prevSwimDirZ = 0.0;
        prevSwimAt = 0L;
        flowUntil = 0L;
        recentFlowCredit = 0;
        lastFlowCreditAt = 0L;
        actionHint = null;
        actionHintUntil = 0L;
        lastShotAt = 0L;
        lastBombAt = 0L;
        lastInkDamageAt = 0L;
        lastAttacker = null;
        lastAttackerAt = 0L;
        alive = true;
        damageAllowed = false;
        protectedUntil = 0L;
        special = 0.0;
        specialReadyAt = 0L;
        glowImmuneUntil = 0L;
        teamBehind = false;
        resetWeaponState();
    }

    public float matchWalkSpeed() {
        return (float) Math.min(0.30, 0.2 * walkSpeedMultiplier());
    }

    public void resetWeaponState() {
        charging = false;
        chargeStartedAt = 0L;
        chargeFullNotified = false;
        subCharging = false;
        subChargeStartedAt = 0L;
        subChargePoints = 0.0;
        subChargeStage = 0;
        subShakeLastLoc = null;
        wasHandRaised = false;
        handRaisedSince = 0L;
        rollingActive = false;
        lastRollTickAt = 0L;
        brellaShieldOpen = false;
        brellaCanopyCooldownUntil = 0L;
        dualieRollsLeft = (weapon != null && weapon.id().contains("tetra_dualies")) ? 4 : 2;
        dualieRollResetAt = 0L;
        dualieTurretUntil = 0L;
        snipewriterShotsLeft = 0;
        burstShotsLeft = 0;
        nextBurstAt = 0L;
        shieldUntil = 0L;
        superJumpCharging = false;
        superJumping = false;
        spawnLandingChoosing = false;
        squidForm = false;
        submergedInInk = false;
        climbingWall = false;
    }

    /** Hides/restores match leather armor while submerged in 3D Squid form. */
    public void setSquidVisuals(boolean active, boolean shrinkHitbox, double squidScale) {
        if (!player.isOnline()) {
            return;
        }
        org.bukkit.attribute.AttributeInstance scaleAttr =
                player.getAttribute(org.bukkit.attribute.Attribute.SCALE);
        if (active) {
            if (shrinkHitbox && scaleAttr != null && squidScale < 0.99) {
                scaleAttr.setBaseValue(squidScale);
            }
            player.addPotionEffect(new PotionEffect(
                    org.bukkit.potion.PotionEffectType.INVISIBILITY, 45, 0, true, false, false), true);
            player.getInventory().setArmorContents(new ItemStack[4]);
        } else {
            if (scaleAttr != null && scaleAttr.getBaseValue() < 0.99) {
                PlazaManager.pushOutOfSolidWalls(player);
                scaleAttr.setBaseValue(1.0);
            }
            player.removePotionEffect(org.bukkit.potion.PotionEffectType.INVISIBILITY);
            player.getInventory().setArmorContents(createArmor(team, loadout));
        }
    }

    private static ItemStack[] createArmor(GameTeam team, Loadout loadout) {
        ItemStack boots = dyed(Material.LEATHER_BOOTS, team, GearSlot.SHOES, loadout);
        ItemStack leggings = dyed(Material.LEATHER_LEGGINGS, team, null, loadout);
        ItemStack chestplate = dyed(Material.LEATHER_CHESTPLATE, team, GearSlot.CLOTHING, loadout);
        ItemStack helmet = dyed(Material.LEATHER_HELMET, team, GearSlot.HEAD, loadout);
        return new ItemStack[]{boots, leggings, chestplate, helmet};
    }

    private static ItemStack dyed(Material material, GameTeam team, GearSlot slot, Loadout loadout) {
        ItemStack item = new ItemStack(material);
        LeatherArmorMeta meta = (LeatherArmorMeta) item.getItemMeta();
        meta.setColor(team.inkColor());
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ENCHANTS);
        if (slot != null) {
            GearAbility ability = loadout.gear(slot);
            meta.displayName(Component.empty().font(CustomHud.DEFAULT_FONT)
                    .append(CustomHud.abilityIcon(ability, true))
                    .append(Component.text(" " + slot.displayName() + ": " + ability.displayName(),
                            ability.color(), TextDecoration.BOLD).font(CustomHud.DEFAULT_FONT))
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(
                    Component.empty().font(CustomHud.DEFAULT_FONT)
                            .append(CustomHud.abilityBadge(ability, true))
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text(ability.description(), NamedTextColor.GRAY)
                            .font(CustomHud.DEFAULT_FONT).decoration(TextDecoration.ITALIC, false)));
        } else {
            meta.displayName(Component.text("インナー", NamedTextColor.DARK_GRAY)
                    .decoration(TextDecoration.ITALIC, false));
        }
        item.setItemMeta(meta);
        return item;
    }

    /** Called after a respawn (or immediately when (re)entering the arena). */
    public void respawn(double maxInk, Location spawn, int protectionTicks) {
        int ticks = protectionTicks + protectionBonusTicks();
        if (spawn != null) {
            player.teleport(spawn);
        }
        player.setHealth(player.getMaxHealth());
        player.setFoodLevel(20);
        player.setSaturation(20f);
        player.setFireTicks(0);
        player.setFallDistance(0);
        player.setWalkSpeed(matchWalkSpeed());
        player.clearActivePotionEffects();
        player.setNoDamageTicks(ticks);
        protectedUntil = System.currentTimeMillis() + Math.max(0, ticks) * 50L;
        respawnedAt = System.currentTimeMillis();
        glowImmuneUntil = has(GearAbility.STEALTH_JUMP) ? respawnedAt + 4000L : 0L;
        ink = maxInk;
        alive = true;
        lastInkDamageAt = 0L;
        lastShotAt = 0L;
        resetWeaponState();
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_SPLASH, 0.7f, 1.4f);
        // Make sure the loadout survived the death screen.
        if (!hasWeapon()) {
            giveMatchHotbar(player.getInventory());
        } else {
            refreshSpecialSlot();
        }
        if (!(player.getInventory().getHelmet() != null
                && player.getInventory().getHelmet().getType() == Material.LEATHER_HELMET)) {
            player.getInventory().setArmorContents(createArmor(team, loadout));
        }
    }

    /** Equips main (slot 0), sub (slot 1), special (slot 2), tactical map (slot 3), and team signals (slots 7-8). */
    public void giveMatchHotbar(PlayerInventory inventory) {
        inventory.setItem(0, weapons.create(weapon, team));
        inventory.setItem(1, weapons.createSubItem(weapon.subWeapon(), team));
        inventory.setItem(2, weapons.createSpecialItem(weapon.specialWeapon(), team, specialFull()));
        if (tacticalMapItem != null) {
            inventory.setItem(3, tacticalMapItem.clone());
        }
        inventory.setItem(7, weapons.createSignalItem(false));
        inventory.setItem(8, weapons.createSignalItem(true));
    }

    /** Updates the slot 2 special weapon indicator when readiness changes. */
    public void refreshSpecialSlot() {
        if (player.isOnline()) {
            player.getInventory().setItem(2,
                    weapons.createSpecialItem(weapon.specialWeapon(), team, specialFull()));
        }
    }

    /** Restores the hub state. When teleport is false the player is left in place (quit). */
    public void restore(boolean teleport, Location destination) {
        if (restoring) {
            return;
        }
        restoring = true;
        PlayerInventory inventory = player.getInventory();
        inventory.clear();
        inventory.setStorageContents(copy(savedStorage));
        inventory.setArmorContents(copy(savedArmor));
        inventory.setItemInOffHand(savedOffhand == null ? new ItemStack(Material.AIR) : savedOffhand.clone());
        inventory.setHeldItemSlot(savedHeldSlot);

        player.setGameMode(savedGameMode);
        player.clearActivePotionEffects();
        for (PotionEffect effect : savedEffects) {
            player.addPotionEffect(effect);
        }
        double maxHealth = player.getMaxHealth();
        player.setHealth(Math.max(1.0, Math.min(savedHealth <= 0 ? maxHealth : savedHealth, maxHealth)));
        player.setFoodLevel(savedFood);
        player.setSaturation(savedSaturation);
        player.setExp(savedExp);
        player.setLevel(savedLevel);
        player.setWalkSpeed(savedWalkSpeed);
        org.bukkit.attribute.AttributeInstance scaleAttr =
                player.getAttribute(org.bukkit.attribute.Attribute.SCALE);
        if (scaleAttr != null) {
            scaleAttr.setBaseValue(1.0);
        }
        player.setAllowFlight(savedAllowFlight);
        player.setFlying(savedFlying && savedAllowFlight);
        player.setCanPickupItems(savedCanPickup);
        player.setFireTicks(savedFireTicks);
        player.setFallDistance(0);
        player.displayName(savedDisplayName);
        player.playerListName(savedListName);
        player.setScoreboard(savedScoreboard);
        player.setRespawnLocation(savedRespawnLocation);
        player.setNoDamageTicks(0);
        resetWeaponState();

        if (teleport) {
            Location target = destination != null ? destination : savedLocation;
            player.teleport(target);
        }
    }

    public boolean hasWeapon() {
        return weapons.of(player.getInventory().getItem(0)) == weapon;
    }

    private static ItemStack[] copy(ItemStack[] source) {
        if (source == null) {
            return new ItemStack[0];
        }
        ItemStack[] copy = Arrays.copyOf(source, source.length);
        for (int i = 0; i < copy.length; i++) {
            if (copy[i] != null) {
                copy[i] = copy[i].clone();
            }
        }
        return copy;
    }
}
