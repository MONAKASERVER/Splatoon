package jp.splatoon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Full rule engine for all 5 additional Splatoon 3 modes:
 * Splat Zones, Tower Control, Rainmaker, Clam Blitz, and Tricolor Turf War.
 * Automatically derives stage objective geometry from team spawns & center so every
 * existing stage works immediately out-of-the-box on both Java & Bedrock.
 */
public final class RuleEngine {

    private final SplatoonPlugin plugin;
    private final Match match;
    private final Arena arena;
    private final RuleType rule;

    // Shared Anarchy objective state (Alpha = ORANGE, Bravo = BLUE)
    private int alphaCount = 100;
    private int bravoCount = 100;
    private int alphaPenalty = 0;
    private int bravoPenalty = 0;
    private boolean overtime = false;
    private int overtimeTicks = 0;
    private boolean knockout = false;
    private GameTeam knockoutWinner = null;

    // Key stage anchor locations
    private Location centerLoc;
    private Location alphaGoalLoc; // Where Bravo tries to score (near Alpha spawn)
    private Location bravoGoalLoc; // Where Alpha tries to score (near Bravo spawn)

    // 1. Splat Zones state
    private Location zone1Loc;
    private Location zone2Loc; // Optional 2nd zone for 2-zone stages
    private double zoneRadius = 6.5;
    private GameTeam zoneOwner = null;
    private int zoneTickAccum = 0;
    private int zoneStreakAlpha = 0;
    private int zoneStreakBravo = 0;
    private int zoneNeutralOvertimeTicks = 0;

    // 2. Tower Control state
    private double towerProgress = 0.0; // -1.0 (Alpha goal) .. 0.0 (Center) .. +1.0 (Bravo goal)
    private Location towerLoc;
    private ArmorStand towerStand;
    private int towerIdleTicks = 0;
    private GameTeam towerRiderTeam = null;
    private boolean towerContested = false;
    private final boolean[] alphaCpCleared = {false, false};
    private final boolean[] bravoCpCleared = {false, false};
    private final double[] cpProgressMarks = {0.35, 0.70};
    private int activeCpIdx = -1; // 0 or 1 when stopped at checkpoint
    private double cpRemainingTicks = 0.0;

    // 3. Rainmaker state
    private Location rmLoc;
    private ArmorStand rmStand;
    private boolean rmBarrierActive = true;
    private double rmBarrierBalance = 0.0; // -40 (Bravo pop) .. +40 (Alpha pop)
    private UUID rmCarrier = null;
    private int rmCarryTicksLeft = 0;
    private int rmDroppedTicks = 0;
    private double rmLastProgress = 0.0;
    private boolean alphaRmCpCleared = false;
    private boolean bravoRmCpCleared = false;
    private Location alphaRmCpLoc;
    private Location bravoRmCpLoc;
    private long rmLastShotAt = 0L;
    private final List<RmShot> rmShots = new ArrayList<>();

    // 4. Clam Blitz state
    private final Map<UUID, Integer> regularClams = new HashMap<>();
    private final Map<UUID, Integer> powerClams = new HashMap<>();
    private final Map<UUID, List<TrailingClam>> trailingClams = new HashMap<>();
    private final Map<UUID, Location> lastSafeGround = new HashMap<>();
    private final List<GroundClam> groundClams = new ArrayList<>();
    private final List<ThrownClam> thrownClams = new ArrayList<>();
    private final List<ScatteringClam> scatteringClams = new ArrayList<>();
    private GameTeam overtimeInitialLeader = null;
    private ArmorStand alphaBasketStand;
    private ArmorStand bravoBasketStand;
    private GameTeam chanceScoringTeam = null; // Team currently attacking open enemy basket
    private int chanceTicksLeft = 0;
    private int chancePointsScored = 0;
    private int clamSpawnTicker = 0;

    // 5. Tricolor Turf War state
    private int signalsCaptured = 0;
    private boolean signalActive = false;
    private ArmorStand signalStand;
    private UUID signalClaimer = null;
    private int signalChargeTicks = 0;
    private final List<UltraSprinkler> matoiSprinklers = new ArrayList<>();
    private int totalPlayingTicks = 0;

    public RuleEngine(SplatoonPlugin plugin, Match match, Arena arena, RuleType rule) {
        this.plugin = plugin;
        this.match = match;
        this.arena = arena;
        this.rule = rule == null ? RuleType.TURF_WAR : rule;
    }

    public RuleType rule() {
        return rule;
    }

    public boolean isOvertime() {
        return overtime;
    }

    /** Remaining overtime seconds to display on the HUD timer instead of stuck 0:00. */
    public int overtimeRemainingSeconds() {
        if (!overtime) return 0;
        int maxOtTicks = switch (rule) {
            case CLAM_BLITZ -> (alphaCount == 100 && bravoCount == 100)
                    ? 3600
                    : (chanceScoringTeam != null ? Math.max(chanceTicksLeft, 400 - overtimeTicks) : 400);
            default -> 6000;
        };
        int remTicks = (rule == RuleType.CLAM_BLITZ && chanceScoringTeam != null)
                ? chanceTicksLeft
                : Math.max(0, maxOtTicks - overtimeTicks);
        return Math.max(1, (remTicks + 19) / 20);
    }

    public boolean isKnockout() {
        return knockout;
    }

    public GameTeam knockoutWinner() {
        return knockoutWinner;
    }

    public int count(GameTeam team) {
        return team == GameTeam.ORANGE ? alphaCount : bravoCount;
    }

    public int penalty(GameTeam team) {
        return team == GameTeam.ORANGE ? alphaPenalty : bravoPenalty;
    }

    public boolean isRainmakerCarrier(UUID uuid) {
        return rule == RuleType.RAINMAKER && rmCarrier != null && rmCarrier.equals(uuid);
    }

    public int regularClamsOf(UUID uuid) {
        return regularClams.getOrDefault(uuid, 0);
    }

    public int powerClamsOf(UUID uuid) {
        return powerClams.getOrDefault(uuid, 0);
    }

    /** Initializes rule geometry & visual entities when Match enters State.PLAYING. */
    public void beginPlaying() {
        Location aSpawn = arena.spawn(GameTeam.ORANGE);
        Location bSpawn = arena.spawn(GameTeam.BLUE);
        centerLoc = arena.centerLocation();
        if (centerLoc == null && aSpawn != null && bSpawn != null) {
            centerLoc = aSpawn.clone().add(bSpawn).multiply(0.5);
        }
        if (centerLoc == null) return;

        Stage st = arena.stage();
        // Place goals ~72% of the way from center toward each team's spawn (overridable via /spl setup)
        if (aSpawn != null) {
            alphaGoalLoc = lerpSafe(centerLoc, aSpawn, 0.72);
            alphaRmCpLoc = lerpSafe(centerLoc, bSpawn != null ? bSpawn : centerLoc, 0.42);
        } else {
            alphaGoalLoc = centerLoc.clone().add(-14, 0, 0);
            alphaRmCpLoc = centerLoc.clone().add(7, 0, 0);
        }
        if (bSpawn != null) {
            bravoGoalLoc = lerpSafe(centerLoc, bSpawn, 0.72);
            bravoRmCpLoc = lerpSafe(centerLoc, aSpawn != null ? aSpawn : centerLoc, 0.42);
        } else {
            bravoGoalLoc = centerLoc.clone().add(14, 0, 0);
            bravoRmCpLoc = centerLoc.clone().add(-7, 0, 0);
        }

        switch (rule) {
            case SPLAT_ZONES -> {
                zoneRadius = (st != null && st.ruleZoneRadius() != null)
                        ? st.ruleZoneRadius()
                        : Math.max(4.5, Math.min(7.5, arena.radius() * 0.24));
                Location z1 = st != null ? st.rulePoint("zone") : null;
                zone1Loc = z1 != null ? z1 : centerLoc.clone();
                zone2Loc = st != null ? st.rulePoint("zone2") : null;
            }
            case TOWER_CONTROL -> {
                if (st != null) {
                    Location tc = st.rulePoint("tower_center");
                    if (tc != null) centerLoc = tc;
                    Location ta = st.rulePoint("tower_alpha");
                    if (ta != null) alphaGoalLoc = ta;
                    Location tb = st.rulePoint("tower_bravo");
                    if (tb != null) bravoGoalLoc = tb;
                }
                towerProgress = 0.0;
                towerLoc = centerLoc.clone().add(0, 1.3, 0);
                towerStand = spawnMarker(towerLoc, new ItemStack(Material.BEACON));
            }
            case RAINMAKER -> {
                if (st != null) {
                    Location hc = st.rulePoint("hoko_center");
                    if (hc != null) centerLoc = hc;
                    Location ha = st.rulePoint("hoko_alpha_goal");
                    if (ha != null) alphaGoalLoc = ha;
                    Location hb = st.rulePoint("hoko_bravo_goal");
                    if (hb != null) bravoGoalLoc = hb;
                    Location hca = st.rulePoint("hoko_alpha_cp");
                    if (hca != null) alphaRmCpLoc = hca;
                    Location hcb = st.rulePoint("hoko_bravo_cp");
                    if (hcb != null) bravoRmCpLoc = hcb;
                }
                resetRainmakerToCenter();
            }
            case CLAM_BLITZ -> {
                if (st != null) {
                    Location ca = st.rulePoint("clam_alpha");
                    if (ca != null) alphaGoalLoc = ca;
                    Location cb = st.rulePoint("clam_bravo");
                    if (cb != null) bravoGoalLoc = cb;
                }
                alphaBasketStand = spawnMarker(alphaGoalLoc.clone().add(0, 2.2, 0), new ItemStack(Material.GLASS));
                bravoBasketStand = spawnMarker(bravoGoalLoc.clone().add(0, 2.2, 0), new ItemStack(Material.GLASS));
                for (int i = 0; i < 16; i++) {
                    spawnRandomClam();
                }
            }
            case TRICOLOR -> {
                if (st != null) {
                    Location sig = st.rulePoint("signal");
                    if (sig != null) centerLoc = sig;
                }
                // Super Signal appears 30s into the match (at 2:30 remaining)
            }
            default -> {
            }
        }
    }

