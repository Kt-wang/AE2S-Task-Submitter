/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.client;

import java.util.ArrayList;
import java.util.List;

import static com.kleinblue.ae2stasksubmitter.client.OrbitMesh.SCALE;
import static com.kleinblue.ae2stasksubmitter.client.OrbitMesh.rgba;
import static com.kleinblue.ae2stasksubmitter.client.OrbitMesh.solid;

/** The rotating armillary, counter-rotating crystal and inclined rings in the prism Blockbench models. */
final class OrbitHologram {

    private static final double TAU = Math.PI * 2;
    private static final double RADIUS = 12.3;
    private static final double TILT = -0.35;
    private static final Model NEAR = new Model(true);
    private static final Model FAR = new Model(false);

    private OrbitHologram() { }

    static void draw(OrbitMesh.Sink sink, double ticks, double center, boolean detailed, double viewX, double viewY,
        double viewZ, float power, float work, int mode, OrbitPalette palette
    ) {
        Model model = detailed ? NEAR : FAR;
        double phase = (ticks % 320) * (TAU / 320);
        double pulse = 0.94 + 0.11 * Math.cos(4 * phase) + 0.18 * work;
        int alert = switch (mode) {
            case OrbitMesh.AMBER -> 0xFFAF38;
            case OrbitMesh.REFUND -> 0xFF344F;
            default -> 0;
        };
        Point view = new Point(viewX, viewY, viewZ);
        double warning = mode == OrbitMesh.REFUND ? 0.69 + 0.31 * Math.cos((ticks % 24) * TAU / 24) : 1;
        Frame frame = new Frame(sink, center, view, palette, alert, warning, power, work, Math.sin(3 * phase),
            Math.cos(3 * phase)
        );
        Basis rings = Basis.rotation(phase, -0.11, TILT);
        Basis globe = Basis.rotation(phase, 0, TILT);
        Basis halo = Basis.rotation(-phase, 0, 0);
        Basis core = Basis.rotation(-2 * phase, 0, 0);
        Basis camera = Basis.camera(view);

        // Depth writes are off. Split each moving layer at the plane through the centre facing the viewer.
        frame.layer(model.rings, rings, false, 1);
        frame.layer(model.grid, globe, false, 1);
        frame.layer(model.halo, halo, false, 1);
        frame.glow(camera, 9.1 * pulse, 9.1 * pulse, palette.hot(), 0.89);
        frame.layer(model.crystal, core, false, pulse);
        frame.layer(model.crystal, core, true, pulse);
        frame.glow(camera, 8.8, 0.52, palette.wire(), 0.58);
        frame.glow(camera, 0.59, 9.1, palette.wire(), 0.5);
        frame.layer(model.halo, halo, true, 1);
        frame.shell(model.shell, camera);
        frame.layer(model.grid, globe, true, 1);
        frame.layer(model.rings, rings, true, 1);
    }

    private static Point polar(double a, double r, double y) {
        return new Point(r * Math.cos(a), y, r * Math.sin(a));
    }

    private static Point sphere(double a, double b, double r) {
        return polar(a, r * Math.cos(b), r * Math.sin(b));
    }

    private static void diamond(List<Face> faces, Kind kind, Point p, double radius, double height, int... rows) {
        Point top = new Point(p.x, p.y + height, p.z);
        Point bottom = new Point(p.x, p.y - height, p.z);
        Point[] rim = {
            new Point(p.x + radius, p.y, p.z),
            new Point(p.x, p.y, p.z + radius),
            new Point(p.x - radius, p.y, p.z),
            new Point(p.x, p.y, p.z - radius)
        };
        for (int i = 0; i < 4; i++) {
            Point a = rim[i];
            Point b = rim[(i + 1) % 4];
            faces.add(new Face(kind, rows[i % rows.length], top, b, a, a));
            faces.add(new Face(kind, rows[(i + 1) % rows.length], bottom, a, b, b));
        }
    }

    private static void patch(List<Face> faces, int row, double a, double b, double top, double bottom, double r) {
        faces.add(new Face(Kind.GRID, row, sphere(a, top, r), sphere(b, top, r), sphere(b, bottom, r),
            sphere(a, bottom, r)
        ));
    }

    private static void latitude(List<Face> faces, int row, double b, double width, double r, int steps) {
        for (int i = 0; i < steps; i++) {
            patch(faces, row, TAU * i / steps, TAU * (i + 1) / steps, b + width / 2, b - width / 2, r);
        }
    }

