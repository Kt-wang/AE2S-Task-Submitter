/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.storage;

import ae2.api.config.FuzzyMode;
import ae2.api.stacks.AEItemKey;
import ae2.api.stacks.AEKey;
import ae2.api.stacks.KeyCounter;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.ObjLongConsumer;
import java.util.function.Predicate;

/**
 * One lookup on the server thread. AE2 owns both the primary item index and the counts. Exact keys come first.
 * A search that runs out of time keeps only immutable key references, never a live AE2 iterator or a count to pay with.
 */
public final class InventorySearch implements ObjLongConsumer<AEKey> {

    private final List<AEItemKey> matched = new ArrayList<>();

    private List<AEItemKey> deferred;
    private int cursor;
    private long remaining;
    private int checked;
    private long deadline;
    private int limit;
    private Predicate<AEItemKey> predicate;
    private Targets targets;
    private Mode mode;
    private boolean overflow;

    public void start(KeyCounter inventory, Targets targets, Predicate<AEItemKey> predicate, long needed, int limit,
        long deadline
    ) {
        this.start(inventory, targets, predicate, needed, limit, deadline, Mode.SLICED);
    }

    public void start(KeyCounter inventory, Targets targets, Predicate<AEItemKey> predicate, long needed, int limit,
        long deadline, Mode mode
    ) {
        this.clear();
        this.mode = mode;
        this.targets = targets;
        this.predicate = predicate;
        this.remaining = needed;
        this.checked = 0;
        this.limit = limit;
        this.deadline = deadline;
        try {
            for (AEItemKey key : targets.exact()) {
                this.consider(key, inventory.get(key));
                if (this.done()) {
                    return;
                }
            }
            if (targets.filtered()) {
                inventory.forEach(this);
            } else {
                for (AEItemKey key : targets.groups()) {
                    inventory.forEachFuzzy(key, FuzzyMode.IGNORE_ALL, this);
                }
            }
        } catch (StopTraversal done) {
            // Enough stock, or an expensive lookup that belongs in the background queue.
        }
    }

    @Override
    public void accept(AEKey key, long amount) {
        // Each primary group occurs once. Only the exact pass can overlap it.
        if (amount > 0 && key instanceof AEItemKey item && !this.targets.exact().contains(item)) {
            this.consider(item, amount);
            if (this.done()) {
                throw StopTraversal.INSTANCE;
            }
        }
    }

    private void consider(AEItemKey key, long amount) {
        if (amount <= 0) {
            return;
        }
        if (this.deferred != null || this.exhausted()) {
            if (this.mode == Mode.FAST) {
                this.overflow = true;
                throw StopTraversal.INSTANCE;
            }
            // Finish the native traversal cheaply. Retaining its iterator across ticks is unsafe on a busy grid.
            if (this.deferred == null) {
                this.deferred = new ArrayList<>();
            }
            this.deferred.add(key);
        } else {
            this.test(key, amount);
        }
    }

    private boolean exhausted() {
        return this.checked >= this.limit ||
            (this.checked > 0 && (this.checked & 15) == 0 && System.nanoTime() - this.deadline >= 0);
    }

    private void test(AEItemKey key, long amount) {
        this.checked++;
        if (amount > 0 && this.predicate.test(key)) {
            this.matched.add(key);
            this.remaining -= Math.min(this.remaining, amount);
        }
    }

    public void resume(KeyCounter inventory, Predicate<AEItemKey> predicate, int limit, long deadline) {
        this.predicate = predicate;
        this.resume(inventory, limit, deadline);
    }

    public void resume(KeyCounter inventory, int limit, long deadline) {
        this.checked = 0;
        this.limit = limit;
        this.deadline = deadline;
        while (this.cursor < this.deferred.size() && !this.exhausted() && !this.done()) {
            AEItemKey key = this.deferred.get(this.cursor++);
            this.test(key, inventory.get(key));
        }
        if (this.cursor == this.deferred.size() || this.done()) {
            this.deferred = null;
        }
    }

    private boolean done() {
        return this.ready() && this.mode != Mode.ALL_MATCHES;
    }

    public boolean overflow() {
        return this.overflow;
    }

    public boolean pending() {
        return this.deferred != null;
    }

    public boolean ready() {
        return this.remaining == 0;
    }

    public int checked() {
        return this.checked;
    }

    public List<AEItemKey> matched() {
        return this.matched;
    }

    public void clear() {
        this.overflow = false;
        this.matched.clear();
        this.deferred = null;
        this.cursor = 0;
        this.targets = null;
        this.predicate = null;
    }

    public enum Mode {

        FAST,
        SLICED,
        ALL_MATCHES

    }

    public record Targets(Set<AEItemKey> exact, List<AEItemKey> groups, boolean filtered) {

        public static Targets of(List<AEItemKey> keys, boolean filtered) {
            Set<AEItemKey> exact = new LinkedHashSet<>(keys);
            Set<Object> seen = new LinkedHashSet<>();
            List<AEItemKey> groups = new ArrayList<>();
            if (!filtered) {
                for (AEItemKey key : exact) {
                    if (seen.add(key.getPrimaryKey())) {
                        groups.add(key);
                    }
                }
            }
            return new Targets(exact, groups, filtered);
        }

    }

    // KeyCounter's primitive callbacks have no break operation. This private signal unwinds only our own traversal.
    private static final class StopTraversal extends RuntimeException {

        private static final StopTraversal INSTANCE = new StopTraversal();

        private StopTraversal() {
            super(null, null, false, false);
        }

    }

}
