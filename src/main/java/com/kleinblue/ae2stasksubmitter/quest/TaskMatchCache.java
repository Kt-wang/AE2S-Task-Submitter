/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.quest;

import ae2.api.stacks.AEItemKey;
import com.feed_the_beast.ftbquests.quest.task.ItemTask;
import com.latmod.mods.itemfilters.api.ItemFiltersAPI;
import com.latmod.mods.itemfilters.filters.NBTMatchingMode;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.oredict.OreDictionary;

import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

/** Server-thread memoization of FTB's decision for the same immutable AE2 key. Never stores inventory counts. */
public final class TaskMatchCache implements Predicate<AEItemKey> {

    static final int CAPACITY = 4096;
    private static final int WAYS = 4;
    private static final int MAX_TASKS = 1024;
    private static final Entry[] ENTRIES = new Entry[CAPACITY];
    private static final Map<ItemTask, Rule> RULES = new IdentityHashMap<>();

    private final ItemTask task;

    private boolean prepared;
    private Rule rule;

    /**
     * Start a fresh matcher for this slice. Only the shared bounded result table survives between slices.
     *
     * @param task task being evaluated in this server tick
     */
    public TaskMatchCache(ItemTask task) {
        this.task = task;
    }

    public static void clear() {
        RULES.clear();
        Arrays.fill(ENTRIES, null);
    }

    private static Rule prepare(ItemTask task) {
        Rule rule = RULES.get(task);
        if (rule == null && RULES.size() < MAX_TASKS && !RULES.containsKey(task)) {
            rule = Rule.of(task);
            RULES.put(task, rule);
        }
        return rule != null && rule.current(task) && !ItemFiltersAPI.isFilter(rule.target) ? rule : null;
    }

    private static boolean lookup(ItemTask task, AEItemKey key, Rule rule) {
        int hash = System.identityHashCode(key) ^ System.identityHashCode(task);
        int start = (hash & (CAPACITY / WAYS - 1)) * WAYS;
        int free = -1;
        for (int i = start; i < start + WAYS; i++) {
            Entry entry = ENTRIES[i];
            if (entry == null) {
                free = i;
                break;
            }
            if (entry.rule == rule && entry.refersTo(key)) {
                return entry.accepted;
            }
            if (entry.refersTo(null)) {
                free = i;
            }
        }
        boolean accepted = task.test(key.getReadOnlyStack());
        // Preserve hot entries on large scans. Full buckets cost no allocations until a key is reclaimed.
        if (free >= 0) {
            ENTRIES[free] = new Entry(key, rule, accepted);
        }
        return accepted;
    }

    @Override
    public boolean test(AEItemKey key) {
        ItemTask task = this.task;
        ItemStack stack = key.getReadOnlyStack();
        if (stack.isEmpty()) {
            return false;
        }
        if (!key.hasTagCompound() || task.getClass() != ItemTask.class || task.items.size() != 1) {
            return task.test(stack);
        }
        // Check the target's snapshot once per slice, never once per variant of a deep NBT tree.
        if (!this.prepared) {
            this.rule = prepare(task);
            this.prepared = true;
        }
        Rule rule = this.rule;
        if (rule == null || !key.is(rule.target.getItem()) || !stack.areCapsCompatible(ItemStack.EMPTY)) {
            return task.test(stack);
        }
        if (!task.ignoreDamage && rule.metadata != OreDictionary.WILDCARD_VALUE) {
            int metadata = stack.getMetadata();
            if (metadata != rule.metadata && metadata != OreDictionary.WILDCARD_VALUE) {
                return false;
            }
        }
        return lookup(task, key, rule);
    }

    private static final class Entry extends WeakReference<AEItemKey> {

        private final Rule rule;
        private final boolean accepted;

        private Entry(AEItemKey key, Rule rule, boolean accepted) {
            super(key);
            this.rule = rule;
            this.accepted = accepted;
        }

    }

    /** Each eligible task has its own rule identity, even when two targets are identical. */
    private record Rule(ItemStack target,
        int metadata,
        boolean ignoreDamage,
        NBTMatchingMode mode,
        NBTTagCompound tag
    ) {

        private static Rule of(ItemTask task) {
            ItemStack target = task.items.get(0);
            // Check the original target once. Even an indexed ore filter can change its answer at runtime.
            if (target.isEmpty() ||
                ItemFiltersAPI.isFilter(target) ||
                !target.areCapsCompatible(ItemStack.EMPTY) ||
                !plainItem(target.getItem())) {
                return null;
            }
            NBTTagCompound tag = task.nbtMode == NBTMatchingMode.IGNORE ? null : target.getTagCompound();
            return new Rule(target, target.getMetadata(), task.ignoreDamage, task.nbtMode,
                tag == null ? null : tag.copy()
            );
        }

        private static boolean plainItem(Item item) {
            // These Forge hooks can depend on external state. Only the base implementations read plain stack data.
            Class<?> type = item.getClass();
            try {
                return type.getMethod("getNBTShareTag", ItemStack.class).getDeclaringClass() == Item.class &&
                    type.getMethod("getMetadata", ItemStack.class).getDeclaringClass() == Item.class &&
                    type.getMethod("initCapabilities", ItemStack.class, NBTTagCompound.class).getDeclaringClass() ==
                        Item.class;
            } catch (NoSuchMethodException | SecurityException | LinkageError ignored) {
                return false;
            }
        }

        private boolean current(ItemTask task) {
            return this.target == task.items.get(0) &&
                !this.target.isEmpty() &&
                this.mode == task.nbtMode &&
                this.ignoreDamage == task.ignoreDamage &&
                this.metadata == this.target.getMetadata() &&
                (this.mode == NBTMatchingMode.IGNORE || Objects.equals(this.tag, this.target.getTagCompound()));
        }

    }

}
