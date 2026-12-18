/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.quest;

/**
 * Decides whether an item task can be submitted and how much inventory it requires.
 */
public final class ConsumePolicy {

    private ConsumePolicy() { }

    /**
     * Tells whether a task may be submitted now.
     *
     * @param taskConsumesItems whether FTB Quests considers this task to consume the items it asks for
     * @param autoConsume       whether the submitter is allowed to pull items out of the network
     * @return {@code true} when the task may be submitted, {@code false} when it has to be skipped
     */
    public static boolean maySubmit(boolean taskConsumesItems, boolean autoConsume) {
        return !taskConsumesItems || autoConsume;
    }

    /**
     * Detection progress is the largest amount seen at once. Only consuming tasks have already paid for prior progress.
     * Reject invalid or finished progress before subtracting so even Long.MAX_VALUE goals are safe.
     *
     * @param consumes whether the task takes items
     * @param goal full task requirement
     * @param before progress recorded by FTB
     */
    public static long requiredStock(boolean consumes, long goal, long before) {
        if (before < 0 || before >= goal) {
            return 0L;
        }
        return consumes ? goal - before : goal;
    }

    /** Retained only when a search spans ticks. Equal stock requirements can mask changed progress or payment rules. */
    public record Progress(boolean consumes, long goal, long before) {

        public boolean matches(boolean consumes, long goal, long before) {
            return this.consumes == consumes && this.goal == goal && this.before == before;
        }

    }

}
