package dev.anya.unyieldingdex.client.portrait;

import com.mojang.blaze3d.platform.NativeImage;
import dev.anya.unyieldingdex.api.map.MapIconAdapter;
import dev.anya.unyieldingdex.api.map.MapVisibilityPolicy;
import dev.anya.unyieldingdex.cache.CacheKey;
import dev.anya.unyieldingdex.cache.PersistentSpriteCache;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The single portrait path for the Dex and optional maps. Construction and joining do not
 * render anything. Only visible callers request work. Disk hashing/PNG encoding run on one
 * bounded worker; at most one capture job starts per 100 ms on the render thread.
 * Each job draws the model once, with at most one smaller retry for oversized artwork.
 */
public final class PortraitService implements AutoCloseable {
    public static final int IMAGE_SIZE = 96;
    private static final int MAX_PENDING = 64;
    private static final long WORK_INTERVAL_NANOS = 100_000_000L;
    private static final long STALE_REQUEST_NANOS = 2_000_000_000L;
    private static final Logger LOGGER = LoggerFactory.getLogger("UnyieldingDex/Portraits");
    private static final String MODEL_RENDERER_VERSION = "cobblemon-profile-v4-alpha-frame";
    private static final String INSTALLED_SPRITE_VERSION = "cobblemon-profile-v3";

    public enum Status { LOADING, READY, MISSING }
    public record Metrics(long requests, long memoryHits, long diskHits, long rendered,
                          long installedSprites, long missing, int resident, int queued,
                          boolean paused, long generation, long totalCaptureNanos,
                          long lastReadyLatencyNanos, boolean persistentCacheAvailable, long maximumCaptureNanos) { }

    private static final class Handle {
        final PortraitRequest request;
        final long generation;
        final long firstRequest = System.nanoTime();
        long lastRequest = firstRequest;
        Status status = Status.LOADING;
        ResourceLocation texture;
        CacheKey key;
        long cacheGeneration;
        boolean diskHit;
        boolean retriedDecode;
        Handle(PortraitRequest request, long generation) { this.request = request; this.generation = generation; }
    }

    private final Minecraft minecraft = Minecraft.getInstance();
    private final Path directory;
    private final long maxDiskBytes;
    private final int maxMemoryEntries;
    private final LinkedHashMap<PortraitRequest, Handle> handles = new LinkedHashMap<>(128, .75f, true);
    private final ArrayDeque<Handle> preparations = new ArrayDeque<>();
    private final ArrayDeque<Handle> captures = new ArrayDeque<>();
    private final List<InstalledPortraitProvider> providers = new ArrayList<>();
    private final AtomicLong generation = new AtomicLong();
    private final AtomicLong requests = new AtomicLong();
    private final AtomicLong memoryHits = new AtomicLong();
    private final AtomicLong diskHits = new AtomicLong();
    private final AtomicLong rendered = new AtomicLong();
    private final AtomicLong installedSprites = new AtomicLong();
    private final AtomicLong missing = new AtomicLong();
    private final AtomicLong captureNanos = new AtomicLong();
    private final AtomicLong maximumCaptureNanos = new AtomicLong();
    private final AtomicLong lastReadyLatency = new AtomicLong();
    private final ThreadPoolExecutor worker;
    private volatile PersistentSpriteCache cache;
    private volatile boolean cacheFailed;
    private volatile boolean userPaused;
    private volatile boolean reloadPaused;
    private volatile boolean closed;
    private volatile ResourceManager resources;
    private AssetFingerprintIndex assetIndex; // Worker thread only.
    private long assetIndexGeneration = -1;
    private long nextWork;

