package dev.anya.unyieldingdex.smoke;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.neoforged.fml.loading.FMLLoader;

/**
 * CI-only handling of the exact native experimental-world backup prompt, if encountered.
 * Reviewed against Mojang's SHA-verified 1.21.1 client JAR and official mappings, plus
 * NeoForge 21.1.249's WorldOpenFlows patch. No private callback access or world-data edits.
 *
 * The native confirm button calls Listener.proceed(true, eraseCache.selected()).
 * WorldOpenFlows asks without a cache-erasure checkbox. Its callback attempts the backup,
 * discards makeBackupAndShowToast's boolean result, then continues opening the world.
 * Therefore a returned callback or screen transition does not prove backup success.
 */
public final class NativeWorldWarning {
    public enum Status { WAITING, COMPLETE, FAILED }

    @FunctionalInterface
    public interface ScreenshotGate {
        /** Return true only after the original framebuffer has been written successfully. */
        boolean capture(String label);
    }

    public record Result(Status status, Map<String, Object> evidence) {
        public boolean complete() { return status == Status.COMPLETE; }
        public boolean failed() { return status == Status.FAILED; }
    }

    private static final String TITLE_KEY = "selectWorld.backupQuestion.experimental";
    private static final String BUTTON_KEY = "selectWorld.backupJoinConfirmButton";
    private static final String CAPTURE = "native-experimental-world-warning";
    private static final String WORLD = "unyielding-dex-ci";
    private static final long MAX_WAIT_NANOS = 30_000_000_000L;
    // All calls run on the client thread; each cold/warm phase uses a separate JVM.
    private static boolean nativeActionAttemptedInJvm;

    private final Map<String, Object> evidence = new LinkedHashMap<>();
    private BackupConfirmScreen reviewedScreen;
    private Button reviewedButton;
    private long firstReadyPoll, callbackAttempted, callbackReturned, callbackObserved;
    private boolean captured, complete;
    private String failure;

    public NativeWorldWarning() { }

    /** Encounter any backup prompt so an unexpected title fails instead of being automated. */
    public static boolean isWorldWarningScreen(Screen screen) {
        return screen instanceof BackupConfirmScreen;
    }

    public long callbackReturnedNanos() { return callbackReturned; }

