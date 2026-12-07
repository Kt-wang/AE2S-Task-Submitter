/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.block;

import ae2.api.AECapabilities;
import ae2.api.config.Actionable;
import ae2.api.networking.GridFlags;
import ae2.api.networking.GridHelper;
import ae2.api.networking.IGrid;
import ae2.api.networking.IManagedGridNode;
import ae2.api.networking.security.IActionSource;
import ae2.api.networking.storage.IStorageService;
import ae2.api.stacks.AEItemKey;
import ae2.api.stacks.AEKey;
import ae2.api.stacks.KeyCounter;
import ae2.api.storage.MEStorage;
import ae2.me.helpers.IGridConnectedTile;
import ae2.me.helpers.MachineSource;
import ae2.me.helpers.TileNodeListener;
import com.feed_the_beast.ftbquests.quest.QuestData;
import com.feed_the_beast.ftbquests.quest.ServerQuestFile;
import com.feed_the_beast.ftbquests.quest.task.ItemTask;
import com.feed_the_beast.ftbquests.quest.task.TaskData;
import com.kleinblue.ae2stasksubmitter.Config;
import com.kleinblue.ae2stasksubmitter.ModBlocks;
import com.kleinblue.ae2stasksubmitter.Tags;
import com.kleinblue.ae2stasksubmitter.grid.GridOwner;
import com.kleinblue.ae2stasksubmitter.quest.ConsumePolicy;
import com.kleinblue.ae2stasksubmitter.quest.QuestTaskCache;
import com.kleinblue.ae2stasksubmitter.quest.SubmissionPlan;
import com.kleinblue.ae2stasksubmitter.quest.TargetCache;
import com.kleinblue.ae2stasksubmitter.storage.InventoryIndex;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ITickable;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.common.capabilities.Capability;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Periodically checks the ME network it is attached to for the items FTB Quests item tasks ask for, and completes
 * those tasks. Tasks that FTB marks as consuming items are paid out of the network first, and are skipped while the
 * auto consume switch is off; tasks that only detect items are never touched.
 */
public class TileTaskSubmitter extends TileEntity implements ITickable, IGridConnectedTile {

    private static final Logger LOGGER = LogManager.getLogger(Tags.MOD_ID);

    public static final byte STATUS_NO_GRID = 0;
    public static final byte STATUS_NO_CHANNEL = 1;
    public static final byte STATUS_NO_TEAM = 2;
    public static final byte STATUS_ACTIVE = 3;
    public static final byte STATUS_DUPLICATE = 4;
    public static final byte STATUS_ERROR = 5;

    private static final String TAG_OWNER = "Owner";
    private static final String TAG_AUTO_CONSUME = "AutoConsume";
    private static final String TAG_STATUS = "Status";
    private static final String TAG_COMPLETED = "Completed";

    /**
     * Every submitter that is currently loaded, so the stats command can report on all of them without walking worlds.
     * Weak, because a submitter that is gone must not be kept alive by this set.
     */
    private static final Set<TileTaskSubmitter> LOADED = Collections.newSetFromMap(new WeakHashMap<>());

    private final IManagedGridNode mainNode;
    private final IActionSource actionSource;
    private final Map<Integer, Long> cooldowns = new HashMap<>();
    private final InventoryIndex inventoryIndex = new InventoryIndex();
    private final Map<AEKey, Long> reserved = new HashMap<>();
    private final List<AEItemKey> candidateKeys = new ArrayList<>();

    private long[] scratchAmounts = new long[0];
    private boolean[] scratchMatches = new boolean[0];
    private int taskCursor;

    private long lastScanNanos;
    private long totalScanNanos;
    private long peakScanNanos;
    private long totalScans;
    private int lastScanTasks;

    private UUID ownerId;
    private boolean autoConsume;
    private byte status = STATUS_NO_GRID;
    private int completedLastScan;
    private int tickCounter;
    private long nextFailureLog;

    public TileTaskSubmitter() {
        this.mainNode = GridHelper.createManagedNode(this, TileNodeListener.INSTANCE)
            .setInWorldNode(true)
            .setTagName("task_submitter")
            .setFlags(GridFlags.REQUIRE_CHANNEL);
        this.actionSource = new MachineSource(this);
        this.autoConsume = Config.defaultAutoConsume;
    }

