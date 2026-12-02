package dev.sixbell.clips;

import net.minecraft.class_1309;
import net.minecraft.class_1657;
import net.minecraft.class_1799;
import net.minecraft.class_2338;
import net.minecraft.class_310;
import net.minecraft.class_638;
import net.minecraft.class_7923;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Keeps the last minute (or whatever Settings > Time says) of everything around you in memory, and turns it into a
 * {@link Clip} file when you press the clip key. Nothing is written to disk until then.
 */
public final class Recorder {
    private static final int SCAN_R = 30;          // how far around you blocks are kept, in blocks
    private static final int SCAN_UP = 16, SCAN_DOWN = 14;
    private static final int SCAN_PER_TICK = 1800; // block positions looked at per tick

    private static final ArrayDeque<Clip.Frame> buf = new ArrayDeque<>();
    private static final List<Clip.Ev> evs = new ArrayList<>();
    private static final List<String> names = new ArrayList<>(), uuids = new ArrayList<>(), items = new ArrayList<>();
    private static final Map<String, Integer> pidMap = new HashMap<>(), itemMap = new HashMap<>();
    private static final Map<Long, Integer> vox = new HashMap<>();      // block position -> (palette << 8) | open-face mask
    private static final Map<Object, Integer> kinds = new HashMap<>();  // Block object -> palette number, or -1 when see-through
    private static final Map<String, Integer> palMap = new HashMap<>();
    private static final List<String> palette = new ArrayList<>();
    private static final List<Boolean> waterPal = new ArrayList<>();

    private static long frameNo;     // number of the next frame to be recorded
    private static long firstNo;     // number of the oldest frame still in buf
    private static int tickCtr, scanCursor, selfPid = -1;
    private static Object world;
    private static long pressNo = -1;
    private static int pendingTicks = -1;
    private static boolean saving;
    private static final List<String> chatQueue = new ArrayList<>();

    private Recorder() { }

    // ---------------------------------------------------------------- state
    public static synchronized double bufferedSeconds() {
        return buf.size() / (double) hz();
    }

    public static synchronized boolean isRecording() { return world != null; }

    public static synchronized boolean pending() { return pendingTicks >= 0; }

    private static int hz() { return Cfg.sampleHz >= 20 ? 20 : 10; }

    private static synchronized void reset() {
        buf.clear(); evs.clear(); names.clear(); uuids.clear(); items.clear(); pidMap.clear(); itemMap.clear(); vox.clear(); Gameplay.clear();
        frameNo = 0; firstNo = 0; tickCtr = 0; scanCursor = 0; selfPid = -1; pressNo = -1; pendingTicks = -1;
        world = null;
    }

    private static int pid(class_1657 p) {
        String id = p.method_5667().toString();
        Integer i = pidMap.get(id);
        if (i != null) return i;
        names.add(p.method_5477().getString());
        uuids.add(id);
        Skins.request(id);
        pidMap.put(id, names.size() - 1);
        return names.size() - 1;
    }

    private static short itemId(class_1799 st) {
        if (st.method_7960()) return -1;
        String id = class_7923.field_41178.method_10221(st.method_7909()).method_12832();
        Integer i = itemMap.get(id);
        if (i != null) return (short) (int) i;
        items.add(id);
        itemMap.put(id, items.size() - 1);
        return (short) (items.size() - 1);
    }

    // ---------------------------------------------------------------- every tick
    public static synchronized void tick(class_310 mc) {
        if (!chatQueue.isEmpty() && mc.field_1724 != null) {
            for (String s : chatQueue) mc.field_1724.method_7353(net.minecraft.class_2561.method_43470(s), false);
            chatQueue.clear();
        }
        class_638 level = mc.field_1687;
        class_1657 me = mc.field_1724;
        if (level == null || me == null) {
            if (world != null) reset();
            return;
        }
        if (world != level) {
            reset();
            world = level;
        }
        try {
            if (Cfg.recTerrain) scan(level, me);
            int every = hz() >= 20 ? 1 : 2;
            if (tickCtr++ % every != 0) return;
            capture(level, me);
        } catch (Throwable t) {
            ClipsMod.LOG.warn("Recording tick failed", t);
        }
        if (pendingTicks >= 0 && --pendingTicks < 0) finishSave(mc);
    }

