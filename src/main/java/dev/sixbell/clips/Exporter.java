package dev.sixbell.clips;

import java.io.File;

/** Runs one export at a time on its own thread and keeps the progress where both screens can show it. */
final class Exporter {
    static volatile boolean busy;
    static volatile int pct;
    static volatile String msg = "";
    private static volatile Export.Job current;

    private Exporter() { }

    /** File the export of a clip goes to: next to the clip, same name, .gif or .avi. */
    static File target(Clip clip, boolean video) {
        File base = clip.file != null ? clip.file : new File(Cfg.clipsDir(), "clip" + Clip.EXT);
        String n = base.getName();
        if (n.endsWith(Clip.EXT)) n = n.substring(0, n.length() - Clip.EXT.length());
        return new File(base.getParentFile(), n + (video ? ".avi" : ".gif"));
    }

    /** A job with the export settings from Settings and the given look. */
    static Export.Job job(Clip clip, Rig rig, Scene.Opt opt, boolean video) {
        Export.Job j = new Export.Job();
        j.clip = clip;
        j.rig = rig.copy();
        j.opt = opt.copy();
        j.pal = Scene.Pal.of(Theme.byId(Cfg.theme));
        j.w = Cfg.RES[Cfg.expRes][0];
        j.h = Cfg.RES[Cfg.expRes][1];
        j.fps = Cfg.FPS[Cfg.expFps];
        j.video = video;
        return j;
    }

    static void start(Export.Job j) {
        if (busy) { msg = "An export is already running"; return; }
        File out = target(j.clip, j.video);
        busy = true;
        pct = 0;
        current = j;
        msg = "Exporting " + (j.video ? "video" : "GIF") + "...";
        Thread t = new Thread(() -> {
            try {
                Export.run(j, out, p -> pct = p);
                msg = j.cancel ? "Export cancelled" : "Saved " + out.getName() + " in sixbell-clips";
                Hud.toast(j.cancel ? "Export cancelled" : "Export saved: " + out.getName());
            } catch (Throwable e) {
                ClipsMod.LOG.warn("Export failed", e);
                msg = "Export failed: " + e.getMessage();
            } finally {
                busy = false;
                current = null;
            }
        }, "sixbell-clip-export");
        t.setDaemon(true);
        t.start();
    }

    static void cancel() {
        Export.Job j = current;
        if (j != null) j.cancel = true;
    }
}
