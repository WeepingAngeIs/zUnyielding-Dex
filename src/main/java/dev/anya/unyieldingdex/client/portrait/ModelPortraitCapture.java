package dev.anya.unyieldingdex.client.portrait;

import com.cobblemon.mod.common.client.gui.PokemonGuiUtilsKt;
import com.cobblemon.mod.common.client.gui.ProfileTransformType;
import com.cobblemon.mod.common.entity.PoseType;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Quaternionf;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

/** One off-screen, static Cobblemon profile render. Must run on the render thread. */
final class ModelPortraitCapture {
    static NativeImage capture(PortraitRequest request, int size) {
        RenderSystem.assertOnRenderThread();
        Minecraft minecraft = Minecraft.getInstance();
        int drawFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int readFramebuffer = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int[] viewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        int[] scissorBox = new int[4];
        GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, scissorBox);
        float[] clearColor = new float[4];
        GL11.glGetFloatv(GL11.GL_COLOR_CLEAR_VALUE, clearColor);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int blendSrcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        int blendDstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int blendSrcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        int blendDstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        int activeTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        int texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        float[] shaderColor = RenderSystem.getShaderColor().clone();
        Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting sorting = RenderSystem.getVertexSorting();
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        TextureTarget target = null;
        modelView.pushMatrix();
        try {
            // Flush before changing targets so callers never capture a pending GUI batch.
            minecraft.renderBuffers().bufferSource().endBatch();
            // The native list profile uses a 25-pixel slot and total scale 11.25,
            // leaving space around the model. Capture at twice our output
            // resolution with a generous guard, then frame the actual artwork.
            int captureSize = size * 4;
            target = new TextureTarget(captureSize, captureSize, true, Minecraft.ON_OSX);
            target.setClearColor(0, 0, 0, 0);
            RenderSystem.disableScissor();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, captureSize, captureSize, 0, 1000, 21000), VertexSorting.ORTHOGRAPHIC_Z);
            modelView.identity();
            modelView.translate(0, 0, -11000);
            RenderSystem.applyModelViewMatrix();
            for (int attempt = 0; attempt < 2; attempt++) {
                float profileSize = size * (attempt == 0 ? 2.0f : 1.0f);
                try (NativeImage image = render(request, target, captureSize, profileSize)) {
                    Bounds bounds = bounds(image);
                    if (bounds == null) throw new IllegalStateException("Model rendered no visible artwork");
                    // An oversized custom form gets one bounded retry. Never turn
                    // clipped edge pixels into an apparently complete portrait.
                    if (bounds.left() > 1 && bounds.top() > 1
                            && bounds.right() < captureSize - 2 && bounds.bottom() < captureSize - 2) {
                        return fit(image, bounds, size);
                    }
                }
            }
            throw new IllegalStateException("Model exceeds the bounded portrait frame");
        } finally {
            minecraft.renderBuffers().bufferSource().endBatch();
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection, sorting);
            if (target != null) target.destroyBuffers();
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFramebuffer);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFramebuffer);
            RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            RenderSystem.clearColor(clearColor[0], clearColor[1], clearColor[2], clearColor[3]);
            RenderSystem.activeTexture(GL13.GL_TEXTURE0);
            RenderSystem.bindTexture(texture);
            RenderSystem.activeTexture(activeTexture);
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            RenderSystem.depthMask(depthMask);
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            GlStateManager._blendFuncSeparate(blendSrcRgb, blendDstRgb, blendSrcAlpha, blendDstAlpha);
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
            if (scissor) RenderSystem.enableScissor(scissorBox[0], scissorBox[1], scissorBox[2], scissorBox[3]);
            else RenderSystem.disableScissor();
            RenderSystem.setShaderColor(shaderColor[0], shaderColor[1], shaderColor[2], shaderColor[3]);
            Lighting.setupFor3DItems();
        }
    }

    private static NativeImage render(PortraitRequest request, TextureTarget target, int captureSize, float profileSize) {
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);
        PoseStack pose = new PoseStack();
        pose.translate(captureSize / 2.0, (captureSize - profileSize) / 2.0 + profileSize / 25.0, 0);
        Quaternionf rotation = new Quaternionf().rotationXYZ((float) Math.toRadians(13),
                (float) Math.toRadians(35), 0);
        RenderSystem.runAsFancy(() -> {
            PokemonGuiUtilsKt.drawProfilePokemon(ResourceLocation.parse(request.speciesId()), pose,
                    rotation, PoseType.PROFILE, PortraitAssets.state(request), 0.0f,
                    profileSize * 11.25f / 25.0f, ProfileTransformType.PROFILE, false, false,
                    1, 1, 1, 1, 0, 0, 13);
            Minecraft.getInstance().renderBuffers().bufferSource().endBatch();
        });
        NativeImage image = new NativeImage(captureSize, captureSize, false);
        try {
            RenderSystem.bindTexture(target.getColorTextureId());
            // Standard screenshots force alpha opaque. Keep the transparent
            // target background for both the Dex and optional map icons.
            image.downloadTexture(0, false);
            image.flipY();
            return image;
        } catch (RuntimeException | Error failure) {
            image.close();
            throw failure;
        }
    }

    private static Bounds bounds(NativeImage image) {
        int left = image.getWidth(), top = image.getHeight(), right = -1, bottom = -1;
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
            if ((image.getPixelRGBA(x, y) >>> 24) == 0) continue;
            left = Math.min(left, x);
            top = Math.min(top, y);
            right = Math.max(right, x);
            bottom = Math.max(bottom, y);
        }
        return right < 0 ? null : new Bounds(left, top, right, bottom);
    }

    private static NativeImage fit(NativeImage source, Bounds bounds, int size) {
        NativeImage output = new NativeImage(size, size, true);
        try {
            for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) output.setPixelRGBA(x, y, 0);
            int width = bounds.right() - bounds.left() + 1;
            int height = bounds.bottom() - bounds.top() + 1;
            int available = size - 2 * Math.max(2, size / 16);
            double scale = (double) available / Math.max(width, height);
            int drawWidth = Math.max(1, (int) Math.round(width * scale));
            int drawHeight = Math.max(1, (int) Math.round(height * scale));
            int left = (size - drawWidth) / 2, top = (size - drawHeight) / 2;
            // Nearest sampling preserves the locally installed model's pixel-art
            // textures. The ordinary capture has enough pixels to downsample.
            for (int y = 0; y < drawHeight; y++) for (int x = 0; x < drawWidth; x++) {
                int sourceX = bounds.left() + Math.min(width - 1, (int) ((x + 0.5) * width / drawWidth));
                int sourceY = bounds.top() + Math.min(height - 1, (int) ((y + 0.5) * height / drawHeight));
                output.setPixelRGBA(left + x, top + y, source.getPixelRGBA(sourceX, sourceY));
            }
            return output;
        } catch (RuntimeException | Error failure) {
            output.close();
            throw failure;
        }
    }

    private record Bounds(int left, int top, int right, int bottom) { }
}
