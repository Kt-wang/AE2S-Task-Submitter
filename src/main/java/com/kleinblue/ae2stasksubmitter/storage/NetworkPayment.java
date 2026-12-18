/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.storage;

import ae2.api.config.Actionable;
import ae2.api.networking.security.IActionSource;
import ae2.api.stacks.AEItemKey;
import ae2.api.storage.MEStorage;
import com.kleinblue.ae2stasksubmitter.quest.SubmissionPlan;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * A submitted payment is held until FTB confirms the progress change. Unreturned entries survive chunk saves.
 * The real store, including its access filters, is authoritative for detection as well as extraction.
 */
public final class NetworkPayment {

    private static final String RETURNS = "PendingReturns";

    private final Deque<Entry> held = new ArrayDeque<>();

    private long[] amounts = new long[0];

    private static int simulate(List<AEItemKey> keys, long needed, MEStorage storage, IActionSource source,
        long[] amounts
    ) {
        long remaining = needed;
        int used = 0;
        while (remaining > 0 && used < keys.size()) {
            long found = storage.extract(keys.get(used), remaining, Actionable.SIMULATE, source);
            long count = Math.clamp(found, 0L, remaining);
            if (amounts != null) {
                amounts[used] = count;
            }
            used++;
            remaining -= count;
        }
        return remaining == 0 ? used : 0;
    }

    /**
     * Detection never needs an extraction plan. Even a hundred million items in one key use one simulation.
     *
     * @param keys unique matching keys
     * @param needed full target amount
     * @param storage live AE2 network
     * @param source submitting machine
     */
    public boolean canExtract(List<AEItemKey> keys, long needed, MEStorage storage, IActionSource source) {
        return simulate(keys, needed, storage, source, null) > 0;
    }

    /**
     * Build a plan only for a consuming task. A fresh simulation avoids double counting synchronous cache updates.
     *
     * @param keys unique matching keys
     * @param needed unpaid balance
     * @param storage live AE2 network
     * @param source submitting machine
     */
    public SubmissionPlan verify(List<AEItemKey> keys, long needed, MEStorage storage, IActionSource source) {
        if (this.amounts.length < keys.size()) {
            this.amounts = new long[keys.size()];
        }
        int used = simulate(keys, needed, storage, source, this.amounts);
        return used > 0 ? SubmissionPlan.plan(needed, this.amounts, null, used) : null;
    }

    public boolean take(List<AEItemKey> keys, SubmissionPlan plan, MEStorage storage, IActionSource source) {
        if (!this.held.isEmpty()) {
            throw new IllegalStateException("Another payment is still held");
        }
        for (int i = 0; i < plan.size(); i++) {
            long amount = plan.take(i);
            if (amount == 0) {
                continue;
            }
            AEItemKey key = keys.get(i);
            long extracted = storage.extract(key, amount, Actionable.MODULATE, source);
            if (extracted > 0) {
                this.held.addLast(new Entry(key, null, extracted));
            }
            if (extracted != amount) {
                return false;
            }
        }
        return true;
    }

    public void commit() {
        this.held.clear();
    }

    public boolean pending() {
        return !this.held.isEmpty();
    }

    /**
     * At most one pass per retry. An exception leaves the unconfirmed entry and all following entries in the queue.
     *
     * @param storage destination network
     * @param source submitting machine
     * @param deadline soft limit in System.nanoTime units
     */
    public void refund(MEStorage storage, IActionSource source, long deadline) {
        int left = this.held.size();
        while (left-- > 0) {
            Entry entry = this.held.getFirst();
            AEItemKey key = entry.key != null ? entry.key : AEItemKey.fromTag(entry.tag);
            if (key != null) {
                long amount = entry.amount;
                long returned = storage.insert(key, amount, Actionable.MODULATE, source);
                entry.amount -= Math.clamp(returned, 0L, amount);
            }
            this.held.removeFirst();
            if (entry.amount > 0) {
                this.held.addLast(entry);
            }
            if (System.nanoTime() - deadline >= 0) {
                break;
            }
        }
    }

    public void write(NBTTagCompound tag) {
        if (!this.pending()) {
            tag.removeTag(RETURNS);
            return;
        }
        NBTTagList list = new NBTTagList();
        for (Entry entry : this.held) {
            NBTTagCompound item = new NBTTagCompound();
            item.setTag("Stack", entry.key != null ? entry.key.toTag() : entry.tag.copy());
            item.setLong("Amount", entry.amount);
            list.appendTag(item);
        }
        tag.setTag(RETURNS, list);
    }

    public void read(NBTTagCompound tag) {
        this.held.clear();
        NBTTagList list = tag.getTagList(RETURNS, 10);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound item = list.getCompoundTagAt(i);
            long amount = item.getLong("Amount");
            if (amount > 0) {
                this.held.addLast(new Entry(null, item.getCompoundTag("Stack").copy(), amount));
            }
        }
    }

    private static final class Entry {

        private final AEItemKey key;
        private final NBTTagCompound tag;

        private long amount;

        private Entry(AEItemKey key, NBTTagCompound tag, long amount) {
            this.key = key;
            this.tag = tag;
            this.amount = amount;
        }

    }

}
