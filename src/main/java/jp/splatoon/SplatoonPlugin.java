package jp.splatoon;

import jp.splatoon.integration.placeholder.PlaceholderIntegration;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** Plugin entry point. */
public final class SplatoonPlugin extends JavaPlugin {

    private Settings settings;
    private StageManager stages;
    private Arena arena;
    private GameManager games;
    private Combat combat;
    private Weapons weapons;
    private LoadoutManager loadouts;
    private PanelManager panels;
    private BedrockSupport bedrock;
    private ResourcePackManager resourcePacks;
    private RankManager ranks;
    private SplatoonUiManager ui;
    private PaintWandManager paintWand;
    private PlazaManager plaza;
    private LobbyManager lobby;
    private ReconManager recon;
    private ProfileManager profiles;
    private CompetitiveManager competitive;
    private SplatfestManager splatfest;
    private EventMatchManager events;
    private TableturfManager tableturf;
    private ClanManager clans;
    private MatchResultGui resultGui;
    private GratePassManager grates;
    private DeathZoneManager deathZones;
    private EconomyManager economy;
    private ShopGuiManager shops;
    private FriendManager friends;
    private PrivateMatchManager privateMatches;
    private SplatoonMenuGui menuGui;
    private NpcManager npcs;
    private PlaceholderIntegration placeholders;
    private NamespacedKey hubItemKey;
    private NamespacedKey loadoutItemKey;
    private NamespacedKey bombKey;
    private NamespacedKey subKey;
    private NamespacedKey tacticalMapKey;
    private NamespacedKey paintWandKey;
    private NamespacedKey plazaSquidKey;
    private NamespacedKey lobbyWandKey;
    private NamespacedKey lobbyWeaponKey;
    private NamespacedKey noPhaseWandKey;
    private NamespacedKey deathZoneWandKey;
    private NamespacedKey signalKey;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        settings = new Settings(getConfig());
        // Extract packs and sync Geyser v2 mappings / Bedrock 3D pack before Geyser-Spigot enables.
        resourcePacks = new ResourcePackManager(this, settings);
        hubItemKey = new NamespacedKey(this, "hub_item");
        loadoutItemKey = new NamespacedKey(this, "loadout_item");
        bombKey = new NamespacedKey(this, "ink_bomb");
        subKey = new NamespacedKey(this, "sub_weapon");
        tacticalMapKey = new NamespacedKey(this, "tactical_map");
        paintWandKey = new NamespacedKey(this, "paint_wand");
        plazaSquidKey = new NamespacedKey(this, "plaza_squid");
        lobbyWandKey = new NamespacedKey(this, "lobby_paint_wand");
        lobbyWeaponKey = new NamespacedKey(this, "lobby_weapon");
        noPhaseWandKey = new NamespacedKey(this, "no_phase_wand");
        deathZoneWandKey = new NamespacedKey(this, "death_zone_wand");
        signalKey = new NamespacedKey(this, "match_signal");
        weapons = new Weapons(this);

        stages = new StageManager(this);
        if (settings.stageAutoSelectFirst && stages.selectedName() == null && !stages.stages().isEmpty()) {
            stages.select(stages.stages().keySet().iterator().next());
        }

        arena = new Arena(this, settings, stages);
        games = new GameManager(this, settings, arena);
        combat = new Combat(this);
        loadouts = new LoadoutManager(this, weapons);
        panels = new PanelManager(this);
        bedrock = new BedrockSupport(this, settings.floodgateFallbackPrefix, settings.geyserProxyMode);
        ranks = new RankManager(this, settings);
        ui = new SplatoonUiManager(this);
        paintWand = new PaintWandManager(this);
        plaza = new PlazaManager(this, settings);
        lobby = new LobbyManager(this, settings);
        grates = new GratePassManager(this);
        deathZones = new DeathZoneManager(this);
        economy = new EconomyManager(this, settings);
        shops = new ShopGuiManager(this);
        friends = new FriendManager(this);
        privateMatches = new PrivateMatchManager(this);
        menuGui = new SplatoonMenuGui(this);
        recon = new ReconManager(this);
        profiles = new ProfileManager(this);
        competitive = new CompetitiveManager(this);
        splatfest = new SplatfestManager(this);
        events = new EventMatchManager(this);
        tableturf = new TableturfManager(this);
        clans = new ClanManager(this);
        resultGui = new MatchResultGui(this);

