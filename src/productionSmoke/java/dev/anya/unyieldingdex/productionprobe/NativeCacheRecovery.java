package dev.anya.unyieldingdex.productionprobe;

import dev.anya.unyieldingdex.cache.CacheKey;
import dev.anya.unyieldingdex.cache.PersistentSpriteCache;
import dev.anya.unyieldingdex.client.ClientData;
import dev.anya.unyieldingdex.client.ClientRuntime;
import dev.anya.unyieldingdex.client.DexScreen;
import dev.anya.unyieldingdex.client.portrait.PortraitRequest;
import dev.anya.unyieldingdex.client.portrait.PortraitService;
import dev.anya.unyieldingdex.data.DexData;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;

/** One explicitly simulated disk fault; recovery must occur through the packaged product. */
final class NativeCacheRecovery {
    private static final String TARGET = "cobblemon:bulbasaur";
    private static final String CONTROL = "cobblemon:ivysaur";
    private static final int HEADER_BYTES = 84, CHECKSUM_OFFSET = 52, MAX_ENTRY_BYTES = 1048660;
    private static final byte[] MAGIC = {'U', 'D', 'X', 'S', 'P', 'R', '0', '1'};
    private static final byte[] PNG = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
    private final ProbeEvidence evidence;
    private final NativeDexInteractions.Capture capture;
    private final Map<String, Object> report = new LinkedHashMap<>();
    private final List<Map<String, Object>> inputs = new ArrayList<>();
    private final Set<String> reloadOverlays = new LinkedHashSet<>();
    private int step, quietTicks, sequence, pendingId, acknowledgedTicks;
    private long requestedAt, acknowledgedAt;
    private boolean acknowledged, reloadCaptureComplete, pauseObserved, recoveryValidated;
    private String requestDigest, targetKey, controlKey, faultReceiptDigest;
    private Path cacheDirectory;
    private PortraitService service;
    private Object joinedConnection;
    private PersistentSpriteCache disk;
    private PortraitService.Metrics before;
    private PersistentSpriteCache.Stats diskBefore;
    private Map<String, String> beforeFiles;
    private List<String> selectedPacks, activePacks;

    NativeCacheRecovery(ProbeEvidence evidence, NativeDexInteractions.Capture capture) {
        this.evidence = evidence;
        this.capture = capture;
        report.put("scope", "One simulated checksum fault in an owned disposable Bulbasaur cache entry after actual mouse Close, followed by native F3+T in the joined world, native Ctrl+J reopening and real packaged-client recovery. No asset mutation, cache API invalidation, counter writes, synthetic portrait or repeated matrix.");
        report.put("fault_is_simulated", true);
        report.put("recovery_is_actual_packaged_runtime", true);
        report.put("inputs", inputs);
        report.put("reload_overlay_classes", reloadOverlays);
        report.put("status", "running");
        evidence.report.put("cache_recovery", report);
    }

