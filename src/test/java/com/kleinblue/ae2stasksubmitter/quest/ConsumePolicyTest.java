/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.quest;

import com.feed_the_beast.ftbquests.quest.Quest;
import com.feed_the_beast.ftbquests.quest.task.ItemTask;
import org.junit.jupiter.api.Test;

import net.minecraft.init.Bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

class ConsumePolicyTest {

    @Test
    void taskThatNeverConsumesItemsIsAlwaysHandled() {
        // Detection only: nothing leaves the network, so the switch makes no difference.
        assertThat(ConsumePolicy.maySubmit(false, true)).isTrue();
        assertThat(ConsumePolicy.maySubmit(false, false)).isTrue();
    }

    @Test
    void consumingTaskIsSkippedWhileAutoConsumeIsOff() {
        // Completing it without paying would hand out free progress.
        assertThat(ConsumePolicy.maySubmit(true, true)).isTrue();
        assertThat(ConsumePolicy.maySubmit(true, false)).isFalse();
    }

    @Test
    void previousDetectionDoesNotCountAsPaidStock() {
        assertThat(ConsumePolicy.requiredStock(false, 10, 6)).isEqualTo(10);
        assertThat(ConsumePolicy.requiredStock(true, 10, 6)).isEqualTo(4);
        assertThat(ConsumePolicy.requiredStock(false, 10, 0)).isEqualTo(10);
        assertThat(ConsumePolicy.requiredStock(true, 10, 0)).isEqualTo(10);
    }

    @Test
    void invalidOrCompleteProgressIsRejectedBeforeSubtracting() {
        for (boolean consumes : new boolean[] { true, false }) {
            assertThat(ConsumePolicy.requiredStock(consumes, 0, 0)).isZero();
            assertThat(ConsumePolicy.requiredStock(consumes, 10, 11)).isZero();
            assertThat(ConsumePolicy.requiredStock(consumes, Long.MAX_VALUE, Long.MAX_VALUE)).isZero();
            assertThat(ConsumePolicy.requiredStock(consumes, Long.MAX_VALUE, Long.MIN_VALUE)).isZero();
            assertThat(ConsumePolicy.requiredStock(consumes, Long.MIN_VALUE, 1)).isZero();
            assertThat(ConsumePolicy.requiredStock(consumes, Long.MAX_VALUE, 0)).isEqualTo(Long.MAX_VALUE);
        }
        assertThat(ConsumePolicy.requiredStock(true, Long.MAX_VALUE, Long.MAX_VALUE - 1)).isOne();
        assertThat(ConsumePolicy.requiredStock(false, Long.MAX_VALUE, Long.MAX_VALUE - 1)).isEqualTo(Long.MAX_VALUE);
    }

    @Test
    void pendingSearchRequiresUnchangedProgressEvenWhenStockRequirementIsUnchanged() {
        var detection = new ConsumePolicy.Progress(false, 10, 6);
        assertThat(detection.matches(false, 10, 6)).isTrue();
        assertThat(detection.matches(false, 10, 7)).isFalse();
        assertThat(detection.matches(false, 10, 0)).isFalse();
        assertThat(detection.matches(false, 12, 6)).isFalse();
        assertThat(new ConsumePolicy.Progress(false, 10, 0).matches(true, 10, 0)).isFalse();
        assertThat(new ConsumePolicy.Progress(true, 10, 6).matches(true, 11, 7)).isFalse();
    }

    @Test
    void repeatedQuestRequiresPaymentEvenWithTheDefaultConsumeFlag() {
        Bootstrap.register();
        Quest repeat = new Quest(null);
        repeat.canRepeat = true;
        ItemTask itemTask = new ItemTask(repeat);
        assertThat(itemTask.consumeItems.get(false)).isFalse();
        assertThat(ConsumePolicy.maySubmit(itemTask.canInsertItem(), false)).isFalse();
        assertThat(ConsumePolicy.maySubmit(itemTask.canInsertItem(), true)).isTrue();
    }

}