    private static Face[] makeGrid(boolean detailed) {
        List<Face> faces = new ArrayList<>();
        int steps = detailed ? 40 : 12;
        for (int j = detailed ? -3 : -2; j <= 3; j += detailed ? 1 : 2) {
            double width = j == 0 ? 0.014 : 0.009;
            latitude(faces, j == 0 ? 4 : 2, j * Math.PI / 8, detailed ? width : width * 1.6, RADIUS, detailed ? 64 : 24
            );
        }
        for (int i = 0; i < 12; i += detailed ? 1 : 2) {
            double a = TAU * i / 12;
            double width = detailed ? 0.00767 : 0.011;
            for (int j = 0; j < steps; j++) {
                double b = Math.PI * ((double) j / steps - 0.5);
                patch(faces, i % 3 == 0 ? 3 : 2, a - width, a + width, b + Math.PI / steps, b, RADIUS);
            }
            if (detailed) {
                for (int j = -3; j <= 3; j++) {
                    if ((i + j) % 2 == 0) {
                        diamond(faces, Kind.BEACON, sphere(a, j * Math.PI / 8, RADIUS), 0.175, 0.3, 4, 11);
                    }
                }
            }
        }
        for (int sign = -1; sign <= 1; sign += 2) {
            if (detailed) {
                latitude(faces, 3, sign * (Math.PI / 2 - 0.167), 0.012, 12.34, 36);
            }
            diamond(faces, Kind.BEACON, new Point(0, sign * 12.27, 0), 0.4, 0.66, 11, 4, 11, 3);
        }
        for (int i = 0; i < 72; i += detailed ? 1 : 6) {
            double a = i * TAU / 72;
            double h = i % 6 == 0 ? 0.05 : i % 2 == 0 ? 0.027 : 0.016;
            patch(faces, i % 6 == 0 ? 11 : 7, a - 0.003, a + 0.003, h, -h, RADIUS);
        }
        if (detailed) {
            addDust(faces);
        }
        return faces.toArray(Face[]::new);
    }

    private static void addDust(List<Face> faces) {
        // Reproduce the deterministic sequence used for the 110 stars in the original model.
        int seed = 2303;
        double[] sample = new double[4];
        for (int i = 0; i < 110; i++) {
            for (int j = 0; j < sample.length; j++) {
                seed = 1664525 * seed + 1013904223;
                sample[j] = Integer.toUnsignedLong(seed) * 0x1.0p-32;
            }
            double size = 0.03 + 0.09 * Math.pow(sample[0], 4);
            Point p = sphere(TAU * sample[1], Math.asin(2 * sample[2] - 1), 5 + sample[3] * 6.5);
            diamond(faces, Kind.DUST, p, size, size * 1.7, i % 3 == 0 ? 6 : 7);
        }
    }

    private static Face[] makeCrystal(boolean detailed) {
        List<Face> faces = new ArrayList<>();
        int[] rows = { 11, 4, 3, 4 };
        for (int sign = -1; sign <= 1; sign += 2) {
            Point tip = new Point(0, sign * 3.65, 0);
            for (int i = 0; i < 8; i++) {
                double a = i * TAU / 8;
                boolean major = i % 2 == 0;
                Point left = polar(a, major ? 1.45 : 1.1, 0);
                Point right = polar(a + TAU / 8, major ? 1.1 : 1.45, 0);
                Point shoulder = polar(a + TAU / 16, 0.6, sign * 1.76);
                int row = rows[(i + (sign < 0 ? 1 : 0)) % 4];
                faces.add(new Face(Kind.STAR, row, left, shoulder, right, right));
                faces.add(new Face(Kind.STAR, 11, left, tip, shoulder, shoulder));
                faces.add(new Face(Kind.STAR, major ? 4 : 6, shoulder, tip, right, right));
                faces.add(new Face(Kind.STAR, major ? 11 : 3, polar(a, major ? 3.68 : 2.45, 0), polar(a - 0.17, 1.2, 0),
                    polar(a, 1.11, sign * 0.35), polar(a + 0.17, 1.2, 0)
                ));
            }
            if (detailed) {
                diamond(faces, Kind.STAR, new Point(0, sign * 4.28, 0), 0.22, 0.69, 4, 11, 6, 11);
                diamond(faces, Kind.STAR, new Point(0, sign * 5.29, 0), 0.105, 0.18, 11);
            }
        }
        return faces.toArray(Face[]::new);
    }

    private static Point halo(double a, double r) {
        double z = r * Math.sin(a);
        return new Point(r * Math.cos(a), -z * Math.sin(0.66), z * Math.cos(0.66));
    }

