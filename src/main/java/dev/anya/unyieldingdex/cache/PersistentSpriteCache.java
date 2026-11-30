package dev.anya.unyieldingdex.cache;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Pattern;

/**
 * A bounded, restart-persistent store of PNG bytes, independent of Minecraft and graphics classes.
 * Perform its synchronous filesystem operations on a bounded worker executor, never a render thread.
 *
 * <p>Each owned entry is one versioned, checksummed envelope. Only an atomic same-directory move
 * publishes it. If a filesystem cannot provide atomic moves, writes fail rather than exposing a
 * partial entry. Cache files are disposable; an interrupted staging file is removed at maintenance.
 * Existing complete entries remain available when their replacement is canceled or fails.</p>
 *
 * <p>The total quota includes complete owned entries and one reserved staging entry. Unknown files
 * in the directory are left alone and are not part of this cache's quota. A replacement may return
 * {@link WriteResult#TOO_LARGE} when the quota cannot hold both the old and new complete envelope.
 * A total limit of at least twice the entry limit plus envelope overhead avoids that case.</p>
 *
 * <p>All paths come from fixed names or hexadecimal digests. Root ancestors and individual entries
 * are checked without following symbolic links. A JVM lock plus an operating-system file lock
 * serializes cooperating instances, including separate game processes using the same directory.</p>
 */
public final class PersistentSpriteCache {
    private static final byte[] MAGIC = {'U', 'D', 'X', 'S', 'P', 'R', '0', '1'};
    private static final byte[] PNG_SIGNATURE = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
    private static final int FORMAT_VERSION = 1;
    static final int HEADER_BYTES = 8 + Integer.BYTES + 32 + Long.BYTES + 32;
    private static final Pattern ENTRY_NAME = Pattern.compile("[0-9a-f]{64}\\.udx");
    private static final Pattern STAGING_NAME = Pattern.compile("\\.tmp-[0-9a-f]{32}\\.udxtmp");
    private static final ConcurrentHashMap<Path, ReentrantLock> DIRECTORY_LOCKS = new ConcurrentHashMap<>();

    private final Path directory;
    private final Path lockFile;
    private final Object directoryFileKey;
    private final Limits limits;
    private final ReentrantLock directoryLock;
    private final Object generationCommitLock = new Object();
    private final AtomicLong generation = new AtomicLong();
    private long hits;
    private long misses;
    private long writes;
    private long corruptEntries;
    private long evictions;
    private long knownEntries;
    private long knownBytes;

    public PersistentSpriteCache(Path directory, Limits limits) throws IOException {
        this.directory = Objects.requireNonNull(directory, "directory").toAbsolutePath().normalize();
        this.limits = Objects.requireNonNull(limits, "limits");
        createDirectoryWithoutLinks(this.directory);
        this.directoryFileKey = Files.readAttributes(this.directory, BasicFileAttributes.class,
                LinkOption.NOFOLLOW_LINKS).fileKey();
        this.lockFile = this.directory.resolve(".unyieldingdex-cache.lock");
        this.directoryLock = DIRECTORY_LOCKS.computeIfAbsent(this.directory, ignored -> new ReentrantLock());
        maintain();
    }

    /** Capture this token before submitting work which may eventually write a portrait. */
    public long generation() {
        return generation.get();
    }

    /**
     * Invalidate pending writes, for example when a resource reload starts. This method does not
     * wait for lengthy disk operations; it only synchronizes with the final atomic commit.
     */
    public long advanceGeneration() {
        synchronized (generationCommitLock) {
            return generation.incrementAndGet();
        }
    }

    /**
     * Returns a fresh byte array on a validated hit. Corrupt, expired and missing entries are misses.
     * Full PNG decoding and dimension validation are deliberately the caller's responsibility.
     */
    public Optional<byte[]> read(CacheKey key) throws IOException {
        Objects.requireNonNull(key, "key");
        return withDirectoryLock(() -> {
            Path entry = entryPath(key);
            BasicFileAttributes attributes = attributesIfPresent(entry);
            if (attributes == null) {
                misses++;
                return Optional.empty();
            }
            if (!attributes.isRegularFile() || attributes.isSymbolicLink()) {
                corruptEntries++;
                misses++;
                removeNonDirectoryEntry(entry, attributes);
                return Optional.empty();
            }
            long now = System.currentTimeMillis();
            if (expired(attributes.lastModifiedTime().toMillis(), now)) {
                removeKnownEntry(entry, attributes.size());
                evictions++;
                misses++;
                return Optional.empty();
            }
            try {
                byte[] png = readEnvelope(entry, key, attributes.size());
                hits++;
                // A successful read still has value if an access-time update is denied.
                try {
                    Files.getFileAttributeView(entry, BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS)
                            .setTimes(FileTime.fromMillis(now), null, null);
                } catch (IOException ignored) {
                    // Eviction may occur sooner, but the validated bytes remain usable.
                }
                return Optional.of(png);
            } catch (CorruptEntryException invalid) {
                removeKnownEntry(entry, attributes.size());
                corruptEntries++;
                misses++;
                return Optional.empty();
            }
        });
    }

