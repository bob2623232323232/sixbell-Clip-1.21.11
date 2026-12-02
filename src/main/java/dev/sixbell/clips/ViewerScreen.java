package dev.sixbell.clips;

import net.minecraft.class_1068;
import net.minecraft.class_11908;
import net.minecraft.class_11909;
import net.minecraft.class_124;
import net.minecraft.class_2561;
import net.minecraft.class_310;
import net.minecraft.class_332;
import net.minecraft.class_437;
import net.minecraft.class_640;
import net.minecraft.class_7532;
import net.minecraft.class_8685;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.IntConsumer;

/**
 * The replay viewer: fly around a clip, see every hitbox, scrub the timeline, change speed, follow any player, and
 * export what you see as a GIF or video. Drawn with {@link Scene} through {@link GuiCanvas}.
 */
public class ViewerScreen extends class_437 {
    private static final int[] TERRAIN_CAP = {900, 2000, 4200};

    private final Clip clip;
    private final class_437 parent;
    private final Rig rig = new Rig();
    private final Scene.Opt opt = new Scene.Opt();
    private final Scene scene = new Scene();
    private final GuiCanvas canvas = new GuiCanvas();
    private Scene.Pal pal;
    private Theme theme;

    private double tp;
    private boolean playing;
    private int speedIdx = Cfg.speedIdx;
    private int selPid;
    private boolean scrubbing, dragLeft;
    private double lastRawX, lastRawY;
    private boolean haveRaw;
    private Scene.Cam lastCam = new Scene.Cam();
    private float dt;
    private long lastNanos = System.nanoTime();

    private static final class Hit {
        int x, y, w, h;
        IntConsumer act;
    }

    private final List<Hit> hits = new ArrayList<>();
    private int mx, my;
    private int barX, barW, barY;

    public ViewerScreen(Clip clip, class_437 parent) {
        super(class_2561.method_43470("Clip viewer"));
        this.clip = clip;
        this.parent = parent;
        this.selPid = clip.self >= 0 ? clip.self : 0;
        this.playing = Cfg.autoPlay;
        rig.setMode(Rig.FOLLOW, null);
        opt.trailSec = Cfg.trailSec;
        opt.skins = Cfg.skins;
        opt.grid = clip.terrain == null && clip.voxels == null;
        // start at the beginning, or a few seconds before the clip key was pressed if there is a marker near the end
        tp = 0;
    }

    // ---------------------------------------------------------------- helpers
    private static void round(class_332 g, int x, int y, int w, int h, int c) {
        g.method_25294(x + 2, y, x + w - 2, y + h, c);
        g.method_25294(x + 1, y + 1, x + w - 1, y + h - 1, c);
        g.method_25294(x, y + 2, x + w, y + h - 2, c);
    }

    private void text(class_332 g, String s, int x, int y, int c) { g.method_51433(field_22793, s, x, y, c, false); }

    private void bold(class_332 g, String s, int x, int y, int c) {
        g.method_51439(field_22793, class_2561.method_43470(s).method_27692(class_124.field_1067), x, y, c, false);
    }

    private String fit(String s, int maxPx) {
        if (field_22793.method_1727(s) <= maxPx) return s;
        while (s.length() > 1 && field_22793.method_1727(s + "..") > maxPx) s = s.substring(0, s.length() - 1);
        return s + "..";
    }

    private boolean over(int x, int y, int w, int h) { return mx >= x && mx < x + w && my >= y && my < y + h; }

    private void hit(int x, int y, int w, int h, IntConsumer act) {
        Hit k = new Hit();
        k.x = x; k.y = y; k.w = w; k.h = h; k.act = act;
        hits.add(k);
    }

    private boolean onUi(double x, double y) {
        for (Hit h : hits) if (x >= h.x && x < h.x + h.w && y >= h.y && y < h.y + h.h) return true;
        return false;
    }