    private static void capture(class_638 level, class_1657 me) {
        List<Clip.Ent> list = new ArrayList<>();
        for (class_1657 p : level.method_18456()) {
            boolean isMe = p == me;
            if (!isMe && Cfg.radius > 0 && me.method_5739(p) > Cfg.radius) continue;
            Clip.Ent e = new Clip.Ent();
            e.pid = pid(p);
            if (isMe) selfPid = e.pid;
            e.x = p.method_23317(); e.y = p.method_23318(); e.z = p.method_23321();
            e.yaw = p.method_36454(); e.pitch = p.method_36455(); e.head = p.method_5791();
            e.w = p.method_17681(); e.h = p.method_17682();
            boolean sneak = p.method_5715();
            e.eye = e.h * (sneak ? 0.85f : 0.9f);
            e.hp = p.method_6032();
            int fl = 0;
            if (sneak) fl |= Clip.Ent.SNEAK;
            if (p.method_5624()) fl |= Clip.Ent.SPRINT;
            if (p.field_6235 > 0) fl |= Clip.Ent.HURT;
            e.flags = (byte) fl;
            e.item = itemId(p.method_6047());
            list.add(e);
        }
        Clip.Frame f = new Clip.Frame();
        f.ents = list.toArray(new Clip.Ent[0]);
        buf.addLast(f);
        frameNo++;
        int cap = (Cfg.bufferSec + Cfg.postRoll + 2) * hz();
        while (buf.size() > cap) {
            buf.removeFirst();
            firstNo++;
        }
        evs.removeIf(e -> e.tick < firstNo);
    }

    // ---------------------------------------------------------------- blocks around you
    private static long key(int x, int y, int z) {
        return ((long) (x + 4194304) << 38) | ((long) (z + 4194304) << 12) | (y + 2048);
    }

    private static int kx(long k) { return (int) (k >> 38) - 4194304; }

    private static int kz(long k) { return (int) ((k >> 12) & 0x3FFFFFF) - 4194304; }

    private static int ky(long k) { return (int) (k & 0xFFF) - 2048; }

    /** What kind of block a state is: palette number >= 0 for solid blocks, -1 for see-through ones (plants, rails, doors...). */
    private static int kindOf(Object block, java.util.function.Supplier<String> name) {
        Integer k = kinds.get(block);
        if (k != null) return k;
        String id = name.get();
        int r = -1;
        if (!BlockColors.skip(id)) {
            Integer pi = palMap.get(id);
            if (pi == null) {
                palette.add(id);
                pi = palette.size() - 1;
                palMap.put(id, pi);
                waterPal.add(id.equals("water"));
            }
            r = pi;
        }
        kinds.put(block, r);
        return r;
    }

    private static final int[][] NB = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    private static void scan(class_638 level, class_1657 me) {
        int bx = (int) Math.floor(me.method_23317()), by = (int) Math.floor(me.method_23318()), bz = (int) Math.floor(me.method_23321());
        int w = 2 * SCAN_R + 1, h = SCAN_UP + SCAN_DOWN + 1;
        int total = w * w * h;
        for (int k = 0; k < SCAN_PER_TICK; k++) {
            int idx = scanCursor++;
            if (scanCursor >= total) scanCursor = 0;
            if (idx >= total) continue;
            int x = bx + idx % w - SCAN_R, z = bz + (idx / w) % w - SCAN_R, y = by - SCAN_DOWN + idx / (w * w);
            int dx = x - bx, dz = z - bz;
            if (dx * dx + dz * dz > SCAN_R * SCAN_R) continue;
            long key = key(x, y, z);
            var st = level.method_8320(new class_2338(x, y, z));
            if (st.method_26215()) { vox.remove(key); continue; }
            int pi = kindOf(st.method_26204(), () -> class_7923.field_41175.method_10221(st.method_26204()).method_12832());
            if (pi < 0) { vox.remove(key); continue; }
            boolean water = waterPal.get(pi);
            int mask = 0;
            for (int d = 0; d < 6; d++) {
                var ns = level.method_8320(new class_2338(x + NB[d][0], y + NB[d][1], z + NB[d][2]));
                boolean open;
                if (ns.method_26215()) open = true;
                else {
                    int nk = kindOf(ns.method_26204(), () -> class_7923.field_41175.method_10221(ns.method_26204()).method_12832());
                    open = nk < 0 || (!water && waterPal.get(nk));
                }
                if (open) mask |= 1 << d;
            }
            if (mask == 0) vox.remove(key);
            else vox.put(key, (pi << 8) | mask);
        }
        if (tickCtr % 100 == 0) {
            for (Iterator<Long> it = vox.keySet().iterator(); it.hasNext(); ) {
                long k = it.next();
                int x = kx(k) - bx, z = kz(k) - bz, y = ky(k) - by;
                if (x * x + z * z > (SCAN_R + 14) * (SCAN_R + 14) || y > SCAN_UP + 30 || y < -SCAN_DOWN - 30) it.remove();
            }
        }
    }

