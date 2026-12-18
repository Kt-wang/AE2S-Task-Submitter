/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.block;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class OrbitClockTest {

    @Test
    void newlyWatchedMachineDoesNotReplayACompletedScan() {
        OrbitClock clock = new OrbitClock(true, 17);
        clock.update(true, 17);
        assertThat(clock.intensity(0)).isZero();
        assertThat(clock.projectionLevel(0)).isOne();
        assertThat(clock.time(0.5F)).isEqualTo(0.5);
        assertThat(clock.time(0.25F)).isEqualTo(0.5);
        clock.tick();
        assertThat(clock.time(0.25F)).isEqualTo(1.25);
    }

    @Test
    void idleEffectsContinueThroughStartupAndShutdownWithoutChangingTheFrozenOrbit() {
        OrbitClock clock = new OrbitClock(false, 0);
        assertThat(clock.projectionLevel(0)).isZero();
        for (int i = 0; i < 20; i++) {
            clock.tick();
        }
        assertThat(clock.effectTime(0)).isEqualTo(20);
        assertThat(clock.time(0)).isZero();
        clock.update(true, 0);
        for (int i = 0; i < 30; i++) {
            clock.update(true, 0);
            assertThat(clock.projectionLevel(0.5F)).isCloseTo((i + 0.5F) / 30, within(1.0e-6F));
            clock.tick();
        }
        assertThat(clock.projectionLevel(0)).isOne();
        clock.update(false, 0);
        for (int i = 0; i < 18; i++) {
            assertThat(clock.projectionLevel(0.75F)).isCloseTo(1 - (i + 0.75F) / 18, within(1.0e-6F));
            assertThat(clock.time(0.75F)).isEqualTo(30);
            clock.tick();
        }
        assertThat(clock.projectionLevel(0)).isZero();
        assertThat(clock.time(0)).isEqualTo(30);
        assertThat(clock.effectTime(0)).isEqualTo(68);
    }

    @Test
    void powerFlickerReversesTheCurrentProjectionWithoutJumpingOrReplayingFrames() {
        OrbitClock clock = new OrbitClock(false, 0);
        clock.update(true, 0);
        for (int i = 0; i < 15; i++) {
            clock.tick();
        }
        assertThat(clock.projectionLevel(0)).isEqualTo(0.5F);
        clock.update(false, 0);
        float level = clock.projectionLevel(0.75F);
        assertThat(level).isBetween(0.45F, 0.49F);
        clock.update(true, 0);
        assertThat(clock.projectionLevel(0.25F)).isEqualTo(level);
        assertThat(clock.time(0.75F)).isEqualTo(15);
        assertThat(clock.effectTime(0.75F)).isEqualTo(15.75);
        clock.tick();
        assertThat(clock.time(0)).isEqualTo(15.25);
        assertThat(clock.projectionLevel(0)).isGreaterThan(level);
    }

    @Test
    void powerLossFreezesTheLastRenderedAngleEvenDuringAWorkPulse() {
        OrbitClock clock = new OrbitClock(false, 0);
        clock.tick();
        assertThat(clock.time(0.5F)).isZero();
        clock.update(true, 1);
        double angle = clock.time(0.625F);
        // Only the 0.125 tick since the power transition gets the work boost.
        assertThat(angle).isBetween(0.37, 0.375);
        clock.update(false, 1);
        for (int i = 0; i < 100; i++) {
            clock.tick();
        }
        assertThat(clock.time(0.75F)).isEqualTo(angle);
        assertThat(clock.intensity(0.75F)).isZero();
        clock.update(true, 1);
        assertThat(clock.time(0)).isEqualTo(angle);
        clock.tick();
        assertThat(clock.time(0)).isEqualTo(angle + 0.25);
    }

    @Test
    void successiveWorkRestartsBoostButDuplicatePacketsDoNot() {
        OrbitClock clock = new OrbitClock(true, Integer.MAX_VALUE - 1);
        clock.update(true, Integer.MAX_VALUE);
        assertThat(clock.intensity(0)).isOne();
        for (int i = 0; i < 15; i++) {
            clock.tick();
        }
        clock.update(true, Integer.MAX_VALUE);
        assertThat(clock.intensity(0)).isEqualTo(0.5F);
        double midway = clock.time(0);
        clock.update(true, Integer.MIN_VALUE);
        assertThat(clock.time(0)).isEqualTo(midway);
        assertThat(clock.intensity(0)).isOne();
    }

    @Test
    void highAndLowFrameRatesAccumulateTheSameMotion() {
        OrbitClock smooth = new OrbitClock(true, 0);
        OrbitClock sparse = new OrbitClock(true, 0);
        smooth.update(true, 1);
        sparse.update(true, 1);
        for (int i = 0; i < 30; i++) {
            for (int frame = 0; frame < 7; frame++) {
                float fraction = frame / 7.0F;
                smooth.intensity(fraction);
                smooth.effectTime(fraction);
                smooth.projectionLevel(fraction);
                smooth.time(fraction);
            }
            smooth.tick();
            sparse.tick();
            assertThat(smooth.time(0)).isCloseTo(sparse.time(0), within(1.0e-9));
            assertThat(smooth.effectTime(0)).isCloseTo(sparse.effectTime(0), within(1.0e-9));
        }
        assertThat(smooth.intensity(0)).isZero();
        assertThat(smooth.time(0)).isCloseTo(60.0, within(1.0e-9));
        smooth.tick();
        assertThat(smooth.time(0)).isCloseTo(61.0, within(1.0e-9));
    }

}
