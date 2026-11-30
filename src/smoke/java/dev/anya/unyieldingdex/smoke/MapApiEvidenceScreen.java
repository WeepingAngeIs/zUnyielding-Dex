package dev.anya.unyieldingdex.smoke;

import dev.anya.unyieldingdex.api.map.MapIconAdapter;
import dev.anya.unyieldingdex.api.map.MapVisibilityPolicy;
import dev.anya.unyieldingdex.client.portrait.PortraitRequest;
import dev.anya.unyieldingdex.client.portrait.PortraitService;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Original CI-only render evidence. The permission inputs are explicitly synthetic. */
final class MapApiEvidenceScreen extends Screen {
    private final PortraitService portraits;
    private final PortraitRequest request;
    private boolean authorizedTextureDrawn;
    private boolean deniedIconsAbsent = true;

    MapApiEvidenceScreen(PortraitService portraits, PortraitRequest request) {
        super(Component.literal("Optional map API fixture — not Xaero"));
        this.portraits = portraits;
        this.request = request;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0xFF111626);
        graphics.drawCenteredString(font, title, width / 2, 18, 0xFFF0E9FF);
        graphics.drawCenteredString(font, "CI-only synthetic permissions · shared Dex portrait cache", width / 2, 37, 0xFFB8BED4);
        int cardWidth = (width - 36) / 2;
        card(graphics, 12, 65, cardWidth, "Authorized / seen / in range", "Cached texture drawn", true,
            MapVisibilityPolicy.Evidence.ALLOWED, MapVisibilityPolicy.Evidence.ALLOWED, 4);
        card(graphics, 24 + cardWidth, 65, cardWidth, "Server denied", "No icon", false,
            MapVisibilityPolicy.Evidence.DENIED, MapVisibilityPolicy.Evidence.ALLOWED, 4);
        card(graphics, 12, 185, cardWidth, "Unseen", "No icon", false,
            MapVisibilityPolicy.Evidence.ALLOWED, MapVisibilityPolicy.Evidence.DENIED, 4);
        card(graphics, 24 + cardWidth, 185, cardWidth, "Out of range", "No icon", false,
            MapVisibilityPolicy.Evidence.ALLOWED, MapVisibilityPolicy.Evidence.ALLOWED, 4097);
        graphics.drawCenteredString(font, "No map mod is connected to this fixture.", width / 2, height - 35, 0xFFD2CADF);
        graphics.drawCenteredString(font, "This screen verifies the optional API and cache reuse only.", width / 2, height - 21, 0xFFABB5CE);
    }

    private void card(GuiGraphics graphics, int x, int y, int cardWidth, String label, String outcome,
                      boolean authorized, MapVisibilityPolicy.Evidence permission,
                      MapVisibilityPolicy.Evidence seen, double distanceSquared) {
        graphics.fill(x, y, x + cardWidth, y + 108, 0xFF232B40);
        graphics.drawString(font, label, x + 10, y + 10, 0xFFF0E9FF, false);
        var candidate = new MapIconAdapter.Candidate(new UUID(0, 1), request.speciesId(), request.form(),
            request.aspects(), request.shiny(), new MapVisibilityPolicy.Context(permission, seen, true, true,
                "minecraft:overworld", "minecraft:overworld", distanceSquared, 64, 100, 10));
        var icon = portraits.mapIcon(candidate);
        if (icon.isPresent()) {
            var texture = icon.get();
            graphics.blit(ResourceLocation.parse(texture.textureId()), x + 10, y + 30, 64, 64, 0, 0,
                texture.width(), texture.height(), texture.width(), texture.height());
            if (authorized) authorizedTextureDrawn = true;
            else deniedIconsAbsent = false;
        }
        int color = authorized ? 0xFFA2F1C7 : 0xFFCCD3E8;
        graphics.drawString(font, outcome, x + (authorized ? 80 : 10), y + 48, color, false);
        if (!authorized && icon.isPresent()) {
            graphics.drawString(font, "FAIL: unexpected icon", x + 80, y + 67, 0xFFFF8D99, false);
        }
    }

    boolean authorizedTextureDrawn() { return authorizedTextureDrawn; }
    boolean deniedIconsAbsent() { return deniedIconsAbsent; }
    @Override public boolean isPauseScreen() { return false; }
}
