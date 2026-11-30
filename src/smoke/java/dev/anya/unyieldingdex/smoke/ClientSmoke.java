package dev.anya.unyieldingdex.smoke;

import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.platform.NativeImage;
import dev.anya.unyieldingdex.api.map.MapIconAdapter;
import dev.anya.unyieldingdex.api.map.MapVisibilityPolicy;
import dev.anya.unyieldingdex.client.ClientData;
import dev.anya.unyieldingdex.client.ClientRuntime;
import dev.anya.unyieldingdex.client.DexScreen;
import dev.anya.unyieldingdex.client.portrait.PortraitRequest;
import dev.anya.unyieldingdex.client.portrait.PortraitService;
import dev.anya.unyieldingdex.data.CobblemonData;
import dev.anya.unyieldingdex.data.DexData;
import dev.anya.unyieldingdex.data.client.ClientProgress;
import dev.anya.unyieldingdex.network.DexNetwork;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

/**
 * CI-only state machine, enabled explicitly by a system property. It quickjoins the
 * disposable local CI server supplied by the launcher. No external server or user
 * installation is contacted. Timings describe this baseline fixture, not a full pack.
 */
@EventBusSubscriber(modid = SmokeMod.ID, value = Dist.CLIENT)
public final class ClientSmoke {
    private enum Stage { WAIT_JOIN, FIRST_OPEN, SMALL_GUI, RESTORE_GUI, NETWORK_SEEN, NETWORK_HIDDEN, NETWORK_BIOME, VARIANTS, WARM_OPEN, RELOAD, FINISH, DONE }
    private static final boolean ENABLED = Boolean.getBoolean("unyieldingdex.smoke.client");
    private static final String PHASE = System.getProperty("unyieldingdex.smoke.phase", "cold").equals("warm") ? "warm" : "cold";
    private static final long TIMEOUT_NANOS = 240_000_000_000L;
    private static final Map<String, Object> REPORT = new LinkedHashMap<>();
    private static final List<Map<String, Object>> CHECKS = new ArrayList<>();
    private static final Map<Stage, FrameIntervals> FRAME_INTERVALS = new LinkedHashMap<>();
    private static Stage stage = Stage.WAIT_JOIN;
    private static long firstTick;
    private static long stageStart;
    private static long lastFrame;
    private static int stageTicks;
    private static int stableTicks;
    private static String screenshotPending;
    private static PortraitRequest normal, shiny, alolan, missing;
    private static long rendersBeforeReopen, rendersBeforeReload, diskBeforeReload, generationBeforeReload;
    private static CompletableFuture<Void> reload;
    private static int smallResizeTick = -1, restoreResizeTick = -1;

