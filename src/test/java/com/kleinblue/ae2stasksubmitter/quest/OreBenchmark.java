/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.quest;

import ae2.api.stacks.AEItemKey;
import ae2.api.stacks.KeyCounter;
import com.feed_the_beast.ftbquests.quest.Quest;
import com.feed_the_beast.ftbquests.quest.task.ItemTask;
import com.kleinblue.ae2stasksubmitter.storage.InventorySearch;
import com.latmod.mods.itemfilters.api.ItemFiltersAPI;
import com.latmod.mods.itemfilters.filters.OreDictionaryFilter;
import com.latmod.mods.itemfilters.item.ItemFilter;

import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Compares complete searches with the same 512-candidate slice size and real FTB predicate on both paths. */
public final class OreBenchmark {

    private static final int KEYS = 50000;
    private static final int WRONG_VARIANTS = 256;
    private static final int AMOUNT = 2000;
    private static final int SLICE = 512;
    private static final int SAMPLES = 101;

    private final KeyCounter inventory = KeyCounter.saturating();
    private final InventorySearch lookup = new InventorySearch();
    private final InventorySearch.Targets full = InventorySearch.Targets.of(List.of(), true);
    private final ItemTask task = new ItemTask(new Quest(null));

    private OreBenchmark() {
        ItemStack stack = new ItemStack(new ItemFilter());
        OreDictionaryFilter filter = new OreDictionaryFilter();
        filter.setValue("gemLapis");
        ((ItemFilter.ItemFilterData) ItemFiltersAPI.getFilter(stack)).filter = filter;
        this.task.items.add(stack);
        this.task.count = AMOUNT;
    }

    public static void run() {
        Bootstrap.register();
        new OreBenchmark().compare();
    }

    private static AEItemKey variant(Item item, int meta, int index) {
        ItemStack stack = new ItemStack(item, 1, meta);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("variant", index);
        stack.setTagCompound(tag);
        return AEItemKey.of(stack);
    }

    private void compare() {
        Item[] others = {
            Items.APPLE,
            Items.ARROW,
            Items.STICK,
            Items.PAPER,
            Items.BRICK,
            Items.COAL,
            Items.CLAY_BALL,
            Items.EMERALD,
            Items.DIAMOND,
            Items.REDSTONE
        };
        for (int i = 0; i < WRONG_VARIANTS; i++) {
            this.inventory.add(variant(Items.DYE, 2, i), AMOUNT);
        }
        for (int i = WRONG_VARIANTS; i < KEYS; i++) {
            this.inventory.add(variant(others[i % others.length], 0, i), AMOUNT);
        }
        this.measure(null);
        // Keep the total number of keys and all 256 wrong metadata variants unchanged.
        this.inventory.remove(variant(others[(KEYS - 1) % others.length], 0, KEYS - 1));
        AEItemKey lapis = variant(Items.DYE, 4, KEYS - 1);
        this.inventory.add(lapis, AMOUNT);
        this.measure(lapis);
    }

    private void measure(AEItemKey expected) {
        long[][] times = new long[2][SAMPLES];
        Counts[] counts = new Counts[2];
        for (int i = -60; i < SAMPLES; i++) {
            // Alternate which implementation runs first to reduce the effect of warm caches.
            for (int pass = 0; pass < 2; pass++) {
                int path = (i + pass) & 1;
                long start = System.nanoTime();
                Counts result = this.query(path == 1);
                long elapsed = System.nanoTime() - start;
                if (expected == null) {
                    if (this.lookup.ready() ||
                        !this.lookup.matched().isEmpty() ||
                        result.checked() != (path == 1 ? WRONG_VARIANTS : KEYS)) {
                        throw new AssertionError("Unexpected gemLapis miss result " + result);
                    }
                } else if (!this.lookup.ready() || !this.lookup.matched().equals(List.of(expected))) {
                    throw new AssertionError("Failed to find the tagged gemLapis");
                }
                if (i >= 0) {
                    times[path][i] = elapsed;
                    counts[path] = result;
                }
            }
        }
        for (int path = 0; path < 2; path++) {
            Arrays.sort(times[path]);
            System.out.printf(Locale.ROOT,
                "gemLapis %s %s (%d keys x %d) | checked %d | slices %d | median %.4f ms | p95 %.4f ms%n",
                expected == null ? "miss" : "NBT hit", path == 0 ? "full" : "grouped", KEYS, AMOUNT,
                counts[path].checked(), counts[path].slices(), times[path][SAMPLES / 2] / 1e6, times[path][95] / 1e6
            );
        }
    }

    private Counts query(boolean grouped) {
        InventorySearch.Targets targets = grouped ? TargetCache.get(this.task) : this.full;
        this.lookup.start(this.inventory, targets, new TaskMatchCache(this.task), this.task.count, SLICE, Long.MAX_VALUE
        );
        int checked = this.lookup.checked();
        int slices = 1;
        while (this.lookup.pending()) {
            this.lookup.resume(this.inventory, new TaskMatchCache(this.task), SLICE, Long.MAX_VALUE);
            checked += this.lookup.checked();
            slices++;
        }
        return new Counts(checked, slices);
    }

    private record Counts(int checked, int slices) { }

}
