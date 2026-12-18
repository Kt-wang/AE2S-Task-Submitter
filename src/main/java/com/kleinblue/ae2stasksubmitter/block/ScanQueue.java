/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.block;

import com.kleinblue.ae2stasksubmitter.Config;
import com.kleinblue.ae2stasksubmitter.Tags;

import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.LinkedHashSet;

/** One FIFO shared by all dimensions. A tile can be queued only once and gets at most one slice per tick. */
@Mod.EventBusSubscriber(modid = Tags.MOD_ID)
public final class ScanQueue {

    private static final LinkedHashSet<TileTaskSubmitter> WAITING = new LinkedHashSet<>();

    private static long peakTickNanos;
    private static long overBudgetTicks;
    private static int peakBacklog;

    private ScanQueue() { }

    static void schedule(TileTaskSubmitter tile) {
        WAITING.add(tile);
    }

    static void cancel(TileTaskSubmitter tile) {
        WAITING.remove(tile);
    }

    public static void clear() {
        WAITING.clear();
        resetStats();
    }

    public static void resetStats() {
        peakTickNanos = 0;
        overBudgetTicks = 0;
        peakBacklog = 0;
    }

    public static long peakTickNanos() {
        return peakTickNanos;
    }

    public static long overBudgetTicks() {
        return overBudgetTicks;
    }

    public static int peakBacklog() {
        return peakBacklog;
    }

    public static int waiting() {
        return WAITING.size();
    }

    @SubscribeEvent
    public static void endTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || WAITING.isEmpty()) {
            return;
        }
        long start = System.nanoTime();
        long deadline = start + Config.serverBudgetMicros * 1000L;
        do {
            TileTaskSubmitter tile = WAITING.removeFirst();
            if (!tile.isInvalid() && tile.getWorld() != null && tile.getWorld().isBlockLoaded(tile.getPos())) {
                tile.runScan(deadline);
            }
        } while (!WAITING.isEmpty() && System.nanoTime() - deadline < 0);
        long end = System.nanoTime();
        peakTickNanos = Math.max(peakTickNanos, end - start);
        peakBacklog = Math.max(peakBacklog, WAITING.size());
        if (end - deadline > 0) {
            overBudgetTicks++;
        }
    }

}
