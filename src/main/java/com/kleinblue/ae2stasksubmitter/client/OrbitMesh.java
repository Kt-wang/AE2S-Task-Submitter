/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.client;

/**
 * Local coordinates are model pixels, with the lower middle block at 0..16.
 * Opaque quads are emitted first, followed by the translucent projection.
 */
public final class OrbitMesh {

    private static final double TAU = Math.PI * 2;
    private static final double TILT = 0.35;
    private static final double COS = Math.cos(TILT);
    private static final double SIN = Math.sin(TILT);
    // Fit the full span of Saturn's orbit and its rings inside the three-block footprint.
    static final double SCALE = 0.87;
    private static final Orbit RINGS = new Orbit(0.11);

    public static final int NORMAL = 0;
    public static final int AMBER = 1;
    public static final int REFUND = 2;
    private static final int GOLD = 0xFFCF60;
    private static final double DECK = 4.02;

    private OrbitMesh() { }

    /**
     * Eye offsets are model pixels relative to the nominal centre (8, 26, 8). Mechanical time freezes on
     * power loss. The second clock keeps the standby lights running after the projection retracts.
     */
    static void draw(Sink sink, double ticks, float work, boolean powered, boolean detailed, double effects,
        float level, int mode, double eyeX, double eyeY, double eyeZ, OrbitPalette palette
    ) {
        double phase = (ticks % 320) * (TAU / 320);
        double bob = 0.52 * Math.sin(phase * 2);
        double center = 26 + bob;
        float power = powered ? 1 : 0.22F + 0.78F * level;
        int accent = switch (mode) {
            case REFUND -> 0xFF344F;
            case AMBER -> 0xFFAF38;
            default -> palette.wire();
        };
        modules(sink, phase, level, accent, false, palette);
        if (level <= 0) {
            standby(sink, effects, accent);
            return;
        }
        int steps = detailed ? 64 : 32;
        double scan = 8.5 + 32 * level;
        Sink projection = level >= 1 ? sink : new Slice(sink, scan);
        eyeY -= bob;
        OrbitPlanets.draw(projection, ticks, center, detailed, eyeX, eyeY, eyeZ, power, work, palette);

        // Finish all opaque geometry before rendering the semi-transparent globe, rings and beams.
        double length = Math.sqrt(eyeX * eyeX + eyeY * eyeY + eyeZ * eyeZ);
        if (length < 1.0e-6) {
            eyeX = eyeY = 0;
            eyeZ = -1;
            length = 1;
        }
        OrbitHologram.draw(projection, ticks, center, detailed, eyeX / length, eyeY / length, eyeZ / length, power,
            work, mode, palette
        );
        if (level < 1) {
            crossSection(sink, scan, center, steps, power, palette);
        }
        if (work > 0 && powered) {
            success(projection, center, work, steps);
        }
        modules(sink, phase, level, accent, true, palette);
        dial(sink, phase, power, level, accent, mode == NORMAL ? palette.rim() : accent);
        projector(sink, phase, work, detailed, level, scan, accent, palette);
    }

    private static void crossSection(Sink sink, double y, double center, int steps, double power, OrbitPalette palette
    ) {
        double dy = y - center;
        double shell = 12.3 * SCALE;
        if (Math.abs(dy) < shell) {
            double radius = Math.sqrt(shell * shell - dy * dy);
            circle(sink, y, 0, radius, 0, TAU, steps, rgba(palette.rim(), 0.36 * power));
            circle(sink, y, Math.max(0, radius - 0.33), radius + 0.24, 0, TAU, steps, rgba(palette.color(11), power));
            circle(sink, y, radius + 0.65, radius + 0.8, 0, TAU, steps, rgba(palette.wire(), 0.65 * power));
        }
    }

    private static void success(Sink sink, double center, double work, int steps) {
        double progress = 1 - work;
        double radius = 12.6 + progress * 10.45;
        double fade = Math.min(1, work * 5);
        RINGS.band(sink, center, radius - 1.45, radius, 0, TAU, steps, rgba(0xFF971E, 0.54 * fade));
        RINGS.band(sink, center, radius - 0.25, radius + 0.18, 0, TAU, steps, rgba(0xFFFFBC, 0.97 * fade));
        RINGS.band(sink, center, radius + 0.38, radius + 0.56, 0, TAU, steps, rgba(GOLD, 0.82 * fade));
        for (int i = 0; i < 18; i++) {
            double angle = i * TAU / 18;
            double a = radius * Math.cos(angle);
            double b = radius * Math.sin(angle);
            star(sink, 8 + RINGS.x(a, b), center + RINGS.y(a, b), 8 + RINGS.z(b), 0.8 * fade, 0xFFF9A2);
        }
    }

