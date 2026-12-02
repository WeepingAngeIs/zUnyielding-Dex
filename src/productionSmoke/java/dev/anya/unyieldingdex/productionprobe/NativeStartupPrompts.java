package dev.anya.unyieldingdex.productionprobe;

import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLLoader;
import org.lwjgl.glfw.GLFW;

/**
 * Only the two original first-run prompts observed in production run 46812604678.
 * No forced screen/window close, private state write, update, or welcome-setting edit.
 * Public APIs and native callback branches were inspected in the exact pinned JARs.
 */
final class NativeStartupPrompts {
    enum Status { CLEAR, WAITING, FAILED }
    record Result(Status status, Map<String, Object> evidence) {}
    @FunctionalInterface interface ScreenshotGate { boolean capture(String label); }

    private static final String HANDLER = "de.keksuccino.fancymenu.util.rendering.ui.pipwindow.PiPWindowHandler";
    private static final String WINDOW = "de.keksuccino.fancymenu.util.rendering.ui.pipwindow.PiPWindow";
    private static final String WELCOME = "de.keksuccino.fancymenu.WelcomeWindowBody";
    private static final String XAERO = "xaero.lib.client.gui.GuiUpdateAll";
    private static final String WELCOME_BEFORE = "native-fancymenu-welcome-before-close";
    private static final String WELCOME_AFTER = "native-fancymenu-welcome-closed";
    private static final String XAERO_BEFORE = "native-xaero-update-before-no";
    private static final String XAERO_AFTER = "native-xaero-update-dismissed";
    private static final long MAX_WAIT_NANOS = 45_000_000_000L;
    private static final long WELCOME_SETTLE_NANOS = 1_000_000_000L;
    private static final Map<String, String> CLASS_HASHES = Map.of(
        HANDLER, "116b081d33ee3bed4fe4dcffcceaecf5cb93dadffeefa4f0626680e64502769a",
        WINDOW, "06af875ec944e5f0f36c25f9cea7d2a561e1fa6f7bd2436b6404e6abc77b129c",
        WELCOME, "f3c394345d3b1b5ce6c37909753f4311e2a8f206245bf1986c857e03d61a4909",
        XAERO, "49911d53b9b053eeaa0739bf189d0adbc0e7bd8e144a794cf55d0363244fb533");

    private final ProbeEvidence output;
    private final List<Map<String, Object>> actions = new ArrayList<>();
    private final List<Map<String, Object>> classProofs = new ArrayList<>();
    private final List<String> screenshots = new ArrayList<>();
    private final Map<String, Object> observed = new LinkedHashMap<>();
    private Object handler;
    private Class<?> handlerClass, windowClass;
    private boolean fancyVerified, xaeroVerified;
    private boolean welcomeSeen, welcomeAttempted, welcomeReturned, welcomeClosed;
    private boolean xaeroSeen, xaeroAttempted, xaeroReturned, xaeroClosed;
    private long started;
    private WelcomeGeometry welcomeGeometry;
    private long welcomeGeometrySince;
    private String failure;

    private record WelcomeGeometry(int x, int y, int width, int height, int border, int titleHeight,
                                   int logicalWidth, int logicalHeight, double guiScale, String screen) {}

    NativeStartupPrompts(ProbeEvidence output) { this.output = output; }

