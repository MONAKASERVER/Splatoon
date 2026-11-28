package jp.splatoon;

import com.sun.net.httpserver.HttpServer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;

/**
 * Manages the bundled Splatoon 3D weapon packs for both Java Edition and Bedrock (GeyserMC):
 * <ul>
 *   <li>Extracts Java pack, Bedrock 3D pack, and Geyser v2 custom_mappings JSON to plugins/Splatoon/packs/</li>
 *   <li>Auto-installs Geyser v2 custom_mappings and Bedrock 3D pack into Geyser-Spigot's folders</li>
 *   <li>Optionally hosts the Java resource pack via an embedded HTTP server and sends it to Java players</li>
 * </ul>
 */
public final class ResourcePackManager {

    private static final String RES_JAVA_PACK = "packs/splatoon-java-pack.zip";
    private static final String RES_JAVA_INK_PACK = "packs/splatoon-java-ink-pack.zip";
    private static final String RES_BEDROCK_PACK = "packs/splatoon-bedrock-pack.zip";
    private static final String RES_GEYSER_MAPPINGS = "packs/splatoon_weapons_geyser_v2.json";

    private static final String JAVA_PACK_NAME = "Splatoon-Java-Pack.zip";
    private static final String JAVA_INK_PACK_NAME = "Splatoon-Java-Ink-Pack.zip";
    private static final String BEDROCK_PACK_NAME = "Splatoon-Bedrock-Pack.zip";
    private static final String GEYSER_MAPPINGS_NAME = "splatoon_weapons.json";
    private static final UUID PACK_UUID = UUID.fromString("8a4e2c10-6f3b-4d9a-b1e7-3c5d9a1f2612");
    private static final UUID INK_PACK_UUID = UUID.fromString("9b5f3d21-7a4c-4e8b-a2f6-4d6e8b2c3723");

    private final SplatoonPlugin plugin;
    private Settings settings;
    private File packsDir;
    private File javaPackFile;
    private File javaInkPackFile;
    private File bedrockPackFile;
    private File geyserMappingsFile;

    private byte[] javaPackBytes;
    private byte[] javaPackSha1;
    private String javaPackSha1Hex = "";
    private byte[] javaInkPackBytes;
    private byte[] javaInkPackSha1;
    private String javaInkPackSha1Hex = "";
    private volatile byte[] remoteJavaSha1;
    private volatile String remoteJavaSha1Hex = "";
    private volatile byte[] remoteInkSha1;
    private volatile String remoteInkSha1Hex = "";
    private volatile String remoteStatus = "ローカル同梱パック";
    private boolean geyserSynced;
    private String geyserStatus = "未検出";
    private HttpServer httpServer;
    private int boundPort = -1;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public ResourcePackManager(SplatoonPlugin plugin, Settings settings) {
        this.plugin = plugin;
        this.settings = settings;
        this.packsDir = new File(plugin.getDataFolder(), "packs");
        initialize();
    }

    public void updateSettings(Settings settings) {
        this.settings = settings;
        stopHttpServer();
        initialize();
    }

