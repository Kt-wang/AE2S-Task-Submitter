/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.client;

import com.kleinblue.ae2stasksubmitter.Tags;
import com.kleinblue.ae2stasksubmitter.block.TileTaskSubmitter;
import com.kleinblue.ae2stasksubmitter.container.ContainerTaskSubmitter;
import com.kleinblue.ae2stasksubmitter.network.MessageAutoConsume;
import com.kleinblue.ae2stasksubmitter.network.PacketHandler;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.util.ResourceLocation;

/**
 * Status panel plus the auto consume switch of a task submitter.
 */
public class GuiTaskSubmitter extends GuiContainer {

    private static final ResourceLocation TEXTURE = new ResourceLocation(Tags.MOD_ID, "textures/gui/task_submitter.png"
    );
    private static final int PANEL_WIDTH = 176;
    private static final int PANEL_HEIGHT = 108;
    private static final int BUTTON_X = 38;
    private static final int BUTTON_Y = 42;
    private static final int BUTTON_WIDTH = 100;
    private static final int BUTTON_HEIGHT = 20;
    private static final int BUTTON_TEXTURE_V = 120;

    private final TileTaskSubmitter tile;

    private GuiToggleButton toggleButton;

    public GuiTaskSubmitter(InventoryPlayer playerInventory, TileTaskSubmitter tile) {
        super(new ContainerTaskSubmitter(playerInventory, tile));
        this.tile = tile;
        this.xSize = PANEL_WIDTH;
        this.ySize = PANEL_HEIGHT;
    }

    @Override
    public void initGui() {
        super.initGui();
        this.toggleButton = new GuiToggleButton(this.guiLeft + BUTTON_X, this.guiTop + BUTTON_Y);
        this.buttonList.add(this.toggleButton);
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partialTicks, int mouseX, int mouseY) {
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        this.mc.getTextureManager().bindTexture(TEXTURE);
        this.drawTexturedModalRect(this.guiLeft, this.guiTop, 0, 0, this.xSize, this.ySize);
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int mouseX, int mouseY) {
        FontRenderer font = this.fontRenderer;
        font.drawString(I18n.format("gui.ae2s_task_submitter.title"), 8, 8, 0x404040);

        byte state = this.tile.getStatus();
        String statusKey;
        int statusColor;
        switch (state) {
            case TileTaskSubmitter.STATUS_ACTIVE:
                statusKey = "gui.ae2s_task_submitter.status.active";
                statusColor = 0x2E7D46;
                break;
            case TileTaskSubmitter.STATUS_DUPLICATE:
                statusKey = "gui.ae2s_task_submitter.status.duplicate";
                statusColor = 0x6A4B9E;
                break;
            case TileTaskSubmitter.STATUS_ERROR:
                statusKey = "gui.ae2s_task_submitter.status.error";
                statusColor = 0xB03A3A;
                break;
            case TileTaskSubmitter.STATUS_NO_CHANNEL:
                statusKey = "gui.ae2s_task_submitter.status.no_channel";
                statusColor = 0xB4761F;
                break;
            case TileTaskSubmitter.STATUS_NO_TEAM:
                statusKey = "gui.ae2s_task_submitter.status.no_team";
                statusColor = 0xB05A22;
                break;
            case TileTaskSubmitter.STATUS_NO_GRID:
            default:
                statusKey = "gui.ae2s_task_submitter.status.no_grid";
                statusColor = 0xB03A3A;
                break;
        }
        Gui.drawRect(9, 26, 13, 30, statusColor);
        font.drawString(I18n.format(statusKey), 17, 25, statusColor);

        String hintKey = this.tile.isAutoConsume()
            ? "gui.ae2s_task_submitter.hint.consume"
            : "gui.ae2s_task_submitter.hint.detect";
        font.drawString(I18n.format(hintKey), 8, 70, 0x5A6070);
        font.drawString(I18n.format("gui.ae2s_task_submitter.completed", this.tile.getCompletedLastScan()), 8, 84,
            0x5A6070
        );
    }

    private final class GuiToggleButton extends GuiButton {

        private GuiToggleButton(int x, int y) {
            super(0, x, y, BUTTON_WIDTH, BUTTON_HEIGHT, "");
        }

        @Override
        public void drawButton(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
            if (!this.visible) {
                return;
            }
            boolean hovered = mouseX >= this.x &&
                mouseY >= this.y &&
                mouseX < this.x + this.width &&
                mouseY < this.y + this.height;
            boolean enabled = tile.isAutoConsume();

            mc.getTextureManager().bindTexture(TEXTURE);
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            int u = enabled ? 0 : BUTTON_WIDTH;
            this.drawTexturedModalRect(this.x, this.y, u, BUTTON_TEXTURE_V, this.width, this.height);
            if (hovered) {
                GlStateManager.enableBlend();
                Gui.drawRect(this.x + 1, this.y + 1, this.x + this.width - 1, this.y + this.height - 1, 0x22000000);
                GlStateManager.disableBlend();
            }

            String label = I18n.format(enabled
                    ? "gui.ae2s_task_submitter.consume.on"
                    : "gui.ae2s_task_submitter.consume.off"
            );
            this.drawCenteredString(fontRenderer, label, this.x + this.width / 2, this.y + 6, 0x1F1F1F);
        }

        @Override
        public boolean mousePressed(Minecraft mc, int mouseX, int mouseY) {
            boolean pressed = super.mousePressed(mc, mouseX, mouseY);
            if (pressed) {
                boolean next = !tile.isAutoConsume();
                tile.setAutoConsume(next);
                PacketHandler.INSTANCE.sendToServer(new MessageAutoConsume(tile.getPos(), next));
            }
            return pressed;
        }

    }

}
