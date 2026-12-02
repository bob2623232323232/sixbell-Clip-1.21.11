package dev.sixbell.clips;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Software 3D renderer for a clip: terrain columns, player hitboxes, head boxes, look rays, trails, reach rings and
 * name tags, projected with a plain pinhole camera and drawn through a {@link Canvas}. The same code draws inside the
 * game (rectangles and rotated 1px rectangles) and into a BufferedImage for GIF / video export, and it has no Minecraft
 * classes in it.
 */
public final class Scene {

    /** Minimal 2D drawing surface. Colours are ARGB. */
    public interface Canvas {
        void rect(int x, int y, int w, int h, int argb);

        void line(float x1, float y1, float x2, float y2, int argb, float thick);

        /** Text with a small shadow, top-left at x,y. */
        void text(String s, int x, int y, int argb);

        int textWidth(String s);

        /**
         * A tw x th grid of ARGB texels (0 alpha = skip) drawn on the parallelogram with corner o and edge vectors u (across
         * the whole width) and v (down the whole height).
         */
        void pixels(int[] argb, int tw, int th, float ox, float oy, float ux, float uy, float vx, float vy);
    }

    /** Colours. */
    public static final class Pal {
        public int bg = 0xFF0C1020, bg2 = 0xFF161C33, accent = 0xFF6C8CFF, accent2 = 0xFFB38CFF;
        public int text = 0xFFF1F2F8, muted = 0xFF9096AE;
        public int self = 0xFF58D26F, other = 0xFF6CC8FF, hot = 0xFFFF5A5A, grid = 0xFF3A4670;

        public static Pal of(Theme t) {
            Pal p = new Pal();
            p.bg = mix(t.bg(), 0xFF000000, 0.25f);
            p.bg2 = mix(t.card(), t.accent(), 0.12f);
            p.accent = t.accent();
            p.accent2 = t.accent2();
            p.grid = mix(t.line(), t.accent(), 0.4f);
            return p;
        }
    }

    /** What to draw. */
    public static final class Opt {
        public boolean skins = true, hitboxes = true, names = true, trails = true, rays = true, reach = false, terrain = true, grid = false;
        public int trailSec = 4;
        public int sel = -1;          // player the camera follows / the trail highlights
        public boolean hideSel;       // do not draw the followed player's own box (first person view)
        public double terrainRange = 40;
        public int terrainCap = 2000; // most columns drawn per frame
        public int fov = 70;
        public int blockDetail = 4;   // biggest texture size on block faces: 1, 4 or 8

        public Opt copy() {
            Opt o = new Opt();
            o.skins = skins; o.hitboxes = hitboxes; o.names = names; o.trails = trails; o.rays = rays; o.reach = reach; o.terrain = terrain;
            o.grid = grid; o.trailSec = trailSec; o.sel = sel; o.hideSel = hideSel; o.terrainRange = terrainRange;
            o.terrainCap = terrainCap; o.fov = fov; o.blockDetail = blockDetail;
            return o;
        }
    }

    /** Camera. yaw / pitch in Minecraft degrees (yaw 0 = looking south, positive pitch = looking down). */
    public static final class Cam {
        public double x, y, z;
        public float yaw, pitch;

        public Cam copy() {
            Cam c = new Cam();
            c.x = x; c.y = y; c.z = z; c.yaw = yaw; c.pitch = pitch;
            return c;
        }
    }

    /** Screen position of a player, for clicking on them. */
    public static final class Pick {
        public int pid;
        public float sx, sy;
    }

    public final List<Pick> picks = new ArrayList<>();
    private final java.util.Set<Integer> withSkin = new java.util.HashSet<>();
    private final java.util.Map<Integer, java.awt.image.BufferedImage> fallbacks = new java.util.HashMap<>();

    // ---- camera basis for the frame being drawn ----
    private double cx, cy, cz, fx, fy, fz, rx, ry, rz, ux, uy, uz;
    private float focal, ox, oy;
    private Canvas cv;
    private int vpx, vpy, vpw, vph;
    private final double[] tmp = new double[3];

    private static final double NEAR = 0.05;

    // ---------------------------------------------------------------- helpers
    public static int mix(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        int aa = a >>> 24, ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255;
        int ba = b >>> 24, br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255;
        return ((int) (aa + (ba - aa) * t) << 24) | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }

    public static int alpha(int rgb, float a) {
        return ((int) (Math.max(0, Math.min(1, a)) * 255) << 24) | (rgb & 0xFFFFFF);
    }

    public static float lerpAngle(float a, float b, float t) {
        float d = ((b - a) % 360 + 540) % 360 - 180;
        return a + d * t;
    }

    /** Colour for a player: stable per id, spread around the wheel. */
    public static int playerColor(int pid) {
        float h = ((pid * 0.61803f) % 1f);
        int rgb = java.awt.Color.HSBtoRGB(h, 0.55f, 1f);
        return 0xFF000000 | (rgb & 0xFFFFFF);
    }

    private static void look(float yaw, float pitch, double[] out) {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
        out[0] = -Math.sin(y) * Math.cos(p);
        out[1] = -Math.sin(p);
        out[2] = Math.cos(y) * Math.cos(p);
    }

    /** Look direction of a yaw / pitch pair. */
    public static double[] dir(float yaw, float pitch) {
        double[] d = new double[3];
        look(yaw, pitch, d);
        return d;
    }

    private void setup(Cam cam, int fov, int vx, int vy, int vw, int vh) {
        cx = cam.x; cy = cam.y; cz = cam.z;
        look(cam.yaw, cam.pitch, tmp);
        fx = tmp[0]; fy = tmp[1]; fz = tmp[2];
        double y = Math.toRadians(cam.yaw);
        rx = -Math.cos(y); ry = 0; rz = -Math.sin(y);
        ux = ry * fz - rz * fy; uy = rz * fx - rx * fz; uz = rx * fy - ry * fx;
        focal = (float) (vh / 2.0 / Math.tan(Math.toRadians(fov) / 2.0));
        ox = vx + vw / 2f;
        oy = vy + vh / 2f;
    }

