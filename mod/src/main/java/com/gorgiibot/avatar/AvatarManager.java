package com.gorgiibot.avatar;

import com.gorgiibot.GorgiiBotClient;
import com.gorgiibot.GiveawayState;
import com.gorgiibot.Participant;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Lädt Twitch-Profilbilder und hält sie als GPU-Texturen vor.
 *
 * <p><b>Zuverlässig ohne Rate-Limit:</b>
 * <ol>
 *   <li><b>Batch-Auflösung:</b> Statt pro Nutzer einen Request (decapi.me) zu
 *       schicken, werden bis zu {@value #BATCH_SIZE} Namen mit <i>einem</i>
 *       Aufruf von {@code api.ivr.fi/v2/twitch/user} aufgelöst. 500 Teilnehmer
 *       sind damit 5 Requests statt 500 – deutlich unter jedem Limit.</li>
 *   <li><b>Dauerhafter URL-Cache</b> ({@code config/gorgiibot-avatars.json}):
 *       bereits bekannte Namen kosten nach einem Neustart <b>null</b> Requests.</li>
 *   <li><b>Bild-Cache auf der Platte</b> ({@code config/gorgiibot-avatars/*.png}):
 *       schon geladene Bilder werden von der Festplatte gelesen, nicht erneut
 *       heruntergeladen. Das ist die stärkste Entlastung überhaupt.</li>
 *   <li><b>Ein einziger Worker-Thread</b> mit Warteschlange und festen Pausen –
 *       keine parallelen Anfragen, kein Verwerfen, keine Doppel-Anfragen.</li>
 *   <li><b>Fallback:</b> Falls die Batch-API nicht antwortet, wird pro Name
 *       decapi.me gefragt (wie in der Web-App).</li>
 * </ol>
 * Dokumentierte Fehlversuche werden nach {@value #FAIL_COOLDOWN_MS} ms erneut
 * versucht; Netzwerk + Dekodieren laufen im Hintergrund, nur die
 * Textur-Registrierung passiert im Render-Thread.
 */
public class AvatarManager {
    /** Geladener Avatar inkl. Texturgröße (für UVs). */
    public record AvatarImage(Identifier id, int size) {
    }

    /** Alle Avatare werden auf diese Kantenlänge normiert (Power-of-Two, GPU-freundlich). */
    private static final int TEX_SIZE = 128;
    private static final int MAX_CACHED = 800;
    /** Namen pro Batch-Aufruf (die API verkraftet deutlich mehr). */
    private static final int BATCH_SIZE = 100;
    /** Pause zwischen zwei Batch-Aufrufen (nur wenn es noch offene Namen gibt). */
    private static final long BATCH_DELAY_MS = 350L;
    /** Pause zwischen zwei Bild-Downloads (CDN, kein strenges Limit). */
    private static final long IMAGE_DELAY_MS = 90L;
    /** Nach einem Fehlversuch so lange warten, bevor erneut versucht wird. */
    private static final long FAIL_COOLDOWN_MS = 30_000L;
    private static final int MAX_URL_ENTRIES = 20_000;

    private static final String BATCH_URL = "https://api.ivr.fi/v2/twitch/user?login=";
    private static final String FALLBACK_URL = "https://decapi.me/twitch/avatar/";

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.ALWAYS)
            .build();

    private final Path cacheDir = FabricLoader.getInstance().getConfigDir().resolve("gorgiibot-avatars");
    private final Path urlCacheFile = FabricLoader.getInstance().getConfigDir()
            .resolve("gorgiibot-avatars.json");

    /** Warteschlange aller noch zu ladenden Logins (Reihenfolge = Priorität). */
    private final BlockingQueue<String> queue = new LinkedBlockingQueue<>();
    /** Logins, die bereits in der Schlange oder in Arbeit sind (Dedup). */
    private final Set<String> queued = new HashSet<>();
    /** Login -> Bild-URL (dauerhaft gespeichert). */
    private final Map<String, String> urlCache = new HashMap<>();
    private volatile boolean urlCacheDirty = false;

    /** LRU-Cache (access-order): Name -> Avatar. */
    private final Map<String, AvatarImage> cache = new LinkedHashMap<>(64, 0.75f, true);
    private final Map<String, Long> failedAt = new HashMap<>();

    public AvatarManager() {
        loadUrlCache();
        try {
            Files.createDirectories(cacheDir);
        } catch (Exception ignored) {
        }
        Thread worker = new Thread(this::workerLoop, "GorgiiBot-Avatar");
        worker.setDaemon(true);
        worker.start();
    }

    /**
     * Gibt den Avatar zurück oder null, falls er noch lädt / fehlschlägt.
     * Beim ersten Aufruf pro Name wird der Download in die Warteschlange
     * gelegt (nie verworfen, auch bei vielen Teilnehmern).
     */
    public synchronized AvatarImage getAvatar(String lower) {
        if (!avatarsEnabled()) {
            return null;
        }
        AvatarImage cached = cache.get(lower);
        if (cached != null) {
            return cached;
        }
        enqueueLocked(lower);
        return null;
    }

    /**
     * Lädt proaktiv alle Avatare einer Liste (z. B. alle Teilnehmer oder alle
     * Karten der aktuellen Roulette-Leiste). Bereits geladene, wartende oder
     * kürzlich fehlgeschlagene Namen werden übersprungen.
     */
    public void prefetch(Collection<String> lowers) {
        if (lowers == null || lowers.isEmpty() || !avatarsEnabled()) {
            return;
        }
        synchronized (this) {
            for (String lower : lowers) {
                if (lower != null && !lower.isEmpty()) {
                    enqueueLocked(lower);
                }
            }
        }
    }

    /** Lädt proaktiv die Avatare aller Teilnehmer einer Liste. */
    public void prefetchParticipants(List<Participant> participants) {
        if (participants == null || participants.isEmpty()) {
            return;
        }
        List<String> lowers = new ArrayList<>(participants.size());
        for (Participant p : participants) {
            if (p != null) {
                lowers.add(p.lower);
            }
        }
        prefetch(lowers);
    }

    /** Wie viele Namen warten gerade? (für die Statuszeile) */
    public synchronized int pendingCount() {
        return queue.size();
    }

    private void enqueueLocked(String lower) {
        if (cache.containsKey(lower) || queued.contains(lower)) {
            return;
        }
        Long failed = failedAt.get(lower);
        if (failed != null && System.currentTimeMillis() - failed < FAIL_COOLDOWN_MS) {
            return;
        }
        queued.add(lower);
        queue.offer(lower);
    }

    private static boolean avatarsEnabled() {
        GiveawayState state = GorgiiBotClient.state;
        return state != null && state.config.avatars;
    }

    // ---------------- Worker ----------------

    private void workerLoop() {
        List<String> batch = new ArrayList<>(BATCH_SIZE);
        long lastUrlSave = 0L;
        while (true) {
            try {
                batch.clear();
                String first = queue.poll(500, TimeUnit.MILLISECONDS);
                if (first == null) {
                    saveUrlCacheIfDirty();
                    continue;
                }
                batch.add(first);
                while (batch.size() < BATCH_SIZE) {
                    String next = queue.poll();
                    if (next == null) {
                        break;
                    }
                    batch.add(next);
                }

                if (!avatarsEnabled()) {
                    finish(batch);
                    continue;
                }

                resolveUrls(batch);
                if (urlCacheDirty && System.currentTimeMillis() - lastUrlSave > 2_000L) {
                    saveUrlCacheIfDirty();
                    lastUrlSave = System.currentTimeMillis();
                }
                for (String lower : batch) {
                    loadImage(lower);
                }
                finish(batch);
                saveUrlCacheIfDirty();
                Thread.sleep(BATCH_DELAY_MS);
            } catch (InterruptedException e) {
                return;
            } catch (Exception ignored) {
                finish(batch);
            }
        }
    }

    private synchronized void finish(List<String> batch) {
        for (String lower : batch) {
            queued.remove(lower);
        }
    }

    /** Holt für alle Namen im Batch die Bild-URLs – erst aus dem Cache, dann per Batch-Request. */
    private void resolveUrls(List<String> batch) {
        List<String> missing = new ArrayList<>();
        synchronized (this) {
            for (String lower : batch) {
                if (!urlCache.containsKey(lower)) {
                    missing.add(lower);
                }
            }
        }
        if (missing.isEmpty()) {
            return;
        }
        // Ein Request für bis zu 100 Namen.
        Map<String, String> found = new HashMap<>();
        try {
            StringBuilder url = new StringBuilder(BATCH_URL);
            for (int i = 0; i < missing.size(); i++) {
                if (i > 0) {
                    url.append("&login=");
                }
                url.append(URLEncoder.encode(missing.get(i), StandardCharsets.UTF_8));
            }
            String body = getString(url.toString());
            JsonElement root = JsonParser.parseString(body);
            if (root.isJsonArray()) {
                JsonArray array = root.getAsJsonArray();
                for (JsonElement element : array) {
                    if (!element.isJsonObject()) {
                        continue;
                    }
                    JsonObject user = element.getAsJsonObject();
                    if (!user.has("login")) {
                        continue;
                    }
                    String login = user.get("login").getAsString().toLowerCase(java.util.Locale.ROOT);
                    if (!user.has("logo") || user.get("logo").isJsonNull()) {
                        continue;
                    }
                    String logo = user.get("logo").getAsString();
                    if (logo.startsWith("http")) {
                        found.put(login, largerVariant(logo));
                    }
                }
            }
        } catch (Exception ignored) {
            // Batch-API nicht erreichbar -> unten Einzel-Fallback
        }
        synchronized (this) {
            if (!found.isEmpty()) {
                urlCache.putAll(found);
                urlCacheDirty = true;
            }
        }
        // Fallback: alles, was der Batch nicht geliefert hat, einzeln über decapi.me.
        for (String lower : missing) {
            synchronized (this) {
                if (urlCache.containsKey(lower)) {
                    continue;
                }
            }
            try {
                String url = getString(FALLBACK_URL + URLEncoder.encode(lower, StandardCharsets.UTF_8)).trim();
                if (url.startsWith("http") && url.length() < 500) {
                    synchronized (this) {
                        urlCache.put(lower, url);
                        urlCacheDirty = true;
                    }
                } else {
                    fail(lower);
                }
            } catch (Exception e) {
                fail(lower);
            }
            try {
                Thread.sleep(IMAGE_DELAY_MS);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    /** Twitch liefert oft 300×300 – größer ist für die Karten besser, wenn verfügbar. */
    private static String largerVariant(String url) {
        return url;
    }

    /** Liest das Bild aus dem Platten-Cache oder lädt es herunter und speichert es. */
    private void loadImage(String lower) {
        String url;
        synchronized (this) {
            url = urlCache.get(lower);
            if (cache.containsKey(lower)) {
                return;
            }
        }
        if (url == null) {
            return; // Auflösung ist fehlgeschlagen -> fail() wurde schon gesetzt
        }
        try {
            byte[] data = readCachedImage(lower);
            if (data == null) {
                data = getBytes(url);
                if (data.length == 0 || data.length > 4_000_000) {
                    fail(lower);
                    return;
                }
                writeCachedImage(lower, data);
                Thread.sleep(IMAGE_DELAY_MS);
            }
            NativeImage raw = NativeImage.read(data);
            NativeImage square;
            try {
                square = toSquare(raw, TEX_SIZE);
            } finally {
                raw.close();
            }
            MinecraftClient client = MinecraftClient.getInstance();
            if (client == null) {
                square.close();
                fail(lower);
                return;
            }
            client.execute(() -> register(lower, square));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            fail(lower);
        }
    }

    private void register(String lower, NativeImage image) {
        try {
            Identifier id = Identifier.of(GorgiiBotClient.MOD_ID, "avatar/" + lower);
            NativeImageBackedTexture texture = new NativeImageBackedTexture(() -> "gorgiibot-avatar", image);
            MinecraftClient client = MinecraftClient.getInstance();
            client.getTextureManager().registerTexture(id, texture);
            texture.upload();
            synchronized (this) {
                cache.put(lower, new AvatarImage(id, image.getWidth()));
                failedAt.remove(lower);
                evictLocked(client);
            }
        } catch (Exception e) {
            image.close();
            fail(lower);
        }
    }

    private synchronized void fail(String lower) {
        failedAt.put(lower, System.currentTimeMillis());
    }

    private void evictLocked(MinecraftClient client) {
        while (cache.size() > MAX_CACHED) {
            String oldest = cache.keySet().iterator().next();
            AvatarImage removed = cache.remove(oldest);
            try {
                client.getTextureManager().destroyTexture(removed.id());
            } catch (Exception ignored) {
            }
        }
    }

    // ---------------- Platten-Cache ----------------

    private Path imageFile(String lower) {
        String safe = lower.replaceAll("[^a-z0-9_]", "_");
        return cacheDir.resolve(safe + ".png");
    }

    private byte[] readCachedImage(String lower) {
        try {
            Path path = imageFile(lower);
            if (Files.exists(path)) {
                return Files.readAllBytes(path);
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private void writeCachedImage(String lower, byte[] data) {
        try {
            Files.createDirectories(cacheDir);
            Files.write(imageFile(lower), data);
        } catch (Exception ignored) {
        }
    }

    private void loadUrlCache() {
        try {
            if (!Files.exists(urlCacheFile)) {
                return;
            }
            JsonElement root = JsonParser.parseString(Files.readString(urlCacheFile));
            if (!root.isJsonObject()) {
                return;
            }
            synchronized (this) {
                for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject().entrySet()) {
                    if (entry.getValue().isJsonPrimitive()) {
                        urlCache.put(entry.getKey(), entry.getValue().getAsString());
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void saveUrlCacheIfDirty() {
        if (!urlCacheDirty) {
            return;
        }
        urlCacheDirty = false;
        try {
            JsonObject root = new JsonObject();
            synchronized (this) {
                // Bei sehr vielen Einträgen die ältesten weglassen.
                int skip = Math.max(0, urlCache.size() - MAX_URL_ENTRIES);
                int index = 0;
                for (Map.Entry<String, String> entry : urlCache.entrySet()) {
                    if (index++ < skip) {
                        continue;
                    }
                    root.addProperty(entry.getKey(), entry.getValue());
                }
            }
            Files.createDirectories(urlCacheFile.getParent());
            Files.writeString(urlCacheFile, root.toString());
        } catch (Exception ignored) {
        }
    }

    // ---------------- Netz + Bild ----------------

    private String getString(String url) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("User-Agent", "GorgiiBot/1.2 (Minecraft mod)")
                .GET().build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IllegalStateException("HTTP " + response.statusCode());
        }
        return response.body();
    }

    private byte[] getBytes(String url) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(12))
                .header("User-Agent", "GorgiiBot/1.2 (Minecraft mod)")
                .GET().build();
        HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() != 200) {
            throw new IllegalStateException("HTTP " + response.statusCode());
        }
        return response.body();
    }

    /** Schneidet mittig-quadratisch zu und skaliert auf die Zielgröße (ARGB). */
    private static NativeImage toSquare(NativeImage raw, int out) {
        int width = raw.getWidth();
        int height = raw.getHeight();
        int side = Math.min(width, height);
        int ox = (width - side) / 2;
        int oy = (height - side) / 2;
        NativeImage image = new NativeImage(NativeImage.Format.RGBA, out, out, false);
        for (int y = 0; y < out; y++) {
            int sy = oy + (y * side) / out;
            for (int x = 0; x < out; x++) {
                int sx = ox + (x * side) / out;
                image.setColorArgb(x, y, raw.getColorArgb(sx, sy));
            }
        }
        return image;
    }
}