    boolean poll(Minecraft minecraft) throws Exception {
        report.put("step", step);
        if (joinedConnection != null && minecraft.getConnection() != joinedConnection)
            throw new IllegalStateException("The recovery case lost its original dedicated-server connection");
        switch (step) {
            case 0 -> {
                DexScreen screen = screen(minecraft);
                service = ClientRuntime.portraits();
                Object targetHandle = handle(TARGET), controlHandle = handle(CONTROL);
                if (!ready(targetHandle) || !ready(controlHandle) || !quiet()) { quietTicks = 0; return false; }
                if (++quietTicks < 20) return false;
                evidence.require("cache-recovery-native-target-selected", ((DexData.SpeciesEntry) field(screen, "selected")).id().equals(TARGET), TARGET);
                evidence.require("cache-recovery-control-is-visible", visibleSpecies(screen).contains(CONTROL), visibleSpecies(screen));
                evidence.require("cache-recovery-gui3-inset", minecraft.options.guiScale().get() == 3
                    && minecraft.getWindow().getGuiScale() == 3 && ((Number) field(screen, "headerY")).intValue() * 3 >= 48,
                    window(minecraft));
                if (!capture.take("cache-recovery-before", "Actual native Dex before the simulated disk fault; Bulbasaur and the visible Ivysaur control are READY in the approved derived fixture")) return false;
                disk = (PersistentSpriteCache) field(service, "cache");
                evidence.require("cache-recovery-persistent-store-present", disk != null && service.metrics().persistentCacheAvailable(), "Existing product-owned store, never a replacement store");
                cacheDirectory = validatedDirectory(minecraft);
                targetKey = key(targetHandle);
                controlKey = key(controlHandle);
                evidence.require("cache-recovery-distinct-native-keys", !targetKey.equals(controlKey), Map.of("target", targetKey, "control", controlKey));
                beforeFiles = snapshot();
                before = service.metrics();
                diskBefore = disk.stats();
                joinedConnection = minecraft.getConnection();
                selectedPacks = List.copyOf(minecraft.getResourcePackRepository().getSelectedIds());
                activePacks = minecraft.getResourceManager().listPacks().map(pack -> pack.packId()).toList();
                report.put("before", Map.of("metrics", before, "disk", diskBefore, "files", beforeFiles,
                    "target_envelope", envelope(readEntry(targetKey), targetKey), "control_envelope", envelope(readEntry(controlKey), controlKey),
                    "selected_packs", selectedPacks, "active_packs", activePacks, "window", window(minecraft)));
                evidence.require("cache-recovery-valid-starting-envelopes", valid(readEntry(targetKey), targetKey) && valid(readEntry(controlKey), controlKey), "Both real cache entries have valid envelope checksums before fault injection");
                advance();
            }
            case 1 -> {
                if (!input(minecraft, "close-before-reload", "click", () -> target(close(minecraft)))) return false;
                requireWorld(minecraft);
                evidence.require("cache-recovery-native-close-before-fault", true,
                    "Actual mouse Close returned to the existing joined world before the bounded fault and native reload");
                advance();
            }
            case 2 -> {
                requireWorld(minecraft);
                if (!quiet()) throw new IllegalStateException("Portrait work resumed before the bounded single-file fault");
                injectFault();
                advance();
            }
            case 3 -> {
                // Reading an acknowledgment is safe even if F3+T has already raised an overlay.
                if (!input(minecraft, "resource-reload", "reload", () -> worldTarget(minecraft))) return false;
                advance();
            }
            case 4 -> {
                var metrics = service.metrics();
                if (metrics.generation() <= before.generation() || minecraft.getOverlay() != null || service.isPaused()
                    || !reloadCaptureComplete) return false;
                evidence.require("cache-recovery-real-reload-observed", !reloadOverlays.isEmpty() && reloadCaptureComplete,
                    Map.of("overlays", reloadOverlays, "original_capture_completed", reloadCaptureComplete,
                        "generation_before", before.generation(), "generation_after", metrics.generation()));
                evidence.require("cache-recovery-pack-selection-preserved", selectedPacks.equals(List.copyOf(minecraft.getResourcePackRepository().getSelectedIds()))
                    && activePacks.equals(minecraft.getResourceManager().listPacks().map(pack -> pack.packId()).toList()),
                    "The unchanged approved resource stack survived the actual F3+T reload; no fallback pack removal");
                requireWorld(minecraft);
                evidence.require("cache-recovery-no-eager-work-during-reload", service.metrics().rendered() == before.rendered()
                    && disk.stats().writes() == diskBefore.writes(),
                    "No model render or cache write occurred while Dex was closed for the real reload");
                quietTicks = 0;
                advance();
            }
            case 5 -> {
                if (!input(minecraft, "reopen-after-reload", "reopen", () -> worldTarget(minecraft))) return false;
                screen(minecraft);
                evidence.require("cache-recovery-native-keybind-reopened-dex", true,
                    "Actual Ctrl+J from the joined world opened the packaged Dex again after resource reload");
                advance();
            }
            case 6 -> {
                screen(minecraft);
                Object targetHandle = handle(TARGET), controlHandle = handle(CONTROL);
                if (missing(targetHandle) || missing(controlHandle)) throw new IllegalStateException("Native portrait remained missing after the actual reload");
                if (!ready(targetHandle) || !ready(controlHandle) || !quiet()) { quietTicks = 0; return false; }
                if (++quietTicks < 20) return false;
                if (!recoveryValidated) {
                    validateRecovery(minecraft, targetHandle, controlHandle);
                    recoveryValidated = true;
                }
                if (!capture.take("cache-recovery-restored", "Actual post-F3+T Dex: damaged Bulbasaur cache entry was detected and rendered once; untouched Ivysaur was a disk hit. These are real pixels after a clearly labeled simulated disk fault")) return false;
                advance();
            }
            case 7 -> {
                if (!input(minecraft, "close-after-recovery", "click", () -> target(close(minecraft)))) return false;
                requireWorld(minecraft);
                evidence.require("cache-recovery-native-close-after-recovery", true,
                    "Actual mouse Close returned to the existing joined world after recovery");
                evidence.require("cache-recovery-four-native-actions", inputs.size() == 4, inputs.size());
                report.put("completed_native_inputs", inputs.size());
                report.put("status", "passed");
                return true;
            }
            default -> throw new IllegalStateException("Unknown cache-recovery step " + step);
        }
        return false;
    }

