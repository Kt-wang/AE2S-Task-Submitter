/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.storage;

import ae2.api.stacks.AEItemKey;
import ae2.api.stacks.KeyCounter;

import net.minecraft.item.Item;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns one lookup by item type into every stack the network holds for that item.
 *
 * <p>
 * A network with millions of slots only ever exposes a few hundred thousand distinct keys, but walking all of them for
 * every quest task would make the scan grow with the disk. Instead the cached inventory is walked once, rarely, and
 * flattened into an item to keys map, so a scan only touches the handful of stacks a task can actually be satisfied by.
 *
 * <p>
 * The map is rebuilt when the inventory instance changes, when the number of distinct keys changes, or when it grew
 * older than {@code maxAgeTicks}; between rebuilds a lookup is constant time and allocates nothing. Keys are kept in a
 * stable damage and NBT order so the stack a task pays with does not change from one scan to the next.
 */
public final class InventoryIndex {

    private static final Comparator<AEItemKey> ORDER = Comparator
        .comparingInt((AEItemKey key) -> key.getReadOnlyStack().getItemDamage())
        .thenComparing(key -> String.valueOf(key.getReadOnlyStack().getTagCompound()));

    private final Map<Item, List<AEItemKey>> byItem = new HashMap<>();

    private KeyCounter source;
    private int sourceSize = -1;
    private long builtAt = Long.MIN_VALUE;
    private int rebuilds;

    /**
     * Returns how many keys the index currently holds.
     *
     * @return the number of indexed stacks
     */
    public int keyCount() {
        int count = 0;
        for (List<AEItemKey> keys : this.byItem.values()) {
            count += keys.size();
        }
        return count;
    }

    /**
     * Returns how often the index had to be rebuilt since this submitter was placed.
     *
     * @return the rebuild counter
     */
    public int rebuilds() {
        return this.rebuilds;
    }

    /**
     * Forgets how often the index was rebuilt, so a fresh measurement can be taken.
     */
    public void resetRebuilds() {
        this.rebuilds = 0;
    }

    /**
     * Returns every stack of one item type the last rebuild saw.
     *
     * @param item the item type to look up
     * @return the matching keys, empty when the network holds none
     */
    public List<AEItemKey> candidates(Item item) {
        List<AEItemKey> keys = this.byItem.get(item);
        return keys == null ? Collections.emptyList() : keys;
    }

    /**
     * Returns all index entries, one list of keys per item type, for tasks that accept too many types to look up one by
     * one.
     *
     * @return the entry values, owned by the index and only valid until the next rebuild
     */
    public Collection<List<AEItemKey>> groups() {
        return this.byItem.values();
    }

    /**
     * Makes sure the index matches the given inventory.
     *
     * @param inventory   the cached inventory of the network, may be {@code null}
     * @param now         current world time
     * @param maxAgeTicks how long a rebuild stays valid
     * @param needed      the item types a task can ask for
     * @param everything  whether every item type has to be indexed, because a task uses a filter
     */
    public void refresh(KeyCounter inventory, long now, int maxAgeTicks, Set<Item> needed, boolean everything) {
        if (inventory == null) {
            if (this.source != null || !this.byItem.isEmpty()) {
                this.byItem.clear();
                this.source = null;
                this.sourceSize = -1;
            }
            return;
        }
        int size = inventory.size();
        long age = now - this.builtAt;
        boolean aged = age < 0 || age >= maxAgeTicks;
        if (inventory == this.source) {
            if (size == this.sourceSize && !aged) {
                return;
            }
            // A busy network changes its key count all the time; cap how often that may trigger a walk.
            if (age >= 0 && age < Math.max(1L, maxAgeTicks / 10L)) {
                return;
            }
        }
        rebuild(inventory, size, now, needed, everything);
    }

    private void rebuild(KeyCounter inventory, int size, long now, Set<Item> needed, boolean everything) {
        this.byItem.clear();
        inventory.forEach((key, amount) -> {
            if (amount <= 0 || !(key instanceof AEItemKey)) {
                return;
            }
            AEItemKey itemKey = (AEItemKey) key;
            if (!everything && !needed.contains(itemKey.getItem())) {
                return;
            }
            this.byItem.computeIfAbsent(itemKey.getItem(), item -> new ArrayList<>(2)).add(itemKey);
        });
        for (List<AEItemKey> keys : this.byItem.values()) {
            keys.sort(ORDER);
        }
        this.source = inventory;
        this.sourceSize = size;
        this.builtAt = now;
        this.rebuilds++;
    }

}
