package dev.sixbell.clips;

import net.minecraft.class_11908;
import net.minecraft.class_11909;
import net.minecraft.class_124;
import net.minecraft.class_2561;
import net.minecraft.class_310;
import net.minecraft.class_332;
import net.minecraft.class_437;
import org.lwjgl.glfw.GLFW;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntConsumer;

/**
 * The Sixbell Clips panel. Same look as the Sixbell Studios panel (glowing rounded window, sidebar, chips, cards, theme
 * tiles), but with one tab only: Settings. Inside Settings the chips switch between Theme, Keybinds, Time, Clips, Display
 * and More. Drawn in immediate mode: every frame registers its click areas as it draws.
 */
public class PanelScreen extends class_437 {
    private static final String[] CHIPS = {"Theme", "Keybinds", "Time", "Clips", "Display", "More"};
    private static final int TH_H = 44, TH_GAP = 6, AH = 16;

    private final class_437 parent;
    private Theme theme = Theme.byId(Cfg.theme);
    private int cAccent, cAccent2, cBg, cCard, cLine;
    private boolean colorsInit;
    private final FX fx = new FX();
    private float time, dt, openT, tabT = 0f;
    private long lastNanos = System.nanoTime();
    private int chip = 0;
    private final Map<String, Float> eased = new HashMap<>();

    private static final class Hit {
        int x, y, w, h;
        IntConsumer act;
    }

    private final List<Hit> hits = new ArrayList<>();
    private int mx, my;

    // layout of the frame being drawn
    private int pw, ph, px, py, cx, cw, top, bottom;

    private Bind listening;
    private String status = "";
    private long statusAt;
    private int themeScroll, clipScroll, selClip = -1;
    private List<Clip.Info> clips = new ArrayList<>();
    private String confirm = "";
    private long confirmAt;

    public PanelScreen(class_437 parent) {
        super(class_2561.method_43470("Sixbell Clips"));
        this.parent = parent;
        refreshClips();
    }

    // ---------------------------------------------------------------- small helpers
    private static final int TEXT = 0xFFF1F2F8, GREEN = 0xFF34D399, RED = 0xFFF87171;

    private static int mix(int a, int b, float t) { return Scene.mix(a, b, t); }

    private static int alpha(int rgb, float a) { return Scene.alpha(rgb, a); }

    private static float eo(float t) {
        t = Math.max(0f, Math.min(1f, t));
        float u = 1f - t;
        return 1f - u * u * u;
    }

    private float stag(int i) { return eo((tabT - Math.min(i, 12) * 0.04f) / 0.55f); }

    private float ease(String key, float target, float speed) {
        float v = eased.getOrDefault(key, target);
        v += (target - v) * Math.min(1f, dt * speed);
        eased.put(key, v);
        return v;
    }

    private static void round(class_332 g, int x, int y, int w, int h, int c) {
        g.method_25294(x + 2, y, x + w - 2, y + h, c);
        g.method_25294(x + 1, y + 1, x + w - 1, y + h - 1, c);
        g.method_25294(x, y + 2, x + w, y + h - 2, c);
    }

