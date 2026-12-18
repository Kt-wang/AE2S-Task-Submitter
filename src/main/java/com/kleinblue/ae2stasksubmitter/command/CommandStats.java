/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.command;

import com.kleinblue.ae2stasksubmitter.Config;
import com.kleinblue.ae2stasksubmitter.block.ScanQueue;
import com.kleinblue.ae2stasksubmitter.block.TileTaskSubmitter;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Prints what the task submitters are doing and how much a scan costs, so a server with many teams can be measured while
 * it runs instead of guessed at.
 *
 * <p>
 * Times include the complete server-thread slice, including synchronous AE2 simulations and extractions.
 */
public class CommandStats extends CommandBase {

    private static final int LIST_LIMIT = 10;

    private static String describe(MinecraftServer server, TileTaskSubmitter machine, int index) {
        World world = machine.getWorld();
        int dimension = world == null ? 0 : world.provider.getDimension();
        BlockPos pos = machine.getPos();
        return String.format(Locale.ROOT,
            "[%d] dim %d @ %d,%d,%d %s | last %.3f ms | avg %.3f ms | peak %.3f ms | tasks %d | candidates %d | " +
                "yields %d | scans %d | owner %s",
            index, dimension, pos.getX(), pos.getY(), pos.getZ(), statusName(machine.getStatus()),
            machine.getLastScanNanos() / 1e6, machine.getAverageScanNanos() / 1e6, machine.getPeakScanNanos() / 1e6,
            machine.getLastScanTasks(), machine.getLastCandidates(), machine.getYields(), machine.getTotalScans(),
            ownerName(server, machine.getOwnerId())
        );
    }

    private static String statusName(byte status) {
        switch (status) {
            case TileTaskSubmitter.STATUS_ACTIVE -> {
                return "active";
            }
            case TileTaskSubmitter.STATUS_NO_CHANNEL -> {
                return "no-channel";
            }
            case TileTaskSubmitter.STATUS_NO_TEAM -> {
                return "no-team";
            }
            case TileTaskSubmitter.STATUS_DUPLICATE -> {
                return "duplicate";
            }
            case TileTaskSubmitter.STATUS_REFUND -> {
                return "returning-items";
            }
            case TileTaskSubmitter.STATUS_ERROR -> {
                return "error";
            }
            default -> {
                return "no-grid";
            }
        }
    }

    private static String ownerName(MinecraftServer server, UUID ownerId) {
        if (ownerId == null) {
            return "none";
        }
        EntityPlayerMP player = server.getPlayerList().getPlayerByUUID(ownerId);
        if (player != null) {
            return player.getName();
        }
        return ownerId.toString().substring(0, 8);
    }

    @Override
    public String getName() {
        return "ae2sts";
    }

    @Override
    public String getUsage(ICommandSender sender) {
        return "/ae2sts stats [all] | /ae2sts reset";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 2;
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        List<TileTaskSubmitter> machines = TileTaskSubmitter.loaded();
        String mode = args.length == 0 ? "stats" : args[0].toLowerCase(Locale.ROOT);

        if ("reset".equals(mode)) {
            ScanQueue.resetStats();
            for (TileTaskSubmitter machine : machines) {
                machine.resetStats();
            }
            this.reply(sender, TextFormatting.GREEN, "Cleared the stats of " + machines.size() + " submitter(s).");
            return;
        }
        boolean everything = "all".equals(mode) ||
            ("stats".equals(mode) && args.length > 1 && "all".equalsIgnoreCase(args[1]));
        if (!everything && !"stats".equals(mode)) {
            throw new CommandException(this.getUsage(sender));
        }
        if (machines.isEmpty()) {
            this.reply(sender, TextFormatting.YELLOW, "No task submitter is loaded.");
            return;
        }

        long worst = 0L;
        long sumAverage = 0L;
        long candidates = 0L;
        int working = 0;
        for (TileTaskSubmitter machine : machines) {
            worst = Math.max(worst, machine.getPeakScanNanos());
            sumAverage += machine.getAverageScanNanos();
            candidates += machine.getLastCandidates();
            if (machine.getStatus() == TileTaskSubmitter.STATUS_ACTIVE) {
                working++;
            }
        }
        this.reply(sender, TextFormatting.DARK_AQUA,
            String.format(Locale.ROOT,
                "%d submitter(s) loaded, %d working | scan avg %.3f ms, worst %.3f ms | last %d candidates",
                machines.size(), working, sumAverage / 1e6 / machines.size(), worst / 1e6, candidates
            )
        );

        this.reply(sender, TextFormatting.DARK_AQUA,
            String.format(Locale.ROOT,
                "All dimensions | tick peak %.3f ms | budget %.3f ms | over budget %d ticks | queued %d | peak backlog %d",
                ScanQueue.peakTickNanos() / 1e6, Config.serverBudgetMicros / 1000.0, ScanQueue.overBudgetTicks(),
                ScanQueue.waiting(), ScanQueue.peakBacklog()
            )
        );
        List<TileTaskSubmitter> sorted = new ArrayList<>(machines);
        sorted.sort(Comparator.comparingLong((TileTaskSubmitter machine) -> machine.getPeakScanNanos()).reversed());
        int limit = everything ? sorted.size() : Math.min(LIST_LIMIT, sorted.size());
        for (int i = 0; i < limit; i++) {
            this.reply(sender, TextFormatting.GRAY, describe(server, sorted.get(i), i + 1));
        }
        if (limit < sorted.size()) {
            this.reply(sender, TextFormatting.DARK_GRAY, "Showing the " + limit + " slowest; use /ae2sts stats all.");
        }
    }

    private void reply(ICommandSender sender, TextFormatting color, String text) {
        TextComponentString message = new TextComponentString(text);
        message.getStyle().setColor(color);
        sender.sendMessage(message);
    }

}