    /** World point to camera space (x right, y up, z forward). */
    private void toCam(double x, double y, double z, double[] o) {
        double dx = x - cx, dy = y - cy, dz = z - cz;
        o[0] = dx * rx + dy * ry + dz * rz;
        o[1] = dx * ux + dy * uy + dz * uz;
        o[2] = dx * fx + dy * fy + dz * fz;
    }

    /** Screen position of a world point, or null when it is behind the camera. */
    private float[] project(double x, double y, double z) {
        toCam(x, y, z, tmp);
        if (tmp[2] < NEAR) return null;
        return new float[]{ox + (float) (tmp[0] / tmp[2] * focal), oy - (float) (tmp[1] / tmp[2] * focal), (float) tmp[2]};
    }

    private void line3(double x1, double y1, double z1, double x2, double y2, double z2, int argb, float thick) {
        double[] a = new double[3], b = new double[3];
        toCam(x1, y1, z1, a);
        toCam(x2, y2, z2, b);
        if (a[2] < NEAR && b[2] < NEAR) return;
        if (a[2] < NEAR) {
            double t = (NEAR - a[2]) / (b[2] - a[2]);
            a[0] += (b[0] - a[0]) * t; a[1] += (b[1] - a[1]) * t; a[2] = NEAR;
        } else if (b[2] < NEAR) {
            double t = (NEAR - b[2]) / (a[2] - b[2]);
            b[0] += (a[0] - b[0]) * t; b[1] += (a[1] - b[1]) * t; b[2] = NEAR;
        }
        float sx1 = ox + (float) (a[0] / a[2] * focal), sy1 = oy - (float) (a[1] / a[2] * focal);
        float sx2 = ox + (float) (b[0] / b[2] * focal), sy2 = oy - (float) (b[1] / b[2] * focal);
        if (Math.abs(sx1) > 20000 || Math.abs(sy1) > 20000 || Math.abs(sx2) > 20000 || Math.abs(sy2) > 20000) return;
        cv.line(sx1, sy1, sx2, sy2, argb, thick);
    }

    private void box3(double x0, double y0, double z0, double x1, double y1, double z1, int argb, float thick) {
        line3(x0, y0, z0, x1, y0, z0, argb, thick); line3(x1, y0, z0, x1, y0, z1, argb, thick);
        line3(x1, y0, z1, x0, y0, z1, argb, thick); line3(x0, y0, z1, x0, y0, z0, argb, thick);
        line3(x0, y1, z0, x1, y1, z0, argb, thick); line3(x1, y1, z0, x1, y1, z1, argb, thick);
        line3(x1, y1, z1, x0, y1, z1, argb, thick); line3(x0, y1, z1, x0, y1, z0, argb, thick);
        line3(x0, y0, z0, x0, y1, z0, argb, thick); line3(x1, y0, z0, x1, y1, z0, argb, thick);
        line3(x1, y0, z1, x1, y1, z1, argb, thick); line3(x0, y0, z1, x0, y1, z1, argb, thick);
    }

    // ---------------------------------------------------------------- frame interpolation
    /** Players at a (fractional) sample position, positions and angles blended between the two nearest samples. */
    public static Clip.Ent[] entsAt(Clip clip, double tp) {
        int n = clip.frames.size();
        if (n == 0) return new Clip.Ent[0];
        tp = Math.max(0, Math.min(n - 1, tp));
        int i0 = (int) Math.floor(tp), i1 = Math.min(n - 1, i0 + 1);
        float f = (float) (tp - i0);
        Clip.Ent[] a = clip.frames.get(i0).ents, b = clip.frames.get(i1).ents;
        Clip.Ent[] out = new Clip.Ent[a.length];
        for (int i = 0; i < a.length; i++) {
            Clip.Ent e = a[i].copy();
            if (f > 0) for (Clip.Ent o : b) {
                if (o.pid != e.pid) continue;
                e.x += (o.x - e.x) * f; e.y += (o.y - e.y) * f; e.z += (o.z - e.z) * f;
                e.yaw = lerpAngle(e.yaw, o.yaw, f); e.head = lerpAngle(e.head, o.head, f);
                e.pitch += (o.pitch - e.pitch) * f; e.hp = o.hp; e.flags = o.flags; e.item = o.item;
                break;
            }
            out[i] = e;
        }
        return out;
    }

    public static Clip.Ent find(Clip.Ent[] l, int pid) {
        for (Clip.Ent e : l) if (e.pid == pid) return e;
        return null;
    }

    /** Horizontal speed in blocks per second over about a quarter of a second. */
    public static double speed(Clip clip, int pid, double tp) {
        int n = clip.frames.size();
        if (n < 2) return 0;
        int i1 = (int) Math.max(1, Math.min(n - 1, Math.round(tp)));
        int i0 = Math.max(0, i1 - Math.max(1, clip.hz / 4));
        Clip.Ent a = find(clip.frames.get(i0).ents, pid), b = find(clip.frames.get(i1).ents, pid);
        if (a == null || b == null || i1 == i0) return 0;
        return Math.hypot(b.x - a.x, b.z - a.z) / ((i1 - i0) / (double) clip.hz);
    }