    private static void disc(class_332 g, int x, int y, int r, int c) {
        for (int dy = -r; dy <= r; dy++) {
            int dx = (int) Math.sqrt(r * r - dy * dy);
            g.method_25294(x - dx, y + dy, x + dx + 1, y + dy + 1, c);
        }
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

    private int muted() { return mix(TEXT, cBg, 0.5f); }

    private void card(class_332 g, int x, int y, int w, int h) {
        round(g, x, y, w, h, cLine);
        round(g, x + 1, y + 1, w - 2, h - 2, cCard);
    }

    private void toggleSwitch(class_332 g, int x, int y, float sw) {
        round(g, x, y, 26, 12, mix(mix(cCard, TEXT, 0.15f), cAccent, sw));
        round(g, x + 1 + (int) (14 * sw), y + 1, 10, 10, 0xFFFFFFFF);
    }

    private void say(String s) {
        status = s;
        statusAt = System.currentTimeMillis();
    }

    private void hit(int x, int y, int w, int h, IntConsumer act) {
        Hit k = new Hit();
        k.x = x; k.y = y; k.w = w; k.h = h; k.act = act;
        hits.add(k);
    }

    private boolean over(int x, int y, int w, int h) { return mx >= x && mx < x + w && my >= y && my < y + h; }

    private void restartEntrance() { tabT = 0; }

    private void refreshClips() {
        clips = Clip.list(Cfg.clipsDir());
        if (selClip >= clips.size()) selClip = clips.size() - 1;
        if (selClip < 0 && !clips.isEmpty()) selClip = 0;
    }

    private static String ago(long ms) {
        long s = Math.max(0, (System.currentTimeMillis() - ms) / 1000);
        if (s < 60) return "just now";
        if (s < 3600) return (s / 60) + " min ago";
        if (s < 86400) return (s / 3600) + " h ago";
        return (s / 86400) + " d ago";
    }

    private static String size(long b) {
        return b < 1024 * 1024 ? Math.max(1, b / 1024) + " KB" : String.format(Locale.ROOT, "%.1f MB", b / 1048576.0);
    }

    // ---------------------------------------------------------------- reusable widgets
    /** A settings row: label on the left, a switch or a value on the right. Left click = next / toggle, right click = previous. */
    private void opt(class_332 g, String id, int x, int y, int w, String label, String value, boolean on, IntConsumer click) {
        boolean hv = over(x, y, w, AH);
        float h = ease("oh" + id, hv ? 1 : 0, 14);
        round(g, x, y, w, AH, alpha(cAccent, 0.06f + 0.12f * h));
        text(g, label, x + 8, y + 4, TEXT);
        if (value != null) text(g, value, x + w - 8 - field_22793.method_1727(value), y + 4, cAccent2);
        else toggleSwitch(g, x + w - 8 - 26, y + 2, ease("os" + id, on ? 1 : 0, 16));
        hit(x, y, w, AH, click);
    }

    private void button(class_332 g, String id, int x, int y, int w, int h, String label, boolean primary, int col, Runnable r) {
        boolean hv = over(x, y, w, h);
        float e = ease("b" + id, hv ? 1 : 0, 14);
        int base = col != 0 ? col : primary ? cAccent : mix(cCard, TEXT, 0.12f);
        if (primary) round(g, x - 1, y - 1, w + 2, h + 2, alpha(cAccent2, 0.25f * e));
        round(g, x, y, w, h, mix(base, primary ? cAccent2 : TEXT, (primary ? 0.5f : 0.15f) * e));
        int fg = primary ? cBg : TEXT;
        bold(g, label, x + (w - field_22793.method_1727(label) - 1) / 2, y + (h - 8) / 2, fg);
        hit(x, y, w, h, b -> { if (b == 0) r.run(); });
    }

    // ---------------------------------------------------------------- frame
    @Override
    public void method_25394(class_332 g, int mouseX, int mouseY, float partial) {
        mx = mouseX;
        my = mouseY;
        long now = System.nanoTime();
        dt = Math.min(0.05f, (now - lastNanos) / 1e9f);
        lastNanos = now;
        time += dt;
        openT = Math.min(1f, openT + dt * 3f);
        tabT = Math.min(1f, tabT + dt * 2.2f);
        if (!status.isEmpty() && System.currentTimeMillis() - statusAt > 6000) status = "";
        if (!confirm.isEmpty() && System.currentTimeMillis() - confirmAt > 3000) confirm = "";

        theme = Theme.byId(Cfg.theme);
        if (!colorsInit) { cAccent = theme.accent(); cAccent2 = theme.accent2(); cBg = theme.bg(); cCard = theme.card(); cLine = theme.line(); colorsInit = true; }
        float k = Math.min(1f, dt * 6f);
        cAccent = mix(cAccent, theme.accent(), k); cAccent2 = mix(cAccent2, theme.accent2(), k);
        cBg = mix(cBg, theme.bg(), k); cCard = mix(cCard, theme.card(), k); cLine = mix(cLine, theme.line(), k);

        hits.clear();
        pw = Math.min(field_22789 - 24, 560);
        ph = Math.min(field_22790 - 16, 340);
        px = (field_22789 - pw) / 2;
        py = (field_22790 - ph) / 2;
        cx = px + 120;
        cw = pw - 128;
        top = py + 34;
        bottom = py + ph - 36;

        super.method_25394(g, mouseX, mouseY, partial);

        float pulse = Cfg.glow ? 0.5f + 0.5f * (float) Math.sin(time * 1.6f) : 0.5f;
        for (int i = 5; i >= 1; i--) round(g, px - i, py - i, pw + 2 * i, ph + 2 * i, alpha(cAccent, (0.10f + 0.10f * pulse) / i));
        round(g, px, py, pw, ph, mix(cAccent, cBg, 0.45f));
        round(g, px + 1, py + 1, pw - 2, ph - 2, alpha(cBg, 0.96f));

        g.method_44379(px + 1, py + 1, px + pw - 1, py + ph - 1);
        if (Cfg.anim) {
            fx.update(dt, theme, pw, ph, Cfg.intensity);
            fx.draw(g, field_22793, theme, px, py, pw, ph);
        }
        int seg = 90, sx = px + (int) ((time * 70) % (pw + seg)) - seg;
        for (int i = 0; i < seg; i += 2) {
            int xx = sx + i;
            if (xx > px && xx < px + pw) g.method_25294(xx, py + 1, xx + 2, py + 2, alpha(cAccent2, (i / (float) seg) * 0.9f));
        }
        g.method_44380();

        drawSidebar(g);
        drawHeader(g);

        float e = eo(tabT);
        int saveCx = cx;
        cx = saveCx + (int) ((1f - e) * 24f);
        g.method_44379(saveCx - 2, top - 2, saveCx + cw + 2, bottom + 2);
        drawChips(g);
        int y0 = top + 22;
        switch (chip) {
            case 0 -> themePage(g, y0);
            case 1 -> keysPage(g, y0);
            case 2 -> timePage(g, y0);
            case 3 -> clipsPage(g, y0);
            case 4 -> displayPage(g, y0);
            default -> morePage(g, y0);
        }
        g.method_44380();
        cx = saveCx;
        drawBottom(g);
    }

    private void drawSidebar(class_332 g) {
        round(g, px + 6, py + 6, 106, ph - 12, mix(cCard, cBg, 0.3f));
        disc(g, px + 25, py + 23, 11, alpha(cAccent, 0.25f));
        disc(g, px + 25, py + 23, 8, cAccent);
        disc(g, px + 25, py + 23, 4, cAccent2);
        bold(g, "Clips", px + 42, py + 19, TEXT);
        // the one tab: Settings
        int ty = py + 44, tw = 94, th = 24;
        round(g, px + 12, ty, tw, th, alpha(cAccent, 0.95f));
        g.method_25294(px + 12, ty + 6, px + 14, ty + th - 6, cAccent2);
        gear(g, px + 24, ty + th / 2, cBg, cAccent);
        text(g, "Settings", px + 40, ty + (th - 8) / 2, cBg);
        // little recorder card at the bottom of the sidebar
        int wy = py + ph - 52;
        round(g, px + 10, wy, 98, 40, mix(cCard, cBg, 0.1f));
        boolean rec = Recorder.isRecording();
        disc(g, px + 20, wy + 11, 3, rec ? (System.currentTimeMillis() / 600 % 2 == 0 ? 0xFFFF4A4A : 0xFF7A2A2A) : muted());
        text(g, rec ? "Recording" : "Idle", px + 28, wy + 7, TEXT);
        text(g, rec ? Scene.clock(Recorder.bufferedSeconds()) + " / " + Scene.clock(Cfg.bufferSec) : "Join a world", px + 16, wy + 21, muted());
    }

    private void gear(class_332 g, int x, int y, int c, int bg) {
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            int tx = x + (int) Math.round(Math.cos(a) * 6), ty = y + (int) Math.round(Math.sin(a) * 6);
            g.method_25294(tx - 1, ty - 1, tx + 2, ty + 2, c);
        }
        disc(g, x, y, 5, c);
        disc(g, x, y, 2, bg);
    }

