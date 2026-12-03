package dev.anya.unyieldingdex.productionprobe;

import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.client.CobblemonClient;
import dev.anya.unyieldingdex.client.ClientData;
import dev.anya.unyieldingdex.client.ClientRuntime;
import dev.anya.unyieldingdex.client.DexScreen;
import dev.anya.unyieldingdex.client.portrait.PortraitRequest;
import dev.anya.unyieldingdex.client.portrait.PortraitService;
import dev.anya.unyieldingdex.data.DexData;
import dev.anya.unyieldingdex.data.client.ClientProgress;
import java.io.IOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.lwjgl.glfw.GLFW;

/** Observes actual XTest input; never calls product widgets or mutates their state. */
final class NativeDexInteractions {
    @FunctionalInterface interface Capture { boolean take(String label, String scenario); }
    private final ProbeEvidence evidence;
    private final Capture capture;
    private final Map<String, Object> report = new LinkedHashMap<>();
    private final List<Map<String, Object>> actions = new ArrayList<>();
    private final List<Map<String, Object>> wheelEvents = new ArrayList<>();
    private final boolean coldProfile = ProductionProbe.coldGui3Profile();
    private final boolean worldProfile = ProductionProbe.worldVisibilityProfile();
    private final boolean resumeWorldProfile = ProductionProbe.worldVisibilityResumeProfile();
    private final boolean filterProfile = ProductionProbe.compactSearchFilterProfile();
    private final boolean progressProfile = ProductionProbe.compactProgressFilterProfile();
    private final Map<String, Object> journalReport = new LinkedHashMap<>();
    private final List<Map<String, Object>> journalStates = new ArrayList<>();
    private Map<String, String> journalBaseline;
    private Map<String, Object> journalOtherControls;
    private final Map<String, Object> filterReport = new LinkedHashMap<>();
    private final List<Map<String, Object>> filterStates = new ArrayList<>();
    private List<String> filterBaseline, queryExpected, combinedExpected, bugExpected;
    private Map<String, Object> filterUnrelated;
    private List<String> filterProgress;
    private Object visibilityLevel, visibilityConnection;
    private long visibilityWorldTick;
    private int scaleIndex, step, requestSequence, pendingId, resizeTicks;
    private boolean acknowledged, compactResizing;
    private long requestStarted, acknowledgedAt;
    private int acknowledgedTicks;
    private String pendingDigest, expectedSelection;
    private List<String> firstRows;

    NativeDexInteractions(ProbeEvidence evidence, Capture capture) {
        this.evidence = evidence;
        this.capture = capture;
        report.put("scope", "Real XTest mouse hits, wheel events and literal search typing through the installed packaged candidate. Reflection only reads layout/selection/scroll state; it never writes fields or invokes product callbacks.");
        report.put("inputs", actions);
        report.put("wheel_events", wheelEvents);
        report.put("input_settle_policy", "One native input per sequence; retain wheel pointer on its viewport and observe at least500ms plus three client ticks after acknowledgment before assessing state. No event replay or callback substitute.");
        report.put("audible_narration", "not tested; Linux narrator unavailable in prior fixture");
        report.put("anya_actual_settings", "unknown; only the explicitly recorded disposable CI settings are observed");
        report.put("profile", coldProfile ? "cold-gui3" : "native-ui");
        if (coldProfile) {
            report.put("scope", "First native Ctrl+J opening from a fresh profile saved at GUI3 before launch. No GUI-scale mutation or window resize by the probe; one real search-field hit/typing and one Close hit. Run27's mouse/wheel matrix is retained, not repeated.");
            report.put("probe_gui_scale_mutations", 0);
            report.put("probe_window_resizes", 0);
        }
        if (worldProfile) {
            report.put("profile", resumeWorldProfile ? "world-visibility-resume" : "world-visibility");
            report.put("scope", "Focused exact packaged UI candidate: native search/row/Next/list-wheel hits at GUI2 and compact GUI3, compact detail scrolling and native Close. Original framebuffers show the actual joined world around and through Dex. No cache fault, reload, restart or previous full input matrix is repeated.");
            report.put("fixture_size_change", "One synthetic in-session GUI3/960x720 fixture resize; all Dex input comes from real XTest events. These settings are not claimed to be Anya's preferences.");
            if (resumeWorldProfile) {
                step = 4;
                report.put("scope", "Continue only the unfinished Run34 checks with the identical frozen test.3 JAR: normal native search/model, compact native controls/model/detail scrolling and Close. Run34's four passing GUI2 actions and original roster are retained, not repeated. Fresh startup and TCP join are prerequisites, not a repeated profile/cache matrix.");
                report.put("reused_run", "https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46952518379");
                report.put("reused_native_actions", List.of("gui2-search-clear", "gui2-select-second-row", "gui2-next-page", "gui2-list-wheel-up"));
            }
        }
        if (filterProfile) {
            report.put("profile", "compact-search-filter");
            report.put("scope", "Only compact native Search char, Type bug, clear Search, Shift-click Type back to all and Close. Independent loaded Cobblemon registry oracle; no product filter call, callback or field mutation. Earlier search-only, warm-cache, header and world-visibility proofs are retained without a matrix repeat.");
            report.put("probe_gui_scale_mutations", 0);
            report.put("probe_window_resizes", 0);
            report.put("filter_results", filterReport);
            filterReport.put("states", filterStates);
        }
        if (progressProfile) {
            report.put("profile", "compact-progress-filter");
            report.put("scope", "One ordinary native Seen-to-Caught transition after explicit server-side synthetic journal setup: Bulbasaur SEEN, Eevee OWNED, Vulpix UNREGISTERED. Native All-to-Seen click is setup, then Caught and Close. No search/type, warm-cache, header or visibility matrix repeated.");
            report.put("probe_gui_scale_mutations", 0); report.put("probe_window_resizes", 0);
            report.put("progress_results", journalReport); journalReport.put("states", journalStates);
        }
        evidence.report.put("native_ui_interactions", report);
    }

