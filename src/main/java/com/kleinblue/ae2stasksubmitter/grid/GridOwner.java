/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.grid;

import ae2.api.networking.IGrid;
import com.kleinblue.ae2stasksubmitter.block.TileTaskSubmitter;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Keeps at most one active task submitter per ME network.
 *
 * <p>
 * Several submitters can hang off the same grid, but only one of them may scan and submit; the rest stay idle so two
 * machines never race for the same task. Which one wins is decided by its block position, not by who scanned first, so
 * every submitter reaches the same answer on its own and the choice does not flicker from one scan to the next.
 *
 * <p>
 * The slot has to be refreshed by its holder. A submitter that cannot work any more, because its owner left the team
 * or its storage vanished, stops refreshing and loses the slot after {@code holdTicks}, so it can never block a
 * working machine forever.
 *
 * <p>
 * Both the grid and the submitter are held weakly, so a network that is torn down or a tile entity that is discarded
 * leaves nothing behind. The registry is only ever touched from the server thread.
 */
public final class GridOwner {

    private static final Map<IGrid, Claim> OWNERS = new WeakHashMap<>();

    private GridOwner() { }

    /**
     * Asks to become the active submitter of a grid.
     *
     * @param grid      the network the submitter is attached to
     * @param candidate the submitter asking for the slot
     * @param holdTicks how long one successful claim keeps the slot alive
     * @return {@code true} when the candidate is the active submitter and may work
     */
    public static synchronized boolean claim(IGrid grid, TileTaskSubmitter candidate, long holdTicks) {
        World world = candidate.getWorld();
        if (world == null) {
            return false;
        }
        long now = world.getTotalWorldTime();
        Claim current = OWNERS.get(grid);
        if (current != null) {
            TileTaskSubmitter holder = current.get();
            if (holder != null &&
                holder != candidate &&
                current.isFresh(grid, now, holdTicks) &&
                !comesFirst(candidate, holder)) {
                return false;
            }
        }
        OWNERS.put(grid, new Claim(candidate, now));
        return true;
    }

    /**
     * Gives the slot back when the submitter leaves the world, so another one can take over right away.
     *
     * @param grid      the network the submitter was attached to, may be {@code null}
     * @param submitter the submitter giving up its slot
     */
    public static synchronized void release(IGrid grid, TileTaskSubmitter submitter) {
        if (grid == null) {
            return;
        }
        Claim claim = OWNERS.get(grid);
        if (claim != null && claim.get() == submitter) {
            OWNERS.remove(grid);
        }
    }

    private static boolean comesFirst(TileTaskSubmitter candidate, TileTaskSubmitter current) {
        BlockPos mine = candidate.getPos();
        BlockPos theirs = current.getPos();
        int order = Integer.compare(mine.getX(), theirs.getX());
        if (order == 0) {
            order = Integer.compare(mine.getY(), theirs.getY());
        }
        if (order == 0) {
            order = Integer.compare(mine.getZ(), theirs.getZ());
        }
        return order < 0;
    }

    private static final class Claim {

        private final WeakReference<TileTaskSubmitter> owner;
        private final long claimedAt;

        private Claim(TileTaskSubmitter owner, long claimedAt) {
            this.owner = new WeakReference<>(owner);
            this.claimedAt = claimedAt;
        }

        private TileTaskSubmitter get() {
            return this.owner.get();
        }

        private boolean isFresh(IGrid grid, long now, long holdTicks) {
            TileTaskSubmitter submitter = this.owner.get();
            if (submitter == null || submitter.isInvalid() || submitter.getWorld() == null) {
                return false;
            }
            if (submitter.getMainNode().getGrid() != grid) {
                return false;
            }
            long age = now - this.claimedAt;
            return age < 0 || age <= holdTicks;
        }

    }

}
