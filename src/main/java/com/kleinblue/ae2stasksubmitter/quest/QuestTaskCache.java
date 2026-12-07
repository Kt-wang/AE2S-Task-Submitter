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

    private QuestTaskCache() { }

    public static List<ItemTask> get() {
        ServerQuestFile file = ServerQuestFile.INSTANCE;
        if (file == null || file.isLoading()) {
            return tasks;
        }

        long now = System.currentTimeMillis();
        if (file != cachedFile || now - cachedAt >= REFRESH_INTERVAL_MS) {
            cachedFile = file;
            cachedAt = now;
            tasks = file.collect(ItemTask.class);
        }
        return tasks;
    }

}