    boolean poll(Minecraft minecraft) throws Exception {
        if (progressProfile) return pollProgressFilter(minecraft);
        if (filterProfile) return pollSearchFilter(minecraft);
        if (worldProfile) return pollWorldVisibility(minecraft);
        if (coldProfile) return pollColdProfile(minecraft);
        String phase = scaleIndex == 0 ? "gui2" : "compact-gui3";
        report.put("current_phase", phase);
        report.put("step", step);
        if (compactResizing) {
            if (++resizeTicks < 20 || minecraft.getOverlay() != null) return false;
            evidence.require("actual-compact-window", minecraft.getWindow().getWidth() == 960
                && minecraft.getWindow().getHeight() == 720 && minecraft.getWindow().getGuiScale() == 3,
                window(minecraft));
            compactResizing = false;
        }
        // The final Close is the only action expected to remove the actual screen.
        if (step == 14 && scaleIndex == 1 && pendingId > 0) {
            if (!input(minecraft, "close", "click", () -> target(button(screen(minecraft), "Close")), "", 0, false)) return false;
            evidence.require("native-mouse-close-returns-to-world", minecraft.screen == null && minecraft.level != null,
                "Real pointer button events closed Dex; the actual joined world remains active");
            report.put("status", "passed");
            report.put("completed_native_inputs", actions.size());
            return true;
        }
        DexScreen screen = screen(minecraft);
        switch (step) {
            case 0 -> {
                if (!input(minecraft, "search-clear", "text", () -> target(search(screen)), "", 0, false)) return false;
                evidence.require(phase + "-native-search-clear", search(screen).getValue().isEmpty()
                    && screen.getFocused() == search(screen), "Actual mouse hit and Ctrl+A/Backspace focused and cleared Search");
                firstRows = rowNames(screen);
                evidence.require(phase + "-bounded-visible-rows", firstRows.size() >= 2 && firstRows.size() <= 12, firstRows);
                layout(minecraft, phase);
                if (!capture.take("ui-" + phase + "-header", "Candidate header with retained FancyMenu after actual search-field mouse hit; pointer parked, original observed " + phase + " dimensions")) return false;
                advance();
            }
            case 1 -> {
                if (!input(minecraft, "select-second-row", "click", () -> {
                    AbstractButton row = rows(screen).get(1);
                    expectedSelection = ((DexData.SpeciesEntry) field(row, "entry")).id();
                    return target(row);
                }, "", 0, false)) return false;
                evidence.require(phase + "-native-row-hit", selected(screen).id().equals(expectedSelection),
                    Map.of("expected_species", expectedSelection, "observed_species", selected(screen).id()));
                advance();
            }
            case 2 -> {
                if (!input(minecraft, "next-page", "click", () -> target(button(screen, "Next ›")), "", 0, false)) return false;
                evidence.require(phase + "-native-next-hit", integer(screen, "page") == 1
                    && !rowNames(screen).getFirst().equals(firstRows.getFirst()), rowNames(screen));
                if (!capture.take("ui-" + phase + "-next", "Actual native left-click on Next changed visible rows; original " + phase + " framebuffer")) return false;
                advance();
            }
            case 3 -> {
                if (!input(minecraft, "previous-page", "click", () -> target(button(screen, "‹ Prev")), "", 0, false)) return false;
                evidence.require(phase + "-native-previous-hit", integer(screen, "page") == 0
                    && rowNames(screen).equals(firstRows), "Real Previous click restored the original page");
                advance();
            }
            case 4 -> {
                if (!input(minecraft, "list-wheel-down", "scroll", () -> target(rows(screen).getFirst()), "", -1, false)) return false;
                evidence.require(phase + "-native-list-wheel-down", integer(screen, "page") == 1
                    && !rowNames(screen).getFirst().equals(firstRows.getFirst()), rowNames(screen));
                advance();
            }
            case 5 -> {
                if (!input(minecraft, "list-wheel-up", "scroll", () -> target(rows(screen).getFirst()), "", 1, false)) return false;
                evidence.require(phase + "-native-list-wheel-up", integer(screen, "page") == 0
                    && rowNames(screen).equals(firstRows), "Actual reverse wheel restored the original page");
                advance();
            }
            case 6 -> {
                if (!input(minecraft, "type-next", "click", () -> target(type(screen)), "", 0, false)) return false;
                evidence.require(phase + "-native-type-hit", integer(screen, "typeIndex") == 1
                    && !type(screen).getMessage().getString().equals("Type: all"), type(screen).getMessage().getString());
                advance();
            }
            case 7 -> {
                if (!input(minecraft, "type-shift-previous", "click", () -> target(type(screen)), "", 0, true)) return false;
                evidence.require(phase + "-native-shift-type-hit", integer(screen, "typeIndex") == 0
                    && type(screen).getMessage().getString().equals("Type: all"), "Actual Shift+mouse click restored all types");
                advance();
            }
            case 8 -> {
                if (!input(minecraft, "pause-art", "click", () -> target(button(screen, "Pause art")), "", 0, false)) return false;
                evidence.require(phase + "-native-pause-hit", ClientRuntime.portraits().isPaused()
                    && button(screen, "Resume art") != null, "Actual mouse hit changed pause state and button label");
                advance();
            }
            case 9 -> {
                if (!input(minecraft, "resume-art", "click", () -> target(button(screen, "Resume art")), "", 0, false)) return false;
                evidence.require(phase + "-native-resume-hit", !ClientRuntime.portraits().isPaused()
                    && button(screen, "Pause art") != null, "Actual mouse hit resumed bounded portrait work");
                advance();
            }
            case 10 -> {
                if (!input(minecraft, "search-bulbasaur", "text", () -> target(search(screen)), "bulbasaur", 0, false)) return false;
                evidence.require(phase + "-native-search-typing", search(screen).getValue().equals("bulbasaur")
                    && rows(screen).size() == 1 && selected(screen).id().equals("cobblemon:bulbasaur"), rowNames(screen));
                advance();
            }
            case 11 -> {
                var species = selected(screen);
                var form = species.forms().getFirst();
                var request = new PortraitRequest(species.id(), form.name(), form.aspects(), false);
                var service = ClientRuntime.portraits();
                var body = ClientData.report(species.id());
                if (service.status(request) == PortraitService.Status.MISSING) throw new IllegalStateException("Actual Bulbasaur artwork missing");
                if (service.status(request) != PortraitService.Status.READY || !List.of("OK", "HIDDEN").contains(body.status())) return false;
                evidence.require(phase + "-actual-native-model-ready", service.metrics().rendered() > 0,
                    "Selected portrait is READY and native renderer has produced visible portraits; no repeated cache matrix");
                report.put(phase + "_model", Map.of("species", species.id(), "form", form.name(), "shiny", false,
                    "status", service.status(request).name(), "metrics", service.metrics(),
                    "spawn_status", body.status(), "spawn_note", body.note()));
                layout(minecraft, phase);
                if (!capture.take("ui-" + phase + "-model", "Real mouse-selected search field and native typed Bulbasaur result; actual rendered model and server visibility reply, with pointer parked")) return false;
                advance();
            }
            case 12 -> {
                if (scaleIndex == 0) {
                    scaleIndex = 1; step = 0; pendingId = 0; acknowledged = false;
                    minecraft.options.guiScale().set(3);
                    GLFW.glfwSetWindowSize(minecraft.getWindow().getWindow(), 960, 720);
                    minecraft.resizeDisplay();
                    compactResizing = true; resizeTicks = 0;
                    return false;
                }
                evidence.require("compact-native-detail-overflow-exists", maxScroll(screen) > 0,
                    Map.of("line_count", lines(screen).size(), "maximum_scroll", maxScroll(screen), "detail_top", integer(screen, "detailTop")));
                if (!input(minecraft, "details-wheel-down", "scroll", () -> detailTarget(screen), "", -1, false)) return false;
                int offset = integer(screen, "detailScroll");
                evidence.require("compact-native-details-wheel-down", offset > 0 && offset <= maxScroll(screen)
                    && integer(screen, "page") == 0, Map.of("observed_scroll", offset, "maximum_scroll", maxScroll(screen),
                        "first_visible_line", plain(lines(screen).get(offset))));
                if (!capture.take("ui-compact-gui3-details-scrolled", "Actual mouse wheel over the detail viewport moved its scroll offset and visible text; species page stayed unchanged")) return false;
                advance();
            }
            case 13 -> {
                if (!input(minecraft, "details-wheel-up", "scroll", () -> detailTarget(screen), "", 1, false)) return false;
                evidence.require("compact-native-details-wheel-up", integer(screen, "detailScroll") == 0
                    && integer(screen, "page") == 0, "Actual reverse detail wheel restored its top without paging the species list");
                if (!capture.take("ui-compact-gui3-details-top", "Actual reverse mouse wheel restored the original detail top; retained FancyMenu and corrected header remain visible")) return false;
                advance();
            }
            case 14 -> input(minecraft, "close", "click", () -> target(button(screen, "Close")), "", 0, false);
            default -> throw new IllegalStateException("Unknown native UI scenario step " + step);
        }
        return false;
    }