    // ---------------------------------------------------------------- events
    public static synchronized void chat(String text) {
        if (world == null || !Cfg.recChat || text == null || text.isBlank()) return;
        addEv(Clip.Ev.CHAT, text, -1, 0);
    }

    public static synchronized void hit(class_1657 me, class_1309 target) {
        if (world == null || !Cfg.recHits) return;
        Integer pid = pidMap.get(target.method_5667().toString());
        addEv(Clip.Ev.HIT, target.method_5477().getString(), pid == null ? -1 : pid, me.method_5739(target));
    }

    private static void addEv(int type, String text, int pid, float val) {
        Clip.Ev e = new Clip.Ev();
        e.tick = (int) Math.max(0, frameNo);
        e.type = type;
        e.text = text;
        e.pid = pid;
        e.val = val;
        evs.add(e);
        if (evs.size() > 600) evs.remove(0);
    }

    // ---------------------------------------------------------------- saving
    /** The clip key. Marks the moment, waits for the post-roll if there is one, then saves. */
    public static synchronized void requestClip(class_310 mc) {
        if (world == null || buf.isEmpty()) {
            Hud.toast("Nothing to clip yet");
            return;
        }
        if (pendingTicks >= 0) return;
        addEv(Clip.Ev.MARK, "Clip", -1, 0);
        pressNo = frameNo;
        pendingTicks = Cfg.postRoll * hz();
        if (pendingTicks == 0) {
            pendingTicks = -1;
            finishSave(mc);
        } else {
            Hud.toast("Clipping... " + Cfg.postRoll + "s more");
        }
    }

    private static void finishSave(class_310 mc) {
        pendingTicks = -1;
        long from = Math.max(firstNo, pressNo - (long) Cfg.bufferSec * hz());
        Clip c = build(from, frameNo, mc);
        if (c == null || c.frames.size() < 2) {
            Hud.toast("Nothing to clip yet");
            return;
        }
        if (saving) { Hud.toast("Still saving the last clip"); return; }
        saving = true;
        File dir = Cfg.clipsDir();
        String stamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(new Date(c.created));
        c.name = "Clip " + stamp.replace('_', ' ').replaceFirst("(\\d\\d)-(\\d\\d)-(\\d\\d)$", "$1:$2:$3");
        File out = new File(dir, stamp + Clip.EXT);
        File vid = new File(dir, stamp + ".avi");
        java.util.List<Object> shots = Cfg.recVideo ? Gameplay.snapshot(System.currentTimeMillis() - ((long) Cfg.bufferSec + Cfg.postRoll) * 1000L) : java.util.List.of();
        Thread t = new Thread(() -> {
            try {
                c.write(out);
                boolean video = Gameplay.save(vid, shots);
                trimOld(dir);
                Hud.toast("Clip saved  (" + Math.round(c.seconds()) + "s)" + (video ? " + video" : ""));
                if (Cfg.chatMsg) synchronized (Recorder.class) {
                    chatQueue.add("[Sixbell Clips] Saved " + Math.round(c.seconds()) + "s clip: sixbell-clips/" + out.getName() + (video ? " (video: " + vid.getName() + ")" : ""));
                }
            } catch (Exception e) {
                ClipsMod.LOG.warn("Could not save clip", e);
                Hud.toast("Could not save the clip");
            } finally {
                saving = false;
            }
        }, "sixbell-clip-save");
        t.setDaemon(true);
        t.start();
    }

