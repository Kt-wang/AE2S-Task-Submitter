/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.client;

import com.kleinblue.ae2stasksubmitter.block.OrbitTheme;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class OrbitHologramTest {

    private static Samples draw(double[] view, boolean detailed, double ticks, OrbitTheme theme, float work, int mode) {
        Samples samples = new Samples(view);
        OrbitHologram.draw(samples, ticks, 26, detailed, view[0], view[1], view[2], 1, work, mode,
            OrbitPalette.of(theme)
        );
        return samples;
    }

    @Test
    void farMeshPreservesTheSixBandsAndDropsFineDetails() {
        for (double[] view : new double[][] { { 0, 0, -1 }, { 0, 1, 0 }, { 0, -1, 0 }, { 0.8, 0, 0.6 } }) {
            Samples near = draw(view, true, 6.5, OrbitTheme.NEBULA, 0, OrbitMesh.NORMAL);
            Samples far = draw(view, false, 6.5, OrbitTheme.NEBULA, 0, OrbitMesh.NORMAL);
            assertThat(far.count).isLessThan(near.count / 3);
            for (Samples mesh : new Samples[] { near, far }) {
                assertThat(mesh.count % 4).isZero();
                assertThat(mesh.back).isPositive();
                assertThat(mesh.front).isPositive();
                assertThat(mesh.radii).contains(1420, 1520, 1535, 1584, 1650, 1684, 1720, 1765, 1810, 1835);
            }
        }
    }

    @Test
    void themesAndWarningsPreserveMotionAndTheCrystalPulsesWithWork() {
        double[] view = { 0, 0, -1 };
        Samples base = draw(view, true, 12.25, OrbitTheme.NEBULA, 0, OrbitMesh.NORMAL);
        Samples wrapped = draw(view, true, 332.25, OrbitTheme.NEBULA, 0, OrbitMesh.NORMAL);
        assertThat(wrapped.geometry).isEqualTo(base.geometry);
        assertThat(wrapped.colors).isEqualTo(base.colors);
        assertThat(draw(view, true, 13, OrbitTheme.NEBULA, 0, OrbitMesh.NORMAL).geometry).isNotEqualTo(base.geometry);
        assertThat(draw(view, true, 12.25, OrbitTheme.NEBULA, 1, OrbitMesh.NORMAL).intensity
        ).isGreaterThan(base.intensity);
        Set<Long> colors = new HashSet<>();
        for (OrbitTheme theme : OrbitTheme.values()) {
            if (theme == OrbitTheme.AUTO) {
                continue;
            }
            Samples mesh = draw(view, true, 12.25, theme, 0, OrbitMesh.NORMAL);
            assertThat(mesh.geometry).isEqualTo(base.geometry);
            assertThat(colors.add(mesh.colors)).isTrue();
        }
        assertThat(colors).hasSize(7);
    }

    @Test
    void refundPulsesEveryTwentyFourTicksWhileChannelWarningStaysLit() {
        double[] view = { 0, 0, -1 };
        int bright = draw(view, true, 0, OrbitTheme.NEBULA, 0, OrbitMesh.REFUND).red;
        assertThat(draw(view, true, 12, OrbitTheme.NEBULA, 0, OrbitMesh.REFUND).red)
            .isPositive()
            .isLessThan(bright / 2);
        assertThat(draw(view, true, 24, OrbitTheme.NEBULA, 0, OrbitMesh.REFUND).red).isEqualTo(bright);
        int amber = draw(view, true, 0, OrbitTheme.NEBULA, 0, OrbitMesh.AMBER).amber;
        assertThat(draw(view, true, 12, OrbitTheme.NEBULA, 0, OrbitMesh.AMBER).amber).isPositive().isEqualTo(amber);
    }

    private static final class Samples implements OrbitMesh.Sink {

        private final double[] view;
        private final Set<Integer> radii = new HashSet<>();

        private int count;
        private int front;
        private int back;
        private double depth;
        private boolean core;
        private int amber;
        private int red;
        private long colors;
        private long geometry;
        private int intensity;

        Samples(double[] view) {
            this.view = view;
        }

        @Override
        public void vertex(double x, double y, double z, float u, float v, int argb) {
            double dx = x - 8;
            double dy = y - 26;
            double dz = z - 8;
            double radius = Math.sqrt(dx * dx + dy * dy + dz * dz) / OrbitMesh.SCALE;
            int alpha = argb >>> 24;
            if (!(radius <= 19.011 && alpha > 0 && alpha < 255 && u >= 0 && u <= 1 && v >= 0 && v <= 1)) {
                throw new AssertionError("Invalid translucent hologram vertex");
            }
            this.colors = this.colors * 31 + argb;
            this.geometry = this.geometry * 31 + Double.doubleToLongBits(dx + dy * 3 + dz * 5);
            this.intensity += alpha;
            if ((argb & 0xFFFFFF) == 0xFFAF38) {
                this.amber = Math.max(this.amber, alpha);
            }
            if ((argb & 0xFFFFFF) == 0xFF344F) {
                this.red = Math.max(this.red, alpha);
            }
            this.core |= radius < 2;
            this.depth += dx * this.view[0] + dy * this.view[1] + dz * this.view[2];
            if (radius >= 14) {
                this.radii.add((int) Math.round(radius * 100));
                if (this.count % 4 == 3) {
                    if (this.core) {
                        this.front++;
                    } else {
                        this.back++;
                    }
                    if (this.core ? this.depth < -1e-8 : this.depth > 1e-8) {
                        throw new AssertionError("A ring was drawn on the wrong side of the crystal");
                    }
                }
            }
            if (++this.count % 4 == 0) {
                this.depth = 0;
            }
        }

    }

}
