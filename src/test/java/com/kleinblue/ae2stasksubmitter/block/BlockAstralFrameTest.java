/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.block;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.block.material.EnumPushReaction;
import net.minecraft.block.state.BlockFaceShape;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Bootstrap;
import net.minecraft.util.EnumBlockRenderType;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.Mirror;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

class BlockAstralFrameTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    private static boolean hits(IBlockState state, double height) {
        Vec3d start = new Vec3d(0.5, height, -1);
        return state.collisionRayTrace(null, BlockPos.ORIGIN, start, start.add(0, 0, 3)) != null;
    }

    @Test
    void allPartsArePassiveAndDropNothing() {
        Random random = new Random(1);
        for (int cell = 0; cell < 27; cell++) {
            if (cell == AstralAssembly.CONTROLLER) {
                continue;
            }
            IBlockState state = AstralAssembly.frameState(cell);
            BlockAstralFrame frame = (BlockAstralFrame) state.getBlock();
            assertThat(frame.getMetaFromState(state)).isEqualTo(cell % 9);
            assertThat(frame.cell(state)).isEqualTo(cell);
            assertThat(frame.hasTileEntity(state)).isFalse();
            assertThat(frame.getTickRandomly()).isFalse();
            assertThat(frame.quantityDropped(state, 10, random)).isZero();
            assertThat(frame.getPushReaction(state)).isEqualTo(EnumPushReaction.BLOCK);
            assertThat(state.getRenderType()).isEqualTo(EnumBlockRenderType.INVISIBLE);
            assertThat(state.isFullCube()).isFalse();
            assertThat(state.isOpaqueCube()).isFalse();
            assertThat(state.getLightOpacity()).isZero();
            assertThat(frame.isPassable(null, BlockPos.ORIGIN)).isEqualTo(cell >= 9);
            for (EnumFacing face : EnumFacing.values()) {
                assertThat(state.getBlockFaceShape(null, BlockPos.ORIGIN, face)).isEqualTo(BlockFaceShape.UNDEFINED);
            }
        }
    }

    @Test
    void platformHasRoundedCornersAndOnlyTheBottomRowBlocksMovement() {
        BlockPos pos = BlockPos.ORIGIN;
        for (int cell = 0; cell < 27; cell++) {
            if (cell == AstralAssembly.CONTROLLER) {
                continue;
            }
            IBlockState state = AstralAssembly.frameState(cell);
            AxisAlignedBB box = state.getBoundingBox(null, pos);
            if (cell < 9) {
                assertThat(box.maxY).isEqualTo(3.2 / 16D);
                assertThat(state.getCollisionBoundingBox(null, pos)).isEqualTo(box);
                assertThat(hits(state, 3 / 16D)).isTrue();
                assertThat(hits(state, 9 / 16D)).isFalse();
                assertThat(hits(state, 14 / 16D)).isTrue();
            } else {
                assertThat(state.getCollisionBoundingBox(null, pos)).isNull();
                assertThat(hits(state, 4 / 16D)).isTrue();
                assertThat(hits(state, 12 / 16D)).isEqualTo(cell < 18);
            }
        }
        AxisAlignedBB corner = AstralAssembly.frameState(0).getBoundingBox(null, pos);
        AxisAlignedBB edge = AstralAssembly.frameState(1).getBoundingBox(null, pos);
        assertThat(corner.minX).isGreaterThan(edge.minX);
        assertThat(corner.minZ).isGreaterThan(edge.minZ);
    }

    @Test
    void mirroredAndRotatedPartsStillPointToTheController() {
        BlockPos origin = new BlockPos(15, 62, -16);
        for (int cell = 0; cell < 27; cell++) {
            if (cell == AstralAssembly.CONTROLLER) {
                continue;
            }
            IBlockState state = AstralAssembly.frameState(cell);
            BlockAstralFrame frame = (BlockAstralFrame) state.getBlock();
            BlockPos pos = AstralAssembly.framePos(origin, cell);
            for (Rotation rotation : Rotation.values()) {
                int rotated = frame.cell(state.withRotation(rotation));
                assertThat(AstralAssembly.origin(pos.rotate(rotation), rotated)).isEqualTo(origin.rotate(rotation));
            }
            for (Mirror mirror : Mirror.values()) {
                int mirrored = frame.cell(state.withMirror(mirror));
                int x = mirror == Mirror.FRONT_BACK ? 2 * origin.getX() - pos.getX() : pos.getX();
                int z = mirror == Mirror.LEFT_RIGHT ? 2 * origin.getZ() - pos.getZ() : pos.getZ();
                BlockPos reflected = new BlockPos(x, pos.getY(), z);
                assertThat(AstralAssembly.origin(reflected, mirrored)).isEqualTo(origin);
            }
        }
    }

}