    // ---------------------------------------------------------------- drawing
    /**
     * Draws the clip at sample position tp as seen from cam into the rectangle vx,vy,vw,vh. Everything is clipped to the
     * rectangle by the caller (scissor / clip rectangle).
     */
    public void render(Clip clip, double tp, Cam cam, Opt o, Pal pal, Canvas c, int vx, int vy, int vw, int vh) {
        this.cv = c;
        vpx = vx; vpy = vy; vpw = vw; vph = vh;
        picks.clear();
        setup(cam, o.fov, vx, vy, vw, vh);
        sky(pal, vx, vy, vw, vh);

        Clip.Ent[] ents = entsAt(clip, tp);
        Clip.Ent self = find(ents, clip.self);
        Clip.Ent sel = o.sel >= 0 ? find(ents, o.sel) : null;
        if (sel == null) sel = self;
        boolean haveVox = o.terrain && clip.voxels != null && clip.voxels.n > 0;
        boolean haveTerrain = !haveVox && o.terrain && clip.terrain != null && clip.terrain.n > 0;

        if (haveVox) voxels(clip, o, pal);
        else if (haveTerrain) terrain(clip.terrain, o, pal, vx, vy, vw, vh);
        if (o.grid || !(haveTerrain || haveVox)) {
            double gy = sel != null ? sel.y : (cam.y - 1.6);
            floorGrid(gy, o.grid ? 0.5f : 0.35f, pal);
        }

        // painter's order: far players first
        Integer[] order = new Integer[ents.length];
        for (int i = 0; i < order.length; i++) order[i] = i;
        final Clip.Ent[] fe = ents;
        Arrays.sort(order, (p, q) -> Double.compare(dist2(fe[q]), dist2(fe[p])));

        if (o.trails) {
            for (int idx : order) {
                Clip.Ent e = ents[idx];
                trail(clip, e.pid, tp, o.trailSec, e.pid == (sel == null ? -2 : sel.pid), e.pid == clip.self);
            }
        }
        int skinned = 0;
        for (int k = order.length - 1; k >= 0; k--) {          // nearest first gets the skin budget
            Clip.Ent e = ents[order[k]];
            boolean near = dist2(e) < 64 * 64;
            boolean isSel = sel != null && e.pid == sel.pid;
            if (isSel && o.hideSel) { order[k] = -1; continue; }
            if (o.skins && near && skinned < 14) { skinned++; withSkin.add(e.pid); }
        }
        for (int idx : order) {
            if (idx < 0) continue;
            Clip.Ent e = ents[idx];
            boolean isSel = sel != null && e.pid == sel.pid;
            if (withSkin.contains(e.pid)) body(clip, e, tp);
            player(clip, e, isSel, e.pid == clip.self, o, pal);
        }
        withSkin.clear();
        hits(clip, tp, ents, pal);
    }

    private double dist2(Clip.Ent e) {
        double dx = e.x - cx, dy = e.y + e.h / 2 - cy, dz = e.z - cz;
        return dx * dx + dy * dy + dz * dz;
    }

    private void sky(Pal pal, int vx, int vy, int vw, int vh) {
        int bands = 28;
        for (int i = 0; i < bands; i++) {
            int y0 = vy + vh * i / bands, y1 = vy + vh * (i + 1) / bands;
            cv.rect(vx, y0, vw, y1 - y0, mix(mix(pal.bg, pal.accent, 0.05f), mix(pal.bg2, pal.accent, 0.22f), (float) Math.pow((i + 0.5f) / bands, 1.4)));
        }
    }

    private void floorGrid(double gy, float a, Pal pal) {
        int span = 14;
        int bx = (int) Math.floor(cx / 2) * 2, bz = (int) Math.floor(cz / 2) * 2;
        int col = alpha(pal.grid, a);
        for (int i = -span; i <= span; i += 2) {
            line3(bx + i, gy, bz - span, bx + i, gy, bz + span, col, 1f);
            line3(bx - span, gy, bz + i, bx + span, gy, bz + i, col, 1f);
        }
    }

    private long[] tKeys = new long[0];
    private float[] tSx = new float[0], tSy = new float[0], tSz = new float[0], tCo = new float[0];

    private void terrain(Clip.Terrain t, Opt o, Pal pal, int vx, int vy, int vw, int vh) {
        double range = o.terrainRange, range2 = range * range;
        int n = t.n;
        if (tKeys.length < n) {
            tKeys = new long[n]; tSx = new float[n]; tSy = new float[n]; tSz = new float[n]; tCo = new float[n];
        }
        int cnt = 0;
        for (int i = 0; i < n; i++) {
            double dx = t.x[i] + 0.5 - cx, dy = t.y[i] - cy, dz = t.z[i] + 0.5 - cz;
            double zc = dx * fx + dy * fy + dz * fz;
            if (zc < 0.4 || dx * dx + dz * dz > range2) continue;
            double xc = dx * rx + dy * ry + dz * rz, yc = dx * ux + dy * uy + dz * uz;
            float sx = ox + (float) (xc / zc * focal), sy = oy - (float) (yc / zc * focal), size = (float) (focal / zc);
            if (sx < vx - size || sx > vx + vw + size || sy < vy - size * 9 || sy > vy + vh + size * 2) continue;
            double d3 = Math.sqrt(dx * dx + dy * dy + dz * dz);
            tSx[i] = sx; tSy[i] = sy; tSz[i] = size;
            tCo[i] = (float) Math.min(1, Math.hypot(dx, dz) / Math.max(0.01, d3));
            tKeys[cnt++] = ((long) (int) Math.min(Integer.MAX_VALUE, zc * 256) << 32) | i;
        }
        Arrays.sort(tKeys, 0, cnt);
        boolean over = cnt > o.terrainCap;
        int fog = pal.bg;
        for (int j = cnt - 1; j >= 0; j--) {          // far to near
            int col = (int) (tKeys[j] & 0xFFFFFFFFL);
            double zc = (tKeys[j] >> 32) / 256.0;
            boolean thin = over && zc > range * 0.45;
            if (thin && ((t.x[col] + t.z[col]) & 1) == 1) continue;   // checkerboard the far columns when there are too many
            float size = tSz[col], sx = tSx[col], sy = tSy[col], co = tCo[col];
            float fade = (float) Math.min(0.85, Math.pow(zc / range, 1.6));
            int base = t.rgb[col] | 0xFF000000;
            int top = mix(base, fog, fade);
            int side = mix(mix(base, 0xFF000000, 0.38f), fog, fade);
            int w = Math.max(1, Math.round((size + 0.6f) * (thin ? 1.45f : 1f)));
            float elev = 1f - co * co;
            int topH = Math.max(1, Math.round(size * (float) Math.sqrt(Math.max(0.04, elev)) * (thin ? 1.45f : 1f) + 0.6f));
            int dropPx = Math.round(t.drop[col] * size * Math.max(0.25f, co));
            int x0 = Math.round(sx - w / 2f), y0 = Math.round(sy - topH / 2f);
            if (dropPx > 0) cv.rect(x0, y0 + topH, w, dropPx, side);
            cv.rect(x0, y0, w, topH, top);
        }
    }

