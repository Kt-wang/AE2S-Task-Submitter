/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.network;

import com.kleinblue.ae2stasksubmitter.block.TileTaskSubmitter;
import io.netty.buffer.ByteBuf;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * Client to server switch flip for the auto consume option.
 */
public class MessageAutoConsume implements IMessage {

    private BlockPos pos;
    private boolean value;

    public MessageAutoConsume() { }

    public MessageAutoConsume(BlockPos pos, boolean value) {
        this.pos = pos;
        this.value = value;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        PacketBuffer packetBuffer = new PacketBuffer(buf);
        this.pos = packetBuffer.readBlockPos();
        this.value = packetBuffer.readBoolean();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        PacketBuffer packetBuffer = new PacketBuffer(buf);
        packetBuffer.writeBlockPos(this.pos);
        packetBuffer.writeBoolean(this.value);
    }

    public static class Handler implements IMessageHandler<MessageAutoConsume, IMessage> {

        @Override
        public IMessage onMessage(MessageAutoConsume message, MessageContext ctx) {
            EntityPlayerMP player = ctx.getServerHandler().player;
            player.getServer().addScheduledTask(() -> {
                World world = player.world;
                if (player.getDistanceSq(message.pos.getX() + 0.5D, message.pos.getY() + 0.5D, message.pos.getZ() + 0.5D) > 64.0D) {
                    return;
                }
                if (!player.canPlayerEdit(message.pos, EnumFacing.UP, player.getHeldItemMainhand())) {
                    return;
                }
                TileEntity tileEntity = world.getTileEntity(message.pos);
                if (tileEntity instanceof TileTaskSubmitter && ((TileTaskSubmitter) tileEntity).mayUse(player)) {
                    ((TileTaskSubmitter) tileEntity).setAutoConsume(message.value);
                }
            });
            return null;
        }

    }

}
