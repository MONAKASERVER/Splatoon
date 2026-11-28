package jp.splatoon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffectType;

import java.awt.Color;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Real-time Splatoon tactical map rendered onto a vanilla {@code FILLED_MAP}
 * (supported natively on both Java Edition and Bedrock Edition via GeyserMC).
 *
 * <p>Displays live Orange/Blue turf coverage, team spawns, active teammates,
 * team Squid Beakons, active Super Jump landing rings, and marked enemies.
 * Clicking with the map opens the cross-platform Super Jump target selector.</p>
 */
public final class TacticalMapRenderer extends MapRenderer {

    private static final Color BG_DARK = new Color(26, 30, 38);
    private static final Color WALL_SLATE = new Color(46, 52, 64);
    private static final Color FLOOR_LIGHT = new Color(188, 192, 200);
    private static final Color FLOOR_GRID = new Color(170, 174, 182);
    private static final Color INK_ORANGE = new Color(242, 124, 24);
    private static final Color INK_BLUE = new Color(42, 164, 242);
    private static final Color ALLY_LIME = new Color(76, 236, 98);
    private static final Color BEAKON_GOLD = new Color(255, 224, 52);
    private static final Color ENEMY_RED = new Color(236, 54, 62);
    private static final Color MARKER_RING = new Color(255, 248, 140);
    private static final Color WHITE = new Color(255, 255, 255);
    private static final Color BLACK = new Color(16, 18, 22);

    private static final int MAP_X0 = 4;
    private static final int MAP_Y0 = 14;
    private static final int MAP_W = 120;
    private static final int MAP_H = 110;
    private static final long REDRAW_INTERVAL_MS = 250L;

    private final SplatoonPlugin plugin;
    private final Match match;
    private final Arena arena;
    private final Map<UUID, Long> lastRenderAt = new HashMap<>();

    public TacticalMapRenderer(SplatoonPlugin plugin, Match match, Arena arena) {
        super(true);
        this.plugin = plugin;
        this.match = match;
        this.arena = arena;
    }

