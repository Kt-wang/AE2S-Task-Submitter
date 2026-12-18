/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.block;

import com.kleinblue.ae2stasksubmitter.ModBlocks;
import com.kleinblue.ae2stasksubmitter.Tags;

import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.WorldSavedData;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** One controller at the bottom center. Each layer uses nine local metadata values for the X/Z offsets. */
@Mod.EventBusSubscriber(modid = Tags.MOD_ID)
public final class AstralAssembly {

    static final int CONTROLLER = 4;
    static final int LAYER_SIZE = 9;
    static final int CELL_COUNT = LAYER_SIZE * 3;
    // Send block updates without notifying neighbors or observers across unloaded chunk boundaries.
    static final int FRAME_FLAGS = 2 | 16;

    private AstralAssembly() { }

    static IBlockState frameState(int cell) {
        BlockAstralFrame frame = switch (cell / LAYER_SIZE) {
            case 0 -> ModBlocks.ASTRAL_FRAME;
            case 1 -> ModBlocks.ASTRAL_FRAME_MIDDLE;
            case 2 -> ModBlocks.ASTRAL_FRAME_TOP;
            default -> throw new IllegalArgumentException("Invalid assembly cell");
        };
        return frame.getStateFromMeta(cell % LAYER_SIZE);
    }

    static BlockPos framePos(BlockPos origin, int cell) {
        return origin.add(cell % 3 - 1, cell / LAYER_SIZE, cell / 3 % 3 - 1);
    }

    static BlockPos origin(BlockPos framePos, int cell) {
        return framePos.add(1 - cell % 3, -(cell / LAYER_SIZE), 1 - cell / 3 % 3);
    }

    static boolean isController(IBlockState state) {
        return state.getBlock() == ModBlocks.TASK_SUBMITTER;
    }

    static boolean canPlace(World world, BlockPos origin, IBlockState controller, EntityPlayer player, EnumFacing side,
        ItemStack stack
    ) {
        if (!canOccupy(world, origin, controller, player, side, stack)) {
            return false;
        }
        for (int cell = 0; cell < CELL_COUNT; cell++) {
            if (cell == CONTROLLER) {
                continue;
            }
            if (!canOccupy(world, framePos(origin, cell), frameState(cell), player, side, stack)) {
                return false;
            }
        }
        return true;
    }

    private static boolean canOccupy(World world, BlockPos pos, IBlockState state, EntityPlayer player, EnumFacing side,
        ItemStack stack
    ) {
        if (!isVacant(world, pos) ||
            !player.canPlayerEdit(pos, side, stack) ||
            !world.isBlockModifiable(player, pos) ||
            !world.mayPlace(state.getBlock(), pos, true, side, player)) {
            return false;
        }
        // World.mayPlace would otherwise use the default part's shape for every cell.
        AxisAlignedBB box = state.getCollisionBoundingBox(world, pos);
        return box == null || world.checkNoEntityCollision(box.offset(pos));
    }

    private static boolean isVacant(World world, BlockPos pos) {
        return !world.isOutsideBuildHeight(pos) &&
            world.getWorldBorder().contains(pos) &&
            world.isBlockLoaded(pos, false) &&
            world.getBlockState(pos).getBlock() == Blocks.AIR;
    }

    /** Place the controller first so Forge's multi-place event identifies the correct block and owner. */
    static boolean assemble(World world, BlockPos origin, IBlockState controller, Runnable initialize) {
        int lastAttempt = -1;
        if (!isVacant(world, origin)) {
            return false;
        }
        boolean complete = false;
        try {
            int flags = world.isAreaLoaded(origin, 1, false) ? 11 : FRAME_FLAGS;
            if (!world.setBlockState(origin, controller, flags)) {
                return false;
            }
            for (int cell = 0; cell < CELL_COUNT; cell++) {
                if (cell == CONTROLLER) {
                    continue;
                }
                BlockPos pos = framePos(origin, cell);
                if (!isVacant(world, pos)) {
                    return false;
                }
                // A third-party callback may throw after changing the cell but before setBlockState returns.
                lastAttempt = cell;
                if (!world.setBlockState(pos, frameState(cell), FRAME_FLAGS)) {
                    return false;
                }
            }
            if (!world.isBlockLoaded(origin, false) ||
                world.getBlockState(origin) != controller ||
                !(world.getTileEntity(origin) instanceof TileTaskSubmitter)) {
                return false;
            }
            initialize.run();
            complete = true;
            return true;
        } finally {
            if (!complete) {
                rollback(world, origin, controller, lastAttempt);
            }
        }
    }

    private static void rollback(World world, BlockPos origin, IBlockState controller, int lastAttempt) {
        // Forge restores canceled multi-place events itself. An ordinary placement failure needs explicit rollback.
        boolean restoring = world.restoringBlockSnapshots;
        world.restoringBlockSnapshots = true;
        try {
            for (int cell = lastAttempt; cell >= 0; cell--) {
                if (cell != CONTROLLER) {
                    removeFrame(world, framePos(origin, cell), cell);
                }
            }
            if (world.isBlockLoaded(origin) && world.getBlockState(origin) == controller) {
                world.setBlockState(origin, Blocks.AIR.getDefaultState(), FRAME_FLAGS);
            }
        } finally {
            world.restoringBlockSnapshots = restoring;
        }
    }