    /** Bordered translucent panel in the theme colours. */
    private void box(class_332 g, int x, int y, int w, int h) {
        round(g, x - 1, y - 1, w + 2, h + 2, Scene.alpha(theme.accent() & 0xFFFFFF, 0.55f));
        round(g, x, y, w, h, panel());
    }

    private int panel() { return Scene.alpha(theme.bg() & 0xFFFFFF, 0.82f); }

    private void chipBtn(class_332 g, int x, int y, String label, boolean on, IntConsumer act) {
        int w = field_22793.method_1727(label) + 10;
        boolean hv = over(x, y, w, 14);
        int bg = on ? Scene.mix(theme.card(), theme.accent(), 0.8f) : Scene.mix(theme.card(), 0xFFFFFFFF, hv ? 0.14f : 0.04f);
        round(g, x - 1, y - 1, w + 2, 16, Scene.alpha(theme.accent() & 0xFFFFFF, on ? 0.9f : 0.3f));
        round(g, x, y, w, 14, Scene.alpha(bg & 0xFFFFFF, 0.94f));
        text(g, label, x + 5, y + 3, on ? theme.bg() : 0xFFF1F2F8);
        hit(x, y, w, 14, act);
    }

    private int chipW(String label) { return field_22793.method_1727(label) + 14; }

    private int maxTick() { return Math.max(0, clip.frames.size() - 1); }

    private void seek(double t) { tp = Math.max(0, Math.min(maxTick(), t)); }

    private double speed() { return Cfg.SPEEDS[speedIdx]; }

    private static class_8685 skinFor(UUID id) {
        class_310 mc = class_310.method_1551();
        if (mc.method_1562() != null) {
            class_640 info = mc.method_1562().method_2871(id);
            if (info != null) return info.method_52810();
        }
        return class_1068.method_4648(id);
    }

    private void nextPlayer(int dir) {
        Clip.Ent[] es = Scene.entsAt(clip, tp);
        if (es.length == 0) return;
        int at = 0;
        for (int i = 0; i < es.length; i++) if (es[i].pid == selPid) at = i;
        selPid = es[Math.floorMod(at + dir, es.length)].pid;
    }

    private void setMode(int m) { rig.setMode(m, lastCam); }

