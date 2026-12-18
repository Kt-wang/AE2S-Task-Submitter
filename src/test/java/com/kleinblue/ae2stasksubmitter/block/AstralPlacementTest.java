/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.block;

import com.kleinblue.ae2stasksubmitter.ModBlocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.profiler.Profiler;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraftforge.event.world.ChunkEvent;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AstralPlacementTest {

    private static final BlockPos ORIGIN = new BlockPos(15, 64, -16);

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    @Test
    void assemblesAndBreaksAllTwentySevenBlocksInEveryDirection() {
        for (int meta = 0; meta < 4; meta++) {
            AssemblyWorld world = new AssemblyWorld();
            IBlockState controller = ModBlocks.TASK_SUBMITTER.getStateFromMeta(meta);
            assertThat(AstralAssembly.assemble(world, ORIGIN, controller, world::initialize)).isTrue();
            assertThat(world.initializations).isOne();
            assertThat(world.blocks).hasSize(27).containsEntry(ORIGIN, controller);
            for (int cell = 0; cell < 27; cell++) {
                if (cell != AstralAssembly.CONTROLLER) {
                    BlockPos pos = ORIGIN.add(cell % 3 - 1, cell / 9, cell / 3 % 3 - 1);
                    IBlockState frame = world.getBlockState(pos);
                    assertThat(frame.getBlock()).isInstanceOf(BlockAstralFrame.class);
                    assertThat(((BlockAstralFrame) frame.getBlock()).cell(frame)).isEqualTo(cell);
                    assertThat(AstralAssembly.origin(pos, cell)).isEqualTo(ORIGIN);
                }
            }
            assertThat(world.setBlockToAir(ORIGIN)).isTrue();
            assertThat(world.blocks).isEmpty();
            assertThat(world.tile).isNull();
        }
    }

    @Test
    void unloadedCornerIsCleanedWhenItsChunkReturns() {
        AssemblyWorld world = new AssemblyWorld();
        IBlockState controller = ModBlocks.TASK_SUBMITTER.getDefaultState();
        assertThat(AstralAssembly.assemble(world, ORIGIN, controller, world::initialize)).isTrue();
        world.eastUnloaded = true;
        assertThat(world.setBlockToAir(ORIGIN)).isTrue();
        // Two columns of the eastern edge are in chunk (1, -1). The third belongs to (1, -2).
        assertThat(world.blocks).hasSize(6);
        assertThat(world.tile).isNull();
        world.eastUnloaded = false;
        AstralAssembly.onChunkLoad(new ChunkEvent.Load(new Chunk(world, 1, -1)));
        assertThat(world.blocks).isEmpty();
    }

    @Test
    void aRejectedWriteAtAnyPositionRollsBackOnlyPlacedBlocks() {
        for (int rejected = 1; rejected <= 27; rejected++) {
            AssemblyWorld world = new AssemblyWorld();
            world.rejectWrite = rejected;
            IBlockState controller = ModBlocks.TASK_SUBMITTER.getDefaultState();
            assertThat(AstralAssembly.assemble(world, ORIGIN, controller, world::initialize)).isFalse();
            assertThat(world.blocks).isEmpty();
            assertThat(world.tile).isNull();
            assertThat(world.initializations).isZero();
            assertThat(world.restoringBlockSnapshots).isFalse();
        }
    }

    @Test
    void lastFrameObstructedPreservesTheExistingBlock() {
        AssemblyWorld world = new AssemblyWorld();
        BlockPos obstacle = ORIGIN.add(1, 2, 1);
        world.blocks.put(obstacle, Blocks.STONE.getDefaultState());
        IBlockState controller = ModBlocks.TASK_SUBMITTER.getDefaultState();
        assertThat(AstralAssembly.assemble(world, ORIGIN, controller, world::initialize)).isFalse();
        assertThat(world.blocks).hasSize(1).containsEntry(obstacle, Blocks.STONE.getDefaultState());
        assertThat(world.tile).isNull();
        assertThat(world.initializations).isZero();
    }

    @Test
    void callbackThrowingAfterAWriteRollsBackThatCellToo() {
        AssemblyWorld world = new AssemblyWorld();
        world.throwAfterWrite = 4;
        IBlockState controller = ModBlocks.TASK_SUBMITTER.getDefaultState();
        assertThatThrownBy(() -> AstralAssembly.assemble(world, ORIGIN, controller, world::initialize))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("write callback failed");
        assertThat(world.blocks).isEmpty();
        assertThat(world.tile).isNull();
        assertThat(world.initializations).isZero();
        assertThat(world.restoringBlockSnapshots).isFalse();
    }

    @Test
    void failedInitializationRestoresTheWorldAndPropagatesTheError() {
        AssemblyWorld world = new AssemblyWorld();
        IBlockState controller = ModBlocks.TASK_SUBMITTER.getDefaultState();
        assertThatThrownBy(() -> AstralAssembly.assemble(world, ORIGIN, controller, () -> {
            throw new IllegalStateException("initialization failed");
        })).isInstanceOf(IllegalStateException.class).hasMessage("initialization failed");
        assertThat(world.blocks).isEmpty();
        assertThat(world.tile).isNull();
        assertThat(world.restoringBlockSnapshots).isFalse();
    }

    /** Minimal in-memory world. Like Chunk.setBlockState, publish the new state before calling the old block's hook. */
    private static final class AssemblyWorld extends World {

        private final Map<BlockPos, IBlockState> blocks = new HashMap<>();

        private TileEntity tile;
        private int writes;
        private int rejectWrite;
        private int throwAfterWrite;
        private int initializations;
        private boolean eastUnloaded;

        private AssemblyWorld() {
            super(null, null, new WorldProviderSurface(), new Profiler(), false);
        }

        private void initialize() {
            assertThat(this.blocks).hasSize(27);
            assertThat(this.tile).isInstanceOf(TileTaskSubmitter.class);
            this.initializations++;
        }

        @Override
        protected IChunkProvider createChunkProvider() {
            throw new AssertionError("Unexpected chunk load");
        }

        @Override
        protected boolean isChunkLoaded(int x, int z, boolean allowEmpty) {
            return !this.eastUnloaded || x != 1 || z != -1;
        }

        @Override
        public IBlockState getBlockState(BlockPos pos) {
            if (!this.isBlockLoaded(pos, false)) {
                throw new AssertionError("Read from an unloaded chunk at " + pos);
            }
            return this.blocks.getOrDefault(pos, Blocks.AIR.getDefaultState());
        }

        @Override
        public boolean setBlockState(BlockPos pos, IBlockState state, int flags) {
            this.writes++;
            IBlockState previous = this.getBlockState(pos);
            if (this.writes == this.rejectWrite || previous == state) {
                return false;
            }
            if (state.getBlock() == Blocks.AIR) {
                this.blocks.remove(pos);
            } else {
                this.blocks.put(pos, state);
            }
            if (previous.getBlock() != state.getBlock()) {
                previous.getBlock().breakBlock(this, pos, previous);
            }
            if (state.getBlock() == ModBlocks.TASK_SUBMITTER) {
                this.tile = ModBlocks.TASK_SUBMITTER.createNewTileEntity(this, 0);
            }
            if (this.writes == this.throwAfterWrite) {
                throw new IllegalStateException("write callback failed");
            }
            return true;
        }

        @Override
        public TileEntity getTileEntity(BlockPos pos) {
            return ORIGIN.equals(pos) ? this.tile : null;
        }

        @Override
        public void removeTileEntity(BlockPos pos) {
            assertThat(pos).isEqualTo(ORIGIN);
            this.tile = null;
        }

    }

}
