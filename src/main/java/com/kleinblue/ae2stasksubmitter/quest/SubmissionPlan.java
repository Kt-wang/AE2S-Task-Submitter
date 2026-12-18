/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.quest;

/**
 * Decides how many items have to be taken from each stack of a network snapshot so that a task is satisfied exactly,
 * without pulling a single item more than the task still needs.
 *
 * <p>
 * The class is deliberately free of Minecraft, AE2 and FTB types so the accounting can be unit tested without a running
 * game.
 */
public final class SubmissionPlan {

    private final long[] takes;
    private final long needed;

    private SubmissionPlan(long[] takes, long needed) {
        this.takes = takes;
        this.needed = needed;
    }

    /**
     * Builds a plan for the whole {@code available} array.
     *
     * @param needed    how many items the task still wants
     * @param available how many items each stack holds
     * @param matches   whether each stack is accepted by the task, null for already filtered entries
     * @return the plan, or {@code null} when the accepted stacks cannot cover {@code needed}
     */
    public static SubmissionPlan plan(long needed, long[] available, boolean[] matches) {
        return plan(needed, available, matches, available.length);
    }

    /**
     * Builds a plan while only looking at the first {@code length} entries of the arrays.
     *
     * @param needed    how many items the task still wants
     * @param available how many items each stack holds
     * @param matches   whether each stack is accepted by the task, null for already filtered entries
     * @param length    how many leading entries may be consumed
     * @return the plan, or {@code null} when the accepted stacks cannot cover {@code needed}
     */
    public static SubmissionPlan plan(long needed, long[] available, boolean[] matches, int length) {
        if (length < 0 || length > available.length || (matches != null && length > matches.length)) {
            throw new IllegalArgumentException("length out of range: " + length);
        }
        if (needed <= 0) {
            return new SubmissionPlan(new long[length], 0L);
        }

        long[] takes = new long[length];
        long remaining = needed;
        for (int i = 0; i < length && remaining > 0; i++) {
            if ((matches != null && !matches[i]) || available[i] <= 0) {
                continue;
            }
            long take = Math.min(remaining, available[i]);
            takes[i] = take;
            remaining -= take;
        }
        return remaining > 0 ? null : new SubmissionPlan(takes, needed);
    }

    /**
     * Returns how many items have to be taken from one entry of the snapshot.
     *
     * @param index entry index
     * @return how many items have to be taken from that entry
     */
    public long take(int index) {
        return this.takes[index];
    }

    /**
     * Returns how many entries the plan covers.
     *
     * @return number of entries the plan covers
     */
    public int size() {
        return this.takes.length;
    }

    /**
     * Returns the total amount the plan takes, which always equals the requested amount.
     *
     * @return total amount the plan takes, equal to the amount that was requested
     */
    public long needed() {
        return this.needed;
    }

}