    // ---------------------------------------------------------------- frame
    @Override
    public void method_25394(class_332 g, int mouseX, int mouseY, float partial) {
        mx = mouseX;
        my = mouseY;
        class_310 mc = class_310.method_1551();
        long now = System.nanoTime();
        dt = Math.min(0.05f, (now - lastNanos) / 1e9f);
        lastNanos = now;
        theme = Theme.byId(Cfg.theme);
        pal = Scene.Pal.of(theme);
        hits.clear();
        int w = field_22789, h = field_22790;

        // ---- time ----
        if (playing) {
            tp += dt * clip.hz * speed();
            if (tp >= maxTick()) { tp = maxTick(); playing = false; }
        }
        boolean left = mc.field_1729.method_1608(), right = mc.field_1729.method_1609();
        if (!left) { scrubbing = false; dragLeft = false; }
        if (scrubbing && left && barW > 0) seek((mx - barX) / (double) barW * maxTick());

        // ---- mouse look: right button, or left drag on empty space (not in free cam) ----
        double rx = mc.field_1729.method_1603(), ry = mc.field_1729.method_1604();
        if (haveRaw && (right || (dragLeft && left && rig.mode != Rig.FREE))) {
            float dx = (float) (rx - lastRawX) * 0.25f, dy = (float) (ry - lastRawY) * 0.25f;
            if (rig.mode == Rig.FREE) {
                rig.free.yaw += dx;
                rig.free.pitch = Math.max(-89f, Math.min(89f, rig.free.pitch + dy));
            } else {
                rig.yawOff += dx;
                rig.pitchOff = Math.max(-80f, Math.min(80f, rig.pitchOff + dy));
            }
        }
        lastRawX = rx;
        lastRawY = ry;
        haveRaw = true;

        // ---- pressing a move key leaves the player and flies free ----
        if (Cfg.autoDetach && rig.mode != Rig.FREE && (Bind.held(GLFW.GLFW_KEY_W) || Bind.held(GLFW.GLFW_KEY_A) || Bind.held(GLFW.GLFW_KEY_S)
                || Bind.held(GLFW.GLFW_KEY_D) || Bind.held(GLFW.GLFW_KEY_E) || Bind.held(GLFW.GLFW_KEY_Q))) setMode(Rig.FREE);

        // ---- free camera movement ----
        if (rig.mode == Rig.FREE) {
            double sp = 9 * dt * (Bind.held(GLFW.GLFW_KEY_LEFT_SHIFT) ? 3 : 1);
            double[] f = Scene.dir(rig.free.yaw, rig.free.pitch);
            double yr = Math.toRadians(rig.free.yaw);
            double rxv = -Math.cos(yr), rzv = -Math.sin(yr);
            double mxv = 0, myv = 0, mzv = 0;
            if (Bind.held(GLFW.GLFW_KEY_W)) { mxv += f[0]; myv += f[1]; mzv += f[2]; }
            if (Bind.held(GLFW.GLFW_KEY_S)) { mxv -= f[0]; myv -= f[1]; mzv -= f[2]; }
            if (Bind.held(GLFW.GLFW_KEY_D)) { mxv += rxv; mzv += rzv; }
            if (Bind.held(GLFW.GLFW_KEY_A)) { mxv -= rxv; mzv -= rzv; }
            if (Bind.held(GLFW.GLFW_KEY_E)) myv += 1;
            if (Bind.held(GLFW.GLFW_KEY_Q)) myv -= 1;
            rig.free.x += mxv * sp; rig.free.y += myv * sp; rig.free.z += mzv * sp;
        }

        // ---- the 3D view ----
        opt.sel = selPid;
        opt.hideSel = rig.mode == Rig.POV;
        opt.terrainRange = Cfg.terrainRange;
        opt.terrainCap = TERRAIN_CAP[Cfg.terrainDetail];
        opt.blockDetail = new int[]{1, 4, 8}[Cfg.terrainDetail];
        opt.fov = Cfg.fov;
        opt.trailSec = Cfg.trailSec;
        Scene.Cam cam = rig.at(clip, tp, selPid);
        lastCam = cam.copy();
        g.method_44379(0, 0, w, h);
        scene.render(clip, tp, cam, opt, pal, canvas.begin(g), 0, 0, w, h);
        g.method_44380();

        drawTop(g, w);
        drawPlayers(g, w, h);
        drawStats(g, w, h);
        drawTimeline(g, w, h);
    }

    private void drawTop(class_332 g, int w) {
        int x = 8, y = 8, maxX = w - 150;
        String[] names = {"Skins", "Hitboxes", "Names", "Trails", "Look rays", "Reach ring", "Terrain", "Grid"};
        for (int i = 0; i < names.length; i++) {
            if (x + chipW(names[i]) > maxX) { x = 8; y += 17; }
            final int idx = i;
            boolean on = switch (i) {
                case 0 -> opt.skins; case 1 -> opt.hitboxes; case 2 -> opt.names; case 3 -> opt.trails; case 4 -> opt.rays;
                case 5 -> opt.reach; case 6 -> opt.terrain; default -> opt.grid;
            };
            chipBtn(g, x, y, names[i], on, b -> toggle(idx));
            x += chipW(names[i]);
        }
        x = 8;
        y += 19;
        for (int i = 0; i < Rig.NAMES.length; i++) {
            if (x + chipW(Rig.NAMES[i]) > maxX) { x = 8; y += 17; }
            final int m = i;
            chipBtn(g, x, y, Rig.NAMES[i], rig.mode == i, b -> setMode(m));
            x += chipW(Rig.NAMES[i]);
        }
        // title and buttons on the right
        String title = fit(clip.name, 130);
        int bx = w - 142;
        box(g, bx, 8, 134, 14);
        text(g, title, bx + 5, 11, 0xFFF1F2F8);
        boolean hc = over(w - 24, 26, 16, 14);
        round(g, w - 24, 26, 16, 14, hc ? 0xFFF87171 : panel());
        text(g, "x", w - 19, 29, 0xFFF1F2F8);
        hit(w - 24, 26, 16, 14, b -> method_25419());
        String ex = Cfg.expFmt == 0 ? "Export GIF" : "Export video";
        int ew = field_22793.method_1727(ex) + 12;
        boolean busy = Exporter.busy;
        chipBtn(g, w - 28 - ew - 4 + 0, 26, busy ? "Cancel " + Exporter.pct + "%" : ex, busy, b -> {
            if (Exporter.busy) Exporter.cancel();
            else Exporter.start(Exporter.job(clip, rig, opt, Cfg.expFmt == 1));
        });
        if (!Exporter.msg.isEmpty() && !busy) {
            String m = fit(Exporter.msg, 260);
            text(g, m, w - 8 - field_22793.method_1727(m), 44, theme.accent2());
        }
        // how to control the camera
        String hint = switch (rig.mode) {
            case Rig.POV -> "Right mouse looks around  |  W A S D leaves the player";
            case Rig.FOLLOW -> "Drag turns the camera, scroll zooms  |  W A S D leaves the player";
            case Rig.ORBIT -> "Drag orbits, scroll zooms  |  W A S D leaves the player";
            default -> "W A S D move, E up, Q down, Shift fast, right mouse look";
        };
        text(g, hint, 10, y + 19, Scene.alpha(0xF1F2F8, 0.7f));
    }