    private static boolean accepts(ItemTask task, AEItemKey key) {
        ItemStack stack = key.getReadOnlyStack();
        return !stack.isEmpty() && task.test(stack);
    }

    /**
     * Returns every submitter that is currently loaded on this server.
     *
     * @return a snapshot of the loaded submitters
     */
    public static List<TileTaskSubmitter> loaded() {
        return new ArrayList<>(LOADED);
    }

    @Override
    public void update() {
        World world = this.getWorld();
        if (world == null || world.isRemote) {
            return;
        }
        // Submitters placed at the same time would otherwise scan and rebuild their item index on the same tick, so a
        // server with one submitter per team would pile every machine into a single tick. Offsetting the phase by
        // position spreads them over the whole interval instead.
        this.tickCounter++;
        int phase = Math.floorMod(this.pos.getX() * 73856093 ^ this.pos.getY() * 19349663 ^ this.pos.getZ() * 83492791,
            Config.scanIntervalTicks
        );
        if (Math.floorMod(this.tickCounter, Config.scanIntervalTicks) != phase) {
            return;
        }
        long start = System.nanoTime();
        try {
            this.scanNetwork();
        } catch (RuntimeException error) {
            // Tasks, filters and storage providers of other mods can throw at any point of a scan, and an exception
            // escaping a tile entity update takes the whole server tick down. The cycle is dropped, the machine says
            // so and tries again on its next turn.
            this.publishState(STATUS_ERROR, 0);
            this.reportScanFailure(error);
        } finally {
            this.recordScan(System.nanoTime() - start);
        }
    }

    /**
     * Reports a failed scan without flooding the log of a machine that keeps failing.
     *
     * @param error what went wrong
     */
    private void reportScanFailure(RuntimeException error) {
        World world = this.getWorld();
        long now = world == null ? 0L : world.getTotalWorldTime();
        if (now < this.nextFailureLog) {
            return;
        }
        this.nextFailureLog = now + Config.scanIntervalTicks * 5L;
        BlockPos pos = this.getPos();
        String dimension = world == null ? "?" : String.valueOf(world.provider.getDimension());
        LOGGER.error("Scan failed at {} {} {} in dimension {}", pos.getX(), pos.getY(), pos.getZ(), dimension, error);
    }

    private void recordScan(long nanos) {
        this.totalScans++;
        this.totalScanNanos += nanos;
        this.lastScanNanos = nanos;
        if (nanos > this.peakScanNanos) {
            this.peakScanNanos = nanos;
        }
    }

    /**
     * Spreads index rebuilds of many submitters over time, so a server with one machine per team does not rebuild every
     * index on the same tick.
     *
     * @return how long this submitter may keep its item index
     */
    private int indexTtlTicks() {
        int base = Config.inventoryIndexTicks;
        int spread = Math.max(1, base / 5);
        return base + Math.floorMod(this.pos.hashCode(), spread + 1);
    }

