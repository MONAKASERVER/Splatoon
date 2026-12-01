package jp.splatoon;

import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** /splatoon ... */
public final class SplatoonCommand implements CommandExecutor, TabCompleter {

    private final SplatoonPlugin plugin;

    public SplatoonCommand(SplatoonPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "join" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return true;
                }
                plugin.games().join(player);
            }
            case "leave" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return true;
                }
                if (plugin.recon().leaveRecon(player, true)) {
                    return true;
                }
                plugin.games().leave(player);
            }
            case "sanpo", "recon" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return true;
                }
                if (args.length >= 2 && (args[1].equalsIgnoreCase("leave") || args[1].equalsIgnoreCase("exit") || args[1].equalsIgnoreCase("stop"))) {
                    if (!plugin.recon().leaveRecon(player, true)) {
                        player.sendMessage(Text.info("現在はさんぽモードに入っていません。"));
                    }
                    return true;
                }
                plugin.recon().startRecon(player, args.length >= 2 ? args[1] : null);
            }
            case "try", "trial" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return true;
                }
                if (args.length < 2) {
                    player.sendMessage(Text.info("使い方: /splatoon try <ブキID> （ロビー内で未購入ブキも試射できます）"));
                    return true;
                }
                WeaponType w = WeaponType.byId(args[1]);
                if (w == null) {
                    player.sendMessage(Text.error("ブキ '" + args[1] + "' が見つかりません。"));
                    return true;
                }
                plugin.lobby().equipTrialWeapon(player, w);
            }
            case "spyke", "murch", "chunks", "scrub" -> spyke(sender, args);
            case "profile", "plate", "badges", "achievements", "freshness" -> profile(sender, args);
            case "challenge", "bankara" -> challenge(sender, args);
            case "xmatch", "x", "xpower" -> xmatch(sender, args);
            case "fest", "splatfest", "フェス" -> fest(sender, args);
            case "event", "events", "イベント" -> eventMatch(sender, args);
            case "tableturf", "nawabattler", "card", "ナワバトラー" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return true;
                }
                if (args.length >= 2 && (args[1].equalsIgnoreCase("rank") || args[1].equalsIgnoreCase("stats"))) {
                    plugin.tableturf().sendRankInfo(player);
                } else {
                    plugin.tableturf().openGame(player);
                }
            }
            case "clan", "clans", "クラン" -> clan(sender, args);
            case "tournament", "tourney", "大会" -> tournament(sender, args);
            case "perf", "tps", "health" -> {
                if (!requireAdmin(sender)) return true;
                plugin.clans().sendPerfReport(sender);
            }
            case "results", "result", "history", "log", "リザルト" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return true;
                }
                if (args.length >= 2 && (args[1].equalsIgnoreCase("history") || args[1].equalsIgnoreCase("list"))) {
                    plugin.resultGui().openHistory(player);
                } else {
                    plugin.resultGui().openLatest(player);
                }
            }
            case "status" -> status(sender);
            case "item" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return true;
                }
                if (plugin.games().isPlaying(player)) {
                    sender.sendMessage(Text.error("試合中は受け取れません。"));
                    return true;
                }
                plugin.giveHubItem(player);
                sender.sendMessage(Text.success("マッチ選択コンパスと「メニュー」アイテムを渡しました。"));
            }
            case "loadout", "gear", "customize" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return true;
                }
                if (plugin.games().isPlaying(player)) {
                    sender.sendMessage(Text.error("試合中は装備を変更できません。"));
                    return true;
                }
                SplatoonMenuGui.CustomizeTab ctab = sub.equals("gear")
                        ? SplatoonMenuGui.CustomizeTab.HEAD : SplatoonMenuGui.CustomizeTab.WEAPON;
                plugin.menuGui().openCustomize(player, ctab, null, 0);
            }
            case "menu", "panel" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return true;
                }
                if (args.length >= 2 && args[1].equalsIgnoreCase("dialog")) {
                    plugin.ui().openMainMenu(player);
                } else if (args.length >= 2 && args[1].equalsIgnoreCase("chest")) {
                    plugin.panels().openMain(player);
                } else {
                    plugin.menuGui().openXMenu(player);
                }
            }
            case "match", "battles" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return true;
                }
                plugin.menuGui().openLobbyMatch(player, PrivateMatchManager.MatchMode.REGULAR);
            }
            case "friend", "friends" -> friend(sender, args);
            case "private", "pb", "privatematch" -> privateMatch(sender, args);
            case "admin" -> {
                if (!requireAdmin(sender)) {
                    return true;
                }
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("管理パネルはプレイヤーのみ開けます。"));
                    return true;
                }
                boolean forceChest = args.length >= 2 && args[1].equalsIgnoreCase("chest");
                if (forceChest || !plugin.settings().uiNativeUiDefault) {
                    plugin.panels().openAdmin(player);
                } else {
                    plugin.ui().openAdminMenu(player);
                }
            }
            case "ui" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.info("登録済みカスタム JSON メニュー: "
                            + String.join(", ", plugin.ui().customMenus().keySet())));
                    return true;
                }
                String targetId = args.length >= 2 ? args[1] : "hub";
                if (!plugin.ui().openCustomMenu(player, targetId)) {
                    sender.sendMessage(Text.error("メニュー '" + targetId + "' は見つかりません。"
                            + " (plugins/Splatoon/ui/custom_menus.json)"));
                }
            }
            case "weapon" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return true;
                }
                if (plugin.games().isPlaying(player)) {
                    sender.sendMessage(Text.error("試合中は武器を変更できません。"));
                    return true;
                }
                if (args.length >= 2) {
                    if (args[1].equalsIgnoreCase("search")) {
                        plugin.ui().openWeaponSearch(player);
                        return true;
                    }
                    WeaponType selected = WeaponType.byId(args[1]);
                    if (selected == null) {
                        sender.sendMessage(Text.error("武器 '" + args[1] + "' は見つかりません。/splatoon weapon で一覧を開けます。"));
                        return true;
                    }
                    if (!plugin.loadouts().setWeapon(player, selected)) {
                        return true;
                    }
                    sender.sendMessage(Text.success("武器を「" + selected.displayName() + "」に変更しました ("
                            + selected.kitSummary() + ")。"));
                    return true;
                }
                if (plugin.settings().uiNativeUiDefault) {
                    plugin.ui().openWeaponSearch(player);
                } else {
                    plugin.loadouts().openWeaponMenu(player);
                }
            }
            case "pack", "resourcepack" -> pack(sender, args);
            case "rank", "udemae" -> rank(sender, args);
            case "top", "ranking", "leaderboard" -> top(sender, args);
            case "jump", "superjump", "map" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return true;
                }
                plugin.ui().openSuperJumpMenu(player);
            }
            case "start" -> {
                if (!requireAdmin(sender)) {
                    return true;
                }
                plugin.games().startFromQueue(sender);
            }
            case "stop" -> {
                if (!requireAdmin(sender)) {
                    return true;
                }
                plugin.games().stop(sender);
            }
            case "setlobby" -> {
                if (!requireAdmin(sender)) {
                    return true;
                }
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return true;
                }
                Location location = player.getLocation();
                String value = location.getWorld().getName() + ","
                        + location.getX() + "," + location.getY() + "," + location.getZ() + ","
                        + location.getYaw() + "," + location.getPitch();
                plugin.getConfig().set("hub.lobby", value);
                plugin.saveConfig();
                plugin.reloadPlugin(sender, false);
                sender.sendMessage(Text.success("ロビーのスポーン位置を現在地に保存しました。"));
            }
            case "setplaza" -> {
                if (!requireAdmin(sender)) {
                    return true;
                }
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return true;
                }
                Location location = player.getLocation();
                String value = location.getWorld().getName() + ","
                        + location.getX() + "," + location.getY() + "," + location.getZ() + ","
                        + location.getYaw() + "," + location.getPitch();
                plugin.getConfig().set("hub.plaza", value);
                plugin.saveConfig();
                plugin.reloadPlugin(sender, false);
                sender.sendMessage(Text.success("広場のスポーン位置を現在地に保存しました。"));
            }
            case "arena" -> arena(sender, args);
            case "stage" -> stage(sender, args);
            case "color", "ink", "palette" -> color(sender, args);
            case "rule" -> {
                if (args.length < 2) {
                    RuleType cur = plugin.games().queueRule();
                    sender.sendMessage(Text.info("現在のルール: " + cur.displayName()
                            + " (指定可能: turf / zones / tower / rainmaker / clam / tricolor)"));
                    return true;
                }
                RuleType chosen = RuleType.byName(args[1]);
                if (chosen == null) {
                    sender.sendMessage(Text.error("不明なルールです。turf / zones / tower / rainmaker / clam / tricolor から選んでください。"));
                    return true;
                }
                plugin.games().setQueueRule(chosen);
                sender.sendMessage(Text.success("次回マッチのルールを「" + chosen.displayName() + "」に設定しました！"));
            }
            case "setup" -> handleRuleSetup(sender, args);
            case "shop", "store" -> shop(sender, args, null);
            case "buki", "weaponshop" -> shop(sender, args, ShopGuiManager.ShopKind.WEAPON);
            case "atama", "headshop" -> shop(sender, args, ShopGuiManager.ShopKind.HEAD);
            case "fuku", "clothingshop" -> shop(sender, args, ShopGuiManager.ShopKind.CLOTHING);
            case "kutsu", "shoesshop" -> shop(sender, args, ShopGuiManager.ShopKind.SHOES);
            case "balance", "wallet", "money", "coin", "ticket" -> balance(sender, args);
            case "hud" -> hud(sender, args);
            case "eco", "economy" -> eco(sender, args);
            case "wand", "paintwand" -> wand(sender, args);
            case "plaza" -> plaza(sender, args);
            case "lobby" -> lobby(sender, args);
            case "lobbywand" -> lobbyWand(sender, args, 1);
            case "grate", "nophase", "fence" -> grate(sender, args);
            case "deathzone", "dz", "killzone", "hazard" -> deathzone(sender, args);
            case "npc" -> npc(sender, args);
            case "reload" -> {
                if (!requireAdmin(sender)) {
                    return true;
                }
                plugin.reloadPlugin(sender, true);
            }
            case "help" -> sendHelp(sender);
            default -> sendHelp(sender);
        }
        return true;
    }

    // ------------------------------------------------------------------
    // Stage management
    // ------------------------------------------------------------------

    private void stage(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return;
        }
        String action = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "help";
        switch (action) {
            case "list" -> stageList(sender);
            case "info" -> stageInfo(sender, args);
            case "create" -> stageCreate(sender, args);
            case "remove" -> stageRemove(sender, args);
            case "select" -> stageSelect(sender, args);
            case "unselect" -> stageUnselect(sender);
            case "spawn" -> stageSpawn(sender, args);
            case "color", "ink" -> stageColor(sender, args);
            case "landing", "drop" -> stageLanding(sender, args);
            case "save" -> stageSave(sender, args);
            case "reset" -> stageReset(sender, args);
            case "next" -> stageNext(sender);
            case "reload" -> stageReload(sender);
            default -> stageHelp(sender);
        }
    }

    private void stageCreate(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Text.error("ステージ登録はプレイヤーのみ実行できます。"));
            return;
        }
        if (args.length < 3) {
            sender.sendMessage(Text.info("使い方: /splatoon stage create <ステージ名> [WorldGuardリージョン名]"));
            return;
        }
        String name = args[2];
        String regionId = args.length >= 4 ? args[3] : name;
        if (!StageManager.isValidName(name)) {
            sender.sendMessage(Text.error("ステージ名は英数字・アンダースコア・ハイフン 32 文字以内にしてください。"));
            return;
        }
        if (plugin.stages().has(name)) {
            sender.sendMessage(Text.error("ステージ '" + name + "' はすでに登録されています。"));
            return;
        }
        if (StageManager.GLOBAL_REGION.equalsIgnoreCase(regionId)) {
            sender.sendMessage(Text.error("グローバルリージョンはステージに使えません。"));
            return;
        }
        ProtectedRegion region = plugin.stages().region(player.getWorld(), regionId);
        if (region == null) {
            sender.sendMessage(Text.error("ワールド '" + player.getWorld().getName()
                    + "' に WorldGuard リージョン '" + regionId + "' が見つかりません。"));
            sender.sendMessage(Text.info("先に WorldEdit の //wand で範囲を選択し、/rg define "
                    + regionId + " でリージョンを作成してください。"));
            return;
        }
        if (!region.isPhysicalArea()) {
            sender.sendMessage(Text.error("そのリージョンは 3D の範囲を持っていません。"));
            return;
        }

        Stage stage = new Stage(name, player.getWorld().getName(), regionId, null);
        plugin.stages().add(stage);
        sender.sendMessage(Text.success("ステージ '" + name + "' を登録しました (リージョン "
                + regionId + " / " + StageManager.describeBounds(region) + ")。"));

        StageSnapshot.Result snapshot = plugin.stages().saveSnapshot(stage);
        if (snapshot.ok()) {
            sender.sendMessage(Text.success("リセット用スナップショットも保存しました ("
                    + snapshot.blocks() + " ブロック)。"));
        } else {
            sender.sendMessage(Text.info("自動スナップショットは作成できませんでした: "
                    + snapshot.message()));
        }

        boolean autoSelected = false;
        if (plugin.stages().selected() == null && plugin.games().active() == null) {
            plugin.stages().select(name);
            autoSelected = true;
        }
        sender.sendMessage(Text.info("スポーンは未設定なら自動配置されます。調整するには "
                + "/splatoon stage spawn " + name + " orange をスポーン地点で実行してください。"));
        if (autoSelected) {
            if (plugin.arena().rebuild()) {
                sender.sendMessage(Text.success("ステージを選択して読み込みました (塗装可能 "
                        + plugin.arena().totalPaintable() + " ブロック)。"));
            } else {
                sender.sendMessage(Text.error("ステージは登録しましたが、読み込みに失敗しました。"
                        + "範囲とブロックを確認してください。"));
            }
        }
    }

    private void stageList(CommandSender sender) {
        Map<String, Stage> stages = plugin.stages().stages();
        if (stages.isEmpty()) {
            sender.sendMessage(Text.info("ステージが登録されていません。"
                    + "/splatoon stage create <名前> で登録できます。"));
            return;
        }
        sender.sendMessage(Component.text("===== 登録ステージ (" + stages.size() + ") =====",
                NamedTextColor.AQUA));
        for (Stage stage : stages.values()) {
            String mark = stage.name().equals(plugin.stages().selectedName()) ? " [選択中]" : "";
            String colorTag = stage.inkColorSpec() != null ? " / 色: " + stage.inkColorDisplay() : "";
            sender.sendMessage(Text.info("* " + stage.name() + mark
                    + " - " + stage.worldName() + " / " + stage.regionId()
                    + " / スポーン " + stage.spawnCount(GameTeam.ORANGE) + "/4 | "
                    + stage.spawnCount(GameTeam.BLUE) + "/4" + colorTag));
        }
    }

    private void stageInfo(CommandSender sender, String[] args) {
        Stage stage = args.length >= 3 ? plugin.stages().get(args[2]) : plugin.stages().selected();
        if (stage == null) {
            sender.sendMessage(Text.error(args.length >= 3
                    ? "ステージ '" + args[2] + "' は登録されていません。"
                    : "ステージが選択されていません。/splatoon stage list で確認してください。"));
            return;
        }
        ProtectedRegion region = plugin.stages().region(stage);
        boolean active = stage == plugin.arena().stage();
        sender.sendMessage(Component.text("===== ステージ: " + stage.name() + " =====",
                NamedTextColor.AQUA));
        sender.sendMessage(Text.info("選択中: " + (stage.name().equals(plugin.stages().selectedName())
                ? "はい" : "いいえ")));
        sender.sendMessage(Text.info("ワールド: " + stage.worldName()
                + " / リージョン: " + stage.regionId()
                + (region == null ? " (見つかりません)" : "")));
        sender.sendMessage(Text.info("範囲: " + StageManager.describeBounds(region)));
        sender.sendMessage(Text.info("床Y: " + (stage.floorY() != null
                ? String.valueOf(stage.floorY())
                : (active ? plugin.arena().floorY() + " (自動検出)" : "自動検出"))));
        sender.sendMessage(Text.info("塗装可能: " + (active
                ? plugin.arena().totalPaintable() + " ブロック"
                : "選択して読み込むと計算されます")));
        sender.sendMessage(Text.info("スポーン (最大4|4): チーム1(orange) "
                + stage.spawnCount(GameTeam.ORANGE) + "/4 / チーム2(blue) "
                + stage.spawnCount(GameTeam.BLUE) + "/4"));
        sender.sendMessage(Text.info("固定インクカラー: " + stage.inkColorDisplay()));
        String rad = stage.landingRadius() != null
                ? String.format(Locale.ROOT, "%.1fm", stage.landingRadius())
                : String.format(Locale.ROOT, "%.1fm (既定)", plugin.settings().spawnLandingRangeRadius);
        String hgt = stage.landingHoverHeight() != null
                ? String.format(Locale.ROOT, "%.1fm", stage.landingHoverHeight())
                : String.format(Locale.ROOT, "%.1fm (既定)", plugin.settings().spawnLandingHoverHeight);
        sender.sendMessage(Text.info("スポナー着地: 半径 " + rad + " / 待機高度 " + hgt
                + " / 固定着地候補 O" + stage.landingPointCount(GameTeam.ORANGE)
                + " B" + stage.landingPointCount(GameTeam.BLUE)));
        sender.sendMessage(Text.info("即死エリア: " + stage.deathZoneCount() + " 件"));
        sender.sendMessage(Text.info("スナップショット: " + plugin.stages().snapshotInfo(stage)));
    }

    private void stageSelect(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(Text.info("使い方: /splatoon stage select <ステージ名>"));
            return;
        }
        if (plugin.games().active() != null) {
            sender.sendMessage(Text.error("試合中はステージを変更できません。先に /splatoon stop してください。"));
            return;
        }
        String name = args[2];
        if (!plugin.stages().has(name)) {
            sender.sendMessage(Text.error("ステージ '" + name + "' は登録されていません。"));
            return;
        }
        String previous = plugin.stages().selectedName();
        plugin.stages().select(name);
        if (plugin.arena().rebuild()) {
            applyStageColorPreview(plugin.stages().selected());
            sender.sendMessage(Text.success("ステージ '" + name + "' を選択しました (塗装可能 "
                    + plugin.arena().totalPaintable() + " ブロック)。"));
        } else {
            plugin.stages().select(previous);
            plugin.arena().rebuild();
            sender.sendMessage(Text.error("ステージの読み込みに失敗したため、元の選択に戻しました。"
                    + "範囲とブロックを確認してください。"));
        }
    }

    private void stageUnselect(CommandSender sender) {
        if (plugin.games().active() != null) {
            sender.sendMessage(Text.error("試合中はステージを変更できません。先に /splatoon stop してください。"));
            return;
        }
        plugin.stages().select(null);
        if (plugin.arena().rebuild()) {
            sender.sendMessage(Text.success("ステージ選択を解除し、組み込みアリーナに戻しました。"));
        } else {
            sender.sendMessage(Text.error("組み込みアリーナの準備に失敗しました。コンソールを確認してください。"));
        }
    }

    private void stageRemove(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(Text.info("使い方: /splatoon stage remove <ステージ名>"));
            return;
        }
        if (plugin.games().active() != null) {
            sender.sendMessage(Text.error("試合中はステージを削除できません。先に /splatoon stop してください。"));
            return;
        }
        String name = args[2];
        boolean wasSelected = name.equals(plugin.stages().selectedName());
        if (!plugin.stages().remove(name)) {
            sender.sendMessage(Text.error("ステージ '" + name + "' は登録されていません。"));
            return;
        }
        sender.sendMessage(Text.success("ステージ '" + name + "' を削除しました。"));
        if (wasSelected) {
            plugin.arena().rebuild();
            sender.sendMessage(Text.info("選択が解除されたため、組み込みアリーナに戻しました。"));
        }
    }

    private void stageSpawn(CommandSender sender, String[] args) {
        if (args.length < 4) {
            sender.sendMessage(Text.info("使い方: /splatoon stage spawn <ステージ名> <orange|blue|alpha|bravo> "
                    + "[add|set <1-4>|remove <1-4>|tp <1-4>|clear|list|color <色ID>]"));
            return;
        }
        Stage stage = plugin.stages().get(args[2]);
        if (stage == null) {
            sender.sendMessage(Text.error("ステージ '" + args[2] + "' は登録されていません。"));
            return;
        }
        GameTeam team = parseTeam(args[3]);
        if (team == null) {
            sender.sendMessage(Text.error("チームは orange(alpha/1) または blue(bravo/2) で指定してください。"));
            return;
        }
        String teamLabel = team == GameTeam.ORANGE ? "チーム1 (orange/alpha)" : "チーム2 (blue/bravo)";
        String operation = args.length >= 5 ? args[4].toLowerCase(Locale.ROOT) : "add";
        switch (operation) {
            case "list" -> {
                sender.sendMessage(Text.info("ステージ '" + stage.name() + "' の " + teamLabel
                        + " スポーン: " + stage.spawnCount(team) + "/" + Stage.MAX_SPAWNS_PER_TEAM));
                for (int slot = 1; slot <= Stage.MAX_SPAWNS_PER_TEAM; slot++) {
                    Location loc = stage.spawnSlot(team, slot);
                    if (loc == null) {
                        sender.sendMessage(Text.info("  #" + slot + ": (未設定)"));
                    } else {
                        sender.sendMessage(Text.info(String.format(Locale.ROOT,
                                "  #%d: %d, %d, %d (yaw %.0f)",
                                slot, loc.getBlockX(), loc.getBlockY(), loc.getBlockZ(), loc.getYaw())));
                    }
                }
                sender.sendMessage(Text.info("固定インクカラー: " + stage.inkColorDisplay()));
            }
            case "clear" -> {
                if (!ensureNoMatch(sender)) {
                    return;
                }
                stage.clearSpawns(team);
                plugin.stages().save();
                reloadIfSelected(stage);
                sender.sendMessage(Text.success(teamLabel + " のスポーンをすべて削除しました (0/4)。"));
            }
            case "add" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("スポーン追加はプレイヤーのみ実行できます。"));
                    return;
                }
                if (!ensureNoMatch(sender)) {
                    return;
                }
                Location spawn = validateStageSpawnLocation(sender, stage, player);
                if (spawn == null) {
                    return;
                }
                int slot = stage.addSpawn(team, spawn);
                if (slot < 0) {
                    sender.sendMessage(Text.error(teamLabel + " のスポーンはすでに最大 4/4 件登録されています。"
                            + "上書きは /splatoon stage spawn " + stage.name() + " " + args[3] + " set <1-4> を使ってください。"));
                    return;
                }
                plugin.stages().save();
                reloadIfSelected(stage);
                sender.sendMessage(Text.success(teamLabel + " のスポーン #" + slot + " を追加しました ("
                        + stage.spawnCount(team) + "/4)。"));
            }
            case "set" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("スポーン設定はプレイヤーのみ実行できます。"));
                    return;
                }
                if (!ensureNoMatch(sender)) {
                    return;
                }
                int slot = parseSpawnSlot(sender, args, 5);
                if (slot < 0) {
                    return;
                }
                Location spawn = validateStageSpawnLocation(sender, stage, player);
                if (spawn == null) {
                    return;
                }
                stage.setSpawn(team, slot, spawn);
                plugin.stages().save();
                reloadIfSelected(stage);
                sender.sendMessage(Text.success(teamLabel + " のスポーン #" + slot + " を現在位置に設定しました ("
                        + stage.spawnCount(team) + "/4)。"));
            }
            case "remove", "del", "delete" -> {
                if (!ensureNoMatch(sender)) {
                    return;
                }
                int slot = parseSpawnSlot(sender, args, 5);
                if (slot < 0) {
                    return;
                }
                if (!stage.removeSpawn(team, slot)) {
                    sender.sendMessage(Text.error(teamLabel + " のスポーン #" + slot + " は未設定です。"));
                    return;
                }
                plugin.stages().save();
                reloadIfSelected(stage);
                sender.sendMessage(Text.success(teamLabel + " のスポーン #" + slot + " を削除しました ("
                        + stage.spawnCount(team) + "/4)。"));
            }
            case "tp" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("テレポートはプレイヤーのみ実行できます。"));
                    return;
                }
                int slot = parseSpawnSlot(sender, args, 5);
                if (slot < 0) {
                    return;
                }
                Location loc = stage.spawnSlot(team, slot);
                if (loc == null) {
                    sender.sendMessage(Text.error(teamLabel + " のスポーン #" + slot + " は未設定です。"));
                    return;
                }
                player.teleport(loc);
                sender.sendMessage(Text.success(teamLabel + " のスポーン #" + slot + " へ移動しました。"));
            }
            case "color", "ink" -> {
                if (!ensureNoMatch(sender)) {
                    return;
                }
                if (args.length < 6) {
                    sender.sendMessage(Text.info("使い方: /splatoon stage spawn " + stage.name() + " " + args[3]
                            + " color <yellow|blue|orange|sky_blue|pink|magenta|purple|lime|green|turquoise|red|white>"));
                    return;
                }
                InkColor color = InkColor.byId(args[5]);
                if (color == null) {
                    sender.sendMessage(Text.error("インク色 '" + args[5] + "' は無効です。/splatoon color list で全12色を確認できます。"));
                    return;
                }
                InkColor[] pair = stage.setTeamInkColor(team, color);
                plugin.stages().save();
                applyStageColorPreview(stage);
                sender.sendMessage(Text.success("ステージ '" + stage.name() + "' の " + teamLabel + " を「"
                        + color.displayName() + "」に固定しました → ")
                        .append(pair[0].colored(pair[0].displayName()))
                        .append(Component.text(" × ", NamedTextColor.GRAY))
                        .append(pair[1].colored(pair[1].displayName())));
            }
            default -> sender.sendMessage(Text.info(
                    "使い方: /splatoon stage spawn <ステージ名> <orange|blue|alpha|bravo> "
                            + "[add|set <1-4>|remove <1-4>|tp <1-4>|clear|list|color <色ID>]"));
        }
    }

    private Location validateStageSpawnLocation(CommandSender sender, Stage stage, Player player) {
        if (!player.getWorld().getName().equals(stage.worldName())) {
            sender.sendMessage(Text.error("ステージのワールド '" + stage.worldName() + "' で実行してください。"));
            return null;
        }
        Location spawn = player.getLocation();
        ProtectedRegion region = plugin.stages().region(stage);
        if (region != null && !region.contains(spawn.getBlockX(), spawn.getBlockY(), spawn.getBlockZ())) {
            sender.sendMessage(Text.error("その位置はステージのリージョン '" + stage.regionId()
                    + "' の外です。リージョン内で実行してください。"));
            return null;
        }
        return spawn;
    }

    private int parseSpawnSlot(CommandSender sender, String[] args, int index) {
        if (args.length <= index) {
            sender.sendMessage(Text.error("スロット番号 (1〜4) を指定してください。"));
            return -1;
        }
        try {
            int slot = Integer.parseInt(args[index]);
            if (slot < 1 || slot > Stage.MAX_SPAWNS_PER_TEAM) {
                sender.sendMessage(Text.error("スロット番号は 1〜" + Stage.MAX_SPAWNS_PER_TEAM + " の範囲で指定してください。"));
                return -1;
            }
            return slot;
        } catch (NumberFormatException ex) {
            sender.sendMessage(Text.error("スロット番号は 1〜4 の整数で指定してください: " + args[index]));
            return -1;
        }
    }

    private void stageColor(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(Text.info("使い方: /splatoon stage color <ステージ名> [default|random|<パレットID>|<色1> <色2>]"));
            return;
        }
        Stage stage = plugin.stages().get(args[2]);
        if (stage == null) {
            sender.sendMessage(Text.error("ステージ '" + args[2] + "' は登録されていません。"));
            return;
        }
        if (args.length < 4) {
            sender.sendMessage(Text.info("ステージ '" + stage.name() + "' のインクカラー設定: " + stage.inkColorDisplay()));
            sender.sendMessage(Text.info("変更: /splatoon stage color " + stage.name()
                    + " <default|random|<パレットID>|<色1> <色2>>"));
            return;
        }
        if (!ensureNoMatch(sender)) {
            return;
        }
        String arg = args[3].toLowerCase(Locale.ROOT);
        if (arg.equals("default") || arg.equals("inherit") || arg.equals("clear")) {
            stage.setInkColorSpec(null);
            plugin.stages().save();
            sender.sendMessage(Text.success("ステージ '" + stage.name() + "' の色固定を解除しました（config.yml の設定に従います）。"));
            return;
        }
        if (arg.equals("random") || arg.equals("auto")) {
            stage.setInkColorSpec("random");
            plugin.stages().save();
            sender.sendMessage(Text.success("ステージ '" + stage.name() + "' を「毎試合ランダム」に設定しました。"));
            return;
        }
        if (args.length >= 5) {
            InkColor c1 = InkColor.byId(args[3]);
            InkColor c2 = InkColor.byId(args[4]);
            if (c1 == null || c2 == null) {
                sender.sendMessage(Text.error("インク色が無効です。/splatoon color list で全12色を確認できます。"));
                return;
            }
            if (c1 == c2) {
                sender.sendMessage(Text.error("チーム1とチーム2には異なるインク色を指定してください。"));
                return;
            }
            InkPalette matched = null;
            for (InkPalette p : InkPalette.values()) {
                if (p.alpha() == c1 && p.bravo() == c2) {
                    matched = p;
                    break;
                }
            }
            stage.setInkColorSpec(matched != null ? matched.id() : (c1.id() + ":" + c2.id()));
            plugin.stages().save();
            applyStageColorPreview(stage);
            sender.sendMessage(Text.success("ステージ '" + stage.name() + "' のインクカラーを固定しました → ")
                    .append(c1.colored(c1.displayName()))
                    .append(Component.text(" × ", NamedTextColor.GRAY))
                    .append(c2.colored(c2.displayName())));
            return;
        }
        InkColor[] parsed = Stage.parseColorSpec(args[3]);
        if (parsed == null) {
            sender.sendMessage(Text.error("パレットまたは色指定 '" + args[3]
                    + "' が見つかりません。/splatoon color list で確認するか、<色1> <色2> の2色で指定してください。"));
            return;
        }
        stage.setInkColorSpec(args[3]);
        plugin.stages().save();
        applyStageColorPreview(stage);
        sender.sendMessage(Text.success("ステージ '" + stage.name() + "' のインクカラーを固定しました → ")
                .append(parsed[0].colored(parsed[0].displayName()))
                .append(Component.text(" × ", NamedTextColor.GRAY))
                .append(parsed[1].colored(parsed[1].displayName())));
    }

    private void stageLanding(CommandSender sender, String[] args) {
        if (args.length < 4) {
            sender.sendMessage(Text.info("使い方: /splatoon stage landing <ステージ名> "
                    + "<radius <数値|default>|height <数値|default>|<orange|blue> [add|clear|list]>"));
            return;
        }
        Stage stage = plugin.stages().get(args[2]);
        if (stage == null) {
            sender.sendMessage(Text.error("ステージ '" + args[2] + "' は登録されていません。"));
            return;
        }
        String sub = args[3].toLowerCase(Locale.ROOT);
        if (sub.equals("radius")) {
            if (!ensureNoMatch(sender)) return;
            if (args.length < 5) {
                sender.sendMessage(Text.info("現在の着地指定半径: "
                        + (stage.landingRadius() != null ? stage.landingRadius() + "m" : "既定 ("
                        + plugin.settings().spawnLandingRangeRadius + "m)")));
                return;
            }
            if (args[4].equalsIgnoreCase("default") || args[4].equalsIgnoreCase("clear")) {
                stage.setLandingRadius(null);
                plugin.stages().save();
                sender.sendMessage(Text.success("ステージ '" + stage.name() + "' の着地指定半径をサーバー既定に戻しました。"));
                return;
            }
            try {
                double r = Math.max(4.0, Math.min(64.0, Double.parseDouble(args[4])));
                stage.setLandingRadius(r);
                plugin.stages().save();
                sender.sendMessage(Text.success("ステージ '" + stage.name() + "' の着地指定半径を " + r + "m に設定しました。"));
            } catch (NumberFormatException ex) {
                sender.sendMessage(Text.error("数値で指定してください: " + args[4]));
            }
            return;
        }
        if (sub.equals("height")) {
            if (!ensureNoMatch(sender)) return;
            if (args.length < 5) {
                sender.sendMessage(Text.info("現在の待機高度: "
                        + (stage.landingHoverHeight() != null ? stage.landingHoverHeight() + "m" : "既定 ("
                        + plugin.settings().spawnLandingHoverHeight + "m)")));
                return;
            }
            if (args[4].equalsIgnoreCase("default") || args[4].equalsIgnoreCase("clear")) {
                stage.setLandingHoverHeight(null);
                plugin.stages().save();
                sender.sendMessage(Text.success("ステージ '" + stage.name() + "' の着地待機高度をサーバー既定に戻しました。"));
                return;
            }
            try {
                double h = Math.max(0.0, Math.min(20.0, Double.parseDouble(args[4])));
                stage.setLandingHoverHeight(h);
                plugin.stages().save();
                sender.sendMessage(Text.success("ステージ '" + stage.name() + "' の着地待機高度を " + h + "m に設定しました。"));
            } catch (NumberFormatException ex) {
                sender.sendMessage(Text.error("数値で指定してください: " + args[4]));
            }
            return;
        }
        GameTeam team = parseTeam(sub);
        if (team == null) {
            sender.sendMessage(Text.error("radius / height / orange / blue のいずれかを指定してください。"));
            return;
        }
        String op = args.length >= 5 ? args[4].toLowerCase(Locale.ROOT) : "add";
        String teamLabel = team == GameTeam.ORANGE ? "チーム1 (orange)" : "チーム2 (blue)";
        switch (op) {
            case "list" -> {
                List<Location> pts = stage.landingPoints(team);
                sender.sendMessage(Text.info("ステージ '" + stage.name() + "' の " + teamLabel
                        + " 固定着地候補: " + pts.size() + " 件（0 件なら半径内の自由照準）"));
                int i = 1;
                for (Location loc : pts) {
                    sender.sendMessage(Text.info("  #" + (i++) + ": "
                            + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ()));
                }
            }
            case "clear" -> {
                if (!ensureNoMatch(sender)) return;
                stage.clearLandingPoints(team);
                plugin.stages().save();
                sender.sendMessage(Text.success(teamLabel + " の固定着地候補をクリアしました（自由照準モード）。"));
            }
            case "add" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("着地候補の追加はプレイヤーのみ実行できます。"));
                    return;
                }
                if (!ensureNoMatch(sender)) return;
                Location loc = validateStageSpawnLocation(sender, stage, player);
                if (loc == null) return;
                stage.addLandingPoint(team, loc);
                plugin.stages().save();
                sender.sendMessage(Text.success(teamLabel + " の固定着地候補を追加しました (計 "
                        + stage.landingPointCount(team) + " 件)。"));
            }
            default -> sender.sendMessage(Text.info(
                    "使い方: /splatoon stage landing <ステージ名> <orange|blue> [add|clear|list]"));
        }
    }

    private void applyStageColorPreview(Stage stage) {
        if (stage == null || plugin.games().active() != null) {
            return;
        }
        if (stage.name().equals(plugin.stages().selectedName())) {
            InkColor[] fixed = Stage.parseColorSpec(stage.inkColorSpec());
            if (fixed != null) {
                GameTeam.setActiveColors(fixed[0], fixed[1]);
            }
        }
    }

    private void stageSave(CommandSender sender, String[] args) {
        if (!ensureNoMatch(sender)) {
            return;
        }
        Stage stage = args.length >= 3 ? plugin.stages().get(args[2]) : plugin.stages().selected();
        if (stage == null) {
            sender.sendMessage(Text.error(args.length >= 3
                    ? "ステージ '" + args[2] + "' は登録されていません。"
                    : "ステージが選択されていません。"));
            return;
        }
        StageSnapshot.Result result = plugin.stages().saveSnapshot(stage);
        sender.sendMessage(result.ok() ? Text.success(result.message()) : Text.error(result.message()));
        if (result.ok()) {
            sender.sendMessage(Text.info("試合終了時にこの状態へ自動でリセットされます。"
                    + " 現在のブロック配置が基準になります。"));
        }
    }

    private void stageReset(CommandSender sender, String[] args) {
        if (!ensureNoMatch(sender)) {
            return;
        }
        Stage stage = args.length >= 3 ? plugin.stages().get(args[2]) : plugin.stages().selected();
        if (stage == null) {
            sender.sendMessage(Text.error(args.length >= 3
                    ? "ステージ '" + args[2] + "' は登録されていません。"
                    : "ステージが選択されていません。"));
            return;
        }
        StageSnapshot.Result result = stage.name().equals(plugin.stages().selectedName())
                ? plugin.arena().resetStage()
                : plugin.stages().restoreSnapshot(stage);
        sender.sendMessage(result.ok() ? Text.success(result.message()) : Text.error(result.message()));
    }

    private void stageNext(CommandSender sender) {
        if (!ensureNoMatch(sender)) {
            return;
        }
        Stage next = plugin.stages().rotateToNext();
        if (next == null) {
            sender.sendMessage(Text.error("ローテーションできるステージがありません（2 つ以上必要）。"));
            return;
        }
        if (plugin.arena().rebuild()) {
            sender.sendMessage(Text.success("次のステージ '" + next.name() + "' を読み込みました ("
                    + plugin.arena().totalPaintable() + " ブロック)。"));
        } else {
            sender.sendMessage(Text.error("ステージ '" + next.name() + "' の読み込みに失敗しました。"));
        }
    }

    private void stageReload(CommandSender sender) {
        if (!ensureNoMatch(sender)) {
            return;
        }
        plugin.stages().load();
        if (plugin.arena().rebuild()) {
            sender.sendMessage(Text.success("stages.yml を読み直し、アリーナを再読み込みしました。"));
        } else {
            sender.sendMessage(Text.error("stages.yml は読み込みましたが、ステージの準備に失敗しました。"));
        }
    }

    private void reloadIfSelected(Stage stage) {
        if (stage.name().equals(plugin.stages().selectedName())) {
            plugin.arena().rebuild();
        }
    }

    private boolean ensureNoMatch(CommandSender sender) {
        if (plugin.games().active() != null) {
            sender.sendMessage(Text.error("試合中は変更できません。先に /splatoon stop してください。"));
            return false;
        }
        return true;
    }

    private static GameTeam parseTeam(String raw) {
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "orange", "o", "alpha", "a", "1", "team1", "オレンジ", "アルファ" -> GameTeam.ORANGE;
            case "blue", "b", "bravo", "2", "team2", "ブルー", "ブラボー" -> GameTeam.BLUE;
            default -> null;
        };
    }

    private void stageHelp(CommandSender sender) {
        sender.sendMessage(Component.text("===== ステージ管理 =====", NamedTextColor.AQUA));
        sender.sendMessage(Text.info("/splatoon stage create <名前> [リージョン名] - 現在のワールドの WorldGuard リージョンを登録"));
        sender.sendMessage(Text.info("/splatoon stage spawn <名前> <orange|blue> [add|set <1-4>|remove <1-4>|tp <1-4>|clear|list|color <色>] - 最大4|4スポーン＆チーム色固定"));
        sender.sendMessage(Text.info("/splatoon stage color <名前> [default|random|<パレットID>|<色1> <色2>] - ステージ固定インクカラー設定"));
        sender.sendMessage(Text.info("/splatoon stage landing <名前> <radius <数値>|height <数値>|<orange|blue> [add|clear|list]> - スポナー着地範囲/高度/固定候補設定"));
        sender.sendMessage(Text.info("/splatoon stage select <名前> - ステージを選択して読み込む"));
        sender.sendMessage(Text.info("/splatoon stage unselect - 組み込みアリーナに戻す"));
        sender.sendMessage(Text.info("/splatoon stage save [名前] - リセット用の基準状態を保存"));
        sender.sendMessage(Text.info("/splatoon stage reset [名前] - 保存した状態へ戻す"));
        sender.sendMessage(Text.info("/splatoon stage next - 次のステージへローテーション"));
        sender.sendMessage(Text.info("/splatoon stage list|info [名前]|remove <名前>|reload"));
        sender.sendMessage(Text.info("ステージは試合終了ごとに自動リセットされ、"
                + "複数登録時は次のステージへ自動ローテーションします。"));
        sender.sendMessage(Text.info("先に WorldEdit で範囲を選択し、/rg define <リージョン名> でリージョンを作成してください。"));
    }

    // ------------------------------------------------------------------
    // NPC management (Citizens optional)
    // ------------------------------------------------------------------

    private void npc(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return;
        }
        String action = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "help";
        switch (action) {
            case "create" -> npcCreate(sender, args);
            case "remove" -> npcRemove(sender);
            case "list" -> npcList(sender);
            default -> npcHelp(sender);
        }
    }

    private void npcCreate(CommandSender sender, String[] args) {
        NpcManager manager = plugin.npcs();
        if (manager == null || !manager.available()) {
            sender.sendMessage(Text.error("NPC 機能には Citizens が必要です。サーバーに導入してください。"));
            return;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Text.error("NPC 作成はプレイヤーのみ実行できます。"));
            return;
        }
        if (args.length < 3) {
            sender.sendMessage(Text.info("使い方: /splatoon npc create <join|loadout|leave|weapon_shop|head_shop|clothing_shop|shoes_shop> [表示名]"));
            return;
        }
        NpcAction npcAction = NpcAction.byName(args[2]);
        if (npcAction == null) {
            sender.sendMessage(Text.error("種類は join / loadout / leave / weapon_shop / head_shop / clothing_shop / shoes_shop で指定してください。"));
            return;
        }
        String name = args.length >= 4
                ? String.join(" ", Arrays.copyOfRange(args, 3, args.length))
                : null;
        if (manager.create(player, npcAction, name)) {
            sender.sendMessage(Text.success(npcAction.description() + " NPC を作成しました。"
                    + "右クリックで動作します。"));
        } else {
            sender.sendMessage(Text.error("NPC の作成に失敗しました。Citizens の状態を確認してください。"));
        }
    }

    private void npcRemove(CommandSender sender) {
        NpcManager manager = plugin.npcs();
        if (manager == null || !manager.available()) {
            sender.sendMessage(Text.error("NPC 機能には Citizens が必要です。"));
            return;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Text.error("NPC 削除はプレイヤーのみ実行できます。"));
            return;
        }
        int removed = manager.removeNear(player, 5.0);
        if (removed == 0) {
            sender.sendMessage(Text.error("5 ブロック以内に管理対象の NPC がありません。"));
        } else {
            sender.sendMessage(Text.success("NPC を削除しました。"));
        }
    }

    private void npcList(CommandSender sender) {
        NpcManager manager = plugin.npcs();
        if (manager == null || !manager.available()) {
            sender.sendMessage(Text.error("NPC 機能には Citizens が必要です。"));
            return;
        }
        List<String> lines = manager.list();
        if (lines.isEmpty()) {
            sender.sendMessage(Text.info("登録された NPC はありません。"
                    + "/splatoon npc create join で作成できます。"));
            return;
        }
        sender.sendMessage(Component.text("===== NPC (" + lines.size() + ") =====", NamedTextColor.AQUA));
        for (String line : lines) {
            sender.sendMessage(Text.info(line));
        }
    }

    private void npcHelp(CommandSender sender) {
        sender.sendMessage(Component.text("===== NPC 管理 (Citizens) =====", NamedTextColor.AQUA));
        sender.sendMessage(Text.info("/splatoon npc create <join|loadout|leave|weapon_shop|head_shop|clothing_shop|shoes_shop> [表示名] - 現在地に NPC を作成"));
        sender.sendMessage(Text.info("  店舗NPC: weapon_shop(ブキ屋) / head_shop(アタマ屋) / clothing_shop(フク屋) / shoes_shop(クツ屋)"));
        sender.sendMessage(Text.info("/splatoon npc remove - 5 ブロック以内の NPC を削除"));
        sender.sendMessage(Text.info("/splatoon npc list - 登録 NPC の一覧"));
    }

    // ------------------------------------------------------------------
    // Shops, Balance, HUD & Admin Economy
    // ------------------------------------------------------------------

    private void shop(CommandSender sender, String[] args, ShopGuiManager.ShopKind preset) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Text.error("ショップはプレイヤーのみ利用できます。"));
            return;
        }
        if (plugin.games().isPlaying(player)) {
            player.sendMessage(Text.error("試合中はショップを開けません。"));
            return;
        }
        ShopGuiManager.ShopKind kind = preset;
        if (kind == null) {
            String key = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "weapon";
            kind = switch (key) {
                case "weapon", "weapons", "buki", "カンブリアームズ" -> ShopGuiManager.ShopKind.WEAPON;
                case "head", "headgear", "atama", "アタマ" -> ShopGuiManager.ShopKind.HEAD;
                case "clothing", "clothes", "body", "fuku", "フク" -> ShopGuiManager.ShopKind.CLOTHING;
                case "shoes", "shoe", "feet", "kutsu", "クツ" -> ShopGuiManager.ShopKind.SHOES;
                default -> ShopGuiManager.ShopKind.WEAPON;
            };
        }
        plugin.shops().open(player, kind);
    }

    private void balance(CommandSender sender, String[] args) {
        Player target = null;
        if (args.length >= 2) {
            target = org.bukkit.Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage(Text.error("プレイヤーが見つかりません: " + args[1]));
                return;
            }
        } else if (sender instanceof Player p) {
            target = p;
        } else {
            sender.sendMessage(Text.error("プレイヤー名を指定してください。"));
            return;
        }
        EconomyManager.Wallet w = plugin.economy().wallet(target);
        RankManager.Record rec = plugin.ranks().record(target);
        sender.sendMessage(Component.text("===== " + target.getName() + " の所持状況・装備ギア =====", NamedTextColor.GOLD));
        sender.sendMessage(Component.text("コイン: ", NamedTextColor.GRAY)
                .append(Component.text(String.format("%,dG", w.coins), NamedTextColor.YELLOW))
                .append(Component.text("  /  ブキチケット: ", NamedTextColor.GRAY))
                .append(Component.text(w.weaponTickets + "枚", NamedTextColor.AQUA))
                .append(Component.text("  /  ランク: ", NamedTextColor.GRAY))
                .append(Component.text(rec.rankLabel(), NamedTextColor.GREEN)));
        sender.sendMessage(Component.text("カタログレベル: ", NamedTextColor.GRAY)
                .append(Component.text("Lv." + w.catalogLevel, NamedTextColor.LIGHT_PURPLE))
                .append(Component.text(" (" + w.catalogExp + "/" + EconomyManager.CATALOG_EXP_PER_LEVEL + " pt)", NamedTextColor.GRAY))
                .append(Component.text("  /  所持ブキ: ", NamedTextColor.GRAY))
                .append(Component.text(w.ownedWeapons.size() + "/" + WeaponType.shopPurchasableCount(), NamedTextColor.WHITE))
                .append(Component.text("  /  所持ギア: ", NamedTextColor.GRAY))
                .append(Component.text(w.ownedGears.size() + "/" + GearItem.purchasableCount(), NamedTextColor.WHITE)));
        for (GearSlot slot : GearSlot.values()) {
            GearItem item = plugin.economy().equippedGearItem(target, slot);
            EconomyManager.OwnedGear og = plugin.economy().equippedOwnedGear(target, slot);
            int maxSubs = og.maxSubSlots();
            StringBuilder subs = new StringBuilder();
            for (int i = 0; i < maxSubs; i++) {
                if (i > 0) subs.append(" / ");
                if (i < og.subAbilities.size()) {
                    subs.append(og.subAbilities.get(i).displayName());
                } else {
                    subs.append("?");
                }
            }
            String expPart = !og.isFullyUnlocked()
                    ? " (EXP " + og.exp + "/" + og.expNeededForNextSlot() + ")"
                    : " (MAX)";
            sender.sendMessage(Component.text("  [" + slot.displayName() + "] ", NamedTextColor.AQUA)
                    .append(Component.text(item.displayName() + " ★" + og.rarity, NamedTextColor.WHITE))
                    .append(Component.text(" メイン:" + item.mainAbility().displayName(), NamedTextColor.YELLOW))
                    .append(Component.text(" サブ:[" + subs + "]" + expPart, NamedTextColor.GRAY)));
        }
        sender.sendMessage(Text.info("/splatoon shop [weapon|head|clothing|shoes] でショップを開けます。"));
    }

    private void hud(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
            return;
        }
        EconomyManager.Wallet w = plugin.economy().wallet(player);
        String mode = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "toggle";
        switch (mode) {
            case "on", "true", "show" -> w.hubHud = true;
            case "off", "false", "hide" -> w.hubHud = false;
            default -> w.hubHud = !w.hubHud;
        }
        plugin.economy().save();
        player.sendMessage(Text.success("ロビー通貨HUDを " + (w.hubHud ? "ON" : "OFF") + " にしました。"));
    }

    private void eco(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return;
        }
        if (args.length < 4) {
            sender.sendMessage(Component.text("===== 通貨・ギアEXP管理 =====", NamedTextColor.GOLD));
            sender.sendMessage(Text.info("/splatoon eco givecoin <プレイヤー> <金額>"));
            sender.sendMessage(Text.info("/splatoon eco setcoin <プレイヤー> <金額>"));
            sender.sendMessage(Text.info("/splatoon eco giveticket <プレイヤー> <枚数>"));
            sender.sendMessage(Text.info("/splatoon eco setticket <プレイヤー> <枚数>"));
            sender.sendMessage(Text.info("/splatoon eco givegearexp <プレイヤー> <経験値>"));
            sender.sendMessage(Text.info("/splatoon eco setcatalog <プレイヤー> <カタログLv>"));
            sender.sendMessage(Text.info("/splatoon eco addcatalogexp <プレイヤー> <ポイント>"));
            return;
        }
        String op = args[1].toLowerCase(Locale.ROOT);
        Player target = org.bukkit.Bukkit.getPlayerExact(args[2]);
        if (target == null) {
            sender.sendMessage(Text.error("オンラインのプレイヤーが見つかりません: " + args[2]));
            return;
        }
        int amount;
        try {
            amount = Integer.parseInt(args[3]);
        } catch (NumberFormatException ex) {
            sender.sendMessage(Text.error("数値を入力してください: " + args[3]));
            return;
        }
        EconomyManager.Wallet tw = plugin.economy().wallet(target);
        switch (op) {
            case "givecoin", "addcoin" -> {
                plugin.economy().addCoins(tw, amount);
                sender.sendMessage(Text.success(target.getName() + " に " + amount + "G 付与しました。(残高: "
                        + String.format("%,dG", tw.coins) + ")"));
            }
            case "setcoin" -> {
                plugin.economy().setCoins(tw, amount);
                sender.sendMessage(Text.success(target.getName() + " のコインを "
                        + String.format("%,dG", tw.coins) + " に設定しました。"));
            }
            case "giveticket", "addticket" -> {
                plugin.economy().addTickets(tw, amount);
                sender.sendMessage(Text.success(target.getName() + " にブキチケットを " + amount + " 枚付与しました。(残高: "
                        + tw.weaponTickets + "枚)"));
            }
            case "setticket" -> {
                plugin.economy().setTickets(tw, amount);
                sender.sendMessage(Text.success(target.getName() + " のブキチケットを "
                        + tw.weaponTickets + " 枚に設定しました。"));
            }
            case "givegearexp", "gearexp" -> {
                List<String> unlocked = plugin.economy().grantGearExp(target, Math.max(0, amount));
                sender.sendMessage(Text.success(target.getName() + " の装備中ギアに経験値 +" + amount
                        + " を付与しました。(新解放 ? ギア: " + unlocked.size() + "個)"));
                for (String u : unlocked) {
                    sender.sendMessage(Text.info("  解放: " + u));
                }
            }
            case "setcatalog", "catalog" -> {
                plugin.economy().setCatalogLevel(tw, Math.max(1, amount));
                sender.sendMessage(Text.success(target.getName() + " のカタログレベルを Lv."
                        + tw.catalogLevel + " に設定しました。"));
            }
            case "addcatalogexp", "givecatalogexp", "catalogexp" -> {
                int oldLv = tw.catalogLevel;
                int ups = plugin.economy().addCatalogExp(tw, Math.max(0, amount));
                sender.sendMessage(Text.success(target.getName() + " にカタログポイント +" + amount
                        + " pt を付与しました → 現在: カタログ Lv." + tw.catalogLevel
                        + " (" + tw.catalogExp + "/" + EconomyManager.CATALOG_EXP_PER_LEVEL + " pt)"
                        + (ups > 0 ? " [Lv." + oldLv + " → Lv." + tw.catalogLevel + "]" : "")));
            }
            default -> sender.sendMessage(Text.error("不明な操作です: " + op));
        }
    }

    // ------------------------------------------------------------------
    // Existing arena / status / help
    // ------------------------------------------------------------------

    private void arena(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return;
        }
        String action = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "info";
        switch (action) {
            case "rebuild" -> {
                if (plugin.games().active() != null) {
                    sender.sendMessage(Text.error("試合中はアリーナを再建築できません。"));
                    return;
                }
                sender.sendMessage(Text.info(plugin.arena().isStageMode()
                        ? "ステージを再読み込みしています..."
                        : "アリーナを建築しています..."));
                if (plugin.arena().rebuild()) {
                    sender.sendMessage(Text.success(plugin.arena().isStageMode()
                            ? "ステージを再読み込みしました。"
                            : "アリーナを再建築しました。"));
                } else {
                    sender.sendMessage(Text.error("アリーナの準備に失敗しました。コンソールを確認してください。"));
                }
            }
            case "tp" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return;
                }
                if (!plugin.arena().ensureBuilt()) {
                    sender.sendMessage(Text.error("アリーナが準備されていません。"));
                    return;
                }
                Location spawn = plugin.arena().spawn(GameTeam.ORANGE);
                if (spawn != null) {
                    player.teleport(spawn);
                    sender.sendMessage(Text.success("アリーナへテレポートしました。"));
                }
            }
            default -> {
                Settings settings = plugin.settings();
                Stage stage = plugin.arena().stage();
                if (stage != null) {
                    sender.sendMessage(Text.info("ステージ: " + stage.name()
                            + " (" + stage.worldName() + " / " + stage.regionId() + ")"));
                } else {
                    sender.sendMessage(Text.info("アリーナ: " + settings.arenaWorld
                            + " / 中心 " + settings.centerX + ", " + settings.floorY + ", " + settings.centerZ
                            + " / 半径 " + settings.radius));
                }
                sender.sendMessage(Text.info("準備済み: " + (plugin.arena().isBuilt() ? "はい" : "いいえ")
                        + " / 塗装可能ブロック: " + plugin.arena().totalPaintable()));
                sender.sendMessage(Text.info("最大 " + settings.teamSize + "v" + settings.teamSize
                        + " (" + settings.maxPlayers + "人) / Bedrock 連携: "
                        + (plugin.bedrock().available() ? "有効" : "無効")
                        + " / NPC 連携: " + (plugin.npcs() != null && plugin.npcs().available()
                        ? "有効" : "無効")));
                sender.sendMessage(Text.info("塗装状況: " + GameTeam.ORANGE.displayName() + " "
                        + plugin.arena().paintedCount(GameTeam.ORANGE) + " ("
                        + Text.percent(plugin.arena().percent(GameTeam.ORANGE)) + ") / "
                        + GameTeam.BLUE.displayName() + " "
                        + plugin.arena().paintedCount(GameTeam.BLUE) + " ("
                        + Text.percent(plugin.arena().percent(GameTeam.BLUE)) + ")"));
            }
        }
    }

    private void color(CommandSender sender, String[] args) {
        if (args.length < 2) {
            InkColor alpha = GameTeam.activeAlpha();
            InkColor bravo = GameTeam.activeBravo();
            String configured = plugin.settings().inkPalette;
            sender.sendMessage(Component.text("===== インクカラー（スプラトゥーン3 全12色・15ペア） =====", NamedTextColor.AQUA));
            sender.sendMessage(Text.info("現在のインク: ")
                    .append(alpha.colored(alpha.displayName()))
                    .append(Component.text(" × ", NamedTextColor.GRAY))
                    .append(bravo.colored(bravo.displayName()))
                    .append(Component.text(" (" + GameTeam.activeColorId() + ")", NamedTextColor.DARK_GRAY)));
            sender.sendMessage(Text.info("設定モード (ink.palette): "
                    + ("random".equalsIgnoreCase(configured) ? "ランダム（毎試合抽選）" : configured)));
            Stage selected = plugin.stages().selected();
            if (selected != null && selected.inkColorSpec() != null) {
                sender.sendMessage(Text.info("選択中ステージ '" + selected.name() + "' の固定色: "
                        + selected.inkColorDisplay()));
            }
            sender.sendMessage(Text.info("/splatoon color list で全15ペアと全12色を確認できます。"));
            if (sender.hasPermission("splatoon.admin")) {
                sender.sendMessage(Text.info("管理者変更: /splatoon color <random|パレットID> / ステージ別固定: /splatoon stage color <ステージ> ..."));
            }
            return;
        }
        String arg = args[1].toLowerCase(Locale.ROOT);
        if (arg.equals("list") || arg.equals("all") || arg.equals("help")) {
            sender.sendMessage(Component.text("===== 本家インクカラー 全12色 =====", NamedTextColor.AQUA));
            Component colorsLine = Component.empty();
            InkColor[] colors = InkColor.values();
            for (int i = 0; i < colors.length; i++) {
                if (i > 0) {
                    colorsLine = colorsLine.append(Component.text(" / ", NamedTextColor.DARK_GRAY));
                }
                colorsLine = colorsLine.append(colors[i].colored(colors[i].displayName()));
            }
            sender.sendMessage(colorsLine);
            sender.sendMessage(Component.text("===== 公式インクペア 全" + InkPalette.values().length + "種 =====", NamedTextColor.AQUA));
            String configured = plugin.settings().inkPalette;
            for (InkPalette p : InkPalette.values()) {
                boolean selected = p.id().equalsIgnoreCase(configured);
                sender.sendMessage(Component.text((selected ? "▶ " : "・ ") + p.id() + ": ",
                                selected ? NamedTextColor.GREEN : NamedTextColor.GRAY)
                        .append(p.alpha().colored(p.alpha().displayName()))
                        .append(Component.text(" × ", NamedTextColor.DARK_GRAY))
                        .append(p.bravo().colored(p.bravo().displayName())));
            }
            return;
        }
        if (!requireAdmin(sender)) {
            return;
        }
        if (arg.equals("random") || arg.equals("rand") || arg.equals("auto")) {
            plugin.getConfig().set("ink.palette", "random");
            plugin.saveConfig();
            plugin.applySettingsFromConfig();
            sender.sendMessage(Text.success("インクカラーを「ランダム（毎試合、全15ペアから自動抽選）」に設定しました。"));
            return;
        }
        InkPalette chosen = InkPalette.byId(arg);
        if (chosen == null) {
            sender.sendMessage(Text.error("パレット '" + args[1] + "' が見つかりません。/splatoon color list で一覧を確認してください。"));
            return;
        }
        plugin.getConfig().set("ink.palette", chosen.id());
        plugin.saveConfig();
        plugin.applySettingsFromConfig();
        if (plugin.games().active() == null) {
            GameTeam.setActivePalette(chosen);
        }
        sender.sendMessage(Text.success("インクカラーを「" + chosen.displayName() + " (" + chosen.id() + ")」に固定しました。"
                + (plugin.games().active() != null ? "（次回の試合から適用されます）" : "")));
    }

    private void status(CommandSender sender) {
        List<Match> running = plugin.games().activeMatches();
        if (!running.isEmpty()) {
            sender.sendMessage(Text.info("進行中の試合 (" + running.size() + "試合):"));
            for (int i = 0; i < running.size(); i++) {
                Match match = running.get(i);
                String stName = match.arena().stage() != null ? match.arena().stage().name() : "組み込みアリーナ";
                sender.sendMessage(Text.info(" #" + (i + 1) + " [" + stName + "] " + match.rule().displayName()
                        + " / 残り " + Text.time(match.remainingSeconds())
                        + " / " + match.sessions().size() + "人 ("
                        + GameTeam.ORANGE.displayName() + " " + Text.percent(match.arena().percent(GameTeam.ORANGE))
                        + " vs " + GameTeam.BLUE.displayName() + " " + Text.percent(match.arena().percent(GameTeam.BLUE)) + ")"));
            }
        }
        if (plugin.games().queueSize() > 0) {
            String countdown = plugin.games().queueCountdown() >= 0
                    ? " / 開始まで " + plugin.games().queueCountdown() + "秒"
                    : "";
            sender.sendMessage(Text.info("次マッチ待機 " + plugin.games().queueSize()
                    + "/" + plugin.settings().maxPlayers + "人" + countdown));
        } else if (running.isEmpty()) {
            sender.sendMessage(Text.info("現在参加待機中のプレイヤーはいません。"));
        }
        if (sender instanceof Player player) {
            GameTeam team = plugin.games().teamOf(player);
            if (team != null) {
                sender.sendMessage(Text.info("あなたのチーム: ").append(team.display()));
            }
        }
        sender.sendMessage(Text.info("アリーナ準備済み: " + (plugin.arena().isBuilt() ? "はい" : "いいえ")
                + (plugin.arena().stage() != null ? " / ステージ: " + plugin.arena().stage().name() : "")));
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(Component.text("===== スプラトゥーン =====", NamedTextColor.AQUA));
        sender.sendMessage(Component.text("/splatoon join", NamedTextColor.YELLOW)
                .append(Component.text(" - ターフウォーに参加", NamedTextColor.WHITE)));
        sender.sendMessage(Component.text("/splatoon leave", NamedTextColor.YELLOW)
                .append(Component.text(" - 参加待機/試合から退出", NamedTextColor.WHITE)));
        sender.sendMessage(Component.text("/splatoon status", NamedTextColor.YELLOW)
                .append(Component.text(" - 状況確認", NamedTextColor.WHITE)));
        sender.sendMessage(Component.text("/splatoon item", NamedTextColor.YELLOW)
                .append(Component.text(" - マッチ選択コンパスと「メニュー」を取得", NamedTextColor.WHITE)));
        sender.sendMessage(Component.text("/splatoon menu|customize|match", NamedTextColor.YELLOW)
                .append(Component.text(" - 本家風Xメニュー / カスタマイズ / ロビーマッチ選択を開く", NamedTextColor.WHITE)));
        sender.sendMessage(Component.text("/splatoon friend [add|accept|deny|remove|list]", NamedTextColor.YELLOW)
                .append(Component.text(" - フレンド登録・承認・合流GUIを開く", NamedTextColor.WHITE)));
        sender.sendMessage(Component.text("/splatoon private [create|join|invite|team|stage|color|start|leave]", NamedTextColor.YELLOW)
                .append(Component.text(" - プライベートマッチ部屋の作成・招待・チーム＆ステージ設定", NamedTextColor.WHITE)));
        sender.sendMessage(Component.text("/splatoon ui [メニューID]", NamedTextColor.YELLOW)
                .append(Component.text(" - 共通 JSON カスタムメニューを開く (ui/custom_menus.json)", NamedTextColor.WHITE)));
        sender.sendMessage(Component.text("/splatoon loadout|weapon|gear", NamedTextColor.YELLOW)
                .append(Component.text(" - 全" + WeaponType.values().length + "武器・ギア・3セットを変更", NamedTextColor.WHITE)));
        sender.sendMessage(Component.text("/splatoon shop [weapon|head|clothing|shoes]", NamedTextColor.YELLOW)
                .append(Component.text(" - ブキ屋(ブキチケット)・アタマ屋・フク屋・クツ屋(コイン)を開く", NamedTextColor.WHITE)));
        sender.sendMessage(Component.text("/splatoon balance [プレイヤー] / /splatoon hud [on|off]", NamedTextColor.YELLOW)
                .append(Component.text(" - 所持コイン・ブキチケット・?ギア成長確認 / 通貨HUD切替", NamedTextColor.WHITE)));
        sender.sendMessage(Component.text("/splatoon pack [apply|info|sync]", NamedTextColor.YELLOW)
                .append(Component.text(" - 3D武器モデルパック適用・Geyser連携確認", NamedTextColor.WHITE)));
        sender.sendMessage(Component.text("/splatoon rank [プレイヤー]", NamedTextColor.YELLOW)
                .append(Component.text(" - ランク・ウデマエ・昇格戦・戦績を確認", NamedTextColor.WHITE)));
        sender.sendMessage(Component.text("/splatoon top [udemae|rank|wins|paint]", NamedTextColor.YELLOW)
                .append(Component.text(" - サーバーランキング TOP 10 を表示", NamedTextColor.WHITE)));
        sender.sendMessage(Component.text("/splatoon jump", NamedTextColor.YELLOW)
                .append(Component.text(" - 試合中に戦況マップから味方・ビーコン・自陣へスーパージャンプ", NamedTextColor.WHITE)));
        sender.sendMessage(Component.text("/splatoon color [list|random|<パレットID>]", NamedTextColor.YELLOW)
                .append(Component.text(" - インクカラー（全12色・15ペア）確認・変更", NamedTextColor.WHITE)));
        sender.sendMessage(Component.text("/splatoon admin", NamedTextColor.YELLOW)
                .append(Component.text(" - 管理者向け GUI パネル", NamedTextColor.WHITE)));
        if (sender.hasPermission("splatoon.admin")) {
            sender.sendMessage(Component.text("--- 管理者 ---", NamedTextColor.DARK_GRAY));
            sender.sendMessage(Component.text("/splatoon start|stop|reload", NamedTextColor.YELLOW));
            sender.sendMessage(Component.text("/spl setplaza / setlobby", NamedTextColor.YELLOW)
                    .append(Component.text(" - 広場・ロビーのスポーン（戻り先）を設定", NamedTextColor.WHITE)));
            sender.sendMessage(Component.text("/splatoon stage ...", NamedTextColor.YELLOW)
                    .append(Component.text(" - WorldGuard ステージの登録・選択", NamedTextColor.WHITE)));
            sender.sendMessage(Component.text("/splatoon wand [on|off|paintable|unpaintable|view|list|only-selected|clear]", NamedTextColor.YELLOW)
                    .append(Component.text(" - 塗れる/塗れないブロック専用ワンド＆可視化 ON/OFF", NamedTextColor.WHITE)));
            sender.sendMessage(Component.text("/splatoon plaza <set [リージョン]|clear|on|off|info>", NamedTextColor.YELLOW)
                    .append(Component.text(" - イカになれる広場（WorldGuard リージョン）を設定", NamedTextColor.WHITE)));
            sender.sendMessage(Component.text("/splatoon lobby <set [リージョン]|setspawn|wand|reset|test|on|off|clear|info>", NamedTextColor.YELLOW)
                    .append(Component.text(" - WorldGuard ロビー設定・ロビー専用塗りワンド・試し打ち", NamedTextColor.WHITE)));
            sender.sendMessage(Component.text("/splatoon grate <wand [on|off]|particle [on|off]|list|clear>", NamedTextColor.YELLOW)
                    .append(Component.text(" - 鉄格子・柵のすり抜け禁止ワンド＆パーティクル表示 ON/OFF", NamedTextColor.WHITE)));
            sender.sendMessage(Component.text("/splatoon deathzone <wand|confirm|remove|list|clear|particle [on|off]>", NamedTextColor.YELLOW)
                    .append(Component.text(" - ステージ別即死エリア専用ワンド＆パーティクル表示 ON/OFF", NamedTextColor.WHITE)));
            sender.sendMessage(Component.text("/splatoon npc ...", NamedTextColor.YELLOW)
                    .append(Component.text(" - Citizens NPC（参加・ブキ屋・アタマ屋・フク屋・クツ屋）の設置", NamedTextColor.WHITE)));
            sender.sendMessage(Component.text("/splatoon eco <givecoin|giveticket|setcoin|setticket|givegearexp> <プレイヤー> <数>", NamedTextColor.YELLOW)
                    .append(Component.text(" - コイン・ブキチケット・ギアEXP管理", NamedTextColor.WHITE)));
            sender.sendMessage(Component.text("/splatoon arena rebuild|tp|info", NamedTextColor.YELLOW));
        }
        sender.sendMessage(Component.text("遊び方: 右クリック/左クリックでインクを発射、Qキーまたは2番スロットでサブウェポン。"
                + " 自分のインクの上では移動が速く、敵インクの上ではダメージを受けます。",
                NamedTextColor.GRAY));
    }

    private void deathzone(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return;
        }
        String action = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "wand";
        switch (action) {
            case "wand", "on", "off", "toggle" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("ワンドはプレイヤーのみ使用できます。"));
                    return;
                }
                if (action.equals("on")) {
                    plugin.deathZones().setWandEnabled(player, true);
                } else if (action.equals("off")) {
                    plugin.deathZones().setWandEnabled(player, false);
                } else if (args.length >= 3) {
                    String mode = args[2].toLowerCase(Locale.ROOT);
                    if (mode.equals("on")) plugin.deathZones().setWandEnabled(player, true);
                    else if (mode.equals("off")) plugin.deathZones().setWandEnabled(player, false);
                    else plugin.deathZones().toggleWand(player);
                } else {
                    plugin.deathZones().toggleWand(player);
                }
            }
            case "confirm", "add", "save" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return;
                }
                String name = args.length >= 3 ? args[2] : null;
                plugin.deathZones().confirmSelection(player, name);
            }
            case "cancel" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return;
                }
                plugin.deathZones().clearSelection(player);
            }
            case "particle", "particles", "view" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("パーティクル表示はプレイヤーのみ切り替えできます。"));
                    return;
                }
                if (args.length >= 3) {
                    String v = args[2].toLowerCase(Locale.ROOT);
                    if (v.equals("on")) plugin.deathZones().setParticles(player, true);
                    else if (v.equals("off")) plugin.deathZones().setParticles(player, false);
                    else plugin.deathZones().toggleParticles(player);
                } else {
                    plugin.deathZones().toggleParticles(player);
                }
            }
            case "list" -> {
                Stage target = args.length >= 3 ? plugin.stages().get(args[2]) : plugin.stages().selected();
                if (target == null && args.length >= 3) {
                    sender.sendMessage(Text.error("ステージ '" + args[2] + "' は登録されていません。"));
                    return;
                }
                plugin.deathZones().sendList(sender, target);
            }
            case "remove", "del", "delete" -> {
                if (!ensureNoMatch(sender)) {
                    return;
                }
                if (args.length < 3) {
                    sender.sendMessage(Text.info("使い方: /splatoon deathzone remove <番号|エリア名> [ステージ名]"));
                    return;
                }
                Stage target = args.length >= 4 ? plugin.stages().get(args[3]) : plugin.stages().selected();
                if (target == null) {
                    sender.sendMessage(Text.error("対象ステージが選択されていません。"));
                    return;
                }
                Stage.DeathZone removed = target.removeDeathZone(args[2]);
                if (removed == null) {
                    sender.sendMessage(Text.error("即死エリア '" + args[2] + "' が見つかりません。/splatoon deathzone list で確認してください。"));
                    return;
                }
                plugin.stages().save();
                sender.sendMessage(Text.success("ステージ '" + target.name() + "' の即死エリア「"
                        + removed.describe() + "」を解除しました (残り " + target.deathZoneCount() + " 件)。"));
            }
            case "clear" -> {
                if (!ensureNoMatch(sender)) {
                    return;
                }
                Stage target = args.length >= 3 ? plugin.stages().get(args[2]) : plugin.stages().selected();
                if (target == null) {
                    sender.sendMessage(Text.error("対象ステージが選択されていません。"));
                    return;
                }
                int count = target.clearDeathZones();
                plugin.stages().save();
                sender.sendMessage(Text.success("ステージ '" + target.name() + "' の即死エリアをすべて解除しました (" + count + " 件)。"));
            }
            default -> {
                sender.sendMessage(Component.text("===== 即死エリア管理 (/splatoon deathzone) =====", NamedTextColor.RED));
                sender.sendMessage(Text.info("/splatoon deathzone wand [on|off] - 即死エリア設定ワンド取得/解除"));
                sender.sendMessage(Text.info("  右クリック=Pos1 / 左クリック=Pos2 / スニーク+右クリック=決定 / スニーク+左クリック=解除"));
                sender.sendMessage(Text.info("/splatoon deathzone confirm [名前] - 選択中の Pos1〜Pos2 を即死エリアとして登録"));
                sender.sendMessage(Text.info("/splatoon deathzone remove <番号|名前> [ステージ] - 即死エリアを解除"));
                sender.sendMessage(Text.info("/splatoon deathzone list [ステージ] / clear [ステージ] - 一覧表示 / 全解除"));
                sender.sendMessage(Text.info("/splatoon deathzone particle [on|off|toggle] - パーティクル枠表示の ON/OFF（管理者パネルからも切替可）"));
            }
        }
    }

    private void pack(CommandSender sender, String[] args) {
        String action = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : (sender instanceof Player ? "apply" : "info");
        switch (action) {
            case "info" -> {
                ResourcePackManager rpm = plugin.resourcePacks();
                sender.sendMessage(Component.text("===== 3D 武器モデル＆インクパック情報 =====", NamedTextColor.AQUA));
                sender.sendMessage(Text.info("収録武器: メイン " + WeaponType.values().length
                        + "種 / サブ " + SubWeapon.values().length
                        + "種 / スペシャル " + SpecialType.values().length + "種 (計 "
                        + (WeaponType.values().length + SubWeapon.values().length + SpecialType.values().length) + " モデル) + 本家全12色インク"));
                sender.sendMessage(Text.info("Java パック自動送信: " + (plugin.settings().resourcePackEnabled ? "有効" : "無効")
                        + " / 配信方式: " + rpm.remoteStatus()
                        + (rpm.boundPort() > 0 ? " (内蔵HTTP ポート " + rpm.boundPort() + ")" : "")));
                if (rpm.isExternalJavaUrl()) {
                    sender.sendMessage(Text.info("Java 外部 URL: " + rpm.effectiveUrl(null)));
                }
                sender.sendMessage(Text.info("適用 SHA-1 (基本パック): " + rpm.activeJavaSha1Hex()));
                sender.sendMessage(Text.info("試合中限定インクパック: "
                        + (plugin.settings().resourcePackMatchOnlyInk ? "有効" : "無効")
                        + " / URL: " + rpm.effectiveInkUrl(sender instanceof Player p ? p : null)
                        + " / SHA-1: " + rpm.activeInkSha1Hex()));
                String geyserApiLabel = plugin.bedrock().localGeyserApi()
                        ? "Geyser有効"
                        : (plugin.bedrock().proxyMode() ? "Geyser有効(プロキシ)" : "Geyser未検出");
                String floodgateApiLabel = plugin.bedrock().localFloodgateApi()
                        ? "Floodgate有効"
                        : (plugin.bedrock().proxyMode() ? "Floodgate有効(プロキシ)" : "Floodgate未検出");
                sender.sendMessage(Text.info("GeyserMC 連携: " + rpm.geyserStatus()
                        + " / API検出: " + geyserApiLabel + ", " + floodgateApiLabel));
                sender.sendMessage(Text.info("出力フォルダ: " + rpm.packsDir().getPath()));
            }
            case "url" -> {
                if (!requireAdmin(sender)) {
                    return;
                }
                if (args.length < 3) {
                    sender.sendMessage(Text.info("使い方: /splatoon pack url <GitHub等のURL | local>"));
                    sender.sendMessage(Text.info("例: /splatoon pack url https://github.com/user/repo/releases/download/v1.0/Splatoon-Java-Pack.zip"));
                    return;
                }
                String raw = args[2].trim();
                if (raw.equalsIgnoreCase("local") || raw.equalsIgnoreCase("clear") || raw.equalsIgnoreCase("off")) {
                    plugin.getConfig().set("resource-pack.url", "");
                    plugin.getConfig().set("resource-pack.sha1", "");
                    plugin.saveConfig();
                    plugin.refreshResourcePacks();
                    sender.sendMessage(Text.success("Java リソースパックをローカル内蔵 HTTP 配信に戻しました。"));
                    return;
                }
                String normalized = ResourcePackManager.normalizeExternalUrl(raw);
                plugin.getConfig().set("resource-pack.url", normalized);
                plugin.getConfig().set("resource-pack.sha1", "");
                plugin.saveConfig();
                plugin.refreshResourcePacks();
                sender.sendMessage(Text.success("Java リソースパック外部 URL を設定しました: " + normalized));
                sender.sendMessage(Text.info("リモートから SHA-1 を自動取得中です。完了状況は /splatoon pack info で確認できます。"));
            }
            case "inkurl" -> {
                if (!requireAdmin(sender)) {
                    return;
                }
                if (args.length < 3) {
                    sender.sendMessage(Text.info("使い方: /splatoon pack inkurl <Splatoon-Java-Ink-Pack.zipのURL | auto>"));
                    return;
                }
                String raw = args[2].trim();
                if (raw.equalsIgnoreCase("auto") || raw.equalsIgnoreCase("local") || raw.equalsIgnoreCase("clear")) {
                    plugin.getConfig().set("resource-pack.ink-url", "");
                    plugin.getConfig().set("resource-pack.ink-sha1", "");
                    plugin.saveConfig();
                    plugin.refreshResourcePacks();
                    sender.sendMessage(Text.success("試合用インクパック URL を自動検出（内蔵 HTTP フォールバック付き）に戻しました。"));
                    return;
                }
                String normalized = ResourcePackManager.normalizeExternalUrl(raw);
                plugin.getConfig().set("resource-pack.ink-url", normalized);
                plugin.getConfig().set("resource-pack.ink-sha1", "");
                plugin.saveConfig();
                plugin.refreshResourcePacks();
                sender.sendMessage(Text.success("試合用インクパック外部 URL を設定しました: " + normalized));
            }
            case "bedrockurl" -> {
                if (!requireAdmin(sender)) {
                    return;
                }
                if (args.length < 3) {
                    sender.sendMessage(Text.info("使い方: /splatoon pack bedrockurl <GitHub等のURL | local>"));
                    return;
                }
                String raw = args[2].trim();
                if (raw.equalsIgnoreCase("local") || raw.equalsIgnoreCase("clear") || raw.equalsIgnoreCase("off")) {
                    plugin.getConfig().set("resource-pack.bedrock-url", "");
                    plugin.saveConfig();
                    plugin.refreshResourcePacks();
                    sender.sendMessage(Text.success("Bedrock パックを JAR 同梱版へ戻しました。"));
                    return;
                }
                String normalized = ResourcePackManager.normalizeExternalUrl(raw);
                plugin.getConfig().set("resource-pack.bedrock-url", normalized);
                plugin.saveConfig();
                plugin.refreshResourcePacks();
                sender.sendMessage(Text.success("Bedrock パック外部 URL を設定しました: " + normalized));
                sender.sendMessage(Text.info("ダウンロード後に Geyser へ自動同期されます（反映には /geyser reload または再起動）。"));
            }
            case "fetch" -> {
                if (!requireAdmin(sender)) {
                    return;
                }
                sender.sendMessage(Text.info("外部 URL からリソースパック情報（SHA-1 / Bedrock パック）を取得しています..."));
                plugin.resourcePacks().fetchRemoteAssetsAsync(msg -> sender.sendMessage(Text.success("取得完了: " + msg)));
            }
            case "sync" -> {
                if (!requireAdmin(sender)) {
                    return;
                }
                boolean ok = plugin.resourcePacks().syncToGeyser();
                if (ok) {
                    sender.sendMessage(Text.success("GeyserMC へカスタムマッピングと Bedrock 3D パックを同期しました ("
                            + plugin.resourcePacks().geyserStatus() + ")。反映にはサーバー再起動または /geyser reload を実行してください。"));
                } else {
                    sender.sendMessage(Text.error("GeyserMC 同期に失敗しました: " + plugin.resourcePacks().geyserStatus()));
                }
            }
            default -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.info("コンソールからは /splatoon pack info または /splatoon pack sync を使用してください。"));
                    return;
                }
                if (plugin.bedrock().isBedrock(player)) {
                    sender.sendMessage(Text.info("Bedrock 版は GeyserMC の Bedrock 3D パックが自動適用されます。"));
                    return;
                }
                if (plugin.resourcePacks().sendToPlayer(player)) {
                    sender.sendMessage(Text.success("Java 版 3D 武器モデルパックを送信しました。画面の確認ダイアログを承認してください。"));
                } else {
                    sender.sendMessage(Text.error("リソースパック配信が無効、または HTTP サーバーが起動していません。"));
                }
            }
        }
    }

    private void rank(CommandSender sender, String[] args) {
        if (args.length >= 2) {
            String sub = args[1].toLowerCase(Locale.ROOT);
            if (sub.equals("set") || sub.equals("setlevel") || sub.equals("addpoint")
                    || sub.equals("addexp") || sub.equals("reset")) {
                rankAdmin(sender, sub, args);
                return;
            }
            RankManager.Record target = plugin.ranks().findByName(args[1]);
            if (target == null) {
                sender.sendMessage(Text.error("プレイヤー '" + args[1] + "' の戦績が見つかりません。"));
                return;
            }
            sendRankProfile(sender, target);
            return;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Text.info("使い方: /splatoon rank <プレイヤー名> または /splatoon rank set|addpoint|addexp|reset ..."));
            return;
        }
        sendRankProfile(sender, plugin.ranks().record(player));
    }

    private void rankAdmin(CommandSender sender, String op, String[] args) {
        if (!requireAdmin(sender)) {
            return;
        }
        if (args.length < 3) {
            sender.sendMessage(Text.info("使い方: /splatoon rank set <プレイヤー> <ウデマエ> | setlevel <プレイヤー> <Lv> | addpoint <プレイヤー> <数値> | addexp <プレイヤー> <数値> | reset <プレイヤー>"));
            return;
        }
        RankManager.Record rec = plugin.ranks().findByName(args[2]);
        if (rec == null) {
            sender.sendMessage(Text.error("プレイヤー '" + args[2] + "' が見つかりません（オンラインまたは記録済みである必要があります）。"));
            return;
        }
        switch (op) {
            case "set" -> {
                if (args.length < 4) {
                    sender.sendMessage(Text.info("使い方: /splatoon rank set <プレイヤー> <C-|C|C+|B-|B|B+|A-|A|A+|S|S+0..S+50>"));
                    return;
                }
                Udemae parsed = Udemae.parse(args[3]);
                if (parsed == null) {
                    sender.sendMessage(Text.error("不正なウデマエです: " + args[3] + " (例: C-, B+, S, S+0, S+10)"));
                    return;
                }
                plugin.ranks().setUdemae(rec, parsed);
                sender.sendMessage(Text.success(rec.lastName + " のウデマエを " + parsed.displayName() + " に設定しました。"));
            }
            case "setlevel" -> {
                if (args.length < 4) {
                    sender.sendMessage(Text.info("使い方: /splatoon rank setlevel <プレイヤー> <レベル(1-99)> [プレステージ]"));
                    return;
                }
                int lv;
                int prestige = rec.prestige;
                try {
                    lv = Integer.parseInt(args[3]);
                    if (args.length >= 5) {
                        prestige = Integer.parseInt(args[4]);
                    }
                } catch (NumberFormatException ex) {
                    sender.sendMessage(Text.error("整数で指定してください: " + args[3]));
                    return;
                }
                plugin.ranks().setLevel(rec, lv, prestige);
                sender.sendMessage(Text.success(rec.lastName + " のランクを " + rec.rankLabel() + " に設定しました。"));
            }
            case "addpoint" -> {
                if (args.length < 4) {
                    sender.sendMessage(Text.info("使い方: /splatoon rank addpoint <プレイヤー> <ポイント>"));
                    return;
                }
                int pts;
                try {
                    pts = Integer.parseInt(args[3]);
                } catch (NumberFormatException ex) {
                    sender.sendMessage(Text.error("整数で指定してください: " + args[3]));
                    return;
                }
                plugin.ranks().addPoints(rec, pts);
                sender.sendMessage(Text.success(rec.lastName + " に " + pts + "p を加算しました → 現在: "
                        + rec.udemae.displayName() + " " + rec.udemaePoints + "/" + rec.udemae.pointsToNext() + "p"
                        + (rec.inPromotion ? " [昇格戦中]" : "")));
            }
            case "addexp" -> {
                if (args.length < 4) {
                    sender.sendMessage(Text.info("使い方: /splatoon rank addexp <プレイヤー> <経験値>"));
                    return;
                }
                int exp;
                try {
                    exp = Integer.parseInt(args[3]);
                } catch (NumberFormatException ex) {
                    sender.sendMessage(Text.error("整数で指定してください: " + args[3]));
                    return;
                }
                int ups = plugin.ranks().addExp(rec, exp);
                sender.sendMessage(Text.success(rec.lastName + " に " + exp + " EXP を加算しました → 現在: "
                        + rec.rankLabel() + " (" + rec.exp + "/" + rec.expNeededForNextLevel() + ")"
                        + (ups > 0 ? " [+" + ups + " LvUP!]" : "")));
            }
            case "reset" -> {
                plugin.ranks().resetRecord(rec);
                sender.sendMessage(Text.success(rec.lastName + " のランク・ウデマエ・戦績をリセットしました。"));
            }
        }
    }

    private void sendRankProfile(CommandSender sender, RankManager.Record rec) {
        sender.sendMessage(Component.text("===== " + rec.lastName + " のランク・ウデマエ =====",
                NamedTextColor.AQUA, TextDecoration.BOLD));
        String udemaeLine = rec.inPromotion
                ? rec.udemae.displayName() + " 【昇格戦中: " + rec.promoWins + "勝 " + rec.promoLosses
                        + "敗 (あと" + (RankManager.PROMOTION_WINS_NEEDED - rec.promoWins) + "勝で "
                        + rec.udemae.next().displayName() + ")】"
                : rec.udemae.displayName() + "  " + rec.udemaePoints + "/" + rec.udemae.pointsToNext() + "p  ["
                        + RankManager.progressBar(Math.max(0, rec.udemaePoints), rec.udemae.pointsToNext(), 10) + "]";
        sender.sendMessage(Component.text("ガチウデマエ (ガチマッチ専用): ", NamedTextColor.GRAY)
                .append(Component.text(udemaeLine, rec.udemae.color(), TextDecoration.BOLD)));
        sender.sendMessage(Text.info("ランク: " + rec.rankLabel() + "  (" + rec.exp + "/"
                + rec.expNeededForNextLevel() + " EXP)  ["
                + RankManager.progressBar(rec.exp, rec.expNeededForNextLevel(), 10) + "]"));
        sender.sendMessage(Text.info("戦績: " + rec.wins + "勝 " + rec.losses + "敗 " + rec.draws + "分"
                + " (勝率 " + String.format(Locale.ROOT, "%.1f%%", rec.winRate())
                + " / 連勝 " + rec.winStreak + " / 最高 " + rec.bestWinStreak + ")"));
        sender.sendMessage(Text.info("総塗り: " + rec.totalPainted + " ブロック / K"
                + rec.totalKills + " D" + rec.totalDeaths
                + " (K/D " + String.format(Locale.ROOT, "%.2f", rec.kdRatio()) + ")"));
        sender.sendMessage(Text.info("表彰メダル: 金 " + rec.goldMedals + " / 銀 " + rec.silverMedals));
    }

    private void top(CommandSender sender, String[] args) {
        RankManager.LeaderboardKind kind = args.length >= 2
                ? RankManager.LeaderboardKind.parse(args[1])
                : RankManager.LeaderboardKind.UDEMAE;
        List<RankManager.Record> top = plugin.ranks().leaderboard(kind, 10);
        sender.sendMessage(Component.text("===== スプラトゥーン ランキング TOP 10 (" + kind.displayName() + ") =====",
                NamedTextColor.GOLD, TextDecoration.BOLD));
        if (top.isEmpty()) {
            sender.sendMessage(Text.info("まだ戦績データがありません。"));
            return;
        }
        for (int i = 0; i < top.size(); i++) {
            RankManager.Record r = top.get(i);
            String detail = switch (kind) {
                case UDEMAE -> r.udemae.displayName() + " (" + r.udemaePoints + "p) / " + r.wins + "勝";
                case RANK -> r.rankLabel() + " (" + r.exp + " EXP) / " + r.udemae.displayName();
                case WINS -> r.wins + "勝 " + r.losses + "敗 ("
                        + String.format(Locale.ROOT, "%.1f%%", r.winRate()) + ")";
                case PAINT -> r.totalPainted + " ブロック / " + r.udemae.displayName();
            };
            sender.sendMessage(Component.text("#" + (i + 1) + " ", NamedTextColor.YELLOW, TextDecoration.BOLD)
                    .append(Component.text(r.lastName + " ", NamedTextColor.WHITE))
                    .append(Component.text("- " + detail, NamedTextColor.GRAY)));
        }
    }

    // ------------------------------------------------------------------
    // Paint Wand (Paintable / Non-paintable block selection & visualizer)
    // ------------------------------------------------------------------

    private void wand(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return;
        }
        String action = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "toggle";
        switch (action) {
            case "on" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(Text.error("ワンド ON はプレイヤーのみ実行できます。"));
                    return;
                }
                plugin.paintWand().setEnabled(p, true);
            }
            case "off" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(Text.error("ワンド OFF はプレイヤーのみ実行できます。"));
                    return;
                }
                plugin.paintWand().setEnabled(p, false);
            }
            case "toggle" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(Text.info("使い方: /splatoon wand list [ステージ名]"));
                    return;
                }
                plugin.paintWand().toggle(p);
            }
            case "paintable", "allow", "green" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return;
                }
                if (!plugin.paintWand().isEnabled(p)) {
                    plugin.paintWand().setEnabled(p, true);
                }
                plugin.paintWand().setMode(p, PaintWandManager.WandMode.PAINTABLE);
            }
            case "unpaintable", "deny", "block", "red" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return;
                }
                if (!plugin.paintWand().isEnabled(p)) {
                    plugin.paintWand().setEnabled(p, true);
                }
                plugin.paintWand().setMode(p, PaintWandManager.WandMode.UNPAINTABLE);
            }
            case "area", "range", "cuboid" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return;
                }
                if (!plugin.paintWand().isEnabled(p)) {
                    plugin.paintWand().setEnabled(p, true);
                }
                plugin.paintWand().setShape(p, PaintWandManager.SelectShape.AREA);
            }
            case "single", "point" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return;
                }
                if (!plugin.paintWand().isEnabled(p)) {
                    plugin.paintWand().setEnabled(p, true);
                }
                plugin.paintWand().setShape(p, PaintWandManager.SelectShape.SINGLE);
            }
            case "view", "show", "preview" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return;
                }
                boolean next = args.length >= 3
                        ? args[2].equalsIgnoreCase("on") || args[2].equalsIgnoreCase("true")
                        : !plugin.paintWand().isPreviewVisible(p);
                plugin.paintWand().setPreview(p, next);
            }
            case "list", "info" -> {
                Stage stage = args.length >= 3
                        ? plugin.stages().get(args[2])
                        : (sender instanceof Player p
                        ? plugin.paintWand().resolveTargetStage(p, null)
                        : plugin.stages().selected());
                plugin.paintWand().sendList(sender, stage);
            }
            case "only-selected", "whitelist" -> {
                if (!ensureNoMatch(sender)) {
                    return;
                }
                Stage stage = sender instanceof Player p
                        ? plugin.paintWand().resolveTargetStage(p, null)
                        : plugin.stages().selected();
                if (stage == null) {
                    sender.sendMessage(Text.error("ステージが選択されていません。"));
                    return;
                }
                boolean val = args.length >= 3
                        ? args[2].equalsIgnoreCase("on") || args[2].equalsIgnoreCase("true")
                        : !stage.onlySelectedPaintable();
                stage.setOnlySelectedPaintable(val);
                plugin.stages().save();
                reloadIfSelected(stage);
                sender.sendMessage(Text.success("ステージ '" + stage.name() + "' の「指定ブロックのみ塗れるモード」を "
                        + (val ? "ON（ホワイトリスト）" : "OFF（通常走査＋追加・除外）") + " にしました。"));
            }
            case "clear" -> {
                if (!ensureNoMatch(sender)) {
                    return;
                }
                Stage stage = sender instanceof Player p
                        ? plugin.paintWand().resolveTargetStage(p, null)
                        : plugin.stages().selected();
                if (stage == null) {
                    sender.sendMessage(Text.error("ステージが選択されていません。"));
                    return;
                }
                String scope = args.length >= 3 ? args[2].toLowerCase(Locale.ROOT) : "all";
                switch (scope) {
                    case "paintable", "green" -> {
                        int n = stage.paintableBlocks().size();
                        for (Stage.BlockPos bp : new ArrayList<>(stage.paintableBlocks())) {
                            stage.clearBlockMark(bp.x(), bp.y(), bp.z());
                        }
                        plugin.stages().save();
                        reloadIfSelected(stage);
                        sender.sendMessage(Text.success("ステージ '" + stage.name() + "' の塗れる指定 (" + n + " 件) を全解除しました。"));
                    }
                    case "unpaintable", "red" -> {
                        int n = stage.unpaintableBlocks().size();
                        for (Stage.BlockPos bp : new ArrayList<>(stage.unpaintableBlocks())) {
                            stage.clearBlockMark(bp.x(), bp.y(), bp.z());
                        }
                        plugin.stages().save();
                        reloadIfSelected(stage);
                        sender.sendMessage(Text.success("ステージ '" + stage.name() + "' の塗れない指定 (" + n + " 件) を全解除しました。"));
                    }
                    default -> {
                        int n = stage.paintableBlocks().size() + stage.unpaintableBlocks().size();
                        stage.clearAllPaintMarks();
                        plugin.stages().save();
                        reloadIfSelected(stage);
                        sender.sendMessage(Text.success("ステージ '" + stage.name() + "' の塗り指定 (計 " + n + " 件) をすべて解除しました。"));
                    }
                }
            }
            default -> {
                sender.sendMessage(Component.text("===== 塗り設定ワンド =====", NamedTextColor.AQUA, TextDecoration.BOLD));
                sender.sendMessage(Text.info("/splatoon wand [on|off|toggle] - ワンドモード＆可視化の ON/OFF"));
                sender.sendMessage(Text.info("/splatoon wand paintable|unpaintable - 🟢塗れる指定 / 🔴塗れない指定へ切替"));
                sender.sendMessage(Text.info("/splatoon wand view [on|off] - 選択中ブロックのパーティクル表示 ON/OFF"));
                sender.sendMessage(Text.info("/splatoon wand list [ステージ名] - 選択済みブロック数と座標を表示"));
                sender.sendMessage(Text.info("/splatoon wand only-selected <on|off> - 塗れる指定ブロックのみ塗装可能にする"));
                sender.sendMessage(Text.info("/splatoon wand clear [all|paintable|unpaintable] - 指定を一括解除"));
                sender.sendMessage(Text.info("ワンド操作: 右クリック=選択 / 左クリック=解除 / スニーク+右クリック=モード切替"));
            }
        }
    }

    // ------------------------------------------------------------------
    // Plaza (Squid-form hub zone backed by a WorldGuard region)
    // ------------------------------------------------------------------

    private void plaza(CommandSender sender, String[] args) {
        String action = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "info";
        if (!action.equals("info") && !requireAdmin(sender)) {
            return;
        }
        switch (action) {
            case "set" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("広場の設定はプレイヤーがワールド内で実行してください。"));
                    return;
                }
                org.bukkit.World world = player.getWorld();
                String regionId = args.length >= 3 ? args[2] : null;
                ProtectedRegion region = null;
                if (regionId != null) {
                    region = plugin.stages().region(world, regionId);
                } else {
                    // Auto-detect highest-priority non-global WorldGuard region at the player's feet.
                    var rm = plugin.stages().regionManager(world);
                    if (rm != null) {
                        var loc = player.getLocation();
                        var set = rm.getApplicableRegions(
                                com.sk89q.worldedit.math.BlockVector3.at(
                                        loc.getBlockX(), loc.getBlockY(), loc.getBlockZ()));
                        for (ProtectedRegion r : set) {
                            if (!StageManager.GLOBAL_REGION.equals(r.getId()) && r.isPhysicalArea()) {
                                region = r;
                                regionId = r.getId();
                                break;
                            }
                        }
                    }
                }
                if (region == null || !region.isPhysicalArea()) {
                    sender.sendMessage(Text.error(regionId == null
                            ? "現在地に WorldGuard リージョンが見つかりません。/rg define plaza で作成するか /splatoon plaza set <リージョン名> を指定してください。"
                            : "ワールド '" + world.getName() + "' に WorldGuard リージョン '" + regionId + "' が見つかりません。"));
                    return;
                }
                plugin.getConfig().set("plaza.enabled", true);
                plugin.getConfig().set("plaza.world", world.getName());
                plugin.getConfig().set("plaza.region", regionId);
                plugin.saveConfig();
                plugin.applySettingsFromConfig();
                sender.sendMessage(Text.success("広場を設定しました: " + world.getName() + " / リージョン " + regionId
                        + " (" + StageManager.describeBounds(region) + ")"));
                sender.sendMessage(Text.info("このエリア内でスニーク（しゃがみ）するとイカに変身できます！"));
            }
            case "clear", "remove" -> {
                plugin.getConfig().set("plaza.world", "");
                plugin.getConfig().set("plaza.region", "");
                plugin.saveConfig();
                plugin.applySettingsFromConfig();
                sender.sendMessage(Text.success("広場の設定を解除しました。"));
            }
            case "on", "off" -> {
                boolean enabled = action.equals("on");
                plugin.getConfig().set("plaza.enabled", enabled);
                plugin.saveConfig();
                plugin.applySettingsFromConfig();
                sender.sendMessage(Text.success("広場のイカ化機能を " + (enabled ? "ON" : "OFF") + " にしました。"));
            }
            case "info" -> {
                PlazaManager pm = plugin.plaza();
                sender.sendMessage(Component.text("===== スプラトゥーン 広場（イカ化エリア） =====",
                        NamedTextColor.AQUA, TextDecoration.BOLD));
                if (pm.worldName().isEmpty() || pm.regionId().isEmpty()) {
                    sender.sendMessage(Text.info("未設定（/splatoon plaza set <WorldGuardリージョン名> で設定）"));
                    return;
                }
                org.bukkit.World w = org.bukkit.Bukkit.getWorld(pm.worldName());
                ProtectedRegion rg = w == null ? null : plugin.stages().region(w, pm.regionId());
                sender.sendMessage(Text.info("状態: " + (plugin.settings().plazaEnabled ? "ON" : "OFF")
                        + " / ワールド: " + pm.worldName() + " / リージョン: " + pm.regionId()));
                sender.sendMessage(Text.info("範囲: " + StageManager.describeBounds(rg)
                        + " / 現在イカ化中: " + pm.activeSquidCount() + " 人"));
            }
            default -> {
                sender.sendMessage(Text.info("使い方: /splatoon plaza set [リージョン名] | clear | on | off | info"));
            }
        }
    }

    // ------------------------------------------------------------------
    // Clans & Tournaments (クラン / 大会トーナメント)
    // ------------------------------------------------------------------

    private void clan(CommandSender sender, String[] args) {
        String sub = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "info";
        if (sub.equals("top") || sub.equals("rank") || sub.equals("ranking")) {
            plugin.clans().sendClanTop(sender);
            return;
        }
        if (sub.equals("info") && args.length >= 3) {
            plugin.clans().sendClanInfo(sender, args[2]);
            return;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
            return;
        }
        switch (sub) {
            case "create" -> {
                if (args.length < 4) {
                    player.sendMessage(Text.info("使い方: /spl clan create <タグ(2-6文字)> <クラン名>"));
                    return;
                }
                plugin.clans().createClan(player, args[2], args[3]);
            }
            case "invite" -> {
                if (args.length < 3) {
                    player.sendMessage(Text.info("使い方: /spl clan invite <プレイヤー名>"));
                    return;
                }
                plugin.clans().invite(player, args[2]);
            }
            case "join" -> {
                if (args.length < 3) {
                    player.sendMessage(Text.info("使い方: /spl clan join <タグ>"));
                    return;
                }
                plugin.clans().joinClan(player, args[2]);
            }
            case "leave", "quit" -> plugin.clans().leaveClan(player);
            default -> plugin.clans().sendClanInfo(player, null);
        }
    }

    private void tournament(CommandSender sender, String[] args) {
        String sub = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "status";
        switch (sub) {
            case "create" -> {
                if (!requireAdmin(sender)) return;
                if (args.length < 3) {
                    sender.sendMessage(Text.info("使い方: /spl tournament create <大会名>"));
                    return;
                }
                plugin.clans().createTournament(args[2]);
            }
            case "join", "entry" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("プレイヤーのみ参加できます。"));
                    return;
                }
                plugin.clans().joinTournament(player);
            }
            case "start" -> {
                if (!requireAdmin(sender)) return;
                plugin.clans().startTournament(sender);
            }
            case "report", "win" -> {
                if (!requireAdmin(sender)) return;
                if (args.length < 3) {
                    sender.sendMessage(Text.info("使い方: /spl tournament report <勝者名またはタグ>"));
                    return;
                }
                plugin.clans().reportTournamentWinner(sender, args[2]);
            }
            default -> plugin.clans().sendTournamentStatus(sender);
        }
    }

    // ------------------------------------------------------------------
    // Event Challenges (イベントマッチ)
    // ------------------------------------------------------------------

    private void eventMatch(CommandSender sender, String[] args) {
        String sub = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "status";
        switch (sub) {
            case "start" -> {
                if (!requireAdmin(sender)) return;
                if (args.length < 3) {
                    sender.sendMessage(Text.info("使い方: /spl event start <high_jump|fog|infinite_ink|random|roller_brush|charger|trizooka>"));
                    return;
                }
                EventMatchManager.EventMode mode = EventMatchManager.EventMode.byId(args[2]);
                if (mode == null || mode == EventMatchManager.EventMode.NONE) {
                    sender.sendMessage(Text.error("イベント '" + args[2] + "' が見つかりません。"));
                    return;
                }
                plugin.events().startEvent(mode);
            }
            case "stop", "end", "off" -> {
                if (!requireAdmin(sender)) return;
                plugin.events().stopEvent();
            }
            case "top", "rank", "leaderboard" -> plugin.events().sendLeaderboard(sender);
            default -> plugin.events().sendStatus(sender);
        }
    }

    // ------------------------------------------------------------------
    // Splatfest (フェス: 3勢力投票・ホラガイくじ・倍マッチ・結果発表)
    // ------------------------------------------------------------------

    private void fest(CommandSender sender, String[] args) {
        String sub = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "status";
        switch (sub) {
            case "start" -> {
                if (!requireAdmin(sender)) return;
                if (args.length < 6) {
                    sender.sendMessage(Text.info("使い方: /spl fest start <お題> <勢力1> <勢力2> <勢力3>"));
                    return;
                }
                plugin.splatfest().startFest(args[2], args[3], args[4], args[5]);
            }
            case "phase" -> {
                if (!requireAdmin(sender)) return;
                if (args.length < 3) {
                    sender.sendMessage(Text.info("使い方: /spl fest phase <sneak|active|halftime>"));
                    return;
                }
                SplatfestManager.Phase p = switch (args[2].toLowerCase(Locale.ROOT)) {
                    case "sneak", "sneak_peek", "yobi" -> SplatfestManager.Phase.SNEAK_PEEK;
                    case "active", "main", "start" -> SplatfestManager.Phase.ACTIVE;
                    case "halftime", "half", "tricolor" -> SplatfestManager.Phase.HALFTIME;
                    default -> null;
                };
                if (p == null) {
                    sender.sendMessage(Text.error("フェーズは sneak / active / halftime のいずれかを指定してください。"));
                    return;
                }
                plugin.splatfest().setPhase(p);
            }
            case "finish", "end", "results" -> {
                if (!requireAdmin(sender)) return;
                plugin.splatfest().finishFest();
            }
            case "vote" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("プレイヤーのみ投票できます。"));
                    return;
                }
                if (args.length < 3) {
                    player.sendMessage(Text.info("使い方: /spl fest vote <1|2|3>"));
                    return;
                }
                try {
                    int idx = Integer.parseInt(args[2]) - 1;
                    plugin.splatfest().vote(player, idx);
                } catch (NumberFormatException ex) {
                    player.sendMessage(Text.error("勢力番号は 1 / 2 / 3 で指定してください。"));
                }
            }
            case "gacha", "shell", "くじ" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return;
                }
                plugin.splatfest().rollGacha(player);
            }
            default -> plugin.splatfest().sendStatus(sender);
        }
    }

    // ------------------------------------------------------------------
    // Anarchy Challenge & X Battle (バンカラチャレンジ / Xマッチ)
    // ------------------------------------------------------------------

    private void challenge(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
            return;
        }
        String sub = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "status";
        switch (sub) {
            case "start", "begin", "join" -> plugin.competitive().startChallenge(player);
            case "abort", "cancel", "stop" -> plugin.competitive().abortChallenge(player);
            default -> plugin.competitive().sendChallengeStatus(player);
        }
    }

    private void xmatch(CommandSender sender, String[] args) {
        String sub = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "status";
        if (sub.equals("top") || sub.equals("rank") || sub.equals("leaderboard")) {
            RuleType rule = args.length >= 3 ? RuleType.byName(args[2]) : RuleType.SPLAT_ZONES;
            plugin.competitive().sendXLeaderboard(sender, rule);
            return;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Text.info("使い方: /splatoon xmatch top <zones|tower|rainmaker|clam>"));
            return;
        }
        switch (sub) {
            case "enter", "toggle", "on", "off", "start" -> plugin.competitive().toggleXMode(player);
            default -> plugin.competitive().sendXStatus(player);
        }
    }

    // ------------------------------------------------------------------
    // Profile, Splashtag Nameplate, Badges & Weapon Freshness (プロフィール)
    // ------------------------------------------------------------------

    private void profile(CommandSender sender, String[] args) {
        String root = args[0].toLowerCase(Locale.ROOT);
        String sub = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT)
                : (root.equals("badges") || root.equals("achievements") ? "badges"
                : (root.equals("freshness") ? "freshness" : "view"));

        if (!(sender instanceof Player player)) {
            if (args.length >= 2) {
                ProfileManager.PlayerProfile found = plugin.profiles().findByName(args[1]);
                if (found != null) {
                    plugin.profiles().sendProfileView(sender, found);
                    return;
                }
            }
            sender.sendMessage(Text.info("使い方: /splatoon profile <プレイヤー名>"));
            return;
        }

        ProfileManager.PlayerProfile p = plugin.profiles().profile(player);
        switch (sub) {
            case "view" -> {
                plugin.profiles().sendProfileView(player, p);
                player.sendMessage(Component.text(" 編集: /spl profile title <前半> <後半> | plate <色> | badge <1-3> <ID> | badges | freshness",
                        NamedTextColor.GRAY));
            }
            case "titles", "titlelist" -> {
                player.sendMessage(Text.info("解放済み二つ名（前半）: " + String.join(" / ", p.unlockedPrefixes)));
                player.sendMessage(Text.info("解放済み二つ名（後半）: " + String.join(" / ", p.unlockedSuffixes)));
                player.sendMessage(Component.text("変更: /spl profile title <前半> <後半>", NamedTextColor.GRAY));
            }
            case "title" -> {
                if (args.length < 4) {
                    player.sendMessage(Text.info("使い方: /spl profile title <前半> <後半>（一覧: /spl profile titles）"));
                    return;
                }
                String pre = args[2];
                String suf = args[3];
                if (!p.unlockedPrefixes.contains(pre)) {
                    player.sendMessage(Text.error("前半二つ名「" + pre + "」は未解放です（/spl profile titles で確認）。"));
                    return;
                }
                if (!p.unlockedSuffixes.contains(suf)) {
                    player.sendMessage(Text.error("後半二つ名「" + suf + "」は未解放です（/spl profile titles で確認）。"));
                    return;
                }
                p.titlePrefix = pre;
                p.titleSuffix = suf;
                plugin.profiles().save();
                player.sendMessage(Text.success("二つ名を更新しました: ").append(plugin.profiles().formatSplashtag(p)));
            }
            case "plate" -> {
                if (args.length < 3) {
                    StringBuilder styles = new StringBuilder();
                    for (ProfileManager.PlateStyle st : ProfileManager.PlateStyle.values()) {
                        if (!styles.isEmpty()) styles.append(", ");
                        styles.append(st.id()).append("(").append(st.displayName()).append(")");
                    }
                    player.sendMessage(Text.info("プレート一覧: " + styles));
                    return;
                }
                p.plateStyle = ProfileManager.PlateStyle.byId(args[2]);
                plugin.profiles().save();
                player.sendMessage(Text.success("プレートを変更しました: ").append(plugin.profiles().formatSplashtag(p)));
            }
            case "badge" -> {
                if (args.length < 4) {
                    player.sendMessage(Text.info("使い方: /spl profile badge <1|2|3> <バッジID|clear>"));
                    return;
                }
                int slotIdx;
                try {
                    slotIdx = Integer.parseInt(args[2]) - 1;
                } catch (NumberFormatException ex) {
                    player.sendMessage(Text.error("スロット番号は 1〜3 で指定してください。"));
                    return;
                }
                if (slotIdx < 0 || slotIdx >= 3) {
                    player.sendMessage(Text.error("スロット番号は 1〜3 で指定してください。"));
                    return;
                }
                String badgeId = args[3].toLowerCase(Locale.ROOT);
                if (badgeId.equals("clear") || badgeId.equals("none")) {
                    p.equippedBadges[slotIdx] = null;
                    plugin.profiles().save();
                    player.sendMessage(Text.info("バッジスロット " + (slotIdx + 1) + " を外しました。"));
                    return;
                }
                if (!p.unlockedBadges.contains(badgeId)) {
                    player.sendMessage(Text.error("バッジ '" + badgeId + "' は未解放です（/spl profile badges で確認）。"));
                    return;
                }
                p.equippedBadges[slotIdx] = badgeId;
                plugin.profiles().save();
                player.sendMessage(Text.success("バッジを装備しました: ").append(plugin.profiles().formatSplashtag(p)));
            }
            case "badges", "achievements" -> {
                player.sendMessage(Component.text("━━━━ 実績＆バッジ一覧 (" + p.unlockedBadges.size() + "個解放) ━━━━",
                        NamedTextColor.GOLD, TextDecoration.BOLD));
                for (ProfileManager.Achievement a : ProfileManager.Achievement.values()) {
                    boolean unlocked = p.unlockedBadges.contains(a.id());
                    player.sendMessage(Component.text(unlocked ? " ✔ " : " ✖ ", unlocked ? NamedTextColor.GREEN : NamedTextColor.DARK_GRAY)
                            .append(Component.text(a.icon() + " " + a.displayName(), unlocked ? a.color() : NamedTextColor.GRAY, TextDecoration.BOLD))
                            .append(Component.text(" [" + a.id() + "] — " + a.requirement(), NamedTextColor.DARK_GRAY)));
                }
            }
            case "freshness" -> {
                if (args.length >= 3) {
                    WeaponType wt = WeaponType.byId(args[2]);
                    if (wt == null) {
                        player.sendMessage(Text.error("ブキ '" + args[2] + "' が見つかりません。"));
                        return;
                    }
                    int exp = p.weaponExp.getOrDefault(wt.id(), 0);
                    int stars = p.weaponFreshnessStars(wt.id());
                    int wins = p.weaponWins.getOrDefault(wt.id(), 0);
                    int next = stars < ProfileManager.FRESHNESS_THRESHOLDS.length
                            ? ProfileManager.FRESHNESS_THRESHOLDS[stars] : exp;
                    player.sendMessage(Text.info(wt.displayName() + ": ★" + stars + " (" + exp + " / " + next + " pt | " + wins + "勝)"));
                    return;
                }
                player.sendMessage(Component.text("━━━━ ブキ熟練度（上位10ブキ） ━━━━", NamedTextColor.AQUA, TextDecoration.BOLD));
                List<Map.Entry<String, Integer>> list = new ArrayList<>(p.weaponExp.entrySet());
                list.sort(java.util.Comparator.comparingInt((Map.Entry<String, Integer> e) -> e.getValue()).reversed());
                if (list.isEmpty()) {
                    player.sendMessage(Component.text(" まだ試合で使用したブキがありません。", NamedTextColor.GRAY));
                } else {
                    for (int i = 0; i < Math.min(10, list.size()); i++) {
                        String wid = list.get(i).getKey();
                        int exp = list.get(i).getValue();
                        int stars = p.weaponFreshnessStars(wid);
                        int wins = p.weaponWins.getOrDefault(wid, 0);
                        WeaponType wt = WeaponType.byId(wid);
                        String wname = wt != null ? wt.displayName() : wid;
                        player.sendMessage(Component.text(" ★" + stars + " ", NamedTextColor.GOLD, TextDecoration.BOLD)
                                .append(Component.text(wname, NamedTextColor.WHITE))
                                .append(Component.text(" (" + exp + " pt / " + wins + "勝)", NamedTextColor.GRAY)));
                    }
                }
            }
            default -> {
                ProfileManager.PlayerProfile other = plugin.profiles().findByName(args[1]);
                if (other != null) {
                    plugin.profiles().sendProfileView(player, other);
                } else {
                    player.sendMessage(Text.error("プレイヤーまたはサブコマンド '" + args[1] + "' が見つかりません。"));
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Spyke / Murch (スパイキー: クリーニング・かけら付与・サザエ再抽選)
    // ------------------------------------------------------------------

    private void spyke(CommandSender sender, String[] args) {
        String sub = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "info";
        if (sub.equals("givesnail") || sub.equals("givechunk")) {
            if (!requireAdmin(sender)) return;
            if (sub.equals("givesnail")) {
                if (args.length < 4) {
                    sender.sendMessage(Text.info("使い方: /splatoon spyke givesnail <プレイヤー> <個数>"));
                    return;
                }
                EconomyManager.Wallet w = plugin.economy().findByName(args[2]);
                if (w == null) {
                    sender.sendMessage(Text.error("プレイヤー '" + args[2] + "' が見つかりません。"));
                    return;
                }
                try {
                    int amt = Integer.parseInt(args[3]);
                    plugin.economy().addSeaSnails(w, amt);
                    sender.sendMessage(Text.success(w.lastName + " にスーパーサザエを " + amt + "個 付与しました（計 " + w.seaSnails + "個）。"));
                } catch (NumberFormatException ex) {
                    sender.sendMessage(Text.error("個数は整数で指定してください。"));
                }
                return;
            }
            if (args.length < 5) {
                sender.sendMessage(Text.info("使い方: /splatoon spyke givechunk <プレイヤー> <ギアパワー名> <個数>"));
                return;
            }
            EconomyManager.Wallet w = plugin.economy().findByName(args[2]);
            GearAbility ab = GearAbility.byName(args[3]);
            if (w == null || ab == null) {
                sender.sendMessage(Text.error("プレイヤーまたはギアパワー名が無効です。"));
                return;
            }
            try {
                int amt = Integer.parseInt(args[4]);
                plugin.economy().addChunks(w, ab, amt);
                sender.sendMessage(Text.success(w.lastName + " に「" + ab.displayName() + "」のかけらを " + amt + "個 付与しました。"));
            } catch (NumberFormatException ex) {
                sender.sendMessage(Text.error("個数は整数で指定してください。"));
            }
            return;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
            return;
        }
        if (plugin.games().isPlaying(player)) {
            player.sendMessage(Text.error("試合中はギアの改造ができません。"));
            return;
        }

        EconomyManager.Wallet w = plugin.economy().wallet(player);
        switch (sub) {
            case "scrub", "clean" -> {
                GearSlot slot = args.length >= 3 ? parseGearSlot(args[2]) : null;
                if (slot == null) {
                    player.sendMessage(Text.info("使い方: /splatoon spyke scrub <head|clothing|shoes> （費用 "
                            + EconomyManager.SCRUB_COST + " ゲソ）"));
                    return;
                }
                plugin.economy().scrubEquippedGear(player, slot);
            }
            case "add", "attach" -> {
                GearSlot slot = args.length >= 3 ? parseGearSlot(args[2]) : null;
                GearAbility ab = args.length >= 4 ? GearAbility.byName(args[3]) : null;
                if (slot == null || ab == null) {
                    player.sendMessage(Text.info("使い方: /splatoon spyke add <head|clothing|shoes> <ギアパワー名>"));
                    return;
                }
                plugin.economy().addChunkToEquippedGear(player, slot, ab);
            }
            case "reroll", "snail" -> {
                GearSlot slot = args.length >= 3 ? parseGearSlot(args[2]) : null;
                if (slot == null) {
                    player.sendMessage(Text.info("使い方: /splatoon spyke reroll <head|clothing|shoes> （スーパーサザエ 1個）"));
                    return;
                }
                plugin.economy().rerollEquippedGear(player, slot);
            }
            case "chunks", "list" -> {
                player.sendMessage(Text.info("所持ギアパワーのかけら（スーパーサザエ: " + w.seaSnails + "個）:"));
                if (w.abilityChunks.isEmpty()) {
                    player.sendMessage(Component.text(" まだかけらを持っていません。クリーニングで集めましょう！", NamedTextColor.GRAY));
                } else {
                    for (Map.Entry<GearAbility, Integer> e : w.abilityChunks.entrySet()) {
                        player.sendMessage(Component.text(" • " + e.getKey().displayName()
                                + " (" + e.getKey().name() + "): " + e.getValue() + "個", e.getKey().color()));
                    }
                }
            }
            default -> {
                player.sendMessage(Component.text("━━━━ スパイキー（ギア改造） ━━━━", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD));
                player.sendMessage(Text.info("所持ゲソ: " + w.coins + " / スーパーサザエ: " + w.seaSnails + "個 / かけら種類: " + w.abilityChunks.size()));
                for (GearSlot slot : GearSlot.values()) {
                    String gid = w.equippedGear.get(slot);
                    EconomyManager.OwnedGear og = gid == null ? null : w.ownedGears.get(gid);
                    GearItem def = gid == null ? null : GearItem.byId(gid);
                    if (og == null || def == null) continue;
                    StringBuilder subs = new StringBuilder();
                    for (int i = 0; i < og.maxSubSlots(); i++) {
                        if (i > 0) subs.append(" / ");
                        subs.append(i < og.subAbilities.size() ? og.subAbilities.get(i).displayName() : "?");
                    }
                    player.sendMessage(Component.text(" [" + slot.displayName() + "] " + def.displayName()
                            + " (追加: " + subs + ")", NamedTextColor.AQUA));
                }
                player.sendMessage(Component.text(" /spl spyke scrub <head|clothing|shoes> - クリーニング (" + EconomyManager.SCRUB_COST + "ゲソ)", NamedTextColor.GRAY));
                player.sendMessage(Component.text(" /spl spyke add <head|clothing|shoes> <ギアパワー名> - かけら指定付与 (10/20/30個)", NamedTextColor.GRAY));
                player.sendMessage(Component.text(" /spl spyke reroll <head|clothing|shoes> - サザエで再抽選 (1個)", NamedTextColor.GRAY));
                player.sendMessage(Component.text(" /spl spyke chunks - 所持かけら一覧", NamedTextColor.GRAY));
            }
        }
    }

    private static GearSlot parseGearSlot(String raw) {
        if (raw == null) return null;
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "head", "hat", "アタマ" -> GearSlot.HEAD;
            case "clothing", "clothes", "body", "shirt", "フク" -> GearSlot.CLOTHING;
            case "shoes", "boots", "feet", "クツ" -> GearSlot.SHOES;
            default -> null;
        };
    }

    // ------------------------------------------------------------------
    // Lobby (WorldGuard region + Lobby-dedicated Paint Wand + Test Range)
    // ------------------------------------------------------------------

    private void lobby(CommandSender sender, String[] args) {
        String action = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "info";
        if (action.equals("test") || action.equals("practice") || action.equals("weapon")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(Text.error("試し打ち武器はプレイヤーのみ装備できます。"));
                return;
            }
            if (!player.hasPermission("splatoon.play")) {
                sender.sendMessage(Text.error("権限（splatoon.play）が必要です。"));
                return;
            }
            plugin.lobby().togglePracticeWeapon(player);
            return;
        }
        if (action.equals("info")) {
            plugin.lobby().sendInfo(sender);
            return;
        }
        if (!requireAdmin(sender)) {
            return;
        }
        switch (action) {
            case "target", "targets", "dummy" -> {
                String sub = args.length >= 3 ? args[2].toLowerCase(Locale.ROOT) : "list";
                switch (sub) {
                    case "add" -> {
                        if (!(sender instanceof Player player)) {
                            sender.sendMessage(Text.error("プレイヤーがワールド内で実行してください。"));
                            return;
                        }
                        boolean moving = args.length >= 4 && (args[3].equalsIgnoreCase("moving") || args[3].equalsIgnoreCase("move"));
                        plugin.lobby().addTarget(player, moving);
                    }
                    case "preset" -> {
                        if (!(sender instanceof Player player)) {
                            sender.sendMessage(Text.error("プレイヤーがワールド内で実行してください。"));
                            return;
                        }
                        plugin.lobby().spawnPresetTargets(player);
                    }
                    case "clear" -> {
                        int removed = plugin.lobby().clearTargets();
                        sender.sendMessage(Text.success("試し撃ちターゲットを " + removed + " 体すべて削除しました。"));
                    }
                    default -> plugin.lobby().listTargets(sender);
                }
            }
            case "set" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("ロビーの設定はプレイヤーがワールド内で実行してください。"));
                    return;
                }
                org.bukkit.World world = player.getWorld();
                String regionId = args.length >= 3 ? args[2] : null;
                ProtectedRegion region = null;
                if (regionId != null) {
                    region = plugin.stages().region(world, regionId);
                } else {
                    var rm = plugin.stages().regionManager(world);
                    if (rm != null) {
                        var loc = player.getLocation();
                        var set = rm.getApplicableRegions(
                                com.sk89q.worldedit.math.BlockVector3.at(
                                        loc.getBlockX(), loc.getBlockY(), loc.getBlockZ()));
                        for (ProtectedRegion r : set) {
                            if (!StageManager.GLOBAL_REGION.equals(r.getId()) && r.isPhysicalArea()) {
                                region = r;
                                regionId = r.getId();
                                break;
                            }
                        }
                    }
                }
                if (region == null || !region.isPhysicalArea()) {
                    sender.sendMessage(Text.error(regionId == null
                            ? "現在地に WorldGuard リージョンが見つかりません。/rg define lobby で作成するか /splatoon lobby set <リージョン名> を指定してください。"
                            : "ワールド '" + world.getName() + "' に WorldGuard リージョン '" + regionId + "' が見つかりません。"));
                    return;
                }
                plugin.lobby().restorePaintedBlocks();
                plugin.getConfig().set("lobby.enabled", true);
                plugin.getConfig().set("lobby.world", world.getName());
                plugin.getConfig().set("lobby.region", regionId);
                plugin.saveConfig();
                plugin.applySettingsFromConfig();
                sender.sendMessage(Text.success("ロビー（WorldGuard）を設定しました: " + world.getName()
                        + " / リージョン " + regionId + " (" + StageManager.describeBounds(region) + ")"));
                sender.sendMessage(Text.info("/splatoon lobby wand でロビー専用の塗れる/塗れない設定ができます。"));
                sender.sendMessage(Text.info("/splatoon lobby test でロビー内試し打ち、スニークでイカ変身も可能です！"));
            }
            case "setspawn", "spawn" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return;
                }
                Location location = player.getLocation();
                String value = location.getWorld().getName() + ","
                        + location.getX() + "," + location.getY() + "," + location.getZ() + ","
                        + location.getYaw() + "," + location.getPitch();
                plugin.getConfig().set("hub.lobby", value);
                plugin.saveConfig();
                plugin.applySettingsFromConfig();
                sender.sendMessage(Text.success("ロビーの戻り先（スポーン地点）を現在地に保存しました。"));
            }
            case "clear", "remove" -> {
                plugin.lobby().restorePaintedBlocks();
                plugin.getConfig().set("lobby.world", "");
                plugin.getConfig().set("lobby.region", "");
                plugin.saveConfig();
                plugin.applySettingsFromConfig();
                sender.sendMessage(Text.success("ロビー（WorldGuard）の設定を解除しました。"));
            }
            case "on", "off" -> {
                boolean enabled = action.equals("on");
                if (!enabled) {
                    plugin.lobby().restorePaintedBlocks();
                }
                plugin.getConfig().set("lobby.enabled", enabled);
                plugin.saveConfig();
                plugin.applySettingsFromConfig();
                sender.sendMessage(Text.success("ロビー機能を " + (enabled ? "ON" : "OFF") + " にしました。"));
            }
            case "reset", "clean", "restore" -> {
                int restored = plugin.lobby().restorePaintedBlocks();
                sender.sendMessage(Text.success("ロビーの試し打ちインクを復元しました（" + restored + " ブロック）。"));
            }
            case "wand" -> lobbyWand(sender, args, 2);
            default -> {
                sender.sendMessage(Component.text("===== スプラトゥーン ロビー (WorldGuard) =====",
                        NamedTextColor.GOLD, TextDecoration.BOLD));
                sender.sendMessage(Text.info("/splatoon lobby set [リージョン名] - 現在地または指定名の WorldGuard リージョンをロビーに登録"));
                sender.sendMessage(Text.info("/splatoon lobby setspawn - 試合後の戻り先スポーン地点を現在地に設定"));
                sender.sendMessage(Text.info("/splatoon lobby wand [on|off|paintable|unpaintable|view|list|only-selected|clear] - ロビー専用塗りワンド"));
                sender.sendMessage(Text.info("/splatoon lobby test - ロビー内での試し打ち武器を装備/解除（プレイヤー可）"));
                sender.sendMessage(Text.info("/splatoon lobby reset - ロビー内の試し打ちインクを元のブロックへ復元"));
                sender.sendMessage(Text.info("/splatoon lobby on|off|clear|info - 有効切替・解除・状況確認"));
            }
        }
    }

    private void lobbyWand(CommandSender sender, String[] args, int offset) {
        if (!requireAdmin(sender)) {
            return;
        }
        String action = args.length > offset ? args[offset].toLowerCase(Locale.ROOT) : "toggle";
        switch (action) {
            case "on" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(Text.error("ワンド ON はプレイヤーのみ実行できます。"));
                    return;
                }
                plugin.lobby().setWandEnabled(p, true);
            }
            case "off" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(Text.error("ワンド OFF はプレイヤーのみ実行できます。"));
                    return;
                }
                plugin.lobby().setWandEnabled(p, false);
            }
            case "toggle" -> {
                if (!(sender instanceof Player p)) {
                    plugin.lobby().sendInfo(sender);
                    return;
                }
                plugin.lobby().toggleWand(p);
            }
            case "paintable", "allow", "green" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return;
                }
                if (!plugin.lobby().isWandEnabled(p)) {
                    plugin.lobby().setWandEnabled(p, true);
                }
                plugin.lobby().setWandMode(p, PaintWandManager.WandMode.PAINTABLE);
            }
            case "unpaintable", "deny", "block", "red" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return;
                }
                if (!plugin.lobby().isWandEnabled(p)) {
                    plugin.lobby().setWandEnabled(p, true);
                }
                plugin.lobby().setWandMode(p, PaintWandManager.WandMode.UNPAINTABLE);
            }
            case "view", "preview", "show", "hide" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
                    return;
                }
                boolean next;
                if (action.equals("hide")) {
                    next = false;
                } else if (args.length > offset + 1) {
                    String flag = args[offset + 1].toLowerCase(Locale.ROOT);
                    next = flag.equals("on") || flag.equals("true") || flag.equals("show");
                } else {
                    next = !plugin.lobby().isPreviewVisible(p);
                }
                plugin.lobby().setPreview(p, next);
            }
            case "list", "info" -> {
                plugin.lobby().sendInfo(sender);
                int shown = 0;
                for (Stage.BlockPos bp : plugin.lobby().paintableBlocks()) {
                    if (shown >= 10) {
                        sender.sendMessage(Text.info("... 他 " + (plugin.lobby().paintableBlocks().size() - 10) + " 件（🟢塗れる）"));
                        break;
                    }
                    sender.sendMessage(Component.text("  🟢 " + bp.x() + ", " + bp.y() + ", " + bp.z(), NamedTextColor.GREEN));
                    shown++;
                }
                shown = 0;
                for (Stage.BlockPos bp : plugin.lobby().unpaintableBlocks()) {
                    if (shown >= 10) {
                        sender.sendMessage(Text.info("... 他 " + (plugin.lobby().unpaintableBlocks().size() - 10) + " 件（🔴塗れない）"));
                        break;
                    }
                    sender.sendMessage(Component.text("  🔴 " + bp.x() + ", " + bp.y() + ", " + bp.z(), NamedTextColor.RED));
                    shown++;
                }
            }
            case "only-selected", "only", "whitelist" -> {
                if (args.length <= offset + 1) {
                    sender.sendMessage(Text.info("現在: only-selected = "
                            + (plugin.lobby().onlySelectedPaintable() ? "ON（🟢指定ブロックのみ塗れる）" : "OFF（デフォルト全露出ブロック塗れる）")));
                    sender.sendMessage(Text.info("切替: /splatoon lobby wand only-selected <on|off>"));
                    return;
                }
                boolean val = args[offset + 1].equalsIgnoreCase("on") || args[offset + 1].equalsIgnoreCase("true");
                plugin.lobby().setOnlySelectedPaintable(val);
                sender.sendMessage(Text.success("ロビーの塗りルールを「"
                        + (val ? "🟢塗れる指定ブロックのみ塗れる" : "デフォルト全露出ブロック塗れる（🔴除外）") + "」に変更しました。"));
            }
            case "clear" -> {
                String scope = args.length > offset + 1 ? args[offset + 1].toLowerCase(Locale.ROOT) : "all";
                int removed = plugin.lobby().clearMarks(scope);
                sender.sendMessage(Text.success("ロビーの塗り指定 (" + scope + ": " + removed + " 件) を解除しました。"));
            }
            default -> {
                sender.sendMessage(Component.text("===== ロビー専用 塗り設定ワンド =====",
                        NamedTextColor.GOLD, TextDecoration.BOLD));
                sender.sendMessage(Text.info("/splatoon lobby wand [on|off|toggle] - ロビー専用ワンド＆可視化 ON/OFF"));
                sender.sendMessage(Text.info("/splatoon lobby wand paintable|unpaintable - 🟢塗れる / 🔴塗れない切替"));
                sender.sendMessage(Text.info("/splatoon lobby wand view [on|off] - パーティクル表示 ON/OFF"));
                sender.sendMessage(Text.info("/splatoon lobby wand list - ロビー内の設定ブロック一覧"));
                sender.sendMessage(Text.info("/splatoon lobby wand only-selected <on|off> - 🟢指定ブロックのみ塗れる"));
                sender.sendMessage(Text.info("/splatoon lobby wand clear [all|paintable|unpaintable] - 指定を一括解除"));
                sender.sendMessage(Text.info("ワンド操作: 右=選択 / 左=解除 / スニーク+右=モード切替 / スニーク+左=表示切替"));
            }
        }
    }

    // ------------------------------------------------------------------
    // Grate / Fence Squid Pass-Through & No-Phase Wand
    // ------------------------------------------------------------------

    private void grate(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return;
        }
        String action = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "wand";
        switch (action) {
            case "on", "off", "toggle" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(Text.error("ワンドはプレイヤーのみ操作できます。"));
                    return;
                }
                if (action.equals("on")) plugin.grates().setWandEnabled(p, true);
                else if (action.equals("off")) plugin.grates().setWandEnabled(p, false);
                else plugin.grates().toggleWand(p);
            }
            case "wand" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(Text.error("ワンドはプレイヤーのみ操作できます。"));
                    return;
                }
                if (args.length >= 3) {
                    String sub = args[2].toLowerCase(Locale.ROOT);
                    if (sub.equals("on")) plugin.grates().setWandEnabled(p, true);
                    else if (sub.equals("off")) plugin.grates().setWandEnabled(p, false);
                    else plugin.grates().toggleWand(p);
                } else {
                    plugin.grates().toggleWand(p);
                }
            }
            case "particle", "particles", "view", "show", "hide", "preview" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(Text.error("パーティクル表示はプレイヤーのみ操作できます。"));
                    return;
                }
                boolean next;
                if (action.equals("hide")) {
                    next = false;
                } else if (args.length >= 3) {
                    String sub = args[2].toLowerCase(Locale.ROOT);
                    next = sub.equals("on") || sub.equals("true") || sub.equals("show");
                } else {
                    next = !plugin.grates().isParticlesVisible(p);
                }
                plugin.grates().setParticlesVisible(p, next);
            }
            case "list", "info" -> {
                String world = args.length >= 3 ? args[2]
                        : (sender instanceof Player p ? p.getWorld().getName() : null);
                plugin.grates().sendList(sender, world);
            }
            case "clear" -> {
                String target = args.length >= 3 ? args[2]
                        : (sender instanceof Player p ? p.getWorld().getName() : "");
                if (target.equalsIgnoreCase("all")) {
                    target = "";
                }
                int removed = plugin.grates().clearWorld(target);
                sender.sendMessage(Text.success((target.isEmpty() ? "全ワールド" : "ワールド '" + target + "'")
                        + " のすり抜け禁止設定 (" + removed + " 件) を解除しました。"));
            }
            default -> {
                sender.sendMessage(Component.text("===== 鉄格子・柵 すり抜け設定 =====",
                        NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD));
                sender.sendMessage(Text.info("/splatoon grate wand [on|off] - すり抜け禁止ワンド ON/OFF"));
                sender.sendMessage(Text.info("/splatoon grate particle [on|off] - すり抜け禁止パーティクルの表示/非表示"));
                sender.sendMessage(Text.info("/splatoon grate list [ワールド名] - 登録中ブロック一覧"));
                sender.sendMessage(Text.info("/splatoon grate clear [ワールド名|all] - 一括解除"));
                sender.sendMessage(Text.info("ワンド操作: 右クリック=すり抜け禁止を適用 / 左クリック=解除"));
            }
        }
    }

    // ------------------------------------------------------------------
    // Friends & Private Match Commands
    // ------------------------------------------------------------------

    private void friend(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Text.error("フレンド機能はプレイヤーのみ使用できます。"));
            return;
        }
        if (args.length < 2) {
            plugin.menuGui().openFriends(player, 0);
            return;
        }
        String op = args[1].toLowerCase(Locale.ROOT);
        FriendManager fm = plugin.friends();
        switch (op) {
            case "add", "request" -> {
                if (args.length < 3) {
                    sender.sendMessage(Text.info("使い方: /splatoon friend add <プレイヤー名>"));
                    return;
                }
                Player target = org.bukkit.Bukkit.getPlayerExact(args[2]);
                if (target == null || !target.isOnline()) {
                    sender.sendMessage(Text.error("オンラインのプレイヤーが見つかりません: " + args[2]));
                    return;
                }
                fm.sendRequest(player, target);
            }
            case "accept", "ok" -> {
                if (args.length < 3) {
                    sender.sendMessage(Text.info("使い方: /splatoon friend accept <プレイヤー名>"));
                    return;
                }
                java.util.UUID from = fm.findKnownUuid(args[2]);
                if (from == null) {
                    sender.sendMessage(Text.error("プレイヤーが見つかりません: " + args[2]));
                    return;
                }
                fm.acceptRequest(player, from);
            }
            case "deny", "reject" -> {
                if (args.length < 3) {
                    sender.sendMessage(Text.info("使い方: /splatoon friend deny <プレイヤー名>"));
                    return;
                }
                java.util.UUID from = fm.findKnownUuid(args[2]);
                if (from == null) {
                    sender.sendMessage(Text.error("プレイヤーが見つかりません: " + args[2]));
                    return;
                }
                fm.denyRequest(player, from);
            }
            case "remove", "del", "delete" -> {
                if (args.length < 3) {
                    sender.sendMessage(Text.info("使い方: /splatoon friend remove <プレイヤー名>"));
                    return;
                }
                java.util.UUID target = fm.findKnownUuid(args[2]);
                if (target == null) {
                    sender.sendMessage(Text.error("プレイヤーが見つかりません: " + args[2]));
                    return;
                }
                fm.removeFriend(player, target);
            }
            case "list" -> {
                var list = fm.friendsOf(player.getUniqueId());
                var inc = fm.incomingOf(player.getUniqueId());
                sender.sendMessage(Component.text("===== フレンド一覧 (" + list.size() + "人 / 申請 " + inc.size() + "件) =====",
                        NamedTextColor.AQUA, TextDecoration.BOLD));
                for (java.util.UUID u : inc) {
                    sender.sendMessage(Component.text("  ★ [申請] " + fm.knownName(u)
                            + " (/splatoon friend accept " + fm.knownName(u) + ")", NamedTextColor.YELLOW));
                }
                for (java.util.UUID u : list) {
                    String act = fm.activityLabel(u);
                    sender.sendMessage(Component.text("  " + (act.equals("オフライン") ? "○ " : "● ")
                            + fm.knownName(u) + " [" + act + "]",
                            act.equals("オフライン") ? NamedTextColor.GRAY : NamedTextColor.GREEN));
                }
            }
            default -> {
                sender.sendMessage(Text.info("使い方: /splatoon friend [add|accept|deny|remove|list] <プレイヤー名>"));
                sender.sendMessage(Text.info("引数なしでフレンド管理GUIを開きます。"));
            }
        }
    }

    private void privateMatch(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Text.error("プライベートマッチはプレイヤーのみ使用できます。"));
            return;
        }
        PrivateMatchManager pm = plugin.privateMatches();
        if (args.length < 2) {
            if (pm.roomOf(player.getUniqueId()) != null) {
                plugin.menuGui().openPrivateRoom(player);
            } else {
                plugin.menuGui().openLobbyMatch(player, PrivateMatchManager.MatchMode.PRIVATE);
            }
            return;
        }
        String op = args[1].toLowerCase(Locale.ROOT);
        switch (op) {
            case "create", "open" -> {
                if (pm.createRoom(player) != null) {
                    plugin.menuGui().openPrivateRoom(player);
                }
            }
            case "join" -> {
                if (args.length < 3) {
                    sender.sendMessage(Text.info("使い方: /splatoon private join <ホスト名> [パスワード]"));
                    return;
                }
                PrivateMatchManager.Room r = pm.roomByHostName(args[2]);
                if (r == null) {
                    sender.sendMessage(Text.error("ホスト '" + args[2] + "' のプライベート部屋は見つかりません。"));
                    return;
                }
                String pass = args.length >= 4 ? args[3] : "";
                if (pm.joinRoom(player, r, pass)) {
                    plugin.menuGui().openPrivateRoom(player);
                }
            }
            case "invite" -> {
                if (args.length < 3) {
                    plugin.menuGui().openPlayerPicker(player, true);
                    return;
                }
                Player target = org.bukkit.Bukkit.getPlayerExact(args[2]);
                if (target == null || !target.isOnline()) {
                    sender.sendMessage(Text.error("オンラインのプレイヤーが見つかりません: " + args[2]));
                    return;
                }
                pm.invite(player, target);
            }
            case "leave", "quit" -> pm.leaveRoom(player);
            case "start" -> pm.startRoomMatch(player);
            case "team" -> {
                if (args.length < 3) {
                    sender.sendMessage(Text.info("使い方: /splatoon private team <alpha|bravo|auto>"));
                    return;
                }
                String t = args[2].toLowerCase(Locale.ROOT);
                GameTeam gt = switch (t) {
                    case "alpha", "orange", "a", "1" -> GameTeam.ORANGE;
                    case "bravo", "blue", "b", "2" -> GameTeam.BLUE;
                    default -> null;
                };
                pm.setTeam(player, gt);
            }
            case "stage" -> {
                PrivateMatchManager.Room r = pm.roomOf(player.getUniqueId());
                if (r == null || !r.isHost(player.getUniqueId())) {
                    sender.sendMessage(Text.error("部屋のホストのみステージを変更できます。"));
                    return;
                }
                if (args.length < 3) {
                    pm.cycleStage(player);
                } else if (plugin.stages().has(args[2])) {
                    r.stageName = args[2];
                    pm.broadcastRoom(r, Text.info("ステージ変更: " + r.stageName));
                } else {
                    sender.sendMessage(Text.error("ステージ '" + args[2] + "' は見つかりません。"));
                }
            }
            case "color", "palette" -> {
                PrivateMatchManager.Room r = pm.roomOf(player.getUniqueId());
                if (r == null || !r.isHost(player.getUniqueId())) {
                    sender.sendMessage(Text.error("部屋のホストのみインクカラーを変更できます。"));
                    return;
                }
                if (args.length < 3) {
                    pm.cyclePalette(player);
                } else if (args[2].equalsIgnoreCase("random")) {
                    r.inkPalette = "random";
                    pm.broadcastRoom(r, Text.info("インクカラー変更: ランダム"));
                } else {
                    InkPalette pal = InkPalette.byId(args[2]);
                    if (pal == null) {
                        sender.sendMessage(Text.error("パレット '" + args[2] + "' は見つかりません。"));
                        return;
                    }
                    r.inkPalette = pal.id();
                    pm.broadcastRoom(r, Text.info("インクカラー変更: " + pal.displayName()));
                }
            }
            case "pass", "password" -> {
                PrivateMatchManager.Room r = pm.roomOf(player.getUniqueId());
                if (r == null || !r.isHost(player.getUniqueId())) {
                    sender.sendMessage(Text.error("部屋のホストのみパスワードを設定できます。"));
                    return;
                }
                if (args.length < 3 || args[2].equalsIgnoreCase("off") || args[2].equalsIgnoreCase("clear")) {
                    r.passcode = "";
                    sender.sendMessage(Text.success("プライベート部屋のパスワードを解除しました。"));
                } else {
                    r.passcode = args[2];
                    sender.sendMessage(Text.success("プライベート部屋のパスワードを「" + r.passcode + "」に設定しました。"));
                }
            }
            case "list" -> {
                var rooms = pm.rooms();
                sender.sendMessage(Component.text("===== プライベートマッチ部屋一覧 (" + rooms.size() + "部屋) =====",
                        NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD));
                for (PrivateMatchManager.Room r : rooms) {
                    sender.sendMessage(Text.info("  ホスト: " + r.hostName + " (" + r.members.size() + "/" + r.maxPlayers + "人) "
                            + (r.friendsOnly ? "[フレンド限定]" : "[公開]")
                            + (r.passcode.isEmpty() ? "" : " [鍵あり]")));
                }
            }
            default -> {
                sender.sendMessage(Text.info("使い方: /splatoon private [create|join|invite|team|stage|color|pass|start|leave|list]"));
            }
        }
    }

    private void handleRuleSetup(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) return;
        Stage st = plugin.stages().selected();
        if (st == null) {
            sender.sendMessage(Text.error("ステージが選択されていません。先に /spl stage select <ステージ名> を実行してください。"));
            return;
        }
        if (args.length < 2 || args[1].equalsIgnoreCase("help")) {
            sender.sendMessage(Text.info("=== ルール座標設定 (/spl setup) [" + st.name() + "] ==="));
            sender.sendMessage(Text.info("ガチエリア: /spl setup zone [半径] | /spl setup zone2 [clear]"));
            sender.sendMessage(Text.info("ガチヤグラ: /spl setup tower_center | tower_alpha | tower_bravo"));
            sender.sendMessage(Text.info("ガチホコ: /spl setup hoko_center | hoko_alpha_goal | hoko_bravo_goal | hoko_alpha_cp | hoko_bravo_cp"));
            sender.sendMessage(Text.info("ガチアサリ: /spl setup clam_alpha | clam_bravo"));
            sender.sendMessage(Text.info("トリカラ: /spl setup signal | tricolor_spawn"));
            sender.sendMessage(Text.info("確認/初期化: /spl setup info | /spl setup clear [キー]"));
            return;
        }
        String key = args[1].toLowerCase(java.util.Locale.ROOT);
        if (key.equals("info") || key.equals("list")) {
            sender.sendMessage(Text.info("ステージ [" + st.name() + "] のルール設定:"));
            sender.sendMessage(Text.info("  ガチエリア半径: " + (st.ruleZoneRadius() != null ? st.ruleZoneRadius() : "自動")));
            if (st.rulePoints().isEmpty()) {
                sender.sendMessage(Text.info("  カスタム座標: 未設定（すべて自動配置）"));
            } else {
                for (var e : st.rulePoints().entrySet()) {
                    sender.sendMessage(Text.info("  " + e.getKey() + " = " + e.getValue()));
                }
            }
            return;
        }
        if (key.equals("clear") || key.equals("reset")) {
            if (args.length >= 3) {
                st.setRulePoint(args[2], null);
                plugin.stages().save();
                sender.sendMessage(Text.success("ステージ [" + st.name() + "] の " + args[2] + " を自動配置へ戻しました。"));
            } else {
                st.clearRulePoints();
                plugin.stages().save();
                sender.sendMessage(Text.success("ステージ [" + st.name() + "] の全ルール座標を初期化しました。"));
            }
            return;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Text.error("プレイヤーのみ実行できます。"));
            return;
        }
        List<String> validKeys = List.of("zone", "zone2", "tower_center", "tower_alpha", "tower_bravo",
                "hoko_center", "hoko_alpha_goal", "hoko_bravo_goal", "hoko_alpha_cp", "hoko_bravo_cp",
                "clam_alpha", "clam_bravo", "signal", "tricolor_spawn");
        if (!validKeys.contains(key)) {
            sender.sendMessage(Text.error("不明な項目です: " + key + " （/spl setup help で一覧を確認）"));
            return;
        }
        if (key.equals("zone2") && args.length >= 3 && args[2].equalsIgnoreCase("clear")) {
            st.setRulePoint("zone2", null);
            plugin.stages().save();
            sender.sendMessage(Text.success("ステージ [" + st.name() + "] の第2ガチエリアを削除しました（1エリア化）。"));
            return;
        }
        if (key.equals("zone") && args.length >= 3) {
            try {
                double rad = Double.parseDouble(args[2]);
                st.setRuleZoneRadius(Math.max(2.5, Math.min(20.0, rad)));
            } catch (NumberFormatException ignored) {
            }
        }
        st.setRulePoint(key, player.getLocation());
        plugin.stages().save();
        String extra = (key.equals("zone") && st.ruleZoneRadius() != null)
                ? " (半径 " + st.ruleZoneRadius() + ")" : "";
        sender.sendMessage(Text.success("ステージ [" + st.name() + "] の「" + key + "」を現在地に設定しました！" + extra));
    }

    private boolean requireAdmin(CommandSender sender) {
        if (!sender.hasPermission("splatoon.admin")) {
            sender.sendMessage(Text.error("このコマンドには splatoon.admin 権限が必要です。"));
            return false;
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> options = new ArrayList<>(List.of("join", "leave", "status", "item",
                    "menu", "customize", "match", "rule", "friend", "private", "panel", "ui", "shop", "balance", "hud",
                    "lobby", "jump", "color", "loadout", "weapon", "gear", "pack", "rank", "top", "help"));
            if (sender.hasPermission("splatoon.admin")) {
                options.addAll(List.of("admin", "start", "stop", "setplaza", "setlobby", "arena", "stage",
                        "setup", "wand", "lobbywand", "plaza", "grate", "deathzone", "npc", "eco", "reload"));
            }
            return filter(options, args[0]);
        }
        if (args[0].equalsIgnoreCase("rule") && args.length == 2) {
            return filter(List.of("turf", "zones", "tower", "rainmaker", "clam", "tricolor"), args[1]);
        }
        if (args[0].equalsIgnoreCase("setup") && sender.hasPermission("splatoon.admin")) {
            if (args.length == 2) {
                return filter(List.of("zone", "zone2", "tower_center", "tower_alpha", "tower_bravo",
                        "hoko_center", "hoko_alpha_goal", "hoko_bravo_goal", "hoko_alpha_cp", "hoko_bravo_cp",
                        "clam_alpha", "clam_bravo", "signal", "tricolor_spawn", "info", "clear"), args[1]);
            }
            if (args.length == 3 && (args[1].equalsIgnoreCase("zone2") || args[1].equalsIgnoreCase("clear"))) {
                return filter(List.of("clear", "zone", "zone2", "tower_center", "tower_alpha", "tower_bravo",
                        "hoko_center", "hoko_alpha_goal", "hoko_bravo_goal", "hoko_alpha_cp", "hoko_bravo_cp",
                        "clam_alpha", "clam_bravo", "signal", "tricolor_spawn"), args[2]);
            }
        }
        if (args[0].equalsIgnoreCase("friend") || args[0].equalsIgnoreCase("friends")) {
            if (args.length == 2) {
                return filter(List.of("add", "accept", "deny", "remove", "list"), args[1]);
            }
            if (args.length == 3) {
                List<String> names = new ArrayList<>();
                for (Player p : org.bukkit.Bukkit.getOnlinePlayers()) names.add(p.getName());
                return filter(names, args[2]);
            }
            return List.of();
        }
        if (args[0].equalsIgnoreCase("private") || args[0].equalsIgnoreCase("pb")
                || args[0].equalsIgnoreCase("privatematch")) {
            if (args.length == 2) {
                return filter(List.of("create", "join", "invite", "team", "stage", "color", "pass", "start", "leave", "list"), args[1]);
            }
            if (args.length == 3) {
                String a1 = args[1].toLowerCase(Locale.ROOT);
                if (a1.equals("join")) {
                    List<String> hosts = new ArrayList<>();
                    for (PrivateMatchManager.Room r : plugin.privateMatches().rooms()) hosts.add(r.hostName);
                    return filter(hosts, args[2]);
                }
                if (a1.equals("invite")) {
                    List<String> names = new ArrayList<>();
                    for (Player p : org.bukkit.Bukkit.getOnlinePlayers()) names.add(p.getName());
                    return filter(names, args[2]);
                }
                if (a1.equals("team")) return filter(List.of("alpha", "bravo", "auto"), args[2]);
                if (a1.equals("stage")) return filter(new ArrayList<>(plugin.stages().stages().keySet()), args[2]);
                if (a1.equals("color") || a1.equals("palette")) {
                    List<String> cols = new ArrayList<>();
                    cols.add("random");
                    for (InkPalette p : InkPalette.values()) cols.add(p.id());
                    return filter(cols, args[2]);
                }
            }
            return List.of();
        }
        if (args[0].equalsIgnoreCase("shop") || args[0].equalsIgnoreCase("store")) {
            if (args.length == 2) {
                return filter(List.of("weapon", "head", "clothing", "shoes"), args[1]);
            }
            return List.of();
        }
        if (args[0].equalsIgnoreCase("hud") && args.length == 2) {
            return filter(List.of("on", "off", "toggle"), args[1]);
        }
        if ((args[0].equalsIgnoreCase("balance") || args[0].equalsIgnoreCase("wallet")
                || args[0].equalsIgnoreCase("money") || args[0].equalsIgnoreCase("coin")
                || args[0].equalsIgnoreCase("ticket")) && args.length == 2) {
            List<String> names = new ArrayList<>();
            for (Player p : org.bukkit.Bukkit.getOnlinePlayers()) names.add(p.getName());
            return filter(names, args[1]);
        }
        if ((args[0].equalsIgnoreCase("color") || args[0].equalsIgnoreCase("ink") || args[0].equalsIgnoreCase("palette"))
                && args.length == 2) {
            List<String> opts = new ArrayList<>();
            opts.add("list");
            if (sender.hasPermission("splatoon.admin")) {
                opts.add("random");
                for (InkPalette p : InkPalette.values()) {
                    opts.add(p.id());
                }
            }
            return filter(opts, args[1]);
        }
        if ((args[0].equalsIgnoreCase("menu") || args[0].equalsIgnoreCase("panel") || args[0].equalsIgnoreCase("admin"))
                && args.length == 2) {
            return filter(List.of("chest"), args[1]);
        }
        if (args[0].equalsIgnoreCase("ui") && args.length == 2) {
            List<String> opts = new ArrayList<>(plugin.ui().customMenus().keySet());
            opts.addAll(List.of("builtin:main", "builtin:weapon_search", "builtin:gear", "builtin:ranking", "builtin:chest"));
            if (sender.hasPermission("splatoon.admin")) {
                opts.addAll(List.of("builtin:admin", "builtin:admin_settings"));
            }
            return filter(opts, args[1]);
        }
        if (args[0].equalsIgnoreCase("top") || args[0].equalsIgnoreCase("ranking")) {
            if (args.length == 2) {
                return filter(List.of("udemae", "rank", "wins", "paint"), args[1]);
            }
            return List.of();
        }
        if (args[0].equalsIgnoreCase("rank") || args[0].equalsIgnoreCase("udemae")) {
            if (args.length == 2) {
                List<String> opts = new ArrayList<>();
                for (Player p : org.bukkit.Bukkit.getOnlinePlayers()) {
                    opts.add(p.getName());
                }
                if (sender.hasPermission("splatoon.admin")) {
                    opts.addAll(List.of("set", "setlevel", "addpoint", "addexp", "reset"));
                }
                return filter(opts, args[1]);
            }
            if (args.length == 3 && sender.hasPermission("splatoon.admin")) {
                List<String> names = new ArrayList<>();
                for (Player p : org.bukkit.Bukkit.getOnlinePlayers()) {
                    names.add(p.getName());
                }
                return filter(names, args[2]);
            }
            if (args.length == 4 && args[1].equalsIgnoreCase("set") && sender.hasPermission("splatoon.admin")) {
                return filter(List.of("C-", "C", "C+", "B-", "B", "B+", "A-", "A", "A+", "S", "S+0", "S+10", "S+50"), args[3]);
            }
            return List.of();
        }
        if (args[0].equalsIgnoreCase("weapon") && args.length == 2) {
            List<String> ids = new ArrayList<>();
            for (WeaponType w : WeaponType.values()) {
                ids.add(w.id());
            }
            return filter(ids, args[1]);
        }
        if (args[0].equalsIgnoreCase("lobby")) {
            if (args.length == 2) {
                List<String> opts = new ArrayList<>(List.of("test", "info"));
                if (sender.hasPermission("splatoon.admin")) {
                    opts.addAll(List.of("set", "setspawn", "wand", "reset", "on", "off", "clear", "help"));
                }
                return filter(opts, args[1]);
            }
            if (!sender.hasPermission("splatoon.admin")) {
                return List.of();
            }
            if (args.length == 3 && args[1].equalsIgnoreCase("set") && sender instanceof Player p) {
                var rm = plugin.stages().regionManager(p.getWorld());
                if (rm != null) {
                    List<String> names = new ArrayList<>();
                    for (String id : rm.getRegions().keySet()) {
                        if (!StageManager.GLOBAL_REGION.equals(id)) {
                            names.add(id);
                        }
                    }
                    return filter(names, args[2]);
                }
                return List.of();
            }
            if (args[1].equalsIgnoreCase("wand")) {
                if (args.length == 3) {
                    return filter(List.of("on", "off", "toggle", "paintable", "unpaintable",
                            "view", "list", "only-selected", "clear", "help"), args[2]);
                }
                if (args.length == 4) {
                    String a2 = args[2].toLowerCase(Locale.ROOT);
                    if (a2.equals("view") || a2.equals("only-selected")) {
                        return filter(List.of("on", "off"), args[3]);
                    }
                    if (a2.equals("clear")) {
                        return filter(List.of("all", "paintable", "unpaintable"), args[3]);
                    }
                }
            }
            return List.of();
        }
        if (args[0].equalsIgnoreCase("lobbywand") && sender.hasPermission("splatoon.admin")) {
            if (args.length == 2) {
                return filter(List.of("on", "off", "toggle", "paintable", "unpaintable",
                        "area", "single", "view", "list", "only-selected", "clear", "help"), args[1]);
            }
            if (args.length == 3) {
                String a1 = args[1].toLowerCase(Locale.ROOT);
                if (a1.equals("view") || a1.equals("only-selected")) {
                    return filter(List.of("on", "off"), args[2]);
                }
                if (a1.equals("clear")) {
                    return filter(List.of("all", "paintable", "unpaintable"), args[2]);
                }
            }
            return List.of();
        }
        if (args[0].equalsIgnoreCase("pack") && args.length == 2) {
            List<String> opts = new ArrayList<>(List.of("apply", "info"));
            if (sender.hasPermission("splatoon.admin")) {
                opts.addAll(List.of("url", "inkurl", "bedrockurl", "fetch", "sync"));
            }
            return filter(opts, args[1]);
        }
        if (args[0].equalsIgnoreCase("pack") && args.length == 3 && sender.hasPermission("splatoon.admin")) {
            if (args[1].equalsIgnoreCase("url") || args[1].equalsIgnoreCase("inkurl") || args[1].equalsIgnoreCase("bedrockurl")) {
                return filter(List.of("local", "auto", "https://github.com/"), args[2]);
            }
        }
        if (!sender.hasPermission("splatoon.admin")) {
            return List.of();
        }
        if (args[0].equalsIgnoreCase("deathzone") || args[0].equalsIgnoreCase("dz")
                || args[0].equalsIgnoreCase("killzone") || args[0].equalsIgnoreCase("hazard")) {
            if (args.length == 2) {
                return filter(List.of("wand", "on", "off", "confirm", "remove", "list", "clear",
                        "particle", "cancel", "help"), args[1]);
            }
            if (args.length == 3) {
                String a1 = args[1].toLowerCase(Locale.ROOT);
                if (a1.equals("wand") || a1.equals("particle") || a1.equals("particles") || a1.equals("view")) {
                    return filter(List.of("on", "off", "toggle"), args[2]);
                }
                if (a1.equals("list") || a1.equals("clear")) {
                    return filter(new ArrayList<>(plugin.stages().stages().keySet()), args[2]);
                }
                if (a1.equals("remove") || a1.equals("del") || a1.equals("delete")) {
                    Stage sel = plugin.stages().selected();
                    if (sel != null) {
                        List<String> opts = new ArrayList<>();
                        for (int i = 0; i < sel.deathZones().size(); i++) {
                            opts.add(String.valueOf(i + 1));
                            opts.add(sel.deathZones().get(i).name());
                        }
                        return filter(opts, args[2]);
                    }
                }
            }
            return List.of();
        }
        if (args[0].equalsIgnoreCase("grate") || args[0].equalsIgnoreCase("nophase") || args[0].equalsIgnoreCase("fence")) {
            if (args.length == 2) {
                return filter(List.of("wand", "on", "off", "particle", "view", "list", "clear", "help"), args[1]);
            }
            if (args.length == 3) {
                String a1 = args[1].toLowerCase(Locale.ROOT);
                if (a1.equals("wand") || a1.equals("particle") || a1.equals("particles") || a1.equals("view")) {
                    return filter(List.of("on", "off", "toggle"), args[2]);
                }
                if (a1.equals("clear") || a1.equals("list")) {
                    List<String> worlds = new ArrayList<>();
                    if (a1.equals("clear")) worlds.add("all");
                    for (org.bukkit.World w : org.bukkit.Bukkit.getWorlds()) {
                        worlds.add(w.getName());
                    }
                    return filter(worlds, args[2]);
                }
            }
            return List.of();
        }
        if (args[0].equalsIgnoreCase("plaza")) {
            if (args.length == 2) {
                return filter(List.of("set", "clear", "on", "off", "info"), args[1]);
            }
            if (args.length == 3 && args[1].equalsIgnoreCase("set") && sender instanceof Player p) {
                var rm = plugin.stages().regionManager(p.getWorld());
                if (rm != null) {
                    List<String> names = new ArrayList<>();
                    for (String id : rm.getRegions().keySet()) {
                        if (!StageManager.GLOBAL_REGION.equals(id)) {
                            names.add(id);
                        }
                    }
                    return filter(names, args[2]);
                }
            }
            return List.of();
        }
        if (args[0].equalsIgnoreCase("wand") || args[0].equalsIgnoreCase("paintwand")) {
            if (args.length == 2) {
                return filter(List.of("on", "off", "toggle", "paintable", "unpaintable",
                        "area", "single", "view", "list", "only-selected", "clear", "help"), args[1]);
            }
            if (args.length == 3) {
                String a1 = args[1].toLowerCase(Locale.ROOT);
                if (a1.equals("view") || a1.equals("only-selected")) {
                    return filter(List.of("on", "off"), args[2]);
                }
                if (a1.equals("clear")) {
                    return filter(List.of("all", "paintable", "unpaintable"), args[2]);
                }
                if (a1.equals("list") || a1.equals("info")) {
                    return filter(new ArrayList<>(plugin.stages().stages().keySet()), args[2]);
                }
            }
            return List.of();
        }
        if (args[0].equalsIgnoreCase("arena") && args.length == 2) {
            return filter(List.of("rebuild", "tp", "info"), args[1]);
        }
        if (args[0].equalsIgnoreCase("stage")) {
            if (args.length == 2) {
                return filter(List.of("create", "spawn", "color", "landing", "select", "unselect", "list",
                        "info", "remove", "save", "reset", "next", "reload"), args[1]);
            }
            String s1 = args[1].toLowerCase(Locale.ROOT);
            if (args.length == 3 && List.of("spawn", "color", "landing", "select", "info", "remove", "save", "reset")
                    .contains(s1)) {
                return filter(new ArrayList<>(plugin.stages().stages().keySet()), args[2]);
            }
            if (s1.equals("spawn")) {
                if (args.length == 4) {
                    return filter(List.of("orange", "blue", "alpha", "bravo"), args[3]);
                }
                if (args.length == 5) {
                    return filter(List.of("add", "set", "remove", "tp", "clear", "list", "color"), args[4]);
                }
                if (args.length == 6) {
                    String op = args[4].toLowerCase(Locale.ROOT);
                    if (op.equals("set") || op.equals("remove") || op.equals("tp")) {
                        return filter(List.of("1", "2", "3", "4"), args[5]);
                    }
                    if (op.equals("color")) {
                        List<String> cols = new ArrayList<>();
                        for (InkColor c : InkColor.values()) cols.add(c.id());
                        return filter(cols, args[5]);
                    }
                }
            }
            if (s1.equals("color")) {
                if (args.length == 4) {
                    List<String> opts = new ArrayList<>(List.of("default", "random"));
                    for (InkPalette p : InkPalette.values()) opts.add(p.id());
                    for (InkColor c : InkColor.values()) opts.add(c.id());
                    return filter(opts, args[3]);
                }
                if (args.length == 5) {
                    List<String> cols = new ArrayList<>();
                    for (InkColor c : InkColor.values()) cols.add(c.id());
                    return filter(cols, args[4]);
                }
            }
            if (s1.equals("landing")) {
                if (args.length == 4) {
                    return filter(List.of("radius", "height", "orange", "blue", "alpha", "bravo"), args[3]);
                }
                if (args.length == 5) {
                    if (args[3].equalsIgnoreCase("radius")) {
                        return filter(List.of("12", "18", "24", "32", "default"), args[4]);
                    }
                    if (args[3].equalsIgnoreCase("height")) {
                        return filter(List.of("0", "4", "6", "8", "10", "default"), args[4]);
                    }
                    return filter(List.of("add", "clear", "list"), args[4]);
                }
            }
        }
        if (args[0].equalsIgnoreCase("npc")) {
            if (args.length == 2) {
                return filter(List.of("create", "remove", "list", "help"), args[1]);
            }
            if (args.length == 3 && args[1].equalsIgnoreCase("create")) {
                return filter(List.of("join", "loadout", "leave",
                        "weapon_shop", "head_shop", "clothing_shop", "shoes_shop"), args[2]);
            }
        }
        if (args[0].equalsIgnoreCase("eco") || args[0].equalsIgnoreCase("economy")) {
            if (args.length == 2) {
                return filter(List.of("givecoin", "setcoin", "giveticket", "setticket",
                        "givegearexp", "setcatalog", "addcatalogexp"), args[1]);
            }
            if (args.length == 3) {
                List<String> names = new ArrayList<>();
                for (Player p : org.bukkit.Bukkit.getOnlinePlayers()) names.add(p.getName());
                return filter(names, args[2]);
            }
            if (args.length == 4) {
                return filter(List.of("1", "3", "500", "1500", "5000", "10000"), args[3]);
            }
        }
        return List.of();
    }

    private List<String> filter(List<String> options, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        return options.stream().filter(option -> option.toLowerCase(Locale.ROOT).startsWith(lower)).toList();
    }
}
