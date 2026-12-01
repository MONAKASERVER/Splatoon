package jp.splatoon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Splatoon 3-style Battle Result & History GUI (54-slot Chest GUI for JE & BE):
 * <ul>
 *   <li><b>Page 1 (Scoreboard)</b>: Match header, team % bar, WIN! team rows & LOSE... team rows
 *       with actual weapon icons, paint points, kills, assists, deaths, and specials.</li>
 *   <li><b>Page 2 (Awards & Gear)</b>: Earned Gold/Silver awards (up to 3), Splashtag nameplate,
 *       and used Weapon + Head / Clothing / Shoes gear cards.</li>
 *   <li><b>Page 3 (Battle History)</b>: Up to 20 recent matches per player (WIN / LOSE / DRAW),
 *       clickable anytime via {@code /spl results} to re-open Page 1 & Page 2.</li>
 * </ul>
 */
public final class MatchResultGui {

    private static final int MAX_HISTORY = 20;
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm");

    public record AwardEntry(String label, boolean gold) {}

    public record PlayerRow(
            UUID uuid,
            String name,
            GameTeam team,
            WeaponType weapon,
            int paint,
            int kills,
            int assists,
            int deaths,
            int specials,
            List<AwardEntry> awards,
            long bonusGeso,
            GearAbility headMain,
            GearAbility clothingMain,
            GearAbility shoesMain,
            List<GearAbility> subAbilities
    ) {}

    public record MatchSnapshot(
            String timestamp,
            String stageName,
            String modeName,
            RuleType rule,
            String alphaName,
            String bravoName,
            double alphaPercent,
            double bravoPercent,
            GameTeam winnerTeam, // null = draw
            List<PlayerRow> rows
    ) {
        public PlayerRow rowOf(UUID uuid) {
            for (PlayerRow r : rows) {
                if (r.uuid().equals(uuid)) return r;
            }
            return null;
        }
    }

    private enum Page { SCOREBOARD, AWARDS, HISTORY }

    private static final class Holder implements InventoryHolder {
        final UUID viewer;
        final Page page;
        final MatchSnapshot snapshot;
        Inventory inventory;

        Holder(UUID viewer, Page page, MatchSnapshot snapshot) {
            this.viewer = viewer;
            this.page = page;
            this.snapshot = snapshot;
        }

        @Override
        public Inventory getInventory() { return inventory; }
    }

    private final SplatoonPlugin plugin;
    private final Map<UUID, Deque<MatchSnapshot>> history = new HashMap<>();

    public MatchResultGui(SplatoonPlugin plugin) {
        this.plugin = plugin;
    }