    private void scanNetwork() {
        IGrid grid = this.mainNode.getGrid();
        if (grid == null) {
            this.publishState(STATUS_NO_GRID, 0);
            return;
        }
        if (!this.mainNode.isActive()) {
            this.publishState(STATUS_NO_CHANNEL, 0);
            return;
        }

        QuestData questData = this.resolveQuestData();
        if (questData == null) {
            this.publishState(STATUS_NO_TEAM, 0);
            return;
        }

        IStorageService storageService = grid.getService(IStorageService.class);
        if (storageService == null) {
            this.publishState(STATUS_NO_GRID, 0);
            return;
        }
        MEStorage storage = storageService.getInventory();
        if (storage == null) {
            this.publishState(STATUS_NO_GRID, 0);
            return;
        }
        // Only a submitter that is actually able to work holds the network slot, so a misconfigured one cannot block
        // a working one for the whole session.
        if (!GridOwner.claim(grid, this, Config.scanIntervalTicks * 2L + 40L)) {
            this.publishState(STATUS_DUPLICATE, 0);
            return;
        }

        List<ItemTask> tasks = QuestTaskCache.get();
        if (tasks.isEmpty()) {
            this.publishState(STATUS_ACTIVE, 0);
            return;
        }

        // The index is rebuilt at most once every few seconds, so a scan costs one lookup per stack a task can use
        // instead of one walk over every key on the network. A huge disk therefore does not make the scan slower.
        KeyCounter cachedInventory = storageService.getCachedInventory();
        long now = this.getWorld().getTotalWorldTime();
        TargetCache.Required required = TargetCache.required();
        this.inventoryIndex.refresh(cachedInventory, now, this.indexTtlTicks(), required.items(),
            required.isEverything()
        );
        this.cooldowns.entrySet().removeIf(entry -> entry.getValue() <= now);
        this.reserved.clear();

        boolean defaultConsumeItems = ServerQuestFile.INSTANCE.defaultTeamConsumeItems;

        // Tasks are spread over several scans, so a quest book with thousands of item tasks cannot spike a tick.
        if (this.taskCursor >= tasks.size()) {
            this.taskCursor = 0;
        }
        int budget = Math.min(tasks.size(), Config.tasksPerScan);
        this.lastScanTasks = budget;
        int completed = 0;
        for (int i = 0; i < budget; i++) {
            ItemTask task = tasks.get(this.taskCursor);
            this.taskCursor = (this.taskCursor + 1) % tasks.size();
            if (this.trySubmit(task, questData, defaultConsumeItems, storage, cachedInventory, now)) {
                completed++;
            }
        }
        this.publishState(STATUS_ACTIVE, completed);
    }

    private boolean trySubmit(ItemTask task, QuestData questData, boolean defaultConsumeItems, MEStorage storage,
        KeyCounter inventory, long now
    ) {
        if (task.invalid) {
            return false;
        }
        Long cooldown = this.cooldowns.get(task.id);
        if (cooldown != null && cooldown > now) {
            return false;
        }
        if (task.onlyFromCrafting.isTrue()) {
            return false;
        }
        // FTB resolves the task's own tristate against the quest file default, exactly like ItemTask#canInsertItem.
        boolean taskConsumes = task.consumeItems != null && task.consumeItems.get(defaultConsumeItems);
        if (!ConsumePolicy.maySubmit(taskConsumes, this.autoConsume)) {
            return false;
        }
        if (!task.canStart(questData)) {
            return false;
        }

        TaskData taskData = questData.taskData.get(task.id);
        if (taskData != null && taskData.isComplete()) {
            return false;
        }
        long progress = taskData == null ? 0L : taskData.progress;
        long needed = task.getMaxProgress() - progress;
        if (needed <= 0) {
            return false;
        }

        this.collectCandidates(task, inventory);
        int candidates = this.candidateKeys.size();
        this.ensureScratch(candidates);
        long covered = 0L;
        int used = 0;
        for (int i = 0; i < candidates; i++) {
            AEItemKey key = this.candidateKeys.get(i);
            long available = this.availableIn(inventory, key);
            this.scratchAmounts[i] = available;
            this.scratchMatches[i] = false;
            if (available <= 0 || !accepts(task, key)) {
                continue;
            }
            this.scratchMatches[i] = true;
            covered += available;
            used = i + 1;
            if (covered >= needed) {
                break;
            }
        }
        if (covered < needed) {
            return false;
        }

        SubmissionPlan plan = SubmissionPlan.plan(needed, this.scratchAmounts, this.scratchMatches, used);
        if (plan == null) {
            return false;
        }
        // The task data has to exist before the network is touched, otherwise a failure here would strand the items
        // this submission just took.
        if (taskData == null) {
            questData.createTaskData(task);
            taskData = questData.getTaskData(task);
        }
        if (taskData == null) {
            return false;
        }

        Map<AEKey, Long> taken = taskConsumes ? this.consume(plan, storage) : null;
        if (taskConsumes && taken == null) {
            return false;
        }
        // addProgress silently does nothing when the task can no longer start, so the progress is compared and the
        // items are put back when nothing was written.
        long before = taskData.progress;
        try {
            taskData.addProgress(needed);
        } catch (RuntimeException error) {
            this.refund(storage, taken);
            throw error;
        }
        if (taskData.progress <= before) {
            this.refund(storage, taken);
            return false;
        }
        // Every completion starts a cooldown, not just the detecting one: a repeatable quest that consumes items would
        // otherwise be finished again on the very next scan and hand its rewards out once per second.
        this.cooldowns.put(task.id, now + Config.repeatCooldownTicks);
        return true;
    }

