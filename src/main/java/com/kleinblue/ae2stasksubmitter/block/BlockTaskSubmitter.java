/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.block;

import com.kleinblue.ae2stasksubmitter.AE2STaskSubmitter;
import com.kleinblue.ae2stasksubmitter.ModCreativeTabs;
import com.kleinblue.ae2stasksubmitter.Tags;
import com.kleinblue.ae2stasksubmitter.common.GuiHandler;

import net.minecraft.block.BlockContainer;
import net.minecraft.block.BlockHorizontal;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.PropertyDirection;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumBlockRenderType;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.Mirror;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;

/**
 * The task submitter block: an ME network device that finishes FTB Quests item tasks on its own.
 */
public class BlockTaskSubmitter extends BlockContainer {

    public static final PropertyDirection FACING = BlockHorizontal.FACING;

    public BlockTaskSubmitter() {
        super(Material.IRON);
        this.setRegistryName(new ResourceLocation(Tags.MOD_ID, "task_submitter"));
        this.setTranslationKey(Tags.MOD_ID + ".task_submitter");
        this.setHardness(3.0F);
        this.setResistance(8.0F);
        this.setCreativeTab(ModCreativeTabs.MAIN);
        this.setDefaultState(this.blockState.getBaseState().withProperty(FACING, EnumFacing.NORTH));
    }

    @Override
    public TileEntity createNewTileEntity(World worldIn, int meta) {
        return new TileTaskSubmitter();
    }

    /**
     * {@link BlockContainer} reports {@link EnumBlockRenderType#INVISIBLE} for every state, which is meant for blocks
     * that have nothing but a tile entity renderer. This one has a real block model, so it has to opt back in.
     *
     * @param state the state being rendered
     * @return the render type used for this block
     */
    @Override
    public EnumBlockRenderType getRenderType(IBlockState state) {
        return EnumBlockRenderType.MODEL;
    }

    @Override
    public IBlockState getStateForPlacement(World world, BlockPos pos, EnumFacing facing, float hitX, float hitY,
        float hitZ, int meta, EntityLivingBase placer
    ) {
        return this.getDefaultState().withProperty(FACING, placer.getHorizontalFacing().getOpposite());
    }

    @Override
    public void onBlockPlacedBy(World world, BlockPos pos, IBlockState state, EntityLivingBase placer, ItemStack stack
    ) {
        if (world.isRemote || !(placer instanceof EntityPlayer)) {
            return;
        }

        TileEntity tileEntity = world.getTileEntity(pos);
        if (tileEntity instanceof TileTaskSubmitter) {
            ((TileTaskSubmitter) tileEntity).setOwner((EntityPlayer) placer);
        }
    }

    @Override
    public boolean onBlockActivated(World world, BlockPos pos, IBlockState state, EntityPlayer player, EnumHand hand,
        EnumFacing side, float hitX, float hitY, float hitZ
    ) {
        if (world.isRemote) {
            return true;
        }
        if (!player.canPlayerEdit(pos, side, player.getHeldItem(hand))) {
            return true;
        }

        TileEntity tileEntity = world.getTileEntity(pos);
        if (tileEntity instanceof TileTaskSubmitter) {
            TileTaskSubmitter submitter = (TileTaskSubmitter) tileEntity;
            if (!submitter.mayUse(player)) {
                player.sendStatusMessage(new TextComponentTranslation("gui.ae2s_task_submitter.not_owner"), true);
                return true;
            }
            submitter.claimOwner(player);
            player.openGui(AE2STaskSubmitter.instance, GuiHandler.ID, world, pos.getX(), pos.getY(), pos.getZ());
        }
        return true;
    }

    @Override
    public IBlockState withRotation(IBlockState state, Rotation rotation) {
        return state.withProperty(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public IBlockState withMirror(IBlockState state, Mirror mirror) {
        return state.withRotation(mirror.toRotation(state.getValue(FACING)));
    }

    @Override
    public IBlockState getStateFromMeta(int meta) {
        return this.getDefaultState().withProperty(FACING, EnumFacing.byHorizontalIndex(meta & 3));
    }

    @Override
    public int getMetaFromState(IBlockState state) {
        return state.getValue(FACING).getHorizontalIndex();
    }

    @Override
    protected BlockStateContainer createBlockState() {
        return new BlockStateContainer(this, FACING);
    }

}