    private boolean pollWorldVisibility(Minecraft minecraft) throws Exception {
        String phase = phase();
        report.put("current_phase", phase); report.put("step", step);
        if (visibilityLevel == null) {
            visibilityLevel = minecraft.level; visibilityConnection = minecraft.getConnection();
            visibilityWorldTick = minecraft.level.getGameTime();
        }
        if (compactResizing) {
            if (++resizeTicks < 20 || minecraft.getOverlay() != null) return false;
            evidence.require("world-visibility-actual-compact-window", minecraft.getWindow().getWidth() == 960
                && minecraft.getWindow().getHeight() == 720 && minecraft.getWindow().getGuiScale() == 3,
                window(minecraft));
            compactResizing = false;
        }
        if (step == 8 && pendingId > 0) {
            if (!input(minecraft, "close", "click", () -> target(button(screen(minecraft), "Close")), "", 0, false)) return false;
            evidence.require("world-visibility-native-close-same-world", minecraft.screen == null
                && minecraft.level == visibilityLevel && minecraft.getConnection() == visibilityConnection,
                "Actual mouse Close returned to the same active TCP world and connection");
            evidence.require("world-continued-ticking-behind-dex", minecraft.level.getGameTime() > visibilityWorldTick,
                Map.of("first_tick", visibilityWorldTick, "final_tick", minecraft.level.getGameTime()));
            if (!capture.take("world-visibility-returned-world", "Actual native Close after the compact scenario; the same joined world is visible with Dex closed")) return false;
            evidence.require("focused-world-visibility-native-input-count", actions.size() == (resumeWorldProfile ? 9 : 13), actions.size());
            report.put("status", "passed"); report.put("completed_native_inputs", actions.size());
            report.put("pixel_review", "Original normal/compact model, roster, detail-scroll and closed-world PNGs require visual inspection; geometry and input state alone do not establish visible world pixels.");
            return true;
        }
        DexScreen screen = screen(minecraft);
        switch (step) {
            case 0 -> {
                if (!input(minecraft, "search-clear", "text", () -> target(search(screen)), "", 0, false)) return false;
                evidence.require(phase + "-native-search-clear", search(screen).getValue().isEmpty()
                    && screen.getFocused() == search(screen), "Actual field hit and native Ctrl+A/Backspace cleared Search");
                firstRows = rowNames(screen);
                evidence.require(phase + "-visible-roster", firstRows.size() >= 2 && firstRows.size() <= 12, firstRows);
                layout(minecraft, phase); visibilityLayout(minecraft, phase);
                if (!capture.take("world-visibility-" + phase + "-roster", "Exact packaged Dex with full visible page, retained FancyMenu and actual joined world; native search hit/clear, original " + phase + " framebuffer")) return false;
                advance();
            }
            case 1 -> {
                if (!input(minecraft, "select-second-row", "click", () -> {
                    AbstractButton row = rows(screen).get(1);
                    expectedSelection = ((DexData.SpeciesEntry) field(row, "entry")).id();
                    return target(row);
                }, "", 0, false)) return false;
                evidence.require(phase + "-native-row-hit", selected(screen).id().equals(expectedSelection),
                    Map.of("expected_species", expectedSelection, "observed_species", selected(screen).id()));
                advance();
            }
            case 2 -> {
                if (!input(minecraft, "next-page", "click", () -> target(button(screen, "Next ›")), "", 0, false)) return false;
                evidence.require(phase + "-native-next-hit", integer(screen, "page") == 1
                    && !rowNames(screen).getFirst().equals(firstRows.getFirst()), rowNames(screen));
                advance();
            }
            case 3 -> {
                if (!input(minecraft, "list-wheel-up", "scroll", () -> target(rows(screen).getFirst()), "", 1, false)) return false;
                evidence.require(phase + "-native-list-wheel", integer(screen, "page") == 0
                    && rowNames(screen).equals(firstRows), "Actual list wheel restored the first page at the observed layout coordinates");
                advance();
            }
            case 4 -> {
                if (!input(minecraft, "search-bulbasaur", "text", () -> target(search(screen)), "bulbasaur", 0, false)) return false;
                evidence.require(phase + "-native-search-typing", search(screen).getValue().equals("bulbasaur")
                    && rows(screen).size() == 1 && selected(screen).id().equals("cobblemon:bulbasaur"), rowNames(screen));
                advance();
            }
            case 5 -> {
                var species = selected(screen); var form = species.forms().getFirst();
                var request = new PortraitRequest(species.id(), form.name(), form.aspects(), false);
                var service = ClientRuntime.portraits(); var body = ClientData.report(species.id());
                if (service.status(request) == PortraitService.Status.MISSING) throw new IllegalStateException("Actual Bulbasaur artwork missing");
                if (service.status(request) != PortraitService.Status.READY || !List.of("OK", "HIDDEN").contains(body.status())) return false;
                evidence.require(phase + "-actual-model-ready", service.metrics().rendered() > 0,
                    "Actual installed model READY in the live Dex; no cache recovery/invalidation matrix repeated");
                report.put(phase + "_model", Map.of("species", species.id(), "form", form.name(), "shiny", false,
                    "status", service.status(request).name(), "metrics", service.metrics(),
                    "spawn_status", body.status(), "spawn_note", body.note()));
                layout(minecraft, phase); visibilityLayout(minecraft, phase);
                if (!capture.take("world-visibility-" + phase + "-model", "Actual native search result and rendered Bulbasaur with local translucent panels over the joined world; native controls and retained header inset at " + phase)) return false;
                advance();
            }
            case 6 -> {
                if (scaleIndex == 0) {
                    scaleIndex = 1; step = 0; pendingId = 0; acknowledged = false;
                    minecraft.options.guiScale().set(3);
                    GLFW.glfwSetWindowSize(minecraft.getWindow().getWindow(), 960, 720);
                    minecraft.resizeDisplay(); compactResizing = true; resizeTicks = 0;
                    return false;
                }
                evidence.require("world-compact-detail-overflow", maxScroll(screen) > 0,
                    Map.of("lines", lines(screen).size(), "maximum_scroll", maxScroll(screen)));
                if (!input(minecraft, "details-wheel-down", "scroll", () -> detailTarget(screen), "", -1, false)) return false;
                int offset = integer(screen, "detailScroll");
                evidence.require("world-compact-native-detail-scroll", offset > 0 && offset <= maxScroll(screen)
                    && integer(screen, "page") == 0, Map.of("offset", offset, "first_visible_line", plain(lines(screen).get(offset))));
                if (!capture.take("world-visibility-compact-details-scrolled", "Actual wheel moved the compact detail text while the species page stayed unchanged; original joined-world visibility and native controls")) return false;
                advance();
            }
            case 7 -> {
                if (!input(minecraft, "details-wheel-up", "scroll", () -> detailTarget(screen), "", 1, false)) return false;
                evidence.require("world-compact-native-detail-return", integer(screen, "detailScroll") == 0
                    && integer(screen, "page") == 0, "Actual reverse wheel restored detail top without paging");
                advance();
            }
            case 8 -> input(minecraft, "close", "click", () -> target(button(screen, "Close")), "", 0, false);
            default -> throw new IllegalStateException("Unknown focused world-visibility step " + step);
        }
        return false;
    }

