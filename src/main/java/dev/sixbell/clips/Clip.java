package dev.sixbell.clips;

import java.io.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * One saved clip: a few seconds of every nearby player (position, look direction, hitbox, flags), the chat, your own hits
 * and a coarse copy of the terrain around you. Pure data + file IO, no Minecraft classes, so it can be tested on its own.
 */
public final class Clip {
    public static final String MAGIC = "SBCLIP";
    public static final int VERSION = 3;
    public static final String EXT = ".sbclip";

    /** A player at one sample. */
    public static final class Ent {
        public static final int SNEAK = 1, SPRINT = 2, HURT = 4;
        public int pid;
        public double x, y, z;
        public float yaw, pitch, head, w = 0.6f, h = 1.8f, eye = 1.62f, hp = 20f;
        public byte flags;
        public short item = -1;

        public Ent copy() {
            Ent e = new Ent();
            e.pid = pid; e.x = x; e.y = y; e.z = z; e.yaw = yaw; e.pitch = pitch; e.head = head;
            e.w = w; e.h = h; e.eye = eye; e.hp = hp; e.flags = flags; e.item = item;
            return e;
        }
    }

    /** Everything at one sample (20 or 10 per second). */
    public static final class Frame {
        public Ent[] ents = new Ent[0];
    }

    /** Something that happened: a chat line, one of your hits, or the moment you pressed the clip key. */
    public static final class Ev {
        public static final int CHAT = 0, HIT = 1, MARK = 2;
        public int tick;
        public int type;
        public String text = "";
        public int pid = -1;
        public float val;
    }

    /** Top-most block of each column around you. Parallel arrays so it stays small. */
    public static final class Terrain {
        public int n;
        public int[] x = new int[0], z = new int[0], rgb = new int[0];
        public short[] y = new short[0];
        public byte[] drop = new byte[0];
    }

    /** Every visible block around you (the surface shell): position, which block, and which of its 6 faces are open to air. */
    public static final class Voxels {
        public int n;
        public int[] x = new int[0], z = new int[0];
        public short[] y = new short[0], pal = new short[0];
        public byte[] mask = new byte[0];     // bit 0 +x, 1 -x, 2 +y, 3 -y, 4 +z, 5 -z
    }

    /** A player's skin, saved inside the clip so replays still show it later. */
    public static final class Skin {
        public java.awt.image.BufferedImage img;
        public boolean slim;
        public byte[] png;
    }

    /** What the list in the settings panel needs, read without loading the whole clip. */
    public static final class Info {
        public File file;
        public String name = "", player = "", server = "";
        public long created, size;
        public int frames, hz = 20;

        public double seconds() { return frames / (double) Math.max(1, hz); }
    }

    public String name = "", player = "", server = "";
    public long created;
    public int hz = 20;
    public int self = -1;
    public final List<String> names = new ArrayList<>();
    public final List<String> uuids = new ArrayList<>();
    public final List<String> items = new ArrayList<>();
    public final List<Frame> frames = new ArrayList<>();
    public final List<Ev> events = new ArrayList<>();
    public Terrain terrain;
    public Voxels voxels;
    public final List<String> blocks = new ArrayList<>();   // block ids the voxels point into
    public final java.util.Map<Integer, Skin> skins = new java.util.HashMap<>();
    public File file;

    public int ticks() { return frames.size(); }

    public double seconds() { return frames.size() / (double) Math.max(1, hz); }

    public String nameOf(int pid) { return pid >= 0 && pid < names.size() ? names.get(pid) : "?"; }

    public int pidOfName(String n) {
        for (int i = 0; i < names.size(); i++) if (names.get(i).equalsIgnoreCase(n)) return i;
        return -1;
    }

    public String itemOf(int idx) { return idx >= 0 && idx < items.size() ? items.get(idx) : ""; }

