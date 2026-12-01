package jp.splatoon;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowball;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.util.Vector;
import io.papermc.paper.scoreboard.numbers.NumberFormat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** A single turf-war match, from countdown to result screen. */
public final class Match {

    public enum State {
        COUNTDOWN, PLAYING, ENDING
    }

    /** Jumpable Squid Beakon placed by a teammate during the match. */
    public record Beakon(UUID id, UUID ownerUuid, String ownerName, GameTeam team,
                         Location location, int subPower, long expiresAt) {
    }

    private static final class ActiveSuperJump {
        final PlayerSession jumper;
        final UUID targetPlayerUuid;
        final UUID targetBeakonId;
        final String targetLabel;
        final int windupTicks;
        final int flightTicks;
        final boolean stealthJump;
        final boolean spawnerDive;
        Location startLoc;
        Location landingLoc;
        double arcHeight;
        int elapsedTicks;
        boolean launched;

        ActiveSuperJump(PlayerSession jumper, UUID targetPlayerUuid, UUID targetBeakonId,
                        String targetLabel, Location startLoc, Location landingLoc,
                        int windupTicks, int flightTicks, boolean stealthJump, boolean spawnerDive) {
            this.jumper = jumper;
            this.targetPlayerUuid = targetPlayerUuid;
            this.targetBeakonId = targetBeakonId;
            this.targetLabel = targetLabel;
            this.startLoc = startLoc;
            this.landingLoc = landingLoc;
            this.windupTicks = windupTicks;
            this.flightTicks = flightTicks;
            this.stealthJump = stealthJump;
            this.spawnerDive = spawnerDive;
        }
    }

    private static final class SpawnLandingState {
        final PlayerSession session;
        final Location spawnBase;
        final Location perchLoc;
        final double maxRadius;
        final int maxTicks;
        Location targetLoc;
        int elapsedTicks;

        SpawnLandingState(PlayerSession session, Location spawnBase, Location perchLoc,
                          double maxRadius, int maxTicks, Location targetLoc) {
            this.session = session;
            this.spawnBase = spawnBase;
            this.perchLoc = perchLoc;
            this.maxRadius = maxRadius;
            this.maxTicks = maxTicks;
            this.targetLoc = targetLoc;
        }
    }

    private static final class MatchSquidState {
        final org.bukkit.entity.ArmorStand stand;
        double lastX;
        double lastY;
        double lastZ;

        MatchSquidState(org.bukkit.entity.ArmorStand stand, Location loc) {
            this.stand = stand;
            this.lastX = loc.getX();
            this.lastY = loc.getY();
            this.lastZ = loc.getZ();
        }
    }

    private final SplatoonPlugin plugin;
    private final Arena arena;
    private final Settings settings;
    private final Map<UUID, PlayerSession> sessions = new LinkedHashMap<>();
    private final List<Beakon> beakons = new ArrayList<>();
    private final Map<UUID, ActiveSuperJump> activeJumps = new LinkedHashMap<>();
    private final Map<UUID, SpawnLandingState> activeSpawnLandings = new LinkedHashMap<>();
    private final Map<UUID, MatchSquidState> matchSquids = new LinkedHashMap<>();
    /** Remaining respawn wait ticks per eliminated player (Spectator killcam -> respawn). */
    private final Map<UUID, Integer> pendingRespawns = new LinkedHashMap<>();
    /** Cooldown per team so WIPEOUT never double-fires on simultaneous deaths. */
    private final Map<GameTeam, Long> lastWipeoutAt = new java.util.EnumMap<>(GameTeam.class);
    private final int durationTicks;
    private org.bukkit.inventory.ItemStack tacticalMapItem;

    private State state = State.COUNTDOWN;
    private int countdownTicks;
    private int elapsedTicks;
    private int endingTicks;
    private int fireworkTicker;
    private boolean cleaned;

    private final Scoreboard board;
    private final Objective sidebar;
    private final Map<UUID, Objective> playerSidebars = new LinkedHashMap<>();
    private final InkPalette palette;
    private final PrivateMatchManager.MatchMode matchMode;
    private BossBar bossBar;
    private final Map<UUID, BossBar> playerBossBars = new LinkedHashMap<>();
    private final SpecialManager specials;
    private final RuleType rule;
    private final RuleEngine ruleEngine;

    public Match(SplatoonPlugin plugin, Arena arena, Settings settings, Map<UUID, GameTeam> participants) {
        this(plugin, arena, settings, participants, PrivateMatchManager.MatchMode.REGULAR, null, RuleType.TURF_WAR);
    }

    public Match(SplatoonPlugin plugin, Arena arena, Settings settings, Map<UUID, GameTeam> participants,
                 PrivateMatchManager.MatchMode matchMode, String paletteOverride) {
        this(plugin, arena, settings, participants, matchMode, paletteOverride, RuleType.TURF_WAR);
    }

