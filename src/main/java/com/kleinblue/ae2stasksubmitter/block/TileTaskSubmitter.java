/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.block;

import ae2.api.AECapabilities;
import ae2.api.networking.GridFlags;
import ae2.api.networking.GridHelper;
import ae2.api.networking.IGrid;
import ae2.api.networking.IGridNode;
import ae2.api.networking.IGridNodeListener;
import ae2.api.networking.IManagedGridNode;
import ae2.api.networking.security.IActionSource;
import ae2.api.networking.storage.IStorageService;
import ae2.api.stacks.AEItemKey;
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
import com.kleinblue.ae2stasksubmitter.quest.QuestEligibility;
import com.kleinblue.ae2stasksubmitter.quest.QuestTaskCache;
import com.kleinblue.ae2stasksubmitter.quest.SubmissionPlan;
import com.kleinblue.ae2stasksubmitter.quest.SubmissionReceipt;
import com.kleinblue.ae2stasksubmitter.quest.TargetCache;
import com.kleinblue.ae2stasksubmitter.quest.TaskMatchCache;
import com.kleinblue.ae2stasksubmitter.storage.InventorySearch;
import com.kleinblue.ae2stasksubmitter.storage.NetworkPayment;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ITickable;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.Constants;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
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
    public static final byte STATUS_REFUND = 6;

    private static final String TAG_OWNER = "Owner";
    private static final String TAG_AUTO_CONSUME = "AutoConsume";
    private static final String TAG_STATUS = "Status";
    private static final String TAG_COMPLETED = "Completed";
    private static final String TAG_POWERED = "Powered";
    private static final String TAG_ORBIT_STATUS = "OrbitStatus";
    private static final String TAG_ORBIT_THEME = "OrbitTheme";
    private static final String TAG_WORK_SEQUENCE = "WorkSequence";
    private static final TileNodeListener<TileTaskSubmitter> NODE_LISTENER = new TileNodeListener<>() {

        @Override
        public void onInWorldConnectionChanged(TileTaskSubmitter owner, IGridNode node) {
            // Disconnecting an unpowered cable does not trigger a power change.
            owner.updateOrbitPower();
        }

    };

    /**
     * Every submitter that is currently loaded, so the stats command can report on all of them without walking worlds.
     * Weak, because a submitter that is gone must not be kept alive by this set.
     */
    private static final Set<TileTaskSubmitter> LOADED = Collections.newSetFromMap(new WeakHashMap<>());

    private final IManagedGridNode mainNode;
    private final IActionSource actionSource;
    private final Map<Integer, Long> cooldowns = new HashMap<>();
    private final InventorySearch search = new InventorySearch();
    private final NetworkPayment payment = new NetworkPayment();
    private final InventorySearch backgroundSearch = new InventorySearch();
    private final LinkedHashMap<ItemTask, InventorySearch.Mode> backgroundTasks = new LinkedHashMap<>();

    private boolean scanDue;
    private boolean lastWasRegular;
    private KeyCounter sliceInventory;
    private InventorySearch.Mode pendingMode;

    private ItemTask pendingTask;
    private QuestData pendingTeam;
    private MEStorage pendingStorage;
    private ConsumePolicy.Progress pendingProgress;
    private long deadline;
    private long yields;
    private int lastCandidates;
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
    private boolean orbitPowered;
    private byte orbitStatus = STATUS_NO_GRID;
    private OrbitTheme orbitTheme = OrbitTheme.NEBULA;
    // The chunk renderer may read the resolved palette from a worker thread.
    private volatile OrbitTheme displayedOrbitTheme = OrbitTheme.NEBULA;
    private int workSequence;
    private OrbitClock orbitClock;
    private AxisAlignedBB renderBounds;
    private BlockPos renderPos;
    private int tickCounter;
    private long nextFailureLog;

    public TileTaskSubmitter() {
        this.mainNode = GridHelper.createManagedNode(this, NODE_LISTENER)
            .setInWorldNode(true)
            .setTagName("task_submitter")
            .setFlags(GridFlags.REQUIRE_CHANNEL);
        this.actionSource = new MachineSource(this);
        this.autoConsume = Config.defaultAutoConsume;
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
        if (world == null) {
            return;
        }
        if (world.isRemote) {
            if (this.orbitClock == null) {
                this.orbitClock = new OrbitClock(this.orbitPowered, this.workSequence);
            }
            this.orbitClock.tick();
            if (this.orbitTheme == OrbitTheme.AUTO) {
                this.updateDisplayedOrbitTheme();
            }
            return;
        }
        this.tickCounter++;
        int phase = Math.floorMod(this.pos.getX() * 73856093 ^ this.pos.getY() * 19349663 ^ this.pos.getZ() * 83492791,
            Config.scanIntervalTicks
        );
        this.scanDue |= Math.floorMod(this.tickCounter, Config.scanIntervalTicks) == phase;
        if (this.scanDue || this.pendingTask != null || !this.backgroundTasks.isEmpty()) {
            ScanQueue.schedule(this);
        }
    }

    void runScan(long serverDeadline) {
        long start = System.nanoTime();
        this.deadline = start + Math.min(Config.scanBudgetMicros * 1000L, serverDeadline - start);
        this.lastScanTasks = 0;
        this.lastCandidates = 0;
        try {
            this.scanNetwork();
        } catch (RuntimeException error) {
            this.publishState(STATUS_ERROR, 0);
            this.reportScanFailure(error);
        } finally {
            this.sliceInventory = null;
            this.search.clear();
            if (this.pendingTask == null) {
                this.backgroundSearch.clear();
            }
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
        IStorageService service = grid.getService(IStorageService.class);
        MEStorage storage = service == null ? null : service.getInventory();
        if (storage == null) {
            this.publishState(STATUS_NO_GRID, 0);
            return;
        }
        // Returning held items does not require an active quest team or permission to submit new tasks.
        if (this.payment.pending()) {
            this.refund(storage);
            if (this.payment.pending()) {
                this.publishState(STATUS_REFUND, 0);
                return;
            }
        }
        QuestData team = this.resolveQuestData();
        if (team == null) {
            this.publishState(STATUS_NO_TEAM, 0);
            return;
        }
        if (!GridOwner.claim(grid, this, Config.scanIntervalTicks * 2L + 40L)) {
            this.publishState(STATUS_DUPLICATE, 0);
            return;
        }
        List<ItemTask> tasks = QuestTaskCache.get();
        if (tasks.isEmpty()) {
            this.clearWork();
            this.publishState(STATUS_ACTIVE, 0);
            return;
        }
        long now = this.getWorld().getTotalWorldTime();
        int completed = 0;
        int budget = Math.min(tasks.size(), Config.tasksPerScan);
        boolean background = this.pendingTask != null || !this.backgroundTasks.isEmpty();
        if (background && (!this.scanDue || this.lastWasRegular)) {
            this.lastWasRegular = false;
            ConsumePolicy.Progress continuation = this.pendingProgress;
            ItemTask task;
            InventorySearch.Mode mode;
            boolean valid = true;
            if (this.pendingTask != null) {
                task = this.pendingTask;
                mode = this.pendingMode;
                valid = this.pendingStorage == storage && this.pendingTeam == team;
                this.cancelSearch();
            } else {
                var queued = this.backgroundTasks.pollFirstEntry();
                task = queued.getKey();
                mode = queued.getValue();
            }
            if (valid && ServerQuestFile.INSTANCE.getTask(task.id) == task) {
                this.lastScanTasks++;
                if (this.trySubmit(task, team, service, storage, now, mode, continuation)) {
                    completed++;
                }
            }
            if (this.pendingTask != null) {
                this.yields++;
            }
        } else {
            this.lastWasRegular = true;
            this.scanDue = false;
            // A broad filter never holds up the normal round robin, even when it takes many ticks to finish.
            while (this.lastScanTasks < budget && !this.payment.pending()) {
                if (this.taskCursor >= tasks.size()) {
                    this.taskCursor = 0;
                }
                ItemTask task = tasks.get(this.taskCursor++);
                this.lastScanTasks++;
                if (task != this.pendingTask &&
                    !this.backgroundTasks.containsKey(task) &&
                    this.trySubmit(task, team, service, storage, now, InventorySearch.Mode.FAST, null)) {
                    completed++;
                }
                if (this.lastCandidates >= Config.candidatesPerSlice || System.nanoTime() - this.deadline >= 0) {
                    if (this.lastScanTasks < budget) {
                        this.yields++;
                    }
                    break;
                }
            }
        }
        this.publishState(this.payment.pending() ? STATUS_REFUND : STATUS_ACTIVE, completed);
    }

    private void clearWork() {
        this.scanDue = false;
        this.backgroundTasks.clear();
        this.cancelSearch();
        this.search.clear();
        this.backgroundSearch.clear();
    }

    private void cancelSearch() {
        this.pendingTask = null;
        this.pendingMode = null;
        this.pendingTeam = null;
        this.pendingStorage = null;
        this.pendingProgress = null;
    }

    private boolean trySubmit(ItemTask task, QuestData team, IStorageService service, MEStorage storage, long now,
        InventorySearch.Mode mode, ConsumePolicy.Progress continuation
    ) {
        if (task.invalid || task.onlyFromCrafting.isTrue()) {
            return false;
        }
        Long cooldown = this.cooldowns.get(task.id);
        if (cooldown != null) {
            if (cooldown > now) {
                return false;
            }
            this.cooldowns.remove(task.id);
        }
        boolean consumes = task.canInsertItem();
        if (!ConsumePolicy.maySubmit(consumes, this.autoConsume)) {
            return false;
        }
        TaskData<?> data = team.taskData.get(task.id);
        long before = data == null ? 0L : data.progress;
        long goal = task.getMaxProgress();
        long needed = ConsumePolicy.requiredStock(consumes, goal, before);
        if (needed == 0 || (continuation != null && !continuation.matches(consumes, goal, before))) {
            return false;
        }
        boolean deferred = QuestEligibility.deferFullCheck(task);
        if (!QuestEligibility.canSearch(task, team, deferred)) {
            return false;
        }

        boolean regular = mode == InventorySearch.Mode.FAST;
        InventorySearch lookup = regular ? this.search : this.backgroundSearch;
        InventorySearch.Targets targets = TargetCache.get(task);
        if (regular && targets.filtered()) {
            this.backgroundTasks.put(task, InventorySearch.Mode.SLICED);
            return false;
        }
        // Read once per slice, lazily. Completed, locked and disabled tasks never cause AE to rebuild its cache.
        if (this.sliceInventory == null) {
            this.sliceInventory = service.getCachedInventory();
        }
        int limit = Config.candidatesPerSlice - this.lastCandidates;
        var matcher = new TaskMatchCache(task);
        if (continuation != null) {
            lookup.resume(this.sliceInventory, matcher, limit, this.deadline);
        } else {
            lookup.start(this.sliceInventory, targets, matcher, needed, limit, this.deadline, mode);
        }
        this.lastCandidates += lookup.checked();
        if (lookup.overflow()) {
            this.backgroundTasks.put(task, InventorySearch.Mode.SLICED);
            return false;
        }
        if (lookup.pending()) {
            this.pendingTask = task;
            this.pendingMode = mode;
            this.pendingTeam = team;
            this.pendingStorage = storage;
            this.pendingProgress = continuation == null
                ? new ConsumePolicy.Progress(consumes, goal, before)
                : continuation;
            return false;
        }
        if (!lookup.ready() || (deferred && !task.canStart(team))) {
            return false;
        }

        List<AEItemKey> keys = lookup.matched();
        SubmissionPlan plan = consumes ? this.payment.verify(keys, needed, storage, this.actionSource) : null;
        if (consumes ? plan == null : !this.payment.canExtract(keys, needed, storage, this.actionSource)) {
            // A visible but locked key may have hidden usable alternatives behind the early exit.
            if (mode != InventorySearch.Mode.ALL_MATCHES) {
                this.backgroundTasks.put(task, InventorySearch.Mode.ALL_MATCHES);
            }
            return false;
        }
        // FTB's getter creates missing task data without overwriting progress recorded since the lookup began.
        data = team.getTaskData(task);
        if (data == null ||
            data.task != task ||
            data.progress != before ||
            task.getMaxProgress() != goal ||
            task.invalid ||
            task.onlyFromCrafting.isTrue() ||
            task.canInsertItem() != consumes ||
            !ConsumePolicy.maySubmit(consumes, this.autoConsume) ||
            !task.canStart(team)) {
            return false;
        }
        try {
            if (consumes && !this.payment.take(keys, plan, storage, this.actionSource)) {
                return false;
            }
            try (SubmissionReceipt receipt = new SubmissionReceipt(data)) {
                try {
                    data.addProgress(goal - before);
                } finally {
                    // A synchronous auto-claim can reset progress, and a later callback can throw after success.
                    if (receipt.confirmed(goal)) {
                        this.payment.commit();
                        this.cooldowns.put(task.id, now + Config.repeatCooldownTicks);
                    }
                }
                return receipt.confirmed(goal);
            }
        } finally {
            if (this.payment.pending()) {
                this.refund(storage);
            }
        }
    }

    private void refund(MEStorage storage) {
        try {
            this.payment.refund(storage, this.actionSource, this.deadline);
        } finally {
            this.markDirty();
        }
    }

    public boolean hasPendingReturns() {
        return this.payment.pending();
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

    public boolean isOrbitPowered() {
        return this.orbitPowered;
    }

    /** The live cable and channel state can change between scans. Leave the GUI's scan result intact. */
    public byte getOrbitStatus() {
        return this.orbitPowered && this.payment.pending() ? STATUS_REFUND : this.orbitStatus;
    }

    public OrbitTheme getOrbitTheme() {
        return this.orbitTheme;
    }

    public OrbitTheme getDisplayedOrbitTheme() {
        return this.displayedOrbitTheme;
    }

    public void setOrbitTheme(OrbitTheme theme) {
        if (theme == null ||
            theme == this.orbitTheme ||
            this.world == null ||
            this.world.isRemote ||
            this.isInvalid()) {
            return;
        }
        this.orbitTheme = theme;
        this.updateDisplayedOrbitTheme();
        this.sync();
    }

    private void updateDisplayedOrbitTheme() {
        OrbitTheme displayed = this.orbitTheme.displayed(this.world == null ? 0L : this.world.getTotalWorldTime());
        if (displayed != this.displayedOrbitTheme) {
            this.displayedOrbitTheme = displayed;
            if (this.world != null && this.world.isRemote) {
                this.world.markBlockRangeForRenderUpdate(this.pos, this.pos);
            }
        }
    }

    public double getOrbitTime(float partialTicks) {
        return this.orbitClock == null ? 0.0 : this.orbitClock.time(partialTicks);
    }

    public double getEffectTime(float partialTicks) {
        return this.orbitClock == null ? 0.0 : this.orbitClock.effectTime(partialTicks);
    }

    public float getProjectionLevel(float partialTicks) {
        return this.orbitClock == null ? 0.0F : this.orbitClock.projectionLevel(partialTicks);
    }

    public float getWorkIntensity(float partialTicks) {
        return this.orbitClock == null ? 0.0F : this.orbitClock.intensity(partialTicks);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public AxisAlignedBB getRenderBoundingBox() {
        if (this.renderPos != this.pos) {
            this.renderBounds = new AxisAlignedBB(this.pos.add(-1, 0, -1), this.pos.add(2, 3, 2));
            this.renderPos = this.pos;
        }
        return this.renderBounds;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public double getMaxRenderDistanceSquared() {
        return 64.0 * 64.0;
    }

    private void publishState(byte newStatus, int completed) {
        if (newStatus != STATUS_ACTIVE) {
            this.clearWork();
        }
        if (completed > 0) {
            this.workSequence++;
        }
        if (this.status == newStatus && this.completedLastScan == completed) {
            if (completed > 0) {
                // Equal counts in consecutive successful scans still represent distinct bursts of work.
                this.notifyClient();
            }
            return;
        }
        this.status = newStatus;
        this.completedLastScan = completed;
        this.sync();
    }

    private void sync() {
        this.markDirty();
        this.notifyClient();
    }

    private void notifyClient() {
        World world = this.getWorld();
        if (world != null && !world.isRemote && !this.isInvalid() && world.isBlockLoaded(this.pos, false)) {
            IBlockState state = world.getBlockState(this.pos);
            world.notifyBlockUpdate(this.pos, state, state, 3);
        }
    }

    @Override
    public void onMainNodeStateChanged(IGridNodeListener.State reason) {
        this.updateOrbitPower();
    }

    private void updateOrbitPower() {
        if (this.world == null || this.world.isRemote || this.isInvalid()) {
            return;
        }
        // AE2 gives even an isolated node a singleton grid. Only a connected node can light the projector.
        var node = this.mainNode.getNode();
        boolean connected = node != null && !node.getConnections().isEmpty();
        boolean powered = connected && node.isPowered();
        byte link = STATUS_NO_GRID;
        if (connected) {
            link = powered && node.meetsChannelRequirements() ? STATUS_ACTIVE : STATUS_NO_CHANNEL;
        }
        if (this.orbitPowered != powered || this.orbitStatus != link) {
            this.orbitPowered = powered;
            this.orbitStatus = link;
            this.notifyClient();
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
        this.updateOrbitPower();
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
        this.detach();
    }

    @Override
    public void invalidate() {
        super.invalidate();
        this.detach();
    }

    private void detach() {
        if (this.world != null && !this.world.isRemote) {
            ScanQueue.cancel(this);
            LOADED.remove(this);
            this.clearWork();
            GridOwner.release(this.mainNode.getGrid(), this);
        }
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

    public int getLastCandidates() {
        return this.lastCandidates;
    }

    public long getYields() {
        return this.yields;
    }

    public UUID getOwnerId() {
        return this.ownerId;
    }

    /**
     * Clears the scan timings and the candidate counters, so a fresh measurement can be taken.
     */
    public void resetStats() {
        this.lastScanNanos = 0L;
        this.totalScanNanos = 0L;
        this.peakScanNanos = 0L;
        this.totalScans = 0L;
        this.lastScanTasks = 0;
        this.lastCandidates = 0;
        this.yields = 0;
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
        this.payment.read(compound);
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
        this.orbitTheme = readOrbitTheme(compound);
        this.updateDisplayedOrbitTheme();
        this.status = compound.getByte(TAG_STATUS);
        this.completedLastScan = compound.getInteger(TAG_COMPLETED);
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound compound) {
        super.writeToNBT(compound);
        this.mainNode.saveToNBT(compound);
        this.payment.write(compound);
        if (this.ownerId != null) {
            compound.setString(TAG_OWNER, this.ownerId.toString());
        }
        this.writeGuiState(compound);
        return compound;
    }

    private void writeGuiState(NBTTagCompound compound) {
        compound.setBoolean(TAG_AUTO_CONSUME, this.autoConsume);
        compound.setByte(TAG_ORBIT_THEME, (byte) this.orbitTheme.id());
        compound.setByte(TAG_STATUS, this.status);
        compound.setInteger(TAG_COMPLETED, this.completedLastScan);
    }

    private static OrbitTheme readOrbitTheme(NBTTagCompound compound) {
        if (compound.hasKey(TAG_ORBIT_THEME, Constants.NBT.TAG_BYTE)) {
            OrbitTheme theme = OrbitTheme.fromId(compound.getByte(TAG_ORBIT_THEME));
            if (theme != null) {
                return theme;
            }
        }
        return OrbitTheme.NEBULA;
    }

    @Override
    public NBTTagCompound getUpdateTag() {
        // Only public GUI and animation state belongs in the chunk packet. Never send the refund inventory.
        NBTTagCompound compound = super.writeToNBT(new NBTTagCompound());
        this.writeGuiState(compound);
        compound.setBoolean(TAG_POWERED, this.orbitPowered);
        compound.setByte(TAG_ORBIT_STATUS, this.getOrbitStatus());
        compound.setInteger(TAG_WORK_SEQUENCE, this.workSequence);
        return compound;
    }

    @Override
    public void handleUpdateTag(NBTTagCompound tag) {
        super.readFromNBT(tag);
        this.applyClientState(tag, true);
    }

    @Override
    public SPacketUpdateTileEntity getUpdatePacket() {
        return new SPacketUpdateTileEntity(this.pos, 3, this.getUpdateTag());
    }

    @Override
    public void onDataPacket(NetworkManager net, SPacketUpdateTileEntity pkt) {
        this.applyClientState(pkt.getNbtCompound(), false);
    }

    private void applyClientState(NBTTagCompound compound, boolean initial) {
        if (compound.hasKey(TAG_AUTO_CONSUME)) {
            this.autoConsume = compound.getBoolean(TAG_AUTO_CONSUME);
        }
        this.orbitTheme = readOrbitTheme(compound);
        this.updateDisplayedOrbitTheme();
        this.status = compound.getByte(TAG_STATUS);
        this.completedLastScan = compound.getInteger(TAG_COMPLETED);
        this.orbitPowered = compound.getBoolean(TAG_POWERED);
        this.orbitStatus = compound.hasKey(TAG_ORBIT_STATUS) ? compound.getByte(TAG_ORBIT_STATUS) : this.status;
        this.workSequence = compound.getInteger(TAG_WORK_SEQUENCE);
        if (initial) {
            this.orbitClock = new OrbitClock(this.orbitPowered, this.workSequence);
            return;
        }
        if (this.orbitClock == null) {
            this.orbitClock = new OrbitClock(false, 0);
        }
        this.orbitClock.update(this.orbitPowered, this.workSequence);
    }

}
