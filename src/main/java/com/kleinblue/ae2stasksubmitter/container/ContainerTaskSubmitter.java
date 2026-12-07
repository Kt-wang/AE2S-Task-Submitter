/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.container;

import com.kleinblue.ae2stasksubmitter.block.TileTaskSubmitter;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;

/**
 * Slotless container for a task submitter. It only carries the tile entity so the GUI talks to the right block.
 */
public class ContainerTaskSubmitter extends Container {

    private final TileTaskSubmitter tile;

    public ContainerTaskSubmitter(InventoryPlayer playerInventory, TileTaskSubmitter tile) {
        this.tile = tile;
    }

    public TileTaskSubmitter getTile() {
        return this.tile;
    }

    @Override
    public boolean canInteractWith(EntityPlayer player) {
        if (this.tile == null || this.tile.getWorld() == null) {
            return false;
        }
        if (this.tile.getWorld().getTileEntity(this.tile.getPos()) != this.tile) {
            return false;
        }
        // Only the server decides this; asking on the client would close the gui it just opened.
        if (!player.world.isRemote && !this.tile.mayUse(player)) {
            return false;
        }
        return player.getDistanceSq(this.tile.getPos().getX() + 0.5D, this.tile.getPos().getY() + 0.5D,
                this.tile.getPos().getZ() + 0.5D
            ) <=
            64.0D;
    }

    @Override
    public ItemStack transferStackInSlot(EntityPlayer player, int index) {
        return ItemStack.EMPTY;
    }

}
