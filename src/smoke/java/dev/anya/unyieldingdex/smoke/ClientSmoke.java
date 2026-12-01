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
import dev.anya.unyieldingdex.data.DexSearch;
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
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

/**
 * CI-only state machine, enabled explicitly by a system property. It quickjoins the
 * disposable local CI server supplied by the launcher. No external server or user
 * installation is contacted. Each report names its baseline/derived-pack scope.
 */
@EventBusSubscriber(modid = SmokeMod.ID, value = Dist.CLIENT)
public final class ClientSmoke {
    private enum Stage {
        WAIT_WORLD, WAIT_RESOURCES, WAIT_NATIVE_PROGRESS, NATIVE_ORIGIN_ONBOARDING, FIRST_OPEN, SMALL_GUI, RESTORE_GUI,
        NETWORK_SEEN, NETWORK_HIDDEN, NETWORK_BIOME,
        VARIANTS, COEXISTENCE_ART, UI_COEXISTENCE_ART, FULLPACK_ART, UI_FULLPACK_ART, FULLPACK_ART_REOPEN,
        UI_SHINY, UI_ALTERNATE, UI_MISSING, UI_MAP, UI_RESTORE, WARM_OPEN, RELOAD, FINISH, FAILURE_CAPTURE, DONE
    }
    private static final boolean ENABLED = Boolean.getBoolean("unyieldingdex.smoke.client");
    private static final String PHASE = switch (System.getProperty("unyieldingdex.smoke.phase", "cold")) {
        case "warm" -> "warm";
        case "coexistence" -> "coexistence";
        case "fullpack-cold" -> "fullpack-cold";
        case "fullpack-warm" -> "fullpack-warm";
        default -> "cold";
    };
    private static final boolean COLD = PHASE.equals("cold") || PHASE.endsWith("-cold");
    private static final boolean FULLPACK = Boolean.getBoolean("unyieldingdex.smoke.fullpack");
    private static final boolean INTEGRATED = FULLPACK && Boolean.getBoolean("unyieldingdex.smoke.integrated");
    private static final long TIMEOUT_NANOS = 240_000_000_000L;
    private static final Map<String, Object> REPORT = new LinkedHashMap<>();
    private static final List<Map<String, Object>> CHECKS = new ArrayList<>();
    private static final Map<Stage, FrameIntervals> FRAME_INTERVALS = new LinkedHashMap<>();
    private static final List<Map<String, Object>> READINESS_CHANGES = new ArrayList<>();
    private static Stage stage = Stage.WAIT_WORLD;
    private static long firstTick;
    private static long stageStart;
    private static long lastFrame;
    private static long worldObserved, nativeSyncObserved, lastMemorySample, peakObservedHeapUsed;
    private static Readiness readiness;
    private static int stageTicks;
    private static int stableTicks;
    private static String screenshotPending;
    private static String screenshotCompleted;
    private static String screenshotFailed;
    private static String failureScreenshot;
    private static Stage firstFailedStage;
    private static boolean failureCaptureAttempted;
    private static NativeOriginOnboarding originOnboarding;
    private static NativeLoadingWarning loadingWarning;
    private static boolean loadingWarningClockReset, loadingWarningRecorded;
    private static NativeWorldWarning worldWarning;
    private static boolean worldWarningClockReset, worldWarningRecorded;
    private static long nativeProgressReady;
    private static PortraitRequest normal, shiny, alolan, missing;
    private static long rendersBeforeReopen, rendersBeforeReload, diskBeforeReload, generationBeforeReload;
    private static CompletableFuture<Void> reload;
    private static int smallResizeTick = -1, restoreResizeTick = -1;
    private static int smallScaleTick = -1, restoreScaleTick = -1;
    private static Stage configuredUi;
    private static MapApiEvidenceScreen mapEvidence;
    private static long rendersBeforeMap;
    private static PortraitRequest coexistenceArt;
    private static PortraitService.Metrics beforeCoexistenceArt;
    private static int coexistencePeakQueued;
    private static FullpackProvenance fullpackProvenance;
    private static PortraitRequest fullpackArt;
    private static PortraitService.Metrics beforeFullpackArt, beforeFullpackArtReopen;
    private static int fullpackPeakQueued;

