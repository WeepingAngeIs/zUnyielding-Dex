package dev.anya.unyieldingdex.smoke;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.fml.ModLoader;
import net.neoforged.fml.ModLoadingIssue;
import net.neoforged.fml.i18n.FMLTranslations;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.neoforge.client.gui.LoadingErrorScreen;
import net.neoforged.neoforge.client.gui.widget.ExtendedButton;

/**
 * CI-only continuation of one observed warning in NeoForge 21.1.249/FML 4.0.44.
 * Public loader records and existing visible controls only; no issue suppression,
 * private reflection, forced screen change or replacement Quick Play invocation.
 *
 * Reviewed primary sources: LoadingErrorScreen.init and ClientModLoader.completeModLoading
 * in neoforge-21.1.249-sources.jar; ModLoadingIssue/ModLoader in loader-4.0.44-sources.jar.
 */
public final class NativeLoadingWarning {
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

    private static final String ISSUE_KEY = "fml.modloadingissue.brokenfile.unknown";
    private static final String BUTTON_KEY = "fml.button.continue.launch";
    private static final String CAPTURE = "native-loading-warning-reviewed";
    private static final String ARTIFACT = "cf-1390924-8552908.jar";
    private static final String STAGED_PATH = "run-fullpack-client/mods/" + ARTIFACT;
    private static final String ARTIFACT_SHA = "7ea6fd30ccb87a6532c66af5472e7d8dccd1d66da944081fda8050701e232870";
    private static final int ARTIFACT_BYTES = 133978;
    private static final int MAX_PROVENANCE_BYTES = 8 * 1024 * 1024;
    private static final long MAX_WAIT_NANOS = 30_000_000_000L;

    private final String previouslyVerifiedProvenanceSha;
    private final Map<String, Object> evidence = new LinkedHashMap<>();
    private long firstReadyPoll, callbackAttempted, callbackReturned, callbackObserved;
    private Path expectedArtifact;
    private boolean artifactVerified, captured, complete;
    private String failure;

    public NativeLoadingWarning(String previouslyVerifiedProvenanceSha) {
        this.previouslyVerifiedProvenanceSha = Objects.requireNonNull(previouslyVerifiedProvenanceSha);
    }

    public static boolean isLoadingScreen(Screen screen) {
        return screen instanceof LoadingErrorScreen;
    }

    public long callbackReturnedNanos() { return callbackReturned; }

    /** Called on the client thread; the caller retains its independent world/process deadlines. */
    public Result poll(Minecraft minecraft, ScreenshotGate capture) {
        Objects.requireNonNull(minecraft);
        Objects.requireNonNull(capture);
        if (failure != null) return result(Status.FAILED, failure);
        if (!SmokeMod.integratedFixtureRequested() || SmokeMod.integratedPhase().equals("invalid")) {
            return fail("Loading-warning continuation is restricted to the explicitly enabled integrated fullpack CI fixture");
        }
        String screenClass = minecraft.screen == null ? "none" : minecraft.screen.getClass().getName();
        evidence.put("screen_class", screenClass);
        if (complete) {
            if (isLoadingScreen(minecraft.screen)) return fail("An additional loading-warning screen appeared after the one reviewed continuation");
            return result(Status.COMPLETE, "The native callback already resumed the original initial-screen task");
        }
        long now = System.nanoTime();
        // Observe the ordinary callback's consequence even if it opened a new loading overlay.
        // Leaving this screen does not itself establish that a world successfully loaded.
        if (callbackReturned != 0 && !isLoadingScreen(minecraft.screen)) {
            callbackObserved = now;
            complete = true;
            evidence.put("callback_observed_next_screen", screenClass);
            evidence.put("callback_observed_overlay_present", minecraft.getOverlay() != null);
            return result(Status.COMPLETE, "The visible native Proceed callback returned and the reviewed warning screen was left");
        }
        if (firstReadyPoll != 0 && now - (callbackReturned == 0 ? firstReadyPoll : callbackReturned) > MAX_WAIT_NANOS) {
            return fail("The reviewed warning capture/continuation did not complete within its 30-second polling budget");
        }
        if (minecraft.getOverlay() != null) return result(Status.WAITING, "Resource overlay is still present; no control was invoked");
        if (firstReadyPoll == 0) firstReadyPoll = now;
        if (minecraft.screen == null || minecraft.screen.getClass() != LoadingErrorScreen.class) {
            return fail("The expected exact native loading-warning screen was replaced before continuation");
        }
        try {
            var version = FMLLoader.versionInfo();
            evidence.put("loader_versions", Map.of("minecraft", version.mcVersion(),
                "neoforge", version.neoForgeVersion(), "fml", version.fmlVersion()));
            require(version.mcVersion().equals("1.21.1") && version.neoForgeVersion().equals("21.1.249")
                && version.fmlVersion().equals("4.0.44"), "Native continuation was reviewed only for Minecraft 1.21.1, NeoForge 21.1.249 and FML 4.0.44");
            List<ModLoadingIssue> issues = ModLoader.getLoadingIssues();
            recordIssues(issues);
            require(issues.size() == 1, "Expected exactly one reviewed loading warning and no additional issue");
            ModLoadingIssue issue = issues.getFirst();
            require(issue.severity() == ModLoadingIssue.Severity.WARNING && ISSUE_KEY.equals(issue.translationKey())
                && issue.translationArgs().isEmpty() && issue.cause() == null,
                "The observed loader issue is an error or does not match the reviewed metadata-only warning");
            if (!artifactVerified) verifyArtifact(minecraft);
            require(issue.affectedPath() != null && issue.affectedPath().isAbsolute()
                && issue.affectedPath().toAbsolutePath().normalize().equals(expectedArtifact),
                "The warning does not affect the exact SHA-verified staged client artifact");
            if (callbackReturned != 0) return result(Status.WAITING, "Native Proceed returned; waiting for its original startup task to leave the warning screen");

            LoadingErrorScreen screen = (LoadingErrorScreen) minecraft.screen;
            ExtendedButton proceed = findProceed(screen);
            require(proceed != null, "The unique reviewed native Proceed button is not visible, enabled and in bounds");
            evidence.put("button", Map.of("label_key", BUTTON_KEY, "label", proceed.getMessage().getString(),
                "x", proceed.getX(), "y", proceed.getY(), "width", proceed.getWidth(), "height", proceed.getHeight()));
            require(displayedWarningMatches(screen), "The native warning list does not show exactly the reviewed artifact");
            if (!capture.capture(CAPTURE)) return result(Status.WAITING, "Waiting for the original warning screenshot to finish writing before invoking Proceed");
            captured = true;
            callbackAttempted = System.nanoTime();
            // The ordinary callback preserves ClientModLoader's captured initialScreensTask,
            // including the supplied native Quick Play context. Never replace that task.
            proceed.onPress();
            callbackReturned = System.nanoTime();
            return result(Status.WAITING, "Invoked the native Proceed callback after the original warning screenshot was written");
        } catch (IOException | RuntimeException error) {
            return fail("Native loading-warning verification/continuation failed: " + error.getClass().getSimpleName()
                + (error.getMessage() == null ? "" : ": " + error.getMessage()));
        }
    }