    private void visibilityLayout(Minecraft minecraft, String phase) {
        DexScreen screen = screen(minecraft);
        int left = integer(screen, "contentX"), width = integer(screen, "contentWidth");
        int right = integer(screen, "contentRight"), alpha = integer(screen, "PANEL") >>> 24;
        var bounds = Map.of("content_left", left, "content_right", right, "content_width", width,
            "clear_side_margin_each", left + 10, "local_panel_alpha_of_255", alpha,
            "logical_canvas_width", screen.width, "no_world_pause", !screen.isPauseScreen());
        report.put(phase + "_world_layout", bounds);
        evidence.require(phase + "-bounded-centered-content", width == Math.min(screen.width, 480)
            && left == (screen.width - width) / 2 && right == left + width, bounds);
        evidence.require(phase + "-local-translucent-panels", alpha == 176 && !screen.isPauseScreen()
            && minecraft.level == visibilityLevel && minecraft.getConnection() == visibilityConnection, bounds);
    }

    private boolean pollColdProfile(Minecraft minecraft) throws Exception {
        report.put("current_phase", phase());
        report.put("step", step);
        // After the actual Close hit, require the real world; do not reopen or replace the screen.
        if (step == 3 && pendingId > 0) {
            if (!input(minecraft, "close", "click", () -> target(button(screen(minecraft), "Close")), "", 0, false)) return false;
            evidence.require("cold-gui3-native-close-returns-to-world", minecraft.screen == null && minecraft.level != null,
                "Actual mouse Close returned to the same joined world at the startup GUI setting");
            evidence.require("cold-gui3-native-input-count", actions.size() == 2, actions.size());
            report.put("status", "passed");
            report.put("completed_native_inputs", actions.size());
            return true;
        }
        DexScreen screen = screen(minecraft);
        if (minecraft.options.guiScale().get() != 3 || minecraft.getWindow().getGuiScale() != 3)
            throw new IllegalStateException("Saved GUI3 profile did not reach native Dex at actual GUI3; no scale correction attempted");
        switch (step) {
            case 0 -> {
                firstRows = rowNames(screen);
                evidence.require("cold-gui3-first-open-has-visible-roster", firstRows.size() >= 2 && firstRows.size() <= 12, firstRows);
                layout(minecraft, phase());
                report.put("first_open_window", window(minecraft));
                if (!capture.take("profile-cold-gui3-first-open", "First actual Ctrl+J Dex opening from the GUI3 profile saved before cold launch; no runtime scale change or window resize, no Dex mouse action yet")) return false;
                advance();
            }
            case 1 -> {
                if (!input(minecraft, "search-bulbasaur", "text", () -> target(search(screen)), "bulbasaur", 0, false)) return false;
                evidence.require("cold-gui3-first-search-hit", search(screen).getValue().equals("bulbasaur")
                    && screen.getFocused() == search(screen) && rows(screen).size() == 1
                    && selected(screen).id().equals("cobblemon:bulbasaur"), rowNames(screen));
                advance();
            }
            case 2 -> {
                var species = selected(screen);
                var form = species.forms().getFirst();
                var request = new PortraitRequest(species.id(), form.name(), form.aspects(), false);
                var service = ClientRuntime.portraits();
                var body = ClientData.report(species.id());
                if (service.status(request) == PortraitService.Status.MISSING) throw new IllegalStateException("Actual Bulbasaur artwork missing");
                if (service.status(request) != PortraitService.Status.READY || !List.of("OK", "HIDDEN").contains(body.status())) return false;
                evidence.require("cold-gui3-first-model-ready", service.metrics().rendered() > 0,
                    "Actual native model reached READY in the first cold-profile Dex session");
                report.put("cold-gui3_model", Map.of("species", species.id(), "form", form.name(), "shiny", false,
                    "status", service.status(request).name(), "metrics", service.metrics(),
                    "spawn_status", body.status(), "spawn_note", body.note()));
                layout(minecraft, phase());
                if (!capture.take("profile-cold-gui3-model", "Saved-GUI3 cold profile: first native search hit/typing produced Bulbasaur, actual model READY and real server visibility reply; no runtime resize or scale mutation")) return false;
                advance();
            }
            case 3 -> input(minecraft, "close", "click", () -> target(button(screen, "Close")), "", 0, false);
            default -> throw new IllegalStateException("Unknown cold GUI3 profile step " + step);
        }
        return false;
    }

