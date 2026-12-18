/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.quest;

import com.feed_the_beast.ftbquests.client.ClientQuestData;
import com.feed_the_beast.ftbquests.quest.Chapter;
import com.feed_the_beast.ftbquests.quest.ProgressionMode;
import com.feed_the_beast.ftbquests.quest.Quest;
import com.feed_the_beast.ftbquests.quest.QuestData;
import com.feed_the_beast.ftbquests.quest.ServerQuestFile;
import com.feed_the_beast.ftbquests.quest.task.ItemTask;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.init.Bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

class QuestEligibilityTest {

    private final QuestData team = new ClientQuestData(1, "team", null);
    private final Chapter chapter = new Chapter(new ServerQuestFile(null));
    private final Quest quest = new Quest(this.chapter);
    private final CountingTask task = new CountingTask(this.quest);

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    @Test
    void unmetDependencySkipsTheFullQuestScan() {
        this.quest.dependencies.add(new ItemTask(new Quest(this.chapter)));
        assertThat(QuestEligibility.canSearch(this.task, this.team, false)).isFalse();
        assertThat(QuestEligibility.canSearch(this.task, this.team, true)).isFalse();
        assertThat(this.task.calls).isZero();
    }

    @Test
    void flexibleProgressionInheritedFromChapterStillChecksNativeRules() {
        this.chapter.progressionMode = ProgressionMode.FLEXIBLE;
        this.quest.dependencies.add(new ItemTask(new Quest(this.chapter)));
        assertThat(QuestEligibility.canSearch(this.task, this.team, false)).isTrue();
        assertThat(this.task.calls).isOne();
    }

    @Test
    void onlyPlainTasksWithoutExclusionsCanDelayTheNativeGuard() {
        ItemTask ordinary = new ItemTask(this.quest);
        this.chapter.file.chapters.add(this.chapter);
        this.chapter.quests.add(this.quest);
        assertThat(QuestEligibility.hasExclusions(this.chapter.file)).isFalse();
        assertThat(QuestEligibility.deferFullCheck(ordinary, false)).isTrue();
        assertThat(QuestEligibility.canSearch(ordinary, this.team, true)).isTrue();
        assertThat(QuestEligibility.deferFullCheck(this.task, false)).isFalse();
        Quest reverse = new Quest(this.chapter);
        reverse.excludedQuests.add(this.quest.id);
        this.chapter.quests.add(reverse);
        assertThat(QuestEligibility.hasExclusions(this.chapter.file)).isTrue();
        assertThat(QuestEligibility.deferFullCheck(ordinary, true)).isFalse();
    }

    @Test
    void nativeSequentialRuleCanVetoAnOtherwiseUnlockedTask() {
        this.chapter.requireSequentialTasks = true;
        this.quest.tasks.add(new ItemTask(this.quest));
        this.quest.tasks.add(this.task);
        assertThat(QuestEligibility.deferFullCheck(new ItemTask(this.quest), false)).isFalse();
        assertThat(QuestEligibility.canSearch(this.task, this.team, false)).isFalse();
        assertThat(this.task.calls).isOne();
    }

    private static final class CountingTask extends ItemTask {

        private int calls;

        private CountingTask(Quest quest) {
            super(quest);
        }

        @Override
        public boolean canStart(QuestData team) {
            this.calls++;
            return super.canStart(team);
        }

    }

}
