package jp.splatoon;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Stage Recon Mode (ステージさんぽ): lets players solo-explore any registered WorldGuard stage,
 * practice painting routes, and inspect rule objectives without starting a match.
 * Every painted block is recorded and cleanly restored when recon ends or on shutdown.
 */
public final class ReconManager {

    private static final class ReconSession {
        final String stageName;
        final Location returnLocation;
        final InkColor color;
        long lastShotAt;

        ReconSession(String stageName, Location returnLocation, InkColor color) {
            this.stageName = stageName;
            this.returnLocation = returnLocation;
            this.color = color;
        }
    }

    private final SplatoonPlugin plugin;
    private final Map<UUID, ReconSession> sessions = new LinkedHashMap<>();
    private final Map<String, Map<Stage.BlockPos, BlockData>> paintedByStage = new HashMap<>();
    private final Set<UUID> boostedWalk = new java.util.HashSet<>();

    public ReconManager(SplatoonPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean isInRecon(Player player) {
        return player != null && sessions.containsKey(player.getUniqueId());
    }

    public boolean startRecon(Player player, String stageNameArg) {
        if (player == null || !player.isOnline()) {
            return false;
        }
        if (plugin.games().isPlaying(player)) {
            player.sendMessage(Text.error("試合中はさんぽモードに入れません。"));
            return false;
        }
        if (plugin.games().isQueued(player)) {
            plugin.games().leave(player);
        }
        Stage stage = (stageNameArg == null || stageNameArg.isBlank())
                ? plugin.stages().selected()
                : plugin.stages().get(stageNameArg);
        if (stage == null) {
            player.sendMessage(Text.error(stageNameArg == null
                    ? "選択中のステージがありません。/splatoon sanpo <ステージ名> で指定してください。"
                    : "ステージ '" + stageNameArg + "' は見つかりません。"));
            return false;
        }
        Match active = plugin.games().active();
        if (active != null && plugin.arena().stage() != null
                && plugin.arena().stage().name().equalsIgnoreCase(stage.name())) {
            player.sendMessage(Text.error("そのステージでは現在試合が進行中です。終了後にお試しください。"));
            return false;
        }
        World world = Bukkit.getWorld(stage.worldName());
        ProtectedRegion region = world == null ? null : plugin.stages().region(world, stage.regionId());
        if (world == null || region == null) {
            player.sendMessage(Text.error("ステージ '" + stage.name() + "' のワールドまたはリージョンが見つかりません。"));
            return false;
        }

        if (isInRecon(player)) {
            leaveRecon(player, false);
        }

        Location returnLoc = player.getLocation().clone();
        java.util.List<Location> orangeSpawns = stage.spawns(GameTeam.ORANGE);
        Location spawn = orangeSpawns.isEmpty() ? null : orangeSpawns.get(0);
        if (spawn == null) {
            BlockVector3 min = region.getMinimumPoint();
            BlockVector3 max = region.getMaximumPoint();
            int cx = (min.x() + max.x()) / 2;
            int cz = (min.z() + max.z()) / 2;
            int cy = world.getHighestBlockYAt(cx, cz) + 1;
            spawn = new Location(world, cx + 0.5, cy, cz + 0.5);
        }

        InkColor[] palette = InkColor.values();
        InkColor color = palette[Math.floorMod(player.getUniqueId().hashCode(), palette.length)];
        sessions.put(player.getUniqueId(), new ReconSession(stage.name(), returnLoc, color));

        player.teleport(spawn);
        equipReconWeapon(player);
        player.playSound(spawn, Sound.ENTITY_ENDERMAN_TELEPORT, 0.7f, 1.35f);
        player.sendMessage(Text.success("ステージ「" + stage.name() + "」のさんぽを開始しました！"));
        player.sendMessage(Text.info("自由に移動・試し塗りができます。終了するには /splatoon sanpo leave（または /spl leave）を実行してください。"));
        player.sendMessage(Component.text("対応ギミック: ", NamedTextColor.GRAY)
                .append(Component.text("エリア=" + (stage.rulePoint("zone") != null ? "設定済" : "自動")
                        + " / ヤグラ=" + (stage.rulePoint("tower_start") != null ? "設定済" : "自動")
                        + " / ホコ=" + (stage.rulePoint("hoko_start") != null ? "設定済" : "自動")
                        + " / アサリ=" + (stage.rulePoint("clam_orange") != null ? "設定済" : "自動"),
                        NamedTextColor.AQUA)));
        return true;
    }

    public boolean leaveRecon(Player player, boolean teleport) {
        if (player == null) {
            return false;
        }
        ReconSession session = sessions.remove(player.getUniqueId());
        if (session == null) {
            return false;
        }
        if (boostedWalk.remove(player.getUniqueId()) && player.isOnline()) {
            player.setWalkSpeed(0.2f);
        }
        removeReconWeapon(player);

        // Restore stage painted blocks if nobody else is exploring this stage
        boolean othersOnStage = false;
        for (ReconSession other : sessions.values()) {
            if (other.stageName.equalsIgnoreCase(session.stageName)) {
                othersOnStage = true;
                break;
            }
        }
        if (!othersOnStage) {
            restoreStageBlocks(session.stageName);
        }

        if (teleport && player.isOnline()) {
            Location dest = plugin.settings().lobby() != null
                    ? plugin.settings().lobby()
                    : session.returnLocation;
            if (dest != null) {
                player.teleport(dest);
            }
            plugin.giveHubItemsOnJoin(player);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.1f);
            player.sendMessage(Text.info("さんぽを終了し、元の場所に戻りました。"));
        }
        return true;
    }