    /** Records a completed match snapshot for all participants and opens Page 1 after a short delay. */
    public void recordMatch(MatchSnapshot snapshot, boolean autoOpen) {
        if (snapshot == null) return;
        for (PlayerRow row : snapshot.rows()) {
            Deque<MatchSnapshot> deque = history.computeIfAbsent(row.uuid(), k -> new ArrayDeque<>());
            deque.addFirst(snapshot);
            while (deque.size() > MAX_HISTORY) {
                deque.removeLast();
            }
            if (autoOpen) {
                UUID uid = row.uuid();
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    Player p = Bukkit.getPlayer(uid);
                    if (p != null && p.isOnline()) {
                        openScoreboard(p, snapshot);
                    }
                }, 50L);
            }
        }
    }

    public void openLatest(Player player) {
        Deque<MatchSnapshot> deque = history.get(player.getUniqueId());
        if (deque == null || deque.isEmpty()) {
            player.sendMessage(Text.info("まだ最近のバトル履歴がありません。試合をプレイすると表示されます！"));
            return;
        }
        openScoreboard(player, deque.peekFirst());
    }

    public void openHistory(Player player) {
        Deque<MatchSnapshot> deque = history.get(player.getUniqueId());
        if (deque == null || deque.isEmpty()) {
            player.sendMessage(Text.info("まだ最近のバトル履歴がありません。"));
            return;
        }
        int totalW = 0, totalL = 0;
        for (MatchSnapshot snap : deque) {
            PlayerRow me = snap.rowOf(player.getUniqueId());
            if (me == null || snap.winnerTeam() == null) continue;
            if (isRowWinner(snap, me)) totalW++;
            else totalL++;
        }

        Holder holder = new Holder(player.getUniqueId(), Page.HISTORY, deque.peekFirst());
        Inventory inv = Bukkit.createInventory(holder, 54,
                Component.text("最近のバトル  WIN " + totalW + " / LOSE " + totalL,
                        NamedTextColor.YELLOW, TextDecoration.BOLD));
        holder.inventory = inv;

        // Top summary banner (slots 0..8)
        fill(inv, 0, 8, menuIcon("res_panel_bg", " ", NamedTextColor.DARK_GRAY, List.of()));
        inv.setItem(4, menuIcon("res_history", "最近のバトル履歴 (" + deque.size() + "試合)",
                NamedTextColor.LIGHT_PURPLE, List.of("WIN: " + totalW + "  /  LOSE: " + totalL,
                        "試合をクリックするとリザルト詳細を開きます")));

        int slot = 9;
        for (MatchSnapshot snap : deque) {
            if (slot >= 45) break;
            PlayerRow me = snap.rowOf(player.getUniqueId());
            boolean draw = snap.winnerTeam() == null;
            boolean won = me != null && !draw && isRowWinner(snap, me);
            String badgeIcon = draw ? "res_draw_badge" : (won ? "res_win_badge" : "res_lose_badge");
            String badge = draw ? "DRAW" : (won ? "WIN!" : "LOSE...");
            NamedTextColor col = draw ? NamedTextColor.WHITE : (won ? NamedTextColor.GREEN : NamedTextColor.GRAY);
            List<String> lore = new ArrayList<>();
            lore.add(snap.timestamp() + " | " + snap.stageName());
            lore.add(snap.modeName() + " / " + snap.rule().displayName());
            if (me != null) {
                lore.add("塗り: " + me.paint() + "p | K" + me.kills() + " A" + me.assists() + " D" + me.deaths() + " SP" + me.specials());
                lore.add("ブキ: " + me.weapon().displayName());
            }
            lore.add("▶ クリックで詳細リザルトを開く");
            inv.setItem(slot++, menuIcon(badgeIcon, badge + "  " + snap.stageName(), col, lore));
        }

        fill(inv, 45, 53, menuIcon("res_panel_bg", " ", NamedTextColor.DARK_GRAY, List.of()));
        inv.setItem(49, menuIcon("res_tab_score", "最新リザルトを見る", NamedTextColor.AQUA, List.of("直近の試合スコア表を開きます")));
        inv.setItem(53, icon(Material.BARRIER, "とじる", NamedTextColor.RED, List.of()));
        player.openInventory(inv);
    }

    public void openScoreboard(Player player, MatchSnapshot snap) {
        if (snap == null) return;
        Holder holder = new Holder(player.getUniqueId(), Page.SCOREBOARD, snap);
        Inventory inv = Bukkit.createInventory(holder, 54,
                Component.text(snap.modeName() + " " + snap.rule().displayName() + " — リザルト",
                        NamedTextColor.GOLD, TextDecoration.BOLD));
        holder.inventory = inv;

        // Determine WIN & LOSE teams
        GameTeam topTeam = snap.winnerTeam() != null ? snap.winnerTeam() : GameTeam.ORANGE;
        GameTeam bottomTeam = topTeam == GameTeam.ORANGE ? GameTeam.BLUE : GameTeam.ORANGE;
        double topPct = topTeam == GameTeam.ORANGE ? snap.alphaPercent() : snap.bravoPercent();
        double botPct = bottomTeam == GameTeam.ORANGE ? snap.alphaPercent() : snap.bravoPercent();
        String topLabel = snap.winnerTeam() == null ? "DRAW" : "WIN!";
        String botLabel = snap.winnerTeam() == null ? "DRAW" : "LOSE...";
        String topBarIcon = teamBarIcon(topTeam);
        String botBarIcon = teamBarIcon(bottomTeam);
        ItemStack bg = menuIcon("res_panel_bg", " ", NamedTextColor.DARK_GRAY, List.of());

        // Row 0 (slots 0..8): Splatoon 3 Ink Wave Percentage Tug-of-War Bar + Match Header at slot 4
        int topSlots = Math.max(1, Math.min(8, (int) Math.round((topPct / Math.max(1.0, topPct + botPct)) * 9.0)));
        for (int i = 0; i < 9; i++) {
            boolean isTopSide = i < topSlots;
            inv.setItem(i, menuIcon(isTopSide ? topBarIcon : botBarIcon,
                    (isTopSide ? topTeam.displayName() + " " + Text.percent(topPct)
                            : bottomTeam.displayName() + " " + Text.percent(botPct)),
                    isTopSide ? NamedTextColor.GREEN : NamedTextColor.AQUA, List.of()));
        }
        inv.setItem(4, menuIcon("res_history", snap.stageName() + " (" + snap.timestamp() + ")",
                NamedTextColor.YELLOW, List.of(
                        snap.modeName() + " / " + snap.rule().displayName(),
                        snap.alphaName() + " " + Text.percent(snap.alphaPercent())
                                + "  vs  " + snap.bravoName() + " " + Text.percent(snap.bravoPercent()))));

        List<PlayerRow> topRows = teamRows(snap, topTeam);
        List<PlayerRow> botRows = teamRows(snap, bottomTeam);

        // Row 1 (9..17): WIN! team players (weapon icon + paint/K/A/D/SP)
        fill(inv, 9, 17, bg);
        int topTotalPaint = topRows.stream().mapToInt(PlayerRow::paint).sum();
        inv.setItem(9, menuIcon(snap.winnerTeam() == null ? "res_draw_badge" : "res_win_badge",
                topLabel + "  " + topTeam.displayName(),
                NamedTextColor.GREEN, List.of("チーム合計塗り: " + topTotalPaint + "p",
                        "塗装率: " + Text.percent(topPct))));
        for (int i = 0; i < Math.min(4, topRows.size()); i++) {
            inv.setItem(11 + i, playerCard(topRows.get(i), player.getUniqueId()));
        }
        inv.setItem(17, menuIcon("shop_stats", topTotalPaint + "p", NamedTextColor.GOLD,
                List.of(topLabel + " チーム合計塗りポイント")));

        // Row 2 (18..26): Team ink wave divider bar
        fill(inv, 18, 26, menuIcon(topBarIcon, " ", NamedTextColor.GRAY, List.of()));

        // Row 3 (27..35): LOSE... team players
        fill(inv, 27, 35, bg);
        int botTotalPaint = botRows.stream().mapToInt(PlayerRow::paint).sum();
        inv.setItem(27, menuIcon(snap.winnerTeam() == null ? "res_draw_badge" : "res_lose_badge",
                botLabel + "  " + bottomTeam.displayName(),
                NamedTextColor.GRAY, List.of("チーム合計塗り: " + botTotalPaint + "p",
                        "塗装率: " + Text.percent(botPct))));
        for (int i = 0; i < Math.min(4, botRows.size()); i++) {
            inv.setItem(29 + i, playerCard(botRows.get(i), player.getUniqueId()));
        }
        inv.setItem(35, menuIcon("shop_stats", botTotalPaint + "p", NamedTextColor.GRAY,
                List.of(botLabel + " チーム合計塗りポイント")));

        // Row 4 (36..44): Bottom team ink wave divider bar
        fill(inv, 36, 44, menuIcon(botBarIcon, " ", NamedTextColor.GRAY, List.of()));

        // Row 5 (45..53): Navigation bar
        fill(inv, 45, 53, bg);
        inv.setItem(45, menuIcon("res_history", "◀ 最近のバトル履歴", NamedTextColor.LIGHT_PURPLE,
                List.of("過去の試合リザルト一覧を見る")));
        inv.setItem(49, menuIcon("res_tab_awards", "ゲットした表彰・装備を見る ▶", NamedTextColor.GOLD,
                List.of("この試合の表彰プレートと装備を確認")));
        inv.setItem(53, icon(Material.BARRIER, "とじる", NamedTextColor.RED, List.of()));

        player.openInventory(inv);
    }

    public void openAwardsPage(Player player, MatchSnapshot snap) {
        if (snap == null) return;
        Holder holder = new Holder(player.getUniqueId(), Page.AWARDS, snap);
        Inventory inv = Bukkit.createInventory(holder, 54,
                Component.text("ゲットした表彰 — " + snap.stageName(), NamedTextColor.GOLD, TextDecoration.BOLD));
        holder.inventory = inv;

        fill(inv, 0, 53, menuIcon("res_panel_bg", " ", NamedTextColor.DARK_GRAY, List.of()));

        // Header (slot 4)
        inv.setItem(4, menuIcon("res_history", snap.stageName() + " (" + snap.timestamp() + ")",
                NamedTextColor.YELLOW, List.of(snap.modeName() + " / " + snap.rule().displayName())));

        PlayerRow me = snap.rowOf(player.getUniqueId());
        if (me != null) {
            // Earned Awards (up to 3 at slots 11, 13, 15) with Gold/Silver Squid Ribbon Icons!
            int[] awardSlots = {11, 13, 15};
            List<AwardEntry> awards = me.awards();
            if (awards.isEmpty()) {
                inv.setItem(13, menuIcon("res_lose_badge", "獲得した表彰なし", NamedTextColor.GRAY,
                        List.of("次の試合で No.1 を目指そう！")));
            } else {
                for (int i = 0; i < Math.min(3, awards.size()); i++) {
                    AwardEntry aw = awards.get(i);
                    inv.setItem(awardSlots[i], menuIcon(
                            aw.gold() ? "res_award_gold" : "res_award_silver",
                            (aw.gold() ? "🥇 " : "🥈 ") + aw.label(),
                            aw.gold() ? NamedTextColor.GOLD : NamedTextColor.WHITE,
                            List.of(aw.gold() ? "金表彰 (+150 ゲソ)" : "銀表彰 (+75 ゲソ)")));
                }
            }

            // Splashtag Nameplate (slot 22) with custom Splashtag banner icon!
            ProfileManager.PlayerProfile prof = plugin.profiles() != null ? plugin.profiles().profile(player) : null;
            List<String> tagLore = new ArrayList<>();
            if (prof != null) {
                tagLore.add("二つ名: " + prof.titlePrefix + prof.titleSuffix);
                tagLore.add("プレート: " + prof.plateStyle.displayName());
            }
            tagLore.add("試合戦績: 塗り " + me.paint() + "p | K" + me.kills() + " A" + me.assists() + " D" + me.deaths() + " SP" + me.specials());
            if (me.bonusGeso() > 0) {
                tagLore.add("表彰ボーナス合計: +" + me.bonusGeso() + " ゲソ");
            }
            inv.setItem(22, menuIcon("res_nameplate", "ネームプレート: " + me.name(), NamedTextColor.AQUA, tagLore));

            // Used Weapon + Head / Clothing / Shoes Gear Cards (slots 37, 39, 41, 43)
            ItemStack wItem = plugin.weapons().create(me.weapon(), me.team());
            ItemMeta wm = wItem.getItemMeta();
            wm.displayName(Component.text("使用ブキ: " + me.weapon().displayName(),
                    NamedTextColor.YELLOW, TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false));
            wm.lore(List.of(
                    Component.text("サブ: " + me.weapon().subWeapon().displayName(), NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false),
                    Component.text("スペシャル: " + me.weapon().specialWeapon().displayName(), NamedTextColor.LIGHT_PURPLE).decoration(TextDecoration.ITALIC, false)
            ));
            wItem.setItemMeta(wm);
            inv.setItem(37, wItem);

            inv.setItem(39, gearCard("shop_keeper_head", "アタマ", me.headMain(), me.subAbilities(), 0));
            inv.setItem(41, gearCard("shop_keeper_clothing", "フク", me.clothingMain(), me.subAbilities(), 3));
            inv.setItem(43, gearCard("shop_keeper_shoes", "クツ", me.shoesMain(), me.subAbilities(), 6));
        }

        // Bottom navigation (45..53)
        inv.setItem(45, menuIcon("res_tab_score", "◀ スコア表に戻る", NamedTextColor.AQUA,
                List.of("チーム別スコア・K/D/SP表へ戻る")));
        inv.setItem(49, menuIcon("res_history", "最近のバトル履歴", NamedTextColor.LIGHT_PURPLE,
                List.of("直近20試合の履歴一覧を開く")));
        inv.setItem(53, icon(Material.BARRIER, "とじる", NamedTextColor.RED, List.of()));

        player.openInventory(inv);
    }

    public boolean isResultInventory(Inventory inv) {
        return inv != null && inv.getHolder() instanceof Holder;
    }

    public void handleClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof Holder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= 54) return;

        if (slot == 53) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 0.9f);
            player.closeInventory();
            return;
        }
        switch (holder.page) {
            case SCOREBOARD -> {
                if (slot == 45) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
                    openHistory(player);
                } else if (slot == 49) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.4f);
                    openAwardsPage(player, holder.snapshot);
                }
            }
            case AWARDS -> {
                if (slot == 45) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
                    openScoreboard(player, holder.snapshot);
                } else if (slot == 49) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
                    openHistory(player);
                }
            }
            case HISTORY -> {
                if (slot == 49 && holder.snapshot != null) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.3f);
                    openScoreboard(player, holder.snapshot);
                } else if (slot >= 9 && slot < 45) {
                    Deque<MatchSnapshot> deque = history.get(player.getUniqueId());
                    if (deque == null) return;
                    int idx = slot - 9;
                    int cur = 0;
                    for (MatchSnapshot snap : deque) {
                        if (cur == idx) {
                            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.35f);
                            openScoreboard(player, snap);
                            return;
                        }
                        cur++;
                    }
                }
            }
        }
    }

    private ItemStack playerCard(PlayerRow row, UUID viewerUuid) {
        boolean self = row.uuid().equals(viewerUuid);
        ItemStack item = plugin.weapons().create(row.weapon(), row.team());
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text((self ? "▶ " : "") + row.name() + "  " + row.paint() + "p",
                        self ? NamedTextColor.YELLOW : NamedTextColor.WHITE, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.text("ブキ: " + row.weapon().displayName(), NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("塗りポイント: " + row.paint() + "p", NamedTextColor.WHITE).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("⚔ キル ×" + row.kills() + "  (アシスト ×" + row.assists() + ")", NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("☠ デス ×" + row.deaths() + "  |  ✴ SP ×" + row.specials(), NamedTextColor.LIGHT_PURPLE).decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack gearCard(String menuIconId, String slotLabel, GearAbility main, List<GearAbility> subs, int offset) {
        List<String> lore = new ArrayList<>();
        lore.add("メイン: " + (main != null ? main.displayName() : "なし"));
        StringBuilder sb = new StringBuilder("追加: ");
        int shown = 0;
        for (int i = offset; i < Math.min(subs.size(), offset + 3); i++) {
            if (shown > 0) sb.append(" / ");
            sb.append(subs.get(i).displayName());
            shown++;
        }
        if (shown == 0) sb.append("?");
        lore.add(sb.toString());
        return menuIcon(menuIconId, slotLabel + "ギア", NamedTextColor.AQUA, lore);
    }

    private static List<PlayerRow> teamRows(MatchSnapshot snap, GameTeam team) {
        List<PlayerRow> out = new ArrayList<>();
        for (PlayerRow r : snap.rows()) {
            if (r.team() == team) out.add(r);
        }
        out.sort((a, b) -> Integer.compare(b.paint(), a.paint()));
        return out;
    }

    private static boolean isRowWinner(MatchSnapshot snap, PlayerRow row) {
        if (snap.winnerTeam() == null) return false;
        if (snap.rule() == RuleType.TRICOLOR && snap.winnerTeam() != GameTeam.BLUE) {
            return row.team() != GameTeam.BLUE;
        }
        return row.team() == snap.winnerTeam();
    }

    private static String teamBarIcon(GameTeam team) {
        return switch (team) {
            case ORANGE -> "res_bar_pink";
            case BLUE -> "res_bar_cyan";
            case GREEN -> "res_bar_green";
        };
    }

    private static ItemStack menuIcon(String menuIconId, String title, NamedTextColor color, List<String> loreLines) {
        ItemStack item = icon(Material.STICK, title, color, loreLines);
        ItemMeta meta = item.getItemMeta();
        Weapons.applyMenuIcon(meta, menuIconId);
        item.setItemMeta(meta);
        return item;
    }

    private static void fill(Inventory inv, int from, int to, ItemStack item) {
        for (int i = from; i <= to; i++) inv.setItem(i, item);
    }

    private static ItemStack icon(Material mat, String title, NamedTextColor color, List<String> loreLines) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(title, color, TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false));
        if (!loreLines.isEmpty()) {
            List<Component> lore = new ArrayList<>();
            for (String l : loreLines) {
                lore.add(Component.text(l, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
            }
            meta.lore(lore);
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    public static String nowTimestamp() {
        return LocalDateTime.now().format(TIME_FMT);
    }
}