    // ---------------------------------------------------------------- skinned player model
    /** One box of the player model: uv origin, size in skin pixels, min corner and pivot in model pixels (y up from the feet). */
    private record Part(int u, int v, int w, int h, int d, double x, double y, double z, double px, double py, double pz, int kind, double inf) { }

    private static final int HEAD = 0, TORSO = 1, RARM = 2, LARM = 3, RLEG = 4, LLEG = 5;

    private static List<Part> parts(boolean slim, boolean modern) {
        int aw = slim ? 3 : 4;
        List<Part> l = new ArrayList<>();
        l.add(new Part(0, 0, 8, 8, 8, -4, 24, -4, 0, 24, 0, HEAD, 0));
        l.add(new Part(16, 16, 8, 12, 4, -4, 12, -2, 0, 12, 0, TORSO, 0));
        l.add(new Part(40, 16, aw, 12, 4, -4 - aw, 12, -2, -4 - aw / 2.0, 22, 0, RARM, 0));
        l.add(modern ? new Part(32, 48, aw, 12, 4, 4, 12, -2, 4 + aw / 2.0, 22, 0, LARM, 0) : new Part(40, 16, aw, 12, 4, 4, 12, -2, 4 + aw / 2.0, 22, 0, LARM, 0));
        l.add(new Part(0, 16, 4, 12, 4, -4, 0, -2, -2, 12, 0, RLEG, 0));
        l.add(modern ? new Part(16, 48, 4, 12, 4, 0, 0, -2, 2, 12, 0, LLEG, 0) : new Part(0, 16, 4, 12, 4, 0, 0, -2, 2, 12, 0, LLEG, 0));
        // second layer (hat, jacket, sleeves, pants), a little bigger so it sits over the base layer
        l.add(new Part(32, 0, 8, 8, 8, -4, 24, -4, 0, 24, 0, HEAD, 0.5));
        if (modern) {
            l.add(new Part(16, 32, 8, 12, 4, -4, 12, -2, 0, 12, 0, TORSO, 0.25));
            l.add(new Part(40, 32, aw, 12, 4, -4 - aw, 12, -2, -4 - aw / 2.0, 22, 0, RARM, 0.25));
            l.add(new Part(48, 48, aw, 12, 4, 4, 12, -2, 4 + aw / 2.0, 22, 0, LARM, 0.25));
            l.add(new Part(0, 32, 4, 12, 4, -4, 0, -2, -2, 12, 0, RLEG, 0.25));
            l.add(new Part(0, 48, 4, 12, 4, 0, 0, -2, 2, 12, 0, LLEG, 0.25));
        }
        return l;
    }

    /** One textured face waiting to be drawn: ARGB texels plus corner and two edge vectors in world space. */
    private record Face(double key, int[] tex, int tw, int th, double ax, double ay, double az, double ux, double uy, double uz, double vx, double vy, double vz) { }