    private boolean pollSearchFilter(Minecraft minecraft) throws Exception {
        report.put("current_phase", "compact-search-filter");
        report.put("step", step);
        if (step == 5 && pendingId > 0) {
            if (!input(minecraft, "close", "click", () -> target(button(screen(minecraft), "Close")), "", 0, false)) return false;
            evidence.require("filter-native-close-same-world", minecraft.screen == null
                && minecraft.level == visibilityLevel && minecraft.getConnection() == visibilityConnection,
                "Native Close returned to the same joined world and connection");
            evidence.require("filter-exact-native-input-count", actions.size() == 5, actions.size());
            filterReport.put("status", "passed");
            report.put("status", "passed");
            report.put("completed_native_inputs", actions.size());
            evidence.write("production-search-filter.json", filterReport);
            return true;
        }
        DexScreen screen = screen(minecraft);
        switch (step) {
            case 0 -> {
                if (!ClientProgress.isSynchronized()) return false;
                evidence.require("filter-actual-compact-canvas", minecraft.options.guiScale().get() == 3
                    && minecraft.getWindow().getGuiScale() == 3 && screen.width >= 320 && screen.width <= 360
                    && screen.height >= 240 && screen.height <= 256, window(minecraft));
                filterBaseline = nativeExpected("", false);
                queryExpected = nativeExpected("char", false);
                combinedExpected = nativeExpected("char", true);
                bugExpected = nativeExpected("", true);
                evidence.require("filter-independent-oracle-is-discriminating", filterBaseline.size() > 1000
                    && queryExpected.size() >= 5 && queryExpected.size() < filterBaseline.size()
                    && combinedExpected.equals(List.of("cobblemon:charjabug"))
                    && bugExpected.size() > combinedExpected.size() && bugExpected.size() < filterBaseline.size(),
                    Map.of("baseline_count", filterBaseline.size(), "search_ids", queryExpected,
                        "combined_ids", combinedExpected, "bug_count", bugExpected.size()));
                evidence.require("filter-initial-native-controls", search(screen).getValue().isEmpty()
                    && integer(screen, "typeIndex") == 0 && type(screen).getMessage().getString().equals("Type: all")
                    && integer(screen, "progressIndex") == 0 && field(screen, "biomeValue").equals("")
                    && integer(screen, "formIndex") == 0 && Boolean.FALSE.equals(field(screen, "shiny"))
                    && !ClientRuntime.portraits().isPaused(), "Fresh native defaults, without setter calls");
                filterUnrelated = filterUnrelated(screen);
                filterProgress = filterBaseline.stream().map(id -> ClientProgress.read(id).name()).toList();
                visibilityLevel = minecraft.level; visibilityConnection = minecraft.getConnection();
                filterReport.put("schema", 1);
                filterReport.put("run_id", System.getenv("GITHUB_RUN_ID"));
                filterReport.put("commit", System.getenv("GITHUB_SHA"));
                filterReport.put("product_sha256", ProductionProbe.PRODUCT_SHA);
                filterReport.put("window", window(minecraft));
                filterReport.put("query", "char"); filterReport.put("type", "bug");
                filterReport.put("oracle", "Read-only PokemonSpecies registry, translated names/IDs and native standard/alternate-form types, independently sorted by national number then ID. Never calls DexSearch.filter or changes product state.");
                filterReport.put("selection_policy", "Filtering may select the first remaining species. Clearing retains a still-matching selection; restoring the list does not claim that selection must reset to its initial species.");
                observeFilter(minecraft, "baseline", filterBaseline, "", "all");
                advance();
            }
            case 1 -> {
                if (!input(minecraft, "search-char", "text", () -> target(search(screen)), "char", 0, false)) return false;
                evidence.require("filter-native-search-focus", screen.getFocused() == search(screen), "Actual field hit and native literal typing");
                observeFilter(minecraft, "search", queryExpected, "char", "all");
                if (!capture.take("filter-compact-search", "Compact exact test.3: actual native char search narrows the list; all types remain selected. Independent full-result IDs are in the filter report.")) return false;
                advance();
            }
            case 2 -> {
                if (!input(minecraft, "type-bug", "click", () -> target(type(screen)), "", 0, false)) return false;
                observeFilter(minecraft, "search-and-type", combinedExpected, "char", "bug");
                evidence.require("filter-selected-native-charjabug", selected(screen).id().equals("cobblemon:charjabug"), selected(screen).id());
                if (!capture.take("filter-compact-search-and-type", "Compact exact test.3: native Type click combines bug with char search, leaving Charjabug as the single native registry match. Original framebuffer, no callback substitute.")) return false;
                advance();
            }
            case 3 -> {
                if (!input(minecraft, "search-clear-keep-type", "text", () -> target(search(screen)), "", 0, false)) return false;
                observeFilter(minecraft, "type-only", bugExpected, "", "bug");
                if (!capture.take("filter-compact-type-only", "Native Ctrl+A/Backspace clears only Search; the bug type filter remains active and the actual list expands to the independently expected bug species.")) return false;
                advance();
            }
            case 4 -> {
                if (!input(minecraft, "type-reset-all", "click", () -> target(type(screen)), "", 0, true)) return false;
                observeFilter(minecraft, "baseline-restored", filterBaseline, "", "all");
                evidence.require("filter-clear-restores-entire-baseline", filteredIds(screen).equals(filterBaseline),
                    "All original IDs and their order restored; not merely the same displayed count");
                if (!capture.take("filter-compact-baseline-restored", "Native Shift-click restores Type all with Search empty. The entire original list/order is restored; other filter, form, shiny, pause and collection state remain unchanged.")) return false;
                advance();
            }
            case 5 -> input(minecraft, "close", "click", () -> target(button(screen, "Close")), "", 0, false);
            default -> throw new IllegalStateException("Unknown compact filter step " + step);
        }
        return false;
    }

    private void observeFilter(Minecraft minecraft, String name, List<String> expected, String query, String typeName) throws IOException {
        DexScreen screen = screen(minecraft);
        List<String> actual = filteredIds(screen);
        List<String> visible = rows(screen).stream().map(row -> ((DexData.SpeciesEntry) field(row, "entry")).id()).toList();
        List<AbstractWidget> widgets = screen.children().stream().filter(AbstractWidget.class::isInstance)
            .map(AbstractWidget.class::cast).filter(widget -> widget.visible).toList();
        var overlaps = new ArrayList<String>();
        for (int i = 0; i < widgets.size(); i++) for (int j = i + 1; j < widgets.size(); j++) {
            var a = widgets.get(i); var b = widgets.get(j);
            if (a.getX() < b.getX() + b.getWidth() && a.getX() + a.getWidth() > b.getX()
                && a.getY() < b.getY() + b.getHeight() && a.getY() + a.getHeight() > b.getY())
                overlaps.add(a.getMessage().getString() + " / " + b.getMessage().getString());
        }
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("stage", name); state.put("query", search(screen).getValue());
        state.put("type_label", type(screen).getMessage().getString());
        state.put("expected_ids", expected); state.put("actual_ids", actual);
        state.put("count", actual.size()); state.put("visible_ids", visible);
        state.put("selected_id", selected(screen) == null ? "none" : selected(screen).id());
        state.put("page", integer(screen, "page")); state.put("unrelated_controls", filterUnrelated(screen));
        state.put("widgets", widgets.stream().map(NativeDexInteractions::target).toList());
        state.put("widget_overlaps", overlaps);
        state.put("native_progress_unchanged", filterBaseline.stream().map(id -> ClientProgress.read(id).name()).toList().equals(filterProgress));
        filterStates.removeIf(value -> name.equals(value.get("stage"))); filterStates.add(state);
        evidence.require("filter-" + name + "-exact-results", actual.equals(expected)
            && search(screen).getValue().equals(query) && type(screen).getMessage().getString().equals("Type: " + typeName), state);
        evidence.require("filter-" + name + "-visible-first-page", integer(screen, "page") == 0
            && visible.equals(expected.subList(0, Math.min(integer(screen, "rowCount"), expected.size())))
            && selected(screen) != null && expected.contains(selected(screen).id()), visible);
        evidence.require("filter-" + name + "-unrelated-state", filterUnrelated(screen).equals(filterUnrelated)
            && Boolean.TRUE.equals(state.get("native_progress_unchanged"))
            && minecraft.level == visibilityLevel && minecraft.getConnection() == visibilityConnection,
            state.get("unrelated_controls"));
        evidence.require("filter-" + name + "-controls-clear", overlaps.isEmpty()
            && widgets.stream().allMatch(widget -> widget.getX() >= 0 && widget.getY() >= 0
                && widget.getX() + widget.getWidth() <= screen.width && widget.getY() + widget.getHeight() <= screen.height),
            "Observed native widget rectangles do not overlap or leave the canvas; original pixels separately show external overlays");
        evidence.write("production-search-filter.json", filterReport);
    }

    private static Map<String, Object> filterUnrelated(DexScreen screen) {
        return Map.of("progress_index", integer(screen, "progressIndex"), "biome", field(screen, "biomeValue"),
            "form_index", integer(screen, "formIndex"), "shiny", field(screen, "shiny"),
            "art_paused", ClientRuntime.portraits().isPaused(), "detail_scroll", integer(screen, "detailScroll"));
    }