    /**
     * Takes the items a plan asks for, or nothing at all.
     *
     * <p>
     * The plan is built from the cached inventory, which can be older than the network: external containers that only
     * accept items, storage buses with a non NONE filter, other storage providers and plain timing can all make an
     * extraction come back short. Every key is therefore checked with a simulation first, and anything already taken is
     * put back when a later key fails, so a submission either moves the whole amount or leaves the network untouched.
     *
     * @param plan    what to take
     * @param storage the network inventory
     * @return what was taken per key, or {@code null} when nothing was taken
     */
    private Map<AEKey, Long> consume(SubmissionPlan plan, MEStorage storage) {
        for (int i = 0; i < plan.size(); i++) {
            long wanted = plan.take(i);
            if (wanted <= 0) {
                continue;
            }
            long found = storage.extract(this.candidateKeys.get(i), wanted, Actionable.SIMULATE, this.actionSource);
            if (found < wanted) {
                return null;
            }
        }

        Map<AEKey, Long> taken = new HashMap<>();
        long remaining = plan.needed();
        try {
            for (int i = 0; i < plan.size() && remaining > 0; i++) {
                long wanted = plan.take(i);
                if (wanted <= 0) {
                    continue;
                }
                AEItemKey key = this.candidateKeys.get(i);
                long extracted = storage.extract(key, wanted, Actionable.MODULATE, this.actionSource);
                if (extracted <= 0) {
                    continue;
                }
                remaining -= extracted;
                taken.merge(key, extracted, Long::sum);
                this.reserved.merge(key, extracted, Long::sum);
            }
        } catch (RuntimeException error) {
            this.refund(storage, taken);
            throw error;
        }
        if (remaining > 0) {
            this.refund(storage, taken);
            return null;
        }
        return taken;
    }

    /**
     * Puts items back into the network and forgets that they were reserved.
     *
     * @param storage the network inventory
     * @param taken   what to put back, may be {@code null}
     */
    private void refund(MEStorage storage, Map<AEKey, Long> taken) {
        if (taken == null) {
            return;
        }
        for (Map.Entry<AEKey, Long> entry : taken.entrySet()) {
            AEKey key = entry.getKey();
            long amount = entry.getValue();
            long returned = storage.insert(key, amount, Actionable.MODULATE, this.actionSource);
            this.reserved.merge(key, -amount, Long::sum);
            if (returned < amount) {
                LOGGER.warn("Put only {} of {} {} back into the network", returned, amount, key);
            }
        }
        taken.clear();
    }

    /**
     * Collects the stacks a task could be paid with: the exact stacks it asks for plus every other stack of the same
     * item types, which covers damage and NBT variants the task itself treats as equal.
     *
     * @param task      the task being attempted
     * @param inventory the cached inventory of the network
     */
    private void collectCandidates(ItemTask task, KeyCounter inventory) {
        this.candidateKeys.clear();
        TargetCache.Targets targets = TargetCache.get(task);
        if (targets.isWide()) {
            // A filter task can accept a large share of the pack; only such a task pays for a walk over the index.
            for (List<AEItemKey> group : this.inventoryIndex.groups()) {
                for (int i = 0; i < group.size(); i++) {
                    AEItemKey key = group.get(i);
                    if (this.availableIn(inventory, key) > 0 && accepts(task, key)) {
                        this.candidateKeys.add(key);
                    }
                }
            }
            return;
        }
        for (AEItemKey key : targets.exact()) {
            this.addCandidate(key);
        }
        for (Item item : targets.items()) {
            for (AEItemKey key : this.inventoryIndex.candidates(item)) {
                this.addCandidate(key);
            }
        }
    }

    private void addCandidate(AEItemKey key) {
        if (key != null && !this.candidateKeys.contains(key)) {
            this.candidateKeys.add(key);
        }
    }

