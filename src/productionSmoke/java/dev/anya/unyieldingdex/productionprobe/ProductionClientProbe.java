package dev.anya.unyieldingdex.productionprobe;

import com.mojang.blaze3d.platform.NativeImage;
import dev.anya.unyieldingdex.client.ClientData;
import dev.anya.unyieldingdex.client.ClientModEvents;
import dev.anya.unyieldingdex.client.ClientRuntime;
import dev.anya.unyieldingdex.client.DexScreen;
import dev.anya.unyieldingdex.client.portrait.PortraitRequest;
import dev.anya.unyieldingdex.client.portrait.PortraitService;
import dev.anya.unyieldingdex.data.CobblemonData;
import dev.anya.unyieldingdex.data.DexData;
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
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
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
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.lwjgl.glfw.GLFW;

/** One cold release-launch flow through the real keyboard opener and visible controls. */
@EventBusSubscriber(modid = ProductionProbe.ID, value = Dist.CLIENT)
public final class ProductionClientProbe {
    private enum Stage {
        COLD_TITLE, WAIT_SERVER, CONNECTING, ONBOARDING, RETURN_TO_WORLD, WAIT_ENTRY, DEX_OPEN,
        NEXT_PAGE, PREVIOUS_PAGE, TYPE_FILTER, SEARCH, MODEL, PAUSE, RESUME,
        DETAILS, AUTO_SCALE, SMALL_SCALE, CLOSE, FINISH, STOPPING, DONE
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
    private static DexData.SpeciesEntry selectedSpecies;
    private static PortraitRequest selectedPortrait;
    private static List<String> firstRows;
    private static String nextFirstRow;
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

    private ProductionClientProbe() {}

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
        coverage.put("controls", "pending visible widget callbacks; external mouse hit testing is not asserted");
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
                case MODEL -> 90_000L;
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
                case NEXT_PAGE -> nextPage(minecraft);
                case PREVIOUS_PAGE -> previousPage(minecraft);
                case TYPE_FILTER -> typeFilter(minecraft);
                case SEARCH -> search(minecraft);
                case MODEL -> model(minecraft);
                case PAUSE -> pause(minecraft);
                case RESUME -> resume(minecraft);
                case DETAILS -> details(minecraft);
                case AUTO_SCALE -> scale(minecraft, 1280, 720, 0, "dex-auto-1280x720", Stage.SMALL_SCALE);
                case SMALL_SCALE -> scale(minecraft, 960, 720, 3, "dex-scale3-960x720", Stage.CLOSE);
                case CLOSE -> close(minecraft);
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
            evidence.write("production-client-entry-ready.json", Map.of("schema", 1, "status", "ready", "passed", true,
                "product_sha256", ProductionProbe.PRODUCT_SHA, "joined_actual_tcp", joined,
                "overlay_absent", true, "screen_absent", true, "requested_input", "native-x11-ctrl+j", "binding", binding));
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
        observedEntryNanos = System.nanoTime();
        evidence.check("product-screen-opened-via-configured-keybind", true, minecraft.screen.getClass().getName());
        evidence.report.put("entry_signal_to_observed_screen_millis", (observedEntryNanos - requestedEntryNanos) / 1_000_000.0);
        evidence.report.put("entry_timing_scope", "Includes external helper scheduling and polling; this is not an isolated Dex-open microbenchmark");
        coverage.put("dex_entry", "actual external focus-verified Ctrl+J events caused the unchanged packaged Dex screen to open");
        enter(Stage.DEX_OPEN);
    }

    private static void dexOpened(Minecraft minecraft) throws IOException {
        DexScreen screen = dex(minecraft);
        if (stageTicks < 12) return;
        layout("dex-initial", minecraft);
        evidence.report.put("dex_initial_window", window(minecraft));
        if (!capture("dex-initial-scale2", "Dex after actual Ctrl+J entry with FancyMenu retained; initial CI fixture scale recorded in metadata, not Anya-confirmed")) return;
        firstRows = rows(screen).stream().map(row -> row.getMessage().getString()).toList();
        evidence.require("bounded-visible-row-widgets", !firstRows.isEmpty() && firstRows.size() <= 12, firstRows.size());
        press(screen, "Next ›");
        enter(Stage.NEXT_PAGE);
    }

