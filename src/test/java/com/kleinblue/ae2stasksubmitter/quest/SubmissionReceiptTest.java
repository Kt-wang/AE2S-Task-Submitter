/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.quest;

import com.feed_the_beast.ftbquests.client.ClientQuestData;
import com.feed_the_beast.ftbquests.events.ObjectCompletedEvent;
import com.feed_the_beast.ftbquests.quest.Quest;
import com.feed_the_beast.ftbquests.quest.QuestData;
import com.feed_the_beast.ftbquests.quest.task.ItemTask;
import com.feed_the_beast.ftbquests.quest.task.TaskData;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.init.Bootstrap;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SubmissionReceiptTest {

    private final QuestData team = new ClientQuestData(1, "one", null);
    private final ItemTask task = new ItemTask(new Quest(null));
    private final TaskData<ItemTask> data = new TaskData<>(this.task, this.team);

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    private static void complete(QuestData team, ItemTask task) {
        SubmissionReceipt.onCompleted(new ObjectCompletedEvent.TaskEvent(team, task, List.of(), List.of()));
    }

    @Test
    void synchronousRewardResetDoesNotAuthorizeARefund() {
        try (var receipt = new SubmissionReceipt(this.data)) {
            this.data.progress = 100;
            complete(this.team, this.task);
            this.data.progress = 0;
            assertThat(receipt.confirmed(100)).isTrue();
        }
        try (var next = new SubmissionReceipt(this.data)) {
            assertThat(next.confirmed(100)).isFalse();
        }
    }

    @Test
    void unrelatedCompletionsDoNotConfirmRejectedProgress() {
        try (var receipt = new SubmissionReceipt(this.data)) {
            complete(new ClientQuestData(2, "two", null), this.task);
            complete(this.team, new ItemTask(this.task.quest));
            assertThat(receipt.confirmed(100)).isFalse();
            this.data.progress = 100;
            assertThat(receipt.confirmed(100)).isTrue();
        }
    }

}