    private void initialize() {
        if (!packsDir.exists() && !packsDir.mkdirs()) {
            plugin.getLogger().warning("packs フォルダを作成できませんでした。");
        }
        javaPackFile = new File(packsDir, JAVA_PACK_NAME);
        javaInkPackFile = new File(packsDir, JAVA_INK_PACK_NAME);
        bedrockPackFile = new File(packsDir, BEDROCK_PACK_NAME);
        geyserMappingsFile = new File(packsDir, GEYSER_MAPPINGS_NAME);

        extractIfNeeded(RES_JAVA_PACK, javaPackFile);
        extractIfNeeded(RES_JAVA_INK_PACK, javaInkPackFile);
        extractIfNeeded(RES_BEDROCK_PACK, bedrockPackFile);
        extractIfNeeded(RES_GEYSER_MAPPINGS, geyserMappingsFile);

        loadJavaPackDigest();

        if (settings.resourcePackGeyserAutoInstall) {
            syncToGeyser();
        } else {
            geyserStatus = "自動配備OFF";
        }

        remoteJavaSha1 = null;
        remoteJavaSha1Hex = "";
        remoteInkSha1 = null;
        remoteInkSha1Hex = "";
        String extJavaUrl = normalizeExternalUrl(settings.resourcePackUrl);
        String extInkUrl = resolvedExternalInkUrl();
        if (!extInkUrl.isBlank()) {
            byte[] manualInk = parseSha1Hex(settings.resourcePackInkSha1);
            if (manualInk != null) {
                remoteInkSha1 = manualInk;
                remoteInkSha1Hex = HexFormat.of().formatHex(manualInk);
            }
        }
        if (!extJavaUrl.isBlank()) {
            // Keep local HTTP server available as automatic fallback for ink pack if remote ink URL is missing/404.
            if (settings.resourcePackEnabled && settings.resourcePackHttpEnabled) {
                startHttpServer();
            }
            byte[] manualSha1 = parseSha1Hex(settings.resourcePackSha1);
            if (manualSha1 != null) {
                remoteJavaSha1 = manualSha1;
                remoteJavaSha1Hex = HexFormat.of().formatHex(manualSha1);
                remoteStatus = "外部URL (手動SHA-1設定済み)";
                if (!extInkUrl.isBlank() && remoteInkSha1 == null && settings.resourcePackAutoFetchSha1) {
                    fetchRemoteAssetsAsync(null);
                }
            } else if (settings.resourcePackAutoFetchSha1) {
                remoteStatus = "外部URL (SHA-1取得中...)";
                fetchRemoteAssetsAsync(null);
            } else {
                remoteStatus = "外部URL (SHA-1未指定)";
            }
        } else {
            remoteStatus = "ローカル同梱パック";
            if (settings.resourcePackEnabled && settings.resourcePackHttpEnabled) {
                startHttpServer();
            }
            if (!settings.resourcePackBedrockUrl.isBlank() || !settings.resourcePackGeyserMappingsUrl.isBlank()
                    || !extInkUrl.isBlank()) {
                fetchRemoteAssetsAsync(null);
            }
        }
    }

    /** Resolves external URL for match-only ink pack (explicit ink-url, or sibling of resource-pack.url). */
    public String resolvedExternalInkUrl() {
        if (!settings.resourcePackInkUrl.isBlank()) {
            return normalizeExternalUrl(settings.resourcePackInkUrl);
        }
        String base = normalizeExternalUrl(settings.resourcePackUrl);
        if (base.isBlank()) {
            return "";
        }
        int slash = base.lastIndexOf('/');
        if (slash > 8) {
            return base.substring(0, slash + 1) + JAVA_INK_PACK_NAME;
        }
        return "";
    }