    void observeFrame(Minecraft minecraft) {
        if (step < 3 || step > 4 || service == null) return;
        if (service.isPaused()) pauseObserved = true;
        report.put("reload_pause_observed", pauseObserved);
        if (minecraft.getOverlay() != null) {
            if (reloadOverlays.size() < 8) reloadOverlays.add(minecraft.getOverlay().getClass().getName());
        }
        if (!reloadOverlays.isEmpty() && !reloadCaptureComplete
            && capture.take("cache-recovery-loading", "Actual resource-loading overlay after native F3+T for the single-entry recovery case; no generated or reconstructed image")) reloadCaptureComplete = true;
    }

    private void injectFault() throws Exception {
        byte[] original = readEntry(targetKey);
        if (!sha(original).equals(beforeFiles.get(targetKey + ".udx")) || !valid(original, targetKey))
            throw new IOException("Target changed after the original stable cache snapshot");
        byte[] corrupted = original.clone();
        corrupted[CHECKSUM_OFFSET] ^= 1; // One checksum byte only; PNG payload and cache key remain untouched.
        Path target = cacheDirectory.resolve(targetKey + ".udx");
        Path temporary = Files.createTempFile(cacheDirectory, ".probe-single-checksum-", ".tmp");
        try {
            Files.write(temporary, corrupted, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temporary); }
        var after = snapshot();
        List<String> changed = beforeFiles.keySet().stream().filter(name -> !beforeFiles.get(name).equals(after.get(name))).toList();
        evidence.require("cache-recovery-exactly-one-owned-file-faulted", beforeFiles.keySet().equals(after.keySet())
            && changed.equals(List.of(targetKey + ".udx")) && Arrays.equals(readEntry(targetKey), corrupted), changed);
        evidence.require("cache-recovery-fault-is-checksum-only", !valid(corrupted, targetKey)
            && Arrays.equals(Arrays.copyOfRange(original, HEADER_BYTES, original.length), Arrays.copyOfRange(corrupted, HEADER_BYTES, corrupted.length)),
            "Only byte52 in the envelope checksum changed; the native PNG and key were not modified");
        var fault = new LinkedHashMap<String, Object>();
        fault.put("schema", 1); fault.put("status", "injected"); fault.put("fault_kind", "single-checksum-byte");
        fault.put("simulated", true); fault.put("owned_relative_path", "cache/unyieldingdex/v1/" + targetKey + ".udx");
        fault.put("offset", CHECKSUM_OFFSET); fault.put("bytes_changed", 1); fault.put("before_sha256", sha(original));
        fault.put("faulted_sha256", sha(corrupted)); fault.put("bytes", corrupted.length);
        fault.put("untouched_entries", beforeFiles.size() - 1); fault.put("product_sha256", ProductionProbe.PRODUCT_SHA);
        fault.put("pid", ProcessHandle.current().pid()); fault.put("run_id", System.getenv("GITHUB_RUN_ID"));
        fault.put("commit", System.getenv("GITHUB_SHA"));
        fault.put("scope", "CI-only fault injection into one completed owned entry in the exact disposable client. No user files, legacy caches or asset files touched; this JSON is fault evidence, not a screenshot of corruption.");
        report.put("fault", fault);
        evidence.write("production-cache-recovery-fault.json", fault);
        faultReceiptDigest = ProbeEvidence.sha256(evidence.artifact("production-cache-recovery-fault.json"));
        evidence.checkpoint("single-cache-checksum-fault-injected");
    }