    private void drawHeader(class_332 g) {
        float e = eo(tabT);
        g.method_51439(field_22793, class_2561.method_43470("Settings").method_27692(class_124.field_1067),
                cx + (int) ((1f - e) * 14f), py + 12, alpha(TEXT, Math.max(0.08f, e)), false);
        class_310 mc = class_310.method_1551();
        String name = mc.method_1548().method_1676();
        int closeX = px + pw - 26;
        int nameW = field_22793.method_1727(name) + 16;
        int nameX = closeX - 8 - nameW;
        round(g, nameX, py + 8, nameW, 20, mix(cCard, cBg, 0.2f));
        disc(g, nameX + 8, py + 18, 3, cAccent2);
        text(g, name, nameX + 14, py + 14, TEXT);
        String pill = Recorder.isRecording() ? "REC " + Scene.clock(Recorder.bufferedSeconds()) : "Ready";
        int stW = field_22793.method_1727(pill) + 26, stX = nameX - 8 - stW;
        if (stX > cx + 80) {
            round(g, stX, py + 8, stW, 20, mix(cCard, cBg, 0.2f));
            disc(g, stX + 10, py + 18, 3, Recorder.isRecording() ? 0xFFFF4A4A : GREEN);
            text(g, pill, stX + 18, py + 14, mix(TEXT, cBg, 0.15f));
        }
        boolean hc = over(closeX, py + 10, 16, 16);
        round(g, closeX, py + 10, 16, 16, hc ? RED : cCard);
        text(g, "x", closeX + 5, py + 14, TEXT);
        hit(closeX, py + 10, 16, 16, b -> method_25419());
    }

    private void drawChips(class_332 g) {
        int chipX = cx + 2;
        for (int i = 0; i < CHIPS.length; i++) {
            int w = field_22793.method_1727(CHIPS[i]) + 14;
            float sel = ease("chip" + i, chip == i ? 1 : 0, 14);
            round(g, chipX, top, w, 16, mix(cCard, cAccent, 0.15f + 0.8f * sel));
            text(g, CHIPS[i], chipX + 7, top + 4, mix(TEXT, cBg, sel));
            final int idx = i;
            hit(chipX, top, w, 16, b -> {
                if (chip == idx) return;
                chip = idx;
                listening = null;
                restartEntrance();
                if (idx == 3) refreshClips();
            });
            chipX += w + 4;
        }
    }