    private static void modules(Sink sink, double phase, double level, int accent, boolean luminous,
        OrbitPalette palette
    ) {
        for (int i = 0; i < 4; i++) {
            double x = (i & 1) == 0 ? -2 : 18;
            double z = (i & 2) == 0 ? -2 : 18;
            double y = 3.21 + (2.4 + 0.46 * Math.sin(phase * 2 + i * TAU / 4)) * level;
            double offset = TAU / 16 + phase * 0.5 + i * TAU / 4;
            if (!luminous) {
                // A small mechanical iris with a silver chamfer and a recessed, octagonal lens.
                for (int step = 0; step < 8; step++) {
                    double angle = offset + step * TAU / 8;
                    double cos = Math.cos(angle);
                    double sin = Math.sin(angle);
                    double next = Math.cos(angle + TAU / 8);
                    double last = Math.sin(angle + TAU / 8);
                    int metal = 0xFF000000 | palette.color(step % 2 == 0 ? 10 : 9);
                    int shell = 0xFF000000 | palette.color(8);
                    int lens = level > 0.08 ? 0xFF000000 | accent : shell;
                    facet(sink, x, z, cos, sin, next, last, y, 1.28, y + 0.43, 1.96, metal);
                    facet(sink, x, z, cos, sin, next, last, y + 0.43, 1.96, y + 0.83, 1.96, lens);
                    facet(sink, x, z, cos, sin, next, last, y + 0.83, 1.96, y + 1.42, 2.22, shell);
                    facet(sink, x, z, cos, sin, next, last, y + 1.42, 2.22, y + 1.75, 1.69, metal);
                    facet(sink, x, z, cos, sin, next, last, y + 1.75, 1.69, y + 1.75, 1.12, shell);
                    facet(sink, x, z, cos, sin, next, last, y + 1.75, 1.12, y + 2.06, 0, lens);
                    facet(sink, x, z, cos, sin, next, last, y, 1.28, y, 0, shell);
                }
            } else {
                glow(sink, x, 3.225, z, 2.45, rgba(accent, level * 0.8));
                glow(sink, x, y + 2.08, z, 2.6, rgba(accent, level * 0.83));
                int base = rgba(accent, level * 0.48);
                int end = rgba(accent, 0);
                for (int j = 0; j < 8; j++) {
                    double a = offset + j * TAU / 8;
                    double b = a + TAU / 8;
                    solid(sink, x + Math.cos(a), y + 1.8, z + Math.sin(a), base);
                    solid(sink, x + Math.cos(b), y + 1.8, z + Math.sin(b), base);
                    solid(sink, 8 + (x - 8) * 0.72 + Math.cos(b) * 0.42, y + 8, 8 + (z - 8) * 0.72 + Math.sin(b) * 0.42,
                        end
                    );
                    solid(sink, 8 + (x - 8) * 0.72 + Math.cos(a) * 0.42, y + 8, 8 + (z - 8) * 0.72 + Math.sin(a) * 0.42,
                        end
                    );
                }
            }
        }
    }

    private static void facet(Sink sink, double x, double z, double a, double b, double c, double d, double y, double r,
        double top, double outer, int color
    ) {
        solid(sink, x + r * a, y, z + r * b, color);
        solid(sink, x + r * c, y, z + r * d, color);
        solid(sink, x + outer * c, top, z + outer * d, color);
        solid(sink, x + outer * a, top, z + outer * b, color);
    }

    private static void standby(Sink sink, double effects, int accent) {
        double pulse = 0.44 + 0.27 * Math.cos(effects * TAU / 60);
        glow(sink, 8, DECK, 8, 4.1, rgba(accent, pulse));
        circle(sink, DECK, 1.73, 1.96, 0, TAU, 32, rgba(accent, pulse));
        for (int i = 0; i < 4; i++) {
            circle(sink, 3.25, 17.9, 18.25, i * TAU / 4 - 0.095, 0.19, 6, rgba(accent, pulse));
        }
    }