    private void validateRecovery(Minecraft minecraft, Object targetHandle, Object controlHandle) throws Exception {
        var after = service.metrics();
        var diskAfter = disk.stats();
        var afterFiles = snapshot();
        evidence.require("cache-recovery-original-store-retained", field(service, "cache") == disk, "Counters refer to the same product-owned persistent store");
        evidence.require("cache-recovery-unchanged-asset-keys", key(targetHandle).equals(targetKey) && key(controlHandle).equals(controlKey),
            "The resource assets were unchanged; repaired target and untouched control kept their exact keys");
        evidence.require("cache-recovery-one-corruption-detected", diskAfter.corruptEntries() - diskBefore.corruptEntries() == 1,
            Map.of("before", diskBefore.corruptEntries(), "after", diskAfter.corruptEntries()));
        evidence.require("cache-recovery-one-native-render", after.rendered() - before.rendered() == 1,
            Map.of("before", before.rendered(), "after", after.rendered()));
        evidence.require("cache-recovery-one-replacement-write", diskAfter.writes() - diskBefore.writes() == 1,
            Map.of("before", diskBefore.writes(), "after", diskAfter.writes()));
        evidence.require("cache-recovery-target-rebuilt-control-disk-hit", Boolean.FALSE.equals(field(targetHandle, "diskHit"))
            && Boolean.TRUE.equals(field(controlHandle, "diskHit")) && after.diskHits() > before.diskHits(),
            Map.of("target_disk_hit", field(targetHandle, "diskHit"), "control_disk_hit", field(controlHandle, "diskHit"),
                "disk_hit_delta", after.diskHits() - before.diskHits()));
        evidence.require("cache-recovery-only-target-content-replaced", beforeFiles.keySet().equals(afterFiles.keySet())
            && beforeFiles.entrySet().stream().allMatch(entry -> entry.getKey().equals(targetKey + ".udx") || entry.getValue().equals(afterFiles.get(entry.getKey()))),
            "All other owned cache-file contents remain byte-identical; no new roster entries or bulk purge");
        evidence.require("cache-recovery-valid-repaired-envelope", valid(readEntry(targetKey), targetKey), envelope(readEntry(targetKey), targetKey));
        evidence.require("cache-recovery-no-new-missing-art", after.missing() == before.missing(), Map.of("before", before.missing(), "after", after.missing()));
        var body = ClientData.report(TARGET);
        evidence.require("cache-recovery-native-visibility-retained", "HIDDEN".equals(body.status()), body.note());
        report.put("after", Map.of("metrics", after, "disk", diskAfter, "files", afterFiles,
            "target_envelope", envelope(readEntry(targetKey), targetKey), "control_envelope", envelope(readEntry(controlKey), controlKey),
            "spawn_status", body.status(), "spawn_note", body.note(), "window", window(minecraft)));
        report.put("delta", Map.of("corrupt_entries", diskAfter.corruptEntries() - diskBefore.corruptEntries(),
            "renders", after.rendered() - before.rendered(), "writes", diskAfter.writes() - diskBefore.writes(),
            "disk_hits", after.diskHits() - before.diskHits(), "unchanged_other_cache_files", beforeFiles.size() - 1));
    }