    /** Client-thread polling only. The caller retains independent world/process deadlines. */
    public Result poll(Minecraft minecraft, ScreenshotGate capture) {
        Objects.requireNonNull(minecraft);
        Objects.requireNonNull(capture);
        if (failure != null) return result(Status.FAILED, failure);
        if (!SmokeMod.integratedFixtureRequested() || SmokeMod.integratedPhase().equals("invalid")) {
            return fail("World-warning continuation requires the explicitly enabled integrated fullpack CI fixture and a supported phase");
        }
        String screenClass = minecraft.screen == null ? "none" : minecraft.screen.getClass().getName();
        evidence.put("screen_class", screenClass);
        evidence.put("phase", SmokeMod.integratedPhase());
        if (complete) {
            if (isWorldWarningScreen(minecraft.screen)) return fail("Another backup warning appeared after the one reviewed native action");
            return result(Status.COMPLETE, "The one native backup-and-load callback was already observed leaving its reviewed screen");
        }
        long now = System.nanoTime();
        // The callback may create a resource overlay. Observe its ordinary transition first;
        // the separate readiness checks remain responsible for any successful world load.
        if (callbackReturned != 0 && minecraft.screen != reviewedScreen) {
            if (isWorldWarningScreen(minecraft.screen)) return fail("Native continuation opened an additional backup warning; no second action is allowed");
            callbackObserved = now;
            complete = true;
            evidence.put("callback_observed_next_screen", screenClass);
            evidence.put("callback_observed_overlay_present", minecraft.getOverlay() != null);
            return result(Status.COMPLETE, "The native Create Backup and Load callback returned and its screen was left; backup/world success remains unverified here");
        }
        if (firstReadyPoll != 0 && now - (callbackReturned == 0 ? firstReadyPoll : callbackReturned) > MAX_WAIT_NANOS) {
            return fail("Experimental-warning capture/continuation exceeded its 30-second polling budget");
        }
        if (minecraft.getOverlay() != null) return result(Status.WAITING, "Resource overlay is present; no control was invoked");
        if (firstReadyPoll == 0) firstReadyPoll = now;
        try {
            var version = FMLLoader.versionInfo();
            require(version.mcVersion().equals("1.21.1") && version.neoForgeVersion().equals("21.1.249")
                && version.fmlVersion().equals("4.0.44"), "Native world-warning handling is reviewed only for Minecraft 1.21.1, NeoForge 21.1.249 and FML 4.0.44");
            evidence.put("loader_versions", Map.of("minecraft", version.mcVersion(),
                "neoforge", version.neoForgeVersion(), "fml", version.fmlVersion()));
            require(minecraft.screen != null && minecraft.screen.getClass() == BackupConfirmScreen.class,
                "The exact native backup screen was replaced before continuation");
            BackupConfirmScreen screen = (BackupConfirmScreen) minecraft.screen;
            require(TITLE_KEY.equals(translationKey(screen.getTitle())),
                "Only the experimental-world warning is reviewed; customized, version-change and other prompts are not handled");
            if (reviewedScreen == null) reviewedScreen = screen;
            require(screen == reviewedScreen, "The reviewed experimental screen instance changed before continuation");
            if (callbackReturned != 0) return result(Status.WAITING, "Native callback returned; waiting for its existing world-opening flow to leave the reviewed screen");
            require(minecraft.player == null && minecraft.level == null,
                "The backup prompt may only be handled before the disposable integrated world has joined");
            verifyFixturePath(minecraft);
            Button proceed = findProceed(screen);
            require(proceed != null, "Expected exactly one visible, enabled, in-bounds native Create Backup and Load button");
            if (reviewedButton == null) reviewedButton = proceed;
            require(proceed == reviewedButton, "The reviewed native button changed while its screenshot was pending");
            evidence.put("title_key", TITLE_KEY);
            evidence.put("button", Map.of("label_key", BUTTON_KEY, "label", proceed.getMessage().getString(),
                "x", proceed.getX(), "y", proceed.getY(), "width", proceed.getWidth(), "height", proceed.getHeight()));
            if (!capture.capture(CAPTURE)) return result(Status.WAITING, "Waiting for the original experimental-warning screenshot to finish writing");
            captured = true;
            // Screenshot polling must never authorize a replacement screen or control.
            require(minecraft.screen == reviewedScreen && minecraft.getOverlay() == null
                && TITLE_KEY.equals(translationKey(reviewedScreen.getTitle()))
                && findProceed(reviewedScreen) == reviewedButton,
                "The exact reviewed screen/control changed after the original screenshot was written");
            require(minecraft.player == null && minecraft.level == null,
                "World state changed before the reviewed native callback");
            verifyFixturePath(minecraft);
            require(callbackAttempted == 0 && !nativeActionAttemptedInJvm,
                "Only one native backup-and-load action is allowed in this fixture JVM");
            nativeActionAttemptedInJvm = true;
            callbackAttempted = System.nanoTime();
            proceed.onPress();
            callbackReturned = System.nanoTime();
            return result(Status.WAITING, "Requested a backup through the original native button; waiting to observe its normal screen transition");
        } catch (IOException | RuntimeException error) {
            return fail("Native world-warning verification/continuation failed: " + error.getClass().getSimpleName()
                + (error.getMessage() == null ? "" : ": " + error.getMessage()));
        }
    }

