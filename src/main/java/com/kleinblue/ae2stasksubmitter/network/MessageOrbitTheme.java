/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.network;

import com.kleinblue.ae2stasksubmitter.block.OrbitTheme;
import com.kleinblue.ae2stasksubmitter.block.TileTaskSubmitter;
import com.kleinblue.ae2stasksubmitter.container.ContainerTaskSubmitter;
import io.netty.buffer.ByteBuf;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/** The server's open container identifies the machine. The client never supplies world coordinates. */
public final class MessageOrbitTheme implements IMessage {

    private int windowId;
    private OrbitTheme theme;

    public MessageOrbitTheme() { }

    public MessageOrbitTheme(int windowId, OrbitTheme theme) {
        this.windowId = windowId;
        this.theme = theme;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        if (buf.readableBytes() != 2) {
            this.theme = null;
            return;
        }
        this.windowId = buf.readUnsignedByte();
        this.theme = OrbitTheme.fromId(buf.readUnsignedByte());
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeByte(this.windowId);
        buf.writeByte(this.theme.id());
    }

    OrbitTheme requestedTheme(int openWindowId) {
        return this.windowId > 0 && this.windowId == openWindowId ? this.theme : null;
    }

    private void apply(EntityPlayerMP player) {
        if (!player.isEntityAlive() ||
            player.isSpectator() ||
            !(player.openContainer instanceof ContainerTaskSubmitter)) {
            return;
        }
        ContainerTaskSubmitter container = (ContainerTaskSubmitter) player.openContainer;
        OrbitTheme request = this.requestedTheme(container.windowId);
        TileTaskSubmitter tile = container.getTile();
        if (request == null ||
            tile == null ||
            tile.isInvalid() ||
            tile.getWorld() != player.world ||
            request == tile.getOrbitTheme()) {
            return;
        }
        // canInteractWith checks the tile's identity, team permissions and eight-block reach.
        if (player.world.isBlockLoaded(tile.getPos(), false) &&
            container.canInteractWith(player) &&
            player.canPlayerEdit(tile.getPos(), EnumFacing.UP, player.getHeldItemMainhand())) {
            tile.setOrbitTheme(request);
        }
    }

    public static final class Handler implements IMessageHandler<MessageOrbitTheme, IMessage> {

        @Override
        public IMessage onMessage(MessageOrbitTheme message, MessageContext ctx) {
            if (message.theme == null || message.windowId == 0) {
                return null;
            }
            EntityPlayerMP player = ctx.getServerHandler().player;
            MinecraftServer server = player.getServer();
            if (server != null) {
                server.addScheduledTask(() -> message.apply(player));
            }
            return null;
        }

    }

}
