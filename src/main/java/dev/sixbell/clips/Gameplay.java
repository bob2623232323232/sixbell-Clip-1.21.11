package dev.sixbell.clips;

import net.minecraft.class_310;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Records what is actually on your screen, about ten pictures a second, into a rolling buffer of small JPEGs (nothing touches
 * the disk until you clip). When you clip, the last minute is written next to the clip file as a normal .avi video you can
 * open in VLC, Windows or any editor: your real gameplay, with the real world, skins and everything.
 */
final class Gameplay {
    static final int FPS = 10, OUT_W = 854;

    private static final class Shot {
        final long ms;
        final byte[] jpg;
        final int w, h;

        Shot(long ms, byte[] jpg, int w, int h) { this.ms = ms; this.jpg = jpg; this.w = w; this.h = h; }
    }

    private static final ArrayDeque<Shot> ring = new ArrayDeque<>();
    private static final ExecutorService pool = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "sixbell-clip-video");
        t.setDaemon(true);
        return t;
    });
    private static volatile boolean busy, failed;
    private static long last;
    private static ByteBuffer buf;

    private Gameplay() { }

    static synchronized void clear() { ring.clear(); }

    static boolean working() { return Cfg.recVideo && !failed; }

    /** Called once per rendered frame while you are in the game. Takes a picture when one is due. */
    static void grab() {
        if (!Cfg.recVideo || failed || busy) return;
        long now = System.currentTimeMillis();
        if (now - last < 1000 / FPS) return;
        last = now;
        try {
            long win = class_310.method_1551().method_22683().method_4490();
            int[] w = new int[1], h = new int[1];
            GLFW.glfwGetFramebufferSize(win, w, h);
            int fw = w[0], fh = h[0];
            if (fw < 16 || fh < 16 || fw > 8192 || fh > 8192) return;
            int need = fw * fh * 4;
            if (buf == null || buf.capacity() < need) buf = org.lwjgl.BufferUtils.createByteBuffer(need);
            buf.clear();
            int prev = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, 0);
            GL11.glReadPixels(0, 0, fw, fh, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prev);
            if (GL11.glGetError() != GL11.GL_NO_ERROR) { failed = true; return; }
            byte[] px = new byte[need];
            buf.get(0, px, 0, need);
            busy = true;
            final int pw = fw, ph = fh;
            pool.execute(() -> {
                try {
                    encode(px, pw, ph, now);
                } catch (Throwable t) {
                    failed = true;
                    ClipsMod.LOG.warn("Gameplay video capture stopped", t);
                } finally {
                    busy = false;
                }
            });
        } catch (Throwable t) {
            failed = true;
            ClipsMod.LOG.warn("Gameplay video capture is not available", t);
        }
    }

    private static void encode(byte[] px, int fw, int fh, long ms) throws Exception {
        int ow = Math.min(OUT_W, fw), oh = Math.max(2, fh * ow / fw) & ~1;
        ow &= ~1;
        BufferedImage img = new BufferedImage(ow, oh, BufferedImage.TYPE_INT_RGB);
        int[] row = new int[ow];
        for (int y = 0; y < oh; y++) {
            int sy = fh - 1 - Math.min(fh - 1, y * fh / oh);      // OpenGL rows start at the bottom
            for (int x = 0; x < ow; x++) {
                int i = (sy * fw + Math.min(fw - 1, x * fw / ow)) * 4;
                row[x] = (px[i] & 255) << 16 | (px[i + 1] & 255) << 8 | (px[i + 2] & 255);
            }
            img.setRGB(0, y, ow, 1, row, 0, ow);
        }
        ImageWriter jw = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream bo = new ByteArrayOutputStream(ow * oh / 8);
        try (ImageOutputStream os = ImageIO.createImageOutputStream(bo)) {
            jw.setOutput(os);
            ImageWriteParam p = jw.getDefaultWriteParam();
            p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            p.setCompressionQuality(0.75f);
            jw.write(null, new IIOImage(img, null, null), p);
        } finally {
            jw.dispose();
        }
        synchronized (Gameplay.class) {
            ring.addLast(new Shot(ms, bo.toByteArray(), ow, oh));
            long keep = (Cfg.bufferSec + Cfg.postRoll + 3) * 1000L;
            while (!ring.isEmpty() && ms - ring.peekFirst().ms > keep) ring.removeFirst();
        }
    }

    /** The pictures taken since fromMs, to be written by the save thread. */
    static synchronized List<Object> snapshot(long fromMs) {
        List<Object> l = new ArrayList<>();
        for (Shot s : ring) if (s.ms >= fromMs) l.add(s);
        return l;
    }

    /** Writes a snapshot as an MJPEG .avi. Returns false when there was nothing to write. */
    static boolean save(File out, List<Object> shots) {
        if (shots.size() < 4) return false;
        try {
            Shot first = (Shot) shots.get(0), lastShot = (Shot) shots.get(shots.size() - 1);
            double secs = Math.max(0.5, (lastShot.ms - first.ms) / 1000.0);
            int fps = (int) Math.max(1, Math.min(30, Math.round(shots.size() / secs)));
            try (Export.Avi avi = new Export.Avi(out, first.w, first.h, fps)) {
                for (Object o : shots) {
                    Shot s = (Shot) o;
                    if (s.w == first.w && s.h == first.h) avi.addRaw(s.jpg);
                }
            }
            return true;
        } catch (Exception e) {
            ClipsMod.LOG.warn("Could not save the gameplay video", e);
            return false;
        }
    }
}
