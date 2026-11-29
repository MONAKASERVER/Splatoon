package jp.splatoon;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Typed snapshot of config.yml. */
public final class Settings {

    public final String arenaWorld;
    public final int centerX;
    public final int centerZ;
    public final int floorY;
    public final int radius;
    public final boolean buildOnStartup;
    public final boolean configureWorld;
    public final int clearHeight;

    public final int teamSize;
    public final int minPlayers;
    public final int maxPlayers;
    public final int queueCountdownSeconds;
    public final int preGameCountdownSeconds;
    public final int durationSeconds;
    public final int resultsSeconds;
    public final int spawnProtectionTicks;
    public final int respawnSeconds;
    public final boolean broadcastResults;
    public final boolean specialAutoActivate;
    public final boolean spawnLandingEnabled;
    public final boolean spawnLandingOnMatchStart;
    public final boolean spawnLandingOnRespawn;
    public final int spawnLandingSelectSeconds;
    public final double spawnLandingRangeRadius;
    public final double spawnLandingHoverHeight;
    public final int spawnLandingFlightTicks;

    public final double inkMax;
    public final double shotCost;
    public final double bombCost;
    public final double regenPerSecond;
    public final double regenInOwnInkPerSecond;
    public final double enemyInkDamagePerSecond;
    public final String inkPalette;

    public final double shotDamage;
    public final double shotRange;
    public final double shotPaintRadius;
    public final long shotCooldownMs;
    public final double shotKnockback;
    public final boolean shootOnLeftClick;

    public final double bombDamage;
    public final double bombRadius;
    public final double bombPaintRadius;
    public final long bombCooldownMs;

    public final boolean giveJoinItem;
    public final boolean giveLoadoutItem;
    public final String lobbyRaw;
    public final String plazaRaw;
    public final String floodgateFallbackPrefix;
    public final String geyserProxyMode;

    public final boolean stageLoadOnStartup;
    public final boolean stageAutoSelectFirst;
    public final boolean stageRotate;
    public final boolean stageSnapshotOnLoad;
    public final int stageMaxScanBlocks;
    public final int stageSnapshotMaxBlocks;
    public final Set<Material> stagePaintableMaterials;

    public final boolean resourcePackEnabled;
    public final String resourcePackUrl;
    public final String resourcePackSha1;
    public final String resourcePackInkUrl;
    public final String resourcePackInkSha1;
    public final boolean resourcePackMatchOnlyInk;
    public final boolean resourcePackAutoFetchSha1;
    public final String resourcePackBedrockUrl;
    public final String resourcePackGeyserMappingsUrl;
    public final boolean resourcePackRequired;
    public final String resourcePackPrompt;
    public final boolean resourcePackHttpEnabled;
    public final int resourcePackHttpPort;
    public final String resourcePackPublicHost;
    public final boolean resourcePackGeyserAutoInstall;
    public final String resourcePackGeyserFolder;

    public final boolean rankEnabled;
    public final boolean rankUdemaeInTurfWar;
    public final boolean rankAllowSoloProgress;
    public final boolean rankBalanceTeams;
    public final int rankWinPoints;
    public final int rankDrawPoints;
    public final int rankWinExp;
    public final int rankLoseExp;
    public final int rankGoldMedalPoints;
    public final int rankSilverMedalPoints;
    public final boolean rankPromotionSeriesEnabled;
    public final boolean rankAllowNegativePoints;
    public final boolean rankShowBadgeInTab;
    public final boolean rankWeaponLock;

    public final long economyStarterCoins;
    public final int economyStarterTickets;
    public final int economyTicketsPerRankUp;
    public final int economyWinCoins;
    public final int economyLoseCoins;
    public final boolean economyRequireWeaponPurchase;
    public final boolean economyHubHud;

    public final boolean uiNativeUiDefault;
    public final boolean uiCustomHudFont;

