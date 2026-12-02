package dev.sixbell.clips;

/**
 * Where the camera is for each moment of a clip. Four modes: first person (see what the player saw, and look around),
 * follow (behind the player), orbit (spin around the player) and free (fly anywhere). Used by the viewer and by export.
 */
public final class Rig {
    public static final int POV = 0, FOLLOW = 1, ORBIT = 2, FREE = 3;
    public static final String[] NAMES = {"First person", "Follow", "Orbit", "Free"};

    public int mode = FOLLOW;
    /** Mouse look offsets (degrees) added on top of the player's own look direction. */
    public float yawOff, pitchOff;
    public float dist = 5f;
    public final Scene.Cam free = new Scene.Cam();

    public Rig copy() {
        Rig r = new Rig();
        r.mode = mode; r.yawOff = yawOff; r.pitchOff = pitchOff; r.dist = dist;
        r.free.x = free.x; r.free.y = free.y; r.free.z = free.z; r.free.yaw = free.yaw; r.free.pitch = free.pitch;
        return r;
    }

    /** Switch mode; entering free cam starts from wherever the camera is now. */
    public void setMode(int m, Scene.Cam current) {
        if (m == FREE && current != null) {
            free.x = current.x; free.y = current.y; free.z = current.z; free.yaw = current.yaw; free.pitch = current.pitch;
        }
        if (m != mode) {
            yawOff = 0;
            pitchOff = m == ORBIT ? 0 : 0;
        }
        mode = m;
    }

    /** Camera for sample position tp, following player sel (falls back to the clip owner). */
    public Scene.Cam at(Clip clip, double tp, int sel) {
        if (mode == FREE) return free;
        Clip.Ent[] ents = Scene.entsAt(clip, tp);
        Clip.Ent e = Scene.find(ents, sel);
        if (e == null) e = Scene.find(ents, clip.self);
        if (e == null && ents.length > 0) e = ents[0];
        Scene.Cam c = new Scene.Cam();
        if (e == null) {
            c.y = 70;
            return c;
        }
        if (mode == POV) {
            c.x = e.x; c.y = e.y + e.eye; c.z = e.z;
            c.yaw = e.head + yawOff;
            c.pitch = Math.max(-89f, Math.min(89f, e.pitch + pitchOff));
            return c;
        }
        float yaw = (mode == FOLLOW ? e.head : 0f) + yawOff;
        float pitch = Math.max(-80f, Math.min(80f, (mode == FOLLOW ? 12f : 22f) + pitchOff));
        double[] d = Scene.dir(yaw, pitch);
        double tx = e.x, ty = e.y + e.h * 0.62, tz = e.z;
        c.x = tx - d[0] * dist; c.y = ty - d[1] * dist; c.z = tz - d[2] * dist;
        c.yaw = yaw; c.pitch = pitch;
        return c;
    }
}
