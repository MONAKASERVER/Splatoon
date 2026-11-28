package jp.splatoon;

import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Optional GeyserMC / Floodgate integration.
 *
 * <p>Resolves both FloodgateApi and GeyserApi reflectively so the plugin works cleanly
 * regardless of plugin load order (including when Splatoon loads before Geyser-Spigot
 * to pre-install custom_mappings and Bedrock resource packs).</p>
 */
public final class BedrockSupport {

    private final SplatoonPlugin plugin;
    private String fallbackPrefix;

    private Object floodgateApi;
    private Method fgIsFloodgatePlayer;
    private Method fgGetPlayer;
    private Method fgGetUsername;
    private boolean floodgateAvailable;

    private Object geyserApi;
    private Method geyserIsBedrockPlayer;
    private boolean geyserAvailable;

    public BedrockSupport(SplatoonPlugin plugin, String fallbackPrefix) {
        this.plugin = plugin;
        this.fallbackPrefix = fallbackPrefix == null ? "" : fallbackPrefix;
        refresh(true);
    }

    /** Attempts to bind FloodgateApi and GeyserApi (safe to call again after delayed boot). */
    public void refresh(boolean log) {
        if (!floodgateAvailable) {
            try {
                Class<?> apiClass = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
                Method getInstance = apiClass.getMethod("getInstance");
                Object instance = getInstance.invoke(null);
                if (instance != null) {
                    floodgateApi = instance;
                    fgIsFloodgatePlayer = apiClass.getMethod("isFloodgatePlayer", UUID.class);
                    fgGetPlayer = apiClass.getMethod("getPlayer", UUID.class);
                    Class<?> playerClass = Class.forName("org.geysermc.floodgate.api.player.FloodgatePlayer");
                    try {
                        fgGetUsername = playerClass.getMethod("getUsername");
                    } catch (NoSuchMethodException ignored) {
                    }
                    floodgateAvailable = true;
                    plugin.getLogger().info("Floodgate 連携を有効化しました（Bedrock プレイヤー対応）");
                }
            } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            }
        }
        if (!geyserAvailable) {
            try {
                Class<?> apiClass = Class.forName("org.geysermc.geyser.api.GeyserApi");
                Method apiMethod = apiClass.getMethod("api");
                Object instance = apiMethod.invoke(null);
                if (instance != null) {
                    geyserApi = instance;
                    geyserIsBedrockPlayer = apiClass.getMethod("isBedrockPlayer", UUID.class);
                    geyserAvailable = true;
                    plugin.getLogger().info("GeyserMC API 連携を有効化しました（Bedrock 3D モデル・操作対応）");
                }
            } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            }
        }
        if (log && !floodgateAvailable && !geyserAvailable) {
            plugin.getLogger().info("Floodgate / GeyserMC は起動待ち、または未導入です（遅延再チェックします）");
        }
    }

    public boolean available() {
        return floodgateAvailable || geyserAvailable;
    }

    public boolean geyserAvailable() {
        return geyserAvailable;
    }

    public boolean floodgateAvailable() {
        return floodgateAvailable;
    }

    public void updateFallbackPrefix(String prefix) {
        this.fallbackPrefix = prefix == null ? "" : prefix;
    }

    public boolean isBedrock(Player player) {
        if (player == null) {
            return false;
        }
        if (floodgateAvailable && fgIsFloodgatePlayer != null) {
            try {
                Object result = fgIsFloodgatePlayer.invoke(floodgateApi, player.getUniqueId());
                if (result instanceof Boolean bedrock && bedrock) {
                    return true;
                }
            } catch (ReflectiveOperationException ignored) {
            }
        }
        if (geyserAvailable && geyserIsBedrockPlayer != null) {
            try {
                Object result = geyserIsBedrockPlayer.invoke(geyserApi, player.getUniqueId());
                if (result instanceof Boolean bedrock && bedrock) {
                    return true;
                }
            } catch (ReflectiveOperationException ignored) {
            }
        }
        return hasFallbackPrefix(player.getName());
    }

    public String displayName(Player player) {
        if (!isBedrock(player)) {
            return player.getName();
        }
        if (floodgateAvailable && fgGetPlayer != null && fgGetUsername != null) {
            try {
                Object floodgatePlayer = fgGetPlayer.invoke(floodgateApi, player.getUniqueId());
                if (floodgatePlayer != null) {
                    Object name = fgGetUsername.invoke(floodgatePlayer);
                    if (name instanceof String value && !value.isBlank()) {
                        return stripFallbackPrefix(value);
                    }
                }
            } catch (ReflectiveOperationException ignored) {
            }
        }
        return stripFallbackPrefix(player.getName());
    }

    private boolean hasFallbackPrefix(String name) {
        return !fallbackPrefix.isEmpty() && name.startsWith(fallbackPrefix);
    }

    private String stripFallbackPrefix(String name) {
        if (hasFallbackPrefix(name)) {
            String stripped = name.substring(fallbackPrefix.length());
            if (!stripped.isBlank()) {
                return stripped;
            }
        }
        return name;
    }
}
