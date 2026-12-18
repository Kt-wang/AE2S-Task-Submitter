/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.block;

import com.kleinblue.ae2stasksubmitter.Tags;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.profiler.Profiler;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.storage.WorldInfo;

import static org.assertj.core.api.Assertions.assertThat;

class OrbitThemeTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
        if (TileEntity.getKey(TileTaskSubmitter.class) == null) {
            TileEntity.register(Tags.MOD_ID + ":task_submitter", TileTaskSubmitter.class);
        }
    }

    @Test
    void stableIdsAndWorldTimeKeepAllSevenPalettesInOrder() {
        OrbitTheme[] fixed = {
            OrbitTheme.GILDED,
            OrbitTheme.NEBULA,
            OrbitTheme.JADE,
            OrbitTheme.CORONA,
            OrbitTheme.FROST,
            OrbitTheme.AMBER,
            OrbitTheme.SAKURA
        };
        for (int i = 0; i < fixed.length; i++) {
            assertThat(OrbitTheme.fromId(i)).isSameAs(fixed[i]);
            assertThat(fixed[i].displayed(Long.MAX_VALUE)).isSameAs(fixed[i]);
            assertThat(OrbitTheme.AUTO.displayed(240L * i)).isSameAs(fixed[i]);
            assertThat(OrbitTheme.AUTO.displayed(240L * i + 239L)).isSameAs(fixed[i]);
        }
        assertThat(OrbitTheme.fromId(7)).isSameAs(OrbitTheme.AUTO);
        assertThat(OrbitTheme.AUTO.displayed(1680L)).isSameAs(OrbitTheme.GILDED);
        assertThat(OrbitTheme.AUTO.displayed(-240L)).isSameAs(OrbitTheme.SAKURA);
        assertThat(OrbitTheme.fromId(-1)).isNull();
        assertThat(OrbitTheme.fromId(8)).isNull();
    }

    @Test
    void olderSavesAndMalformedTagsDefaultToNebulaWithoutTruncatingIds() {
        TileTaskSubmitter tile = new TileTaskSubmitter();
        NBTTagCompound tag = new NBTTagCompound();
        tile.readFromNBT(tag);
        assertThat(tile.getOrbitTheme()).isSameAs(OrbitTheme.NEBULA);
        tag.setByte("OrbitTheme", (byte) 99);
        tile.readFromNBT(tag);
        assertThat(tile.getOrbitTheme()).isSameAs(OrbitTheme.NEBULA);
        tag.setInteger("OrbitTheme", 256);
        tile.handleUpdateTag(tag);
        assertThat(tile.getOrbitTheme()).isSameAs(OrbitTheme.NEBULA);
    }

    @Test
    void savesAndChunkSnapshotsKeepEachMachinesSelectionSeparate() {
        for (OrbitTheme theme : OrbitTheme.values()) {
            TileTaskSubmitter server = new TileTaskSubmitter();
            NBTTagCompound tag = new NBTTagCompound();
            tag.setString("Owner", "01234567-89ab-cdef-0123-456789abcdef");
            tag.setByte("OrbitTheme", (byte) theme.id());
            server.readFromNBT(tag);
            NBTTagCompound saved = server.writeToNBT(new NBTTagCompound());
            assertThat(saved.hasKey("Owner")).isTrue();
            assertThat(saved.getByte("OrbitTheme")).isEqualTo((byte) theme.id());
            TileTaskSubmitter restored = new TileTaskSubmitter();
            restored.readFromNBT(saved);
            assertThat(restored.getOrbitTheme()).isSameAs(theme);

            NBTTagCompound snapshot = restored.getUpdateTag();
            assertThat(snapshot.hasKey("Owner")).isFalse();
            TileTaskSubmitter watcher = new TileTaskSubmitter();
            watcher.handleUpdateTag(snapshot);
            assertThat(watcher.getOrbitTheme()).isSameAs(theme);
            assertThat(watcher.getDisplayedOrbitTheme()).isSameAs(theme.displayed(0L));
        }
    }

    @Test
    void onlyAChangedServerSelectionSavesAndSendsAnUpdate() {
        ThemeWorld world = new ThemeWorld(false);
        TileTaskSubmitter server = new TileTaskSubmitter();
        server.setWorld(world);
        server.setOrbitTheme(null);
        server.setOrbitTheme(OrbitTheme.NEBULA);
        assertThat(world.saves).isZero();
        assertThat(world.updates).isZero();
        server.setOrbitTheme(OrbitTheme.AUTO);
        server.setOrbitTheme(OrbitTheme.AUTO);
        assertThat(world.saves).isOne();
        assertThat(world.updates).isOne();
        assertThat(world.repaints).isZero();
        assertThat(server.getOrbitTheme()).isSameAs(OrbitTheme.AUTO);
        assertThat(new TileTaskSubmitter().getOrbitTheme()).isSameAs(OrbitTheme.NEBULA);
    }

    @Test
    void watchersRefreshOnlyWhenTheDisplayedColorChangesWithoutRestartingAnimation() {
        ThemeWorld world = new ThemeWorld(true);
        world.setTotalWorldTime(239L);
        TileTaskSubmitter client = new TileTaskSubmitter();
        client.setWorld(world);
        client.setOrbitTheme(OrbitTheme.AUTO);
        assertThat(client.getOrbitTheme()).isSameAs(OrbitTheme.NEBULA);

        TileTaskSubmitter server = new TileTaskSubmitter();
        server.setWorld(new ThemeWorld(false));
        server.setOrbitTheme(OrbitTheme.AUTO);
        client.handleUpdateTag(server.getUpdateTag());
        assertThat(client.getDisplayedOrbitTheme()).isSameAs(OrbitTheme.GILDED);
        assertThat(world.repaints).isOne();
        client.update();
        assertThat(world.repaints).isOne();
        world.setTotalWorldTime(240L);
        client.update();
        assertThat(client.getDisplayedOrbitTheme()).isSameAs(OrbitTheme.NEBULA);
        assertThat(world.repaints).isEqualTo(2);

        server.setOrbitTheme(OrbitTheme.JADE);
        client.onDataPacket(null, server.getUpdatePacket());
        client.onDataPacket(null, server.getUpdatePacket());
        assertThat(client.getEffectTime(0)).isEqualTo(2.0);
        assertThat(client.getWorkIntensity(0)).isZero();
        world.setTotalWorldTime(1000L);
        client.update();
        assertThat(client.getDisplayedOrbitTheme()).isSameAs(OrbitTheme.JADE);
        assertThat(world.repaints).isEqualTo(3);
        assertThat(world.saves).isZero();
        assertThat(world.updates).isZero();
    }

    private static final class ThemeWorld extends World {

        private int saves;
        private int updates;
        private int repaints;

        private ThemeWorld(boolean remote) {
            super(null, new WorldInfo(new NBTTagCompound()), new WorldProviderSurface(), new Profiler(), remote);
        }

        @Override
        protected IChunkProvider createChunkProvider() {
            throw new AssertionError("Changing a palette must not load chunks");
        }

        @Override
        protected boolean isChunkLoaded(int x, int z, boolean allowEmpty) {
            return true;
        }

        @Override
        public IBlockState getBlockState(BlockPos pos) {
            return Blocks.AIR.getDefaultState();
        }

        @Override
        public void markChunkDirty(BlockPos pos, TileEntity tile) {
            this.saves++;
        }

        @Override
        public void notifyBlockUpdate(BlockPos pos, IBlockState oldState, IBlockState newState, int flags) {
            this.updates++;
        }

        @Override
        public void markBlockRangeForRenderUpdate(BlockPos first, BlockPos last) {
            assertThat(first).isEqualTo(last);
            this.repaints++;
        }

    }

}