    private static void trimOld(File dir) {
        List<Clip.Info> all = Clip.list(dir);
        for (int i = Cfg.maxClips; i < all.size(); i++) {
            all.get(i).file.delete();
            new File(dir, all.get(i).file.getName().replace(Clip.EXT, ".avi")).delete();
        }
    }

    /** Copies frames [from, to) out of the buffer into a new Clip. */
    private static Clip build(long from, long to, class_310 mc) {
        Clip c = new Clip();
        c.created = System.currentTimeMillis();
        c.hz = hz();
        c.player = mc.method_1548().method_1676();
        c.self = selfPid;
        c.names.addAll(names); c.uuids.addAll(uuids); c.items.addAll(items);
        long n = firstNo;
        for (Clip.Frame f : buf) {
            if (n >= from && n < to) c.frames.add(f);
            n++;
        }
        for (Clip.Ev e : evs) {
            if (e.tick < from || e.tick > to) continue;
            Clip.Ev k = new Clip.Ev();
            k.tick = (int) (e.tick - from); k.type = e.type; k.text = e.text; k.pid = e.pid; k.val = e.val;
            c.events.add(k);
        }
        if (Cfg.recTerrain && !vox.isEmpty() && !c.frames.isEmpty()) voxelsFor(c);
        for (int i = 0; i < c.uuids.size(); i++) {
            Skins.request(c.uuids.get(i));
            Clip.Skin sk = Skins.get(c.uuids.get(i));
            if (sk != null) c.skins.put(i, sk);
        }
        return c;
    }

    /** Copies the blocks near where you were into the clip, nearest first, at most 90 000 of them. */
    private static void voxelsFor(Clip c) {
        double minX = 1e18, maxX = -1e18, minZ = 1e18, maxZ = -1e18, sx = 0, sz = 0, sy = 0;
        int cnt = 0;
        for (Clip.Frame f : c.frames) for (Clip.Ent e : f.ents) {
            if (e.pid != c.self) continue;
            minX = Math.min(minX, e.x); maxX = Math.max(maxX, e.x); minZ = Math.min(minZ, e.z); maxZ = Math.max(maxZ, e.z);
            sx += e.x; sy += e.y; sz += e.z; cnt++;
        }
        if (cnt == 0) return;
        sx /= cnt; sy /= cnt; sz /= cnt;
        int m = SCAN_R + 2;
        List<long[]> keep = new ArrayList<>();
        for (Map.Entry<Long, Integer> en : vox.entrySet()) {
            long k = en.getKey();
            int x = kx(k), z = kz(k);
            if (x < minX - m || x > maxX + m || z < minZ - m || z > maxZ + m) continue;
            double dx = x - sx, dy = ky(k) - sy, dz = z - sz;
            keep.add(new long[]{(long) (dx * dx + dy * dy * 4 + dz * dz), k, en.getValue()});
        }
        keep.sort((p, q) -> Long.compare(p[0], q[0]));
        int n = Math.min(keep.size(), 90000);
        Clip.Voxels v = new Clip.Voxels();
        v.n = n;
        v.x = new int[n]; v.z = new int[n]; v.y = new short[n]; v.pal = new short[n]; v.mask = new byte[n];
        for (int i = 0; i < n; i++) {
            long k = keep.get(i)[1];
            int val = (int) keep.get(i)[2];
            v.x[i] = kx(k); v.z[i] = kz(k); v.y[i] = (short) ky(k);
            v.pal[i] = (short) (val >> 8); v.mask[i] = (byte) (val & 63);
        }
        c.voxels = v;
        c.blocks.addAll(palette);
    }
}
