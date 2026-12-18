/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.block;

import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.block.SoundType;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.List;

/** One item places the whole assembly inside Forge's normal multi-place snapshot transaction. */
public final class ItemBlockTaskSubmitter extends ItemBlock {

    public ItemBlockTaskSubmitter(BlockTaskSubmitter block) {
        super(block);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, World world, List<String> lines, ITooltipFlag flag) {
        super.addInformation(stack, world, lines, flag);
        lines.add(I18n.format("gui.ae2s_task_submitter.placement"));
        lines.add(I18n.format("gui.ae2s_task_submitter.wiring"));
    }

    @Override
    public EnumActionResult onItemUse(EntityPlayer player, World world, BlockPos pos, EnumHand hand, EnumFacing side,
        float hitX, float hitY, float hitZ
    ) {
        ItemStack stack = player.getHeldItem(hand);
        if (stack.isEmpty() || !world.isBlockLoaded(pos, false)) {
            return EnumActionResult.FAIL;
        }
        if (!world.getBlockState(pos).getBlock().isReplaceable(world, pos)) {
            pos = pos.offset(side);
        }
        if (!world.isBlockLoaded(pos, false)) {
            return EnumActionResult.FAIL;
        }
        IBlockState state = this.block.getStateForPlacement(world, pos, side, hitX, hitY, hitZ, 0, player, hand);
        // Vanilla ItemBlock reports SUCCESS for a failed placeBlockAt. Here a rejected frame must fail the whole use.
        if (!this.placeBlockAt(stack, player, world, pos, side, hitX, hitY, hitZ, state)) {
            if (!world.isRemote) {
                player.sendStatusMessage(new TextComponentTranslation("gui.ae2s_task_submitter.placement_failed"), true
                );
            }
            return EnumActionResult.FAIL;
        }
        SoundType sound = state.getBlock().getSoundType(state, world, pos, player);
        world.playSound(player, pos, sound.getPlaceSound(), SoundCategory.BLOCKS, (sound.getVolume() + 1.0F) / 2.0F,
            sound.getPitch() * 0.8F
        );
        stack.shrink(1);
        return EnumActionResult.SUCCESS;
    }

    @Override
    public boolean placeBlockAt(ItemStack stack, EntityPlayer player, World world, BlockPos pos, EnumFacing side,
        float hitX, float hitY, float hitZ, IBlockState state
    ) {
        if (state.getBlock() != this.block ||
            player == null ||
            !AstralAssembly.canPlace(world, pos, state, player, side, stack)) {
            return false;
        }
        if (world.isRemote) {
            return true;
        }
        return AstralAssembly.assemble(world, pos, state, () -> {
            setTileEntityNBT(world, player, pos, stack);
            this.block.onBlockPlacedBy(world, pos, state, player, stack);
            if (player instanceof EntityPlayerMP serverPlayer) {
                CriteriaTriggers.PLACED_BLOCK.trigger(serverPlayer, pos, stack);
            }
        });
    }

}