    private void equipReconWeapon(Player player) {
        removeReconWeapon(player);
        WeaponType weapon = plugin.loadouts().loadout(player).weapon();
        ItemStack item = plugin.weapons().create(weapon, GameTeam.ORANGE);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("[さんぽ] " + weapon.displayName(),
                        NamedTextColor.GREEN, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.getPersistentDataContainer().set(plugin.lobbyWeaponKey(), PersistentDataType.BYTE, (byte) 2);
        item.setItemMeta(meta);
        PlayerInventory inv = player.getInventory();
        if (inv.getItemInMainHand().getType() == Material.AIR) {
            inv.setItemInMainHand(item);
        } else {
            inv.addItem(item);
        }
    }

    private void removeReconWeapon(Player player) {
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (isReconWeapon(stack)) {
                inv.setItem(i, null);
            }
        }
    }

    public boolean isReconWeapon(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        Byte tag = item.getItemMeta().getPersistentDataContainer()
                .get(plugin.lobbyWeaponKey(), PersistentDataType.BYTE);
        return tag != null && tag == (byte) 2;
    }

    public void fireReconShot(Player player) {
        ReconSession session = sessions.get(player.getUniqueId());
        if (session == null || player.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        Stage stage = plugin.stages().get(session.stageName);
        if (stage == null) return;
        World world = Bukkit.getWorld(stage.worldName());
        ProtectedRegion region = world == null ? null : plugin.stages().region(world, stage.regionId());
        if (world == null || region == null || !player.getWorld().equals(world)) {
            return;
        }
        WeaponType weapon = plugin.loadouts().loadout(player).weapon();
        long now = System.currentTimeMillis();
        long cooldown = Math.max(110L, Math.min(450L, weapon.cooldownMs()));
        if (now - session.lastShotAt < cooldown) {
            return;
        }
        session.lastShotAt = now;

        double range = weapon.range() > 0
                ? Math.max(7.5, Math.min(24.0, weapon.range() * 0.6))
                : Math.max(4.5, Math.min(9.0, weapon.lineLength() * 0.7));
        double paintRadius = Math.max(0.9, Math.min(1.8, weapon.paintRadius() * 0.65));

        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection().clone().normalize();
        RayTraceResult hit = world.rayTraceBlocks(eye, dir, range, FluidCollisionMode.NEVER, true);
        Vector end = (hit != null && hit.getHitPosition() != null)
                ? hit.getHitPosition()
                : eye.toVector().add(dir.clone().multiply(range));

        Particle.DustOptions dust = new Particle.DustOptions(session.color.bukkitColor(), 1.0f);
        double len = eye.toVector().distance(end);
        for (double d = 0.6; d < len; d += 0.8) {
            world.spawnParticle(Particle.DUST, eye.clone().add(dir.clone().multiply(d)), 1, 0.02, 0.02, 0.02, 0, dust);
        }
        world.playSound(eye, Sound.ITEM_TRIDENT_THROW, 0.35f, 1.55f);

        Block target = (hit != null && hit.getHitBlock() != null)
                ? hit.getHitBlock()
                : end.toLocation(world).getBlock();
        int painted = paintReconArea(stage, region, target, session.color, paintRadius);
        if (painted == 0) {
            for (int dy = 1; dy <= 3; dy++) {
                painted = paintReconArea(stage, region, target.getRelative(0, -dy, 0), session.color, paintRadius);
                if (painted > 0) break;
            }
        }
        if (painted > 0) {
            Location impact = end.toLocation(world);
            world.spawnParticle(Particle.BLOCK, impact, 8, 0.4, 0.25, 0.4, 0, session.color.inkBlock());
            world.playSound(impact, Sound.BLOCK_SLIME_BLOCK_PLACE, 0.4f, 1.6f);
        }
    }

    private int paintReconArea(Stage stage, ProtectedRegion region, Block center, InkColor color, double radius) {
        if (center == null || center.getWorld() == null) return 0;
        World world = center.getWorld();
        Map<Stage.BlockPos, BlockData> originals =
                paintedByStage.computeIfAbsent(stage.name().toLowerCase(java.util.Locale.ROOT), k -> new LinkedHashMap<>());
        int box = (int) Math.ceil(radius) + 1;
        double rSq = radius * radius;
        int bx = center.getX(), by = center.getY(), bz = center.getZ();
        int changed = 0;

        for (int x = bx - box; x <= bx + box; x++) {
            for (int y = by - box; y <= by + box; y++) {
                for (int z = bz - box; z <= bz + box; z++) {
                    double dx = x - bx, dy = y - by, dz = z - bz;
                    if (dx * dx + dy * dy + dz * dz > rSq) continue;
                    if (!region.contains(x, y, z)) continue;
                    Block b = world.getBlockAt(x, y, z);
                    if (!b.getType().isSolid() || Arena.isNeverPaintable(b.getType())) continue;
                    Stage.BlockPos bp = new Stage.BlockPos(x, y, z);
                    if (stage.unpaintableBlocks().contains(bp)) continue;
                    if (stage.onlySelectedPaintable() && !stage.paintableBlocks().contains(bp)) continue;

                    BlockData orig = originals.get(bp);
                    if (orig == null) {
                        orig = b.getBlockData();
                        originals.put(bp, orig);
                    }
                    b.setBlockData(color.inkBlockFor(orig), false);
                    changed++;
                }
            }
        }
        return changed;
    }

    public void tick() {
        if (sessions.isEmpty()) return;
        for (UUID uuid : new java.util.ArrayList<>(sessions.keySet())) {
            Player player = Bukkit.getPlayer(uuid);
            if (player == null || !player.isOnline()) {
                leaveRecon(player, false);
                sessions.remove(uuid);
                continue;
            }
            if (plugin.games().isPlaying(player)) {
                leaveRecon(player, false);
                continue;
            }
            ItemStack main = player.getInventory().getItemInMainHand();
            boolean firing = isReconWeapon(main) && player.isHandRaised() && !player.isSneaking();
            if (firing) {
                fireReconShot(player);
                if (boostedWalk.add(uuid) || Math.abs(player.getWalkSpeed() - 1.0f) > 0.002f) {
                    player.setWalkSpeed(1.0f);
                }
            } else if (boostedWalk.remove(uuid)) {
                player.setWalkSpeed(0.2f);
            }
        }
    }

    private void restoreStageBlocks(String stageName) {
        Map<Stage.BlockPos, BlockData> map = paintedByStage.remove(stageName.toLowerCase(java.util.Locale.ROOT));
        if (map == null || map.isEmpty()) return;
        Stage stage = plugin.stages().get(stageName);
        World world = stage == null ? null : Bukkit.getWorld(stage.worldName());
        if (world != null) {
            for (Map.Entry<Stage.BlockPos, BlockData> e : map.entrySet()) {
                Stage.BlockPos bp = e.getKey();
                world.getBlockAt(bp.x(), bp.y(), bp.z()).setBlockData(e.getValue(), false);
            }
        }
    }

    public void handleQuit(Player player) {
        leaveRecon(player, false);
    }

    public void shutdown() {
        for (UUID uuid : new java.util.ArrayList<>(sessions.keySet())) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                leaveRecon(p, false);
            }
        }
        sessions.clear();
        for (String stageKey : new java.util.ArrayList<>(paintedByStage.keySet())) {
            restoreStageBlocks(stageKey);
        }
        paintedByStage.clear();
    }
}