    /** Draws a player as a textured model: every face of every box is a real grid of skin pixels. */
    private void body(Clip clip, Clip.Ent e, double tp) {
        Clip.Skin sk = clip.skins.get(e.pid);
        java.awt.image.BufferedImage img = sk != null ? sk.img : null;
        boolean slim = sk != null && sk.slim;
        if (img == null) img = fallbacks.computeIfAbsent(e.pid, p -> Skins.fallback(playerColor(p)));
        boolean modern = img.getHeight() >= 64;
        double dist = Math.sqrt(dist2(e));
        double spd = speed(clip, e.pid, tp);
        double swing = Math.min(1.0, spd / 4.3) * 0.9 * Math.sin(tp / clip.hz * 9.0);
        double yaw = Math.toRadians(e.yaw), headRel = Math.toRadians(e.head - e.yaw), pitch = Math.toRadians(e.pitch);
        double cyw = Math.cos(yaw), syw = Math.sin(yaw), chr = Math.cos(headRel), shr = Math.sin(headRel);
        double cp = Math.cos(pitch), sp = Math.sin(pitch);
        List<Face> faces = new ArrayList<>(80);
        for (Part p : parts(slim, modern)) {
            double a = switch (p.kind) { case RARM, LLEG -> swing; case LARM, RLEG -> -swing; default -> 0; };
            double ca = Math.cos(a), sa = Math.sin(a);
            double X0 = p.x - p.inf, Y0 = p.y - p.inf, Z0 = p.z - p.inf, W = p.w + 2 * p.inf, H = p.h + 2 * p.inf, D = p.d + 2 * p.inf;
            double X1 = X0 + W, Y1 = Y0 + H, Z1 = Z0 + D;
            // faces: u0,v0 (texture), tw,th (texels), origin P, U axis, V axis, normal, shade
            double[][] F = {
                    {p.u + p.d, p.v + p.d, p.w, p.h, X0, Y1, Z1, W, 0, 0, 0, -H, 0, 0, 0, 1, 0.92},
                    {p.u + 2 * p.d + p.w, p.v + p.d, p.w, p.h, X1, Y1, Z0, -W, 0, 0, 0, -H, 0, 0, 0, -1, 0.78},
                    {p.u, p.v + p.d, p.d, p.h, X0, Y1, Z0, 0, 0, D, 0, -H, 0, -1, 0, 0, 0.7},
                    {p.u + p.d + p.w, p.v + p.d, p.d, p.h, X1, Y1, Z1, 0, 0, -D, 0, -H, 0, 1, 0, 0, 0.7},
                    {p.u + p.d, p.v, p.w, p.d, X0, Y1, Z0, W, 0, 0, 0, 0, D, 0, 1, 0, 1.0},
                    {p.u + p.d + p.w, p.v, p.w, p.d, X0, Y0, Z1, W, 0, 0, 0, 0, -D, 0, -1, 0, 0.5},
            };
            for (double[] f : F) {
                double[] c = place(p, f[4] + (f[7] + f[10]) / 2, f[5] + (f[8] + f[11]) / 2, f[6] + (f[9] + f[12]) / 2, ca, sa, cp, sp, chr, shr, cyw, syw, e);
                double[] nrm = rotN(p, f[13], f[14], f[15], ca, sa, cp, sp, chr, shr, cyw, syw);
                double dx = cx - c[0], dy = cy - c[1], dz = cz - c[2];
                if (nrm[0] * dx + nrm[1] * dy + nrm[2] * dz <= 0) continue;
                int tw = (int) f[2], th = (int) f[3], u0 = (int) f[0], v0 = (int) f[1];
                int[] tex = new int[tw * th];
                boolean any = false;
                for (int j = 0; j < th; j++) for (int i = 0; i < tw; i++) {
                    int tx = u0 + i, ty = v0 + j;
                    if (tx >= img.getWidth() || ty >= img.getHeight()) continue;
                    int argb = img.getRGB(tx, ty);
                    if (p.inf > 0 ? (argb >>> 24) < 128 : false) continue;
                    int r = (int) ((argb >> 16 & 255) * f[16]), g = (int) ((argb >> 8 & 255) * f[16]), b = (int) ((argb & 255) * f[16]);
                    tex[j * tw + i] = 0xFF000000 | (r << 16) | (g << 8) | b;
                    any = true;
                }
                if (!any) continue;
                double[] A = place(p, f[4], f[5], f[6], ca, sa, cp, sp, chr, shr, cyw, syw, e);
                double[] B = place(p, f[4] + f[7], f[5] + f[8], f[6] + f[9], ca, sa, cp, sp, chr, shr, cyw, syw, e);
                double[] C = place(p, f[4] + f[10], f[5] + f[11], f[6] + f[12], ca, sa, cp, sp, chr, shr, cyw, syw, e);
                faces.add(new Face(dx * dx + dy * dy + dz * dz, tex, tw, th, A[0], A[1], A[2], B[0] - A[0], B[1] - A[1], B[2] - A[2], C[0] - A[0], C[1] - A[1], C[2] - A[2]));
            }
        }
        faces.sort((p, q) -> Double.compare(q.key(), p.key()));
        for (Face f : faces) quad(f.tex(), f.tw(), f.th(), f.ax(), f.ay(), f.az(), f.ux(), f.uy(), f.uz(), f.vx(), f.vy(), f.vz(), 0);
    }

    /** Average of 2x2 blocks, for faces that are smaller than one pixel per texel. */
    private static int[] halve(int[] t, int tw, int th) {
        int nw = (tw + 1) / 2, nh = (th + 1) / 2;
        int[] o = new int[nw * nh];
        for (int j = 0; j < nh; j++) for (int i = 0; i < nw; i++) {
            int a = 0, r = 0, g = 0, b = 0, n = 0;
            for (int dj = 0; dj < 2; dj++) for (int di = 0; di < 2; di++) {
                int x = Math.min(tw - 1, i * 2 + di), y = Math.min(th - 1, j * 2 + dj);
                int c = t[y * tw + x];
                if ((c >>> 24) == 0) continue;
                a += c >>> 24; r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255; n++;
            }
            o[j * nw + i] = n < 2 ? 0 : ((a / n) << 24) | ((r / n) << 16) | ((g / n) << 8) | (b / n);
        }
        return o;
    }

    /** Cuts a textured quad into four and draws each piece. */
    private void split(int[] t, int tw, int th, double ax, double ay, double az, double ux, double uy, double uz, double vx, double vy, double vz, int lvl) {
        int hw = tw >= 2 ? (tw + 1) / 2 : 1, hh = th >= 2 ? (th + 1) / 2 : 1;
        for (int sj = 0; sj < 2; sj++) for (int si = 0; si < 2; si++) {
            int x0 = tw >= 2 ? si * hw : 0, y0 = th >= 2 ? sj * hh : 0;
            int w = Math.min(hw, tw - x0), h = Math.min(hh, th - y0);
            if (w <= 0 || h <= 0) continue;
            int[] sub = new int[w * h];
            for (int j = 0; j < h; j++) System.arraycopy(t, (y0 + j) * tw + x0, sub, j * w, w);
            double fu0 = tw >= 2 ? x0 / (double) tw : si * 0.5, fv0 = th >= 2 ? y0 / (double) th : sj * 0.5;
            double fu = tw >= 2 ? w / (double) tw : 0.5, fv = th >= 2 ? h / (double) th : 0.5;
            quad(sub, w, h, ax + ux * fu0 + vx * fv0, ay + uy * fu0 + vy * fv0, az + uz * fu0 + vz * fv0,
                    ux * fu, uy * fu, uz * fu, vx * fv, vy * fv, vz * fv, lvl + 1);
        }
    }

