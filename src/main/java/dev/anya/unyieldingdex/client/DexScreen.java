package dev.anya.unyieldingdex.client;

import dev.anya.unyieldingdex.client.portrait.PortraitRequest;
import dev.anya.unyieldingdex.data.CobblemonData;
import dev.anya.unyieldingdex.data.DexData;
import dev.anya.unyieldingdex.data.DexSearch;
import dev.anya.unyieldingdex.data.client.ClientProgress;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.fml.ModList;
import org.lwjgl.glfw.GLFW;
import java.util.*;

/** Only a page of row widgets exists, and only visible portraits are requested. */
public final class DexScreen extends Screen {
    private static final int TEXT = 0xffe8e5ff, MUTED = 0xffb4b3cf, ACCENT = 0xffc4abff;
    private static final int ROW_HEIGHT = 32;
    private static final int MAX_CONTENT_WIDTH = 480, PANEL = 0xb015182b;
    // FancyMenu's retained editor toolbar is about 35 physical pixels tall in
    // the verified pack. Reserve 48 pixels, independent of Minecraft GUI scale.
    // This is an optional layout accommodation, with no FancyMenu class linkage.
    private static final int FANCY_MENU_SAFE_TOP_PIXELS = 48;
    private List<DexData.SpeciesEntry> catalog;
    private List<String> types;
    private final List<Row> rows = new ArrayList<>();
    private List<DexData.SpeciesEntry> filtered = List.of();
    private List<FormattedCharSequence> detailLines = List.of();
    private EditBox search, biome;
    private Button typeButton, progressButton, previous, next, formButton, shinyButton, pause;
    private String searchValue = "", biomeValue = "";
    private DexData.SpeciesEntry selected;
    private int typeIndex, progressIndex, page, formIndex, rowCount, listWidth, detailX, detailWidth, detailTop;
    private int headerY, topOffset, rowsTop, portraitSize, contentX, contentWidth, contentRight;
    private int detailScroll, ticks, lastRevision = -1, seenCount, caughtCount;
    private int lastCatalogRevision = ClientData.catalogRevision();
    private boolean shiny;
    private String note = "";
    private static final String[] PROGRESS = {"All", "Seen", "Caught", "Unseen"};

