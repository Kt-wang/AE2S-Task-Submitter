/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.quest;

import ae2.api.stacks.AEItemKey;
import ae2.api.stacks.KeyCounter;
import com.feed_the_beast.ftbquests.client.ClientQuestData;
import com.feed_the_beast.ftbquests.quest.Chapter;
import com.feed_the_beast.ftbquests.quest.Quest;
import com.feed_the_beast.ftbquests.quest.QuestData;
import com.feed_the_beast.ftbquests.quest.ServerQuestFile;
import com.feed_the_beast.ftbquests.quest.task.ItemTask;
import com.kleinblue.ae2stasksubmitter.storage.InventorySearch;

import net.minecraft.init.Bootstrap;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/** Compares FTB's native eligibility check and the dependency precheck on a synthetic, in-memory quest book. */
public final class EligibilityBenchmark {

    private static final int[] CHAPTER_SIZES = { 62, 54, 57, 18, 43, 36, 20, 68, 70, 58, 26, 65, 22, 27, 19, 64 };
    private static final int BATCH = 256;
    private static final int WARMUP = 60;
    private static final int SAMPLES = 101;

    private final ItemTask[] tasks = new ItemTask[815];
    private final KeyCounter inventory = KeyCounter.saturating();
    private final InventorySearch lookup = new InventorySearch();
    private final boolean hasExclusions;

    private EligibilityBenchmark() {
        // Histogram index = number of detection tasks on a quest. Shuffle shapes without copying real quest IDs.
        List<QuestShape> shapes = new ArrayList<>();
        addQuests(shapes, false, 55, 128, 12, 6, 3, 2);
        addQuests(shapes, true, 0, 460, 21, 8, 2, 3, 2, 4, 2);
        shapes.add(new QuestShape(true, 18));
        Collections.shuffle(shapes, new Random(709));
        Collections.swap(shapes, 0, shapes.indexOf(new QuestShape(false, 1)));

        ServerQuestFile book = new ServerQuestFile(null);
        int id = 10000;
        int questIndex = 0;
        int taskIndex = 0;
        for (int size : CHAPTER_SIZES) {
            Chapter chapter = new Chapter(book);
            chapter.id = ++id;
            book.chapters.add(chapter);
            for (int i = 0; i < size; i++) {
                QuestShape shape = shapes.get(questIndex++);
                Quest quest = new Quest(chapter);
                quest.id = ++id;
                chapter.quests.add(quest);
                if (shape.gated()) {
                    quest.dependencies.add(this.tasks[0].quest);
                }
                for (int j = 0; j < shape.tasks(); j++) {
                    ItemTask task = new ItemTask(quest);
                    task.id = ++id;
                    task.items.add(new ItemStack(new Item()));
                    task.count = 1;
                    quest.tasks.add(task);
                    this.tasks[taskIndex++] = task;
                }
            }
        }
        if (questIndex != 709 || questIndex != shapes.size() || taskIndex != this.tasks.length) {
            throw new AssertionError("Unexpected synthetic quest book size");
        }
        this.hasExclusions = QuestEligibility.hasExclusions(book);
        for (int i = 0; i < 50000; i++) {
            this.inventory.add(AEItemKey.of(new Item()), 2000);
        }
    }

    private static void addQuests(List<QuestShape> shapes, boolean gated, int... frequencies) {
        for (int i = 0; i < frequencies.length; i++) {
            shapes.addAll(Collections.nCopies(frequencies[i], new QuestShape(gated, i)));
        }
    }

    public static void run() {
        Bootstrap.register();
        EligibilityBenchmark benchmark = new EligibilityBenchmark();
        benchmark.measure(false, false);
        benchmark.measure(true, false);
        benchmark.measure(false, true);
        benchmark.measure(true, true);
    }

    private void measure(boolean unlocked, boolean noStock) {
        QuestData team = new ClientQuestData(1, "benchmark", null);
        // Use a fresh team per case. Let FTB populate its own dependency cache outside the timed region.
        team.getTaskData(this.tasks[0]).progress = unlocked ? 1L : 0L;
        int eligible = 0;
        for (ItemTask task : this.tasks) {
            boolean expected = unlocked || task.quest.dependencies.isEmpty();
            if (task.canStart(team) != expected || QuestEligibility.canSearch(task, team, false) != expected) {
                throw new AssertionError("Unexpected eligibility for synthetic task " + task.id);
            }
            if (expected) {
                eligible++;
            }
        }
        if (eligible != (unlocked ? 815 : 192)) {
            throw new AssertionError("Unexpected eligible task count " + eligible);
        }

        long[][] times = new long[2][SAMPLES];
        int[] passes = new int[2];
        int total = 0;
        int offset = 0;
        for (int round = -WARMUP; round < SAMPLES; round++) {
            // Alternate which implementation sees the batch first to balance cache effects.
            for (int order = 0; order < 2; order++) {
                int mode = (round + order) & 1;
                long start = System.nanoTime();
                passes[mode] = this.scan(team, offset, mode == 1, noStock);
                long elapsed = System.nanoTime() - start;
                if (round >= 0) {
                    times[mode][round] = elapsed;
                }
            }
            if (passes[0] != passes[1] || (noStock && passes[0] != 0)) {
                throw new AssertionError("Eligibility mismatch at offset " + offset);
            }
            if (round >= 0) {
                total += passes[0];
            }
            offset = (offset + BATCH) % this.tasks.length;
        }
        for (int mode = 0; mode < times.length; mode++) {
            long[] samples = times[mode];
            Arrays.sort(samples);
            System.out.printf(Locale.ROOT,
                "FTB %d/815 eligible, %d checks, %s %s | mean passes %.1f | median %.4f ms | p95 %.4f ms%n", eligible,
                BATCH, noStock ? "stock miss" : "eligibility", mode == 0 ? "native" : "precheck",
                (double) total / SAMPLES, samples[50] / 1e6, samples[95] / 1e6
            );
        }
    }

    private int scan(QuestData team, int offset, boolean precheck, boolean noStock) {
        int passes = 0;
        for (int i = 0; i < BATCH; i++) {
            ItemTask task = this.tasks[(offset + i) % this.tasks.length];
            boolean deferred = precheck && noStock && QuestEligibility.deferFullCheck(task, this.hasExclusions);
            if (!(precheck ? QuestEligibility.canSearch(task, team, deferred) : task.canStart(team))) {
                continue;
            }
            if (noStock) {
                this.lookup.start(this.inventory, TargetCache.get(task), new TaskMatchCache(task), task.count, 512,
                    Long.MAX_VALUE, InventorySearch.Mode.FAST
                );
                if (!this.lookup.ready()) {
                    continue;
                }
            }
            if (!deferred || task.canStart(team)) {
                passes++;
            }
        }
        return passes;
    }

    private record QuestShape(boolean gated, int tasks) { }

}