    /** Called every tick during Match.State.PLAYING. Returns true if the match should finish NOW. */
    public boolean tick(int elapsedTicks, int durationTicks) {
        totalPlayingTicks++;
        if (centerLoc == null || knockout) {
            return knockout;
        }
        switch (rule) {
            case SPLAT_ZONES -> tickSplatZones();
            case TOWER_CONTROL -> tickTowerControl();
            case RAINMAKER -> tickRainmaker();
            case CLAM_BLITZ -> tickClamBlitz();
            case TRICOLOR -> tickTricolor();
            default -> {
            }
        }
        if (knockout) {
            return true;
        }
        if (elapsedTicks >= durationTicks) {
            if (!rule.isAnarchyObjective()) {
                return true;
            }
            if (!overtime) {
                if (shouldEnterOvertime()) {
                    overtime = true;
                    overtimeTicks = 0;
                    overtimeInitialLeader = alphaCount < bravoCount ? GameTeam.ORANGE
                            : (bravoCount < alphaCount ? GameTeam.BLUE : null);
                    broadcastRuleTitle("延長戦！", "逆転のチャンス！", NamedTextColor.RED);
                    return false;
                }
                return true;
            } else {
                overtimeTicks++;
                if (shouldEndOvertime()) {
                    return true;
                }
                return false;
            }
        }
        return false;
    }

    /** Handles player click when carrying the Rainmaker (fires charged Rainmaker tornado shot) or shooting RM barrier. */
    public boolean handleClick(PlayerSession session) {
        if (rule == RuleType.RAINMAKER) {
            if (isRainmakerCarrier(session.uuid)) {
                fireRainmakerShot(session);
                return true;
            }
            if (rmBarrierActive && rmLoc != null
                    && session.player.getLocation().distanceSquared(rmLoc) <= 144.0) {
                damageRainmakerBarrier(session, 5.5);
            }
        }
        return false;
    }

    /** Called when a player presses Q (Drop) — throws a Clam in Clam Blitz if holding clams! */
    public boolean handleClamThrow(PlayerSession session) {
        if (rule != RuleType.CLAM_BLITZ) return false;
        int pClams = powerClams.getOrDefault(session.uuid, 0);
        int rClams = regularClams.getOrDefault(session.uuid, 0);
        if (pClams <= 0 && rClams <= 0) return false;

        boolean isPower = pClams > 0;
        if (isPower) {
            powerClams.put(session.uuid, pClams - 1);
        } else {
            regularClams.put(session.uuid, rClams - 1);
        }
        Player p = session.player;
        Location eye = p.getEyeLocation();
        Vector vel = eye.getDirection().clone().normalize().multiply(1.35).add(new Vector(0, 0.22, 0));
        ArmorStand st = spawnMarker(eye, clamItem(isPower));
        thrownClams.add(new ThrownClam(session, isPower, eye.clone().add(eye.getDirection().clone().multiply(0.8)), vel, st));
        p.getWorld().playSound(eye, Sound.ENTITY_SNOWBALL_THROW, 0.9f, isPower ? 0.8f : 1.3f);
        return true;
    }

    /** Called when a player dies during a match. */
    public void onPlayerDeath(PlayerSession victim) {
        if (victim == null) return;
        if (rule == RuleType.RAINMAKER && isRainmakerCarrier(victim.uuid)) {
            dropRainmakerAt(victim.player.getLocation());
        }
        if (rule == RuleType.CLAM_BLITZ) {
            clearTrailingClams(victim.uuid);
            int p = powerClams.getOrDefault(victim.uuid, 0);
            int r = regularClams.getOrDefault(victim.uuid, 0);
            powerClams.remove(victim.uuid);
            regularClams.remove(victim.uuid);
            Location deathLoc = victim.player.getLocation().clone();
            Location baseLoc = isHazardOrWater(deathLoc)
                    ? lastSafeGround.getOrDefault(victim.uuid, centerLoc)
                    : deathLoc;
            if (baseLoc == null || isHazardOrWater(baseLoc)) {
                baseLoc = centerLoc != null ? centerLoc.clone() : deathLoc;
            }
            Location loc = baseLoc.clone().add(0, 0.7, 0);
            ThreadLocalRandom rnd = ThreadLocalRandom.current();
            // Scatter ALL carried clams outward in parabolic arcs around safe dry ground!
            for (int i = 0; i < r; i++) {
                double ang = (i * Math.PI * 2.0 / Math.max(1, r)) + rnd.nextDouble(-0.35, 0.35);
                double spd = rnd.nextDouble(0.14, 0.28);
                Vector vel = new Vector(Math.cos(ang) * spd, rnd.nextDouble(0.24, 0.36), Math.sin(ang) * spd);
                ArmorStand st = spawnMarker(loc.clone().add(0, CLAM_STAND_Y_OFFSET, 0), clamItem(false));
                scatteringClams.add(new ScatteringClam(loc.clone(), vel, false, null, st));
            }
            for (int i = 0; i < p; i++) {
                double ang = rnd.nextDouble() * Math.PI * 2.0;
                Vector vel = new Vector(Math.cos(ang) * 0.18, 0.34, Math.sin(ang) * 0.18);
                ArmorStand st = spawnMarker(loc.clone().add(0, CLAM_STAND_Y_OFFSET, 0), clamItem(true));
                scatteringClams.add(new ScatteringClam(loc.clone(), vel, true, victim.team, st));
            }
        }
        if (rule == RuleType.TRICOLOR && victim.uuid.equals(signalClaimer)) {
            signalClaimer = null;
            signalChargeTicks = 0;
        }
    }

    /** Optional ActionBar status suffix for Rainmaker carrier (Clam Blitz info lives on the Scoreboard so Ink HUD stays visible!). */
    public Component actionBarOverride(PlayerSession session) {
        if (rule == RuleType.RAINMAKER && isRainmakerCarrier(session.uuid)) {
            int sec = Math.max(0, (rmCarryTicksLeft + 19) / 20);
            return Component.text("ガチホコ所持中！ 残り " + sec + "秒 | クリックでホコショット | 敵ゴールへ運べ！",
                    NamedTextColor.GOLD, TextDecoration.BOLD);
        }
        return null;
    }

    /** Per-player sidebar lines (adds personal & team Clam Blitz info without hiding the Ink ActionBar). */
    public List<Component> sidebarLinesFor(PlayerSession viewer, int remainingSeconds) {
        List<Component> lines = sidebarLines(remainingSeconds);
        if (rule == RuleType.CLAM_BLITZ && viewer != null) {
            int myPower = powerClamsOf(viewer.uuid);
            int myReg = regularClamsOf(viewer.uuid);
            if (myPower > 0) {
                lines.add(Component.text("★ ガチアサリ所持！(20点)"
                        + (myReg > 0 ? " +" + myReg : ""), NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD));
            } else {
                lines.add(Component.text("あなた: アサリ " + myReg + "/8個",
                        myReg > 0 ? NamedTextColor.YELLOW : NamedTextColor.GRAY,
                        myReg > 0 ? TextDecoration.BOLD : TextDecoration.ITALIC));
            }
            int oReg = 0, oPow = 0, bReg = 0, bPow = 0;
            for (PlayerSession ps : match.allSessions()) {
                if (ps.team == GameTeam.ORANGE) {
                    oReg += regularClamsOf(ps.uuid);
                    oPow += powerClamsOf(ps.uuid);
                } else if (ps.team == GameTeam.BLUE) {
                    bReg += regularClamsOf(ps.uuid);
                    bPow += powerClamsOf(ps.uuid);
                }
            }
            lines.add(Component.text("所持計: ", NamedTextColor.GRAY)
                    .append(Component.text(oReg + (oPow > 0 ? "(★" + oPow + ")" : ""), GameTeam.ORANGE.rgbTextColor()))
                    .append(Component.text(" / ", NamedTextColor.DARK_GRAY))
                    .append(Component.text(bReg + (bPow > 0 ? "(★" + bPow + ")" : ""), GameTeam.BLUE.rgbTextColor())));
        }
        return lines;
    }