    private void verifyArtifact(Minecraft minecraft) throws IOException {
        require(previouslyVerifiedProvenanceSha.matches("[0-9a-f]{64}"), "Missing earlier client activation provenance checksum");
        Path provenancePath = Path.of(System.getProperty("unyieldingdex.smoke.provenance", ""));
        require(provenancePath.isAbsolute(), "Fullpack provenance path must be explicit and absolute");
        provenancePath = provenancePath.normalize();
        require(provenancePath.getParent() != null && provenancePath.getParent().getParent() != null
            && provenancePath.getFileName().toString().equals("fullpack-provenance.json")
            && provenancePath.getParent().getFileName().toString().equals("build"), "Unexpected disposable provenance location");
        byte[] provenanceBytes = readBounded(provenancePath, MAX_PROVENANCE_BYTES);
        String provenanceSha = sha256(provenanceBytes);
        require(provenanceSha.equals(previouslyVerifiedProvenanceSha), "Prepared provenance changed after client activation checks");
        JsonObject document = JsonParser.parseString(new String(provenanceBytes, StandardCharsets.UTF_8)).getAsJsonObject();
        require(document.get("schema").getAsInt() == 1 && document.get("runtime_ready").getAsBoolean()
            && document.get("preparation_status").getAsString().equals("ready"), "Prepared provenance is not ready");
        JsonArray entries = document.getAsJsonArray("manifest_entries");
        require(entries != null && entries.size() <= 2000, "Missing or oversized prepared manifest");
        List<JsonObject> matches = new ArrayList<>();
        for (JsonElement value : entries) {
            JsonObject row = value.getAsJsonObject();
            if (row.get("project_id").getAsInt() == 1390924 && row.get("file_id").getAsInt() == 8552908) matches.add(row);
        }
        require(matches.size() == 1, "Prepared manifest must contain exactly the reviewed Drippy artifact");
        JsonObject entry = matches.getFirst();
        require(entry.get("status").getAsString().equals("resolved") && entry.get("kind").getAsString().equals("mod")
            && entry.get("sha256").getAsString().equals(ARTIFACT_SHA) && entry.get("bytes").getAsInt() == ARTIFACT_BYTES,
            "Prepared artifact identity, status, size or checksum differs from the reviewed release");
        JsonArray sides = entry.getAsJsonArray("runtime_sides"), paths = entry.getAsJsonArray("staged_paths");
        require(sides != null && sides.size() == 1 && sides.get(0).getAsString().equals("client")
            && paths != null && paths.size() == 1 && paths.get(0).getAsString().equals(STAGED_PATH),
            "The reviewed artifact is not staged at the exact prepared client-only path");
        Path projectRoot = provenancePath.getParent().getParent();
        Path gameRoot = minecraft.gameDirectory.toPath().toAbsolutePath().normalize();
        require(gameRoot.equals(projectRoot.resolve("run-fullpack-client")), "Unexpected fullpack client game directory");
        expectedArtifact = projectRoot.resolve(STAGED_PATH).normalize();
        byte[] artifactBytes = readBounded(expectedArtifact, ARTIFACT_BYTES);
        String actualSha = sha256(artifactBytes);
        require(artifactBytes.length == ARTIFACT_BYTES && actualSha.equals(ARTIFACT_SHA), "Original staged artifact bytes do not match the exact reviewed SHA-256");
        evidence.put("artifact", Map.of("project_id", 1390924, "file_id", 8552908, "staged_path", STAGED_PATH,
            "bytes", artifactBytes.length, "sha256", actualSha, "unchanged_provenance_sha256", provenanceSha));
        artifactVerified = true;
    }