    private static void dial(Sink sink, double phase, double power, double level, int accent, int rim) {
        double y = 3.34 + 0.74 * level;
        double strength = power * Math.min(1, level * 4);
        circle(sink, y, 8.23, 8.42, 0, TAU, 64, rgba(accent, strength * 0.86));
        circle(sink, y, 11.61, 11.68, 0, TAU, 64, rgba(accent, strength * 0.77));
        for (int i = 0; i < 64; i++) {
            double start = phase + i * TAU / 64;
            boolean major = i % 8 == 0;
            double inner = major ? 9.2 : i % 2 == 0 ? 10.12 : 10.58;
            circle(sink, y, inner, 11.22, start, major ? 0.054 : 0.019, 1,
                rgba(major ? 0xECFFFF : accent, strength * (major ? 0.98 : 0.78))
            );
            if (major) {
                circle(sink, y, 8.72, 9.06, i * TAU / 64 - phase, 0.48, 6, rgba(rim, strength * 0.83));
                circle(sink, 3.25, 18.18, 18.38, i * TAU / 64 - 0.15, 0.3, 6, rgba(accent, strength * 0.71));
            }
        }
        glow(sink, 8, DECK, 8, 6.82, rgba(accent, strength * 0.89));
    }

    static void glow(Sink sink, double x, double y, double z, double radius, int color) {
        sink.vertex(x - radius, y, z - radius, 0.751F, 0.751F, color);
        sink.vertex(x + radius, y, z - radius, 0.874F, 0.751F, color);
        sink.vertex(x + radius, y, z + radius, 0.874F, 0.874F, color);
        sink.vertex(x - radius, y, z + radius, 0.751F, 0.874F, color);
    }

    private static void circle(Sink sink, double y, double inner, double outer, double start, double length, int steps,
        int color
    ) {
        for (int i = 0; i < steps; i++) {
            double a = start + length * i / steps;
            double b = start + length * (i + 1) / steps;
            facet(sink, 8, 8, Math.cos(a), Math.sin(a), Math.cos(b), Math.sin(b), y, inner, y, outer, color);
        }
    }

    private static void projector(Sink sink, double phase, float work, boolean detailed, double level, double scan,
        int accent, OrbitPalette palette
    ) {
        double intensity = Math.min(1, level * 3);
        double limit = Math.min(scan, 18);
        int count = detailed ? 24 : 12;
        for (int i = 0; i < count; i++) {
            double angle = TAU * i / count + phase;
            double next = angle + TAU / count;
            double a = Math.cos(angle);
            double b = Math.sin(angle);
            double c = Math.cos(next);
            double d = Math.sin(next);
            int start = rgba(accent, (0.24 + work * 0.34) * intensity);
            int end = rgba(palette.rim(), 0.015 * intensity);
            solid(sink, 8 + a * 2.5, DECK, 8 + b * 2.5, start);
            solid(sink, 8 + c * 2.5, DECK, 8 + d * 2.5, start);
            solid(sink, 8 + c * 9, limit, 8 + d * 9, end);
            solid(sink, 8 + a * 9, limit, 8 + b * 9, end);
            if (i % 3 == 0) {
                int line = rgba(accent, (0.52 + 0.4 * work) * intensity);
                solid(sink, 8 + a * 2, DECK, 8 + b * 2, line);
                solid(sink, 8 + a * 2.35, DECK, 8 + b * 2.35, line);
                solid(sink, 8 + a * 5.3, Math.min(16, limit), 8 + b * 5.3, end);
                solid(sink, 8 + a * 5, Math.min(16, limit), 8 + b * 5, end);
            }
            if (detailed) {
                double rise = (phase * 4 / TAU + i * 0.417) % 1;
                double radius = 3.1 + rise * 4.7;
                star(sink, 8 + a * radius, DECK + rise * (limit - DECK), 8 + b * radius,
                    0.45 * intensity * Math.sin(rise * Math.PI), palette.color(6)
                );
            }
        }
    }

    private static void star(Sink sink, double x, double y, double z, double r, int color) {
        int bright = rgba(color, 0.97);
        int edge = rgba(color, 0.13);
        double size = r * 0.25;
        solid(sink, x - size, y, z, bright);
        solid(sink, x, y + r, z, edge);
        solid(sink, x + size, y, z, bright);
        solid(sink, x, y - r, z, edge);
        solid(sink, x - r, y, z, edge);
        solid(sink, x, y + size, z, bright);
        solid(sink, x + r, y, z, edge);
        solid(sink, x, y - size, z, bright);
        solid(sink, x, y, z - size, bright);
        solid(sink, x, y + r, z, edge);
        solid(sink, x, y, z + size, bright);
        solid(sink, x, y - r, z, edge);
    }