    private void toggle(int i) {
        switch (i) {
            case 0 -> opt.skins = !opt.skins;
            case 1 -> opt.hitboxes = !opt.hitboxes;
            case 2 -> opt.names = !opt.names;
            case 3 -> opt.trails = !opt.trails;
            case 4 -> opt.rays = !opt.rays;
            case 5 -> opt.reach = !opt.reach;
            case 6 -> opt.terrain = !opt.terrain;
            default -> opt.grid = !opt.grid;
        }
    }

    private void drawPlayers(class_332 g, int w, int h) {
        Clip.Ent[] es = Scene.entsAt(clip, tp);
        int pw = 124, x = w - pw - 8, y = 62, rowH = 18;
        int rows = Math.min(es.length, Math.max(1, (h - 120 - y) / rowH));
        if (rows <= 0) return;
        box(g, x - 3, y - 3, pw + 6, rows * rowH + 6);
        for (int i = 0; i < rows; i++) {
            Clip.Ent e = es[i];
            int ry = y + i * rowH;
            boolean sel = e.pid == selPid, hv = over(x, ry, pw, rowH);
            if (sel) round(g, x, ry, pw, rowH - 1, Scene.alpha(theme.accent() & 0xFFFFFF, 0.55f));
            else if (hv) round(g, x, ry, pw, rowH - 1, Scene.alpha(theme.accent() & 0xFFFFFF, 0.2f));
            try {
                String id = e.pid < clip.uuids.size() ? clip.uuids.get(e.pid) : null;
                if (id != null) class_7532.method_52722(g, skinFor(UUID.fromString(id)), x + 2, ry + 3, 12);
            } catch (Exception ignored) {
            }
            int col = e.pid == clip.self ? 0xFF58D26F : 0xFFF1F2F8;
            text(g, fit(clip.nameOf(e.pid) + (e.pid == clip.self ? " (you)" : ""), pw - 44), x + 16, ry + 3, sel ? theme.bg() : col);
            int hpw = Math.max(0, Math.min(pw - 20, Math.round((pw - 20) * Math.min(20f, e.hp) / 20f)));
            g.method_25294(x + 16, ry + 12, x + pw - 4, ry + 14, 0x66000000);
            g.method_25294(x + 16, ry + 12, x + 16 + hpw * (pw - 20) / Math.max(1, pw - 20), ry + 14, e.hp > 10 ? 0xFF58D26F : e.hp > 5 ? 0xFFFFD23F : 0xFFFF5A5A);
            String hp = String.valueOf(Math.round(e.hp));
            text(g, hp, x + pw - 4 - field_22793.method_1727(hp), ry + 3, sel ? theme.bg() : 0xFF9096AE);
            final int pid = e.pid;
            hit(x, ry, pw, rowH, b -> selPid = pid);
        }
    }

