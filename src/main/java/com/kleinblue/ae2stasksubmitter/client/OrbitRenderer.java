/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.client;

import com.kleinblue.ae2stasksubmitter.Tags;
import com.kleinblue.ae2stasksubmitter.block.TileTaskSubmitter;

import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.opengl.GL11;

/** Draw the hologram in two batches. The low platform stays in the static chunk mesh. */
@SideOnly(Side.CLIENT)
public final class OrbitRenderer extends TileEntitySpecialRenderer<TileTaskSubmitter> implements OrbitMesh.Sink {

    private static final ResourceLocation TEXTURE = new ResourceLocation(Tags.MOD_ID, "textures/effects/orbit.png");

    private BufferBuilder buffer;
    private OrbitPalette palette;
    private boolean translucent;

    @Override
    public void render(TileTaskSubmitter tile, double x, double y, double z, float partialTicks, int destroyStage,
        float alpha
    ) {
        if (destroyStage >= 0 || tile.isInvalid()) {
            return;
        }
        float previousX = OpenGlHelper.lastBrightnessX;
        float previousY = OpenGlHelper.lastBrightnessY;
        this.bindTexture(TEXTURE);
        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate(x + 0.5, y, z + 0.5);
            EnumFacing facing = EnumFacing.byHorizontalIndex(tile.getBlockMetadata());
            GlStateManager.rotate(180 - facing.getHorizontalAngle(), 0, 1, 0);
            GlStateManager.scale(1.0F / 16, 1.0F / 16, 1.0F / 16);
            GlStateManager.translate(-8, 0, -8);
            GlStateManager.disableCull();
            GlStateManager.disableLighting();
            GlStateManager.shadeModel(GL11.GL_SMOOTH);
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240, 240);
            GlStateManager.color(1, 1, 1, 1);
            this.buffer = Tessellator.getInstance().getBuffer();
            this.palette = OrbitPalette.of(tile.getDisplayedOrbitTheme());
            this.translucent = false;
            this.begin();
            boolean detailed = x * x + y * y + z * z < 24 * 24;
            int mode = switch (tile.getOrbitStatus()) {
                case TileTaskSubmitter.STATUS_NO_CHANNEL -> OrbitMesh.AMBER;
                case TileTaskSubmitter.STATUS_REFUND -> OrbitMesh.REFUND;
                default -> OrbitMesh.NORMAL;
            };
            // Convert the camera offset back to the model axes, so the rim follows the silhouette on all four sides.
            Vec3d camera = ActiveRenderInfo.getCameraPosition();
            double dx = camera.x - x - 0.5;
            double dy = camera.y - y - 26.0 / 16;
            double dz = camera.z - z - 0.5;
            double localX = dz * facing.getXOffset() - dx * facing.getZOffset();
            double localZ = -dx * facing.getXOffset() - dz * facing.getZOffset();
            OrbitMesh.draw(this, tile.getOrbitTime(partialTicks), tile.getWorkIntensity(partialTicks),
                tile.isOrbitPowered(), detailed, tile.getEffectTime(partialTicks),
                tile.getProjectionLevel(partialTicks), tile.isOrbitPowered() ? mode : OrbitMesh.NORMAL, localX * 16,
                dy * 16, localZ * 16, this.palette
            );
            Tessellator.getInstance().draw();
        } finally {
            this.buffer = null;
            GlStateManager.depthMask(true);
            GlStateManager.disableBlend();
            GlStateManager.enableAlpha();
            GlStateManager.enableCull();
            GlStateManager.enableLighting();
            GlStateManager.shadeModel(GL11.GL_FLAT);
            GlStateManager.color(1, 1, 1, 1);
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, previousX, previousY);
            GlStateManager.popMatrix();
        }
    }

    private void begin() {
        this.buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
    }

    @Override
    public void vertex(double x, double y, double z, float u, float v, int argb) {
        // The five bodies use local Blockbench UVs. Lights and solid quads already address the shared effects tile.
        if (v < 0.5F) {
            u = this.palette.atlasU(u);
            v = this.palette.atlasV(v);
        }
        int alpha = argb >>> 24;
        if (!this.translucent && alpha < 255) {
            Tessellator.getInstance().draw();
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
            );
            GlStateManager.disableAlpha();
            GlStateManager.depthMask(false);
            this.translucent = true;
            this.begin();
        }
        this.buffer.pos(x, y, z).tex(u, v).color(argb >> 16 & 255, argb >> 8 & 255, argb & 255, alpha).endVertex();
    }

}
