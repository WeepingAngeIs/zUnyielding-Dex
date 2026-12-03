package dev.anya.unyieldingdex.productionprobe;

import com.mojang.blaze3d.platform.NativeImage;
import dev.anya.unyieldingdex.client.ClientData;
import dev.anya.unyieldingdex.client.ClientModEvents;
import dev.anya.unyieldingdex.client.ClientRuntime;
import dev.anya.unyieldingdex.client.DexScreen;
import dev.anya.unyieldingdex.client.portrait.PortraitService;
import dev.anya.unyieldingdex.data.client.ClientProgress;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.lwjgl.glfw.GLFW;

/** One cold release-launch flow through the real keyboard opener and visible controls. */
@EventBusSubscriber(modid = ProductionProbe.ID, value = Dist.CLIENT)
public final class ProductionClientProbe {
    private enum Stage {
        COLD_TITLE, WAIT_SERVER, CONNECTING, ONBOARDING, RETURN_TO_WORLD, WAIT_ENTRY, DEX_OPEN,
        NATIVE_UI, FINISH, STOPPING, DONE
    }
    private static Stage stage = Stage.COLD_TITLE;
    private static long stageStarted = System.nanoTime();
    private static int stageTicks;
    private static ProbeEvidence evidence;
    private static boolean initialized;
    private static boolean coldReady;
    private static boolean joined;
    private static Object joinedConnection;
    private static boolean entrySignalWritten;
    private static boolean stopIncomplete;
    private static String stopReason;
    private static String lastScreen = "";
    private static final List<Map<String, Object>> transitions = new ArrayList<>();
    private static final Map<String, Object> coverage = new LinkedHashMap<>();
    private static final Set<String> completedCaptures = new LinkedHashSet<>();
    private static final Set<String> failedCaptures = new LinkedHashSet<>();
    private static String pendingCapture;
    private static String pendingScenario;
    private static int startupOverlayCaptures;
    private static long lastOverlayCapture;
    private static NativeLoadingWarning loadingWarning;
    private static NativeStartupPrompts startupPrompts;
    private static final NativeOriginOnboarding ORIGINS = new NativeOriginOnboarding();
    private static NativeDexInteractions nativeUi;
    private static NativeCacheRecovery cacheRecovery;
    private static NativeWarmCacheRestart warmCacheRestart;
    private static long requestedEntryNanos;
    private static long observedEntryNanos;
    private static boolean actionDone;
    private static long titleSettledSince;
    private static long beforeConnectFocusSince;
    private static long returnedWorldSince;
    private static boolean nativePauseSeen;
    private static boolean nativePauseInputAttempted;
    private static boolean lateFocusRequested;
    private static final Map<String, Object> nativePauseReturn = new LinkedHashMap<>();
    private static final Map<String, Object> coldProfile = new LinkedHashMap<>();
    private static final Map<String, Object> coldProfileWindows = new LinkedHashMap<>();
    private static int coldProfileTicks;

    private ProductionClientProbe() {}