    /** Creates the match-bound FILLED_MAP item given in hotbar slot 3 (4th slot). */
    public static ItemStack createMapItem(SplatoonPlugin plugin, Match match, Arena arena) {
        ItemStack item = new ItemStack(Material.FILLED_MAP);
        MapMeta meta = (MapMeta) item.getItemMeta();
        World world = arena.world() != null ? arena.world() : Bukkit.getWorlds().getFirst();
        MapView view = Bukkit.createMap(world);
        view.setTrackingPosition(false);
        view.setUnlimitedTracking(false);
        view.setLocked(true);
        for (MapRenderer r : List.copyOf(view.getRenderers())) {
            view.removeRenderer(r);
        }
        view.addRenderer(new TacticalMapRenderer(plugin, match, arena));
        meta.setMapView(view);
        meta.displayName(Component.text("戦況マップ", NamedTextColor.AQUA, TextDecoration.BOLD)
                .append(Component.text(" [クリックでジャンプ]", NamedTextColor.YELLOW))
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("ステージの塗り状況・味方・ビーコンを表示", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("右/左クリックで味方・ビーコン・自陣へスーパージャンプ！", NamedTextColor.GREEN)
                        .decoration(TextDecoration.ITALIC, false)));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        meta.getPersistentDataContainer().set(plugin.tacticalMapKey(), PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public static boolean isTacticalMap(SplatoonPlugin plugin, ItemStack item) {
        if (item == null || item.getType() != Material.FILLED_MAP || item.getItemMeta() == null) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer()
                .has(plugin.tacticalMapKey(), PersistentDataType.BYTE);
    }

    @Override
    public void render(MapView map, MapCanvas canvas, Player viewer) {
        if (viewer == null || match.isCleaned() || !arena.isBuilt()) {
            return;
        }
        PlayerSession viewerSession = match.session(viewer);
        if (viewerSession == null) {
            return;
        }
        long now = System.currentTimeMillis();
        Long prev = lastRenderAt.get(viewer.getUniqueId());
        if (prev != null && now - prev < REDRAW_INTERVAL_MS) {
            return;
        }
        lastRenderAt.put(viewer.getUniqueId(), now);

        Color alphaCol = GameTeam.ORANGE.mapColor();
        Color bravoCol = GameTeam.BLUE.mapColor();

        // 1. Background fill
        fillRect(canvas, 0, 0, 128, 128, BG_DARK);

        // 2. Top Turf War live percentage bar (y = 2..10, x = 4..123)
        drawTurfBar(canvas, alphaCol, bravoCol);

        // 3. Aspect-ratio-preserving stage bounds inside MAP_X0..MAP_X0+MAP_W, MAP_Y0..MAP_Y0+MAP_H
        int spanX = Math.max(1, arena.maxX() - arena.minX() + 1);
        int spanZ = Math.max(1, arena.maxZ() - arena.minZ() + 1);
        double scale = Math.min((double) MAP_W / spanX, (double) MAP_H / spanZ);
        int drawW = Math.max(1, (int) Math.round(spanX * scale));
        int drawH = Math.max(1, (int) Math.round(spanZ * scale));
        int offX = MAP_X0 + (MAP_W - drawW) / 2;
        int offY = MAP_Y0 + (MAP_H - drawH) / 2;

        // Subtle border around stage viewport
        fillRect(canvas, Math.max(0, offX - 1), Math.max(12, offY - 1), drawW + 2, drawH + 2, BLACK);

        for (int py = 0; py < drawH; py++) {
            int wz = arena.minZ() + Math.min(spanZ - 1, (int) Math.floor(py / scale));
            for (int px = 0; px < drawW; px++) {
                int wx = arena.minX() + Math.min(spanX - 1, (int) Math.floor(px / scale));
                byte cell = arena.mapCell(wx, wz);
                Color col = switch (cell) {
                    case 2 -> alphaCol;
                    case 3 -> bravoCol;
                    case 1 -> ((wx & 3) == 0 || (wz & 3) == 0) ? FLOOR_GRID : FLOOR_LIGHT;
                    default -> WALL_SLATE;
                };
                setPx(canvas, offX + px, offY + py, col);
            }
        }

        // 4. Team spawn pads
        drawSpawnMarker(canvas, arena.spawn(GameTeam.ORANGE), alphaCol, offX, offY, scale);
        drawSpawnMarker(canvas, arena.spawn(GameTeam.BLUE), bravoCol, offX, offY, scale);

        // 5. Team Squid Beakons (pulsing gold cross)
        boolean pulse = ((now / 350L) & 1L) == 0L;
        for (Match.Beakon beakon : match.beakons(viewerSession.team)) {
            int bx = toMapX(beakon.location().getX(), offX, scale);
            int by = toMapY(beakon.location().getZ(), offY, scale);
            Color bCol = pulse ? BEAKON_GOLD : WHITE;
            drawCross(canvas, bx, by, bCol, BLACK);
        }

        // 6. Active Super Jump landing rings visible to this player
        for (Location landing : match.visibleJumpMarkers(viewerSession)) {
            int lx = toMapX(landing.getX(), offX, scale);
            int ly = toMapY(landing.getZ(), offY, scale);
            drawRing(canvas, lx, ly, pulse ? 4 : 3, MARKER_RING);
        }

        // 7. Marked/glowing enemies (red diamonds)
        for (PlayerSession other : match.sessions().values()) {
            if (other.team == viewerSession.team || !other.alive || !other.player.isOnline()) {
                continue;
            }
            if (!other.player.hasPotionEffect(PotionEffectType.GLOWING)) {
                continue;
            }
            Location loc = other.player.getLocation();
            int ex = toMapX(loc.getX(), offX, scale);
            int ey = toMapY(loc.getZ(), offY, scale);
            drawDiamond(canvas, ex, ey, ENEMY_RED, BLACK);
        }

        // 8. Alive teammates (bright lime circles with dark rim)
        for (PlayerSession ally : match.sessions().values()) {
            if (ally.team != viewerSession.team || ally.uuid.equals(viewer.getUniqueId())
                    || !ally.alive || !ally.player.isOnline()) {
                continue;
            }
            Location loc = ally.player.getLocation();
            int ax = toMapX(loc.getX(), offX, scale);
            int ay = toMapY(loc.getZ(), offY, scale);
            drawDot(canvas, ax, ay, ALLY_LIME, BLACK);
        }

        // 9. Self marker (white diamond + facing arrow tip)
        if (viewerSession.alive) {
            Location selfLoc = viewer.getLocation();
            int sx = toMapX(selfLoc.getX(), offX, scale);
            int sy = toMapY(selfLoc.getZ(), offY, scale);
            drawDiamond(canvas, sx, sy, WHITE, BLACK);
            double rad = Math.toRadians(selfLoc.getYaw());
            int dx = (int) Math.round(-Math.sin(rad) * 3.0);
            int dy = (int) Math.round(Math.cos(rad) * 3.0);
            setPx(canvas, sx + dx, sy + dy, viewerSession.team.mapColor());
        }
    }

    private void drawTurfBar(MapCanvas canvas, Color alphaCol, Color bravoCol) {
        int barX = 4;
        int barY = 3;
        int barW = 120;
        int barH = 7;
        fillRect(canvas, barX - 1, barY - 1, barW + 2, barH + 2, BLACK);
        fillRect(canvas, barX, barY, barW, barH, WALL_SLATE);

        double orange = arena.percent(GameTeam.ORANGE);
        double blue = arena.percent(GameTeam.BLUE);
        double sum = orange + blue;
        if (sum > 0.01) {
            int orangeW = (int) Math.round(barW * (orange / 100.0));
            int blueW = (int) Math.round(barW * (blue / 100.0));
            if (orangeW + blueW > barW) {
                orangeW = (int) Math.round(barW * (orange / sum));
                blueW = barW - orangeW;
            }
            if (orangeW > 0) {
                fillRect(canvas, barX, barY, orangeW, barH, alphaCol);
            }
            if (blueW > 0) {
                fillRect(canvas, barX + barW - blueW, barY, blueW, barH, bravoCol);
            }
        }
        // Center divider tick
        fillRect(canvas, barX + barW / 2, barY, 1, barH, WHITE);
    }

    private void drawSpawnMarker(MapCanvas canvas, Location loc, Color color, int offX, int offY, double scale) {
        if (loc == null) return;
        int x = toMapX(loc.getX(), offX, scale);
        int y = toMapY(loc.getZ(), offY, scale);
        fillRect(canvas, x - 2, y - 2, 5, 5, WHITE);
        fillRect(canvas, x - 1, y - 1, 3, 3, color);
    }

    private int toMapX(double worldX, int offX, double scale) {
        return Math.max(2, Math.min(125, offX + (int) Math.round((worldX - arena.minX()) * scale)));
    }

    private int toMapY(double worldZ, int offY, double scale) {
        return Math.max(13, Math.min(125, offY + (int) Math.round((worldZ - arena.minZ()) * scale)));
    }

    private static void drawDot(MapCanvas canvas, int cx, int cy, Color fill, Color rim) {
        fillRect(canvas, cx - 2, cy - 1, 5, 3, rim);
        fillRect(canvas, cx - 1, cy - 2, 3, 5, rim);
        fillRect(canvas, cx - 1, cy - 1, 3, 3, fill);
    }

    private static void drawDiamond(MapCanvas canvas, int cx, int cy, Color fill, Color rim) {
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                int m = Math.abs(dx) + Math.abs(dy);
                if (m == 2) {
                    setPx(canvas, cx + dx, cy + dy, rim);
                } else if (m <= 1) {
                    setPx(canvas, cx + dx, cy + dy, fill);
                }
            }
        }
    }

