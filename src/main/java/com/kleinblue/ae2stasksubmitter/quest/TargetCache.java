/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.quest;

import ae2.api.stacks.AEItemKey;
import com.feed_the_beast.ftbquests.quest.task.ItemTask;
import com.latmod.mods.itemfilters.api.ItemFiltersAPI;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Works out once what one task can be paid with, so a scan never has to expand the task again.
 *
 * <p>
 * A task entry is either a plain stack or an ItemFilters filter, and a filter has to be expanded before anything can be
 * looked up in the network. Expansion is cached per task for a few minutes, which keeps the cost off the scan loop.
 *
 * <p>
 * A filter that matches a large share of the pack is reported as {@link Targets#isWide() wide}; such a task cannot be
 * served by a handful of lookups, so the submitter walks the item index for it instead.
 */
public final class TargetCache {

    private static final long TTL_MS = 300000L;
    private static final int WIDE_THRESHOLD = 2048;

    private static final Map<ItemTask, Targets> CACHE = new WeakHashMap<>();

    private TargetCache() { }

    /**
     * Returns the resolved targets of a task, building them when they are missing or stale.
     *
     * @param task the task to resolve
     * @return the immutable targets of that task
     */
    public static synchronized Targets get(ItemTask task) {
        long now = System.currentTimeMillis();
        Targets targets = CACHE.get(task);
        if (targets == null || now - targets.builtAt >= TTL_MS) {
            targets = build(task, now);
            CACHE.put(task, targets);
        }
        return targets;
    }

    private static Targets build(ItemTask task, long now) {
        List<ItemStack> valid = new ArrayList<>();
        for (ItemStack entry : task.items) {
            ItemFiltersAPI.getValidItems(entry, valid);
        }
        Set<Item> items = new LinkedHashSet<>();
        Set<AEItemKey> exact = new LinkedHashSet<>();
        boolean wide = false;
        for (ItemStack stack : valid) {
            if (stack.isEmpty() || stack.getItem() == null) {
                continue;
            }
            items.add(stack.getItem());
            AEItemKey key = AEItemKey.of(stack);
            if (key != null) {
                exact.add(key);
            }
            if (items.size() > WIDE_THRESHOLD) {
                wide = true;
                break;
            }
        }
        List<Item> itemList = wide ? new ArrayList<>() : new ArrayList<>(items);
        List<AEItemKey> exactList = wide ? new ArrayList<>() : new ArrayList<>(exact);
        return new Targets(itemList, exactList, wide, now);
    }

    /**
     * The resolved targets of one task.
     */
    public static final class Targets {

        private final List<Item> items;
        private final List<AEItemKey> exact;
        private final boolean wide;
        private final long builtAt;

        private Targets(List<Item> items, List<AEItemKey> exact, boolean wide, long builtAt) {
            this.items = items;
            this.exact = exact;
            this.wide = wide;
            this.builtAt = builtAt;
        }

        /**
         * Returns the item types the task accepts.
         *
         * @return the accepted item types, empty for a wide target
         */
        public List<Item> items() {
            return this.items;
        }

        /**
         * Returns the exact stacks the task asks for.
         *
         * @return the exact stacks, empty for a wide target
         */
        public List<AEItemKey> exact() {
            return this.exact;
        }

        /**
         * Tells whether the task accepts so many item types that its targets were dropped.
         *
         * @return {@code true} when the submitter has to walk the whole item index for this task
         */
        public boolean isWide() {
            return this.wide;
        }

    }

}