    private static void nextPage(Minecraft minecraft) throws IOException {
        DexScreen screen = dex(minecraft);
        var current = rows(screen);
        evidence.require("next-page-changes-visible-rows", !current.isEmpty()
            && !current.getFirst().getMessage().getString().equals(firstRows.getFirst()),
            current.stream().map(row -> row.getMessage().getString()).toList());
        nextFirstRow = current.getFirst().getMessage().getString();
        if (!capture("dex-next-page", "Actual Next page callback changed the bounded visible native Dex rows")) return;
        press(screen, "‹ Prev");
        enter(Stage.PREVIOUS_PAGE);
    }

    private static void previousPage(Minecraft minecraft) throws IOException {
        DexScreen screen = dex(minecraft);
        evidence.require("previous-page-restores-rows", rows(screen).stream().map(row -> row.getMessage().getString()).toList().equals(firstRows),
            "Native Prev callback restored the first visible page after " + nextFirstRow);
        cycleType(screen, "grass");
        enter(Stage.TYPE_FILTER);
    }

    private static void typeFilter(Minecraft minecraft) throws IOException {
        DexScreen screen = dex(minecraft);
        evidence.require("native-type-filter-applied", button(screen, "Type: grass", true) != null && !rows(screen).isEmpty(),
            rows(screen).stream().map(row -> row.getMessage().getString()).toList());
        if (!capture("dex-type-grass", "Native type button callback selected grass; actual filtered Dex rows and FancyMenu overlay")) return;
        cycleType(screen, "all");
        EditBox search = searchBox(screen);
        search.setValue("cobblemon:bulbasaur");
        enter(Stage.SEARCH);
    }

    private static void search(Minecraft minecraft) throws IOException {
        DexScreen screen = dex(minecraft);
        var visible = rows(screen);
        evidence.require("species-search-actionable", searchBox(screen).getValue().equals("cobblemon:bulbasaur")
            && visible.size() == 1 && visible.getFirst().getMessage().getString().toLowerCase(java.util.Locale.ROOT).contains("bulbasaur"),
            visible.stream().map(row -> row.getMessage().getString()).toList());
        visible.getFirst().onPress();
        selectedSpecies = CobblemonData.catalog().stream().filter(entry -> entry.id().equals("cobblemon:bulbasaur")).findFirst().orElseThrow();
        var form = selectedSpecies.forms().getFirst();
        selectedPortrait = new PortraitRequest(selectedSpecies.id(), form.name(), form.aspects(), false);
        evidence.report.put("selected_native_species", Map.of("id", selectedSpecies.id(), "form", form.name(), "aspects", form.aspects(),
            "shiny", false, "native_progress", ClientProgress.read(selectedSpecies.id()).name()));
        enter(Stage.MODEL);
    }

    private static void model(Minecraft minecraft) throws IOException {
        dex(minecraft);
        var service = ClientRuntime.portraits();
        var status = service.status(selectedPortrait);
        var body = ClientData.report(selectedSpecies.id());
        if (status == PortraitService.Status.MISSING) {
            evidence.report.put("selected_portrait_status", status.name());
            stop(false, "Selected native Bulbasaur artwork is missing in this actual installed fixture");
            return;
        }
        if (status != PortraitService.Status.READY || !Set.of("OK", "HIDDEN").contains(body.status())) return;
        if (stageTicks < 12) return;
        evidence.report.put("selected_portrait_status", status.name());
        evidence.report.put("visible_portrait_metrics", service.metrics());
        evidence.report.put("selected_spawn_reply", Map.of("status", body.status(), "note", body.note(),
            "source", body.report() == null ? "not disclosed" : body.report().source().name()));
        evidence.require("native-rendered-model-and-ready-portrait", service.metrics().rendered() > 0,
            "Selected portrait is READY and the real native model capture counter is positive. The public API does not expose per-request source counters.");
        evidence.require("actual-optional-spawn-reply", Set.of("OK", "HIDDEN").contains(body.status()),
            "Reply comes through unchanged native payload handlers; HIDDEN is a legitimate server visibility policy result");
        if (!capture("dex-bulbasaur-model", "Actual searched native Bulbasaur portrait READY after the packaged renderer ran; real optional server response and unchanged FancyMenu overlay")) return;
        coverage.put("model", "actual selected native portrait READY and native model capture counter positive; no full-roster or warm/reload cache scenario");
        press(dex(minecraft), "Pause art");
        enter(Stage.PAUSE);
    }