    public DexScreen() {
        super(Component.translatable("screen.unyieldingdex.title"));
        List<DexData.SpeciesEntry> loaded;
        try { loaded = CobblemonData.catalog(); }
        catch (RuntimeException | LinkageError unavailable) { loaded = List.of(); note = "The loaded species registry is unavailable."; }
        catalog = loaded;
        var set = new TreeSet<String>();
        for (var species : catalog) { set.addAll(species.types()); for (var form : species.forms()) set.addAll(form.types()); }
        var all = new ArrayList<String>(); all.add("all"); all.addAll(set); types = List.copyOf(all);
    }
    @Override protected void init() {
        double guiScale = minecraft.getWindow().getGuiScale();
        headerY = ModList.get().isLoaded("fancymenu")
                ? Math.max(12, (int) Math.ceil(FANCY_MENU_SAFE_TOP_PIXELS / guiScale)) : 12;
        topOffset = headerY - 12;
        rowsTop = 102 + topOffset;
        contentWidth = Math.min(width, MAX_CONTENT_WIDTH);
        contentX = (width - contentWidth) / 2;
        contentRight = contentX + contentWidth;
        listWidth = Math.max(104, Math.min(224, (contentWidth - 36) * 43 / 100));
        detailX = contentX + 24 + listWidth;
        detailWidth = Math.max(72, contentRight - detailX - 12);
        rowCount = Math.max(1, Math.min(12, (height - 32 - rowsTop) / ROW_HEIGHT));
        rows.clear();
        search = new EditBox(font, contentX + 12, 30 + topOffset, Math.max(84, contentWidth - 112), 20, Component.literal("Search species name, registry ID, or Pokédex number"));
        search.setMaxLength(128); search.setHint(Component.literal("Search name / species / number")); search.setValue(searchValue);
        search.setResponder(value -> { searchValue = value; applyFilters(true); }); addRenderableWidget(search);
        pause = addRenderableWidget(Button.builder(Component.literal(ClientRuntime.portraits().isPaused() ? "Resume art" : "Pause art"), button -> {
            var service = ClientRuntime.portraits(); service.setPaused(!service.isPaused());
            button.setMessage(Component.literal(service.isPaused() ? "Resume art" : "Pause art"));
        }).bounds(contentRight - 92, 30 + topOffset, 80, 20).tooltip(Tooltip.create(Component.literal("Pause new portrait work. Existing cached portraits stay available."))).build());
        typeButton = addRenderableWidget(Button.builder(Component.literal("Type: " + types.get(typeIndex)), button -> {
            typeIndex = (typeIndex + (hasShiftDown() ? types.size() - 1 : 1)) % types.size();
            button.setMessage(Component.literal("Type: " + types.get(typeIndex))); applyFilters(true);
        }).bounds(contentX + 12, 56 + topOffset, 82, 20).tooltip(Tooltip.create(Component.literal("Cycle types; Shift-click goes back. Matches alternate forms too."))).build());
        progressButton = addRenderableWidget(Button.builder(Component.literal(PROGRESS[progressIndex]), button -> {
            progressIndex = (progressIndex + 1) % PROGRESS.length;
            button.setMessage(Component.literal(PROGRESS[progressIndex])); applyFilters(true);
        }).bounds(contentX + 98, 56 + topOffset, 62, 20).tooltip(Tooltip.create(Component.literal("Filter by Cobblemon's native seen / owned record."))).build());
        biome = new EditBox(font, contentX + 164, 56 + topOffset, Math.max(40, contentWidth - 176), 20, Component.literal("Filter loaded server biome ID or #namespace:tag"));
        biome.setMaxLength(128); biome.setHint(Component.literal("Biome ID / #tag")); biome.setValue(biomeValue);
        biome.setResponder(value -> { biomeValue = value; ClientData.filterBiome(value); applyFilters(true); }); addRenderableWidget(biome);
        biome.setTooltip(Tooltip.create(Component.literal("Enter an ID fragment, e.g. plains, or a full #namespace:tag. Uses server rules and visibility policy.")));
        previous = addRenderableWidget(Button.builder(Component.literal("‹ Prev"), b -> { if (page > 0) { page--; rebuildRows(); } })
                .bounds(contentX + 12, height - 26, 54, 20).build());
        next = addRenderableWidget(Button.builder(Component.literal("Next ›"), b -> { if ((page + 1) * rowCount < filtered.size()) { page++; rebuildRows(); } })
                .bounds(contentX + 70, height - 26, 54, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose()).bounds(contentRight - 66, height - 26, 54, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Read details"), b -> readVisibleDetails())
                .bounds(contentRight - 156, height - 26, 86, 20)
                .tooltip(Tooltip.create(Component.literal("Narrate visible spawn details. Scroll with Ctrl+Page Up / Down or the mouse wheel."))).build());
        formButton = addRenderableWidget(Button.builder(Component.literal("Form"), b -> {
            if (selected != null && !selected.forms().isEmpty()) { formIndex = (formIndex + 1) % selected.forms().size(); updateFormButtons(); }
        }).bounds(detailX, 174, Math.max(36, detailWidth - 62), 20).build());
        shinyButton = addRenderableWidget(Button.builder(Component.literal("Normal"), b -> {
            shiny = !shiny; updateFormButtons();
        }).bounds(detailX + detailWidth - 58, 174, 58, 20).tooltip(Tooltip.create(Component.literal("Preview normal or shiny artwork; does not change collection progress."))).build());
        // Reflow the detail section with the same inset. Compact windows shrink
        // the portrait before sacrificing the scrollable conditions viewport.
        portraitSize = height < 300 ? 32 : 64;
        int formY = rowsTop + portraitSize + (height < 300 ? 6 : 8);
        formButton.setY(formY); shinyButton.setY(formY);
        detailTop = formY + (height < 300 ? 24 : 28);
        ClientData.filterBiome(biomeValue);
        applyFilters(false); updateProgress(); setInitialFocus(search);
    }
    private void applyFilters(boolean resetPage) {
        var matches = DexSearch.filter(catalog, searchValue, types.get(typeIndex), ClientData.biomeMatches());
        if (progressIndex != 0) matches = matches.stream().filter(entry -> {
            var progress = ClientProgress.read(entry.id());
            return switch (progressIndex) { case 1 -> progress.seen(); case 2 -> progress.caught(); case 3 -> progress == DexData.Progress.UNSEEN; default -> true; };
        }).toList();
        filtered = matches;
        if (resetPage) page = 0;
        page = Math.min(page, Math.max(0, (filtered.size() - 1) / Math.max(1, rowCount)));
        if (selected == null || !filtered.contains(selected)) select(filtered.isEmpty() ? null : filtered.getFirst());
        rebuildRows(); rebuildDetails();
    }
    private void rebuildRows() {
        String focusedId = getFocused() instanceof Row row ? row.entry.id() : null;
        for (var row : rows) removeWidget(row);
        rows.clear();
        int start = page * rowCount, end = Math.min(filtered.size(), start + rowCount);
        for (int i = start; i < end; i++) {
            var row = new Row(contentX + 12, rowsTop + (i - start) * ROW_HEIGHT, listWidth, ROW_HEIGHT - 2, filtered.get(i));
            rows.add(addRenderableWidget(row));
            if (row.entry.id().equals(focusedId)) setFocused(row);
        }
        if (previous != null) previous.active = page > 0;
        if (next != null) next.active = end < filtered.size();
    }
    private void select(DexData.SpeciesEntry entry) {
        selected = entry; formIndex = 0; detailScroll = 0; updateFormButtons(); rebuildDetails();
    }
    private void updateFormButtons() {
        if (formButton == null) return;
        formButton.visible = shinyButton.visible = selected != null;
        if (selected == null) return;
        var form = form();
        formButton.active = selected.forms().size() > 1;
        String name = form == null ? "Standard" : form.name();
        formButton.setMessage(Component.literal(shortText(name, formButton.getWidth() - 8)));
        formButton.setTooltip(Tooltip.create(Component.literal("Form: " + name + ". Click to cycle. Native form progress: " +
                (form == null ? "Unknown" : progressLabel(ClientProgress.readForm(selected.id(), form.name()))))));
        shinyButton.setMessage(Component.literal(shiny ? "Shiny" : "Normal"));
    }
    private DexData.FormEntry form() {
        return selected == null || selected.forms().isEmpty() ? null : selected.forms().get(Math.floorMod(formIndex, selected.forms().size()));
    }
    private PortraitRequest portrait(DexData.SpeciesEntry species, boolean current) {
        var form = current ? form() : species.forms().isEmpty() ? null : species.forms().getFirst();
        return new PortraitRequest(species.id(), form == null ? "normal" : form.name(), form == null ? List.of() : form.aspects(), current && shiny);
    }
    private void rebuildDetails() {
        var lines = new ArrayList<FormattedCharSequence>();
        if (selected != null) {
            var body = ClientData.report(selected.id());
            if (body.report() == null) {
                wrap(lines, "Spawn data: " + body.status()); wrap(lines, body.note());
            } else {
                var report = body.report();
                wrap(lines, "Source: " + report.source().name().toLowerCase(Locale.ROOT) + " server data");
                wrap(lines, report.note());
                if (report.rules().isEmpty()) wrap(lines, "No world-spawn rules reported. Other obtainment sources may exist.");
                for (var rule : report.rules()) {
                    wrap(lines, ""); wrap(lines, "• " + rule.id());
                    wrap(lines, "Pokémon: " + rule.pokemon());
                    wrap(lines, "Bucket: " + rule.bucket() + " | Context: " + rule.context());
                    wrap(lines, "Level: " + rule.level() + " | Relative weight: " + rule.rawWeight());
                    clauses(lines, "Requires any", rule.conditions());
                    clauses(lines, "Excluded by any", rule.anticonditions());
                    clauses(lines, "Also requires any", rule.compositeConditions());
                    clauses(lines, "Also excluded by any", rule.compositeAnticonditions());
                    if (!rule.biomes().isEmpty()) wrap(lines, "Resolved biomes: " + String.join(", ", rule.biomes()));
                    if (rule.partial()) wrap(lines, "Some conditions are unavailable or shortened.");
                    for (String note : rule.notes()) wrap(lines, note);
                }
                if (report.truncated()) wrap(lines, "Additional rules omitted by the display limit.");
            }
        }
        detailLines = List.copyOf(lines);
        detailScroll = Math.min(detailScroll, maxScroll());
    }
    private void clauses(List<FormattedCharSequence> lines, String label, List<DexData.ConditionClause> clauses) {
        for (int i = 0; i < clauses.size(); i++) {
            var clause = clauses.get(i); wrap(lines, label + " " + (i + 1) + " (AND): " + clause.kind());
            clause.fields().forEach((name, value) -> wrap(lines, name + ": " + value));
            if (clause.partial()) wrap(lines, "Additional conditions are unknown.");
        }
    }
    private void wrap(List<FormattedCharSequence> lines, String text) {
        if (lines.size() >= 3000 || font == null) return;
        if (text.isEmpty()) lines.add(FormattedCharSequence.EMPTY);
        else {
            var wrapped = font.split(Component.literal(text), Math.max(40, detailWidth - 10));
            lines.addAll(wrapped.subList(0, Math.min(wrapped.size(), 3000 - lines.size())));
        }
    }
    private void readVisibleDetails() {
        StringBuilder spoken = new StringBuilder(selected == null ? "No species selected. " : selected.displayName() + ". ");
        int count = Math.max(1, (height - 36 - detailTop) / 11);
        for (int i = detailScroll; i < Math.min(detailLines.size(), detailScroll + count); i++) {
            detailLines.get(i).accept((index, style, codepoint) -> { spoken.appendCodePoint(codepoint); return true; });
            spoken.append(' ');
        }
        minecraft.getNarrator().sayNow(Component.literal(spoken.toString()));
    }
    private int maxScroll() { return Math.max(0, detailLines.size() - Math.max(1, (height - 36 - detailTop) / 11)); }
    @Override public void tick() {
        ticks++;
        if (lastCatalogRevision != ClientData.catalogRevision()) {
            lastCatalogRevision = ClientData.catalogRevision();
            String previousType = types.get(typeIndex);
            String previousId = selected == null ? "" : selected.id();
            try {
                catalog = CobblemonData.catalog();
                var available = new TreeSet<String>();
                for (var entry : catalog) { available.addAll(entry.types()); for (var form : entry.forms()) available.addAll(form.types()); }
                var updated = new ArrayList<String>(); updated.add("all"); updated.addAll(available); types = List.copyOf(updated);
                typeIndex = Math.max(0, types.indexOf(previousType));
                typeButton.setMessage(Component.literal("Type: " + types.get(typeIndex)));
                selected = catalog.stream().filter(entry -> entry.id().equals(previousId)).findFirst().orElse(null);
                formIndex = 0; updateFormButtons(); updateProgress(); applyFilters(false);
            } catch (RuntimeException | LinkageError unavailable) { note = "Registry refresh unavailable; showing the previous snapshot."; }
        }
        if (ClientData.revision() != lastRevision) { lastRevision = ClientData.revision(); applyFilters(false); }
        if (ticks % 20 == 0) { updateProgress(); if (progressIndex != 0) applyFilters(false); updateFormButtons(); for (var row : rows) row.updateAccessibleText(); }
    }
    private void updateProgress() {
        seenCount = caughtCount = 0;
        if (!ClientProgress.isSynchronized()) return;
        for (var entry : catalog) { var p = ClientProgress.read(entry.id()); if (p.seen()) seenCount++; if (p.caught()) caughtCount++; }
    }
    // Keep the live world clear: only local text/panel backings are drawn below.
    // Vanilla blur would obscure that world and the already-rendered Dex contents.
    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) { }
    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        backedLabel(graphics, title.getString(), contentX + 12, headerY, TEXT);
        String progress = ClientProgress.isSynchronized() ? "Seen " + seenCount + " · Caught " + caughtCount : "Progress: unknown / awaiting native sync";
        if (contentWidth >= 480) backedLabel(graphics, shortText(progress, contentWidth - 164), contentX + 152, headerY, MUTED);
        graphics.fill(contentX + 10, rowsTop - 2, contentX + 14 + listWidth, height - 32, PANEL);
        graphics.fill(detailX - 4, rowsTop - 2, contentRight - 10, height - 32, PANEL);
        var biomeStatus = ClientData.biomeBody();
        String resultText = filtered.size() + " / " + catalog.size() + " species";
        if (biomeStatus != null && !biomeStatus.status().equals("OK")) resultText = biomeStatus.note();
        else if (!note.isEmpty()) resultText = note;
        String pageLabel = (page + 1) + " / " + Math.max(1, (filtered.size() + rowCount - 1) / rowCount);
        boolean compactFooter = contentWidth < 380;
        int summaryWidth = contentWidth - 24 - (compactFooter ? font.width(pageLabel) + 12 : 0);
        backedLabel(graphics, shortText(resultText, summaryWidth), contentX + 12, 84 + topOffset, MUTED);
        if (compactFooter) backedLabel(graphics, pageLabel, contentRight - 12 - font.width(pageLabel), 84 + topOffset, MUTED);
        if (filtered.isEmpty()) {
            var empty = font.split(Component.literal(catalog.isEmpty() ? "The server has not supplied a species registry yet." : "No matches. Clear filters to browse all species."), listWidth - 8);
            int y = rowsTop + 6; for (var line : empty) { graphics.drawString(font, line, contentX + 16, y, MUTED, false); y += 11; }
        }
        if (selected != null) renderSelected(graphics, mouseX, mouseY);
        if (!compactFooter) backedLabel(graphics, pageLabel, contentX + 130, height - 20, MUTED);
        super.render(graphics, mouseX, mouseY, partialTick);
    }
    private void backedLabel(GuiGraphics graphics, String text, int x, int y, int color) {
        graphics.fill(x - 2, y - 2, x + font.width(text) + 2, y + font.lineHeight + 1, PANEL);
        graphics.drawString(font, text, x, y, color, false);
    }
    private void renderSelected(GuiGraphics g, int mouseX, int mouseY) {
        ClientRuntime.portraits().draw(g, portrait(selected, true), detailX + detailWidth - portraitSize - 2, rowsTop + 2, portraitSize);
        var heading = font.split(Component.literal(selected.displayName()), Math.max(40, detailWidth - portraitSize - 8));
        int y = rowsTop + 4; for (var line : heading.subList(0, Math.min(2, heading.size()))) { g.drawString(font, line, detailX + 2, y, ACCENT, false); y += 10; }
        g.drawString(font, shortText(String.join(" / ", form() == null ? selected.types() : form().types()), detailWidth - portraitSize - 8), detailX + 2, y + 2, MUTED, false);
        if (height >= 300) g.drawString(font, progressLabel(ClientProgress.read(selected.id())), detailX + 2, y + 14, MUTED, false);
        int bottom = height - 36;
        if (bottom > detailTop) {
            g.enableScissor(detailX, detailTop, contentRight - 12, bottom);
            int count = (bottom - detailTop) / 11 + 1;
            for (int i = detailScroll; i < Math.min(detailLines.size(), detailScroll + count); i++)
                g.drawString(font, detailLines.get(i), detailX + 2, detailTop + (i - detailScroll) * 11, TEXT, false);
            g.disableScissor();
            if (maxScroll() > 0) {
                g.fill(contentRight - 14, detailTop, contentRight - 12, bottom, 0xff37354e);
                int position = detailTop + (bottom - detailTop - 10) * detailScroll / maxScroll();
                g.fill(contentRight - 14, position, contentRight - 12, position + 10, ACCENT);
            }
        }
    }
    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (x >= detailX && x < contentRight - 12 && y >= detailTop && y < height - 36) {
            detailScroll = Math.max(0, Math.min(maxScroll(), detailScroll - (int) Math.signum(dy) * 3)); return true;
        }
        if (x >= contentX + 12 && x < contentX + 12 + listWidth && y >= rowsTop && y < height - 32) {
            page = Math.max(0, Math.min(Math.max(0, (filtered.size() - 1) / rowCount), page - (int) Math.signum(dy))); rebuildRows(); return true;
        }
        return super.mouseScrolled(x, y, dx, dy);
    }
    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (hasControlDown() && key == GLFW.GLFW_KEY_F) { setFocused(search); return true; }
        if (key == GLFW.GLFW_KEY_PAGE_DOWN || key == GLFW.GLFW_KEY_PAGE_UP) {
            int direction = key == GLFW.GLFW_KEY_PAGE_DOWN ? 1 : -1;
            if (hasControlDown()) detailScroll = Math.max(0, Math.min(maxScroll(), detailScroll + direction * 6));
            else { page = Math.max(0, Math.min(Math.max(0, (filtered.size() - 1) / rowCount), page + direction)); rebuildRows(); }
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }
    @Override public boolean isPauseScreen() { return false; }
    private String shortText(String value, int pixels) {
        return font.width(value) <= Math.max(1, pixels) ? value : font.plainSubstrByWidth(value, Math.max(1, pixels - 8)) + "…";
    }
    private static String progressLabel(DexData.Progress progress) {
        return switch (progress) { case UNKNOWN -> "Unknown"; case UNSEEN -> "Unseen"; case SEEN -> "Seen"; case CAUGHT -> "Caught / owned"; };
    }
    private final class Row extends AbstractButton {
        private final DexData.SpeciesEntry entry;
        Row(int x, int y, int w, int h, DexData.SpeciesEntry entry) {
            super(x, y, w, h, Component.literal(entry.displayName() + ", " + String.join(", ", entry.types()) + ", " + progressLabel(ClientProgress.read(entry.id()))));
            this.entry = entry;
            updateAccessibleText();
        }
        void updateAccessibleText() {
            setMessage(Component.literal(entry.displayName() + ", " + String.join(", ", entry.types()) + ", " + progressLabel(ClientProgress.read(entry.id()))));
            setTooltip(Tooltip.create(Component.literal(entry.displayName() + " · " + entry.id() + " · " + entry.forms().size() + " forms · " + progressLabel(ClientProgress.read(entry.id())))));
        }
        @Override public void onPress() { select(entry); }
        @Override protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean current = entry.equals(selected);
            g.fill(getX(), getY(), getX() + width, getY() + height, current ? 0xff473865 : isHoveredOrFocused() ? 0xff34314f : 0xff23263d);
            if (isFocused() || current) g.renderOutline(getX(), getY(), width, height, isFocused() ? TEXT : 0xff8b75bb);
            ClientRuntime.portraits().draw(g, portrait(entry, false), getX() + 3, getY() + 3, 24);
            g.drawString(font, shortText(entry.displayName(), width - 34), getX() + 31, getY() + 5, TEXT, false);
            String state = progressLabel(ClientProgress.read(entry.id()));
            g.drawString(font, shortText("#" + entry.dexNumber() + " · " + state, width - 34), getX() + 31, getY() + 17, MUTED, false);
        }
        @Override protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
    }
}
