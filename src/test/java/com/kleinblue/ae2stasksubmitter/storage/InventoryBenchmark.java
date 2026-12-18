/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.storage;

import ae2.api.config.Actionable;
import ae2.api.networking.security.IActionSource;
import ae2.api.stacks.AEItemKey;
import ae2.api.stacks.AEKey;
import ae2.api.stacks.KeyCounter;
import ae2.api.storage.MEStorageChangeListener;
import ae2.api.storage.MEStorageMonitor;
import ae2.me.service.StorageService;
import com.feed_the_beast.ftbquests.quest.Quest;
import com.feed_the_beast.ftbquests.quest.task.ItemTask;
import com.kleinblue.ae2stasksubmitter.quest.EligibilityBenchmark;
import com.kleinblue.ae2stasksubmitter.quest.OreBenchmark;
import com.kleinblue.ae2stasksubmitter.quest.TargetCache;
import com.kleinblue.ae2stasksubmitter.quest.TaskMatchCache;
import com.latmod.mods.itemfilters.filters.NBTMatchingMode;

import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.text.ITextComponent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.IntSupplier;

/** Manual benchmark of the read path only. No quest writes, player sync, world ticks, or real storage cells. */
public final class InventoryBenchmark {

    private static final int TASKS = 256;

    private final StorageService storage = new StorageService(null);
    private final NetworkPayment payment = new NetworkPayment();
    private final InventorySearch lookup = new InventorySearch();
    private final List<ItemTask> tasks;

    private InventoryBenchmark(KeyCounter inventory, List<ItemTask> tasks) {
        this.tasks = tasks;
        this.storage.addGlobalStorageProvider(mounts -> {
            for (int i = 0; i < 15; i++) {
                mounts.mount(new ReadOnlyStore(new KeyCounter()));
            }
            mounts.mount(new ReadOnlyStore(inventory));
        });
        this.storage.getCachedInventory();
    }

    private static Scenario networks(int grids, int types, long amount, long needed) {
        KeyCounter inventory = KeyCounter.saturating();
        List<ItemTask> tasks = new ArrayList<>();
        Quest quest = new Quest(null);
        for (int i = 0; i < types; i++) {
            Item item = new Item();
            inventory.add(AEItemKey.of(item), amount);
            if (i < TASKS) {
                ItemTask task = new ItemTask(quest);
                task.items.add(new ItemStack(item));
                task.count = needed;
                tasks.add(task);
            }
        }
        // Separate AE2 services and caches, with one immutable fixture and the same quest book across grids.
        List<InventoryBenchmark> networks = new ArrayList<>();
        for (int i = 0; i < grids; i++) {
            networks.add(new InventoryBenchmark(inventory, tasks));
        }
        String scenario = grids + " grids x " + types + " keys x " + amount + " per key, request " + needed;
        return new Scenario(scenario, TASKS * grids, () -> {
            int found = 0;
            for (InventoryBenchmark network : networks) {
                found += network.batch();
            }
            return found;
        });
    }

    private static void measure(Scenario... scenarios) {
        long[][] times = new long[scenarios.length][101];
        for (int round = -60; round < 101; round++) {
            // Rotate which quantity is measured first so a cold JVM does not favor the largest inventory.
            for (int i = 0; i < scenarios.length; i++) {
                int index = Math.floorMod(round + i, scenarios.length);
                Scenario sample = scenarios[index];
                long start = System.nanoTime();
                int result = sample.operation().getAsInt();
                long elapsed = System.nanoTime() - start;
                if (result != sample.expected()) {
                    throw new AssertionError(sample.name() + " got " + result + " matches");
                }
                if (round >= 0) {
                    times[index][round] = elapsed;
                }
            }
        }
        for (int i = 0; i < scenarios.length; i++) {
            Arrays.sort(times[i]);
            System.out.printf(Locale.ROOT, "%s | median %.4f ms | p95 %.4f ms%n", scenarios[i].name(),
                times[i][50] / 1e6, times[i][95] / 1e6
            );
        }
    }

    public static void main(String[] args) {
        Bootstrap.register();
        EligibilityBenchmark.run();
        OreBenchmark.run();
        nbt(1024);
        nbt(8192);
        measure(networks(1, 50000, 200, 64), networks(1, 50000, 2000, 64),
            networks(1, 50000, 100_000_000L, 100_000_000L)
        );
        measure(networks(20, 50000, 2000, 64));
    }

    private static void nbt(int count) {
        TaskMatchCache.clear();
        ItemTask task = new ItemTask(new Quest(null));
        task.nbtMode = NBTMatchingMode.CONTAIN;
        task.items.add(taggedBook(0));
        List<AEItemKey> keys = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            keys.add(AEItemKey.of(taggedBook(i)));
        }
        Scenario[] cases = new Scenario[2];
        for (boolean cached : new boolean[] { false, true }) {
            cases[cached ? 1 : 0] = new Scenario(count + " NBT decisions, cached=" + cached, 1, () -> {
                int matches = 0;
                for (int start = 0; start < count; start += 512) {
                    TaskMatchCache matcher = cached ? new TaskMatchCache(task) : null;
                    for (int i = start; i < Math.min(count, start + 512); i++) {
                        AEItemKey key = keys.get(i);
                        if (cached ? matcher.test(key) : task.test(key.getReadOnlyStack())) {
                            matches++;
                        }
                    }
                }
                return matches;
            });
        }
        measure(cases);
    }

    private static ItemStack taggedBook(int variant) {
        ItemStack stack = new ItemStack(Items.BOOK);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("variant", variant);
        stack.setTagCompound(tag);
        return stack;
    }

    private int batch() {
        int found = 0;
        KeyCounter inventory = this.storage.getCachedInventory();
        for (ItemTask task : this.tasks) {
            this.lookup.start(inventory, TargetCache.get(task), new TaskMatchCache(task), task.count, 512,
                Long.MAX_VALUE, InventorySearch.Mode.FAST
            );
            if (this.lookup.ready() &&
                this.payment.canExtract(this.lookup.matched(), task.count, this.storage.getInventory(), null)) {
                found++;
            }
        }
        return found;
    }

    private record Scenario(String name, int expected, IntSupplier operation) { }

    /** Static stores never publish changes. Mount the inventory after 15 empty stores. */
    private record ReadOnlyStore(KeyCounter contents) implements MEStorageMonitor {

        @Override
        public void addListener(MEStorageChangeListener listener, Object token) { }

        @Override
        public void removeListener(MEStorageChangeListener listener) { }

        @Override
        public void getAvailableStacks(KeyCounter out) {
            out.addAll(this.contents);
        }

        @Override
        public ITextComponent getDescription() {
            return null;
        }

        @Override
        public long extract(AEKey key, long amount, Actionable mode, IActionSource source) {
            if (mode != Actionable.SIMULATE) {
                throw new AssertionError("Detection attempted to extract items");
            }
            return Math.min(amount, this.contents.get(key));
        }

    }

}
