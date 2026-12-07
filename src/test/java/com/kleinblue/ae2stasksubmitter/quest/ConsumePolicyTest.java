/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.quest;

import org.junit.jupiter.api.Test;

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

}