    private void verifyFixturePath(Minecraft minecraft) throws IOException {
        Path provenance = Path.of(System.getProperty("unyieldingdex.smoke.provenance", ""));
        require(provenance.isAbsolute(), "The prepared fullpack provenance path must be explicit and absolute");
        provenance = provenance.normalize();
        require(provenance.getParent() != null && provenance.getParent().getParent() != null
            && provenance.getFileName().toString().equals("fullpack-provenance.json")
            && provenance.getParent().getFileName().toString().equals("build"), "Unexpected prepared fixture location");
        Path gameRoot = minecraft.gameDirectory.toPath().toAbsolutePath().normalize();
        require(gameRoot.equals(provenance.getParent().getParent().resolve("run-fullpack-client")),
            "World-warning continuation is restricted to the prepared fullpack client game directory");
        Path level = gameRoot.resolve("saves").resolve(WORLD).resolve("level.dat");
        Path current = level.getRoot();
        for (Path part : level) {
            current = current.resolve(part);
            require(!Files.isSymbolicLink(current), "The disposable fixture path must contain no symbolic links");
            if (!current.equals(level)) require(Files.isDirectory(current, LinkOption.NOFOLLOW_LINKS),
                "Expected an existing regular fixture directory");
        }
        BasicFileAttributes attributes = Files.readAttributes(level, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        require(attributes.isRegularFile() && attributes.size() > 0, "The exact disposable world requires a regular nonempty level.dat");
        evidence.put("fixture_world", "run-fullpack-client/saves/" + WORLD);
        evidence.put("fixture_level_dat_regular_no_symlink", true);
        evidence.put("fixture_level_dat_bytes_before_callback", attributes.size());
    }

    private static Button findProceed(BackupConfirmScreen screen) {
        Button found = null;
        for (var child : screen.children()) {
            // WorldOpenFlows' reviewed experimental path does not expose cache erasure.
            if (child instanceof Checkbox) return null;
            if (!(child instanceof Button button) || !BUTTON_KEY.equals(translationKey(button.getMessage()))) continue;
            if (found != null || button.getClass() != Button.class || !button.visible || !button.active
                || button.getWidth() <= 0 || button.getHeight() <= 0 || button.getX() < 0 || button.getY() < 0
                || (long) button.getX() + button.getWidth() > screen.width
                || (long) button.getY() + button.getHeight() > screen.height) return null;
            found = button;
        }
        return found;
    }

    private static String translationKey(Component component) {
        return component.getContents() instanceof TranslatableContents contents ? contents.getKey() : "";
    }

    private static void require(boolean condition, String reason) {
        if (!condition) throw new IllegalStateException(reason);
    }

    private Result fail(String reason) {
        failure = reason;
        return result(Status.FAILED, reason);
    }

    private Result result(Status status, String detail) {
        Map<String, Object> report = new LinkedHashMap<>(evidence);
        report.put("status", status.name().toLowerCase(Locale.ROOT));
        report.put("detail", detail);
        report.put("original_warning_screenshot_label", CAPTURE);
        report.put("original_warning_screenshot_written", captured);
        report.put("backup_requested_via_native_button", callbackAttempted != 0);
        report.put("backup_file_success_verified", false);
        report.put("native_callback_attempted", callbackAttempted != 0);
        report.put("native_callback_returned", callbackReturned != 0);
        report.put("native_callback_screen_transition_observed", callbackObserved != 0);
        report.put("polling_budget_seconds", 30);
        if (firstReadyPoll != 0) report.put("elapsed_from_first_ready_poll_ms", (System.nanoTime() - firstReadyPoll) / 1_000_000.0);
        if (callbackReturned != 0) report.put("native_callback_call_ms", (callbackReturned - callbackAttempted) / 1_000_000.0);
        report.put("scope", "One actually encountered native experimental-world prompt in the disposable integrated CI world. Original screenshot precedes the visible native Create Backup and Load callback. No forced screen change, cache erasure, direct world-data edits or substitute opening flow. The native callback may continue after a failed backup; neither backup-file success nor world readiness is asserted here. External deadlines also bound native callback work.");
        return new Result(status, Map.copyOf(report));
    }
}
