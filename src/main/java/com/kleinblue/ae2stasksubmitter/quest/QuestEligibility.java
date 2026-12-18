/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.quest;

import com.feed_the_beast.ftbquests.quest.ProgressionMode;
import com.feed_the_beast.ftbquests.quest.Quest;
import com.feed_the_beast.ftbquests.quest.QuestData;
import com.feed_the_beast.ftbquests.quest.QuestFile;
import com.feed_the_beast.ftbquests.quest.task.ItemTask;

/** Reject locked tasks using FTB's team dependency cache before its quest-wide exclusion scan. */
public final class QuestEligibility {

    private QuestEligibility() { }

    static boolean hasExclusions(QuestFile book) {
        // FTB checks exclusions in both directions. Include quests without item tasks.
        for (var chapter : book.chapters) {
            for (Quest quest : chapter.quests) {
                if (!quest.excludedQuests.isEmpty()) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean deferFullCheck(ItemTask task) {
        return deferFullCheck(task, QuestTaskCache.hasExclusions());
    }

    static boolean deferFullCheck(ItemTask task, boolean hasExclusions) {
        return !hasExclusions && task.getClass() == ItemTask.class && !task.quest.requiresSequentialTasks();
    }

    /**
     * The deferred path is only a search hint. Native permission is mandatory before simulation and payment.
     *
     * @param task item condition being considered
     * @param team current team progress
     * @param deferred whether the full FTB check can wait for a stock hit
     */
    public static boolean canSearch(ItemTask task, QuestData team, boolean deferred) {
        Quest quest = task.quest;
        // Flexible progression lets a team start work while dependencies are still incomplete.
        if (quest.getProgressionMode() != ProgressionMode.FLEXIBLE && !quest.areDependenciesComplete(team)) {
            return false;
        }
        return deferred ? quest.chapter.prerequisitesComplete(team) : task.canStart(team);
    }

}
