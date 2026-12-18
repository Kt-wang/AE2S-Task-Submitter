/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.block;

import com.kleinblue.ae2stasksubmitter.Tags;

import net.minecraft.block.Block;
import net.minecraft.block.material.EnumPushReaction;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.PropertyInteger;
import net.minecraft.block.state.BlockFaceShape;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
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
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

import java.util.Random;

/** Physical projector wings and clickable hologram cells for the central submitter. */
public final class BlockAstralFrame extends Block {

    public static final PropertyInteger PART = PropertyInteger.create("part", 0, 8);
    private static final AxisAlignedBB[] BASE = boxes(2.25, 7, 0, 3.2);
    private static final AxisAlignedBB[] LOWER_ORBIT = boxes(1, 7, 13.1, 16);
    private static final AxisAlignedBB[] MIDDLE = boxes(1, 7, 0, 16);
    private static final AxisAlignedBB[] TOP = boxes(1, 7, 0, 7);

    private final int layer;

    public BlockAstralFrame(String name, int layer) {
        super(Material.IRON);
        this.layer = layer;
        this.setRegistryName(new ResourceLocation(Tags.MOD_ID, name));
        this.setTranslationKey(Tags.MOD_ID + "." + name);
        this.setBlockUnbreakable();
        this.setResistance(6000000.0F);
        this.setDefaultState(this.blockState.getBaseState().withProperty(PART, 0));
    }

    // Clip the outer corners of the circular platform. The orbit's swept volume is independent of animation time.
    private static AxisAlignedBB[] boxes(double edge, double corner, double minY, double maxY) {
        AxisAlignedBB[] boxes = new AxisAlignedBB[AstralAssembly.LAYER_SIZE];
        for (int i = 0; i < boxes.length; i++) {
            int x = i % 3 - 1;
            int z = i / 3 - 1;
            double inset = (x != 0 && z != 0 ? corner : edge) / 16;
            boxes[i] = new AxisAlignedBB(x < 0 ? inset : 0, minY / 16, z < 0 ? inset : 0, x > 0 ? 1 - inset : 1,
                maxY / 16, z > 0 ? 1 - inset : 1
            );
        }
        return boxes;
    }

    int cell(IBlockState state) {
        return this.layer * AstralAssembly.LAYER_SIZE + state.getValue(PART);
    }

    private boolean orphaned(IBlockState state, World world, BlockPos pos) {
        BlockPos origin = AstralAssembly.origin(pos, this.cell(state));
        return world.isBlockLoaded(origin, false) && !AstralAssembly.isController(world.getBlockState(origin));
    }

    private boolean clearOrphan(IBlockState state, World world, BlockPos pos) {
        if (world.restoringBlockSnapshots || !world.isBlockLoaded(pos, false) || world.getBlockState(pos) != state) {
            return false;
        }
        // Notify clients without propagating neighbor updates into an adjacent unloaded chunk.
        return this.orphaned(state, world, pos) &&
            world.setBlockState(pos, Blocks.AIR.getDefaultState(), AstralAssembly.FRAME_FLAGS);
    }

    @Override
    public AxisAlignedBB getBoundingBox(IBlockState state, IBlockAccess world, BlockPos pos) {
        int part = state.getValue(PART);
        return switch (this.layer) {
            case 0 -> BASE[part];
            case 1 -> MIDDLE[part];
            default -> TOP[part];
        };
    }

    @Override
    public AxisAlignedBB getCollisionBoundingBox(IBlockState state, IBlockAccess world, BlockPos pos) {
        return this.layer == 0 ? BASE[state.getValue(PART)] : NULL_AABB;
    }

    @Override
    public boolean isPassable(IBlockAccess world, BlockPos pos) {
        return this.layer != 0;
    }

    @Override
    public RayTraceResult collisionRayTrace(IBlockState state, World world, BlockPos pos, Vec3d start, Vec3d end) {
        RayTraceResult hit = super.collisionRayTrace(state, world, pos, start, end);
        if (this.layer != 0) {
            return hit;
        }
        RayTraceResult orbit = this.rayTrace(pos, start, end, LOWER_ORBIT[state.getValue(PART)]);
        return BlockTaskSubmitter.nearestHit(start, hit, orbit);
    }

    @Override
    public boolean isOpaqueCube(IBlockState state) {
        return false;
    }

    @Override
    public boolean isFullCube(IBlockState state) {
        return false;
    }