    /**
     * Draws a texture on a world-space parallelogram (corner a, edges u and v). Close faces are cut into four so the
     * perspective stays right, far faces are averaged down so they do not shimmer.
     */
    private void quad(int[] t, int tw, int th, double ax, double ay, double az, double ux, double uy, double uz, double vx, double vy, double vz, int lvl) {
        double[] a = new double[3], b = new double[3], c = new double[3];
        toCam(ax, ay, az, a);
        toCam(ax + ux, ay + uy, az + uz, b);
        toCam(ax + vx, ay + vy, az + vz, c);
        if (a[2] < NEAR || b[2] < NEAR || c[2] < NEAR) {
            // partly behind the camera: cut it up and draw the pieces that are still in front
            if (lvl >= 4 || (a[2] < NEAR && b[2] < NEAR && c[2] < NEAR && b[2] + c[2] - a[2] < NEAR)) return;
            split(t, tw, th, ax, ay, az, ux, uy, uz, vx, vy, vz, lvl);
            return;
        }
        float sax = ox + (float) (a[0] / a[2] * focal), say = oy - (float) (a[1] / a[2] * focal);
        float sbx = ox + (float) (b[0] / b[2] * focal), sby = oy - (float) (b[1] / b[2] * focal);
        float scx = ox + (float) (c[0] / c[2] * focal), scy = oy - (float) (c[1] / c[2] * focal);
        float pux = sbx - sax, puy = sby - say, pvx = scx - sax, pvy = scy - say;
        float minx = Math.min(Math.min(sax, sbx), Math.min(scx, sbx + pvx)), maxx = Math.max(Math.max(sax, sbx), Math.max(scx, sbx + pvx));
        float miny = Math.min(Math.min(say, sby), Math.min(scy, sby + pvy)), maxy = Math.max(Math.max(say, sby), Math.max(scy, sby + pvy));
        if (maxx < vpx || minx > vpx + vpw || maxy < vpy || miny > vpy + vph) return;
        float ext = Math.max(maxx - minx, maxy - miny);
        if (ext > 9000) return;
        if (lvl < 3 && ext > 56) {
            split(t, tw, th, ax, ay, az, ux, uy, uz, vx, vy, vz, lvl);
            return;
        }
        while ((tw > 1 || th > 1) && (Math.hypot(pux, puy) < tw * 0.9f && tw > 1 || Math.hypot(pvx, pvy) < th * 0.9f && th > 1)) {
            t = halve(t, tw, th);
            tw = (tw + 1) / 2; th = (th + 1) / 2;
        }
        float lu = (float) Math.hypot(pux, puy), lv = (float) Math.hypot(pvx, pvy);
        if (lu < 0.01f || lv < 0.01f) return;
        if (ext < 2.5f) {
            for (int px : t) if ((px >>> 24) != 0) {
                int w = Math.max(1, Math.round(ext + 0.5f));
                cv.rect(Math.round((minx + maxx) / 2 - w / 2f), Math.round((miny + maxy) / 2 - w / 2f), w, w, px | 0xFF000000);
                return;
            }
            return;
        }
        // grow a little so neighbouring faces overlap instead of leaving hairline gaps
        float eux = pux / lu, euy = puy / lu, evx = pvx / lv, evy = pvy / lv;
        cv.pixels(t, tw, th, sax - 0.6f * (eux + evx), say - 0.6f * (euy + evy), pux + 1.2f * eux, puy + 1.2f * euy, pvx + 1.2f * evx, pvy + 1.2f * evy);
    }

    // ---------------------------------------------------------------- block world
    private Clip voxClip;
    private BlockTex.Tex[] voxTex = new BlockTex.Tex[0];
    private boolean[] voxWater = new boolean[0];
    private int voxBg;
    private final java.util.Map<Integer, int[]> shaded = new java.util.HashMap<>();
    private long[] vKeys = new long[0];
    private static final float[] DIR_SHADE = {0.62f, 0.62f, 1f, 0.5f, 0.82f, 0.82f};
    // face origin + u + v for +x, -x, +y, -y, +z, -z (as seen from outside, texture upright)
    private static final int[][] FACE = {
            {1, 1, 1, 0, 0, -1, 0, -1, 0},
            {0, 1, 0, 0, 0, 1, 0, -1, 0},
            {0, 1, 0, 1, 0, 0, 0, 0, 1},
            {0, 0, 1, 1, 0, 0, 0, 0, -1},
            {0, 1, 1, 1, 0, 0, 0, -1, 0},
            {1, 1, 0, -1, 0, 0, 0, -1, 0},
    };