    /** Sidebar lines customized per rule (replaces turf % lines when playing Anarchy / Tricolor). */
    public List<Component> sidebarLines(int remainingSeconds) {
        List<Component> lines = new ArrayList<>();
        String timeStr = overtime
                ? ("延長戦 " + Text.time(overtimeRemainingSeconds()))
                : Text.time(remainingSeconds);
        lines.add(Component.text("ルール: " + rule.displayName(), rule.color(), TextDecoration.BOLD));
        lines.add(Component.text("残り時間  " + timeStr, overtime ? NamedTextColor.RED : NamedTextColor.WHITE));

        if (rule.isAnarchyObjective()) {
            String aPen = alphaPenalty > 0 ? " (+" + alphaPenalty + ")" : "";
            String bPen = bravoPenalty > 0 ? " (+" + bravoPenalty + ")" : "";
            lines.add(Component.text(GameTeam.ORANGE.displayName() + "  " + alphaCount + aPen,
                    GameTeam.ORANGE.rgbTextColor(), TextDecoration.BOLD));
            lines.add(Component.text(GameTeam.BLUE.displayName() + "  " + bravoCount + bPen,
                    GameTeam.BLUE.rgbTextColor(), TextDecoration.BOLD));
            lines.add(Component.text(objectiveStatusLine(), NamedTextColor.GRAY));
        } else if (rule == RuleType.TRICOLOR) {
            lines.add(Component.text("攻撃A " + Text.percent(arena.percent(GameTeam.ORANGE)),
                    GameTeam.ORANGE.rgbTextColor()));
            lines.add(Component.text("守備  " + Text.percent(arena.percent(GameTeam.BLUE)),
                    GameTeam.BLUE.rgbTextColor()));
            lines.add(Component.text("攻撃B " + Text.percent(arena.percent(GameTeam.GREEN)),
                    GameTeam.GREEN.rgbTextColor()));
            lines.add(Component.text("シグナル確保: " + signalsCaptured + "/2", NamedTextColor.YELLOW));
        }
        return lines;
    }

    private String objectiveStatusLine() {
        return switch (rule) {
            case SPLAT_ZONES -> zoneOwner == null ? "エリア: 中立" : "確保中: " + zoneOwner.displayName();
            case TOWER_CONTROL -> towerContested ? "ヤグラ: 攻防中！"
                    : (activeCpIdx >= 0 ? "カンモン残り " + (int) Math.ceil(cpRemainingTicks / 20.0) + "s"
                    : (towerRiderTeam == null ? "ヤグラ: 無人" : "進行中: " + towerRiderTeam.displayName()));
            case RAINMAKER -> rmBarrierActive ? "ホコバリア展開中！"
                    : (rmCarrier != null ? "ホコ運搬中！" : "ホコ落下中！");
            case CLAM_BLITZ -> chanceScoringTeam != null
                    ? "チャンスタイム! " + (int) Math.ceil(chanceTicksLeft / 20.0) + "s"
                    : "ゴールバリア展開中";
            default -> "";
        };
    }

    /**
     * Resolves winning team(s) at match end.
     * For Tricolor: if EITHER Attacking team (ORANGE or GREEN) is #1 in turf %, BOTH Attackers win!
     */
    public boolean isWinner(GameTeam team) {
        if (knockout && knockoutWinner != null) {
            return team == knockoutWinner;
        }
        if (rule.isAnarchyObjective()) {
            if (alphaCount != bravoCount) {
                return team == (alphaCount < bravoCount ? GameTeam.ORANGE : GameTeam.BLUE);
            }
            return arena.percent(team) >= arena.percent(team.opposite());
        }
        if (rule == RuleType.TRICOLOR) {
            double a = arena.percent(GameTeam.ORANGE);
            double def = arena.percent(GameTeam.BLUE);
            double b = arena.percent(GameTeam.GREEN);
            boolean defendersWin = def >= a && def >= b;
            return defendersWin ? (team == GameTeam.BLUE) : (team == GameTeam.ORANGE || team == GameTeam.GREEN);
        }
        return arena.percent(team) >= arena.percent(team.opposite());
    }

    public String resultHeadline() {
        if (knockout && knockoutWinner != null) {
            return knockoutWinner.displayName() + " ノックアウト勝利！";
        }
        if (rule.isAnarchyObjective()) {
            if (alphaCount < bravoCount) return GameTeam.ORANGE.displayName() + " の勝利！ (" + alphaCount + " - " + bravoCount + ")";
            if (bravoCount < alphaCount) return GameTeam.BLUE.displayName() + " の勝利！ (" + bravoCount + " - " + alphaCount + ")";
            return "引き分け！ (" + alphaCount + " - " + bravoCount + ")";
        }
        if (rule == RuleType.TRICOLOR) {
            double a = arena.percent(GameTeam.ORANGE);
            double def = arena.percent(GameTeam.BLUE);
            double b = arena.percent(GameTeam.GREEN);
            if (def >= a && def >= b) {
                return "守備チーム勝利！ (" + Text.percent(def) + ")";
            }
            return "攻撃チーム勝利！ (A:" + Text.percent(a) + " / B:" + Text.percent(b) + ")";
        }
        return "";
    }

    public void cleanup() {
        removeStand(towerStand);
        removeStand(rmStand);
        removeStand(alphaBasketStand);
        removeStand(bravoBasketStand);
        removeStand(signalStand);
        for (GroundClam c : groundClams) removeStand(c.stand);
        groundClams.clear();
        for (ThrownClam c : thrownClams) removeStand(c.stand);
        thrownClams.clear();
        for (ScatteringClam c : scatteringClams) removeStand(c.stand);
        scatteringClams.clear();
        for (List<TrailingClam> list : trailingClams.values()) {
            for (TrailingClam tc : list) removeStand(tc.stand);
        }
        trailingClams.clear();
        for (UltraSprinkler m : matoiSprinklers) removeStand(m.stand);
        matoiSprinklers.clear();
        rmShots.clear();
        regularClams.clear();
        powerClams.clear();
        lastSafeGround.clear();
    }

    // ==================================================================
    // 1. ガチエリア (Splat Zones)
    // ==================================================================

    private void tickSplatZones() {
        Location z1 = zone1Loc != null ? zone1Loc : centerLoc;
        World w = z1.getWorld();
        if (w == null) return;
        // Draw glowing zone perimeter ring(s)
        if (totalPlayingTicks % 4 == 0) {
            Color col = zoneOwner == null ? Color.WHITE : zoneOwner.inkColor();
            drawZoneRing(w, z1, col);
            if (zone2Loc != null) {
                drawZoneRing(w, zone2Loc, col);
            }
        }
        // Evaluate zone ink coverage every 5 ticks (supports both 1-zone and 2-zone stages!)
        if (totalPlayingTicks % 5 == 0) {
            GameTeam o1 = evaluateSingleZone(w, z1, zoneOwner);
            GameTeam next = o1;
            if (zone2Loc != null) {
                GameTeam o2 = evaluateSingleZone(w, zone2Loc, zoneOwner);
                next = (o1 != null && o1 == o2) ? o1 : null;
            }
            if (next != zoneOwner) {
                GameTeam prev = zoneOwner;
                zoneOwner = next;
                onZoneOwnerChanged(prev, zoneOwner);
            }
        }
        // Advance count (1 count per 12 ticks = 60s for 100 counts)
        if (zoneOwner != null) {
            zoneNeutralOvertimeTicks = 0;
            zoneTickAccum++;
            if (zoneTickAccum >= 12) {
                zoneTickAccum = 0;
                if (zoneOwner == GameTeam.ORANGE) {
                    if (alphaPenalty > 0) {
                        alphaPenalty--;
                    } else {
                        alphaCount--;
                        zoneStreakAlpha++;
                        if (alphaCount <= 0) {
                            triggerKnockout(GameTeam.ORANGE);
                        }
                    }
                } else {
                    if (bravoPenalty > 0) {
                        bravoPenalty--;
                    } else {
                        bravoCount--;
                        zoneStreakBravo++;
                        if (bravoCount <= 0) {
                            triggerKnockout(GameTeam.BLUE);
                        }
                    }
                }
            }
        } else if (overtime) {
            zoneNeutralOvertimeTicks++;
        }
    }

