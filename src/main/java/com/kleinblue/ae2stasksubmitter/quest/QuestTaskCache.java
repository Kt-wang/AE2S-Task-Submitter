/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.quest;

import com.feed_the_beast.ftbquests.quest.ServerQuestFile;
import com.feed_the_beast.ftbquests.quest.task.ItemTask;

import java.util.Collections;
import java.util.List;

/**
 * Caches the item tasks of the loaded quest file so every submitter does not have to walk the whole quest book each
 * time it scans the network.
 */
public final class QuestTaskCache {

    private static final long REFRESH_INTERVAL_MS = 30000L;

    private static List<ItemTask> tasks = Collections.emptyList();
    private static ServerQuestFile cachedFile;
    private static long cachedAt;
    private static boolean hasExclusions = true;

    private QuestTaskCache() { }

    public static void clear() {
        tasks = Collections.emptyList();
        cachedFile = null;
        hasExclusions = true;
        TargetCache.clear();
        TaskMatchCache.clear();
    }

    static boolean hasExclusions() {
        return hasExclusions;
    }

    public static List<ItemTask> get() {
        ServerQuestFile file = ServerQuestFile.INSTANCE;
        if (file == null || file.isLoading()) {
            clear();
            return tasks;
        }

        long now = System.currentTimeMillis();
        if (file != cachedFile || now - cachedAt >= REFRESH_INTERVAL_MS) {
            tasks = file.collect(ItemTask.class);
            hasExclusions = QuestEligibility.hasExclusions(file);
            TargetCache.clear();
            TaskMatchCache.clear();
            cachedFile = file;
            cachedAt = now;
        }
        return tasks;
    }

}