    private void drawStats(class_332 g, int w, int h) {
        Clip.Ent[] es = Scene.entsAt(clip, tp);
        Clip.Ent e = Scene.find(es, selPid), me = Scene.find(es, clip.self);
        int bottomY = h - 40;
        int cardH = 0;
        if (e != null) {
            List<String> l = new ArrayList<>();
            l.add(String.format(Locale.ROOT, "Speed   %.1f blocks/s", Scene.speed(clip, selPid, tp)));
            if (me != null && me != e) l.add(String.format(Locale.ROOT, "Distance %.1f m from you", Math.hypot(Math.hypot(e.x - me.x, e.y - me.y), e.z - me.z)));
            l.add(String.format(Locale.ROOT, "Looking  yaw %.0f  pitch %.0f", e.head, e.pitch));
            String it = clip.itemOf(e.item);
            l.add("Holding  " + (it.isEmpty() ? "nothing" : it));
            StringBuilder fl = new StringBuilder();
            if ((e.flags & Clip.Ent.SNEAK) != 0) fl.append("sneaking ");
            if ((e.flags & Clip.Ent.SPRINT) != 0) fl.append("sprinting ");
            if ((e.flags & Clip.Ent.HURT) != 0) fl.append("hurt");
            if (fl.length() > 0) l.add(fl.toString().trim());
            cardH = 16 + l.size() * 11;
            int cw = 190, y = bottomY - cardH;
            box(g, 8, y, cw, cardH);
            bold(g, fit(clip.nameOf(e.pid), cw - 12), 14, y + 4, theme.accent2());
            for (int i = 0; i < l.size(); i++) text(g, fit(l.get(i), cw - 12), 14, y + 16 + i * 11, 0xFFF1F2F8);
        }
        Scene.chatFeed(clip, tp, canvas.begin(g), 8, bottomY - cardH - 6, Math.max(120, w / 2), pal);
    }

    private void drawTimeline(class_332 g, int w, int h) {
        int y = h - 30, bh = 22;
        box(g, 6, y - 4, w - 12, bh + 8);
        // play / pause
        boolean hv = over(10, y, 24, bh);
        round(g, 10, y, 24, bh, hv ? theme.accent2() : theme.accent());
        if (playing) {
            g.method_25294(18, y + 6, 21, y + bh - 6, theme.bg());
            g.method_25294(24, y + 6, 27, y + bh - 6, theme.bg());
        } else {
            for (int i = 0; i < 8; i++) g.method_25294(18 + i, y + 6 + i / 2 + (i > 3 ? 0 : 0), 19 + i, y + bh - 6 - i / 2, theme.bg());
        }
        hit(10, y, 24, bh, b -> togglePlay());
        // -5s / +5s
        chipBtn(g, 38, y + 4, "-5s", false, b -> seek(tp - 5.0 * clip.hz));
        chipBtn(g, 38 + chipW("-5s") + 2, y + 4, "+5s", false, b -> seek(tp + 5.0 * clip.hz));
        int x0 = 38 + chipW("-5s") + chipW("+5s") + 8;
        String clock = Scene.clock(tp / clip.hz) + " / " + Scene.clock(clip.seconds());
        text(g, clock, x0, y + 7, 0xFFF1F2F8);
        barX = x0 + field_22793.method_1727(clock) + 10;
        int spdW = chipW("0.25x") + 4;
        barW = Math.max(40, w - 14 - spdW - barX - 6);
        barY = y + 6;
        g.method_25294(barX, barY, barX + barW, barY + 10, Scene.mix(theme.card(), theme.bg(), 0.4f));
        int fillW = (int) (barW * (maxTick() == 0 ? 0 : tp / maxTick()));
        g.method_25294(barX, barY, barX + fillW, barY + 10, Scene.alpha(theme.accent() & 0xFFFFFF, 0.8f));
        for (Clip.Ev ev : clip.events) {
            int ex = barX + (int) (barW * (maxTick() == 0 ? 0 : Math.min(1.0, ev.tick / (double) maxTick())));
            int c = ev.type == Clip.Ev.HIT ? 0xFFFF5A5A : ev.type == Clip.Ev.MARK ? theme.accent2() : 0xFF9096AE;
            g.method_25294(ex, barY - (ev.type == Clip.Ev.MARK ? 3 : 0), ex + 2, barY + 10 + (ev.type == Clip.Ev.MARK ? 3 : 0), c);
        }
        g.method_25294(barX + fillW - 1, barY - 3, barX + fillW + 2, barY + 13, 0xFFFFFFFF);
        hit(barX, barY - 4, barW, 18, b -> {
            if (b == 0) { scrubbing = true; seek((mx - barX) / (double) barW * maxTick()); }
        });
        String sp = fmt(speed());
        chipBtn(g, w - 10 - spdW, y + 4, sp, false, b -> speedIdx = Math.floorMod(speedIdx + (b == 1 ? -1 : 1), Cfg.SPEEDS.length));
    }

