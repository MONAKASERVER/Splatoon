package jp.splatoon;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.UUID;

/**
 * Optional GeyserMC / Floodgate integration (supports both standalone Paper plugins
 * AND BungeeCord / Waterfall / Velocity proxy-side GeyserMC + Floodgate setups).
 *
 * <p>Resolves both FloodgateApi and GeyserApi reflectively, and in proxy mode
 * automatically identifies Bedrock players via forwarded Floodgate XUID UUIDs
 * ({@code 00000000-0000-0000-xxxx-xxxxxxxxxxxx}) and fallback username prefix.</p>
 */
public final class BedrockSupport {

    private final SplatoonPlugin plugin;
    private String fallbackPrefix;
    private String proxyModeSetting;
    private boolean proxyMode;

    private Object floodgateApi;
    private Method fgIsFloodgatePlayer;
    private Method fgGetPlayer;
    private Method fgGetUsername;
    private boolean floodgateAvailable;

    private Object geyserApi;
    private Method geyserIsBedrockPlayer;
    private boolean geyserAvailable;

    public BedrockSupport(SplatoonPlugin plugin, String fallbackPrefix) {
        this(plugin, fallbackPrefix, "auto");
    }

    public BedrockSupport(SplatoonPlugin plugin, String fallbackPrefix, String proxyModeSetting) {
        this.plugin = plugin;
        this.fallbackPrefix = fallbackPrefix == null ? "" : fallbackPrefix;
        this.proxyModeSetting = proxyModeSetting == null ? "auto" : proxyModeSetting;
        this.proxyMode = detectProxyMode(this.proxyModeSetting);
        refresh(true);
    }

    /** Detects whether this Paper server runs behind BungeeCord / Waterfall / Velocity. */
    public static boolean detectProxyMode(String setting) {
        String s = setting == null ? "auto" : setting.trim().toLowerCase(Locale.ROOT);
        if ("true".equals(s) || "on".equals(s) || "bungee".equals(s) || "velocity".equals(s) || "proxy".equals(s)) {
            return true;
        }
        if ("false".equals(s) || "off".equals(s) || "local".equals(s)) {
            return false;
        }
        // Auto-detect from Spigot / Paper proxy settings
        try {
            File spigotYml = new File("spigot.yml");
            if (spigotYml.exists()) {
                YamlConfiguration cfg = YamlConfiguration.loadConfiguration(spigotYml);
                if (cfg.getBoolean("settings.bungeecord", false)) {
                    return true;
                }
            }
        } catch (Exception ignored) {
        }
        try {
            File paperGlobal = new File("config/paper-global.yml");
            if (paperGlobal.exists()) {
                YamlConfiguration cfg = YamlConfiguration.loadConfiguration(paperGlobal);
                if (cfg.getBoolean("proxies.velocity.enabled", false)
                        || cfg.getBoolean("proxies.bungee-cord.online-mode", false)) {
                    return true;
                }
            }
        } catch (Exception ignored) {
        }
        try {
            if (Bukkit.getServer().spigot().getSpigotConfig().getBoolean("settings.bungeecord", false)) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** Attempts to bind FloodgateApi and GeyserApi (safe to call again after delayed boot). */
    public void refresh(boolean log) {
        this.proxyMode = detectProxyMode(this.proxyModeSetting);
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
            if (proxyMode) {
                plugin.getLogger().info("BungeeCord / Velocity プロキシ構成を検出しました（プロキシ側の GeyserMC / Floodgate 連携: OK）");
            } else {
                plugin.getLogger().info("Floodgate / GeyserMC は起動待ち、または未導入です（遅延再チェックします）");
            }
        }
    }

    public boolean available() {
        return floodgateAvailable || geyserAvailable || proxyMode;
    }

    public boolean proxyMode() {
        return proxyMode;
    }

    public boolean geyserAvailable() {
        return geyserAvailable || proxyMode;
    }

    public boolean floodgateAvailable() {
        return floodgateAvailable || proxyMode;
    }

    public boolean localGeyserApi() {
        return geyserAvailable;
    }

    public boolean localFloodgateApi() {
        return floodgateAvailable;
    }

    public void updateSettings(String prefix, String proxyModeSetting) {
        this.fallbackPrefix = prefix == null ? "" : prefix;
        this.proxyModeSetting = proxyModeSetting == null ? "auto" : proxyModeSetting;
        this.proxyMode = detectProxyMode(this.proxyModeSetting);
    }

    public void updateFallbackPrefix(String prefix) {
        this.fallbackPrefix = prefix == null ? "" : prefix;
    }

    /** Floodgate assigns Bedrock players UUIDs with MSB == 0 (00000000-0000-0000-0009-xxxxxxxxxxxx). */
    public static boolean isFloodgateUuid(UUID uuid) {
        return uuid != null && uuid.getMostSignificantBits() == 0L && uuid.getLeastSignificantBits() != 0L;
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
        if (isFloodgateUuid(player.getUniqueId())) {
            return true;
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