    private long availableIn(KeyCounter inventory, AEItemKey key) {
        if (inventory == null) {
            return 0L;
        }
        return inventory.get(key) - this.reserved.getOrDefault(key, 0L);
    }

    private void ensureScratch(int size) {
        if (this.scratchAmounts.length < size) {
            this.scratchAmounts = new long[size];
            this.scratchMatches = new boolean[size];
        }
    }

    private QuestData resolveQuestData() {
        return questDataOf(this.ownerId);
    }

    /**
     * Looks up the quest team data of a player.
     *
     * @param playerId the player to look up
     * @return the team data that player works for, or {@code null} when there is no quest file yet
     */
    private static QuestData questDataOf(UUID playerId) {
        if (playerId == null) {
            return null;
        }
        ServerQuestFile file = ServerQuestFile.INSTANCE;
        return file == null ? null : file.getData(playerId);
    }

    /**
     * Tells whether a player is allowed to open and operate this submitter.
     *
     * <p>
     * The submitter serves the quest team of whoever placed it, so every member of that team may use it and nobody else
     * may. Operators keep access so a submitter with a broken binding can still be inspected, and a submitter that has
     * never been bound stays open to whoever is allowed to touch it, which is how one placed by anything other than a
     * player gets bound.
     *
     * @param player the player trying to use it
     * @return {@code true} when that player may use it
     */
    public boolean mayUse(EntityPlayer player) {
        World world = this.getWorld();
        if (world == null || world.isRemote) {
            return false;
        }
        if (this.ownerId == null || this.ownerId.equals(player.getUniqueID())) {
            return true;
        }
        if (player instanceof EntityPlayerMP && ((EntityPlayerMP) player).canUseCommand(2, "ae2sts")) {
            return true;
        }
        QuestData team = questDataOf(player.getUniqueID());
        return team != null && team == this.resolveQuestData();
    }

    /**
     * Binds the submitter to a player the first time it is used, so it always knows which quest team it serves.
     *
     * @param player the player opening the submitter
     */
    public void claimOwner(EntityPlayer player) {
        if (this.ownerId == null && !this.getWorld().isRemote) {
            this.setOwner(player);
        }
    }

    @Override
    public void setOwner(EntityPlayer owner) {
        this.ownerId = owner.getUniqueID();
        this.mainNode.setOwningPlayer(owner);
        this.markDirty();
    }

    public boolean isAutoConsume() {
        return this.autoConsume;
    }

    public void setAutoConsume(boolean value) {
        if (this.autoConsume == value) {
            return;
        }
        this.autoConsume = value;
        this.sync();
    }

    public byte getStatus() {
        return this.status;
    }

    public int getCompletedLastScan() {
        return this.completedLastScan;
    }

    private void publishState(byte newStatus, int completed) {
        if (this.status == newStatus && this.completedLastScan == completed) {
            return;
        }
        this.status = newStatus;
        this.completedLastScan = completed;
        this.sync();
    }

    private void sync() {
        this.markDirty();
        World world = this.getWorld();
        if (world != null && !world.isRemote) {
            IBlockState state = world.getBlockState(this.pos);
            world.notifyBlockUpdate(this.pos, state, state, 3);
        }
    }

    @Override
    public IManagedGridNode getMainNode() {
        return this.mainNode;
    }

    @Override
    public void saveChanges() {
        this.markDirty();
    }

    private void createNode() {
        World world = this.getWorld();
        if (world == null || world.isRemote || this.mainNode.getNode() != null) {
            return;
        }
        this.mainNode.setVisualRepresentation(new ItemStack(ModBlocks.TASK_SUBMITTER));
        this.mainNode.create(world, this.pos);
    }

    @Override
    public void validate() {
        super.validate();
        if (this.getWorld() != null && !this.getWorld().isRemote) {
            LOADED.add(this);
        }
        GridHelper.onFirstTick(this, TileTaskSubmitter::createNode);
    }

    @Override
    public void onChunkUnload() {
        super.onChunkUnload();
        GridOwner.release(this.mainNode.getGrid(), this);
        this.mainNode.destroy();
    }