    private static Face[] makeHalo(boolean detailed) {
        List<Face> faces = new ArrayList<>();
        int steps = detailed ? 16 : 5;
        for (int i = 0; i < 4; i++) {
            double start = TAU * i / 4;
            double step = (TAU / 4 - 0.24) / steps;
            for (int j = 0; j < steps; j++) {
                double a = start + 0.12 + j * step;
                faces.add(new Face(Kind.HALO, i % 2 == 0 ? 3 : 6, halo(a, 4.89), halo(a + step, 4.89),
                    halo(a + step, 4.98), halo(a, 4.98)
                ));
            }
            if (detailed) {
                diamond(faces, Kind.BEACON, halo(start, 4.94), 0.19, 0.39, 4, 11, 3, 11);
                diamond(faces, Kind.BEACON, halo(start - 0.146, 4.94), 0.07, 0.1, 7);
                diamond(faces, Kind.BEACON, halo(start + 0.146, 4.94), 0.07, 0.1, 7);
            }
        }
        return faces.toArray(Face[]::new);
    }

    private static Face[] makeRings(boolean detailed) {
        double[] inner = { 14.2, 15.35, 15.84, 16.5, 17.2, 18.1, 18.75 };
        double[] outer = { 15.2, 15.84, 16.5, 16.84, 17.65, 18.35, 19.01 };
        List<Face> faces = new ArrayList<>();
        int steps = detailed ? 64 : 24;
        for (int row = 0; row < inner.length; row++) {
            boolean streak = row == 6;
            if (streak && !detailed) {
                break;
            }
            for (int i = 0; i < steps; i++) {
                if (streak && i % 8 >= 5) {
                    continue;
                }
                double a = TAU * i / steps;
                double b = TAU * (i + 1) / steps;
                faces.add(new Face(streak ? Kind.STREAK : Kind.BAND, streak ? 7 : row, polar(a, inner[row], 0),
                    polar(b, inner[row], 0), polar(b, outer[row], 0), polar(a, outer[row], 0)
                ));
            }
        }
        return faces.toArray(Face[]::new);
    }

    private static Point shell(double angle, double mu) {
        double radius = 12.38 * Math.sqrt(1 - mu * mu);
        return new Point(radius * Math.cos(angle), radius * Math.sin(angle), 12.38 * mu);
    }

    private static Strip[] makeShell(boolean detailed) {
        // Sampling a view-facing hemisphere concentrates the Fresnel gradient at the silhouette.
        double[] samples = detailed
            ? new double[] { 1, 0.75, 0.5, 0.3, 0.15, 0.06, 0 }
            : new double[] { 1, 0.5, 0.2, 0 };
        int steps = detailed ? 64 : 24;
        List<Strip> strips = new ArrayList<>();
        for (int j = 1; j < samples.length; j++) {
            double inner = samples[j - 1];
            double outer = samples[j];
            double from = 0.092 + 0.63 * Math.pow(1 - inner, 2.5);
            double to = 0.092 + 0.63 * Math.pow(1 - outer, 2.5);
            for (int i = 0; i < steps; i++) {
                double a = TAU * i / steps;
                double b = TAU * (i + 1) / steps;
                strips.add(new Strip(shell(a, inner), shell(b, inner), shell(b, outer), shell(a, outer), from, to));
            }
        }
        return strips.toArray(Strip[]::new);
    }

    private enum Kind {

        GRID,
        BEACON,
        DUST,
        STAR,
        HALO,
        BAND,
        STREAK

    }

    private record Point(double x, double y, double z) {

        double dot(Point other) {
            return x * other.x + y * other.y + z * other.z;
        }

    }

    /** Columns of the local-to-model rotation. Each axis is calculated just once per moving layer. */
    private record Basis(Point right, Point up, Point forward) {

        static Basis rotation(double spin, double lean, double tilt) {
            double c = Math.cos(spin);
            double s = Math.sin(spin);
            double ct = Math.cos(tilt);
            double st = Math.sin(tilt);
            double cl = Math.cos(lean);
            double sl = Math.sin(lean);
            return new Basis(new Point(c * ct + s * sl * st, c * st - s * sl * ct, s * cl),
                new Point(-cl * st, cl * ct, sl), new Point(-s * ct + c * sl * st, -s * st - c * sl * ct, c * cl)
            );
        }

        static Basis camera(Point view) {
            double length = Math.sqrt(view.x * view.x + view.z * view.z);
            double x = length > 1e-8 ? view.z / length : 1;
            double z = length > 1e-8 ? -view.x / length : 0;
            return new Basis(new Point(x, 0, z), new Point(z * view.y, length, -x * view.y), view);
        }

    }