    @Override
    public BlockFaceShape getBlockFaceShape(IBlockAccess world, IBlockState state, BlockPos pos, EnumFacing face) {
        return BlockFaceShape.UNDEFINED;
    }

    @Override
    public EnumBlockRenderType getRenderType(IBlockState state) {
        return EnumBlockRenderType.INVISIBLE;
    }

    @Override
    public EnumPushReaction getPushReaction(IBlockState state) {
        return EnumPushReaction.BLOCK;
    }

    @Override
    public boolean canEntityDestroy(IBlockState state, IBlockAccess world, BlockPos pos, Entity entity) {
        return false;
    }

    @Override
    public int quantityDropped(Random random) {
        return 0;
    }

    @Override
    public boolean onBlockActivated(World world, BlockPos pos, IBlockState state, EntityPlayer player, EnumHand hand,
        EnumFacing side, float hitX, float hitY, float hitZ
    ) {
        if (world.isRemote || !player.canPlayerEdit(pos, side, player.getHeldItem(hand))) {
            return true;
        }
        BlockPos origin = AstralAssembly.origin(pos, this.cell(state));
        if (!world.isBlockLoaded(origin) || !world.isBlockModifiable(player, origin)) {
            return true;
        }
        IBlockState controller = world.getBlockState(origin);
        if (!AstralAssembly.isController(controller)) {
            return true;
        }
        // Keep owner, team, and edit checks at the actual controller position.
        return controller.getBlock().onBlockActivated(world, origin, controller, player, hand, side, hitX, hitY, hitZ);
    }

    @Override
    public float getBlockHardness(IBlockState state, World world, BlockPos pos) {
        return this.orphaned(state, world, pos) ? 1.0F : -1.0F;
    }

    @Override
    public void onBlockClicked(World world, BlockPos pos, EntityPlayer player) {
        if (!world.isRemote && world.isBlockLoaded(pos)) {
            IBlockState state = world.getBlockState(pos);
            if (state.getBlock() == this && !this.orphaned(state, world, pos)) {
                player.sendStatusMessage(new TextComponentTranslation("gui.ae2s_task_submitter.break_base"), true);
            }
        }
    }

    @Override
    public boolean removedByPlayer(IBlockState state, World world, BlockPos pos, EntityPlayer player,
        boolean willHarvest
    ) {
        if (!world.isRemote && this.clearOrphan(state, world, pos)) {
            return true;
        }
        // Creative mode skips onBlockClicked and ignores hardness.
        if (!world.isRemote && player.isCreative()) {
            player.sendStatusMessage(new TextComponentTranslation("gui.ae2s_task_submitter.break_base"), true);
        }
        return false;
    }

    @Override
    public void neighborChanged(IBlockState state, World world, BlockPos pos, Block changed, BlockPos fromPos) {
        if (!world.isRemote) {
            this.clearOrphan(state, world, pos);
        }
    }

    @Override
    public void breakBlock(World world, BlockPos pos, IBlockState state) {
        AstralAssembly.frameRemoved(world, pos, this.cell(state));
        super.breakBlock(world, pos, state);
    }

    @Override
    protected BlockStateContainer createBlockState() {
        return new BlockStateContainer(this, PART);
    }

    @Override
    public IBlockState getStateFromMeta(int meta) {
        return this.getDefaultState().withProperty(PART, meta >= 0 && meta < AstralAssembly.LAYER_SIZE ? meta : 0);
    }

    @Override
    public int getMetaFromState(IBlockState state) {
        return state.getValue(PART);
    }

    @Override
    public IBlockState withRotation(IBlockState state, Rotation rotation) {
        int part = state.getValue(PART);
        int x = part % 3;
        int z = part / 3;
        return this.getStateFromMeta(switch (rotation) {
            case CLOCKWISE_90 -> 2 - z + 3 * x;
            case CLOCKWISE_180 -> 8 - part;
            case COUNTERCLOCKWISE_90 -> z + 3 * (2 - x);
            default -> part;
        });
    }

    @Override
    public IBlockState withMirror(IBlockState state, Mirror mirror) {
        int part = state.getValue(PART);
        int x = part % 3;
        int z = part / 3;
        return this.getStateFromMeta(switch (mirror) {
            case FRONT_BACK -> 2 - x + 3 * z;
            case LEFT_RIGHT -> x + 3 * (2 - z);
            default -> part;
        });
    }

}