    Result poll(Minecraft minecraft, ScreenshotGate capture) {
        if (failure != null) return result(Status.FAILED, failure);
        try {
            require(ProductionProbe.side("client") && FMLLoader.isProduction() && FMLEnvironment.production,
                "Native prompt continuation requires the explicitly enabled installed-release client fixture");
            if (minecraft.getOverlay() != null) return result(Status.WAITING, "Native loading overlay is still present; no prompt input");
            prepareFancyReadApi();
            List<?> windows = windows();
            Object welcome = null;
            List<Map<String, Object>> visible = new ArrayList<>();
            for (Object window : windows) {
                require(windowClass.isInstance(window), "Unexpected FancyMenu PiP window type");
                if (!bool(window, "isVisible")) continue;
                Object body = invoke(window, "getScreen");
                String bodyClass = body == null ? "none" : body.getClass().getName();
                visible.add(Map.of("window_class", window.getClass().getName(), "body_class", bodyClass,
                    "title", title(window), "blocks_minecraft_inputs", bool(window, "isBlockingMinecraftScreenInputs")));
                if (bodyClass.equals(WELCOME)) {
                    require(welcome == null, "More than one welcome window is visible");
                    welcome = window;
                }
            }
            observed.put("visible_fancymenu_windows", visible);
            observed.put("minecraft_screen", screenName(minecraft));
            if (welcome != null || (minecraft.screen != null && minecraft.screen.getClass().getName().equals(XAERO))) {
                if (started == 0) started = System.nanoTime();
            }
            if (started != 0 && System.nanoTime() - started > MAX_WAIT_NANOS && !(welcomeClosed && xaeroClosed)) {
                return fail("Observed native startup prompt continuation exceeded its 45-second budget");
            }
            if (welcome != null) return closeWelcome(minecraft, welcome, capture);
            if (welcomeAttempted && !welcomeClosed) {
                require(welcomeReturned, "Welcome mouse callback did not return normally");
                if (!captured(capture, WELCOME_AFTER)) return result(Status.WAITING, "Recording the actual screen after native welcome close");
                welcomeClosed = true;
                observed.put("screen_after_welcome_close", screenName(minecraft));
                observed.put("welcome_window_absent_after_native_callback", true);
                checkpoint("native-welcome-close-observed");
            }
            boolean blocked = (Boolean) handlerClass.getMethod("isAnyWindowBlockingMinecraftScreenInputs").invoke(handler);
            observed.put("fancymenu_blocks_minecraft_input", blocked);
            if (blocked) return fail("An unreviewed FancyMenu modal still blocks the native Minecraft screen");
            if (minecraft.screen != null && minecraft.screen.getClass().getName().equals(XAERO)) {
                return dismissXaero(minecraft, capture);
            }
            if (xaeroAttempted && !xaeroClosed) {
                require(xaeroReturned, "Xaero No callback did not return normally");
                require(minecraft.screen instanceof TitleScreen, "Xaero's native No callback did not return to a native title screen");
                if (!captured(capture, XAERO_AFTER)) return result(Status.WAITING, "Recording the actual native title after declining the update");
                xaeroClosed = true;
                observed.put("screen_after_xaero_no", screenName(minecraft));
                checkpoint("native-xaero-no-observed");
            }
            return result(Status.CLEAR, "No reviewed startup prompt currently blocks the native title flow");
        } catch (Exception error) {
            return fail(error.getClass().getName() + ": " + error.getMessage());
        }
    }

    private void prepareFancyReadApi() throws Exception {
        if (fancyVerified) return;
        requireVersion("fancymenu", "3.9.12");
        handlerClass = verifiedClass(HANDLER);
        windowClass = verifiedClass(WINDOW);
        verifiedClass(WELCOME);
        handler = handlerClass.getField("INSTANCE").get(null);
        require(handler != null, "The native FancyMenu window handler is absent");
        fancyVerified = true;
    }

