/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.client;

import com.kleinblue.ae2stasksubmitter.block.TileTaskSubmitter;
import com.kleinblue.ae2stasksubmitter.common.GuiHandler;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public class ClientGuiHandler extends GuiHandler {

    @Override
    public Object getClientGuiElement(int id, EntityPlayer player, World world, int x, int y, int z) {
        if (id != ID) {
            return null;
        }
        TileEntity tileEntity = world.getTileEntity(new BlockPos(x, y, z));
        if (tileEntity instanceof TileTaskSubmitter) {
            return new GuiTaskSubmitter(player.inventory, (TileTaskSubmitter) tileEntity);
        }
        return null;
    }

}