    @SuppressWarnings("unchecked") private static List<String> filteredIds(DexScreen screen) {
        return ((List<DexData.SpeciesEntry>) field(screen, "filtered")).stream().map(DexData.SpeciesEntry::id).toList();
    }

    private record NativeMatch(String id, String name, int number, boolean bug) {}
    private static List<String> nativeExpected(String query, boolean requireBug) {
        var values = new ArrayList<NativeMatch>();
        for (var species : PokemonSpecies.getSpecies()) {
            boolean bug = false;
            for (var type : species.getTypes()) if (type.getShowdownId().equals("bug")) bug = true;
            for (var type : species.getStandardForm().getTypes()) if (type.getShowdownId().equals("bug")) bug = true;
            for (var form : species.getForms()) for (var type : form.getTypes()) if (type.getShowdownId().equals("bug")) bug = true;
            String id = species.getResourceIdentifier().toString();
            String name = Component.translatableWithFallback(species.getTranslationKey(), species.getName()).getString();
            String normalized = Normalizer.normalize(name, Normalizer.Form.NFKD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
            if ((query.isEmpty() || id.toLowerCase(Locale.ROOT).contains(query) || normalized.contains(query)) && (!requireBug || bug))
                values.add(new NativeMatch(id, name, species.getNationalPokedexNumber(), bug));
        }
        values.sort(Comparator.comparingInt(NativeMatch::number).thenComparing(NativeMatch::id));
        return values.stream().map(NativeMatch::id).toList();
    }

    private boolean pollProgressFilter(Minecraft minecraft) throws Exception {
        report.put("current_phase", "compact-progress-filter"); report.put("step", step);
        if (step == 4) {
            var verified = evidence.readSignal("production-journal-verified.json");
            if (verified == null) { requireJournalServerNotFailed(); return false; }
            evidence.require("progress-final-server-confirmation", verified.get("passed").getAsBoolean()
                && verified.get("all_native_species_records_unchanged").getAsBoolean()
                && verified.get("product_sha256").getAsString().equals(ProductionProbe.PRODUCT_SHA)
                && verified.get("run_id").getAsString().equals(System.getenv("GITHUB_RUN_ID"))
                && verified.get("commit").getAsString().equals(System.getenv("GITHUB_SHA")), verified);
            journalReport.put("server_final", verified); journalReport.put("status", "passed");
            report.put("status", "passed"); report.put("completed_native_inputs", actions.size());
            evidence.write("production-progress-filter.json", journalReport);
            return true;
        }
        if (step == 3 && pendingId > 0) {
            if (!input(minecraft, "close", "click", () -> target(button(screen(minecraft), "Close")), "", 0, false)) return false;
            evidence.require("progress-native-close-same-world", minecraft.screen == null && minecraft.level == visibilityLevel
                && minecraft.getConnection() == visibilityConnection, "Native Close returned to the same TCP world");
            evidence.require("progress-exact-native-input-count", actions.size() == 3, actions.size());
            evidence.require("progress-client-journal-unchanged-after-close", nativeClientJournal().equals(journalBaseline),
                "Raw native client manager values unchanged for every loaded species");
            evidence.write("production-journal-client-complete.json", Map.of("schema", 1, "passed", true,
                "run_id", System.getenv("GITHUB_RUN_ID"), "commit", System.getenv("GITHUB_SHA"),
                "product_sha256", ProductionProbe.PRODUCT_SHA, "native_input_count", actions.size(),
                "scope", "Native Seen and Caught outcomes and Close complete; awaiting independent server journal comparison"));
            advance(); return false;
        }
        DexScreen screen = screen(minecraft);
        switch (step) {
            case 0 -> {
                var seed = evidence.readSignal("production-journal-seed.json");
                if (seed == null) { requireJournalServerNotFailed(); return false; }
                if (!ClientProgress.isSynchronized()) return false;
                Map<String, String> nativeState = nativeClientJournal();
                if (!"SEEN".equals(nativeState.get("cobblemon:bulbasaur"))
                    || !"OWNED".equals(nativeState.get("cobblemon:eevee"))) return false;
                if (integer(screen, "seenCount") != 2 || integer(screen, "caughtCount") != 1) return false;
                evidence.require("progress-seed-matches-current-fixture", seed.get("passed").getAsBoolean()
                    && seed.get("synthetic_fixture").getAsBoolean()
                    && seed.get("product_sha256").getAsString().equals(ProductionProbe.PRODUCT_SHA)
                    && seed.get("run_id").getAsString().equals(System.getenv("GITHUB_RUN_ID"))
                    && seed.get("commit").getAsString().equals(System.getenv("GITHUB_SHA")), seed);
                evidence.require("progress-actual-compact-canvas", minecraft.options.guiScale().get() == 3
                    && minecraft.getWindow().getGuiScale() == 3 && screen.width >= 320 && screen.width <= 360
                    && screen.height >= 240 && screen.height <= 256, window(minecraft));
                evidence.require("progress-raw-native-journal-synced", nativeState.size() >= 1000
                    && nativeState.entrySet().stream().allMatch(entry -> entry.getValue().equals(
                        entry.getKey().equals("cobblemon:bulbasaur") ? "SEEN"
                        : entry.getKey().equals("cobblemon:eevee") ? "OWNED" : "UNREGISTERED")),
                    "Actual raw Cobblemon client manager received exactly the two server-seeded knowledge records; Vulpix and all other species remain unregistered");
                evidence.require("progress-native-all-start", integer(screen, "progressIndex") == 0
                    && button(screen, "All") != null && search(screen).getValue().isEmpty()
                    && integer(screen, "typeIndex") == 0 && field(screen, "biomeValue").equals(""),
                    "Fresh All filter and empty search/biome with Type all; no setup callback or control setters");
                journalBaseline = nativeState; journalOtherControls = journalOtherControls(screen);
                visibilityLevel = minecraft.level; visibilityConnection = minecraft.getConnection();
                journalReport.put("schema", 1); journalReport.put("synthetic_fixture", true);
                journalReport.put("run_id", System.getenv("GITHUB_RUN_ID")); journalReport.put("commit", System.getenv("GITHUB_SHA"));
                journalReport.put("product_sha256", ProductionProbe.PRODUCT_SHA); journalReport.put("window", window(minecraft));
                journalReport.put("server_seed", seed);
                journalReport.put("raw_native_fixture_states", Map.of("bulbasaur", nativeState.get("cobblemon:bulbasaur"),
                    "eevee", nativeState.get("cobblemon:eevee"), "vulpix", nativeState.get("cobblemon:vulpix")));
                journalReport.put("loaded_species_count", nativeState.size());
                journalReport.put("scope", "Synthetic native journal setup only; UI uses ordinary real mouse input and actual native sync. No private collection or capture-mechanics claim.");
                advance();
            }
            case 1 -> {
                if (!input(minecraft, "show-seen", "click", () -> target(button(screen, "All")), "", 0, false)) return false;
                observeProgress(minecraft, "seen", 1, "Seen", List.of("cobblemon:bulbasaur", "cobblemon:eevee"));
                if (!capture.take("progress-compact-seen", "Controlled synthetic native journal: real compact Seen click shows Bulbasaur SEEN and Eevee OWNED; unseen Vulpix is excluded. Actual server sync, original in-game framebuffer.")) return false;
                advance();
            }
            case 2 -> {
                if (!input(minecraft, "seen-to-caught", "click", () -> target(button(screen, "Seen")), "", 0, false)) return false;
                observeProgress(minecraft, "caught", 2, "Caught", List.of("cobblemon:eevee"));
                if (!capture.take("progress-compact-caught", "Real native Seen-to-Caught click on exact test.3 leaves only Eevee OWNED from the controlled synthetic journal; seen-only Bulbasaur and unseen Vulpix are excluded. No catching mechanic or private collection is represented.")) return false;
                advance();
            }
            case 3 -> input(minecraft, "close", "click", () -> target(button(screen, "Close")), "", 0, false);
            default -> throw new IllegalStateException("Unknown compact progress step " + step);
        }
        return false;
    }

    private void observeProgress(Minecraft minecraft, String name, int index, String label, List<String> expected) throws IOException {
        DexScreen screen = screen(minecraft);
        var actual = filteredIds(screen);
        var visible = rows(screen).stream().map(row -> ((DexData.SpeciesEntry) field(row, "entry")).id()).toList();
        var state = new LinkedHashMap<String, Object>();
        state.put("stage", name); state.put("progress_index", integer(screen, "progressIndex")); state.put("label", label);
        state.put("actual_ids", actual); state.put("expected_ids", expected); state.put("visible_ids", visible);
        state.put("row_labels", rowNames(screen)); state.put("selected_id", selected(screen) == null ? "none" : selected(screen).id());
        state.put("seen_count", integer(screen, "seenCount")); state.put("caught_count", integer(screen, "caughtCount"));
        state.put("other_controls", journalOtherControls(screen)); state.put("native_journal_unchanged", nativeClientJournal().equals(journalBaseline));
        state.put("progress_button", target(button(screen, label)));
        journalStates.removeIf(value -> name.equals(value.get("stage"))); journalStates.add(state);
        evidence.require("progress-" + name + "-exact-native-results", integer(screen, "progressIndex") == index
            && actual.equals(expected) && visible.equals(expected) && integer(screen, "page") == 0
            && selected(screen) != null && expected.contains(selected(screen).id()), state);
        evidence.require("progress-" + name + "-journal-and-other-controls-unchanged",
            Boolean.TRUE.equals(state.get("native_journal_unchanged")) && journalOtherControls(screen).equals(journalOtherControls)
            && integer(screen, "seenCount") == 2 && integer(screen, "caughtCount") == 1,
            "Filter changes only the view; native journal, global totals and unrelated controls remain unchanged");
        evidence.write("production-progress-filter.json", journalReport);
    }

    private void requireJournalServerNotFailed() throws IOException {
        var server = evidence.readSignal("production-server.json");
        if (server != null && server.has("status") && server.get("status").getAsString().equals("failed"))
            throw new IllegalStateException("The synthetic native journal server check failed; no client substitution attempted");
    }

    private static Map<String, Object> journalOtherControls(DexScreen screen) {
        Map<String, Object> state = new LinkedHashMap<>(filterUnrelated(screen));
        state.remove("progress_index"); state.put("type_index", integer(screen, "typeIndex"));
        state.put("search", search(screen).getValue());
        return state;
    }

    private static Map<String, String> nativeClientJournal() {
        var manager = CobblemonClient.INSTANCE.getClientPokedexData();
        Map<String, String> values = new TreeMap<>();
        for (var species : PokemonSpecies.getSpecies()) {
            var id = species.getResourceIdentifier(); values.put(id.toString(), manager.getHighestKnowledgeForSpecies(id).name());
        }
        return values;
    }

    private String phase() { return progressProfile ? "compact-progress-filter" : filterProfile ? "compact-search-filter" : coldProfile ? "cold-gui3" : scaleIndex == 0 ? "gui2" : "compact-gui3"; }

    private boolean input(Minecraft minecraft, String name, String operation, Supplier<Map<String, Object>> target,
                          String text, int wheel, boolean shift) throws IOException {
        if (acknowledged) return ++acknowledgedTicks >= 3 && System.nanoTime() - acknowledgedAt >= 500_000_000L;
        if (pendingId == 0) {
            pendingId = ++requestSequence;
            if (pendingId > 80) throw new IllegalStateException("Native input count exceeds its bound");
            Map<String, Object> request = new LinkedHashMap<>();
            request.put("schema", 1); request.put("status", "ready"); request.put("passed", true);
            request.put("product_sha256", ProductionProbe.PRODUCT_SHA);
            request.put("commit", System.getenv("GITHUB_SHA")); request.put("run_id", System.getenv("GITHUB_RUN_ID"));
            request.put("pid", ProcessHandle.current().pid()); request.put("request_id", pendingId);
            request.put("name", phase() + "-" + name);
            request.put("screen", screen(minecraft).getClass().getName()); request.put("window", window(minecraft));
            Map<String, Object> actualTarget = target.get();
            if (Boolean.FALSE.equals(actualTarget.get("visible")) || Boolean.FALSE.equals(actualTarget.get("active")))
                throw new IllegalStateException("Native input target is not visible and active");
            request.put("operation", operation); request.put("target", actualTarget);
            request.put("text", text); request.put("wheel", wheel); request.put("shift", shift);
            evidence.write("production-client-ui-request.json", request);
            pendingDigest = ProbeEvidence.sha256(evidence.artifact("production-client-ui-request.json"));
            requestStarted = System.nanoTime();
            evidence.checkpoint("native-ui-" + request.get("name"));
            return false;
        }
        // A delayed client tick must inspect an already completed acknowledgment
        // before declaring the external helper absent. Keep the missing-ack
        // deadline, one-send policy and independent resulting-state assertions.
        var ack = evidence.readSignal("production-client-ui-input.json");
        if (ack == null || !ack.has("request_id") || ack.get("request_id").getAsInt() != pendingId) {
            if (System.nanoTime() - requestStarted > 20_000_000_000L)
                throw new IllegalStateException("Native UI request timed out without matching acknowledgment: " + name);
            return false;
        }
        evidence.require("native-input-ack-" + pendingId, ack.has("events_sent") && ack.get("events_sent").getAsBoolean()
            && ack.get("focus_verified").getAsBoolean() && ack.get("owner_pid").getAsLong() == ProcessHandle.current().pid()
            && ack.has("pointer_at_target_verified") && ack.get("pointer_at_target_verified").getAsBoolean()
            && ack.get("product_sha256").getAsString().equals(ProductionProbe.PRODUCT_SHA)
            && ack.get("run_id").getAsString().equals(System.getenv("GITHUB_RUN_ID"))
            && ack.get("commit").getAsString().equals(System.getenv("GITHUB_SHA"))
            && ack.get("request_sha256").getAsString().equals(pendingDigest), ack);
        actions.add(Map.of("request_id", pendingId, "phase", phase(),
            "step", step, "acknowledgment", ack,
            "request_to_ack_observation_millis", (System.nanoTime() - requestStarted) / 1_000_000L));
        acknowledged = true;
        acknowledgedAt = System.nanoTime(); acknowledgedTicks = 0;
        return false;
    }

    void observeWheel(ScreenEvent.MouseScrolled event, String phase, boolean canceled) {
        if (!(event.getScreen() instanceof DexScreen screen) || wheelEvents.size() >= 80) return;
        var observed = new LinkedHashMap<String, Object>();
        observed.put("phase", phase); observed.put("canceled_at_observer", canceled);
        observed.put("request_id", pendingId); observed.put("step", step);
        observed.put("scale", phase());
        observed.put("mouse_x", event.getMouseX()); observed.put("mouse_y", event.getMouseY());
        observed.put("delta_x", event.getScrollDeltaX()); observed.put("delta_y", event.getScrollDeltaY());
        observed.put("page_at_observer", integer(screen, "page"));
        observed.put("detail_scroll_at_observer", integer(screen, "detailScroll"));
        observed.put("rows_top", integer(screen, "rowsTop"));
        observed.put("detail_top", integer(screen, "detailTop"));
        observed.put("scope", "Read-only NeoForge scroll-event observation; no cancellation, rerouting, callback invocation or field writes");
        wheelEvents.add(observed);
    }

    private void advance() { step++; pendingId = 0; acknowledged = false; }

    private void layout(Minecraft minecraft, String phase) {
        DexScreen screen = screen(minecraft);
        double scale = minecraft.getWindow().getGuiScale();
        int header = integer(screen, "headerY"), detailTop = integer(screen, "detailTop");
        var layout = new LinkedHashMap<String, Object>();
        layout.put("window", window(minecraft));
        layout.put("header", Map.of("logical_x", worldProfile ? integer(screen, "contentX") + 12 : 12, "logical_y", header, "physical_y", header * scale,
            "logical_width", minecraft.font.width(screen.getTitle()), "logical_height", minecraft.font.lineHeight,
            "reserved_top_physical_pixels", 48));
        layout.put("detail_viewport", Map.of("top", detailTop, "bottom", screen.height - 36,
            "visible_full_lines", (screen.height - 36 - detailTop) / 11, "scroll", integer(screen, "detailScroll"),
            "maximum_scroll", maxScroll(screen)));
        layout.put("widgets", screen.children().stream().filter(AbstractWidget.class::isInstance)
            .map(AbstractWidget.class::cast).filter(widget -> widget.visible).map(NativeDexInteractions::target).toList());
        layout.put("visual_scope", "Original pixels still require inspection for external overlays; native hits are independently observed by this run");
        report.put(phase + "_layout", layout);
        evidence.require(phase + "-header-below-reserved-toolbar-band", header * scale >= 48
            && header + minecraft.font.lineHeight < search(screen).getY(), layout.get("header"));
        evidence.require(phase + "-visible-controls-in-canvas", screen.children().stream()
            .filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
            .filter(widget -> widget.visible).allMatch(widget -> widget.getX() >= 0 && widget.getY() >= header
                && widget.getX() + widget.getWidth() <= screen.width && widget.getY() + widget.getHeight() <= screen.height),
            "Observed visible widget rectangles; actual input outcomes are separate checks");
        evidence.require(phase + "-detail-viewport-retains-lines", screen.height - 36 - detailTop >= 33, layout.get("detail_viewport"));
        if (coldProfile) evidence.require("cold-gui3-actual-compact-canvas", scale == 3
            && minecraft.options.guiScale().get() == 3 && screen.height < 300,
            window(minecraft));
        else if (scaleIndex == 0) evidence.require("actual-gui2-window", minecraft.getWindow().getWidth() == 1024
            && minecraft.getWindow().getHeight() == 768 && scale == 2, window(minecraft));
    }

    private static Map<String, Object> window(Minecraft minecraft) {
        var window = minecraft.getWindow();
        return Map.of("physical_width", window.getWidth(), "physical_height", window.getHeight(),
            "logical_width", window.getGuiScaledWidth(), "logical_height", window.getGuiScaledHeight(),
            "actual_gui_scale", window.getGuiScale(), "configured_gui_scale", minecraft.options.guiScale().get());
    }
    private static Map<String, Object> target(AbstractWidget widget) {
        return Map.of("class", widget.getClass().getName(), "label", widget.getMessage().getString(),
            "x", widget.getX(), "y", widget.getY(), "width", widget.getWidth(), "height", widget.getHeight(),
            "visible", widget.visible, "active", widget.active);
    }
    private static Map<String, Object> detailTarget(DexScreen screen) {
        int x = integer(screen, "detailX"), y = integer(screen, "detailTop");
        return Map.of("label", "actual details viewport", "x", x + 2, "y", y + 1,
            "width", integer(screen, "detailWidth") - 6, "height", screen.height - 38 - y);
    }
    private static DexScreen screen(Minecraft minecraft) {
        if (!(minecraft.screen instanceof DexScreen result) || minecraft.getOverlay() != null)
            throw new IllegalStateException("Actual packaged Dex is not the current unobscured native screen");
        return result;
    }
    private static Button button(DexScreen screen, String label) {
        return screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
            .filter(value -> value.visible && value.active && value.getMessage().getString().equals(label)).findFirst()
            .orElseThrow(() -> new IllegalStateException("Actual active button is missing: " + label));
    }
    private static Button type(DexScreen screen) {
        return screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
            .filter(value -> value.visible && value.active && value.getMessage().getString().startsWith("Type: ")).findFirst().orElseThrow();
    }
    private static EditBox search(DexScreen screen) {
        return screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
            .filter(value -> value.getMessage().getString().equals("Search species name, registry ID, or Pokédex number")).findFirst().orElseThrow();
    }
    private static List<AbstractButton> rows(DexScreen screen) {
        return screen.children().stream().filter(AbstractButton.class::isInstance).map(AbstractButton.class::cast)
            .filter(value -> value.visible && value.getClass().getName().equals("dev.anya.unyieldingdex.client.DexScreen$Row")).toList();
    }
    private static List<String> rowNames(DexScreen screen) { return rows(screen).stream().map(value -> value.getMessage().getString()).toList(); }
    private static DexData.SpeciesEntry selected(DexScreen screen) { return (DexData.SpeciesEntry) field(screen, "selected"); }
    @SuppressWarnings("unchecked") private static List<FormattedCharSequence> lines(DexScreen screen) { return (List<FormattedCharSequence>) field(screen, "detailLines"); }
    private static int maxScroll(DexScreen screen) { return Math.max(0, lines(screen).size() - Math.max(1, (screen.height - 36 - integer(screen, "detailTop")) / 11)); }
    private static int integer(Object owner, String name) { return ((Number) field(owner, name)).intValue(); }
    private static Object field(Object owner, String name) {
        try {
            var field = owner.getClass().getDeclaredField(name);
            if (!field.trySetAccessible()) throw new IllegalAccessException("Read-only field unavailable: " + name);
            return field.get(owner);
        } catch (ReflectiveOperationException exception) { throw new IllegalStateException("Read-only product observation failed: " + name, exception); }
    }
    private static String plain(FormattedCharSequence line) {
        StringBuilder value = new StringBuilder();
        line.accept((index, style, codepoint) -> { value.appendCodePoint(codepoint); return true; });
        return value.toString();
    }
}