    private Result closeWelcome(Minecraft minecraft, Object welcome, ScreenshotGate capture) throws Exception {
        welcomeSeen = true;
        if (welcomeAttempted) return result(Status.WAITING, "Waiting for the native titlebar close callback to remove its window");
        require(welcome.getClass() == windowClass, "Unexpected welcome PiP window subclass");
        require(title(welcome).equals(Component.translatable("fancymenu.welcome.screen.title").getString()),
            "The visible FancyMenu window is not the reviewed welcome title");
        require(bool(welcome, "isClosable") && !bool(welcome, "isInputLocked"), "The actual welcome titlebar close control is not actionable");
        int x = number(welcome, "getX"), y = number(welcome, "getY");
        int width = number(welcome, "getWidth"), height = number(welcome, "getHeight");
        int border = number(welcome, "getBodyX") - x;
        int titleHeight = number(welcome, "getBodyY") - y - border;
        require(x >= 0 && y >= 0 && width > 0 && height > 0 && border >= 0 && titleHeight >= 4 && titleHeight <= 64
            && x + width <= minecraft.getWindow().getGuiScaledWidth() && y + height <= minecraft.getWindow().getGuiScaledHeight(),
            "The actual welcome window/titlebar bounds are not within the native GUI canvas");
        // Run 21 caught the welcome body during its initial layout/underlying-screen transition.
        // Observe a settled native window before requesting its original frame or sending input.
        var geometry = new WelcomeGeometry(x, y, width, height, border, titleHeight,
            minecraft.getWindow().getGuiScaledWidth(), minecraft.getWindow().getGuiScaledHeight(),
            minecraft.getWindow().getGuiScale(), screenName(minecraft));
        long now = System.nanoTime();
        if (!geometry.equals(welcomeGeometry)) {
            welcomeGeometry = geometry;
            welcomeGeometrySince = now;
        }
        long settledNanos = now - welcomeGeometrySince;
        observed.put("welcome_geometry_stable_millis", settledNanos / 1_000_000.0);
        observed.put("welcome_geometry_required_stable_millis", WELCOME_SETTLE_NANOS / 1_000_000L);
        if (settledNanos < WELCOME_SETTLE_NANOS) {
            return result(Status.WAITING, "Waiting one second for the actual welcome window, GUI scale and underlying screen to settle before capture or input");
        }
        // Exact pinned PiPWindow hit-test: its close slot is the rightmost title-height square,
        // inset by the border. Public body geometry supplies the scaled border/title height.
        double clickX = x + width - border - titleHeight / 2.0;
        double clickY = y + border + titleHeight / 2.0;
        require(handlerClass.getMethod("getTopWindowAt", double.class, double.class).invoke(handler, clickX, clickY) == welcome,
            "The actual close slot is not on the top visible FancyMenu window");
        require((Boolean) handlerClass.getMethod("canMouseReachWindow", windowClass, double.class, double.class)
            .invoke(handler, welcome, clickX, clickY), "The native handler reports the close slot occluded or input-blocked");
        var action = new LinkedHashMap<String, Object>();
        action.put("kind", "fancymenu-welcome-titlebar-close");
        action.put("window_class", welcome.getClass().getName());
        action.put("body_class", WELCOME);
        action.put("window_title", title(welcome));
        action.put("control", "Visible titlebar close X; Open Documentation button is not activated");
        action.put("window_bounds", Map.of("x", x, "y", y, "width", width, "height", height,
            "scaled_border", border, "scaled_title_height", titleHeight));
        action.put("input_point", Map.of("logical_x", clickX, "logical_y", clickY,
            "physical_x", clickX * minecraft.getWindow().getGuiScale(), "physical_y", clickY * minecraft.getWindow().getGuiScale()));
        action.put("geometry_basis", "Actual public window/body getters and the pinned PiPWindow close-slot hit-test; no fixed screenshot coordinate");
        action.put("geometry_stable_millis_before_input", settledNanos / 1_000_000.0);
        action.put("method", HANDLER + ".mouseClicked(double,double,int), then .mouseReleased(double,double,int)");
        action.put("native_side_effect", "The pinned ordinary welcome-close hook requests https://docs.fancymenu.net via xdg-open on Linux and updates its own welcome option. The probe does not call the documentation button, edit that option, suppress the hook, or assert browser success. Any logged opener failure remains in the client log.");
        observed.put("welcome_action_candidate", action);
        if (!captured(capture, WELCOME_BEFORE)) return result(Status.WAITING, "Writing the original visible welcome modal before its close input");
        welcomeAttempted = true;
        action.put("attempted", true);
        actions.add(action);
        checkpoint("native-welcome-close-input-attempted");
        long begin = System.nanoTime();
        boolean consumed = (Boolean) handlerClass.getMethod("mouseClicked", double.class, double.class, int.class)
            .invoke(handler, clickX, clickY, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        handlerClass.getMethod("mouseReleased", double.class, double.class, int.class)
            .invoke(handler, clickX, clickY, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        action.put("native_mouse_press_consumed", consumed);
        action.put("callback_millis", (System.nanoTime() - begin) / 1_000_000.0);
        action.put("screen_after_callback", screenName(minecraft));
        require(consumed, "The native FancyMenu mouse handler did not consume the close-slot input");
        welcomeReturned = true;
        checkpoint("native-welcome-close-input-returned");
        return result(Status.WAITING, "Native close-slot mouse input returned; observing window removal before any underlying Xaero input");
    }

    private Result dismissXaero(Minecraft minecraft, ScreenshotGate capture) throws Exception {
        xaeroSeen = true;
        if (xaeroAttempted) return result(Status.WAITING, "Waiting for the native Xaero No callback's title transition");
        if (!xaeroVerified) {
            requireVersion("xaerolib", "1.7.3");
            requireVersion("xaerominimap", "26.5.0");
            requireVersion("xaeroworldmap", "1.46.0");
            verifiedClass(XAERO);
            xaeroVerified = true;
        }
        Screen screen = minecraft.screen;
        require(screen instanceof ConfirmScreen && screen.getClass().getName().equals(XAERO), "Unexpected native update-confirmation screen");
        require(screen.getTitle().getString().startsWith("These mods are out-of-date:"), "The actual Xaero prompt has an unreviewed title");
        String wanted = Component.translatable("gui.no").getString();
        Button no = null;
        List<Map<String, Object>> controls = new ArrayList<>();
        for (var child : screen.children()) if (child instanceof AbstractWidget widget && widget.visible) {
            require(controls.size() < 64, "Unexpected number of native update controls");
            controls.add(widget(widget));
            if (widget instanceof Button button && button.active && inBounds(button, screen) && button.getMessage().getString().equals(wanted)) {
                require(no == null, "Multiple active native No controls");
                no = button;
            }
        }
        observed.put("xaero_title", screen.getTitle().getString());
        observed.put("xaero_controls", controls);
        require(no != null, "The unique visible active native No button is unavailable");
        if (!captured(capture, XAERO_BEFORE)) return result(Status.WAITING, "Writing the original uncovered Xaero prompt before declining updates");
        var action = new LinkedHashMap<String, Object>();
        action.put("kind", "xaero-update-declined");
        action.put("screen_class", screen.getClass().getName());
        action.put("control", widget(no));
        action.put("label_key", "gui.no");
        action.put("method", no.getClass().getName() + ".onPress()");
        action.put("reviewed_branch", "Inherited ConfirmScreen No delivers false to GuiUpdateAll.confirmResult; the false branch only returns through Minecraft.setScreen(null). No auto-update, mod-page, changelog, ignore-version, download or installation branch is activated.");
        action.put("fancymenu_input_blocker_absent", true);
        xaeroAttempted = true;
        actions.add(action);
        checkpoint("native-xaero-no-attempted");
        long begin = System.nanoTime();
        no.onPress();
        xaeroReturned = true;
        action.put("callback_millis", (System.nanoTime() - begin) / 1_000_000.0);
        action.put("screen_after_callback", screenName(minecraft));
        checkpoint("native-xaero-no-returned");
        return result(Status.WAITING, "Native visible No callback returned; observing its original title-screen transition");
    }

    private Class<?> verifiedClass(String name) throws Exception {
        Class<?> type = Class.forName(name);
        byte[] bytes;
        try (var input = type.getResourceAsStream("/" + name.replace('.', '/') + ".class")) {
            require(input != null, "Native inspected class resource is unavailable: " + name);
            bytes = input.readNBytes(1024 * 1024 + 1);
        }
        String sha = ProbeEvidence.sha256(bytes);
        require(bytes.length <= 1024 * 1024 && sha.equals(CLASS_HASHES.get(name)), "The native prompt class differs from its exact inspected release: " + name);
        var source = type.getProtectionDomain().getCodeSource();
        classProofs.add(Map.of("class", name, "class_resource_sha256", sha,
            "code_source", source == null ? "unavailable" : source.getLocation().toExternalForm()));
        return type;
    }

    private static void requireVersion(String id, String version) {
        var mod = ModList.get().getModContainerById(id);
        require(mod.isPresent() && mod.get().getModInfo().getVersion().toString().equals(version),
            "Native continuation was reviewed only for " + id + " " + version);
    }

    private List<?> windows() throws Exception {
        Object value = handlerClass.getMethod("getOpenWindows").invoke(handler);
        require(value instanceof List<?> list && list.size() <= 16, "Unexpected native FancyMenu window collection");
        return List.copyOf((List<?>) value);
    }

    private static Object invoke(Object object, String name) throws Exception {
        Method method = object.getClass().getMethod(name);
        return method.invoke(object);
    }
    private static boolean bool(Object object, String name) throws Exception { return (Boolean) invoke(object, name); }
    private static int number(Object object, String name) throws Exception { return ((Number) invoke(object, name)).intValue(); }
    private static String title(Object object) throws Exception { return ((Component) invoke(object, "getTitle")).getString(); }
    private static String screenName(Minecraft minecraft) { return minecraft.screen == null ? "none" : minecraft.screen.getClass().getName(); }
    private static boolean inBounds(AbstractWidget widget, Screen screen) {
        return widget.getX() >= 0 && widget.getY() >= 0 && widget.getWidth() > 0 && widget.getHeight() > 0
            && widget.getX() + widget.getWidth() <= screen.width && widget.getY() + widget.getHeight() <= screen.height;
    }
    private static Map<String, Object> widget(AbstractWidget widget) {
        return Map.of("class", widget.getClass().getName(), "label", widget.getMessage().getString(), "x", widget.getX(),
            "y", widget.getY(), "width", widget.getWidth(), "height", widget.getHeight(), "visible", widget.visible, "active", widget.active);
    }
    private boolean captured(ScreenshotGate gate, String label) {
        if (screenshots.contains(label)) return true;
        if (!gate.capture(label)) return false;
        screenshots.add(label);
        return true;
    }
    private static void require(boolean condition, String reason) {
        if (!condition) throw new IllegalStateException(reason);
    }
    private void checkpoint(String state) throws IOException {
        output.report.put("native_startup_prompts", snapshot());
        output.checkpoint(state);
    }
    private Result fail(String reason) { failure = reason; return result(Status.FAILED, reason); }
    private Result result(Status status, String detail) {
        var report = new LinkedHashMap<>(snapshot());
        report.put("status", status.name().toLowerCase(java.util.Locale.ROOT));
        report.put("detail", detail);
        return new Result(status, Map.copyOf(report));
    }
    private Map<String, Object> snapshot() {
        var report = new LinkedHashMap<String, Object>();
        report.put("reviewed_fancymenu", Map.of("version", "3.9.12", "project_file", "367706/8752297",
            "sha256", "fd0f446c22bb42a0a3ac5cbdcb614abcba5a70f99e2a0cda6556a8efad2859a5"));
        report.put("reviewed_xaerolib", Map.of("version", "1.7.3", "nested_jar_sha256",
            "010dc4c2ff154aa8ba04c779600658b77ac0003eee3a98ac9453f6e7acd28898"));
        report.put("class_proofs", List.copyOf(classProofs));
        report.put("observed", Map.copyOf(observed));
        report.put("actions", List.copyOf(actions));
        report.put("screenshots_completed", List.copyOf(screenshots));
        report.put("welcome_seen", welcomeSeen);
        report.put("welcome_close_attempted", welcomeAttempted);
        report.put("welcome_close_callback_returned", welcomeReturned);
        report.put("welcome_close_observed", welcomeClosed);
        report.put("xaero_seen", xaeroSeen);
        report.put("xaero_no_attempted", xaeroAttempted);
        report.put("xaero_no_callback_returned", xaeroReturned);
        report.put("xaero_no_title_transition_observed", xaeroClosed);
        report.put("polling_budget_seconds", 45);
        report.put("scope", "Programmatic input through the exact native FancyMenu mouse handler and visible Xaero No widget callback, after original screenshots. No private field write, forced close, direct screen replacement or update/install action. External physical Ctrl+J Dex entry is verified separately.");
        if (started != 0) report.put("elapsed_since_first_observed_prompt_millis", (System.nanoTime() - started) / 1_000_000.0);
        return report;
    }
}
