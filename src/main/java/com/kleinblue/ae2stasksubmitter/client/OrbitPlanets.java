/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.client;

/** Client-only, opaque bodies from the Blockbench prism orrery. Coordinates are model pixels. */
final class OrbitPlanets {

    private static final double TAU = Math.PI * 2;
    private static final Vec KEY = new Vec().unit(0.739, 0.645, 0.012);
    private static final double[] SUN = daylight();
    private static final double[] BANDS = { 2.56, 2.74, 2.79, 3.53, 3.64, 3.93, 3.965, 4.02 };
    private static final int SEGMENTS = 80;
    private static final Grid[] RINGS = rings(SEGMENTS);
    private static final Grid[] FAR_RINGS = rings(20);

    // The 48 s Blockbench clip repeats the same 24 linear orbit segments three times.
    // Keep their non-uniform timing, the eccentric pivots and the retrograde spin of Venus.
    private static final Body SATURN = new Body(new Orbit(7.963568, 7.971137, 23.24, -23.319382, 10.833188,
            new double[] {
                0,
                15.028155,
                30.058014,
                45.08753,
                60.114681,
                75.137607,
                90.154746,
                105.164933,
                120.167482,
                135.162233,
                150.149554,
                165.130316,
                180.105832,
                195.077768,
                210.048026,
                225.018621,
                239.991547,
                254.968641,
                269.951462,
                284.941184,
                299.938518,
                314.943655,
                329.956259,
                344.975476,
                360
            }
        ),
        new Spin(0, 38, 18, -3), new Globe(2.17, 1.97253, 32, 0, 0, 256, 96)
    );
    private static final Body NEPTUNE = new Body(new Orbit(8.237387, 7.4813, 21.94, -25.38203, 181.276796,
            new double[] {
                0,
                15.10638,
                30.111173,
                45.016059,
                59.829225,
                74.564391,
                89.239647,
                103.876244,
                118.497387,
                133.127036,
                147.788739,
                162.504438,
                177.293272,
                192.170352,
                207.145589,
                222.222643,
                237.398156,
                252.661447,
                267.994852,
                283.374807,
                298.773668,
                314.162101,
                329.511707,
                344.797516,
                360
            }
        ),
        new Spin(11, -6, -29, -2), new Globe(2.03, 1.98737, 32, 0, 96, 256, 80)
    );
    private static final Body MARS = new Body(new Orbit(7.790447, 8.314597, 21, -33.518031, 265.385362,
            new double[] {
                0,
                15.235192,
                30.499279,
                45.773399,
                61.03786,
                76.273768,
                91.464565,
                106.597279,
                121.663393,
                136.659263,
                151.586131,
                166.449777,
                181.25993,
                196.029498,
                210.77371,
                225.509202,
                240.253089,
                255.022024,
                269.831271,
                284.693793,
                299.619384,
                314.613909,
                329.678699,
                344.810205,
                360
            }
        ),
        new Spin(26, 13, 12, -1), new Globe(1.43, 1.43, 24, 0, 176, 128, 64)
    );
    private static final Body VENUS = new Body(new Orbit(7.521338, 7.67253, 21.48, -29.908397, 75.501962,
            new double[] {
                0,
                15.271002,
                30.450234,
                45.526896,
                60.497819,
                75.367104,
                90.145285,
                104.848226,
                119.495881,
                134.111044,
                148.718106,
                163.341854,
                178.00626,
                192.733274,
                207.541571,
                222.445297,
                237.452868,
                252.56593,
                267.778674,
                283.077678,
                298.44248,
                313.846955,
                329.261438,
                344.655358,
                360
            }
        ),
        new Spin(17, -9, 35, 1), new Globe(1.67, 1.67, 24, 128, 176, 128, 64)
    );
    private static final Body MERCURY = new Body(new Orbit(7.733276, 7.271109, 21.56, -33.632623, 309.902702,
            new double[] {
                0,
                14.795871,
                29.723715,
                44.792067,
                60.000068,
                75.336464,
                90.779469,
                106.297813,
                121.853106,
                137.403333,
                152.906984,
                168.327083,
                183.634458,
                198.809786,
                213.844341,
                228.739621,
                243.506192,
                258.162127,
                272.731311,
                287.241784,
                301.72421,
                316.210453,
                330.732214,
                345.319665,
                360
            }
        ),
        new Spin(21, -11, 154, -1), new Globe(1.32, 1.32, 24, 256, 0, 256, 128)
    );
    private static final Body[] BODIES = { SATURN, NEPTUNE, MARS, VENUS, MERCURY };
    private static final ThreadLocal<Buffer> BUFFER = ThreadLocal.withInitial(Buffer::new);