    private record Frame(OrbitMesh.Sink sink,
        double center,
        Point view,
        OrbitPalette palette,
        int alert,
        double warning,
        float power,
        float work,
        double twinkleSin,
        double twinkleCos
    ) {

        void layer(Face[] faces, Basis axes, boolean front, double scale) {
            double vx = axes.right.dot(view);
            double vy = axes.up.dot(view);
            double vz = axes.forward.dot(view);
            for (Face face : faces) {
                Point mid = face.mid;
                double depth = mid.x * vx + mid.y * vy + mid.z * vz;
                if ((depth >= 0) != front) {
                    continue;
                }
                int tint = color(face, depth);
                vertex(axes, face.a, tint, scale);
                vertex(axes, face.b, tint, scale);
                vertex(axes, face.c, tint, scale);
                vertex(axes, face.d, tint, scale);
            }
        }

        private int color(Face face, double depth) {
            double facing = 0.5 + 0.5 * depth / (Math.abs(depth) + 1.1);
            int rgb = palette.color(face.row);
            double alpha;
            switch (face.kind) {
                case BAND, STREAK -> {
                    boolean band = face.kind == Kind.BAND;
                    rgb = band ? palette.band(face.row) : rgb;
                    // Fade the part of the far arc seen through the projection.
                    double distanceSq = face.mid.dot(face.mid) - depth * depth;
                    double transmission = depth < 0 ? Math.clamp((distanceSq - 118) / 36, 0.37, 1) : 1;
                    alpha = (band ? 0.94 : 0.88) * transmission;
                    if (alert != 0 && (!band || face.row == 0 || face.row == 3)) {
                        rgb = alert;
                        alpha *= warning;
                    }
                }
                case DUST -> alpha = 0.53 + 0.36 * (twinkleSin * face.cos + twinkleCos * face.sin);
                case HALO -> alpha = 0.5 + 0.44 * facing;
                case BEACON -> alpha = 0.34 + 0.65 * facing;
                case STAR -> alpha = 0.99;
                default -> alpha = 0.13 + 0.83 * facing;
            }
            return rgba(rgb, alpha * power * (1 + work * 0.2));
        }

        private void vertex(Basis axes, Point p, int color, double scale) {
            double x = axes.right.x * p.x + axes.up.x * p.y + axes.forward.x * p.z;
            double y = axes.right.y * p.x + axes.up.y * p.y + axes.forward.y * p.z;
            double z = axes.right.z * p.x + axes.up.z * p.y + axes.forward.z * p.z;
            solid(sink, 8 + SCALE * scale * x, center + SCALE * scale * y, 8 + SCALE * scale * z, color);
        }

        void shell(Strip[] strips, Basis camera) {
            double intensity = power * (1 + 0.34 * work);
            for (Strip strip : strips) {
                int inner = rgba(palette.rim(), intensity * strip.inner);
                int outer = rgba(palette.rim(), intensity * strip.outer);
                vertex(camera, strip.a, inner, 1);
                vertex(camera, strip.b, inner, 1);
                vertex(camera, strip.c, outer, 1);
                vertex(camera, strip.d, outer, 1);
            }
        }

        void glow(Basis camera, double width, double height, int rgb, double alpha) {
            int color = rgba(rgb, alpha * power * (1 + 0.45 * work));
            glowVertex(camera, -width, -height, color);
            glowVertex(camera, width, -height, color);
            glowVertex(camera, width, height, color);
            glowVertex(camera, -width, height, color);
        }

        private void glowVertex(Basis camera, double x, double y, int color) {
            sink.vertex(8 + SCALE * (x * camera.right.x + y * camera.up.x), center + SCALE * y * camera.up.y,
                8 + SCALE * (x * camera.right.z + y * camera.up.z), x < 0 ? 0.751F : 0.874F, y < 0 ? 0.751F : 0.874F,
                color
            );
        }

    }

    private record Face(Kind kind, int row, Point a, Point b, Point c, Point d, Point mid, double cos, double sin) {

        Face(Kind kind, int row, Point a, Point b, Point c, Point d) {
            this(kind, row, a, b, c, d,
                new Point((a.x + b.x + c.x + d.x) / 4, (a.y + b.y + c.y + d.y) / 4, (a.z + b.z + c.z + d.z) / 4),
                kind == Kind.DUST ? Math.cos(a.x + a.y) : 0, kind == Kind.DUST ? Math.sin(a.x + a.y) : 0
            );
        }

    }

    private record Strip(Point a, Point b, Point c, Point d, double inner, double outer) { }

    /** Both meshes are built once, in the original 16-pixels-per-block units, without theme-specific copies. */
    private record Model(Face[] rings, Face[] grid, Face[] halo, Face[] crystal, Strip[] shell) {

        Model(boolean detailed) {
            this(makeRings(detailed), makeGrid(detailed), makeHalo(detailed), makeCrystal(detailed), makeShell(detailed)
            );
        }

    }

}