    public final boolean plazaEnabled;
    public final String plazaWorld;
    public final String plazaRegion;
    public final int plazaSwimSpeedAmplifier;
    public final int plazaJumpBoostAmplifier;
    public final boolean plazaShrinkHitbox;
    public final double plazaSquidScale;

    public final boolean lobbyEnabled;
    public final String lobbyWorld;
    public final String lobbyRegion;

    public Settings(FileConfiguration config) {
        arenaWorld = config.getString("arena.world", "splatoon_arena");
        centerX = config.getInt("arena.center-x", 0);
        centerZ = config.getInt("arena.center-z", 0);
        floorY = clamp(config.getInt("arena.floor-y", 100), -60, 300);
        radius = clamp(config.getInt("arena.radius", 20), 8, 48);
        buildOnStartup = config.getBoolean("arena.build-on-startup", true);
        configureWorld = config.getBoolean("arena.configure-world", true);
        clearHeight = clamp(config.getInt("arena.clear-height", 8), 3, 24);

        // 最大 4v4。チーム人数を小さくして 1v1〜3v3 にすることもできます。
        teamSize = clamp(config.getInt("game.team-size", 4), 1, 4);
        int capacity = teamSize * 2;
        minPlayers = Math.max(1, Math.min(config.getInt("game.min-players", 2), capacity));
        int configuredMax = config.getInt("game.max-players", capacity);
        maxPlayers = Math.max(minPlayers, Math.min(configuredMax, capacity));
        queueCountdownSeconds = Math.max(3, config.getInt("game.queue-countdown-seconds", 20));
        preGameCountdownSeconds = clamp(config.getInt("game.pre-game-countdown-seconds", 3), 0, 10);
        durationSeconds = Math.max(20, config.getInt("game.duration-seconds", 120));
        resultsSeconds = clamp(config.getInt("game.results-seconds", 10), 1, 30);
        spawnProtectionTicks = Math.max(0, config.getInt("game.spawn-protection-ticks", 20));
        respawnSeconds = clamp(config.getInt("game.respawn-seconds", 6), 0, 20);
        broadcastResults = config.getBoolean("game.broadcast-results", true);
        specialAutoActivate = config.getBoolean("game.special-auto-activate", false);
        spawnLandingEnabled = config.getBoolean("game.spawn-landing.enabled", true);
        spawnLandingOnMatchStart = config.getBoolean("game.spawn-landing.on-match-start", true);
        spawnLandingOnRespawn = config.getBoolean("game.spawn-landing.on-respawn", true);
        spawnLandingSelectSeconds = clamp(config.getInt("game.spawn-landing.select-seconds", 5), 2, 15);
        spawnLandingRangeRadius = Math.max(4.0, Math.min(64.0,
                config.getDouble("game.spawn-landing.range-radius", 18.0)));
        spawnLandingHoverHeight = Math.max(0.0, Math.min(20.0,
                config.getDouble("game.spawn-landing.hover-height", 6.0)));
        spawnLandingFlightTicks = clamp(config.getInt("game.spawn-landing.flight-ticks", 16), 8, 40);

        inkMax = Math.max(10.0, config.getDouble("ink.max", 100.0));
        shotCost = Math.max(0.0, config.getDouble("ink.shot-cost", 2.5));
        bombCost = Math.max(0.0, config.getDouble("ink.bomb-cost", 45.0));
        regenPerSecond = Math.max(0.0, config.getDouble("ink.regen-per-second", 3.0));
        regenInOwnInkPerSecond = Math.max(0.0, config.getDouble("ink.regen-in-own-ink-per-second", 16.5));
        enemyInkDamagePerSecond = Math.max(0.0, config.getDouble("ink.enemy-ink-damage-per-second", 2.0));
        inkPalette = config.getString("ink.palette", "random").trim();

        shotDamage = Math.max(0.5, config.getDouble("weapons.shooter.damage", 4.0));
        shotRange = Math.max(4.0, config.getDouble("weapons.shooter.range", 16.0));
        shotPaintRadius = Math.max(0.6, config.getDouble("weapons.shooter.paint-radius", 1.35));
        shotCooldownMs = Math.max(60L, config.getLong("weapons.shooter.cooldown-ms", 260L));
        shotKnockback = Math.max(0.0, config.getDouble("weapons.shooter.knockback", 0.25));
        shootOnLeftClick = config.getBoolean("weapons.shooter.allow-left-click", true);

        bombDamage = Math.max(1.0, config.getDouble("weapons.bomb.damage", 8.0));
        bombRadius = Math.max(1.0, config.getDouble("weapons.bomb.radius", 3.2));
        bombPaintRadius = Math.max(1.0, config.getDouble("weapons.bomb.paint-radius", 2.5));
        bombCooldownMs = Math.max(500L, config.getLong("weapons.bomb.cooldown-ms", 7000L));

        giveJoinItem = config.getBoolean("hub.give-join-item", true);
        giveLoadoutItem = config.getBoolean("hub.give-loadout-item", true);
        lobbyRaw = config.getString("hub.lobby", "");
        plazaRaw = config.getString("hub.plaza", "");
        floodgateFallbackPrefix = config.getString("integrations.floodgate.fallback-prefix", ".");
        geyserProxyMode = config.getString("integrations.geyser.proxy-mode", "auto").trim();

        stageLoadOnStartup = config.getBoolean("stages.load-on-startup", true);
        stageAutoSelectFirst = config.getBoolean("stages.auto-select-first", false);
        stageRotate = config.getBoolean("stages.rotate", true);
        stageSnapshotOnLoad = config.getBoolean("stages.snapshot-on-load", true);
        stageMaxScanBlocks = Math.max(10_000, config.getInt("stages.max-scan-blocks", 2_000_000));
        stageSnapshotMaxBlocks = Math.max(10_000,
                config.getInt("stages.snapshot-max-blocks", 1_500_000));
        EnumSet<Material> materials = EnumSet.noneOf(Material.class);
        List<String> configuredMaterials = config.getStringList("stages.paintable-materials");
        for (String raw : configuredMaterials) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            Material material = Material.matchMaterial(raw.trim());
            if (material != null) {
                materials.add(material);
            }
        }
        stagePaintableMaterials = Collections.unmodifiableSet(materials);