    /**
     * Normalizes GitHub browser URLs (e.g. {@code https://github.com/u/r/blob/main/file.zip})
     * into direct-download {@code https://raw.githubusercontent.com/u/r/main/file.zip} URLs.
     * Release download URLs ({@code /releases/download/...}) are kept as-is.
     */
    public static String normalizeExternalUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String url = raw.trim();
        String lower = url.toLowerCase(Locale.ROOT);
        if (lower.startsWith("https://github.com/") || lower.startsWith("http://github.com/")) {
            int schemeEnd = url.indexOf("://") + 3;
            String rest = url.substring(schemeEnd + "github.com/".length());
            int q = rest.indexOf('?');
            String pathOnly = q >= 0 ? rest.substring(0, q) : rest;
            String[] parts = pathOnly.split("/");
            // github.com/<owner>/<repo>/blob/<branch>/<path...>
            if (parts.length >= 5 && "blob".equals(parts[2])) {
                StringBuilder sb = new StringBuilder("https://raw.githubusercontent.com/");
                sb.append(parts[0]).append('/').append(parts[1]).append('/').append(parts[3]);
                for (int i = 4; i < parts.length; i++) {
                    sb.append('/').append(parts[i]);
                }
                return sb.toString();
            }
        }
        return url;
    }

    private static byte[] parseSha1Hex(String raw) {
        if (raw == null) {
            return null;
        }
        String clean = raw.trim().toLowerCase(Locale.ROOT);
        if (clean.length() != 40 || !clean.matches("[0-9a-f]{40}")) {
            return null;
        }
        return HexFormat.of().parseHex(clean);
    }

    /** Asynchronously fetches SHA-1 for external Java URL and downloads optional external Bedrock/Geyser assets. */
    public CompletableFuture<String> fetchRemoteAssetsAsync(java.util.function.Consumer<String> onComplete) {
        String javaUrl = normalizeExternalUrl(settings.resourcePackUrl);
        String inkUrl = resolvedExternalInkUrl();
        String bedrockUrl = normalizeExternalUrl(settings.resourcePackBedrockUrl);
        String mappingsUrl = normalizeExternalUrl(settings.resourcePackGeyserMappingsUrl);

        return CompletableFuture.supplyAsync(() -> {
            StringBuilder summary = new StringBuilder();
            if (!javaUrl.isBlank()) {
                try {
                    byte[] bytes = downloadBytes(javaUrl);
                    byte[] digest = sha1(bytes);
                    String hex = HexFormat.of().formatHex(digest);
                    remoteJavaSha1 = digest;
                    remoteJavaSha1Hex = hex;
                    remoteStatus = "外部URL (取得済み: " + (bytes.length / 1024) + " KB)";
                    plugin.getLogger().info("外部 Java パック SHA-1 を取得しました (" + bytes.length + " bytes): " + hex);
                    summary.append("Javaパック SHA-1取得完了 (").append(hex, 0, 12).append("...)");
                } catch (Exception ex) {
                    remoteStatus = "外部URL (SHA-1取得失敗: " + ex.getMessage() + ")";
                    plugin.getLogger().warning("外部 Java パックの取得に失敗しました (" + javaUrl + "): " + ex.getMessage());
                    summary.append("Javaパック取得失敗: ").append(ex.getMessage());
                }
            }
            if (!inkUrl.isBlank()) {
                try {
                    byte[] bytes = downloadBytes(inkUrl);
                    byte[] digest = sha1(bytes);
                    String hex = HexFormat.of().formatHex(digest);
                    remoteInkSha1 = digest;
                    remoteInkSha1Hex = hex;
                    plugin.getLogger().info("外部試合用インクパック SHA-1 を取得しました (" + bytes.length + " bytes): " + hex);
                    if (!summary.isEmpty()) summary.append(" / ");
                    summary.append("試合用インクパック取得完了");
                } catch (Exception ex) {
                    plugin.getLogger().warning("外部試合用インクパックの取得に失敗しました (" + inkUrl + "): " + ex.getMessage());
                }
            }
            boolean geyserUpdated = false;
            if (!bedrockUrl.isBlank()) {
                try {
                    byte[] bytes = downloadBytes(bedrockUrl);
                    Files.write(bedrockPackFile.toPath(), bytes);
                    geyserUpdated = true;
                    plugin.getLogger().info("外部 Bedrock パックを取得しました (" + bytes.length + " bytes)");
                    if (!summary.isEmpty()) summary.append(" / ");
                    summary.append("Bedrockパック更新完了");
                } catch (Exception ex) {
                    plugin.getLogger().warning("外部 Bedrock パックの取得に失敗しました (" + bedrockUrl + "): " + ex.getMessage());
                    if (!summary.isEmpty()) summary.append(" / ");
                    summary.append("Bedrockパック取得失敗: ").append(ex.getMessage());
                }
            }
            if (!mappingsUrl.isBlank()) {
                try {
                    byte[] bytes = downloadBytes(mappingsUrl);
                    Files.write(geyserMappingsFile.toPath(), bytes);
                    geyserUpdated = true;
                    plugin.getLogger().info("外部 Geyser マッピングを取得しました (" + bytes.length + " bytes)");
                    if (!summary.isEmpty()) summary.append(" / ");
                    summary.append("Geyserマッピング更新完了");
                } catch (Exception ex) {
                    plugin.getLogger().warning("外部 Geyser マッピングの取得に失敗しました (" + mappingsUrl + "): " + ex.getMessage());
                    if (!summary.isEmpty()) summary.append(" / ");
                    summary.append("Geyserマッピング取得失敗: ").append(ex.getMessage());
                }
            }
            if (geyserUpdated && settings.resourcePackGeyserAutoInstall) {
                syncToGeyser();
            }
            String result = summary.isEmpty() ? "外部 URL が設定されていません。" : summary.toString();
            if (onComplete != null) {
                org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> onComplete.accept(result));
            }
            return result;
        });
    }

    private byte[] downloadBytes(String url) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(30))
                .header("User-Agent", "SplatoonPlugin/1.0")
                .GET()
                .build();
        HttpResponse<byte[]> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofByteArray());
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IOException("HTTP " + resp.statusCode());
        }
        return resp.body();
    }

    private void extractIfNeeded(String resourcePath, File target) {
        try (InputStream in = plugin.getResource(resourcePath)) {
            if (in == null) {
                plugin.getLogger().warning("同梱リソースが見つかりません: " + resourcePath);
                return;
            }
            byte[] bundled = in.readAllBytes();
            if (target.exists() && target.length() == bundled.length) {
                byte[] existing = Files.readAllBytes(target.toPath());
                if (MessageDigest.isEqual(sha1(existing), sha1(bundled))) {
                    return;
                }
            }
            Files.write(target.toPath(), bundled);
        } catch (IOException ex) {
            plugin.getLogger().warning("リソースパックの展開に失敗しました (" + target.getName() + "): "
                    + ex.getMessage());
        }
    }

    private void loadJavaPackDigest() {
        if (javaPackFile.exists()) {
            try {
                javaPackBytes = Files.readAllBytes(javaPackFile.toPath());
                javaPackSha1 = sha1(javaPackBytes);
                javaPackSha1Hex = HexFormat.of().formatHex(javaPackSha1);
            } catch (IOException ex) {
                plugin.getLogger().warning("Java リソースパックの読み込みに失敗しました: " + ex.getMessage());
            }
        } else {
            javaPackBytes = null;
            javaPackSha1 = null;
            javaPackSha1Hex = "";
        }
        if (javaInkPackFile != null && javaInkPackFile.exists()) {
            try {
                javaInkPackBytes = Files.readAllBytes(javaInkPackFile.toPath());
                javaInkPackSha1 = sha1(javaInkPackBytes);
                javaInkPackSha1Hex = HexFormat.of().formatHex(javaInkPackSha1);
            } catch (IOException ex) {
                plugin.getLogger().warning("試合用インクパックの読み込みに失敗しました: " + ex.getMessage());
            }
        } else {
            javaInkPackBytes = null;
            javaInkPackSha1 = null;
            javaInkPackSha1Hex = "";
        }
    }

    /** Copies Geyser v2 custom_mappings JSON and Bedrock 3D pack into Geyser's plugin directory. */
    public boolean syncToGeyser() {
        File geyserDir = resolveGeyserFolder();
        if (geyserDir == null) {
            if (BedrockSupport.detectProxyMode(settings.geyserProxyMode)) {
                geyserSynced = true;
                geyserStatus = "プロキシ側 (BungeeCord/Velocity) Geyser 運用中 [OK]（packs/ に出力済み）";
                return true;
            }
            geyserSynced = false;
            geyserStatus = "Geyser フォルダ未検出（plugins/Splatoon/packs/ に出力済み）";
            return false;
        }
        File mappingsDir = new File(geyserDir, "custom_mappings");
        File geyserPacksDir = new File(geyserDir, "packs");
        if (!mappingsDir.exists() && !mappingsDir.mkdirs()) {
            geyserSynced = false;
            geyserStatus = "custom_mappings フォルダ作成失敗";
            return false;
        }
        if (!geyserPacksDir.exists() && !geyserPacksDir.mkdirs()) {
            geyserSynced = false;
            geyserStatus = "Geyser packs フォルダ作成失敗";
            return false;
        }
        try {
            boolean updatedMappings = copyIfChanged(geyserMappingsFile, new File(mappingsDir, GEYSER_MAPPINGS_NAME));
            boolean updatedPack = copyIfChanged(bedrockPackFile, new File(geyserPacksDir, BEDROCK_PACK_NAME));
            geyserSynced = true;
            geyserStatus = "同期済み (" + geyserDir.getPath() + ")";
            plugin.getLogger().info("GeyserMC 連携パックを同期しました: "
                    + new File(mappingsDir, GEYSER_MAPPINGS_NAME).getPath()
                    + " & " + new File(geyserPacksDir, BEDROCK_PACK_NAME).getPath()
                    + ((updatedMappings || updatedPack) ? " [更新あり]" : " [最新]"));
            checkGeyserConfig(geyserDir);
            return true;
        } catch (IOException ex) {
            geyserSynced = false;
            geyserStatus = "同期エラー: " + ex.getMessage();
            plugin.getLogger().warning("GeyserMC パック同期に失敗しました: " + ex.getMessage());
            return false;
        }
    }

    private void checkGeyserConfig(File geyserDir) {
        File cfg = new File(geyserDir, "config.yml");
        if (!cfg.exists()) {
            return;
        }
        try {
            String text = Files.readString(cfg.toPath(), StandardCharsets.UTF_8);
            if (text.contains("enable-custom-content: false")) {
                plugin.getLogger().warning("Geyser の config.yml で enable-custom-content が false になっています。"
                        + "Bedrock で 3D 武器モデルを表示するには true に変更してください。");
            }
        } catch (IOException ignored) {
        }
    }

    private File resolveGeyserFolder() {
        String configured = settings.resourcePackGeyserFolder;
        if (configured != null && !configured.isBlank()) {
            File dir = new File(configured);
            if (dir.exists() && dir.isDirectory()) {
                return dir;
            }
        }
        File pluginsDir = plugin.getDataFolder().getParentFile();
        if (pluginsDir == null) {
            return null;
        }
        for (String name : new String[]{"Geyser-Spigot", "Geyser-Paper", "Geyser-BungeeCord", "Geyser-Velocity", "Geyser"}) {
            File candidate = new File(pluginsDir, name);
            if (candidate.exists() && candidate.isDirectory()) {
                return candidate;
            }
        }
        // If Geyser jar exists in plugins/ even before its first boot, pre-create Geyser-Spigot/
        File[] files = pluginsDir.listFiles();
        if (files != null) {
            for (File f : files) {
                String lower = f.getName().toLowerCase();
                if (lower.endsWith(".jar") && lower.contains("geyser")) {
                    File target = new File(pluginsDir, "Geyser-Spigot");
                    if (target.mkdirs() || target.isDirectory()) {
                        return target;
                    }
                }
            }
        }
        return null;
    }

    private static boolean copyIfChanged(File src, File dst) throws IOException {
        if (!src.exists()) {
            return false;
        }
        byte[] srcBytes = Files.readAllBytes(src.toPath());
        if (dst.exists() && dst.length() == srcBytes.length) {
            byte[] dstBytes = Files.readAllBytes(dst.toPath());
            if (MessageDigest.isEqual(sha1(srcBytes), sha1(dstBytes))) {
                return false;
            }
        }
        Files.write(dst.toPath(), srcBytes);
        return true;
    }

    private void startHttpServer() {
        if (javaPackBytes == null) {
            return;
        }
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(settings.resourcePackHttpPort), 0);
            registerZipEndpoint(server, "/" + JAVA_PACK_NAME, () -> javaPackBytes);
            registerZipEndpoint(server, "/" + JAVA_INK_PACK_NAME, () -> javaInkPackBytes);
            server.setExecutor(Executors.newFixedThreadPool(2));
            server.start();
            httpServer = server;
            boundPort = server.getAddress().getPort();
            plugin.getLogger().info("Java リソースパック配信 HTTP サーバーを起動しました (ポート " + boundPort + ")");
        } catch (IOException ex) {
            httpServer = null;
            boundPort = -1;
            plugin.getLogger().warning("Java リソースパック用 HTTP サーバーを起動できませんでした (ポート "
                    + settings.resourcePackHttpPort + "): " + ex.getMessage());
        }
    }

    private void registerZipEndpoint(HttpServer server, String path, java.util.function.Supplier<byte[]> payloadSupplier) {
        server.createContext(path, exchange -> {
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())
                    && !"HEAD".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(405, -1);
                exchange.close();
                return;
            }
            byte[] payload = payloadSupplier.get();
            if (payload == null) {
                exchange.sendResponseHeaders(404, -1);
                exchange.close();
                return;
            }
            exchange.getResponseHeaders().add("Content-Type", "application/zip");
            if ("HEAD".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(200, -1);
            } else {
                exchange.sendResponseHeaders(200, payload.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(payload);
                }
            }
            exchange.close();
        });
    }

    public void shutdown() {
        stopHttpServer();
    }

    private void stopHttpServer() {
        if (httpServer != null) {
            httpServer.stop(0);
            httpServer = null;
            boundPort = -1;
        }
    }

    /** Sends the Java 3D weapon resource pack to a Java player; skips Bedrock (Geyser) players. */
    public boolean sendToPlayer(Player player) {
        if (!settings.resourcePackEnabled || player == null || !player.isOnline()) {
            return false;
        }
        if (plugin.bedrock().isBedrock(player)) {
            // Bedrock players receive Splatoon-Bedrock-Pack.zip directly from GeyserMC.
            return false;
        }
        String url = effectiveUrl(player);
        if (url == null || url.isBlank()) {
            return false;
        }
        Component prompt = Component.text(settings.resourcePackPrompt, NamedTextColor.AQUA);
        boolean external = !settings.resourcePackUrl.isBlank();
        byte[] hash = external ? remoteJavaSha1 : javaPackSha1;
        if (hash != null) {
            player.setResourcePack(PACK_UUID, url, hash, prompt, settings.resourcePackRequired);
        } else {
            player.setResourcePack(PACK_UUID, url, (byte[]) null, prompt, settings.resourcePackRequired);
        }
        // Preload the tiny Ink Pack once at join (unless per-match swapping is explicitly enabled)
        // so moving to/from a stage NEVER triggers a Resource Pack reload screen!
        if (!settings.resourcePackMatchOnlyInk) {
            sendInkPackNow(player);
        }
        return true;
    }

    private boolean sendInkPackNow(Player player) {
        boolean useExternal = shouldUseExternalInkUrl();
        String url = effectiveInkUrl(player);
        if (url == null || url.isBlank()) {
            return false;
        }
        byte[] hash = useExternal ? remoteInkSha1 : javaInkPackSha1;
        player.addResourcePack(INK_PACK_UUID, url, hash, "試合用インクパック（ハーフ・階段のインク表示）を適用します", false);
        return true;
    }

    public String effectiveUrl(Player player) {
        if (!settings.resourcePackUrl.isBlank()) {
            return normalizeExternalUrl(settings.resourcePackUrl);
        }
        if (httpServer == null || boundPort <= 0) {
            return "";
        }
        String host = settings.resourcePackPublicHost;
        if (host == null || host.isBlank()) {
            if (player != null && player.getVirtualHost() != null && player.getVirtualHost().getHostString() != null) {
                host = player.getVirtualHost().getHostString();
            } else {
                host = "127.0.0.1";
            }
        }
        return "http://" + host + ":" + boundPort + "/" + JAVA_PACK_NAME;
    }

    /**
     * Stacks the tiny Match-Only Ink Pack onto a Java player when a match starts,
     * so normal hub/city buildings NEVER turn into ink outside of matches.
     */
    public boolean applyMatchInkPack(Player player) {
        if (!settings.resourcePackEnabled || !settings.resourcePackMatchOnlyInk
                || player == null || !player.isOnline()) {
            return false;
        }
        if (plugin.bedrock().isBedrock(player)) {
            return false;
        }
        return sendInkPackNow(player);
    }

    /** Logs and notifies admins/players clearly if a resource pack fails to download or is declined. */
    public void onPackStatus(org.bukkit.event.player.PlayerResourcePackStatusEvent event) {
        UUID id = event.getID();
        boolean isBase = PACK_UUID.equals(id);
        boolean isInk = INK_PACK_UUID.equals(id);
        if (!isBase && !isInk) {
            return;
        }
        Player player = event.getPlayer();
        String label = isInk ? "試合用インクパック(ハーフ・階段)" : "基本3Dパック";
        switch (event.getStatus()) {
            case FAILED_DOWNLOAD, INVALID_URL, FAILED_RELOAD -> {
                String url = isInk ? effectiveInkUrl(player) : effectiveUrl(player);
                plugin.getLogger().warning(player.getName() + " の " + label + " 適用失敗 ("
                        + event.getStatus() + "): " + url);
                if (isInk && player.hasPermission("splatoon.admin")) {
                    player.sendMessage(Text.error(label + " の取得に失敗しました (" + event.getStatus()
                            + ")。/splatoon pack inkurl <公開URL> またはポート " + settings.resourcePackHttpPort + " を確認してください。"));
                }
            }
            case DECLINED -> {
                if (isInk) {
                    player.sendMessage(Text.info("試合用インクパックが拒否されました。サーバーリストで「サーバーリソースパック: 有効」にするとハーフ・階段がインク色になります。"));
                }
            }
            default -> {
            }
        }
    }

    /** Removes the Match-Only Ink Pack only when per-match pack swapping is explicitly enabled. */
    public void removeMatchInkPack(Player player) {
        if (!settings.resourcePackMatchOnlyInk || player == null || !player.isOnline()
                || plugin.bedrock().isBedrock(player)) {
            return;
        }
        player.removeResourcePack(INK_PACK_UUID);
    }

    /**
     * Uses the external ink URL only when explicitly configured (or verified reachable via SHA-1).
     * If a guessed sibling URL returned 404 (e.g. private repo / 3rd-party host) and the built-in
     * HTTP server is running, automatically falls back to local HTTP so slabs & stairs still render as ink.
     */
    private boolean shouldUseExternalInkUrl() {
        String ext = resolvedExternalInkUrl();
        if (ext.isBlank()) {
            return false;
        }
        if (remoteInkSha1 != null) {
            return true;
        }
        // Explicit ink-url without auto-fetch: honor it unless HTTP fallback is preferred
        if (!settings.resourcePackInkUrl.isBlank() && !settings.resourcePackAutoFetchSha1) {
            return true;
        }
        // Remote fetch failed or pending: fall back to local HTTP if available!
        return httpServer == null || boundPort <= 0 || javaInkPackBytes == null;
    }

    public String effectiveInkUrl(Player player) {
        if (shouldUseExternalInkUrl()) {
            return resolvedExternalInkUrl();
        }
        if (httpServer == null || boundPort <= 0 || javaInkPackBytes == null) {
            return "";
        }
        String host = settings.resourcePackPublicHost;
        if (host == null || host.isBlank()) {
            if (player != null && player.getVirtualHost() != null && player.getVirtualHost().getHostString() != null) {
                host = player.getVirtualHost().getHostString();
            } else {
                host = "127.0.0.1";
            }
        }
        return "http://" + host + ":" + boundPort + "/" + JAVA_INK_PACK_NAME;
    }

    public String activeInkSha1Hex() {
        if (shouldUseExternalInkUrl()) {
            return remoteInkSha1Hex.isBlank() ? "(未取得)" : remoteInkSha1Hex;
        }
        return javaInkPackSha1Hex;
    }

    public boolean isExternalJavaUrl() {
        return !settings.resourcePackUrl.isBlank();
    }

    public String remoteStatus() {
        return remoteStatus;
    }

    public String activeJavaSha1Hex() {
        if (isExternalJavaUrl()) {
            return remoteJavaSha1Hex.isBlank() ? "(未取得)" : remoteJavaSha1Hex;
        }
        return javaPackSha1Hex;
    }

    public boolean geyserSynced() {
        return geyserSynced;
    }

    public String geyserStatus() {
        return geyserStatus;
    }

    public String javaPackSha1Hex() {
        return javaPackSha1Hex;
    }

    public int boundPort() {
        return boundPort;
    }

    public File packsDir() {
        return packsDir;
    }

    private static byte[] sha1(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-1").digest(bytes);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