    @SubscribeEvent
    public static void nativeKey(InputEvent.Key event) {
        if (!ProductionProbe.side("client") || !ProductionProbe.nativeKeyObservationProfile() || stage == Stage.DONE) return;
        try { NativeKeyObservations.observe(Minecraft.getInstance(), event); }
        catch (IOException failure) { stop(false, "Native key observation failed: " + failure.getMessage()); }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void wheelBefore(ScreenEvent.MouseScrolled.Pre event) {
        if (ProductionProbe.side("client") && nativeUi != null)
            nativeUi.observeWheel(event, "pre-lowest", event.isCanceled());
    }

    @SubscribeEvent
    public static void wheelAfterUnhandled(ScreenEvent.MouseScrolled.Post event) {
        if (ProductionProbe.side("client") && nativeUi != null)
            nativeUi.observeWheel(event, "post-unhandled", false);
    }

    private static void ensureEvidence() throws IOException {
        if (evidence != null) return;
        evidence = new ProbeEvidence("client");
        evidence.report.put("screen_transitions", transitions);
        evidence.report.put("coverage", coverage);
        coverage.put("early_window", "External original X11 captures plus the runtime provider object; see batch index");
        coverage.put("later_loading", "not yet observed by the client frame subscriber");
        coverage.put("cold_title", "pending");
        coverage.put("joined_server", "pending actual loopback dedicated server");
        coverage.put("dex_entry", "pending actual external Ctrl+J native key events");
        coverage.put("controls", "pending actual native XTest mouse hits and wheel events");
        coverage.put("model", "pending one native visible portrait; no cache matrix repeat");
        coverage.put("anya_ordinary_gui_scale", "missing: no authorized options or user-confirmed value available");
        coverage.put("full_pack_parity", "incomplete exact-input fixture; exclusions and unavailable pins remain in prepared provenance");
        coverage.put("cache_matrix", "not repeated; reuse prior passing cache evidence with its actual development-launch scope");
        coverage.put("map_and_coexistence", "not repeated in this focused production entry-point test");
        coverage.put("header_occlusion", "Original pixels must be inspected; widget bounds alone do not establish visibility through FancyMenu");
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post ignored) {
        if (!ProductionProbe.side("client") || stage == Stage.DONE) return;
        try {
            ensureEvidence();
            Minecraft minecraft = Minecraft.getInstance();
            if (stage == Stage.STOPPING) { stageTicks++; finishStop(minecraft); return; }
            if (!initialized) initialize(minecraft);
            if (ProductionProbe.nativeKeyObservationProfile()) NativeKeyObservations.poll(minecraft);
            if (ProductionProbe.coldGui3Profile()) {
                if (minecraft.options.guiScale().get() != 3)
                    throw new IllegalStateException("Saved GUI3 option changed during cold-profile flow; no corrective mutation attempted");
                coldProfile.put("client_ticks_observed_at_saved_scale", ++coldProfileTicks);
            }
            stageTicks++;
            observeScreen(minecraft);
            if (stage == Stage.STOPPING) { finishStop(minecraft); return; }
            if (stageTicks % 20 == 0) {
                var stop = evidence.readSignal("production-launcher-stop.json");
                if (stop != null) {
                    stop(true, stop.has("reason") ? stop.get("reason").getAsString() : "Launcher could not continue the disposable fixture");
                    return;
                }
            }
            long limit = switch (stage) {
                case COLD_TITLE, WAIT_SERVER -> 12 * 60_000L;
                case CONNECTING, ONBOARDING -> 4 * 60_000L;
                case NATIVE_UI -> ProductionProbe.cacheRecoveryProfile() ? 8 * 60_000L : 5 * 60_000L;
                case WAIT_ENTRY -> 45_000L;
                default -> 30_000L;
            };
            if ((System.nanoTime() - stageStarted) / 1_000_000L > limit) {
                if (stage == Stage.RETURN_TO_WORLD) {
                    stop(true, "Native origin choices are server-confirmed; return to the joined world remained blocked for "
                        + limit + " ms with screen=" + className(minecraft.screen) + " and focus=" + focus(minecraft));
                    return;
                }
                stop(stage == Stage.WAIT_SERVER, "Timed out in " + stage + " after " + limit + " ms");
                return;
            }
            if (stage != Stage.COLD_TITLE && stage != Stage.WAIT_SERVER && minecraft.screen instanceof DisconnectedScreen) {
                stop(false, "Native disconnected screen interrupted the actual dedicated-server flow");
                return;
            }
            switch (stage) {
                case COLD_TITLE -> coldTitle(minecraft);
                case WAIT_SERVER -> waitServer(minecraft);
                case CONNECTING -> connected(minecraft);
                case ONBOARDING -> onboarding(minecraft);
                case RETURN_TO_WORLD -> returnToWorld(minecraft);
                case WAIT_ENTRY -> entry(minecraft);
                case DEX_OPEN -> dexOpened(minecraft);
                case NATIVE_UI -> nativeUi(minecraft);
                case FINISH -> finish(minecraft);
                default -> { }
            }
        } catch (Throwable failure) {
            failure.printStackTrace();
            if (evidence == null) {
                Minecraft.getInstance().stop();
                stage = Stage.DONE;
            } else stop(false, failure.getClass().getName() + ": " + failure.getMessage());
        }
    }

    private static void initialize(Minecraft minecraft) throws Exception {
        evidence.runtimeIdentity();
        String profile = System.getProperty(ProductionProbe.PREFIX + "profile", "native-ui");
        evidence.require("recognized-production-profile", Set.of("native-ui", "cold-gui3", "cache-recovery", "world-visibility", "world-visibility-resume", "warm-cache-restart", "compact-search-filter", "compact-progress-filter").contains(profile), profile);
        if (ProductionProbe.compactProgressFilterProfile()) {
            coverage.put("controls", "Pending one native compact Seen-to-Caught filter transition with controlled synthetic native journal state; All-to-Seen is setup, then Caught and Close.");
            coverage.put("journal_fixture", "Explicit synthetic server records only: Bulbasaur SEEN, Eevee OWNED, Vulpix UNREGISTERED. Native sync and unchanged server/client journal required; no private collection or capture-mechanics claim.");
            coverage.put("model", "No new model/cache acceptance check; existing exact test.3 evidence retained.");
            coverage.put("cache_matrix", "Not repeated; retain Run36 exact test.3 warm-cache and earlier scoped recovery proofs.");
            coverage.put("header_occlusion", "Not repeated; retain exact test.3 Run35 header/visibility originals.");
            coverage.put("search_filter", "Not repeated; retain exact test.3 Run37 native search/type originals.");
            coverage.put("scrolling", "Not repeated.");
        }
        if (ProductionProbe.compactSearchFilterProfile()) {
            coverage.put("controls", "Pending only one combined native compact search/type filter sequence and clearing back to the independently observed baseline.");
            coverage.put("model", "No new model/cache acceptance check; retain exact test.3 Run35/Run36 originals.");
            coverage.put("cache_matrix", "Not rerun: exact test.3 direct warm reuse remains Run36; checksum recovery remains Run30/test.2.");
            coverage.put("header_occlusion", "Retain Run35's header and visibility proof. New filter originals still require review for overlap in this interaction.");
            coverage.put("scrolling", "Not repeated; existing native wheel evidence retained.");
        }
        if (ProductionProbe.warmCacheRestartProfile()) {
            evidence.report.put("restart_phase", ProductionProbe.warmCacheRestartPhase());
            evidence.report.put("client_pid", ProcessHandle.current().pid());
            coverage.put("cache_restart", "One target entry in two real client JVMs using the same disposable data directory; pending direct warm disk reuse and clean process exit.");
            coverage.put("controls", "Only native Ctrl+J entry and native mouse Close; prior world visibility/header/input matrices are retained.");
            coverage.put("header_occlusion", "Not a new header/size matrix; reuse passing exact test.3 Run35 originals.");
        }
        if (ProductionProbe.cacheRecoveryProfile()) {
            coverage.put("cache_recovery", "pending one simulated owned checksum fault followed by actual native F3+T and packaged runtime recovery");
            coverage.put("controls", "pending actual mouse Close, native F3+T in the joined world and native Ctrl+J reopening; completed Run27 controls are retained without repeat");
        }
        if (ProductionProbe.coldGui3Profile()) {
            coldProfile.put("name", "cold-gui3");
            coldProfile.put("scope", "Fresh disposable options file saved at GUI3 before the client JVM starts. First native Dex opening without a probe GUI-scale mutation or window resize. Not a new mouse/wheel or cache matrix.");
            coldProfile.put("snapshots", coldProfileWindows);
            coldProfile.put("probe_gui_scale_mutations", 0);
            coldProfile.put("probe_window_resizes", 0);
            evidence.report.put("startup_profile", coldProfile);
            observeColdProfile(minecraft, "initial-client");
            coverage.put("controls", "pending first search-field mouse hit/typing and Close at the saved startup scale");
            coverage.put("scrolling", "not repeated; retain passing Run27 native wheel evidence");
        }
        evidence.require("physical-client", FMLEnvironment.dist == Dist.CLIENT, FMLEnvironment.dist.name());
        evidence.require("disposable-client-directory", minecraft.gameDirectory.toPath().toRealPath()
            .equals(evidence.productJar.getParent().getParent().toRealPath()), "Exact staged product JAR belongs to the running disposable client directory");
        evidence.productClass(ClientModEvents.class);
        evidence.productClass(ClientRuntime.class);
        evidence.productClass(DexScreen.class);
        evidence.productClass(PortraitService.class);
        evidence.productClass(ClientProgress.class);
        verifyBaselineArtifact(511770, 8552907, 168632, "f1fcb6cf3cbc7a6055fed0912bf284a7c455a0830de42460943fc5e130072759");
        Path earlyArtifact = verifyBaselineArtifact(1390924, 8552908, 133978, "7ea6fd30ccb87a6532c66af5472e7d8dccd1d66da944081fda8050701e232870");
        verifyBaselineArtifact(367706, 8752297, 25912346, "fd0f446c22bb42a0a3ac5cbdcb614abcba5a70f99e2a0cda6556a8efad2859a5");
        evidence.immediateProvider();
        evidence.report.put("initial_window", window(minecraft));
        evidence.report.put("pre_entry_portrait_status", ClientRuntime.status());
        evidence.require("no-portrait-generation-before-user-entry", ClientRuntime.status().equals("No portraits requested; cache idle."), ClientRuntime.status());
        loadingWarning = new NativeLoadingWarning((String) evidence.report.get("prepared_provenance_sha256"), earlyArtifact);
        startupPrompts = new NativeStartupPrompts(evidence);
        initialized = true;
        evidence.checkpoint("cold-launch-observing-native-startup");
    }

    private static void observeColdProfile(Minecraft minecraft, String milestone) {
        if (!ProductionProbe.coldGui3Profile()) return;
        var observed = window(minecraft);
        coldProfileWindows.put(milestone, observed);
        evidence.require("cold-gui3-saved-option-" + milestone, minecraft.options.guiScale().get() == 3, observed);
    }

    private static Path verifyBaselineArtifact(int projectId, int fileId, long bytes, String sha) throws IOException {
        Path file = evidence.preparedClientArtifact(projectId, fileId, bytes, sha);
        evidence.require("baseline-retained-" + projectId + "-" + fileId, ProbeEvidence.regular(file) && Files.size(file) == bytes
            && ProbeEvidence.sha256(file).equals(sha), Map.of("project_id", projectId, "file_id", fileId,
                "filename", file.getFileName().toString(), "bytes", bytes, "sha256", sha,
                "path_basis", "Unique exact-artifact client staged_path in the SHA-identified prepared provenance"));
        return file;
    }

    private static void coldTitle(Minecraft minecraft) throws IOException {
        if (NativeLoadingWarning.isLoadingScreen(minecraft.screen)) {
            var result = loadingWarning.poll(minecraft, label -> capture(label, "Original exact native loading warning before its reviewed Proceed callback"));
            evidence.report.put("native_loading_warning", result.evidence());
            if (result.failed()) stop(false, String.valueOf(result.evidence().get("detail")));
            return;
        }
        if (minecraft.getOverlay() == null) {
            var prompts = startupPrompts.poll(minecraft, label -> capture(label,
                "Original actual startup prompt state around a bounded native FancyMenu welcome-close or Xaero No callback; exact class, control, geometry, callback and side-effect scope are recorded in native_startup_prompts"));
            evidence.report.put("native_startup_prompts", prompts.evidence());
            if (prompts.status() == NativeStartupPrompts.Status.FAILED) {
                stop(false, String.valueOf(prompts.evidence().get("detail")));
                return;
            }
            if (prompts.status() == NativeStartupPrompts.Status.WAITING) {
                titleSettledSince = 0;
                return;
            }
        }
        if (minecraft.getOverlay() != null || !(minecraft.screen instanceof TitleScreen)) {
            titleSettledSince = 0;
            return;
        }
        if (titleSettledSince == 0) titleSettledSince = System.nanoTime();
        if (System.nanoTime() - titleSettledSince < 3_000_000_000L) return;
        if (!capture("cold-title-original", "Actual settled title menu with unchanged Drippy/FancyMenu baseline; initial CI fixture GUI scale, not Anya-confirmed")) return;
        evidence.report.put("cold_title_window", window(minecraft));
        observeColdProfile(minecraft, "settled-title");
        evidence.report.put("cold_title_controls", widgets(minecraft.screen));
        long committedHeap = Runtime.getRuntime().totalMemory();
        long freeHeap = Runtime.getRuntime().freeMemory();
        evidence.report.put("cold_title_heap_bytes", Map.of("used", committedHeap - freeHeap,
            "committed", committedHeap, "maximum", Runtime.getRuntime().maxMemory(), "free_in_committed", freeHeap));
        evidence.report.put("selected_client_resource_pack_ids",
            List.copyOf(minecraft.getResourcePackRepository().getSelectedIds()));
        evidence.report.put("active_client_resource_pack_stack",
            minecraft.getResourceManager().listPacks().map(pack -> pack.packId()).toList());
        evidence.report.put("client_resource_pack_observation_scope",
            "Read from the actual PackRepository and ResourceManager after the original cold title overlay settled. No selection mutation, reload, synthetic roster assertion, or cache scenario is performed.");
        evidence.check("native-title-screen-reached", true, minecraft.screen.getClass().getName());
        coverage.put("cold_title", "captured actual settled native title screen with FancyMenu installed");
        coldReady = true;
        evidence.checkpoint("cold-title-ready-awaiting-server");
        evidence.write("production-client-cold-ready.json", Map.of("schema", 1, "status", "ready", "passed", true,
            "product_sha256", ProductionProbe.PRODUCT_SHA, "elapsed_millis", evidence.elapsedMillis(),
            "screenshot", "production-cold-title-original.png", "window", window(minecraft)));
        enter(Stage.WAIT_SERVER);
    }

    private static void waitServer(Minecraft minecraft) throws IOException {
        if (stageTicks % 20 != 0) return;
        var server = evidence.readSignal("production-server.json");
        if (server == null || !server.has("status") || server.get("status").getAsString().equals("running")) return;
        if (!server.get("status").getAsString().equals("passed")) {
            stop(true, "Matching installed-release dedicated server did not produce a passing readiness report");
            return;
        }
        var focusAck = evidence.readSignal("production-client-before-connect-focus.json");
        if (focusAck == null) return;
        evidence.report.put("before_connect_focus_input", focusAck);
        if (!validFocusAck(focusAck)) {
            stop(true, "The bounded native focus-only operation before connection did not verify this client window");
            return;
        }
        if (beforeConnectFocusSince == 0) beforeConnectFocusSince = System.nanoTime();
        evidence.report.put("before_connect_observed_focus", focus(minecraft));
        if (!focused(minecraft)) {
            if (System.nanoTime() - beforeConnectFocusSince > 5_000_000_000L) {
                stop(true, "X11 focus-only acknowledgement was received, but the client did not observe both Minecraft and GLFW focus within five seconds");
            }
            return;
        }
        evidence.require("matching-packaged-dedicated-ready", server.has("product_sha256")
            && ProductionProbe.PRODUCT_SHA.equals(server.get("product_sha256").getAsString()), "Readiness report identifies the same exact retained product JAR");
        String address = System.getProperty(ProductionProbe.PREFIX + "connect", "");
        evidence.require("disposable-loopback-target", address.equals("127.0.0.1:25575"),
            "This probe may join only its explicitly configured disposable loopback server");
        evidence.require("native-title-before-connect", minecraft.screen instanceof TitleScreen && minecraft.getOverlay() == null,
            "The original title was captured and remains the actual parent for native ConnectScreen");
        // Exact six-argument public entry point in Mojang's Minecraft 1.21.1 mappings.
        // This starts a normal TCP handshake and never fabricates an integrated world.
        ConnectScreen.startConnecting(minecraft.screen, minecraft, ServerAddress.parseString(address),
            new ServerData("Disposable production CI fixture", address, ServerData.Type.OTHER), false, null);
        evidence.report.put("join_entry", "Native ConnectScreen.startConnecting after captured TitleScreen and actual matching dedicated readiness; title-menu mouse navigation is not asserted");
        enter(Stage.CONNECTING);
    }

    private static void connected(Minecraft minecraft) throws IOException {
        if (minecraft.player == null || minecraft.level == null || minecraft.getConnection() == null || minecraft.getOverlay() != null) return;
        evidence.require("client-joined-real-tcp-server", !minecraft.getConnection().getConnection().isMemoryConnection()
            && !minecraft.hasSingleplayerServer(), "Actual native network connection; no in-memory or integrated-server fallback");
        joined = true;
        joinedConnection = minecraft.getConnection();
        evidence.report.put("joined_window", window(minecraft));
        observeColdProfile(minecraft, "joined-world");
        coverage.put("joined_server", "actual loopback TCP world joined; optional native data handshake still being checked");
        enter(Stage.ONBOARDING);
    }

    private static void onboarding(Minecraft minecraft) throws IOException {
        if (minecraft.getOverlay() != null || minecraft.player == null || minecraft.level == null) return;
        if (!ClientProgress.isSynchronized() || !ClientData.supported()) return;
        var result = ORIGINS.poll(minecraft, label -> capture(label, "Actual native NeoOrigins onboarding in the disposable joined-server fixture; visible widget callbacks only"));
        evidence.report.put("native_origins", result.evidence());
        if (result.failed()) { stop(false, String.valueOf(result.evidence().get("detail"))); return; }
        if (!result.complete()) return;
        // Keep confirmed onboarding distinct from a subsequent vanilla pause/focus interruption.
        // Do not repoll its confirmation deadline after it has actually completed.
        enter(Stage.RETURN_TO_WORLD);
    }

    private static void returnToWorld(Minecraft minecraft) throws IOException {
        if (minecraft.getOverlay() != null || minecraft.player == null || minecraft.level == null
            || minecraft.getConnection() == null) return;
        evidence.report.put("native_pause_return", nativePauseReturn);
        nativePauseReturn.put("current_screen", className(minecraft.screen));
        nativePauseReturn.put("observed_focus", focus(minecraft));
        nativePauseReturn.put("pause_on_lost_focus", minecraft.options.pauseOnLostFocus);
        nativePauseReturn.put("origins_already_confirmed", true);
        nativePauseReturn.put("scope", "Only the actual vanilla PauseScreen after confirmed native onboarding; at most one visible Back to Game callback. No forced screen change or pause-option mutation. Focus-loss cause is not inferred.");
        if (lateFocusRequested) {
            var retry = evidence.readSignal("production-client-join-focus.json");
            if (retry == null) return;
            nativePauseReturn.put("late_focus_input", retry);
            if (!validFocusAck(retry)) {
                stop(true, "Native origins are confirmed, but the single focus-only retry did not verify the paused client window");
                return;
            }
        }
        if (minecraft.screen != null && minecraft.screen.getClass() == PauseScreen.class) {
            returnedWorldSince = 0;
            nativePauseSeen = true;
            nativePauseReturn.put("pause_seen", true);
            nativePauseReturn.put("pause_window", window(minecraft));
            nativePauseReturn.put("visible_controls", widgets(minecraft.screen));
            if (!capture("native-pause-before-return", "Original actual vanilla Game Menu after confirmed NeoOrigins onboarding; focus and unchanged pause option are recorded separately")) return;
            if (!focused(minecraft)) {
                if (!lateFocusRequested) {
                    evidence.write("production-client-join-focus-ready.json", Map.of(
                        "schema", 1, "status", "ready", "passed", true,
                        "product_sha256", ProductionProbe.PRODUCT_SHA, "joined_actual_tcp", joined,
                        "origins_server_confirmed", true, "screen", minecraft.screen.getClass().getName(),
                        "minecraft_window_active", minecraft.isWindowActive(),
                        "glfw_focused", glfwFocused(minecraft)));
                    lateFocusRequested = true;
                    nativePauseReturn.put("one_late_focus_retry_requested", true);
                    evidence.checkpoint("confirmed-origins-waiting-for-native-pause-focus");
                }
                return;
            }
            if (nativePauseInputAttempted) return;
            String wanted = Component.translatable("menu.returnToGame").getString();
            Button back = null;
            for (var child : minecraft.screen.children()) {
                if (child instanceof Button button && button.visible && button.active
                    && button.getMessage().getString().equals(wanted) && button.getWidth() > 0 && button.getHeight() > 0
                    && button.getX() >= 0 && button.getY() >= 0
                    && button.getX() + button.getWidth() <= minecraft.screen.width
                    && button.getY() + button.getHeight() <= minecraft.screen.height) {
                    if (back != null) throw new IllegalStateException("More than one visible active native Back to Game button");
                    back = button;
                }
            }
            evidence.require("native-pause-back-to-game-actionable", back != null,
                "Unique visible active vanilla menu.returnToGame button, within the actual GUI bounds and with both native focus observations true");
            nativePauseReturn.put("action", Map.of("label_key", "menu.returnToGame", "label", back.getMessage().getString(),
                "class", back.getClass().getName(), "x", back.getX(), "y", back.getY(),
                "width", back.getWidth(), "height", back.getHeight(),
                "method", "net.minecraft.client.gui.components.Button.onPress()"));
            nativePauseInputAttempted = true;
            nativePauseReturn.put("native_callback_attempted", true);
            nativePauseReturn.put("focus_before_callback", focus(minecraft));
            evidence.checkpoint("native-pause-back-to-game-attempted");
            long begin = System.nanoTime();
            back.onPress();
            nativePauseReturn.put("native_callback_returned", true);
            nativePauseReturn.put("callback_millis", (System.nanoTime() - begin) / 1_000_000.0);
            nativePauseReturn.put("screen_immediately_after_callback", className(minecraft.screen));
            evidence.checkpoint("native-pause-back-to-game-returned");
            return;
        }
        if (minecraft.screen != null || !focused(minecraft)) {
            returnedWorldSince = 0;
            return;
        }
        if (returnedWorldSince == 0) returnedWorldSince = System.nanoTime();
        if (System.nanoTime() - returnedWorldSince < 500_000_000L) return;
        if (nativePauseSeen) {
            if (!capture("native-pause-returned", "Original actual screen-free joined world after the observed vanilla pause; report distinguishes native Back to Game input from any automatic return after focus")) return;
            evidence.require("native-pause-return-retained-tcp-world", minecraft.getConnection() == joinedConnection
                && !minecraft.getConnection().getConnection().isMemoryConnection() && !minecraft.hasSingleplayerServer(),
                "The same actual joined client connection remains after the vanilla pause transition");
            nativePauseReturn.put("observed_return_to_world", true);
            nativePauseReturn.put("return_scope", nativePauseInputAttempted
                ? "Observed focused screen-free world after the one native Back to Game callback"
                : "Observed focused screen-free world without a probe Back to Game callback");
        } else {
            nativePauseReturn.put("pause_seen", false);
            nativePauseReturn.put("return_scope", "Native onboarding returned to a focused screen-free world; no pause callback needed");
        }
        evidence.require("authoritative-native-progress-synchronized", ClientProgress.isSynchronized(),
            "The unchanged packaged product observed Cobblemon's real client sync; the probe never marks it synchronized");
        evidence.require("optional-server-channel-negotiated", ClientData.supported(),
            "Native connection advertises the optional Dex query channel");
        evidence.report.put("native_bulbasaur_progress", ClientProgress.read("cobblemon:bulbasaur").name());
        if (!capture("joined-server-ready", "Actual joined dedicated-server world after native onboarding; disposable CI player, no existing player data")) return;
        coverage.put("joined_server", "actual dedicated TCP join, native Cobblemon progress sync, and optional Dex channel observed");
        enter(Stage.WAIT_ENTRY);
    }

    private static boolean validFocusAck(com.google.gson.JsonObject ack) {
        return ack.has("action") && ack.get("action").getAsString().equals("native-x11-focus-only")
            && ack.has("outcome") && ack.get("outcome").getAsString().equals("focused")
            && ack.has("focus_verified") && ack.get("focus_verified").getAsBoolean()
            && ack.has("events_sent") && !ack.get("events_sent").getAsBoolean()
            && ack.has("owner_pid") && ack.get("owner_pid").getAsLong() == ProcessHandle.current().pid();
    }

    private static boolean glfwFocused(Minecraft minecraft) {
        return GLFW.glfwGetWindowAttrib(minecraft.getWindow().getWindow(), GLFW.GLFW_FOCUSED) == GLFW.GLFW_TRUE;
    }

    private static boolean focused(Minecraft minecraft) {
        return minecraft.isWindowActive() && glfwFocused(minecraft);
    }

    private static Map<String, Object> focus(Minecraft minecraft) {
        return Map.of("minecraft_window_active", minecraft.isWindowActive(), "glfw_focused", glfwFocused(minecraft));
    }

    private static void entry(Minecraft minecraft) throws IOException {
        if (!entrySignalWritten) {
            if (minecraft.screen != null || minecraft.getOverlay() != null) return;
            var binding = Map.of("translation_key", ClientModEvents.OPEN.getName(),
                "bound_key", ClientModEvents.OPEN.getKey().getName(),
                "modifier", ClientModEvents.OPEN.getKeyModifier().name());
            evidence.report.put("actual_dex_binding", binding);
            evidence.require("fixture-native-keybind-is-ctrl-j", ClientModEvents.OPEN.getKey().getValue() == GLFW.GLFW_KEY_J
                && ClientModEvents.OPEN.getKeyModifier().name().equals("CONTROL"), binding);
            requestedEntryNanos = System.nanoTime();
            Map<String, Object> ready = new LinkedHashMap<>(Map.of("schema", 1, "status", "ready", "passed", true,
                "product_sha256", ProductionProbe.PRODUCT_SHA, "joined_actual_tcp", joined,
                "overlay_absent", true, "screen_absent", true, "requested_input", "native-x11-ctrl+j", "binding", binding));
            if (ProductionProbe.nativeKeyObservationProfile()) ready.put("native_observation_id",
                NativeKeyObservations.begin(evidence, minecraft, "initial-entry", false));
            evidence.write("production-client-entry-ready.json", ready);
            entrySignalWritten = true;
            return;
        }
        if (!(minecraft.screen instanceof DexScreen)) return;
        var ack = evidence.readSignal("production-client-entry-input.json");
        if (ack == null) return;
        evidence.report.put("native_entry_input", ack);
        evidence.require("actual-native-key-input-sent", ack.has("events_sent") && ack.get("events_sent").getAsBoolean()
            && ack.has("focus_verified") && ack.get("focus_verified").getAsBoolean(),
            "External XTest helper recorded focus-verified Ctrl+J events; product screen opening is separately observed here");
        if (ProductionProbe.nativeKeyObservationProfile()) evidence.require("native-entry-chord-and-effect-observed",
            ack.has("client_chord_observation") && ack.getAsJsonObject("client_chord_observation").get("effect_observed").getAsBoolean(),
            ack.get("client_chord_observation"));
        observedEntryNanos = System.nanoTime();
        evidence.check("product-screen-opened-via-configured-keybind", true, minecraft.screen.getClass().getName());
        evidence.report.put("entry_signal_to_observed_screen_millis", (observedEntryNanos - requestedEntryNanos) / 1_000_000.0);
        evidence.report.put("entry_timing_scope", "Includes external helper scheduling and polling; this is not an isolated Dex-open microbenchmark");
        coverage.put("dex_entry", "actual external focus-verified Ctrl+J events caused the unchanged packaged Dex screen to open");
        enter(Stage.DEX_OPEN);
    }

    private static void dexOpened(Minecraft minecraft) throws IOException {
        dex(minecraft);
        if (stageTicks < 12) return;
        evidence.report.put("dex_initial_window", window(minecraft));
        observeColdProfile(minecraft, "first-dex-open");
        if (ProductionProbe.warmCacheRestartProfile()) warmCacheRestart = new NativeWarmCacheRestart(evidence, ProductionClientProbe::capture);
        else if (ProductionProbe.cacheRecoveryProfile()) cacheRecovery = new NativeCacheRecovery(evidence, ProductionClientProbe::capture);
        else nativeUi = new NativeDexInteractions(evidence, ProductionClientProbe::capture);
        enter(Stage.NATIVE_UI);
    }

    private static void nativeUi(Minecraft minecraft) throws Exception {
        if (warmCacheRestart != null) {
            if (!warmCacheRestart.poll(minecraft)) return;
            coverage.put("cache_restart", ProductionProbe.warmCacheRestartPhase().equals("seed")
                ? "Seed phase: actual existing Bulbasaur model READY and valid product-owned cache file after native Ctrl+J; external controller must still prove clean exit and a second JVM disk hit."
                : "Warm phase: distinct JVM after observed exit0, unchanged target key/file and resource stacks, actual target diskHit with persistent-cache hits, zero native rerenders/rewrites/corruption; original model framebuffer captured.");
            coverage.put("controls", "Actual Ctrl+J opened Dex; actual mouse Close returned to the joined world. No size/scroll/header matrix repeated.");
            coverage.put("model", "Original native Bulbasaur model framebuffer for restart phase " + ProductionProbe.warmCacheRestartPhase());
            enter(Stage.FINISH);
            return;
        }
        if (cacheRecovery != null) {
            if (!cacheRecovery.poll(minecraft)) return;
            coverage.put("cache_recovery", "One explicitly simulated checksum-byte fault was detected by the real packaged cache; the visible native portrait regenerated once and the untouched control was a disk hit. Other cache-file contents and the approved resource stack stayed unchanged.");
            coverage.put("controls", "Actual mouse Close preceded native F3+T in the joined world; actual Ctrl+J reopened the Dex and actual mouse Close returned to the same joined world after recovery. Run27's full mouse/wheel suite was not repeated.");
            coverage.put("model", "Original visible native Bulbasaur before and after actual single-entry cache recovery; unchanged Ivysaur disk reuse is established by independent per-handle and disk counters");
            coverage.put("header_occlusion", "GUI3 recovery originals retain the existing inset; previously passing GUI matrices remain separately attributed");
            enter(Stage.FINISH);
            return;
        }
        if (!nativeUi.poll(minecraft)) return;
        if (ProductionProbe.compactProgressFilterProfile()) {
            coverage.put("progress_filter", "Real native All-to-Seen setup displayed Bulbasaur and Eevee, then ordinary Seen-to-Caught displayed only Eevee. Raw native client journal and independent final server journal stayed unchanged; synthetic fixture scope retained.");
            coverage.put("controls", "Exactly three actual focus/pointer-verified native clicks: Seen, Caught and Close. No search/type, callback, product-field write, warm-cache or header rerun.");
            enter(Stage.FINISH);
            return;
        }
        if (ProductionProbe.compactSearchFilterProfile()) {
            coverage.put("search_filter", "Native char search, click Type bug, clear Search with Ctrl+A/Backspace, Shift-click Type all, and Close. Full observed ID lists/order match an independent loaded Cobblemon registry oracle; unrelated controls/native progress unchanged.");
            coverage.put("controls", "Exactly five focus/pointer-verified native actions on the existing compact UI, with no product callbacks or field writes.");
            enter(Stage.FINISH);
            return;
        }
        if (ProductionProbe.worldVisibilityProfile()) {
            coverage.put("world_visibility", "Original normal/compact model, compact roster/detail scrolling and native Close to the same ticking TCP world. In resume mode the GUI2 roster is reused from Run34. Local panel/layout observations support the audit; actual pixels require separate visual review.");
            coverage.put("controls", ProductionProbe.worldVisibilityResumeProfile()
                ? "9 native actions in this continuation: normal Search typing, compact Search clear/typing, second-row selection, Next, list wheel, detail down/up and Close. Run34's four already passing GUI2 actions are retained separately. No callback substitute or product field writes."
                : "13 focused native actions: Search clear/typing, second-row selection and Next at each size, list wheel at each size, compact detail down/up and Close. No callback substitute or product field writes.");
            coverage.put("scrolling", "Actual compact list wheel restored its first page and detail wheel moved text down and back without changing page. Resume mode reuses Run34's passed GUI2 list wheel.");
            coverage.put("model", "Actual normal Bulbasaur model READY at both sizes in the exact packaged candidate; no repeat cache matrix");
            coverage.put("header_occlusion", "Existing physical48-pixel FancyMenu inset retained at both actual sizes; original pixels require visual review");
            coverage.put("cache_recovery", "Not rerun: passing Run30/test.2 originals and records retained with original scope; hosted JAR comparison requires all non-UI entries unchanged in test.3");
            enter(Stage.FINISH);
            return;
        }
        if (ProductionProbe.coldGui3Profile()) {
            coverage.put("controls", "First native search hit/typing at the saved GUI3 startup scale independently produced Bulbasaur; actual Close returned to the same joined world. Run27's broader input matrix is retained, not repeated.");
            coverage.put("scrolling", "not repeated; passing actual wheel evidence remains attributed to Run27");
            coverage.put("model", "Actual normal Bulbasaur model READY on first cold-profile Dex opening; no restart/reload/cache matrix repeated");
            coverage.put("header_occlusion", "First native GUI3 opening after cold startup retains the physical48-pixel inset and compact controls without an in-session scale change; original pixels require visual review");
            coldProfile.put("status", "passed");
            observeColdProfile(minecraft, "returned-to-world");
            enter(Stage.FINISH);
            return;
        }
        coverage.put("controls", "Actual XTest mouse hits and literal typing at GUI2 and compact GUI3 independently changed row selection, page, type, search and pause/resume state; actual Close returned to the joined world");
        coverage.put("scrolling", "Actual mouse wheel paged the species list down and up at both scales, and scrolled the overflowing compact detail viewport down and back without changing the species page");
        coverage.put("model", "Actual normal Bulbasaur portrait READY in both original model captures; no warm/reload/full-roster cache matrix repeated");
        coverage.put("header_occlusion", "Observed candidate header at or below physical y48, with reflowed controls and at least three full detail lines; originals require visual review against the retained FancyMenu toolbar");
        enter(Stage.FINISH);
    }

    private static void finish(Minecraft minecraft) throws IOException {
        var server = evidence.readSignal("production-server-connection.json");
        if (server == null) return;
        evidence.report.put("matching_server_connection", server);
        evidence.require("server-independently-observed-client-join", server.has("passed") && server.get("passed").getAsBoolean(),
            "Separate dedicated process reports native TCP login and negotiated Dex reply channel");
        if (ProductionProbe.warmCacheRestartProfile()) {
            int expected = ProductionProbe.warmCacheRestartPhase().equals("seed") ? 1 : 2;
            evidence.require("restart-matching-server-login-sequence", server.has("login_sequence")
                && server.get("login_sequence").getAsInt() == expected, server);
        }
        evidence.report.put("gui_scope", ProductionProbe.compactProgressFilterProfile()
            ? "Saved GUI3 and one compact native Seen-to-Caught filter transition using explicitly synthetic native journal records. No resize, header, visibility, search/type or cache matrix repeated; actual dimensions attached to original frames."
            : ProductionProbe.compactSearchFilterProfile()
            ? "Saved GUI3, actual compact canvas observed without probe resize or scale mutation. Only combined native search/type filter and baseline restoration; not a repeated size/header/visibility matrix or an Anya settings claim."
            : ProductionProbe.warmCacheRestartProfile()
            ? "Same saved GUI3 in both client JVMs; no resize, resource reload, fault or repeated world-visibility/header matrix. Native entry/model and Close only. Not an Anya settings claim."
            : ProductionProbe.worldVisibilityProfile()
            ? "Focused world-visibility candidate at normal1024x768/GUI2 and one synthetic in-session compact960x720/GUI3 resize. All Dex actions are native inputs. Not an Anya settings claim or a repeated cold/cache matrix."
            : ProductionProbe.cacheRecoveryProfile()
            ? "Saved GUI3 in the approved derived fixture, focused on one corrupted-cache recovery through native F3+T. Actual dimensions are attached to originals; previous GUI2/compact/profile results are retained, not rerun as matrices."
            : ProductionProbe.coldGui3Profile()
            ? "GUI3 saved before cold client launch, with actual dimensions/scales recorded at loading, title, joined world and first Dex opening. No runtime scale/window correction. Not Anya's ordinary-setting confirmation, and not a repeat of Run27's GUI2/compact input matrix."
            : "GUI2 at1024x768 and compact GUI3 at960x720 with real mouse hits and wheel scrolling. Actual sizes/clamps are attached to each original capture. None is claimed to be Anya's ordinary GUI setting.");
        long laterLoaderCaptures = completedCaptures.stream().filter(label -> label.startsWith("later-loader-")).count();
        evidence.report.put("completed_later_loader_capture_count", laterLoaderCaptures);
        evidence.report.put("functional_checks_passed", !evidence.checks.isEmpty()
            && evidence.checks.stream().allMatch(check -> Boolean.TRUE.equals(check.get("passed"))));
        boolean requiredLoadingGap = laterLoaderCaptures == 0 && !ProductionProbe.warmCacheRestartProfile()
            && !ProductionProbe.compactSearchFilterProfile() && !ProductionProbe.compactProgressFilterProfile();
        if (requiredLoadingGap) {
            coverage.put("later_loading", "incomplete: no original later-loading overlay capture completed; functional joined-server/Dex checks remain recorded");
            evidence.report.put("visual_coverage_gap", "The required later-loading overlay was not captured. A comprehensive production verification pass is not asserted.");
        }
        if (laterLoaderCaptures == 0 && ProductionProbe.warmCacheRestartProfile())
            coverage.put("later_loading", "No new loading-overlay proof required by the single cache-restart check; exact Run35 loading originals are retained separately.");
        if (laterLoaderCaptures == 0 && ProductionProbe.compactSearchFilterProfile())
            coverage.put("later_loading", "No new loading-overlay proof required by the single compact search/filter check; existing exact evidence is retained.");
        if (laterLoaderCaptures == 0 && ProductionProbe.compactProgressFilterProfile())
            coverage.put("later_loading", "No new loading-overlay proof required by the single native progress-filter transition; existing exact evidence retained.");
        evidence.complete(requiredLoadingGap ? "production-entry-flow-complete-visual-coverage-incomplete"
            : "production-entry-flow-complete", requiredLoadingGap);
        stage = Stage.DONE;
        minecraft.stop();
    }

    private static void stop(boolean incomplete, String reason) {
        if (stage == Stage.DONE || stage == Stage.STOPPING) return;
        stopIncomplete = incomplete;
        stopReason = reason;
        if (evidence != null) {
            evidence.report.put("failure_or_gap", reason);
            evidence.report.put("stage_at_stop", stage.name());
            evidence.report.put("cold_milestone_completed", coldReady);
            evidence.report.put("actual_tcp_join_observed", joined);
            if (!incomplete) evidence.check("production-flow-stopped", false, reason);
        }
        stage = Stage.STOPPING;
        stageStarted = System.nanoTime();
        stageTicks = 0;
        pendingCapture = null;
        pendingScenario = null;
    }

    private static void finishStop(Minecraft minecraft) throws IOException {
        boolean captured = completedCaptures.contains("stopped-current-screen");
        if (!captured && !failedCaptures.contains("stopped-current-screen")) {
            captured = capture("stopped-current-screen", "Original screen at the actual incomplete/failing stage: " + stopReason);
        }
        if (!captured && (System.nanoTime() - stageStarted) < 10_000_000_000L) return;
        evidence.report.put("stop_original_screenshot", captured ? "captured" : "unavailable; capture failure or bounded wait exhausted");
        evidence.report.put("stop_window", window(minecraft));
        evidence.complete("stopped", stopIncomplete);
        stage = Stage.DONE;
        minecraft.stop();
    }

    private static void enter(Stage next) throws IOException {
        stage = next;
        stageTicks = 0;
        stageStarted = System.nanoTime();
        actionDone = false;
        evidence.checkpoint(next.name().toLowerCase(java.util.Locale.ROOT));
    }

    private static DexScreen dex(Minecraft minecraft) {
        if (!(minecraft.screen instanceof DexScreen screen) || minecraft.getOverlay() != null) {
            throw new IllegalStateException("Actual packaged Dex screen is not the current unobscured native screen");
        }
        return screen;
    }

    private static void observeScreen(Minecraft minecraft) {
        String value = className(minecraft.screen) + " / " + className(minecraft.getOverlay());
        if (!value.equals(lastScreen) && transitions.size() < 128) {
            transitions.add(Map.of("elapsed_millis", evidence.elapsedMillis(), "stage", stage.name(),
                "screen", className(minecraft.screen), "overlay", className(minecraft.getOverlay())));
            lastScreen = value;
        }
    }

    private static Map<String, Object> window(Minecraft minecraft) {
        var window = minecraft.getWindow();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("physical_width", window.getWidth());
        data.put("physical_height", window.getHeight());
        data.put("logical_width", window.getGuiScaledWidth());
        data.put("logical_height", window.getGuiScaledHeight());
        data.put("configured_gui_scale", minecraft.options.guiScale().get());
        data.put("actual_gui_scale", window.getGuiScale());
        data.put("screen", className(minecraft.screen));
        data.put("overlay", className(minecraft.getOverlay()));
        data.put("anya_actual_setting_confirmed", false);
        data.put("gui_scope", "CI fixture setting; not Anya-confirmed");
        return data;
    }

    private static String className(Object value) { return value == null ? "none" : value.getClass().getName(); }

    private static List<Map<String, Object>> widgets(Screen screen) {
        List<Map<String, Object>> output = new ArrayList<>();
        for (var child : screen.children()) {
            if (output.size() >= 80) break;
            if (child instanceof AbstractWidget widget) output.add(widget(widget));
        }
        return output;
    }

    private static Map<String, Object> widget(AbstractWidget widget) {
        return Map.of("class", widget.getClass().getName(), "label", widget.getMessage().getString(),
            "x", widget.getX(), "y", widget.getY(), "width", widget.getWidth(), "height", widget.getHeight(),
            "visible", widget.visible, "active", widget.active);
    }

    private static boolean inBounds(AbstractWidget widget, Screen screen) {
        return widget.getWidth() > 0 && widget.getHeight() > 0 && widget.getX() >= 0 && widget.getY() >= 0
            && widget.getX() + widget.getWidth() <= screen.width && widget.getY() + widget.getHeight() <= screen.height;
    }

    private static Button button(Screen screen, String label, boolean active) {
        Button found = null;
        for (var child : screen.children()) if (child instanceof Button candidate
            && candidate.getMessage().getString().equals(label) && candidate.visible && (!active || candidate.active)
            && inBounds(candidate, screen)) {
            if (found != null) throw new IllegalStateException("Ambiguous visible button: " + label);
            found = candidate;
        }
        return found;
    }

    private static boolean capture(String label, String scenario) {
        if (failedCaptures.contains(label)) throw new IllegalStateException("Original screenshot failed: " + label);
        if (completedCaptures.contains(label)) return true;
        if (pendingCapture == null) { pendingCapture = label; pendingScenario = scenario; }
        return false;
    }

    @SubscribeEvent
    public static void frame(RenderFrameEvent.Post ignored) {
        if (!ProductionProbe.side("client") || stage == Stage.DONE) return;
        try {
            ensureEvidence();
            Minecraft minecraft = Minecraft.getInstance();
            if (ProductionProbe.nativeKeyObservationProfile()) NativeKeyObservations.poll(minecraft);
            if (cacheRecovery != null) cacheRecovery.observeFrame(minecraft);
            if (stage == Stage.COLD_TITLE && minecraft.getOverlay() != null && startupOverlayCaptures < 2
                && pendingCapture == null && System.nanoTime() - lastOverlayCapture > 1_000_000_000L) {
                startupOverlayCaptures++;
                lastOverlayCapture = System.nanoTime();
                pendingCapture = "later-loader-" + startupOverlayCaptures;
                pendingScenario = "Original actual later loading overlay during the installed-release cold start; observed overlay class and dimensions attached";
            }
            if (pendingCapture == null || minecraft.getMainRenderTarget() == null) return;
            String label = pendingCapture;
            String scenario = pendingScenario;
            Path destination = evidence.artifact("production-" + label + ".png");
            Path temporary = Files.createTempFile(evidence.directory, ".production-frame-", ".png");
            try (NativeImage image = Screenshot.takeScreenshot(minecraft.getMainRenderTarget())) {
                image.writeToFile(temporary);
                try { Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
                catch (AtomicMoveNotSupportedException unsupported) { Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING); }
                var metadata = new LinkedHashMap<String, Object>();
                metadata.put("filename", destination.getFileName().toString());
                metadata.put("scenario", scenario);
                metadata.put("stage", stage.name());
                metadata.put("elapsed_millis", evidence.elapsedMillis());
                metadata.put("window", window(minecraft));
                metadata.put("sha256", ProbeEvidence.sha256(destination));
                metadata.put("bytes", Files.size(destination));
                metadata.put("product_sha256", ProductionProbe.PRODUCT_SHA);
                metadata.put("run_id", evidence.report.get("run_id"));
                metadata.put("tested_probe_commit", evidence.report.get("tested_probe_commit"));
                metadata.put("original_framebuffer_capture", true);
                metadata.put("scope", "Actual installed-release in-game framebuffer; no recreation, cropping, compositing or mockup");
                evidence.captures.add(metadata);
                completedCaptures.add(label);
                if (label.startsWith("later-loader-")) coverage.put("later_loading", "original runtime overlay captured: " + className(minecraft.getOverlay()));
                // Preserve scenario/run metadata even if the JVM dies before another tick.
                evidence.checkpoint(stage.name().toLowerCase(java.util.Locale.ROOT));
            } catch (Throwable failure) {
                failedCaptures.add(label);
                evidence.check("original-screenshot-" + label, false, failure.getClass().getName() + ": " + failure.getMessage());
            } finally {
                Files.deleteIfExists(temporary);
                pendingCapture = null;
                pendingScenario = null;
            }
        } catch (Throwable failure) {
            failure.printStackTrace();
            if (evidence != null) stop(false, "Frame probe: " + failure.getClass().getName() + ": " + failure.getMessage());
        }
    }
}