        resourcePackEnabled = config.getBoolean("resource-pack.enabled", true);
        resourcePackUrl = config.getString("resource-pack.url", "").trim();
        resourcePackSha1 = config.getString("resource-pack.sha1", "").trim();
        resourcePackInkUrl = config.getString("resource-pack.ink-url", "").trim();
        resourcePackInkSha1 = config.getString("resource-pack.ink-sha1", "").trim();
        resourcePackMatchOnlyInk = config.getBoolean("resource-pack.swap-ink-pack-per-match", false);
        resourcePackAutoFetchSha1 = config.getBoolean("resource-pack.auto-fetch-sha1", true);
        resourcePackBedrockUrl = config.getString("resource-pack.bedrock-url", "").trim();
        resourcePackGeyserMappingsUrl = config.getString("resource-pack.geyser-mappings-url", "").trim();
        resourcePackRequired = config.getBoolean("resource-pack.required", false);
        resourcePackPrompt = config.getString("resource-pack.prompt",
                "スプラトゥーン3 全214種 3D武器モデルパックを適用しますか？");
        resourcePackHttpEnabled = config.getBoolean("resource-pack.http-enabled", true);
        resourcePackHttpPort = clamp(config.getInt("resource-pack.http-port", 28080), 1024, 65535);
        resourcePackPublicHost = config.getString("resource-pack.public-host", "").trim();
        resourcePackGeyserAutoInstall = config.getBoolean("resource-pack.geyser-auto-install", true);
        resourcePackGeyserFolder = config.getString("resource-pack.geyser-folder", "").trim();

