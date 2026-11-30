package dev.anya.unyieldingdex.cache;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static dev.anya.unyieldingdex.cache.PersistentSpriteCache.WriteResult.STALE_GENERATION;
import static dev.anya.unyieldingdex.cache.PersistentSpriteCache.WriteResult.STORED;
import static dev.anya.unyieldingdex.cache.PersistentSpriteCache.WriteResult.TOO_LARGE;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class PersistentSpriteCacheTest {
    private static final byte[] PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+j2ioAAAAASUVORK5CYII=");

    @TempDir
    Path temporary;

    @Test
    void completeEntriesSurviveNewCacheInstancesAndResourceChangesMissOnlyChangedKeys() throws Exception {
        Path directory = temporary.resolve("cache");
        CacheKey key = key("eevee", "resources-A");
        PersistentSpriteCache first = new PersistentSpriteCache(directory, roomyLimits());
        assertEquals(STORED, first.write(key, PNG, first.generation()));

        PersistentSpriteCache restarted = new PersistentSpriteCache(directory, roomyLimits());
        assertArrayEquals(PNG, restarted.read(key).orElseThrow());
        assertTrue(restarted.read(key("eevee", "resources-B")).isEmpty());
        assertArrayEquals(PNG, restarted.read(key).orElseThrow());
        assertEquals(2, restarted.stats().hits());
        assertEquals(1, restarted.stats().misses());
    }

    @Test
    void staleReloadGenerationCannotPublishOrReplaceAnExistingPortrait() throws Exception {
        Path directory = temporary.resolve("cache");
        PersistentSpriteCache cache = new PersistentSpriteCache(directory, roomyLimits());
        CacheKey existing = key("eevee", "A");
        long oldGeneration = cache.generation();
        assertEquals(STORED, cache.write(existing, PNG, oldGeneration));
        cache.advanceGeneration();

        assertEquals(STALE_GENERATION, cache.write(existing, differentPngBytes(), oldGeneration));
        assertEquals(STALE_GENERATION, cache.write(key("vaporeon", "A"), PNG, oldGeneration));
        assertArrayEquals(PNG, cache.read(existing).orElseThrow());
        assertTrue(cache.read(key("vaporeon", "A")).isEmpty());
        assertEquals(STORED, cache.write(key("vaporeon", "A"), PNG, cache.generation()));
        assertNoStagingFiles(directory);
    }

    @Test
    void checksumCorruptionIsAMissAndTheBrokenEntryIsRemoved() throws Exception {
        Path directory = temporary.resolve("cache");
        PersistentSpriteCache cache = new PersistentSpriteCache(directory, roomyLimits());
        CacheKey key = key("eevee", "A");
        cache.write(key, PNG, cache.generation());
        Path entry = entry(directory, key);
        try (FileChannel channel = FileChannel.open(entry, StandardOpenOption.WRITE)) {
            channel.position(channel.size() - 1);
            channel.write(ByteBuffer.wrap(new byte[] {0}));
        }

        assertTrue(cache.read(key).isEmpty());
        assertFalse(Files.exists(entry));
        assertEquals(1, cache.stats().corruptEntries());
    }

    @Test
    void truncatedAndWrongKeyEnvelopesCannotBeReturnedAsHits() throws Exception {
        Path directory = temporary.resolve("cache");
        PersistentSpriteCache cache = new PersistentSpriteCache(directory, roomyLimits());
        CacheKey first = key("eevee", "A");
        CacheKey second = key("vaporeon", "A");
        cache.write(first, PNG, cache.generation());
        Files.copy(entry(directory, first), entry(directory, second));
        assertTrue(cache.read(second).isEmpty());
        assertArrayEquals(PNG, cache.read(first).orElseThrow());

        try (FileChannel channel = FileChannel.open(entry(directory, first), StandardOpenOption.WRITE)) {
            channel.truncate(12);
        }
        assertTrue(cache.read(first).isEmpty());
        assertEquals(2, cache.stats().corruptEntries());
    }

    @Test
    void interruptedStagingFilesNeverBecomeVisibleAndAreCleanedAfterRestart() throws Exception {
        Path directory = temporary.resolve("cache");
        PersistentSpriteCache cache = new PersistentSpriteCache(directory, roomyLimits());
        CacheKey existing = key("eevee", "A");
        cache.write(existing, PNG, cache.generation());
        Path interrupted = directory.resolve(".tmp-00000000000000000000000000000000.udxtmp");
        Files.write(interrupted, Arrays.copyOf(PNG, 12));

        PersistentSpriteCache restarted = new PersistentSpriteCache(directory, roomyLimits());
        assertArrayEquals(PNG, restarted.read(existing).orElseThrow());
        assertTrue(restarted.read(key("vaporeon", "A")).isEmpty());
        assertFalse(Files.exists(interrupted));
    }

    @Test
    void leastRecentlyUsedEntriesAreEvictedWithinTheTotalQuota() throws Exception {
        Path directory = temporary.resolve("cache");
        long entryBytes = PNG.length + PersistentSpriteCache.HEADER_BYTES;
        var limits = new PersistentSpriteCache.Limits(PNG.length, entryBytes * 2, Duration.ofDays(1));
        PersistentSpriteCache cache = new PersistentSpriteCache(directory, limits);
        CacheKey first = key("eevee", "A");
        CacheKey second = key("vaporeon", "A");
        CacheKey third = key("jolteon", "A");
        cache.write(first, PNG, cache.generation());
        cache.write(second, PNG, cache.generation());
        long now = System.currentTimeMillis();
        Files.setLastModifiedTime(entry(directory, first), FileTime.fromMillis(now - 30_000));
        Files.setLastModifiedTime(entry(directory, second), FileTime.fromMillis(now - 20_000));
        cache.read(first); // First is now the most recently used.

        assertEquals(STORED, cache.write(third, PNG, cache.generation()));
        assertTrue(cache.read(second).isEmpty());
        assertArrayEquals(PNG, cache.read(first).orElseThrow());
        assertArrayEquals(PNG, cache.read(third).orElseThrow());
        assertEquals(2, cache.stats().entries());
        assertTrue(ownedFileBytes(directory) <= limits.maxTotalBytes());
    }

    @Test
    void ageLimitEvictsOldEntriesWithoutWaitingInRealTime() throws Exception {
        Path directory = temporary.resolve("cache");
        var limits = new PersistentSpriteCache.Limits(4096, 65_536, Duration.ofHours(1));
        PersistentSpriteCache cache = new PersistentSpriteCache(directory, limits);
        CacheKey key = key("eevee", "A");
        cache.write(key, PNG, cache.generation());
        Files.setLastModifiedTime(entry(directory, key), FileTime.fromMillis(System.currentTimeMillis() - Duration.ofHours(2).toMillis()));

        cache.maintain();
        assertTrue(cache.read(key).isEmpty());
        assertEquals(0, cache.stats().bytes());
        assertEquals(1, cache.stats().evictions());
    }

    @Test
    void oversizedWritesAndUnsafeReplacementBudgetsPreserveExistingData() throws Exception {
        Path directory = temporary.resolve("cache");
        long entryBytes = PNG.length + PersistentSpriteCache.HEADER_BYTES;
        var limits = new PersistentSpriteCache.Limits(PNG.length, entryBytes, Duration.ofDays(1));
        PersistentSpriteCache cache = new PersistentSpriteCache(directory, limits);
        CacheKey key = key("eevee", "A");
        assertEquals(STORED, cache.write(key, PNG, cache.generation()));
        assertEquals(TOO_LARGE, cache.write(key, Arrays.copyOf(PNG, PNG.length + 1), cache.generation()));
        assertEquals(TOO_LARGE, cache.write(key, differentPngBytes(), cache.generation()));
        assertArrayEquals(PNG, cache.read(key).orElseThrow());
        assertTrue(ownedFileBytes(directory) <= limits.maxTotalBytes());
        assertNoStagingFiles(directory);
    }

    @Test
    void inputAndOutputArraysDoNotExposeTheStoredSnapshot() throws Exception {
        PersistentSpriteCache cache = new PersistentSpriteCache(temporary.resolve("cache"), roomyLimits());
        CacheKey key = key("eevee", "A");
        byte[] input = PNG.clone();
        cache.write(key, input, cache.generation());
        Arrays.fill(input, (byte) 0);
        byte[] output = cache.read(key).orElseThrow();
        Arrays.fill(output, (byte) 0);
        assertArrayEquals(PNG, cache.read(key).orElseThrow());
    }

    @Test
    void decoderRejectedPortraitCanBeInvalidatedWithoutDiscardingOtherKeys() throws Exception {
        PersistentSpriteCache cache = new PersistentSpriteCache(temporary.resolve("cache"), roomyLimits());
        CacheKey bad = key("eevee", "A");
        CacheKey good = key("vaporeon", "A");
        cache.write(bad, differentPngBytes(), cache.generation());
        cache.write(good, PNG, cache.generation());

        cache.invalidate(bad);
        assertTrue(cache.read(bad).isEmpty());
        assertArrayEquals(PNG, cache.read(good).orElseThrow());
        assertEquals(STORED, cache.write(bad, PNG, cache.generation()));
    }

    @Test
    void arbitraryIdentityTextIsHashedAndCannotEscapeTheCacheDirectory() throws Exception {
        Path directory = temporary.resolve("cache");
        PersistentSpriteCache cache = new PersistentSpriteCache(directory, roomyLimits());
        CacheKey key = new CacheKey("cobblemon:../../escape", "../../escape", List.of("../../escape"),
                false, "../../escape", "../../escape", Map.of("../../escape", "../../escape"));
        cache.write(key, PNG, cache.generation());

        assertTrue(Files.isRegularFile(entry(directory, key)));
        assertFalse(Files.exists(temporary.resolve("escape")));
        try (var children = Files.list(directory)) {
            assertTrue(children.allMatch(path -> path.getFileName().toString().equals(".unyieldingdex-cache.lock")
                    || path.getFileName().toString().matches("[0-9a-f]{64}\\.udx")));
        }
    }

    @Test
    void symbolicLinkEntriesNeverReadOrOverwriteTheirTargets() throws Exception {
        Path directory = temporary.resolve("cache");
        PersistentSpriteCache cache = new PersistentSpriteCache(directory, roomyLimits());
        CacheKey key = key("eevee", "A");
        Path outside = temporary.resolve("outside.txt");
        Files.writeString(outside, "must remain untouched");
        createSymlinkOrSkip(entry(directory, key), outside);

        assertTrue(cache.read(key).isEmpty());
        assertEquals("must remain untouched", Files.readString(outside));
        assertEquals(STORED, cache.write(key, PNG, cache.generation()));
        assertEquals("must remain untouched", Files.readString(outside));
        assertFalse(Files.isSymbolicLink(entry(directory, key)));
    }

    @Test
    void symbolicLinkRootsAndReplacedRootDirectoriesAreRejected() throws Exception {
        Path real = Files.createDirectory(temporary.resolve("real"));
        Path linked = temporary.resolve("linked");
        createSymlinkOrSkip(linked, real);
        assertThrows(IOException.class, () -> new PersistentSpriteCache(linked.resolve("cache"), roomyLimits()));

        Path directory = temporary.resolve("cache");
        PersistentSpriteCache cache = new PersistentSpriteCache(directory, roomyLimits());
        Files.move(directory, temporary.resolve("old-cache"));
        Files.createDirectory(directory);
        assertThrows(IOException.class, () -> cache.read(key("eevee", "A")));
    }

    @Test
    void clearCancelsPendingWorkAndPreservesUnrelatedFiles() throws Exception {
        Path directory = temporary.resolve("cache");
        PersistentSpriteCache cache = new PersistentSpriteCache(directory, roomyLimits());
        long token = cache.generation();
        CacheKey key = key("eevee", "A");
        cache.write(key, PNG, token);
        Files.writeString(directory.resolve("user-note.txt"), "keep");

        cache.clear();
        assertTrue(cache.read(key).isEmpty());
        assertEquals(STALE_GENERATION, cache.write(key, PNG, token));
        assertEquals("keep", Files.readString(directory.resolve("user-note.txt")));
        assertEquals(0, cache.stats().entries());
    }

    @Test
    void concurrentInstancesReadOnlyCompleteSnapshotsAndMaintainTheQuota() throws Exception {
        Path directory = temporary.resolve("cache");
        var limits = new PersistentSpriteCache.Limits(4096, 16_384, Duration.ofDays(1));
        PersistentSpriteCache first = new PersistentSpriteCache(directory, limits);
        PersistentSpriteCache second = new PersistentSpriteCache(directory, limits);
        CacheKey key = key("eevee", "A");
        byte[] alternative = differentPngBytes();
        first.write(key, PNG, first.generation());
        try (var executor = Executors.newFixedThreadPool(4)) {
            List<Callable<Void>> tasks = new ArrayList<>();
            for (int i = 0; i < 30; i++) {
                final int iteration = i;
                tasks.add(() -> {
                    PersistentSpriteCache cache = iteration % 2 == 0 ? first : second;
                    byte[] bytes = iteration % 2 == 0 ? PNG : alternative;
                    assertEquals(STORED, cache.write(key, bytes, cache.generation()));
                    byte[] actual = cache.read(key).orElseThrow();
                    assertTrue(Arrays.equals(PNG, actual) || Arrays.equals(alternative, actual));
                    return null;
                });
            }
            for (Future<Void> future : executor.invokeAll(tasks)) {
                future.get();
            }
        }
        first.maintain();
        assertTrue(ownedFileBytes(directory) <= limits.maxTotalBytes());
        assertNoStagingFiles(directory);
    }

    private static PersistentSpriteCache.Limits roomyLimits() {
        return new PersistentSpriteCache.Limits(4096, 65_536, Duration.ofDays(30));
    }

    private static CacheKey key(String species, String resourceFingerprint) {
        return new CacheKey("cobblemon:" + species, "normal", List.of(), false,
                resourceFingerprint, "renderer-1", Map.of("width", "96", "height", "96"));
    }

    private static Path entry(Path directory, CacheKey key) {
        return directory.resolve(key.digest() + ".udx");
    }

    private static byte[] differentPngBytes() {
        // These tests exercise the byte store; full PNG decoding belongs to the client renderer.
        byte[] bytes = PNG.clone();
        bytes[bytes.length - 1] ^= 1;
        return bytes;
    }

    private static long ownedFileBytes(Path directory) throws IOException {
        try (var children = Files.list(directory)) {
            long bytes = 0;
            for (Path child : children.toList()) {
                String name = child.getFileName().toString();
                if (name.endsWith(".udx") || name.endsWith(".udxtmp")) {
                    bytes += Files.size(child);
                }
            }
            return bytes;
        }
    }

    private static void assertNoStagingFiles(Path directory) throws IOException {
        try (var children = Files.list(directory)) {
            assertFalse(children.anyMatch(path -> path.getFileName().toString().endsWith(".udxtmp")));
        }
    }

    private static void createSymlinkOrSkip(Path link, Path target) throws IOException {
        try {
            Files.createSymbolicLink(link, target);
        } catch (UnsupportedOperationException | java.nio.file.FileSystemException unavailable) {
            assumeTrue(false, "Symbolic links are unavailable on this test filesystem: " + unavailable.getMessage());
        }
    }
}