    private void drawBottom(class_332 g) {
        int y = py + ph - 28;
        String msg = !status.isEmpty() ? status : Exporter.busy ? Exporter.msg + " " + Exporter.pct + "%"
                : "Keys: Options > Controls > Key Binds  |  right click goes back on a value";
        text(g, fit(msg, cw - 190), cx + 2, y + 8, muted());
        int bw = 82, bh = 20;
        int bx2 = cx + cw - bw;
        button(g, "clip", bx2, y, bw, bh, "Clip now", true, 0, () -> {
            Recorder.requestClip(class_310.method_1551());
            say(Recorder.isRecording() ? "Saving the last " + Cfg.bufferSec + " seconds..." : "Join a world first");
        });
        button(g, "last", bx2 - bw - 6, y, bw, bh, "Open latest", false, 0, () -> {
            say("Opening the latest clip...");
            ClipsMod.openLatest(this);
        });
    }

    // ---------------------------------------------------------------- pages
    private int themeCols() { return 4; }

    private int tileW() { return (cw - 8 - 6 * (themeCols() - 1)) / themeCols(); }

    private int themeMax() {
        int rows = (Theme.ALL.size() + themeCols() - 1) / themeCols();
        return Math.max(0, rows * (TH_H + TH_GAP) - (bottom - (top + 22)));
    }

    private void themePage(class_332 g, int y0) {
        int gw = tileW(), area0 = y0, area1 = bottom;
        g.method_44379(cx - 2, area0, cx + cw + 2, area1);
        for (int i = 0; i < Theme.ALL.size(); i++) {
            Theme t = Theme.ALL.get(i);
            int col = i % themeCols(), row = i / themeCols();
            int x = cx + 2 + col * (gw + 6), y = y0 + row * (TH_H + TH_GAP) - themeScroll + (int) ((1f - stag(row)) * 12f);
            if (y + TH_H < area0 || y > area1) continue;
            boolean sel = t.id().equalsIgnoreCase(Cfg.theme);
            boolean hv = over(x, y, gw, TH_H) && my >= area0 && my < area1;
            float sv = ease("th" + i, sel ? 1 : 0, 12), hh = ease("thh" + i, hv ? 1 : 0, 14);
            round(g, x - 1, y - 1, gw + 2, TH_H + 2, mix(t.line(), cAccent, 0.25f * hh + 0.85f * sv));
            round(g, x, y, gw, TH_H, t.bg());
            g.method_25294(x + 3, y + 3, x + gw - 3, y + 5, t.accent());
            g.method_25294(x + gw / 2, y + 3, x + gw - 3, y + 5, t.accent2());
            round(g, x + 4, y + 9, 12, TH_H - 22, t.card());
            disc(g, x + 10, y + 14, 2, t.accent());
            round(g, x + 20, y + 10, gw - 28, 6, t.card());
            round(g, x + 20, y + 19, (gw - 28) * 2 / 3, 6, t.card());
            bold(g, fit(t.name(), gw - 8), x + 5, y + TH_H - 12, mix(TEXT, t.accent(), 0.35f));
            if (sel) {
                disc(g, x + gw - 9, y + TH_H - 9, 4, t.accent());
                g.method_25294(x + gw - 11, y + TH_H - 9, x + gw - 9, y + TH_H - 7, t.bg());
                g.method_25294(x + gw - 9, y + TH_H - 7, x + gw - 6, y + TH_H - 10, t.bg());
            }
            final int idx = i;
            if (my >= area0 && my < area1 || true) hit(x, Math.max(y, area0), gw, Math.min(y + TH_H, area1) - Math.max(y, area0), b -> {
                if (b != 0) return;
                Cfg.theme = Theme.ALL.get(idx).id();
                Cfg.save();
                say("Theme: " + Theme.ALL.get(idx).name());
            });
        }
        g.method_44380();
    }