        rankEnabled = config.getBoolean("rank.enabled", true);
        rankUdemaeInTurfWar = config.getBoolean("rank.udemae-in-turf-war", false);
        rankAllowSoloProgress = config.getBoolean("rank.allow-solo-progress", false);
        rankBalanceTeams = config.getBoolean("rank.balance-teams", true);
        rankWinPoints = clamp(config.getInt("rank.win-points", 100), 10, 1000);
        rankDrawPoints = clamp(config.getInt("rank.draw-points", 20), 0, 500);
        rankWinExp = clamp(config.getInt("rank.win-exp", 1400), 10, 10000);
        rankLoseExp = clamp(config.getInt("rank.lose-exp", 800), 0, 10000);
        rankGoldMedalPoints = clamp(config.getInt("rank.gold-medal-points", 15), 0, 200);
        rankSilverMedalPoints = clamp(config.getInt("rank.silver-medal-points", 5), 0, 200);
        rankPromotionSeriesEnabled = config.getBoolean("rank.promotion-series-enabled", true);
        rankAllowNegativePoints = config.getBoolean("rank.allow-negative-points", true);
        rankShowBadgeInTab = config.getBoolean("rank.show-badge-in-tab", true);
        rankWeaponLock = config.getBoolean("rank.weapon-rank-lock", true);

        economyStarterCoins = Math.max(0L, config.getLong("economy.starter-coins", 1500L));
        economyStarterTickets = clamp(config.getInt("economy.starter-tickets", 3), 0, 999);
        economyTicketsPerRankUp = clamp(config.getInt("economy.tickets-per-rank-up", 1), 0, 10);
        economyWinCoins = clamp(config.getInt("economy.win-coins", 500), 0, 100_000);
        economyLoseCoins = clamp(config.getInt("economy.lose-coins", 150), 0, 100_000);
        economyRequireWeaponPurchase = config.getBoolean("economy.require-weapon-purchase", true);
        economyHubHud = config.getBoolean("economy.hub-hud", true);

        uiNativeUiDefault = config.getBoolean("ui.native-ui-default", true);
        uiCustomHudFont = config.getBoolean("ui.custom-hud-font", true);

        plazaEnabled = config.getBoolean("plaza.enabled", true);
        plazaWorld = config.getString("plaza.world", "").trim();
        plazaRegion = config.getString("plaza.region", "").trim();
        plazaSwimSpeedAmplifier = clamp(config.getInt("plaza.swim-speed-amplifier", 2), 0, 5);
        plazaJumpBoostAmplifier = clamp(config.getInt("plaza.jump-boost-amplifier", 1), 0, 3);
        plazaShrinkHitbox = config.getBoolean("plaza.shrink-hitbox", false);
        plazaSquidScale = Math.max(0.35, Math.min(1.0, config.getDouble("plaza.squid-scale", 0.50)));

        lobbyEnabled = config.getBoolean("lobby.enabled", true);
        lobbyWorld = config.getString("lobby.world", "").trim();
        lobbyRegion = config.getString("lobby.region", "").trim();
    }

    /** Parses a "world,x,y,z,yaw,pitch" lobby string, or null when unset/invalid. */
    public Location lobby() {
        return parseLocation(lobbyRaw);
    }

    /** Parses the Plaza spawn ("hub.plaza"), or null when unset/invalid. */
    public Location plaza() {
        return parseLocation(plazaRaw);
    }

    private Location parseLocation(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String[] parts = raw.split(",");
        if (parts.length < 4) {
            return null;
        }
        World world = Bukkit.getWorld(parts[0].trim());
        if (world == null) {
            return null;
        }
        try {
            double x = Double.parseDouble(parts[1].trim());
            double y = Double.parseDouble(parts[2].trim());
            double z = Double.parseDouble(parts[3].trim());
            float yaw = parts.length > 4 ? Float.parseFloat(parts[4].trim()) : 0f;
            float pitch = parts.length > 5 ? Float.parseFloat(parts[5].trim()) : 0f;
            return new Location(world, x, y, z, yaw, pitch);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