    private void voxels(Clip clip, Opt o, Pal pal) {
        Clip.Voxels v = clip.voxels;
        if (voxClip != clip) {
            voxClip = clip;
            int nb = clip.blocks.size();
            voxTex = new BlockTex.Tex[nb];
            voxWater = new boolean[nb];
            for (int i = 0; i < nb; i++) {
                voxTex[i] = BlockTex.of(clip.blocks.get(i));
                voxWater[i] = clip.blocks.get(i).equals("water");
            }
            shaded.clear();
        }
        if (voxBg != pal.bg) { voxBg = pal.bg; shaded.clear(); }
        double range = o.terrainRange, range2 = range * range;
        int n = v.n;
        if (vKeys.length < n * 6) vKeys = new long[n * 6];
        int cnt = 0;
        for (int i = 0; i < n; i++) {
            int m = v.mask[i];
            if (m == 0) continue;
            double bx = v.x[i], by = v.y[i], bz = v.z[i];
            double dx = bx + 0.5 - cx, dy = by + 0.5 - cy, dz = bz + 0.5 - cz;
            double d2 = dx * dx + dy * dy + dz * dz;
            if (d2 > range2) continue;
            double zc = dx * fx + dy * fy + dz * fz;
            if (zc < -1.8) continue;
            if (zc > 1) {
                double xc = dx * rx + dy * ry + dz * rz, yc = dx * ux + dy * uy + dz * uz;
                float sx = ox + (float) (xc / zc * focal), sy = oy - (float) (yc / zc * focal), size = (float) (focal / zc) * 1.8f + 4;
                if (sx < vpx - size || sx > vpx + vpw + size || sy < vpy - size || sy > vpy + vph + size) continue;
            }
            // sort by the middle of each face, not of the block, so a ledge and the ground in front of it order correctly
            if ((m & 1) != 0 && cx > bx + 1) vKeys[cnt++] = (long) (((dx - 0.5) * (dx - 0.5) + dy * dy + dz * dz) * 8) << 32 | (i * 6L);
            if ((m & 2) != 0 && cx < bx) vKeys[cnt++] = (long) (((dx + 0.5) * (dx + 0.5) + dy * dy + dz * dz) * 8) << 32 | (i * 6L + 1);
            if ((m & 4) != 0 && cy > by + 1) vKeys[cnt++] = (long) ((dx * dx + (dy - 0.5) * (dy - 0.5) + dz * dz) * 8) << 32 | (i * 6L + 2);
            if ((m & 8) != 0 && cy < by) vKeys[cnt++] = (long) ((dx * dx + (dy + 0.5) * (dy + 0.5) + dz * dz) * 8) << 32 | (i * 6L + 3);
            if ((m & 16) != 0 && cz > bz + 1) vKeys[cnt++] = (long) ((dx * dx + dy * dy + (dz - 0.5) * (dz - 0.5)) * 8) << 32 | (i * 6L + 4);
            if ((m & 32) != 0 && cz < bz) vKeys[cnt++] = (long) ((dx * dx + dy * dy + (dz + 0.5) * (dz + 0.5)) * 8) << 32 | (i * 6L + 5);
        }
        Arrays.sort(vKeys, 0, cnt);
        int cap = Math.max(1500, o.terrainCap * 3);
        if (cnt > cap) cnt = cap;
        double eff = cnt == 0 ? range : Math.min(range, Math.sqrt((vKeys[cnt - 1] >> 32) / 8.0) + 2);
        int maxN = Math.max(1, Math.min(8, o.blockDetail));
        for (int k = cnt - 1; k >= 0; k--) {
            int code = (int) (vKeys[k] & 0xFFFFFFFFL);
            int i = code / 6, d = code % 6;
            double dist = Math.sqrt((vKeys[k] >> 32) / 8.0);
            int pi = v.pal[i];
            if (pi < 0 || pi >= voxTex.length) continue;
            int lod = dist < 6 ? 8 : dist < 14 ? 4 : dist < 28 ? 2 : 1;
            lod = Math.min(lod, maxN);
            int fb = (int) Math.min(7, Math.pow(Math.min(1, dist / eff), 1.7) * 0.85 * 8.2);
            int key = ((pi * 6 + d) * 4 + Integer.numberOfTrailingZeros(lod)) * 8 + fb;
            int[] tex = shaded.get(key);
            if (tex == null) {
                int[] src = voxTex[pi].face(d);
                tex = lod >= 16 ? src.clone() : BlockTex.shrink(src, lod);
                float fade = fb / 8.2f;
                for (int q = 0; q < tex.length; q++) {
                    int c = tex[q];
                    int al = voxWater[pi] ? 0xCC : 0xFF;
                    int r = (int) ((c >> 16 & 255) * DIR_SHADE[d]), g = (int) ((c >> 8 & 255) * DIR_SHADE[d]), b = (int) ((c & 255) * DIR_SHADE[d]);
                    int cc = mix(0xFF000000 | (r << 16) | (g << 8) | b, pal.bg | 0xFF000000, fade);
                    tex[q] = (al << 24) | (cc & 0xFFFFFF);
                }
                shaded.put(key, tex);
            }
            int[] fc = FACE[d];
            double bx = v.x[i], by = v.y[i], bz = v.z[i];
            quad(tex, lod, lod, bx + fc[0], by + fc[1], bz + fc[2], fc[3], fc[4], fc[5], fc[6], fc[7], fc[8], 0);
        }
    }

    /** Model-space point (pixels) of a part to world space. */
    private static double[] place(Part p, double mx, double my, double mz, double ca, double sa, double cp, double sp,
                                  double chr, double shr, double cyw, double syw, Clip.Ent e) {
        double x = mx, y = my, z = mz;
        if (p.kind == HEAD) {
            double dy = y - 24, dz = z;                    // head pitch around the neck
            double y2 = dy * cp - dz * sp, z2 = dy * sp + dz * cp;
            y = 24 + y2; z = z2;
            double x2 = x * chr - z * shr, zz = x * shr + z * chr;   // head turn relative to the body
            x = x2; z = zz;
        } else if (p.kind != TORSO && ca != 1.0) {
            double dy = y - p.py, dz = z - p.pz;           // limb swing around its pivot
            y = p.py + dy * ca - dz * sa; z = p.pz + dy * sa + dz * ca;
        }
        double wx = x * cyw - z * syw, wz = x * syw + z * cyw;       // body yaw
        return new double[]{e.x + wx / 16.0, e.y + y / 16.0, e.z + wz / 16.0};
    }

    private static double[] rotN(Part p, double nx, double ny, double nz, double ca, double sa, double cp, double sp,
                                 double chr, double shr, double cyw, double syw) {
        double x = nx, y = ny, z = nz;
        if (p.kind == HEAD) {
            double y2 = y * cp - z * sp, z2 = y * sp + z * cp;
            y = y2; z = z2;
            double x2 = x * chr - z * shr, zz = x * shr + z * chr;
            x = x2; z = zz;
        } else if (p.kind != TORSO && ca != 1.0) {
            double y2 = y * ca - z * sa, z2 = y * sa + z * ca;
            y = y2; z = z2;
        }
        return new double[]{x * cyw - z * syw, y, x * syw + z * cyw};
    }

    private void trail(Clip clip, int pid, double tp, int secs, boolean sel, boolean self) {
        int n = clip.frames.size();
        int end = (int) Math.min(n - 1, Math.floor(tp));
        int start = Math.max(0, end - secs * clip.hz);
        int step = Math.max(1, clip.hz / 10);
        int col = sel ? 0xFFFFFFFF : playerColor(pid);
        double px = 0, py = 0, pz = 0;
        boolean have = false;
        for (int i = start; i <= end; i += step) {
            Clip.Ent e = find(clip.frames.get(i).ents, pid);
            if (e == null) { have = false; continue; }
            if (have) {
                float age = (i - start) / (float) Math.max(1, end - start);
                line3(px, py + 0.03, pz, e.x, e.y + 0.03, e.z, alpha(col, 0.15f + 0.6f * age), sel ? 2f : 1f);
            }
            px = e.x; py = e.y; pz = e.z;
            have = true;
        }
    }