    private static void pause(Minecraft minecraft) throws IOException {
        evidence.require("pause-art-control-actionable", ClientRuntime.portraits().isPaused()
            && button(dex(minecraft), "Resume art", true) != null, "Native visible Pause art callback changed state and label");
        press(dex(minecraft), "Resume art");
        enter(Stage.RESUME);
    }

    private static void resume(Minecraft minecraft) throws IOException {
        evidence.require("resume-art-control-actionable", !ClientRuntime.portraits().isPaused()
            && button(dex(minecraft), "Pause art", true) != null, "Native visible Resume art callback changed state and label");
        press(dex(minecraft), "Read details");
        evidence.report.put("read_details_scope", "Visible native Read details callback invoked without exception; audible speech and assistive-technology quality are not asserted on this hosted display");
        enter(Stage.DETAILS);
    }

    private static void details(Minecraft minecraft) throws IOException {
        dex(minecraft);
        evidence.check("read-details-callback-returned", true, evidence.report.get("read_details_scope"));
        coverage.put("controls", "Visible native Search, Type, Next, Prev, Pause, Resume, and Read details callbacks exercised; bounds recorded; external mouse-hit and audio output not asserted");
        enter(Stage.AUTO_SCALE);
    }

    private static void scale(Minecraft minecraft, int width, int height, int guiScale, String label, Stage next) throws IOException {
        dex(minecraft);
        if (!actionDone) {
            minecraft.options.guiScale().set(guiScale);
            GLFW.glfwSetWindowSize(minecraft.getWindow().getWindow(), width, height);
            minecraft.resizeDisplay();
            actionDone = true;
            return;
        }
        if (stageTicks < 20 || minecraft.getOverlay() != null) return;
        layout(label, minecraft);
        if (!capture(label, "Actual Dex at requested CI fixture window " + width + "x" + height + " / GUI scale "
            + (guiScale == 0 ? "Auto" : guiScale) + "; observed dimensions and native scale clamp recorded; Anya's ordinary setting remains unknown")) return;
        enter(next);
    }

    private static void close(Minecraft minecraft) throws IOException {
        if (!actionDone) { press(dex(minecraft), "Close"); actionDone = true; return; }
        evidence.require("close-control-actionable", minecraft.screen == null,
            "Native Close callback returned to the same actual joined server world");
        coverage.put("controls", coverage.get("controls") + "; native Close returned to joined world");
        enter(Stage.FINISH);
    }

