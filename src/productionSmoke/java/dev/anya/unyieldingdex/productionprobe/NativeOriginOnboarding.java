package dev.anya.unyieldingdex.productionprobe;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;

/**
 * Production-CI-only native NeoOrigins 2.2.27 onboarding. Call only after world, resource
 * stack and native Dex data readiness, on the client thread, once per tick.
 *
 * All changes go through existing visible widgets and their native callbacks.
 * Reflection only reads public metadata/state; no NeoOrigins compile dependency,
 * direct payload, attachment mutation, private field access or forced screen close.
 * Verified source: CyberDay1/NeoOrigins commit af467a3bc118f6bbc0970d68f7e03fa631d7e6f2.
 */
public final class NativeOriginOnboarding {
    public enum Status { NOT_APPLICABLE, WAITING, COMPLETE, FAILED }

    /** Queue the requested frame capture once; return true only after it succeeds. */
    @FunctionalInterface
    public interface ScreenshotGate {
        boolean capture(String label);
    }

    public record Result(Status status, Map<String, Object> evidence) {
        public boolean complete() { return status == Status.COMPLETE; }
        public boolean failed() { return status == Status.FAILED; }
    }

    private record Choice(String layer, String origin, String nameKey, String screenshot) {}

    private static final String MOD_ID = "neoorigins";
    private static final String VERSION = "2.2.27";
    private static final String SCREEN = "com.cyberday1.neoorigins.screen.OriginSelectionScreen";
    private static final String ROW = "com.cyberday1.neoorigins.screen.OriginButton";
    private static final String STATE = "com.cyberday1.neoorigins.client.ClientOriginState";
    private static final String CONFIRM_KEY = "gui.neoorigins.button.confirm";
    private static final String SEARCH_KEY = "gui.neoorigins.search.label";
    private static final long MAX_WAIT_NANOS = 60_000_000_000L;
    private static final Choice HUMAN = new Choice("neoorigins:origin", "neoorigins:human",
        "origins.neoorigins.human.name", "native-origin-human-selected");
    private static final Choice NITWIT = new Choice("neoorigins:class", "neoorigins:class_nitwit",
        "origins.neoorigins.class_nitwit.name", "native-origin-nitwit-selected");
    private static final Map<String, String> EXPECTED = Map.of(
        HUMAN.layer(), HUMAN.origin(), NITWIT.layer(), NITWIT.origin());

    private final Map<String, String> confirmedByUi = new LinkedHashMap<>();
    private final List<String> screenshots = new ArrayList<>();
    private Map<String, String> nativeChoices = Map.of();
    private Method getOrigins;
    private Method hadAllOrigins;
    private Method rowOrigin;
    private Method originId;
    private Method rowSelected;
    private long firstReadyPoll;
    private long pollCount;
    private long selectedAtPoll = -1;
    private Choice selectedChoice;
    private String screenClass = "none";
    private boolean screenSeen;
    private boolean serverConfirmed;
    private String failure;

