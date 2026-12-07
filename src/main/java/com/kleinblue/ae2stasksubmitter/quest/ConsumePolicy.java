/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.quest;

/**
 * Decides whether a single FTB Quests item task may be handled at all.
 *
 * <p>
 * FTB marks every item task with its own consume flag, so the machine must not treat all of them the same way: a task
 * that never eats items is pure detection and can always be finished, while a task that does eat items can only be
 * finished honestly when the machine is allowed to take those items out of the network. Completing the latter with the
 * switch off would hand out free progress, which is exactly the behaviour this class prevents.
 *
 * <p>
 * The class is free of Minecraft, AE2 and FTB types so the rule can be unit tested without a running game.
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

}
