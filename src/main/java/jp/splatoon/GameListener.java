package jp.splatoon;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/** All gameplay listeners. */
public final class GameListener implements Listener {

    private final SplatoonPlugin plugin;
    /** Guards against the extra ARM_SWING packet Minecraft sends on the same tick as Q (Drop Item). */
    private final java.util.Map<java.util.UUID, Long> lastDropSubAt = new java.util.HashMap<>();

    public GameListener(SplatoonPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        Match match = plugin.games().matchOf(player);
        PlayerSession session = match == null ? null : match.session(player);

        if (session != null) {
            ItemStack item = event.getItem();
            boolean mainWeapon = plugin.weapons().of(item) != null;
            boolean subWeapon = plugin.weapons().subOf(item) != null;
            boolean specialWeapon = plugin.weapons().specialOf(item) != null;
            boolean tacticalMap = TacticalMapRenderer.isTacticalMap(plugin, item);
            String signalType = plugin.weapons().signalOf(item);
            if (signalType != null && event.getAction() != org.bukkit.event.block.Action.PHYSICAL) {
                event.setCancelled(true);
                match.sendSignal(session, "nice".equals(signalType));
                return;
            }
            if (session.spawnLandingChoosing) {
                event.setCancelled(true);
                if (tacticalMap) {
                    plugin.ui().openSuperJumpMenu(player);
                } else if (event.getAction() != org.bukkit.event.block.Action.PHYSICAL) {
                    match.confirmSpawnLanding(session, false);
                }
                return;
            }
            if (match.specials().hasActiveSpecial(player.getUniqueId()) && !tacticalMap
                    && event.getAction() != org.bukkit.event.block.Action.PHYSICAL) {
                event.setCancelled(true);
                boolean isLeft = event.getAction() == org.bukkit.event.block.Action.LEFT_CLICK_AIR
                        || event.getAction() == org.bukkit.event.block.Action.LEFT_CLICK_BLOCK;
                if (match.specials().handleClick(session, isLeft, player.isSneaking())) {
                    return;
                }
            }
            if (!tacticalMap && event.getAction() != org.bukkit.event.block.Action.PHYSICAL
                    && match.ruleEngine().handleClick(session)) {
                event.setCancelled(true);
                return;
            }
            switch (event.getAction()) {
                case RIGHT_CLICK_AIR -> {
                    if (tacticalMap) {
                        event.setCancelled(true);
                        plugin.ui().openSuperJumpMenu(player);
                        return;
                    }
                    if (mainWeapon) {
                        // Leave RIGHT_CLICK_AIR uncancelled so DataComponentTypes.CONSUMABLE starts
                        // minecraft:using_item & plays every weapon's dedicated 3D motion!
                        plugin.combat().onMainWeaponPress(player, session, false);
                        return;
                    }
                    if (subWeapon) {
                        SubWeapon sw = session.weapon.subWeapon();
                        if (sw == SubWeapon.CURLING_BOMB || sw == SubWeapon.FIZZY_BOMB) {
                            // Leave uncancelled so CONSUMABLE starts handRaised for hold-to-charge!
                            plugin.combat().onSubWeaponPress(player, session, false);
                        } else {
                            event.setCancelled(true);
                            plugin.combat().throwBomb(player, session);
                        }
                        return;
                    }
                    if (specialWeapon) {
                        event.setCancelled(true);
                        triggerSpecialFromItem(player, match, session);
                        return;
                    }
                }
                case RIGHT_CLICK_BLOCK -> {
                    if (tacticalMap) {
                        event.setCancelled(true);
                        plugin.ui().openSuperJumpMenu(player);
                        return;
                    }
                    if (mainWeapon) {
                        // Block world interactions (chests/doors/buttons) while STILL allowing item use
                        // so 3D weapon animations work even when aiming directly at a block!
                        event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
                        event.setUseItemInHand(org.bukkit.event.Event.Result.ALLOW);
                        plugin.combat().onMainWeaponPress(player, session, false);
                        return;
                    }
                    if (subWeapon) {
                        SubWeapon sw = session.weapon.subWeapon();
                        if (sw == SubWeapon.CURLING_BOMB || sw == SubWeapon.FIZZY_BOMB) {
                            event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
                            event.setUseItemInHand(org.bukkit.event.Event.Result.ALLOW);
                            plugin.combat().onSubWeaponPress(player, session, false);
                        } else {
                            event.setCancelled(true);
                            plugin.combat().throwBomb(player, session);
                        }
                        return;
                    }
                    if (specialWeapon) {
                        event.setCancelled(true);
                        triggerSpecialFromItem(player, match, session);
                        return;
                    }
                }
                case LEFT_CLICK_AIR, LEFT_CLICK_BLOCK -> {
                    if (tacticalMap) {
                        event.setCancelled(true);
                        plugin.ui().openSuperJumpMenu(player);
                        return;
                    }
                    if (mainWeapon && plugin.settings().shootOnLeftClick) {
                        event.setCancelled(true);
                        if (session.weapon.weaponCategory() == WeaponCategory.DUALIES
                                && (player.isHandRaised() || player.isSprinting())) {
                            plugin.combat().performDualieRoll(player, session);
                        } else {
                            plugin.combat().onMainWeaponPress(player, session, true);
                        }
                        return;
                    }
                    if (subWeapon && plugin.settings().shootOnLeftClick) {
                        event.setCancelled(true);
                        plugin.combat().throwBomb(player, session);
                        return;
                    }
                    if (specialWeapon && plugin.settings().shootOnLeftClick) {
                        event.setCancelled(true);
                        triggerSpecialFromItem(player, match, session);
                        return;
                    }
                }
                default -> {
                }
            }
            event.setCancelled(true);
            return;
        }

        ItemStack item = event.getItem();
        if (plugin.deathZones().isWand(item)) {
            event.setCancelled(true);
            if (event.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) {
                return;
            }
            switch (event.getAction()) {
                case RIGHT_CLICK_BLOCK -> {
                    if (event.getClickedBlock() != null) {
                        plugin.deathZones().handleBlockClick(player, event.getClickedBlock(), true);
                    }
                }
                case LEFT_CLICK_BLOCK -> {
                    if (event.getClickedBlock() != null) {
                        plugin.deathZones().handleBlockClick(player, event.getClickedBlock(), false);
                    }
                }
                case RIGHT_CLICK_AIR -> plugin.deathZones().handleAirClick(player, true);
                case LEFT_CLICK_AIR -> plugin.deathZones().handleAirClick(player, false);
                default -> {
                }
            }
            return;
        }
        if (plugin.grates().isNoPhaseWand(item)) {
            event.setCancelled(true);
            if (event.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) {
                return;
            }
            switch (event.getAction()) {
                case RIGHT_CLICK_BLOCK -> {
                    if (event.getClickedBlock() != null) {
                        plugin.grates().handleWandBlockClick(player, event.getClickedBlock(), true);
                    }
                }
                case LEFT_CLICK_BLOCK -> {
                    if (event.getClickedBlock() != null) {
                        plugin.grates().handleWandBlockClick(player, event.getClickedBlock(), false);
                    }
                }
                case RIGHT_CLICK_AIR -> plugin.grates().handleWandAirClick(player, true);
                case LEFT_CLICK_AIR -> plugin.grates().handleWandAirClick(player, false);
                default -> {
                }
            }
            return;
        }
        if (plugin.lobby().isWand(item)) {
            event.setCancelled(true);
            if (event.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) {
                return;
            }
            switch (event.getAction()) {
                case RIGHT_CLICK_BLOCK -> {
                    if (event.getClickedBlock() != null) {
                        plugin.lobby().handleWandBlockClick(player, event.getClickedBlock(), true);
                    }
                }
                case LEFT_CLICK_BLOCK -> {
                    if (event.getClickedBlock() != null) {
                        plugin.lobby().handleWandBlockClick(player, event.getClickedBlock(), false);
                    }
                }
                case RIGHT_CLICK_AIR -> plugin.lobby().handleWandAirClick(player, true);
                case LEFT_CLICK_AIR -> plugin.lobby().handleWandAirClick(player, false);
                default -> {
                }
            }
            return;
        }
        if (plugin.lobby().isLobbyWeapon(item) || plugin.recon().isReconWeapon(item)) {
            if (event.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) {
                event.setCancelled(true);
                return;
            }
            boolean isRecon = plugin.recon().isReconWeapon(item);
            switch (event.getAction()) {
                case RIGHT_CLICK_AIR -> {
                    if (isRecon) plugin.recon().fireReconShot(player);
                    else plugin.lobby().firePracticeShot(player);
                }
                case RIGHT_CLICK_BLOCK -> {
                    event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
                    event.setUseItemInHand(org.bukkit.event.Event.Result.ALLOW);
                    if (isRecon) plugin.recon().fireReconShot(player);
                    else plugin.lobby().firePracticeShot(player);
                }
                case LEFT_CLICK_AIR, LEFT_CLICK_BLOCK -> {
                    event.setCancelled(true);
                    if (isRecon) plugin.recon().fireReconShot(player);
                    else plugin.lobby().firePracticeShot(player);
                }
                default -> {
                }
            }
            return;
        }
        if (plugin.paintWand().isWand(item)) {
            event.setCancelled(true);
            if (event.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) {
                return;
            }
            switch (event.getAction()) {
                case RIGHT_CLICK_BLOCK -> {
                    if (event.getClickedBlock() != null) {
                        plugin.paintWand().handleBlockClick(player, event.getClickedBlock(), true);
                    }
                }
                case LEFT_CLICK_BLOCK -> {
                    if (event.getClickedBlock() != null) {
                        plugin.paintWand().handleBlockClick(player, event.getClickedBlock(), false);
                    }
                }
                case RIGHT_CLICK_AIR -> plugin.paintWand().handleAirClick(player, true);
                case LEFT_CLICK_AIR -> plugin.paintWand().handleAirClick(player, false);
                default -> {
                }
            }
            return;
        }
        if (item != null && item.getItemMeta() != null) {
            if (item.getItemMeta().getPersistentDataContainer()
                    .has(plugin.hubItemKey(), PersistentDataType.BYTE)) {
                event.setCancelled(true);
                if (plugin.games().isPlaying(player)) {
                    player.sendMessage(Text.error("試合中はマッチ選択を開けません。"));
                } else {
                    plugin.menuGui().openLobbyMatch(player, PrivateMatchManager.MatchMode.REGULAR);
                }
                return;
            }
            if (item.getItemMeta().getPersistentDataContainer()
                    .has(plugin.loadoutItemKey(), PersistentDataType.BYTE)) {
                event.setCancelled(true);
                if (plugin.games().isPlaying(player)) {
                    player.sendMessage(Text.error("試合中はメニューを開けません。"));
                } else {
                    plugin.menuGui().openXMenu(player);
                }
            }
        }
    }

