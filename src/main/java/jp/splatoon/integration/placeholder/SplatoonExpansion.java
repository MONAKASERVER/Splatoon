package jp.splatoon.integration.placeholder;

import jp.splatoon.SplatoonPlugin;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Supplier;

/** Thin PlaceholderAPI adapter; all data access is delegated to immutable snapshots. */
final class SplatoonExpansion extends PlaceholderExpansion {

    private final SplatoonPlugin plugin;
    private final Supplier<PlaceholderSnapshot> snapshots;

    SplatoonExpansion(SplatoonPlugin plugin, Supplier<PlaceholderSnapshot> snapshots) {
        this.plugin = plugin;
        this.snapshots = snapshots;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "splatoon";
    }

    @Override
    public @NotNull String getAuthor() {
        return String.join(", ", plugin.getPluginMeta().getAuthors());
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public @Nullable String onRequest(OfflinePlayer player, @NotNull String params) {
        UUID playerId = player == null ? null : player.getUniqueId();
        return snapshots.get().resolve(playerId, params);
    }
}
