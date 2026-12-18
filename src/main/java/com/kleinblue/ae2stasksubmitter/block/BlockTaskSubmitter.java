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
import net.minecraft.block.properties.PropertyInteger;
import net.minecraft.block.state.BlockFaceShape;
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
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.ChunkCache;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;

/**
 * The task submitter block: an ME network device that finishes FTB Quests item tasks on its own.
 */
public class BlockTaskSubmitter extends BlockContainer {

    public static final PropertyDirection FACING = BlockHorizontal.FACING;
    // Derived for the baked plinth only. Saved metadata still consists of the original two facing bits.
    private static final PropertyInteger THEME = PropertyInteger.create("theme", 0, 6);
    private static final AxisAlignedBB BASE = new AxisAlignedBB(0, 0, 0, 1, 4 / 16D, 1);
    private static final AxisAlignedBB LOWER_PLANET = new AxisAlignedBB(1 / 16D, 13.7 / 16D, 1 / 16D, 15 / 16D, 1,
        15 / 16D
    );

    public BlockTaskSubmitter() {
        super(Material.IRON);
        this.setRegistryName(new ResourceLocation(Tags.MOD_ID, "task_submitter"));
        this.setTranslationKey(Tags.MOD_ID + ".task_submitter");
        this.setHardness(3.0F);
        this.setResistance(8.0F);
        this.setCreativeTab(ModCreativeTabs.MAIN);
        this.useNeighborBrightness = true;
        this.setDefaultState(this.blockState
                .getBaseState()
                .withProperty(FACING, EnumFacing.NORTH)
                .withProperty(THEME, OrbitTheme.NEBULA.id())
        );
    }

    static RayTraceResult nearestHit(Vec3d start, RayTraceResult base, RayTraceResult projection) {
        if (projection == null) {
            return base;
        }
        return base == null || start.squareDistanceTo(projection.hitVec) < start.squareDistanceTo(base.hitVec)
            ? projection
            : base;
    }

    @Override
    public AxisAlignedBB getBoundingBox(IBlockState state, IBlockAccess world, BlockPos pos) {
        return BASE;
    }

    @Override
    public RayTraceResult collisionRayTrace(IBlockState state, World world, BlockPos pos, Vec3d start, Vec3d end) {
        // The lower hemisphere is interactive, but neither it nor the air beneath it obstructs entities.
        return nearestHit(start, this.rayTrace(pos, start, end, BASE), this.rayTrace(pos, start, end, LOWER_PLANET));
    }

    @Override
    public boolean isFullCube(IBlockState state) {
        return false;
    }

    @Override
    public boolean isOpaqueCube(IBlockState state) {
        return false;
    }

    @Override
    public boolean isSideSolid(IBlockState state, IBlockAccess world, BlockPos pos, EnumFacing side) {
        return side == EnumFacing.DOWN;
    }

    @Override
    public BlockFaceShape getBlockFaceShape(IBlockAccess world, IBlockState state, BlockPos pos, EnumFacing face) {
        return face == EnumFacing.DOWN ? BlockFaceShape.SOLID : BlockFaceShape.UNDEFINED;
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
    public boolean removedByPlayer(IBlockState state, World world, BlockPos pos, EntityPlayer player,
        boolean willHarvest
    ) {
        if (!world.isRemote && world.getTileEntity(pos) instanceof TileTaskSubmitter tile && tile.hasPendingReturns()) {
            player.sendStatusMessage(new TextComponentTranslation("gui.ae2s_task_submitter.status.refund"), true);
            return false;
        }
        return super.removedByPlayer(state, world, pos, player, willHarvest);
    }

    @Override
    public void breakBlock(World world, BlockPos pos, IBlockState state) {
        try {
            AstralAssembly.collapse(world, pos);
        } finally {
            super.breakBlock(world, pos, state);
        }
    }

    @Override
    public boolean rotateBlock(World world, BlockPos pos, EnumFacing axis) {
        // Keep the facing fixed for the lifetime of the assembled machine.
        return false;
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
    public IBlockState getActualState(IBlockState state, IBlockAccess world, BlockPos pos) {
        // A chunk rebuild may run on a worker. Never instantiate a missing tile there.
        TileEntity tile = world instanceof ChunkCache cache
            ? cache.getTileEntity(pos, Chunk.EnumCreateEntityType.CHECK)
            : world.getTileEntity(pos);
        return tile instanceof TileTaskSubmitter submitter
            ? state.withProperty(THEME, submitter.getDisplayedOrbitTheme().id())
            : state;
    }

    @Override
    protected BlockStateContainer createBlockState() {
        return new BlockStateContainer(this, FACING, THEME);
    }

}