    public Match(SplatoonPlugin plugin, Arena arena, Settings settings, Map<UUID, GameTeam> participants,
                 PrivateMatchManager.MatchMode matchMode, String paletteOverride, RuleType rule) {
        this.plugin = plugin;
        this.arena = arena;
        this.settings = settings;
        this.rule = rule == null ? RuleType.TURF_WAR : rule;
        this.specials = new SpecialManager(plugin, this, arena, settings);
        this.ruleEngine = new RuleEngine(plugin, this, arena, this.rule);
        this.matchMode = matchMode == null ? PrivateMatchManager.MatchMode.REGULAR : matchMode;
        this.durationTicks = (this.rule == RuleType.TURF_WAR
                ? settings.durationSeconds : this.rule.durationSeconds()) * 20;

        String stageColorSpec = (paletteOverride != null && !paletteOverride.isBlank() && !"random".equalsIgnoreCase(paletteOverride))
                ? paletteOverride
                : (arena.stage() != null ? arena.stage().inkColorSpec() : null);
        String fallbackSpec = (paletteOverride != null && !paletteOverride.isBlank()) ? paletteOverride : settings.inkPalette;
        InkColor[] resolvedColors = Stage.resolveInkColors(stageColorSpec, fallbackSpec);
        GameTeam.setActiveColors(resolvedColors[0], resolvedColors[1]);
        this.palette = GameTeam.activePalette();

        this.board = Bukkit.getScoreboardManager().getNewScoreboard();
        this.sidebar = board.registerNewObjective("splatoon", Criteria.DUMMY,
                Component.text(this.matchMode.displayName(), this.matchMode.color(), TextDecoration.BOLD));
        this.sidebar.setDisplaySlot(DisplaySlot.SIDEBAR);
        this.sidebar.numberFormat(NumberFormat.blank());

        org.bukkit.scoreboard.Team orangeTeam = board.registerNewTeam("orange");
        orangeTeam.color(GameTeam.ORANGE.textColor());
        orangeTeam.setCanSeeFriendlyInvisibles(false);
        orangeTeam.setOption(org.bukkit.scoreboard.Team.Option.NAME_TAG_VISIBILITY,
                org.bukkit.scoreboard.Team.OptionStatus.FOR_OWN_TEAM);
        orangeTeam.setOption(org.bukkit.scoreboard.Team.Option.COLLISION_RULE,
                org.bukkit.scoreboard.Team.OptionStatus.NEVER);
        org.bukkit.scoreboard.Team blueTeam = board.registerNewTeam("blue");
        blueTeam.color(GameTeam.BLUE.textColor());
        blueTeam.setCanSeeFriendlyInvisibles(false);
        blueTeam.setOption(org.bukkit.scoreboard.Team.Option.NAME_TAG_VISIBILITY,
                org.bukkit.scoreboard.Team.OptionStatus.FOR_OWN_TEAM);
        blueTeam.setOption(org.bukkit.scoreboard.Team.Option.COLLISION_RULE,
                org.bukkit.scoreboard.Team.OptionStatus.NEVER);
        org.bukkit.scoreboard.Team greenTeam = board.registerNewTeam("green");
        greenTeam.color(GameTeam.GREEN.textColor());
        greenTeam.setCanSeeFriendlyInvisibles(false);
        greenTeam.setOption(org.bukkit.scoreboard.Team.Option.NAME_TAG_VISIBILITY,
                org.bukkit.scoreboard.Team.OptionStatus.FOR_OWN_TEAM);
        greenTeam.setOption(org.bukkit.scoreboard.Team.Option.COLLISION_RULE,
                org.bukkit.scoreboard.Team.OptionStatus.NEVER);

        int orangeSlot = 0;
        int blueSlot = 0;
        int greenSlot = 0;
        for (Map.Entry<UUID, GameTeam> entry : participants.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || !player.isOnline()) {
                continue;
            }
            if (plugin.plaza() != null) {
                plugin.plaza().exitSquid(player);
            }
            GameTeam team = entry.getValue();
            Loadout loadout = plugin.loadouts().loadout(player);
            boolean ownedOk = plugin.economy() == null || plugin.economy().ownsWeapon(player, loadout.weapon());
            boolean rankOk = plugin.settings().economyRequireWeaponPurchase
                    || plugin.ranks() == null
                    || plugin.ranks().canUseWeapon(player, loadout.weapon());
            if (!ownedOk || !rankOk) {
                WeaponType locked = loadout.weapon();
                plugin.loadouts().forceFallbackWeapon(player, WeaponType.DEFAULT);
                loadout = plugin.loadouts().loadout(player);
                player.sendMessage(Text.error("「" + locked.displayName()
                        + "」は未購入／未解放のため、「" + WeaponType.DEFAULT.displayName()
                        + "」へ切り替えました。"));
            }
            if (plugin.economy() != null) {
                for (GearSlot gs : GearSlot.values()) {
                    GearItem equippedItem = plugin.economy().equippedGearItem(player, gs);
                    if (equippedItem != null) {
                        plugin.loadouts().setGear(player, gs, equippedItem.mainAbility());
                    }
                }
                loadout = plugin.loadouts().loadout(player);
            }
            List<GearAbility> subAbilities = plugin.economy() != null
                    ? plugin.economy().equippedSubAbilities(player) : List.of();
            if (plugin.events() != null && plugin.events().isEventActive()) {
                WeaponType evWeapon = plugin.events().resolveEventWeapon(loadout.weapon());
                if (evWeapon != loadout.weapon()) {
                    Loadout evLoadout = new Loadout();
                    evLoadout.weapon(evWeapon);
                    for (GearSlot gs : GearSlot.values()) {
                        evLoadout.gear(gs, loadout.gear(gs));
                    }
                    loadout = evLoadout;
                    player.sendMessage(Text.info("イベントルール適用: 今回のブキは「" + evWeapon.displayName() + "」です！"));
                }
            }
            PlayerSession session = new PlayerSession(player, team, plugin.weapons(), loadout, subAbilities);
            session.species = plugin.economy() != null ? plugin.economy().species(player) : PlayerSpecies.SQUID;
            int teamSlot = switch (team) {
                case ORANGE -> orangeSlot++;
                case BLUE -> blueSlot++;
                case GREEN -> greenSlot++;
            };
            session.assignSpawn(arena.spawn(team, teamSlot));
            sessions.put(player.getUniqueId(), session);
            (switch (team) {
                case ORANGE -> orangeTeam;
                case BLUE -> blueTeam;
                case GREEN -> greenTeam;
            }).addEntry(player.getName());
        }
    }

    public void start() {
        if (sessions.isEmpty()) {
            return;
        }
        arena.restorePaintedBlocks();
        countdownTicks = settings.preGameCountdownSeconds * 20;
        state = State.COUNTDOWN;

        bossBar = BossBar.bossBar(Component.text("スプラトゥーン"), 1.0f,
                GameTeam.BLUE.bossBarColor(), BossBar.Overlay.PROGRESS);
        tacticalMapItem = TacticalMapRenderer.createMapItem(plugin, this, arena);

        Component paletteBanner = Text.info("今回のインクカラー: ")
                .append(GameTeam.ORANGE.display())
                .append(Component.text(" × ", NamedTextColor.GRAY))
                .append(GameTeam.BLUE.display());

        for (PlayerSession session : sessions.values()) {
            Player player = session.player;
            Component namePart = session.team.colored(plugin.bedrock().displayName(player));
            Component display;
            if (settings.rankEnabled && settings.rankShowBadgeInTab && plugin.ranks() != null) {
                RankManager.Record rec = plugin.ranks().record(player);
                Component badge = settings.rankUdemaeInTurfWar
                        ? rec.udemae.badge()
                        : Component.text("[" + rec.rankLabel() + "]", NamedTextColor.GREEN);
                display = badge.append(Component.text(" ")).append(namePart);
            } else {
                display = namePart;
            }
            Location spawn = session.spawnLocation();
            if (spawn == null) {
                spawn = arena.spawn(session.team);
            }
            session.assignTacticalMap(tacticalMapItem);
            Scoreboard targetBoard = (rule == RuleType.CLAM_BLITZ) ? createPersonalScoreboard(session.uuid) : board;
            session.apply(settings.inkMax, spawn, targetBoard, display);
            plugin.resourcePacks().applyMatchInkPack(player);
            BossBar pBar = BossBar.bossBar(Component.text("スプラトゥーン"), 1.0f,
                    session.team.bossBarColor(), BossBar.Overlay.PROGRESS);
            playerBossBars.put(session.uuid, pBar);
            player.showBossBar(pBar);
            player.sendMessage(paletteBanner);
            player.sendMessage(Text.info("武器: " + session.weapon.displayName()
                    + " / " + session.weapon.kitSummary()));
            player.sendMessage(Text.info(
                    "試合に参加しました。右/左クリックで射撃、4番「戦況マップ」クリックで味方へスーパージャンプ！"));
            if (countdownTicks > 0) {
                showTitle(player, Component.text("準備中...", NamedTextColor.WHITE),
                        Component.text("床を塗りまくれ！", NamedTextColor.GRAY));
            }
        }
        updateSidebar();
        updateBossBar();
        if (countdownTicks <= 0) {
            beginPlaying();
        }
    }

    private void beginPlaying() {
        state = State.PLAYING;
        elapsedTicks = 0;
        ruleEngine.beginPlaying();
        if (plugin.splatfest() != null) {
            plugin.splatfest().rollMatchMultiplier(this);
        }
        for (PlayerSession session : sessions.values()) {
            session.beginPlaying(durationTicks * 50L);
            Player player = session.player;
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
            if (settings.spawnLandingEnabled && settings.spawnLandingOnMatchStart) {
                beginSpawnLanding(session, true);
            } else {
                showTitle(player, Component.text("GO!", NamedTextColor.GREEN, TextDecoration.BOLD),
                        Component.text(rule.displayName() + " 開始！", rule.color()));
            }
        }
    }

    public void tick() {
        if (cleaned) {
            return;
        }
        switch (state) {
            case COUNTDOWN -> tickCountdown();
            case PLAYING -> tickPlaying();
            case ENDING -> tickEnding();
        }
    }

    private void tickCountdown() {
        countdownTicks--;
        if (countdownTicks % 20 == 0) {
            int seconds = countdownTicks / 20;
            if (seconds > 0 && seconds <= 3) {
                for (PlayerSession session : sessions.values()) {
                    Player player = session.player;
                    showTitle(player, Component.text(String.valueOf(seconds), NamedTextColor.YELLOW, TextDecoration.BOLD),
                            Component.text("まもなく開始", NamedTextColor.GRAY));
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.0f);
                }
            }
        }
        if (countdownTicks <= 0) {
            beginPlaying();
        }
    }

    private void tickPlaying() {
        elapsedTicks++;
        tickPendingRespawns();
        tickSpawnLandings();
        tickSuperJumps();
        specials.tick();
        for (PlayerSession session : sessions.values()) {
            tickPlayer(session);
        }
        if (elapsedTicks % 5 == 0) {
            updateActionBars();
            updateBossBar();
        }
        if (elapsedTicks % 20 == 0) {
            double orange = arena.percent(GameTeam.ORANGE);
            double blue = arena.percent(GameTeam.BLUE);
            for (PlayerSession session : sessions.values()) {
                double own = session.team == GameTeam.ORANGE ? orange : blue;
                double other = session.team == GameTeam.ORANGE ? blue : orange;
                session.teamBehind = other > own;
            }
            updateSidebar();
            updateBossBar();
        }
        if (ruleEngine.tick(elapsedTicks, durationTicks)) {
            finish();
        }
    }

    private void tickPlayer(PlayerSession session) {
        Player player = session.player;
        if (!player.isOnline() || !session.alive || player.isDead()) {
            return;
        }
        if (player.getGameMode() != org.bukkit.GameMode.ADVENTURE) {
            player.setGameMode(org.bukkit.GameMode.ADVENTURE);
        }
        if (session.superJumping || session.spawnLandingChoosing) {
            exitMatchSquid(session);
            player.setFallDistance(0);
            return;
        }
        tickMatchSquid(session);
        plugin.combat().tickWeapon(session);
        tickSpecial(session);
        if (plugin.events() != null && plugin.events().isEventActive()) {
            plugin.events().tickPlayer(session, elapsedTicks, settings.inkMax);
        }
        // Public-server AFK guard (25s warning, 45s auto-remove when 3+ players are in match)
        if (elapsedTicks % 20 == 0 && sessions.size() >= 3 && session.alive) {
            long nowAfk = System.currentTimeMillis();
            Location cur = player.getLocation();
            boolean moved = Math.abs(cur.getX() - session.lastAfkX) > 0.15
                    || Math.abs(cur.getZ() - session.lastAfkZ) > 0.15
                    || Math.abs(cur.getYaw() - session.lastAfkYaw) > 3.0f
                    || (nowAfk - session.lastShotAt < 2500L);
            if (session.lastActivityAt == 0L || moved) {
                session.lastActivityAt = nowAfk;
                session.lastAfkX = cur.getX();
                session.lastAfkZ = cur.getZ();
                session.lastAfkYaw = cur.getYaw();
                session.afkWarned = false;
            } else {
                long idleMs = nowAfk - session.lastActivityAt;
                if (idleMs >= 45_000L) {
                    player.sendMessage(Text.error("一定時間操作がなかったため、放置ペナルティとして試合から退出しました。"));
                    removePlayer(player, false);
                    return;
                } else if (idleMs >= 25_000L && !session.afkWarned) {
                    session.afkWarned = true;
                    player.playSound(cur, Sound.BLOCK_NOTE_BLOCK_BASS, 0.9f, 0.7f);
                    player.sendMessage(Text.error("⚠ 放置検知: 動かないと20秒後に試合から自動退出されます！"));
                }
            }
        }

        Location location = player.getLocation();
        Stage activeStage = arena.stage();
        if (activeStage != null && activeStage.deathZoneAt(location) != null) {
            eliminateByDeathZone(session);
            return;
        }
        double fallOutY = arena.stage() != null ? (arena.minY() - 3.0) : (arena.floorY() - 2.0);
        if (location.getY() < fallOutY) {
            // Auto-return to spawn only when falling below the entire stage region (or flat built-in floor)
            exitMatchSquid(session);
            specials.onPlayerDeath(session.uuid);
            cancelSuperJump(session);
            onRespawn(session);
            return;
        }

        Block below = location.clone().subtract(0, 0.35, 0).getBlock();
        GameTeam ground = arena.inkAt(below);
        boolean ownInk = ground == session.team || session.climbingWall;
        boolean enemyInk = !session.climbingWall && ground != null && ground != session.team;

        // Ink recovery: fast while submerged in own ink (~6s full tank),
        // very slow on normal/dry ground (~33s full tank so players never soft-lock at 0%), zero on enemy ink.
        long nowTick = System.currentTimeMillis();
        if (nowTick - session.lastShotAt >= 450L) {
            boolean submergedForRegen = session.squidForm && ownInk;
            double regenPerSec = 0.0;
            if (submergedForRegen) {
                regenPerSec = Math.min(settings.regenInOwnInkPerSecond, 18.0);
            } else if (!enemyInk) {
                double baseSlow = settings.regenPerSecond > 0.0 ? settings.regenPerSecond : 3.0;
                regenPerSec = Math.min(baseSlow, 3.5);
            }
            if (regenPerSec > 0.0) {
                session.ink = Math.min(settings.inkMax,
                        session.ink + regenPerSec * session.regenMultiplier() / 20.0);
            }
        }

        // Smooth per-tick walkSpeed control (zero FOV distortion!):
        // 1) Weapon/sub motion: 5.0x cancels vanilla 0.2x item-use slowdown -> 1.0x normal walk speed
        // 2) Squid/Octo on own ink: 4.15x (+ Swim Speed gear) cancels vanilla 0.3x sneak slowdown -> ~1.25x-1.5x fast swim!
        float baseWalk = session.matchWalkSpeed();
        int swimCount = session.count(GearAbility.SWIM_SPEED);
        boolean ninjaSquid = session.has(GearAbility.NINJA_SQUID);
        boolean usingWeaponMotion = player.isHandRaised() && !player.isSneaking() && !session.squidForm;
        boolean swimmingOwnInk = session.squidForm && ownInk;
        float targetWalk;
        if (swimmingOwnInk) {
            float flowSwim = session.isInkFlowActive() ? 0.45f : 0.0f;
            float swimMult = 4.15f + Math.min(0.85f, swimCount * 0.28f) + flowSwim - (ninjaSquid ? 0.25f : 0.0f);
            targetWalk = Math.min(1.0f, baseWalk * swimMult);
        } else if (usingWeaponMotion) {
            targetWalk = Math.min(1.0f, baseWalk * 5.0f);
        } else {
            targetWalk = baseWalk;
        }
        if (Math.abs(player.getWalkSpeed() - targetWalk) > 0.002f) {
            player.setWalkSpeed(targetWalk);
        }

        if (session.isInkFlowActive() && !session.submergedInInk && elapsedTicks % 5 == 0) {
            Location auraLoc = location.clone().add(0, 0.9, 0);
            auraLoc.getWorld().spawnParticle(Particle.DUST, auraLoc, 3, 0.35, 0.45, 0.35, 0,
                    new Particle.DustOptions(session.team.inkColor(), 1.15f));
            auraLoc.getWorld().spawnParticle(Particle.END_ROD, auraLoc, 1, 0.25, 0.35, 0.25, 0.01);
        }

        if (elapsedTicks % 10 == 0) {
            if (enemyInk) {
                if (!(ninjaSquid && player.isSneaking())) {
                    int amplifier = session.inkResistance() >= 0.5 ? 0 : 1;
                    player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, amplifier,
                            true, false, false), true);
                }
            } else if (ownInk && !session.squidForm) {
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 40, 0,
                        true, false, false), true);
            }
            if (session.squidForm && !enemyInk && settings.plazaJumpBoostAmplifier >= 0) {
                player.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 40,
                        Math.min(1, settings.plazaJumpBoostAmplifier), true, false, false), true);
            }
        }

        long now = System.currentTimeMillis();
        if (enemyInk && settings.enemyInkDamagePerSecond > 0
                && now - session.lastInkDamageAt >= 1000L) {
            session.lastInkDamageAt = now;
            damage(session, settings.enemyInkDamagePerSecond * (1.0 - session.inkResistance()), null);
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_HURT, 0.4f, 1.6f);
        }

        if (elapsedTicks % 40 == 0 && player.getFoodLevel() < 20) {
            player.setFoodLevel(20);
            player.setSaturation(10f);
        }
    }

    /** Immediate response to sneak toggle during a match so 3D Squid transformation feels instant. */
    public void onToggleSneak(Player player, boolean sneaking) {
        if (cleaned || state != State.PLAYING || player == null) {
            return;
        }
        PlayerSession session = sessions.get(player.getUniqueId());
        if (session == null || !session.alive || session.superJumping || session.spawnLandingChoosing) {
            return;
        }
        specials.handleSneakToggle(session, sneaking);
        if (specials.blocksSquidForm(session.uuid)) {
            if (session.squidForm || matchSquids.containsKey(session.uuid)) {
                exitMatchSquid(session);
            }
            return;
        }
        if (sneaking) {
            if (!session.charging) {
                enterOrUpdateMatchSquid(session);
            }
        } else if (session.squidForm || matchSquids.containsKey(session.uuid)) {
            if (session.climbingWall && session.wallSurgeReady) {
                triggerSquidSurge(session);
            }
            exitMatchSquid(session);
        }
    }

    private void tickMatchSquid(PlayerSession session) {
        Player player = session.player;
        boolean wantSquid = player.isSneaking()
                && !session.charging
                && !session.superJumping
                && !session.spawnLandingChoosing
                && !specials.blocksSquidForm(session.uuid);
        if (wantSquid) {
            enterOrUpdateMatchSquid(session);
        } else if (session.squidForm || matchSquids.containsKey(session.uuid)) {
            exitMatchSquid(session);
        }
    }

    private void enterOrUpdateMatchSquid(PlayerSession session) {
        Player player = session.player;
        MatchSquidState st = matchSquids.get(session.uuid);
        Location loc = player.getLocation();
        double dx = st != null ? (loc.getX() - st.lastX) : 0.0;
        double dy = st != null ? (loc.getY() - st.lastY) : 0.0;
        double dz = st != null ? (loc.getZ() - st.lastZ) : 0.0;
        Block below = loc.clone().subtract(0, 0.35, 0).getBlock();
        boolean onOwnFloor = arena.inkAt(below) == session.team;
        boolean onGround = below.getType().isSolid() && below.getBoundingBox().getMaxY() >= loc.getY() - 0.15;
        Vector wallDir = findOwnInkedWallDir(loc, session.team, dx, dz, session.climbingWall && !onGround);
        boolean onOwnWall = wallDir != null;
        boolean inOwnInk = onOwnFloor || onOwnWall;

        boolean firstEnter = false;
        if (st == null || st.stand == null || st.stand.isDead()
                || !st.stand.getWorld().equals(loc.getWorld())) {
            if (st != null && st.stand != null && !st.stand.isDead()) {
                st.stand.remove();
            }
            session.species = plugin.economy() != null ? plugin.economy().species(player) : PlayerSpecies.SQUID;
            org.bukkit.entity.ArmorStand stand = PlazaManager.spawnSquidModelStand(
                    plugin, loc, session.team.colorDef(), session.species);
            st = new MatchSquidState(stand, loc);
            matchSquids.put(session.uuid, st);
            firstEnter = true;
            if (!session.squidForm) {
                session.squidForm = true;
                session.setSquidVisuals(true, settings.plazaShrinkHitbox, settings.plazaSquidScale);
                if (settings.plazaJumpBoostAmplifier >= 0) {
                    player.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 45,
                            Math.min(1, settings.plazaJumpBoostAmplifier), true, false, false), true);
                }
                loc.getWorld().playSound(loc, Sound.ENTITY_PLAYER_SPLASH, 0.55f, 1.55f);
                loc.getWorld().spawnParticle(Particle.DUST, loc.clone().add(0, 0.35, 0), 14,
                        0.32, 0.2, 0.32, 0, new Particle.DustOptions(session.team.inkColor(), 1.25f));
            }
        }

        st.lastX = loc.getX();
        st.lastY = loc.getY();
        st.lastZ = loc.getZ();

        session.submergedInInk = inOwnInk;
        session.climbingWall = onOwnWall;

        // 1. Authentic Inked Wall-Climbing (壁上り) + Squid Surge (イカノボリ) charge when facing & touching an inked wall!
        if (onOwnWall) {
            player.setFallDistance(0);
            double yawRad = Math.toRadians(loc.getYaw());
            double fwdDot = (-Math.sin(yawRad)) * wallDir.getX() + Math.cos(yawRad) * wallDir.getZ();
            double pitch = loc.getPitch();
            double swimBonus = Math.min(0.10, session.count(GearAbility.SWIM_SPEED) * 0.03)
                    + (session.isInkFlowActive() ? 0.04 : 0.0);
            Vector vel = player.getVelocity();
            // Check if player reached top lip of wall (inked wall at feet/waist, air at chest/head)
            Block wallChest = loc.clone().add(wallDir.getX() * 0.65, 1.45, wallDir.getZ() * 0.65).getBlock();
            boolean atTopLip = !wallChest.getType().isSolid();

            // Squid Surge charge: builds while clinging or climbing steadily on own inked wall
            int intensify = session.count(GearAbility.INTENSIFY_ACTION);
            int surgeNeed = Math.max(10, 17 - intensify * 2 - (session.isInkFlowActive() ? 2 : 0));
            if (pitch <= 48.0f && Math.abs(dy) < 0.25) {
                session.wallChargeTicks++;
                if (session.wallChargeTicks < surgeNeed && session.wallChargeTicks % 4 == 0) {
                    loc.getWorld().spawnParticle(Particle.DUST, loc.clone().add(0, 0.5, 0), 4,
                            0.25, 0.25, 0.25, 0, new Particle.DustOptions(session.team.inkColor(), 1.25f));
                    player.playSound(loc, Sound.BLOCK_NOTE_BLOCK_HAT, 0.35f,
                            0.9f + (session.wallChargeTicks / (float) surgeNeed) * 0.7f);
                } else if (session.wallChargeTicks >= surgeNeed && !session.wallSurgeReady) {
                    session.wallSurgeReady = true;
                    player.playSound(loc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.8f, 1.7f);
                    loc.getWorld().spawnParticle(Particle.END_ROD, loc.clone().add(0, 0.6, 0), 8,
                            0.25, 0.3, 0.25, 0.04);
                    flashActionHint(session, Component.text("⚡ イカノボリ準備完了！(スニーク解除で飛び出し)",
                            NamedTextColor.AQUA, TextDecoration.BOLD), 1100L);
                }
            }

            if (pitch > 48.0f) {
                // Looking down -> controlled slide down wall
                session.wallChargeTicks = 0;
                session.wallSurgeReady = false;
                player.setVelocity(new Vector(vel.getX() * 0.5, -0.10, vel.getZ() * 0.5));
            } else if (atTopLip && (fwdDot > 0.35 || dx * wallDir.getX() + dz * wallDir.getZ() > 0.01)) {
                // Vault smoothly over the top lip onto the ledge!
                player.setVelocity(new Vector(wallDir.getX() * 0.26, 0.44, wallDir.getZ() * 0.26));
            } else if (fwdDot > 0.45 && (pitch < 25.0f || dy > 0.01 || dx * wallDir.getX() + dz * wallDir.getZ() > 0.01)) {
                // Swim straight UP the inked wall!
                player.setVelocity(new Vector(vel.getX() * 0.65, 0.30 + swimBonus, vel.getZ() * 0.65));
            } else {
                // Cling & ambush stealthily on the inked wall without falling!
                player.setVelocity(new Vector(vel.getX() * 0.4, 0.04, vel.getZ() * 0.4));
            }
        } else {
            session.wallChargeTicks = 0;
            session.wallSurgeReady = false;
            // Squid Roll (イカロール): sharp direction reversal + jump while swimming fast on own ink!
            if (onOwnFloor) {
                checkAndTriggerSquidRoll(session, loc, dx, dy, dz);
            }
        }

        // 2. Animate 3D Squid model (sunk into ink when submerged, tilted vertically when wall-climbing)
        PlazaManager.animateSquidStand(st.stand, loc, dx, dy, dz, elapsedTicks, inOwnInk, onOwnWall);

        // 3. True Enemy Invisibility (潜伏) & Held-Item Hiding!
        //    - Always hide held weapon & armor from other players while in Squid form (no floating weapon!).
        //    - When submerged in OWN ink (floor or inked wall), hide BOTH player & 3D Squid stand from enemies!
        //    - When on dry/unpainted ground, enemies see ONLY the vulnerable 3D Squid model (no weapon/armor).
        List<Player> others = new ArrayList<>();
        for (PlayerSession ps : sessions.values()) {
            if (!ps.uuid.equals(session.uuid) && ps.player.isOnline()) {
                others.add(ps.player);
                if (ps.team != session.team) {
                    if (inOwnInk) {
                        ps.player.hideEntity(plugin, player);
                        ps.player.hideEntity(plugin, st.stand);
                    } else {
                        ps.player.showEntity(plugin, player);
                        ps.player.showEntity(plugin, st.stand);
                    }
                } else {
                    ps.player.showEntity(plugin, player);
                    ps.player.showEntity(plugin, st.stand);
                }
            }
        }
        if (firstEnter || elapsedTicks % 4 == 0) {
            PlazaManager.hideHeldAndArmorEquipment(player, others);
        }
        if (elapsedTicks % 15 == 0) {
            player.addPotionEffect(new PotionEffect(
                    PotionEffectType.INVISIBILITY, 45, 0, true, false, false), true);
        }

        // Subtle swim-wake ink ripples when moving fast in own ink (suppressed by Ninja Squid!)
        boolean fastMove = (dx * dx + dz * dz > 0.0045) || (onOwnWall && Math.abs(dy) > 0.06);
        if (fastMove && elapsedTicks % 3 == 0 && !(inOwnInk && session.has(GearAbility.NINJA_SQUID))) {
            loc.getWorld().spawnParticle(Particle.DUST, loc.clone().add(0, 0.16, 0), 3,
                    0.2, 0.08, 0.2, 0, new Particle.DustOptions(session.team.inkColor(), 1.1f));
        }
    }

    /**
     * Returns unit horizontal direction toward an adjacent vertical block painted in {@code team}'s ink
     * that the player is facing (never triggering from walls purely beside or behind the player), or null.
     */
    private Vector findOwnInkedWallDir(Location loc, GameTeam team, double dx, double dz, boolean midAirClimbing) {
        int px = loc.getBlockX();
        int pz = loc.getBlockZ();
        double feetY = loc.getY();
        double yawRad = Math.toRadians(loc.getYaw());
        double fwdX = -Math.sin(yawRad);
        double fwdZ = Math.cos(yawRad);
        double moveLen = Math.hypot(dx, dz);
        // Require facing the wall (~±56°) to start climbing; allow slight look-around while already clinging mid-air.
        double minForwardDot = midAirClimbing ? -0.15 : 0.55;
        double reach = midAirClimbing ? 0.62 : 0.56;
        double[] offsets = {0.25, 0.75, 1.35};
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

        Vector bestDir = null;
        double bestDot = Double.NEGATIVE_INFINITY;
        for (int[] d : dirs) {
            double forwardDot = fwdX * d[0] + fwdZ * d[1];
            if (forwardDot < minForwardDot) {
                continue;
            }
            if (moveLen > 0.02) {
                double moveDot = (dx * d[0] + dz * d[1]) / moveLen;
                if (moveDot < -0.25) {
                    // Actively moving away from this wall -> do not grab/stick to it
                    continue;
                }
            }
            boolean hit = false;
            for (double oy : offsets) {
                Block adj = loc.clone().add(d[0] * reach, oy, d[1] * reach).getBlock();
                if (adj.getX() == px && adj.getZ() == pz) {
                    continue;
                }
                if (isClimbableOwnWallBlock(adj, feetY, team)) {
                    hit = true;
                    break;
                }
            }
            if (hit && forwardDot > bestDot) {
                bestDot = forwardDot;
                bestDir = new Vector(d[0], 0, d[1]);
            }
        }
        return bestDir;
    }

    /**
     * True only when {@code block} is a genuine vertical inked wall rising above normal step height
     * (never a single slab, stairs, or floor/step at or below {@code feetY + 0.55}).
     */
    private boolean isClimbableOwnWallBlock(Block block, double feetY, GameTeam team) {
        if (block == null || !block.getType().isSolid() || arena.inkAt(block) != team) {
            return false;
        }
        org.bukkit.block.data.BlockData data = block.getBlockData();
        if (data instanceof org.bukkit.block.data.type.Stairs) {
            return false;
        }
        if (data instanceof org.bukkit.block.data.type.Slab slab
                && slab.getType() != org.bukkit.block.data.type.Slab.Type.DOUBLE) {
            return false;
        }
        return block.getBoundingBox().getMaxY() > feetY + 0.55;
    }

    public void exitMatchSquid(PlayerSession session) {
        if (session == null) {
            return;
        }
        MatchSquidState st = matchSquids.remove(session.uuid);
        if (st != null && st.stand != null && !st.stand.isDead()) {
            st.stand.remove();
        }
        session.submergedInInk = false;
        session.climbingWall = false;
        if (session.squidForm) {
            session.squidForm = false;
            if (session.player.isOnline()) {
                List<Player> others = new ArrayList<>();
                for (PlayerSession ps : sessions.values()) {
                    if (!ps.uuid.equals(session.uuid) && ps.player.isOnline()) {
                        ps.player.showEntity(plugin, session.player);
                        others.add(ps.player);
                    }
                }
                if (!cleaned && session.alive) {
                    session.setSquidVisuals(false, false, 1.0);
                    session.player.removePotionEffect(PotionEffectType.JUMP_BOOST);
                    PlazaManager.restoreHeldAndArmorEquipment(session.player, others);
                    Location loc = session.player.getLocation();
                    loc.getWorld().playSound(loc, Sound.ENTITY_PLAYER_SPLASH, 0.4f, 1.85f);
                    loc.getWorld().spawnParticle(Particle.DUST, loc.clone().add(0, 0.35, 0), 10,
                            0.28, 0.18, 0.28, 0, new Particle.DustOptions(session.team.inkColor(), 1.1f));
                }
            }
        }
    }

    private void eliminateByDeathZone(PlayerSession session) {
        Player player = session.player;
        if (!session.alive || player.isDead() || !player.isOnline()) {
            return;
        }
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_PLAYER_SPLASH, 1.0f, 0.65f);
        player.getWorld().spawnParticle(Particle.DUST, player.getLocation().clone().add(0, 0.8, 0),
                24, 0.5, 0.5, 0.5, 0, new Particle.DustOptions(session.team.inkColor(), 1.5f));
        session.protectedUntil = 0L;
        session.shieldUntil = 0L;
        session.damageAllowed = true;
        player.setNoDamageTicks(0);
        try {
            player.damage(1000.0);
        } finally {
            session.damageAllowed = false;
        }
    }

    private void tickEnding() {
        endingTicks--;
        fireworkTicker++;
        if (fireworkTicker % 12 == 0) {
            spawnFireworks();
        }
        if (endingTicks <= 0) {
            // GameManager notices isFinished() and calls cleanup().
        }
    }

    private void spawnFireworks() {
        World world = arena.world();
        if (world == null) {
            return;
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < 2; i++) {
            Location location = new Location(world,
                    arena.minX() + 3 + random.nextDouble() * (arena.maxX() - arena.minX() - 6),
                    arena.floorY() + 5 + random.nextDouble() * 6,
                    arena.minZ() + 3 + random.nextDouble() * (arena.maxZ() - arena.minZ() - 6));
            world.spawnParticle(Particle.FIREWORK, location, 35, 1.4, 1.4, 1.4, 0.18);
            world.spawnParticle(Particle.FIREWORK, location, 35, 1.4, 1.4, 1.4, 0.22);
        }
    }

    private void finish() {
        if (state == State.ENDING) {
            return;
        }
        state = State.ENDING;
        endingTicks = settings.resultsSeconds * 20;
        fireworkTicker = 0;
        for (PlayerSession session : sessions.values()) {
            exitMatchSquid(session);
            cancelSpawnLanding(session);
            if (pendingRespawns.remove(session.uuid) != null && session.player.isOnline()) {
                session.player.setGameMode(org.bukkit.GameMode.ADVENTURE);
            }
        }

        double orange = arena.percent(GameTeam.ORANGE);
        double blue = arena.percent(GameTeam.BLUE);
        String alphaName = GameTeam.ORANGE.displayName();
        String bravoName = GameTeam.BLUE.displayName();
        Component main;
        Component sub = Component.text(alphaName + " ", GameTeam.ORANGE.rgbTextColor())
                .append(Component.text(Text.percent(orange), NamedTextColor.WHITE))
                .append(Component.text("  /  ", NamedTextColor.DARK_GRAY))
                .append(Component.text(bravoName + " ", GameTeam.BLUE.rgbTextColor()))
                .append(Component.text(Text.percent(blue), NamedTextColor.WHITE));

        if (rule != RuleType.TURF_WAR) {
            String headline = ruleEngine.resultHeadline();
            main = Component.text(headline, rule.color(), TextDecoration.BOLD);
            if (rule.isAnarchyObjective()) {
                sub = Component.text(alphaName + " " + ruleEngine.count(GameTeam.ORANGE)
                        + "  /  " + bravoName + " " + ruleEngine.count(GameTeam.BLUE), NamedTextColor.WHITE);
            } else if (rule == RuleType.TRICOLOR) {
                sub = Component.text("攻撃A " + Text.percent(orange)
                        + " / 守備 " + Text.percent(blue)
                        + " / 攻撃B " + Text.percent(arena.percent(GameTeam.GREEN)), NamedTextColor.WHITE);
            }
        } else if (Math.abs(orange - blue) < 0.05) {
            main = Component.text("引き分け！", NamedTextColor.WHITE, TextDecoration.BOLD);
        } else if (orange > blue) {
            main = Component.text(alphaName + " チームの勝利！", GameTeam.ORANGE.rgbTextColor(), TextDecoration.BOLD);
        } else {
            main = Component.text(bravoName + " チームの勝利！", GameTeam.BLUE.rgbTextColor(), TextDecoration.BOLD);
        }

        Component resultLine = Component.text("塗装率  ", NamedTextColor.GRAY)
                .append(Component.text(alphaName + " ", GameTeam.ORANGE.rgbTextColor()))
                .append(Component.text(Text.percent(orange), NamedTextColor.WHITE))
                .append(Component.text("  /  ", NamedTextColor.DARK_GRAY))
                .append(Component.text(bravoName + " ", GameTeam.BLUE.rgbTextColor()))
                .append(Component.text(Text.percent(blue), NamedTextColor.WHITE));

        if (bossBar != null) {
            bossBar.name(Component.text("試合終了  ", NamedTextColor.WHITE).append(resultLine));
            bossBar.progress(0f);
            bossBar.color(orange > blue ? GameTeam.ORANGE.bossBarColor() : GameTeam.BLUE.bossBarColor());
        }

        for (PlayerSession session : sessions.values()) {
            Player player = session.player;
            showTitle(player, main, sub);
            player.playSound(player.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1.0f, 1.0f);
        }
        deliverMatchResultsAndAwards(alphaName, bravoName, orange, blue);

        if (plugin.ranks() != null) {
            plugin.ranks().processMatch(this, orange, blue);
        }
        if (plugin.profiles() != null) {
            GameTeam winnerTeam;
            if (rule.isAnarchyObjective()) {
                GameTeam ko = ruleEngine.knockoutWinner();
                if (ko != null) {
                    winnerTeam = ko;
                } else {
                    int oc = ruleEngine.count(GameTeam.ORANGE);
                    int bc = ruleEngine.count(GameTeam.BLUE);
                    winnerTeam = oc == bc ? null : (oc < bc ? GameTeam.ORANGE : GameTeam.BLUE);
                }
            } else if (rule == RuleType.TRICOLOR) {
                double green = arena.percent(GameTeam.GREEN);
                winnerTeam = (blue >= orange && blue >= green) ? GameTeam.BLUE : GameTeam.ORANGE;
            } else {
                winnerTeam = Math.abs(orange - blue) < 0.05 ? null : (orange > blue ? GameTeam.ORANGE : GameTeam.BLUE);
            }
            for (PlayerSession session : sessions.values()) {
                boolean won = winnerTeam != null && (session.team == winnerTeam
                        || (rule == RuleType.TRICOLOR && winnerTeam != GameTeam.BLUE && session.team != GameTeam.BLUE));
                plugin.profiles().recordMatchResult(session, rule, won);
                if (plugin.competitive() != null && rule.isAnarchyObjective()) {
                    plugin.competitive().recordAnarchyMatch(session, rule, won, winnerTeam == null);
                }
                if (plugin.splatfest() != null && plugin.splatfest().isRunning()) {
                    plugin.splatfest().recordFestMatch(session, won);
                }
                if (plugin.events() != null && plugin.events().isEventActive()) {
                    plugin.events().recordEventMatch(session, won, winnerTeam == null);
                }
                if (plugin.clans() != null) {
                    plugin.clans().recordClanMatch(session, won);
                }
            }
        }

        if (settings.broadcastResults) {
            Bukkit.broadcast(Text.info("試合終了！ " + alphaName + " " + Text.percent(orange)
                    + " / " + bravoName + " " + Text.percent(blue)));
        }
        plugin.getLogger().info("試合終了: " + alphaName + " " + Text.percent(orange)
                + " / " + bravoName + " " + Text.percent(blue)
                + " [" + GameTeam.activeColorId() + "]");
        spawnFireworks();
    }

    public InkPalette palette() {
        return palette;
    }

    public PrivateMatchManager.MatchMode matchMode() {
        return matchMode;
    }

    public void updateActionBars() {
        long now = System.currentTimeMillis();
        for (PlayerSession session : sessions.values()) {
            Player player = session.player;
            if (!player.isOnline() || session.spawnLandingChoosing) {
                continue;
            }
            if (now < session.actionHintUntil && session.actionHint != null) {
                player.sendActionBar(session.actionHint);
                continue;
            }
            Component spBar = specials.actionBarOverride(session);
            if (spBar != null) {
                player.sendActionBar(spBar);
                continue;
            }
            Component ruleBar = ruleEngine.actionBarOverride(session);
            if (ruleBar != null) {
                player.sendActionBar(ruleBar);
                continue;
            }
            boolean useCustomFont = settings.uiCustomHudFont && !plugin.bedrock().isBedrock(player);
            Component bar = CustomHud.actionBar(session, settings, useCustomFont);
            if (session.isInkFlowActive()) {
                long remSec = Math.max(1L, (session.flowUntil - now + 999L) / 1000L);
                bar = bar.append(Component.text("  ✦FLOW " + remSec + "s", NamedTextColor.AQUA, TextDecoration.BOLD));
            }
            player.sendActionBar(bar);
        }
    }

    private Scoreboard createPersonalScoreboard(UUID uuid) {
        Scoreboard pb = Bukkit.getScoreboardManager().getNewScoreboard();
        Objective obj = pb.registerNewObjective("splatoon", Criteria.DUMMY,
                Component.text(this.matchMode.displayName(), this.matchMode.color(), TextDecoration.BOLD));
        obj.setDisplaySlot(DisplaySlot.SIDEBAR);
        obj.numberFormat(NumberFormat.blank());
        for (org.bukkit.scoreboard.Team src : board.getTeams()) {
            org.bukkit.scoreboard.Team dst = pb.registerNewTeam(src.getName());
            if (src.hasColor() && src.color() instanceof NamedTextColor ntc) {
                dst.color(ntc);
            }
            dst.setCanSeeFriendlyInvisibles(false);
            dst.setOption(org.bukkit.scoreboard.Team.Option.NAME_TAG_VISIBILITY,
                    org.bukkit.scoreboard.Team.OptionStatus.FOR_OWN_TEAM);
            dst.setOption(org.bukkit.scoreboard.Team.Option.COLLISION_RULE,
                    org.bukkit.scoreboard.Team.OptionStatus.NEVER);
            for (String entry : src.getEntries()) {
                dst.addEntry(entry);
            }
        }
        playerSidebars.put(uuid, obj);
        return pb;
    }

    private void updateSidebar() {
        if (state == State.ENDING) {
            return;
        }
        int remaining = Math.max(0, (durationTicks - elapsedTicks + 19) / 20);
        if (rule == RuleType.CLAM_BLITZ && !playerSidebars.isEmpty()) {
            for (PlayerSession session : sessions.values()) {
                Objective pObj = playerSidebars.get(session.uuid);
                if (pObj == null || !session.player.isOnline()) continue;
                List<Component> lines = ruleEngine.sidebarLinesFor(session, remaining);
                for (int i = 0; i < lines.size(); i++) {
                    setLine(pObj, i, lines.get(i));
                }
                setLine(pObj, lines.size(), Component.text("Qキー: アサリを投げる / パス", NamedTextColor.GRAY));
                setLine(pObj, lines.size() + 1, Component.text("3番/F: SP / 4番マップ: ジャンプ", NamedTextColor.DARK_GRAY));
            }
            return;
        }
        if (rule != RuleType.TURF_WAR) {
            List<Component> lines = ruleEngine.sidebarLines(remaining);
            for (int i = 0; i < lines.size(); i++) {
                setLine(sidebar, i, lines.get(i));
            }
            setLine(sidebar, lines.size(), Component.text("右/左クリック: 射撃 / Q・2番: サブ", NamedTextColor.DARK_GRAY));
            setLine(sidebar, lines.size() + 1, Component.text("3番/F: SP / 4番マップ: 味方ジャンプ", NamedTextColor.DARK_GRAY));
            return;
        }
        setLine(sidebar, 0, Component.text("残り時間  " + Text.time(remaining), NamedTextColor.WHITE));
        setLine(sidebar, 1, Component.text(" "));
        setLine(sidebar, 2, Component.text(GameTeam.ORANGE.displayName() + "  ", GameTeam.ORANGE.rgbTextColor())
                .append(Component.text(Text.percent(arena.percent(GameTeam.ORANGE)), NamedTextColor.WHITE)));
        setLine(sidebar, 3, Component.text(GameTeam.BLUE.displayName() + "  ", GameTeam.BLUE.rgbTextColor())
                .append(Component.text(Text.percent(arena.percent(GameTeam.BLUE)), NamedTextColor.WHITE)));
        setLine(sidebar, 4, Component.text(" "));
        setLine(sidebar, 5, Component.text("右/左クリック: 射撃 / Q・2番: サブ", NamedTextColor.DARK_GRAY));
        setLine(sidebar, 6, Component.text("3番/F: SP / 4番マップ: 味方ジャンプ", NamedTextColor.DARK_GRAY));
    }

    private void setLine(Objective target, int index, Component component) {
        Score score = target.getScore("splatoon_line_" + index);
        score.setScore(20 - index);
        score.customName(component);
    }

    private void updateBossBar() {
        if (state != State.PLAYING) {
            return;
        }
        int remaining = ruleEngine.isOvertime()
                ? ruleEngine.overtimeRemainingSeconds()
                : Math.max(0, (durationTicks - elapsedTicks + 19) / 20);
        float progress = ruleEngine.isOvertime()
                ? 1.0f
                : (durationTicks <= 0 ? 0f : (float) (durationTicks - elapsedTicks) / durationTicks);
        float clampedProg = Math.max(0f, Math.min(1f, progress));
        double alphaPct = arena.percent(GameTeam.ORANGE);
        double bravoPct = arena.percent(GameTeam.BLUE);
        BossBar.Color leadColor = alphaPct >= bravoPct ? GameTeam.ORANGE.bossBarColor() : GameTeam.BLUE.bossBarColor();

        for (PlayerSession viewer : sessions.values()) {
            BossBar bar = playerBossBars.get(viewer.uuid);
            if (bar == null) continue;
            bar.progress(clampedProg);
            bar.color(leadColor);

            boolean useCustomFont = settings.uiCustomHudFont && !plugin.bedrock().isBedrock(viewer.player);
            GameTeam myTeam = viewer.team;
            GameTeam enemyTeam = myTeam.opposite();
            Component leftRoster = buildTeamRosterComponent(myTeam, useCustomFont, true);
            Component rightRoster = buildTeamRosterComponent(enemyTeam, useCustomFont, false);

            int spStep = viewer.specialFull() ? 5 : Math.max(0, Math.min(4, (int) Math.floor(viewer.special / 20.0)));
            String spTag = spStep >= 5 ? "[SP MAX!]" : ("[SP " + (spStep * 20) + "%]");

            Component title = Component.empty().font(CustomHud.DEFAULT_FONT)
                    .append(CustomHud.topRightBalanceSpacer(useCustomFont))
                    .append(leftRoster)
                    .append(CustomHud.splatTimer(remaining, useCustomFont))
                    .append(rightRoster);
            if (useCustomFont) {
                title = title.append(CustomHud.topRightSpecialGauge(viewer, true));
            } else {
                // Keep [SP xx%] tag for Bedrock players so Bedrock JSON UI drives the top-right 6-stage + rainbow SP gauge
                title = title.append(Component.text("  " + spTag,
                        spStep >= 5 ? NamedTextColor.YELLOW : NamedTextColor.GRAY,
                        spStep >= 5 ? TextDecoration.BOLD : TextDecoration.ITALIC).font(CustomHud.DEFAULT_FONT));
            }
            bar.name(title);
        }
    }

    private Component buildTeamRosterComponent(GameTeam team, boolean useCustomFont, boolean alignRight) {
        List<PlayerSession> members = new ArrayList<>();
        for (PlayerSession s : sessions.values()) {
            if (s.team == team) {
                members.add(s);
            }
        }
        int totalSlots = Math.max(4, members.size());
        int emptyCount = totalSlots - members.size();
        List<Component> badges = new ArrayList<>(totalSlots);
        if (alignRight) {
            for (int i = 0; i < emptyCount; i++) {
                badges.add(CustomHud.rosterEmptySlot(useCustomFont));
            }
            for (PlayerSession s : members) {
                badges.add(CustomHud.rosterPlayerBadge(s, useCustomFont));
            }
        } else {
            for (PlayerSession s : members) {
                badges.add(CustomHud.rosterPlayerBadge(s, useCustomFont));
            }
            for (int i = 0; i < emptyCount; i++) {
                badges.add(CustomHud.rosterEmptySlot(useCustomFont));
            }
        }
        Component out = Component.empty().font(CustomHud.DEFAULT_FONT);
        for (int i = 0; i < badges.size(); i++) {
            if (i > 0) {
                out = out.append(Component.text(" ", NamedTextColor.DARK_GRAY).font(CustomHud.DEFAULT_FONT));
            }
            out = out.append(badges.get(i));
        }
        return out;
    }

    public void damage(PlayerSession victim, double amount, Player attacker) {
        damage(victim, amount, attacker, false);
    }

    /** {@code sub} marks bomb/special damage, which Sub Resistance / Object Shredder react to. */
    public void damage(PlayerSession victim, double amount, Player attacker, boolean sub) {
        if (!victim.alive || victim.superJumping || victim.spawnLandingChoosing
                || amount <= 0 || !victim.player.isOnline()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now < victim.protectedUntil) {
            return;
        }
        amount = specials.interceptDamage(victim, amount, attacker, sub);
        if (amount <= 0) {
            return;
        }
        PlayerSession attackerSession = attacker == null ? null : session(attacker);
        if (sub) {
            amount *= Math.max(0.10, 1.0 - 0.30 * victim.count(GearAbility.SUB_RESIST));
        }
        boolean shredder = sub && attackerSession != null
                && attackerSession.has(GearAbility.OBJECT_SHREDDER);
        // Brella Canopy Shield blocks frontal attacks while held open!
        if (victim.brellaShieldOpen && attacker != null && !shredder) {
            Vector facing = victim.player.getLocation().getDirection().clone().setY(0);
            Vector toAttacker = attacker.getLocation().toVector().subtract(victim.player.getLocation().toVector()).setY(0);
            if (facing.lengthSquared() > 0.001 && toAttacker.lengthSquared() > 0.001
                    && facing.normalize().dot(toAttacker.normalize()) > 0.25) {
                victim.player.getWorld().playSound(victim.player.getLocation(), Sound.ITEM_SHIELD_BLOCK, 0.8f, 1.3f);
                victim.player.getWorld().spawnParticle(Particle.END_ROD,
                        victim.player.getLocation().add(0, 1.1, 0).add(facing.multiply(0.9)), 8, 0.3, 0.3, 0.3, 0.02);
                amount *= 0.15;
            }
        }
        if (now < victim.shieldUntil && !shredder) {
            amount *= 0.3;
        }
        if (now < victim.squidArmorUntil && !shredder) {
            amount *= 0.30;
            victim.player.getWorld().playSound(victim.player.getLocation(), Sound.ITEM_SHIELD_BLOCK, 0.7f, 1.65f);
            victim.player.getWorld().spawnParticle(Particle.END_ROD,
                    victim.player.getLocation().add(0, 0.9, 0), 8, 0.35, 0.35, 0.35, 0.05);
        }
        if (amount <= 0) {
            return;
        }
        if (attacker != null) {
            victim.lastAttacker = attacker.getUniqueId();
            victim.lastAttackerAt = now;
            victim.recentDamagers.put(attacker.getUniqueId(), now);
        }
        victim.damageAllowed = true;
        victim.player.setNoDamageTicks(0);
        try {
            if (attacker != null) {
                victim.player.damage(amount, attacker);
            } else {
                victim.player.damage(amount);
            }
        } finally {
            victim.damageAllowed = false;
        }
        if (attackerSession != null && attackerSession.has(GearAbility.THERMAL_INK) && victim.alive) {
            glow(victim, 100);
        }
    }

    /** Applies the Glowing marker unless Stealth Jump or the spawn shield blocks it. */
    public void glow(PlayerSession target, int ticks) {
        if (target == null || !target.alive || !target.player.isOnline()) {
            return;
        }
        if (System.currentTimeMillis() < target.glowImmuneUntil) {
            return;
        }
        target.player.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, ticks, 0,
                true, false, false), true);
    }

    // ------------------------------------------------------------------
    // Special (Ink Wave)
    // ------------------------------------------------------------------

    private void tickSpecial(PlayerSession session) {
        if (!session.specialFull()) {
            session.specialReadyAt = 0L;
            return;
        }
        long now = System.currentTimeMillis();
        if (session.specialReadyAt == 0L) {
            session.specialReadyAt = now;
            session.refreshSpecialSlot();
            session.player.playSound(session.player.getLocation(),
                    Sound.BLOCK_BEACON_ACTIVATE, 0.8f, 1.7f);
            session.player.sendActionBar(Component.text(
                    "スペシャル満タン！ Fキー または 3番スロットで発動", NamedTextColor.LIGHT_PURPLE));
        } else if (settings.specialAutoActivate && now - session.specialReadyAt >= 5000L) {
            activateSpecial(session);
        }
    }

    public SpecialManager specials() {
        return specials;
    }

    public RuleType rule() {
        return rule;
    }

    public RuleEngine ruleEngine() {
        return ruleEngine;
    }

    public Arena arena() {
        return arena;
    }

    public java.util.Collection<PlayerSession> allSessions() {
        return sessions.values();
    }

    /** Unleashes the weapon's fixed Splatoon 3 special (all 19 types via SpecialManager). */
    public boolean activateSpecial(PlayerSession session) {
        if (session == null || !session.alive || session.superJumping || session.spawnLandingChoosing
                || !session.player.isOnline() || !session.specialFull()
                || specials.hasActiveSpecial(session.uuid)
                || ruleEngine.isRainmakerCarrier(session.uuid)) {
            return false;
        }
        Player player = session.player;
        session.special = 0.0;
        session.specialReadyAt = 0L;
        session.specialUses++;
        session.refreshSpecialSlot();
        int power = session.count(GearAbility.SPECIAL_POWER);
        SpecialType special = session.weapon.specialWeapon();

        specials.activate(session, special, power);

        player.sendMessage(Text.success("スペシャル「" + special.displayName() + "」発動！"));
        player.sendActionBar(Component.text(special.displayName() + "！", special.color(),
                TextDecoration.BOLD));
        return true;
    }

    /** Recall Super Jump back to the activation marker for Zipcaster & Inkjet. */
    public void startSpecialRecallJump(PlayerSession jumper, Location recallLoc, String label) {
        if (cleaned || state != State.PLAYING || jumper == null || !jumper.alive
                || !jumper.player.isOnline() || recallLoc == null) {
            return;
        }
        cancelSpawnLanding(jumper);
        cancelSuperJump(jumper);
        jumper.resetWeaponState();
        Location landing = arena.safeLandingLocation(recallLoc.clone());
        ActiveSuperJump recall = new ActiveSuperJump(
                jumper, null, null, label,
                jumper.player.getLocation().clone(), landing, 4, 16, false, true);
        activeJumps.put(jumper.uuid, recall);
        launchSuperJump(recall);
    }

    private Vector horizontalDirection(Player player) {
        Vector direction = player.getEyeLocation().getDirection().clone();
        direction.setY(0);
        if (direction.lengthSquared() < 0.0001) {
            double yaw = Math.toRadians(player.getLocation().getYaw());
            direction = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        }
        return direction.normalize();
    }

    private void useTrizooka(PlayerSession session, int power) {
        for (int i = 0; i < 3; i++) {
            long delay = i * 10L;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!activeSession(session)) return;
                Player player = session.player;
                Location eye = player.getEyeLocation();
                Vector dir = eye.getDirection().clone().normalize();
                Location hit = eye.clone().add(dir.multiply(12.0));
                hit.setY(Math.max(arena.floorY() + 0.5, hit.getY()));
                for (double d = 2.0; d <= 12.0; d += 1.2) {
                    Location pt = eye.clone().add(eye.getDirection().clone().normalize().multiply(d));
                    pt.getWorld().spawnParticle(Particle.DUST, pt, 3, 0.25, 0.25, 0.25, 0,
                            new Particle.DustOptions(session.team.inkColor(), 1.5f));
                }
                double radius = 3.5 + 0.5 * power;
                arena.paint(hit, session.team, radius);
                damageAround(session, hit, radius + 1.2, 10.0 + 2.0 * power);
                burst(hit, session.team, radius, 1.5f);
            }, delay);
        }
    }

    private void useBigBubbler(PlayerSession session, int power) {
        Location center = session.player.getLocation().clone();
        double radius = 4.5 + 0.5 * power;
        arena.paint(center, session.team, radius);
        center.getWorld().playSound(center, Sound.BLOCK_BEACON_POWER_SELECT, 1.0f, 1.0f);
        int[] ticks = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (!activeSession(session) || ++ticks[0] > 16) {
                task.cancel();
                return;
            }
            for (int a = 0; a < 12; a++) {
                double rad = a * (Math.PI * 2 / 12.0);
                Location pt = center.clone().add(Math.cos(rad) * radius, 1.4, Math.sin(rad) * radius);
                center.getWorld().spawnParticle(Particle.DUST, pt, 2, 0.2, 0.6, 0.2, 0,
                        new Particle.DustOptions(session.team.inkColor(), 1.4f));
            }
            long now = System.currentTimeMillis();
            for (PlayerSession ally : sessions.values()) {
                if (ally.team == session.team && ally.alive && ally.player.isOnline()
                        && ally.player.getLocation().distanceSquared(center) <= radius * radius) {
                    ally.shieldUntil = Math.max(ally.shieldUntil, now + 800L);
                    ally.player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 30, 1,
                            true, false, false), true);
                }
            }
        }, 1L, 8L);
    }

    private void useZipcaster(PlayerSession session, int power) {
        Player player = session.player;
        Vector dir = horizontalDirection(player);
        Location target = player.getLocation().clone().add(dir.multiply(10.0 + 1.5 * power));
        target.setY(Math.max(arena.floorY() + 1.0, target.getY()));
        player.teleport(target);
        player.setFallDistance(0);
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 100, 1, true, false, false), true);
        double radius = 4.2 + 0.6 * power;
        Location center = target.clone().add(0, 1, 0);
        arena.paint(center, session.team, radius);
        damageAround(session, center, radius + 1.0, 8.0 + 1.5 * power);
        burst(center, session.team, radius, 1.4f);
    }

    private void useTentaMissiles(PlayerSession session, int power) {
        Player player = session.player;
        Location center = player.getLocation().clone().add(0, 1, 0);
        List<PlayerSession> enemies = new ArrayList<>();
        for (PlayerSession target : sessions.values()) {
            if (target.team != session.team && target.alive && target.player.isOnline()) {
                enemies.add(target);
            }
        }
        if (enemies.isEmpty()) {
            arena.paint(center, session.team, 5.0 + 0.5 * power);
            burst(center, session.team, 5.0, 1.4f);
            return;
        }
        int count = Math.min(4, enemies.size());
        for (int i = 0; i < count; i++) {
            PlayerSession target = enemies.get(i);
            long delay = 8L * (i + 1);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!activeSession(session) || !target.alive || !target.player.isOnline()) {
                    return;
                }
                Location location = target.player.getLocation().clone().add(0, 1, 0);
                double radius = 3.2 + 0.5 * power;
                arena.paint(location, session.team, radius);
                damageAround(session, location, radius + 1.0, 6.5 + 2.0 * power);
                burst(location, session.team, radius, 1.3f);
            }, delay);
        }
    }

    private void useInkStorm(PlayerSession session, int power) {
        Location origin = session.player.getLocation().clone();
        Vector dir = horizontalDirection(session.player);
        int waves = 7;
        for (int i = 0; i < waves; i++) {
            long delay = 10L * (i + 1);
            int step = i;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!activeSession(session)) return;
                ThreadLocalRandom random = ThreadLocalRandom.current();
                Location cloudCenter = origin.clone().add(dir.clone().multiply(step * 1.4));
                double angle = random.nextDouble() * Math.PI * 2;
                double distance = random.nextDouble() * 5.0;
                Location location = cloudCenter.clone().add(
                        Math.cos(angle) * distance, 1.0, Math.sin(angle) * distance);
                double radius = 2.8 + 0.3 * power;
                arena.paint(location, session.team, radius);
                damageAround(session, location, 3.4 + 0.3 * power, 3.5 + 1.0 * power);
                burst(location, session.team, radius, 1.2f);
            }, delay);
        }
    }

    private void useBooyahBomb(PlayerSession session, int power) {
        Player player = session.player;
        player.setVelocity(new Vector(0, 0.75, 0));
        player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 50, 2, true, false, false), true);
        Vector dir = horizontalDirection(player);
        Location target = player.getLocation().clone().add(dir.multiply(9.0));
        target.setY(Math.max(arena.floorY() + 1.0, target.getY()));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!activeSession(session)) return;
            for (int wave = 0; wave < 3; wave++) {
                double radius = 4.5 + wave * 1.4 + 0.5 * power;
                long delay = wave * 6L;
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (!activeSession(session)) return;
                    arena.paint(target, session.team, radius);
                    damageAround(session, target, radius + 1.2, 6.0 + 1.5 * power);
                    burst(target, session.team, radius, 1.8f);
                }, delay);
            }
        }, 14L);
    }

    private void useWaveBreaker(PlayerSession session, int power) {
        Location center = session.player.getLocation().clone();
        double maxRadius = 6.5 + 0.8 * power;
        for (int i = 0; i < 3; i++) {
            long delay = i * 16L;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!activeSession(session)) return;
                arena.paint(center, session.team, maxRadius * 0.65);
                for (int a = 0; a < 18; a++) {
                    double rad = a * (Math.PI * 2 / 18.0);
                    Location pt = center.clone().add(Math.cos(rad) * maxRadius, 0.6, Math.sin(rad) * maxRadius);
                    center.getWorld().spawnParticle(Particle.DUST, pt, 3, 0.2, 0.2, 0.2, 0,
                            new Particle.DustOptions(session.team.inkColor(), 1.5f));
                }
                center.getWorld().playSound(center, Sound.BLOCK_NOTE_BLOCK_BELL, 1.0f, 1.4f);
                for (PlayerSession target : sessions.values()) {
                    if (target.team == session.team || !target.alive || !target.player.isOnline()) continue;
                    if (target.player.getLocation().distanceSquared(center) <= maxRadius * maxRadius) {
                        damage(target, 4.5 + 1.0 * power, session.player, true);
                        glow(target, 120);
                    }
                }
            }, delay);
        }
    }

    private void useInkVac(PlayerSession session, int power) {
        Player player = session.player;
        Location base = player.getLocation().clone();
        player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 40, 2, true, false, false), true);
        arena.paint(base, session.team, 4.0);
        Vector dir = horizontalDirection(player);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!activeSession(session)) return;
            Location target = player.getLocation().clone().add(dir.multiply(10.0));
            target.setY(Math.max(arena.floorY() + 1.0, target.getY()));
            double radius = 5.5 + 0.7 * power;
            arena.paint(target, session.team, radius);
            damageAround(session, target, radius + 1.5, 11.0 + 2.0 * power);
            burst(target, session.team, radius, 1.8f);
        }, 16L);
    }

    private void useKillerWail51(PlayerSession session, int power) {
        Player player = session.player;
        Location eye = player.getEyeLocation();
        Vector direction = eye.getDirection().clone().normalize();
        double length = 28.0;
        double dmg = 8.0 + 1.5 * power;
        for (int b = 0; b < 3; b++) {
            long delay = b * 8L;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!activeSession(session)) return;
                Location origin = session.player.getEyeLocation();
                Vector dir = origin.getDirection().clone().normalize();
                for (double d = 1.0; d <= length; d += 1.0) {
                    Location pt = origin.clone().add(dir.clone().multiply(d));
                    arena.paint(pt, session.team, 1.6);
                    if (Math.round(d) % 2 == 0) {
                        pt.getWorld().spawnParticle(Particle.DUST, pt, 3, 0.25, 0.25, 0.25, 0,
                                new Particle.DustOptions(session.team.inkColor(), 1.3f));
                    }
                }
                for (PlayerSession target : sessions.values()) {
                    if (target.team == session.team || !target.alive || !target.player.isOnline()) continue;
                    Vector delta = target.player.getEyeLocation().toVector().subtract(origin.toVector());
                    double along = delta.dot(dir);
                    if (along < 0 || along > length) continue;
                    double perp = delta.clone().subtract(dir.clone().multiply(along)).length();
                    if (perp <= 2.4) {
                        damage(target, dmg, session.player, true);
                    }
                }
                origin.getWorld().playSound(origin, Sound.ITEM_TRIDENT_RIPTIDE_3, 1.0f, 1.2f);
            }, delay);
        }
    }

    private void useInkjet(PlayerSession session, int power) {
        Player player = session.player;
        player.setVelocity(new Vector(0, 0.65, 0));
        player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 70, 0, true, false, false), true);
        for (int i = 0; i < 4; i++) {
            long delay = i * 12L;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!activeSession(session)) return;
                Location eye = session.player.getEyeLocation();
                Vector dir = eye.getDirection().clone().normalize();
                Location hit = eye.clone().add(dir.multiply(11.0));
                hit.setY(Math.max(arena.floorY() + 0.5, hit.getY()));
                double radius = 3.2 + 0.4 * power;
                arena.paint(hit, session.team, radius);
                damageAround(session, hit, radius + 1.0, 7.5 + 1.5 * power);
                burst(hit, session.team, radius, 1.4f);
            }, delay);
        }
    }

    private void useUltraStamp(PlayerSession session, int power) {
        Player player = session.player;
        Location base = player.getLocation();
        Vector direction = horizontalDirection(player);
        Vector perpendicular = new Vector(-direction.getZ(), 0, direction.getX());
        double length = 9.0 + power;
        double halfWidth = 2.6;
        for (double forward = 1.0; forward <= length; forward += 1.0) {
            for (double lateral = -halfWidth; lateral <= halfWidth + 0.01; lateral += 1.0) {
                Location point = base.clone()
                        .add(direction.clone().multiply(forward))
                        .add(perpendicular.clone().multiply(lateral));
                arena.paint(point, session.team, 1.7);
            }
        }
        Location end = base.clone().add(direction.clone().multiply(length)).add(0, 0.5, 0);
        for (PlayerSession target : sessions.values()) {
            if (target.team == session.team || !target.alive || !target.player.isOnline()) continue;
            Vector delta = target.player.getLocation().toVector().subtract(base.toVector());
            double forward = delta.dot(direction);
            double lateral = Math.abs(delta.dot(perpendicular));
            if (forward >= -0.5 && forward <= length + 0.8
                    && lateral <= halfWidth + 1.0 && Math.abs(delta.getY()) <= 2.2) {
                damage(target, 10.0 + 2.0 * power, player, true);
                Vector knockback = direction.clone().multiply(0.45);
                knockback.setY(0.25);
                target.player.setVelocity(target.player.getVelocity().add(knockback));
            }
        }
        end.getWorld().spawnParticle(Particle.SWEEP_ATTACK, end, 5, halfWidth, 0.4, halfWidth, 0);
        burst(end, session.team, 3.2, 1.5f);
        player.playSound(player.getLocation(), Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1.0f, 0.9f);
    }

    private void useCrabTank(PlayerSession session, int power) {
        Player player = session.player;
        player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 80, 2, true, false, false), true);
        for (int i = 0; i < 6; i++) {
            long delay = i * 7L;
            boolean cannon = (i == 5);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!activeSession(session)) return;
                Location eye = session.player.getEyeLocation();
                Vector dir = eye.getDirection().clone().normalize();
                Location hit = eye.clone().add(dir.multiply(cannon ? 14.0 : 10.0));
                hit.setY(Math.max(arena.floorY() + 0.5, hit.getY()));
                double radius = (cannon ? 4.2 : 2.3) + 0.3 * power;
                arena.paint(hit, session.team, radius);
                damageAround(session, hit, radius + 0.8, (cannon ? 10.0 : 4.5) + power);
                burst(hit, session.team, radius, cannon ? 1.6f : 1.1f);
            }, delay);
        }
    }

    private void useReefslider(PlayerSession session, int power) {
        Player player = session.player;
        Vector dir = horizontalDirection(player);
        Location start = player.getLocation().clone();
        double dist = 10.0 + power;
        for (double d = 1.0; d <= dist; d += 1.0) {
            Location pt = start.clone().add(dir.clone().multiply(d));
            arena.paint(pt, session.team, 2.2);
        }
        Location end = start.clone().add(dir.clone().multiply(dist));
        end.setY(Math.max(arena.floorY() + 1.0, end.getY()));
        player.teleport(end);
        player.setFallDistance(0);
        player.setNoDamageTicks(Math.max(player.getNoDamageTicks(), 15));
        double radius = 5.2 + 0.6 * power;
        arena.paint(end, session.team, radius);
        damageAround(session, end, radius + 1.4, 11.0 + 2.0 * power);
        burst(end, session.team, radius, 1.7f);
    }

    private void useTripleInkstrike(PlayerSession session, int power) {
        Player player = session.player;
        Location base = player.getLocation().clone();
        Vector dir = horizontalDirection(player);
        Vector perp = new Vector(-dir.getZ(), 0, dir.getX());
        Location[] targets = {
                base.clone().add(dir.clone().multiply(7.0)),
                base.clone().add(dir.clone().multiply(10.0)).add(perp.clone().multiply(3.5)),
                base.clone().add(dir.clone().multiply(10.0)).add(perp.clone().multiply(-3.5))
        };
        for (int i = 0; i < targets.length; i++) {
            Location loc = targets[i];
            long delay = 8L * (i + 1);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!activeSession(session)) return;
                double radius = 4.2 + 0.5 * power;
                arena.paint(loc, session.team, radius);
                damageAround(session, loc, radius + 1.2, 8.5 + 1.5 * power);
                burst(loc, session.team, radius, 1.6f);
            }, delay);
        }
    }

    private void useTacticooler(PlayerSession session, int power) {
        Location center = session.player.getLocation().clone();
        arena.paint(center, session.team, 3.5);
        int dur = 160 + 40 * power;
        for (PlayerSession ally : sessions.values()) {
            if (ally.team == session.team && ally.alive && ally.player.isOnline()) {
                ally.ink = settings.inkMax;
                ally.player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, dur, 1, true, false, false), true);
                ally.player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, dur, 0, true, false, false), true);
                ally.player.playSound(ally.player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.5f);
                ally.player.sendActionBar(Component.text("エナジードリンク強化！", NamedTextColor.GREEN, TextDecoration.BOLD));
            }
        }
        burst(center.clone().add(0, 1, 0), session.team, 3.5, 1.3f);
    }

    private void useSuperChump(PlayerSession session, int power) {
        Location origin = session.player.getLocation().clone().add(horizontalDirection(session.player).multiply(6.0));
        for (int i = 0; i < 6; i++) {
            double angle = i * (Math.PI * 2 / 6.0);
            Location drop = origin.clone().add(Math.cos(angle) * 4.5, 0.5, Math.sin(angle) * 4.5);
            long delay = 10L + i * 3L;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!activeSession(session)) return;
                double radius = 2.8 + 0.3 * power;
                arena.paint(drop, session.team, radius);
                damageAround(session, drop, radius + 0.8, 5.5 + power);
                burst(drop, session.team, radius, 1.2f);
            }, delay);
        }
    }

    private void useSplattercolorScreen(PlayerSession session, int power) {
        Location start = session.player.getLocation().clone();
        Vector dir = horizontalDirection(session.player);
        Vector perp = new Vector(-dir.getZ(), 0, dir.getX());
        for (int step = 1; step <= 8; step++) {
            int s = step;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!activeSession(session)) return;
                Location lineCenter = start.clone().add(dir.clone().multiply(s * 1.6));
                for (double lat = -3.5; lat <= 3.5; lat += 1.0) {
                    Location pt = lineCenter.clone().add(perp.clone().multiply(lat));
                    arena.paint(pt, session.team, 1.8);
                    pt.getWorld().spawnParticle(Particle.DUST, pt.clone().add(0, 1.3, 0), 4, 0.2, 0.8, 0.2, 0,
                            new Particle.DustOptions(session.team.inkColor(), 1.6f));
                }
                for (PlayerSession target : sessions.values()) {
                    if (target.team == session.team || !target.alive || !target.player.isOnline()) continue;
                    if (target.player.getLocation().distance(lineCenter) <= 4.0) {
                        damage(target, 4.0 + power, session.player, true);
                        target.player.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 50, 0,
                                true, false, false), true);
                    }
                }
            }, s * 4L);
        }
    }

    private void useTripleSplashdown(PlayerSession session, int power) {
        Player player = session.player;
        Vector dir = horizontalDirection(player);
        Vector perp = new Vector(-dir.getZ(), 0, dir.getX());
        Location target = player.getLocation().clone().add(dir.multiply(5.0));
        target.setY(Math.max(arena.floorY() + 1.0, target.getY()));
        player.teleport(target);
        player.setFallDistance(0);
        player.setNoDamageTicks(Math.max(player.getNoDamageTicks(), 15));

        double radius = 4.8 + 0.6 * power;
        Location[] centers = {
                target.clone().add(0, 1, 0),
                target.clone().add(perp.clone().multiply(3.0)).add(0, 1, 0),
                target.clone().add(perp.clone().multiply(-3.0)).add(0, 1, 0)
        };
        for (Location c : centers) {
            arena.paint(c, session.team, radius * 0.85);
            damageAround(session, c, radius + 1.0, 8.5 + 1.5 * power);
            burst(c, session.team, radius, 1.6f);
        }
    }

    private void useKrakenRoyale(PlayerSession session, int power) {
        Player player = session.player;
        player.setNoDamageTicks(60);
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 80, 2, true, false, false), true);
        player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 80, 3, true, false, false), true);
        int[] ticks = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (!activeSession(session) || ++ticks[0] > 12) {
                task.cancel();
                return;
            }
            Location loc = session.player.getLocation().clone();
            arena.paint(loc, session.team, 3.0 + 0.3 * power);
            damageAround(session, loc, 3.4 + 0.3 * power, 6.0 + 1.5 * power);
            loc.getWorld().spawnParticle(Particle.DUST, loc.clone().add(0, 0.8, 0), 18,
                    1.0, 0.6, 1.0, 0, new Particle.DustOptions(session.team.inkColor(), 1.6f));
        }, 1L, 5L);
    }

    private boolean activeSession(PlayerSession session) {
        return !cleaned && plugin.games().isActiveMatch(this) && session != null
                && session.alive && session.player.isOnline()
                && sessions.containsKey(session.uuid);
    }

    private void damageAround(PlayerSession source, Location center, double radius, double damage) {
        for (PlayerSession target : sessions.values()) {
            if (target == source || target.team == source.team
                    || !target.alive || !target.player.isOnline()) {
                continue;
            }
            if (target.player.getLocation().distanceSquared(center) <= radius * radius) {
                damage(target, damage, source.player, true);
                target.player.playSound(target.player.getLocation(),
                        Sound.ENTITY_PLAYER_HURT, 0.8f, 0.9f);
            }
        }
    }

    private void burst(Location center, GameTeam team, double radius, float dustSize) {
        World world = center.getWorld();
        if (world == null) {
            return;
        }
        world.spawnParticle(Particle.EXPLOSION_EMITTER, center, 1);
        world.spawnParticle(Particle.DUST, center, 80, radius * 0.4, 0.7, radius * 0.4, 0,
                new Particle.DustOptions(team.inkColor(), dustSize));
        world.spawnParticle(Particle.SPLASH, center, 60, 1.8, 0.6, 1.8, 0.1);
        world.spawnParticle(Particle.BLOCK, center, 30, 1.4, 0.4, 1.4, 0, team.inkBlock());
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 0.9f);
        world.playSound(center, Sound.BLOCK_BEACON_POWER_SELECT, 1.0f, 1.2f);
    }

    // ------------------------------------------------------------------
    // Tactical Map Beakons & Parabolic Super Jump
    // ------------------------------------------------------------------

    public Beakon registerBeakon(PlayerSession owner, Location loc) {
        long now = System.currentTimeMillis();
        pruneBeakons(now);
        // Max 3 active beakons per player (oldest removed first, like Splatoon 3)
        List<Beakon> owned = beakons.stream()
                .filter(b -> b.ownerUuid().equals(owner.uuid))
                .toList();
        if (owned.size() >= 3) {
            beakons.remove(owned.getFirst());
        }
        Beakon b = new Beakon(
                UUID.randomUUID(),
                owner.uuid,
                plugin.bedrock().displayName(owner.player),
                owner.team,
                arena.safeLandingLocation(loc.clone()),
                owner.count(GearAbility.SUB_POWER),
                now + 45_000L);
        beakons.add(b);
        return b;
    }

    public List<Beakon> beakons(GameTeam team) {
        pruneBeakons(System.currentTimeMillis());
        List<Beakon> list = new ArrayList<>();
        for (Beakon b : beakons) {
            if (b.team() == team) {
                list.add(b);
            }
        }
        return list;
    }

    public boolean hasBeakon(UUID beakonId) {
        pruneBeakons(System.currentTimeMillis());
        for (Beakon b : beakons) {
            if (b.id().equals(beakonId)) {
                return true;
            }
        }
        return false;
    }

    public boolean removeBeakon(UUID beakonId) {
        return beakons.removeIf(b -> b.id().equals(beakonId));
    }

    private void pruneBeakons(long now) {
        beakons.removeIf(b -> b.expiresAt() <= now);
    }

    /** Super Jump landing locations visible on the tactical map for {@code viewer}. */
    public List<Location> visibleJumpMarkers(PlayerSession viewer) {
        List<Location> out = new ArrayList<>();
        if (viewer == null || !viewer.player.isOnline()) {
            return out;
        }
        Location viewerLoc = viewer.player.getLocation();
        for (ActiveSuperJump jump : activeJumps.values()) {
            if (jump.landingLoc == null) continue;
            if (jump.jumper.team == viewer.team) {
                out.add(jump.landingLoc);
            } else if (!jump.stealthJump || viewerLoc.distanceSquared(jump.landingLoc) <= 81.0) {
                out.add(jump.landingLoc);
            }
        }
        return out;
    }

    public boolean startSuperJumpToPlayer(PlayerSession jumper, UUID allyUuid) {
        if (!canStartSuperJump(jumper)) {
            return false;
        }
        PlayerSession ally = sessions.get(allyUuid);
        if (ally == null || ally == jumper || ally.team != jumper.team
                || !ally.alive || !ally.player.isOnline() || ally.superJumping) {
            jumper.player.sendMessage(Text.error("その味方へは現在スーパージャンプできません。"));
            return false;
        }
        String label = plugin.bedrock().displayName(ally.player);
        boolean started = beginSuperJump(jumper, allyUuid, null, label, ally.player.getLocation(), 0);
        if (started) {
            ally.jumpTargets++;
        }
        return started;
    }

    public boolean startSuperJumpToBeakon(PlayerSession jumper, UUID beakonId) {
        if (!canStartSuperJump(jumper)) {
            return false;
        }
        pruneBeakons(System.currentTimeMillis());
        Beakon target = null;
        for (Beakon b : beakons) {
            if (b.id().equals(beakonId) && b.team() == jumper.team) {
                target = b;
                break;
            }
        }
        if (target == null) {
            jumper.player.sendMessage(Text.error("そのジャンプビーコンはすでに消失しています。"));
            return false;
        }
        return beginSuperJump(jumper, null, target.id(),
                "ビーコン (" + target.ownerName() + ")", target.location(), target.subPower());
    }

    public boolean startSuperJumpToSpawn(PlayerSession jumper) {
        if (!canStartSuperJump(jumper)) {
            return false;
        }
        Location spawn = jumper.spawnLocation() != null ? jumper.spawnLocation() : arena.spawn(jumper.team);
        if (spawn == null) {
            jumper.player.sendMessage(Text.error("自陣スポーンが見つかりません。"));
            return false;
        }
        Location dest = settings.spawnLandingEnabled ? computeSpawnPerch(spawn) : spawn.clone();
        return beginSuperJump(jumper, null, null, "自陣リスポーン", dest, 0);
    }

    private Location computeSpawnPerch(Location spawnBase) {
        Stage st = arena.stage();
        double desiredHover = (st != null && st.landingHoverHeight() != null)
                ? st.landingHoverHeight() : settings.spawnLandingHoverHeight;
        double clearTop = desiredHover <= 0.1
                ? spawnBase.getY()
                : arena.clearCeilingY(spawnBase.getBlockX(), spawnBase.getBlockZ(),
                        spawnBase.getY(), spawnBase.getY() + desiredHover);
        double actualY = Math.max(spawnBase.getY(), Math.min(spawnBase.getY() + desiredHover, clearTop));
        Location perch = spawnBase.clone();
        perch.setY(actualY);
        if (desiredHover >= 2.0 && perch.getPitch() < 12f) {
            perch.setPitch(24f);
        }
        return perch;
    }

    private boolean canStartSuperJump(PlayerSession jumper) {
        if (cleaned || state != State.PLAYING || jumper == null || !jumper.alive || !jumper.player.isOnline()) {
            if (jumper != null && jumper.player.isOnline()) {
                jumper.player.sendMessage(Text.error("試合開始後にスーパージャンプできます。"));
            }
            return false;
        }
        if (jumper.superJumping || jumper.superJumpCharging || activeJumps.containsKey(jumper.uuid)) {
            jumper.player.sendActionBar(Component.text("すでにスーパージャンプ中です！", NamedTextColor.YELLOW));
            return false;
        }
        if (ruleEngine.isRainmakerCarrier(jumper.uuid)) {
            jumper.player.sendActionBar(Component.text("ガチホコ所持中はスーパージャンプできません！", NamedTextColor.RED));
            return false;
        }
        return true;
    }

    private boolean beginSuperJump(PlayerSession jumper, UUID targetPlayerUuid, UUID targetBeakonId,
                                   String targetLabel, Location initialTarget, int beakonSubPower) {
        cancelSpawnLanding(jumper);
        int windup = Math.max(6, jumper.superJumpWindupTicks() - beakonSubPower * 2);
        int flight = Math.max(10, jumper.superJumpFlightTicks() - beakonSubPower * 2);
        boolean returnToSpawn = targetPlayerUuid == null && targetBeakonId == null;
        Location landing = returnToSpawn
                ? initialTarget.clone()
                : arena.safeLandingLocation(initialTarget.clone());
        boolean stealth = jumper.has(GearAbility.STEALTH_JUMP);

        jumper.resetWeaponState();
        jumper.superJumpCharging = true;
        ActiveSuperJump jump = new ActiveSuperJump(
                jumper, targetPlayerUuid, targetBeakonId, targetLabel,
                jumper.player.getLocation().clone(), landing, windup, flight, stealth, false);
        activeJumps.put(jumper.uuid, jump);

        jumper.player.playSound(jumper.player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.8f, 1.35f);
        jumper.player.sendActionBar(Component.text(
                "スーパージャンプ準備中 → " + targetLabel, NamedTextColor.YELLOW, TextDecoration.BOLD));
        return true;
    }

    // ------------------------------------------------------------------
    // Splatoon 3 Spawner Landing (aimed drop after spawn / respawn)
    // ------------------------------------------------------------------

    public void beginSpawnLanding(PlayerSession session, boolean matchStart) {
        if (cleaned || session == null || !session.alive || !session.player.isOnline()) {
            return;
        }
        cancelSuperJump(session);
        cancelSpawnLanding(session);

        Player player = session.player;
        Location spawnBase = session.spawnLocation() != null
                ? session.spawnLocation()
                : arena.spawn(session.team);
        if (spawnBase == null) {
            return;
        }

        Stage st = arena.stage();
        double maxRadius = (st != null && st.landingRadius() != null)
                ? st.landingRadius() : settings.spawnLandingRangeRadius;
        Location perch = computeSpawnPerch(spawnBase);

        session.resetWeaponState();
        session.spawnLandingChoosing = true;
        player.teleport(perch);
        player.setAllowFlight(true);
        player.setFlying(true);
        player.setVelocity(new Vector(0, 0, 0));
        player.setFallDistance(0);
        player.getInventory().setHeldItemSlot(0);
        // Re-assert flight on the next tick so post-respawn / auto-return client state never drops out of hover.
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!cleaned && session.spawnLandingChoosing && player.isOnline()) {
                player.setAllowFlight(true);
                player.setFlying(true);
                player.setVelocity(new Vector(0, 0, 0));
            }
        }, 1L);

        Location initialTarget = computeSpawnLandingTarget(session, spawnBase, perch, maxRadius, spawnBase);
        int maxTicks = Math.max(40, settings.spawnLandingSelectSeconds * 20);
        activeSpawnLandings.put(session.uuid,
                new SpawnLandingState(session, spawnBase, perch, maxRadius, maxTicks, initialTarget));

        showTitle(player,
                Component.text(matchStart ? "GO! 着地位置を選択" : "リスポーン！着地選択",
                        session.team.rgbTextColor(), TextDecoration.BOLD),
                Component.text("照準を合わせてクリックで降下（4番マップで味方ジャンプ可）", NamedTextColor.WHITE));
        player.playSound(perch, Sound.BLOCK_BEACON_ACTIVATE, 0.7f, 1.5f);
    }

    public boolean confirmSpawnLanding(PlayerSession session, boolean force) {
        if (session == null) {
            return false;
        }
        SpawnLandingState st = activeSpawnLandings.get(session.uuid);
        if (st == null) {
            session.spawnLandingChoosing = false;
            return false;
        }
        // Short 6-tick grace period avoids accidental instant launch from held attack buttons.
        if (!force && st.elapsedTicks < 6) {
            return true;
        }
        activeSpawnLandings.remove(session.uuid);
        session.spawnLandingChoosing = false;
        Player player = session.player;
        if (!player.isOnline() || !session.alive || cleaned) {
            return false;
        }
        player.setFlying(false);
        player.setAllowFlight(false);

        Location landing = st.targetLoc != null
                ? arena.safeLandingLocation(st.targetLoc.clone())
                : arena.safeLandingLocation(st.spawnBase.clone());
        int flight = Math.max(8, settings.spawnLandingFlightTicks);
        ActiveSuperJump dive = new ActiveSuperJump(
                session, null, null, "スポナー降下",
                player.getLocation().clone(), landing, 0, flight, false, true);
        activeJumps.put(session.uuid, dive);
        launchSuperJump(dive);
        return true;
    }

    public void cancelSpawnLanding(PlayerSession session) {
        if (session == null) {
            return;
        }
        SpawnLandingState removed = activeSpawnLandings.remove(session.uuid);
        session.spawnLandingChoosing = false;
        if (removed != null && session.player.isOnline()) {
            session.player.setFlying(false);
            session.player.setAllowFlight(false);
        }
    }

    private void tickSpawnLandings() {
        if (activeSpawnLandings.isEmpty()) {
            return;
        }
        for (SpawnLandingState st : new ArrayList<>(activeSpawnLandings.values())) {
            PlayerSession session = st.session;
            if (!activeSession(session)) {
                cancelSpawnLanding(session);
                continue;
            }
            Player player = session.player;
            st.elapsedTicks++;

            // Keep player smoothly perched while allowing full camera aiming
            Location cur = player.getLocation();
            if (cur.distanceSquared(st.perchLoc) > 0.04) {
                Location lock = st.perchLoc.clone();
                lock.setYaw(cur.getYaw());
                lock.setPitch(cur.getPitch());
                player.teleport(lock);
            }
            if (!player.getAllowFlight()) {
                player.setAllowFlight(true);
            }
            if (!player.isFlying()) {
                player.setFlying(true);
            }
            player.setVelocity(new Vector(0, 0, 0));
            player.setFallDistance(0);

            st.targetLoc = computeSpawnLandingTarget(session, st.spawnBase, st.perchLoc, st.maxRadius, st.targetLoc);

            if (st.elapsedTicks % 2 == 0) {
                renderSpawnLandingPreview(st);
                double remainSec = Math.max(0.0, (st.maxTicks - st.elapsedTicks) / 20.0);
                int dist = (int) Math.round(st.spawnBase.distance(st.targetLoc));
                player.sendActionBar(Component.text("◎ 着地位置を選択中！ ", session.team.rgbTextColor(), TextDecoration.BOLD)
                        .append(Component.text("クリックで降下 ", NamedTextColor.WHITE))
                        .append(Component.text(String.format(java.util.Locale.ROOT,
                                "(距離 %dm / 残り %.1f秒)", dist, remainSec), NamedTextColor.YELLOW))
                        .append(Component.text("  [4番マップ: 味方ジャンプ]", NamedTextColor.GRAY)));
            }

            if (st.elapsedTicks >= st.maxTicks) {
                confirmSpawnLanding(session, true);
            }
        }
    }

    private Location computeSpawnLandingTarget(PlayerSession session, Location spawnBase, Location perchLoc,
                                               double maxRadius, Location previous) {
        Player player = session.player;
        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection().clone().normalize();
        World w = eye.getWorld();

        Stage stage = arena.stage();
        List<Location> presets = stage != null ? stage.landingPoints(session.team) : List.of();
        if (!presets.isEmpty()) {
            Location best = presets.getFirst();
            double bestDot = -2.0;
            for (Location cand : presets) {
                Vector toCand = cand.clone().add(0, 0.5, 0).subtract(eye).toVector();
                if (toCand.lengthSquared() < 0.001) {
                    continue;
                }
                double dot = dir.dot(toCand.normalize());
                if (dot > bestDot) {
                    bestDot = dot;
                    best = cand;
                }
            }
            return arena.safeLandingLocation(best.clone());
        }

        double traceMax = maxRadius + Math.abs(perchLoc.getY() - spawnBase.getY()) + 20.0;
        org.bukkit.util.RayTraceResult hit = w.rayTraceBlocks(eye, dir, traceMax,
                org.bukkit.FluidCollisionMode.NEVER, true);
        Location raw;
        if (hit != null && hit.getHitPosition() != null) {
            Vector hp = hit.getHitPosition();
            raw = new Location(w, hp.getX(), hp.getY() + 0.1, hp.getZ());
        } else if (dir.getY() < -0.05) {
            double t = (spawnBase.getY() - eye.getY()) / dir.getY();
            t = Math.max(1.0, Math.min(traceMax, t));
            raw = eye.clone().add(dir.clone().multiply(t));
        } else {
            Vector flat = new Vector(dir.getX(), 0, dir.getZ());
            if (flat.lengthSquared() < 0.0001) {
                return previous != null ? previous : arena.safeLandingLocation(spawnBase.clone());
            }
            flat.normalize().multiply(Math.min(maxRadius, 10.0));
            raw = spawnBase.clone().add(flat);
        }

        double dx = raw.getX() - spawnBase.getX();
        double dz = raw.getZ() - spawnBase.getZ();
        double horizDist = Math.hypot(dx, dz);
        if (horizDist > maxRadius && horizDist > 0.001) {
            double scale = maxRadius / horizDist;
            raw.setX(spawnBase.getX() + dx * scale);
            raw.setZ(spawnBase.getZ() + dz * scale);
        }
        return arena.safeLandingLocation(raw);
    }

    private void renderSpawnLandingPreview(SpawnLandingState st) {
        if (st.targetLoc == null) {
            return;
        }
        Player viewer = st.session.player;
        Particle.DustOptions teamDust = new Particle.DustOptions(st.session.team.inkColor(), 1.45f);
        Particle.DustOptions accentDust = new Particle.DustOptions(org.bukkit.Color.WHITE, 1.05f);
        double phase = st.elapsedTicks * 0.35;

        // If fixed landing candidates exist on this stage, show subtle rings on all candidates
        Stage stage = arena.stage();
        if (stage != null) {
            List<Location> presets = stage.landingPoints(st.session.team);
            if (!presets.isEmpty()) {
                Particle.DustOptions dimDust = new Particle.DustOptions(st.session.team.inkColor(), 0.85f);
                for (Location cand : presets) {
                    for (int i = 0; i < 6; i++) {
                        double a = i * (Math.PI * 2.0 / 6.0);
                        viewer.spawnParticle(Particle.DUST,
                                cand.clone().add(Math.cos(a) * 0.75, 0.15, Math.sin(a) * 0.75),
                                1, 0, 0, 0, 0, dimDust);
                    }
                }
            }
        }

        // Vivid rotating ring + vertical beacon beam at aimed landing target
        for (int i = 0; i < 12; i++) {
            double ang = phase + i * (Math.PI * 2.0 / 12.0);
            Location pt = st.targetLoc.clone().add(Math.cos(ang) * 1.15, 0.18, Math.sin(ang) * 1.15);
            viewer.spawnParticle(Particle.DUST, pt, 1, 0, 0, 0, 0, i % 3 == 0 ? accentDust : teamDust);
        }
        for (double y = 0.4; y <= 3.2; y += 0.7) {
            viewer.spawnParticle(Particle.DUST, st.targetLoc.clone().add(0, y, 0),
                    1, 0, 0, 0, 0, teamDust);
        }

        // Parabolic dive trajectory dots from perch to landing target
        double arc = Math.max(2.0, Math.min(6.0, 2.0 + st.perchLoc.distance(st.targetLoc) * 0.12));
        for (int s = 1; s <= 7; s++) {
            double t = s / 8.0;
            double x = st.perchLoc.getX() + (st.targetLoc.getX() - st.perchLoc.getX()) * t;
            double z = st.perchLoc.getZ() + (st.targetLoc.getZ() - st.perchLoc.getZ()) * t;
            double y = st.perchLoc.getY() + (st.targetLoc.getY() - st.perchLoc.getY()) * t
                    + 4.0 * arc * t * (1.0 - t);
            viewer.spawnParticle(Particle.DUST, new Location(st.perchLoc.getWorld(), x, y, z),
                    1, 0, 0, 0, 0, accentDust);
        }
    }

    public void cancelSuperJump(PlayerSession jumper) {
        if (jumper == null) {
            return;
        }
        activeJumps.remove(jumper.uuid);
        jumper.superJumpCharging = false;
        jumper.superJumping = false;
    }

    private void tickSuperJumps() {
        if (activeJumps.isEmpty()) {
            return;
        }
        for (ActiveSuperJump jump : new ArrayList<>(activeJumps.values())) {
            PlayerSession jumper = jump.jumper;
            if (!activeSession(jumper)) {
                cancelSuperJump(jumper);
                continue;
            }
            Player player = jumper.player;
            jump.elapsedTicks++;

            if (!jump.launched) {
                // Track live ally position during windup if ally is still alive & grounded
                if (jump.targetPlayerUuid != null) {
                    PlayerSession ally = sessions.get(jump.targetPlayerUuid);
                    if (ally != null && ally.alive && ally.player.isOnline() && !ally.superJumping) {
                        jump.landingLoc = arena.safeLandingLocation(ally.player.getLocation());
                    }
                }
                // Windup ink swirl around jumper
                if (jump.elapsedTicks % 2 == 0) {
                    player.getWorld().spawnParticle(Particle.DUST,
                            player.getLocation().clone().add(0, 0.4, 0), 8, 0.4, 0.25, 0.4, 0,
                            new Particle.DustOptions(jumper.team.inkColor(), 1.3f));
                }
                spawnJumpLandingMarker(jump);

                if (jump.elapsedTicks >= jump.windupTicks) {
                    launchSuperJump(jump);
                }
                continue;
            }

            // Airborne parabolic flight
            double t = Math.min(1.0, (double) jump.elapsedTicks / jump.flightTicks);
            double x = jump.startLoc.getX() + (jump.landingLoc.getX() - jump.startLoc.getX()) * t;
            double z = jump.startLoc.getZ() + (jump.landingLoc.getZ() - jump.startLoc.getZ()) * t;
            double y = jump.startLoc.getY() + (jump.landingLoc.getY() - jump.startLoc.getY()) * t
                    + 4.0 * jump.arcHeight * t * (1.0 - t);
            Location step = new Location(jump.startLoc.getWorld(), x, y, z,
                    player.getLocation().getYaw(), player.getLocation().getPitch());
            player.teleport(step);
            player.setFallDistance(0);
            player.setVelocity(new Vector(0, 0, 0));

            player.getWorld().spawnParticle(Particle.DUST, step.clone().add(0, 0.6, 0), 10,
                    0.25, 0.25, 0.25, 0, new Particle.DustOptions(jumper.team.inkColor(), 1.6f));
            player.getWorld().spawnParticle(Particle.SPLASH, step.clone().add(0, 0.3, 0), 4,
                    0.2, 0.2, 0.2, 0.02);
            spawnJumpLandingMarker(jump);

            if (jump.elapsedTicks >= jump.flightTicks) {
                landSuperJump(jump);
            }
        }
    }

    private void launchSuperJump(ActiveSuperJump jump) {
        PlayerSession jumper = jump.jumper;
        Player player = jumper.player;
        jump.launched = true;
        jump.elapsedTicks = 0;
        jumper.superJumpCharging = false;
        jumper.superJumping = true;
        jump.startLoc = player.getLocation().clone();

        double dist = jump.startLoc.distance(jump.landingLoc);
        double desiredArc = jump.spawnerDive
                ? Math.max(2.2, Math.min(6.5, 2.2 + dist * 0.14))
                : Math.max(5.5, Math.min(13.5, 5.5 + dist * 0.22));
        double baseY = Math.max(jump.startLoc.getY(), jump.landingLoc.getY());
        Location mid = jump.startLoc.clone().add(jump.landingLoc).multiply(0.5);
        double clearTop = Math.min(
                arena.clearCeilingY(jump.startLoc.getBlockX(), jump.startLoc.getBlockZ(), baseY, baseY + desiredArc),
                Math.min(
                        arena.clearCeilingY(mid.getBlockX(), mid.getBlockZ(), baseY, baseY + desiredArc),
                        arena.clearCeilingY(jump.landingLoc.getBlockX(), jump.landingLoc.getBlockZ(), baseY, baseY + desiredArc)));
        jump.arcHeight = Math.max(2.0, Math.min(desiredArc, clearTop - baseY));

        World w = jump.startLoc.getWorld();
        w.playSound(jump.startLoc, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.9f, 1.35f);
        w.playSound(jump.startLoc, Sound.ENTITY_PLAYER_SPLASH, 0.8f, 1.4f);
        w.spawnParticle(Particle.DUST, jump.startLoc.clone().add(0, 0.5, 0), 28,
                0.5, 0.4, 0.5, 0, new Particle.DustOptions(jumper.team.inkColor(), 1.6f));

        if (jump.targetPlayerUuid != null) {
            PlayerSession ally = sessions.get(jump.targetPlayerUuid);
            if (ally != null && ally.player.isOnline()) {
                ally.player.sendActionBar(Component.text(
                        plugin.bedrock().displayName(player) + " があなたへスーパージャンプ中！",
                        jumper.team.textColor()));
            }
        }
    }

    private void landSuperJump(ActiveSuperJump jump) {
        PlayerSession jumper = jump.jumper;
        Player player = jumper.player;
        activeJumps.remove(jumper.uuid);
        jumper.superJumping = false;
        jumper.superJumpCharging = false;

        Location finalLoc = jump.landingLoc.clone();
        finalLoc.setYaw(player.getLocation().getYaw());
        finalLoc.setPitch(player.getLocation().getPitch());
        player.teleport(finalLoc);
        player.setFallDistance(0);
        player.setVelocity(new Vector(0, 0, 0));
        // Switch back to slot 0 (main weapon) so the player can shoot immediately on landing.
        player.getInventory().setHeldItemSlot(0);

        World w = finalLoc.getWorld();
        w.playSound(finalLoc, Sound.ENTITY_PLAYER_SPLASH, 1.0f, 1.15f);
        w.playSound(finalLoc, Sound.ENTITY_SLIME_SQUISH, 0.8f, 1.2f);
        w.spawnParticle(Particle.DUST, finalLoc.clone().add(0, 0.4, 0), 32,
                0.7, 0.3, 0.7, 0, new Particle.DustOptions(jumper.team.inkColor(), 1.5f));
        w.spawnParticle(Particle.SPLASH, finalLoc.clone().add(0, 0.5, 0), 18, 0.6, 0.3, 0.6, 0.08);

        if (jump.targetBeakonId != null) {
            removeBeakon(jump.targetBeakonId);
            w.playSound(finalLoc, Sound.BLOCK_BEACON_DEACTIVATE, 0.6f, 1.4f);
        }

        // Spawner Dive paints a clean landing splash and grants brief spawn protection.
        if (jump.spawnerDive) {
            arena.paint(finalLoc, jumper.team, 1.8);
            int protTicks = settings.spawnProtectionTicks + jumper.protectionBonusTicks();
            jumper.protectedUntil = Math.max(jumper.protectedUntil,
                    System.currentTimeMillis() + Math.max(0, protTicks) * 50L);
        }

        // Drop Roller (受け身術): paint feet, Speed II burst, short roll dash & brief protection
        int drop = jumper.count(GearAbility.DROP_ROLLER);
        if (drop > 0) {
            arena.paint(finalLoc, jumper.team, 2.2 + 0.5 * drop);
            player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 1,
                    true, false, false), true);
            jumper.protectedUntil = Math.max(jumper.protectedUntil, System.currentTimeMillis() + 750L);
            Vector roll = horizontalDirection(player).multiply(0.55);
            roll.setY(0.18);
            player.setVelocity(roll);
        }

        // Stealth Jump brief anti-glow after landing
        if (jump.stealthJump) {
            jumper.glowImmuneUntil = Math.max(jumper.glowImmuneUntil, System.currentTimeMillis() + 3000L);
        }

        // Return-to-Spawn Super Jump (自陣リスポーンへ帰還): enter Spawner Landing selection again!
        boolean returnToSpawn = !jump.spawnerDive && jump.targetPlayerUuid == null && jump.targetBeakonId == null;
        if (returnToSpawn && state == State.PLAYING && settings.spawnLandingEnabled) {
            jumper.ink = settings.inkMax;
            beginSpawnLanding(jumper, false);
            return;
        }

        player.sendActionBar(Component.text("着地！ (" + jump.targetLabel + ")",
                jumper.team.rgbTextColor(), TextDecoration.BOLD));
    }

    /** Renders the rotating ring + vertical beam at the landing spot (respects Stealth Jump). */
    private void spawnJumpLandingMarker(ActiveSuperJump jump) {
        if (jump.elapsedTicks % 2 != 0 || jump.landingLoc == null) {
            return;
        }
        Particle.DustOptions dust = new Particle.DustOptions(jump.jumper.team.inkColor(), 1.35f);
        double phase = jump.elapsedTicks * 0.35;
        List<Location> ringPts = new ArrayList<>(10);
        for (int i = 0; i < 8; i++) {
            double ang = phase + i * (Math.PI * 2.0 / 8.0);
            ringPts.add(jump.landingLoc.clone().add(Math.cos(ang) * 0.95, 0.15, Math.sin(ang) * 0.95));
        }
        ringPts.add(jump.landingLoc.clone().add(0, 0.8, 0));
        ringPts.add(jump.landingLoc.clone().add(0, 1.6, 0));

        for (PlayerSession viewer : sessions.values()) {
            if (!viewer.player.isOnline()) continue;
            if (viewer.team != jump.jumper.team && jump.stealthJump
                    && viewer.player.getLocation().distanceSquared(jump.landingLoc) > 81.0) {
                continue;
            }
            for (Location pt : ringPts) {
                viewer.player.spawnParticle(Particle.DUST, pt, 1, 0, 0, 0, 0, dust);
            }
        }
    }

    // ------------------------------------------------------------------
    // Respawn helpers
    // ------------------------------------------------------------------

    private void applyRespawnExtras(PlayerSession session) {
        Player player = session.player;
        int drop = session.count(GearAbility.DROP_ROLLER);
        if (drop > 0) {
            arena.paint(player.getLocation(), session.team, 2.0 + 0.5 * drop);
        }
        if (session.has(GearAbility.QUICK_SUPER_JUMP)) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 0,
                    true, false, false), true);
        }
    }

    /** Begins the Splatoon 3 respawn wait countdown (Spectator camera -> respawn). */
    public void onRespawn(PlayerSession session) {
        if (cleaned || !sessions.containsKey(session.uuid)) {
            return;
        }
        if (state != State.PLAYING || settings.respawnSeconds <= 0) {
            completeRespawn(session);
            return;
        }
        int baseTicks = settings.respawnSeconds * 20;
        if (specials.hasTacticoolerBuff(session.uuid)) {
            baseTicks = 30; // 1.5s fast respawn with Tacticooler!
        } else {
            int qr = session.count(GearAbility.QUICK_RESPAWN);
            baseTicks = Math.max(40, baseTicks - qr * 20);
        }
        if (session.lastAttacker != null) {
            PlayerSession killer = sessions.get(session.lastAttacker);
            if (killer != null && killer.has(GearAbility.RESPAWN_PUNISHER)) {
                baseTicks += 30;
            }
        }
        session.alive = false;
        pendingRespawns.put(session.uuid, baseTicks);
        Player player = session.player;
        if (player.isOnline()) {
            player.setGameMode(org.bukkit.GameMode.SPECTATOR);
            int sec = Math.max(1, (baseTicks + 19) / 20);
            showTitle(player,
                    Component.text("やられた！", NamedTextColor.RED, TextDecoration.BOLD),
                    Component.text("復活まで あと " + sec + " 秒", NamedTextColor.WHITE));
        }
    }

    private void tickPendingRespawns() {
        if (pendingRespawns.isEmpty()) return;
        for (UUID uuid : new ArrayList<>(pendingRespawns.keySet())) {
            Integer rem = pendingRespawns.get(uuid);
            if (rem == null) continue;
            PlayerSession session = sessions.get(uuid);
            if (session == null || !session.player.isOnline()) {
                pendingRespawns.remove(uuid);
                continue;
            }
            int next = rem - 1;
            if (next <= 0) {
                pendingRespawns.remove(uuid);
                completeRespawn(session);
            } else {
                pendingRespawns.put(uuid, next);
                if (next % 20 == 0) {
                    int sec = next / 20;
                    session.player.sendActionBar(Component.text("復活まで あと " + sec + " 秒...",
                            NamedTextColor.YELLOW, TextDecoration.BOLD));
                    session.player.playSound(session.player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.5f, 1.2f);
                }
            }
        }
    }

    private void completeRespawn(PlayerSession session) {
        if (cleaned || !sessions.containsKey(session.uuid)) {
            return;
        }
        Location spawn = session.spawnLocation();
        if (spawn == null) {
            spawn = arena.spawn(session.team);
        }
        if (spawn == null) {
            return;
        }
        if (session.player.isOnline()) {
            session.player.setGameMode(org.bukkit.GameMode.ADVENTURE);
        }
        boolean doLanding = state == State.PLAYING && settings.spawnLandingEnabled && settings.spawnLandingOnRespawn;
        session.respawn(settings.inkMax, doLanding ? null : spawn, settings.spawnProtectionTicks);
        applyRespawnExtras(session);
        if (doLanding) {
            beginSpawnLanding(session, false);
        }
    }

    // ------------------------------------------------------------------
    // Squid Roll (イカロール), Squid Surge (イカノボリ) & Ink Flow State (イカフロー)
    // ------------------------------------------------------------------

    private void flashActionHint(PlayerSession session, Component text, long durationMs) {
        session.actionHint = text;
        session.actionHintUntil = System.currentTimeMillis() + durationMs;
        if (session.player.isOnline()) {
            session.player.sendActionBar(text);
        }
    }

    /** Detects a sharp direction reversal + jump while swimming on own ink and performs Squid Roll. */
    private void checkAndTriggerSquidRoll(PlayerSession session, Location loc, double dx, double dy, double dz) {
        long now = System.currentTimeMillis();
        double speed = Math.hypot(dx, dz);
        double yawRad = Math.toRadians(loc.getYaw());
        double fwdX = -Math.sin(yawRad);
        double fwdZ = Math.cos(yawRad);

        int intensify = session.count(GearAbility.INTENSIFY_ACTION);
        long cooldownMs = Math.max(850L, 1600L - intensify * 200L - (session.isInkFlowActive() ? 250L : 0L));

        if (dy > 0.12 && now - session.prevSwimAt <= 550L && now - session.lastSquidRollAt >= cooldownMs) {
            double lookDot = fwdX * session.prevSwimDirX + fwdZ * session.prevSwimDirZ;
            double moveDot = speed > 0.03
                    ? (dx * session.prevSwimDirX + dz * session.prevSwimDirZ) / speed
                    : lookDot;
            if (lookDot < -0.20 || moveDot < -0.20) {
                session.lastSquidRollAt = now;
                long armorMs = 600L + intensify * 100L + (session.isInkFlowActive() ? 150L : 0L);
                session.squidArmorUntil = Math.max(session.squidArmorUntil, now + armorMs);
                double launchX = (moveDot < -0.20 && speed > 0.03) ? (dx / speed) : fwdX;
                double launchZ = (moveDot < -0.20 && speed > 0.03) ? (dz / speed) : fwdZ;
                session.player.setVelocity(new Vector(launchX * 0.78, 0.48, launchZ * 0.78));
                session.player.setFallDistance(0);
                World world = loc.getWorld();
                if (world != null) {
                    world.playSound(loc, Sound.ENTITY_DOLPHIN_SPLASH, 0.85f, 1.55f);
                    world.playSound(loc, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.65f, 1.4f);
                    Particle.DustOptions dust = new Particle.DustOptions(session.team.inkColor(), 1.35f);
                    world.spawnParticle(Particle.DUST, loc.clone().add(0, 0.45, 0), 16, 0.4, 0.25, 0.4, 0, dust);
                    world.spawnParticle(Particle.END_ROD, loc.clone().add(0, 0.6, 0), 10, 0.35, 0.3, 0.35, 0.06);
                }
                flashActionHint(session, Component.text("↺ イカロール！(アーマー付与)",
                        NamedTextColor.AQUA, TextDecoration.BOLD), 900L);
                session.prevSwimAt = 0L;
                return;
            }
        }

        if (speed >= 0.14) {
            session.prevSwimDirX = dx / speed;
            session.prevSwimDirZ = dz / speed;
            session.prevSwimAt = now;
        }
    }

    /** Launches the player sharply upward off a charged inked wall with temporary Squid Armor. */
    private void triggerSquidSurge(PlayerSession session) {
        Player player = session.player;
        Location loc = player.getLocation();
        long now = System.currentTimeMillis();
        int intensify = session.count(GearAbility.INTENSIFY_ACTION);
        long armorMs = 750L + intensify * 120L + (session.isInkFlowActive() ? 150L : 0L);
        session.squidArmorUntil = Math.max(session.squidArmorUntil, now + armorMs);
        session.wallChargeTicks = 0;
        session.wallSurgeReady = false;

        double yawRad = Math.toRadians(loc.getYaw());
        double fwdX = -Math.sin(yawRad);
        double fwdZ = Math.cos(yawRad);
        player.setFallDistance(0);
        player.setVelocity(new Vector(fwdX * 0.30, 0.84, fwdZ * 0.30));

        World world = loc.getWorld();
        if (world != null) {
            world.playSound(loc, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.8f, 1.45f);
            world.playSound(loc, Sound.ENTITY_DOLPHIN_SPLASH, 0.85f, 1.6f);
            Particle.DustOptions dust = new Particle.DustOptions(session.team.inkColor(), 1.45f);
            world.spawnParticle(Particle.DUST, loc.clone().add(0, 0.6, 0), 20, 0.35, 0.5, 0.35, 0, dust);
            world.spawnParticle(Particle.END_ROD, loc.clone().add(0, 0.8, 0), 12, 0.3, 0.5, 0.3, 0.08);
        }
        flashActionHint(session, Component.text("⚡ イカノボリ！(アーマー付与)",
                NamedTextColor.AQUA, TextDecoration.BOLD), 1000L);
    }

    /**
     * Ink Flow State (イカフロー状態 — Ver.11.0.0): triggered by rapid multi-kills/assists within 12s.
     * Grants 30s boost to run speed, swim speed, enemy ink resistance, and action cooldowns,
     * auto-paints around feet on activation, and extends duration on further kills/assists.
     */
    public void recordFlowCredit(PlayerSession session, boolean isKill) {
        if (cleaned || state != State.PLAYING || session == null || !session.alive || !session.player.isOnline()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (session.isInkFlowActive()) {
            long addMs = isKill ? 8_000L : 4_000L;
            session.flowUntil = Math.min(now + 30_000L, session.flowUntil + addMs);
            flashActionHint(session, Component.text("✦ イカフロー延長！(+" + (addMs / 1000L) + "秒)",
                    NamedTextColor.AQUA, TextDecoration.BOLD), 1100L);
            return;
        }
        if (now - session.lastFlowCreditAt > 12_000L) {
            session.recentFlowCredit = 0;
        }
        session.lastFlowCreditAt = now;
        session.recentFlowCredit += isKill ? 2 : 1;
        if (session.recentFlowCredit >= 4) {
            session.recentFlowCredit = 0;
            session.flowUntil = now + 30_000L;
            Player player = session.player;
            Location loc = player.getLocation();
            int painted = arena.paint(loc, session.team, 2.4);
            if (painted > 0) {
                session.paintedBlocks += painted;
                session.addSpecial(painted * 0.4);
            }
            World world = loc.getWorld();
            if (world != null) {
                world.playSound(loc, Sound.BLOCK_BEACON_POWER_SELECT, 0.85f, 1.55f);
                world.playSound(loc, Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.6f);
                Particle.DustOptions dust = new Particle.DustOptions(session.team.inkColor(), 1.5f);
                world.spawnParticle(Particle.DUST, loc.clone().add(0, 0.9, 0), 26, 0.65, 0.65, 0.65, 0, dust);
                world.spawnParticle(Particle.END_ROD, loc.clone().add(0, 1.0, 0), 16, 0.55, 0.55, 0.55, 0.08);
            }
            player.sendMessage(Text.success("✦ イカフロー状態発動！(30秒 — 移動・イカ速・耐性・アクション強化)"));
            flashActionHint(session, Component.text("✦ イカフロー状態発動！(30秒)",
                    NamedTextColor.AQUA, TextDecoration.BOLD), 1600L);
        }
    }

    // ------------------------------------------------------------------
    // Team Signals (カモン！ / ナイス！ / やられた！), WIPEOUT & Match Awards
    // ------------------------------------------------------------------

    /** Sends a Splatoon 3 team signal ("カモン！", "ナイス！", or "やられた！") to all teammates. */
    public void sendSignal(PlayerSession sender, boolean nice) {
        if (cleaned || sender == null || !sender.player.isOnline()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - sender.lastSignalAt < 1500L) {
            return;
        }
        sender.lastSignalAt = now;

        boolean ouch = !nice && !sender.alive;
        String senderName = plugin.bedrock().displayName(sender.player);
        Location loc = sender.player.getLocation().clone();

        Component badge;
        Sound sound;
        float pitch;
        if (ouch) {
            badge = Component.text("✖ やられた！", NamedTextColor.RED, TextDecoration.BOLD);
            sound = Sound.BLOCK_NOTE_BLOCK_BASS;
            pitch = 0.75f;
        } else if (nice) {
            sender.niceCount++;
            badge = Component.text("★ ナイス！", NamedTextColor.GOLD, TextDecoration.BOLD);
            sound = Sound.ENTITY_EXPERIENCE_ORB_PICKUP;
            pitch = 1.85f;
            if (specials.cheerBooyahBomb(sender)) {
                sender.addSpecial(3.5);
                sender.player.sendActionBar(Component.text("★ ナイス！ ナイスダマを応援！（SP +3.5%）",
                        NamedTextColor.GOLD, TextDecoration.BOLD));
            }
        } else {
            badge = Component.text("▶ カモン！", NamedTextColor.AQUA, TextDecoration.BOLD);
            sound = Sound.BLOCK_NOTE_BLOCK_CHIME;
            pitch = 1.45f;
        }

        String posHint = " (" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ() + ")";
        Component msg = Component.empty()
                .append(badge)
                .append(Component.text(" ", NamedTextColor.GRAY))
                .append(sender.team.colored(senderName))
                .append(ouch || !nice ? Component.text(posHint, NamedTextColor.DARK_GRAY) : Component.empty());

        for (PlayerSession ally : sessions.values()) {
            if (ally.team == sender.team && ally.player.isOnline()) {
                ally.player.sendMessage(msg);
                ally.player.playSound(ally.player.getLocation(), sound, 0.85f, pitch);
                if (!ally.uuid.equals(sender.uuid)) {
                    ally.player.sendActionBar(msg);
                }
            }
        }
        spawnSignalBeacon(loc, sender.team, ouch ? org.bukkit.Color.RED : (nice ? org.bukkit.Color.YELLOW : sender.team.inkColor()));
    }

    private void spawnSignalBeacon(Location origin, GameTeam team, org.bukkit.Color color) {
        World world = origin.getWorld();
        if (world == null) {
            return;
        }
        Particle.DustOptions dust = new Particle.DustOptions(color, 1.4f);
        for (int wave = 0; wave < 4; wave++) {
            final int step = wave;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (cleaned) return;
                double radius = 0.65 + step * 0.35;
                for (int i = 0; i < 12; i++) {
                    double angle = (Math.PI * 2.0 * i) / 12.0;
                    Location ring = origin.clone().add(Math.cos(angle) * radius, 0.4 + step * 0.25, Math.sin(angle) * radius);
                    world.spawnParticle(Particle.DUST, ring, 1, 0, 0, 0, 0, dust);
                }
                for (double y = 0.5; y <= 4.5; y += 0.7) {
                    world.spawnParticle(Particle.DUST, origin.clone().add(0, y, 0), 1, 0.05, 0.05, 0.05, 0, dust);
                }
            }, wave * 6L);
        }
    }

    /** Called right after a player is eliminated: notifies teammates of the death spot and checks WIPEOUT. */
    public void onPlayerEliminatedSignals(PlayerSession victim, GameTeam killerTeam) {
        if (cleaned || state != State.PLAYING || victim == null) {
            return;
        }
        // Subtle "やられた！" death marker for teammates
        Location deathLoc = victim.player.getLocation().clone();
        String victimName = plugin.bedrock().displayName(victim.player);
        Component ouchMsg = Component.text("✖ やられた！ ", NamedTextColor.RED, TextDecoration.BOLD)
                .append(victim.team.colored(victimName))
                .append(Component.text(" (" + deathLoc.getBlockX() + ", " + deathLoc.getBlockY() + ", " + deathLoc.getBlockZ() + ")",
                        NamedTextColor.DARK_GRAY));
        for (PlayerSession ally : sessions.values()) {
            if (ally.team == victim.team && !ally.uuid.equals(victim.uuid) && ally.player.isOnline()) {
                ally.player.sendActionBar(ouchMsg);
            }
        }
        spawnSignalBeacon(deathLoc, victim.team, org.bukkit.Color.RED);
        checkWipeout(victim.team, killerTeam);
    }

    /** Triggers a dramatic Splatoon 3 WIPEOUT! announcement when every member of a team (2+ players) is down. */
    private void checkWipeout(GameTeam victimTeam, GameTeam killerTeam) {
        if (victimTeam == null || state != State.PLAYING) {
            return;
        }
        int totalOnTeam = 0;
        int aliveOnTeam = 0;
        for (PlayerSession ps : sessions.values()) {
            if (ps.team == victimTeam) {
                totalOnTeam++;
                if (ps.alive) {
                    aliveOnTeam++;
                }
            }
        }
        if (totalOnTeam < 2 || aliveOnTeam > 0) {
            return;
        }
        long now = System.currentTimeMillis();
        long prev = lastWipeoutAt.getOrDefault(victimTeam, 0L);
        if (now - prev < 4000L) {
            return;
        }
        lastWipeoutAt.put(victimTeam, now);

        GameTeam winnerTeam = killerTeam != null && killerTeam != victimTeam ? killerTeam : victimTeam.opposite();
        Component titleMain = Component.text("WIPEOUT!", NamedTextColor.GOLD, TextDecoration.BOLD);
        Component winnerSub = Component.text(victimTeam.displayName() + " チームを全員たおした！",
                winnerTeam.rgbTextColor(), TextDecoration.BOLD);
        Component victimSub = Component.text("味方が全員やられてしまった…！",
                NamedTextColor.RED, TextDecoration.BOLD);

        broadcast(Component.text("★ ", NamedTextColor.GOLD, TextDecoration.BOLD)
                .append(Component.text("WIPEOUT! ", NamedTextColor.YELLOW, TextDecoration.BOLD))
                .append(victimTeam.colored(victimTeam.displayName() + " チームが全滅！")));

        for (PlayerSession ps : sessions.values()) {
            if (!ps.player.isOnline()) continue;
            if (ps.team == victimTeam) {
                showTitle(ps.player, titleMain, victimSub);
                ps.player.playSound(ps.player.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.7f, 0.65f);
            } else {
                showTitle(ps.player, titleMain, winnerSub);
                ps.player.playSound(ps.player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.25f);
                ps.player.playSound(ps.player.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 0.7f, 1.3f);
            }
        }
    }

    private record MatchAward(String label, boolean gold) {}

    /** Computes Splatoon 3-style Gold/Silver match awards per team, grants bonus Geso, and prints the results table. */
    private void deliverMatchResultsAndAwards(String alphaName, String bravoName, double orange, double blue) {
        Map<UUID, List<MatchAward>> awardsByPlayer = new LinkedHashMap<>();
        for (PlayerSession ps : sessions.values()) {
            awardsByPlayer.put(ps.uuid, new ArrayList<>());
        }

        for (GameTeam team : GameTeam.values()) {
            List<PlayerSession> roster = new ArrayList<>();
            for (PlayerSession ps : sessions.values()) {
                if (ps.team == team) {
                    roster.add(ps);
                }
            }
            if (roster.isEmpty()) continue;

            assignRankedAward(roster, awardsByPlayer, "バトル", s -> s.kills, 1);
            assignRankedAward(roster, awardsByPlayer, "塗りポイント", s -> s.paintedBlocks, 1);
            assignRankedAward(roster, awardsByPlayer, "アシスト", s -> s.assists, 1);
            assignRankedAward(roster, awardsByPlayer, "スペシャルウェポン", s -> s.specialUses, 1);
            assignRankedAward(roster, awardsByPlayer, "味方のジャンプ先", s -> s.jumpTargets, 1);
            assignTopOnlyAward(roster, awardsByPlayer, "連続撃破 No.1", s -> s.maxKillStreak, 2);
            assignTopOnlyAward(roster, awardsByPlayer, "ナイス！ No.1", s -> s.niceCount, 2);
            for (PlayerSession ps : roster) {
                List<MatchAward> list = awardsByPlayer.get(ps.uuid);
                if (list.size() < 3 && ps.deaths == 0 && (ps.kills > 0 || ps.paintedBlocks >= 30)) {
                    list.add(new MatchAward("無敗サバイバー", true));
                }
            }
        }

        // Build compact scoreboard rows sorted by team then paint
        List<PlayerSession> sorted = new ArrayList<>(sessions.values());
        sorted.sort((a, b) -> {
            int tc = Integer.compare(a.team.ordinal(), b.team.ordinal());
            return tc != 0 ? tc : Integer.compare(b.paintedBlocks, a.paintedBlocks);
        });

        Component header = Component.text("━━━━━━━━ 試合リザルト ━━━━━━━━", NamedTextColor.GOLD, TextDecoration.BOLD);
        Component summary = Component.text(" " + alphaName + " " + Text.percent(orange)
                + "  vs  " + bravoName + " " + Text.percent(blue), NamedTextColor.WHITE);

        for (PlayerSession viewer : sessions.values()) {
            Player player = viewer.player;
            if (!player.isOnline()) continue;

            player.sendMessage(header);
            player.sendMessage(summary);
            for (PlayerSession row : sorted) {
                String name = plugin.bedrock().displayName(row.player);
                boolean self = row.uuid.equals(viewer.uuid);
                player.sendMessage(Component.text(self ? "▶ " : "  ", NamedTextColor.YELLOW)
                        .append(row.team.colored(name))
                        .append(Component.text("  塗り " + row.paintedBlocks + "p", NamedTextColor.WHITE))
                        .append(Component.text(" | K" + row.kills + " A" + row.assists + " D" + row.deaths
                                + " SP" + row.specialUses, NamedTextColor.GRAY)));
            }

            List<MatchAward> earned = awardsByPlayer.getOrDefault(viewer.uuid, List.of());
            if (!earned.isEmpty()) {
                long bonusGeso = 0L;
                Component awardLine = Component.text("表彰: ", NamedTextColor.YELLOW, TextDecoration.BOLD);
                for (int i = 0; i < earned.size(); i++) {
                    MatchAward aw = earned.get(i);
                    bonusGeso += aw.gold() ? 150L : 75L;
                    if (i > 0) {
                        awardLine = awardLine.append(Component.text(" / ", NamedTextColor.DARK_GRAY));
                    }
                    awardLine = awardLine.append(Component.text((aw.gold() ? "🥇" : "🥈") + aw.label(),
                            aw.gold() ? NamedTextColor.GOLD : NamedTextColor.GRAY, TextDecoration.BOLD));
                }
                if (plugin.economy() != null && bonusGeso > 0) {
                    EconomyManager.Wallet wallet = plugin.economy().wallet(player);
                    plugin.economy().addCoins(wallet, bonusGeso);
                    awardLine = awardLine.append(Component.text("  (+" + bonusGeso + " ゲソ)", NamedTextColor.GREEN));
                }
                player.sendMessage(awardLine);
            }
            player.sendMessage(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.GOLD));
        }

        // Record Splatoon 3-style 2-page Result GUI snapshot & auto-open after 2.5s
        if (plugin.resultGui() != null) {
            GameTeam guiWinner;
            if (rule.isAnarchyObjective()) {
                GameTeam ko = ruleEngine.knockoutWinner();
                if (ko != null) guiWinner = ko;
                else {
                    int oc = ruleEngine.count(GameTeam.ORANGE);
                    int bc = ruleEngine.count(GameTeam.BLUE);
                    guiWinner = oc == bc ? null : (oc < bc ? GameTeam.ORANGE : GameTeam.BLUE);
                }
            } else if (rule == RuleType.TRICOLOR) {
                double green = arena.percent(GameTeam.GREEN);
                guiWinner = (blue >= orange && blue >= green) ? GameTeam.BLUE : GameTeam.ORANGE;
            } else {
                guiWinner = Math.abs(orange - blue) < 0.05 ? null : (orange > blue ? GameTeam.ORANGE : GameTeam.BLUE);
            }
            List<MatchResultGui.PlayerRow> guiRows = new ArrayList<>();
            for (PlayerSession ps : sorted) {
                List<MatchAward> rawAwards = awardsByPlayer.getOrDefault(ps.uuid, List.of());
                List<MatchResultGui.AwardEntry> guiAwards = new ArrayList<>();
                long bonus = 0L;
                for (MatchAward aw : rawAwards) {
                    guiAwards.add(new MatchResultGui.AwardEntry(aw.label(), aw.gold()));
                    bonus += aw.gold() ? 150L : 75L;
                }
                List<GearAbility> subs = plugin.economy() != null
                        ? plugin.economy().equippedSubAbilities(ps.player) : List.of();
                guiRows.add(new MatchResultGui.PlayerRow(
                        ps.uuid,
                        plugin.bedrock().displayName(ps.player),
                        ps.team,
                        ps.weapon,
                        ps.paintedBlocks,
                        ps.kills,
                        ps.assists,
                        ps.deaths,
                        ps.specialUses,
                        guiAwards,
                        bonus,
                        ps.loadout.gear(GearSlot.HEAD),
                        ps.loadout.gear(GearSlot.CLOTHING),
                        ps.loadout.gear(GearSlot.SHOES),
                        subs
                ));
            }
            String stName = arena.stage() != null ? arena.stage().name() : "組み込みアリーナ";
            MatchResultGui.MatchSnapshot snap = new MatchResultGui.MatchSnapshot(
                    MatchResultGui.nowTimestamp(),
                    stName,
                    matchMode.displayName(),
                    rule,
                    alphaName,
                    bravoName,
                    orange,
                    blue,
                    guiWinner,
                    guiRows
            );
            plugin.resultGui().recordMatch(snap, true);
        }
    }

    private static void assignRankedAward(List<PlayerSession> roster, Map<UUID, List<MatchAward>> awards,
                                          String baseName, java.util.function.ToIntFunction<PlayerSession> metric,
                                          int minValue) {
        int best = minValue - 1;
        int second = minValue - 1;
        for (PlayerSession ps : roster) {
            int v = metric.applyAsInt(ps);
            if (v > best) {
                second = best;
                best = v;
            } else if (v > second && v < best) {
                second = v;
            }
        }
        if (best < minValue) return;
        for (PlayerSession ps : roster) {
            List<MatchAward> list = awards.get(ps.uuid);
            if (list.size() >= 3) continue;
            int v = metric.applyAsInt(ps);
            if (v == best) {
                list.add(new MatchAward(baseName + " No.1", true));
            } else if (second >= minValue && v == second) {
                list.add(new MatchAward(baseName + " No.2", false));
            }
        }
    }

    private static void assignTopOnlyAward(List<PlayerSession> roster, Map<UUID, List<MatchAward>> awards,
                                           String label, java.util.function.ToIntFunction<PlayerSession> metric,
                                           int minValue) {
        int best = minValue - 1;
        for (PlayerSession ps : roster) {
            best = Math.max(best, metric.applyAsInt(ps));
        }
        if (best < minValue) return;
        for (PlayerSession ps : roster) {
            List<MatchAward> list = awards.get(ps.uuid);
            if (list.size() < 3 && metric.applyAsInt(ps) == best) {
                list.add(new MatchAward(label, true));
            }
        }
    }

    public void broadcast(Component component) {
        for (PlayerSession session : sessions.values()) {
            if (session.player.isOnline()) {
                session.player.sendMessage(component);
            }
        }
    }

    public void removePlayer(Player player, boolean quitting) {
        PlayerSession session = sessions.remove(player.getUniqueId());
        if (session == null) {
            return;
        }
        exitMatchSquid(session);
        pendingRespawns.remove(player.getUniqueId());
        specials.onPlayerQuit(player.getUniqueId());
        cancelSpawnLanding(session);
        cancelSuperJump(session);
        beakons.removeIf(b -> b.ownerUuid().equals(player.getUniqueId()));
        BossBar pBar = playerBossBars.remove(player.getUniqueId());
        playerSidebars.remove(player.getUniqueId());
        if (pBar != null) {
            player.hideBossBar(pBar);
        }
        if (bossBar != null) {
            player.hideBossBar(bossBar);
        }
        if (quitting) {
            session.restore(false, null);
        } else {
            plugin.resourcePacks().removeMatchInkPack(player);
            session.restore(true, exitLocation(session));
            plugin.giveHubItemsOnJoin(player);
        }
        broadcast(Text.info(plugin.bedrock().displayName(player) + " が試合から退出しました"));
        if (sessions.isEmpty()) {
            state = State.ENDING;
            endingTicks = 0;
        }
    }

    public void cleanup() {
        if (cleaned) {
            return;
        }
        cleaned = true;
        specials.cleanup();
        ruleEngine.cleanup();
        for (MatchSquidState st : matchSquids.values()) {
            if (st.stand != null && !st.stand.isDead()) {
                st.stand.remove();
            }
        }
        matchSquids.clear();
        // Ensure no player remains hidden from enemies after match cleanup
        for (PlayerSession a : sessions.values()) {
            if (!a.player.isOnline()) continue;
            for (PlayerSession b : sessions.values()) {
                if (a != b && b.player.isOnline()) {
                    a.player.showEntity(plugin, b.player);
                }
            }
        }
        activeSpawnLandings.clear();
        pendingRespawns.clear();
        activeJumps.clear();
        beakons.clear();
        for (PlayerSession session : sessions.values()) {
            BossBar pBar = playerBossBars.get(session.uuid);
            if (pBar != null) {
                session.player.hideBossBar(pBar);
            }
            if (bossBar != null) {
                session.player.hideBossBar(bossBar);
            }
        }
        playerBossBars.clear();
        playerSidebars.clear();
        arena.restorePaintedBlocks();
        removeBombs();

        for (PlayerSession session : sessions.values()) {
            Player player = session.player;
            if (!player.isOnline()) {
                continue;
            }
            plugin.resourcePacks().removeMatchInkPack(player);
            session.restore(true, exitLocation(session));
            plugin.giveHubItemsOnJoin(player);
            player.setFallDistance(0);
            player.sendMessage(Text.info("ハブに戻りました。また /splatoon join で参加できます！"));
        }
        sessions.clear();
    }

    /** Lobby if configured, otherwise the location the player came from. */
    private Location exitLocation(PlayerSession session) {
        Location lobby = settings.lobby();
        if (lobby != null) {
            return lobby;
        }
        Location saved = session.savedLocation();
        if (arena.world() == null || !saved.getWorld().equals(arena.world())) {
            return saved;
        }
        return plugin.fallbackHub();
    }

    private void removeBombs() {
        World world = arena.world();
        if (world == null) {
            return;
        }
        for (Snowball snowball : world.getEntitiesByClass(Snowball.class)) {
            if (snowball.getPersistentDataContainer().has(plugin.bombKey(), PersistentDataType.STRING)) {
                snowball.remove();
            }
        }
    }

    public void forceStop() {
        if (cleaned) {
            return;
        }
        if (state != State.ENDING) {
            finish();
        }
        endingTicks = 0;
    }

    public State state() {
        return state;
    }

    public int remainingSeconds() {
        if (state == State.COUNTDOWN) {
            return Math.max(0, countdownTicks / 20);
        }
        return Math.max(0, (durationTicks - elapsedTicks + 19) / 20);
    }

    public boolean isFinished() {
        return cleaned || (state == State.ENDING && endingTicks <= 0);
    }

    public boolean isCleaned() {
        return cleaned;
    }

    public PlayerSession session(UUID uuid) {
        return sessions.get(uuid);
    }

    public PlayerSession session(Player player) {
        return sessions.get(player.getUniqueId());
    }

    public boolean contains(UUID uuid) {
        return sessions.containsKey(uuid);
    }

    public boolean isFrozen(UUID uuid) {
        return (state == State.COUNTDOWN && sessions.containsKey(uuid))
                || activeSpawnLandings.containsKey(uuid);
    }

    public boolean isJoinable() {
        return false;
    }

    public Map<UUID, PlayerSession> sessions() {
        return sessions;
    }

    public List<Player> onlinePlayers() {
        List<Player> players = new ArrayList<>();
        for (PlayerSession session : sessions.values()) {
            if (session.player.isOnline()) {
                players.add(session.player);
            }
        }
        return players;
    }

    private void showTitle(Player player, Component main, Component sub) {
        player.showTitle(Title.title(main, sub,
                Title.Times.times(Duration.ZERO, Duration.ofMillis(1100), Duration.ofMillis(300))));
    }
}
