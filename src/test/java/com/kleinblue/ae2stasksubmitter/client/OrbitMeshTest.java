/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.client;

import com.kleinblue.ae2stasksubmitter.block.OrbitTheme;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import javax.imageio.ImageIO;

import static org.assertj.core.api.Assertions.assertThat;

class OrbitMeshTest {

    private static Samples draw(double time, int mode, float work) {
        Samples result = new Samples();
        OrbitMesh.draw(result, time, work, true, true, time, 1, mode, 0, 0, -64, OrbitPalette.of(OrbitTheme.NEBULA));
        return result;
    }

    @Test
    void partialScansAndMovingSatellitesKeepOpaqueQuadsAheadOfAllEffects() {
        for (boolean detailed : new boolean[] { true, false }) {
            for (int tick = 0; tick < 480; tick++) {
                boolean powered = tick < 430;
                float level = powered ? Math.min(1, tick / 30F) : Math.max(0, 1 - (tick - 430) / 18F);
                float work = powered ? (tick % 30) / 30F : 0;
                Samples samples = new Samples();
                OrbitMesh.draw(samples, Math.min(tick, 430), work, powered, detailed, tick, level, tick % 3, 0, 0, -64,
                    OrbitPalette.of(OrbitTheme.fromId(tick % 7))
                );
                assertThat(samples.count % 4).isZero();
                assertThat(samples.transparent).isTrue();
                assertThat(samples.opaque).isPositive();
                if (level == 0) {
                    assertThat(samples.maxHeight).isLessThan(6);
                } else if (level < 1) {
                    assertThat(samples.highestPlanetVertex).isLessThanOrEqualTo(8.5 + 32 * level + 0.0001);
                } else {
                    assertThat(samples.highestPlanetVertex).isGreaterThan(30);
                }
            }
        }
    }

    @Test
    void aThemeChangeDoesNotResetTheOrbitOrConfuseTheCameraAndTheClock() {
        Samples base = draw(67, OrbitMesh.NORMAL, 0);
        Samples next = draw(68, OrbitMesh.NORMAL, 0);
        assertThat(base.bodies).isNotZero().isNotEqualTo(next.bodies);
        Set<Long> lighting = new HashSet<>();
        for (int i = 0; i < 7; i++) {
            Samples themed = new Samples();
            OrbitMesh.draw(themed, 67, 0, true, true, 67, 1, OrbitMesh.NORMAL, 0, 0, -64,
                OrbitPalette.of(OrbitTheme.fromId(i))
            );
            assertThat(themed.bodies).isEqualTo(base.bodies);
            lighting.add(themed.reflections);
        }
        assertThat(lighting).hasSize(7);
        Samples side = new Samples();
        OrbitMesh.draw(side, 67, 0, true, true, 67, 1, OrbitMesh.NORMAL, 64, 0, 0, OrbitPalette.of(OrbitTheme.NEBULA));
        assertThat(side.bodies).isEqualTo(base.bodies);
        assertThat(side.reflections).isNotEqualTo(base.reflections);
    }

    @Test
    void statusEffectsAndMovingSuccessWaveRemainDistinct() {
        Samples normal = draw(0, OrbitMesh.NORMAL, 0);
        Samples channel = draw(0, OrbitMesh.AMBER, 0);
        Samples refund = draw(0, OrbitMesh.REFUND, 0);
        assertThat(normal.warning).isZero();
        assertThat(normal.refund).isZero();
        assertThat(channel.warning).isPositive();
        assertThat(channel.refund).isZero();
        assertThat(refund.warning).isZero();
        assertThat(refund.refund).isPositive();
        assertThat(normal.goldRadius).isZero();
        assertThat(draw(0, OrbitMesh.NORMAL, 0.2F).goldRadius).isGreaterThan(draw(0, OrbitMesh.NORMAL, 0.8F).goldRadius
        );
    }

    @Test
    void atlasContainsSevenDistinctPlanetSheetsAndAnIsolatedNeutralGlow() throws IOException {
        var atlas = ImageIO.read(Path.of("src/main/resources/assets/ae2s_task_submitter/textures/effects/orbit.png")
                .toFile()
        );
        assertThat(atlas.getWidth()).isEqualTo(1024);
        assertThat(atlas.getHeight()).isEqualTo(1024);
        assertThat(atlas.getRGB(576, 832)).isEqualTo(0xFFFFFFFF);
        assertThat(atlas.getRGB(832, 832) >>> 24).isGreaterThan(250);
        assertThat(atlas.getRGB(768, 768) >>> 24).isZero();
        Set<Integer> sheets = new HashSet<>();
        for (int i = 0; i < 7; i++) {
            OrbitPalette palette = OrbitPalette.of(OrbitTheme.fromId(i));
            int left = (int) (1024 * palette.atlasU(0));
            int top = (int) (1024 * palette.atlasV(0));
            assertThat(left).isEqualTo((i % 2) * 512);
            assertThat(top).isEqualTo((i / 2) * 256);
            assertThat(palette.atlasU(1)).isEqualTo((left + 512) / 1024F);
            assertThat(palette.atlasV(0.5F)).isEqualTo((top + 256) / 1024F);
            sheets.add(Arrays.hashCode(atlas.getRGB(left, top, 512, 256, null, 0, 512)));
            assertThat(atlas.getRGB(left + 384, top + 64) >>> 24).as("Mercury").isEqualTo(255);
        }
        assertThat(sheets).hasSize(7);
    }

    private static final class Samples implements OrbitMesh.Sink {

        private boolean transparent;
        private int count;
        private int opaque;
        private double maxHeight;
        private double highestPlanetVertex;
        private long bodies;
        private long reflections;
        private int warning;
        private int refund;
        private double goldRadius;

        @Override
        public void vertex(double x, double y, double z, float u, float v, int argb) {
            if (!(x >= -16 &&
                x <= 32 &&
                y >= 0 &&
                y <= 48 &&
                z >= -16 &&
                z <= 32 &&
                u >= 0 &&
                u <= 1 &&
                v >= 0 &&
                v <= 1)) {
                throw new AssertionError("Vertex outside model or atlas");
            }
            int alpha = argb >>> 24;
            if (alpha < 255 && !this.transparent) {
                if (this.count % 4 != 0) {
                    throw new AssertionError("Split batch inside a quad");
                }
                this.transparent = true;
            } else if (alpha == 255) {
                if (this.transparent) {
                    throw new AssertionError("Opaque vertex after depth writes were disabled");
                }
                this.opaque++;
            }
            this.count++;
            this.maxHeight = Math.max(this.maxHeight, y);
            if (v < 0.5F) {
                this.highestPlanetVertex = Math.max(y, this.highestPlanetVertex);
                this.bodies = 31 * this.bodies + Double.doubleToLongBits(x);
                this.reflections = 31 * this.reflections + argb;
            }
            switch (argb & 0xFFFFFF) {
                case 0xFFAF38 -> this.warning++;
                case 0xFF344F -> this.refund++;
                case 0xFFFFBC -> this.goldRadius = Math.max(this.goldRadius, Math.abs(x - 8));
                default -> {
                }
            }
        }

    }

}