    public PortraitService(Path cacheDirectory, long maxDiskBytes, int maxMemoryEntries) {
        directory = cacheDirectory;
        this.maxDiskBytes = Math.max(1024L * 1024, maxDiskBytes);
        this.maxMemoryEntries = Math.clamp(maxMemoryEntries, 16, 512);
        resources = minecraft.getResourceManager();
        worker = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(MAX_PENDING), task -> {
                    Thread thread = new Thread(task, "unyieldingdex-portrait-io");
                    thread.setDaemon(true);
                    return thread;
                }, new ThreadPoolExecutor.AbortPolicy());
    }

    /** Register during client initialization, before requests. Does not imply map permission. */
    public void registerInstalledPortraitProvider(InstalledPortraitProvider provider) {
        if (!handles.isEmpty()) throw new IllegalStateException("Register portrait providers before use");
        providers.add(java.util.Objects.requireNonNull(provider));
    }

    public Status status(PortraitRequest request) {
        Handle handle = request(request);
        return handle == null ? Status.LOADING : handle.status;
    }

    public void draw(GuiGraphics graphics, PortraitRequest request, int x, int y, int size) {
        Handle handle = request(request);
        if (handle != null && handle.status == Status.READY && handle.texture != null) {
            graphics.blit(handle.texture, x, y, size, size, 0, 0,
                    IMAGE_SIZE, IMAGE_SIZE, IMAGE_SIZE, IMAGE_SIZE);
            return;
        }
        graphics.fill(x, y, x + size, y + size, 0x55322D4F);
        String glyph = handle != null && handle.status == Status.MISSING ? "?" : "...";
        graphics.drawString(minecraft.font, glyph, x + (size - minecraft.font.width(glyph)) / 2,
                y + (size - minecraft.font.lineHeight) / 2, 0xFFD5C8F2, false);
    }

    /** Default-deny map path; no Pokémon enumeration, location scanning or permission inference. */
    public Optional<MapIconAdapter.Icon> mapIcon(MapIconAdapter.Candidate candidate) {
        if (!MapVisibilityPolicy.permits(candidate.visibility())) return Optional.empty();
        Handle handle = request(new PortraitRequest(candidate.speciesId(), candidate.form(),
                candidate.aspects(), candidate.shiny()));
        if (handle == null || handle.status != Status.READY) return Optional.empty();
        return Optional.of(new MapIconAdapter.Icon(handle.texture.toString(), IMAGE_SIZE, IMAGE_SIZE));
    }

    private Handle request(PortraitRequest request) {
        if (closed || reloadPaused || minecraft.getOverlay() != null) return null;
        requests.incrementAndGet();
        Handle existing = handles.get(request);
        if (existing != null) {
            existing.lastRequest = System.nanoTime();
            if (existing.status == Status.READY) memoryHits.incrementAndGet();
            return existing;
        }
        if (isPaused() || pendingCount() >= MAX_PENDING) return null;
        Handle created = new Handle(request, generation.get());
        handles.put(request, created);
        preparations.addLast(created);
        evictMemory();
        return created;
    }

    /** Run on the client render/game thread, outside an in-progress GUI draw batch. */
    public void pump() {
        if (closed || isPaused() || minecraft.getOverlay() != null) return;
        long now = System.nanoTime();
        Handle capture = now >= nextWork ? pollFresh(captures, now) : null;
        if (capture != null) {
            nextWork = now + WORK_INTERVAL_NANOS;
            long started = System.nanoTime();
            try {
                NativeImage image;
                try {
                    image = ModelPortraitCapture.capture(capture.request, IMAGE_SIZE);
                } finally {
                    long captureElapsed = System.nanoTime() - started;
                    captureNanos.addAndGet(captureElapsed);
                    maximumCaptureNanos.accumulateAndGet(captureElapsed, Math::max);
                }
                rendered.incrementAndGet();
                try {
                    worker.execute(() -> {
                        try (image) {
                            if (!isCurrent(capture)) return;
                            if (!hasVisiblePixel(image)) throw new IOException("Model produced no visible artwork");
                            byte[] png = image.asByteArray();
                            persist(capture, png);
                            ready(capture, png);
                        } catch (IOException | RuntimeException failure) { fail(capture, failure); }
                    });
                } catch (RejectedExecutionException stopped) {
                    image.close();
                    fail(capture, stopped);
                }
            } catch (RuntimeException | LinkageError failure) {
                fail(capture, failure);
            }
            return;
        }
        // Warm PNG reads are inexpensive and may fill a visible page promptly; only model
        // captures use the 100 ms throttle. Both queues remain independently bounded.
        for (int count = 0; count < 2 && worker.getQueue().size() < 8; count++) {
            Handle preparation = pollFresh(preparations, now);
            if (preparation == null) return;
            try {
                PortraitAssets.Description description = PortraitAssets.resolve(preparation.request, List.copyOf(providers));
                ResourceManager resourceSnapshot = resources;
                worker.execute(() -> prepare(preparation, description, resourceSnapshot));
            } catch (RuntimeException | LinkageError failure) {
                fail(preparation, failure);
            }
        }
    }

    private Handle pollFresh(ArrayDeque<Handle> queue, long now) {
        while (!queue.isEmpty()) {
            Handle handle = queue.removeFirst();
            if (!isCurrent(handle)) continue;
            if (now - handle.lastRequest > STALE_REQUEST_NANOS) {
                handles.remove(handle.request, handle);
                continue;
            }
            return handle;
        }
        return null;
    }

    private void prepare(Handle handle, PortraitAssets.Description description, ResourceManager manager) {
        try {
            if (!isCurrent(handle)) return;
            if (assetIndex == null || assetIndexGeneration != handle.generation) {
                String version = ModList.get().getModContainerById("cobblemon")
                        .map(mod -> mod.getModInfo().getVersion().toString()).orElse("unknown");
                assetIndex = new AssetFingerprintIndex(manager, "cobblemon=" + version);
                assetIndexGeneration = handle.generation;
            }
            String fingerprint = assetIndex.fingerprint(description);
            handle.key = new CacheKey(handle.request.speciesId(), handle.request.form(),
                    handle.request.aspects(), handle.request.shiny(), fingerprint,
                    description.sprite() == null ? MODEL_RENDERER_VERSION : INSTALLED_SPRITE_VERSION,
                    Map.of("size", Integer.toString(IMAGE_SIZE), "yaw", "35", "pitch", "13", "frame", "0"));
            PersistentSpriteCache disk = diskCache();
            if (disk != null) {
                handle.cacheGeneration = disk.generation();
                try {
                    Optional<byte[]> cached = disk.read(handle.key);
                    if (cached.isPresent()) {
                        PngBounds.inspect(cached.get(), IMAGE_SIZE, (long) IMAGE_SIZE * IMAGE_SIZE);
                        diskHits.incrementAndGet();
                        handle.diskHit = true;
                        ready(handle, cached.get());
                        return;
                    }
                } catch (IOException invalid) {
                    LOGGER.debug("Cache entry unavailable; rebuilding requested portrait: {}", invalid.toString());
                }
            }
            if (!isCurrent(handle)) return;
            if (description.sprite() != null) {
                byte[] png = normalizeInstalledSprite(assetIndex.readSprite(description.sprite()));
                installedSprites.incrementAndGet();
                persist(handle, png);
                ready(handle, png);
            } else {
                minecraft.execute(() -> { if (isCurrent(handle)) captures.addLast(handle); });
            }
        } catch (IOException | RuntimeException | LinkageError failure) { fail(handle, failure); }
    }

    private PersistentSpriteCache diskCache() {
        if (cache != null || cacheFailed) return cache;
        try {
            cache = new PersistentSpriteCache(directory, new PersistentSpriteCache.Limits(
                    1024L * 1024, maxDiskBytes, Duration.ofDays(90)));
            return cache;
        } catch (IOException failure) {
            cacheFailed = true;
            LOGGER.warn("Portrait disk cache is unavailable; portraits remain session-local: {}", failure.toString());
            return null;
        }
    }

    private void persist(Handle handle, byte[] png) throws IOException {
        PersistentSpriteCache disk = cache;
        if (disk != null && isCurrent(handle)) {
            try { disk.write(handle.key, png, handle.cacheGeneration); }
            catch (IOException failure) {
                // A read-only/full disk must not make otherwise valid local artwork disappear.
                LOGGER.debug("Could not persist portrait: {}", failure.toString());
            }
        }
    }

    private static byte[] normalizeInstalledSprite(byte[] input) throws IOException {
        PngBounds.Size dimensions = PngBounds.inspect(input, 2048, 4L * 1024 * 1024);
        try (NativeImage source = NativeImage.read(input);
             NativeImage normalized = new NativeImage(IMAGE_SIZE, IMAGE_SIZE, true)) {
            for (int y = 0; y < IMAGE_SIZE; y++) for (int x = 0; x < IMAGE_SIZE; x++) normalized.setPixelRGBA(x, y, 0);
            int width = dimensions.width();
            int height = dimensions.height();
            float scale = Math.min((float) IMAGE_SIZE / width, (float) IMAGE_SIZE / height);
            int drawWidth = Math.max(1, Math.round(width * scale));
            int drawHeight = Math.max(1, Math.round(height * scale));
            int left = (IMAGE_SIZE - drawWidth) / 2;
            int top = (IMAGE_SIZE - drawHeight) / 2;
            for (int y = 0; y < drawHeight; y++) for (int x = 0; x < drawWidth; x++) {
                normalized.setPixelRGBA(left + x, top + y,
                        source.getPixelRGBA(Math.min(width - 1, x * width / drawWidth),
                                Math.min(height - 1, y * height / drawHeight)));
            }
            if (!hasVisiblePixel(normalized)) throw new IOException("Installed sprite contains no visible artwork");
            return normalized.asByteArray();
        }
    }

    private static boolean hasVisiblePixel(NativeImage image) {
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
            if ((image.getPixelRGBA(x, y) >>> 24) != 0) return true;
        }
        return false;
    }

    private void ready(Handle handle, byte[] png) {
        minecraft.execute(() -> {
            if (!isCurrent(handle)) return;
            try {
                PngBounds.inspect(png, IMAGE_SIZE, (long) IMAGE_SIZE * IMAGE_SIZE);
                NativeImage image = NativeImage.read(png);
                ResourceLocation location = ResourceLocation.fromNamespaceAndPath("unyieldingdex", "portraits/" + handle.key.digest());
                DynamicTexture texture = new DynamicTexture(image);
                minecraft.getTextureManager().register(location, texture);
                handle.texture = location;
                handle.status = Status.READY;
                lastReadyLatency.set(System.nanoTime() - handle.firstRequest);
                evictMemory();
            } catch (IOException | RuntimeException failure) {
                if (handle.diskHit && !handle.retriedDecode) {
                    handle.retriedDecode = true;
                    handle.diskHit = false;
                    diskHits.decrementAndGet();
                    try {
                        worker.execute(() -> {
                            try { if (cache != null) cache.invalidate(handle.key); }
                            catch (IOException invalidationFailure) { LOGGER.debug("Could not discard bad PNG: {}", invalidationFailure.toString()); }
                            minecraft.execute(() -> { if (isCurrent(handle)) preparations.addLast(handle); });
                        });
                    } catch (RejectedExecutionException stopped) { fail(handle, stopped); }
                } else fail(handle, failure);
            }
        });
    }

    private void fail(Handle handle, Throwable failure) {
        minecraft.execute(() -> {
            if (!isCurrent(handle)) return;
            handle.status = Status.MISSING;
            missing.incrementAndGet();
            LOGGER.debug("Portrait unavailable for {}: {}", handle.request.speciesId(), failure.toString());
        });
    }

    private boolean isCurrent(Handle handle) {
        // Worker threads use the epoch only. Handle membership is checked on the client thread
        // before upload; all map/queue mutations remain confined to that thread.
        if (closed || reloadPaused || handle.generation != generation.get()) return false;
        return !minecraft.isSameThread() || handles.get(handle.request) == handle;
    }

    private int pendingCount() {
        return (int) handles.values().stream().filter(h -> h.status == Status.LOADING).count();
    }

    private void evictMemory() {
        while (handles.size() > maxMemoryEntries) {
            var iterator = handles.entrySet().iterator();
            Handle eldest = iterator.next().getValue();
            iterator.remove();
            if (eldest.texture != null) minecraft.getTextureManager().release(eldest.texture);
        }
    }

    public void setPaused(boolean paused) { userPaused = paused; }
    public boolean isPaused() { return userPaused || reloadPaused; }

    /** Can be called before the reload preparation barrier on any thread. */
    public void onReloadStart() {
        reloadPaused = true;
        generation.incrementAndGet();
        PersistentSpriteCache disk = cache;
        if (disk != null) disk.advanceGeneration();
        minecraft.execute(() -> {
            preparations.clear();
            captures.clear();
        });
    }

    public void onReloadComplete(ResourceManager manager) {
        releaseTextures();
        resources = manager;
        cacheFailed = false;
        reloadPaused = false;
        nextWork = 0;
    }

    public void onDisconnect() {
        generation.incrementAndGet();
        if (cache != null) cache.advanceGeneration();
        preparations.clear();
        captures.clear();
        releaseTextures();
    }

    private void releaseTextures() {
        for (Handle handle : handles.values()) if (handle.texture != null) minecraft.getTextureManager().release(handle.texture);
        handles.clear();
    }

    public Metrics metrics() {
        return new Metrics(requests.get(), memoryHits.get(), diskHits.get(), rendered.get(),
                installedSprites.get(), missing.get(), (int) handles.values().stream()
                .filter(h -> h.status == Status.READY).count(), pendingCount(), isPaused(), generation.get(),
                captureNanos.get(), lastReadyLatency.get(), !cacheFailed, maximumCaptureNanos.get());
    }

    @Override public void close() {
        onReloadStart();
        closed = true;
        minecraft.execute(this::releaseTextures);
        // Drain canceled tasks: a queued capture may own a NativeImage that its task closes.
        worker.shutdown();
    }
}
