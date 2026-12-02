package dev.sixbell.clips;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Looks up player skins from Mojang's public skin servers (in the background, once per player) and caches the PNGs in
 * sixbell-clips/skins. Clips store the skins they need, so replays show them even later. Pure Java, no Minecraft classes.
 * Players with no Mojang skin (offline-mode accounts) simply get a plain coloured model.
 */
public final class Skins {
    private static final Map<String, Clip.Skin> have = new HashMap<>();
    private static final Map<String, Long> tried = new HashMap<>();
    private static final Set<String> busy = new HashSet<>();

    private Skins() { }

    private static File dir() { return new File(Cfg.clipsDir(), "skins"); }

    /** Starts a background lookup if we do not have this player's skin yet. uuid with dashes. */
    public static void request(String uuid) {
        synchronized (Skins.class) {
            if (have.containsKey(uuid) || busy.contains(uuid)) return;
            Long t = tried.get(uuid);
            if (t != null && System.currentTimeMillis() - t < 5 * 60_000L) return;
            tried.put(uuid, System.currentTimeMillis());
            busy.add(uuid);
        }
        Thread th = new Thread(() -> {
            try {
                Clip.Skin s = load(uuid);
                if (s != null) synchronized (Skins.class) { have.put(uuid, s); }
            } catch (Throwable ignored) {
            } finally {
                synchronized (Skins.class) { busy.remove(uuid); }
            }
        }, "sixbell-skin");
        th.setDaemon(true);
        th.start();
    }

    public static synchronized Clip.Skin get(String uuid) { return have.get(uuid); }

    private static Clip.Skin load(String uuid) throws Exception {
        String id = uuid.replace("-", "");
        File png = new File(dir(), id + ".png"), meta = new File(dir(), id + ".slim");
        if (png.exists()) {
            Clip.Skin s = new Clip.Skin();
            s.png = Files.readAllBytes(png.toPath());
            s.img = ImageIO.read(new ByteArrayInputStream(s.png));
            s.slim = meta.exists();
            if (s.img != null) return s;
        }
        byte[] prof = fetch("https://sessionserver.mojang.com/session/minecraft/profile/" + id);
        if (prof == null) return null;
        JsonObject o = JsonParser.parseString(new String(prof, "UTF-8")).getAsJsonObject();
        String val = o.getAsJsonArray("properties").get(0).getAsJsonObject().get("value").getAsString();
        JsonObject tex = JsonParser.parseString(new String(Base64.getDecoder().decode(val), "UTF-8")).getAsJsonObject()
                .getAsJsonObject("textures");
        if (tex == null || !tex.has("SKIN")) return null;
        JsonObject skin = tex.getAsJsonObject("SKIN");
        boolean slim = skin.has("metadata") && skin.getAsJsonObject("metadata").has("model")
                && "slim".equals(skin.getAsJsonObject("metadata").get("model").getAsString());
        byte[] img = fetch(skin.get("url").getAsString());
        if (img == null) return null;
        Clip.Skin s = new Clip.Skin();
        s.png = img;
        s.slim = slim;
        s.img = ImageIO.read(new ByteArrayInputStream(img));
        if (s.img == null) return null;
        dir().mkdirs();
        Files.write(png.toPath(), img);
        if (slim) Files.write(meta.toPath(), new byte[]{1});
        return s;
    }

    private static byte[] fetch(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(6000);
        c.setReadTimeout(8000);
        c.setRequestProperty("User-Agent", "SixbellClips");
        if (c.getResponseCode() != 200) return null;
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            in.transferTo(bo);
            return bo.toByteArray();
        }
    }

    /** A plain 64x64 skin in the player's colour, for players whose real skin is not available. */
    public static BufferedImage fallback(int argb) {
        BufferedImage im = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        int skin = 0xFFD9A77F, shirt = argb | 0xFF000000, pants = Scene.mix(argb | 0xFF000000, 0xFF000000, 0.55f);
        for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) {
            int c = 0;                                           // transparent unless a base-layer region says otherwise
            if (y < 16) {
                if (x < 32) c = (y < 8 && (y < 3 || x < 8 || x >= 24)) ? 0xFF3A2A1A : skin;   // head: hair on top and sides
            } else if (y < 32) {
                if (x < 16) c = pants;                           // right leg
                else if (x < 40) c = shirt;                      // torso
                else c = y < 20 ? skin : (y < 29 ? shirt : skin); // right arm
            } else if (y >= 48) {
                if (x >= 16 && x < 32) c = pants;                // left leg
                else if (x >= 32 && x < 48) c = y < 52 ? skin : (y < 61 ? shirt : skin);   // left arm
            }
            im.setRGB(x, y, c);
        }
        // eyes on the front of the head
        for (int x : new int[]{10, 13}) im.setRGB(x, 12, 0xFF2B2B2B);
        return im;
    }
}