    // ---------------------------------------------------------------- file IO
    public void write(File f) throws IOException {
        File dir = f.getParentFile();
        if (dir != null) dir.mkdirs();
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(f)))) {
            o.writeUTF(MAGIC);
            o.writeInt(VERSION);
            o.writeUTF(name);
            o.writeLong(created);
            o.writeInt(frames.size());
            o.writeInt(hz);
            o.writeUTF(player);
            o.writeUTF(server);
            o.flush();
            GZIPOutputStream gz = new GZIPOutputStream(o, 1 << 16);
            DataOutputStream d = new DataOutputStream(new BufferedOutputStream(gz, 1 << 16));
            d.writeInt(self);
            strings(d, names);
            strings(d, uuids);
            strings(d, items);
            d.writeInt(events.size());
            for (Ev e : events) {
                d.writeInt(e.tick);
                d.writeByte(e.type);
                d.writeUTF(e.text.length() > 400 ? e.text.substring(0, 400) : e.text);
                d.writeInt(e.pid);
                d.writeFloat(e.val);
            }
            for (Frame fr : frames) {
                d.writeShort(fr.ents.length);
                for (Ent e : fr.ents) {
                    d.writeShort(e.pid);
                    d.writeDouble(e.x); d.writeDouble(e.y); d.writeDouble(e.z);
                    d.writeFloat(e.yaw); d.writeFloat(e.pitch); d.writeFloat(e.head);
                    d.writeFloat(e.w); d.writeFloat(e.h); d.writeFloat(e.eye); d.writeFloat(e.hp);
                    d.writeByte(e.flags);
                    d.writeShort(e.item);
                }
            }
            if (terrain == null || terrain.n == 0) {
                d.writeInt(0);
            } else {
                d.writeInt(terrain.n);
                for (int i = 0; i < terrain.n; i++) {
                    d.writeInt(terrain.x[i]); d.writeInt(terrain.z[i]);
                    d.writeShort(terrain.y[i]); d.writeInt(terrain.rgb[i]); d.writeByte(terrain.drop[i]);
                }
            }
            strings(d, blocks);
            if (voxels == null || voxels.n == 0) {
                d.writeInt(0);
            } else {
                d.writeInt(voxels.n);
                for (int i = 0; i < voxels.n; i++) {
                    d.writeInt(voxels.x[i]); d.writeInt(voxels.z[i]); d.writeShort(voxels.y[i]);
                    d.writeShort(voxels.pal[i]); d.writeByte(voxels.mask[i]);
                }
            }
            d.writeInt(skins.size());
            for (java.util.Map.Entry<Integer, Skin> en : skins.entrySet()) {
                d.writeInt(en.getKey());
                d.writeBoolean(en.getValue().slim);
                d.writeInt(en.getValue().png.length);
                d.write(en.getValue().png);
            }
            d.flush();
            gz.finish();
        }
        this.file = f;
    }

    private static void strings(DataOutputStream d, List<String> l) throws IOException {
        d.writeInt(l.size());
        for (String s : l) d.writeUTF(s);
    }

    private static List<String> strings(DataInputStream d) throws IOException {
        int n = d.readInt();
        List<String> l = new ArrayList<>(n);
        for (int i = 0; i < n; i++) l.add(d.readUTF());
        return l;
    }

    /** Only the header. Null when the file is not a clip. */
    public static Info info(File f) {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f)))) {
            if (!MAGIC.equals(in.readUTF())) return null;
            int ver = in.readInt();
            if (ver > VERSION) return null;
            Info i = new Info();
            i.file = f;
            i.name = in.readUTF();
            i.created = in.readLong();
            i.frames = in.readInt();
            i.hz = in.readInt();
            i.player = in.readUTF();
            i.server = in.readUTF();
            i.size = f.length();
            return i;
        } catch (Exception e) {
            return null;
        }
    }

    public static Clip read(File f) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f), 1 << 16))) {
            if (!MAGIC.equals(in.readUTF())) throw new IOException("Not a Sixbell clip");
            int ver = in.readInt();
            if (ver > VERSION) throw new IOException("Clip is from a newer version of the mod");
            Clip c = new Clip();
            c.name = in.readUTF();
            c.created = in.readLong();
            int nf = in.readInt();
            c.hz = Math.max(1, in.readInt());
            c.player = in.readUTF();
            c.server = in.readUTF();
            DataInputStream d = new DataInputStream(new BufferedInputStream(new GZIPInputStream(in, 1 << 16), 1 << 16));
            c.self = d.readInt();
            c.names.addAll(strings(d));
            c.uuids.addAll(strings(d));
            c.items.addAll(strings(d));
            int ne = d.readInt();
            for (int i = 0; i < ne; i++) {
                Ev e = new Ev();
                e.tick = d.readInt();
                e.type = d.readByte();
                e.text = d.readUTF();
                e.pid = d.readInt();
                e.val = d.readFloat();
                c.events.add(e);
            }
            for (int i = 0; i < nf; i++) {
                Frame fr = new Frame();
                int n = d.readShort();
                fr.ents = new Ent[n];
                for (int k = 0; k < n; k++) {
                    Ent e = new Ent();
                    e.pid = d.readShort();
                    e.x = d.readDouble(); e.y = d.readDouble(); e.z = d.readDouble();
                    e.yaw = d.readFloat(); e.pitch = d.readFloat(); e.head = d.readFloat();
                    e.w = d.readFloat(); e.h = d.readFloat(); e.eye = d.readFloat(); e.hp = d.readFloat();
                    e.flags = d.readByte();
                    e.item = d.readShort();
                    fr.ents[k] = e;
                }
                c.frames.add(fr);
            }
            int tn = d.readInt();
            if (tn > 0) {
                Terrain t = new Terrain();
                t.n = tn;
                t.x = new int[tn]; t.z = new int[tn]; t.rgb = new int[tn]; t.y = new short[tn]; t.drop = new byte[tn];
                for (int i = 0; i < tn; i++) {
                    t.x[i] = d.readInt(); t.z[i] = d.readInt();
                    t.y[i] = d.readShort(); t.rgb[i] = d.readInt(); t.drop[i] = d.readByte();
                }
                c.terrain = t;
            }
            if (ver >= 3) {
                c.blocks.addAll(strings(d));
                int vn = d.readInt();
                if (vn > 0) {
                    Voxels v = new Voxels();
                    v.n = vn;
                    v.x = new int[vn]; v.z = new int[vn]; v.y = new short[vn]; v.pal = new short[vn]; v.mask = new byte[vn];
                    for (int i = 0; i < vn; i++) {
                        v.x[i] = d.readInt(); v.z[i] = d.readInt(); v.y[i] = d.readShort();
                        v.pal[i] = d.readShort(); v.mask[i] = d.readByte();
                    }
                    c.voxels = v;
                }
            }
            if (ver >= 2) {
                int sn = d.readInt();
                for (int i = 0; i < sn; i++) {
                    int pid = d.readInt();
                    Skin sk = new Skin();
                    sk.slim = d.readBoolean();
                    sk.png = new byte[d.readInt()];
                    d.readFully(sk.png);
                    try {
                        sk.img = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(sk.png));
                    } catch (Exception ignored) {
                    }
                    if (sk.img != null) c.skins.put(pid, sk);
                }
            }
            c.file = f;
            return c;
        }
    }

    // ---------------------------------------------------------------- the clips folder
    /** All clips in a folder, newest first. */
    public static List<Info> list(File dir) {
        List<Info> out = new ArrayList<>();
        File[] fs = dir.listFiles((d, n) -> n.endsWith(EXT));
        if (fs != null) for (File f : fs) {
            Info i = info(f);
            if (i != null) out.add(i);
        }
        out.sort(Comparator.comparingLong((Info i) -> i.created).reversed());
        return out;
    }
}
