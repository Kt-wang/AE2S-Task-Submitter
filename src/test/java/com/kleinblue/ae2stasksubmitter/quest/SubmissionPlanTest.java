/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.quest;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Covers the accounting rules that decide how many items a task may pull out of a network snapshot.
 */
class SubmissionPlanTest {

    private static long[] takes(SubmissionPlan plan) {
        long[] result = new long[plan.size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = plan.take(i);
        }
        return result;
    }

    @Test
    void exactSingleStackTakesExactlyWhatIsNeeded() {
        SubmissionPlan plan = SubmissionPlan.plan(64, new long[] { 64 }, new boolean[] { true });

        assertThat(plan).isNotNull();
        assertThat(plan.needed()).isEqualTo(64);
        assertThat(takes(plan)).containsExactly(64);
    }

    @Test
    void surplusStackIsNotDrained() {
        SubmissionPlan plan = SubmissionPlan.plan(10, new long[] { 1000 }, new boolean[] { true });

        assertThat(plan).isNotNull();
        assertThat(takes(plan)).containsExactly(10);
    }

    @Test
    void planSpansSeveralStacksInOrder() {
        SubmissionPlan plan = SubmissionPlan.plan(100, new long[] { 30, 30, 30, 30 },
            new boolean[] { true, true, true, true }
        );

        assertThat(plan).isNotNull();
        assertThat(takes(plan)).containsExactly(30, 30, 30, 10);
    }

    @Test
    void unmatchedStacksAreIgnored() {
        SubmissionPlan plan = SubmissionPlan.plan(50, new long[] { 40, 500 }, new boolean[] { true, false });

        // 40 accepted items are not enough, the rejected stack must not be used to fill the gap.
        assertThat(plan).isNull();
    }

    @Test
    void zeroOrNegativeStacksAreIgnored() {
        SubmissionPlan plan = SubmissionPlan.plan(5, new long[] { 0, -7, 5 }, new boolean[] { true, true, true });

        assertThat(plan).isNotNull();
        assertThat(takes(plan)).containsExactly(0, 0, 5);
    }

    @Test
    void shortByOneReturnsNull() {
        assertThat(SubmissionPlan.plan(64, new long[] { 32, 31 }, new boolean[] { true, true })).isNull();
    }

    @Test
    void nothingNeededProducesEmptyPlan() {
        SubmissionPlan plan = SubmissionPlan.plan(0, new long[] { 10 }, new boolean[] { true });

        assertThat(plan).isNotNull();
        assertThat(plan.needed()).isZero();
        assertThat(takes(plan)).containsExactly(0);
    }

    @Test
    void lengthLimitsWhichEntriesMayBeUsed() {
        assertThat(SubmissionPlan.plan(10, new long[] { 5, 100 }, new boolean[] { true, true }, 1)).isNull();

        SubmissionPlan plan = SubmissionPlan.plan(10, new long[] { 5, 100 }, new boolean[] { true, true }, 2);
        assertThat(plan).isNotNull();
        assertThat(takes(plan)).containsExactly(5, 5);
    }

    @Test
    void hugeAmountsDoNotOverflow() {
        long half = Long.MAX_VALUE / 2;

        SubmissionPlan plan = SubmissionPlan.plan(Long.MAX_VALUE, new long[] { half, half + 1 },
            new boolean[] { true, true }
        );

        assertThat(plan).isNotNull();
        assertThat(takes(plan)).containsExactly(half, Long.MAX_VALUE - half);
    }

    @Test
    void invalidLengthIsRejected() {
        assertThatThrownBy(() -> SubmissionPlan.plan(1, new long[] { 1 }, new boolean[] { true }, 2
        )).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SubmissionPlan.plan(1, new long[] { 1 }, new boolean[] { true }, -1
        )).isInstanceOf(IllegalArgumentException.class);
    }

}
