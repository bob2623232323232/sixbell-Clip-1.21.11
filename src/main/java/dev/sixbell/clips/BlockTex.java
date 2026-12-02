package dev.sixbell.clips;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The game's own block textures, read from the Minecraft jar at runtime (assets/minecraft/textures/block), so the replay
 * world uses the real vanilla look. Grass, leaves and water get the usual green / blue tint. If a texture cannot be
 * found the block's map colour is used instead. No Minecraft classes, so it also works for export.
 */
public final class BlockTex {
    /** 16x16 ARGB pictures for the top, the sides and the bottom of a block. */
    public static final class Tex {
        public int[] top, side, bottom;

        public int[] face(int dir) { return dir == 2 ? top : dir == 3 ? bottom : side; }
    }

    private static final Map<String, Tex> CACHE = new HashMap<>();
    private static final Map<String, int[]> FILES = new HashMap<>();
    private static final int[] NONE = new int[0];

    private BlockTex() { }

    public static synchronized Tex of(String id) {
        Tex t = CACHE.get(id);
        if (t == null) {
            t = build(id);
            CACHE.put(id, t);
        }
        return t;
    }

    private static Tex build(String id) {
        int fallback = 0xFF000000 | BlockColors.of(id);
        List<String> bases = new ArrayList<>();
        bases.add(id);
        String b = id;
        for (String suf : new String[]{"_stairs", "_slab", "_wall"}) if (b.endsWith(suf)) b = b.substring(0, b.length() - suf.length());
        if (!b.equals(id)) {
            bases.add(b); bases.add(b + "s"); bases.add(b + "_planks"); bases.add(b + "_block");
        }
        if (id.equals("water")) bases.add(0, "water_still");
        if (id.equals("lava")) bases.add(0, "lava_still");
        if (id.equals("magma_block")) bases.add(0, "magma");
        Tex t = new Tex();
        t.top = pick(bases, new String[]{"_top", ""}, new String[]{"_side"}, id, 0xFF000000 | 0, fallback, true, false);
        t.side = pick(bases, new String[]{"_side", ""}, new String[]{"_top"}, id, 0, fallback, false, false);
        t.bottom = id.equals("grass_block") ? pick(List.of("dirt"), new String[]{""}, new String[0], "dirt", 0, fallback, false, false)
                : pick(bases, new String[]{"_bottom", "", "_top"}, new String[]{"_side"}, id, 0, fallback, false, false);
        return t;
    }

    private static int[] pick(List<String> bases, String[] first, String[] second, String id, int unused, int fallback, boolean top, boolean x) {
        for (String base : bases) {
            for (String suf : first) {
                int[] p = file(base + suf);
                if (p != null) return tint(p, id, top);
            }
        }
        for (String base : bases) {
            for (String suf : second) {
                int[] p = file(base + suf);
                if (p != null) return tint(p, id, top);
            }
        }
        int[] solid = new int[256];
        java.util.Arrays.fill(solid, fallback);
        return solid;
    }

    /** One 16x16 texture, first animation frame only. Null when the jar has no such file. */
    private static int[] file(String name) {
        int[] c = FILES.get(name);
        if (c == null) {
            c = NONE;
            try (InputStream in = BlockTex.class.getResourceAsStream("/assets/minecraft/textures/block/" + name + ".png")) {
                if (in != null) {
                    BufferedImage im = ImageIO.read(in);
                    if (im != null) {
                        int w = im.getWidth();
                        int[] out = new int[256];
                        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) out[y * 16 + x] = im.getRGB(x * w / 16, Math.min(im.getHeight() - 1, y * w / 16));
                        c = out;
                    }
                }
            } catch (Exception ignored) {
            }
            FILES.put(name, c);
        }
        return c == NONE ? null : c;
    }

    private static int[] tint(int[] src, String id, boolean top) {
        int t = 0;
        if (id.equals("grass_block") && top) t = 0x79C05A;
        else if (id.endsWith("birch_leaves")) t = 0x80A755;
        else if (id.endsWith("spruce_leaves")) t = 0x619961;
        else if (id.endsWith("oak_leaves") || id.endsWith("jungle_leaves") || id.endsWith("acacia_leaves") || id.equals("mangrove_leaves")) t = 0x6AA52F;
        else if (id.equals("water")) t = 0x3F76E4;
        if (t == 0 && !id.equals("water")) {
            int[] o = src.clone();
            for (int i = 0; i < o.length; i++) o[i] |= 0xFF000000;
            return o;
        }
        int[] o = new int[src.length];
        float boost = id.equals("water") ? 1.6f : 1f;
        for (int i = 0; i < o.length; i++) {
            int p = src[i];
            int r = Math.min(255, (int) ((p >> 16 & 255) * (t >> 16 & 255) / 255f * boost));
            int g = Math.min(255, (int) ((p >> 8 & 255) * (t >> 8 & 255) / 255f * boost));
            int bl = Math.min(255, (int) ((p & 255) * (t & 255) / 255f * boost));
            o[i] = 0xFF000000 | (r << 16) | (g << 8) | bl;
        }
        return o;
    }

    /** Averages a 16x16 picture down to n x n (n = 1, 2, 4 or 8). */
    public static int[] shrink(int[] src, int n) {
        int[] o = new int[n * n];
        int s = 16 / n;
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
            long r = 0, g = 0, b = 0;
            for (int y = 0; y < s; y++) for (int x = 0; x < s; x++) {
                int p = src[(j * s + y) * 16 + i * s + x];
                r += p >> 16 & 255; g += p >> 8 & 255; b += p & 255;
            }
            int cnt = s * s;
            o[j * n + i] = 0xFF000000 | ((int) (r / cnt) << 16) | ((int) (g / cnt) << 8) | (int) (b / cnt);
        }
        return o;
    }
}
