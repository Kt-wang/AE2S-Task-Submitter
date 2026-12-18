/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.block;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.init.Bootstrap;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;

import static org.assertj.core.api.Assertions.assertThat;

class TileOrbitStateTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    @Test
    void powerAndRepeatedSuccessAreIndependentOfGuiStatusAndCount() {
        TileTaskSubmitter tile = new TileTaskSubmitter();
        NBTTagCompound tag = new NBTTagCompound();
        tag.setBoolean("Powered", true);
        tag.setByte("Status", TileTaskSubmitter.STATUS_NO_CHANNEL);
        tag.setInteger("WorkSequence", 20);
        tile.handleUpdateTag(tag);
        assertThat(tile.isOrbitPowered()).isTrue();
        assertThat(tile.getOrbitStatus()).isEqualTo(TileTaskSubmitter.STATUS_NO_CHANNEL);
        assertThat(tile.getProjectionLevel(0)).isOne();
        assertThat(tile.getWorkIntensity(0)).isZero();
        assertThat(tile.getOrbitTime(0.25F)).isEqualTo(0.25);

        tag.setByte("Status", TileTaskSubmitter.STATUS_ACTIVE);
        tag.setInteger("Completed", 1);
        tag.setInteger("WorkSequence", 21);
        tile.onDataPacket(null, new SPacketUpdateTileEntity(BlockPos.ORIGIN, 3, tag));
        assertThat(tile.getWorkIntensity(0.25F)).isOne();
        float fading = tile.getWorkIntensity(0.75F);
        assertThat(fading).isLessThan(1.0F);
        tile.onDataPacket(null, new SPacketUpdateTileEntity(BlockPos.ORIGIN, 3, tag));
        assertThat(tile.getWorkIntensity(0.75F)).isEqualTo(fading);
        tag.setInteger("WorkSequence", 22);
        tile.onDataPacket(null, new SPacketUpdateTileEntity(BlockPos.ORIGIN, 3, tag));
        assertThat(tile.getCompletedLastScan()).isOne();
        assertThat(tile.getWorkIntensity(0.75F)).isOne();

        double angle = tile.getOrbitTime(0.75F);
        tag.setBoolean("Powered", false);
        tile.onDataPacket(null, new SPacketUpdateTileEntity(BlockPos.ORIGIN, 3, tag));
        assertThat(tile.isOrbitPowered()).isFalse();
        assertThat(tile.getOrbitTime(1.0F)).isEqualTo(angle);
    }

    @Test
    void firstPowerPacketStartsProjectionWhileChunkSnapshotsSkipHistoricalEffects() {
        TileTaskSubmitter tile = new TileTaskSubmitter();
        NBTTagCompound tag = new NBTTagCompound();
        tag.setBoolean("Powered", true);
        tag.setByte("OrbitStatus", TileTaskSubmitter.STATUS_ACTIVE);
        tile.onDataPacket(null, new SPacketUpdateTileEntity(BlockPos.ORIGIN, 3, tag));
        assertThat(tile.getProjectionLevel(0)).isZero();
        assertThat(tile.getProjectionLevel(0.75F)).isEqualTo(0.025F);
        assertThat(tile.getEffectTime(0.75F)).isEqualTo(0.75);
        tag.setInteger("WorkSequence", 17);
        tile.handleUpdateTag(tag);
        assertThat(tile.getProjectionLevel(0)).isOne();
        assertThat(tile.getWorkIntensity(0)).isZero();
    }

    @Test
    void liveChannelRefundAndCableChangesDoNotReplaceTheScanResult() {
        TileTaskSubmitter tile = new TileTaskSubmitter();
        NBTTagCompound tag = new NBTTagCompound();
        tag.setBoolean("Powered", true);
        tag.setByte("Status", TileTaskSubmitter.STATUS_DUPLICATE);
        tag.setByte("OrbitStatus", TileTaskSubmitter.STATUS_ACTIVE);
        tile.handleUpdateTag(tag);
        assertThat(tile.getOrbitStatus()).isEqualTo(TileTaskSubmitter.STATUS_ACTIVE);
        tag.setByte("OrbitStatus", TileTaskSubmitter.STATUS_NO_CHANNEL);
        tile.onDataPacket(null, new SPacketUpdateTileEntity(BlockPos.ORIGIN, 3, tag));
        assertThat(tile.getOrbitStatus()).isEqualTo(TileTaskSubmitter.STATUS_NO_CHANNEL);
        assertThat(tile.getOrbitTime(0.5F)).isEqualTo(0.5);
        tag.setByte("OrbitStatus", TileTaskSubmitter.STATUS_REFUND);
        tile.onDataPacket(null, new SPacketUpdateTileEntity(BlockPos.ORIGIN, 3, tag));
        assertThat(tile.getOrbitStatus()).isEqualTo(TileTaskSubmitter.STATUS_REFUND);
        assertThat(tile.getProjectionLevel(0.5F)).isOne();
        tag.setBoolean("Powered", false);
        tag.setByte("OrbitStatus", TileTaskSubmitter.STATUS_NO_GRID);
        tile.onDataPacket(null, new SPacketUpdateTileEntity(BlockPos.ORIGIN, 3, tag));
        assertThat(tile.getOrbitStatus()).isEqualTo(TileTaskSubmitter.STATUS_NO_GRID);
        assertThat(tile.getStatus()).isEqualTo(TileTaskSubmitter.STATUS_DUPLICATE);
        assertThat(tile.getOrbitTime(1)).isEqualTo(0.5);
        assertThat(tile.getEffectTime(1)).isEqualTo(1);
        assertThat(tile.getProjectionLevel(1)).isBetween(0.97F, 0.98F);
    }

    @Test
    void renderBoundsCoverTheWholeThreeBlockCubeAndFollowTheBase() {
        TileTaskSubmitter tile = new TileTaskSubmitter();
        tile.setPos(new BlockPos(-16, 40, 15));
        AxisAlignedBB bounds = tile.getRenderBoundingBox();
        assertThat(bounds).isEqualTo(new AxisAlignedBB(-17, 40, 14, -14, 43, 17));
        assertThat(tile.getRenderBoundingBox()).isSameAs(bounds);
        tile.setPos(BlockPos.ORIGIN);
        assertThat(tile.getRenderBoundingBox()).isEqualTo(new AxisAlignedBB(-1, 0, -1, 2, 3, 2));
        assertThat(tile.getMaxRenderDistanceSquared()).isEqualTo(4096.0);
    }

}