    @Override
    public void invalidate() {
        super.invalidate();
        LOADED.remove(this);
        GridOwner.release(this.mainNode.getGrid(), this);
        this.mainNode.destroy();
    }

    /**
     * Returns how long the last scan took.
     *
     * @return the last scan duration in nanoseconds
     */
    public long getLastScanNanos() {
        return this.lastScanNanos;
    }

    public long getAverageScanNanos() {
        return this.totalScans == 0 ? 0L : this.totalScanNanos / this.totalScans;
    }

    public long getPeakScanNanos() {
        return this.peakScanNanos;
    }

    public long getTotalScans() {
        return this.totalScans;
    }

    public int getLastScanTasks() {
        return this.lastScanTasks;
    }

    public int getIndexedKeys() {
        return this.inventoryIndex.keyCount();
    }

    public int getIndexRebuilds() {
        return this.inventoryIndex.rebuilds();
    }

    public UUID getOwnerId() {
        return this.ownerId;
    }

    /**
     * Clears the scan timings and the index counters, so a fresh measurement can be taken.
     */
    public void resetStats() {
        this.lastScanNanos = 0L;
        this.totalScanNanos = 0L;
        this.peakScanNanos = 0L;
        this.totalScans = 0L;
        this.lastScanTasks = 0;
        this.inventoryIndex.resetRebuilds();
    }

    @Override
    public boolean hasCapability(Capability<?> capability, EnumFacing facing) {
        return capability == AECapabilities.IN_WORLD_GRID_NODE_HOST || super.hasCapability(capability, facing);
    }

    @Override
    public <T> T getCapability(Capability<T> capability, EnumFacing facing) {
        if (capability == AECapabilities.IN_WORLD_GRID_NODE_HOST) {
            return AECapabilities.IN_WORLD_GRID_NODE_HOST.cast(this);
        }
        return super.getCapability(capability, facing);
    }

    @Override
    public void readFromNBT(NBTTagCompound compound) {
        super.readFromNBT(compound);
        this.mainNode.loadFromNBT(compound);
        if (compound.hasKey(TAG_OWNER)) {
            try {
                this.ownerId = UUID.fromString(compound.getString(TAG_OWNER));
            } catch (IllegalArgumentException ignored) {
                this.ownerId = null;
            }
        }
        // Older saves and worlds that were never written by this mod have no switch tag, and the config decides how a
        // fresh machine starts, so a missing tag must not silently mean "off".
        this.autoConsume = compound.hasKey(TAG_AUTO_CONSUME)
            ? compound.getBoolean(TAG_AUTO_CONSUME)
            : Config.defaultAutoConsume;
        this.status = compound.getByte(TAG_STATUS);
        this.completedLastScan = compound.getInteger(TAG_COMPLETED);
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound compound) {
        super.writeToNBT(compound);
        this.mainNode.saveToNBT(compound);
        if (this.ownerId != null) {
            compound.setString(TAG_OWNER, this.ownerId.toString());
        }
        compound.setBoolean(TAG_AUTO_CONSUME, this.autoConsume);
        compound.setByte(TAG_STATUS, this.status);
        compound.setInteger(TAG_COMPLETED, this.completedLastScan);
        return compound;
    }

    @Override
    public NBTTagCompound getUpdateTag() {
        NBTTagCompound compound = super.getUpdateTag();
        compound.setBoolean(TAG_AUTO_CONSUME, this.autoConsume);
        compound.setByte(TAG_STATUS, this.status);
        compound.setInteger(TAG_COMPLETED, this.completedLastScan);
        return compound;
    }

    @Override
    public SPacketUpdateTileEntity getUpdatePacket() {
        return new SPacketUpdateTileEntity(this.pos, 3, this.getUpdateTag());
    }

    @Override
    public void onDataPacket(NetworkManager net, SPacketUpdateTileEntity pkt) {
        NBTTagCompound compound = pkt.getNbtCompound();
        if (compound.hasKey(TAG_AUTO_CONSUME)) {
            this.autoConsume = compound.getBoolean(TAG_AUTO_CONSUME);
        }
        this.status = compound.getByte(TAG_STATUS);
        this.completedLastScan = compound.getInteger(TAG_COMPLETED);
    }

}