    private static void drawCross(MapCanvas canvas, int cx, int cy, Color fill, Color rim) {
        fillRect(canvas, cx - 3, cy - 1, 7, 3, rim);
        fillRect(canvas, cx - 1, cy - 3, 3, 7, rim);
        fillRect(canvas, cx - 2, cy, 5, 1, fill);
        fillRect(canvas, cx, cy - 2, 1, 5, fill);
    }

    private static void drawRing(MapCanvas canvas, int cx, int cy, int r, Color color) {
        for (int dy = -r; dy <= r; dy++) {
            for (int dx = -r; dx <= r; dx++) {
                double d = Math.hypot(dx, dy);
                if (d >= r - 0.6 && d <= r + 0.5) {
                    setPx(canvas, cx + dx, cy + dy, color);
                }
            }
        }
    }

    private static void fillRect(MapCanvas canvas, int x0, int y0, int w, int h, Color color) {
        for (int y = y0; y < y0 + h; y++) {
            for (int x = x0; x < x0 + w; x++) {
                setPx(canvas, x, y, color);
            }
        }
    }

    private static void setPx(MapCanvas canvas, int x, int y, Color color) {
        if (x >= 0 && x < 128 && y >= 0 && y < 128) {
            canvas.setPixelColor(x, y, color);
        }
    }
}