    private ClientSmoke() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || stage == Stage.DONE) return;
        Minecraft minecraft = Minecraft.getInstance();
        long now = System.nanoTime();
        if (firstTick == 0) {
            firstTick = stageStart = now;
            REPORT.put("fixture", "baseline-neoforge-cobblemon-client");
            REPORT.put("phase", PHASE);
            REPORT.put("time", Instant.now().toString());
            REPORT.put("checks", CHECKS);
            REPORT.put("scope", "Real GPU/client and local dedicated server with Cobblemon and one original synthetic data fixture; not the full Unyielding pack.");
            REPORT.put("frame_interval_scope", "Wall-clock intervals between rendered frames, including vsync, tick work and resource waits; not isolated GPU times. Per-stage p95 uses at most the first 8192 samples; count, mean and maximum include every observed interval.");
            REPORT.put("fixture_seed_scope", "Before opening, this fixture waits for deliberately seeded native SEEN/OWNED records. First observed native sync and seeded-progress confirmation are reported separately.");
        }
        if (now - stageStart > TIMEOUT_NANOS) {
            check("stage-timeout", false, "Timed out in " + stage + "; screen="
                + (minecraft.screen == null ? "none" : minecraft.screen.getClass().getName()));
            finish();
            return;
        }
        stageTicks++;
        try {
            switch (stage) {
                case WAIT_JOIN -> waitForJoin(minecraft, now);
                case FIRST_OPEN -> firstOpen();
                case SMALL_GUI -> smallGui(minecraft);
                case RESTORE_GUI -> restoreGui(minecraft);
                case NETWORK_SEEN -> networkSeen();
                case NETWORK_HIDDEN -> networkHidden();
                case NETWORK_BIOME -> networkBiome();
                case VARIANTS -> variants();
                case WARM_OPEN -> warmOpen(minecraft);
                case RELOAD -> resourceReload(minecraft);
                case FINISH -> { if (screenshotPending == null && stageTicks > 5) finish(); }
                case DONE -> { }
            }
        } catch (Throwable failure) {
            REPORT.put("failure", failure.getClass().getName() + ": " + failure.getMessage());
            failure.printStackTrace();
            check("uncaught-client-fixture-error", false, failure.toString());
            finish();
        }
    }

    private static void waitForJoin(Minecraft minecraft, long now) {
        if (minecraft.player == null || minecraft.level == null || minecraft.getOverlay() != null
            || !ClientProgress.isSynchronized()) return;
        REPORT.putIfAbsent("first_observed_native_full_sync_ms", (now - firstTick) / 1_000_000.0);
        if (ClientProgress.read("cobblemon:bulbasaur") != DexData.Progress.SEEN
            || ClientProgress.read("cobblemon:eevee") != DexData.Progress.CAUGHT
            || ClientProgress.read("cobblemon:vulpix") != DexData.Progress.UNSEEN) return;
        REPORT.put("seeded_native_progress_confirmed_ms", (now - firstTick) / 1_000_000.0);
        REPORT.put("join_and_native_sync_from_first_client_tick_ms", (now - firstTick) / 1_000_000.0);
        check("native-pokedex-full-sync", ClientProgress.isSynchronized(), "Observed completed native Cobblemon progress sync");
        check("native-seen-owned-sync", ClientProgress.read("cobblemon:bulbasaur") == DexData.Progress.SEEN
            && ClientProgress.read("cobblemon:eevee") == DexData.Progress.CAUGHT
            && ClientProgress.read("cobblemon:vulpix") == DexData.Progress.UNSEEN,
            "Received native Bulbasaur SEEN, Eevee OWNED→CAUGHT and Vulpix UNREGISTERED→UNSEEN from the dedicated fixture");
        check("optional-server-channel", ClientData.supported(), "Dedicated fixture negotiated optional Unyielding Dex channel");
        var service = ClientRuntime.portraits();
        var idle = service.metrics();
        REPORT.put("join_idle", idle);
        check("no-eager-portrait-generation-on-join", idle.rendered() == 0 && idle.requests() == 0 && idle.queued() == 0,
            "No portrait request, capture or queue work before opening the Dex");
        var catalog = CobblemonData.catalog();
        var bulbasaur = find(catalog, "cobblemon:bulbasaur");
        var vulpix = find(catalog, "cobblemon:vulpix");
        var custom = find(catalog, "unyieldingdex_smoke:cache_testmon");
        check("modded-species-and-form", custom.forms().stream().anyMatch(form -> form.name().equals("Smoke")
            && form.types().contains("ghost")), "Server-synchronized synthetic custom namespace and form");
        var ordinary = bulbasaur.forms().getFirst();
        var alolanForm = vulpix.forms().stream().filter(form -> form.name().equalsIgnoreCase("alolan")).findFirst().orElseThrow();
        normal = new PortraitRequest(bulbasaur.id(), ordinary.name(), ordinary.aspects(), false);
        shiny = new PortraitRequest(bulbasaur.id(), ordinary.name(), ordinary.aspects(), true);
        alolan = new PortraitRequest(vulpix.id(), alolanForm.name(), alolanForm.aspects(), false);
        missing = new PortraitRequest(custom.id(), "Smoke", List.of("smoke"), false);
        long openStart = System.nanoTime();
        ClientRuntime.open();
        REPORT.put("first_dex_open_call_ms", (System.nanoTime() - openStart) / 1_000_000.0);
        check("dex-screen-opened", minecraft.screen instanceof DexScreen, "Real client screen initialized");
        move(Stage.FIRST_OPEN);
    }

    private static void firstOpen() {
        var service = ClientRuntime.portraits();
        service.status(normal);
        var metrics = service.metrics();
        if (!settled(metrics)) return;
        REPORT.put("first_visible_page_ready_ms", (System.nanoTime() - stageStart) / 1_000_000.0);
        REPORT.put("first_open", metrics);
        check("visible-page-ready", metrics.resident() > 0 && service.status(normal) == PortraitService.Status.READY,
            "Visible native portraits reached READY; queue drained");
        check("bounded-visible-work", metrics.resident() <= 13 && metrics.rendered() <= 13,
            "At most the visible page and selection were generated, never the full roster");
        if (PHASE.equals("warm")) {
            check("restart-disk-cache-hit", metrics.diskHits() > 0 && metrics.rendered() == 0,
                "New JVM and new server join reused persisted portraits without model captures");
        } else {
            check("cold-on-demand-artwork", metrics.rendered() + metrics.installedSprites() > 0,
                "Cold run generated or reused installed artwork only after demand");
        }
        screenshotPending = "smoke-dex-" + PHASE + ".png";
        move(Stage.SMALL_GUI);
    }

    private static void smallGui(Minecraft minecraft) {
        if (screenshotPending != null) return;
        if (smallResizeTick < 0) {
            minecraft.getWindow().setWindowed(960, 720);
            minecraft.options.guiScale().set(3);
            minecraft.resizeDisplay();
            smallResizeTick = stageTicks;
            return;
        }
        var window = minecraft.getWindow();
        boolean desiredSize = window.getGuiScaledWidth() == 320 && window.getGuiScaledHeight() == 240;
        // Allow actual GLFW framebuffer callbacks and Screen.resize to settle.
        if (stageTicks - smallResizeTick < 8 || (!desiredSize && stageTicks - smallResizeTick < 60)) return;
        var screen = minecraft.screen;
        REPORT.put("small_gui", Map.of("framebuffer_width", window.getWidth(), "framebuffer_height", window.getHeight(),
            "gui_scale_setting", minecraft.options.guiScale().get(), "logical_width", window.getGuiScaledWidth(),
            "logical_height", window.getGuiScaledHeight(), "native_window_resize", true));
        check("small-gui-native-320x240", desiredSize && screen instanceof DexScreen
            && screen.width == 320 && screen.height == 240,
            "Actual 960×720 window at GUI scale3 must yield a 320×240 Dex screen");
        List<AbstractWidget> widgets = new ArrayList<>();
        if (screen != null) {
            for (var child : screen.children()) if (child instanceof AbstractWidget widget && widget.visible) widgets.add(widget);
        }
        List<Map<String, Object>> bounds = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        for (AbstractWidget widget : widgets) {
            bounds.add(Map.of("label", widget.getMessage().getString(), "x", widget.getX(), "y", widget.getY(),
                "width", widget.getWidth(), "height", widget.getHeight()));
            if (screen == null || widget.getX() < 0 || widget.getY() < 0 || widget.getWidth() < 0 || widget.getHeight() < 0
                || widget.getX() + widget.getWidth() > screen.width || widget.getY() + widget.getHeight() > screen.height) {
                failures.add("Outside screen: " + widget.getMessage().getString());
            }
        }
        for (int i = 0; i < widgets.size(); i++) {
            var a = widgets.get(i);
            for (int j = i + 1; j < widgets.size(); j++) {
                var b = widgets.get(j);
                if (a.getX() < b.getX() + b.getWidth() && a.getX() + a.getWidth() > b.getX()
                    && a.getY() < b.getY() + b.getHeight() && a.getY() + a.getHeight() > b.getY()) {
                    failures.add("Overlap: " + a.getMessage().getString() + " / " + b.getMessage().getString());
                }
            }
        }
        REPORT.put("small_gui_widget_bounds", bounds);
        REPORT.put("small_gui_widget_issues", failures);
        check("small-gui-controls-within-bounds-no-overlap", !widgets.isEmpty() && failures.isEmpty(),
            "All visible interactive widgets fit the native resized screen without positive-area overlap");
        screenshotPending = "smoke-dex-small-" + PHASE + ".png";
        move(Stage.RESTORE_GUI);
    }

    private static void restoreGui(Minecraft minecraft) {
        if (screenshotPending != null) return;
        if (restoreResizeTick < 0) {
            minecraft.getWindow().setWindowed(1000, 700);
            minecraft.options.guiScale().set(2);
            minecraft.resizeDisplay();
            restoreResizeTick = stageTicks;
            return;
        }
        var window = minecraft.getWindow();
        boolean desiredSize = window.getGuiScaledWidth() == 500 && window.getGuiScaledHeight() == 350;
        if (stageTicks - restoreResizeTick < 8 || (!desiredSize && stageTicks - restoreResizeTick < 60)) return;
        if (!settled(ClientRuntime.portraits().metrics())) return;
        check("normal-gui-restored", desiredSize && minecraft.screen instanceof DexScreen
            && minecraft.screen.width == 500 && minecraft.screen.height == 350,
            "Restored actual 1000×700 window at GUI scale2 before remaining verification");
        move(Stage.NETWORK_SEEN);
    }

    private static void networkSeen() {
        DexNetwork.Body body = ClientData.report("cobblemon:bulbasaur");
        if (!terminal(body)) return;
        REPORT.put("network_seen_reply", body);
        check("network-seen-native-spawn-report", body.status().equals("OK") && body.report() != null
            && body.report().source() == DexData.Source.NATIVE
            && body.report().speciesId().equals("cobblemon:bulbasaur") && !body.report().rules().isEmpty(),
            "Actual optional protocol disclosed native loaded conditions for a natively seen species");
        move(Stage.NETWORK_HIDDEN);
    }

    private static void networkHidden() {
        DexNetwork.Body body = ClientData.report("cobblemon:vulpix");
        if (!terminal(body)) return;
        REPORT.put("network_unseen_reply", body);
        check("network-unseen-spawn-report-hidden", body.status().equals("HIDDEN") && body.report() == null,
            "Actual server visibility policy withheld conditions for natively unseen Vulpix");
        ClientData.filterBiome("jungle");
        move(Stage.NETWORK_BIOME);
    }

    private static void networkBiome() {
        DexNetwork.Body body = ClientData.biomeBody();
        if (!terminal(body)) return;
        REPORT.put("network_biome_reply", body);
        check("network-biome-matches-respect-native-visibility", body.status().equals("OK")
            && body.speciesIds().contains("cobblemon:bulbasaur")
            && !body.speciesIds().contains("cobblemon:vulpix")
            && body.speciesIds().stream().allMatch(id -> ClientProgress.read(id).seen()),
            "Actual jungle biome response includes seen Bulbasaur and contains only natively seen/owned species");
        ClientData.filterBiome("");
        move(Stage.VARIANTS);
    }

    private static boolean terminal(DexNetwork.Body body) {
        if (body == null) return false;
        return !body.status().equals("UNKNOWN") || body.note() == null || !body.note().startsWith("Loading");
    }

    private static void variants() {
        var service = ClientRuntime.portraits();
        var normalState = service.status(normal);
        var shinyState = service.status(shiny);
        var alolanState = service.status(alolan);
        var missingState = service.status(missing);
        if (normalState == PortraitService.Status.LOADING || shinyState == PortraitService.Status.LOADING
            || alolanState == PortraitService.Status.LOADING || missingState == PortraitService.Status.LOADING
            || !settled(service.metrics()) || screenshotPending != null) return;
        check("normal-shiny-and-alolan-art", normalState == PortraitService.Status.READY
            && shinyState == PortraitService.Status.READY && alolanState == PortraitService.Status.READY,
            "Per-form and shiny native models reached READY");
        check("missing-modded-artwork-placeholder", missingState == PortraitService.Status.MISSING,
            "Synthetic custom form has no artwork and resolves to the explicit placeholder state");
        REPORT.put("variants", service.metrics());
        if (PHASE.equals("warm")) check("restart-variant-cache-hits", service.metrics().rendered() == 0,
            "Previously requested normal/form/shiny variants require no new model captures after restart");
        exerciseOptionalMapApi(service);
        var beforePause = service.metrics();
        service.setPaused(true);
        service.status(new PortraitRequest("cobblemon:charizard", "Normal", List.of(), false));
        check("pause-prevents-new-queue-work", service.metrics().queued() == beforePause.queued(),
            "Paused service does not enqueue an unrequested portrait");
        service.setPaused(false);
        rendersBeforeReopen = service.metrics().rendered();
        Minecraft.getInstance().setScreen(null);
        long start = System.nanoTime();
        ClientRuntime.open();
        REPORT.put("warm_dex_reopen_call_ms", (System.nanoTime() - start) / 1_000_000.0);
        move(Stage.WARM_OPEN);
    }

    private static void warmOpen(Minecraft minecraft) {
        var service = ClientRuntime.portraits();
        if (!settled(service.metrics())) return;
        check("same-session-reopen-cache-hit", service.metrics().rendered() == rendersBeforeReopen
            && service.metrics().memoryHits() > 0, "Closing and reopening reused ready textures");
        REPORT.put("warm_reopen", service.metrics());
        rendersBeforeReload = service.metrics().rendered();
        diskBeforeReload = service.metrics().diskHits();
        generationBeforeReload = service.metrics().generation();
        // Queue a not-yet-captured request immediately before a real resource reload.
        service.status(new PortraitRequest("cobblemon:pikachu", "Normal", List.of(), false));
        reload = minecraft.reloadResourcePacks();
        move(Stage.RELOAD);
    }

    private static void resourceReload(Minecraft minecraft) {
        if (reload == null || !reload.isDone() || minecraft.getOverlay() != null) return;
        reload.join();
        var service = ClientRuntime.portraits();
        service.status(normal);
        if (!settled(service.metrics())) return;
        var metrics = service.metrics();
        check("reload-cancels-old-generation", metrics.generation() > generationBeforeReload && metrics.queued() == 0,
            "Native resource reload advanced the cancellation generation and drained obsolete work");
        check("unchanged-reload-reuses-disk", metrics.diskHits() > diskBeforeReload
            && metrics.rendered() == rendersBeforeReload, "Unchanged assets reused versioned disk entries after textures were released");
        check("cache-storage-available", metrics.persistentCacheAvailable(), "The fixture could persist its portrait entries");
        REPORT.put("reload", metrics);
        REPORT.put("resource_reload_and_page_ready_ms", (System.nanoTime() - stageStart) / 1_000_000.0);
        screenshotPending = "smoke-dex-reloaded-" + PHASE + ".png";
        move(Stage.FINISH);
    }

    private static void exerciseOptionalMapApi(PortraitService service) {
        long before = service.metrics().requests();
        var denied = candidate(MapVisibilityPolicy.Evidence.DENIED, MapVisibilityPolicy.Evidence.ALLOWED, 4);
        var unknown = candidate(MapVisibilityPolicy.Evidence.UNKNOWN, MapVisibilityPolicy.Evidence.ALLOWED, 4);
        var unseen = candidate(MapVisibilityPolicy.Evidence.ALLOWED, MapVisibilityPolicy.Evidence.DENIED, 4);
        var far = candidate(MapVisibilityPolicy.Evidence.ALLOWED, MapVisibilityPolicy.Evidence.ALLOWED, 4097);
        check("optional-map-default-deny", service.mapIcon(denied).isEmpty() && service.mapIcon(unknown).isEmpty()
            && service.mapIcon(unseen).isEmpty() && service.mapIcon(far).isEmpty()
            && service.metrics().requests() == before,
            "Synthetic denied, unknown, unseen and out-of-range candidates neither expose icons nor queue work");
        long captures = service.metrics().rendered();
        var allowed = service.mapIcon(candidate(MapVisibilityPolicy.Evidence.ALLOWED, MapVisibilityPolicy.Evidence.ALLOWED, 4));
        check("optional-map-shares-cache", allowed.isPresent() && service.metrics().rendered() == captures,
            "Synthetic authorized adapter call reused the same ready Dex texture; no concrete map-mod integration is implied");
    }

    private static MapIconAdapter.Candidate candidate(MapVisibilityPolicy.Evidence permission,
                                                     MapVisibilityPolicy.Evidence seen, double distanceSquared) {
        return new MapIconAdapter.Candidate(new UUID(0, 1), normal.speciesId(), normal.form(), normal.aspects(), normal.shiny(),
            new MapVisibilityPolicy.Context(permission, seen, true, true, "minecraft:overworld", "minecraft:overworld",
                distanceSquared, 64, 100, 10));
    }

    @SubscribeEvent
    public static void screenshot(RenderFrameEvent.Post event) {
        if (!ENABLED || stage == Stage.DONE) return;
        long now = System.nanoTime();
        if (firstTick != 0 && lastFrame != 0) {
            FRAME_INTERVALS.computeIfAbsent(stage, unused -> new FrameIntervals()).accept(now - lastFrame);
        }
        lastFrame = now;
        if (screenshotPending == null) return;
        String filename = screenshotPending;
        screenshotPending = null;
        try (NativeImage image = Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())) {
            image.writeToFile(Path.of(filename));
            check("screenshot-" + filename, true, "Captured actual rendered client UI");
        } catch (Exception failure) {
            check("screenshot-" + filename, false, failure.toString());
        }
    }

    private static boolean settled(PortraitService.Metrics metrics) {
        if (stageTicks < 20 || metrics.queued() != 0 || metrics.resident() == 0) {
            stableTicks = 0;
            return false;
        }
        return ++stableTicks >= 8;
    }

    private static DexData.SpeciesEntry find(List<DexData.SpeciesEntry> catalog, String id) {
        return catalog.stream().filter(entry -> entry.id().equals(id)).findFirst().orElseThrow();
    }

    private static void move(Stage next) {
        stage = next;
        stageStart = System.nanoTime();
        stageTicks = stableTicks = 0;
    }

    private static void check(String id, boolean passed, String detail) {
        CHECKS.add(Map.of("id", id, "passed", passed, "detail", detail));
    }

    private static void finish() {
        if (stage == Stage.DONE) return;
        stage = Stage.DONE;
        REPORT.put("passed", !CHECKS.isEmpty() && CHECKS.stream().allMatch(check -> Boolean.TRUE.equals(check.get("passed"))));
        REPORT.put("elapsed_from_first_client_tick_ms", (System.nanoTime() - firstTick) / 1_000_000.0);
        Map<String, Object> frameReports = new LinkedHashMap<>();
        FRAME_INTERVALS.forEach((key, intervals) -> frameReports.put(key.name().toLowerCase(java.util.Locale.ROOT), intervals.report()));
        REPORT.put("frame_intervals_by_stage", frameReports);
        try {
            Files.writeString(Path.of("smoke-client-" + PHASE + ".json"),
                new GsonBuilder().setPrettyPrinting().create().toJson(REPORT));
            System.out.println("UNYIELDING_DEX_CLIENT_SMOKE " + PHASE + " " + REPORT.get("passed"));
        } catch (Exception failure) {
            failure.printStackTrace();
        }
        Minecraft.getInstance().stop();
    }

    /** Bounded trace; maxima and aggregate counts retain every interval, including long stalls. */
    private static final class FrameIntervals {
        private final List<Double> samples = new ArrayList<>();
        private long count, totalNanos, maximumNanos, over50ms, over100ms;

        void accept(long nanos) {
            if (nanos <= 0) return;
            count++;
            totalNanos += nanos;
            maximumNanos = Math.max(maximumNanos, nanos);
            if (nanos > 50_000_000) over50ms++;
            if (nanos > 100_000_000) over100ms++;
            if (samples.size() < 8192) samples.add(nanos / 1_000_000.0);
        }

        Map<String, Object> report() {
            List<Double> ordered = new ArrayList<>(samples);
            ordered.sort(Comparator.naturalOrder());
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("interval_count", count);
            result.put("sample_count", samples.size());
            result.put("samples_truncated", count > samples.size());
            result.put("p95_ms", ordered.isEmpty() ? 0 : ordered.get(Math.max(0, (int) Math.ceil(ordered.size() * .95) - 1)));
            result.put("max_ms", maximumNanos / 1_000_000.0);
            result.put("mean_ms", count == 0 ? 0 : totalNanos / 1_000_000.0 / count);
            result.put("over_50_ms", over50ms);
            result.put("over_100_ms", over100ms);
            result.put("samples_ms", List.copyOf(samples));
            return result;
        }
    }
}