    private OrbitPlanets() { }

    static void draw(OrbitMesh.Sink sink, double ticks, double center, boolean detailed, double eyeX, double eyeY,
        double eyeZ, float power, float work, OrbitPalette palette
    ) {
        double phase = ticks % 320 / 320.0;
        phase -= Math.floor(phase);
        Buffer buffer = BUFFER.get();
        for (Body body : BODIES) {
            body.position(phase, buffer.offset);
            buffer.light.set(body, buffer.offset, eyeX, eyeY, eyeZ, power, work, palette);
            double spin = Math.toRadians(body.spin.start) + TAU * phase * body.spin.turns;
            double cos = Math.cos(spin);
            double sin = Math.sin(spin);
            buffer.draw(sink, detailed ? body.near : body.far, center, cos, sin);
            if (body == SATURN) {
                for (Grid band : detailed ? RINGS : FAR_RINGS) {
                    buffer.draw(sink, band, center, cos, sin);
                }
            }
        }
    }

    private static Grid sphere(Globe globe, int columns) {
        int rows = columns / 2;
        Point[] points = new Point[columns * (rows + 1)];
        float[] u = new float[columns + 1];
        float[] v = new float[rows + 1];
        for (int col = 0; col <= columns; col++) {
            u[col] = (globe.left + 0.5F + (globe.width - 1F) * col / columns) / 512;
        }
        for (int row = 0; row <= rows; row++) {
            v[row] = (globe.top + 0.5F + (globe.height - 1F) * row / rows) / 512;
            double latitude = Math.PI * (0.5 - (double) row / rows);
            double radius = row == 0 || row == rows ? 0 : globe.radius * Math.cos(latitude);
            double y = globe.polar * Math.sin(latitude);
            double length = Math.sqrt(radius * radius + y * y);
            for (int col = 0; col < columns; col++) {
                double angle = TAU * col / columns;
                points[row * columns + col] = new Point(radius * Math.cos(angle), y, radius * Math.sin(angle), length);
            }
        }
        return new Grid(columns, rows, points, u, v, false);
    }

    private static Grid[] rings(int columns) {
        Grid[] rings = new Grid[BANDS.length / 2];
        for (int i = 0; i < rings.length; i++) {
            Point[] points = new Point[2 * columns];
            float[] u = new float[2];
            for (int row = 0; row < 2; row++) {
                double radius = BANDS[i * 2 + row];
                double fraction = (radius - BANDS[0]) / (BANDS[BANDS.length - 1] - BANDS[0]);
                u[row] = (float) ((0.55 + fraction * 254.9) / 512);
                for (int col = 0; col < columns; col++) {
                    double angle = TAU * col / columns;
                    points[row * columns + col] = new Point(radius * Math.cos(angle), 0, radius * Math.sin(angle),
                        radius
                    );
                }
            }
            rings[i] = new Grid(columns, 1, points, u, new float[] { 7.53F / 16, 7.97F / 16 }, true);
        }
        return rings;
    }

    private static double[] daylight() {
        double[] values = new double[1025];
        for (int i = 0; i < values.length; i++) {
            double incidence = i / 512.0 - 1;
            values[i] = Math.pow((incidence + Math.sqrt(incidence * incidence + 0.012)) * 0.5, 0.63);
        }
        return values;
    }

    private static double smooth(double value) {
        double t = Math.max(0, Math.min(1, value));
        return t * t * (3 - 2 * t);
    }

    private static double shadow(double side, double key, double radius) {
        if (side * SATURN.poleLight >= 0) {
            return 0;
        }
        // Project along the sun ray onto Saturn's equatorial plane, retaining the gaps between bands.
        double distance = -side / SATURN.poleLight;
        double hit = Math.sqrt(Math.max(0, radius * radius + distance * (2 * key + distance)));
        double shade = 0;
        for (int i = 0; i < BANDS.length; i += 2) {
            double edge = Math.min(hit - BANDS[i], BANDS[i + 1] - hit);
            shade = Math.max(shade, smooth((edge + 0.055) / 0.11));
        }
        return shade;
    }

    private static final class Vec {

        private double x;
        private double y;
        private double z;

        private Vec unit(double dx, double dy, double dz) {
            double length = Math.sqrt(Math.max(1e-12, dx * dx + dy * dy + dz * dz));
            x = dx / length;
            y = dy / length;
            z = dz / length;
            return this;
        }

        private double dot(double dx, double dy, double dz) {
            return dx * x + dy * y + dz * z;
        }

