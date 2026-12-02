package dev.sixbell.clips;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;
import java.awt.*;
import java.awt.geom.Line2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * Turns a clip into a file you can share: an animated GIF (plays in Discord) or an MJPEG .avi video. Frames are drawn
 * with the same {@link Scene} the viewer uses, into a BufferedImage, so it needs no GPU and runs on its own thread.
 */
public final class Export {
    private Export() { }

    /** Everything an export needs; copied from the viewer so it can keep changing while the export runs. */
    public static final class Job {
        public Clip clip;
        public Rig rig;
        public Scene.Opt opt;
        public Scene.Pal pal;
        public int w = 854, h = 480, fps = 15;
        public boolean video;
        public double from = 0, to = Double.MAX_VALUE;   // seconds
        public volatile boolean cancel;
    }

    /** Draws onto a Graphics2D. */
    private static final class G2 implements Scene.Canvas {
        final Graphics2D g;
        final float k;
        final Font font;
        final FontMetrics fm;

        G2(Graphics2D g, float scale) {
            this.g = g;
            this.k = scale;
            this.font = new Font(Font.SANS_SERIF, Font.PLAIN, Math.max(9, Math.round(11 * scale)));
            g.setFont(font);
            this.fm = g.getFontMetrics();
        }

        @Override public void rect(int x, int y, int w, int h, int argb) {
            g.setColor(new Color(argb, true));
            g.fillRect(x, y, w, h);
        }