    private void keysPage(class_332 g, int y0) {
        int dw = (cw - 8) / 2, rx = cx + dw + 8;
        int rowsR = 0;
        for (Bind b : Bind.values()) if (b.viewer) rowsR++;
        int chR = 24 + Math.max(rowsR, 8) * 18 + 4;
        int la = (int) ((1f - stag(0)) * 14f), lb = (int) ((1f - stag(1)) * 14f);
        card(g, cx, y0 + la, dw, chR);
        card(g, rx, y0 + lb, dw, chR);
        bold(g, "Clip keys", cx + 8, y0 + 7 + la, TEXT);
        bold(g, "In the replay viewer", rx + 8, y0 + 7 + lb, TEXT);
        int ly = y0 + 22 + la, ry = y0 + 22 + lb;
        for (Bind b : Bind.values()) { keyRow(g, b, rx + 6, ry, dw - 12); ry += 18; }
        text(g, fit("Clip now, Open settings and", dw - 16), cx + 8, ly, TEXT);
        text(g, fit("Open latest clip are normal Minecraft", dw - 16), cx + 8, ly + 11, TEXT);
        text(g, fit("keys: Options > Controls > Key Binds,", dw - 16), cx + 8, ly + 22, TEXT);
        text(g, fit("under Miscellaneous (Sixbell Clips).", dw - 16), cx + 8, ly + 33, TEXT);
        text(g, fit("Defaults: K clip, J settings, U latest.", dw - 16), cx + 8, ly + 48, muted());
        text(g, fit("Click a viewer key, then press the new one.", dw - 16), cx + 8, ly + 66, muted());
        text(g, fit("Esc cancels, Delete unbinds it.", dw - 16), cx + 8, ly + 77, muted());
        ly += 66;
        button(g, "resetkeys", cx + 8, ly + 26, 80, 16, "Reset keys", false, 0, () -> {
            Bind.resetAll();
            Cfg.save();
            listening = null;
            say("Keys reset to the defaults");
        });
    }

    private void keyRow(class_332 g, Bind b, int x, int y, int w) {
        boolean wait = listening == b;
        boolean hv = over(x, y, w, AH);
        float h = ease("kh" + b.name(), hv || wait ? 1 : 0, 14);
        round(g, x, y, w, AH, alpha(cAccent, 0.06f + 0.12f * h));
        text(g, b.label, x + 8, y + 4, TEXT);
        String v = wait ? "press a key..." : Bind.name(b.key());
        int vw = field_22793.method_1727(v) + 10;
        round(g, x + w - 6 - vw, y + 2, vw, AH - 4, wait ? cAccent : mix(cCard, TEXT, 0.14f));
        text(g, v, x + w - 6 - vw + 5, y + 4, wait ? cBg : cAccent2);
        hit(x, y, w, AH, btn -> { listening = wait ? null : b; if (listening != null) say("Press the new key for \"" + b.label + "\""); });
    }

    private void timePage(class_332 g, int y0) {
        int dw = (cw - 8) / 2, rx = cx + dw + 8, ch = 6 * 18 + 28;
        int la = (int) ((1f - stag(0)) * 14f), lb = (int) ((1f - stag(1)) * 14f);
        card(g, cx, y0 + la, dw, ch);
        bold(g, "Recording", cx + 8, y0 + 7 + la, TEXT);
        int x = cx + 6, w = dw - 12, y = y0 + 22 + la;
        opt(g, "buf", x, y, w, "Clip length", Cfg.bufferSec + " s", false, b -> { Cfg.bufferSec = Cfg.cycle(Cfg.BUFFERS, Cfg.bufferSec, b == 1 ? -1 : 1); Cfg.save(); });
        opt(g, "post", x, y + 18, w, "Keep going after press", Cfg.postRoll == 0 ? "Off" : Cfg.postRoll + " s", false, b -> { Cfg.postRoll = Cfg.cycle(Cfg.POSTROLLS, Cfg.postRoll, b == 1 ? -1 : 1); Cfg.save(); });
        opt(g, "hz", x, y + 36, w, "Sample rate", Cfg.sampleHz + " per second", false, b -> { Cfg.sampleHz = Cfg.sampleHz >= 20 ? 10 : 20; Cfg.save(); });
        opt(g, "rad", x, y + 54, w, "Players recorded", Cfg.radius == 0 ? "Everyone" : "within " + Cfg.radius + " m", false, b -> { Cfg.radius = Cfg.cycle(Cfg.RADII, Cfg.radius, b == 1 ? -1 : 1); Cfg.save(); });
        text(g, fit("Held in memory only.", dw - 16), cx + 8, y + 76, muted());
        text(g, fit("A file is written when you clip.", dw - 16), cx + 8, y + 87, muted());

        card(g, rx, y0 + lb, dw, ch);
        bold(g, "Playback and export", rx + 8, y0 + 7 + lb, TEXT);
        x = rx + 6;
        y = y0 + 22 + lb;
        opt(g, "spd", x, y, w, "Start speed", fmtSpeed(Cfg.SPEEDS[Cfg.speedIdx]), false, b -> { Cfg.speedIdx = Math.floorMod(Cfg.speedIdx + (b == 1 ? -1 : 1), Cfg.SPEEDS.length); Cfg.save(); });
        opt(g, "trl", x, y + 18, w, "Trail length", Cfg.trailSec + " s", false, b -> { Cfg.trailSec = Cfg.cycle(Cfg.TRAILS, Cfg.trailSec, b == 1 ? -1 : 1); Cfg.save(); });
        opt(g, "auto", x, y + 36, w, "Play when opened", null, Cfg.autoPlay, b -> { Cfg.autoPlay = !Cfg.autoPlay; Cfg.save(); });
        opt(g, "fmt", x, y + 54, w, "Export as", Cfg.expFmt == 0 ? "GIF" : "Video (.avi)", false, b -> { Cfg.expFmt = 1 - Cfg.expFmt; Cfg.save(); });
        opt(g, "res", x, y + 72, w, "Export size", Cfg.RES_NAMES[Cfg.expRes], false, b -> { Cfg.expRes = Math.floorMod(Cfg.expRes + (b == 1 ? -1 : 1), Cfg.RES.length); Cfg.save(); });
        opt(g, "fps", x, y + 90, w, "Export frames per second", String.valueOf(Cfg.FPS[Cfg.expFps]), false, b -> { Cfg.expFps = Math.floorMod(Cfg.expFps + (b == 1 ? -1 : 1), Cfg.FPS.length); Cfg.save(); });
    }

