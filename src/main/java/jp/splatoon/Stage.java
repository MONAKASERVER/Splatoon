package jp.splatoon;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A turf-war stage backed by a WorldGuard region.
 *
 * <p>The region is the authority for the playable bounds; spawn points and
 * per-block paintability overrides (set with the paint wand) are stored
 * alongside it in {@code stages.yml}.</p>
 */
public final class Stage {

    public record BlockPos(int x, int y, int z) {
        public String encode() {
            return x + "," + y + "," + z;
        }

        public static BlockPos decode(String raw) {
            if (raw == null || raw.isBlank()) {
                return null;
            }
            String[] parts = raw.split(",");
            if (parts.length < 3) {
                return null;
            }
            try {
                return new BlockPos(
                        Integer.parseInt(parts[0].trim()),
                        Integer.parseInt(parts[1].trim()),
                        Integer.parseInt(parts[2].trim()));
            } catch (NumberFormatException ex) {
                return null;
            }
        }
    }

    /** Cuboid hazard area inside a stage; touching it during a match kills the player immediately. */
    public record DeathZone(String name, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        public DeathZone {
            int lx = Math.min(minX, maxX);
            int hx = Math.max(minX, maxX);
            int ly = Math.min(minY, maxY);
            int hy = Math.max(minY, maxY);
            int lz = Math.min(minZ, maxZ);
            int hz = Math.max(minZ, maxZ);
            minX = lx;
            maxX = hx;
            minY = ly;
            maxY = hy;
            minZ = lz;
            maxZ = hz;
            name = (name == null || name.isBlank()) ? "zone" : name.replace("|", "_").trim();
        }

        public boolean containsBlock(int bx, int by, int bz) {
            return bx >= minX && bx <= maxX
                    && by >= minY && by <= maxY
                    && bz >= minZ && bz <= maxZ;
        }

        public boolean containsPoint(double x, double y, double z) {
            return x >= minX && x <= maxX + 1.0
                    && y >= minY && y <= maxY + 1.0
                    && z >= minZ && z <= maxZ + 1.0;
        }

        /** Checks feet, waist, and head positions so touching the zone from any angle triggers immediately. */
        public boolean touchesPlayer(Location feet) {
            if (feet == null) {
                return false;
            }
            double x = feet.getX();
            double y = feet.getY();
            double z = feet.getZ();
            return containsPoint(x, y + 0.05, z)
                    || containsPoint(x, y + 0.85, z)
                    || containsPoint(x, y + 1.55, z);
        }

        public long volume() {
            return (long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
        }

        public String describe() {
            return name + " (" + minX + "," + minY + "," + minZ + " ~ "
                    + maxX + "," + maxY + "," + maxZ + ")";
        }

        public String encode() {
            return name + "|" + minX + "," + minY + "," + minZ + "," + maxX + "," + maxY + "," + maxZ;
        }

        public static DeathZone decode(String raw) {
            if (raw == null || raw.isBlank()) {
                return null;
            }
            String zoneName = "zone";
            String coords = raw.trim();
            int pipe = coords.indexOf('|');
            if (pipe >= 0) {
                zoneName = coords.substring(0, pipe).trim();
                coords = coords.substring(pipe + 1).trim();
            }
            String[] p = coords.split(",");
            if (p.length < 6) {
                return null;
            }
            try {
                return new DeathZone(zoneName,
                        Integer.parseInt(p[0].trim()),
                        Integer.parseInt(p[1].trim()),
                        Integer.parseInt(p[2].trim()),
                        Integer.parseInt(p[3].trim()),
                        Integer.parseInt(p[4].trim()),
                        Integer.parseInt(p[5].trim()));
            } catch (NumberFormatException ex) {
                return null;
            }
        }
    }

    public static final int MAX_SPAWNS_PER_TEAM = 4;

    private final String name;
    private final String worldName;
    private final String regionId;
    private final Integer floorY;
    private final String[] orangeSpawns = new String[MAX_SPAWNS_PER_TEAM];
    private final String[] blueSpawns = new String[MAX_SPAWNS_PER_TEAM];
    private String inkColorSpec;
    private Double landingRadius;
    private Double landingHoverHeight;
    private final List<String> orangeLandings = new ArrayList<>();
    private final List<String> blueLandings = new ArrayList<>();
    private final List<DeathZone> deathZones = new ArrayList<>();
    private final Set<BlockPos> paintableBlocks = new LinkedHashSet<>();
    private final Set<BlockPos> unpaintableBlocks = new LinkedHashSet<>();
    private boolean onlySelectedPaintable;
    private final java.util.Map<String, String> rulePoints = new java.util.LinkedHashMap<>();
    private Double ruleZoneRadius;

    public Stage(String name, String worldName, String regionId, Integer floorY) {
        this.name = name;
        this.worldName = worldName;
        this.regionId = regionId;
        this.floorY = floorY;
    }

    public String name() {
        return name;
    }

    public String worldName() {
        return worldName;
    }

    public String regionId() {
        return regionId;
    }

    /** Configured floor height, or null when it should be detected automatically. */
    public Integer floorY() {
        return floorY;
    }

    /** Decoded spawn points for the team in slot order (1..4). Locations in an unloaded world are skipped. */
    public List<Location> spawns(GameTeam team) {
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            return List.of();
        }
        String[] raw = rawSpawns(team);
        List<Location> decoded = new ArrayList<>(MAX_SPAWNS_PER_TEAM);
        for (String value : raw) {
            if (value == null || value.isBlank()) {
                continue;
            }
            Location location = decode(value, world);
            if (location != null) {
                decoded.add(location);
            }
        }
        return decoded;
    }