    /**
     * Publish a complete PNG only if the captured generation remains current at the atomic commit.
     * This method copies the caller's bytes before computing their checksum.
     */
    public WriteResult write(CacheKey key, byte[] png, long expectedGeneration) throws IOException {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(png, "png");
        if (expectedGeneration != generation.get()) {
            return WriteResult.STALE_GENERATION;
        }
        if (png.length > limits.maxEntryBytes() || HEADER_BYTES + (long) png.length > limits.maxTotalBytes()) {
            return WriteResult.TOO_LARGE;
        }
        byte[] snapshot = png.clone();
        if (!hasPngSignature(snapshot)) {
            throw new IllegalArgumentException("The cache accepts PNG bytes only");
        }
        byte[] checksum = CacheKey.sha256(snapshot);
        return withDirectoryLock(() -> {
            if (expectedGeneration != generation.get()) {
                return WriteResult.STALE_GENERATION;
            }
            long now = System.currentTimeMillis();
            List<Entry> entries = maintainLocked(now);
            Path target = entryPath(key);
            Entry previous = entries.stream().filter(entry -> entry.path().equals(target)).findFirst().orElse(null);
            BasicFileAttributes targetAttributes = attributesIfPresent(target);
            if (targetAttributes != null && (!targetAttributes.isRegularFile() || targetAttributes.isSymbolicLink())) {
                throw new IOException("Refusing to replace a non-regular cache entry");
            }
            long newSize = HEADER_BYTES + (long) snapshot.length;
            long oldSize = previous == null ? 0 : previous.size();
            if (newSize > limits.maxTotalBytes() - oldSize) {
                return WriteResult.TOO_LARGE;
            }
            // Reserve space for the staging file without deleting a previous version of this key.
            for (Entry entry : entries) {
                if (knownBytes <= limits.maxTotalBytes() - newSize) {
                    break;
                }
                if (!entry.path().equals(target)) {
                    removeKnownEntry(entry.path(), entry.size());
                    evictions++;
                }
            }
            Path staging = directory.resolve(".tmp-" + UUID.randomUUID().toString().replace("-", "") + ".udxtmp");
            boolean committed = false;
            try {
                writeEnvelope(staging, key, snapshot, checksum);
                synchronized (generationCommitLock) {
                    if (expectedGeneration != generation.get()) {
                        return WriteResult.STALE_GENERATION;
                    }
                    validateDirectoryIdentity();
                    try {
                        Files.move(staging, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    } catch (AtomicMoveNotSupportedException unsupported) {
                        throw new IOException("The cache filesystem does not support atomic portrait writes", unsupported);
                    }
                    committed = true;
                }
                writes++;
                knownBytes += newSize - oldSize;
                if (previous == null) {
                    knownEntries++;
                }
                return WriteResult.STORED;
            } finally {
                if (!committed) {
                    Files.deleteIfExists(staging);
                }
            }
        });
    }

    /** Enforce size/age limits and remove owned staging files left by an interrupted process. */
    public void maintain() throws IOException {
        withDirectoryLock(() -> {
            maintainLocked(System.currentTimeMillis());
            return null;
        });
    }

    /** Remove one unusable portrait, for example when the caller's full PNG decoder rejects it. */
    public void invalidate(CacheKey key) throws IOException {
        Objects.requireNonNull(key, "key");
        withDirectoryLock(() -> {
            Path entry = entryPath(key);
            BasicFileAttributes attributes = attributesIfPresent(entry);
            if (attributes != null && attributes.isRegularFile() && !attributes.isSymbolicLink()) {
                removeKnownEntry(entry, attributes.size());
            } else if (attributes != null) {
                removeNonDirectoryEntry(entry, attributes);
            }
            return null;
        });
    }

    /** Remove only this cache's owned files and cancel all pending writes. */
    public void clear() throws IOException {
        advanceGeneration();
        withDirectoryLock(() -> {
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory)) {
                for (Path child : stream) {
                    String name = child.getFileName().toString();
                    if (ENTRY_NAME.matcher(name).matches() || STAGING_NAME.matcher(name).matches()) {
                        BasicFileAttributes attributes = attributesIfPresent(child);
                        if (attributes != null) {
                            removeNonDirectoryEntry(child, attributes);
                        }
                    }
                }
            }
            knownEntries = 0;
            knownBytes = 0;
            return null;
        });
    }

    /** Counters for this instance; disk counts reflect its most recent operation/maintenance. */
    public Stats stats() {
        directoryLock.lock();
        try {
            return new Stats(hits, misses, writes, corruptEntries, evictions, knownEntries, knownBytes);
        } finally {
            directoryLock.unlock();
        }
    }

    private byte[] readEnvelope(Path entry, CacheKey key, long observedSize) throws IOException {
        if (observedSize < HEADER_BYTES + PNG_SIGNATURE.length
                || observedSize > HEADER_BYTES + limits.maxEntryBytes()) {
            throw new CorruptEntryException();
        }
        try (FileChannel channel = FileChannel.open(entry, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
             DataInputStream input = new DataInputStream(Channels.newInputStream(channel))) {
            if (channel.size() != observedSize || !Arrays.equals(input.readNBytes(MAGIC.length), MAGIC)
                    || input.readInt() != FORMAT_VERSION
                    || !MessageDigest.isEqual(input.readNBytes(32), key.digestBytes())) {
                throw new CorruptEntryException();
            }
            long payloadLength = input.readLong();
            if (payloadLength < PNG_SIGNATURE.length || payloadLength > limits.maxEntryBytes()
                    || payloadLength > Integer.MAX_VALUE || HEADER_BYTES + payloadLength != observedSize) {
                throw new CorruptEntryException();
            }
            byte[] expectedChecksum = input.readNBytes(32);
            byte[] payload = input.readNBytes((int) payloadLength);
            if (expectedChecksum.length != 32 || payload.length != payloadLength || input.read() != -1
                    || !hasPngSignature(payload)
                    || !MessageDigest.isEqual(expectedChecksum, CacheKey.sha256(payload))) {
                throw new CorruptEntryException();
            }
            return payload;
        } catch (EOFException truncated) {
            throw new CorruptEntryException();
        }
    }

    private void writeEnvelope(Path staging, CacheKey key, byte[] payload, byte[] checksum) throws IOException {
        try (FileChannel channel = FileChannel.open(staging, StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
             DataOutputStream output = new DataOutputStream(Channels.newOutputStream(channel))) {
            output.write(MAGIC);
            output.writeInt(FORMAT_VERSION);
            output.write(key.digestBytes());
            output.writeLong(payload.length);
            output.write(checksum);
            output.write(payload);
            output.flush();
            channel.force(true);
        }
    }

    private List<Entry> maintainLocked(long now) throws IOException {
        List<Entry> entries = new ArrayList<>();
        long bytes = 0;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory)) {
            for (Path child : stream) {
                String name = child.getFileName().toString();
                if (STAGING_NAME.matcher(name).matches()) {
                    BasicFileAttributes attributes = attributesIfPresent(child);
                    if (attributes != null) {
                        removeNonDirectoryEntry(child, attributes);
                    }
                    continue;
                }
                if (!ENTRY_NAME.matcher(name).matches()) {
                    continue;
                }
                BasicFileAttributes attributes = attributesIfPresent(child);
                if (attributes == null) {
                    continue;
                }
                if (!attributes.isRegularFile() || attributes.isSymbolicLink()
                        || attributes.size() < HEADER_BYTES + PNG_SIGNATURE.length
                        || attributes.size() > HEADER_BYTES + limits.maxEntryBytes()) {
                    removeNonDirectoryEntry(child, attributes);
                    corruptEntries++;
                    continue;
                }
                if (expired(attributes.lastModifiedTime().toMillis(), now)) {
                    Files.deleteIfExists(child);
                    evictions++;
                    continue;
                }
                entries.add(new Entry(child, attributes.size(), Math.min(now, attributes.lastModifiedTime().toMillis())));
                bytes = Math.addExact(bytes, attributes.size());
            }
        }
        entries.sort(Comparator.comparingLong(Entry::lastAccess).thenComparing(entry -> entry.path().getFileName().toString()));
        knownBytes = bytes;
        knownEntries = entries.size();
        int removed = 0;
        while (knownBytes > limits.maxTotalBytes() && removed < entries.size()) {
            Entry entry = entries.get(removed++);
            removeKnownEntry(entry.path(), entry.size());
            evictions++;
        }
        return removed == 0 ? entries : new ArrayList<>(entries.subList(removed, entries.size()));
    }

    private boolean expired(long lastAccess, long now) {
        return lastAccess <= now && now - lastAccess > limits.maxAge().toMillis();
    }

    private void removeKnownEntry(Path entry, long size) throws IOException {
        if (Files.deleteIfExists(entry)) {
            knownEntries = Math.max(0, knownEntries - 1);
            knownBytes = Math.max(0, knownBytes - size);
        }
    }

    private static void removeNonDirectoryEntry(Path entry, BasicFileAttributes attributes) throws IOException {
        if (!attributes.isDirectory() || attributes.isSymbolicLink()) {
            Files.deleteIfExists(entry);
        }
    }

    private static BasicFileAttributes attributesIfPresent(Path path) throws IOException {
        try {
            return Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (NoSuchFileException missing) {
            return null;
        }
    }

    private Path entryPath(CacheKey key) {
        // The digest is produced internally and is always 64 lowercase hexadecimal characters.
        return directory.resolve(key.digest() + ".udx");
    }

    private <T> T withDirectoryLock(IoOperation<T> operation) throws IOException {
        directoryLock.lock();
        try {
            validateDirectoryIdentity();
            BasicFileAttributes attributes = attributesIfPresent(lockFile);
            if (attributes != null && (!attributes.isRegularFile() || attributes.isSymbolicLink())) {
                throw new IOException("Refusing an unsafe cache lock file");
            }
            try (FileChannel channel = FileChannel.open(lockFile, StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
                 FileLock ignored = channel.lock()) {
                validateDirectoryIdentity();
                return operation.run();
            }
        } finally {
            directoryLock.unlock();
        }
    }

    private void validateDirectoryIdentity() throws IOException {
        checkDirectoryChain(directory);
        BasicFileAttributes attributes = Files.readAttributes(directory, BasicFileAttributes.class,
                LinkOption.NOFOLLOW_LINKS);
        if (directoryFileKey != null && !directoryFileKey.equals(attributes.fileKey())) {
            throw new IOException("The cache directory was replaced while in use");
        }
    }

    private static void createDirectoryWithoutLinks(Path path) throws IOException {
        Path current = path.getRoot();
        for (Path component : path) {
            current = current.resolve(component);
            BasicFileAttributes attributes = attributesIfPresent(current);
            if (attributes == null) {
                try {
                    Files.createDirectory(current);
                } catch (java.nio.file.FileAlreadyExistsException racedCreation) {
                    // Another cooperating cache instance may have created it. Check it below.
                }
                attributes = Files.readAttributes(current, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            }
            if (!attributes.isDirectory() || attributes.isSymbolicLink()) {
                throw new IOException("The cache path must contain ordinary directories only");
            }
        }
    }

    private static void checkDirectoryChain(Path path) throws IOException {
        Path current = path.getRoot();
        for (Path component : path) {
            current = current.resolve(component);
            BasicFileAttributes attributes = Files.readAttributes(current, BasicFileAttributes.class,
                    LinkOption.NOFOLLOW_LINKS);
            if (!attributes.isDirectory() || attributes.isSymbolicLink()) {
                throw new IOException("The cache path contains a symbolic link or non-directory");
            }
        }
    }

    private static boolean hasPngSignature(byte[] bytes) {
        return bytes.length >= PNG_SIGNATURE.length
                && Arrays.equals(bytes, 0, PNG_SIGNATURE.length, PNG_SIGNATURE, 0, PNG_SIGNATURE.length);
    }

    public enum WriteResult {
        STORED,
        STALE_GENERATION,
        TOO_LARGE
    }

    public record Limits(long maxEntryBytes, long maxTotalBytes, Duration maxAge) {
        public Limits {
            Objects.requireNonNull(maxAge, "maxAge");
            if (maxEntryBytes < PNG_SIGNATURE.length || maxEntryBytes > Integer.MAX_VALUE - HEADER_BYTES) {
                throw new IllegalArgumentException("Invalid cache entry byte limit");
            }
            if (maxTotalBytes < HEADER_BYTES + PNG_SIGNATURE.length) {
                throw new IllegalArgumentException("Invalid total cache byte limit");
            }
            if (maxAge.isNegative() || maxAge.isZero() || maxAge.toMillis() < 1) {
                throw new IllegalArgumentException("Cache maximum age must be at least one millisecond");
            }
        }
    }

    public record Stats(long hits, long misses, long writes, long corruptEntries, long evictions,
                        long entries, long bytes) { }

    private record Entry(Path path, long size, long lastAccess) { }

    @FunctionalInterface
    private interface IoOperation<T> {
        T run() throws IOException;
    }

    private static final class CorruptEntryException extends IOException { }
}
