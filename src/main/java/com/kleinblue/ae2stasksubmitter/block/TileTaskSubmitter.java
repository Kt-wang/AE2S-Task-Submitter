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
import com.kleinblue.ae2stasksubmitter.grid.GridOwner;
import com.kleinblue.ae2stasksubmitter.quest.ConsumePolicy;
import com.kleinblue.ae2stasksubmitter.quest.QuestTaskCache;
import com.kleinblue.ae2stasksubmitter.quest.SubmissionPlan;
import com.kleinblue.ae2stasksubmitter.quest.TargetCache;
import com.kleinblue.ae2stasksubmitter.storage.InventoryIndex;

import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ITickable;
import net.minecraft.world.World;
import net.minecraftforge.common.capabilities.Capability;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Periodically checks the ME network it is attached to for the items FTB Quests item tasks ask for, and completes
 * those tasks. Tasks that FTB marks as consuming items are paid out of the network first, and are skipped while the
 * auto consume switch is off; tasks that only detect items are never touched.
 */
public class TileTaskSubmitter extends TileEntity implements ITickable, IGridConnectedTile {

    public static final byte STATUS_NO_GRID = 0;
    public static final byte STATUS_NO_CHANNEL = 1;
    public static final byte STATUS_NO_TEAM = 2;
    public static final byte STATUS_ACTIVE = 3;
    public static final byte STATUS_DUPLICATE = 4;

    private static final String TAG_OWNER = "Owner";
    private static final String TAG_AUTO_CONSUME = "AutoConsume";
    private static final String TAG_STATUS = "Status";
    private static final String TAG_COMPLETED = "Completed";

    private final IManagedGridNode mainNode;
    private final IActionSource actionSource;
    private final Map<Integer, Long> cooldowns = new HashMap<>();
    private final InventoryIndex inventoryIndex = new InventoryIndex();
    private final Map<AEKey, Long> reserved = new HashMap<>();
    private final List<AEItemKey> candidateKeys = new ArrayList<>();

    private long[] scratchAmounts = new long[0];
    private boolean[] scratchMatches = new boolean[0];
    private int taskCursor;

    private UUID ownerId;
    private boolean autoConsume;
    private byte status = STATUS_NO_GRID;
    private int completedLastScan;
    private int tickCounter;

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

    @Override
    public void update() {
        World world = this.getWorld();
        if (world == null || world.isRemote) {
            return;
        }
        if (++this.tickCounter < Config.scanIntervalTicks) {
            return;
        }
        this.tickCounter = 0;
        this.scanNetwork();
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
        this.inventoryIndex.refresh(cachedInventory, now, Config.inventoryIndexTicks);
        this.cooldowns.entrySet().removeIf(entry -> entry.getValue() <= now);
        this.reserved.clear();

        boolean defaultConsumeItems = ServerQuestFile.INSTANCE.defaultTeamConsumeItems;

        // Tasks are spread over several scans, so a quest book with thousands of item tasks cannot spike a tick.
        if (this.taskCursor >= tasks.size()) {
            this.taskCursor = 0;
        }
        int budget = Math.min(tasks.size(), Config.tasksPerScan);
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
        if (taskConsumes && !this.consume(plan, storage)) {
            return false;
        }

        if (taskData == null) {
            questData.createTaskData(task);
            taskData = questData.getTaskData(task);
        }
        if (taskData == null) {
            return false;
        }
        taskData.addProgress(needed);
        if (!taskConsumes) {
            this.cooldowns.put(task.id, now + Config.repeatCooldownTicks);
        }
        return true;
    }

    private boolean consume(SubmissionPlan plan, MEStorage storage) {
        long remaining = plan.needed();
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
            this.reserved.merge(key, extracted, Long::sum);
        }
        return remaining <= 0;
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
        if (this.ownerId == null) {
            return null;
        }
        ServerQuestFile file = ServerQuestFile.INSTANCE;
        if (file == null) {
            return null;
        }
        return file.getData(this.ownerId);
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
        GridOwner.release(this.mainNode.getGrid(), this);
        this.mainNode.destroy();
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
        this.autoConsume = compound.getBoolean(TAG_AUTO_CONSUME);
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
        this.autoConsume = compound.getBoolean(TAG_AUTO_CONSUME);
        this.status = compound.getByte(TAG_STATUS);
        this.completedLastScan = compound.getInteger(TAG_COMPLETED);
    }

}