    private static String fmtSpeed(double s) { return (s == Math.floor(s) ? String.valueOf((int) s) : String.valueOf(s)) + "x"; }

    private void displayPage(class_332 g, int y0) {
        int dw = (cw - 8) / 2, rx = cx + dw + 8, ch = 6 * 18 + 26;
        int la = (int) ((1f - stag(0)) * 14f), lb = (int) ((1f - stag(1)) * 14f);
        String[] amt = {"Low", "Medium", "High"};
        card(g, cx, y0 + la, dw, ch);
        bold(g, "Panel", cx + 8, y0 + 7 + la, TEXT);
        int x = cx + 6, w = dw - 12, y = y0 + 22 + la;
        opt(g, "anim", x, y, w, "Animations", null, Cfg.anim, b -> { Cfg.anim = !Cfg.anim; Cfg.save(); });
        opt(g, "part", x, y + 18, w, "Particle amount", amt[Cfg.intensity], false, b -> { Cfg.intensity = Math.floorMod(Cfg.intensity + (b == 1 ? -1 : 1), 3); Cfg.save(); });
        opt(g, "glow", x, y + 36, w, "Glow pulse", null, Cfg.glow, b -> { Cfg.glow = !Cfg.glow; Cfg.save(); });

        card(g, rx, y0 + lb, dw, ch);
        bold(g, "Replay viewer", rx + 8, y0 + 7 + lb, TEXT);
        x = rx + 6;
        y = y0 + 22 + lb;
        opt(g, "tq", x, y, w, "Terrain quality", amt[Cfg.terrainDetail], false, b -> { Cfg.terrainDetail = Math.floorMod(Cfg.terrainDetail + (b == 1 ? -1 : 1), 3); Cfg.save(); });
        opt(g, "tr", x, y + 18, w, "Terrain distance", Cfg.terrainRange + " blocks", false, b -> { Cfg.terrainRange = Math.max(16, Math.min(96, Cfg.terrainRange + (b == 1 ? -8 : 8))); Cfg.save(); });
        opt(g, "fov", x, y + 36, w, "Field of view", Cfg.fov + "", false, b -> { Cfg.fov = Math.max(40, Math.min(110, Cfg.fov + (b == 1 ? -5 : 5))); Cfg.save(); });
        opt(g, "skin", x, y + 54, w, "Show player skins", null, Cfg.skins, b -> { Cfg.skins = !Cfg.skins; Cfg.save(); });
        opt(g, "detach", x, y + 72, w, "W A S D leaves the player", null, Cfg.autoDetach, b -> { Cfg.autoDetach = !Cfg.autoDetach; Cfg.save(); });
        text(g, fit("Lower quality = smoother on weak PCs.", dw - 16), rx + 8, y + 94, muted());
    }