        // Keep the optional integration behind a runtime check so Splatoon also starts without PAPI.
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            placeholders = new PlaceholderIntegration(this);
            if (!placeholders.enable()) {
                placeholders = null;
            }
        } else {
            getLogger().info("PlaceholderAPI が見つからないためプレースホルダー連携は無効です。");
        }

        if (Bukkit.getPluginManager().isPluginEnabled("Citizens")) {
            npcs = new CitizensNpcManager(this);
            npcs.enable();
            getLogger().info("Citizens 連携を有効化しました (/splatoon npc)。");
        } else {
            getLogger().info("Citizens が見つからないため NPC 連携は無効です。");
        }

        getServer().getPluginManager().registerEvents(new GameListener(this), this);

        SplatoonCommand command = new SplatoonCommand(this);
        PluginCommand pluginCommand = getCommand("splatoon");
        if (pluginCommand != null) {
            pluginCommand.setExecutor(command);
            pluginCommand.setTabCompleter(command);
        }

        getServer().getScheduler().runTaskTimer(this, games::tick, 1L, 1L);
        getServer().getScheduler().runTaskTimer(this, paintWand::tickPreview, 8L, 8L);
        getServer().getScheduler().runTaskTimer(this, plaza::tick, 1L, 1L);
        getServer().getScheduler().runTaskTimer(this, lobby::tickPreview, 8L, 8L);
        getServer().getScheduler().runTaskTimer(this, lobby::tickPractice, 2L, 2L);
        getServer().getScheduler().runTaskTimer(this, recon::tick, 2L, 2L);
        getServer().getScheduler().runTaskTimer(this, grates::tickPhasing, 1L, 1L);
        getServer().getScheduler().runTaskTimer(this, grates::tickParticles, 8L, 8L);
        getServer().getScheduler().runTaskTimer(this, deathZones::tickParticles, 8L, 8L);
        getServer().getScheduler().runTaskTimer(this, economy::tickHubHud, 20L, 20L);
        getServer().getScheduler().runTaskLater(this, () -> {
            bedrock.refresh(false);
            ui.engine().refreshCumulus();
            plaza.purgeOrphanSquids();
        }, 20L);

        boolean loadAtStartup = stages.selected() != null
                ? settings.stageLoadOnStartup
                : settings.buildOnStartup;
        if (loadAtStartup) {
            getServer().getScheduler().runTaskLater(this, () -> {
                if (!arena.ensureBuilt()) {
                    if (stages.selected() != null) {
                        getLogger().warning("選択中ステージの読み込みに失敗しました。"
                                + "/splatoon stage info で設定を確認してください。");
                    } else {
                        getLogger().warning("アリーナの自動建築に失敗しました。"
                                + "/splatoon arena rebuild で再試行できます。");
                    }
                }
            }, 20L);
        }

        getLogger().info("Splatoon を有効化しました (Paper 26.1.2 / /splatoon join)");
    }

    @Override
    public void onDisable() {
        if (placeholders != null) {
            placeholders.disable();
            placeholders = null;
        }
        if (games != null) {
            games.shutdown();
        }
        if (plaza != null) {
            plaza.exitAll();
        }
        if (lobby != null) {
            lobby.shutdown();
        }
        if (recon != null) {
            recon.shutdown();
        }
        if (grates != null) {
            grates.shutdown();
        }
        if (arena != null) {
            // Stage worlds persist between restarts, so ink must be cleaned up.
            arena.restorePaintedBlocks();
        }
        if (npcs != null) {
            npcs.disable();
        }
        if (resourcePacks != null) {
            resourcePacks.shutdown();
        }
        if (ranks != null) {
            ranks.save();
        }
        if (economy != null) {
            economy.save();
        }
        if (profiles != null) {
            profiles.save();
        }
        if (competitive != null) {
            competitive.save();
        }
        if (splatfest != null) {
            splatfest.save();
        }
        if (events != null) {
            events.save();
        }
        if (tableturf != null) {
            tableturf.save();
        }
        if (clans != null) {
            clans.save();
        }
        if (friends != null) {
            friends.save();
        }
    }

    /** Reloads config.yml. The active match is protected from reloads. */
    public boolean reloadPlugin(org.bukkit.command.CommandSender sender, boolean rebuildArena) {
        if (games != null && games.active() != null) {
            sender.sendMessage(Text.error("試合中はリロードできません。先に /splatoon stop してください。"));
            return false;
        }
        try {
            reloadConfig();
        } catch (Exception ex) {
            getLogger().severe("config.yml の読み込みに失敗しました: " + ex.getMessage());
            sender.sendMessage(Text.error("config.yml を読み込めませんでした。コンソールを確認してください。"));
            return false;
        }
        settings = new Settings(getConfig());
        stages.load();
        arena.updateSettings(settings);
        games.updateSettings(settings);
        bedrock.updateSettings(settings.floodgateFallbackPrefix, settings.geyserProxyMode);
        bedrock.refresh(false);
        resourcePacks.updateSettings(settings);
        ranks.updateSettings(settings);
        economy.updateSettings(settings);
        ui.reload();
        plaza.updateSettings(settings);
        lobby.updateSettings(settings);
        lobby.load();
        grates.load();
        InkPalette fixedPalette = InkPalette.byId(settings.inkPalette);
        if (fixedPalette != null) {
            GameTeam.setActivePalette(fixedPalette);
        }
        if (rebuildArena) {
            if (!arena.rebuild()) {
                sender.sendMessage(Text.error("アリーナの再建築に失敗しました。コンソールを確認してください。"));
                return false;
            }
        }
        if (placeholders != null) {
            placeholders.refreshNow();
        }
        sender.sendMessage(Text.success("設定をリロードしました。"));
        return true;
    }

    /** Fixed hotbar slot for Match Select (slot 0 = leftmost) and Menu (slot 8 = rightmost) outside matches. */
    public static final int HUB_MATCH_SLOT = 0;
    public static final int HUB_MENU_SLOT = 8;

    public boolean isHubLockedItem(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return false;
        }
        var pdc = item.getItemMeta().getPersistentDataContainer();
        return pdc.has(hubItemKey, PersistentDataType.BYTE)
                || pdc.has(loadoutItemKey, PersistentDataType.BYTE);
    }

    public void giveHubItem(Player player) {
        giveHubItems(player, true, true);
    }

    /** Called on join / match exit; pins Match Select to slot 0 and Menu to slot 8. */
    public void giveHubItemsOnJoin(Player player) {
        giveHubItems(player, settings.giveJoinItem, settings.giveLoadoutItem);
    }

    private void giveHubItems(Player player, boolean joinItem, boolean loadoutItem) {
        if (player == null || !player.isOnline()) {
            return;
        }
        if (joinItem) {
            pinHubItemToSlot(player, hubItemKey, createJoinItem(), HUB_MATCH_SLOT);
        }
        if (loadoutItem) {
            pinHubItemToSlot(player, loadoutItemKey, createLoadoutItem(), HUB_MENU_SLOT);
        }
    }

    /**
     * Ensures the hub item identified by {@code key} sits strictly at {@code targetSlot},
     * removing any duplicates/legacy items from other slots and safely relocating any
     * non-hub item currently occupying {@code targetSlot}.
     */
    private void pinHubItemToSlot(Player player, NamespacedKey key, ItemStack fresh, int targetSlot) {
        var inv = player.getInventory();
        ItemStack[] contents = inv.getContents();
        for (int i = 0; i < contents.length; i++) {
            if (i == targetSlot) continue;
            ItemStack item = contents[i];
            if (item != null && item.hasItemMeta()
                    && item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE)) {
                inv.setItem(i, null);
            }
        }
        ItemStack offhand = inv.getItemInOffHand();
        if (offhand != null && offhand.hasItemMeta()
                && offhand.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE)) {
            inv.setItemInOffHand(null);
        }
        ItemStack existing = inv.getItem(targetSlot);
        if (existing != null && !existing.getType().isAir() && !isHubLockedItem(existing)) {
            int empty = inv.firstEmpty();
            if (empty >= 0 && empty != HUB_MATCH_SLOT && empty != HUB_MENU_SLOT) {
                inv.setItem(empty, existing);
            } else {
                // Find any free slot other than the two pinned slots
                for (int s = 0; s < 36; s++) {
                    if (s == HUB_MATCH_SLOT || s == HUB_MENU_SLOT) continue;
                    ItemStack cur = inv.getItem(s);
                    if (cur == null || cur.getType().isAir()) {
                        inv.setItem(s, existing);
                        break;
                    }
                }
            }
        }
        inv.setItem(targetSlot, fresh);
    }

    private ItemStack createJoinItem() {
        ItemStack item = new ItemStack(org.bukkit.Material.STICK);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("マッチ選択 (ロビー)", NamedTextColor.AQUA, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("右クリックでマッチ選択画面を開く", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("レギュラー / バンカラ / プライベートマッチ", NamedTextColor.DARK_GRAY)
                        .decoration(TextDecoration.ITALIC, false)
        ));
        meta.getPersistentDataContainer().set(hubItemKey, PersistentDataType.BYTE, (byte) 1);
        Weapons.applyMenuIcon(meta, "hub_lobby");
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack createLoadoutItem() {
        ItemStack item = new ItemStack(org.bukkit.Material.STICK);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("メニュー", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("右クリックでスプラトゥーン メニューを開く", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("マップ・ショップ・カスタマイズ・マッチ・フレンド", NamedTextColor.DARK_GRAY)
                        .decoration(TextDecoration.ITALIC, false)
        ));
        meta.getPersistentDataContainer().set(loadoutItemKey, PersistentDataType.BYTE, (byte) 1);
        Weapons.applyMenuIcon(meta, "hub_menu");
        item.setItemMeta(meta);
        return item;
    }

    public Settings settings() {
        return settings;
    }

    public StageManager stages() {
        return stages;
    }

    public Arena arena() {
        return arena;
    }

    /** Null when Citizens is not installed. */
    public NpcManager npcs() {
        return npcs;
    }

    public GameManager games() {
        return games;
    }

    public Combat combat() {
        return combat;
    }

    public Weapons weapons() {
        return weapons;
    }

    public LoadoutManager loadouts() {
        return loadouts;
    }

    public PanelManager panels() {
        return panels;
    }

    public BedrockSupport bedrock() {
        return bedrock;
    }

    public ResourcePackManager resourcePacks() {
        return resourcePacks;
    }

    public RankManager ranks() {
        return ranks;
    }

    public SplatoonUiManager ui() {
        return ui;
    }

    public PaintWandManager paintWand() {
        return paintWand;
    }

    public PlazaManager plaza() {
        return plaza;
    }

    public GratePassManager grates() {
        return grates;
    }

    public DeathZoneManager deathZones() {
        return deathZones;
    }

    public EconomyManager economy() {
        return economy;
    }

    /**
     * Warps the player right in front of the placed Shop NPC (Splatoon 3 menu fast-travel!).
     * If the NPC has not been placed yet, opens that shop UI directly.
     */
    public void warpToShop(Player player, ShopGuiManager.ShopKind kind) {
        if (player == null || kind == null) {
            return;
        }
        if (games.isPlaying(player)) {
            player.sendMessage(Text.error("試合中はショップへ移動できません。"));
            return;
        }
        NpcAction action = switch (kind) {
            case WEAPON -> NpcAction.WEAPON_SHOP;
            case HEAD -> NpcAction.HEAD_SHOP;
            case CLOTHING -> NpcAction.CLOTHING_SHOP;
            case SHOES -> NpcAction.SHOES_SHOP;
        };
        org.bukkit.Location npcLoc = npcs != null ? npcs.locationOf(action) : null;
        if (npcLoc != null && npcLoc.getWorld() != null) {
            org.bukkit.util.Vector dir = npcLoc.getDirection().clone().setY(0);
            if (dir.lengthSquared() < 0.001) {
                dir = new org.bukkit.util.Vector(0, 0, 1);
            }
            dir.normalize();
            org.bukkit.Location dest = npcLoc.clone().add(dir.multiply(2.0));
            // If 2 blocks in front is blocked by a solid wall, stand right beside NPC instead
            if (dest.getBlock().getType().isSolid() || dest.clone().add(0, 1, 0).getBlock().getType().isSolid()) {
                dest = npcLoc.clone().add(0, 0.1, 0);
            }
            // Face the shopkeeper NPC
            org.bukkit.util.Vector faceNpc = npcLoc.toVector().subtract(dest.toVector()).setY(0);
            if (faceNpc.lengthSquared() > 0.001) {
                dest.setDirection(faceNpc.normalize());
            }
            dest.setPitch(0f);
            if (plaza != null) {
                plaza.exitSquid(player);
            }
            player.closeInventory();
            player.teleport(dest);
            player.playSound(dest, org.bukkit.Sound.ENTITY_PLAYER_SPLASH, 0.8f, 1.4f);
            dest.getWorld().spawnParticle(org.bukkit.Particle.SPLASH, dest.clone().add(0, 0.8, 0), 20, 0.4, 0.4, 0.4, 0.05);
            player.sendMessage(Text.success(kind.shopBrand() + "（" + kind.shopType() + "）へワープしました！ 店主を右クリックして買い物ができます。"));
            return;
        }
        shops.open(player, kind);
    }

    public boolean hasShopNpc(ShopGuiManager.ShopKind kind) {
        if (npcs == null || !npcs.available() || kind == null) {
            return false;
        }
        NpcAction action = switch (kind) {
            case WEAPON -> NpcAction.WEAPON_SHOP;
            case HEAD -> NpcAction.HEAD_SHOP;
            case CLOTHING -> NpcAction.CLOTHING_SHOP;
            case SHOES -> NpcAction.SHOES_SHOP;
        };
        return npcs.locationOf(action) != null;
    }

    public ShopGuiManager shops() {
        return shops;
    }

    public FriendManager friends() {
        return friends;
    }

    public PrivateMatchManager privateMatches() {
        return privateMatches;
    }

    public SplatoonMenuGui menuGui() {
        return menuGui;
    }

    public LobbyManager lobby() {
        return lobby;
    }

    public void applySettingsFromConfig() {
        settings = new Settings(getConfig());
        if (games != null) {
            games.updateSettings(settings);
        }
        if (plaza != null) {
            plaza.updateSettings(settings);
        }
        if (lobby != null) {
            lobby.updateSettings(settings);
        }
        if (games == null || games.active() == null) {
            InkPalette fixed = InkPalette.byId(settings.inkPalette);
            if (fixed != null) {
                GameTeam.setActivePalette(fixed);
            }
        }
    }

    public void refreshResourcePacks() {
        settings = new Settings(getConfig());
        if (resourcePacks != null) {
            resourcePacks.updateSettings(settings);
        }
    }

    /** First world that is not the arena, used when no hub lobby is configured. */
    public Location fallbackHub() {
        for (World world : Bukkit.getWorlds()) {
            if (arena == null || arena.world() == null || !world.equals(arena.world())) {
                return world.getSpawnLocation();
            }
        }
        return Bukkit.getWorlds().getFirst().getSpawnLocation();
    }

    public NamespacedKey hubItemKey() {
        return hubItemKey;
    }

    public NamespacedKey loadoutItemKey() {
        return loadoutItemKey;
    }

    public NamespacedKey bombKey() {
        return bombKey;
    }

    public NamespacedKey subKey() {
        return subKey;
    }

    public NamespacedKey tacticalMapKey() {
        return tacticalMapKey;
    }

    public NamespacedKey paintWandKey() {
        return paintWandKey;
    }

    public NamespacedKey plazaSquidKey() {
        return plazaSquidKey;
    }

    public NamespacedKey lobbyWandKey() {
        return lobbyWandKey;
    }

    public NamespacedKey lobbyWeaponKey() {
        return lobbyWeaponKey;
    }

    public NamespacedKey noPhaseWandKey() {
        return noPhaseWandKey;
    }

    public NamespacedKey deathZoneWandKey() {
        return deathZoneWandKey;
    }

    public NamespacedKey signalKey() {
        return signalKey;
    }

    public ReconManager recon() {
        return recon;
    }

    public ProfileManager profiles() {
        return profiles;
    }

    public CompetitiveManager competitive() {
        return competitive;
    }

    public SplatfestManager splatfest() {
        return splatfest;
    }

    public EventMatchManager events() {
        return events;
    }

    public TableturfManager tableturf() {
        return tableturf;
    }

    public ClanManager clans() {
        return clans;
    }

    public MatchResultGui resultGui() {
        return resultGui;
    }
}
