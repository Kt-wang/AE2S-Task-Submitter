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
import java.util.Collections;
import java.util.HashSet;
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

    private static Required required;
    private static List<ItemTask> requiredSource;

    private TargetCache() { }

    /**
     * Returns the item types the whole quest book asks for.
     *
     * <p>
     * Every submitter indexes its own network, so on a server with one machine per team the index would otherwise hold
     * every stack of every island. Only the item types a task can actually ask for are worth keeping, and that set is
     * shared, so the memory of an index follows the quest book instead of the disks.
     *
     * <p>
     * A task entry that is an ItemFilters filter can match items it does not name, so a single filter makes this report
     * {@link Required#isEverything() everything} and callers keep the whole index.
     *
     * @return the item types the quest book needs
     */
    public static synchronized Required required() {
        List<ItemTask> tasks = QuestTaskCache.get();
        long now = System.currentTimeMillis();
        if (required != null && requiredSource == tasks && now - required.builtAt < TTL_MS) {
            return required;
        }
        Set<Item> items = new HashSet<>();
        boolean everything = false;
        for (ItemTask task : tasks) {
            for (ItemStack entry : task.items) {
                if (entry.isEmpty()) {
                    continue;
                }
                if (ItemFiltersAPI.isFilter(entry)) {
                    everything = true;
                    break;
                }
                if (entry.getItem() != null) {
                    items.add(entry.getItem());
                }
            }
            if (everything) {
                break;
            }
        }
        required = new Required(everything ? Collections.emptySet() : items, everything, now);
        requiredSource = tasks;
        return required;
    }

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
     * The item types the quest book asks for.
     */
    public static final class Required {

        private final Set<Item> items;
        private final boolean everything;
        private final long builtAt;

        private Required(Set<Item> items, boolean everything, long builtAt) {
            this.items = items;
            this.everything = everything;
            this.builtAt = builtAt;
        }

        /**
         * Returns the item types a task names directly.
         *
         * @return the needed item types, empty when filters are involved
         */
        public Set<Item> items() {
            return this.items;
        }

        /**
         * Tells whether the quest book uses filters, in which case every item type has to be indexed.
         *
         * @return {@code true} when the index cannot be restricted
         */
        public boolean isEverything() {
            return this.everything;
        }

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