        @Override public void line(float x1, float y1, float x2, float y2, int argb, float thick) {
            g.setColor(new Color(argb, true));
            g.setStroke(new BasicStroke(Math.max(1f, thick * k), BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
            g.draw(new Line2D.Float(x1, y1, x2, y2));
        }

        @Override public void pixels(int[] t, int tw, int th, float ox, float oy, float ux, float uy, float vx, float vy) {
            java.awt.geom.AffineTransform old = g.getTransform();
            g.translate(ox, oy);
            g.transform(new java.awt.geom.AffineTransform(ux / tw, uy / tw, vx / th, vy / th, 0, 0));
            for (int j = 0; j < th; j++) {
                int i = 0;
                while (i < tw) {
                    int c = t[j * tw + i];
                    int run = 1;
                    while (i + run < tw && t[j * tw + i + run] == c) run++;
                    if ((c >>> 24) != 0) {
                        g.setColor(new Color(c, true));
                        g.fill(new java.awt.geom.Rectangle2D.Float(i, j, run, 1));
                    }
                    i += run;
                }
            }
            g.setTransform(old);
        }

        @Override public void text(String s, int x, int y, int argb) {
            int ty = y + fm.getAscent() - Math.round(2 * k);
            g.setColor(new Color(0xAA000000, true));
            g.drawString(s, x + 1, ty + 1);
            g.setColor(new Color(argb, true));
            g.drawString(s, x, ty);
        }

        @Override public int textWidth(String s) { return fm.stringWidth(s); }
    }

    /** One frame of the clip as an image. */
    public static BufferedImage frame(Job j, Scene scene, double tp) {
        BufferedImage img = new BufferedImage(j.w, j.h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        float k = j.h / 480f;
        G2 c = new G2(g, k);
        int sel = j.opt.sel;
        Scene.Cam cam = j.rig.at(j.clip, tp, sel);
        scene.render(j.clip, tp, cam, j.opt, j.pal, c, 0, 0, j.w, j.h);
        // title + clock + chat, same as the viewer's overlay
        String top = j.clip.name + "   " + Scene.clock(tp / j.clip.hz) + " / " + Scene.clock(j.clip.seconds());
        c.rect(6, 6, c.textWidth(top) + 8, Math.round(14 * k), 0x99000000);
        c.text(top, 10, 8, j.pal.text);
        Scene.chatFeed(j.clip, tp, c, 10, j.h - 8, j.w / 2, j.pal);
        String mark = "Sixbell Clips";
        c.text(mark, j.w - c.textWidth(mark) - 8, j.h - Math.round(16 * k), Scene.alpha(j.pal.text, 0.6f));
        g.dispose();
        return img;
    }

    /** Runs the export on the calling thread. progress gets 0-100. */
    public static void run(Job j, File out, IntConsumer progress) throws IOException {
        Scene scene = new Scene();
        int cs = Math.max(1, Math.round(100f / j.fps));          // GIF delay unit is 1/100 s
        double fpsReal = j.video ? j.fps : 100.0 / cs;
        double t0 = Math.max(0, j.from), t1 = Math.min(j.clip.seconds(), j.to);
        int frames = (int) Math.max(1, Math.floor((t1 - t0) * fpsReal));
        File dir = out.getParentFile();
        if (dir != null) dir.mkdirs();
        if (j.video) {
            try (Avi avi = new Avi(out, j.w, j.h, j.fps)) {
                for (int i = 0; i < frames && !j.cancel; i++) {
                    double tp = (t0 + i / fpsReal) * j.clip.hz;
                    avi.add(frame(j, scene, tp));
                    progress.accept(i * 100 / frames);
                }
            }
        } else {
            ImageWriter w = ImageIO.getImageWritersByFormatName("gif").next();
            try (ImageOutputStream os = ImageIO.createImageOutputStream(out)) {
                w.setOutput(os);
                w.prepareWriteSequence(null);
                ImageWriteParam p = w.getDefaultWriteParam();
                for (int i = 0; i < frames && !j.cancel; i++) {
                    double tp = (t0 + i / fpsReal) * j.clip.hz;
                    BufferedImage img = frame(j, scene, tp);
                    IIOMetadata md = w.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(img), p);
                    String fmt = md.getNativeMetadataFormatName();
                    IIOMetadataNode root = (IIOMetadataNode) md.getAsTree(fmt);
                    IIOMetadataNode gce = node(root, "GraphicControlExtension");
                    gce.setAttribute("disposalMethod", "none");
                    gce.setAttribute("userInputFlag", "FALSE");
                    gce.setAttribute("transparentColorFlag", "FALSE");
                    gce.setAttribute("delayTime", Integer.toString(cs));
                    gce.setAttribute("transparentColorIndex", "0");
                    if (i == 0) {
                        IIOMetadataNode apps = node(root, "ApplicationExtensions");
                        IIOMetadataNode app = new IIOMetadataNode("ApplicationExtension");
                        app.setAttribute("applicationID", "NETSCAPE");
                        app.setAttribute("authenticationCode", "2.0");
                        app.setUserObject(new byte[]{1, 0, 0});     // loop forever
                        apps.appendChild(app);
                    }
                    md.setFromTree(fmt, root);
                    w.writeToSequence(new IIOImage(img, null, md), p);
                    progress.accept(i * 100 / frames);
                }
                w.endWriteSequence();
            } finally {
                w.dispose();
            }
        }
        if (j.cancel) { out.delete(); return; }
        progress.accept(100);
    }

    private static IIOMetadataNode node(IIOMetadataNode root, String name) {
        for (int i = 0; i < root.getLength(); i++) {
            if (root.item(i).getNodeName().equalsIgnoreCase(name)) return (IIOMetadataNode) root.item(i);
        }
        IIOMetadataNode n = new IIOMetadataNode(name);
        root.appendChild(n);
        return n;
    }

    /** Minimal MJPEG-in-AVI writer: every frame is a JPEG, so any player (VLC, Windows, browsers via ffmpeg tools) can open it. */
    static final class Avi implements AutoCloseable {
        private final RandomAccessFile f;
        private final int w, h, fps;
        private final List<int[]> index = new ArrayList<>();   // offset, size
        private long moviStart, riffSizePos, moviSizePos, avihFramesPos, strhLengthPos;
        private int frames;
        private int maxChunk;
        private final ImageWriter jpg = ImageIO.getImageWritersByFormatName("jpeg").next();

        Avi(File out, int w, int h, int fps) throws IOException {
            this.w = w; this.h = h; this.fps = fps;
            f = new RandomAccessFile(out, "rw");
            f.setLength(0);
            header();
        }

        private void fourcc(String s) throws IOException { f.write(s.getBytes(java.nio.charset.StandardCharsets.US_ASCII)); }

        private void le32(long v) throws IOException {
            f.write((int) (v & 255)); f.write((int) (v >> 8 & 255)); f.write((int) (v >> 16 & 255)); f.write((int) (v >> 24 & 255));
        }

        private void le16(int v) throws IOException { f.write(v & 255); f.write(v >> 8 & 255); }

        private void patch32(long pos, long v) throws IOException {
            long cur = f.getFilePointer();
            f.seek(pos);
            le32(v);
            f.seek(cur);
        }

        private void header() throws IOException {
            fourcc("RIFF"); riffSizePos = f.getFilePointer(); le32(0); fourcc("AVI ");
            fourcc("LIST"); le32(4 + 8 + 56 + 8 + 4 + 8 + 56 + 8 + 40); fourcc("hdrl");
            fourcc("avih"); le32(56);
            le32(1_000_000L / fps); le32(0); le32(0); le32(0x10);
            avihFramesPos = f.getFilePointer(); le32(0);       // total frames (patched)
            le32(0); le32(1); le32(w * h * 3); le32(w); le32(h); le32(0); le32(0); le32(0); le32(0);
            fourcc("LIST"); le32(4 + 8 + 56 + 8 + 40); fourcc("strl");
            fourcc("strh"); le32(56);
            fourcc("vids"); fourcc("MJPG"); le32(0); le16(0); le16(0); le32(0);
            le32(1); le32(fps); le32(0);
            strhLengthPos = f.getFilePointer(); le32(0);        // length (patched)
            le32(w * h * 3); le32(0xFFFFFFFFL); le32(0); le16(0); le16(0); le16(w); le16(h);
            fourcc("strf"); le32(40);
            le32(40); le32(w); le32(h); le16(1); le16(24); fourcc("MJPG"); le32(w * h * 3); le32(0); le32(0); le32(0); le32(0);
            fourcc("LIST"); moviSizePos = f.getFilePointer(); le32(0); moviStart = f.getFilePointer(); fourcc("movi");
        }

        void add(BufferedImage img) throws IOException {
            ByteArrayOutputStream bo = new ByteArrayOutputStream(w * h / 6);
            try (ImageOutputStream os = ImageIO.createImageOutputStream(bo)) {
                jpg.setOutput(os);
                ImageWriteParam p = jpg.getDefaultWriteParam();
                p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                p.setCompressionQuality(0.85f);
                jpg.write(null, new IIOImage(img, null, null), p);
            }
            byte[] b = bo.toByteArray();
            long off = f.getFilePointer() - moviStart;
            fourcc("00dc"); le32(b.length); f.write(b);
            if ((b.length & 1) == 1) f.write(0);
            index.add(new int[]{(int) off, b.length});
            maxChunk = Math.max(maxChunk, b.length);
            frames++;
        }

        /** Adds a frame that is already a JPEG. */
        void addRaw(byte[] b) throws IOException {
            long off = f.getFilePointer() - moviStart;
            fourcc("00dc"); le32(b.length); f.write(b);
            if ((b.length & 1) == 1) f.write(0);
            index.add(new int[]{(int) off, b.length});
            maxChunk = Math.max(maxChunk, b.length);
            frames++;
        }

        @Override public void close() throws IOException {
            try {
                long end = f.getFilePointer();
                patch32(moviSizePos, end - moviStart);
                fourcc("idx1"); le32(16L * index.size());
                for (int[] e : index) { fourcc("00dc"); le32(0x10); le32(e[0]); le32(e[1]); }
                patch32(avihFramesPos, frames);
                patch32(strhLengthPos, frames);
                patch32(riffSizePos, f.getFilePointer() - 8);
            } finally {
                jpg.dispose();
                f.close();
            }
        }
    }
}
