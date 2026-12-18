/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.client;

import com.kleinblue.ae2stasksubmitter.Tags;
import com.kleinblue.ae2stasksubmitter.block.OrbitTheme;
import com.kleinblue.ae2stasksubmitter.block.TileTaskSubmitter;
import com.kleinblue.ae2stasksubmitter.container.ContainerTaskSubmitter;
import com.kleinblue.ae2stasksubmitter.network.MessageAutoConsume;
import com.kleinblue.ae2stasksubmitter.network.MessageOrbitTheme;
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
 * Status, auto consume and projection palette controls for one task submitter.
 */
public class GuiTaskSubmitter extends GuiContainer {

    private static final ResourceLocation TEXTURE = new ResourceLocation(Tags.MOD_ID, "textures/gui/task_submitter.png"
    );
    private static final int PANEL_WIDTH = 176;
    private static final int PANEL_HEIGHT = 108;
    private static final int THEME_HEIGHT = 46;
    private static final int THEME_Y = 104;
    private static final int SWATCH_SIZE = 18;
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
        this.ySize = PANEL_HEIGHT + THEME_HEIGHT;
    }

    @Override
    public void initGui() {
        super.initGui();
        this.toggleButton = new GuiToggleButton(this.guiLeft + BUTTON_X, this.guiTop + BUTTON_Y);
        this.buttonList.add(this.toggleButton);
        int x = this.guiLeft + 9;
        for (OrbitTheme theme : OrbitTheme.values()) {
            this.buttonList.add(new GuiThemeButton(x, this.guiTop + THEME_Y + 22, theme));
            x += SWATCH_SIZE + 2;
        }
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partialTicks, int mouseX, int mouseY) {
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        this.mc.getTextureManager().bindTexture(TEXTURE);
        // Reuse the existing divider, side rails and lower edge. The toggle texture begins below the panel.
        this.drawTexturedModalRect(this.guiLeft, this.guiTop, 0, 0, this.xSize, THEME_Y);
        this.drawTexturedModalRect(this.guiLeft, this.guiTop + THEME_Y, 0, 20, this.xSize, THEME_HEIGHT);
        this.drawTexturedModalRect(this.guiLeft, this.guiTop + THEME_Y + THEME_HEIGHT, 0, THEME_Y, this.xSize,
            PANEL_HEIGHT - THEME_Y
        );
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
            case TileTaskSubmitter.STATUS_REFUND:
                statusKey = "gui.ae2s_task_submitter.status.refund";
                statusColor = 0xB4761F;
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
        font.drawSplitString(I18n.format(hintKey), 8, 69, PANEL_WIDTH - 16, 0x5A6070);
        font.drawString(I18n.format("gui.ae2s_task_submitter.completed", this.tile.getCompletedLastScan()), 8, 91,
            0x5A6070
        );

        String label = this.tile.getOrbitTheme() == OrbitTheme.AUTO
            ? "gui.ae2s_task_submitter.theme.cycling"
            : "gui.ae2s_task_submitter.theme.selected";
        String name = I18n.format(this.tile.getDisplayedOrbitTheme().translationKey());
        font.drawString(I18n.format(label, name), 8, THEME_Y + 7, 0x404054);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        super.drawScreen(mouseX, mouseY, partialTicks);
        for (GuiButton button : this.buttonList) {
            if (button instanceof GuiThemeButton && button.isMouseOver()) {
                OrbitTheme theme = ((GuiThemeButton) button).theme;
                this.drawHoveringText(I18n.format(theme.translationKey()), mouseX, mouseY);
                break;
            }
        }
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button instanceof GuiThemeButton) {
            OrbitTheme theme = ((GuiThemeButton) button).theme;
            // The selected marker follows the server's acknowledgement, including edits by other viewers.
            PacketHandler.INSTANCE.sendToServer(new MessageOrbitTheme(this.inventorySlots.windowId, theme));
        }
    }

    private final class GuiThemeButton extends GuiButton {

        private final OrbitTheme theme;

        private GuiThemeButton(int x, int y, OrbitTheme theme) {
            super(1 + theme.id(), x, y, SWATCH_SIZE, SWATCH_SIZE, "");
            this.theme = theme;
        }

        @Override
        public void drawButton(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
            if (!this.visible) {
                return;
            }
            int right = this.x + this.width;
            int bottom = this.y + this.height;
            this.hovered = mouseX >= this.x && mouseY >= this.y && mouseX < right && mouseY < bottom;
            boolean selected = tile.getOrbitTheme() == this.theme;
            Gui.drawRect(this.x, this.y, right, bottom, selected ? 0xFF182241 : 0xFF666C83);
            int border = selected || this.hovered ? 0xFFFFFFFF : 0xFF30364B;
            Gui.drawRect(this.x + 1, this.y + 1, right - 1, bottom - 1, border);
            this.drawGradientRect(this.x + 2, this.y + 2, right - 2, bottom - 2, 0xFF000000 | this.theme.swatchTop(),
                0xFF000000 | this.theme.swatchBottom()
            );
            if (this.theme == OrbitTheme.AUTO) {
                this.drawCenteredString(fontRenderer, "A", this.x + this.width / 2, this.y + 5, 0xFFFFFF);
            }
            if (selected) {
                Gui.drawRect(this.x + 4, bottom + 2, right - 4, bottom + 4, 0xFF25315A);
            }
        }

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
