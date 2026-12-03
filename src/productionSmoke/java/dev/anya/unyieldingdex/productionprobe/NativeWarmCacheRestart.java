package dev.anya.unyieldingdex.productionprobe;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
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
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadPoolExecutor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;

/** Read-only cache observations around two real client JVMs; never seeds the product store. */
final class NativeWarmCacheRestart {
    private static final String TARGET = "cobblemon:bulbasaur";
    private static final int HEADER_BYTES = 84, MAX_ENTRY_BYTES = 1048660;
    private static final byte[] MAGIC = {'U', 'D', 'X', 'S', 'P', 'R', '0', '1'};
    private static final byte[] PNG = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
    private final ProbeEvidence evidence;
    private final NativeDexInteractions.Capture capture;
    private final String phase = ProductionProbe.warmCacheRestartPhase();
    private final Map<String, Object> report = new LinkedHashMap<>();
    private int step, quietTicks, settledTicks;
    private boolean closeSent, closeAcknowledged, inspected;
    private long closeStarted, acknowledgedAt;
    private String requestDigest;
    private Object connection;

    NativeWarmCacheRestart(ProbeEvidence evidence, NativeDexInteractions.Capture capture) {
        this.evidence = evidence;
        this.capture = capture;
        if (!List.of("seed", "warm").contains(phase)) throw new IllegalStateException("Unknown restart phase");
        report.put("schema", 1); report.put("phase", phase); report.put("status", "running");
        report.put("product_sha256", ProductionProbe.PRODUCT_SHA);
        report.put("run_id", System.getenv("GITHUB_RUN_ID")); report.put("commit", System.getenv("GITHUB_SHA"));
        report.put("pid", ProcessHandle.current().pid());
        report.put("scope", "One existing visible Bulbasaur entry across a clean client JVM restart. Native Ctrl+J opens the unchanged packaged Dex; native mouse Close returns to the world. Product cache/handle/counter observations are read-only. No fault, reload, direct cache read API, fabricated texture, counter mutation or full-roster request.");
        report.put("incidental_rows", "The product may request other rows visible on its first page; those are recorded, not artificially suppressed.");
        evidence.report.put("warm_cache_restart", report);
    }

    boolean poll(Minecraft minecraft) throws Exception {
        if (connection == null) connection = minecraft.getConnection();
        if (minecraft.getConnection() != connection || minecraft.level == null)
            throw new IllegalStateException("Restart phase lost its joined TCP world");
        if (step == 0) {
            if (!(minecraft.screen instanceof DexScreen screen) || minecraft.getOverlay() != null) return false;
            var service = ClientRuntime.portraits();
            Object handle = handle(service);
            if (handle != null && field(handle, "status") == PortraitService.Status.MISSING)
                throw new IllegalStateException("Native target artwork is missing");
            if (handle == null || field(handle, "status") != PortraitService.Status.READY || !quiet(service)) {
                quietTicks = 0; return false;
            }
            if (++quietTicks < 20) return false;
            if (!inspected) {
                inspect(minecraft, screen, service, handle);
                inspected = true;
            }
            if (!capture.take("warm-cache-" + phase + "-model", phase.equals("seed")
                ? "Seed client JVM: actual native Bulbasaur rendered into the product-owned disk cache, before normal shutdown; no synthetic cache entry"
                : "New client JVM with the same disposable client directory: actual Bulbasaur texture READY from its retained disk entry; per-handle disk-hit and zero rerender evidence recorded separately")) return false;
            report.put("screenshot", "production-warm-cache-" + phase + "-model.png");
            evidence.write("production-cache-restart-" + phase + ".json", report);
            step = 1;
            return false;
        }
        if (!close(minecraft)) return false;
        evidence.require("restart-" + phase + "-native-close", minecraft.screen == null
            && minecraft.getConnection() == connection && !minecraft.hasSingleplayerServer(),
            "Actual native mouse Close returned to this phase's joined dedicated-server world");
        report.put("status", "passed");
        report.put("normal_shutdown", "The probe next calls Minecraft.stop(), the normal game shutdown path. The external launcher must independently observe exit code0 before a restart can pass; no termination signal is accepted as clean exit.");
        evidence.write("production-cache-restart-" + phase + ".json", report);
        return true;
    }