    static void collapse(World world, BlockPos origin) {
        if (world.isRemote || world.restoringBlockSnapshots) {
            return;
        }
        for (int cell = 0; cell < CELL_COUNT; cell++) {
            if (cell != CONTROLLER) {
                removeFrame(world, framePos(origin, cell), cell);
            }
        }
    }

    private static void removeFrame(World world, BlockPos pos, int cell) {
        if (!world.isBlockLoaded(pos, false)) {
            Pending.get(world).enqueue(pos, cell);
        } else if (world.getBlockState(pos) == frameState(cell)) {
            world.setBlockState(pos, Blocks.AIR.getDefaultState(), FRAME_FLAGS);
        }
    }

    static void frameRemoved(World world, BlockPos framePos, int cell) {
        if (world.isRemote || world.restoringBlockSnapshots || world.captureBlockSnapshots) {
            return;
        }
        // Normal teardown reaches here only after the controller has already been removed.
        BlockPos origin = origin(framePos, cell);
        if (!world.isBlockLoaded(origin, false)) {
            Pending.get(world).enqueue(origin, cell + CELL_COUNT);
            return;
        }
        removeController(world, origin);
    }

    private static void removeController(World world, BlockPos origin) {
        IBlockState state = world.getBlockState(origin);
        if (!isController(state) ||
            !(world.getTileEntity(origin) instanceof TileTaskSubmitter tile) ||
            tile.hasPendingReturns()) {
            return;
        }
        // A command or another mod replaced a frame. Never overwrite its replacement or drop a second controller.
        if (world.setBlockState(origin, Blocks.AIR.getDefaultState(), FRAME_FLAGS)) {
            state.getBlock().dropBlockAsItem(world, origin, state, 0);
        }
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        World world = event.getWorld();
        if (!world.isRemote && world.getPerWorldStorage() != null) {
            Pending pending = Pending.get(world);
            if (!pending.byChunk.isEmpty()) {
                pending.apply(world, event.getChunk().getPos());
            }
        }
    }

    /** Sparse per-dimension cleanup for assemblies split by a chunk boundary. No chunk scans or forced loads. */
    public static final class Pending extends WorldSavedData {

        private static final String NAME = Tags.MOD_ID + "_frames_3x3x3";

        private final Map<Long, Set<Removal>> byChunk = new HashMap<>();

        public Pending(String name) {
            super(name);
        }

        private static Pending get(World world) {
            MapStorage storage = world.getPerWorldStorage();
            Pending pending = (Pending) storage.getOrLoadData(Pending.class, NAME);
            if (pending == null) {
                pending = new Pending(NAME);
                storage.setData(NAME, pending);
            }
            return pending;
        }

        private void enqueue(BlockPos pos, int code) {
            this.enqueue(pos, new Removal(pos, code));
        }

        private void enqueue(BlockPos waitFor, Removal job) {
            long key = ChunkPos.asLong(waitFor.getX() >> 4, waitFor.getZ() >> 4);
            this.byChunk.computeIfAbsent(key, ignored -> new HashSet<>()).add(job);
            this.markDirty();
        }

        private void apply(World world, ChunkPos chunk) {
            Set<Removal> work = this.byChunk.remove(ChunkPos.asLong(chunk.x, chunk.z));
            if (work == null) {
                return;
            }
            this.markDirty();
            for (Removal job : work) {
                // Wait for both positions. A delayed cleanup must never tear down a rebuilt machine.
                boolean controllerLost = job.code < CELL_COUNT;
                int cell = job.code % CELL_COUNT;
                BlockPos base = controllerLost ? origin(job.pos, cell) : job.pos;
                BlockPos frame = controllerLost ? job.pos : framePos(base, cell);
                if (!world.isBlockLoaded(base, false)) {
                    this.enqueue(base, job);
                } else if (!world.isBlockLoaded(frame, false)) {
                    this.enqueue(frame, job);
                } else if (controllerLost) {
                    if (!isController(world.getBlockState(base))) {
                        removeFrame(world, frame, cell);
                    }
                } else if (world.getBlockState(frame) != frameState(cell)) {
                    removeController(world, base);
                }
            }
        }

        @Override
        public void readFromNBT(NBTTagCompound tag) {
            this.byChunk.clear();
            NBTTagList list = tag.getTagList("Removals", 10);
            for (int i = 0; i < list.tagCount(); i++) {
                NBTTagCompound job = list.getCompoundTagAt(i);
                int code = job.getByte("Code");
                if (job.hasKey("Pos", 4) &&
                    job.hasKey("Code", 1) &&
                    code >= 0 &&
                    code < 2 * CELL_COUNT &&
                    code % CELL_COUNT != CONTROLLER) {
                    this.enqueue(BlockPos.fromLong(job.getLong("Pos")), code);
                }
            }
            this.setDirty(false);
        }

        @Override
        public NBTTagCompound writeToNBT(NBTTagCompound tag) {
            NBTTagList list = new NBTTagList();
            for (Set<Removal> jobs : this.byChunk.values()) {
                for (Removal job : jobs) {
                    NBTTagCompound entry = new NBTTagCompound();
                    entry.setLong("Pos", job.pos.toLong());
                    entry.setByte("Code", (byte) job.code);
                    list.appendTag(entry);
                }
            }
            tag.setTag("Removals", list);
            return tag;
        }

        private record Removal(BlockPos pos, int code) { }

    }

}
