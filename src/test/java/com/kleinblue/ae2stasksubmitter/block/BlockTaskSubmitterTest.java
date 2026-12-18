/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.block;

import ae2.client.render.cablebus.FacadeBlockAccess;
import com.kleinblue.ae2stasksubmitter.ModBlocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.block.state.BlockFaceShape;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Bootstrap;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.IBlockAccess;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class BlockTaskSubmitterTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    @Test
    void allFacingsUseTheSameThreeByThreeByThreeFootprint() {
        BlockTaskSubmitter block = ModBlocks.TASK_SUBMITTER;
        BlockPos pos = new BlockPos(-16, 253, 15);
        for (int meta = 0; meta < 4; meta++) {
            IBlockState saved = block.getStateFromMeta(meta);
            EnumFacing facing = EnumFacing.byHorizontalIndex(meta);
            assertThat(saved.getValue(BlockTaskSubmitter.FACING)).isEqualTo(facing);
            assertThat(block.getMetaFromState(saved)).isEqualTo(meta);
            IBlockState rotated = saved.withRotation(Rotation.CLOCKWISE_90);
            assertThat(rotated.getValue(BlockTaskSubmitter.FACING)).isEqualTo(facing.rotateY());
            Set<BlockPos> cells = new HashSet<>();
            cells.add(pos);
            for (int cell = 0; cell < 27; cell++) {
                if (cell == AstralAssembly.CONTROLLER) {
                    continue;
                }
                BlockPos frame = AstralAssembly.framePos(pos, cell);
                assertThat(frame).isEqualTo(pos.add(cell % 3 - 1, cell / 9, cell / 3 % 3 - 1));
                assertThat(AstralAssembly.origin(frame, cell)).isEqualTo(pos);
                cells.add(frame);
            }
            assertThat(AstralAssembly.isController(saved)).isTrue();
            assertThat(AstralAssembly.isController(rotated)).isTrue();
            assertThat(cells).hasSize(27);
        }
    }

    @Test
    void onlyTheLowProjectorBaseIsSolid() {
        BlockPos pos = BlockPos.ORIGIN;
        IBlockState state = ModBlocks.TASK_SUBMITTER.getDefaultState();
        IBlockAccess world = new FacadeBlockAccess(null, pos, state);
        AxisAlignedBB base = new AxisAlignedBB(0, 0, 0, 1, 4 / 16D, 1);
        assertThat(state.getBoundingBox(world, pos)).isEqualTo(base);
        assertThat(state.getCollisionBoundingBox(world, pos)).isEqualTo(base);
        assertThat(state.isNormalCube()).isFalse();
        assertThat(state.isFullCube()).isFalse();
        assertThat(state.isFullBlock()).isFalse();
        assertThat(state.isOpaqueCube()).isFalse();
        assertThat(state.getLightOpacity(world, pos)).isZero();
        for (EnumFacing side : EnumFacing.values()) {
            assertThat(state.doesSideBlockRendering(world, pos, side)).isFalse();
            assertThat(state.isSideSolid(world, pos, side)).isEqualTo(side == EnumFacing.DOWN);
            BlockFaceShape shape = side == EnumFacing.DOWN ? BlockFaceShape.SOLID : BlockFaceShape.UNDEFINED;
            assertThat(state.getBlockFaceShape(world, pos, side)).isEqualTo(shape);
        }
    }

    @Test
    void planetAndBaseCanBePickedWhileTheGapRemainsOpen() {
        IBlockState state = ModBlocks.TASK_SUBMITTER.getDefaultState();
        BlockPos pos = new BlockPos(3, 50, 7);
        Vec3d below = new Vec3d(3.5, 49, 7.5);
        Vec3d above = new Vec3d(3.5, 52, 7.5);
        assertThat(state.collisionRayTrace(null, pos, below, above).hitVec.y).isEqualTo(50D);
        assertThat(state.collisionRayTrace(null, pos, above, below).hitVec.y).isEqualTo(51D);
        for (double y : new double[] { 50.2, 50.9 }) {
            Vec3d start = new Vec3d(3.5, y, 6);
            assertThat(state.collisionRayTrace(null, pos, start, start.add(0, 0, 3))).isNotNull();
        }
        Vec3d gap = new Vec3d(3.5, 50.5, 6);
        assertThat(state.collisionRayTrace(null, pos, gap, gap.add(0, 0, 3))).isNull();
    }

    @Test
    void deferredCleanupSurvivesSavingAndDeduplicatesRepeatedEntries() {
        BlockPos frame = new BlockPos(-17, 255, 15);
        NBTTagCompound entry = new NBTTagCompound();
        entry.setLong("Pos", frame.toLong());
        entry.setByte("Code", (byte) 2);
        NBTTagList list = new NBTTagList();
        list.appendTag(entry);
        list.appendTag(entry.copy());
        NBTTagCompound tag = new NBTTagCompound();
        tag.setTag("Removals", list);
        AstralAssembly.Pending pending = new AstralAssembly.Pending("test");
        pending.readFromNBT(tag);
        NBTTagList saved = pending.writeToNBT(new NBTTagCompound()).getTagList("Removals", 10);
        assertThat(saved.tagCount()).isEqualTo(1);
        assertThat(saved.getCompoundTagAt(0)).isEqualTo(entry);
    }

}
