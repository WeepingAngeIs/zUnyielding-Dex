package dev.anya.unyieldingdex.productionprobe;

import dev.anya.unyieldingdex.client.ClientModEvents;
import dev.anya.unyieldingdex.client.DexScreen;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.event.InputEvent;
import org.lwjgl.glfw.GLFW;

/** Read-only native-key/effect observations; never clicks a mapping or changes a screen. */
final class NativeKeyObservations {
    private static final List<Map<String, Object>> CHORDS = new ArrayList<>();
    private static ProbeEvidence evidence;
    private static Map<String, Object> current;
    private static List<Map<String, Object>> events;
    private static String effect;
    private static String lastState;

    private NativeKeyObservations() {}

    static String begin(ProbeEvidence output, Minecraft minecraft, String id, boolean reload) throws IOException {
        if (!ProductionProbe.nativeKeyObservationProfile() || CHORDS.size() >= 3 || !id.matches("[a-z-]{1,80}")
            || minecraft.screen != null || minecraft.getOverlay() != null || minecraft.level == null)
            throw new IOException("Native chord observation is outside the bounded native-entry/recovery world scope");
        evidence = output;
        effect = reload ? "resource-overlay" : "dex-screen";
        current = new LinkedHashMap<>();
        events = new ArrayList<>();
        current.put("schema", 1); current.put("observation_id", id);
        current.put("run_id", System.getenv("GITHUB_RUN_ID")); current.put("commit", System.getenv("GITHUB_SHA"));
        current.put("pid", ProcessHandle.current().pid()); current.put("product_sha256", ProductionProbe.PRODUCT_SHA);
        current.put("expected_effect", effect); current.put("events", events);
        current.put("effect_observed", false);
        current.put("scope", "Read-only NeoForge native key events, current modifier state and actual screen/overlay. No key mapping click, input replay, callback, screen setter or reload API.");
        CHORDS.add(current);
        evidence.report.put("native_key_chords", CHORDS);
        lastState = "";
        poll(minecraft);
        return id;
    }

    static void observe(Minecraft minecraft, InputEvent.Key event) throws IOException {
        if (current == null || events.size() >= 20 || !List.of(GLFW.GLFW_KEY_LEFT_CONTROL,
            GLFW.GLFW_KEY_RIGHT_CONTROL, GLFW.GLFW_KEY_J, GLFW.GLFW_KEY_F3, GLFW.GLFW_KEY_T).contains(event.getKey())) return;
        var observed = new LinkedHashMap<String, Object>();
        observed.put("key", event.getKey()); observed.put("scan_code", event.getScanCode());
        observed.put("action", event.getAction()); observed.put("modifiers", event.getModifiers());
        observed.put("control_down", Screen.hasControlDown());
        observed.put("f3_down", GLFW.glfwGetKey(minecraft.getWindow().getWindow(), GLFW.GLFW_KEY_F3) == GLFW.GLFW_PRESS);
        observed.put("dex_context_active", ClientModEvents.OPEN.getKeyConflictContext().isActive());
        observed.put("dex_modifier_active", ClientModEvents.OPEN.getKeyModifier().isActive(ClientModEvents.OPEN.getKeyConflictContext()));
        observed.put("screen", name(minecraft.screen)); observed.put("overlay", name(minecraft.getOverlay()));
        observed.put("elapsed_millis", evidence.elapsedMillis());
        events.add(observed);
        poll(minecraft);
        write();
    }

    static void poll(Minecraft minecraft) throws IOException {
        if (current == null) return;
        String state = name(minecraft.screen) + " / " + name(minecraft.getOverlay());
        if (state.equals(lastState)) return;
        lastState = state;
        current.put("screen", name(minecraft.screen)); current.put("overlay", name(minecraft.getOverlay()));
        current.put("minecraft_window_active", minecraft.isWindowActive());
        current.put("glfw_focused", GLFW.glfwGetWindowAttrib(minecraft.getWindow().getWindow(), GLFW.GLFW_FOCUSED) == GLFW.GLFW_TRUE);
        if (!Boolean.TRUE.equals(current.get("effect_observed")) && (effect.equals("dex-screen")
            ? minecraft.screen instanceof DexScreen : minecraft.getOverlay() != null)) {
            current.put("effect_observed", true);
            current.put("effect_elapsed_millis", evidence.elapsedMillis());
            current.put("effect_screen", name(minecraft.screen)); current.put("effect_overlay", name(minecraft.getOverlay()));
        }
        write();
    }

    private static void write() throws IOException { evidence.write("production-native-key-observations.json", current); }
    private static String name(Object object) { return object == null ? "none" : object.getClass().getName(); }
}