    /** The caller owns the overall resource/readiness deadlines and screenshot writer. */
    public Result poll(Minecraft minecraft, ScreenshotGate capture) {
        Objects.requireNonNull(minecraft);
        Objects.requireNonNull(capture);
        if (!ProductionProbe.side("client")
            || !net.neoforged.fml.loading.FMLLoader.isProduction()
            || !net.neoforged.fml.loading.FMLEnvironment.production) {
            return result(Status.NOT_APPLICABLE, "Disabled outside the explicit installed-release production client fixture");
        }
        if (failure != null) return result(Status.FAILED, failure);
        screenClass = minecraft.screen == null ? "none" : minecraft.screen.getClass().getName();
        if (minecraft.player == null || minecraft.level == null || minecraft.getOverlay() != null) {
            return result(Status.WAITING, "World or resource overlay is not ready; no onboarding action");
        }
        var container = ModList.get().getModContainerById(MOD_ID);
        if (container.isEmpty()) return fail("The fullpack fixture requires the reviewed NeoOrigins artifact");
        if (!VERSION.equals(container.get().getModInfo().getVersion().toString())) {
            return fail("Native onboarding is reviewed only for NeoOrigins " + VERSION);
        }
        if (firstReadyPoll == 0) firstReadyPoll = System.nanoTime();
        pollCount++;
        if (System.nanoTime() - firstReadyPoll > MAX_WAIT_NANOS) {
            return fail(serverConfirmed
                ? "NeoOrigins confirmed its choices, but its native picker or completion capture did not finish within 60 seconds after readiness"
                : "Native onboarding did not receive server-confirmed completion within 60 seconds after readiness");
        }
        try {
            loadReadMethods();
            readNativeState();
            // Never overwrite another choice or invent a choice for an extra layer.
            for (var choice : nativeChoices.entrySet()) {
                if (!Objects.equals(EXPECTED.get(choice.getKey()), choice.getValue())) {
                    return fail("Observed an unreviewed existing native layer/choice: " + choice.getKey());
                }
            }
            if (serverConfirmed) {
                if (!nativeChoices.equals(EXPECTED)) {
                    return fail("Native completion flag does not contain the two reviewed neutral choices");
                }
                if (SCREEN.equals(screenClass)) {
                    return result(Status.WAITING, "Server confirmed choices; waiting for the native picker to close itself");
                }
                if (!captured(capture, "native-origin-complete")) {
                    return result(Status.WAITING, "Waiting for the completed native onboarding screenshot");
                }
                return result(Status.COMPLETE, "Native server-synced state confirms Human and Nitwit");
            }
            if (!SCREEN.equals(screenClass)) {
                return result(Status.WAITING, "Waiting for the native origin picker or its server confirmation");
            }
            screenSeen = true;
            Screen screen = minecraft.screen;
            Choice choice = !nativeChoices.containsKey(HUMAN.layer()) ? HUMAN
                : !nativeChoices.containsKey(NITWIT.layer()) ? NITWIT : null;
            if (choice == null) {
                return result(Status.WAITING, "Choices are locally optimistic; waiting for server-confirmed completion");
            }
            Button row = findVisibleOrigin(screen, choice.origin());
            if (row == null) {
                EditBox search = findSearch(screen);
                if (search == null) return fail("The reviewed native search widget is not visible");
                String query = Component.translatable(choice.nameKey()).getString();
                if (search.getValue().equals(query)) {
                    return fail("The reviewed neutral origin is absent from the visible native search results");
                }
                // Existing widget's ordinary responder rebuilds the filtered visible rows.
                // Reacquire widgets on the next poll; the responder replaces their instances.
                search.setValue(query);
                return result(Status.WAITING, "Used the native search widget to reveal " + choice.origin());
            }
            if (!choice.equals(selectedChoice) || !Boolean.TRUE.equals(rowSelected.invoke(row))) {
                row.onPress();
                if (!Boolean.TRUE.equals(rowSelected.invoke(row))) {
                    return fail("The native origin-row callback did not select the reviewed choice");
                }
                selectedChoice = choice;
                selectedAtPoll = pollCount;
                return result(Status.WAITING, "Selected visible native row " + choice.origin());
            }
            // At least one later tick, then a successful actual framebuffer capture,
            // must separate row selection from the native Confirm callback.
            if (pollCount <= selectedAtPoll || !captured(capture, choice.screenshot())) {
                return result(Status.WAITING, "Waiting for the selected native choice screenshot");
            }
            Button confirm = findConfirm(screen);
            if (confirm == null) return fail("The native Confirm button is not uniquely visible and active");
            confirm.onPress();
            confirmedByUi.put(choice.layer(), choice.origin());
            selectedChoice = null;
            return result(Status.WAITING, "Confirmed " + choice.origin() + " through its native UI callback");
        } catch (ReflectiveOperationException | RuntimeException error) {
            return fail("Native onboarding inspection/callback failed: " + error.getClass().getSimpleName()
                + (error.getMessage() == null ? "" : ": " + error.getMessage()));
        }
    }