    /** Returns the decoded spawn location at 1-based slot (1..4), or null if unset/unloaded. */
    public Location spawnSlot(GameTeam team, int slot1Based) {
        if (slot1Based < 1 || slot1Based > MAX_SPAWNS_PER_TEAM) {
            return null;
        }
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            return null;
        }
        String raw = rawSpawns(team)[slot1Based - 1];
        return raw == null || raw.isBlank() ? null : decode(raw, world);
    }

    public int spawnCount(GameTeam team) {
        int count = 0;
        for (String raw : rawSpawns(team)) {
            if (raw != null && !raw.isBlank()) {
                count++;
            }
        }
        return count;
    }

    /**
     * Adds a spawn into the first free slot (1..4).
     * Returns the assigned 1-based slot index (1..4), or -1 if already 4/4 full.
     */
    public int addSpawn(GameTeam team, Location location) {
        String[] slots = rawSpawns(team);
        for (int i = 0; i < MAX_SPAWNS_PER_TEAM; i++) {
            if (slots[i] == null || slots[i].isBlank()) {
                slots[i] = encode(location);
                return i + 1;
            }
        }
        return -1;
    }

    /** Sets a specific 1-based spawn slot (1..4). */
    public boolean setSpawn(GameTeam team, int slot1Based, Location location) {
        if (slot1Based < 1 || slot1Based > MAX_SPAWNS_PER_TEAM || location == null) {
            return false;
        }
        rawSpawns(team)[slot1Based - 1] = encode(location);
        return true;
    }

    /** Removes a specific 1-based spawn slot (1..4). Returns true if a spawn was removed. */
    public boolean removeSpawn(GameTeam team, int slot1Based) {
        if (slot1Based < 1 || slot1Based > MAX_SPAWNS_PER_TEAM) {
            return false;
        }
        String[] slots = rawSpawns(team);
        boolean existed = slots[slot1Based - 1] != null && !slots[slot1Based - 1].isBlank();
        slots[slot1Based - 1] = null;
        return existed;
    }

    public void clearSpawns(GameTeam team) {
        String[] slots = rawSpawns(team);
        for (int i = 0; i < MAX_SPAWNS_PER_TEAM; i++) {
            slots[i] = null;
        }
    }

    private String[] rawSpawns(GameTeam team) {
        return team == GameTeam.ORANGE ? orangeSpawns : blueSpawns;
    }

    // ------------------------------------------------------------------
    // Per-stage fixed ink color
    // ------------------------------------------------------------------

    /** Raw color spec: null (inherit config.yml), "random", palette id, or "alpha:bravo". */
    public String inkColorSpec() {
        return inkColorSpec;
    }

    public void setInkColorSpec(String spec) {
        this.inkColorSpec = (spec == null || spec.isBlank() || spec.equalsIgnoreCase("default")
                || spec.equalsIgnoreCase("inherit") || spec.equalsIgnoreCase("clear"))
                ? null : spec.trim().toLowerCase(Locale.ROOT);
    }

    /** Fixes one team's color on this stage while keeping (or auto-picking a contrast for) the other team. */
    public InkColor[] setTeamInkColor(GameTeam team, InkColor color) {
        InkColor[] current = parseColorSpec(inkColorSpec);
        InkColor alpha = current != null ? current[0] : null;
        InkColor bravo = current != null ? current[1] : null;
        if (team == GameTeam.ORANGE) {
            alpha = color;
            if (bravo == null || bravo == alpha) {
                bravo = contrastingColorFor(alpha);
            }
        } else {
            bravo = color;
            if (alpha == null || alpha == bravo) {
                alpha = contrastingColorFor(bravo);
            }
        }
        InkPalette matched = matchPalette(alpha, bravo);
        this.inkColorSpec = matched != null ? matched.id() : (alpha.id() + ":" + bravo.id());
        return new InkColor[]{alpha, bravo};
    }

    /** Resolves concrete [alpha, bravo] colors for a match, falling back to global config spec. */
    public static InkColor[] resolveInkColors(String stageSpec, String globalSpec) {
        if (stageSpec != null && !stageSpec.isBlank()) {
            if ("random".equalsIgnoreCase(stageSpec)) {
                InkPalette r = InkPalette.random();
                return new InkColor[]{r.alpha(), r.bravo()};
            }
            InkColor[] parsed = parseColorSpec(stageSpec);
            if (parsed != null) {
                return parsed;
            }
        }
        if (globalSpec != null && !globalSpec.isBlank() && !"random".equalsIgnoreCase(globalSpec)) {
            InkColor[] parsed = parseColorSpec(globalSpec);
            if (parsed != null) {
                return parsed;
            }
        }
        InkPalette r = InkPalette.random();
        return new InkColor[]{r.alpha(), r.bravo()};
    }

    public static InkColor[] parseColorSpec(String spec) {
        if (spec == null || spec.isBlank() || "random".equalsIgnoreCase(spec)) {
            return null;
        }
        InkPalette palette = InkPalette.byId(spec);
        if (palette != null) {
            return new InkColor[]{palette.alpha(), palette.bravo()};
        }
        String[] parts = spec.split("[:/,\\s]+");
        if (parts.length == 2) {
            InkColor a = InkColor.byId(parts[0]);
            InkColor b = InkColor.byId(parts[1]);
            if (a != null && b != null && a != b) {
                return new InkColor[]{a, b};
            }
        }
        return null;
    }

    public String inkColorDisplay() {
        if (inkColorSpec == null || inkColorSpec.isBlank()) {
            return "サーバー既定に従う (config.yml)";
        }
        if ("random".equalsIgnoreCase(inkColorSpec)) {
            return "毎試合ランダム";
        }
        InkColor[] pair = parseColorSpec(inkColorSpec);
        if (pair != null) {
            return pair[0].displayName() + " × " + pair[1].displayName() + " (" + inkColorSpec + ")";
        }
        return inkColorSpec;
    }

    private static InkPalette matchPalette(InkColor alpha, InkColor bravo) {
        for (InkPalette p : InkPalette.values()) {
            if (p.alpha() == alpha && p.bravo() == bravo) {
                return p;
            }
        }
        return null;
    }

    private static InkColor contrastingColorFor(InkColor color) {
        for (InkPalette p : InkPalette.values()) {
            if (p.alpha() == color) {
                return p.bravo();
            }
            if (p.bravo() == color) {
                return p.alpha();
            }
        }
        return color == InkColor.BLUE ? InkColor.YELLOW : InkColor.BLUE;
    }

    // ------------------------------------------------------------------
    // Per-stage spawn landing overrides (range / hover height / preset points)
    // ------------------------------------------------------------------

    public Double landingRadius() {
        return landingRadius;
    }

    public void setLandingRadius(Double radius) {
        this.landingRadius = radius;
    }

    public Double landingHoverHeight() {
        return landingHoverHeight;
    }

    public void setLandingHoverHeight(Double height) {
        this.landingHoverHeight = height;
    }

    public List<Location> landingPoints(GameTeam team) {
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            return List.of();
        }
        List<String> raw = team == GameTeam.ORANGE ? orangeLandings : blueLandings;
        List<Location> out = new ArrayList<>(raw.size());
        for (String v : raw) {
            Location loc = decode(v, world);
            if (loc != null) {
                out.add(loc);
            }
        }
        return out;
    }

    public int landingPointCount(GameTeam team) {
        return (team == GameTeam.ORANGE ? orangeLandings : blueLandings).size();
    }

    public void addLandingPoint(GameTeam team, Location location) {
        (team == GameTeam.ORANGE ? orangeLandings : blueLandings).add(encode(location));
    }

    public void clearLandingPoints(GameTeam team) {
        (team == GameTeam.ORANGE ? orangeLandings : blueLandings).clear();
    }

    // ------------------------------------------------------------------
    // Per-stage Death Zones (instant-kill hazard cuboids)
    // ------------------------------------------------------------------

    public List<DeathZone> deathZones() {
        return Collections.unmodifiableList(deathZones);
    }

    public int deathZoneCount() {
        return deathZones.size();
    }

    public DeathZone addDeathZone(String requestedName, int x1, int y1, int z1, int x2, int y2, int z2) {
        String name = (requestedName == null || requestedName.isBlank())
                ? nextDeathZoneName()
                : requestedName.replace("|", "_").trim();
        DeathZone zone = new DeathZone(name, x1, y1, z1, x2, y2, z2);
        deathZones.add(zone);
        return zone;
    }

    private String nextDeathZoneName() {
        int n = deathZones.size() + 1;
        while (true) {
            String candidate = "zone" + n;
            boolean exists = false;
            for (DeathZone z : deathZones) {
                if (z.name().equalsIgnoreCase(candidate)) {
                    exists = true;
                    break;
                }
            }
            if (!exists) {
                return candidate;
            }
            n++;
        }
    }

    /** Removes a death zone by 1-based index or name. Returns the removed zone, or null. */
    public DeathZone removeDeathZone(String indexOrName) {
        if (indexOrName == null || indexOrName.isBlank()) {
            return null;
        }
        try {
            int idx = Integer.parseInt(indexOrName.trim());
            if (idx >= 1 && idx <= deathZones.size()) {
                return deathZones.remove(idx - 1);
            }
        } catch (NumberFormatException ignored) {
        }
        for (int i = 0; i < deathZones.size(); i++) {
            if (deathZones.get(i).name().equalsIgnoreCase(indexOrName.trim())) {
                return deathZones.remove(i);
            }
        }
        return null;
    }

    /** Removes the first death zone containing block (bx, by, bz). Returns removed zone or null. */
    public DeathZone removeDeathZoneAt(int bx, int by, int bz) {
        for (int i = deathZones.size() - 1; i >= 0; i--) {
            if (deathZones.get(i).containsBlock(bx, by, bz)) {
                return deathZones.remove(i);
            }
        }
        return null;
    }

    public int clearDeathZones() {
        int n = deathZones.size();
        deathZones.clear();
        return n;
    }

    /** Returns the first DeathZone touching the player's location, or null. */
    public DeathZone deathZoneAt(Location feet) {
        if (deathZones.isEmpty() || feet == null) {
            return null;
        }
        for (DeathZone zone : deathZones) {
            if (zone.touchesPlayer(feet)) {
                return zone;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Paintable / Non-paintable block overrides (Paint Wand)
    // ------------------------------------------------------------------

    public boolean markPaintable(int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        unpaintableBlocks.remove(pos);
        return paintableBlocks.add(pos);
    }

    public boolean markUnpaintable(int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        paintableBlocks.remove(pos);
        return unpaintableBlocks.add(pos);
    }

    /** Removes any paintable/unpaintable selection on (x, y, z). Returns removed kind label or null. */
    public String clearBlockMark(int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        if (paintableBlocks.remove(pos)) {
            return "塗れる指定";
        }
        if (unpaintableBlocks.remove(pos)) {
            return "塗れない指定";
        }
        return null;
    }

    public void clearAllPaintMarks() {
        paintableBlocks.clear();
        unpaintableBlocks.clear();
    }

    public boolean isPaintableBlock(int x, int y, int z) {
        return paintableBlocks.contains(new BlockPos(x, y, z));
    }

    public boolean isUnpaintableBlock(int x, int y, int z) {
        return unpaintableBlocks.contains(new BlockPos(x, y, z));
    }

    public Set<BlockPos> paintableBlocks() {
        return Collections.unmodifiableSet(paintableBlocks);
    }

    public Set<BlockPos> unpaintableBlocks() {
        return Collections.unmodifiableSet(unpaintableBlocks);
    }

    public boolean onlySelectedPaintable() {
        return onlySelectedPaintable;
    }

    public void setOnlySelectedPaintable(boolean onlySelectedPaintable) {
        this.onlySelectedPaintable = onlySelectedPaintable;
    }

    public void save(ConfigurationSection section) {
        section.set("world", worldName);
        section.set("region", regionId);
        section.set("floor-y", floorY);
        section.set("ink-color", inkColorSpec);
        section.set("spawns.orange", serializeSpawnSlots(orangeSpawns));
        section.set("spawns.blue", serializeSpawnSlots(blueSpawns));
        if (landingRadius != null || landingHoverHeight != null
                || !orangeLandings.isEmpty() || !blueLandings.isEmpty()) {
            section.set("spawn-landing.radius", landingRadius);
            section.set("spawn-landing.hover-height", landingHoverHeight);
            section.set("spawn-landing.orange", orangeLandings.isEmpty() ? null : new ArrayList<>(orangeLandings));
            section.set("spawn-landing.blue", blueLandings.isEmpty() ? null : new ArrayList<>(blueLandings));
        } else {
            section.set("spawn-landing", null);
        }
        if (!deathZones.isEmpty()) {
            List<String> dzList = new ArrayList<>(deathZones.size());
            for (DeathZone dz : deathZones) {
                dzList.add(dz.encode());
            }
            section.set("death-zones", dzList);
        } else {
            section.set("death-zones", null);
        }
        if (onlySelectedPaintable || !paintableBlocks.isEmpty() || !unpaintableBlocks.isEmpty()) {
            section.set("paint-rules.only-selected", onlySelectedPaintable);
            List<String> pList = new ArrayList<>(paintableBlocks.size());
            for (BlockPos pos : paintableBlocks) {
                pList.add(pos.encode());
            }
            List<String> uList = new ArrayList<>(unpaintableBlocks.size());
            for (BlockPos pos : unpaintableBlocks) {
                uList.add(pos.encode());
            }
            section.set("paint-rules.paintable", pList);
            section.set("paint-rules.unpaintable", uList);
        } else {
            section.set("paint-rules", null);
        }
        section.set("rule-zone-radius", ruleZoneRadius);
        if (!rulePoints.isEmpty()) {
            for (java.util.Map.Entry<String, String> e : rulePoints.entrySet()) {
                section.set("rule-points." + e.getKey(), e.getValue());
            }
        } else {
            section.set("rule-points", null);
        }
    }

    public Location rulePoint(String key) {
        if (key == null) return null;
        String raw = rulePoints.get(key.toLowerCase(Locale.ROOT));
        World w = Bukkit.getWorld(worldName);
        return w == null ? null : decode(raw, w);
    }

    public void setRulePoint(String key, Location loc) {
        if (key == null) return;
        String k = key.toLowerCase(Locale.ROOT);
        if (loc == null) {
            rulePoints.remove(k);
        } else {
            rulePoints.put(k, encode(loc));
        }
    }

    public void clearRulePoints() {
        rulePoints.clear();
        ruleZoneRadius = null;
    }

    public java.util.Map<String, String> rulePoints() {
        return Collections.unmodifiableMap(rulePoints);
    }

    public Double ruleZoneRadius() {
        return ruleZoneRadius;
    }

    public void setRuleZoneRadius(Double radius) {
        this.ruleZoneRadius = radius;
    }

    private static List<String> serializeSpawnSlots(String[] slots) {
        int last = -1;
        for (int i = MAX_SPAWNS_PER_TEAM - 1; i >= 0; i--) {
            if (slots[i] != null && !slots[i].isBlank()) {
                last = i;
                break;
            }
        }
        List<String> out = new ArrayList<>(last + 1);
        for (int i = 0; i <= last; i++) {
            out.add(slots[i] == null ? "" : slots[i]);
        }
        return out;
    }

    private static void loadSpawnSlots(List<String> list, String[] target) {
        int lim = Math.min(MAX_SPAWNS_PER_TEAM, list.size());
        for (int i = 0; i < lim; i++) {
            String v = list.get(i);
            target[i] = (v == null || v.isBlank()) ? null : v;
        }
    }

    public static Stage load(String name, ConfigurationSection section) {
        String world = section.getString("world", "");
        String region = section.getString("region", name);
        Integer floor = section.isInt("floor-y") ? section.getInt("floor-y") : null;
        Stage stage = new Stage(name, world, region, floor);
        stage.setInkColorSpec(section.getString("ink-color", null));
        loadSpawnSlots(section.getStringList("spawns.orange"), stage.orangeSpawns);
        loadSpawnSlots(section.getStringList("spawns.blue"), stage.blueSpawns);
        if (section.isDouble("spawn-landing.radius") || section.isInt("spawn-landing.radius")) {
            stage.landingRadius = section.getDouble("spawn-landing.radius");
        }
        if (section.isDouble("spawn-landing.hover-height") || section.isInt("spawn-landing.hover-height")) {
            stage.landingHoverHeight = section.getDouble("spawn-landing.hover-height");
        }
        stage.orangeLandings.addAll(section.getStringList("spawn-landing.orange"));
        stage.blueLandings.addAll(section.getStringList("spawn-landing.blue"));
        for (String raw : section.getStringList("death-zones")) {
            DeathZone dz = DeathZone.decode(raw);
            if (dz != null) {
                stage.deathZones.add(dz);
            }
        }
        stage.onlySelectedPaintable = section.getBoolean("paint-rules.only-selected", false);
        for (String raw : section.getStringList("paint-rules.paintable")) {
            BlockPos pos = BlockPos.decode(raw);
            if (pos != null) {
                stage.paintableBlocks.add(pos);
            }
        }
        for (String raw : section.getStringList("paint-rules.unpaintable")) {
            BlockPos pos = BlockPos.decode(raw);
            if (pos != null) {
                stage.unpaintableBlocks.add(pos);
            }
        }
        if (section.isDouble("rule-zone-radius") || section.isInt("rule-zone-radius")) {
            stage.ruleZoneRadius = section.getDouble("rule-zone-radius");
        }
        ConfigurationSection rp = section.getConfigurationSection("rule-points");
        if (rp != null) {
            for (String key : rp.getKeys(false)) {
                String val = rp.getString(key);
                if (val != null && !val.isBlank()) {
                    stage.rulePoints.put(key.toLowerCase(Locale.ROOT), val);
                }
            }
        }
        return stage;
    }

    /** Serialises a location as "x,y,z,yaw,pitch" (the world is stored on the stage). */
    public static String encode(Location location) {
        return String.format(Locale.ROOT, "%.3f,%.3f,%.3f,%.1f,%.1f",
                location.getX(), location.getY(), location.getZ(),
                location.getYaw(), location.getPitch());
    }

    public static Location decode(String raw, World world) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String[] parts = raw.split(",");
        if (parts.length < 3) {
            return null;
        }
        try {
            double x = Double.parseDouble(parts[0].trim());
            double y = Double.parseDouble(parts[1].trim());
            double z = Double.parseDouble(parts[2].trim());
            float yaw = parts.length > 3 ? Float.parseFloat(parts[3].trim()) : 0f;
            float pitch = parts.length > 4 ? Float.parseFloat(parts[4].trim()) : 0f;
            return new Location(world, x, y, z, yaw, pitch);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