    @EventHandler
    public void onArmSwing(PlayerAnimationEvent event) {
        // Geyser/Bedrock "attack" on air or an entity only sends an arm swing, so use it as
        // a left-click trigger as well. The shot cooldown de-duplicates the interact event.
        if (event.getAnimationType() != PlayerAnimationType.ARM_SWING
                || !plugin.settings().shootOnLeftClick) {
            return;
        }
        Player player = event.getPlayer();
        Match match = plugin.games().matchOf(player);
        PlayerSession session = match == null ? null : match.session(player);
        if (session == null) {
            ItemStack main = player.getInventory().getItemInMainHand();
            if (plugin.recon().isReconWeapon(main)) {
                plugin.recon().fireReconShot(player);
            } else if (plugin.lobby().isLobbyWeapon(main)) {
                plugin.lobby().firePracticeShot(player);
            }
            return;
        }
        ItemStack item = player.getInventory().getItemInMainHand();
        if (session.spawnLandingChoosing) {
            if (TacticalMapRenderer.isTacticalMap(plugin, item)) {
                plugin.ui().openSuperJumpMenu(player);
            } else {
                match.confirmSpawnLanding(session, false);
            }
            return;
        }
        if (TacticalMapRenderer.isTacticalMap(plugin, item)) {
            plugin.ui().openSuperJumpMenu(player);
            return;
        }
        Long dropAt = lastDropSubAt.get(player.getUniqueId());
        if (dropAt != null && System.currentTimeMillis() - dropAt < 120L) {
            return;
        }
        if (match.specials().hasActiveSpecial(player.getUniqueId())) {
            if (match.specials().handleClick(session, true, player.isSneaking())) {
                return;
            }
        }
        if (match.ruleEngine().handleClick(session)) {
            return;
        }
        if (plugin.weapons().of(item) != null) {
            if (session.weapon.weaponCategory() == WeaponCategory.DUALIES
                    && (player.isHandRaised() || player.isSprinting())) {
                plugin.combat().performDualieRoll(player, session);
            } else {
                plugin.combat().onMainWeaponPress(player, session, true);
            }
        } else if (plugin.weapons().subOf(item) != null) {
            plugin.combat().throwBomb(player, session);
        } else if (plugin.weapons().specialOf(item) != null) {
            triggerSpecialFromItem(player, match, session);
        }
    }