    private void inspect(Minecraft minecraft, DexScreen screen, PortraitService service, Object handle) throws Exception {
        evidence.require("restart-" + phase + "-existing-target-selected", ((DexData.SpeciesEntry) field(screen, "selected")).id().equals(TARGET)
            && Boolean.FALSE.equals(field(screen, "shiny")) && ((Number) field(screen, "formIndex")).intValue() == 0,
            "Existing native Bulbasaur, default form, non-shiny; no synthetic catalog or selection writes");
        var disk = (PersistentSpriteCache) field(service, "cache");
        evidence.require("restart-" + phase + "-persistent-store", disk != null && service.metrics().persistentCacheAvailable(),
            "Actual packaged persistent cache is available");
        Path game = minecraft.gameDirectory.toPath().toAbsolutePath().normalize();
        Path directory = game.resolve("cache/unyieldingdex/v1");
        if (!game.equals(evidence.productJar.getParent().getParent())
            || !((Path) field(service, "directory")).toAbsolutePath().normalize().equals(directory))
            throw new IOException("Unexpected cache owner directory");
        for (Path p = directory; p != null; p = p.getParent())
            if (Files.isSymbolicLink(p)) throw new IOException("Symlinked cache ancestor");
        String key = ((CacheKey) field(handle, "key")).digest();
        if (!key.matches("[0-9a-f]{64}")) throw new IOException("Unexpected cache key");
        Path entry = directory.resolve(key + ".udx");
        if (!Files.isRegularFile(entry, LinkOption.NOFOLLOW_LINKS) || Files.size(entry) > MAX_ENTRY_BYTES)
            throw new IOException("Missing or oversized native cache entry");
        byte[] bytes = Files.readAllBytes(entry);
        evidence.require("restart-" + phase + "-valid-owned-envelope", valid(bytes, key),
            "Read-only inspection of product-written version/key/PNG/checksum; cache payload is never uploaded");
        String entrySha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        var selected = List.copyOf(minecraft.getResourcePackRepository().getSelectedIds());
        var active = minecraft.getResourceManager().listPacks().map(pack -> pack.packId()).toList();
        var metrics = service.metrics(); var stats = disk.stats();
        boolean diskHit = Boolean.TRUE.equals(field(handle, "diskHit"));
        report.put("target", Map.of("species", TARGET, "key", key, "entry_bytes", bytes.length,
            "entry_sha256", entrySha, "disk_hit", diskHit, "status", "READY"));
        report.put("metrics", metrics); report.put("disk", stats);
        report.put("selected_resource_packs", selected); report.put("active_resource_packs", active);
        report.put("cache_directory", "run-production-client/cache/unyieldingdex/v1");
        report.put("window", window(minecraft));
        report.put("spawn_status", ClientData.report(TARGET).status());
        if (phase.equals("seed")) {
            evidence.require("restart-seed-native-render-and-write", !diskHit && metrics.rendered() > 0
                && metrics.diskHits() == 0 && stats.writes() > 0 && stats.hits() == 0,
                Map.of("metrics", metrics, "disk", stats, "target_disk_hit", diskHit));
        } else {
            JsonObject seed = evidence.readSignal("production-cache-restart-seed-proof.json");
            JsonObject exit = evidence.readSignal("production-cache-restart-clean-exit.json");
            if (seed == null || exit == null) throw new IOException("Missing prior JVM proof or clean-exit receipt");
            evidence.require("restart-warm-distinct-clean-client-jvm", seed.get("status").getAsString().equals("passed")
                && seed.get("phase").getAsString().equals("seed")
                && seed.get("product_sha256").getAsString().equals(ProductionProbe.PRODUCT_SHA)
                && seed.get("run_id").getAsString().equals(System.getenv("GITHUB_RUN_ID"))
                && seed.get("commit").getAsString().equals(System.getenv("GITHUB_SHA"))
                && seed.get("pid").getAsLong() != ProcessHandle.current().pid()
                && exit.get("seed_pid").getAsLong() == seed.get("pid").getAsLong()
                && exit.get("seed_proof_sha256").getAsString().equals(ProbeEvidence.sha256(evidence.artifact("production-cache-restart-seed-proof.json")))
                && exit.get("product_sha256").getAsString().equals(ProductionProbe.PRODUCT_SHA)
                && exit.get("normal_exit_observed").getAsBoolean() && exit.get("exit_code").getAsInt() == 0
                && exit.get("termination_signal_sent").getAsBoolean() == false,
                Map.of("seed_pid", seed.get("pid"), "current_pid", ProcessHandle.current().pid(), "clean_exit", exit));
            JsonObject original = seed.getAsJsonObject("target");
            evidence.require("restart-warm-same-key-and-file", key.equals(original.get("key").getAsString())
                && entrySha.equals(original.get("entry_sha256").getAsString())
                && bytes.length == original.get("entry_bytes").getAsInt(), report.get("target"));
            evidence.require("restart-warm-unchanged-resource-stack", new Gson().toJsonTree(selected).equals(seed.get("selected_resource_packs"))
                && new Gson().toJsonTree(active).equals(seed.get("active_resource_packs")),
                "Actual selected and active pack stacks match the first client JVM");
            evidence.require("restart-warm-target-actually-read-from-disk", diskHit && metrics.diskHits() > 0 && stats.hits() > 0,
                Map.of("target_disk_hit", diskHit, "metrics", metrics, "disk", stats));
            evidence.require("restart-warm-no-rerender-rewrite-or-corruption", metrics.rendered() == 0
                && stats.writes() == 0 && stats.corruptEntries() == 0 && metrics.missing() == 0,
                Map.of("metrics", metrics, "disk", stats));
            report.put("seed_proof_sha256", ProbeEvidence.sha256(evidence.artifact("production-cache-restart-seed-proof.json")));
            report.put("clean_exit_receipt", exit);
        }
    }