    private void player(Clip clip, Clip.Ent e, boolean sel, boolean self, Opt o, Pal pal) {
        int col = self ? pal.self : playerColor(e.pid);
        if (sel && !self) col = pal.accent2;
        boolean hurt = (e.flags & Clip.Ent.HURT) != 0;
        if (hurt) col = pal.hot;
        double hw = e.w / 2.0;
        if (o.hitboxes) box3(e.x - hw, e.y, e.z - hw, e.x + hw, e.y + e.h, e.z + hw, col, sel ? 2f : 1f);

        double[] d = new double[3];
        look(e.head, e.pitch, d);
        double ex = e.x, ey = e.y + e.eye, ez = e.z;
        if (o.hitboxes) {
            // head box oriented along the look direction
            double[] r = {-Math.cos(Math.toRadians(e.head)), 0, -Math.sin(Math.toRadians(e.head))};
            double[] u = {r[1] * d[2] - r[2] * d[1], r[2] * d[0] - r[0] * d[2], r[0] * d[1] - r[1] * d[0]};
            double s = 0.25;
            double[][] cs = new double[8][3];
            for (int i = 0; i < 8; i++) {
                double a = (i & 1) == 0 ? -s : s, b = (i & 2) == 0 ? -s : s, f = (i & 4) == 0 ? -s : s;
                for (int k = 0; k < 3; k++) cs[i][k] = (k == 0 ? ex : k == 1 ? ey : ez) + r[k] * a + u[k] * b + d[k] * f;
            }
            int hc = mix(col, 0xFFFFFFFF, 0.35f);
            int[][] edges = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
            for (int[] ed : edges) line3(cs[ed[0]][0], cs[ed[0]][1], cs[ed[0]][2], cs[ed[1]][0], cs[ed[1]][1], cs[ed[1]][2], hc, 1f);
        }
        if (o.rays) {
            line3(ex, ey, ez, ex + d[0] * 3, ey + d[1] * 3, ez + d[2] * 3, pal.hot, sel ? 2f : 1f);
            line3(ex + d[0] * 3, ey + d[1] * 3, ez + d[2] * 3, ex + d[0] * 6, ey + d[1] * 6, ez + d[2] * 6, alpha(pal.hot, 0.35f), 1f);
        }
        if (o.reach && sel) {
            int seg = 40;
            double px = e.x + 3, pz = e.z;
            for (int i = 1; i <= seg; i++) {
                double a = i * Math.PI * 2 / seg, nx = e.x + Math.cos(a) * 3, nz = e.z + Math.sin(a) * 3;
                line3(px, e.y + 0.05, pz, nx, e.y + 0.05, nz, alpha(pal.accent2, 0.85f), 1f);
                px = nx; pz = nz;
            }
        }
        float[] top = project(e.x, e.y + e.h + 0.3, e.z), mid = project(e.x, e.y + e.h * 0.5, e.z);
        if (mid != null) {
            Pick p = new Pick();
            p.pid = e.pid; p.sx = mid[0]; p.sy = mid[1];
            picks.add(p);
        }
        if (o.names && top != null) {
            String label = clip.nameOf(e.pid) + "  " + Math.round(e.hp * 10) / 10f;
            int tw = cv.textWidth(label);
            int tx = Math.round(top[0] - tw / 2f), ty = Math.round(top[1] - 8);
            cv.rect(tx - 2, ty - 1, tw + 4, 10, 0x99000000);
            cv.text(label, tx, ty, sel ? pal.accent2 : col);
        }
    }

    /** A line from you to whatever you hit, with the distance, for a moment after each hit. */
    private void hits(Clip clip, double tp, Clip.Ent[] ents, Pal pal) {
        Clip.Ent self = find(ents, clip.self);
        if (self == null) return;
        for (Clip.Ev ev : clip.events) {
            if (ev.type != Clip.Ev.HIT || ev.pid < 0) continue;
            double age = tp - ev.tick;
            if (age < 0 || age > clip.hz * 0.6) continue;
            Clip.Ent t = find(ents, ev.pid);
            if (t == null) continue;
            line3(self.x, self.y + self.eye, self.z, t.x, t.y + t.h * 0.6, t.z, alpha(pal.hot, 1f - (float) (age / (clip.hz * 0.6))), 2f);
            float[] p = project(t.x, t.y + t.h + 0.7, t.z);
            if (p != null) {
                String s = String.format(java.util.Locale.ROOT, "hit %.1f m", ev.val);
                cv.text(s, Math.round(p[0] - cv.textWidth(s) / 2f), Math.round(p[1]), pal.hot);
            }
        }
    }

    // ---------------------------------------------------------------- shared text overlays
    public static String clock(double seconds) {
        int s = (int) Math.max(0, Math.floor(seconds));
        return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }

    /** Chat lines and your hits from the last few seconds, newest at the bottom. Returns how many lines it drew. */
    public static int chatFeed(Clip clip, double tp, Canvas c, int x, int bottomY, int maxPx, Pal pal) {
        List<String> lines = new ArrayList<>();
        List<Integer> cols = new ArrayList<>();
        for (Clip.Ev ev : clip.events) {
            if (ev.type == Clip.Ev.MARK) continue;
            double age = (tp - ev.tick) / clip.hz;
            if (age < 0 || age > 12) continue;
            if (ev.type == Clip.Ev.HIT) {
                lines.add(String.format(java.util.Locale.ROOT, "You hit %s (%.1f m)", ev.text, ev.val));
                cols.add(pal.hot);
            } else {
                lines.add(ev.text);
                cols.add(pal.text);
            }
        }
        int from = Math.max(0, lines.size() - 6);
        int y = bottomY - (lines.size() - from) * 11;
        for (int i = from; i < lines.size(); i++) {
            String s = lines.get(i);
            while (s.length() > 4 && c.textWidth(s) > maxPx) s = s.substring(0, s.length() - 2);
            c.rect(x - 2, y - 1, c.textWidth(s) + 4, 11, 0x88000000);
            c.text(s, x, y, cols.get(i));
            y += 11;
        }
        return lines.size() - from;
    }
}