    private static void finish(Minecraft minecraft) throws IOException {
        var server = evidence.readSignal("production-server-connection.json");
        if (server == null) return;
        evidence.report.put("matching_server_connection", server);
        evidence.require("server-independently-observed-client-join", server.has("passed") && server.get("passed").getAsBoolean(),
            "Separate dedicated process reports native TCP login and negotiated Dex reply channel");
        evidence.report.put("gui_scope", "Initial production fixture plus explicitly requested Auto 1280x720 and scale3 960x720. Actual sizes/clamps are attached to each original capture. None is claimed to be Anya's ordinary GUI setting.");
        long laterLoaderCaptures = completedCaptures.stream().filter(label -> label.startsWith("later-loader-")).count();
        evidence.report.put("completed_later_loader_capture_count", laterLoaderCaptures);
        evidence.report.put("functional_checks_passed", !evidence.checks.isEmpty()
            && evidence.checks.stream().allMatch(check -> Boolean.TRUE.equals(check.get("passed"))));
        if (laterLoaderCaptures == 0) {
            coverage.put("later_loading", "incomplete: no original later-loading overlay capture completed; functional joined-server/Dex checks remain recorded");
            evidence.report.put("visual_coverage_gap", "The required later-loading overlay was not captured. A comprehensive production verification pass is not asserted.");
        }
        evidence.complete(laterLoaderCaptures == 0 ? "production-entry-flow-complete-visual-coverage-incomplete"
            : "production-entry-flow-complete", laterLoaderCaptures == 0);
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

    private static void layout(String label, Minecraft minecraft) {
        DexScreen screen = dex(minecraft);
        int width = minecraft.font.width(screen.getTitle());
        int height = minecraft.font.lineHeight;
        double scale = minecraft.getWindow().getGuiScale();
        var data = new LinkedHashMap<String, Object>();
        data.put("window", window(minecraft));
        data.put("header", Map.of("text", screen.getTitle().getString(), "logical_x", 12, "logical_y", 12,
            "logical_width", width, "logical_height", height, "physical_x", 12 * scale, "physical_y", 12 * scale,
            "physical_width", width * scale, "physical_height", height * scale));
        data.put("widgets", widgets(screen));
        data.put("occlusion_assessment", "Requires original-image inspection; native widget bounds do not prove a FancyMenu toolbar is transparent or absent");
        evidence.report.put("layout_" + label, data);
        boolean bounds = true;
        for (var child : screen.children()) {
            if (child instanceof AbstractWidget widget && widget.visible
                && widget.getClass().getName().startsWith("dev.anya.unyieldingdex.")) bounds &= inBounds(widget, screen);
        }
        for (String required : List.of("Close", "Read details", "Pause art")) {
            Button value = button(screen, required, true);
            bounds &= value != null && inBounds(value, screen);
        }
        EditBox search = searchBox(screen);
        bounds &= inBounds(search, screen) && search.visible && search.active;
        evidence.check("visible-control-bounds-" + label, bounds,
            "Real widget rectangles and enabled flags; independent mouse-hit/overlay occlusion is not inferred");
        evidence.check("header-native-canvas-bounds-" + label, 12 + width <= screen.width && 12 + height <= screen.height,
            "Text extent lies in the native canvas; original pixels must establish FancyMenu occlusion");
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

    private static void press(Screen screen, String label) {
        Button control = button(screen, label, true);
        if (control == null) throw new IllegalStateException("Required visible active native control missing: " + label);
        control.onPress();
    }

    private static EditBox searchBox(Screen screen) {
        for (var child : screen.children()) if (child instanceof EditBox edit && edit.visible && edit.active
            && edit.getMessage().getString().equals("Search species name, registry ID, or Pokédex number")) return edit;
        throw new IllegalStateException("Native species search widget is unavailable");
    }

    private static List<AbstractButton> rows(Screen screen) {
        List<AbstractButton> rows = new ArrayList<>();
        for (var child : screen.children()) if (child instanceof AbstractButton row && row.visible
            && child.getClass().getName().equals("dev.anya.unyieldingdex.client.DexScreen$Row")) rows.add(row);
        return rows;
    }

    private static void cycleType(Screen screen, String wanted) {
        for (int count = 0; count < 64; count++) {
            Button current = null;
            for (var child : screen.children()) if (child instanceof Button value && value.visible && value.active
                && value.getMessage().getString().startsWith("Type: ")) current = value;
            if (current == null) throw new IllegalStateException("Native type control is absent");
            if (current.getMessage().getString().equals("Type: " + wanted)) return;
            current.onPress();
        }
        throw new IllegalStateException("Native loaded type is unavailable: " + wanted);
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