    private void recordIssues(List<ModLoadingIssue> issues) {
        evidence.put("issue_count", issues.size());
        evidence.put("error_count", issues.stream().filter(issue -> issue.severity() == ModLoadingIssue.Severity.ERROR).count());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (ModLoadingIssue issue : issues.stream().limit(16).toList()) {
            rows.add(Map.of("severity", issue.severity().name(), "translation_key", issue.translationKey(),
                "affected_basename", issue.affectedPath() == null || issue.affectedPath().getFileName() == null
                    ? "none" : issue.affectedPath().getFileName().toString(),
                "translation_argument_count", issue.translationArgs().size(),
                "cause_class", issue.cause() == null ? "none" : issue.cause().getClass().getName()));
        }
        evidence.put("issues", rows);
    }

    private static ExtendedButton findProceed(LoadingErrorScreen screen) {
        String label = FMLTranslations.parseMessage(BUTTON_KEY);
        ExtendedButton found = null;
        for (var child : screen.children()) {
            if (!(child instanceof ExtendedButton button) || !button.getMessage().getString().equals(label)
                || !button.visible || !button.active || button.getWidth() <= 0 || button.getHeight() <= 0
                || button.getX() < 0 || button.getY() < 0 || button.getX() + button.getWidth() > screen.width
                || button.getY() + button.getHeight() > screen.height) continue;
            if (found != null) return null;
            found = button;
        }
        return found;
    }

    private boolean displayedWarningMatches(LoadingErrorScreen screen) {
        int lists = 0, entries = 0;
        boolean mentionsArtifact = false;
        for (var child : screen.children()) {
            if (child instanceof LoadingErrorScreen.LoadingEntryList list) {
                lists++;
                entries += list.children().size();
                if (list.children().size() == 1) mentionsArtifact = list.children().getFirst().getNarration().getString().contains(ARTIFACT);
            }
        }
        evidence.put("displayed_warning_entry_count", entries);
        evidence.put("displayed_warning_mentions_pinned_artifact", mentionsArtifact);
        return lists == 1 && entries == 1 && mentionsArtifact;
    }

    private static byte[] readBounded(Path path, int maximum) throws IOException {
        require(Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS), "Expected a regular non-symlink fixture file");
        long size = Files.size(path);
        require(size > 0 && size <= maximum, "Fixture file exceeds its exact inspection bound");
        try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = input.readNBytes(maximum + 1);
            require(bytes.length == size && bytes.length <= maximum, "Fixture file changed during bounded inspection");
            return bytes;
        }
    }

    private static String sha256(byte[] bytes) throws IOException {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (NoSuchAlgorithmException impossible) { throw new IOException("SHA-256 unavailable", impossible); }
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
        report.put("status", status.name().toLowerCase(java.util.Locale.ROOT));
        report.put("detail", detail);
        report.put("original_warning_screenshot_label", CAPTURE);
        report.put("original_warning_screenshot_written", captured);
        report.put("artifact_verified", artifactVerified);
        report.put("native_callback_attempted", callbackAttempted != 0);
        report.put("native_callback_returned", callbackReturned != 0);
        report.put("native_callback_screen_transition_observed", callbackObserved != 0);
        report.put("polling_budget_seconds", 30);
        if (firstReadyPoll != 0) report.put("elapsed_from_first_ready_poll_ms", (System.nanoTime() - firstReadyPoll) / 1_000_000.0);
        if (callbackReturned != 0) report.put("native_callback_call_ms", (callbackReturned - callbackAttempted) / 1_000_000.0);
        report.put("scope", "Exactly one SHA-pinned metadata-only warning in the disposable client fixture. Existing visible Proceed callback only, after an original framebuffer capture; no suppressed issue, forced screen change or substitute Quick Play task. World success is assessed separately. External process/suite deadlines also bound native callback work.");
        return new Result(status, Map.copyOf(report));
    }
}