    private void morePage(class_332 g, int y0) {
        int dw = (cw - 8) / 2, rx = cx + dw + 8, ch = 6 * 18 + 26;
        int la = (int) ((1f - stag(0)) * 14f), lb = (int) ((1f - stag(1)) * 14f);
        card(g, cx, y0 + la, dw, ch);
        bold(g, "What gets recorded", cx + 8, y0 + 7 + la, TEXT);
        int x = cx + 6, w = dw - 12, y = y0 + 22 + la;
        opt(g, "rt", x, y, w, "Terrain around you", null, Cfg.recTerrain, b -> { Cfg.recTerrain = !Cfg.recTerrain; Cfg.save(); });
        opt(g, "rc", x, y + 18, w, "Chat", null, Cfg.recChat, b -> { Cfg.recChat = !Cfg.recChat; Cfg.save(); });
        opt(g, "rh", x, y + 36, w, "Your hits and reach", null, Cfg.recHits, b -> { Cfg.recHits = !Cfg.recHits; Cfg.save(); });
        opt(g, "keep", x, y + 54, w, "Keep at most", Cfg.maxClips + " clips", false, b -> { Cfg.maxClips = Cfg.cycle(Cfg.KEEP, Cfg.maxClips, b == 1 ? -1 : 1); Cfg.save(); });
        opt(g, "rv", x, y + 72, w, "Real gameplay video (.avi)", null, Cfg.recVideo, b -> { Cfg.recVideo = !Cfg.recVideo; Gameplay.clear(); Cfg.save(); });
        text(g, fit("Players and hitboxes are always on.", dw - 16), cx + 8, y + 94, muted());
        text(g, fit("Oldest clips are deleted past the limit.", dw - 16), cx + 8, y + 105, muted());

        card(g, rx, y0 + lb, dw, ch);
        bold(g, "Notifications", rx + 8, y0 + 7 + lb, TEXT);
        x = rx + 6;
        y = y0 + 22 + lb;
        opt(g, "hr", x, y, w, "REC indicator", null, Cfg.hudRec, b -> { Cfg.hudRec = !Cfg.hudRec; Cfg.save(); });
        opt(g, "hc", x, y + 18, w, "Indicator corner", Cfg.CORNERS[Cfg.hudCorner], false, b -> { Cfg.hudCorner = Math.floorMod(Cfg.hudCorner + (b == 1 ? -1 : 1), 4); Cfg.save(); });
        opt(g, "ts", x, y + 36, w, "Pop-up when saved", null, Cfg.toast, b -> { Cfg.toast = !Cfg.toast; Cfg.save(); });
        opt(g, "cm", x, y + 54, w, "Chat message when saved", null, Cfg.chatMsg, b -> { Cfg.chatMsg = !Cfg.chatMsg; Cfg.save(); });
        text(g, fit("Clips: .minecraft/sixbell-clips", dw - 16), rx + 8, y + 76, muted());
    }

    private void clipsPage(class_332 g, int y0) {
        int lw = Math.max(150, (int) (cw * 0.56f)), rx = cx + lw + 8, rw = cw - lw - 8;
        int rowH = 30, area1 = bottom;
        if (clips.isEmpty()) {
            card(g, cx, y0, cw, 60);
            bold(g, "No clips yet", cx + 10, y0 + 10, TEXT);
            text(g, fit("Join a world and press your clip key to save the last " + Cfg.bufferSec + " seconds.", cw - 20), cx + 10, y0 + 26, muted());
            text(g, fit("Clips show up here and open in the replay viewer.", cw - 20), cx + 10, y0 + 38, muted());
            return;
        }
        card(g, cx, y0, lw, area1 - y0);
        g.method_44379(cx + 2, y0 + 2, cx + lw - 2, area1 - 2);
        int maxScroll = Math.max(0, clips.size() * rowH - (area1 - y0 - 8));
        clipScroll = Math.max(0, Math.min(maxScroll, clipScroll));
        for (int i = 0; i < clips.size(); i++) {
            Clip.Info c = clips.get(i);
            int y = y0 + 4 + i * rowH - clipScroll;
            if (y + rowH < y0 || y > area1) continue;
            boolean sel = i == selClip, hv = over(cx + 4, y, lw - 8, rowH - 2) && my >= y0 && my < area1;
            float sv = ease("cs" + i, sel ? 1 : 0, 14), hh = ease("ch" + i, hv ? 1 : 0, 14);
            round(g, cx + 4, y, lw - 8, rowH - 2, mix(mix(cCard, cAccent, 0.08f * hh), cAccent, 0.35f * sv));
            if (sv > 0.3f) g.method_25294(cx + 4, y + 4, cx + 6, y + rowH - 6, cAccent2);
            bold(g, fit(c.name.isEmpty() ? c.file.getName() : c.name, lw - 24), cx + 12, y + 4, TEXT);
            text(g, fit(Scene.clock(c.seconds()) + "  -  " + size(c.size) + "  -  " + ago(c.created), lw - 24), cx + 12, y + 16, muted());
            final int idx = i;
            hit(cx + 4, Math.max(y, y0), lw - 8, Math.min(y + rowH - 2, area1) - Math.max(y, y0), b -> { selClip = idx; confirm = ""; });
        }
        g.method_44380();

        Clip.Info c = selClip >= 0 && selClip < clips.size() ? clips.get(selClip) : null;
        card(g, rx, y0, rw, area1 - y0);
        if (c == null) return;
        bold(g, fit(c.name.isEmpty() ? c.file.getName() : c.name, rw - 16), rx + 8, y0 + 7, TEXT);
        text(g, fit("Length  " + Scene.clock(c.seconds()), rw - 16), rx + 8, y0 + 22, muted());
        text(g, fit("Size  " + size(c.size), rw - 16), rx + 8, y0 + 33, muted());
        text(g, fit("Saved  " + ago(c.created), rw - 16), rx + 8, y0 + 44, muted());
        text(g, fit("Rate  " + c.hz + " per second", rw - 16), rx + 8, y0 + 55, muted());
        int bx = rx + 8, bw = rw - 16, by = y0 + 70;
        button(g, "watch", bx, by, bw, 20, "Watch", true, 0, () -> { say("Opening..."); ClipsMod.open(c.file, this); });
        by += 26;
        button(g, "exp", bx, by, bw, 18, Cfg.expFmt == 0 ? "Export GIF" : "Export video", false, 0, () -> exportClip(c));
        by += 24;
        boolean sure = confirm.equals(c.file.getPath());
        button(g, "del", bx, by, bw, 18, sure ? "Click again to delete" : "Delete", false, sure ? 0xFFB23A3A : 0, () -> {
            if (sure) {
                c.file.delete();
                new File(c.file.getParentFile(), c.file.getName().replace(Clip.EXT, ".gif")).delete();
                new File(c.file.getParentFile(), c.file.getName().replace(Clip.EXT, ".avi")).delete();
                confirm = "";
                refreshClips();
                say("Clip deleted");
            } else {
                confirm = c.file.getPath();
                confirmAt = System.currentTimeMillis();
            }
        });
        if (Exporter.busy) {
            int py2 = area1 - 24;
            g.method_25294(rx + 8, py2, rx + rw - 8, py2 + 6, mix(cCard, cBg, 0.6f));
            g.method_25294(rx + 8, py2, rx + 8 + (rw - 16) * Exporter.pct / 100, py2 + 6, cAccent);
            text(g, fit(Exporter.msg + " " + Exporter.pct + "%", rw - 16), rx + 8, py2 + 9, muted());
        } else if (!Exporter.msg.isEmpty()) {
            text(g, fit(Exporter.msg, rw - 16), rx + 8, area1 - 14, muted());
        }
    }