        private Vec rotated(double dx, double dy, double dz, double tilt, double inclination) {
            double tx = dx * Math.cos(tilt) - dy * Math.sin(tilt);
            double ty = dx * Math.sin(tilt) + dy * Math.cos(tilt);
            double py = ty * Math.cos(inclination) - dz * Math.sin(inclination);
            x = tx * Math.cos(0.35) + py * Math.sin(0.35);
            y = py * Math.cos(0.35) - tx * Math.sin(0.35);
            z = ty * Math.sin(inclination) + dz * Math.cos(inclination);
            return this;
        }

    }

    private record Orbit(double pivotX,
        double pivotZ,
        double radius,
        double inclination,
        double start,
        double[] keys
    ) { }

    private record Spin(double lean, double tilt, double start, int turns) { }

    private record Globe(double radius, double polar, int columns, int left, int top, int width, int height) { }

    private static final class Body {

        private final Orbit orbit;
        private final Spin spin;
        private final Globe globe;
        private final Vec axisX;
        private final Vec pole;
        private final Vec axisZ;
        private final double poleLight;
        private final Grid near;
        private final Grid far;

        private Body(Orbit orbit, Spin spin, Globe globe) {
            this.orbit = orbit;
            this.spin = spin;
            this.globe = globe;
            // The stabilizer cancels the orbit rotation, leaving a fixed spin axis.
            double tilt = Math.toRadians(spin.tilt);
            double inclination = Math.toRadians(orbit.inclination + spin.lean);
            axisX = new Vec().rotated(1, 0, 0, tilt, inclination);
            pole = new Vec().rotated(0, 1, 0, tilt, inclination);
            axisZ = new Vec().rotated(0, 0, 1, tilt, inclination);
            poleLight = KEY.dot(pole.x, pole.y, pole.z);
            near = sphere(globe, globe.columns);
            far = sphere(globe, globe.columns == 32 ? 12 : 8);
        }

        private void position(double phase, Vec offset) {
            double frame = phase * (orbit.keys.length - 1);
            int index = Math.min((int) frame, orbit.keys.length - 2);
            double previous = orbit.keys[index];
            double angle = Math.toRadians(orbit.start + previous + (orbit.keys[index + 1] - previous) * (frame - index)
            );
            double x = (orbit.pivotX - 8 + orbit.radius * Math.cos(angle)) * OrbitMesh.SCALE;
            double z = (orbit.pivotZ - 8 + orbit.radius * Math.sin(angle)) * OrbitMesh.SCALE;
            offset.rotated(x, 0, z, 0, Math.toRadians(orbit.inclination));
        }

    }

    private record Point(double x, double y, double z, double length) { }

    private record Grid(int columns, int rows, Point[] points, float[] u, float[] v, boolean ring) { }

    // Transform and light each shared vertex once, then reuse it across the four adjoining faces.
    private static final class Buffer {

        private final Vec offset = new Vec();
        private final Light light = new Light();
        private final double[] x = new double[SATURN.near.points.length];
        private final double[] y = new double[x.length];
        private final double[] z = new double[x.length];
        private final int[] tint = new int[x.length];

        private void draw(OrbitMesh.Sink sink, Grid grid, double center, double cos, double sin) {
            Body body = light.body;
            for (int i = 0; i < grid.points.length; i++) {
                Point point = grid.points[i];
                double east = cos * point.x + sin * point.z;
                double depth = cos * point.z - sin * point.x;
                double dx = east * body.axisX.x + point.y * body.pole.x + depth * body.axisZ.x;
                double dy = east * body.axisX.y + point.y * body.pole.y + depth * body.axisZ.y;
                double dz = east * body.axisX.z + point.y * body.pole.z + depth * body.axisZ.z;
                x[i] = 8 + offset.x + dx * OrbitMesh.SCALE;
                y[i] = center + offset.y + dy * OrbitMesh.SCALE;
                z[i] = 8 + offset.z + dz * OrbitMesh.SCALE;
                double key = KEY.dot(dx, dy, dz);
                double bounce = Math.max(0, light.star.dot(dx, dy, dz) / point.length);
                tint[i] = grid.ring
                    ? light.ring(key, bounce, point.length)
                    : light.sphere(key, bounce, point, light.eye.dot(dx, dy, dz) / point.length);
            }
            int width = grid.columns;
            for (int row = 0; row < grid.rows; row++) {
                for (int col = 0; col < width; col++) {
                    int left = row * width + col;
                    int right = col == width - 1 ? row * width : left + 1;
                    if (grid.ring) {
                        vertex(sink, left, grid.u[0], grid.v[0]);
                        vertex(sink, right, grid.u[0], grid.v[1]);
                        vertex(sink, right + width, grid.u[1], grid.v[1]);
                        vertex(sink, left + width, grid.u[1], grid.v[0]);
                    } else {
                        float lo = grid.u[col];
                        float hi = grid.u[col + 1];
                        // Collapse the pole edge to the middle UV of the Blockbench triangle.
                        float mid = (lo + hi) * 0.5F;
                        vertex(sink, left, row == 0 ? mid : lo, grid.v[row]);
                        vertex(sink, right, row == 0 ? mid : hi, grid.v[row]);
                        vertex(sink, right + width, row + 1 == grid.rows ? mid : hi, grid.v[row + 1]);
                        vertex(sink, left + width, row + 1 == grid.rows ? mid : lo, grid.v[row + 1]);
                    }
                }
            }
        }