    private void onZoneOwnerChanged(GameTeam prev, GameTeam next) {
        if (next == null) {
            match.broadcast(Text.info("ガチエリアが中立に戻った！"));
            return;
        }
        // Apply 75% penalty to the team that just lost control
        if (next == GameTeam.ORANGE && zoneStreakBravo > 0) {
            int pen = (int) Math.ceil(zoneStreakBravo * 0.75);
            bravoPenalty = Math.min(99, bravoPenalty + pen);
            zoneStreakBravo = 0;
        } else if (next == GameTeam.BLUE && zoneStreakAlpha > 0) {
            int pen = (int) Math.ceil(zoneStreakAlpha * 0.75);
            alphaPenalty = Math.min(99, alphaPenalty + pen);
            zoneStreakAlpha = 0;
        }
        // Snap-paint whole zone(s) in capturer's color!
        arena.paint(zone1Loc != null ? zone1Loc : centerLoc, next, zoneRadius);
        if (zone2Loc != null) {
            arena.paint(zone2Loc, next, zoneRadius);
        }
        broadcastRuleTitle("ガチエリア確保！", next.displayName() + " がエリアを確保！", next.textColor());
    }

    private void drawZoneRing(World w, Location center, Color col) {
        Particle.DustOptions dust = new Particle.DustOptions(col, 1.5f);
        int pts = 24;
        for (int i = 0; i < pts; i++) {
            double a = i * (Math.PI * 2.0 / pts);
            w.spawnParticle(Particle.DUST,
                    center.clone().add(Math.cos(a) * zoneRadius, 0.25, Math.sin(a) * zoneRadius),
                    1, 0, 0, 0, 0, dust);
        }
    }

