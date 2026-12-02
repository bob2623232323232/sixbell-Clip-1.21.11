package dev.sixbell.clips;

import net.minecraft.class_310;
import net.minecraft.class_327;
import net.minecraft.class_332;
import org.joml.Matrix3x2f;

/** Scene.Canvas that draws into the game's GUI: rectangles, and lines as thin rectangles rotated with the 2D matrix. */
final class GuiCanvas implements Scene.Canvas {
    private class_332 g;
    private final class_327 font = class_310.method_1551().field_1772;

    GuiCanvas begin(class_332 g) {
        this.g = g;
        return this;
    }

    @Override
    public void rect(int x, int y, int w, int h, int argb) {
        g.method_25294(x, y, x + w, y + h, argb);
    }

    @Override
    public void line(float x1, float y1, float x2, float y2, int argb, float thick) {
        float dx = x2 - x1, dy = y2 - y1;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        int t = Math.max(1, Math.round(thick));
        if (len < 1f) {
            g.method_25294(Math.round(x1), Math.round(y1), Math.round(x1) + t, Math.round(y1) + t, argb);
        } else if (Math.abs(dy) < 0.6f) {
            int y = Math.round((y1 + y2) / 2f);
            g.method_25294(Math.round(Math.min(x1, x2)), y, Math.round(Math.max(x1, x2)) + 1, y + t, argb);
        } else if (Math.abs(dx) < 0.6f) {
            int x = Math.round((x1 + x2) / 2f);
            g.method_25294(x, Math.round(Math.min(y1, y2)), x + t, Math.round(Math.max(y1, y2)) + 1, argb);
        } else {
            var m = g.method_51448();
            m.pushMatrix();
            m.translate(x1, y1);
            m.rotate((float) Math.atan2(dy, dx));
            g.method_25294(0, -(t / 2), Math.round(len), t - t / 2, argb);
            m.popMatrix();
        }
    }

    @Override
    public void pixels(int[] t, int tw, int th, float ox, float oy, float ux, float uy, float vx, float vy) {
        if (Math.abs(uy) < 0.02f && Math.abs(vx) < 0.02f) {
            // straight on: plain rectangles on whole pixels, no matrix
            for (int j = 0; j < th; j++) {
                int ya = Math.round(oy + vy * j / th), yb = Math.round(oy + vy * (j + 1) / th);
                int y0 = Math.min(ya, yb), y1 = Math.max(Math.max(ya, yb), y0 + 1);
                int i = 0;
                while (i < tw) {
                    int c = t[j * tw + i];
                    int run = 1;
                    while (i + run < tw && t[j * tw + i + run] == c) run++;
                    if ((c >>> 24) != 0) {
                        int xa = Math.round(ox + ux * i / tw), xb = Math.round(ox + ux * (i + run) / tw);
                        int x0 = Math.min(xa, xb), x1 = Math.max(Math.max(xa, xb), x0 + 1);
                        g.method_25294(x0, y0, x1, y1, c);
                    }
                    i += run;
                }
            }
            return;
        }
        var m = g.method_51448();
        m.pushMatrix();
        m.translate(ox, oy);
        m.mul(new Matrix3x2f(ux / tw, uy / tw, vx / th, vy / th, 0f, 0f));
        for (int j = 0; j < th; j++) {
            int i = 0;
            while (i < tw) {
                int c = t[j * tw + i];
                int run = 1;
                while (i + run < tw && t[j * tw + i + run] == c) run++;
                if ((c >>> 24) != 0) g.method_25294(i, j, i + run, j + 1, c);
                i += run;
            }
        }
        m.popMatrix();
    }

    @Override
    public void text(String s, int x, int y, int argb) {
        g.method_51433(font, s, x, y, argb, true);
    }

    @Override
    public int textWidth(String s) {
        return font.method_1727(s);
    }
}