        private void vertex(OrbitMesh.Sink sink, int i, float u, float v) {
            sink.vertex(x[i], y[i], z[i], u, v, tint[i]);
        }

    }

    private static final class Light {

        private final Vec eye = new Vec();
        private final Vec star = new Vec();

        private Body body;
        private OrbitPalette palette;
        private float power;
        private double glowScale;
        private double alignment;
        private double ringFill;
        private double ringLight;

        private void set(Body body, Vec offset, double eyeX, double eyeY, double eyeZ, float power, float work,
            OrbitPalette palette
        ) {
            this.body = body;
            this.palette = palette;
            this.power = power;
            glowScale = 1 + 0.6 * work;
            eye.unit(eyeX - offset.x, eyeY - offset.y, eyeZ - offset.z);
            star.unit(-offset.x, -offset.y, -offset.z);
            alignment = eye.dot(star.x, star.y, star.z);
            ringFill = 0.08 * Math.abs(body.pole.dot(star.x, star.y, star.z));
            ringLight = 0.42 + 0.31 * Math.sqrt(Math.abs(body.poleLight));
        }

        private int sphere(double key, double bounce, Point point, double view) {
            double incidence = key / point.length;
            double sun = SUN[Math.max(0, Math.min(1024, (int) (incidence * 512 + 512.5)))];
            if (body == SATURN) {
                sun *= 1 - 0.36 * shadow(point.y, key, point.length);
            }
            double edge = Math.max(0, 1 - Math.abs(view));
            double rim = edge * edge;
            double level = 0.158 + 0.891 * sun + 0.137 * bounce;
            double scatter = (0.1 + 0.46 * sun + 0.34 * bounce) * rim * edge;
            if (body == NEPTUNE) {
                level += 0.121 * (1 - sun);
                scatter += 0.115 * rim * edge;
            }
            // A moving highlight follows the reflected projector ray. The broader edge light
            // retains the planet's own albedo when multiplied by the fixed-function texture.
            double glint = Math.max(0, 2 * bounce * view - alignment);
            glint *= glint;
            glint *= glint;
            double core = 0.023 + bounce * (0.078 + 0.095 * (1 - Math.max(0, incidence))) +
                0.24 * glint * glint * bounce;
            double halo = rim * (0.28 + 0.29 * bounce);
            return color(level + 0.039 * sun + 0.27 * scatter + 0.008, level + 0.017 * bounce + 0.37 * scatter + 0.016,
                level + 0.075 * bounce - 0.015 * sun + 0.55 * scatter + 0.027, 0.74 * core + 0.69 * halo, 0.26 * core,
                0.31 * halo
            );
        }

        private int ring(double key, double bounce, double radius) {
            double behind = Math.min(0, key);
            double clearance = Math.sqrt(Math.max(0, radius * radius - behind * behind)) / body.globe.radius;
            double sun = smooth((clearance - 0.93) / 0.14);
            double level = 0.36 + sun * ringLight + ringFill;
            double beam = 0.044 + 0.097 * bounce;
            return color(level + 0.025 * sun + 0.008, level + 0.016, level - 0.026 * sun + 0.027, 0.62 * beam, 0,
                0.38 * beam
            );
        }

        private int color(double red, double green, double blue, double rim, double hot, double wire) {
            return 0xFF000000 | channel(red, 16, rim, hot, wire) << 16 | channel(green, 8, rim, hot, wire) << 8 |
                channel(blue, 0, rim, hot, wire);
        }

        private int channel(double base, int shift, double rim, double hot, double wire) {
            double glow = (palette.rim() >> shift & 255) * rim + (palette.hot() >> shift & 255) * hot +
                (palette.wire() >> shift & 255) * wire;
            double value = 255 * base + glow * glowScale * (1 - 0.6 * Math.min(1, base));
            return Math.min(255, (int) (value * power + 0.5));
        }

    }

}
