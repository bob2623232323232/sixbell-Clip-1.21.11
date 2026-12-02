package dev.sixbell.clips;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.class_1269;
import net.minecraft.class_1309;
import net.minecraft.class_304;
import net.minecraft.class_310;
import net.minecraft.class_3675;
import org.lwjgl.glfw.GLFW;
import net.minecraft.class_437;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.List;

/**
 * Sixbell Clips: press a key and the last minute is saved to a clip file. Open it later to fly around, see every
 * hitbox, scrub the timeline, or export it as a GIF or video.
 */
public class ClipsMod implements ClientModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("sixbellclips");

    private static volatile Clip ready;
    private static volatile class_437 readyParent;
    /** The three in-game keys. They show up in Options > Controls > Key Binds, so they can be changed there. */
    public static class_304 CLIP, PANEL, LAST;

    @Override
    public void onInitializeClient() {
        Cfg.load();

        CLIP = KeyBindingHelper.registerKeyBinding(new class_304("key.sixbellclips.clip",
                class_3675.class_307.field_1668, GLFW.GLFW_KEY_K, class_304.class_11900.field_62556));
        PANEL = KeyBindingHelper.registerKeyBinding(new class_304("key.sixbellclips.panel",
                class_3675.class_307.field_1668, GLFW.GLFW_KEY_J, class_304.class_11900.field_62556));
        LAST = KeyBindingHelper.registerKeyBinding(new class_304("key.sixbellclips.last",
                class_3675.class_307.field_1668, GLFW.GLFW_KEY_U, class_304.class_11900.field_62556));

        HudRenderCallback.EVENT.register((g, tick) -> {
            Gameplay.grab();
            Hud.render(g);
        });

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            Recorder.tick(mc);
            while (CLIP.method_1436()) Recorder.requestClip(mc);
            while (PANEL.method_1436()) mc.method_1507(new PanelScreen(mc.field_1755));
            while (LAST.method_1436()) openLatest(mc.field_1755);
            if (ready != null) {
                Clip c = ready;
                class_437 parent = readyParent;
                ready = null;
                mc.method_1507(new ViewerScreen(c, parent));
            }
        });

        // Chat lines go into the clip too (system messages and player chat).
        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
            if (!overlay) Recorder.chat(message.getString());
            return true;
        });
        ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, params, time) -> {
            Recorder.chat(message.getString());
            return true;
        });

        // Your own hits, with the distance, so reach shows up in the replay.
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.method_8608() && player == class_310.method_1551().field_1724 && entity instanceof class_1309 target) {
                Recorder.hit(player, target);
            }
            return class_1269.field_5811;
        });

        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> Cfg.save());
    }

    /** Loads a clip on another thread and opens the viewer on the next tick. */
    public static void open(File f, class_437 parent) {
        Thread t = new Thread(() -> {
            try {
                Clip c = Clip.read(f);
                readyParent = parent;
                ready = c;
            } catch (Exception e) {
                LOG.warn("Could not open clip", e);
                Hud.toast("Could not open that clip");
            }
        }, "sixbell-clip-load");
        t.setDaemon(true);
        t.start();
    }

    public static void openLatest(class_437 parent) {
        List<Clip.Info> l = Clip.list(Cfg.clipsDir());
        if (l.isEmpty()) {
            Hud.toast("No clips yet - press your clip key in a world");
            return;
        }
        open(l.get(0).file, parent);
    }
}