    private void triggerSpecialFromItem(Player player, Match match, PlayerSession session) {
        if (!match.activateSpecial(session)) {
            int pct = (int) Math.floor(Math.max(0.0, Math.min(100.0, session.special)));
            player.sendActionBar(Component.text("スペシャル未満タン (" + pct + "%)", NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.4f, 0.7f);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        Match match = plugin.games().matchOf(event.getPlayer());
        if (match == null) {
            return;
        }
        PlayerSession session = match.session(event.getPlayer());
        if (session == null || session.restoring) {
            return;
        }
        if (match.state() == Match.State.ENDING) {
            return;
        }
        Location to = event.getTo();
        if (to == null || to.getWorld() == null) {
            return;
        }
        if (match.arena().world() != null && !to.getWorld().equals(match.arena().world())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(Text.error("試合中はテレポートできません。"));
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        Match match = plugin.games().matchOf(event.getPlayer());
        if (match != null && match.isFrozen(event.getPlayer().getUniqueId())) {
            Location from = event.getFrom();
            Location to = event.getTo();
            if (to == null) {
                return;
            }
            if (from.getX() != to.getX() || from.getY() != to.getY() || from.getZ() != to.getZ()) {
                Location locked = from.clone();
                locked.setYaw(to.getYaw());
                locked.setPitch(to.getPitch());
                event.setTo(locked);
            }
            return;
        }
        plugin.grates().onMove(event.getPlayer(), event.getFrom(), event.getTo());
    }

    @EventHandler
    public void onDamage(EntityDamageEvent event) {
        if (plugin.plaza().isPlazaSquidEntity(event.getEntity())) {
            event.setCancelled(true);
            return;
        }
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        Match match = plugin.games().matchOf(player);
        if (match == null) {
            return;
        }
        PlayerSession session = match.session(player);
        if (session == null) {
            return;
        }
        if (event.getCause() == EntityDamageEvent.DamageCause.KILL) {
            return;
        }
        if (!session.damageAllowed) {
            event.setCancelled(true);
        }
        if (event.getCause() == EntityDamageEvent.DamageCause.VOID) {
            event.setCancelled(true);
            match.exitMatchSquid(session);
            match.cancelSuperJump(session);
            match.onRespawn(session);
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getPlayer();
        Match match = plugin.games().matchOf(player);
        if (match == null) {
            return;
        }
        PlayerSession session = match.session(player);
        if (session == null) {
            return;
        }

        event.setKeepInventory(true);
        event.setKeepLevel(true);
        event.getDrops().clear();
        event.setDroppedExp(0);
        event.setShowDeathMessages(false);
        event.deathMessage(null);

        session.deaths++;
        session.alive = false;
        match.exitMatchSquid(session);
        match.specials().onPlayerDeath(player.getUniqueId());
        match.ruleEngine().onPlayerDeath(session);
        match.cancelSpawnLanding(session);
        match.cancelSuperJump(session);

        long now = System.currentTimeMillis();
        PlayerSession killer = session.lastAttacker == null ? null : match.session(session.lastAttacker);
        boolean validKill = killer != null
                && !killer.uuid.equals(session.uuid)
                && now - session.lastAttackerAt <= 8000L;

        // Special gauge penalty (Special Saver / Respawn Punisher).
        session.applyDeathPenalty(validKill ? killer : null);

        if (validKill) {
            killer.kills++;
            killer.currentKillStreak++;
            if (killer.currentKillStreak > killer.maxKillStreak) {
                killer.maxKillStreak = killer.currentKillStreak;
            }
            killer.addSpecial(6.0);
            match.recordFlowCredit(killer, true);
            // Credit assists to teammates of the killer who damaged the victim within 8s
            for (java.util.Map.Entry<java.util.UUID, Long> entry : session.recentDamagers.entrySet()) {
                if (now - entry.getValue() <= 8000L && !entry.getKey().equals(killer.uuid)) {
                    PlayerSession assister = match.session(entry.getKey());
                    if (assister != null && assister.team == killer.team) {
                        assister.assists++;
                        match.recordFlowCredit(assister, false);
                    }
                }
            }
            if (session.has(GearAbility.HAUNT)) {
                match.glow(killer, 160);
            }
            match.broadcast(Component.text("☠ ", NamedTextColor.RED)
                    .append(killer.team.colored(plugin.bedrock().displayName(killer.player)))
                    .append(Component.text(" が ", NamedTextColor.GRAY))
                    .append(session.team.colored(plugin.bedrock().displayName(player)))
                    .append(Component.text(" を倒した！", NamedTextColor.GRAY)));
            killer.player.playSound(killer.player.getLocation(),
                    Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.6f);
        } else {
            match.broadcast(Component.text("☠ ", NamedTextColor.RED)
                    .append(session.team.colored(plugin.bedrock().displayName(player)))
                    .append(Component.text(" が倒れた", NamedTextColor.GRAY)));
        }
        session.currentKillStreak = 0;
        session.flowUntil = 0L;
        session.recentFlowCredit = 0;
        session.squidArmorUntil = 0L;
        session.wallChargeTicks = 0;
        session.wallSurgeReady = false;
        session.recentDamagers.clear();
        session.lastAttacker = null;
        session.lastAttackerAt = 0L;
        match.onPlayerEliminatedSignals(session, validKill ? killer.team : null);

        Location spawn = session.spawnLocation() != null
                ? session.spawnLocation()
                : match.arena().spawn(session.team);
        if (spawn != null) {
            player.setRespawnLocation(spawn, true);
        }
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Match match = plugin.games().matchOf(event.getPlayer());
        if (match == null) {
            return;
        }
        PlayerSession session = match.session(event.getPlayer());
        if (session == null) {
            return;
        }
        Location spawn = session.spawnLocation() != null
                ? session.spawnLocation()
                : match.arena().spawn(session.team);
        if (spawn != null) {
            event.setRespawnLocation(spawn);
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (plugin.games().isActiveMatch(match) && match.session(event.getPlayer()) == session) {
                match.onRespawn(session);
            }
        });
    }

    @EventHandler
    public void onProjectileHit(ProjectileHitEvent event) {
        plugin.combat().handleProjectileHit(event);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        plugin.games().handleQuit(event.getPlayer());
        plugin.privateMatches().handleQuit(event.getPlayer());
        plugin.paintWand().handleQuit(event.getPlayer());
        plugin.lobby().handleQuit(event.getPlayer());
        plugin.recon().handleQuit(event.getPlayer());
        if (plugin.tableturf() != null) {
            plugin.tableturf().handleQuit(event.getPlayer());
        }
        plugin.plaza().exitSquid(event.getPlayer());
        plugin.grates().handleQuit(event.getPlayer());
        plugin.deathZones().handleQuit(event.getPlayer());
    }

    @EventHandler
    public void onToggleSneak(PlayerToggleSneakEvent event) {
        Match match = plugin.games().matchOf(event.getPlayer());
        if (match != null) {
            match.onToggleSneak(event.getPlayer(), event.isSneaking());
            return;
        }
        plugin.plaza().onToggleSneak(event.getPlayer(), event.isSneaking());
    }

    @EventHandler
    public void onResourcePackStatus(org.bukkit.event.player.PlayerResourcePackStatusEvent event) {
        plugin.resourcePacks().onPackStatus(event);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        plugin.friends().updateName(player);
        plugin.plaza().normalizeOnJoin(player);
        if (plugin.games().isAnyActiveArena(player.getLocation())
                && !plugin.games().isPlaying(player)) {
            Location destination = plugin.settings().lobby();
            if (destination == null) {
                destination = plugin.fallbackHub();
            }
            player.teleport(destination);
        }
        if ((plugin.settings().giveJoinItem || plugin.settings().giveLoadoutItem)
                && !plugin.games().isPlaying(player)
                && !plugin.games().isQueued(player)
                && player.hasPermission("splatoon.play")) {
            plugin.giveHubItemsOnJoin(player);
        }
        if (plugin.settings().resourcePackEnabled) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    plugin.resourcePacks().removeMatchInkPack(player);
                    plugin.resourcePacks().sendToPlayer(player);
                }
            }, 20L);
        }
        if (plugin.economy() != null && !plugin.economy().hasChosenSpecies(player)
                && !plugin.games().isPlaying(player)) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline() && !plugin.games().isPlaying(player)
                        && !plugin.economy().hasChosenSpecies(player)) {
                    plugin.menuGui().openSpeciesPicker(player, true);
                }
            }, 45L);
        }
    }

    @EventHandler
    public void onInventoryClose(org.bukkit.event.inventory.InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof SplatoonMenuGui.MenuHolder holder)) {
            return;
        }
        if (holder.screen == SplatoonMenuGui.Screen.SPECIES_PICKER && holder.firstJoin
                && event.getPlayer() instanceof Player player
                && !plugin.economy().hasChosenSpecies(player)
                && !plugin.games().isPlaying(player)) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline() && !plugin.economy().hasChosenSpecies(player)
                        && !plugin.games().isPlaying(player)) {
                    plugin.menuGui().openSpeciesPicker(player, true);
                }
            }, 2L);
        }
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        Player player = event.getPlayer();
        Match match = plugin.games().matchOf(player);
        if (match != null) {
            event.setCancelled(true);
            PlayerSession session = match.session(player);
            if (session != null && match.state() == Match.State.PLAYING
                    && session.alive && !session.spawnLandingChoosing && !session.superJumping
                    && !match.specials().hasActiveSpecial(player.getUniqueId())) {
                lastDropSubAt.put(player.getUniqueId(), System.currentTimeMillis());
                if (match.ruleEngine().handleClamThrow(session)) {
                    return;
                }
                if (match.ruleEngine().isRainmakerCarrier(player.getUniqueId())) {
                    return;
                }
                plugin.combat().throwBomb(player, session);
            }
            return;
        }
        if (plugin.lobby().isLobbyWeapon(event.getItemDrop().getItemStack())
                || plugin.isHubLockedItem(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (plugin.tableturf() != null && plugin.tableturf().isTableturfInventory(event.getView().getTopInventory())) {
            plugin.tableturf().handleClick(event);
            return;
        }
        if (plugin.resultGui() != null && plugin.resultGui().isResultInventory(event.getView().getTopInventory())) {
            plugin.resultGui().handleClick(event);
            return;
        }
        if (event.getView().getTopInventory().getHolder() instanceof SplatoonMenuGui.MenuHolder holder) {
            event.setCancelled(true);
            if (event.getWhoClicked() instanceof Player player
                    && event.getClickedInventory() == event.getView().getTopInventory()) {
                plugin.menuGui().handleClick(player, holder, event);
            }
            return;
        }
        if (event.getView().getTopInventory().getHolder() instanceof ShopGuiManager.ShopHolder holder) {
            event.setCancelled(true);
            if (event.getWhoClicked() instanceof Player player
                    && event.getClickedInventory() == event.getView().getTopInventory()) {
                plugin.shops().handleClick(player, holder, event);
            }
            return;
        }
        if (event.getView().getTopInventory().getHolder() instanceof PanelManager.Holder holder) {
            event.setCancelled(true);
            if (event.getWhoClicked() instanceof Player player
                    && event.getClickedInventory() == event.getView().getTopInventory()) {
                plugin.panels().handleClick(player, holder, event);
            }
            return;
        }
        if (event.getView().getTopInventory().getHolder() instanceof LoadoutManager.MenuHolder holder) {
            event.setCancelled(true);
            if (event.getWhoClicked() instanceof Player player
                    && event.getClickedInventory() == event.getView().getTopInventory()) {
                plugin.loadouts().handleClick(player, holder, event.getRawSlot());
            }
            return;
        }
        if (event.getWhoClicked() instanceof Player player) {
            if (isInMatch(player)) {
                event.setCancelled(true);
                return;
            }
            if (player.getGameMode() != org.bukkit.GameMode.CREATIVE) {
                if (plugin.isHubLockedItem(event.getCurrentItem())
                        || plugin.isHubLockedItem(event.getCursor())) {
                    event.setCancelled(true);
                    return;
                }
                if (event.getClick() == org.bukkit.event.inventory.ClickType.NUMBER_KEY) {
                    int hb = event.getHotbarButton();
                    if (hb == SplatoonPlugin.HUB_MATCH_SLOT || hb == SplatoonPlugin.HUB_MENU_SLOT) {
                        event.setCancelled(true);
                        return;
                    }
                }
                if (event.getClickedInventory() == player.getInventory()
                        && (event.getSlot() == SplatoonPlugin.HUB_MATCH_SLOT
                                || event.getSlot() == SplatoonPlugin.HUB_MENU_SLOT)) {
                    event.setCancelled(true);
                }
            }
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof SplatoonMenuGui.MenuHolder) {
            event.setCancelled(true);
            return;
        }
        if (event.getView().getTopInventory().getHolder() instanceof ShopGuiManager.ShopHolder) {
            event.setCancelled(true);
            return;
        }
        if (event.getView().getTopInventory().getHolder() instanceof PanelManager.Holder) {
            event.setCancelled(true);
            return;
        }
        if (event.getView().getTopInventory().getHolder() instanceof LoadoutManager.MenuHolder) {
            event.setCancelled(true);
            return;
        }
        if (event.getWhoClicked() instanceof Player player) {
            if (isInMatch(player)) {
                event.setCancelled(true);
                return;
            }
            if (player.getGameMode() != org.bukkit.GameMode.CREATIVE) {
                if (plugin.isHubLockedItem(event.getOldCursor())) {
                    event.setCancelled(true);
                    return;
                }
                for (int raw : event.getRawSlots()) {
                    if (event.getView().getInventory(raw) == player.getInventory()) {
                        int slot = event.getView().convertSlot(raw);
                        if (slot == SplatoonPlugin.HUB_MATCH_SLOT || slot == SplatoonPlugin.HUB_MENU_SLOT) {
                            event.setCancelled(true);
                            return;
                        }
                    }
                }
            }
        }
    }

    @EventHandler
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        Match match = plugin.games().matchOf(player);
        if (match == null) {
            if (player.getGameMode() != org.bukkit.GameMode.CREATIVE
                    && (plugin.isHubLockedItem(event.getMainHandItem())
                            || plugin.isHubLockedItem(event.getOffHandItem()))) {
                event.setCancelled(true);
            }
            return;
        }
        event.setCancelled(true);
        PlayerSession session = match.session(player);
        if (session != null) {
            if (match.specials().hasActiveSpecial(player.getUniqueId())) {
                match.specials().handleSecondaryKey(session);
            } else {
                // The swap-hands key doubles as the special activation key in the arena.
                match.activateSpecial(session);
            }
        }
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player && isInMatch(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onFood(FoodLevelChangeEvent event) {
        if (event.getEntity() instanceof Player player && isInMatch(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onToggleFlight(PlayerToggleFlightEvent event) {
        Match match = plugin.games().matchOf(event.getPlayer());
        if (match != null) {
            event.setCancelled(true);
            PlayerSession session = match.session(event.getPlayer());
            if (session != null && session.spawnLandingChoosing) {
                event.getPlayer().setFlying(true);
            }
        }
    }

    @EventHandler
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (plugin.plaza().isPlazaSquidEntity(event.getRightClicked())) {
            event.setCancelled(true);
            return;
        }
        if (isInMatch(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onBreak(BlockBreakEvent event) {
        ItemStack hand = event.getPlayer().getInventory().getItemInMainHand();
        if (plugin.paintWand().isWand(hand) || plugin.lobby().isWand(hand)
                || plugin.lobby().isLobbyWeapon(hand)
                || plugin.grates().isNoPhaseWand(hand)
                || plugin.deathZones().isWand(hand)) {
            event.setCancelled(true);
            return;
        }
        if (isInMatch(event.getPlayer()) || plugin.games().isAnyActiveArena(event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent event) {
        if (isInMatch(event.getPlayer()) || plugin.games().isAnyActiveArena(event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    private boolean isInMatch(Player player) {
        return plugin.games().isPlaying(player);
    }
}