    private static String fmt(double s) { return (s == Math.floor(s) ? String.valueOf((int) s) : String.valueOf(s)) + "x"; }

    private void togglePlay() {
        if (!playing && tp >= maxTick()) tp = 0;
        playing = !playing;
    }

    // ---------------------------------------------------------------- input
    @Override
    public boolean method_25404(class_11908 e) {
        int k = e.comp_4795();
        for (Bind b : Bind.values()) {
            if (!b.viewer || b.key() != k) continue;
            switch (b) {
                case PLAY -> togglePlay();
                case BACK -> { playing = false; seek(Math.floor(tp) - ((e.comp_4797() & GLFW.GLFW_MOD_CONTROL) != 0 ? clip.hz : 1)); }
                case FWD -> { playing = false; seek(Math.floor(tp) + ((e.comp_4797() & GLFW.GLFW_MOD_CONTROL) != 0 ? clip.hz : 1)); }
                case SLOWER -> speedIdx = Math.max(0, speedIdx - 1);
                case FASTER -> speedIdx = Math.min(Cfg.SPEEDS.length - 1, speedIdx + 1);
                case CAM -> setMode((rig.mode + 1) % Rig.NAMES.length);
                case BOXES -> opt.hitboxes = !opt.hitboxes;
                case TRAILS -> opt.trails = !opt.trails;
                case NEXT -> nextPlayer(1);
                default -> { }
            }
            return true;
        }
        return super.method_25404(e);
    }

    @Override
    public boolean method_25402(class_11909 e, boolean doubleClick) {
        double x = e.comp_4798(), y = e.comp_4799();
        int btn = e.method_74245();
        if (btn > 1) return false;
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (x >= h.x && x < h.x + h.w && y >= h.y && y < h.y + h.h) {
                h.act.accept(btn);
                return true;
            }
        }
        if (btn == 0) {
            // click on a player in the 3D view selects them; otherwise start dragging the camera
            Scene.Pick best = null;
            double bd = 22 * 22;
            for (Scene.Pick p : scene.picks) {
                double d = (p.sx - x) * (p.sx - x) + (p.sy - y) * (p.sy - y);
                if (d < bd) { bd = d; best = p; }
            }
            if (best != null) selPid = best.pid;
            else dragLeft = true;
        }
        return true;
    }

    @Override
    public boolean method_25401(double mouseX, double mouseY, double sx, double sy) {
        if (rig.mode == Rig.FREE) rig.free.y += 0; // scroll does nothing in free cam
        else rig.dist = Math.max(1.5f, Math.min(40f, rig.dist - (float) Math.signum(sy) * 0.8f));
        return true;
    }

    @Override
    public void method_25419() {
        Cfg.save();
        class_310.method_1551().method_1507(parent);
    }
}
