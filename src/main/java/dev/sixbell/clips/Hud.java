package dev.sixbell.clips;

import net.minecraft.class_310;
import net.minecraft.class_327;
import net.minecraft.class_332;

import java.util.ArrayList;
import java.util.List;

/** The little "REC" pill and the "clip saved" pop-ups, drawn over the game in the current theme. */
public final class Hud {
    private static final class Toast {
        final String text;
        final long born = System.currentTimeMillis();

        Toast(String text) { this.text = text; }
    }

    private static final List<Toast> toasts = new ArrayList<>();

    private Hud() { }

    public static synchronized void toast(String text) {
        if (!Cfg.toast) return;
        toasts.add(new Toast(text));
        while (toasts.size() > 3) toasts.remove(0);
    }

    private static void round(class_332 g, int x, int y, int w, int h, int c) {
        g.method_25294(x + 2, y, x + w - 2, y + h, c);
        g.method_25294(x + 1, y + 1, x + w - 1, y + h - 1, c);
        g.method_25294(x, y + 2, x + w, y + h - 2, c);
    }

    public static synchronized void render(class_332 g) {
        class_310 mc = class_310.method_1551();
        if (mc.field_1724 == null || mc.field_1755 != null) return;
        Theme t = Theme.byId(Cfg.theme);
        class_327 f = mc.field_1772;
        int sw = mc.method_22683().method_4486(), sh = mc.method_22683().method_4502();
        boolean right = Cfg.hudCorner == 1 || Cfg.hudCorner == 3, bottom = Cfg.hudCorner >= 2;
        int y = bottom ? sh - 8 : 8;
        int dir = bottom ? -1 : 1;

        if (Cfg.hudRec && Recorder.isRecording()) {
            boolean pend = Recorder.pending();
            String s = (pend ? "CLIPPING " : "REC ") + Scene.clock(Recorder.bufferedSeconds());
            int w = f.method_1727(s) + 22, h = 16;
            int x = right ? sw - w - 8 : 8;
            int by = bottom ? y - h : y;
            round(g, x, by, w, h, Scene.mix(t.line(), t.accent(), 0.4f));
            round(g, x + 1, by + 1, w - 2, h - 2, Scene.alpha(Scene.mix(t.bg(), 0xFF000000, 0.3f), 0.85f));
            boolean blink = pend || (System.currentTimeMillis() / 600) % 2 == 0;
            g.method_25294(x + 7, by + 5, x + 13, by + 11, blink ? 0xFFFF4A4A : 0xFF7A2A2A);
            g.method_51433(f, s, x + 17, by + 4, 0xFFF1F2F8, false);
            y += dir * (h + 4);
        }

        long now = System.currentTimeMillis();
        toasts.removeIf(k -> now - k.born > 4200);
        for (Toast k : toasts) {
            float age = (now - k.born) / 1000f;
            float a = Math.min(1f, Math.min(age * 4f, (4.2f - age) * 3f));
            int w = f.method_1727(k.text) + 20, h = 18;
            int slide = (int) ((1f - Math.min(1f, age * 5f)) * 24);
            int x = right ? sw - w - 8 + slide : 8 - slide;
            int by = bottom ? y - h : y;
            round(g, x, by, w, h, Scene.alpha(t.accent(), a));
            round(g, x + 1, by + 1, w - 2, h - 2, Scene.alpha(Scene.mix(t.card(), t.bg(), 0.4f), Math.min(1f, a * 1.1f)));
            g.method_25294(x + 3, by + 4, x + 5, by + h - 4, Scene.alpha(t.accent2(), a));
            g.method_51433(f, k.text, x + 10, by + 5, Scene.alpha(0xF1F2F8, a), false);
            y += dir * (h + 4);
        }
    }
}