    private Path validatedDirectory(Minecraft minecraft) throws IOException {
        if (!"true".equals(System.getenv("GITHUB_ACTIONS")) || !"github-hosted".equals(System.getenv("RUNNER_ENVIRONMENT"))
            || !"WeepingAngeIs/zUnyielding-Dex".equals(System.getenv("GITHUB_REPOSITORY"))
            || !"refs/heads/work/unyielding-dex-0.1.0".equals(System.getenv("GITHUB_REF")))
            throw new IOException("Fault injection is restricted to the approved hosted fixture");
        Path game = minecraft.gameDirectory.toPath().toAbsolutePath().normalize();
        if (!game.equals(evidence.productJar.getParent().getParent()) || !game.getFileName().toString().equals("run-production-client"))
            throw new IOException("Unexpected disposable client path");
        Path expected = game.resolve("cache/unyieldingdex/v1");
        for (Path path = expected; path != null; path = path.getParent()) if (Files.isSymbolicLink(path)) throw new IOException("Symlinked cache ancestor");
        if (!Files.isDirectory(expected, LinkOption.NOFOLLOW_LINKS) || !((Path) field(service, "directory")).toAbsolutePath().normalize().equals(expected))
            throw new IOException("Product store is outside the exact owned disposable cache");
        return expected.toRealPath();
    }

    private Map<String, String> snapshot() throws IOException {
        Map<String, String> result = new TreeMap<>();
        try (var paths = Files.newDirectoryStream(cacheDirectory, "*.udx")) {
            for (Path path : paths) {
                String name = path.getFileName().toString();
                if (!name.matches("[0-9a-f]{64}\\.udx") || result.size() >= 64) throw new IOException("Unreviewed cache inventory");
                result.put(name, sha(readEntry(name.substring(0, 64))));
            }
        }
        return result;
    }