    private boolean close(Minecraft minecraft) throws IOException {
        if (closeAcknowledged) return ++settledTicks >= 3 && System.nanoTime() - acknowledgedAt >= 500_000_000L;
        if (!closeSent) {
            if (!(minecraft.screen instanceof DexScreen screen)) throw new IllegalStateException("Dex missing before native Close");
            Button button = screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.visible && b.active && b.getMessage().getString().equals("Close")).findFirst().orElseThrow();
            var request = new LinkedHashMap<String, Object>();
            request.put("schema", 1); request.put("status", "ready"); request.put("passed", true);
            request.put("pid", ProcessHandle.current().pid()); request.put("request_id", 1);
            request.put("product_sha256", ProductionProbe.PRODUCT_SHA);
            request.put("run_id", System.getenv("GITHUB_RUN_ID")); request.put("commit", System.getenv("GITHUB_SHA"));
            request.put("name", "warm-cache-" + phase + "-close"); request.put("operation", "click");
            request.put("screen", screen.getClass().getName()); request.put("window", window(minecraft));
            request.put("target", Map.of("x", button.getX(), "y", button.getY(), "width", button.getWidth(),
                "height", button.getHeight(), "visible", true, "active", true, "label", button.getMessage().getString()));
            request.put("text", ""); request.put("wheel", 0); request.put("shift", false);
            evidence.write("production-client-ui-request.json", request);
            requestDigest = ProbeEvidence.sha256(evidence.artifact("production-client-ui-request.json"));
            closeSent = true; closeStarted = System.nanoTime();
            return false;
        }
        var ack = evidence.readSignal("production-client-ui-input.json");
        if (ack == null || !ack.has("request_id") || ack.get("request_id").getAsInt() != 1) {
            if (System.nanoTime() - closeStarted > 20_000_000_000L) throw new IOException("Native Close acknowledgment missing");
            return false;
        }
        evidence.require("restart-" + phase + "-native-close-input", ack.get("events_sent").getAsBoolean()
            && ack.get("focus_verified").getAsBoolean() && ack.get("pointer_at_target_verified").getAsBoolean()
            && ack.get("owner_pid").getAsLong() == ProcessHandle.current().pid()
            && ack.get("request_sha256").getAsString().equals(requestDigest)
            && ack.get("product_sha256").getAsString().equals(ProductionProbe.PRODUCT_SHA)
            && ack.get("run_id").getAsString().equals(System.getenv("GITHUB_RUN_ID"))
            && ack.get("commit").getAsString().equals(System.getenv("GITHUB_SHA")), ack);
        report.put("native_close_acknowledgment", ack);
        closeAcknowledged = true; acknowledgedAt = System.nanoTime();
        return false;
    }

    private static Object handle(PortraitService service) {
        return ((Map<?, ?>) field(service, "handles")).entrySet().stream().filter(e -> e.getKey() instanceof PortraitRequest r
            && r.speciesId().equals(TARGET) && !r.shiny()).map(Map.Entry::getValue).findFirst().orElse(null);
    }
    private static boolean quiet(PortraitService service) {
        var worker = (ThreadPoolExecutor) field(service, "worker");
        return service.metrics().queued() == 0 && worker.getActiveCount() == 0 && worker.getQueue().isEmpty()
            && ((ArrayDeque<?>) field(service, "preparations")).isEmpty() && ((ArrayDeque<?>) field(service, "captures")).isEmpty();
    }
    private static Object field(Object object, String name) {
        try { var f = object.getClass().getDeclaredField(name); if (!f.trySetAccessible()) throw new IllegalAccessException(name); return f.get(object); }
        catch (ReflectiveOperationException failure) { throw new IllegalStateException("Read-only cache observation failed: " + name, failure); }
    }
    private static boolean valid(byte[] bytes, String key) throws Exception {
        if (bytes.length < HEADER_BYTES + 8 || !Arrays.equals(Arrays.copyOfRange(bytes, 0, 8), MAGIC)) return false;
        ByteBuffer b = ByteBuffer.wrap(bytes);
        return b.getInt(8) == 1 && HexFormat.of().formatHex(Arrays.copyOfRange(bytes, 12, 44)).equals(key)
            && b.getLong(44) == bytes.length - HEADER_BYTES
            && Arrays.equals(Arrays.copyOfRange(bytes, HEADER_BYTES, HEADER_BYTES + 8), PNG)
            && MessageDigest.isEqual(Arrays.copyOfRange(bytes, 52, HEADER_BYTES),
                MessageDigest.getInstance("SHA-256").digest(Arrays.copyOfRange(bytes, HEADER_BYTES, bytes.length)));
    }
    private static Map<String, Object> window(Minecraft minecraft) {
        var w = minecraft.getWindow();
        return Map.of("physical_width", w.getWidth(), "physical_height", w.getHeight(),
            "logical_width", w.getGuiScaledWidth(), "logical_height", w.getGuiScaledHeight(),
            "configured_gui_scale", minecraft.options.guiScale().get(), "actual_gui_scale", w.getGuiScale());
    }
}