    private ClientSmoke() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || stage == Stage.DONE) return;
        Minecraft minecraft = Minecraft.getInstance();
        long now = System.nanoTime();
        if (firstTick == 0) {
            firstTick = stageStart = now;
            REPORT.put("fixture", FULLPACK ? "unyielding-derived-pack-client" : "baseline-neoforge-cobblemon-client");
            REPORT.put("phase", PHASE);
            REPORT.put("time", Instant.now().toString());
            REPORT.put("checks", CHECKS);
            REPORT.put("jvm_memory_initial", memorySnapshot(now));
            REPORT.put("readiness_changes", READINESS_CHANGES);
            REPORT.put("readiness_observation_scope", "Client-tick observations may lag server events or network callbacks while the render thread is busy. Player, level, resource overlay and native progress are observed independently. Reviewed pre-world loader and experimental-world warnings have separately recorded native continuations only if encountered; no screen is treated as a native-sync prerequisite.");
            REPORT.put("readiness_timeout_seconds", Map.of("world", FULLPACK ? 360 : 240,
                "resources", FULLPACK ? 300 : 240, "native_progress", 60, "other_stage", 240,
                "native_origin_onboarding", 120, "native_origin_helper", 60, "failure_capture", 10,
                "overall_scope", "The external CI process and suite watchdogs remain authoritative; the launcher records their configured bounds"));
            if (INTEGRATED) REPORT.put("native_loading_warning_helper_polling_budget_seconds", 30);
            if (INTEGRATED) REPORT.put("native_world_warning_helper_polling_budget_seconds", 30);
            if (FULLPACK) REPORT.put("actual_graphics_backend", Map.of(
                "version", String.valueOf(org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_VERSION)),
                "vendor", String.valueOf(org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_VENDOR)),
                "renderer", String.valueOf(org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_RENDERER)),
                "software_rendering_requested", "1".equals(System.getenv("LIBGL_ALWAYS_SOFTWARE")),
                "scope", "Actual initialized client OpenGL context; not the generic fallback text in a failed-window crash report"));
            REPORT.put("scope", INTEGRATED
                ? "Unyielding-derived client/integrated-world attempt after the separately checked dedicated bootstrap exited. Actual in-memory native data/UI/cache coverage, not broader remote-handshake parity or an exact user installation. Accompanying provenance lists every omission/substitution."
                : FULLPACK
                ? "Unyielding-derived pack attempt plus original synthetic smoke fixtures. Accompanying CI provenance lists the exact source version, installed files and omissions; complete full-pack parity is not asserted."
                : "Real GPU/client and local dedicated server with Cobblemon and one original synthetic data fixture; not the full Unyielding pack.");
            REPORT.put("requested_server_topology", INTEGRATED ? "Disposable integrated world unyielding-dex-ci; separate dedicated bootstrap must already be stopped" : "Disposable localhost dedicated server");
            REPORT.put("pack_provenance_reference", System.getProperty("unyieldingdex.smoke.provenance", "Accompanying CI artifact manifest"));
            REPORT.put("frame_interval_scope", "Wall-clock intervals between rendered frames, including vsync, tick work and resource waits; not isolated GPU times. Per-stage p95 uses at most the first 8192 samples; count, mean and maximum include every observed interval.");
            REPORT.put("fixture_seed_scope", "Before opening, this fixture waits for deliberately seeded native SEEN/OWNED records. First observed native sync and seeded-progress confirmation are reported separately.");
            REPORT.put("screenshot_scope", "Actual rendered framebuffer captures with no pixel alteration. During this CI-only UI fixture, Minecraft's native transient toast queue is cleared so first-run tutorial, chat-security and social notifications do not cover the Dex controls.");
            Map<String, String> loadedMods = new java.util.TreeMap<>();
            ModList.get().getMods().forEach(mod -> loadedMods.put(mod.getModId(), mod.getVersion().toString()));
            REPORT.put("loaded_mod_versions", loadedMods);
            if (FULLPACK) {
                long gateStart = System.nanoTime();
                try {
                    fullpackProvenance = FullpackProvenance.load();
                    boolean verified = fullpackProvenance.verifyMods("client", REPORT, CHECKS);
                    REPORT.put("fullpack_activation_gate_ms", (System.nanoTime() - gateStart) / 1_000_000.0);
                    if (!verified) { finish(); return; }
                } catch (Exception failure) {
                    REPORT.put("fullpack_activation_gate_ms", (System.nanoTime() - gateStart) / 1_000_000.0);
                    REPORT.put("failure", failure.getClass().getName() + ": " + failure.getMessage());
                    check("fullpack-provenance-inspection", false, failure.toString());
                    finish();
                    return;
                }
            }
            if (PHASE.equals("coexistence")) {
                boolean present = "2.32.18".equals(loadedMods.get("cobbledex_rei_emi_jei"))
                    && "0.1.0-beta.2".equals(loadedMods.get("cobbledex_sprite_optimizer"))
                    && "1.1.24+1.21.1+neoforge".equals(loadedMods.get("emi"));
                check("coexistence-mods-really-loaded", present,
                    "Runtime mod list must contain Cobbledex 2.32.18, optimizer 0.1.0-beta.2 and EMI 1.1.24+1.21.1+neoforge; complete exact versions recorded");
                if (!present) { finish(); return; }
            }
        }
        try {
            now = System.nanoTime();
            observeReadiness(minecraft, now);
            // A native warning can precede Quick Play and any player/level. Only
            // the exact reviewed warning may use its existing visible callback.
            if (stage == Stage.WAIT_WORLD && INTEGRATED && (readiness.overlayClear() || loadingWarning != null)
                && !continueNativeLoadingWarning(minecraft)) return;
            if (stage == Stage.WAIT_WORLD && INTEGRATED && (readiness.overlayClear() || worldWarning != null)
                && !continueNativeWorldWarning(minecraft)) return;
            // A newly observed world gets its resource-loading budget before any
            // old connection deadline is evaluated, even after a long blocked frame.
            if (stage == Stage.WAIT_WORLD && readiness.joined()) {
                REPORT.put("jvm_memory_world_joined", memorySnapshot(now));
                move(Stage.WAIT_RESOURCES);
            }
            if (stage == Stage.FAILURE_CAPTURE) {
                if (screenshotPending == null) complete();
                else if (now - stageStart > 10_000_000_000L) {
                    REPORT.put("failure_screenshot_status", "No rendered frame completed the requested capture within ten seconds");
                    check("failure-screenshot-timeout", false, "No original framebuffer was captured before the bounded failure-capture deadline");
                    screenshotPending = null;
                    complete();
                }
                return;
            }
            long timeout = stageTimeoutNanos();
            if (now - stageStart > timeout) {
                REPORT.put("timeout_stage", stage.name());
                REPORT.put("timeout_stage_elapsed_ms", (now - stageStart) / 1_000_000.0);
                REPORT.put("timeout_stage_budget_ms", timeout / 1_000_000.0);
                REPORT.put("timeout_predicates", readiness.snapshot(now));
                REPORT.put("jvm_memory_at_timeout", memorySnapshot(now));
                check("stage-timeout", false, "Timed out in " + stage + "; exact independently observed predicates and memory are recorded");
                finish();
                return;
            }
            stageTicks++;
            // This source set is excluded from the delivery JAR. Dismiss transient
            // first-run toasts through Minecraft itself, before a frame is drawn;
            // never alter a captured image or production notification behavior.
            if (!readinessStage()) minecraft.getToasts().clear();
            switch (stage) {
                case WAIT_WORLD -> { }
                case WAIT_RESOURCES -> waitForResources(minecraft, now);
                case WAIT_NATIVE_PROGRESS -> waitForNativeProgress(minecraft, now);
                case NATIVE_ORIGIN_ONBOARDING -> nativeOriginOnboarding(minecraft, now);
                case FIRST_OPEN -> firstOpen();
                case SMALL_GUI -> smallGui(minecraft);
                case RESTORE_GUI -> restoreGui(minecraft);
                case NETWORK_SEEN -> networkSeen();
                case NETWORK_HIDDEN -> networkHidden();
                case NETWORK_BIOME -> networkBiome();
                case VARIANTS -> variants();
                case COEXISTENCE_ART -> coexistenceArt();
                case UI_COEXISTENCE_ART -> uiEvidence(minecraft, coexistenceArt, "coexistence-new-art", Stage.UI_SHINY);
                case FULLPACK_ART -> fullpackArt();
                case UI_FULLPACK_ART -> uiEvidence(minecraft, fullpackArt, "pack-custom-form", Stage.FULLPACK_ART_REOPEN);
                case FULLPACK_ART_REOPEN -> fullpackArtReopen(minecraft);
                case UI_SHINY -> uiEvidence(minecraft, shiny, "shiny", Stage.UI_ALTERNATE);
                case UI_ALTERNATE -> uiEvidence(minecraft, alolan, "alternate", Stage.UI_MISSING);
                case UI_MISSING -> uiEvidence(minecraft, missing, "missing", Stage.UI_MAP);
                case UI_MAP -> mapEvidence(minecraft);
                case UI_RESTORE -> restoreEvidenceUi(minecraft);
                case WARM_OPEN -> warmOpen(minecraft);
                case RELOAD -> resourceReload(minecraft);
                case FINISH -> { if (screenshotPending == null && stageTicks > 5) finish(); }
                case FAILURE_CAPTURE, DONE -> { }
            }
        } catch (Throwable failure) {
            REPORT.put("failure", failure.getClass().getName() + ": " + failure.getMessage());
            failure.printStackTrace();
            check("uncaught-client-fixture-error", false, failure.toString());
            finish();
        }
    }

    private static boolean continueNativeLoadingWarning(Minecraft minecraft) {
        if (loadingWarning == null) {
            if (!NativeLoadingWarning.isLoadingScreen(minecraft.screen) || minecraft.getOverlay() != null) return true;
            Object identity = REPORT.get("fullpack_provenance");
            if (!(identity instanceof Map<?, ?> provenance) || !(provenance.get("sha256") instanceof String sha)) {
                check("native-loading-warning-continuation", false, "The warning has no previously verified client provenance identity");
                finish();
                return false;
            }
            loadingWarning = new NativeLoadingWarning(sha);
        }
        var result = loadingWarning.poll(minecraft, ClientSmoke::captureOnboarding);
        REPORT.put("native_loading_warning", result.evidence());
        if (result.failed()) {
            check("native-loading-warning-continuation", false, "The exact reviewed warning could not be continued safely; helper evidence records the failed predicate");
            finish();
            return false;
        }
        long callbackReturned = loadingWarning.callbackReturnedNanos();
        if (callbackReturned != 0 && !loadingWarningClockReset) {
            loadingWarningClockReset = true;
            REPORT.put("native_loading_warning_callback_returned_ms", (callbackReturned - firstTick) / 1_000_000.0);
            REPORT.put("world_wait_before_native_warning_continuation_ms", (callbackReturned - stageStart) / 1_000_000.0);
            move(Stage.WAIT_WORLD);
            REPORT.put("world_wait_clock_reset_after_native_warning_ms", (stageStart - firstTick) / 1_000_000.0);
            REPORT.put("world_wait_clock_reset_scope", "One reset after the reviewed native callback returned; external process/suite deadlines remain authoritative");
        }
        if (result.complete() && !loadingWarningRecorded) {
            loadingWarningRecorded = true;
            REPORT.put("native_loading_warning_continuation_observed_ms", (System.nanoTime() - firstTick) / 1_000_000.0);
            check("native-loading-warning-continuation", true,
                "Exactly one reviewed SHA-pinned warning was captured before invoking its visible native Proceed callback; the original startup task then left the warning screen");
        }
        return true;
    }

    private static boolean continueNativeWorldWarning(Minecraft minecraft) {
        if (worldWarning == null) {
            if (!NativeWorldWarning.isWorldWarningScreen(minecraft.screen) || minecraft.getOverlay() != null) return true;
            worldWarning = new NativeWorldWarning();
        }
        var result = worldWarning.poll(minecraft, ClientSmoke::captureOnboarding);
        REPORT.put("native_experimental_world_warning", result.evidence());
        if (result.failed()) {
            check("native-experimental-world-warning-continuation", false,
                "The observed world warning did not satisfy the reviewed disposable experimental-world/native-control predicates");
            finish();
            return false;
        }
        long callbackReturned = worldWarning.callbackReturnedNanos();
        if (callbackReturned != 0 && !worldWarningClockReset) {
            worldWarningClockReset = true;
            REPORT.put("native_world_warning_callback_returned_ms", (callbackReturned - firstTick) / 1_000_000.0);
            REPORT.put("world_wait_before_native_world_warning_continuation_ms", (callbackReturned - stageStart) / 1_000_000.0);
            move(Stage.WAIT_WORLD);
            REPORT.put("world_wait_clock_reset_after_native_world_warning_ms", (stageStart - firstTick) / 1_000_000.0);
            REPORT.put("native_world_warning_clock_reset_scope", "One reset after the encountered experimental-world warning's native callback returned; external process/suite deadlines remain authoritative");
        }
        if (result.complete() && !worldWarningRecorded) {
            worldWarningRecorded = true;
            REPORT.put("native_world_warning_continuation_observed_ms", (System.nanoTime() - firstTick) / 1_000_000.0);
            check("native-experimental-world-warning-continuation", true,
                "The actual reviewed experimental-world prompt was captured before its visible native Create Backup and Load callback; native screen transition observed, with world loading verified separately");
        }
        return true;
    }

    private static void waitForResources(Minecraft minecraft, long now) {
        if (!readiness.joined()) {
            check("world-retained-during-readiness", false, "The client lost its player or level after world connection");
            finish();
            return;
        }
        if (!readiness.overlayClear()) {
            stableTicks = 0;
            return;
        }
        if (++stableTicks < 5) return;
        if (INTEGRATED) {
            var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
            boolean actual = server != null && SmokeMod.isIntegratedFixtureServer(server);
            check("actual-disposable-integrated-server", actual,
                "Observed the explicitly guarded non-dedicated logical server in this client JVM");
            if (!actual) { finish(); return; }
            REPORT.put("actual_server_class", server.getClass().getName());
        }
        if (FULLPACK && !fullpackProvenance.verifyClientResources("joined",
            minecraft.getResourceManager().listPacks().map(pack -> pack.packId()).toList(), REPORT, CHECKS)) {
            finish();
            return;
        }
        REPORT.put("joined_resources_ready_ms", (now - firstTick) / 1_000_000.0);
        REPORT.put("joined_resources_ready_after_world_observed_ms", (now - worldObserved) / 1_000_000.0);
        REPORT.put("jvm_memory_resources_ready", memorySnapshot(now));
        move(Stage.WAIT_NATIVE_PROGRESS);
    }

    private static void waitForNativeProgress(Minecraft minecraft, long now) {
        if (!readiness.joined()) {
            check("world-retained-during-readiness", false, "The client lost its player or level while waiting for native progress");
            finish();
            return;
        }
        if (!readiness.overlayClear() || !readiness.seeded()) return;
        if (INTEGRATED) {
            long seed = SeedNativeProgress.integratedSeedCompletedNanos();
            if (seed == 0) return;
            REPORT.put("current_phase_integrated_seed_completed_ms", (seed - firstTick) / 1_000_000.0);
        }
        nativeProgressReady = now;
        REPORT.put("native_progress_ready_ms", (now - firstTick) / 1_000_000.0);
        REPORT.put("native_progress_wait_after_resources_ms", (now - stageStart) / 1_000_000.0);
        REPORT.put("jvm_memory_native_progress_ready", memorySnapshot(now));
        REPORT.put("join_and_native_sync_from_first_client_tick_ms", (now - firstTick) / 1_000_000.0);
        check("native-pokedex-full-sync", ClientProgress.isSynchronized(), "Observed completed native Cobblemon progress sync");
        check("native-seen-owned-sync", ClientProgress.read("cobblemon:bulbasaur") == DexData.Progress.SEEN
            && ClientProgress.read("cobblemon:eevee") == DexData.Progress.CAUGHT
            && ClientProgress.read("cobblemon:vulpix") == DexData.Progress.UNSEEN,
            "Received native Bulbasaur SEEN, Eevee OWNED→CAUGHT and Vulpix UNREGISTERED→UNSEEN from the "
                + (INTEGRATED ? "integrated fixture" : "dedicated fixture"));
        check("optional-server-channel", ClientData.supported(), INTEGRATED
            ? "Optional Unyielding Dex channel available on the actual integrated connection; remote handshake parity is not asserted"
            : "Dedicated fixture negotiated optional Unyielding Dex channel");
        if (FULLPACK) {
            originOnboarding = new NativeOriginOnboarding();
            move(Stage.NATIVE_ORIGIN_ONBOARDING);
            return;
        }
        openDexAfterReadiness(minecraft);
    }

    private static void nativeOriginOnboarding(Minecraft minecraft, long now) {
        if (!readiness.joined()) {
            check("world-retained-during-onboarding", false, "The client lost its player or level during native origin onboarding");
            finish();
            return;
        }
        if (!readiness.overlayClear()) return;
        var result = originOnboarding.poll(minecraft, ClientSmoke::captureOnboarding);
        REPORT.put("native_origin_onboarding", result.evidence());
        if (result.failed()) {
            check("native-origin-onboarding", false, "Native onboarding could not be verified; exact helper evidence is recorded");
            finish();
            return;
        }
        if (!result.complete()) return;
        REPORT.put("native_origin_onboarding_ms", (now - stageStart) / 1_000_000.0);
        check("native-origin-onboarding", true, "Completed the optional native onboarding path through visible controls and its authoritative completion state: " + result.status());
        openDexAfterReadiness(minecraft);
    }

    private static boolean captureOnboarding(String label) {
        String filename = "smoke-" + label + "-" + PHASE + ".png";
        if (filename.equals(screenshotFailed)) throw new IllegalStateException("Native onboarding framebuffer capture failed: " + filename);
        if (filename.equals(screenshotCompleted)) return true;
        if (screenshotPending == null) screenshotPending = filename;
        return false;
    }

    private static void openDexAfterReadiness(Minecraft minecraft) {
        REPORT.put("ready_for_first_dex_open_ms", (System.nanoTime() - firstTick) / 1_000_000.0);
        REPORT.put("onboarding_and_wait_after_native_progress_ready_ms",
            (System.nanoTime() - nativeProgressReady) / 1_000_000.0);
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
        REPORT.put("vulpix_loaded_forms", vulpix.forms());
        // Cobblemon 1.8.4's native data calls the form Alola and its aspect alolan.
        // Select from loaded semantics so labels/local naming do not control the fixture.
        var iceForms = vulpix.forms().stream().filter(form -> form.types().contains("ice")
            && form.aspects().contains("alolan")).sorted(Comparator.comparingInt(form -> form.aspects().size())).toList();
        if (iceForms.isEmpty()) throw new IllegalStateException("No loaded Vulpix ice form with the native alolan aspect: " + vulpix.forms());
        var alolanForm = iceForms.getFirst();
        REPORT.put("selected_alternate_form", Map.of("species", vulpix.id(), "form", alolanForm,
            "selection_basis", "Loaded ice type and native alolan aspect, least additional aspects", "candidate_count", iceForms.size()));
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

    private static boolean readinessStage() {
        return stage == Stage.WAIT_WORLD || stage == Stage.WAIT_RESOURCES || stage == Stage.WAIT_NATIVE_PROGRESS
            || stage == Stage.NATIVE_ORIGIN_ONBOARDING;
    }

    private static long stageTimeoutNanos() {
        return switch (stage) {
            case WAIT_WORLD -> FULLPACK ? 360_000_000_000L : TIMEOUT_NANOS;
            case WAIT_RESOURCES -> FULLPACK ? 300_000_000_000L : TIMEOUT_NANOS;
            case WAIT_NATIVE_PROGRESS -> 60_000_000_000L;
            case NATIVE_ORIGIN_ONBOARDING -> 120_000_000_000L;
            default -> TIMEOUT_NANOS;
        };
    }

    private static void observeReadiness(Minecraft minecraft, long now) {
        Readiness observed = new Readiness(minecraft.player != null, minecraft.level != null,
            minecraft.getOverlay() == null ? "none" : minecraft.getOverlay().getClass().getName(),
            minecraft.screen == null ? "none" : minecraft.screen.getClass().getName(),
            ClientProgress.isSynchronized(), ClientProgress.read("cobblemon:bulbasaur"),
            ClientProgress.read("cobblemon:eevee"), ClientProgress.read("cobblemon:vulpix"));
        double elapsed = (now - firstTick) / 1_000_000.0;
        if (observed.playerPresent()) REPORT.putIfAbsent("first_observed_player_ms", elapsed);
        if (observed.levelPresent()) REPORT.putIfAbsent("first_observed_level_ms", elapsed);
        if (observed.joined()) {
            if (worldObserved == 0) worldObserved = now;
            REPORT.putIfAbsent("first_observed_world_join_ms", elapsed);
            if (observed.overlayClear()) REPORT.putIfAbsent("first_observed_joined_overlay_clear_ms", elapsed);
        }
        if (!observed.overlayClear()) REPORT.putIfAbsent("first_observed_resource_overlay_ms", elapsed);
        if (observed.nativeSynchronized()) {
            if (nativeSyncObserved == 0) nativeSyncObserved = now;
            REPORT.putIfAbsent("first_observed_native_full_sync_ms", elapsed);
        }
        if (worldObserved != 0 && nativeSyncObserved != 0) {
            REPORT.putIfAbsent("native_sync_observed_relative_to_world_join_ms",
                (nativeSyncObserved - worldObserved) / 1_000_000.0);
        }
        if (observed.seeded()) {
            REPORT.putIfAbsent("first_observed_native_fixture_values_ms", elapsed);
            if (!INTEGRATED || SeedNativeProgress.integratedSeedCompletedNanos() != 0)
                REPORT.putIfAbsent("seeded_native_progress_confirmed_ms", elapsed);
        }
        boolean changed = !observed.equals(readiness);
        readiness = observed;
        if (changed) {
            if (READINESS_CHANGES.size() < 64) READINESS_CHANGES.add(observed.snapshot(now));
            else REPORT.put("readiness_changes_truncated", true);
        }
        if (changed || now - lastMemorySample >= 1_000_000_000L) {
            REPORT.put("last_readiness_observation", observed.snapshot(now));
            REPORT.put("jvm_memory_latest", memorySnapshot(now));
            lastMemorySample = now;
        }
    }

    private record Readiness(boolean playerPresent, boolean levelPresent, String overlayClass, String screenClass,
                             boolean nativeSynchronized, DexData.Progress bulbasaur,
                             DexData.Progress eevee, DexData.Progress vulpix) {
        boolean joined() { return playerPresent && levelPresent; }
        boolean overlayClear() { return overlayClass.equals("none"); }
        boolean seeded() {
            return nativeSynchronized && bulbasaur == DexData.Progress.SEEN
                && eevee == DexData.Progress.CAUGHT && vulpix == DexData.Progress.UNSEEN;
        }

        Map<String, Object> snapshot(long now) {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("stage", stage.name());
            result.put("elapsed_from_first_client_tick_ms", (now - firstTick) / 1_000_000.0);
            result.put("player_present", playerPresent);
            result.put("level_present", levelPresent);
            result.put("overlay_clear", overlayClear());
            result.put("overlay_class", overlayClass);
            result.put("screen_class", screenClass);
            result.put("native_synchronized", nativeSynchronized);
            result.put("bulbasaur", bulbasaur.name());
            result.put("eevee", eevee.name());
            result.put("vulpix", vulpix.name());
            result.put("seeded_progress_matches", seeded());
            return result;
        }
    }

    private static Map<String, Object> memorySnapshot(long now) {
        Runtime runtime = Runtime.getRuntime();
        long total = runtime.totalMemory(), free = runtime.freeMemory(), used = total - free;
        peakObservedHeapUsed = Math.max(peakObservedHeapUsed, used);
        return Map.of("elapsed_from_first_client_tick_ms", (now - firstTick) / 1_000_000.0,
            "max_heap_bytes", runtime.maxMemory(), "total_heap_bytes", total,
            "free_committed_heap_bytes", free, "used_heap_bytes", used,
            "peak_observed_used_heap_bytes", peakObservedHeapUsed,
            "scope", "Runtime heap observations, not process RSS or a heap-allocation profile; peak is sampled at most once per second plus state transitions");
    }

    private static void firstOpen() {
        var service = ClientRuntime.portraits();
        var normalState = service.status(normal);
        var metrics = service.metrics();
        if (normalState == PortraitService.Status.MISSING && metrics.queued() == 0) {
            REPORT.put("first_open_normal_state", normalState.name());
            REPORT.put("first_open", metrics);
            check("visible-native-artwork-available", false,
                "Native Bulbasaur resolved MISSING with an empty queue; cannot assess portrait rendering/cache timing");
            finish();
            return;
        }
        if (normalState == PortraitService.Status.READY && metrics.queued() == 0 && metrics.resident() > 0) {
            REPORT.putIfAbsent("first_visible_page_ready_ms", (System.nanoTime() - stageStart) / 1_000_000.0);
        }
        if (!settled(metrics)) return;
        REPORT.put("first_open_normal_state", normalState.name());
        REPORT.put("first_visible_page_settled_ms", (System.nanoTime() - stageStart) / 1_000_000.0);
        REPORT.put("first_open", metrics);
        check("visible-page-ready", metrics.resident() > 0 && service.status(normal) == PortraitService.Status.READY,
            "Visible native portraits reached READY; queue drained");
        check("bounded-visible-work", metrics.resident() <= 13 && metrics.rendered() <= 13,
            "At most the visible page and selection were generated, never the full roster");
        if (!COLD) {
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
            smallResizeTick = stageTicks;
            return;
        }
        var window = minecraft.getWindow();
        if (smallScaleTick < 0) {
            // The option's legal maximum depends on the current framebuffer. GLFW
            // applies setWindowed asynchronously: setting 3 at the old 700px height
            // would clamp it to 2. Wait for the actual framebuffer before changing it.
            if (window.getWidth() != 960 || window.getHeight() != 720) {
                if (stageTicks - smallResizeTick > 120) {
                    check("small-gui-framebuffer-resize", false,
                        "Requested 960×720 framebuffer, observed " + window.getWidth() + "×" + window.getHeight());
                    finish();
                }
                return;
            }
            minecraft.options.guiScale().set(3);
            minecraft.resizeDisplay();
            smallScaleTick = stageTicks;
            return;
        }
        boolean desiredSize = window.getGuiScaledWidth() == 320 && window.getGuiScaledHeight() == 240;
        // Allow actual GLFW framebuffer callbacks and Screen.resize to settle.
        if (stageTicks - smallScaleTick < 8 || (!desiredSize && stageTicks - smallScaleTick < 60)) return;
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
            restoreResizeTick = stageTicks;
            return;
        }
        var window = minecraft.getWindow();
        if (restoreScaleTick < 0) {
            if (window.getWidth() != 1000 || window.getHeight() != 700) {
                if (stageTicks - restoreResizeTick > 120) {
                    check("normal-gui-framebuffer-restore", false,
                        "Requested 1000×700 framebuffer, observed " + window.getWidth() + "×" + window.getHeight());
                    finish();
                }
                return;
            }
            minecraft.options.guiScale().set(2);
            minecraft.resizeDisplay();
            restoreScaleTick = stageTicks;
            return;
        }
        boolean desiredSize = window.getGuiScaledWidth() == 500 && window.getGuiScaledHeight() == 350;
        if (stageTicks - restoreScaleTick < 8 || (!desiredSize && stageTicks - restoreScaleTick < 60)) return;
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
        if (!COLD) check("restart-variant-cache-hits", service.metrics().rendered() == 0,
            "Previously requested normal/form/shiny variants require no new model captures after restart");
        exerciseOptionalMapApi(service);
        var beforePause = service.metrics();
        service.setPaused(true);
        service.status(new PortraitRequest("cobblemon:mewtwo", "Normal", List.of(), false));
        check("pause-prevents-new-queue-work", service.metrics().queued() == beforePause.queued(),
            "Paused service does not enqueue an unrequested portrait");
        service.setPaused(false);
        move(PHASE.equals("coexistence") ? Stage.COEXISTENCE_ART : FULLPACK ? Stage.FULLPACK_ART : Stage.UI_SHINY);
    }

    private static void coexistenceArt() {
        var service = ClientRuntime.portraits();
        if (coexistenceArt == null) {
            // This species is never requested by earlier cold/warm phases. Reading
            // its loaded standard form also avoids guessing a form label or aspect.
            var species = find(CobblemonData.catalog(), "cobblemon:lugia");
            var form = species.forms().getFirst();
            coexistenceArt = new PortraitRequest(species.id(), form.name(), form.aspects(), false);
            beforeCoexistenceArt = service.metrics();
            REPORT.put("coexistence_new_art_request", coexistenceArt);
            REPORT.put("coexistence_new_art_before", beforeCoexistenceArt);
        }
        var state = service.status(coexistenceArt);
        var metrics = service.metrics();
        coexistencePeakQueued = Math.max(coexistencePeakQueued, metrics.queued());
        if (state == PortraitService.Status.MISSING && metrics.queued() == 0) {
            REPORT.put("coexistence_new_art_after", metrics);
            check("coexistence-new-native-art-ready", false,
                "Previously unrequested native Lugia artwork resolved MISSING with legacy mods loaded");
            finish();
            return;
        }
        if (state != PortraitService.Status.READY || !settled(metrics)) return;
        long captures = metrics.rendered() - beforeCoexistenceArt.rendered();
        long installed = metrics.installedSprites() - beforeCoexistenceArt.installedSprites();
        long diskHits = metrics.diskHits() - beforeCoexistenceArt.diskHits();
        REPORT.put("coexistence_new_art_after", metrics);
        REPORT.put("coexistence_new_art_probe", Map.of("status", state.name(), "new_model_captures", captures,
            "new_installed_sprites", installed, "new_disk_hits", diskHits, "peak_queued", coexistencePeakQueued,
            "ready_ms", (System.nanoTime() - stageStart) / 1_000_000.0,
            "scope", "Single on-demand Unyielding Dex portrait with the exact legacy mods loaded; legacy renderer activity remains visible in client logs"));
        check("coexistence-new-native-art-ready", state == PortraitService.Status.READY && captures >= 0 && installed >= 0
            && captures + installed == 1 && diskHits == 0,
            "Previously unrequested native Lugia reached READY through exactly one new capture or installed-art load");
        check("coexistence-new-art-work-bounded", coexistencePeakQueued <= 1 && metrics.queued() == 0
            && metrics.resident() <= beforeCoexistenceArt.resident() + 1
            && metrics.missing() == beforeCoexistenceArt.missing(),
            "Single-species probe produced at most one queued/resident portrait and no full-roster Dex work");
        move(Stage.UI_COEXISTENCE_ART);
    }

    private static void fullpackArt() {
        var service = ClientRuntime.portraits();
        if (fullpackArt == null) {
            var species = find(CobblemonData.catalog(), "cobblemon:alloette");
            var forms = species.forms().stream().filter(form -> form.aspects().contains("vex"))
                .sorted(Comparator.comparingInt(form -> form.aspects().size())).toList();
            REPORT.put("fullpack_custom_species_forms", species.forms());
            if (forms.isEmpty()) throw new IllegalStateException("Loaded Alloette has no form with the pack's vex aspect");
            var form = forms.getFirst();
            fullpackArt = new PortraitRequest(species.id(), form.name(), form.aspects(), false);
            beforeFullpackArt = service.metrics();
            REPORT.put("fullpack_custom_art_request", fullpackArt);
            REPORT.put("fullpack_custom_art_selection", Map.of("basis", "Actual loaded cobblemon:alloette form with vex aspect; no form-name fallback",
                "source_pack", "file/Laser's Fakemon Pack v1.6.2.zip", "candidate_count", forms.size()));
            REPORT.put("fullpack_custom_art_before", beforeFullpackArt);
        }
        var state = service.status(fullpackArt);
        var metrics = service.metrics();
        fullpackPeakQueued = Math.max(fullpackPeakQueued, metrics.queued());
        if (state == PortraitService.Status.MISSING && metrics.queued() == 0) {
            REPORT.put("fullpack_custom_art_after", metrics);
            check("fullpack-custom-form-art-ready", false,
                "Actual loaded Alloette vex form resolved MISSING with its selected resource pack active");
            finish();
            return;
        }
        if (state != PortraitService.Status.READY || !settled(metrics)) return;
        long captures = metrics.rendered() - beforeFullpackArt.rendered();
        long installed = metrics.installedSprites() - beforeFullpackArt.installedSprites();
        long diskHits = metrics.diskHits() - beforeFullpackArt.diskHits();
        REPORT.put("fullpack_custom_art_after", metrics);
        REPORT.put("fullpack_custom_art_probe", Map.of("status", state.name(), "new_model_captures", captures,
            "new_installed_sprites", installed, "new_disk_hits", diskHits, "peak_queued", fullpackPeakQueued,
            "ready_ms", (System.nanoTime() - stageStart) / 1_000_000.0,
            "scope", "Real pack-provided species and alternate form, rendered through installed local pack assets"));
        check("fullpack-custom-form-art-ready", state == PortraitService.Status.READY,
            "The actual pack's loaded Alloette form with vex aspect reached READY");
        check("fullpack-custom-form-work-bounded", fullpackPeakQueued <= 1 && metrics.queued() == 0
            && captures >= 0 && installed >= 0 && captures + installed <= 1,
            "Requesting one pack-provided form queued/captured at most that single new portrait");
        if (!COLD) check("fullpack-custom-form-restart-cache-hit", captures == 0 && diskHits > 0,
            "A new JVM reused the persisted real custom-form portrait without a new model capture");
        move(Stage.UI_FULLPACK_ART);
    }

    private static void fullpackArtReopen(Minecraft minecraft) {
        if (screenshotPending != null) return;
        var service = ClientRuntime.portraits();
        if (beforeFullpackArtReopen == null) {
            beforeFullpackArtReopen = service.metrics();
            minecraft.setScreen(null);
            ClientRuntime.open();
            configureDexUi(minecraft, fullpackArt);
            stageTicks = stableTicks = 0;
            return;
        }
        var state = service.status(fullpackArt);
        var metrics = service.metrics();
        if (state != PortraitService.Status.READY || !settled(metrics)) return;
        var controls = variantControls(minecraft);
        check("fullpack-custom-form-reopen-cache-hit", minecraft.screen instanceof DexScreen
            && controls.form().getMessage().getString().equals(fullpackArt.form())
            && controls.shiny().getMessage().getString().equals("Normal")
            && metrics.rendered() == beforeFullpackArtReopen.rendered()
            && metrics.memoryHits() > beforeFullpackArtReopen.memoryHits(),
            "Closing/reopening the real custom-form Dex UI reused its ready texture without a capture");
        REPORT.put("fullpack_custom_art_reopen", metrics);
        move(Stage.UI_SHINY);
    }

    private static void uiEvidence(Minecraft minecraft, PortraitRequest request, String name, Stage next) {
        if (screenshotPending != null) return;
        if (configuredUi != stage) {
            configureDexUi(minecraft, request);
            configuredUi = stage;
            stageTicks = stableTicks = 0;
            return;
        }
        var service = ClientRuntime.portraits();
        var state = service.status(request);
        if (state == PortraitService.Status.LOADING || !settled(service.metrics())
            || !terminal(ClientData.report(request.speciesId()))) return;
        var controls = variantControls(minecraft);
        boolean expectedMissing = name.equals("missing");
        check("actual-dex-ui-" + name, minecraft.screen instanceof DexScreen
            && controls.form().getMessage().getString().equals(request.form())
            && controls.shiny().getMessage().getString().equals(request.shiny() ? "Shiny" : "Normal")
            && state == (expectedMissing ? PortraitService.Status.MISSING : PortraitService.Status.READY),
            "Actual search/row/form/shiny widgets selected " + request.speciesId() + " / " + request.form()
                + "; portrait state " + state);
        REPORT.put("actual_ui_" + name, Map.of("species", request.speciesId(), "form", request.form(),
            "aspects", request.aspects(), "shiny", request.shiny(), "portrait_status", state.name(),
            "form_control", controls.form().getMessage().getString(), "shiny_control", controls.shiny().getMessage().getString()));
        screenshotPending = "smoke-dex-" + name + "-" + PHASE + ".png";
        move(next);
    }

    private static void configureDexUi(Minecraft minecraft, PortraitRequest request) {
        if (!(minecraft.screen instanceof DexScreen screen)) throw new IllegalStateException("Expected actual Dex screen for UI evidence");
        EditBox search = screen.children().stream().filter(child -> child instanceof EditBox)
            .map(child -> (EditBox) child).filter(box -> box.getMessage().getString().startsWith("Search species"))
            .findFirst().orElseThrow(() -> new IllegalStateException("Actual search widget missing"));
        search.setValue(request.speciesId());
        // Select the exact loaded species through its real result-row control, even if
        // other pack entries also contain this registry-ID search fragment.
        var matches = DexSearch.filter(CobblemonData.catalog(), request.speciesId(), "all", null);
        int wanted = -1;
        for (int i = 0; i < matches.size(); i++) if (matches.get(i).id().equals(request.speciesId())) { wanted = i; break; }
        if (wanted < 0) throw new IllegalStateException("Requested UI species absent from loaded catalog");
        int passed = 0;
        for (int page = 0; page < 128; page++) {
            List<AbstractButton> rows = screen.children().stream().filter(child -> child instanceof AbstractButton && !(child instanceof Button))
                .map(child -> (AbstractButton) child).filter(button -> button.visible).sorted(Comparator.comparingInt(AbstractButton::getY)).toList();
            if (wanted - passed < rows.size()) { rows.get(wanted - passed).onPress(); break; }
            passed += rows.size();
            Button next = screen.children().stream().filter(child -> child instanceof Button)
                .map(child -> (Button) child).filter(button -> button.getMessage().getString().equals("Next ›") && button.active)
                .findFirst().orElseThrow(() -> new IllegalStateException("Exact species row cannot be reached"));
            next.onPress();
        }
        var controls = variantControls(minecraft);
        for (int i = 0; i < 128 && !controls.form().getMessage().getString().equals(request.form()); i++) {
            if (!controls.form().active) break;
            controls.form().onPress();
        }
        boolean currentlyShiny = controls.shiny().getMessage().getString().equals("Shiny");
        if (currentlyShiny != request.shiny()) controls.shiny().onPress();
    }

    private static VariantControls variantControls(Minecraft minecraft) {
        if (!(minecraft.screen instanceof DexScreen screen)) throw new IllegalStateException("Actual Dex controls are not visible");
        int controlsY = screen.height < 300 ? 148 : 174;
        var buttons = screen.children().stream().filter(child -> child instanceof Button)
            .map(child -> (Button) child).filter(button -> button.visible && button.getY() == controlsY)
            .sorted(Comparator.comparingInt(Button::getX)).toList();
        if (buttons.size() != 2) throw new IllegalStateException("Expected actual form and shiny controls; found " + buttons.size());
        return new VariantControls(buttons.getFirst(), buttons.getLast());
    }

    private static void mapEvidence(Minecraft minecraft) {
        if (screenshotPending != null) return;
        if (mapEvidence == null) {
            var service = ClientRuntime.portraits();
            rendersBeforeMap = service.metrics().rendered();
            mapEvidence = new MapApiEvidenceScreen(service, normal);
            minecraft.setScreen(mapEvidence);
            stageTicks = 0;
            return;
        }
        if (stageTicks < 20) return;
        check("optional-map-texture-actually-rendered", minecraft.screen == mapEvidence
            && mapEvidence.authorizedTextureDrawn() && mapEvidence.deniedIconsAbsent()
            && ClientRuntime.portraits().metrics().rendered() == rendersBeforeMap,
            "Labeled CI-only optional-map screen actually blitted the shared cached texture; denied cases drew no icon");
        REPORT.put("optional_map_render_evidence", "Actual in-game CI fixture screen; synthetic authorization only; not Xaero integration");
        screenshotPending = "smoke-map-api-" + PHASE + ".png";
        move(Stage.UI_RESTORE);
    }

    private static void restoreEvidenceUi(Minecraft minecraft) {
        if (screenshotPending != null) return;
        var service = ClientRuntime.portraits();
        rendersBeforeReopen = service.metrics().rendered();
        minecraft.setScreen(null);
        long start = System.nanoTime();
        ClientRuntime.open();
        REPORT.put("warm_dex_reopen_call_ms", (System.nanoTime() - start) / 1_000_000.0);
        move(Stage.WARM_OPEN);
    }

    private record VariantControls(Button form, Button shiny) {}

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
        if (FULLPACK && !fullpackProvenance.verifyClientResources("reloaded",
            minecraft.getResourceManager().listPacks().map(pack -> pack.packId()).toList(), REPORT, CHECKS)) {
            finish();
            return;
        }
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
            screenshotCompleted = filename;
            if (filename.equals(failureScreenshot)) {
                REPORT.put("failure_screenshot_status", "Captured original framebuffer at the failed stage; this is failure evidence, not a successful Dex UI assertion");
            }
            check("screenshot-" + filename, true, filename.equals(failureScreenshot)
                ? "Captured original framebuffer after fixture failure; the failed checks remain failed"
                : "Captured actual rendered client UI");
        } catch (Throwable failure) {
            screenshotFailed = filename;
            if (filename.equals(failureScreenshot)) REPORT.put("failure_screenshot_status", "Capture failed: " + failure);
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
        if (!passed && firstFailedStage == null) {
            firstFailedStage = stage;
            REPORT.put("first_failed_stage", stage.name());
            REPORT.put("first_failed_check", id);
        }
    }

    private static void finish() {
        if (stage == Stage.DONE) return;
        boolean failed = CHECKS.stream().anyMatch(check -> !Boolean.TRUE.equals(check.get("passed")));
        if (failed && !failureCaptureAttempted) {
            failureCaptureAttempted = true;
            Minecraft minecraft = Minecraft.getInstance();
            long now = System.nanoTime();
            REPORT.put("failed_finish_stage", stage.name());
            if (readiness != null) REPORT.put("failure_predicates", readiness.snapshot(now));
            REPORT.put("jvm_memory_at_failure", memorySnapshot(now));
            if (minecraft.getWindow() != null && minecraft.getMainRenderTarget() != null
                && minecraft.getWindow().getWidth() > 0 && minecraft.getWindow().getHeight() > 0) {
                if (screenshotPending != null) REPORT.put("screenshot_interrupted_by_failure", screenshotPending);
                failureScreenshot = "smoke-failure-" + stage.name().toLowerCase(java.util.Locale.ROOT).replace('_', '-')
                    + "-" + PHASE + ".png";
                REPORT.put("failure_screenshot", failureScreenshot);
                REPORT.put("failure_screenshot_status", "Awaiting the next original rendered framebuffer; ten-second bounded wait");
                screenshotPending = failureScreenshot;
                move(Stage.FAILURE_CAPTURE);
                return;
            }
            REPORT.put("failure_screenshot_status", "No initialized non-empty framebuffer was available");
        }
        complete();
    }

    private static void complete() {
        if (stage == Stage.DONE) return;
        stage = Stage.DONE;
        REPORT.put("passed", !CHECKS.isEmpty() && CHECKS.stream().allMatch(check -> Boolean.TRUE.equals(check.get("passed"))));
        REPORT.put("elapsed_from_first_client_tick_ms", (System.nanoTime() - firstTick) / 1_000_000.0);
        REPORT.put("jvm_memory_final", memorySnapshot(System.nanoTime()));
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