    private GameTeam evaluateSingleZone(World w, Location center, GameTeam curOwner) {
        int total = 0, aCnt = 0, bCnt = 0;
        int r = (int) Math.ceil(zoneRadius);
        int cx = center.getBlockX();
        int cy = center.getBlockY();
        int cz = center.getBlockZ();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > zoneRadius * zoneRadius) continue;
                for (int dy = -2; dy <= 2; dy++) {
                    Block b = w.getBlockAt(cx + dx, cy + dy, cz + dz);
                    if (!b.getType().isSolid() || b.getRelative(0, 1, 0).getType().isSolid()) continue;
                    total++;
                    GameTeam t = arena.inkAt(b);
                    if (t == GameTeam.ORANGE) aCnt++;
                    else if (t == GameTeam.BLUE) bCnt++;
                    break;
                }
            }
        }
        if (total <= 0) return curOwner;
        double aFrac = (double) aCnt / total;
        double bFrac = (double) bCnt / total;
        if (aFrac >= 0.72) return GameTeam.ORANGE;
        if (bFrac >= 0.72) return GameTeam.BLUE;
        if (curOwner == GameTeam.ORANGE && aFrac < 0.50) return null;
        if (curOwner == GameTeam.BLUE && bFrac < 0.50) return null;
        return curOwner;
    }

    // ==================================================================
    // 2. ガチヤグラ (Tower Control)
    // ==================================================================

    private void tickTowerControl() {
        if (towerLoc == null) return;
        World w = towerLoc.getWorld();
        if (w == null) return;

        int alphaRiders = 0, bravoRiders = 0;
        List<PlayerSession> riders = new ArrayList<>();
        for (PlayerSession s : match.allSessions()) {
            if (!s.alive || !s.player.isOnline()) continue;
            Location pl = s.player.getLocation();
            if (Math.hypot(pl.getX() - towerLoc.getX(), pl.getZ() - towerLoc.getZ()) <= 2.35
                    && Math.abs(pl.getY() - towerLoc.getY()) <= 2.4) {
                riders.add(s);
                if (s.team == GameTeam.ORANGE) alphaRiders++;
                else if (s.team == GameTeam.BLUE) bravoRiders++;
            }
        }

        towerContested = alphaRiders > 0 && bravoRiders > 0;
        towerRiderTeam = towerContested ? null
                : (alphaRiders > 0 ? GameTeam.ORANGE : (bravoRiders > 0 ? GameTeam.BLUE : null));

        double prevProg = towerProgress;
        if (towerRiderTeam != null) {
            towerIdleTicks = 0;
            int riderCount = towerRiderTeam == GameTeam.ORANGE ? alphaRiders : bravoRiders;
            boolean[] cleared = towerRiderTeam == GameTeam.ORANGE ? alphaCpCleared : bravoCpCleared;
            double dirSign = towerRiderTeam == GameTeam.ORANGE ? 1.0 : -1.0;
            double teamProg = towerProgress * dirSign;

            // Check if stopped at an uncleared checkpoint (カンモン)
            int hitCp = -1;
            for (int i = 0; i < cpProgressMarks.length; i++) {
                if (!cleared[i] && Math.abs(teamProg - cpProgressMarks[i]) <= 0.015) {
                    hitCp = i;
                    break;
                }
            }
            if (hitCp >= 0) {
                if (activeCpIdx != hitCp) {
                    activeCpIdx = hitCp;
                    cpRemainingTicks = 120.0; // 6s base
                    broadcastRuleTitle("第" + (hitCp + 1) + "カンモン到達！",
                            towerRiderTeam.displayName() + " ヤグラ停止中！", towerRiderTeam.textColor());
                }
                double speedMult = riderCount == 1 ? 1.0 : (riderCount == 2 ? 1.35 : (riderCount == 3 ? 1.65 : 1.9));
                cpRemainingTicks -= speedMult;
                if (cpRemainingTicks <= 0) {
                    cleared[hitCp] = true;
                    activeCpIdx = -1;
                    broadcastRuleTitle("カンモン突破！", towerRiderTeam.displayName() + " ヤグラ前進！", towerRiderTeam.textColor());
                    towerProgress += dirSign * 0.016;
                }
            } else {
                activeCpIdx = -1;
                towerProgress = Math.max(-1.0, Math.min(1.0, towerProgress + dirSign * 0.0045));
            }
            // Update best counts (100 -> 0)
            if (towerProgress > 0) {
                alphaCount = Math.min(alphaCount, Math.max(0, 100 - (int) Math.round(towerProgress * 100.0)));
                if (alphaCount <= 0) triggerKnockout(GameTeam.ORANGE);
            } else if (towerProgress < 0) {
                bravoCount = Math.min(bravoCount, Math.max(0, 100 - (int) Math.round(-towerProgress * 100.0)));
                if (bravoCount <= 0) triggerKnockout(GameTeam.BLUE);
            }
        } else if (!towerContested) {
            activeCpIdx = -1;
            towerIdleTicks++;
            if (towerIdleTicks > 80 && Math.abs(towerProgress) > 0.004) {
                towerProgress += (towerProgress > 0 ? -0.0035 : 0.0035);
            }
        }

        // Compute new Tower world position & smoothly carry riders
        Location newLoc = towerPosFor(towerProgress);
        Vector delta = newLoc.toVector().subtract(towerLoc.toVector());
        towerLoc = newLoc;
        if (towerStand != null && !towerStand.isDead()) {
            towerStand.teleport(towerLoc);
        }
        if (delta.lengthSquared() > 0.00001) {
            for (PlayerSession r : riders) {
                Location pl = r.player.getLocation().add(delta);
                pl.setY(Math.max(pl.getY(), towerLoc.getY() + 0.3));
                r.player.teleport(pl);
            }
        }
        // Render glowing 3x3 Tower platform + central pole
        if (totalPlayingTicks % 2 == 0) {
            Color col = towerRiderTeam != null ? towerRiderTeam.inkColor() : Color.WHITE;
            Particle.DustOptions dust = new Particle.DustOptions(col, 1.55f);
            for (double dx = -1.2; dx <= 1.21; dx += 0.8) {
                for (double dz = -1.2; dz <= 1.21; dz += 0.8) {
                    w.spawnParticle(Particle.DUST, towerLoc.clone().add(dx, 0.1, dz), 1, 0, 0, 0, 0, dust);
                }
            }
            for (double y = 0.4; y <= 2.4; y += 0.65) {
                w.spawnParticle(Particle.DUST, towerLoc.clone().add(0, y, 0), 1, 0.05, 0.05, 0.05, 0, dust);
            }
        }
        if (towerRiderTeam != null && totalPlayingTicks % 10 == 0) {
            arena.paint(towerLoc.clone().subtract(0, 1.0, 0), towerRiderTeam, 1.8);
        }
    }

    private Location towerPosFor(double prog) {
        Location base = prog >= 0
                ? lerpSafe(centerLoc, bravoGoalLoc, prog)
                : lerpSafe(centerLoc, alphaGoalLoc, -prog);
        return base.add(0, 1.35, 0);
    }

    // ==================================================================
    // 3. ガチホコバトル (Rainmaker)
    // ==================================================================

    private void resetRainmakerToCenter() {
        rmCarrier = null;
        rmBarrierActive = true;
        rmBarrierBalance = 0.0;
        rmDroppedTicks = 0;
        rmLoc = centerLoc.clone().add(0, 1.1, 0);
        removeStand(rmStand);
        rmStand = spawnMarker(rmLoc, new ItemStack(Material.TRIDENT));
    }

    private void dropRainmakerAt(Location loc) {
        rmCarrier = null;
        rmBarrierActive = true;
        rmBarrierBalance = 0.0;
        rmDroppedTicks = 0;
        rmLoc = arena.safeLandingLocation(loc.clone()).add(0, 1.0, 0);
        removeStand(rmStand);
        rmStand = spawnMarker(rmLoc, new ItemStack(Material.TRIDENT));
        match.broadcast(Text.info("ガチホコが落下した！ バリアを割って奪い合え！"));
    }

    private void damageRainmakerBarrier(PlayerSession attacker, double amount) {
        if (!rmBarrierActive || rmLoc == null) return;
        double sign = attacker.team == GameTeam.ORANGE ? 1.0 : -1.0;
        rmBarrierBalance += sign * amount;
        World w = rmLoc.getWorld();
        if (w != null) {
            w.playSound(rmLoc, Sound.BLOCK_GLASS_HIT, 0.7f, 1.2f);
        }
        if (Math.abs(rmBarrierBalance) >= 40.0) {
            GameTeam popTeam = rmBarrierBalance > 0 ? GameTeam.ORANGE : GameTeam.BLUE;
            rmBarrierActive = false;
            rmBarrierBalance = 0.0;
            arena.paint(rmLoc, popTeam, 6.2);
            if (w != null) {
                w.playSound(rmLoc, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 0.75f);
                w.spawnParticle(Particle.EXPLOSION_EMITTER, rmLoc, 1);
                w.spawnParticle(Particle.DUST, rmLoc, 70, 2.5, 1.2, 2.5, 0,
                        new Particle.DustOptions(popTeam.inkColor(), 1.9f));
            }
            for (PlayerSession t : match.allSessions()) {
                if (t.team != popTeam && t.alive && t.player.isOnline()
                        && t.player.getLocation().distanceSquared(rmLoc) <= 42.0) {
                    match.damage(t, 16.0, attacker.player, true);
                }
            }
            match.broadcast(Text.success(popTeam.displayName() + " がガチホコバリアを破壊！ ホコを拾え！"));
        }
    }

    private void tickRainmaker() {
        tickRmShots();
        if (rmLoc == null) return;
        World w = rmLoc.getWorld();
        if (w == null) return;

        // Draw checkpoint & goal pedestals
        if (totalPlayingTicks % 6 == 0) {
            drawPedestal(bravoGoalLoc, GameTeam.ORANGE.inkColor());
            drawPedestal(alphaGoalLoc, GameTeam.BLUE.inkColor());
            if (!alphaRmCpCleared) drawPedestal(alphaRmCpLoc, Color.YELLOW);
            if (!bravoRmCpCleared) drawPedestal(bravoRmCpLoc, Color.YELLOW);
        }

        if (rmCarrier == null) {
            // Dropped on ground
            rmDroppedTicks++;
            if (rmDroppedTicks > 300 && rmLoc.distanceSquared(centerLoc) > 9.0) {
                resetRainmakerToCenter();
                match.broadcast(Text.info("ガチホコが中央に戻った！"));
                return;
            }
            if (rmBarrierActive) {
                if (totalPlayingTicks % 3 == 0) {
                    double r = 1.6 + Math.abs(rmBarrierBalance) / 25.0;
                    Color col = rmBarrierBalance > 2 ? GameTeam.ORANGE.inkColor()
                            : (rmBarrierBalance < -2 ? GameTeam.BLUE.inkColor() : Color.WHITE);
                    Particle.DustOptions dust = new Particle.DustOptions(col, 1.5f);
                    for (int i = 0; i < 16; i++) {
                        double a = i * (Math.PI * 2.0 / 16.0) + totalPlayingTicks * 0.08;
                        w.spawnParticle(Particle.DUST,
                                rmLoc.clone().add(Math.cos(a) * r, Math.sin(a * 2) * 0.6, Math.sin(a) * r),
                                1, 0, 0, 0, 0, dust);
                    }
                }
            } else {
                // Barrier popped -> pickup on approach!
                if (totalPlayingTicks % 3 == 0) {
                    w.spawnParticle(Particle.END_ROD, rmLoc.clone().add(0, 0.4, 0), 4, 0.3, 0.4, 0.3, 0.02);
                }
                for (PlayerSession s : match.allSessions()) {
                    if (!s.alive || !s.player.isOnline()) continue;
                    if (s.player.getLocation().distanceSquared(rmLoc) <= 5.0) {
                        rmCarrier = s.uuid;
                        rmCarryTicksLeft = 1200; // 60 seconds
                        rmLastProgress = computeRmProgress(s.team, s.player.getLocation());
                        removeStand(rmStand);
                        s.player.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 1200, 0, true, false, false), true);
                        broadcastRuleTitle("ガチホコ確保！",
                                plugin.bedrock().displayName(s.player) + " がホコを持った！", s.team.textColor());
                        break;
                    }
                }
            }
        } else {
            PlayerSession carrier = match.session(rmCarrier);
            if (carrier == null || !carrier.alive || !carrier.player.isOnline()) {
                dropRainmakerAt(rmLoc);
                return;
            }
            Location loc = carrier.player.getLocation();
            rmLoc = loc.clone();
            double prog = computeRmProgress(carrier.team, loc);
            // Retreating drains carry timer twice as fast
            rmCarryTicksLeft -= (prog < rmLastProgress - 0.01 ? 2 : 1);
            rmLastProgress = prog;
            if (rmCarryTicksLeft <= 0) {
                carrier.player.getWorld().playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 0.8f);
                match.damage(carrier, 100.0, null, true);
                dropRainmakerAt(loc);
                return;
            }
            // Checkpoint check
            Location cp = carrier.team == GameTeam.ORANGE ? alphaRmCpLoc : bravoRmCpLoc;
            boolean cpDone = carrier.team == GameTeam.ORANGE ? alphaRmCpCleared : bravoRmCpCleared;
            if (!cpDone && loc.distanceSquared(cp) <= 9.0) {
                if (carrier.team == GameTeam.ORANGE) alphaRmCpCleared = true;
                else bravoRmCpCleared = true;
                broadcastRuleTitle("カンモン突破！", carrier.team.displayName() + " ホコカンモン突破！", carrier.team.textColor());
            }
            // Update best count (capped at 50 until checkpoint cleared)
            int rawCount = Math.max(1, 100 - (int) Math.round(prog * 100.0));
            if (!cpDone) rawCount = Math.max(50, rawCount);
            if (carrier.team == GameTeam.ORANGE) {
                alphaCount = Math.min(alphaCount, rawCount);
            } else {
                bravoCount = Math.min(bravoCount, rawCount);
            }
            // Final goal check
            Location goal = carrier.team == GameTeam.ORANGE ? bravoGoalLoc : alphaGoalLoc;
            if (cpDone && loc.distanceSquared(goal) <= 9.0) {
                if (carrier.team == GameTeam.ORANGE) alphaCount = 0;
                else bravoCount = 0;
                triggerKnockout(carrier.team);
            }
        }
    }

    private void fireRainmakerShot(PlayerSession session) {
        long now = System.currentTimeMillis();
        if (now - rmLastShotAt < 950L) return;
        rmLastShotAt = now;
        Player p = session.player;
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection().clone().normalize();
        p.getWorld().playSound(eye, Sound.ENTITY_GENERIC_EXPLODE, 0.9f, 1.15f);
        rmShots.add(new RmShot(session, eye.clone().add(dir.clone().multiply(1.0)), dir.multiply(1.55)));
    }

    private void tickRmShots() {
        Iterator<RmShot> it = rmShots.iterator();
        while (it.hasNext()) {
            RmShot s = it.next();
            s.ticks++;
            World w = s.loc.getWorld();
            if (w == null || s.ticks > 28 || s.loc.getBlock().getType().isSolid()) {
                if (w != null) {
                    arena.paint(s.loc, s.owner.team, 4.4);
                    w.playSound(s.loc, Sound.ENTITY_GENERIC_EXPLODE, 0.9f, 0.9f);
                    w.spawnParticle(Particle.DUST, s.loc, 45, 1.8, 0.8, 1.8, 0,
                            new Particle.DustOptions(s.owner.team.inkColor(), 1.8f));
                    for (PlayerSession t : match.allSessions()) {
                        if (t.team != s.owner.team && t.alive && t.player.isOnline()
                                && t.player.getLocation().distanceSquared(s.loc) <= 22.0) {
                            match.damage(t, 14.0, s.owner.player, true);
                        }
                    }
                }
                it.remove();
                continue;
            }
            s.loc.add(s.vel);
            s.vel.setY(s.vel.getY() - 0.03);
            w.spawnParticle(Particle.DUST, s.loc, 6, 0.3, 0.3, 0.3, 0,
                    new Particle.DustOptions(s.owner.team.inkColor(), 1.8f));
        }
    }

    private double computeRmProgress(GameTeam team, Location loc) {
        Location start = team == GameTeam.ORANGE ? alphaGoalLoc : bravoGoalLoc;
        Location goal = team == GameTeam.ORANGE ? bravoGoalLoc : alphaGoalLoc;
        Vector span = goal.toVector().subtract(start.toVector()).setY(0);
        double lenSq = span.lengthSquared();
        if (lenSq < 1.0) return 0.5;
        Vector rel = loc.toVector().subtract(start.toVector()).setY(0);
        return Math.max(0.0, Math.min(1.0, rel.dot(span) / lenSq));
    }

    private void drawPedestal(Location loc, Color color) {
        World w = loc.getWorld();
        if (w == null) return;
        Particle.DustOptions d = new Particle.DustOptions(color, 1.4f);
        for (int i = 0; i < 10; i++) {
            double a = i * (Math.PI * 2.0 / 10.0);
            w.spawnParticle(Particle.DUST, loc.clone().add(Math.cos(a) * 1.4, 0.25, Math.sin(a) * 1.4), 1, 0, 0, 0, 0, d);
        }
    }

    // ==================================================================
    // 4. ガチアサリ (Clam Blitz)
    // ==================================================================

    private void tickClamBlitz() {
        // Record each player's last safe dry ground location (so dying in water never traps clams!)
        for (PlayerSession s : match.allSessions()) {
            if (!s.alive || !s.player.isOnline()) continue;
            Location pl = s.player.getLocation();
            Block under = pl.clone().subtract(0, 0.3, 0).getBlock();
            if (under.getType().isSolid() && !isHazardOrWater(pl)) {
                lastSafeGround.put(s.uuid, pl.clone());
            }
        }
        tickTrailingClams();
        tickScatteringClams();
        // Periodic clam spawns
        clamSpawnTicker++;
        if (clamSpawnTicker >= 50 && groundClams.size() < 24) {
            clamSpawnTicker = 0;
            spawnRandomClam();
        }
        // Chance time countdown
        if (chanceScoringTeam != null) {
            chanceTicksLeft--;
            if (chanceTicksLeft <= 0) {
                // End of Chance Time -> apply 50% penalty & spawn Pity Power Clam for defenders!
                int pen = (int) Math.ceil(chancePointsScored * 0.50);
                GameTeam defenders = chanceScoringTeam.opposite();
                if (chanceScoringTeam == GameTeam.ORANGE) alphaPenalty += pen;
                else bravoPenalty += pen;
                Location pityLoc = defenders == GameTeam.ORANGE ? alphaGoalLoc : bravoGoalLoc;
                spawnGroundClam(pityLoc.clone().add(0, 0.6, 0), true, defenders);
                match.broadcast(Text.info("チャンスタイム終了！ ペナルティ +" + pen + " / " + defenders.displayName() + " に反撃ガチアサリ支給！"));
                chanceScoringTeam = null;
                chancePointsScored = 0;
            }
        }
        // Draw goal baskets
        if (totalPlayingTicks % 5 == 0) {
            drawPedestal(alphaGoalLoc, chanceScoringTeam == GameTeam.BLUE ? Color.YELLOW : GameTeam.ORANGE.inkColor());
            drawPedestal(bravoGoalLoc, chanceScoringTeam == GameTeam.ORANGE ? Color.YELLOW : GameTeam.BLUE.inkColor());
        }
        // Auto-pickup ground clams
        Iterator<GroundClam> git = groundClams.iterator();
        while (git.hasNext()) {
            GroundClam gc = git.next();
            if (totalPlayingTicks % 8 == 0 && gc.loc.getWorld() != null) {
                gc.loc.getWorld().spawnParticle(Particle.DUST, gc.loc.clone().add(0, 0.5, 0), 2, 0.15, 0.15, 0.15, 0,
                        new Particle.DustOptions(gc.power ? Color.YELLOW : Color.AQUA, gc.power ? 1.5f : 1.0f));
            }
            boolean picked = false;
            for (PlayerSession s : match.allSessions()) {
                if (!s.alive || !s.player.isOnline()) continue;
                if (gc.teamOnly != null && gc.teamOnly != s.team) continue;
                if (s.player.getLocation().distanceSquared(gc.loc) <= 3.6) {
                    if (gc.power) {
                        powerClams.merge(s.uuid, 1, Integer::sum);
                        s.player.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 400, 0, true, false, false), true);
                        s.player.playSound(s.player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.5f);
                    } else {
                        int cur = regularClams.getOrDefault(s.uuid, 0) + 1;
                        if (cur >= 8) {
                            regularClams.put(s.uuid, 0);
                            powerClams.merge(s.uuid, 1, Integer::sum);
                            s.player.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 400, 0, true, false, false), true);
                            s.player.playSound(s.player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.4f);
                            s.player.sendMessage(Text.success("ガチアサリ完成！(20点) 敵ゴールへ投げ入れろ！"));
                        } else {
                            regularClams.put(s.uuid, cur);
                            s.player.playSound(s.player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.7f, 1.3f);
                        }
                    }
                    removeStand(gc.stand);
                    git.remove();
                    picked = true;
                    break;
                }
            }
            if (picked) continue;
        }
        // Tick thrown clams (pass to ally or score in enemy basket!)
        Iterator<ThrownClam> tit = thrownClams.iterator();
        while (tit.hasNext()) {
            ThrownClam tc = tit.next();
            tc.ticks++;
            World w = tc.loc.getWorld();
            if (w == null || tc.ticks > 40) {
                spawnGroundClam(tc.loc, tc.power, tc.power ? tc.owner.team : null);
                removeStand(tc.stand);
                tit.remove();
                continue;
            }
            tc.loc.add(tc.vel);
            tc.vel.setY(tc.vel.getY() - 0.055);
            if (tc.stand != null && !tc.stand.isDead()) tc.stand.teleport(tc.loc);

            // Check enemy basket hit!
            Location enemyBasket = tc.owner.team == GameTeam.ORANGE ? bravoGoalLoc : alphaGoalLoc;
            if (tc.loc.distanceSquared(enemyBasket.clone().add(0, 1.5, 0)) <= 7.5) {
                handleBasketScore(tc.owner, tc.power);
                removeStand(tc.stand);
                tit.remove();
                continue;
            }
            // Check ally pass
            if (tc.ticks >= 4) {
                boolean passed = false;
                for (PlayerSession ally : match.allSessions()) {
                    if (ally == tc.owner || ally.team != tc.owner.team || !ally.alive || !ally.player.isOnline()) continue;
                    if (ally.player.getLocation().add(0, 1.0, 0).distanceSquared(tc.loc) <= 2.6) {
                        if (tc.power) powerClams.merge(ally.uuid, 1, Integer::sum);
                        else {
                            int n = regularClams.getOrDefault(ally.uuid, 0) + 1;
                            if (n >= 8) { regularClams.put(ally.uuid, 0); powerClams.merge(ally.uuid, 1, Integer::sum); }
                            else regularClams.put(ally.uuid, n);
                        }
                        ally.player.playSound(ally.player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.9f, 1.6f);
                        removeStand(tc.stand);
                        tit.remove();
                        passed = true;
                        break;
                    }
                }
                if (passed) continue;
            }
            if (tc.loc.getBlock().getType().isSolid()) {
                spawnGroundClam(tc.loc.clone().add(0, 0.5, 0), tc.power, tc.power ? tc.owner.team : null);
                removeStand(tc.stand);
                tit.remove();
            }
        }
    }

    private void handleBasketScore(PlayerSession scorer, boolean power) {
        GameTeam t = scorer.team;
        if (chanceScoringTeam != t) {
            if (!power) {
                scorer.player.sendActionBar(Component.text("バリア中！ ガチアサリで破壊せよ！", NamedTextColor.RED));
                return;
            }
            chanceScoringTeam = t;
            chanceTicksLeft = 200; // 10s
            chancePointsScored = 0;
            broadcastRuleTitle("ゴールバリア破壊！", t.displayName() + " チャンスタイム突入！", t.textColor());
        } else {
            chanceTicksLeft = Math.min(200, chanceTicksLeft + (power ? 200 : 60));
        }
        int pts = power ? 20 : 3;
        chancePointsScored += pts;
        applyClamPoints(t, pts);
        scorer.player.getWorld().playSound(scorer.player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.6f);
    }

    private void applyClamPoints(GameTeam t, int pts) {
        for (int i = 0; i < pts; i++) {
            if (t == GameTeam.ORANGE) {
                if (alphaPenalty > 0) alphaPenalty--;
                else {
                    alphaCount--;
                    if (alphaCount <= 0) { triggerKnockout(GameTeam.ORANGE); return; }
                }
            } else {
                if (bravoPenalty > 0) bravoPenalty--;
                else {
                    bravoCount--;
                    if (bravoCount <= 0) { triggerKnockout(GameTeam.BLUE); return; }
                }
            }
        }
    }

    private void spawnRandomClam() {
        if (centerLoc == null || centerLoc.getWorld() == null) return;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double rad = Math.max(6.0, arena.radius() * 0.65);
        for (int attempt = 0; attempt < 8; attempt++) {
            double ang = r.nextDouble() * Math.PI * 2.0;
            double d = r.nextDouble() * rad;
            Location loc = arena.safeLandingLocation(centerLoc.clone().add(Math.cos(ang) * d, 0, Math.sin(ang) * d));
            if (!isHazardOrWater(loc)) {
                spawnGroundClam(loc, false, null);
                return;
            }
        }
    }

    private boolean isHazardOrWater(Location loc) {
        if (loc == null || loc.getWorld() == null) return true;
        if (loc.getY() < arena.minY() - 0.5) return true;
        Stage st = arena.stage();
        if (st != null && st.deathZoneAt(loc) != null) return true;
        Material m = loc.getBlock().getType();
        Material below = loc.clone().subtract(0, 0.5, 0).getBlock().getType();
        return m == Material.WATER || m == Material.LAVA || below == Material.WATER || below == Material.LAVA;
    }

    private static final double CLAM_STAND_Y_OFFSET = -1.35;

    private void spawnGroundClam(Location loc, boolean power, GameTeam teamOnly) {
        Location safe = isHazardOrWater(loc)
                ? (centerLoc != null ? centerLoc.clone() : loc.clone())
                : loc.clone();
        ArmorStand st = spawnMarker(safe.clone().add(0, CLAM_STAND_Y_OFFSET, 0), clamItem(power));
        groundClams.add(new GroundClam(safe, power, teamOnly, st));
    }

    /** Creates the 3D Gold-Bronze Striped Clam (or glowing Power Clam) item for both JE & BE. */
    private ItemStack clamItem(boolean power) {
        ItemStack item = new ItemStack(Material.STICK);
        var meta = item.getItemMeta();
        meta.displayName(Component.text(power ? "ガチアサリ" : "アサリ",
                power ? NamedTextColor.LIGHT_PURPLE : NamedTextColor.GOLD, TextDecoration.BOLD));
        item.setItemMeta(meta);
        String modelId = power ? "clam_power" : "clam_regular";
        item.setData(io.papermc.paper.datacomponent.DataComponentTypes.ITEM_MODEL,
                org.bukkit.NamespacedKey.minecraft("splatoon_weapons/" + modelId));
        return item;
    }

    /** Keeps picked-up clams smoothly trailing behind each player in a floating Splatoon 3 chain! */
    private void tickTrailingClams() {
        for (PlayerSession s : match.allSessions()) {
            UUID id = s.uuid;
            if (!s.alive || !s.player.isOnline()) {
                clearTrailingClams(id);
                continue;
            }
            int pCnt = Math.min(2, powerClams.getOrDefault(id, 0));
            int rCnt = Math.min(7, regularClams.getOrDefault(id, 0));
            int desired = pCnt + rCnt;
            List<TrailingClam> chain = trailingClams.computeIfAbsent(id, k -> new ArrayList<>());

            // Sync count & power flags
            while (chain.size() > desired) {
                TrailingClam rem = chain.remove(chain.size() - 1);
                removeStand(rem.stand);
            }
            for (int i = 0; i < desired; i++) {
                boolean wantPower = i < pCnt;
                if (i >= chain.size()) {
                    Location spawnLoc = s.player.getLocation().clone().add(0, 0.3, 0);
                    ArmorStand st = spawnMarker(spawnLoc, clamItem(wantPower));
                    chain.add(new TrailingClam(spawnLoc, wantPower, st));
                } else if (chain.get(i).power != wantPower) {
                    TrailingClam tc = chain.get(i);
                    tc.power = wantPower;
                    if (tc.stand != null && !tc.stand.isDead()) {
                        tc.stand.setItem(EquipmentSlot.HEAD, clamItem(wantPower));
                    }
                }
            }
            if (chain.isEmpty()) continue;

            // Smoothly follow right above the ground behind the player (duckling chain!)
            Location pLoc = s.player.getLocation();
            Vector back = pLoc.getDirection().clone().setY(0);
            if (back.lengthSquared() < 0.001) back = new Vector(0, 0, 1);
            back.normalize().multiply(-1.0);
            Location leader = pLoc.clone().add(back.multiply(0.85)).add(0, 0.22, 0);

            for (int i = 0; i < chain.size(); i++) {
                TrailingClam tc = chain.get(i);
                Location target;
                if (i == 0) {
                    target = leader;
                } else {
                    Location prev = chain.get(i - 1).loc;
                    Vector diff = tc.loc.toVector().subtract(prev.toVector());
                    if (diff.lengthSquared() < 0.01) {
                        diff = back.clone().multiply(0.58);
                    } else {
                        diff.normalize().multiply(0.58);
                    }
                    target = prev.clone().add(diff);
                }
                double bob = Math.sin(totalPlayingTicks * 0.16 + i * 0.85) * 0.05;
                tc.loc.setX(tc.loc.getX() + (target.getX() - tc.loc.getX()) * 0.36);
                tc.loc.setY(tc.loc.getY() + (target.getY() + bob - tc.loc.getY()) * 0.36);
                tc.loc.setZ(tc.loc.getZ() + (target.getZ() - tc.loc.getZ()) * 0.36);
                tc.loc.setYaw(pLoc.getYaw());
                if (tc.stand != null && !tc.stand.isDead()) {
                    tc.stand.teleport(tc.loc.clone().add(0, CLAM_STAND_Y_OFFSET, 0));
                }
            }
        }
    }

    private void tickScatteringClams() {
        Iterator<ScatteringClam> it = scatteringClams.iterator();
        while (it.hasNext()) {
            ScatteringClam sc = it.next();
            sc.ticks++;
            World w = sc.loc.getWorld();
            if (w == null || sc.ticks > 35) {
                if (w != null) {
                    spawnGroundClam(arena.safeLandingLocation(sc.loc), sc.power, sc.teamOnly);
                }
                removeStand(sc.stand);
                it.remove();
                continue;
            }
            sc.loc.add(sc.vel);
            sc.vel.setY(sc.vel.getY() - 0.055);
            sc.vel.multiply(0.96);
            if (sc.stand != null && !sc.stand.isDead()) {
                sc.loc.setYaw((sc.ticks * 18f) % 360f);
                sc.stand.teleport(sc.loc.clone().add(0, CLAM_STAND_Y_OFFSET, 0));
            }
            Block below = sc.loc.clone().subtract(0, 0.25, 0).getBlock();
            if (sc.ticks >= 6 && below.getType().isSolid() && sc.vel.getY() < 0) {
                spawnGroundClam(sc.loc.clone().add(0, 0.1, 0), sc.power, sc.teamOnly);
                w.playSound(sc.loc, Sound.ENTITY_ITEM_PICKUP, 0.4f, 0.9f);
                removeStand(sc.stand);
                it.remove();
            }
        }
    }

    private void clearTrailingClams(UUID uuid) {
        List<TrailingClam> list = trailingClams.remove(uuid);
        if (list != null) {
            for (TrailingClam tc : list) removeStand(tc.stand);
        }
    }

    // ==================================================================
    // 5. トリカラバトル (Tricolor Turf War)
    // ==================================================================

    private void tickTricolor() {
        // Spawn Super Signal at 30s (600 ticks) and again 30s after first capture (max 2)
        if (!signalActive && signalsCaptured < 2 && totalPlayingTicks >= 600 && totalPlayingTicks % 100 == 0) {
            signalActive = true;
            signalChargeTicks = 0;
            signalClaimer = null;
            signalStand = spawnMarker(centerLoc.clone().add(0, 1.2, 0), new ItemStack(Material.BEACON));
            broadcastRuleTitle("スーパーシグナル出現！", "攻撃チームは中央のシグナルを確保せよ！", NamedTextColor.YELLOW);
        }
        if (signalActive && centerLoc.getWorld() != null) {
            if (totalPlayingTicks % 4 == 0) {
                drawPedestal(centerLoc, Color.YELLOW);
            }
            PlayerSession attacker = null;
            boolean defenderBlocking = false;
            for (PlayerSession s : match.allSessions()) {
                if (!s.alive || !s.player.isOnline()) continue;
                if (s.player.getLocation().distanceSquared(centerLoc) <= 6.5) {
                    if (s.team == GameTeam.BLUE) defenderBlocking = true;
                    else if (attacker == null) attacker = s;
                }
            }
            if (attacker != null && !defenderBlocking) {
                if (!attacker.uuid.equals(signalClaimer)) {
                    signalClaimer = attacker.uuid;
                    signalChargeTicks = 0;
                }
                signalChargeTicks++;
                if (signalChargeTicks % 10 == 0) {
                    attacker.player.sendActionBar(Component.text("スーパーシグナル確保中... " + (signalChargeTicks * 100 / 60) + "%",
                            NamedTextColor.YELLOW, TextDecoration.BOLD));
                }
                if (signalChargeTicks >= 60) {
                    // Captured! Deploy Matoi sprinkler!
                    signalsCaptured++;
                    signalActive = false;
                    signalClaimer = null;
                    removeStand(signalStand);
                    ArmorStand matoi = spawnMarker(centerLoc.clone().add(signalsCaptured == 1 ? -2.0 : 2.0, 2.2, 0),
                            new ItemStack(Material.BEACON));
                    matoiSprinklers.add(new UltraSprinkler(attacker.team,
                            centerLoc.clone().add(signalsCaptured == 1 ? -2.0 : 2.0, 2.2, 0), matoi));
                    broadcastRuleTitle("スーパーシグナル確保！",
                            attacker.team.displayName() + " のマトイが出現！", attacker.team.textColor());
                }
            } else {
                signalClaimer = null;
                signalChargeTicks = Math.max(0, signalChargeTicks - 2);
            }
        }
        // Matoi sprinklers continuously spray huge bursts of attacker ink!
        if (totalPlayingTicks % 25 == 0) {
            ThreadLocalRandom rnd = ThreadLocalRandom.current();
            for (UltraSprinkler m : matoiSprinklers) {
                double ang = rnd.nextDouble() * Math.PI * 2.0;
                double d = 2.0 + rnd.nextDouble() * 8.0;
                Location drop = m.loc.clone().add(Math.cos(ang) * d, -1.5, Math.sin(ang) * d);
                arena.paint(drop, m.team, 3.0);
                if (m.loc.getWorld() != null) {
                    m.loc.getWorld().spawnParticle(Particle.DUST, m.loc, 20, 1.2, 0.8, 1.2, 0,
                            new Particle.DustOptions(m.team.inkColor(), 1.8f));
                }
            }
        }
    }

    // ==================================================================
    // Overtime & Knockout Helpers
    // ==================================================================

    private boolean shouldEnterOvertime() {
        GameTeam losing = alphaCount > bravoCount ? GameTeam.ORANGE
                : (bravoCount > alphaCount ? GameTeam.BLUE : null);
        if (losing == null) {
            return rule == RuleType.CLAM_BLITZ && alphaCount == 100 && bravoCount == 100;
        }
        return switch (rule) {
            case SPLAT_ZONES -> zoneOwner == losing;
            case TOWER_CONTROL -> towerRiderTeam == losing;
            case RAINMAKER -> (rmCarrier != null && match.session(rmCarrier) != null
                    && match.session(rmCarrier).team == losing) || rmDroppedTicks < 300;
            case CLAM_BLITZ -> chanceScoringTeam == losing || hasTeamPowerClam(losing);
            default -> false;
        };
    }

    private boolean shouldEndOvertime() {
        if (overtimeTicks >= 6000) return true; // 5 min cap
        GameTeam leading = alphaCount < bravoCount ? GameTeam.ORANGE
                : (bravoCount < alphaCount ? GameTeam.BLUE : null);
        // Instant reversal victory! (previously losing team took the lead, or 100-100 sudden death scored)
        if (leading != null && leading != overtimeInitialLeader) {
            return true;
        }
        return switch (rule) {
            case SPLAT_ZONES -> (leading != null && zoneOwner == leading) || zoneNeutralOvertimeTicks >= 200;
            case TOWER_CONTROL -> (leading != null && towerRiderTeam == leading) || towerRiderTeam == null;
            case RAINMAKER -> rmCarrier == null && rmDroppedTicks >= 300;
            case CLAM_BLITZ -> {
                if (alphaCount == 100 && bravoCount == 100) yield overtimeTicks >= 3600;
                yield chanceScoringTeam == null && overtimeTicks >= 400;
            }
            default -> true;
        };
    }

    private boolean hasTeamPowerClam(GameTeam team) {
        for (Map.Entry<UUID, Integer> e : powerClams.entrySet()) {
            if (e.getValue() > 0) {
                PlayerSession s = match.session(e.getKey());
                if (s != null && s.team == team) return true;
            }
        }
        for (GroundClam gc : groundClams) {
            if (gc.power && gc.teamOnly == team) return true;
        }
        return false;
    }

    private void triggerKnockout(GameTeam winner) {
        if (knockout) return;
        knockout = true;
        knockoutWinner = winner;
        broadcastRuleTitle("ノックアウト！", winner.displayName() + " の完全勝利！", winner.textColor());
    }

    private void broadcastRuleTitle(String title, String sub, NamedTextColor color) {
        for (PlayerSession s : match.allSessions()) {
            if (!s.player.isOnline()) continue;
            s.player.sendMessage(Text.success(title + " " + sub));
            s.player.sendActionBar(Component.text(title + " " + sub, color, TextDecoration.BOLD));
            s.player.playSound(s.player.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 0.9f, 1.3f);
        }
    }

    private Location lerpSafe(Location a, Location b, double t) {
        double x = a.getX() + (b.getX() - a.getX()) * t;
        double z = a.getZ() + (b.getZ() - a.getZ()) * t;
        return arena.safeLandingLocation(new Location(a.getWorld(), x, arena.floorY() + 1.0, z));
    }

    private ArmorStand spawnMarker(Location loc, ItemStack headItem) {
        if (loc == null || loc.getWorld() == null) return null;
        return loc.getWorld().spawn(loc, ArmorStand.class, st -> {
            st.setVisible(false);
            st.setGravity(false);
            st.setMarker(true);
            st.setInvulnerable(true);
            st.setSilent(true);
            st.setPersistent(false);
            st.setItem(EquipmentSlot.HEAD, headItem);
        });
    }

    private void removeStand(ArmorStand st) {
        if (st != null && !st.isDead()) st.remove();
    }

    private static final class RmShot {
        final PlayerSession owner;
        final Location loc;
        final Vector vel;
        int ticks;
        RmShot(PlayerSession owner, Location loc, Vector vel) {
            this.owner = owner; this.loc = loc; this.vel = vel;
        }
    }

    private static final class GroundClam {
        final Location loc;
        final boolean power;
        final GameTeam teamOnly;
        final ArmorStand stand;
        GroundClam(Location loc, boolean power, GameTeam teamOnly, ArmorStand stand) {
            this.loc = loc; this.power = power; this.teamOnly = teamOnly; this.stand = stand;
        }
    }

    private static final class ThrownClam {
        final PlayerSession owner;
        final boolean power;
        final Location loc;
        final Vector vel;
        final ArmorStand stand;
        int ticks;
        ThrownClam(PlayerSession owner, boolean power, Location loc, Vector vel, ArmorStand stand) {
            this.owner = owner; this.power = power; this.loc = loc; this.vel = vel; this.stand = stand;
        }
    }

    private static final class UltraSprinkler {
        final GameTeam team;
        final Location loc;
        final ArmorStand stand;
        UltraSprinkler(GameTeam team, Location loc, ArmorStand stand) {
            this.team = team; this.loc = loc; this.stand = stand;
        }
    }

    private static final class TrailingClam {
        final Location loc;
        boolean power;
        final ArmorStand stand;
        TrailingClam(Location loc, boolean power, ArmorStand stand) {
            this.loc = loc; this.power = power; this.stand = stand;
        }
    }

    private static final class ScatteringClam {
        final Location loc;
        final Vector vel;
        final boolean power;
        final GameTeam teamOnly;
        final ArmorStand stand;
        int ticks;
        ScatteringClam(Location loc, Vector vel, boolean power, GameTeam teamOnly, ArmorStand stand) {
            this.loc = loc; this.vel = vel; this.power = power; this.teamOnly = teamOnly; this.stand = stand;
        }
    }
}