    private byte[] readEntry(String key) throws IOException {
        if (!key.matches("[0-9a-f]{64}")) throw new IOException("Invalid cache-key filename");
        Path path = cacheDirectory.resolve(key + ".udx");
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > MAX_ENTRY_BYTES)
            throw new IOException("Cache entry is not a bounded regular owned file");
        byte[] bytes = Files.readAllBytes(path);
        if (bytes.length < HEADER_BYTES + 8 || bytes.length > MAX_ENTRY_BYTES) throw new IOException("Invalid cache entry bound");
        return bytes;
    }

    private static Map<String, Object> envelope(byte[] bytes, String key) {
        return Map.of("bytes", bytes.length, "sha256", sha(bytes), "valid", valid(bytes, key), "key", key,
            "png_payload_bytes", bytes.length - HEADER_BYTES,
            "png_payload_sha256", sha(Arrays.copyOfRange(bytes, HEADER_BYTES, bytes.length)));
    }

    private static boolean valid(byte[] bytes, String key) {
        if (bytes.length < HEADER_BYTES + 8 || !Arrays.equals(Arrays.copyOfRange(bytes, 0, 8), MAGIC)) return false;
        ByteBuffer input = ByteBuffer.wrap(bytes);
        if (input.getInt(8) != 1 || !HexFormat.of().formatHex(Arrays.copyOfRange(bytes, 12, 44)).equals(key)
            || input.getLong(44) != bytes.length - HEADER_BYTES
            || !Arrays.equals(Arrays.copyOfRange(bytes, HEADER_BYTES, HEADER_BYTES + 8), PNG)) return false;
        return MessageDigest.isEqual(Arrays.copyOfRange(bytes, CHECKSUM_OFFSET, HEADER_BYTES),
            digest(Arrays.copyOfRange(bytes, HEADER_BYTES, bytes.length)));
    }

    private boolean quiet() {
        var worker = (ThreadPoolExecutor) field(service, "worker");
        return service.metrics().queued() == 0 && worker.getActiveCount() == 0 && worker.getQueue().isEmpty()
            && ((ArrayDeque<?>) field(service, "preparations")).isEmpty() && ((ArrayDeque<?>) field(service, "captures")).isEmpty();
    }

    private Object handle(String id) {
        var handles = (Map<?, ?>) field(service, "handles");
        return handles.entrySet().stream().filter(entry -> entry.getKey() instanceof PortraitRequest request
            && request.speciesId().equals(id) && !request.shiny()).map(Map.Entry::getValue).findFirst().orElse(null);
    }
    private static boolean ready(Object handle) { return handle != null && field(handle, "status") == PortraitService.Status.READY; }
    private static boolean missing(Object handle) { return handle != null && field(handle, "status") == PortraitService.Status.MISSING; }
    private static String key(Object handle) { return ((CacheKey) field(handle, "key")).digest(); }
    private static Object field(Object object, String name) {
        try { var field = object.getClass().getDeclaredField(name); if (!field.trySetAccessible()) throw new IllegalAccessException(name); return field.get(object); }
        catch (ReflectiveOperationException failure) { throw new IllegalStateException("Read-only product observation failed: " + name, failure); }
    }
    private static List<String> visibleSpecies(DexScreen screen) {
        return screen.children().stream().filter(child -> child.getClass().getName().equals("dev.anya.unyieldingdex.client.DexScreen$Row"))
            .map(child -> ((DexData.SpeciesEntry) field(child, "entry")).id()).toList();
    }
    private static DexScreen screen(Minecraft minecraft) {
        if (!(minecraft.screen instanceof DexScreen screen) || minecraft.getOverlay() != null) throw new IllegalStateException("Native Dex is not unobscured");
        return screen;
    }
    private static void requireWorld(Minecraft minecraft) {
        if (minecraft.screen != null || minecraft.getOverlay() != null || minecraft.player == null
            || minecraft.level == null || minecraft.getConnection() == null || minecraft.hasSingleplayerServer()
            || minecraft.getConnection().getConnection().isMemoryConnection())
            throw new IllegalStateException("Actual unobscured dedicated-server world is not ready for the fixed native key input");
    }
    private static Map<String, Object> worldTarget(Minecraft minecraft) {
        requireWorld(minecraft);
        var window = minecraft.getWindow();
        return Map.of("x", window.getGuiScaledWidth() / 2 - 1, "y", window.getGuiScaledHeight() / 2 - 1,
            "width", 2, "height", 2, "label", "Joined world; keyboard only", "visible", true, "active", true);
    }
    private static Button close(Minecraft minecraft) {
        return screen(minecraft).children().stream().filter(Button.class::isInstance).map(Button.class::cast)
            .filter(button -> button.visible && button.active && button.getMessage().getString().equals("Close")).findFirst().orElseThrow();
    }
    private static Map<String, Object> target(AbstractWidget widget) {
        return Map.of("x", widget.getX(), "y", widget.getY(), "width", widget.getWidth(), "height", widget.getHeight(),
            "label", widget.getMessage().getString(), "visible", widget.visible, "active", widget.active);
    }
    private static Map<String, Object> window(Minecraft minecraft) {
        var window = minecraft.getWindow();
        return Map.of("physical_width", window.getWidth(), "physical_height", window.getHeight(),
            "logical_width", window.getGuiScaledWidth(), "logical_height", window.getGuiScaledHeight(),
            "configured_gui_scale", minecraft.options.guiScale().get(), "actual_gui_scale", window.getGuiScale());
    }

    private boolean input(Minecraft minecraft, String name, String operation, Supplier<Map<String, Object>> target) throws IOException {
        if (acknowledged) return ++acknowledgedTicks >= 3 && System.nanoTime() - acknowledgedAt >= 500_000_000L;
        if (pendingId == 0) {
            pendingId = ++sequence;
            if (pendingId > 4) throw new IllegalStateException("Recovery native-input bound exceeded");
            boolean worldKeys = operation.equals("reload") || operation.equals("reopen");
            if (worldKeys) requireWorld(minecraft);
            Map<String, Object> request = new LinkedHashMap<>();
            request.put("schema", 1); request.put("status", "ready"); request.put("passed", true);
            request.put("product_sha256", ProductionProbe.PRODUCT_SHA); request.put("commit", System.getenv("GITHUB_SHA"));
            request.put("run_id", System.getenv("GITHUB_RUN_ID")); request.put("pid", ProcessHandle.current().pid());
            request.put("request_id", pendingId); request.put("name", "cache-recovery-" + name);
            request.put("profile", "cache-recovery");
            request.put("screen", worldKeys ? "none" : screen(minecraft).getClass().getName());
            request.put("world_ready", worldKeys);
            request.put("window", window(minecraft)); request.put("operation", operation); request.put("target", target.get());
            request.put("text", ""); request.put("wheel", 0); request.put("shift", false);
            if (worldKeys) {
                request.put("fault_receipt_sha256", faultReceiptDigest);
                request.put("native_observation_id", NativeKeyObservations.begin(evidence, minecraft,
                    "cache-recovery-" + name, operation.equals("reload")));
            }
            evidence.write("production-client-ui-request.json", request);
            requestDigest = ProbeEvidence.sha256(evidence.artifact("production-client-ui-request.json"));
            requestedAt = System.nanoTime();
            evidence.checkpoint("native-ui-" + request.get("name"));
            return false;
        }
        var ack = evidence.readSignal("production-client-ui-input.json");
        if (ack == null || !ack.has("request_id") || ack.get("request_id").getAsInt() != pendingId) {
            if (System.nanoTime() - requestedAt > 20_000_000_000L) throw new IllegalStateException("Native recovery input was not acknowledged");
            return false;
        }
        boolean targetVerified = operation.equals("click")
            ? ack.has("pointer_at_target_verified") && ack.get("pointer_at_target_verified").getAsBoolean()
            : ack.has("fixed_keys") && ack.getAsJsonArray("fixed_keys").size() == 2
                && ack.getAsJsonArray("fixed_keys").get(0).getAsString().equals(operation.equals("reload") ? "F3" : "Control_L")
                && ack.getAsJsonArray("fixed_keys").get(1).getAsString().equals(operation.equals("reload") ? "t" : "j")
                && ack.has("client_chord_observation") && ack.getAsJsonObject("client_chord_observation").get("effect_observed").getAsBoolean();
        evidence.require("cache-recovery-native-input-" + pendingId, ack.get("events_sent").getAsBoolean()
            && ack.get("focus_verified").getAsBoolean() && targetVerified
            && ack.get("owner_pid").getAsLong() == ProcessHandle.current().pid()
            && ack.get("request_sha256").getAsString().equals(requestDigest) && ack.get("elapsed_seconds").getAsDouble() < 20,
            ack);
        inputs.add(Map.of("request_id", pendingId, "name", name, "acknowledgment", ack));
        acknowledged = true; acknowledgedAt = System.nanoTime(); acknowledgedTicks = 0;
        return false;
    }
    private void advance() { step++; pendingId = 0; acknowledged = false; }
    private static byte[] digest(byte[] bytes) {
        try { return MessageDigest.getInstance("SHA-256").digest(bytes); }
        catch (java.security.NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
    private static String sha(byte[] bytes) { return HexFormat.of().formatHex(digest(bytes)); }
}