    private void loadReadMethods() throws ReflectiveOperationException {
        if (getOrigins != null) return;
        Class<?> state = Class.forName(STATE);
        getOrigins = state.getMethod("getOrigins");
        hadAllOrigins = state.getMethod("isHadAllOrigins");
        Class<?> row = Class.forName(ROW);
        rowOrigin = row.getMethod("getOrigin");
        rowSelected = row.getMethod("isSelected");
        originId = rowOrigin.getReturnType().getMethod("id");
    }

    private void readNativeState() throws ReflectiveOperationException {
        Object value = getOrigins.invoke(null);
        if (!(value instanceof Map<?, ?> map) || map.size() > 64) {
            throw new IllegalStateException("Unexpected native origin-state map");
        }
        Map<String, String> observed = new LinkedHashMap<>();
        for (var entry : map.entrySet()) {
            if (!(entry.getKey() instanceof ResourceLocation layer)
                || !(entry.getValue() instanceof ResourceLocation origin)) {
                throw new IllegalStateException("Unexpected native origin-state identity");
            }
            observed.put(layer.toString(), origin.toString());
        }
        nativeChoices = Map.copyOf(observed);
        Object complete = hadAllOrigins.invoke(null);
        if (!(complete instanceof Boolean flag)) {
            throw new IllegalStateException("Unexpected native completion flag");
        }
        serverConfirmed = flag;
    }

    private Button findVisibleOrigin(Screen screen, String wanted) throws ReflectiveOperationException {
        Button found = null;
        for (var child : screen.children()) {
            if (!(child instanceof Button button) || !ROW.equals(child.getClass().getName())
                || !visible(button, screen)) continue;
            Object id = originId.invoke(rowOrigin.invoke(button));
            if (id instanceof ResourceLocation location && wanted.equals(location.toString())) {
                if (found != null) throw new IllegalStateException("Duplicate visible native origin row");
                found = button;
            }
        }
        return found;
    }

    private static EditBox findSearch(Screen screen) {
        EditBox found = null;
        String label = Component.translatable(SEARCH_KEY).getString();
        for (var child : screen.children()) {
            if (child instanceof EditBox edit && visible(edit, screen) && label.equals(edit.getMessage().getString())) {
                if (found != null) return null;
                found = edit;
            }
        }
        return found;
    }

    private static Button findConfirm(Screen screen) {
        Button found = null;
        String label = Component.translatable(CONFIRM_KEY).getString();
        for (var child : screen.children()) {
            if (child instanceof Button button && visible(button, screen) && label.equals(button.getMessage().getString())) {
                if (found != null) return null;
                found = button;
            }
        }
        return found;
    }

    private static boolean visible(AbstractWidget widget, Screen screen) {
        return widget.visible && widget.active && widget.getWidth() > 0 && widget.getHeight() > 0
            && widget.getX() >= 0 && widget.getY() >= 0
            && widget.getX() + widget.getWidth() <= screen.width
            && widget.getY() + widget.getHeight() <= screen.height;
    }

    private boolean captured(ScreenshotGate capture, String label) {
        if (screenshots.contains(label)) return true;
        if (!capture.capture(label)) return false;
        screenshots.add(label);
        return true;
    }

    private Result fail(String reason) {
        failure = reason;
        return result(Status.FAILED, reason);
    }

    private Result result(Status status, String detail) {
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("status", status.name().toLowerCase(java.util.Locale.ROOT));
        report.put("detail", detail);
        report.put("reviewed_mod_version", VERSION);
        report.put("reviewed_project_file", "1495375/8839526");
        report.put("reviewed_sha256", "731e35d0623207b32431026ca0bf3a69626ae2abc07ac9706245373d0fc9a0d7");
        report.put("screen_seen", screenSeen);
        report.put("screen_class", screenClass);
        report.put("confirmed_through_native_ui", Map.copyOf(confirmedByUi));
        report.put("observed_native_choices", nativeChoices);
        report.put("server_confirmed_completion", serverConfirmed);
        report.put("screenshots_completed", List.copyOf(screenshots));
        report.put("polls_after_readiness", pollCount);
        report.put("scope", "Disposable CI player; native visible widgets and callbacks only. Human has no initial powers but later evolution tiers can add powers; Nitwit has no powers. No direct packet, attachment or forced screen-close mutation");
        return new Result(status, Map.copyOf(report));
    }
}