    private void exportClip(Clip.Info info) {
        if (Exporter.busy) { say("An export is already running"); return; }
        say("Loading the clip...");
        Thread t = new Thread(() -> {
            try {
                Clip clip = Clip.read(info.file);
                Rig rig = new Rig();
                Scene.Opt opt = new Scene.Opt();
                opt.sel = clip.self;
                opt.trailSec = Cfg.trailSec;
                opt.fov = Cfg.fov;
                opt.terrainRange = Cfg.terrainRange;
                opt.blockDetail = new int[]{1, 4, 8}[Cfg.terrainDetail];
                opt.terrainCap = new int[]{900, 2000, 4200}[Cfg.terrainDetail];
                Exporter.start(Exporter.job(clip, rig, opt, Cfg.expFmt == 1));
            } catch (Exception e) {
                ClipsMod.LOG.warn("Export load failed", e);
                Exporter.msg = "Could not read that clip";
            }
        }, "sixbell-clip-export-load");
        t.setDaemon(true);
        t.start();
    }

    // ---------------------------------------------------------------- input
    @Override
    public boolean method_25404(class_11908 e) {
        int k = e.comp_4795();
        if (listening != null) {
            Bind b = listening;
            listening = null;
            if (k == GLFW.GLFW_KEY_ESCAPE) { say("Cancelled"); return true; }
            if (k == GLFW.GLFW_KEY_DELETE || k == GLFW.GLFW_KEY_BACKSPACE) {
                b.set(-1);
                Cfg.save();
                say(b.label + " is unbound");
                return true;
            }
            Bind other = Bind.conflict(b, k);
            int old = b.key();
            if (other != null) other.set(old);      // swap, so nothing is left without a key by accident
            b.set(k);
            Cfg.save();
            say(b.label + " = " + Bind.name(k) + (other != null ? "  (swapped with " + other.label + ")" : ""));
            return true;
        }
        return super.method_25404(e);
    }

    @Override
    public boolean method_25402(class_11909 e, boolean doubleClick) {
        double x = e.comp_4798(), y = e.comp_4799();
        int btn = e.method_74245() == 1 ? 1 : 0;
        if (e.method_74245() > 1) return false;
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (x >= h.x && x < h.x + h.w && y >= h.y && y < h.y + h.h) {
                h.act.accept(btn);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean method_25401(double mouseX, double mouseY, double sx, double sy) {
        if (chip == 0) {
            themeScroll = Math.max(0, Math.min(themeMax(), themeScroll - (int) Math.signum(sy) * 24));
            return true;
        }
        if (chip == 3) {
            clipScroll = Math.max(0, clipScroll - (int) Math.signum(sy) * 30);
            return true;
        }
        return super.method_25401(mouseX, mouseY, sx, sy);
    }

    @Override
    public void method_25419() {
        Cfg.save();
        class_310.method_1551().method_1507(parent);
    }
}
