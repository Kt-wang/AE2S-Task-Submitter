/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.client;

import com.kleinblue.ae2stasksubmitter.block.OrbitTheme;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class OrbitPlanetsTest {

    private static Samples draw(double ticks, boolean detail, double eyeX, OrbitTheme theme, float work) {
        Samples samples = new Samples();
        OrbitPlanets.draw(samples, ticks, 26, detail, eyeX, 37, -52, 1, work, OrbitPalette.of(theme));
        return samples;
    }

    @Test
    void fiveGlobeMapsAndSaturnRingsStayInsideTheAssemblyAtBothDistances() {
        for (boolean detailed : new boolean[] { true, false }) {
            int[] expected = detailed
                ? new int[] { 2048, 2048, 1152, 1152, 1152, 1280 }
                : new int[] { 288, 288, 128, 128, 128, 320 };
            for (int tick = 0; tick < 320; tick++) {
                Samples frame = draw(tick, detailed, 45, OrbitTheme.NEBULA, 0);
                assertThat(frame.count).containsExactly(expected);
            }
        }
    }

    @Test
    void bothResolutionsTrackTheBlockbenchPivotsAndCloseTheLoop() {
        // First mapped point of Saturn, Neptune, Mars, Venus, Mercury and the rings at 4 s, before scaling.
        double[][] points = {
            { 6.246209, 37.761455, 28.308521 },
            { 5.959464, 18.535080, -12.780882 },
            { 27.512729, 19.854403, 7.117893 },
            { -10.346480, 37.061015, 11.963245 },
            { 26.308832, 28.519479, 18.811316 },
            { 5.828107, 34.892430, 26.880808 }
        };
        for (boolean detailed : new boolean[] { true, false }) {
            Samples quarter = draw(80, detailed, 45, OrbitTheme.NEBULA, 0);
            for (int region = 0; region < points.length; region++) {
                for (int axis = 0; axis < 3; axis++) {
                    double center = axis == 1 ? 26 : 8;
                    double expected = center + OrbitMesh.SCALE * (points[region][axis] - center);
                    assertThat(quarter.first[region][axis]).isCloseTo(expected, within(0.00001));
                }
            }
            Samples start = draw(0.25, detailed, 45, OrbitTheme.NEBULA, 0);
            Samples end = draw(320.25, detailed, 45, OrbitTheme.NEBULA, 0);
            assertThat(start.geometry).isNotEqualTo(quarter.geometry).isEqualTo(end.geometry);
            assertThat(start.colors).isEqualTo(end.colors);
        }
    }

    @Test
    void reflectionsRespondToViewPaletteAndWorkWithoutChangingTheOrbit() {
        Samples still = draw(40, true, 45, OrbitTheme.NEBULA, 0);
        Samples moved = draw(40, true, -45, OrbitTheme.NEBULA, 0);
        Samples pulse = draw(40, true, 45, OrbitTheme.NEBULA, 1);
        assertThat(moved.geometry).isEqualTo(still.geometry).isEqualTo(pulse.geometry);
        assertThat(still.colors).isNotEqualTo(moved.colors).isNotEqualTo(pulse.colors);
        Set<Long> colors = new HashSet<>();
        for (OrbitTheme theme : OrbitTheme.values()) {
            if (theme != OrbitTheme.AUTO) {
                Samples frame = draw(40, true, 45, theme, 0);
                assertThat(frame.geometry).isEqualTo(still.geometry);
                colors.add(frame.colors);
            }
        }
        assertThat(colors).hasSize(7);
    }

    private static final class Samples implements OrbitMesh.Sink {

        private final int[] count = new int[6];
        private final double[][] first = new double[6][];

        private long geometry;
        private long colors;

        @Override
        public void vertex(double x, double y, double z, float u, float v, int argb) {
            if (!(x >= -16 &&
                x <= 32 &&
                y >= 0 &&
                y <= 48 &&
                z >= -16 &&
                z <= 32 &&
                u > 0 &&
                u < 1 &&
                v > 0 &&
                v < 0.5 &&
                argb >>> 24 == 255)) {
                throw new AssertionError("Vertex outside assembly, opaque batch or Blockbench atlas");
            }
            int region;
            if (u >= 0.5F) {
                region = 4;
            } else if (v < 96F / 512) {
                region = 0;
            } else if (v < 176F / 512) {
                region = 1;
            } else if (v < 240F / 512) {
                region = u < 0.25F ? 2 : 3;
            } else {
                region = 5;
            }
            if (count[region]++ == 0) {
                first[region] = new double[] { x, y, z };
            }
            geometry = 31 * geometry + Double.doubleToLongBits(x);
            geometry = 31 * geometry + Double.doubleToLongBits(y);
            geometry = 31 * geometry + Double.doubleToLongBits(z);
            colors = 31 * colors + argb;
        }

    }

}