    static int rgba(int color, double alpha) {
        return color | Math.min(254, Math.max(0, (int) (alpha * 255))) << 24;
    }

    static void solid(Sink sink, double x, double y, double z, int argb) {
        sink.vertex(x, y, z, 0.5625F, 0.8125F, argb);
    }

    @FunctionalInterface
    public interface Sink {

        void vertex(double x, double y, double z, float u, float v, int argb);

    }

    /** Clip quads against the horizontal scan plane only during boot and shutdown.
     * Interpolate UVs at the cut so a partially projected planet keeps its spherical shape. */
    private static final class Slice implements Sink {

        private final Sink target;
        private final double height;
        private final Vertex[] input = { new Vertex(), new Vertex(), new Vertex(), new Vertex() };
        private final Vertex[] output = new Vertex[6];
        private final Vertex[] crossings = { new Vertex(), new Vertex(), new Vertex(), new Vertex() };

        private int count;

        private Slice(Sink target, double height) {
            this.target = target;
            this.height = height;
        }

        @Override
        public void vertex(double x, double y, double z, float u, float v, int argb) {
            this.input[this.count++].set(x, y, z, u, v, argb);
            if (this.count == 4) {
                this.count = 0;
                this.emit();
            }
        }

        private void emit() {
            int end = 0;
            int cut = 0;
            Vertex last = this.input[3];
            for (Vertex point : this.input) {
                if ((last.y <= this.height) != (point.y <= this.height)) {
                    Vertex intersection = this.crossings[cut++];
                    double part = (this.height - last.y) / (point.y - last.y);
                    intersection.set(last.x + (point.x - last.x) * part, this.height,
                        last.z + (point.z - last.z) * part, (float) (last.u + (point.u - last.u) * part),
                        (float) (last.v + (point.v - last.v) * part), last.color
                    );
                    this.output[end++] = intersection;
                }
                if (point.y <= this.height) {
                    this.output[end++] = point;
                }
                last = point;
            }
            // A cut face can be a triangle, quad or pentagon. Repeat the last vertex of a triangle for GL_QUADS.
            for (int i = 1; i + 1 < end; i += 2) {
                this.output[0].emit(this.target);
                this.output[i].emit(this.target);
                this.output[i + 1].emit(this.target);
                this.output[Math.min(end - 1, i + 2)].emit(this.target);
            }
        }

    }

    private static final class Vertex {

        private double x;
        private double y;
        private double z;
        private float u;
        private float v;
        private int color;

        private void set(double x, double y, double z, float u, float v, int color) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.u = u;
            this.v = v;
            this.color = color;
        }

        private void emit(Sink sink) {
            sink.vertex(this.x, this.y, this.z, this.u, this.v, this.color);
        }

    }

    private static final class Orbit {

        private final double sin;
        private final double cos;

        private Orbit(double tilt) {
            this.sin = Math.sin(tilt);
            this.cos = Math.cos(tilt);
        }

        private double x(double a, double b) {
            return a * COS + b * this.sin * SIN;
        }

        private double y(double a, double b) {
            return b * this.sin * COS - a * SIN;
        }

        private double z(double b) {
            return b * this.cos;
        }

        private void band(Sink sink, double center, double inner, double outer, double start, double length, int steps,
            int color
        ) {
            double last = Math.cos(start);
            double prior = Math.sin(start);
            double delta = length / steps;
            double cosStep = Math.cos(delta);
            double sinStep = Math.sin(delta);
            for (int i = 0; i < steps; i++) {
                double next = last * cosStep - prior * sinStep;
                double after = last * sinStep + prior * cosStep;
                this.point(sink, center, inner, last, prior, color);
                this.point(sink, center, outer, last, prior, color);
                this.point(sink, center, outer, next, after, color);
                this.point(sink, center, inner, next, after, color);
                last = next;
                prior = after;
            }
        }

        private void point(Sink sink, double center, double r, double a, double b, int color) {
            solid(sink, 8 + this.x(a, b) * r, center + this.y(a, b) * r, 8 + this.z(b) * r, color);
        }

    }

}
