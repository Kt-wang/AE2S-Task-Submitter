/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.block;

/** Local animation time in ticks. Rendering more frames never makes the orbit advance faster. */
final class OrbitClock {

    private static final double WORK_TICKS = 30.0;
    private static final double EXTRA_SPEED = 2.0;
    private static final double STARTUP_TICKS = 30.0;
    private static final double SHUTDOWN_TICKS = 18.0;
    // Integer steps per tick keep both endpoints exact even across partial frames and power flicker.
    private static final double FULL_LEVEL = STARTUP_TICKS * SHUTDOWN_TICKS;

    private boolean powered;
    private int sequence;
    private double elapsed;
    private double effectTime;
    private double projection;
    private double sampled;
    private double remaining;

    OrbitClock(boolean powered, int sequence) {
        // A newly watched chunk can contain an old success. Use it as the baseline without replaying it.
        this.powered = powered;
        this.sequence = sequence;
        this.projection = powered ? FULL_LEVEL : 0.0;
    }

    // Integral of the smoothstep intensity curve, so a power loss freezes even a partially rendered tick exactly.
    private static double integral(double remaining) {
        double t = remaining / WORK_TICKS;
        return remaining * t * t * (1.0 - 0.5 * t);
    }

    void update(boolean powered, int sequence) {
        if (!powered) {
            this.remaining = 0.0;
        } else if (sequence != this.sequence) {
            this.remaining = WORK_TICKS;
        }
        this.powered = powered;
        this.sequence = sequence;
    }

    void tick() {
        this.advance(1.0);
        this.sampled = 0.0;
    }

    double time(float partialTicks) {
        this.advance(partialTicks);
        return this.elapsed;
    }

    double effectTime(float partialTicks) {
        this.advance(partialTicks);
        return this.effectTime;
    }

    float projectionLevel(float partialTicks) {
        this.advance(partialTicks);
        return (float) (this.projection / FULL_LEVEL);
    }

    float intensity(float partialTicks) {
        this.advance(partialTicks);
        double t = this.remaining / WORK_TICKS;
        return (float) (t * t * (3.0 - 2.0 * t));
    }

    private void advance(double fraction) {
        if (fraction <= this.sampled) {
            return;
        }
        double next = Math.min(1.0, fraction);
        double delta = next - this.sampled;
        this.sampled = next;
        // The pedestal keeps breathing after shutdown while the orbital phase stays frozen.
        this.effectTime += delta;
        if (!this.powered) {
            this.projection = Math.max(0.0, this.projection - delta * (FULL_LEVEL / SHUTDOWN_TICKS));
            return;
        }
        this.projection = Math.min(FULL_LEVEL, this.projection + delta * (FULL_LEVEL / STARTUP_TICKS));
        this.elapsed += delta;
        if (this.remaining > 0.0) {
            double left = Math.max(0.0, this.remaining - delta);
            this.elapsed += EXTRA_SPEED * (integral(this.remaining) - integral(left));
            this.remaining = left;
        }
    }

}
