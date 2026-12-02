package dev.sixbell.clips;

import com.google.gson.*;
import net.fabricmc.loader.api.FabricLoader;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** Every setting of the mod. Saved to config/sixbell-clips.json. */
public final class Cfg {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("sixbell-clips.json");

    // look
    public static String theme = "ember";
    public static boolean anim = true, glow = true;
    public static int intensity = 1;            // 0 low, 1 medium, 2 high particles

    // time
    public static int bufferSec = 60;           // how far back a clip goes
    public static int postRoll = 0;             // keep recording this long after you press the key
    public static int sampleHz = 20;            // 20 or 10 samples per second
    public static int radius = 64;              // only record players this close (0 = everyone)
    public static int speedIdx = 2;             // viewer start speed, index into SPEEDS
    public static int trailSec = 4;
    public static boolean autoPlay = true;

    // more
    public static boolean recTerrain = true, recChat = true, recHits = true, recVideo = true, hudRec = true, toast = true, chatMsg = true;
    public static int hudCorner = 1;            // 0 top-left, 1 top-right, 2 bottom-left, 3 bottom-right
    public static int maxClips = 50;
    public static int expFmt = 0;               // 0 GIF, 1 video (AVI)
    public static int expRes = 1;               // 0 360p, 1 480p, 2 720p
    public static int expFps = 1;               // index into FPS

    // viewer
    public static int terrainDetail = 1;        // 0 low, 1 medium, 2 high
    public static int terrainRange = 40;
    public static int fov = 70;
    public static boolean skins = true, autoDetach = true;

    public static final double[] SPEEDS = {0.25, 0.5, 1, 2, 4};
    public static final int[] BUFFERS = {15, 30, 60, 90, 120};
    public static final int[] POSTROLLS = {0, 5, 10, 20};
    public static final int[] RADII = {32, 64, 128, 0};
    public static final int[] TRAILS = {2, 4, 8, 15};
    public static final int[] KEEP = {10, 25, 50, 100, 250};
    public static final int[] FPS = {10, 15, 20};
    public static final int[][] RES = {{640, 360}, {854, 480}, {1280, 720}};
    public static final String[] RES_NAMES = {"360p", "480p", "720p"};
    public static final String[] CORNERS = {"Top left", "Top right", "Bottom left", "Bottom right"};

    /** Key binds by Bind name -> GLFW key code (-1 = unbound). */
    public static final Map<String, Integer> keys = new LinkedHashMap<>();

    private Cfg() { }

    public static File clipsDir() {
        return FabricLoader.getInstance().getGameDir().resolve("sixbell-clips").toFile();
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    public static void load() {
        try {
            if (!Files.exists(FILE)) return;
            JsonObject o = JsonParser.parseString(Files.readString(FILE)).getAsJsonObject();
            theme = str(o, "theme", theme);
            anim = bool(o, "anim", anim); glow = bool(o, "glow", glow);
            intensity = clamp(num(o, "intensity", intensity), 0, 2);
            bufferSec = clamp(num(o, "bufferSec", bufferSec), 5, 300);
            postRoll = clamp(num(o, "postRoll", postRoll), 0, 60);
            sampleHz = num(o, "sampleHz", sampleHz) <= 10 ? 10 : 20;
            radius = clamp(num(o, "radius", radius), 0, 512);
            speedIdx = clamp(num(o, "speedIdx", speedIdx), 0, SPEEDS.length - 1);
            trailSec = clamp(num(o, "trailSec", trailSec), 1, 30);
            autoPlay = bool(o, "autoPlay", autoPlay);
            recTerrain = bool(o, "recTerrain", recTerrain); recChat = bool(o, "recChat", recChat);
            recHits = bool(o, "recHits", recHits); recVideo = bool(o, "recVideo", recVideo); hudRec = bool(o, "hudRec", hudRec);
            toast = bool(o, "toast", toast); chatMsg = bool(o, "chatMsg", chatMsg);
            hudCorner = clamp(num(o, "hudCorner", hudCorner), 0, 3);
            maxClips = clamp(num(o, "maxClips", maxClips), 1, 1000);
            expFmt = clamp(num(o, "expFmt", expFmt), 0, 1);
            expRes = clamp(num(o, "expRes", expRes), 0, RES.length - 1);
            expFps = clamp(num(o, "expFps", expFps), 0, FPS.length - 1);
            terrainDetail = clamp(num(o, "terrainDetail", terrainDetail), 0, 2);
            terrainRange = clamp(num(o, "terrainRange", terrainRange), 16, 96);
            fov = clamp(num(o, "fov", fov), 40, 110);
            skins = bool(o, "skins", skins); autoDetach = bool(o, "autoDetach", autoDetach);
            if (o.has("keys")) for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("keys").entrySet())
                keys.put(e.getKey(), e.getValue().getAsInt());
        } catch (Exception e) {
            ClipsMod.LOG.warn("Could not read the Sixbell Clips config", e);
        }
    }

    public static void save() {
        try {
            JsonObject o = new JsonObject();
            o.addProperty("theme", theme);
            o.addProperty("anim", anim); o.addProperty("glow", glow); o.addProperty("intensity", intensity);
            o.addProperty("bufferSec", bufferSec); o.addProperty("postRoll", postRoll); o.addProperty("sampleHz", sampleHz);
            o.addProperty("radius", radius); o.addProperty("speedIdx", speedIdx); o.addProperty("trailSec", trailSec);
            o.addProperty("autoPlay", autoPlay);
            o.addProperty("recTerrain", recTerrain); o.addProperty("recChat", recChat); o.addProperty("recHits", recHits); o.addProperty("recVideo", recVideo);
            o.addProperty("hudRec", hudRec); o.addProperty("toast", toast); o.addProperty("chatMsg", chatMsg);
            o.addProperty("hudCorner", hudCorner); o.addProperty("maxClips", maxClips);
            o.addProperty("expFmt", expFmt); o.addProperty("expRes", expRes); o.addProperty("expFps", expFps);
            o.addProperty("terrainDetail", terrainDetail); o.addProperty("terrainRange", terrainRange); o.addProperty("fov", fov);
            o.addProperty("skins", skins); o.addProperty("autoDetach", autoDetach);
            JsonObject k = new JsonObject();
            keys.forEach(k::addProperty);
            o.add("keys", k);
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, GSON.toJson(o));
        } catch (Exception e) {
            ClipsMod.LOG.warn("Could not save the Sixbell Clips config", e);
        }
    }

    private static String str(JsonObject o, String k, String d) { return o.has(k) ? o.get(k).getAsString() : d; }
    private static boolean bool(JsonObject o, String k, boolean d) { return o.has(k) ? o.get(k).getAsBoolean() : d; }
    private static int num(JsonObject o, String k, int d) { return o.has(k) ? o.get(k).getAsInt() : d; }

    /** Index of the value closest to v in an int table (used by the cycle buttons). */
    public static int idx(int[] table, int v) {
        int best = 0;
        for (int i = 0; i < table.length; i++) if (Math.abs(table[i] - v) < Math.abs(table[best] - v)) best = i;
        return best;
    }

    /** Next/previous entry of an int table, wrapping around. */
    public static int cycle(int[] table, int v, int dir) {
        return table[Math.floorMod(idx(table, v) + dir, table.length)];
    }
}
