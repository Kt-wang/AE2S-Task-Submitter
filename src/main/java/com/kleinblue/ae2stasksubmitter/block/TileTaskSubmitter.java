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
import com.kleinblue.ae2stasksubmitter.quest.QuestTaskCache;
import com.kleinblue.ae2stasksubmitter.quest.SubmissionPlan;

import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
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
 * those tasks. When auto consume is enabled the required items are extracted from the network first.
 */
public class TileTaskSubmitter extends TileEntity implements ITickable, IGridConnectedTile {

    public static final byte STATUS_NO_GRID = 0;
    public static final byte STATUS_NO_CHANNEL = 1;
    public static final byte STATUS_NO_TEAM = 2;
    public static final byte STATUS_ACTIVE = 3;

    private static final String TAG_OWNER = "Owner";
    private static final String TAG_AUTO_CONSUME = "AutoConsume";
    private static final String TAG_STATUS = "Status";
    private static final String TAG_COMPLETED = "Completed";

    private final IManagedGridNode mainNode;
    private final IActionSource actionSource;
    private final Map<Integer, Long> cooldowns = new HashMap<>();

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

        List<ItemTask> tasks = QuestTaskCache.get();
        if (tasks.isEmpty()) {
            this.publishState(STATUS_ACTIVE, 0);
            return;
        }

        KeyCounter cachedInventory = storageService.getCachedInventory();
        Map<AEKey, Long> pool = new HashMap<>();
        List<AEItemKey> itemKeys = new ArrayList<>();
        if (cachedInventory != null) {
            cachedInventory.forEach((key, amount) -> {
                if (amount <= 0 || !(key instanceof AEItemKey)) {
                    return;
                }
                pool.put(key, amount);
                itemKeys.add((AEItemKey) key);
            });
        }

        long now = this.getWorld().getTotalWorldTime();
        this.cooldowns.entrySet().removeIf(entry -> entry.getValue() <= now);

        long[] amounts = new long[itemKeys.size()];
        boolean[] matches = new boolean[itemKeys.size()];
        for (int i = 0; i < amounts.length; i++) {
            amounts[i] = pool.get(itemKeys.get(i));
        }

        int completed = 0;
        for (ItemTask task : tasks) {
            if (this.trySubmit(task, questData, storage, pool, itemKeys, amounts, matches, now)) {
                completed++;
            }
        }
        this.publishState(STATUS_ACTIVE, completed);
    }

    private boolean trySubmit(ItemTask task, QuestData questData, MEStorage storage, Map<AEKey, Long> pool,
        List<AEItemKey> itemKeys, long[] amounts, boolean[] matches, long now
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

        long covered = 0L;
        int used = 0;
        for (int i = 0; i < itemKeys.size(); i++) {
            matches[i] = false;
            if (amounts[i] <= 0 || !accepts(task, itemKeys.get(i))) {
                continue;
            }
            matches[i] = true;
            covered += amounts[i];
            used = i + 1;
            if (covered >= needed) {
                break;
            }
        }
        if (covered < needed) {
            return false;
        }

        SubmissionPlan plan = SubmissionPlan.plan(needed, amounts, matches, used);
        if (plan == null) {
            return false;
        }
        if (this.autoConsume && !this.consume(plan, storage, pool, itemKeys, amounts)) {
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
        if (!this.autoConsume) {
            this.cooldowns.put(task.id, now + Config.repeatCooldownTicks);
        }
        return true;
    }

    private boolean consume(SubmissionPlan plan, MEStorage storage, Map<AEKey, Long> pool, List<AEItemKey> itemKeys,
        long[] amounts
    ) {
        long remaining = plan.needed();
        for (int i = 0; i < plan.size() && remaining > 0; i++) {
            long wanted = plan.take(i);
            if (wanted <= 0) {
                continue;
            }
            AEItemKey key = itemKeys.get(i);
            long extracted = storage.extract(key, wanted, Actionable.MODULATE, this.actionSource);
            if (extracted <= 0) {
                continue;
            }
            remaining -= extracted;
            pool.put(key, pool.get(key) - extracted);
            amounts[i] -= extracted;
        }
        return remaining <= 0;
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
        this.mainNode.destroy();
    }

    @Override
    public void invalidate() {
        super.invalidate();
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
